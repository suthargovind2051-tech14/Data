package com.keval.vids.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Base64
import com.keval.music.core.tv.Ask
import com.keval.music.core.tv.Doing
import com.keval.music.core.tv.Keys
import com.keval.music.core.tv.PhoneEnd
import com.keval.music.core.tv.TvEnd
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

private const val TYPE = "_duettv._tcp."

/** The keys of paired devices, kept by the app only. */
class SavedKeys(context: Context) : Keys {
    private val prefs = context.getSharedPreferences("tv_link", Context.MODE_PRIVATE)
    override val id: String = prefs.getString("id", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("id", it).apply() }
    override val name: String = (if (Build.VERSION.SDK_INT >= 25) runCatching { android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME) }.getOrNull() else null)?.ifBlank { null } ?: Build.MODEL ?: "Android"
    override fun get(id: String): ByteArray? = prefs.getString("key:$id", null)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
    override fun put(id: String, name: String, key: ByteArray) { prefs.edit().putString("key:$id", Base64.encodeToString(key, Base64.NO_WRAP)).putString("name:$id", name).apply() }
    override fun forget(id: String) { prefs.edit().remove("key:$id").remove("name:$id").apply() }
}

/** On the TV: plays what a paired phone on the same Wi-Fi sends, while the app is on the screen. */
class TvReceiver(private val app: VidsApp) {
    /** The code a new phone has to type, and that phone's name. */
    private val _code = MutableStateFlow<Pair<String, String>?>(null)
    val code: StateFlow<Pair<String, String>?> = _code.asStateFlow()
    private var end: TvEnd? = null
    private var shown: NsdManager.RegistrationListener? = null
    private var telling: Job? = null
    /** Where it listens (for tests). */
    internal val port: Int get() = end?.port ?: 0

    fun start() {
        if (end != null) return
        val e = runCatching { TvEnd(SavedKeys(app), onCode = { c, phone -> _code.value = c?.let { it to phone } }) { a -> app.scope.launch { act(a) } } }.getOrNull() ?: return
        end = e
        runCatching {
            val l = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(i: NsdServiceInfo) {}
                override fun onRegistrationFailed(i: NsdServiceInfo, error: Int) {}
                override fun onServiceUnregistered(i: NsdServiceInfo) {}
                override fun onUnregistrationFailed(i: NsdServiceInfo, error: Int) {}
            }
            app.getSystemService(NsdManager::class.java).registerService(NsdServiceInfo().apply { serviceName = SavedKeys(app).name.take(40); serviceType = TYPE; port = e.port }, NsdManager.PROTOCOL_DNS_SD, l)
            shown = l
        }
        telling = app.scope.launch {
            launch { combine(app.player.video, app.player.playing, app.player.loading, app.player.error) { _, _, _, _ -> }.collect { tell() } }
            while (true) { delay(1_000); tell() }
        }
    }

    private suspend fun tell() {
        val p = app.player; val e = end ?: return
        val d = Doing(p.video.value, p.playing.value, p.loading.value || p.buffering.value, p.exo.currentPosition.coerceAtLeast(0), p.exo.duration.coerceAtLeast(0), p.upNext.value.song, p.error.value?.takeIf { it != "retry" }.orEmpty())
        withContext(Dispatchers.IO) { e.tell(d) }
    }

    private fun act(a: Ask) {
        val p = app.player
        when (a.what) {
            Ask.PLAY -> {
                val v = a.videos[a.at]; val list = a.videos.takeIf { it.size > 1 }
                if (a.song) p.pickSong(v, list, startMs = a.ms, title = a.title) else p.pick(v, a.ms.takeIf { it > 0 }, list)
            }
            Ask.PAUSE -> p.exo.pause()
            Ask.RESUME -> if (!p.exo.isPlaying) p.toggle()
            Ask.SEEK -> p.exo.seekTo(if (p.exo.duration > 0) a.ms.coerceAtMost(p.exo.duration) else a.ms)
            Ask.NEXT -> p.next()
            Ask.PREVIOUS -> p.previous()
            Ask.STOP -> p.close()
        }
        app.scope.launch { tell() }
    }

    fun stop() {
        telling?.cancel(); telling = null
        shown?.let { l -> runCatching { app.getSystemService(NsdManager::class.java).unregisterService(l) } }; shown = null
        end?.close(); end = null; _code.value = null
    }
}

/** A TV with Duet open on it. */
data class FoundTv(val name: String, val host: String, val port: Int)

/** On the phone: finds TVs, sends them what plays, and is their remote. */
class TvRemote(private val app: VidsApp) {
    sealed interface State {
        data object Off : State
        data class Connecting(val tv: FoundTv) : State
        /** The TV shows six digits. */
        data class Code(val tv: FoundTv) : State
        data class On(val name: String) : State
        data class Failed(val why: String) : State
    }
    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _found = MutableStateFlow<List<FoundTv>>(emptyList())
    val found: StateFlow<List<FoundTv>> = _found.asStateFlow()
    private val _doing = MutableStateFlow(Doing())
    /** What the TV does; [heardAt] is when it said so. */
    val doing: StateFlow<Doing> = _doing.asStateFlow()
    @Volatile var heardAt = 0L
        private set
    private var line: PhoneEnd? = null
    private var job: Job? = null
    private var asked: CompletableDeferred<String?>? = null
    private var looking: NsdManager.DiscoveryListener? = null
    private val queue = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "to-tv").apply { isDaemon = true } }
    val on: Boolean get() = state.value is State.On

    // ---- Finding ----

    fun look() {
        if (looking != null) return
        val nsd = app.getSystemService(NsdManager::class.java) ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { looking = null }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceFound(i: NsdServiceInfo) { app.scope.launch { resolve(nsd, i) } }
            override fun onServiceLost(i: NsdServiceInfo) { _found.value = _found.value.filter { it.name != i.serviceName } }
        }
        looking = l
        runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { looking = null }
    }

    private val one = kotlinx.coroutines.sync.Mutex()
    /** Android looks up only one address at a time. */
    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, i: NsdServiceInfo) {
        one.lock()
        try {
            repeat(3) {
                val done = CompletableDeferred<NsdServiceInfo?>()
                runCatching {
                    nsd.resolveService(i, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(x: NsdServiceInfo, e: Int) { done.complete(null) }
                        override fun onServiceResolved(x: NsdServiceInfo) { done.complete(x) }
                    })
                }.onFailure { done.complete(null) }
                val r = kotlinx.coroutines.withTimeoutOrNull(6_000) { done.await() }
                val host = r?.host?.hostAddress
                if (r != null && host != null) { add(FoundTv(i.serviceName, host, r.port)); return }
                delay(400)
            }
        } finally { one.unlock() }
    }
    internal fun add(t: FoundTv) { _found.value = _found.value.filter { it.name != t.name } + t }

    fun stopLooking() { looking?.let { l -> runCatching { app.getSystemService(NsdManager::class.java).stopServiceDiscovery(l) } }; looking = null; _found.value = emptyList() }

    // ---- The line ----

    fun connect(tv: FoundTv) {
        job?.cancel(); drop()
        _state.value = State.Connecting(tv)
        job = app.scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    PhoneEnd.open(tv.host, tv.port, SavedKeys(app), code = {
                        val c = CompletableDeferred<String?>(); asked = c; _state.value = State.Code(tv)
                        runBlocking { kotlinx.coroutines.withTimeoutOrNull(110_000) { c.await() } }.also { if (it != null) _state.value = State.Connecting(tv) }
                    }, onDoing = { d -> heardAt = android.os.SystemClock.elapsedRealtime(); _doing.value = d }, onGone = { app.scope.launch { gone() } })
                }
            }
            r.onSuccess { l -> line = l; _doing.value = Doing(); _state.value = State.On(l.tvName); handOver() }
                .onFailure { e -> _state.value = if (e.message.isNullOrBlank()) State.Off else State.Failed(e.message!!) }
        }
    }

    fun typed(code: String) { asked?.complete(code); asked = null }
    fun giveUp() { asked?.complete(null); asked = null; if (!on) { job?.cancel(); _state.value = State.Off } }

    private fun gone() { if (line == null) return; drop(); _state.value = State.Failed("The connection to the TV ended.") }
    private fun drop() { line?.close(); line = null }

    /** What plays here goes on there, from the same second, with the list it's in. */
    private fun handOver() {
        val p = app.playerNow ?: return
        val v = p.video.value ?: return
        val up = p.upNext.value
        val at = up.queue.indexOfFirst { it.id == v.id }
        send(v, if (at >= 0) up.queue.drop((at - 20).coerceAtLeast(0)).take(100) else null, if (v.live) 0 else p.exo.currentPosition.coerceAtLeast(0), up.song, up.title)
        p.close()
    }

    /** Plays [v] on the TV instead of here. False when no TV is connected. */
    fun send(v: Video, list: List<Video>?, ms: Long, song: Boolean, title: String): Boolean {
        if (!on) return false
        val at = list?.indexOfFirst { it.id == v.id } ?: -1
        val all = if (list == null || at < 0) listOf(v) else list.drop((at - 50).coerceAtLeast(0)).take(150)
        _doing.value = Doing(v, loading = true, song = song); heardAt = android.os.SystemClock.elapsedRealtime()
        say(Ask(Ask.PLAY, all, all.indexOfFirst { it.id == v.id }.coerceAtLeast(0), ms, song, title))
        return true
    }

    fun toggle() { val d = doing.value; say(Ask(if (d.playing) Ask.PAUSE else Ask.RESUME)); _doing.value = d.copy(playing = !d.playing, ms = place()) ; heardAt = android.os.SystemClock.elapsedRealtime() }
    fun seek(ms: Long) { val d = doing.value; val to = ms.coerceIn(0, d.length.coerceAtLeast(0)); say(Ask(Ask.SEEK, ms = to)); _doing.value = d.copy(ms = to); heardAt = android.os.SystemClock.elapsedRealtime() }
    fun next() = say(Ask(Ask.NEXT))
    fun previous() = say(Ask(Ask.PREVIOUS))

    /** Where it is on the TV now, also between two messages. */
    fun place(): Long { val d = doing.value; return if (!d.playing) d.ms else (d.ms + android.os.SystemClock.elapsedRealtime() - heardAt).let { if (d.length > 0) it.coerceAtMost(d.length) else it } }

    private fun say(a: Ask) { val l = line ?: return; queue.execute { runCatching { l.say(a) }.onFailure { app.scope.launch { if (line === l) gone() } } } }

    /** It goes on here, and the TV stops. */
    fun bringBack() {
        val d = doing.value; val at = place()
        say(Ask(Ask.STOP)); disconnect()
        d.video?.let { v -> if (d.song) app.player.openSong(v, startMs = at) else app.player.open(v, at) }
    }

    /** The phone lets go; the TV plays on. */
    fun disconnect() { val l = line; line = null; _state.value = State.Off; if (l != null) queue.execute { l.close() } }
}
