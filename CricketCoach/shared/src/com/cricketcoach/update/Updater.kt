package com.cricketcoach.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.cricketcoach.core.Updates
import java.io.File
import java.net.HttpURLConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where an update is up to. [info] is the version on offer, once one is known. */
data class UpdateState(val step: Step = Step.NONE, val info: Updates.Info? = null, val percent: Int = 0, val problem: String? = null) {
    enum class Step { NONE, CHECKING, LATEST, READY, ALLOW, DOWNLOADING, CONFIRM, INSTALLING }
    val offered get() = info != null && step >= Step.READY
    val working get() = step == Step.DOWNLOADING || step == Step.INSTALLING
}

/** Finds, downloads and installs new versions. The same code runs on the phone and on the watch; [app] says which one this is. */
object Updater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val now = MutableStateFlow(UpdateState()); val state: StateFlow<UpdateState> = now.asStateFlow()
    @Volatile private var job: Job? = null
    @Volatile private var stop = false
    @Volatile internal var ask: Intent? = null // Android's own "Update this app?" question

    var app = "phone"
    /** true while the app must not be closed, such as during a session */
    var busy: () -> Boolean = { false }
    /** prepares the network for a big download, and says how to open a link on it */
    var network: suspend (Context) -> Updates.Opener = { Updates.Opener { it.openConnection() as HttpURLConnection } }
    var source: Updates = Updates.OFFICIAL
    /** another way to get the file than downloading it here, such as from the phone. True if it is on its way */
    var elsewhere: (Context, Updates.Info) -> Boolean = { _, _ -> false }
    /** hears every answer from Android about an install */
    var answered: (Context, UpdateState) -> Unit = { _, _ -> }

    private fun store(ctx: Context) = ctx.getSharedPreferences("update", Context.MODE_PRIVATE)
    fun installed(ctx: Context): Pair<Int, String> = ctx.packageManager.getPackageInfo(ctx.packageName, 0).let { it.longVersionCode.toInt() to (it.versionName ?: "") }
    fun lastList(ctx: Context): String? = store(ctx).getString("list", null)
    fun place(ctx: Context) = File(ctx.cacheDir, "update")
    fun switchPage(ctx: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    /** may this app install, or is there at least no switch to turn on first? */
    fun cleared(ctx: Context) = ctx.packageManager.canRequestPackageInstalls() || ctx.packageManager.resolveActivity(switchPage(ctx), 0) == null
    /** uses a list that came from the other device */
    fun adopt(ctx: Context, text: String): Updates.Info? {
        val c = ctx.applicationContext; val i = source.read(text, app)?.takeIf { it.code >= installed(c).first } ?: return null
        store(c).edit().putString("list", text).apply(); if (!now.value.working) now.value = UpdateState(UpdateState.Step.READY, i); return i
    }
    val downloading get() = job?.isActive == true
    fun progress(i: Updates.Info, percent: Int) { now.value = UpdateState(UpdateState.Step.DOWNLOADING, i, percent) }
    fun failed(i: Updates.Info, why: String?) { now.value = UpdateState(UpdateState.Step.READY, i, problem = why) }
    fun install(ctx: Context, i: Updates.Info, f: File) { now.value = UpdateState(UpdateState.Step.INSTALLING, i); hand(ctx.applicationContext, f) }
    /** what the last list said about [which] app, or null if there is nothing newer than [code] */
    fun newer(ctx: Context, which: String, code: Int): Updates.Info? = store(ctx).getString("list", null)?.let { source.read(it, which) }?.takeIf { it.code > code }

    /** looks at most every few hours, and never bothers the player when there is no internet */
    fun checkQuietly(ctx: Context) {
        val c = ctx.applicationContext
        if (now.value.step == UpdateState.Step.NONE) newer(c, app, installed(c).first)?.let { now.value = UpdateState(UpdateState.Step.READY, it) }
        val last = store(c).getLong("checked", 0); val t = System.currentTimeMillis()
        if (t - last in 0 until EVERY || job?.isActive == true) return
        check(c, quiet = true)
    }

    fun check(ctx: Context, quiet: Boolean = false): Job? {
        if (job?.isActive == true) return job
        val c = ctx.applicationContext; val before = now.value; if (!quiet) now.value = UpdateState(UpdateState.Step.CHECKING)
        return scope.launch {
            now.value = try {
                val text = source.fetchList { it.openConnection() as HttpURLConnection }
                val i = source.read(text, app) ?: throw java.io.IOException("unreadable list")
                store(c).edit().putString("list", text).putLong("checked", System.currentTimeMillis()).apply()
                if (i.code > installed(c).first) UpdateState(UpdateState.Step.READY, i) else { File(c.cacheDir, "update").deleteRecursively(); UpdateState(UpdateState.Step.LATEST) }
            } catch (e: Exception) { Log.w("Updater", "check", e); if (quiet) before else UpdateState(UpdateState.Step.NONE, problem = "Couldn't check. Is the internet on?") }
        }.also { job = it }
    }

    /** the one button: allow, download, install, whichever comes next */
    fun go(ctx: Context) {
        val c = ctx.applicationContext; val i = now.value.info ?: return
        if (job?.isActive == true) return
        ask?.let { if (now.value.step == UpdateState.Step.CONFIRM) { show(c, it); return } }
        if (busy()) { now.value = UpdateState(UpdateState.Step.READY, i, problem = "End your session first"); return }
        // asked before the download: Android may close the app when this is switched on
        if (now.value.step != UpdateState.Step.ALLOW && !c.packageManager.canRequestPackageInstalls()) {
            val set = switchPage(c)
            now.value = UpdateState(UpdateState.Step.ALLOW, i)
            if (c.packageManager.resolveActivity(set, 0) != null && runCatching { c.startActivity(set) }.isSuccess) return
            // some watches hide this switch. Android's installer then asks by itself, so carry on
        }
        if (elsewhere(c, i)) return
        stop = false; now.value = UpdateState(UpdateState.Step.DOWNLOADING, i)
        job = scope.launch {
            try {
                val f = source.download(i, File(c.cacheDir, "update"), network(c)) { p -> now.value = UpdateState(UpdateState.Step.DOWNLOADING, i, p); !stop }
                if (busy()) { now.value = UpdateState(UpdateState.Step.READY, i, problem = "Downloaded. End your session, then tap Update"); return@launch }
                now.value = UpdateState(UpdateState.Step.INSTALLING, i); hand(c, f)
            } catch (e: Updates.Stopped) { now.value = UpdateState(UpdateState.Step.READY, i) }
            catch (e: Updates.Damaged) { Log.w("Updater", "download", e); now.value = UpdateState(UpdateState.Step.READY, i, problem = "The download was damaged. Try again") }
            catch (e: java.io.IOException) { Log.w("Updater", "download", e); now.value = UpdateState(UpdateState.Step.READY, i, problem = if (c.cacheDir.usableSpace < i.size * 2) "Not enough free space" else "The connection dropped. Tap to carry on") }
            catch (e: Exception) { Log.w("Updater", "install", e); now.value = UpdateState(UpdateState.Step.READY, i, problem = "Couldn't start the install") }
        }
    }
    fun cancel() { stop = true }
    /** back from Android's settings with the switch turned on: carry on by itself */
    fun resumed(ctx: Context) { if (now.value.step == UpdateState.Step.ALLOW && ctx.packageManager.canRequestPackageInstalls()) go(ctx) }

    /** gives the finished file to Android, which checks that it is signed by the same maker before replacing the app */
    private fun hand(c: Context, f: File) {
        val pi = c.packageManager.packageInstaller; pi.mySessions.forEach { runCatching { pi.abandonSession(it.sessionId) } }
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(c.packageName); setSize(f.length()); if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
        val id = pi.createSession(p)
        pi.openSession(id).use { s ->
            s.openWrite("app", 0, f.length()).use { out -> f.inputStream().use { it.copyTo(out, 1 shl 16) }; s.fsync(out) }
            val back = PendingIntent.getBroadcast(c, id, Intent(c, InstallReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(back.intentSender)
        }
    }

    internal fun show(c: Context, i: Intent) { runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Log.w("Updater", "can't ask yet", it) } }
    internal fun result(c: Context, status: Int, question: Intent?, message: String?) {
        val i = now.value.info ?: lastList(c)?.let { source.read(it, app) }
        fun back(why: String?) { ask = null; now.value = UpdateState(if (i == null) UpdateState.Step.NONE else UpdateState.Step.READY, i, problem = why) }
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> { ask = question; if (question == null) back("Couldn't start the install") else { now.value = UpdateState(UpdateState.Step.CONFIRM, i); show(c, question) } }
            PackageInstaller.STATUS_SUCCESS -> { ask = null; now.value = UpdateState(UpdateState.Step.LATEST) }
            PackageInstaller.STATUS_FAILURE_ABORTED -> back(null)
            PackageInstaller.STATUS_FAILURE_STORAGE -> back("Not enough free space")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> back("Android blocked the install")
            else -> { Log.w("Updater", "install $status $message"); back("Android refused it. Install this version by hand") }
        }
        answered(c, now.value)
    }

    fun forgetState() { job?.cancel(); job = null; ask = null; now.value = UpdateState() } // as after a restart, for tests
    fun forget() { stop = true; job?.cancel(); job = null; ask = null; elsewhere = { _, _ -> false }; answered = { _, _ -> }; now.value = UpdateState() } // tests start clean
    private const val EVERY = 6 * 3600_000L
}

/** Android's answer about an install */
class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(c: Context, i: Intent) = if (!i.hasExtra(PackageInstaller.EXTRA_STATUS)) Unit else Updater.result(c.applicationContext, i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE), i.getParcelableExtra(Intent.EXTRA_INTENT), i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
}
