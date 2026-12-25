package app.cricfy.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.cricfy.MainActivity
import app.cricfy.R
import app.cricfy.core.payNote
import app.cricfy.core.upiLink
import app.cricfy.data.Repo
import app.cricfy.ui.payPicture
import java.time.Instant

/** Draws every notification. Works from the message alone, so it never waits for the server. */
class Notifier(private val c: Context, private val repo: Repo) {
    enum class Channel(val id: String, val title: Int, val text: Int, val importance: Int) {
        Matches("match_reminders", R.string.channel_matches, R.string.channel_matches_text, NotificationManager.IMPORTANCE_HIGH),
        Payments("payments", R.string.channel_payments, R.string.channel_payments_text, NotificationManager.IMPORTANCE_HIGH),
        Invites("invites", R.string.channel_invites, R.string.channel_invites_text, NotificationManager.IMPORTANCE_DEFAULT),
        Friends("friends", R.string.channel_friends, R.string.channel_friends_text, NotificationManager.IMPORTANCE_DEFAULT),
    }
    private val nm = c.getSystemService(NotificationManager::class.java)
    private val compat = NotificationManagerCompat.from(c)

    fun channels() = nm.createNotificationChannels(Channel.entries.map { ch ->
        NotificationChannel(ch.id, c.getString(ch.title), ch.importance).apply { description = c.getString(ch.text); enableVibration(ch.importance == NotificationManager.IMPORTANCE_HIGH) }
    })

    fun allowed(): Boolean = compat.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    fun channelOn(ch: Channel) = nm.getNotificationChannel(ch.id)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun channelOf(type: String) = when (type) {
        "match_2h", "match_1h", "match_cancelled", "match_time_changed", "late_out", "test" -> Channel.Matches
        "friend_request", "friend_accepted" -> Channel.Friends
        "match_invite", "vote_changed", "nudge", "match_venue_changed", "match_removed" -> Channel.Invites
        else -> Channel.Payments
    }

    /** Where a tap leads. The same rule serves the Activity screen. */
    fun target(type: String, matchId: String?): String = when (type) {
        "friend_request", "friend_accepted" -> "friends"
        "add_cost" -> "bill/$matchId"
        "bill_posted", "bill_changed", "pay_reminder", "proof_rejected", "upi_changed" -> if (matchId == null) "money" else "pay/$matchId"
        "proof_sent" -> "review/$matchId"
        "test" -> "reminders"
        "match_removed" -> "home"
        else -> if (matchId == null) "home" else "match/$matchId"
    }

    private fun open(target: String, extra: String? = null): PendingIntent = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("cricfy://go/$target${extra ?: ""}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    private fun act(d: Map<String, String>, action: String, tag: String, id: Int): PendingIntent = PendingIntent.getBroadcast(
        c, 0, Intent(c, ActionReceiver::class.java).setAction(action).setData(Uri.parse("cricfy://act/$action/$tag/$id"))
            .putExtra("tag", tag).putExtra("id", id).putExtra("channel", channelOf(d["type"].orEmpty()).id).putExtra("match_id", d["match_id"]).putExtra("user_id", d["user_id"]).putExtra("time_version", d["time_version"]?.toIntOrNull() ?: 1),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Shows it unless this phone already did. Match reminders share one key with the alarm on the phone. */
    @SuppressLint("MissingPermission")
    suspend fun show(d: Map<String, String>): Boolean {
        val type = d["type"] ?: return false
        val match = d["match_id"]
        val reminder = type == "match_2h" || type == "match_1h"
        if (reminder && !repo.once(reminderKey(type, match.orEmpty(), d["time_version"]?.toIntOrNull() ?: 1))) return false
        d["event_id"]?.let { if (!repo.once("event:$it")) return false }
        if (!allowed()) return false

        val ch = channelOf(type)
        val pay = type == "bill_posted" || type == "bill_changed" || type == "pay_reminder"
        // One notification for each match and kind: a new one takes the place of the old one.
        val tag = match ?: d["user_id"] ?: type
        val id = when { pay || type == "proof_rejected" || type == "upi_changed" || type == "proof_approved" -> 2; ch == Channel.Payments -> 3; type == "vote_changed" || type == "late_out" -> 4; ch == Channel.Friends -> 5; else -> 1 }
        val title = d["title"].orEmpty(); val body = d["body"].orEmpty()
        val b = NotificationCompat.Builder(c, ch.id)
            .setSmallIcon(R.drawable.ic_notification).setColor(0xFF1D3FD8.toInt())
            .setContentTitle(title).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open(target(type, match))).setAutoCancel(true).setWhen(System.currentTimeMillis()).setShowWhen(true)
            .setPriority(if (ch.importance == NotificationManager.IMPORTANCE_HIGH) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (reminder) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_SOCIAL)
        match?.let { b.setGroup("match:$it").setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN) }

        when {
            d["ask"] == "true" && match != null -> {
                b.addAction(0, c.getString(R.string.vote_in), act(d, ActionReceiver.IN, tag, id)); b.addAction(0, c.getString(R.string.vote_out), act(d, ActionReceiver.OUT, tag, id))
            }
            type == "friend_request" && d["user_id"] != null -> {
                b.addAction(0, c.getString(R.string.accept), act(d, ActionReceiver.ACCEPT, tag, id)); b.addAction(0, c.getString(R.string.decline), act(d, ActionReceiver.DECLINE, tag, id))
            }
            reminder || type == "match_venue_changed" -> (d["map_url"] ?: repo.snap.value.match(match)?.venue?.mapUrl)?.let { b.addAction(0, c.getString(R.string.directions), view(it)) }
            type == "add_cost" -> b.addAction(0, c.getString(R.string.add_the_cost), open("bill/$match"))
            type == "pay_reminder" && match == null -> b.addAction(0, c.getString(R.string.see_all), open("money"))
            type == "pay_reminder" -> { b.addAction(0, c.getString(R.string.pay_now), open("pay/$match")); b.addAction(0, c.getString(R.string.ive_paid), open("pay/$match", "?proof=1")) }
            type == "bill_posted" || type == "bill_changed" -> b.addAction(0, c.getString(R.string.pay_now), open("pay/$match"))
            type == "proof_sent" -> b.addAction(0, c.getString(R.string.review), open("review/$match"))
            type == "proof_rejected" -> b.addAction(0, c.getString(R.string.fix_it), open("pay/$match"))
            type == "upi_changed" -> b.addAction(0, c.getString(R.string.see_details), open("pay/$match"))
        }
        if (ch == Channel.Payments) {
            // Amounts and UPI IDs stay off a locked screen unless the phone allows them.
            b.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
                NotificationCompat.Builder(c, ch.id).setSmallIcon(R.drawable.ic_notification).setColor(0xFF1D3FD8.toInt()).setContentTitle(c.getString(R.string.app_name)).setContentText(c.getString(if (pay) R.string.lock_payment else R.string.lock_payment_news)).build(),
            )
        }
        val upi = d["upi_id"]; val amount = d["amount"]?.toIntOrNull()
        if (pay && upi != null && amount != null) {
            val start = d["start_at"]?.let { runCatching { Instant.parse(it) }.getOrNull() }
            val link = upiLink(upi, d["payee"].orEmpty(), amount, start?.let { payNote(d["venue"].orEmpty(), it) } ?: d["venue"])
            runCatching { b.setStyle(NotificationCompat.BigPictureStyle().bigPicture(payPicture(c, link, amount, d["payee"].orEmpty(), upi, wide = true)).setSummaryText(body).also { if (Build.VERSION.SDK_INT >= 31) it.setContentDescription(c.getString(R.string.qr_of, d["payee"].orEmpty())) }) }
        }
        compat.notify(tag, id, b.build())
        match?.let { group(it, ch) }
        return true
    }

    /** Android folds the notifications of one match together under this line. */
    @SuppressLint("MissingPermission")
    private fun group(match: String, ch: Channel) {
        val g = "match:$match"
        val here = nm.activeNotifications.filter { it.notification.group == g && it.id != 0 }
        if (here.size < 2) return
        val s = NotificationCompat.InboxStyle(); here.forEach { n -> n.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.let(s::addLine) }
        compat.notify(match, 0, NotificationCompat.Builder(c, ch.id).setSmallIcon(R.drawable.ic_notification).setColor(0xFF1D3FD8.toInt()).setStyle(s).setGroup(g).setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(open("match/$match")).build())
    }

    private fun view(url: String) = PendingIntent.getActivity(c, url.hashCode(), Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** "You're in ✓" takes the place of the question, and leaves after 3 seconds. */
    @SuppressLint("MissingPermission")
    fun answered(tag: String, id: Int, channel: String, text: String, seconds: Int = 3) {
        if (!allowed()) return
        compat.notify(tag, id, NotificationCompat.Builder(c, channel).setSmallIcon(R.drawable.ic_notification).setColor(0xFF1D3FD8.toInt()).setContentTitle(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(null)).setOnlyAlertOnce(true).setSilent(true).setAutoCancel(true).setTimeoutAfter(seconds * 1000L).setContentIntent(open("home")).build())
    }

    fun clearMatch(match: String) { for (id in 0..4) compat.cancel(match, id) }
    fun clearAll() = compat.cancelAll()

    companion object { fun reminderKey(type: String, match: String, version: Int) = "$type:$match:$version" }
}
