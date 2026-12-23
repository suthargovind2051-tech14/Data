package com.keval.vids.player

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import com.google.common.util.concurrent.ListenableFuture
import com.keval.music.core.VideoSource
import com.keval.music.core.vids.Caption
import com.keval.music.core.vids.Quality
import com.keval.music.core.vids.UpNext
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VideoCatalog
import com.keval.music.core.vids.Watch
import com.keval.music.core.vids.toVideo
import com.keval.vids.data.Library
import com.keval.vids.data.Settings
import com.keval.vids.data.YtAccount
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Builds what ExoPlayer plays for a video: the picture and the sound together, plus captions. */
object Sources {
    private val CLEN = Regex("[?&]clen=(\\d+)")
    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    fun dataSources(context: Context): DataSource.Factory =
        ResolvingDataSource.Factory(
            DefaultDataSource.Factory(
                context,
                DefaultHttpDataSource.Factory()
                    .setUserAgent(USER_AGENT)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15_000)
                    .setReadTimeoutMs(20_000),
            ),
        ) { spec ->
            // YouTube slows open-ended downloads to playback speed; an exact range loads at full speed.
            val size = CLEN.find(spec.uri.toString())?.groupValues?.get(1)?.toLongOrNull()
            if (size != null && spec.length == C.LENGTH_UNSET.toLong() && size > spec.position) spec.subrange(0, size - spec.position) else spec
        }

    fun build(ds: DataSource.Factory, w: Watch, picture: VideoSource?, caption: Caption?): MediaSource {
        val meta = MediaMetadata.Builder()
            .setTitle(w.video.title)
            .setArtist(w.video.channel)
            .setArtworkUri(Uri.parse(w.video.image))
            .build()
        fun item(uri: String, id: String = w.video.id) = MediaItem.Builder().setMediaId(id).setUri(uri).setMediaMetadata(meta).build()
        if (w.hls.isNotBlank()) return HlsMediaSource.Factory(ds).createMediaSource(item(w.hls))
        val progressive = ProgressiveMediaSource.Factory(ds)
        val parts = ArrayList<MediaSource>()
        when {
            picture == null -> parts += progressive.createMediaSource(item(w.audioUrl))
            picture.muxed || w.audioUrl.isBlank() -> parts += progressive.createMediaSource(item(picture.url))
            else -> {
                parts += progressive.createMediaSource(item(picture.url))
                parts += progressive.createMediaSource(item(w.audioUrl, w.video.id + ":sound"))
            }
        }
        if (caption != null) {
            val sub = MediaItem.SubtitleConfiguration.Builder(Uri.parse(caption.url))
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLanguage(caption.tag)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            parts += SingleSampleMediaSource.Factory(ds).createMediaSource(sub, C.TIME_UNSET)
        }
        return if (parts.size == 1) parts[0] else MergingMediaSource(true, true, *parts.toTypedArray())
    }

    fun newPlayer(context: Context, ds: DataSource.Factory, focus: Boolean): ExoPlayer =
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(ds))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 60_000, 900, 2_000).build())
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                focus,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
}

/** How the size is chosen, with YouTube's names. */
enum class QualityMode(val title: String) {
    AUTO("Auto (recommended)"),
    HIGHER("Higher picture quality"),
    SAVER("Data saver"),
    ADVANCED("Advanced"),
}

/**
 * The app's one player: opens a video (its details first, then the stream), picks the best size
 * the phone and your connection allow, remembers where you stopped, and keeps playing in the
 * background with a media notification.
 */
class VidsPlayer(
    private val context: Context,
    private val catalog: VideoCatalog,
    private val library: Library,
    private val settings: Settings,
    private val account: YtAccount,
) {
    private val scope = MainScope()
    val dataSources: DataSource.Factory = Sources.dataSources(context)
    val exo: ExoPlayer = Sources.newPlayer(context, dataSources, focus = true)

    private val _video = MutableStateFlow<Video?>(null)
    /** What's open, shown at once (filled in when the details arrive). */
    val video: StateFlow<Video?> = _video.asStateFlow()
    private val _watch = MutableStateFlow<Watch?>(null)
    val watch: StateFlow<Watch?> = _watch.asStateFlow()
    private val _source = MutableStateFlow<VideoSource?>(null)
    /** The picture size playing now. */
    val source: StateFlow<VideoSource?> = _source.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    private val _buffering = MutableStateFlow(false)
    val buffering: StateFlow<Boolean> = _buffering.asStateFlow()
    private val _caption = MutableStateFlow<Caption?>(null)
    val caption: StateFlow<Caption?> = _caption.asStateFlow()
    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()
    private val _loop = MutableStateFlow(false)
    val loop: StateFlow<Boolean> = _loop.asStateFlow()
    private val _mode = MutableStateFlow(QualityMode.AUTO)
    /** How this video's size is chosen (it starts from your setting for this connection). */
    val mode: StateFlow<QualityMode> = _mode.asStateFlow()
    /** The size picked under Advanced (a step such as 1080), and whether it's the HDR one. */
    private val _manual = MutableStateFlow(0)
    val manual: StateFlow<Int> = _manual.asStateFlow()
    private val _manualHdr = MutableStateFlow(false)
    val manualHdr: StateFlow<Boolean> = _manualHdr.asStateFlow()

    private val display: android.view.Display? by lazy {
        runCatching { context.getSystemService(android.hardware.display.DisplayManager::class.java)?.getDisplay(android.view.Display.DEFAULT_DISPLAY) }.getOrNull()
    }

    /** The screen shows HDR (only then are HDR streams offered, as YouTube does). */
    val hdrScreen: Boolean by lazy { runCatching { display?.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true }.getOrDefault(false) }

    private val _upNext = MutableStateFlow(UpNext())
    /** The list around what's playing: what came before and what's next. */
    val upNext: StateFlow<UpNext> = _upNext.asStateFlow()
    private val _picks = MutableStateFlow(0)
    /** Goes up when a video is picked away from the app's own screens (the car, a voice request). */
    val picks: StateFlow<Int> = _picks.asStateFlow()
    /** The player as the notification, the car and other devices see it. */
    val session: SessionPlayer by lazy { SessionPlayer(this) }

    /** Nobody sees the picture until one of the app's screens opens (the car starts the app without one). */
    private var visible = false
    private var openJob: Job? = null
    private var moreRelated: String? = null
    private var relatedJob: Job? = null
    private var refetched = false
    private var decoderFallbacks = 0
    private var controller: ListenableFuture<MediaController>? = null

    init {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playing.value = isPlaying
                if (!isPlaying) savePosition()
            }

            override fun onPlaybackStateChanged(state: Int) {
                _buffering.value = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) _error.value = null
                if (state == Player.STATE_ENDED) ended()
            }

            override fun onPlayerError(error: PlaybackException) = failed(error)
        })
        scope.launch {
            while (true) {
                delay(5_000)
                if (exo.isPlaying) {
                    savePosition()
                    checkSmooth()
                }
            }
        }
    }

    /** A video picked in the car or by voice: it plays, and the app's screen follows if it's open. */
    fun pick(v: Video, startMs: Long? = null, queue: List<Video>? = null, from: String = "") {
        open(v, startMs, queue, from)
        _picks.value++
    }

    /** Opens [v] and plays it, from where you stopped unless [startMs] is given. */
    fun open(v: Video, startMs: Long? = null, queue: List<Video>? = null, from: String? = null) {
        _upNext.value = _upNext.value.open(v, queue, from)
        val same = _video.value?.id == v.id
        if (same && _watch.value != null && _error.value == null) {
            if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
            if (startMs != null) exo.seekTo(startMs)
            exo.play()
            return
        }
        savePosition()
        openJob?.cancel()
        _video.value = if (same) _video.value?.let { old -> v.copy(title = v.title.ifBlank { old.title }) } else v
        _watch.value = null
        _source.value = null
        _error.value = null
        _loading.value = true
        _caption.value = null
        _manual.value = 0
        _manualHdr.value = false
        _mode.value = defaultMode()
        refetched = false
        decoderFallbacks = 0
        moreRelated = null
        relatedJob?.cancel()
        slow = 0
        exo.stop()
        exo.clearMediaItems()
        // Pressing pause while the video loads counts: it opens paused.
        exo.playWhenReady = true
        ensureSession()
        openJob = scope.launch {
            try {
                val w = withContext(Dispatchers.IO) { catalog.watch(v.id) }
                val full = w.copy(video = w.video.copy(thumb = w.video.thumb.ifBlank { v.thumb }))
                _video.value = full.video
                _watch.value = full
                _upNext.value = _upNext.value.fill(full.video).suggest(full.related, null)
                suggest(full.video.id)
                library.watched(full.video)
                val saved = library.position(v.id)
                val durMs = full.video.durationSec * 1000
                val resume = saved.takeIf { it > 5_000 && (durMs == 0L || it < durMs - 15_000) } ?: 0L
                play(full, startMs ?: if (full.video.live) 0 else resume, exo.playWhenReady)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message ?: "Couldn't play this video."
            } finally {
                _loading.value = false
            }
        }
    }

    /** Signed in: YouTube's own suggestions for you take the place of everyone's. */
    private fun suggest(id: String) {
        relatedJob = scope.launch {
            val mine = account.next(id) ?: return@launch
            val videos = mine.related.videos.map { it.toVideo() }.filter { it.id != id }
            if (videos.isEmpty() || _watch.value?.video?.id != id) return@launch
            moreRelated = mine.related.next
            _watch.value = _watch.value?.copy(related = videos)
            _upNext.value = _upNext.value.suggest(videos, mine.autoplayId)
        }
    }

    /** Loads more suggestions beside the video, when there are more. */
    fun loadMoreRelated() {
        val token = moreRelated ?: return
        val id = _watch.value?.video?.id ?: return
        if (relatedJob?.isActive == true) return
        relatedJob = scope.launch {
            val page = runCatching { account.moreRelated(token) }.getOrNull() ?: return@launch
            val w = _watch.value?.takeIf { it.video.id == id } ?: return@launch
            moreRelated = page.next
            val all = (w.related + page.videos.map { it.toVideo() }).filter { it.id != id }.distinctBy { it.id }
            _watch.value = w.copy(related = all)
            _upNext.value = _upNext.value.suggest(all)
        }
    }

    fun retry() {
        val v = _video.value ?: return
        _error.value = "retry"
        open(v.copy(), exo.currentPosition.takeIf { it > 0 })
    }

    private fun metered(): Boolean = runCatching {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(true)

    /** Your Video quality preference for this connection. */
    fun defaultMode(): QualityMode = when (if (metered()) settings.mobileMode.value else settings.wifiMode.value) {
        1 -> QualityMode.HIGHER
        2 -> QualityMode.SAVER
        else -> QualityMode.AUTO
    }

    /**
     * The screen's size step, from its real panel (a 4K TV often draws its menus at 1080p but
     * shows video at 2160p): Auto doesn't load more than the screen can show.
     */
    private fun screenStep(): Int {
        val sides = ArrayList<Int>()
        runCatching {
            display?.mode?.let { sides += minOf(it.physicalWidth, it.physicalHeight) }
            display?.supportedModes?.forEach { sides += minOf(it.physicalWidth, it.physicalHeight) }
        }
        val dm = context.resources.displayMetrics
        sides += minOf(dm.widthPixels, dm.heightPixels)
        return Quality.step(sides.max())
    }

    private fun playable(s: VideoSource, upright: Boolean) = Codecs.canPlay(s, upright) && (!Quality.isHdr(s.codec) || hdrScreen)

    /** At the same size and frame rate: HDR on HDR screens (unless you picked the other), then the best codec. */
    private fun rank(s: VideoSource): Int {
        val hdr = Quality.isHdr(s.codec)
        val hdrScore = when {
            _mode.value == QualityMode.ADVANCED -> if (hdr == _manualHdr.value) 10 else -10
            hdr && hdrScreen -> 10
            else -> 0
        }
        return hdrScore + Codecs.rank(s)
    }

    /** The biggest size step to play now. */
    fun cap(): Int = when (_mode.value) {
        QualityMode.AUTO -> (if (metered()) 720 else maxOf(720, screenStep())).let { c ->
            settings.smoothStep.value.takeIf { it > 0 }?.let { minOf(it, c) } ?: c
        }
        QualityMode.HIGHER -> Int.MAX_VALUE
        QualityMode.SAVER -> if (metered()) 360 else 480
        QualityMode.ADVANCED -> _manual.value.takeIf { it > 0 } ?: 1080
    }

    private var slow = 0
    private var shownFrames = 0
    private var droppedFrames = 0

    /**
     * Some screens (older rear seat units, cheap tablets) say they can play a size and then
     * stutter. In Auto, when many pictures are skipped for a while, the next smaller size plays
     * instead, and later videos start at that size too.
     */
    private fun checkSmooth() {
        val c = exo.videoDecoderCounters ?: return
        c.ensureUpdated()
        val shown = c.renderedOutputBufferCount - shownFrames
        val dropped = c.droppedBufferCount - droppedFrames
        shownFrames = c.renderedOutputBufferCount
        droppedFrames = c.droppedBufferCount
        val w = _watch.value ?: return
        val now = _source.value ?: return
        if (!visible || _mode.value != QualityMode.AUTO || shown < 0 || dropped < 0 || shown + dropped < 30) { slow = 0; return }
        slow = if (dropped * 3 > shown + dropped) slow + 1 else 0
        if (slow < 3) return
        slow = 0
        val lower = Quality.STEPS.lastOrNull { it < Quality.step(now.height, upright(w)) && it >= 240 } ?: return
        settings.smoothStep.value = lower
        reload()
    }

    /** Shorts are upright: their "height" is the long side. */
    fun upright(w: Watch) = w.video.short || (w.sources.firstOrNull()?.height ?: 0) > 2160 && w.sources.none { it.height == 2160 }

    private fun choose(w: Watch): VideoSource? {
        val up = upright(w)
        return Quality.pick(w.sources, cap(), up, ::rank) { playable(it, up) }
    }

    /**
     * The sizes you can pick for this video, one per size (and an HDR one where the screen
     * shows HDR), each in its best frame rate and codec; biggest first.
     */
    fun sizes(w: Watch): List<VideoSource> {
        val up = upright(w)
        return w.sources.filter { playable(it, up) }
            .groupBy { Quality.step(it.height, up) to Quality.isHdr(it.codec) }
            .map { (_, l) -> l.maxWith(compareBy<VideoSource>({ it.fps }, { Codecs.rank(it) }, { it.height })) }
            .sortedWith(compareByDescending<VideoSource> { Quality.step(it.height, up) }.thenByDescending { Quality.isHdr(it.codec) })
    }

    /** YouTube's name for what's playing: "1080p60", "2160p60 HDR". */
    fun label(s: VideoSource?): String {
        val w = _watch.value ?: return ""
        return s?.let { Quality.label(it.height, it.fps, upright(w)) + if (Quality.isHdr(it.codec)) " HDR" else "" }.orEmpty()
    }

    private fun play(w: Watch, startMs: Long, playNow: Boolean) {
        val picture = if (w.hls.isNotBlank()) null else choose(w)
        _source.value = picture
        exo.setMediaSource(Sources.build(dataSources, w, picture, _caption.value), startMs)
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, _caption.value == null)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !visible)
            .setPreferredTextLanguage(_caption.value?.tag)
            .build()
        exo.prepare()
        exo.playWhenReady = playNow
    }

    private fun reload() {
        val w = _watch.value ?: return
        play(w, exo.currentPosition.coerceAtLeast(0), exo.playWhenReady || exo.playbackState == Player.STATE_IDLE)
    }

    /** Auto, Higher picture quality or Data saver; Advanced with a size step (and HDR or not). */
    fun setMode(m: QualityMode, step: Int = 0, hdr: Boolean = false) {
        // Picking a quality yourself starts Auto afresh on this device.
        settings.smoothStep.value = 0
        _mode.value = m
        _manual.value = step
        _manualHdr.value = hdr
        reload()
    }

    fun setCaption(c: Caption?) {
        _caption.value = c
        reload()
    }

    fun setSpeed(s: Float) {
        _speed.value = s
        exo.playbackParameters = PlaybackParameters(s)
    }

    fun setLoop(on: Boolean) {
        _loop.value = on
        exo.repeatMode = if (on) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun toggle() {
        if (exo.isPlaying) exo.pause() else {
            if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
            if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
            exo.play()
        }
    }

    fun seekBy(ms: Long) {
        val d = exo.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        exo.seekTo((exo.currentPosition + ms).coerceIn(0, d))
    }

    /** Plays the next video: the next in the list you started, else what YouTube suggests. */
    fun next() { _upNext.value.next()?.let { open(it) } }

    /** Back to the start, or to the video before when it only just started. */
    fun previous() {
        val before = _upNext.value.previous()
        if (before != null && exo.currentPosition < 3_000) open(before) else exo.seekTo(0)
    }

    /** Adds to the end of the list that's playing. */
    fun enqueue(videos: List<Video>) { _upNext.value = _upNext.value.add(videos) }

    /** Says why something couldn't start, when nothing else is playing. */
    fun report(message: String) { if (_video.value == null) _error.value = message }

    fun close() {
        savePosition()
        openJob?.cancel()
        exo.stop()
        exo.clearMediaItems()
        relatedJob?.cancel()
        _video.value = null
        _watch.value = null
        _source.value = null
        _error.value = null
        _loading.value = false
        _upNext.value = UpNext()
    }

    private fun savePosition() {
        val w = _watch.value ?: return
        if (w.video.live || exo.duration <= 0) return
        library.savePosition(w.video.id, exo.currentPosition)
    }

    private fun ended() {
        val w = _watch.value ?: return
        library.savePosition(w.video.id, 0)
        if (settings.autoplay.value && !_loop.value) next()
    }

    private fun failed(e: PlaybackException) {
        val w = _watch.value
        val decoder = e.errorCode in listOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        )
        val at = exo.currentPosition.coerceAtLeast(0)
        if (w != null && decoder && decoderFallbacks < 3) {
            // This phone can't decode that size after all: try the next smaller one.
            decoderFallbacks++
            val up = upright(w)
            val now = _source.value?.let { Quality.step(it.height, up) } ?: 1080
            _mode.value = QualityMode.ADVANCED
            _manual.value = Quality.STEPS.lastOrNull { it < now } ?: 144
            play(w, at, true)
            return
        }
        val code = (e.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        if (w != null && !refetched && (code == 403 || code == 410 || e.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)) {
            // The links expired: fetch fresh ones and carry on from here.
            refetched = true
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { catalog.watch(w.video.id) } }
                    .onSuccess { fresh -> _watch.value = fresh.copy(related = w.related.ifEmpty { fresh.related }); play(fresh, at, true) }
                    .onFailure { _error.value = it.message ?: "Couldn't play this video." }
            }
            return
        }
        _error.value = when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Couldn't connect. Check your internet connection."
            else -> "Couldn't play this video. Tap to try again."
        }
    }

    /** Connects to the playback service, which shows the notification and keeps playing in the background. */
    private fun ensureSession() {
        if (controller != null) return
        controller = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
    }

    /** The app left the screen (not into picture in picture). */
    fun onBackground() {
        visible = false
        if (!settings.background.value) {
            exo.pause()
        } else {
            // Only the sound keeps loading while nobody sees the picture.
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        }
    }

    fun onForeground() {
        visible = true
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build()
    }
}
