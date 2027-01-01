package com.keval.vids.watch

import android.app.ActivityManager
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.util.Size
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.RefusedException
import com.keval.music.core.vids.Video
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.FileDone
import com.keval.music.core.watch.FileInfo
import com.keval.music.core.watch.FileStream
import com.keval.music.core.watch.ListAnswer
import com.keval.music.core.watch.ListAsk
import com.keval.music.core.watch.NamedList
import com.keval.music.core.watch.PhoneNow
import com.keval.music.core.watch.Sleep
import com.keval.music.core.watch.Stopped
import com.keval.music.core.watch.WatchLink
import com.keval.music.core.watch.WatchLists
import com.keval.vids.VidsApp
import com.keval.vids.data.LibraryData
import com.keval.vids.data.LocalSongs
import com.keval.vids.data.local
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** The way to the watch. A stand-in in tests. */
interface Wire {
    /** Watches with Duet on them; [near]: only those that can be reached now. */
    suspend fun watches(near: Boolean): List<String>
    suspend fun send(to: String, path: String, bytes: ByteArray): Boolean
    /** Leaves [bytes] for the watch, which gets them now or when it's back. */
    suspend fun put(path: String, name: String, bytes: ByteArray): Boolean
    suspend fun stream(to: String, path: String, write: (OutputStream) -> Unit): Boolean
}

class GoogleWire(private val c: Context) : Wire {
    override suspend fun watches(near: Boolean): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            Tasks.await(Wearable.getCapabilityClient(c).getCapability(WatchLink.ON_WATCH, if (near) CapabilityClient.FILTER_REACHABLE else CapabilityClient.FILTER_ALL), 5, TimeUnit.SECONDS).nodes.sortedByDescending { it.isNearby }.map { it.id }
        }.getOrDefault(emptyList())
    }
    override suspend fun send(to: String, path: String, bytes: ByteArray) = withContext(Dispatchers.IO) { runCatching { Tasks.await(Wearable.getMessageClient(c).sendMessage(to, path, bytes), 6, TimeUnit.SECONDS) }.isSuccess }
    override suspend fun put(path: String, name: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        runCatching { Tasks.await(Wearable.getDataClient(c).putDataItem(PutDataMapRequest.create(path).apply { dataMap.putAsset(name, Asset.createFromBytes(bytes)) }.asPutDataRequest().setUrgent()), 10, TimeUnit.SECONDS) }.isSuccess
    }
    override suspend fun stream(to: String, path: String, write: (OutputStream) -> Unit) = withContext(Dispatchers.IO) {
        runCatching {
            val client = Wearable.getChannelClient(c)
            val ch = Tasks.await(client.openChannel(to, path), 15, TimeUnit.SECONDS)
            Tasks.await(client.getOutputStream(ch), 15, TimeUnit.SECONDS).use(write)
        }.isSuccess
    }
}

/** The phone's end of the watch app: does what the watch asks, tells it what plays, and copies your lists and songs to it. */
class WatchSide(private val app: VidsApp, private val wire: Wire) {
    private val scope get() = app.scope
    private val audio by lazy { app.getSystemService(AudioManager::class.java) }

    /** A watch with Duet is near, so songs can be copied to it. Looked up by [look]. */
    val near = MutableStateFlow(false)
    /** Songs on their way to the watch, and what became of those before: null while it's going, true or false. */
    val copies = MutableStateFlow<Map<String, Boolean?>>(emptyMap())
    fun look() { scope.launch { near.value = wire.watches(near = true).isNotEmpty() } }

    /** Whether Android lets the sound go on: a closed app may not start by itself, and is soon stopped. */
    internal var held: () -> Boolean = {
        val me = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        me.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
    }
    private var closed = false

    // Your lists.
    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            delay(FIRST_MS)
            app.library.data.map { lists(it) }.distinctUntilChanged().debounce(CALM_MS).collect { give(it) }
        }
    }
    private var gave: WatchLists? = null
    internal suspend fun give(l: WatchLists = lists(app.library.data.value)) {
        if (l == gave || wire.watches(near = false).isEmpty()) return
        val bytes = withContext(Dispatchers.Default) { WatchLink.pack(l.copy(at = System.currentTimeMillis())) }
        if (wire.put(WatchLink.LISTS, WatchLink.LISTS_ASSET, bytes)) gave = l
    }

    internal fun lists(d: LibraryData): WatchLists {
        fun List<Video>.own() = filter { !it.local }
        return WatchLists(
            liked = WatchLink.small((d.likedSongs + d.liked.filter { d.apart.inMusic(it) }).own().distinctBy { it.id }, 200),
            recent = WatchLink.small(d.songs.own(), 100),
            later = WatchLink.small(d.later, 100),
            stopped = d.videos.filter { it.positionMs > 10_000 && (it.video.durationSec <= 0 || it.positionMs < it.video.durationSec * 950) }.take(40).map { Stopped(WatchLink.small(it.video), it.positionMs / 5_000 * 5_000) },
            playlists = d.ytPlaylists.take(60).map { NamedList(it.url, it.name, it.thumb, it.count) },
            likes = (d.likedSongs + d.liked).map { it.id }.distinct().take(1_000),
        )
    }

    // What plays.
    private var watch: String? = null
    private var until = 0L
    private var telling: Job? = null
    private var said: PhoneNow? = null
    private var saidAt = 0L

    private fun greeted(from: String) {
        if (watch != from) said = null
        watch = from; until = SystemClock.elapsedRealtime() + GREETED_MS
        if (telling?.isActive == true) return
        said = null
        telling = scope.launch { while (SystemClock.elapsedRealtime() < until) { tell(); delay(1_000) } }
    }

    /** Sends what plays when it isn't what the watch expects by now. */
    private suspend fun tell() {
        val to = watch ?: return
        val n = now(); val s = said; val at = SystemClock.elapsedRealtime()
        val expected = s?.let { it.posMs + if (it.playing) at - saidAt else 0 }
        if (s != null && s.copy(posMs = n.posMs) == n && abs(expected!! - n.posMs) < 2_000) return
        if (wire.send(to, WatchLink.NOW, WatchLink.pack(n))) { said = n; saidAt = at }
    }

    internal fun now(): PhoneNow {
        val vol = audio.getStreamVolume(AudioManager.STREAM_MUSIC); val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val p = app.playerNow ?: return PhoneNow(volume = vol, volumeMax = max, closed = closed)
        val v = p.video.value ?: return PhoneNow(volume = vol, volumeMax = max, closed = closed)
        val song = p.upNext.value.song
        val wrong = p.error.value.orEmpty()
        return PhoneNow(
            WatchLink.small(v), song, p.playing.value, (p.loading.value || p.buffering.value) && wrong.isBlank(), p.exo.currentPosition.coerceAtLeast(0), p.exo.duration.takeIf { it > 0 } ?: (v.durationSec * 1000), vol, max,
            app.library.data.value.likes(v.id), p.loop.value, p.caption.value != null,
            p.sleep.value?.let { s -> if (s.ends) Sleep.words(0, song) else Sleep.words(((s.leftMs + 59_999) / 60_000).toInt().coerceAtLeast(1), song) }.orEmpty(),
            WatchLink.small(p.upNext.value.items.let { l -> l.drop(l.indexOfFirst { it.id == v.id } + 1) }, 40),
            wrong, wrong.isNotBlank() && (wrong == RefusedException.WORDS || RefusedException.WORDS in wrong || RefusedException.means(wrong)), closed,
        )
    }

    // What the watch asks for. On the main thread.
    fun received(from: String, path: String, bytes: ByteArray) {
        when (path) {
            WatchLink.HELLO -> { closed = false; greeted(from); scope.launch { give() } }
            WatchLink.BYE -> { until = 0; telling?.cancel() }
            WatchLink.DO -> WatchLink.read<Ask>(bytes)?.let { a -> greeted(from); runCatching { act(a) }; scope.launch { delay(150); tell() } }
            WatchLink.OPEN -> WatchLink.read<ListAsk>(bytes)?.let { a -> scope.launch { wire.send(from, WatchLink.LIST, WatchLink.pack(open(a))) } }
            WatchLink.FILE_DONE -> WatchLink.read<FileDone>(bytes)?.let { d -> copies.value += d.id to d.ok }
        }
    }

    private suspend fun open(a: ListAsk): ListAnswer = withContext(Dispatchers.IO) {
        runCatching {
            if (a.id == ListAsk.SUBSCRIPTIONS) app.feeds.subscriptions().items
            else { val p = PlaylistItem(a.id, ""); (app.account.playlistFeed(p) ?: app.catalog.playlist(p.url)).items }
        }.fold({ ListAnswer(a.number, WatchLink.small(it)) }, { ListAnswer(a.number, problem = it.message.orEmpty()) })
    }

    private fun act(a: Ask) {
        val v = a.video
        when (a.what) {
            // Said by the watch about what was done there: nothing here starts for it.
            Ask.LIKED -> { if (v != null && app.library.data.value.likes(v.id) != (a.number == 1L)) app.library.toggleLiked(v, a.song); return }
            Ask.HEARD -> { if (v != null) heard(v, a); return }
            Ask.VOLUME -> { val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC); audio.setStreamVolume(AudioManager.STREAM_MUSIC, (audio.getStreamVolume(AudioManager.STREAM_MUSIC) + a.number.toInt().coerceIn(-max, max)).coerceIn(0, max), 0); return }
        }
        if (a.what == Ask.OPEN && v != null) {
            val at = a.number.takeIf { it > 0 }
            if (a.song) app.player.pickSong(v, a.list.ifEmpty { null }, title = a.title, startMs = at) else app.player.pick(v, at, a.list.takeIf { it.size > 1 })
            check(); return
        }
        val p = app.playerNow ?: return
        val now = p.video.value ?: return
        when (a.what) {
            Ask.PLAY -> { if (!p.playing.value) p.toggle(); check() }
            Ask.PAUSE -> if (p.playing.value) p.toggle() else p.exo.pause()
            Ask.NEXT -> { p.next(); check() }
            Ask.PREVIOUS -> { p.previous(); check() }
            Ask.SEEK_BY -> p.seekBy(a.number)
            Ask.LIKE -> app.library.toggleLiked(now, p.upNext.value.song)
            Ask.SHUFFLE -> p.shuffle()
            Ask.REPEAT -> p.setLoop(!p.loop.value)
            Ask.RADIO -> p.openRadio(now)
            Ask.SLEEP -> p.sleepIn(a.number.toInt().takeIf { it >= 0 })
            Ask.CAPTIONS -> p.setCaption(if (p.caption.value != null) null else p.watch.value?.captions.orEmpty().let { l -> l.firstOrNull { !it.auto && it.tag.startsWith("en") } ?: l.firstOrNull { !it.auto } ?: l.firstOrNull() })
        }
    }

    /** A stretch you played on the watch belongs in your history as if it was played here. */
    private fun heard(v: Video, a: Ask) {
        val known = app.library.data.value.history.firstOrNull { it.video.id == v.id }?.video ?: v
        app.library.watched(known, a.song)
        if (a.song) app.library.played(v) else app.library.savePosition(v.id, a.until)
        val from = a.number / 1000.0; val to = a.until / 1000.0
        if (a.song) app.account.music.viewing(v, from)?.part(from, to) else app.account.viewing(v, from)?.part(from, to)
    }

    private var checking: Job? = null
    /** Started with Duet closed, the sound may not be allowed to stay: then it stops now, and the watch says so. */
    private fun check() {
        closed = false
        checking?.cancel()
        checking = scope.launch {
            repeat(10) { delay(1_000); if (app.player.playing.value) { delay(3_000); if (app.player.playing.value && !held()) { closed = true; app.player.exo.pause(); tell() }; return@launch } }
        }
    }

    /** Copies music files of your own to the watch, one after the other. */
    fun copy(songs: List<Video>) {
        val new = songs.filter { it.local && copies.value[it.id] != true && !(it.id in copies.value && copies.value[it.id] == null) }
        copies.value += new.associate { it.id to null }
        scope.launch {
            val to = wire.watches(near = true).firstOrNull()
            for (v in new) if (to == null || !one(to, v)) copies.value += v.id to false
        }
    }
    private suspend fun one(to: String, v: Video): Boolean = withContext(Dispatchers.IO) {
        val uri = Uri.parse(LocalSongs.watch(v.id).audioUrl)
        val size = runCatching { app.contentResolver.openAssetFileDescriptor(uri, "r")!!.use { it.length } }.getOrDefault(-1L)
        val art = runCatching {
            val b = app.contentResolver.loadThumbnail(uri, Size(240, 240), null)
            java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
        }.getOrDefault(ByteArray(0))
        wire.stream(to, WatchLink.FILE + FileStream.name(v.id)) { out ->
            app.contentResolver.openInputStream(uri)!!.use { FileStream.write(FileInfo(v.id, v.title, v.channel, v.durationSec, size.coerceAtLeast(0)), art, it, out) }
        }
    }

    private companion object {
        const val FIRST_MS = 6_000L
        const val CALM_MS = 4_000L
        const val GREETED_MS = 100_000L
    }
}

/** Woken by Google's services when the watch sends something, also with Duet closed. */
class WatchService : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) {
        if (!e.path.startsWith("/duet/")) return
        android.os.Handler(mainLooper).post { (application as VidsApp).watchSide.received(e.sourceNodeId, e.path, e.data) }
    }
}
