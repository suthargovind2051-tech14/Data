package com.keval.vids.ui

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
    internal var exo: ExoPlayer? = null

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

    fun turnSound(on: Boolean) { sound = on; hear() }
    fun turnCaptions(on: Boolean) { words = on }

    /** Sound only loads, and only takes the speaker from other apps, once it's on. */
    internal fun hear() {
        val e = exo ?: return
        e.volume = if (sound) 1f else 0f
        e.setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), sound)
        e.trackSelectionParameters = e.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !sound).build()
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

/** Lets the videos of [list] play silently once it stands still. */
@Composable
internal fun WithSilent(list: LazyListState, nav: Nav, content: @Composable () -> Unit) {
    val app = VidsApp.app
    val on by app.settings.preview.flow.collectAsState()
    val wifiOnly by app.settings.previewWifi.flow.collectAsState()
    val main by app.player.video.collectAsState()
    val mainPlays by app.player.playing.collectAsState()
    val mainLoads by app.player.loading.collectAsState()
    val ctx = LocalContext.current
    val stage = remember { SilentStage() }
    val view = LocalView.current
    val head = with(LocalDensity.current) { videoHeader.toPx() }
    val foot = with(LocalDensity.current) { LocalDock.current.toPx() }
    val life = LocalLifecycleOwner.current.lifecycle
    // Something paused in the small player doesn't stand in its way.
    val may = on && (main == null || !mainPlays && !mainLoads) && !nav.watchOpen && nav.stack.isEmpty()
    LaunchedEffect(may, wifiOnly) {
        if (!may) return@LaunchedEffect
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                snapshotFlow { list.isScrollInProgress to list.layoutInfo.totalItemsCount }.collectLatest { (moves, _) ->
                    if (moves) {
                        // It plays on until it leaves the screen.
                        while (true) { delay(120); val r = stage.at[stage.on]?.second; if (stage.on != null && (r == null || r.bottom < head + r.height * 0.4f || r.top > view.height - foot - r.height * 0.4f)) stop(stage) }
                    }
                    delay(700)
                    if (wifiOnly && app.player.metered() || app.remote.on || app.player.carThere || ctx.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) { stop(stage); return@collectLatest }
                    val v = stage.first(head * (1f - nav.bars.away), view.height - foot) ?: return@collectLatest
                    if (v.id == stage.on) return@collectLatest
                    stop(stage)
                    try {
                        val w = app.player.details.get(v.id)
                        val p = silentPicture(w.sources) ?: return@collectLatest
                        if (w.hls.isNotBlank()) return@collectLatest
                        val exo = stage.exo ?: Sources.newPlayer(ctx, app.player.dataSources, focus = false).also { e ->
                            e.addListener(object : Player.Listener {
                                override fun onRenderedFirstFrame() { stage.shows = stage.on != null }
                                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) stage.ratio = s.width * s.pixelWidthHeightRatio / s.height }
                                override fun onCues(c: androidx.media3.common.text.CueGroup) { stage.said = c.cues.mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotEmpty() }.joinToString("\n") }
                                // Over: its picture comes back.
                                override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) stop(stage) }
                                override fun onPlayerError(x: androidx.media3.common.PlaybackException) = stop(stage)
                            })
                            stage.exo = e
                        }
                        stage.hear()
                        stage.on = v.id
                        val c = spoken(w.captions)
                        stage.hasWords = c != null; stage.said = ""
                        SilentStage.now(stage)
                        // Where you stopped watching it, else from the start.
                        val from = app.library.position(v.id).takeIf { it > 5_000 && it < w.video.durationSec * 1000 - 15_000 } ?: 0L
                        exo.setMediaSource(Sources.build(app.player.dataSources, w, p, c), from)
                        exo.prepare(); exo.play()
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { stop(stage) }
                }
            } finally { stop(stage) }
        }
    }
    // Without sound three minutes are enough to see what it is.
    LaunchedEffect(stage.on, stage.sound) { if (stage.on != null && !stage.sound) { delay(180_000); stop(stage) } }
    DisposableEffect(Unit) { onDispose { SilentStage.now(null); stage.on = null; stage.exo?.release(); stage.exo = null } }
    CompositionLocalProvider(LocalSilent provides if (on) stage else null, content = content)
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
            AndroidView({ c -> TextureView(c).also { stage.exo?.setVideoTextureView(it) } }, (if (stage.ratio >= 16f / 9f) Modifier.fillMaxWidth() else Modifier.fillMaxHeight()).aspectRatio(stage.ratio), onRelease = { stage.exo?.clearVideoTextureView(it) })
            val exo = stage.exo ?: return@Box
            var pos by remember { mutableLongStateOf(0L) }
            var dur by remember { mutableLongStateOf(0L) }
            LaunchedEffect(Unit) { while (true) { pos = exo.currentPosition.coerceAtLeast(0); dur = exo.duration.coerceAtLeast(0); delay(250) } }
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
