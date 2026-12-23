package com.cricketcoach.app.video

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.cricketcoach.app.data.Prefs
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Json
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking

/** what the filming screen shows */
data class FilmView(val cam: Recorder.State = Recorder.State(Recorder.State.Step.OFF), val saved: Int = 0, val bytes: Long = 0, val last: BallEvent? = null, val lastSaved: Boolean? = null, val watch: Boolean = false, val offBy: Long = -1, val full: Boolean = false)

/** one filming screen at work: listens to the watch, keeps the clocks together, and saves each ball */
class Film(ctx: Context, private val store: ClipStore, private val limitMb: Int, private val save: (id: String, hitMs: Long, around: Around, out: java.io.File, done: (Clip?) -> Unit) -> Unit) {
    private val app = ctx.applicationContext; private val clock = ClockSync(); private val main = Handler(Looper.getMainLooper()); private val done = HashSet<String>(); private val v = MutableStateFlow(FilmView(bytes = store.bytes())); val view: StateFlow<FilmView> = v
    @Volatile var lastBallAt = SystemClock.elapsedRealtime(); private set
    private val ears = MessageClient.OnMessageReceivedListener { m -> heard(m.path, String(m.data)) }

    fun open() { now = this; runCatching { Wearable.getMessageClient(app).addListener(ears) }; repeat(6) { main.postDelayed(::ask, it * 500L) }; main.postDelayed(::keepAsking, 20_000) }
    fun close() { if (now === this) now = null; main.removeCallbacksAndMessages(null); runCatching { Wearable.getMessageClient(app).removeListener(ears) } }
    fun camera(s: Recorder.State) = v.update { it.copy(cam = s) }
    private fun keepAsking() { ask(); main.postDelayed(::keepAsking, 20_000) }
    /** "what time is it?" */
    private fun ask() { runCatching { Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener { l -> v.update { it.copy(watch = l.isNotEmpty()) }; l.forEach { n -> Wearable.getMessageClient(app).sendMessage(n.id, "/cc/ping", "{\"t\":${SystemClock.elapsedRealtime()}}".toByteArray()) } } } }

    fun heard(path: String, body: String) { val at = SystemClock.elapsedRealtime(); runCatching { when (path) {
        "/cc/pong" -> { val o = Json.parse(body); clock.answer(o.num("t", 0.0).toLong(), at, o.num("watch", 0.0).toLong()); v.update { it.copy(watch = true, offBy = clock.offBy) } }
        "/cc/event" -> ball(BallEvent.fromJson(body))
    } } }

    private fun ball(e: BallEvent) {
        synchronized(done) { if (!done.add(e.id)) return }; lastBallAt = SystemClock.elapsedRealtime(); v.update { it.copy(last = e, lastSaved = null) }
        val hit = clock.toPhone(if (e.keyMs > 0) e.keyMs else e.timeMs - 700, System.currentTimeMillis() - SystemClock.elapsedRealtime())
        save(e.id, hit, if (e.kind == BallEvent.Kind.BOWL) Around.BOWL else Around.BAT, store.draft(e.id)) { c -> val ok = c != null && store.add(c, limitMb)
            v.update { it.copy(saved = it.saved + if (ok) 1 else 0, bytes = store.bytes(), lastSaved = if (it.last?.id == e.id) ok else it.lastSaved, full = c != null && !ok) }; if (ok) changes.update { it + 1 } }
    }
    companion object {
        /** the filming screen that is open, if any */
        @Volatile var now: Film? = null; private set
        /** goes up when a clip comes or goes, so open screens look again */
        val changes = MutableStateFlow(0)
        fun tidy(ctx: Context, gone: Set<String>) = runBlocking { val p = Prefs(ctx).profile.first(); ClipStore.of(ctx).tidy(p.videoMb, gone) }
    }
}
