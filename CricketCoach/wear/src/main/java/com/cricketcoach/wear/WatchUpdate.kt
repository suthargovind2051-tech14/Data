package com.cricketcoach.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.cricketcoach.core.Updates
import com.cricketcoach.update.UpdateState
import com.cricketcoach.update.Updater
import java.io.File
import java.net.HttpURLConnection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** what is special about updating the watch: Wi-Fi, the phone wanting to know the version, and notifications */
object WatchUpdate {
    private const val CH = "update"; private const val ID = 9
    fun setUp(ctx: Context) { val c = ctx.applicationContext; Updater.app = "watch"; Updater.busy = { LiveState.state.value.running }; Updater.network = { wifi(c) }; Updater.elsewhere = { x, i -> fromPhone(x, i) }; Updater.answered = { x, s -> answered(x, s) } }

    /** Bluetooth through the phone is very slow for a whole app, so ask for Wi-Fi first. Without it, use whatever there is. */
    private suspend fun wifi(c: Context): Updates.Opener {
        val cm = c.getSystemService(ConnectivityManager::class.java); val found = CompletableDeferred<Network?>()
        val cb = object : ConnectivityManager.NetworkCallback() { override fun onAvailable(n: Network) { found.complete(n) }; override fun onUnavailable() { found.complete(null) } }
        val ok = runCatching { cm.requestNetwork(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), cb, 12_000) }.isSuccess
        val n = if (ok) withTimeoutOrNull(13_000) { found.await() } else null
        held?.let { runCatching { cm.unregisterNetworkCallback(it) } }; held = if (ok) cb else null // kept, or Wi-Fi would switch off mid-download
        return Updates.Opener { u -> (if (n != null) runCatching { n.openConnection(u) }.getOrElse { u.openConnection() } else u.openConnection()) as HttpURLConnection }
    }
    @Volatile private var held: ConnectivityManager.NetworkCallback? = null
    fun release(ctx: Context) { held?.let { runCatching { ctx.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }; held = null }

    /** the phone shows which version the watch has */
    fun tellPhone(ctx: Context, fresh: Boolean = false) { val (code, name) = Updater.installed(ctx); PhoneLink.post(ctx, "/cc/version", "{\"code\":$code,\"name\":\"$name\",\"fresh\":$fresh}") }

    // ---- an update sent by the phone. The phone offers, the watch says SEND, the file arrives, the watch checks and installs it.
    private fun store(c: Context) = c.getSharedPreferences("update", Context.MODE_PRIVATE)
    /** the version the phone is waiting to send, until this watch is allowed to install. Kept, because Android may close the app when the switch is turned on */
    private fun waiting(c: Context) = store(c).getInt("waiting", 0)
    private fun wait(c: Context, code: Int) = store(c).edit().putInt("waiting", code).commit()
    private fun say(c: Context, i: Updates.Info, step: String, more: String = "") = PhoneLink.now(c, "/cc/upd", "{\"code\":${i.code},\"step\":\"$step\"$more}")
    private fun offered(c: Context) = Updater.lastList(c)?.let { Updater.source.read(it, "watch") }
    @Volatile var onScreen = false
    @Volatile private var over: String? = null // the transfer that has been dealt with: Android can report the same end twice

    fun offer(ctx: Context, text: String) {
        val c = ctx.applicationContext; val i = Updater.source.read(text, "watch") ?: return
        if (Updater.busy()) { say(c, i, "BUSY"); return }
        if (Updater.downloading) { say(c, i, "FAIL", ",\"why\":\"The watch is already getting it\""); return }
        if (Updater.adopt(c, text) == null) { say(c, i, "FAIL", ",\"why\":\"The watch already has a newer version\""); return }
        over = null
        if (Updater.cleared(c)) { wait(c, 0); send(c, i) }
        else { wait(c, i.code); say(c, i, "ALLOW"); note(c, "Allow updates", "Tap, then switch on Cricket Coach", Intent(c, MainActivity::class.java).putExtra("update", true)) }
    }
    private fun send(c: Context, i: Updates.Info) {
        if (Updater.source.finished(i, Updater.place(c)) != null) { arrived(c, "/cc/app/${i.code}/0"); return } // it's here already
        Updater.progress(i, 0); say(c, i, "SEND", ",\"have\":${Updates.part(i, Updater.place(c)).length()}")
    }
    /** allowed now, or the player pressed on: take the file from the phone instead of the internet */
    private fun fromPhone(c: Context, i: Updates.Info): Boolean { if (waiting(c) != i.code) return false; wait(c, 0); send(c, i); return true }
    /** back in the app after switching it on, even if Android restarted the app */
    fun resumed(ctx: Context) { val c = ctx.applicationContext; val w = waiting(c); if (w == 0 || !c.packageManager.canRequestPackageInstalls()) return; val i = offered(c)?.takeIf { it.code == w } ?: return; fromPhone(c, i) }
    /** opened from a notification */
    fun opened(ctx: Context) {
        if (waiting(ctx) != 0) { if (Updater.state.value.info == null) Updater.lastList(ctx)?.let { Updater.adopt(ctx, it) }; Updater.go(ctx) }
        else if (Updater.state.value.step == UpdateState.Step.CONFIRM) Updater.go(ctx) else if (!Updater.state.value.working) Updater.check(ctx)
    }

    private fun wantedBy(c: Context, path: String): Pair<Updates.Info, Long>? { val s = path.split("/"); if (s.size != 5 || !path.startsWith("/cc/app/")) return null; val i = offered(c) ?: return null; return if (s[3].toIntOrNull() == i.code) s[4].toLongOrNull()?.let { i to it } else null }
    /** where to write an incoming file, and whether to add to what is there. Null if it isn't wanted */
    fun incoming(ctx: Context, path: String): Pair<File, Boolean>? {
        val c = ctx.applicationContext; val (i, from) = wantedBy(c, path) ?: return null; val f = Updates.part(i, Updater.place(c))
        if (from != 0L && from != f.length()) { f.delete(); say(c, i, "CUT", ",\"have\":0"); return null }
        if (from == 0L) f.delete()
        over = null; current = path to i; watching?.cancel(); watching = scope.launch { var last = -1; while (isActive) { val p = (f.length() * 100 / i.size).toInt().coerceAtMost(100); if (p != last) { last = p; Updater.progress(i, p); say(c, i, "PART", ",\"percent\":$p") }; delay(1000) } }
        return f to (from != 0L)
    }
    @Volatile private var current: Pair<String, Updates.Info>? = null
    /** the Stop button, wherever the file is coming from */
    fun stop(ctx: Context) { Updater.cancel(); val (path, i) = current ?: return; over = path; current = null; watching?.cancel(); Updater.failed(i, null); say(ctx.applicationContext, i, "FAIL", ",\"why\":\"Stopped on the watch\"") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); @Volatile private var watching: Job? = null
    /** the file stopped coming: whole, or cut off */
    fun arrived(ctx: Context, path: String) {
        val c = ctx.applicationContext; val (i, _) = wantedBy(c, path) ?: return; if (over == path) return; over = path; watching?.cancel(); current = null
        val awake = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cricketcoach:update").apply { acquire(60_000) }
        try {
            val whole = Updates.part(i, Updater.place(c)).length() >= i.size; val f = Updater.source.finished(i, Updater.place(c))
            if (f == null) { if (whole) { Updater.failed(i, "The file was damaged"); say(c, i, "FAIL", ",\"why\":\"The file was damaged on the way. Try again\"") } else { Updater.failed(i, null); say(c, i, "CUT", ",\"have\":${Updates.part(i, Updater.place(c)).length()}") }; return }
            if (Updater.busy()) { Updater.failed(i, "Ready. End your session, then tap Update"); say(c, i, "BUSY"); return }
            say(c, i, "INSTALLING"); Updater.install(c, i, f)
        } catch (e: Exception) { Log.w("WatchUpdate", "install", e); Updater.failed(i, "Couldn't start the install"); say(c, i, "FAIL", ",\"why\":\"The watch couldn't start the install\"") }
        finally { if (awake.isHeld) awake.release() }
    }
    private fun answered(c: Context, s: UpdateState) {
        val i = s.info ?: return
        if (s.step == UpdateState.Step.CONFIRM) { say(c, i, "CONFIRM"); if (!onScreen) note(c, "Update Cricket Coach", "Tap, then Update", Intent(c, MainActivity::class.java).putExtra("update", true)) }
        else if (s.step == UpdateState.Step.READY) say(c, i, "FAIL", ",\"why\":\"${s.problem ?: "Cancelled on the watch"}\"")
    }

    private fun note(ctx: Context, title: String, text: String, open: Intent) {
        val nm = ctx.getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel(CH, "App updates", NotificationManager.IMPORTANCE_HIGH))
        val tap = PendingIntent.getActivity(ctx, 2, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(ID, NotificationCompat.Builder(ctx, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(tap).build())
    }
    /** the phone asked: a watch app can't open itself, so this takes one tap */
    fun askedByPhone(ctx: Context) = note(ctx, "Update Cricket Coach", "Tap to update the watch", Intent(ctx, MainActivity::class.java).putExtra("update", true))
    fun done(ctx: Context) = note(ctx, "Cricket Coach updated", "Version " + Updater.installed(ctx).second + ". Tap to open", Intent(ctx, MainActivity::class.java))
}

/** runs once in the new version, straight after an update */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return; runCatching { AppIcon.tidy(c) }; WatchUpdate.tellPhone(c, fresh = true); runCatching { WatchUpdate.done(c) } }
}

/** set up here, not in a screen: the phone can start an update while the app is closed */
class WatchApp : android.app.Application() { override fun onCreate() { super.onCreate(); WatchUpdate.setUp(this) } }
