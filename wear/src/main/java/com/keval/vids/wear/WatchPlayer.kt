package com.keval.vids.wear

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.keval.music.core.VideoSource
import com.keval.music.core.vids.MusicCatalog
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.RefusedException
import com.keval.music.core.vids.UpNext
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.vids.Watch
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.Cue
import com.keval.music.core.watch.Vtt
import com.keval.music.core.watch.WatchLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Why something doesn't play. */
enum class Stop { NO_NET, REFUSED, FAILED, ONLY_PHONE }

/** What the watch itself plays. */
data class Here(
    val up: UpNext = UpNext(),
    val playing: Boolean = false,
    val loading: Boolean = false,
    /** Where it was at [atMs] of the watch's running clock. */
    val posMs: Long = 0,
    val atMs: Long = 0,
    val durMs: Long = 0,
    val repeat: Boolean = false,
    val shuffled: Boolean = false,
    /** Minutes, 0 when this one ends, null not at all. */
    val sleep: Int? = null,
    val captions: Boolean = false,
    val hasCaptions: Boolean = false,
    val cues: List<Cue> = emptyList(),
    /** How wide the picture is for its height. */
    val shape: Float = 16 / 9f,
    /** The picture has really come up, not only the sound. */
    val pictured: Boolean = false,
    val stop: Stop? = null,
    /** What went wrong, in a word or two that can be passed on, or blank. */
    val why: String = "",
) {
    val video: Video? get() = up.current
    val song: Boolean get() = up.song
}

/** Plays songs, videos and your own files on the watch, on its earbuds or its speaker. */
class WatchPlayer(
    private val context: Context,
    private val catalog: VideoCatalog,
    private val music: MusicCatalog,
    private val store: Store,
    private val around: Around,
    private val scope: CoroutineScope,
    private val words: (String) -> String,
) {
    private val _state = MutableStateFlow(Here())
    val state: StateFlow<Here> = _state.asStateFlow()
    private val sources = Streams.factory(context)
    private val made = lazy { Streams.player(context).also { it.addListener(Ears()) } }
    val exo: ExoPlayer by made
    /** What the watch's own media controls and your earbuds' buttons reach. */
    val session: Player by lazy { Buttons(exo) }
    private var controller: ListenableFuture<MediaController>? = null
    /** Tells the phone what was played here, for your history. */
    var heard: (Ask) -> Unit = {}

    private var job: Job? = null
    private var growing: Job? = null
    private var watch: Watch? = null
    /** The links of the next one, asked for shortly before it's its turn. */
    private var ready: Pair<String, Watch>? = null
    private var readying: Job? = null
    /** How often fresh links were asked for this one, because the ones before didn't work. */
    private var tries = 0
    /** The picture size that this watch couldn't show; smaller ones may. */
    private var below = Int.MAX_VALUE
    private var height = 0
    private var seen = true
    private var passed = 0
    /** The list as it was before it was shuffled. */
    private var order: List<Video> = emptyList()

    fun open(v: Video, queue: List<Video>? = null, title: String = "", song: Boolean = true, startMs: Long? = null) {
        leave()
        order = queue.orEmpty()
        val up = UpNext().open(v, queue, "", title).let { if (song) it.inMix(queue.orEmpty(), title, MusicCatalog.RADIO + v.id) else it }
        _state.update { it.copy(up = up, shuffled = false) }
        passed = 0
        start(v, startMs)
    }

    /** Goes to [v], which is in the list already. */
    private fun step(v: Video) {
        leave()
        _state.update { it.copy(up = it.up.open(v)) }
        start(v, null)
    }

    private fun start(v: Video, startMs: Long?, again: Boolean = false) {
        if (!again) { tries = 0; below = Int.MAX_VALUE }
        job?.cancel(); readying?.cancel()
        watch = null
        exo.stop(); exo.clearMediaItems()
        val song = _state.value.song
        _state.update { it.copy(playing = false, loading = true, stop = null, why = "", pictured = false, posMs = startMs ?: 0, atMs = SystemClock.elapsedRealtime(), durMs = v.durationSec * 1000, cues = emptyList(), hasCaptions = false) }
        job = scope.launch {
            try {
                // The last try goes over whatever connection there is, in case Wi-Fi itself is the trouble.
                if (song || v.own || tries > 1) around.releaseWifi() else around.wifi()
                val w = ready?.takeIf { it.first == v.id }?.second ?: withContext(Dispatchers.IO) { find(v) }
                ready = null
                val full = v.copy(title = v.title.ifBlank { w.video.title }, channel = v.channel.ifBlank { w.video.channel }, durationSec = if (v.durationSec > 0) v.durationSec else w.video.durationSec)
                watch = w
                _state.update { it.copy(up = it.up.fill(full), hasCaptions = w.captions.isNotEmpty() && !song) }
                val at = startMs ?: if (song) 0 else store.place(v.id)
                exo.repeatMode = if (_state.value.repeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                if (!song) height = Streams.picture(w, below)?.height ?: 0
                exo.setMediaSource(Streams.source(sources, full, w, song, below), at)
                exo.prepare()
                exo.playWhenReady = true
                if (!song) watchForPicture(v)
                if (!v.own) store.played(WatchLink.small(full), song)
                keepPlace()
                hold()
                if (_state.value.captions) loadWords()
                grow()
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { failed(e) }
        }
    }

    private fun find(v: Video): Watch {
        if (v.own) {
            if (!store.has(v.id)) throw OnlyPhone()
            return Watch(v, "", -1, -1, emptyList(), emptyList(), emptyList(), Uri.fromFile(store.sound(v.id)).toString(), "", 0, "", emptyList(), 0)
        }
        // Two requests instead of seven where that will do: YouTube counts them.
        // Once those didn't work, the way the phone app plays its videos.
        if (tries > 0) return catalog.watch(v.id)
        return try { catalog.links(v.id) } catch (e: Exception) { if (RefusedException.means(e) || !around.online.value) throw e; catalog.watch(v.id) }
    }
    private class OnlyPhone : Exception()

    private fun failed(e: Throwable) {
        val why = when {
            e is OnlyPhone -> Stop.ONLY_PHONE
            RefusedException.means(e) -> Stop.REFUSED
            !around.online.value || generateSequence(e) { it.cause }.take(6).any { it is java.net.UnknownHostException || it is java.net.ConnectException } -> Stop.NO_NET
            else -> Stop.FAILED
        }
        // One that can't be played makes way for the next, but only once or twice: more would only be more requests.
        val next = _state.value.up.next()
        // A video you picked says what's wrong instead of turning into another one.
        if (why == Stop.FAILED && _state.value.song && passed < 2 && next != null) { passed++; step(next); return }
        _state.update { it.copy(loading = false, playing = false, stop = why, why = reason(e), posMs = now(), atMs = SystemClock.elapsedRealtime()) }
        around.releaseWifi()
    }

    /** Short enough for a watch, and enough to find out what happened. */
    private fun reason(e: Throwable): String {
        val all = generateSequence(e) { it.cause }.take(6).toList()
        all.firstNotNullOfOrNull { (it as? HttpDataSource.InvalidResponseCodeException)?.responseCode }?.let { return "YouTube answered $it" }
        if (e is NoPicture) return "Sound but no picture"
        (e as? PlaybackException)?.let { return "Player code ${it.errorCode}" }
        return all.last().let { it.message?.take(60) ?: it.javaClass.simpleName }
    }
    private class NoPicture : Exception()

    private var looking: Job? = null
    /** Sound alone isn't a video: when no picture comes, a smaller one is tried, and then it says so. */
    private fun watchForPicture(v: Video) {
        looking?.cancel()
        looking = scope.launch {
            var waited = 0L
            while (!_state.value.pictured && waited < PICTURE_MS) { delay(500); if (exo.isPlaying && seen) waited += 500 }
            if (!_state.value.pictured && _state.value.video?.id == v.id && !_state.value.song) smaller(v, NoPicture())
        }
    }
    private fun smaller(v: Video, e: Throwable) {
        val at = now()
        if (tries >= MOST_TRIES || height == 0) { exo.stop(); failed(e); return }
        tries++; below = height
        start(v, at, again = true)
    }

    /** Where it is now. */
    fun now(): Long = if (watch != null && made.isInitialized() && exo.playbackState != Player.STATE_IDLE) exo.currentPosition else _state.value.posMs

    fun play() {
        val s = _state.value
        val v = s.video ?: return
        if (s.stop != null || watch == null || exo.playbackState == Player.STATE_IDLE) { start(v, s.posMs); return }
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
        hold(); exo.play()
    }
    fun pause() { if (_state.value.loading && watch == null) { job?.cancel(); _state.update { it.copy(loading = false) } } else if (made.isInitialized()) exo.pause() }

    fun next() {
        val up = _state.value.up
        up.next()?.let { passed = 0; step(it); return }
        if (up.song) { grow(true); return }
        // A video by itself: what YouTube suggests after it.
        val v = up.current ?: return
        if (growing?.isActive == true) return
        _state.update { it.copy(loading = true) }
        growing = scope.launch {
            val l = withContext(Dispatchers.IO) { runCatching { catalog.related(v.id) } }.getOrDefault(emptyList())
            if (_state.value.video?.id != v.id) return@launch
            _state.update { it.copy(up = it.up.suggest(l), loading = false) }
            _state.value.up.next()?.let(::step)
        }
    }
    fun previous() {
        val before = _state.value.up.previous()
        if (before != null && now() < 3_000) step(before) else { exo.seekTo(0); mark() }
    }
    fun pick(v: Video) { passed = 0; if (_state.value.video?.id == v.id) play() else step(v) }

    fun seekBy(ms: Long) {
        val d = exo.duration.takeIf { it > 0 } ?: return
        exo.seekTo((exo.currentPosition + ms).coerceIn(0, d)); mark()
    }

    /** To [ms] in it; before it's loaded it will begin there. */
    fun seekTo(ms: Long) {
        val d = if (made.isInitialized()) exo.duration.takeIf { it > 0 && watch != null && exo.playbackState != Player.STATE_IDLE } else null
        if (d == null) _state.update { it.copy(posMs = ms, atMs = SystemClock.elapsedRealtime()) } else { exo.seekTo(ms.coerceIn(0, d)); mark() }
    }

    fun repeat(on: Boolean) { exo.repeatMode = if (on) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF; _state.update { it.copy(repeat = on) } }

    fun shuffle(on: Boolean) = _state.update { s ->
        if (on) return@update s.copy(shuffled = true, up = s.up.shuffled())
        val at = order.withIndex().associate { (i, v) -> v.id to i }
        val left = s.up.left.map { it.id }.toSet()
        s.copy(shuffled = false, up = s.up.copy(queue = s.up.queue.filter { it.id !in left } + s.up.left.sortedBy { at[it.id] ?: Int.MAX_VALUE }))
    }

    /** The radio of what plays, from where it is. */
    fun radio() {
        val v = _state.value.video ?: return
        _state.update { it.copy(up = UpNext().open(v).inMix(emptyList(), "", MusicCatalog.RADIO + v.id)) }
        order = emptyList(); grow(false)
    }

    /** More of the radio when the list is nearly over. [go]: and on to it at once. */
    private fun grow(go: Boolean = false) {
        val up = _state.value.up
        val last = up.queue.lastOrNull() ?: up.current ?: return
        if (!up.song || last.own || up.current?.own == true || up.left.size > 1) return
        if (growing?.isActive == true) return
        growing = scope.launch {
            val more = withContext(Dispatchers.IO) { runCatching { music.radio(last.id) } }.getOrDefault(emptyList())
            if (_state.value.up.mix != up.mix || more.isEmpty()) return@launch
            _state.update { it.copy(up = it.up.inMix(more, it.up.title, it.up.mix)) }
            if (go || exo.playbackState == Player.STATE_ENDED && watch != null) _state.value.up.next()?.let(::step)
        }
    }

    // Captions.
    fun captions(on: Boolean) { _state.update { it.copy(captions = on, cues = emptyList()) }; if (on) loadWords() }
    private fun loadWords() {
        val v = _state.value.video ?: return
        val c = watch?.captions.orEmpty().let { l -> l.firstOrNull { !it.auto && it.tag.startsWith("en") } ?: l.firstOrNull { !it.auto } ?: l.firstOrNull() } ?: return
        scope.launch {
            val l = withContext(Dispatchers.IO) { runCatching { Vtt.read(words(c.url)) } }.getOrDefault(emptyList())
            if (_state.value.video?.id == v.id && _state.value.captions) _state.update { it.copy(cues = l) }
        }
    }

    // The sleep timer.
    private var sleeping: Job? = null
    fun sleep(minutes: Int?) {
        sleeping?.cancel(); exo.volume = 1f
        _state.update { it.copy(sleep = minutes) }
        if (minutes == 0) repeat(false)
        if (minutes == null || minutes == 0) return
        sleeping = scope.launch {
            delay(minutes * 60_000L - FADE_MS)
            for (i in 20 downTo 1) { exo.volume = i / 20f; delay(FADE_MS / 20) }
            exo.pause(); exo.volume = 1f
            _state.update { it.copy(sleep = null) }
        }
    }

    /** Only the sound, while nobody sees the picture. */
    fun picture(seen: Boolean) {
        this.seen = seen
        if (!made.isInitialized()) return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !seen).build()
    }

    private fun mark() = _state.update { it.copy(posMs = now(), atMs = SystemClock.elapsedRealtime(), durMs = exo.duration.takeIf { d -> d > 0 } ?: it.durMs) }

    /** This one gives way to another: what was heard of it is told, and a video's place kept. */
    private fun leave() { tell(); keepPlace() }
    private fun keepPlace() {
        val s = _state.value
        val v = s.video ?: return
        if (watch == null) return
        if (s.song) store.last(LastSong(WatchLink.small(v), WatchLink.small(listOf(v) + s.up.left), s.up.title, now(), s.durMs))
        else if (!v.own && !v.live) {
            store.stopped(WatchLink.small(v), now(), s.durMs)
            store.film(LastSong(WatchLink.small(v), WatchLink.small(listOf(v) + s.up.left), s.up.title, now(), s.durMs))
        }
    }

    private var from = -1L
    private fun tell(to: Long = now()) {
        val v = _state.value.video
        if (from >= 0 && to - from >= LEAST_MS && v != null && !v.own) heard(Ask(Ask.HEARD, WatchLink.small(v), song = _state.value.song, number = from, until = to))
        from = -1
    }

    /** Keeps playing with the app closed, with Android's own media controls. */
    private fun hold() {
        if (controller == null) controller = runCatching { MediaController.Builder(context, SessionToken(context, ComponentName(context, PlayService::class.java))).buildAsync() }.getOrNull()
    }
    fun release() {
        looking?.cancel(); leave(); job?.cancel(); sleeping?.cancel(); around.releaseWifi()
        controller?.let { MediaController.releaseFuture(it) }; controller = null
        if (made.isInitialized()) exo.stop()
        watch = null
        _state.update { it.copy(playing = false, loading = false, sleep = null) }
    }

    private inner class Ears : Player.Listener {
        private var near: Job? = null
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) { from = exo.currentPosition; passed = 0 } else if (exo.playbackState != Player.STATE_ENDED) tell()
            near?.cancel()
            // The one before stops while the next is still being fetched: that one's state stands already.
            if (watch == null) return
            _state.update { it.copy(playing = isPlaying, loading = !isPlaying && exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING, stop = if (isPlaying) null else it.stop) }
            mark()
            if (!isPlaying) keepPlace()
            if (isPlaying) near = scope.launch { while (true) { delay(5_000); if (exo.duration - exo.currentPosition in 1..20_000) prepareNext() } }
        }
        override fun onPlaybackStateChanged(state: Int) {
            if (watch == null) return
            _state.update { it.copy(loading = state == Player.STATE_BUFFERING && exo.playWhenReady) }
            mark()
            if (state != Player.STATE_ENDED) return
            tell(exo.duration); keepPlace()
            if (_state.value.sleep == 0) { _state.update { it.copy(sleep = null) }; return }
            _state.value.up.next()?.let(::step) ?: grow(true)
        }
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (from >= 0 && watch != null) { tell(old.positionMs); if (exo.isPlaying) from = new.positionMs }
            mark()
        }
        override fun onVideoSizeChanged(s: VideoSize) { if (s.width > 0 && s.height > 0) _state.update { it.copy(shape = s.width * s.pixelWidthHeightRatio / s.height) } }
        override fun onRenderedFirstFrame() { if (watch != null) _state.update { it.copy(pictured = true) } }
        override fun onPlayerError(e: PlaybackException) {
            val v = _state.value.video ?: return
            val at = exo.currentPosition
            _state.update { it.copy(posMs = at) }
            // A link that doesn't work, for instance because the watch changed networks: fresh ones, twice at most.
            if (Patient.stale(e.cause) && tries < MOST_TRIES) { tries++; ready = null; start(v, at, again = true); return }
            // The watch can't show this picture: a smaller one.
            if (e.errorCode in 4_000..4_999 && !_state.value.song && !v.own) { smaller(v, e); return }
            failed(e)
        }
    }

    private fun prepareNext() {
        val v = _state.value.up.next() ?: return
        if (ready?.first == v.id || readying?.isActive == true || v.own || _state.value.repeat || _state.value.sleep == 0) return
        readying = scope.launch { withContext(Dispatchers.IO) { runCatching { find(v) } }.onSuccess { ready = v.id to it }.onFailure { delay(30_000) } }
    }

    /** Next and previous go through the list here, which the player itself doesn't know. */
    private inner class Buttons(p: Player) : ForwardingPlayer(p) {
        private val more = listOf(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        override fun getAvailableCommands() = super.getAvailableCommands().buildUpon().apply { more.forEach { add(it) } }.build()
        override fun isCommandAvailable(c: Int) = c in more || super.isCommandAvailable(c)
        override fun hasNextMediaItem() = true
        override fun hasPreviousMediaItem() = true
        override fun seekToNext() = this@WatchPlayer.next()
        override fun seekToNextMediaItem() = this@WatchPlayer.next()
        override fun seekToPrevious() = this@WatchPlayer.previous()
        override fun seekToPreviousMediaItem() = this@WatchPlayer.previous()
        override fun play() = this@WatchPlayer.play()
    }

    private companion object { const val FADE_MS = 6_000L; const val LEAST_MS = 5_000L; const val MOST_TRIES = 2; const val PICTURE_MS = 8_000L }
}

/** The streams themselves, as the phone app asks for them. */
object Streams {
    private val CLEN = Regex("[?&]clen=(\\d+)")
    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    fun factory(c: Context): DataSource.Factory = ResolvingDataSource.Factory(
        DefaultDataSource.Factory(c, DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT).setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15_000).setReadTimeoutMs(15_000))
            .let { web -> DataSource.Factory { Pieces(web.createDataSource()) } },
    ) { spec ->
        // YouTube slows open-ended downloads to playback speed; an exact range loads at full speed.
        val size = CLEN.find(spec.uri.toString())?.groupValues?.get(1)?.toLongOrNull()
        if (size != null && spec.length == C.LENGTH_UNSET.toLong() && size > spec.position) spec.subrange(0, size - spec.position) else spec
    }

    /** Enough for a picture 450 dots wide; H.264, which a watch decodes in hardware. */
    fun picture(w: Watch, below: Int = Int.MAX_VALUE): VideoSource? = w.sources.filter { it.codec.startsWith("avc") }.ifEmpty { w.sources }
        .let { l -> l.filter { it.height < below }.ifEmpty { l } }
        .let { l -> l.filter { it.height in 144..360 }.maxWithOrNull(compareBy({ it.height }, { -it.fps })) ?: l.minByOrNull { it.height } }

    fun source(ds: DataSource.Factory, v: Video, w: Watch, song: Boolean, below: Int = Int.MAX_VALUE): MediaSource {
        val meta = MediaMetadata.Builder().setTitle(v.title).setArtist(v.channel).setArtworkUri(v.image.takeIf { !it.startsWith(Store.NO_ART) }?.let(Uri::parse)).build()
        fun item(uri: String) = MediaItem.Builder().setMediaId(v.id).setUri(uri).setMediaMetadata(meta).build()
        if (w.hls.isNotBlank()) return HlsMediaSource.Factory(ds).setLoadErrorHandlingPolicy(Patient()).createMediaSource(item(w.hls))
        val one = ProgressiveMediaSource.Factory(ds).setLoadErrorHandlingPolicy(Patient())
        val sound = listOf(w.audioNormal, w.audioUrl, w.audioLow).firstOrNull { it.isNotBlank() }
        val picture = if (song && sound != null) null else picture(w, below)
        return when {
            picture == null -> one.createMediaSource(item(sound ?: error("Nothing to play")))
            picture.muxed || sound == null -> one.createMediaSource(item(picture.url))
            else -> MergingMediaSource(true, true, one.createMediaSource(item(picture.url)), one.createMediaSource(item(sound)))
        }
    }

    fun player(c: Context): ExoPlayer = ExoPlayer.Builder(c, DefaultRenderersFactory(c).setEnableDecoderFallback(true))
        // A watch has little memory: 12 MB is minutes of sound, or about half a minute of video.
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(30_000, 180_000, 1_500, 4_000).setTargetBufferBytes(12 * 1024 * 1024).build())
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK).setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000).build()
}

/** A dead link fails at once; a poor connection gets several tries first. */
class Patient : DefaultLoadErrorHandlingPolicy() {
    override fun getMinimumLoadableRetryCount(dataType: Int) = 6
    override fun getRetryDelayMsFor(i: LoadErrorHandlingPolicy.LoadErrorInfo): Long = if (stale(i.exception)) C.TIME_UNSET else super.getRetryDelayMsFor(i)
    companion object { fun stale(e: Throwable?) = (e as? HttpDataSource.InvalidResponseCodeException)?.responseCode in setOf(403, 404, 410) }
}

/** Asks for long streams in pieces: YouTube stops answering for longer ones. */
class Pieces(private val up: DataSource, private val most: Long = 10L * 1024 * 1024) : DataSource {
    private var spec: DataSpec? = null
    private var rest = 0L
    private var at = 0L
    override fun open(s: DataSpec): Long {
        spec = s; at = 0; rest = 0
        if (s.uri.scheme?.startsWith("http") != true || s.length == C.LENGTH_UNSET.toLong() || s.length <= most) return up.open(s)
        rest = s.length; next()
        return s.length
    }
    private fun next() { val n = minOf(most, rest); up.open(spec!!.subrange(at, n)); at += n; rest -= n }
    override fun read(b: ByteArray, o: Int, l: Int): Int {
        val n = up.read(b, o, l)
        if (n != C.RESULT_END_OF_INPUT || rest <= 0) return n
        up.close(); next()
        return up.read(b, o, l)
    }
    override fun addTransferListener(l: TransferListener) = up.addTransferListener(l)
    override fun getUri() = up.uri
    override fun getResponseHeaders() = up.responseHeaders
    override fun close() { rest = 0; up.close() }
}
