package com.keval.vids.player

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import com.google.common.util.concurrent.ListenableFuture
import com.keval.vids.data.local
import com.keval.music.core.VideoSource
import com.keval.music.core.vids.Caption
import com.keval.music.core.vids.MusicCatalog
import com.keval.music.core.vids.Quality
import com.keval.music.core.vids.UpNext
import com.keval.music.core.vids.Skip
import com.keval.music.core.vids.SoundShape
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
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.hits
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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
                    .setConnectTimeoutMs(10_000)
                    .setReadTimeoutMs(10_000),
            ).let { web -> DataSource.Factory { InPieces(web.createDataSource()) } },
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
        if (w.hls.isNotBlank()) return HlsMediaSource.Factory(ds).setLoadErrorHandlingPolicy(PatientLoading()).createMediaSource(item(w.hls))
        val progressive = ProgressiveMediaSource.Factory(ds).setLoadErrorHandlingPolicy(PatientLoading())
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
            // Read into words while it loads: the player no longer takes a captions file as it is, and stopped.
            val format = androidx.media3.common.Format.Builder().setSampleMimeType(MimeTypes.TEXT_VTT).setLanguage(caption.tag).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
            val read = androidx.media3.extractor.ExtractorsFactory { arrayOf(androidx.media3.extractor.text.SubtitleExtractor(androidx.media3.extractor.text.DefaultSubtitleParserFactory().create(format), format)) }
            val av = if (parts.size == 1) parts[0] else MergingMediaSource(true, true, *parts.toTypedArray())
            return MergingMediaSource(true, false, av, ProgressiveMediaSource.Factory(ds, read).createMediaSource(MediaItem.fromUri(caption.url)))
        }
        return if (parts.size == 1) parts[0] else MergingMediaSource(true, true, *parts.toTypedArray())
    }

    private fun smallMemory(context: Context): Boolean =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).let { it.isLowRamDevice || it.memoryClass <= 192 }

    /** A small player for a preview: it starts with the first moments and holds only a few seconds. */
    fun previewPlayer(context: Context, ds: DataSource.Factory): ExoPlayer =
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(ds))
            .setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 12_000, 120, 600).setPrioritizeTimeOverSizeThresholds(true).build())
            .setHandleAudioBecomingNoisy(true)
            .build()

    fun newPlayer(context: Context, ds: DataSource.Factory, focus: Boolean, soundOnly: () -> Boolean = { false }): ExoPlayer =
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(ds))
            // A TV box with little memory holds less of a 4K video, instead of running out of it.
            .setLoadControl(Ahead(if (smallMemory(context)) 40 * 1024 * 1024 else C.LENGTH_UNSET, soundOnly))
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

/** How long the sound takes to go quiet at the end of the sleep timer. */
private const val FADE_MS = 6_000L

/** How long YouTube gets to say what follows for you before everyone's suggestions stand in. */
private const val ANSWER_MS = 12_000L

/** How long it waits for a signal, and between tries. */
/** What follows is asked for when this much is left. */
private const val AHEAD_MS = 45_000L
private const val WAIT_MS = 20 * 60_000L
private val PAUSES = longArrayOf(4_000, 8_000, 15_000, 30_000)

/** What shows beside a video: YouTube's own list for you, in its order (videos, Mixes, playlists). */
data class Side(
    val items: List<Hit> = emptyList(),
    val loading: Boolean = false,
    /** Why these aren't your own suggestions, or blank. */
    val note: String = "",
)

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
    private val music: () -> MusicCatalog,
) {
    private val scope = MainScope()
    val details = Details(scope, catalog)
    /** Whether the connection keeps up with the size playing (in Auto). */
    private val pace: Pace = Pace({ exo.isLoading && exo.totalBufferedDuration < 10_000 }) { stalled() }
    val dataSources: DataSource.Factory = pace.counting(Sources.dataSources(context))
    val exo: ExoPlayer = Sources.newPlayer(context, dataSources, focus = true) { !visible }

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
    private val _side = MutableStateFlow(Side())
    /** What's suggested beside the video. */
    val side: StateFlow<Side> = _side.asStateFlow()
    private val time = WatchTime(exo, account)
    /** The video ended or Next was pressed before YouTube said what follows: play it once it's known. */
    private var waitingForNext = false
    /** The video ended by itself, so what follows is counted down to. */
    private var atEnd = false
    /** The video YouTube was asked about a second time, because it named nothing to follow it. */
    private var askedAgain: String? = null
    private val _coming = MutableStateFlow<Video?>(null)
    /** What starts in a few seconds, once a video has ended: you can start it now or stop it. */
    val coming: StateFlow<Video?> = _coming.asStateFlow()
    private var comingJob: Job? = null
    private var mixJob: Job? = null
    private val _picks = MutableStateFlow(0)
    /** Goes up when a video is picked away from the app's own screens (the car, a voice request). */
    val picks: StateFlow<Int> = _picks.asStateFlow()
    /** The player as the notification, the car and other devices see it. */
    val session: SessionPlayer by lazy { SessionPlayer(this) }

    /** Nobody sees the picture until one of the app's screens opens (the car starts the app without one). */
    @Volatile private var visible = false
    private var openJob: Job? = null
    private var moreRelated: String? = null
    private var relatedJob: Job? = null
    private val mixer = Mixer(exo, scope) { plan, at ->
        Sources.newPlayer(context, dataSources, focus = false) { true }.apply { audioSessionId = exo.audioSessionId; volume = 0f; playWhenReady = false; setMediaSource(plan.source(), at); prepare() }
    }
    internal val mixes: Int get() = mixer.mixed

    /** The next song when this one may fade into it: covers only, and not within an album, whose songs run on as they were made. */
    private fun mixPlan(): Mixer.Plan? {
        val w = _watch.value ?: return null
        val up = _upNext.value
        if (settings.musicMix.value <= 0 || !up.song || !coverOnly || _loop.value || _speed.value != 1f || _sleep.value?.ends == true || w.video.local || w.hls.isNotBlank() || w.audioUrl.isBlank() || _error.value != null) return null
        val next = up.next() ?: return null
        val now = up.current ?: return null
        if (up.title.isNotBlank() && now.thumb.isNotBlank() && now.thumb == next.thumb) return null
        if (!details.ready(next.id)) { if (exo.duration > 0 && exo.duration - exo.currentPosition < 60_000) details.ahead(next.id); return null }
        return Mixer.Plan(w.video.id, { Sources.build(dataSources, sound(w), null, null) }) { follow(next) }
    }

    private val tuner = Tuner { exo.audioSessionId }
    /** This device has an equaliser (known once it was switched on). */
    val canTune: Boolean get() = tuner.can
    private fun tuning() = Tuning(
        if (_upNext.value.song) settings.soundOn.value else settings.videoEven.value,
        if (!_upNext.value.song) SoundShape.FLAT.five() else SoundShape.of(settings.soundShape.value).let { if (it == SoundShape.OWN) SoundShape.read(settings.soundOwn.value) else it.five() },
        if (_upNext.value.song) settings.soundBass.value else 0, if (_upNext.value.song) settings.soundEven.value else settings.videoEven.value,
    )
    fun retune() = tuner.set(tuning())

    /** Takes what's opened to a TV instead; false to play it here. */
    var toTv: () -> Boolean = { false }
    var elsewhere: (Video, List<Video>?, Long?, Boolean, String) -> Boolean = { _, _, _, _, _ -> false }

    /** Told what song was heard, every few seconds. */
    var heard: (Video, Long) -> Unit = { _, _ -> }
    /** Told that something played for a few seconds, a song or a video. */
    var ticked: (Long, Boolean) -> Unit = { _, _ -> }

    // ---- Hold for 2x ----
    private val _hurried = MutableStateFlow(false)
    /** A finger rests on the video: it plays twice as fast until it lifts. */
    val hurried: StateFlow<Boolean> = _hurried.asStateFlow()
    fun hurry(on: Boolean) {
        if (on && (!exo.isPlaying || _video.value?.live == true) || on == _hurried.value) return
        _hurried.value = on
        exo.playbackParameters = PlaybackParameters(if (on) 2f else _speed.value)
    }

    // ---- Sleep timer ----
    /** When it stops: at [at] on the device's running clock, or once this one has [ends]. */
    data class Sleep(val at: Long, val ends: Boolean = false) { val leftMs: Long get() = (at - SystemClock.elapsedRealtime()).coerceAtLeast(0) }
    private val _sleep = MutableStateFlow<Sleep?>(null)
    val sleep: StateFlow<Sleep?> = _sleep.asStateFlow()
    private var sleepJob: Job? = null

    /** Stops after [minutes]; 0 when this one ends, null not at all. */
    fun sleepIn(minutes: Int?) {
        sleepJob?.cancel(); exo.volume = 1f
        _sleep.value = when (minutes) { null -> null; 0 -> Sleep(0, ends = true); else -> Sleep(SystemClock.elapsedRealtime() + minutes * 60_000L) }
        val s = _sleep.value ?: return
        if (s.ends) { setLoop(false); return }
        sleepJob = scope.launch {
            while (s.leftMs > FADE_MS) delay(minOf(s.leftMs - FADE_MS, 5_000L).coerceAtLeast(50))
            // It goes quiet rather than breaking off.
            mixer.stop()
            for (i in 20 downTo 1) { if (exo.isPlaying) exo.volume = i / 20f; delay(FADE_MS / 20) }
            exo.pause(); exo.volume = 1f; _sleep.value = null
        }
    }

    private val _shape = MutableStateFlow(0f)
    /** How wide the picture is for its height; 0 until it's known. */
    val shape: StateFlow<Float> = _shape.asStateFlow()
    internal fun shaped(r: Float) { _shape.value = r }

    // ---- What people watch again ----
    private val _replayed = MutableStateFlow<com.keval.music.core.vids.Replayed?>(null)
    val replayed: StateFlow<com.keval.music.core.vids.Replayed?> = _replayed.asStateFlow()
    internal var graph: (String) -> com.keval.music.core.vids.Replayed? = { null }
    private var graphJob: Job? = null
    private fun findGraph(v: Video) {
        graphJob?.cancel(); _replayed.value = null
        if (_upNext.value.song || v.live || v.short || v.local || v.durationSec in 1..59) return
        graphJob = scope.launch { val g = withContext(Dispatchers.IO) { runCatching { graph(v.id) }.getOrNull() }; if (_video.value?.id == v.id) _replayed.value = g }
    }
    /** The next part people come back to, if one stands out ahead. */
    fun nextPeak(): Long? = _replayed.value?.next(exo.currentPosition)?.takeIf { exo.duration <= 0 || it < exo.duration - 3_000 }

    private val _skips = MutableStateFlow<List<Skip>>(emptyList())
    /** The sponsor parts of this video, as marked by SponsorBlock's users. */
    val skips: StateFlow<List<Skip>> = _skips.asStateFlow()
    private val _jumped = MutableStateFlow<Skip?>(null)
    /** The part just jumped over, for a few seconds: you can go back to it. */
    val jumped: StateFlow<Skip?> = _jumped.asStateFlow()
    /** Parts you want to see after all. */
    private val wanted = HashSet<Skip>()
    private var jumping = false
    private var skipJob: Job? = null
    /** Asks where a video's sponsor parts are (a test answers itself). */
    internal var sponsors: (String, Long) -> List<Skip> = { _, _ -> emptyList() }

    private fun findSkips(v: Video) {
        skipJob?.cancel()
        _skips.value = emptyList(); _jumped.value = null; wanted.clear(); jumping = false
        if (!settings.skipSponsors.value || _upNext.value.song || v.live || v.short || v.durationSec in 1..59) return
        skipJob = scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { sponsors(v.id, v.durationSec) }.getOrDefault(emptyList()) }
            if (_video.value?.id != v.id || found.isEmpty()) return@launch
            _skips.value = found
            while (true) { delay(200); if (exo.isPlaying) passSponsor() }
        }
    }

    @androidx.annotation.VisibleForTesting
    internal fun passSponsor() {
        if (!settings.skipSponsors.value) return
        val at = exo.currentPosition
        val s = _skips.value.firstOrNull { it !in wanted && at >= it.from && at < it.to - 700 } ?: return
        jumping = true
        exo.seekTo(if (exo.duration > 0) minOf(s.to, exo.duration) else s.to)
        _jumped.value = s
        scope.launch { delay(SKIPPED_MS); if (_jumped.value === s) _jumped.value = null }
    }

    /** As if it had played up to [ms] by itself. */
    @androidx.annotation.VisibleForTesting
    internal fun enter(ms: Long) { jumping = true; exo.seekTo(ms); jumping = false }

    /** Back to the part that was jumped over; it plays now. */
    fun undoSkip() { val s = _jumped.value ?: return; _jumped.value = null; wanted += s; exo.seekTo(s.from); exo.play() }

    /** Fresh links asked for in a row without playing well in between. */
    private var refetches = 0
    /** The video whose details were already asked for again, because a link stopped working. */
    private var renewed: String? = null
    private var steady = 0
    /** Tries after those, with a pause before each. */
    private var again = 0
    private var freshJob: Job? = null
    /** Opened because it was next, not because you picked it. */
    private var followed = false
    private var skipped = 0
    private var decoderFallbacks = 0
    private var controller: ListenableFuture<MediaController>? = null

    private val _waiting = MutableStateFlow(false)
    /** It stopped for want of a signal (a tunnel, a garage, the hills) and goes on by itself. */
    val waiting: StateFlow<Boolean> = _waiting.asStateFlow()
    private var waitJob: Job? = null
    private var tries = 0
    private var waitUntil = 0L
    private val awake: PowerManager.WakeLock? = runCatching {
        context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "duet:signal").apply { setReferenceCounted(false) }
    }.getOrNull()
    /** Where it stood when the signal went. */
    private var stoodAt: Pair<String, Long>? = null
    /** Android Auto is connected: the sound belongs to the car, whatever the phone's screen does. */
    var inCar = false

    private val _finding = MutableStateFlow<String?>(null)
    /** What was asked for by voice and is being looked for, so that the car can say so. */
    val finding: StateFlow<String?> = _finding.asStateFlow()
    private var calls: Job? = null
    internal fun playedWell() { refetches = 0; again = 0; renewed = null; stuck.well() }
    private var hot = false

    init {
        com.keval.vids.data.Network.onBack(context) { backOnline() }
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playing.value = isPlaying
                if (!isPlaying) savePosition()
            }

            override fun onPlaybackStateChanged(state: Int) {
                _buffering.value = state == Player.STATE_BUFFERING
                pace.state(state, exo.playWhenReady)
                if (state == Player.STATE_READY) { _error.value = null; tries = 0; waitUntil = 0; skipped = 0 }
                if (state == Player.STATE_ENDED) ended() else if (state == Player.STATE_READY) dropComing()
            }

            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason != Player.DISCONTINUITY_REASON_SEEK) return
                pace.jumped()
                // You went into a sponsor part yourself: then it plays.
                if (jumping) jumping = false else _skips.value.firstOrNull { new.positionMs in it.from until it.to }?.let { wanted += it }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) stopWaiting()
                calls?.cancel()
                // A call can take the sound for good, or refuse it to a video just starting: it goes on after the call.
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS && inCall()) goOnAfterCall()
            }

            override fun onPlayerError(error: PlaybackException) = failed(error)

            override fun onVideoSizeChanged(s: androidx.media3.common.VideoSize) { if (s.height > 0 && s.width > 0) shaped(s.width * s.pixelWidthHeightRatio / s.height) }
        })
        exo.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            // The link stopped working while there's still some loaded: a fresh one is there when that runs out.
            override fun onLoadError(t: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, l: androidx.media3.exoplayer.source.LoadEventInfo, m: androidx.media3.exoplayer.source.MediaLoadData, e: java.io.IOException, canceled: Boolean) {
                val id = _video.value?.id ?: return
                if (PatientLoading.staleLink(e) && renewed != id) { renewed = id; details.forget(id); details.ahead(id) }
            }
        })
        // The phone may be locked in a pocket: it stays awake while a video is fetched or waits for a signal.
        scope.launch {
            combine(_loading, _waiting) { a, b -> a || b }.collect { busy ->
                runCatching { if (busy) awake?.acquire(WAIT_MS + 60_000) else if (awake?.isHeld == true) awake?.release() }
            }
        }
        scope.launch {
            while (true) {
                delay(500)
                if (exo.isLoading) pace.sample()
                mixer.watch(mixPlan(), settings.musicMix.value * 1_000L)
                val hangs = exo.playbackState == Player.STATE_BUFFERING && _watch.value != null && !_waiting.value && (exo.playWhenReady || visible)
                if (stuck.check(SystemClock.elapsedRealtime(), hangs, exo.bufferedPosition)) help()
            }
        }
        scope.launch {
            while (true) {
                delay(5_000)
                if (exo.isPlaying) {
                    if (++steady >= 3) playedWell()
                    checkHeat()
                    savePosition()
                    time.tick()
                    ticked(5_000, _upNext.value.song)
                    if (_upNext.value.song) _upNext.value.current?.let { heard(songOf[it.id] ?: it, 5_000) }
                    checkSmooth()
                    getNextReady()
                }
            }
        }
    }

    /** A video picked in the car or by voice: it plays, and the app's screen follows if it's open. */
    fun pick(v: Video, startMs: Long? = null, queue: List<Video>? = null, from: String = "") {
        open(v, startMs, queue, from)
        _picks.value++
    }

    /** The same for a song: its radio goes on after it. */
    fun pickSong(v: Video, queue: List<Video>? = null, from: String = "", startMs: Long? = null, title: String = "") {
        openSong(v, queue, title, from = from, startMs = startMs)
        _picks.value++
    }

    /** Opens [v] and plays it, from where you stopped unless [startMs] is given. */
    fun open(v: Video, startMs: Long? = null, queue: List<Video>? = null, from: String? = null, title: String = "") = open(v, startMs, queue, from, title, false)

    private val _picture = MutableStateFlow(false)
    /** A song shows its music video rather than its cover. */
    val picture: StateFlow<Boolean> = _picture.asStateFlow()
    /** Only the cover shows, so only the sound is loaded. */
    val coverOnly: Boolean get() = _upNext.value.song && !_picture.value

    /** You asked for music videos (the switch on the player); songs that have one then play with it. */
    private var wantPicture = false
    /** Songs' music videos, by the song's id (blank: it has none), and the way back. */
    private val clips = HashMap<String, String>()
    private val songOf = HashMap<String, Video>()
    private val _hasVideo = MutableStateFlow(false)
    /** The song playing has a music video, so the switch to it works. */
    val hasVideo: StateFlow<Boolean> = _hasVideo.asStateFlow()

    /** A video itself rather than a song's cover. */
    private fun ownVideo(v: Video) = !v.local && "ytimg.com" in v.image && !library.data.value.apart.pictureOnly(v)
    private fun clipOf(v: Video): String = v.clip.ifBlank { clips[v.id].orEmpty() }.takeIf { it != v.id }.orEmpty()
    private fun seeVideo() { val v = _video.value; _hasVideo.value = v != null && _upNext.value.song && (v.id in songOf || clipOf(v).isNotBlank() || ownVideo(v)) }

    /** The music video of [v], under the song's own names. */
    private fun clipFor(v: Video): Video? = clipOf(v).ifBlank { null }?.let { c ->
        songOf[c] = v
        v.copy(id = c, thumb = "https://i.ytimg.com/vi/$c/hqdefault.jpg", clip = "")
    }

    /**
     * Song or Video, as in YouTube Music: a song's music video takes its place at the same second,
     * and the song comes back the same way. Either way it counts as music, never as a video.
     */
    fun showPicture(on: Boolean) {
        wantPicture = on
        val v = _video.value ?: return
        val other = if (on) clipFor(v) else songOf[v.id]
        _picture.value = on && (other != null || v.id in songOf || ownVideo(v))
        if (other == null || !_upNext.value.song) {
            // The same one with or without its picture: only what shows is loaded.
            if (_error.value != null) retry() else if (_upNext.value.song && _watch.value != null && coverOnly != (_source.value == null)) reload() else pictureTrack()
            besideSong()
            return
        }
        val at = exo.currentPosition.coerceAtLeast(0)
        val on2 = exo.playWhenReady || _playing.value
        _upNext.value = _upNext.value.swap(v.id, other)
        open(other, at, null, null, "", false)
        if (!on2) exo.playWhenReady = false
    }

    /** What's beside a song is only asked for once its video page shows. */
    private fun besideSong() { if (_picture.value && _side.value.items.isEmpty() && relatedJob?.isActive != true) _video.value?.let { suggest(it.id) } }

    /** Asks YouTube Music whether the song playing has a music video, unless the radio already said so. */
    private fun findClip(v: Video) {
        clipJob?.cancel()
        if (!_upNext.value.song || v.local || v.id in clips || v.clip.isNotBlank() || v.id in songOf || ownVideo(v)) { seeVideo(); return }
        clipJob = scope.launch {
            mixJob?.join()
            if (v.id !in clips) clips[v.id] = withContext(Dispatchers.IO) { runCatching { music().clip(v.id) }.getOrNull() } ?: return@launch
            seeVideo()
            if (wantPicture && !_picture.value && _video.value?.id == v.id && clipOf(v).isNotBlank()) showPicture(true)
        }
    }
    private var clipJob: Job? = null

    /** The sound of songs was set to another size: the one playing changes too. */
    fun soundChanged() { if (_upNext.value.song) reload() }

    /** The smaller sound for songs, when Music's settings ask for it on this connection. */
    private fun sound(w: Watch): Watch {
        if (!_upNext.value.song) return w
        val url = when (if (metered()) settings.musicMobile.value else settings.musicWifi.value) { 1 -> w.audioNormal; 2 -> w.audioLow; else -> "" }
        return if (url.isBlank() || w.audioUrl.isBlank()) w else w.copy(audioUrl = url)
    }

    private fun pictureTrack() {
        val off = !visible || coverOnly
        if (C.TRACK_TYPE_VIDEO in exo.trackSelectionParameters.disabledTrackTypes == off) return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off).build()
    }

    /** A song from the Music side, in [queue] or by itself; YouTube Music's radio goes on after it. */
    fun openSong(v: Video, queue: List<Video>? = null, title: String = "", radio: Boolean = false, from: String = "", startMs: Long? = null) {
        // What you pick on the Music side opens as music. A music video shows its picture only when you asked for that.
        wantPicture = ownVideo(v) && !settings.songsOnly.value
        asked = radio
        open(v, startMs, queue, from, title, true)
    }

    /** The radio of the song playing, from where it is. */
    fun openRadio(v: Video) { if (v.local) return; if (elsewhere(v, null, null, true, "")) return; asked = true; _upNext.value = UpNext().open(v).inMix(emptyList(), "", MusicCatalog.RADIO + v.id); growMix() }

    /**
     * "Similar songs": what comes next is YouTube Music's radio of [v]. Playing already, it plays on
     * from where it is; the list that was there goes.
     */
    fun similar(v: Video) {
        if (v.local) return
        val now = _video.value
        telling = !toTv()
        if (_upNext.value.song && now != null && (now.id == v.id || songOf[now.id]?.id == v.id)) openRadio(now) else openSong(v, listOf(v), radio = true)
    }
    /** You asked for similar songs, so it's said whether they came. */
    private var telling = false

    /** "Start radio": it goes on also when songs aren't set to go on by themselves. */
    private var asked = false

    /** Plays right after this one. */
    fun playNext(v: Video) { _upNext.value = _upNext.value.after(v) }

    /** What's left of the list, in another order. */
    fun shuffle() { _upNext.value = _upNext.value.shuffled() }

    private fun open(pick: Video, startMs: Long?, queue: List<Video>?, from: String?, title: String, song: Boolean) {
        if (!pick.local && elsewhere(pick, queue, startMs, song || _upNext.value.song && queue == null && from == null, title)) return
        var v = pick
        if (!mixer.going) mixer.stop()
        _upNext.value = _upNext.value.open(v, queue, from, title).let { if (song) it.inMix(queue.orEmpty(), title, MusicCatalog.RADIO + v.id) else it }
        if (_upNext.value.song) {
            // The next song shows what you chose on the switch, when it has it.
            (if (wantPicture) clipFor(v) else songOf[v.id])?.let { o -> _upNext.value = _upNext.value.swap(v.id, o); v = o }
            _picture.value = wantPicture && (v.id in songOf || ownVideo(v))
        } else _picture.value = false
        pictureTrack()
        if (_video.value?.id != v.id) stuck.well()
        helpJob?.cancel()
        waitingForNext = false
        dropComing()
        mixJob?.cancel()
        growMix()
        waitJob?.cancel()
        _waiting.value = false
        look(null)
        followed = false
        val same = _video.value?.id == v.id
        if (same && _watch.value != null && _error.value == null) {
            if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0)
            if (startMs != null) exo.seekTo(startMs)
            exo.play()
            return
        }
        savePosition()
        time.end()
        openJob?.cancel()
        if (!same) { _shape.value = 0f; skipJob?.cancel(); _skips.value = emptyList(); _jumped.value = null; graphJob?.cancel(); _replayed.value = null; hurry(false) }
        _video.value = if (same) _video.value?.let { old -> v.copy(title = v.title.ifBlank { old.title }) } else v
        _watch.value = null
        _source.value = null
        _error.value = null
        _loading.value = true
        _caption.value = null
        _manual.value = 0
        _manualHdr.value = false
        _mode.value = defaultMode()
        refetches = 0
        renewed = null
        steady = 0
        if (!same) { tries = 0; waitUntil = 0 }
        again = 0
        freshJob?.cancel()
        decoderFallbacks = 0
        moreRelated = null
        slow = 0
        pace.fresh()
        // Trying the same one again keeps what's beside it.
        if (coverOnly) { relatedJob?.cancel(); moreRelated = null; _side.value = Side() }
        else if (!same || _side.value.items.isEmpty()) suggest(v.id)
        findClip(v)
        exo.stop()
        exo.clearMediaItems()
        // Pressing pause while the video loads counts: it opens paused.
        exo.playWhenReady = true
        ensureSession()
        openJob = scope.launch {
            try {
                val w = details.get(v.id)
                val isSong = _upNext.value.song
                // A song keeps YouTube Music's names and cover: as a video it's "Topic" and a cover with bars.
                val full = w.copy(video = if (isSong) w.video.copy(title = v.title.ifBlank { w.video.title }, channel = v.channel.ifBlank { w.video.channel }, thumb = v.thumb.ifBlank { w.video.thumb })
                    else w.video.copy(thumb = w.video.thumb.ifBlank { v.thumb }))
                _video.value = full.video
                _watch.value = full
                findSkips(full.video)
                findGraph(full.video)
                _upNext.value = _upNext.value.fill(full.video)
                if (!account.state.value.signedIn) general(full, "")
                // A song's still picture opened from anywhere is a song too, here and to YouTube.
                val toMusic = isSong || library.data.value.apart.pictureOnly(w.video)
                if (!v.local) library.watched(full.video, toMusic)
                // A music video opened from its song is the same song on the list.
                if (toMusic) library.played(songOf[v.id] ?: full.video)
                val durMs = full.video.durationSec * 1000
                // Where you stopped here, else where YouTube says you stopped on another device.
                val saved = library.position(v.id).takeIf { it > 0 } ?: v.watched.takeIf { it in 1..94 }?.let { durMs * it / 100 } ?: 0L
                val resume = saved.takeIf { it > 5_000 && (durMs == 0L || it < durMs - 15_000) } ?: 0L
                val start = startMs?.let { if (durMs > 0 && it > durMs - 5_000) 0L else it } ?: if (full.video.live || isSong) 0 else resume
                if (!v.local) time.begin(full.video, start, song = toMusic)
                play(full, start, exo.playWhenReady)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = com.keval.music.core.vids.VidsText.problem(e, "Couldn't play this video.")
                if (!waitForNetwork(e) && !com.keval.music.core.vids.RefusedException.means(e)) passOver()
                if (!account.state.value.signedIn) _side.value = Side()
            } finally {
                _loading.value = false
            }
        }
    }

    /**
     * What's beside the video and what follows it. Signed in it's YouTube's own for you, asked for
     * while the video loads; everyone's suggestions only stand in when YouTube doesn't answer.
     */
    private fun suggest(id: String, fresh: Boolean = false) {
        relatedJob?.cancel()
        moreRelated = null
        _side.value = Side(loading = true)
        if (!account.state.value.signedIn) return
        relatedJob = scope.launch {
            val mine = withTimeoutOrNull(ANSWER_MS) { account.next(id, fresh) }
            val items = mine?.related?.hits().orEmpty().filter { (it as? Hit.V)?.video?.id != id }
            if (_video.value?.id != id) return@launch
            if (mine != null && (items.isNotEmpty() || mine.autoplay != null)) {
                moreRelated = mine.related.next
                _side.value = Side(items)
                _upNext.value = _upNext.value.suggest(items.mapNotNull { (it as? Hit.V)?.video }, mine.autoplay?.toVideo())
                goOn()
            } else {
                val w = watch.first { it?.video?.id == id } ?: return@launch
                general(w, if (account.state.value.ended) "Your YouTube sign-in ended, so these are general picks." else "YouTube didn't answer for your account, so these are general picks.")
            }
        }
    }

    /** What YouTube suggests to anyone after this video. */
    private fun general(w: Watch, note: String) {
        _side.value = Side(w.related.map { Hit.V(it) }, note = note)
        _upNext.value = _upNext.value.suggest(w.related, null)
        goOn()
    }

    private fun goOn() { if (waitingForNext) { if (atEnd) follows() else next() } }

    /** Asks YouTube again for your own suggestions beside this video. */
    fun reloadSide() { _video.value?.let { suggest(it.id, fresh = true) } }

    /** What plays next starts at once: its details are asked for while this one plays. */
    private fun getNextReady() {
        if (_loop.value || !_upNext.value.song && !settings.autoplay.value && _upNext.value.left.isEmpty()) return
        val next = _upNext.value.next() ?: return
        // Only when this one is nearly over: whoever skips through a list asks YouTube for nothing extra.
        val left = exo.duration - exo.currentPosition
        if (exo.duration > 0 && left < AHEAD_MS) details.ahead(next.id)
    }

    /** Loads more suggestions beside the video, when there are more. */
    fun loadMoreRelated() {
        val token = moreRelated ?: return
        val id = _video.value?.id ?: return
        if (relatedJob?.isActive == true) return
        relatedJob = scope.launch {
            val page = runCatching { account.moreRelated(token) }.getOrNull() ?: return@launch
            if (_video.value?.id != id) return@launch
            moreRelated = page.next
            val all = (_side.value.items + page.hits()).filter { (it as? Hit.V)?.video?.id != id }.distinctBy { hitId(it) }
            _side.value = _side.value.copy(items = all)
            _upNext.value = _upNext.value.suggest(all.mapNotNull { (it as? Hit.V)?.video })
        }
    }

    private fun hitId(h: Hit): Any = when (h) { is Hit.V -> h.video.id; is Hit.P -> h.playlist.url; is Hit.C -> h.channel.url; is Hit.S -> h.shorts.map { it.id } }

    // ---- Mixes ----

    /** Plays a Mix the way YouTube does: its first video at once, with the rest following. */
    fun openMix(p: PlaylistItem) {
        if (toTv()) { scope.launch { val l = mix(p.id, p.first, p.url); l.firstOrNull()?.let { elsewhere(it, l, null, false, p.name) } }; return }
        if (p.first.isNotBlank()) { open(Video(p.first, "")); _upNext.value = _upNext.value.inMix(emptyList(), p.name, p.id) }
        mixJob?.cancel()
        mixJob = scope.launch {
            val videos = mix(p.id, p.first, p.url)
            when {
                videos.isEmpty() -> if (p.first.isBlank()) report("Couldn't open this Mix.")
                p.first.isBlank() -> { open(videos.first()); _upNext.value = _upNext.value.inMix(videos, p.name, p.id) }
                _upNext.value.mix == p.id -> _upNext.value = _upNext.value.inMix(videos, p.name, p.id)
            }
            mixJob = null
            goOn()
        }
    }

    private suspend fun mix(id: String, videoId: String, url: String): List<Video> {
        // The last song leads to the next ones; it's in the answer itself, and repeats are left out.
        if (id.startsWith(MusicCatalog.RADIO)) return withContext(Dispatchers.IO) { runCatching { music().radio(videoId) }.getOrDefault(emptyList()) }
        val mine = if (account.state.value.signedIn) runCatching { account.mix(id, videoId) }.getOrNull().orEmpty() else emptyList()
        return mine.ifEmpty { withContext(Dispatchers.IO) { runCatching { catalog.playlist(url).items }.getOrDefault(emptyList()) } }
    }

    /** A Mix has no end: near the end of what's loaded, YouTube is asked how it goes on. */
    private fun growMix() {
        val up = _upNext.value
        if (up.mix.isBlank() || up.left.size > 5) return
        if (up.song && !settings.musicAutoplay.value && !asked) return
        val last = up.queue.lastOrNull()?.id ?: return
        // YouTube knows nothing of a file on this device.
        if (last.startsWith(com.keval.vids.data.LocalSongs.MARK)) return
        mixJob = scope.launch {
            val more = mix(up.mix, last, PlaylistItem.url(up.mix, last))
            more.forEach { m -> if (m.clip.isNotBlank()) clips[m.id] = m.clip }
            if (_upNext.value.mix == up.mix && more.isNotEmpty()) _upNext.value = _upNext.value.inMix(more.filter { songOf[_upNext.value.current?.id]?.id != it.id }, up.title, up.mix)
            seeVideo()
            mixJob = null
            if (telling && _upNext.value.mix == up.mix) { telling = false; android.widget.Toast.makeText(context, if (_upNext.value.left.isNotEmpty()) "Similar songs are next" else "YouTube Music has no similar songs right now", android.widget.Toast.LENGTH_SHORT).show() }
            goOn()
        }
    }

    fun retry() {
        val v = _video.value ?: return
        _error.value = "retry"
        exo.currentPosition.takeIf { it > 0 }?.let { stoodAt = v.id to it }
        open(v.copy(), stoodAt?.takeIf { it.first == v.id }?.second)
    }

    internal fun metered(): Boolean = runCatching {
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
            listOfNotNull(c, settings.smoothStep.value.takeIf { it > 0 }, pace.cap.takeIf { it > 0 }, if (hot) 480 else null).min()
        }
        QualityMode.HIGHER -> Int.MAX_VALUE
        QualityMode.SAVER -> if (metered()) 360 else 480
        QualityMode.ADVANCED -> _manual.value.takeIf { it > 0 } ?: 1080
    }

    /** The connection doesn't keep up: the next smaller size, at once, instead of stopping again and again. */
    private fun stalled() {
        val w = _watch.value ?: return
        val now = _source.value ?: return
        if (_mode.value != QualityMode.AUTO || now.muxed && w.sources.size == 1) return
        pace.slower(Quality.step(now.height, upright(w)))
        if (choose(w) != now) reload()
    }

    private val stuck = Stuck()

    /** It stands still: the same again on a new line, then with new links and a smaller picture. */
    private fun help() {
        val w = _watch.value ?: return
        if (stuck.helped == 1) { reload(); return }
        if (_mode.value == QualityMode.AUTO) _source.value?.let { pace.slower(Quality.step(it.height, upright(w))) }
        val id = w.video.id
        val at = exo.currentPosition.coerceAtLeast(0)
        helpJob?.cancel()
        helpJob = scope.launch {
            details.forget(id)
            // The links there are do until the new ones come, or when they don't.
            val fresh = withTimeoutOrNull(8_000) { runCatching { details.get(id) }.getOrNull() } ?: w
            if (_video.value?.id != id || _watch.value !== w || exo.playbackState != Player.STATE_BUFFERING) return@launch
            _watch.value = fresh
            play(fresh, at, exo.playWhenReady)
        }
    }
    private var helpJob: Job? = null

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
        val best = Quality.pick(w.sources, cap(), up, ::rank) { playable(it, up) } ?: return null
        if (_mode.value != QualityMode.AUTO || pace.fits(best)) return best
        // Auto: the biggest size the connection was measured to carry, never under 360p.
        return Quality.pick(w.sources, cap(), up, ::rank) { playable(it, up) && (pace.fits(it) || Quality.step(it.height, up) <= 360) } ?: best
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
        // Behind a cover only the sound is asked for, so a picture that won't load can't stop a song.
        val picture = if (w.hls.isNotBlank() || coverOnly && w.audioUrl.isNotBlank()) null else choose(w)
        _source.value = picture
        val c = _caption.value?.let { c -> words?.takeIf { it.first == c.url }?.let { c.copy(url = it.second) } }
        exo.setMediaSource(Sources.build(dataSources, sound(w), picture, c), startMs)
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, c == null)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !visible || coverOnly)
            .setPreferredTextLanguage(_caption.value?.tag)
            .build()
        exo.prepare()
        exo.playWhenReady = playNow
        retune()
    }

    private fun reload() {
        val w = _watch.value ?: return
        play(w, exo.currentPosition.coerceAtLeast(0), exo.playWhenReady || exo.playbackState == Player.STATE_IDLE)
    }

    /** Auto, Higher picture quality or Data saver; Advanced with a size step (and HDR or not). */
    fun setMode(m: QualityMode, step: Int = 0, hdr: Boolean = false) {
        // Picking a quality yourself starts Auto afresh on this device.
        settings.smoothStep.value = 0
        pace.reset()
        _mode.value = m
        _manual.value = step
        _manualHdr.value = hdr
        reload()
    }

    /** The captions that show, by their link, as the player reads them. */
    private var words: Pair<String, String>? = null
    private var wordsJob: Job? = null
    /** Gets a file of words from YouTube. */
    internal var fetchWords: (String) -> String = { error("not connected") }

    /** Fetched first and handed over whole, so captions that don't come never stop the video. */
    fun setCaption(c: Caption?) {
        wordsJob?.cancel()
        _caption.value = c
        if (c == null) { exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build(); return }
        wordsJob = scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { fetchWords(c.url) } }.getOrNull()?.takeIf { "-->" in it }
            if (_caption.value?.url != c.url) return@launch
            if (text == null) { _caption.value = null; android.widget.Toast.makeText(context, "YouTube didn't send these captions. Try again in a while.", android.widget.Toast.LENGTH_LONG).show(); return@launch }
            words = c.url to "data:text/vtt;base64," + android.util.Base64.encodeToString(text.toByteArray(), android.util.Base64.NO_WRAP)
            reload()
        }
    }

    fun setSpeed(s: Float) {
        _hurried.value = false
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
    fun next() {
        val up = _upNext.value
        // In a list the next one is known; otherwise YouTube's own pick, once it has said which.
        val coming = if (up.mix.isNotBlank()) mixJob?.isActive == true else _side.value.loading && _video.value != null
        if (up.left.isEmpty() && coming) { waitingForNext = true; return }
        waitingForNext = false
        up.next()?.let { follow(it) }
    }

    /** Back to the start, or to the video before when it only just started. */
    fun previous() {
        val before = _upNext.value.previous()
        if (before != null && exo.currentPosition < 3_000) open(before) else exo.seekTo(0)
    }

    /** Plays [v] because it comes next: if it can't be played, the one after it does. */
    fun follow(v: Video) { open(v); followed = true }

    /** The video before this one, however far this one is; from the start again when there's none. */
    fun back() { _upNext.value.previous()?.let { open(it) } ?: run { exo.seekTo(0); exo.play() } }

    /** Adds to the end of the list that's playing. */
    fun enqueue(videos: List<Video>) { _upNext.value = _upNext.value.add(videos) }

    /** Says why something couldn't start, when nothing else is playing. */
    fun report(message: String) { _finding.value = null; if (_video.value == null) _error.value = message }

    fun look(forWhat: String?) {
        _finding.value = forWhat
        if (forWhat != null && _video.value == null) _error.value = null
        lookJob?.cancel()
        // Whoever asked may have gone away before there was an answer.
        if (forWhat != null) lookJob = scope.launch { delay(45_000); _finding.value = null }
    }
    private var lookJob: Job? = null

    fun close() {
        savePosition()
        time.end()
        openJob?.cancel()
        hurry(false); sleepIn(null); graphJob?.cancel(); _replayed.value = null
        skipJob?.cancel(); _skips.value = emptyList(); _jumped.value = null
        mixer.stop()
        tuner.release()
        exo.stop()
        exo.clearMediaItems()
        relatedJob?.cancel()
        mixJob?.cancel()
        freshJob?.cancel()
        waitingForNext = false
        dropComing()
        _side.value = Side()
        _video.value = null
        _watch.value = null
        _source.value = null
        _error.value = null
        _loading.value = false
        _upNext.value = UpNext()
        _picture.value = false
        clipJob?.cancel()
        seeVideo()
    }

    /** The app is being closed for good: nothing plays on, and what was watched is written down. */
    fun stopForGood() {
        exo.pause()
        close()
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
    }
    val carThere: Boolean get() = inCar || carConnected()

    private fun savePosition() {
        val w = _watch.value ?: return
        if (w.video.live || exo.duration <= 0) return
        library.savePosition(w.video.id, exo.currentPosition)
    }

    @androidx.annotation.VisibleForTesting
    internal fun ended() {
        val w = _watch.value ?: return
        // Watched to the end: its red bar is full, and it starts from the beginning next time.
        library.savePosition(w.video.id, w.video.durationSec * 1000)
        if (_sleep.value?.ends == true) { _sleep.value = null; exo.pause(); return }
        if ((settings.autoplay.value || _upNext.value.song) && !_loop.value) follows()
    }

    /**
     * What comes after a video that ended. On the screen a suggestion is counted down to, so you can
     * say no; a song, a list you started, and anything nobody is looking at goes straight on.
     */
    private fun follows() {
        val up = _upNext.value
        val coming = if (up.mix.isNotBlank()) mixJob?.isActive == true else _side.value.loading && _video.value != null
        if (up.left.isEmpty() && coming) { waitingForNext = true; atEnd = true; return }
        waitingForNext = false; atEnd = false
        val v = up.next()
        when {
            v != null && (up.song || up.left.isNotEmpty() || !visible || inCar) -> follow(v)
            v != null -> {
                _coming.value = v
                details.ahead(v.id)
                comingJob?.cancel()
                comingJob = scope.launch { delay(COMING_MS); if (settings.autoplay.value) playComing() else dropComing() }
            }
            up.song -> Unit
            // YouTube named nothing: it's asked once more before giving up.
            account.state.value.signedIn && askedAgain != _video.value?.id -> { askedAgain = _video.value?.id; waitingForNext = true; atEnd = true; reloadSide() }
            visible -> android.widget.Toast.makeText(context, "YouTube didn't say what comes next. Pick another video.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** Starts what's coming without waiting. */
    fun playComing() { val v = _coming.value ?: return; dropComing(); follow(v) }

    /** The video stays where it ended. */
    fun dropComing() { comingJob?.cancel(); comingJob = null; _coming.value = null }

    private fun failed(e: PlaybackException) {
        val w = _watch.value
        // A live stream moved on while there was no signal: join it where it is now.
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) { exo.seekToDefaultPosition(); exo.prepare(); return }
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
            // First the same size in the format every device decodes, for this and the videos after it.
            val failed = _source.value
            if (failed != null && Codecs.avoid(failed.codec)) { play(w, at, true); return }
            val up = upright(w)
            val now = _source.value?.let { Quality.step(it.height, up) } ?: 1080
            _mode.value = QualityMode.ADVANCED
            _manual.value = Quality.STEPS.lastOrNull { it < now } ?: 144
            play(w, at, true)
            return
        }
        val code = (e.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        if (w != null && refetches < 2 && (code == 403 || code == 410 || e.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)) {
            // The links expired: fetch fresh ones and carry on from here.
            refetches++
            fresh(w, at, 0)
            return
        }
        // YouTube sometimes turns down links it has only just given: a moment later others work.
        val network = e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED || e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        if (w != null && !network && again < AGAIN.size) { fresh(w, at, AGAIN[again++]); return }
        _error.value = when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> { startWaiting(); "The connection was lost. The video goes on once it's back." }
            else -> if (_upNext.value.song) "Couldn't play this song. Tap to try again." else "Couldn't play this video. Tap to try again."
        }
        if (!_waiting.value) passOver()
    }

    /** New links for what's playing, after [wait]; it says it's loading meanwhile. */
    private fun fresh(w: Watch, at: Long, wait: Long) {
        val id = w.video.id
        steady = 0
        _loading.value = true
        freshJob?.cancel()
        freshJob = scope.launch {
            try {
                delay(wait)
                if (wait > 0 || renewed != id) details.forget(id)
                renewed = null
                val new = details.get(id)
                // Something else may have been picked meanwhile.
                if (_video.value?.id != id) return@launch
                val same = new.copy(video = w.video)
                _watch.value = same
                play(same, at, exo.playWhenReady)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_video.value?.id != id) return@launch
                _error.value = com.keval.music.core.vids.VidsText.problem(e, "Couldn't play this video.")
                if (!waitForNetwork(e) && !com.keval.music.core.vids.RefusedException.means(e)) passOver()
            } finally {
                if (_video.value?.id == id && freshJob === coroutineContext[Job]) _loading.value = false
            }
        }
    }

    // ---- On the road ----

    /** Android Auto's own word on whether a car is connected (0 is no). */
    private fun carConnected(): Boolean = runCatching {
        context.contentResolver.query(Uri.parse("content://androidx.car.app.connection"), arrayOf("CarConnectionState"), null, null, null)?.use { it.moveToFirst() && it.getInt(0) != 0 }
    }.getOrNull() == true

    private fun waitForNetwork(e: Throwable): Boolean {
        val network = generateSequence(e) { it.cause }.take(6).any {
            it is java.net.UnknownHostException || it is java.net.SocketException || it is java.io.InterruptedIOException || it is javax.net.ssl.SSLException || it is java.io.EOFException || it is java.net.ProtocolException
        }
        if (network) startWaiting()
        return network
    }

    /**
     * Android says when a connection is back, but not when a weak one starts to work again: so it
     * also tries by itself, soon at first and then every half minute, for twenty minutes.
     */
    private fun startWaiting() {
        if (!exo.playWhenReady) return
        val now = SystemClock.elapsedRealtime()
        if (waitUntil == 0L) waitUntil = now + WAIT_MS
        if (now > waitUntil) { stopWaiting(); return }
        _waiting.value = true
        waitJob?.cancel()
        waitJob = scope.launch { delay(PAUSES[minOf(tries++, PAUSES.lastIndex)]); backOnline() }
    }

    private fun stopWaiting() { waitJob?.cancel(); waitUntil = 0; tries = 0; _waiting.value = false }

    fun backOnline() { if (_waiting.value && _error.value != null && _video.value != null && exo.playWhenReady) retry() }

    /** One that can't be played (private, taken down) doesn't end the drive: nobody is looking, so the next one plays. */
    private fun passOver() {
        if (!followed || visible || !_upNext.value.song && !settings.autoplay.value || skipped >= 3 || !exo.playWhenReady) return
        skipped++
        val id = _video.value?.id
        scope.launch { if (_video.value?.id == id) next() }
    }

    private fun inCall() = runCatching { context.getSystemService(AudioManager::class.java).mode }.getOrDefault(AudioManager.MODE_NORMAL) != AudioManager.MODE_NORMAL
    private fun goOnAfterCall() {
        val id = _video.value?.id
        calls = scope.launch {
            var left = 3_600
            while (inCall() && left-- > 0) delay(1_000)
            delay(800)
            if (left > 0 && _video.value?.id == id && !exo.playWhenReady) exo.play()
        }
    }


    /** A phone about to overheat (a dashboard in the sun) gets a smaller picture before Android slows everything down. */
    private fun checkHeat() {
        if (android.os.Build.VERSION.SDK_INT < 29) return
        val status = runCatching { context.getSystemService(PowerManager::class.java).currentThermalStatus }.getOrDefault(0)
        if (status >= PowerManager.THERMAL_STATUS_SEVERE && !hot) {
            hot = true
            val w = _watch.value ?: return
            if (visible && _mode.value == QualityMode.AUTO && w.hls.isBlank() && choose(w) != _source.value) reload()
        } else if (status <= PowerManager.THERMAL_STATUS_LIGHT) hot = false
    }

    /** Connects to the playback service, which shows the notification and keeps playing in the background. */
    private fun ensureSession() {
        if (controller != null) return
        controller = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
    }

    /** The app left the screen (not into picture in picture). */
    fun onBackground() {
        visible = false
        val goesOn = if (_upNext.value.song) settings.musicBackground.value else settings.background.value
        if (!goesOn && !inCar && !carConnected()) {
            dropComing()
            exo.pause()
        } else {
            // Only the sound keeps loading while nobody sees the picture.
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
            playComing()
        }
    }

    fun onForeground() {
        visible = true
        pictureTrack()
    }

    companion object {
        /** How long the next video is counted down to. */
        const val COMING_MS = 5_000L
        /** How long "Undo" stays after a sponsor part. */
        const val SKIPPED_MS = 6_000L
        /** The pauses before new links are asked for again. */
        internal var AGAIN = longArrayOf(700, 1_800, 4_000)
    }
}
