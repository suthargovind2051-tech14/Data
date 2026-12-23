package com.cricketcoach.app.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.cricketcoach.core.Json
import com.cricketcoach.core.Updates
import com.cricketcoach.update.Updater
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.net.HttpURLConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Where the watch's update is up to, as the phone knows it */
data class WatchUp(val step: Step = Step.NONE, val info: Updates.Info? = null, val percent: Int = 0, val problem: String? = null) {
    enum class Step { NONE, GETTING, ASKING, ALLOW, SENDING, INSTALLING, CONFIRM, DONE }
    val going get() = step != Step.NONE && step != Step.DONE
}

/**
 * Updates the watch from the phone. The phone downloads the watch's app, offers it, sends it when the watch says SEND, and then follows
 * what the watch reports. The watch checks the file again itself. Sending is done by Android's own watch link, not by this app's process.
 */
object WatchUpdater {
    /** the first watch version that can take its update from the phone */
    const val CAN_RECEIVE = 11
    interface Radio {
        suspend fun nodes(): List<String>
        suspend fun say(node: String, path: String, body: String)
        suspend fun file(node: String, path: String, f: File, from: Long)
        fun hangUp()
    }
    @Volatile var radio: (Context) -> Radio = { Link(it) }
    @Volatile internal var patience = 1000L // one second; shorter in tests

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val now = MutableStateFlow(WatchUp()); val state: StateFlow<WatchUp> = now.asStateFlow()
    private var job: Job? = null; private var quiet: Job? = null; private var retries = 0
    private fun store(c: Context) = c.getSharedPreferences("update", Context.MODE_PRIVATE)
    /** the version asked for, kept so that an answer still counts if Android closed the app in between */
    private fun wanted(c: Context) = store(c).getInt("watchWanted", 0)
    private fun want(c: Context, code: Int) = store(c).edit().putInt("watchWanted", code).apply()
    private fun folder(c: Context) = File(c.cacheDir, "watchupdate")
    private fun stopWith(c: Context, why: String) { quiet?.cancel(); want(c, 0); radio(c).hangUp(); now.value = WatchUp(info = now.value.info, problem = why) }
    /** nothing heard for this long means the watch is gone */
    private fun expectWord(c: Context, seconds: Int, why: String) { quiet?.cancel(); quiet = scope.launch { delay(seconds * patience); stopWith(c, why) } }

    /** @param again send the newest version even if the watch already has it */
    fun go(ctx: Context, watchCode: Int, again: Boolean = false) {
        val c = ctx.applicationContext; if (now.value.going) return
        val text = Updater.lastList(c); val i = Updater.newer(c, "watch", if (again) 0 else watchCode)
        if (text == null || i == null) { now.value = WatchUp(problem = "Tap Check for updates first"); return }
        retries = 0; now.value = WatchUp(WatchUp.Step.GETTING, i); want(c, i.code)
        job = scope.launch {
            try {
                val r = radio(c); if (r.nodes().isEmpty()) return@launch stopWith(c, "Watch not connected")
                Updater.source.download(i, folder(c), { it.openConnection() as HttpURLConnection }) { p -> now.value = WatchUp(WatchUp.Step.GETTING, i, p); wanted(c) == i.code }
                now.value = WatchUp(WatchUp.Step.ASKING, i); expectWord(c, 25, "Your watch didn't answer. Open Cricket Coach on it, then try again")
                r.nodes().forEach { r.say(it, "/cc/offer", text) }
            } catch (e: Updates.Stopped) { now.value = WatchUp() }
            catch (e: Exception) { Log.w("WatchUpdater", "go", e); stopWith(c, if (e is Updates.Damaged) "The download was damaged. Try again" else "The connection dropped. Try again") }
        }
    }
    fun stop(ctx: Context) { val c = ctx.applicationContext; quiet?.cancel(); want(c, 0); radio(c).hangUp(); now.value = WatchUp() }
    fun dismiss() { if (!now.value.going) now.value = WatchUp() }

    /** what the watch says about the update */
    fun heard(ctx: Context, node: String, body: String) {
        val c = ctx.applicationContext; val o = Json.parse(body); val code = o.num("code", 0.0).toInt(); if (code == 0 || code != wanted(c)) return
        val i = now.value.info?.takeIf { it.code == code } ?: Updater.newer(c, "watch", code - 1) ?: return
        val gone = "Lost the watch. Keep it close and try again"
        when (o.str("step", "")) {
            "SEND" -> if (now.value.step != WatchUp.Step.SENDING) send(c, node, i, o.num("have", 0.0).toLong())
            "PART" -> { val p = o.num("percent", 0.0).toInt().coerceIn(0, 100); if (p > now.value.percent) retries = 0; now.value = WatchUp(WatchUp.Step.SENDING, i, p); expectWord(c, 180, gone) }
            "CUT" -> if (retries++ < 5) send(c, node, i, o.num("have", 0.0).toLong()) else stopWith(c, gone)
            "ALLOW" -> { quiet?.cancel(); now.value = WatchUp(WatchUp.Step.ALLOW, i) }
            "CONFIRM" -> { quiet?.cancel(); now.value = WatchUp(WatchUp.Step.CONFIRM, i) }
            "INSTALLING" -> { now.value = WatchUp(WatchUp.Step.INSTALLING, i, 100); expectWord(c, 180, "No word from the watch. Open the app on it to see its version") }
            "BUSY" -> stopWith(c, "End the session on your watch first")
            "FAIL" -> stopWith(c, o.str("why", "").ifBlank { "The watch couldn't install it" })
        }
    }
    /** the watch says which version it runs. [fresh]: it has just been installed */
    fun version(ctx: Context, code: Int, fresh: Boolean) {
        val c = ctx.applicationContext; val w = wanted(c); if (w == 0 || code < w || !fresh) return
        quiet?.cancel(); want(c, 0); now.value = WatchUp(WatchUp.Step.DONE, now.value.info ?: Updater.newer(c, "watch", w - 1)); folder(c).deleteRecursively()
    }

    private fun send(c: Context, node: String, i: Updates.Info, from: Long) {
        now.value = WatchUp(WatchUp.Step.SENDING, i, (from * 100 / i.size).toInt()); expectWord(c, 180, "Lost the watch. Keep it close and try again")
        scope.launch {
            try { val f = Updater.source.finished(i, folder(c)) ?: return@launch stopWith(c, "Try again"); radio(c).file(node, "/cc/app/${i.code}/$from", f, from) }
            catch (e: Exception) { Log.w("WatchUpdater", "send", e); stopWith(c, "Couldn't reach the watch. Try again") }
        }
    }
    internal fun lostMemory() { now.value = WatchUp() } // as after a restart, for tests
    internal fun forget(c: Context) { job?.cancel(); quiet?.cancel(); want(c, 0); folder(c).deleteRecursively(); now.value = WatchUp() }

    private class Link(private val c: Context) : Radio {
        override suspend fun nodes() = Wearable.getNodeClient(c).connectedNodes.await().sortedByDescending { it.isNearby }.map { it.id }
        override suspend fun say(node: String, path: String, body: String) { Wearable.getMessageClient(c).sendMessage(node, path, body.toByteArray()).await() }
        override suspend fun file(node: String, path: String, f: File, from: Long) {
            val cc = Wearable.getChannelClient(c); hangUp(); val ch: ChannelClient.Channel = cc.openChannel(node, path).await() ?: throw java.io.IOException("no channel")
            open = ch; cc.sendFile(ch, Uri.fromFile(f), from, -1).await()
        }
        override fun hangUp() { open?.let { runCatching { Wearable.getChannelClient(c).close(it) } }; open = null }
    }
    @Volatile private var open: ChannelClient.Channel? = null
}
