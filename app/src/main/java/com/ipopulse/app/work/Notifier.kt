package com.ipopulse.app.work

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ipopulse.app.MainActivity
import com.ipopulse.app.R
import com.ipopulse.app.data.AllotStatus
import com.ipopulse.app.data.AutoAllotment
import com.ipopulse.app.data.Fmt
import com.ipopulse.app.data.PanCard
import com.ipopulse.app.data.IST
import com.ipopulse.app.data.IpoView
import com.ipopulse.app.data.PanStore
import com.ipopulse.app.data.Phase
import com.ipopulse.app.data.Prefs
import com.ipopulse.app.data.Repo
import com.ipopulse.app.data.today
import java.time.LocalTime

object Notifier {
    const val CH_ALLOT = "allotment"
    const val CH_EVENTS = "ipo_events"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_ALLOT, "Allotment alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When IPO allotment is out for your PAN cards"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_EVENTS, "IPO open / close / listing", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "IPO opening, last day to apply and listing day"
            }
        )
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, key: String, title: String, text: String, channel: String, ipoId: String?, openAllotment: Boolean) {
        if (!canNotify(ctx)) return
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_IPO, ipoId)
            putExtra(MainActivity.EXTRA_ALLOT, openAllotment)
        }
        val pi = PendingIntent.getActivity(
            ctx, key.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(if (channel == CH_ALLOT) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(key.hashCode(), n) }
    }

    fun test(ctx: Context) {
        show(ctx, "test-${System.currentTimeMillis()}", "Alerts are working",
            "You'll get IPO and allotment alerts here", CH_ALLOT, null, false)
    }
}

/** Decides which alerts to send after each refresh. Each alert fires at most once per day. */
object Alerts {
    fun evaluate(ctx: Context) {
        val t = today()
        val hour = LocalTime.now(IST).hour
        val applied = Repo.applied.value
        val pans = PanStore.pans.value

        for (v in Repo.currentViews()) {
            val isApplied = v.id in applied
            val watched = isApplied || (if (v.isSme) Prefs.alertSme else Prefs.alertMainboard)
            if (!watched) continue

            if (Prefs.alertEvents && hour >= 8) {
                if (v.phase == Phase.OPEN && v.open == t) {
                    send(ctx, "open", v, "${v.name} IPO opens today",
                        "Price ${v.priceLabel}, lot ${v.lot ?: "—"} shares, GMP ${gmpLine(v)}", false)
                }
                if (v.phase == Phase.OPEN && v.close == t) {
                    send(ctx, "close", v, "Last day to apply: ${v.name}",
                        "Subscribed ${v.subscription ?: "—"} so far, GMP ${gmpLine(v)}", false)
                }
                if (v.listing == t && !v.listingEstimated && v.phase != Phase.UPCOMING) {
                    send(ctx, "list", v, "Listing today: ${v.name}",
                        "GMP ${gmpLine(v)}, expected listing ${Fmt.rupee(v.estListing)}", false)
                }
            }

            val a = v.allotment ?: continue
            if (v.phase == Phase.UPCOMING || v.phase == Phase.OPEN) continue
            // Registrars without a captcha are checked automatically; results arrive via allotmentResult().
            if (AutoAllotment.isAutomatic(v) && pans.isNotEmpty() && !(a.isBefore(t) && isApplied)) continue
            val pending = pans.count { p -> Repo.result(v.id, p.id) == null }
            val allotmentDay = a == t && hour >= 15
            val nextDayReminder = isApplied && a == t.minusDays(1) && pending > 0
            if ((allotmentDay && (pans.isEmpty() || pending > 0)) || nextDayReminder) {
                val est = if (v.allotmentEstimated) " (expected)" else ""
                val body = if (pans.isEmpty()) {
                    "Add your PAN cards in the app to check them in one go"
                } else {
                    "Tap to check $pending PAN card${if (pending == 1) "" else "s"} on ${v.registrar?.name ?: "the registrar site"}"
                }
                send(ctx, "allot", v, "Allotment out$est: ${v.name}", body, true)
            }
        }
    }

    /** Result notification after an automatic check, e.g. "Me: allotted 1,200 shares. Mom: not allotted". */
    fun allotmentResult(ctx: Context, v: IpoView, results: List<Pair<PanCard, String>>) {
        val parts = results.map { (p, s) ->
            when (AllotStatus.base(s)) {
                AllotStatus.ALLOTTED -> "${p.name}: allotted" + (AllotStatus.shares(s)?.let { " ${Fmt.num(it.toDouble())} shares" } ?: "")
                AllotStatus.NOT_ALLOTTED -> "${p.name}: not allotted"
                else -> "${p.name}: no application found"
            }
        }
        val any = results.any { AllotStatus.base(it.second) == AllotStatus.ALLOTTED }
        val title = if (any) "Allotted: ${v.name}" else "Not allotted: ${v.name}"
        val key = "result|${v.id}|${results.joinToString(",") { it.first.id.take(6) + it.second }}"
        Notifier.show(ctx, key, title, parts.joinToString(". "), Notifier.CH_ALLOT, v.id, true)
    }

    private fun gmpLine(v: IpoView): String =
        if (v.gmp == null) "—" else "${Fmt.signedRupee(v.gmp)} ${Fmt.pct(v.gmpPct)}".trim()

    private fun send(ctx: Context, kind: String, v: IpoView, title: String, text: String, allot: Boolean) {
        val key = "$kind|${v.id}|${today()}"
        if (!Prefs.markNotified(key)) return
        Notifier.show(ctx, key, title, text, if (allot) Notifier.CH_ALLOT else Notifier.CH_EVENTS, v.id, allot)
    }
}
