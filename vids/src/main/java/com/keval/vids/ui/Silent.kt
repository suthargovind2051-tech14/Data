package com.keval.vids.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.keval.music.core.vids.Watch
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import com.keval.music.core.vids.VidsText
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.ui.platform.LocalView
import android.os.PowerManager
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.keval.music.core.vids.Quality
import com.keval.music.core.vids.Video
import com.keval.music.core.VideoSource
import com.keval.vids.VidsApp
import com.keval.vids.player.Codecs
import com.keval.vids.player.Sources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Video Play Preview: the one video in a list that plays by itself, the one you stopped on; without sound until you ask for it. */
class SilentStage {
    /** Where the pictures in the list are, by their videos. */
    internal val at = HashMap<String, Pair<Video, Rect>>()
    /** Picked to play. */
    var on by mutableStateOf<String?>(null)
        internal set
    /** Its first picture is there. */
    var shows by mutableStateOf(false)
        internal set
    internal var ratio by mutableFloatStateOf(16f / 9f)
    /** Plays the one that's on. */
    internal var exo: ExoPlayer? = null
    /** Holds the next one ready, so it starts the moment you stop on it. */
    internal var spare: ExoPlayer? = null
    internal var spareId: String? = null
    /** What each of the two plays. */
    internal val holds = HashMap<ExoPlayer, Pair<Watch, VideoSource>>()

    /** You turned the sound on; the next ones have it too. */
    var sound by mutableStateOf(false)
        private set
    /** Captions as you chose them; until then they show while there's no sound. */
    private var words by mutableStateOf<Boolean?>(null)
    val captions: Boolean get() = words ?: !sound
    /** What's said right now. */
    var said by mutableStateOf("")
        internal set
    /** This video has captions. */
    var hasWords by mutableStateOf(false)
        internal set

    fun turnSound(on: Boolean) {
        sound = on
        val e = exo ?: return
        hear(e)
        // Its sound wasn't loaded until now.
        holds[e]?.let { (w, p) -> if (on) { e.setMediaSource(source(w, p), e.currentPosition); e.prepare(); e.play() } }
        // The next one was readied without it, or with it.
        if (spareId != null) { spareId = null; spare?.run { stop(); clearMediaItems() } }
    }
    fun turnCaptions(on: Boolean) { words = on }

    /** Without sound its file isn't even opened: that's one line less to wait for. */
    internal fun source(w: Watch, p: VideoSource) = Sources.build(VidsApp.app.player.dataSources, if (sound) w else w.copy(audioUrl = ""), p, null)

    internal fun hear(e: ExoPlayer) {
        e.volume = if (sound) 1f else 0f
        e.setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), sound)
    }

    /** The uppermost one that's wholly in sight, between [top] and [bottom]; one that plays there already plays on. */
    internal fun first(top: Float, bottom: Float): Video? = at.values.filter { (v, r) -> !v.live && !v.short && r.height > 0 && r.top >= top - 2 && r.bottom <= bottom + 2 }
        .let { seen -> seen.firstOrNull { it.first.id == on } ?: seen.minWithOrNull(compareBy({ it.second.top }, { it.second.left })) }?.first

    companion object {
        private var playing: SilentStage? = null
        internal fun now(s: SilentStage?) { playing = s }
        /** How far the preview of [id] is, so that opening it goes on from there. */
        fun placeOf(id: String): Long? = playing?.takeIf { it.on == id && it.shows }?.exo?.currentPosition?.takeIf { it > 2_000 }
    }
}

internal val LocalSilent = staticCompositionLocalOf<SilentStage?> { null }

/** Small enough for a list, and cheap to load. */
internal fun silentPicture(all: List<VideoSource>): VideoSource? = all.filter { it.height in 200..500 && !Quality.isHdr(it.codec) && Codecs.canPlay(it) }.minByOrNull { kotlin.math.abs(it.height - 360) }

/** Lets the videos of [list] play by themselves once it stands still. [order]: the videos in it, from the top. */
@Composable
internal fun WithSilent(list: LazyListState, nav: Nav, order: List<Video>, content: @Composable () -> Unit) {
    val app = VidsApp.app
    val on by app.settings.preview.flow.collectAsState()
    val wifiOnly by app.settings.previewWifi.flow.collectAsState()
    val main by app.player.video.collectAsState()
    val mainPlays by app.player.playing.collectAsState()
    val mainLoads by app.player.loading.collectAsState()
    val ctx = LocalContext.current
    val stage = remember { SilentStage() }
    val row by rememberUpdatedState(order)
    val view = LocalView.current
    val head = with(LocalDensity.current) { videoHeader.toPx() }
    val foot = with(LocalDensity.current) { LocalDock.current.toPx() }
    val life = LocalLifecycleOwner.current.lifecycle
    // Something paused in the small player doesn't stand in its way.
    val may = on && (main == null || !mainPlays && !mainLoads) && !nav.watchOpen && nav.stack.isEmpty()
    val details = app.player.details
    fun allowed() = !(wifiOnly && app.player.metered() || app.remote.on || app.player.carThere || ctx.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true)
    fun fits(v: Video) = !v.live && !v.short
    /** The ones that come after [id]. */
    fun after(id: String, n: Int) = row.indexOfFirst { it.id == id }.let { i -> if (i < 0) emptyList() else row.drop(i + 1).filter(::fits).take(n) }
    fun player(): ExoPlayer = Sources.previewPlayer(ctx, app.player.dataSources).also { e ->
        e.addListener(object : Player.Listener {
            private val mine get() = e === stage.exo && stage.on != null
            override fun onRenderedFirstFrame() { if (mine) stage.shows = true }
            override fun onVideoSizeChanged(s: VideoSize) { if (mine && s.height > 0) stage.ratio = s.width * s.pixelWidthHeightRatio / s.height }
            // Over: its picture comes back.
            override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED && mine) stop(stage) }
            override fun onPlayerError(x: androidx.media3.common.PlaybackException) {
                stage.holds[e]?.first?.video?.id?.let(details::forgetLinks)
                if (mine) stop(stage) else if (e === stage.spare) stage.spareId = null
            }
        })
    }
    /** Where you stopped watching it, else the start. */
    fun from(v: Video) = app.library.position(v.id).takeIf { it > 5_000 && it < v.durationSec * 1000 - 15_000 } ?: 0L
    fun load(e: ExoPlayer, v: Video, w: Watch, p: VideoSource) { stage.holds[e] = w to p; stage.hear(e); e.setMediaSource(stage.source(w, p), from(v)); e.prepare() }

    LaunchedEffect(may, wifiOnly) {
        if (!may) return@LaunchedEffect
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                snapshotFlow { list.isScrollInProgress to list.layoutInfo.totalItemsCount }.collectLatest { (moves, _) ->
                    if (moves) {
                        var seen = emptySet<String>()
                        while (true) {
                            delay(120)
                            // It plays on until it leaves the screen.
                            val r = stage.at[stage.on]?.second
                            if (stage.on != null && (r == null || r.bottom < head + r.height * 0.4f || r.top > view.height - foot - r.height * 0.4f)) stop(stage)
                            // Links for what stays in sight, not for all that flies past.
                            val now = stage.at.values.filter { (v, _) -> fits(v) }.mapTo(HashSet()) { it.first.id }
                            if (allowed()) now.filter { it in seen }.forEach(details::linksAhead)
                            seen = now
                        }
                    }
                    delay(90)
                    if (!allowed()) { stop(stage); return@collectLatest }
                    val v = stage.first(head * (1f - nav.bars.away), view.height - foot) ?: return@collectLatest
                    details.linksAhead(v.id); after(v.id, 3).forEach { details.linksAhead(it.id) }
                    try {
                        if (v.id != stage.on) {
                            stop(stage)
                            val ready = stage.spare?.takeIf { stage.spareId == v.id }
                            if (ready != null) { stage.spare = stage.exo; stage.exo = ready; stage.spareId = null }
                            else {
                                val w = details.links(v.id)
                                val p = silentPicture(w.sources) ?: return@collectLatest
                                val e = stage.exo ?: player().also { stage.exo = it }
                                load(e, v, w, p)
                            }
                            val e = stage.exo!!
                            stage.hear(e)
                            e.videoSize.let { s -> if (s.height > 0) stage.ratio = s.width * s.pixelWidthHeightRatio / s.height }
                            stage.hasWords = spoken(stage.holds[e]!!.first.captions) != null; stage.said = ""
                            stage.on = v.id
                            SilentStage.now(stage)
                            e.play()
                        }
                        // Once it runs: the next one is made ready, and this one's page, should you tap it.
                        suspend fun shown() { var waited = 0; while (!stage.shows && stage.on == v.id && waited < 5_000) { delay(100); waited += 100 } }
                        shown()
                        if (!stage.shows) {
                            // The quick links led nowhere: once more, the long way.
                            stop(stage); details.forgetLinks(v.id)
                            val w = details.get(v.id); val p = silentPicture(w.sources) ?: return@collectLatest
                            val e = stage.exo ?: player().also { stage.exo = it }
                            load(e, v, w, p); stage.on = v.id; e.play()
                            shown()
                            if (!stage.shows) { stop(stage); return@collectLatest }
                        }
                        delay(400)
                        val next = after(v.id, 1).firstOrNull()
                        if (next != null && stage.spareId != next.id) {
                            val w = details.links(next.id)
                            silentPicture(w.sources)?.let { p -> val s = stage.spare ?: player().also { stage.spare = it }; s.playWhenReady = false; stage.spareId = next.id; load(s, next, w, p) }
                        }
                        delay(600); details.ahead(v.id)
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { if (stage.on == null) stop(stage) }
                }
            } finally { stop(stage); stage.spareId = null; stage.spare?.run { stop(); clearMediaItems() } }
        }
    }
    // Without sound three minutes are enough to see what it is.
    LaunchedEffect(stage.on, stage.sound) { if (stage.on != null && !stage.sound) { delay(180_000); stop(stage) } }
    DisposableEffect(Unit) { onDispose { SilentStage.now(null); stage.on = null; listOf(stage.exo, stage.spare).forEach { it?.release() }; stage.exo = null; stage.spare = null; stage.holds.clear() } }
    CompositionLocalProvider(LocalSilent provides if (on) stage else null, content = content)
}

/** What's said at [ms]; a line goes when the next comes, or after six seconds. */
internal fun saidAt(all: List<com.keval.music.core.vids.Said>, ms: Long): String {
    var a = 0; var b = all.size
    while (a < b) { val m = (a + b) / 2; if (all[m].ms <= ms) a = m + 1 else b = m }
    return all.getOrNull(a - 1)?.takeIf { ms - it.ms < 6_000 }?.text.orEmpty()
}

/** The captions in the language that's spoken: people's own before a machine's. */
internal fun spoken(all: List<com.keval.music.core.vids.Caption>): com.keval.music.core.vids.Caption? {
    val l = all.filter { it.mime.contains("vtt") }
    val auto = l.firstOrNull { it.auto }
    fun lang(t: String) = t.substringBefore('-').lowercase()
    return l.firstOrNull { !it.auto && auto != null && lang(it.tag) == lang(auto.tag) } ?: auto ?: l.firstOrNull { it.tag.startsWith("en") } ?: l.firstOrNull()
}

private fun stop(s: SilentStage) { s.on = null; s.shows = false; s.said = ""; s.exo?.run { stop(); clearMediaItems() } }

/** Over a video's picture in a list: says where it is, and is the moving picture when it's the one that plays. */
@Composable
internal fun SilentPicture(v: Video, modifier: Modifier) {
    val stage = LocalSilent.current ?: return
    DisposableEffect(v.id) { onDispose { stage.at.remove(v.id) } }
    Box(modifier.onGloballyPositioned { stage.at[v.id] = v to it.boundsInWindow() }, contentAlignment = Alignment.Center) {
        if (stage.on != v.id) return@Box
        val seen by animateFloatAsState(if (stage.shows) 1f else 0f, tween(260), label = "silent")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen }.background(Color.Black), contentAlignment = Alignment.Center) {
            val exo = stage.exo ?: return@Box
            key(exo) { AndroidView({ c -> TextureView(c).also { exo.setVideoTextureView(it) } }, (if (stage.ratio >= 16f / 9f) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()).aspectRatio(stage.ratio), onRelease = { exo.clearVideoTextureView(it) }) }
            var pos by remember { mutableLongStateOf(0L) }
            var dur by remember { mutableLongStateOf(0L) }
            var lines by remember { mutableStateOf<List<com.keval.music.core.vids.Said>>(emptyList()) }
            // By themselves, so that captions that don't come never hold up the picture.
            LaunchedEffect(exo, stage.shows) {
                val c = stage.holds[exo]?.first?.captions?.let(::spoken)
                if (stage.shows && c != null && lines.isEmpty()) lines = withContext(Dispatchers.IO) { runCatching { VidsApp.app.extras.transcript(c.url) }.getOrDefault(emptyList()) }
            }
            LaunchedEffect(exo) { while (true) { pos = exo.currentPosition.coerceAtLeast(0); dur = exo.duration.coerceAtLeast(0); stage.said = saidAt(lines, pos); delay(250) } }
            PreviewOver(stage, pos, dur, exo.bufferedPosition.coerceAtLeast(0)) { exo.seekTo(it); pos = it }
        }
    }
}

@Composable
private fun PreviewKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) = Box(Modifier.size(44.dp).clickable(remember { MutableInteractionSource() }, null, onClick = onClick), contentAlignment = Alignment.Center) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(18.dp)) }
}

/** What lies over a preview, as on YouTube: sound and captions, the time that's left, and the red line. */
@Composable
internal fun PreviewOver(stage: SilentStage, pos: Long, dur: Long, buffered: Long, onSeek: (Long) -> Unit) = Box(Modifier.fillMaxSize()) {
    if (stage.captions && stage.said.isNotBlank()) Text(
        stage.said, color = Color.White, style = Type.button.copy(fontSize = 13.5.sp, lineHeight = 18.sp), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.BottomCenter).padding(start = 40.dp, end = 40.dp, bottom = 26.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xBF000000)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
    Column(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
        PreviewKey(if (stage.sound) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (stage.sound) "Turn the sound off" else "Turn the sound on") { stage.turnSound(!stage.sound) }
        if (stage.hasWords) PreviewKey(if (stage.captions) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaption, if (stage.captions) "Hide captions" else "Show captions") { stage.turnCaptions(!stage.captions) }
    }
    if (dur > 0) {
        TimeBadge(VidsText.duration((dur - pos).coerceAtLeast(0) / 1000).ifBlank { "0:00" }, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 18.dp))
        SeekBar(pos, dur, buffered, emptyList(), active = true, onSeek = onSeek, modifier = Modifier.align(Alignment.BottomStart).offset(y = 9.dp).fillMaxWidth())
    }
}
