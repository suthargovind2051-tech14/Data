package com.keval.vids.wear

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import com.keval.music.core.tv.Ask
import com.keval.music.core.tv.Doing
import com.keval.music.core.tv.Keys
import com.keval.music.core.tv.PhoneEnd
import com.keval.music.core.vids.Video
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A TV with Duet open on it. */
data class FoundTv(val name: String, val host: String, val port: Int)

/** The keys of the TVs this watch was paired with, kept by the app only. */
private class TvKeys(c: Context) : Keys {
    private val prefs = c.getSharedPreferences("tv_link", Context.MODE_PRIVATE)
    override val id: String = prefs.getString("id", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }
    override val name: String = Build.MODEL?.let { "Watch $it" } ?: "Watch"
    override fun get(id: String): ByteArray? = prefs.getString("key:$id", null)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
    override fun put(id: String, name: String, key: ByteArray) { prefs.edit().putString("key:$id", Base64.encodeToString(key, Base64.NO_WRAP)).apply() }
    override fun forget(id: String) { prefs.edit().remove("key:$id").apply() }
}

/**
 * Play on TV from the wrist. The watch talks to the TV itself over Wi-Fi, in the same way as the
 * phone app does, so the phone isn't needed for it.
 */
class Tv(private val context: Context, private val scope: CoroutineScope, private val around: Around) {
    sealed interface State {
        data object Off : State
        data class Connecting(val tv: FoundTv) : State
        /** The TV shows six digits. */
        data class Code(val tv: FoundTv) : State
        data class On(val tv: FoundTv) : State
        data class Failed(val why: String) : State
    }
    val state = MutableStateFlow<State>(State.Off)
    val found = MutableStateFlow<List<FoundTv>>(emptyList())
    private val _doing = MutableStateFlow(Doing())
    /** What the TV does; [heardAt] is when it said so. */
    val doing: StateFlow<Doing> = _doing
    @Volatile var heardAt = 0L
        private set
    /** The TV used last, by its name on the network. */
    var last: String?
        get() = prefs.getString("last", null)
        private set(v) { prefs.edit().putString("last", v).apply() }
    private val prefs by lazy { context.getSharedPreferences("tv_link", Context.MODE_PRIVATE) }
    val on: Boolean get() = state.value is State.On
    private var line: PhoneEnd? = null
    private var job: Job? = null
    private var asked: CompletableDeferred<String?>? = null
    private val queue = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "to-tv").apply { isDaemon = true } }

    // Finding.
    private var looking: Job? = null
    private var listener: NsdManager.DiscoveryListener? = null
    private val one = Mutex()

    fun look() {
        if (looking != null) return
        looking = scope.launch {
            around.wifi()
            val nsd = context.getSystemService(NsdManager::class.java) ?: return@launch
            val l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(t: String) {}
                override fun onDiscoveryStopped(t: String) {}
                override fun onStartDiscoveryFailed(t: String, e: Int) {}
                override fun onStopDiscoveryFailed(t: String, e: Int) {}
                override fun onServiceFound(i: NsdServiceInfo) { scope.launch { resolve(nsd, i) } }
                override fun onServiceLost(i: NsdServiceInfo) { found.value = found.value.filter { it.name != i.serviceName } }
            }
            listener = l
            runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
        }
    }

    /** Android looks up only one address at a time. */
    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, i: NsdServiceInfo) = one.withLock {
        repeat(3) {
            val done = CompletableDeferred<NsdServiceInfo?>()
            runCatching {
                nsd.resolveService(i, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(x: NsdServiceInfo, e: Int) { done.complete(null) }
                    override fun onServiceResolved(x: NsdServiceInfo) { done.complete(x) }
                })
            }.onFailure { done.complete(null) }
            val r = withTimeoutOrNull(6_000) { done.await() }
            val host = r?.host?.hostAddress
            if (r != null && host != null) { add(FoundTv(i.serviceName, host, r.port)); return@withLock }
            delay(400)
        }
    }
    internal fun add(t: FoundTv) { found.value = found.value.filter { it.name != t.name } + t }

    /** The page with the TVs was left. */
    fun stopLooking() {
        looking?.cancel(); looking = null
        listener?.let { l -> runCatching { context.getSystemService(NsdManager::class.java).stopServiceDiscovery(l) } }; listener = null
        found.value = emptyList()
        if (!on) { giveUp(); around.releaseWifi() }
    }

    // The line.
    /** [then] runs once the TV is there. */
    fun connect(tv: FoundTv, failed: () -> Unit = {}, then: () -> Unit) {
        job?.cancel(); drop()
        state.value = State.Connecting(tv)
        job = scope.launch {
            around.wifi()
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    PhoneEnd.open(tv.host, tv.port, TvKeys(context), code = {
                        val c = CompletableDeferred<String?>(); asked = c; state.value = State.Code(tv)
                        runBlocking { withTimeoutOrNull(110_000) { c.await() } }.also { if (it != null) state.value = State.Connecting(tv) }
                    }, onDoing = { d -> heardAt = SystemClock.elapsedRealtime(); _doing.value = d }, onGone = { scope.launch { gone() } })
                }
            }
            r.onSuccess { l -> line = l; last = tv.name; state.value = State.On(tv.copy(name = l.tvName)); then() }
                .onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e; failed(); state.value = if (e.message.isNullOrBlank()) State.Off else State.Failed(e.message!!) }
        }
    }
    fun typed(code: String) { asked?.complete(code); asked = null }
    fun giveUp() { asked?.complete(null); asked = null; if (!on) { job?.cancel(); state.value = State.Off } }

    /** The TV that was lost, while its line may come back: with the wrist down the watch sleeps, and the TV lets go. */
    private var lost: FoundTv? = null
    private fun gone() {
        if (line == null) return
        val was = (state.value as? State.On)?.tv
        drop(); lost = was
        state.value = State.Failed("The connection to the TV ended.")
        if (was != null) again()
    }
    /** Back to the TV it was on, without a word: the key is known. True when there is one to go back to. */
    fun again(): Boolean { val t = lost ?: return false; lost = null; connect(t, failed = { lost = t }) {}; return true }
    private fun drop() { line?.close(); line = null }

    fun play(v: Video, list: List<Video>, ms: Long, song: Boolean, title: String) {
        val all = list.filter { !it.own }.ifEmpty { listOf(v) }.take(150)
        _doing.value = Doing(v, loading = true, ms = ms, length = v.durationSec * 1000, song = song); heardAt = SystemClock.elapsedRealtime()
        say(Ask(Ask.PLAY, all, all.indexOfFirst { it.id == v.id }.coerceAtLeast(0), ms, song, title))
    }
    fun toggle() { val d = doing.value; val at = place(); say(Ask(if (d.playing) Ask.PAUSE else Ask.RESUME)); _doing.value = d.copy(playing = !d.playing, ms = at); heardAt = SystemClock.elapsedRealtime() }
    fun seekBy(ms: Long) { val d = doing.value; val to = (place() + ms).coerceIn(0, d.length.coerceAtLeast(0)); say(Ask(Ask.SEEK, ms = to)); _doing.value = d.copy(ms = to); heardAt = SystemClock.elapsedRealtime() }
    fun next() = say(Ask(Ask.NEXT))
    fun previous() = say(Ask(Ask.PREVIOUS))
    fun place(): Long { val d = doing.value; return if (!d.playing) d.ms else (d.ms + SystemClock.elapsedRealtime() - heardAt).let { if (d.length > 0) it.coerceAtMost(d.length) else it } }
    private fun say(a: Ask) { val l = line ?: return; queue.execute { runCatching { l.say(a) }.onFailure { scope.launch { if (line === l) gone() } } } }

    /** The watch lets go. [stop]: the TV stops too, because it goes on elsewhere. */
    fun leave(stop: Boolean) {
        val l = line; line = null; lost = null; state.value = State.Off
        if (l != null) queue.execute { if (stop) runCatching { l.say(Ask(Ask.STOP)) }; l.close() }
        around.releaseWifi()
    }

    private companion object { const val TYPE = "_duettv._tcp." }
}
