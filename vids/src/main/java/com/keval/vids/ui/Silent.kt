package com.keval.vids.ui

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
import androidx.compose.ui.platform.LocalConfiguration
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

/** The one video in a list that plays without sound: the one you stopped on. */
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

    /** The one nearest to the middle that's wholly in sight, between [top] and [bottom]. */
    internal fun nearest(top: Float, bottom: Float): Video? = at.values.filter { (v, r) -> !v.live && !v.short && r.height > 0 && r.top >= top - 2 && r.bottom <= bottom + 2 }
        .minByOrNull { (_, r) -> kotlin.math.abs(r.center.y - (top + bottom) / 2) + r.left / 100f }?.first
}

internal val LocalSilent = staticCompositionLocalOf<SilentStage?> { null }

/** Small enough for a list, and cheap to load. */
internal fun silentPicture(all: List<VideoSource>): VideoSource? = all.filter { it.height in 200..500 && !Quality.isHdr(it.codec) && Codecs.canPlay(it) }.minByOrNull { kotlin.math.abs(it.height - 360) }

/** Lets the videos of [list] play silently once it stands still. */
@Composable
internal fun WithSilent(list: LazyListState, nav: Nav, content: @Composable () -> Unit) {
    val app = VidsApp.app
    val mode by app.settings.silentPlay.flow.collectAsState()
    val main by app.player.video.collectAsState()
    val ctx = LocalContext.current
    val stage = remember { SilentStage() }
    val tall = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val head = with(LocalDensity.current) { videoHeader.toPx() }
    val foot = with(LocalDensity.current) { 56.dp.toPx() }
    val life = LocalLifecycleOwner.current.lifecycle
    val may = mode > 0 && main == null && !nav.watchOpen && nav.stack.isEmpty()
    LaunchedEffect(may, mode) {
        if (!may) return@LaunchedEffect
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                snapshotFlow { list.isScrollInProgress to list.layoutInfo.totalItemsCount }.collectLatest { (moves, _) ->
                    if (moves) {
                        // It plays on until it leaves the screen.
                        while (true) { delay(120); val r = stage.at[stage.on]?.second; if (stage.on != null && (r == null || r.bottom < head + r.height * 0.4f || r.top > tall - foot - r.height * 0.4f)) stop(stage) }
                    }
                    delay(700)
                    if (mode == 1 && app.player.metered() || app.remote.on || app.player.carThere || ctx.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) { stop(stage); return@collectLatest }
                    val v = stage.nearest(head * (1f - nav.bars.away), tall - foot) ?: return@collectLatest
                    if (v.id == stage.on) return@collectLatest
                    stop(stage)
                    try {
                        val w = app.player.details.get(v.id)
                        val p = silentPicture(w.sources) ?: return@collectLatest
                        if (w.hls.isNotBlank()) return@collectLatest
                        val exo = stage.exo ?: Sources.newPlayer(ctx, app.player.dataSources, focus = false).also { e ->
                            e.volume = 0f; e.repeatMode = Player.REPEAT_MODE_ONE
                            e.trackSelectionParameters = e.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
                            e.addListener(object : Player.Listener {
                                override fun onRenderedFirstFrame() { stage.shows = stage.on != null }
                                override fun onVideoSizeChanged(s: VideoSize) { if (s.height > 0) stage.ratio = s.width * s.pixelWidthHeightRatio / s.height }
                            })
                            stage.exo = e
                        }
                        stage.on = v.id
                        // Only the picture: its sound isn't even loaded.
                        exo.setMediaSource(Sources.build(app.player.dataSources, w.copy(audioUrl = ""), p, null))
                        exo.prepare(); exo.play()
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { stop(stage) }
                }
            } finally { stop(stage) }
        }
    }
    // A minute is enough to see what it is.
    LaunchedEffect(stage.on) { if (stage.on != null) { delay(60_000); stage.exo?.pause() } }
    DisposableEffect(Unit) { onDispose { stage.on = null; stage.exo?.release(); stage.exo = null } }
    CompositionLocalProvider(LocalSilent provides if (mode > 0) stage else null, content = content)
}

private fun stop(s: SilentStage) { s.on = null; s.shows = false; s.exo?.run { stop(); clearMediaItems() } }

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
            Icon(Icons.AutoMirrored.Rounded.VolumeOff, "Plays without sound", tint = Color.White, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(Color(0x99000000)).padding(5.dp).size(16.dp))
        }
    }
}
