package com.keval.vids.ui

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.animation.core.spring
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.content.res.Configuration
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.ui.graphics.SolidColor
import com.keval.music.core.vids.PlaylistItem
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.ChannelTab
import com.keval.music.core.vids.Comment
import com.keval.music.core.vids.Feed
import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.Quality
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import com.keval.vids.player.QualityMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The video picture, drawn by Media3's view. */
@Composable
fun PlayerSurface(player: Player, modifier: Modifier = Modifier, zoom: ZoomState? = null) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                if (zoom != null) {
                    // A zoomed picture reaches over the frame it's fitted in; the subtitles stay where they are.
                    clipChildren = false
                    findViewById<ViewGroup>(androidx.media3.ui.R.id.exo_content_frame)?.clipChildren = false
                }
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                this.player = player
                // The screen stays on while a video plays, and may turn off once it's paused.
                keepScreenOn = player.playWhenReady
                val awake = object : Player.Listener {
                    override fun onEvents(p: Player, events: Player.Events) {
                        keepScreenOn = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE
                    }
                }
                player.addListener(awake)
                tag = Pair(player, awake)
            }
        },
        update = { view ->
            zoom?.let { z -> view.videoSurfaceView?.apply { scaleX = z.scale; scaleY = z.scale; translationX = z.at.x; translationY = z.at.y } }
            if (view.player !== player) view.player = player
        },
        onRelease = {
            @Suppress("UNCHECKED_CAST")
            (it.tag as? Pair<Player, Player.Listener>)?.let { (p, l) -> p.removeListener(l) }
            it.player = null
        },
        modifier = modifier,
    )
}

/** Where the picture is on the screen, so that picture-in-picture shrinks from there. */
object PictureAt {
    var rect: android.graphics.Rect? = null
        private set
    /** The same, for the picture flying there. */
    var now: androidx.compose.ui.geometry.Rect? = null
        private set
    /** Round for a cover, square for a video. */
    var corner: androidx.compose.ui.unit.Dp = 0.dp
        private set
    fun set(r: androidx.compose.ui.geometry.Rect, corner: androidx.compose.ui.unit.Dp = 0.dp) { if (!r.isEmpty) { now = r; this.corner = corner }; if (!r.isEmpty) rect = android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()) }
}

private val FLICK = 900.dp

private fun time(ms: Long): String = VidsText.duration(ms / 1000).ifBlank { "0:00" }

@Composable
fun WatchScreen(nav: Nav, host: Host) {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()
    val v = video ?: return
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // On its side the picture fills the screen, until you leave full screen for the page next to it.
    val film = filmShaped
    var left by remember(landscape, film) { mutableStateOf(!film) }
    val full = nav.fullscreen || (landscape && !left)
    var sheet by remember { mutableStateOf<String?>(null) }
    // The shape of the picture, known once it plays.
    val upright = rememberUpright(v)
    // A stream filmed upright fills an upright screen by itself, with its chat over it.
    var small by remember(v.id) { mutableStateOf(false) }
    val tallLive = v.live && upright && !landscape && !film && !small
    var locked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val closeAt = with(LocalDensity.current) { 150.dp.toPx() }
    val tall = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }

    LaunchedEffect(full, tallLive) { host.hideBars(full && !tallLive) }
    DisposableEffect(Unit) { nav.pull = 0f; onDispose { host.hideBars(false); nav.pull = 0f } }
    BackHandler {
        if (full && !tallLive) { left = true; nav.fullscreen = false; host.setFullscreen(false) } else nav.watchOpen = false
    }
    fun toggleFull() {
        left = full
        nav.fullscreen = !full
        host.setFullscreen(nav.fullscreen, upright)
    }

    if (tallLive) TallLive(v, nav, onSheet = { sheet = it }, onSmall = { small = true }) else if (full) {
        var pulled by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                detectVerticalDragGestures(onDragEnd = { if (pulled > closeAt * 0.8f) toggleFull(); pulled = 0f }, onDragCancel = { pulled = 0f }) { _, dy -> pulled += dy }
            },
        ) {
            PlayerBox(Modifier.fillMaxSize(), fullscreen = true, onCollapse = { toggleFull() }, onFullscreen = { toggleFull() }, onSheet = { if (it == "lock") locked = true else sheet = it }, locked = locked)
        }
    } else if (sideTabs) {
        // A wide screen out of full screen: the video and its details, with what's next beside it.
        Row(Modifier.fillMaxSize().aura(v.image).statusBarsPadding().navigationBarsPadding()) {
            // Never taller than its share: on a low, wide screen the picture would reach over the words below.
            val share = (LocalConfiguration.current.screenHeightDp * 0.72f).dp
            BoxWithConstraints(Modifier.weight(0.62f).fillMaxHeight()) { val tall = minOf(maxWidth * 9 / 16, share); Column(Modifier.fillMaxSize()) {
                PlayerBox(
                    Modifier.fillMaxWidth().height(tall).clipToBounds(), fullscreen = false,
                    onCollapse = { nav.watchOpen = false }, onFullscreen = { toggleFull() }, onSheet = { sheet = it },
                )
                WatchDetails(v, nav, onSheet = { sheet = it }, beside = true)
            } }
            UpNextColumn(nav, Modifier.weight(0.38f).fillMaxHeight())
        }
    } else {
        Column(
            Modifier.fillMaxSize()
                // Only moved, never faded: fading would black out the picture while it's dragged.
                .graphicsLayer { translationY = drag.value }
                .aura(v.image),
        ) {
            Box(
                Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding().pointerInput(Unit) {
                    // The player hangs on the finger: a flick closes it as well as a long pull, and it springs back otherwise.
                    val speed = VelocityTracker()
                    fun pulled() { nav.pull = (drag.value / tall).coerceIn(0f, 1f) }
                    fun home(v: Float) = scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 380f), initialVelocity = v) { pulled() } }
                    detectVerticalDragGestures(
                        onDragStart = { speed.resetTracking() },
                        onDragEnd = {
                            val v = speed.calculateVelocity().y
                            if (drag.value > closeAt && v > -FLICK.toPx() || v > FLICK.toPx()) nav.watchOpen = false else home(v)
                        },
                        onDragCancel = { home(0f) },
                    ) { change, dy ->
                        change.consume()
                        // Its place on the screen, not in the player, which moves along with the finger.
                        speed.addPosition(change.uptimeMillis, Offset(0f, drag.value + change.position.y))
                        scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)); pulled() }
                    }
                },
            ) {
                PlayerBox(
                    // An upright video gets a taller box than a wide one.
                    Modifier.fillMaxWidth().aspectRatio(if (upright) 0.98f else 16f / 9f), fullscreen = false,
                    onCollapse = { nav.watchOpen = false }, onFullscreen = { if (upright && v.live) small = false else toggleFull() }, onSheet = { sheet = it },
                )
            }
            Box(Modifier.weight(1f)) {
                Ambient(player.watch.collectAsState().value?.glances, Modifier.fillMaxWidth().height(330.dp))
                Box(Modifier.arrive(y = 36.dp, ms = 460)) { WatchDetails(v, nav, onSheet = { sheet = it }) }
            }
        }
    }
    if (locked) LockCover { locked = false }
    when (sheet) {
        "lock" -> LaunchedEffect(Unit) { sheet = null; if (!full && !tallLive) toggleFull(); locked = true }
        "sleep" -> SleepSheet(song = false) { sheet = null }
        "transcript" -> TranscriptSheet { sheet = null }
        "settings" -> SettingsSheet(onDismiss = { sheet = null }, open = { sheet = it })
        "quality" -> QualitySheet(onDismiss = { sheet = null }, open = { sheet = it }, onSettings = { sheet = null; nav.push(Page.Settings) })
        "advanced" -> AdvancedSheet(onDismiss = { sheet = null })
        "speed" -> SpeedSheet(onDismiss = { sheet = null })
        "captions" -> CaptionsSheet(onDismiss = { sheet = null })
        "comments" -> CommentsSheet(v.id, onDismiss = { sheet = null })
        "tv" -> LaunchedEffect(Unit) { sheet = null; nav.tvOpen = true }
        "description" -> DescriptionSheet(v, nav, onDismiss = { sheet = null }, onTranscript = { sheet = "transcript" })
    }
}

/** The Mix or playlist playing: its name, your place in it and what's next; a tap opens the whole list. */
@Composable
private fun QueuePanel(nav: Nav) {
    val up by VidsApp.app.player.upNext.collectAsState()
    if (up.title.isBlank() || up.place <= 0 || up.queue.size < 2) return
    var open by remember(up.title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(V.chip).animateContentSize(tween(260, easing = Motion.IN))) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(up.left.firstOrNull()?.let { "Next: " + it.title } ?: up.title, style = Type.rowTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (up.mix.isNotBlank()) up.title else up.title + " · " + up.place + "/" + up.queue.size, style = Type.meta, color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (open) "Close the list" else "Show the list", tint = V.ink, modifier = Modifier.size(26.dp))
        }
        if (open) {
            val list = rememberLazyListState(initialFirstVisibleItemIndex = (up.place - 1).coerceAtLeast(0))
            LazyColumn(Modifier.fillMaxWidth().height(300.dp), state = list) {
                items(up.queue, key = { it.id }) { v ->
                    val now = v.id == up.current?.id
                    Box(Modifier.background(if (now) V.ink.copy(alpha = 0.08f) else Color.Transparent)) { VideoRow(v, onClick = { if (!now) nav.openVideo(v) }, thumb = 104.dp) }
                }
            }
        }
    }
}

/** What YouTube suggests next, beside the video on a wide screen. */
@Composable
private fun UpNextColumn(nav: Nav, modifier: Modifier) {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()
    val side by player.side.collectAsState()
    var menu by remember { mutableStateOf<Video?>(null) }
    val list = rememberLazyListState()
    val thumb = if (LocalConfiguration.current.screenWidthDp < 760) 104.dp else 132.dp
    LaunchedEffect(video?.id) { list.scrollToItem(0) }
    LazyColumn(modifier, state = list, contentPadding = PaddingValues(vertical = 8.dp)) {
        item(key = "queue") { QueuePanel(nav) }
        if (side.note.isNotBlank()) item(key = "note") { NoteBar(side.note) { player.reloadSide() } }
        if (side.loading) item { SkeletonCards(5, rows = true) }
        else {
            items(side.items, key = { hitKey(it) }) { h ->
                when (h) {
                    is Hit.V -> VideoRow(h.video, onClick = { nav.openVideo(h.video) }, onMore = { menu = h.video }, thumb = thumb)
                    is Hit.P -> PlaylistRow(h.playlist, thumb = thumb) { nav.openList(h.playlist) }
                    is Hit.S -> ShortsShelf(h.shorts) { s -> nav.openVideo(s.copy(short = true), h.shorts, "Shorts") }
                    is Hit.C -> Unit
                }
            }
            item(key = "more") { LaunchedEffect(side.items.size) { player.loadMoreRelated() }; Spacer(Modifier.height(24.dp)) }
        }
    }
    menu?.let { r -> VideoMenu(r, onDismiss = { menu = null }, onChannel = { nav.openChannel(r.channelUrl, r.channel) }) }
}

@Composable
private fun PlayerBox(
    modifier: Modifier,
    fullscreen: Boolean,
    onCollapse: () -> Unit,
    onFullscreen: () -> Unit,
    onSheet: (String) -> Unit,
    /** The screen is locked: no buttons show. */
    locked: Boolean = false,
) {
    val app = VidsApp.app
    val player = app.player
    val exo = player.exo
    val video by player.video.collectAsState()
    val watch by player.watch.collectAsState()
    val playing by player.playing.collectAsState()
    val buffering by player.buffering.collectAsState()
    val loading by player.loading.collectAsState()
    val error by player.error.collectAsState()
    val source by player.source.collectAsState()
    val caption by player.caption.collectAsState()
    val coming by player.coming.collectAsState()
    val skips by player.skips.collectAsState()
    var held by remember(video?.id) { mutableStateOf<Float?>(null) }
    // A song's music video goes on as the Music side is set.
    val asSong = player.upNext.collectAsState().value.song
    val goesOn = if (asSong) app.settings.musicAutoplay else app.settings.autoplay
    val autoplay by goesOn.flow.collectAsState()
    val skipSec by app.settings.skipSec.flow.collectAsState()
    var controls by remember { mutableStateOf(true) }
    var poke by remember { mutableIntStateOf(0) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var seekSide by remember { mutableIntStateOf(0) }
    var seekTotal by remember { mutableIntStateOf(0) }
    var seekKey by remember { mutableIntStateOf(0) }
    // After skipping ahead: where people go back to most.
    var peak by remember(video?.id) { mutableStateOf<Long?>(null) }
    var peakKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(peakKey) { if (peak != null) { delay(4_000); peak = null } }
    val replayed by player.replayed.collectAsState()
    val zoomScope = rememberCoroutineScope()
    val zoom = remember { ZoomState(zoomScope) }
    var ratio by remember { mutableFloatStateOf(exo.videoSize.let { if (it.height > 0) it.width * it.pixelWidthHeightRatio / it.height else 16f / 9f }) }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onVideoSizeChanged(s: androidx.media3.common.VideoSize) { if (s.height > 0) ratio = s.width * s.pixelWidthHeightRatio / s.height }
        }
        exo.addListener(l); onDispose { exo.removeListener(l) }
    }
    LaunchedEffect(video?.id) { zoom.reset() }
    var zoomShown by remember { mutableStateOf(false) }
    LaunchedEffect(zoom.changes) { if (zoom.changes > 0) { controls = false; zoomShown = true; delay(900); zoomShown = false } }
    val hands = LocalHapticFeedback.current
    LaunchedEffect(zoom.ticks) { if (zoom.ticks > 0) hands.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    LaunchedEffect(Unit) {
        while (true) {
            pos = exo.currentPosition.coerceAtLeast(0)
            dur = exo.duration.coerceAtLeast(0)
            buffered = exo.bufferedPosition.coerceAtLeast(0)
            delay(250)
        }
    }
    LaunchedEffect(locked) { if (locked) controls = false }
    LaunchedEffect(controls, playing, poke) { if (controls && playing) { delay(3_000); controls = false } }
    LaunchedEffect(seekKey) { if (seekSide != 0) { delay(700); seekSide = 0; seekTotal = 0 } }

    fun seek(side: Int) {
        player.seekBy(side * skipSec * 1000L)
        pos = exo.currentPosition.coerceAtLeast(0)
        seekTotal = if (seekSide == side) seekTotal + skipSec else skipSec
        seekSide = side
        seekKey++
        controls = false
        if (side > 0) player.nextPeak()?.let { peak = it; peakKey++ }
    }

    Box(
        modifier.background(Color.Black).onGloballyPositioned { PictureAt.set(it.boundsInWindow()); zoom.measure(Size(it.size.width.toFloat(), it.size.height.toFloat()), ratio) }.clipToBounds().pinchToZoom(zoom).pointerInput(skipSec) {
            detectTapGestures(
                // Held down it plays at 2x, until the finger lifts.
                onLongPress = { player.hurry(true); if (player.hurried.value) { controls = false; hands.performHapticFeedback(HapticFeedbackType.LongPress) } },
                onPress = { try { tryAwaitRelease() } finally { player.hurry(false) } },
                onTap = { if (seekSide != 0) { seek(if (it.x < size.width / 2f) -1 else 1) } else { controls = !controls; poke++ } },
                onDoubleTap = { o ->
                    when {
                        o.x < size.width * 0.4f -> seek(-1)
                        o.x > size.width * 0.6f -> seek(1)
                        else -> player.toggle()
                    }
                },
            )
        },
    ) {
        val showPicture = watch != null && error == null
        LaunchedEffect(ratio) { PictureAt.now?.let { zoom.measure(it.size, ratio) } }
        if (showPicture) PlayerSurface(exo, Modifier.fillMaxSize(), zoom = zoom)
        // The video's picture stays until its first moment is drawn, and then fades into it.
        var drawn by remember(video?.id) { mutableStateOf(!player.loading.value && exo.playbackState == Player.STATE_READY) }
        DisposableEffect(video?.id) {
            val l = object : Player.Listener { override fun onRenderedFirstFrame() { drawn = true } }
            exo.addListener(l); onDispose { exo.removeListener(l) }
        }
        val poster = !showPicture || (loading && source == null && watch?.hls.isNullOrBlank()) || !drawn
        val shade by animateFloatAsState(if (poster) 1f else 0f, tween(if (poster) 0 else 220), label = "poster")
        if (shade > 0f) video?.let {
            AsyncImage(it.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shade })
        }
        if ((loading || buffering) && error == null && !controls) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center).size(44.dp))
        }

        AnimatedVisibility(zoomShown, enter = fadeIn(tween(90)), exit = fadeOut(tween(220)), modifier = Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 24.dp else 14.dp)) {
            val label = when { zoom.scale <= 1.005f -> "Original"; zoom.filled -> "Zoomed to fill"; else -> String.format(Locale.US, "%.1fx", zoom.scale) }
            Text(label, color = Color.White, style = Type.button, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xB3000000)).padding(horizontal = 14.dp, vertical = 7.dp))
        }

        val official = Official.fits(error) && !asSong
        if (official) video?.let { OfficialPlayer(it.id, Modifier.fillMaxSize()) }
        else if (error != null && error != "retry") {
            Column(
                Modifier.fillMaxSize().background(Color(0xE6000000)).padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(error ?: "", color = Color.White, style = Type.body, textAlign = TextAlign.Center)
                Text(
                    "Tap to retry", color = Color.White, style = Type.button,
                    modifier = Modifier.padding(top = 14.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)).clickable { player.retry() }.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        AnimatedVisibility(controls && error == null && coming == null, enter = fadeIn(tween(120)), exit = fadeOut(tween(200)), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                // Top: minimise, then autoplay, captions, settings.
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = if (fullscreen) 10.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCollapse) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Minimise", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    if (fullscreen) Text(video?.title.orEmpty(), color = Color.White, style = Type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                    if (fullscreen) IconButton(onClick = { onSheet("lock") }) { Icon(Icons.Outlined.Lock, "Lock screen", tint = Color.White, modifier = Modifier.size(22.dp)) }
                    if (fullscreen) IconButton(onClick = { zoom.toggleFill() }) { Text(if (zoom.zoomed) "Fit" else "Fill", color = Color.White, style = Type.button) }
                    AutoplaySwitch(autoplay) { goesOn.value = !autoplay }
                    IconButton(onClick = { onSheet("tv") }) { Icon(Icons.Outlined.Tv, "Play on TV", tint = Color.White, modifier = Modifier.size(23.dp)) }
                    IconButton(onClick = {
                        val list = watch?.captions.orEmpty().filter { it.mime.contains("vtt") }
                        when {
                            caption != null -> player.setCaption(null)
                            list.isEmpty() -> onSheet("captions")
                            else -> player.setCaption(list.firstOrNull { it.tag.startsWith("en") && !it.auto } ?: list.firstOrNull { it.tag.startsWith("en") } ?: list.first())
                        }
                        poke++
                    }) {
                        Icon(if (caption != null) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaption, "Captions", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                    IconButton(onClick = { onSheet("settings") }) { Icon(Icons.Outlined.Settings, "Settings", tint = Color.White, modifier = Modifier.size(24.dp)) }
                }
                // Middle: previous, play or pause, next.
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { player.previous(); poke++ }) { Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp)) }
                    Box(Modifier.size(60.dp).clip(CircleShape).background(Color(0x4D000000)).press(to = 0.88f) { player.toggle(); poke++ }, contentAlignment = Alignment.Center) {
                        if ((loading || buffering) && error == null) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(44.dp))
                        else PlayPauseIcon(playing, Color.White, Modifier.size(44.dp))
                    }
                    IconButton(onClick = { player.next() }) { Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp)) }
                }
                // Bottom: time and full screen.
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 4.dp, bottom = if (fullscreen) 34.dp else 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val live = watch?.hls?.isNotBlank() == true
                    if (live) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(V.red))
                        Text("  LIVE", color = Color.White, style = Type.meta.copy(fontWeight = FontWeight.Medium))
                    } else {
                        Text(time(pos), color = Color.White, style = Type.meta.copy(fontWeight = FontWeight.Medium))
                        Text(" / ${time(dur)}", color = Color(0xFFBBBBBB), style = Type.meta)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onFullscreen) {
                        Icon(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, "Full screen", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                }
            }
        }
        // Over the line while you look for a place: what people watch again.
        val lift by animateFloatAsState(if (controls && held != null) 1f else 0f, tween(180), label = "hill")
        if (lift > 0f && dur > 0) replayed?.let { r ->
            HeatHill(r, held ?: (pos.toFloat() / dur), Modifier.align(Alignment.BottomStart).padding(horizontal = if (fullscreen) 14.dp else 0.dp).padding(bottom = if (fullscreen) 31.dp else 3.dp).fillMaxWidth().height(if (fullscreen) 40.dp else 26.dp).graphicsLayer { alpha = lift; scaleY = lift; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) })
        }
        // The red bar along the bottom edge: a scrubber while the controls show, a thin line otherwise.
        if (dur > 0 && watch?.hls.isNullOrBlank() && coming == null) {
            SeekBar(
                pos, dur, buffered, watch?.chapters.orEmpty().map { it.startSec }, active = controls,
                onSeek = { exo.seekTo(it); pos = it; poke++ }, skips = skips, onDrag = { held = it; if (it != null) poke++ },
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = if (fullscreen) 14.dp else 0.dp)
                    .padding(bottom = if (fullscreen) 22.dp else 0.dp).offset(y = if (fullscreen) 0.dp else 6.dp),
            )
        }
        if (dur > 0) JumpPill(
            seekSide, seekTotal, pos.toFloat() / dur, big = false,
            Modifier.align(Alignment.BottomStart).padding(horizontal = if (fullscreen) 14.dp else 0.dp).padding(bottom = if (fullscreen) 17.dp else 1.dp),
        )
        // While you drag the red line: what's there.
        held?.let { h ->
            if (dur > 0) Glance(
                watch?.glances, (h * dur).toLong(), time((h * dur).toLong()), if (fullscreen) 208.dp else 148.dp,
                Modifier.align(Alignment.BottomStart).padding(horizontal = if (fullscreen) 14.dp else 8.dp).padding(bottom = if (fullscreen) 56.dp else 20.dp).along(h),
            )
        }
        SponsorSkipped(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (fullscreen) 78.dp else 54.dp))
        HurryPill(Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 24.dp else 14.dp))
        JumpAhead(peak, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (fullscreen) 78.dp else 54.dp)) { peak?.let { exo.seekTo(it); pos = it }; peak = null }
        Coming(coming, Modifier.fillMaxSize())
    }
}

/** The picture is taller than it's wide: a Short, or a video or stream filmed upright. */
@Composable
private fun rememberUpright(v: Video): Boolean = VidsApp.app.player.shape.collectAsState().value.let { if (it > 0f) it < 0.9f else v.short }

/** A live stream filmed upright, as on YouTube: all of the screen, who it is on top, and the chat running over it. */
@Composable
private fun TallLive(v: Video, nav: Nav, onSheet: (String) -> Unit, onSmall: () -> Unit) {
    val app = VidsApp.app
    val player = app.player
    val watch by player.watch.collectAsState()
    val data by app.library.data.collectAsState()
    val error by player.error.collectAsState()
    val loading by player.loading.collectAsState()
    val buffering by player.buffering.collectAsState()
    val playing by player.playing.collectAsState()
    val chat = rememberChat(v.id)
    var talk by remember { mutableStateOf(true) }
    var tapped by remember { mutableIntStateOf(0) }
    LaunchedEffect(tapped) { if (tapped > 0 && player.playing.value) { delay(2_200); tapped = 0 } }
    Box(Modifier.fillMaxSize().background(Color.Black).onGloballyPositioned { PictureAt.set(it.boundsInWindow()) }) {
        PlayerSurface(player.exo, Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { tapped++ } })
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x99000000), 0.18f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color(0xB3000000))))
        if ((loading || buffering) && error == null) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center).size(44.dp))
        else if (error != null && error != "retry") Column(Modifier.align(Alignment.Center).padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(error.orEmpty(), color = Color.White, style = Type.body, textAlign = TextAlign.Center)
            Text("Tap to retry", color = Color.White, style = Type.button, modifier = Modifier.padding(top = 14.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)).clickable { player.retry() }.padding(horizontal = 16.dp, vertical = 8.dp))
        } else AnimatedVisibility(tapped > 0 || !playing, enter = fadeIn(tween(120)), exit = fadeOut(tween(200)), modifier = Modifier.align(Alignment.Center)) {
            Box(Modifier.size(68.dp).clip(CircleShape).background(Color(0x66000000)).press(to = 0.88f) { player.toggle(); tapped++ }, contentAlignment = Alignment.Center) { PlayPauseIcon(playing, Color.White, Modifier.size(44.dp)) }
        }
        val subscribed = data.subs.any { it.url.trimEnd('/') == v.channelUrl.trimEnd('/') }
        val liked = data.likes(v.id)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav.watchOpen = false }) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimise", tint = Color.White, modifier = Modifier.size(30.dp)) }
                Row(Modifier.weight(1f).clickable(enabled = v.channelUrl.isNotBlank()) { nav.openChannel(v.channelUrl, v.channel) }, verticalAlignment = Alignment.CenterVertically) {
                    Avatar(v.channelAvatar, v.channel, 36.dp)
                    Column(Modifier.padding(start = 9.dp)) {
                        Text(v.channel, color = Color.White, style = Type.button, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(V.red))
                            val likes = watch?.likes?.takeIf { it >= 0 }?.let { VidsText.count(it + if (liked) 1 else 0) + " likes" }
                            Text("  " + listOfNotNull(VidsText.watching(v.views).ifBlank { "Live" }, likes).joinToString(" · "), color = Color(0xE6FFFFFF), style = Type.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (v.channelUrl.isNotBlank()) Text(
                    if (subscribed) "Subscribed" else "Subscribe", color = if (subscribed) Color.White else Color.Black, style = Type.button,
                    modifier = Modifier.padding(horizontal = 4.dp).press { app.library.toggleSub(Channel(v.channelUrl, v.channel, v.channelAvatar, watch?.subscribers ?: -1, v.verified)) }.clip(RoundedCornerShape(50)).background(if (subscribed) Color(0x40FFFFFF) else Color.White).padding(horizontal = 14.dp, vertical = 8.dp),
                )
                IconButton(onClick = { onSheet("settings") }) { Icon(Icons.Outlined.Settings, "Settings", tint = Color.White, modifier = Modifier.size(23.dp)) }
            }
            Spacer(Modifier.weight(1f))
            if (talk) ChatList(chat, over = true, Modifier.fillMaxWidth().fillMaxHeight(0.42f).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
                drawContent(); drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.22f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            })
            if (talk && chat.note.isNotBlank()) Text(chat.note, color = Color(0xD9FFFFFF), style = Type.meta, modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            Text(v.title, color = Color.White, style = Type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable { onSheet("description") }.padding(horizontal = 14.dp, vertical = 8.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (talk) "Hide chat" else "Show chat", color = Color.White, style = Type.button, modifier = Modifier.padding(start = 8.dp).press { talk = !talk }.clip(RoundedCornerShape(50)).background(Color(0x40FFFFFF)).padding(horizontal = 16.dp, vertical = 9.dp))
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { app.library.toggleLiked(v) }) { Icon(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like", tint = Color.White, modifier = Modifier.size(23.dp).hop(liked)) }
                IconButton(onClick = { onSheet("tv") }) { Icon(Icons.Outlined.Tv, "Play on TV", tint = Color.White, modifier = Modifier.size(23.dp)) }
                IconButton(onClick = onSmall) { Icon(Icons.Rounded.FullscreenExit, "Leave full screen", tint = Color.White, modifier = Modifier.size(27.dp)) }
            }
        }
    }
}

/** Sponsor parts on the red line. */
internal val SPONSOR = Color(0xFFFFC53D)

/**
 * How far you jumped, on the red line itself: its dot swells into a pill that counts on with every
 * tap and slides along, and nothing covers the picture. [side] is 0 when there's no jump.
 */
@Composable
internal fun JumpPill(side: Int, total: Int, frac: Float, big: Boolean, modifier: Modifier) {
    val red = V.red
    var told by remember { mutableStateOf(1 to 0) }
    if (side != 0) told = side to total
    val shown = animateFloatAsState(if (side != 0) 1f else 0f, if (side != 0) spring(dampingRatio = 0.62f, stiffness = 620f) else tween(150), label = "jump")
    val at = animateFloatAsState(frac.coerceIn(0f, 1f), tween(200, easing = Motion.ACROSS), label = "place")
    val beat = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(total, side) { if (side != 0) { beat.snapTo(1.16f); beat.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 700f)) } }
    val here by remember { androidx.compose.runtime.derivedStateOf { shown.value > 0.01f } }
    if (!here) return
    Box(modifier.fillMaxWidth()) {
        val (way, sec) = told
        val text = (if (way < 0) "\u2212" else "+") + if (sec >= 120) time(sec * 1000L) else "$sec"
        Box(
            Modifier.layout { m, c ->
                val p = m.measure(c.copy(minWidth = 0))
                // Inside the screen at both ends of the line.
                val x = (c.maxWidth * at.value - p.width / 2f).toInt().coerceIn(0, (c.maxWidth - p.width).coerceAtLeast(0))
                layout(c.maxWidth, p.height) {
                    p.placeWithLayer(x, 0) {
                        val s = shown.value * beat.value
                        scaleX = s; scaleY = s; alpha = (shown.value * 2f).coerceIn(0f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(((c.maxWidth * at.value - x) / p.width).coerceIn(0f, 1f), if (big) 0.5f else 1f)
                    }
                }
            }.height(if (big) 36.dp else 23.dp).clip(RoundedCornerShape(50)).background(red).padding(horizontal = if (big) 18.dp else 11.dp)
                .semantics(mergeDescendants = true) { contentDescription = "$sec seconds ${if (way < 0) "back" else "ahead"}" },
            contentAlignment = Alignment.Center,
        ) { Text(text, color = Color.White, style = Type.button.copy(fontWeight = FontWeight.Bold, fontSize = if (big) 20.sp else 13.5.sp)) }
    }
}

/** At the end of a video: what's next, and five seconds to say no. */
@Composable
private fun Coming(v: Video?, modifier: Modifier) {
    val player = VidsApp.app.player
    // It keeps its last video while it fades.
    var last by remember { mutableStateOf(v) }
    if (v != null) last = v
    AnimatedVisibility(v != null, enter = fadeIn(tween(240)), exit = fadeOut(tween(160)), modifier = modifier) {
        val next = last ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
            AsyncImage(next.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0xD6000000)))
            Column(Modifier.widthIn(max = 460.dp).padding(horizontal = 18.dp).arrive(key = next.id, y = 14.dp)) {
                Text("Up next", color = Color(0xCCFFFFFF), style = Type.button)
                Row(Modifier.padding(top = 9.dp).clickable { player.playComing() }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(132.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                        AsyncImage(next.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        ComingRing(next.id, 44.dp)
                    }
                    Column(Modifier.weight(1f).padding(start = 13.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(next.title, color = Color.White, style = Type.cardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(next.channel, color = Color(0xB3FFFFFF), style = Type.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.padding(top = 13.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).press { player.dropComing() }.height(40.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { Text("Cancel", color = Color.White, style = Type.button) }
                    Box(Modifier.weight(1f).press { player.playComing() }.height(40.dp).clip(RoundedCornerShape(50)).background(Color.White), contentAlignment = Alignment.Center) { Text("Play now", color = Color.Black, style = Type.button) }
                }
            }
        }
    }
}

/** The seconds left until the next video, with a ring that fills. */
@Composable
internal fun ComingRing(id: String, size: androidx.compose.ui.unit.Dp) {
    val all = com.keval.vids.player.VidsPlayer.COMING_MS
    val t = remember(id) { androidx.compose.animation.core.Animatable(0f) }
    var left by remember(id) { mutableIntStateOf((all / 1000).toInt()) }
    LaunchedEffect(id) { t.animateTo(1f, tween(all.toInt(), easing = androidx.compose.animation.core.LinearEasing)) }
    LaunchedEffect(id) { while (left > 1) { delay(1_000); left-- } }
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(0x99000000)).drawBehind {
            val w = 3.dp.toPx()
            val s = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val o = androidx.compose.ui.geometry.Offset(w, w); val z = Size(this.size.width - 2 * w, this.size.height - 2 * w)
            drawArc(Color(0x4DFFFFFF), 0f, 360f, false, o, z, style = s)
            drawArc(Color.White, -90f, 360f * t.value, false, o, z, style = s)
        },
        contentAlignment = Alignment.Center,
    ) { Text("$left", color = Color.White, style = Type.header.copy(fontSize = (size.value * 0.42f).sp)) }
}

/** The autoplay switch at the top of the player. */
@Composable
private fun AutoplaySwitch(on: Boolean, onToggle: () -> Unit) {
    Box(Modifier.size(width = 48.dp, height = 40.dp).clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 34.dp, height = 14.dp).clip(RoundedCornerShape(50)).background(Color(0x66FFFFFF)))
        Box(
            Modifier.offset(x = animateDpAsState(if (on) 9.dp else (-9).dp, tween(180, easing = Motion.IN), label = "autoplay").value).size(20.dp).clip(CircleShape).background(if (on) Color.White else Color(0xFF717171)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (on) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (on) "Autoplay is on" else "Autoplay is off", tint = if (on) Color.Black else Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
internal fun SeekBar(pos: Long, dur: Long, buffered: Long, chapters: List<Int>, active: Boolean, onSeek: (Long) -> Unit, modifier: Modifier, track: Color = Color(0x4DFFFFFF), loaded: Color = Color(0x80FFFFFF), skips: List<com.keval.music.core.vids.Skip> = emptyList(), onDrag: (Float?) -> Unit = {}) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val red = V.red
    val grab = animateFloatAsState(if (drag != null) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "grab")
    val knob = animateFloatAsState(if (active) 1f else 0f, tween(160), label = "knob")
    val frac = drag ?: (pos.toFloat() / dur).coerceIn(0f, 1f)
    val bufFrac = (buffered.toFloat() / dur).coerceIn(0f, 1f)
    Box(
        modifier.height(if (active) 24.dp else 12.dp)
            .pointerInput(dur, active) { if (active) detectTapGestures { o -> onSeek(((o.x / size.width).coerceIn(0f, 1f) * dur).toLong()) } }
            .pointerInput(dur, active) {
                if (active) detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f); onDrag(drag) },
                    onDragEnd = { drag?.let { onSeek((it * dur).toLong()) }; drag = null; onDrag(null) },
                    onDragCancel = { drag = null; onDrag(null) },
                ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f); onDrag(drag) }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height / 2
            val h = (3f + 2.5f * grab.value).dp.toPx()
            fun bar(from: Float, to: Float, c: Color) = drawRoundRect(c, Offset(size.width * from, y - h / 2), Size(size.width * (to - from), h), CornerRadius(0f))
            bar(0f, 1f, track)
            bar(0f, bufFrac, loaded)
            bar(0f, frac, red)
            skips.forEach { s -> bar((s.from.toFloat() / dur).coerceIn(0f, 1f), (s.to.toFloat() / dur).coerceIn(0f, 1f), SPONSOR) }
            if (active) chapters.drop(1).forEach { s ->
                val x = size.width * (s * 1000f / dur)
                drawRect(Color.Black, Offset(x - 1.dp.toPx(), y - h / 2), Size(2.dp.toPx(), h))
            }
            if (knob.value > 0f) drawCircle(red, radius = (6.5f + 3f * grab.value).dp.toPx() * knob.value, center = Offset(size.width * frac, y))
        }
    }
}

@Composable
private fun WatchDetails(v: Video, nav: Nav, onSheet: (String) -> Unit, beside: Boolean = false) {
    val app = VidsApp.app
    val player = app.player
    val lib = app.library
    val watch by player.watch.collectAsState()
    val side by player.side.collectAsState()
    val data by lib.data.collectAsState()
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf<Video?>(null) }
    val account = app.account
    val accountState by account.state.collectAsState()
    val dislikedSet by account.disliked.collectAsState()
    val disliked = v.id in dislikedSet
    var saving by remember { mutableStateOf(false) }
    var shareAt by remember(v.id) { mutableStateOf<Long?>(null) }
    shareAt?.let { at -> ShareSheet(v, at) { shareAt = null } }
    LaunchedEffect(v.id, accountState.signedIn) { account.checkRating(v) }
    var upNext by remember(v.id) { mutableStateOf("All") }
    val scope = rememberCoroutineScope()
    val comments = remember(v.id) { Pager(scope, { it.author + it.text.take(40) + it.time }) { app.catalog.comments(v.id) } }
    val fromChannel = remember(v.channelUrl) {
        Pager(scope, { it.id }) {
            val page = app.catalog.channel(v.channelUrl)
            app.catalog.channelTab(page, ChannelTab.VIDEOS).let { f -> Feed(f.items.mapNotNull { (it as? Hit.V)?.video }) }
        }
    }
    LaunchedEffect(v.id, watch != null) { if (watch != null && !v.live) comments.ensure() }
    LaunchedEffect(upNext) { if (upNext != "All") fromChannel.ensure() }
    val list = rememberLazyListState()
    LaunchedEffect(v.id) { list.scrollToItem(0) }
    val w = watch
    val columns = cardColumns

    val up by player.upNext.collectAsState()
    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
        // A song's music video: back to the song with its cover.
        if (up.song) item(key = "song") { Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) { SongOrVideo(true, nav) } }
        if (!up.song && !v.live) item(key = "official") { if (Official.fits(player.error.collectAsState().value)) OfficialRow(v, Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) }
        item(key = "title") {
            Column(Modifier.fillMaxWidth().clickable { onSheet("description") }.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)) {
                Text(v.title.ifBlank { up.queue.firstOrNull { it.id == v.id }?.title.orEmpty() }.ifBlank { if (player.error.collectAsState().value == null) "Loading" else "This video didn't open" }, style = Type.watchTitle, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val bits = listOfNotNull(
                        if (v.live) VidsText.watching(v.views).ifBlank { null } else VidsText.views(v.views).ifBlank { null },
                        v.uploaded.ifBlank { null },
                    )
                    Text(bits.joinToString("  "), style = Type.meta, color = V.ink2, maxLines = 1)
                    Text("  ...more", style = Type.meta.copy(fontWeight = FontWeight.Medium), color = V.ink)
                }
            }
        }
        item(key = "channel") {
            val subscribed = data.subs.any { it.url.trimEnd('/') == v.channelUrl.trimEnd('/') }
            Row(Modifier.fillMaxWidth().clickable { nav.openChannel(v.channelUrl, v.channel) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(v.channelAvatar, v.channel, 36.dp)
                Row(Modifier.weight(1f).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(v.channel, style = Type.cardTitle, color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (v.verified) Verified()
                    w?.subscribers?.let { s -> if (s >= 0) Text("  " + VidsText.count(s), style = Type.meta, color = V.ink2, maxLines = 1) }
                }
                if (v.channelUrl.isNotBlank()) SubscribeButton(subscribed, name = v.channel, onToggle = {
                    lib.toggleSub(Channel(v.channelUrl, v.channel, v.channelAvatar, w?.subscribers ?: -1, v.verified))
                })
            }
        }
        item(key = "actions") {
            val liked = data.likes(v.id)
            val later = data.later.any { it.id == v.id }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Row(Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(V.chip), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.fillMaxHeight().clickable { lib.toggleLiked(v) }.padding(start = 14.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like", tint = V.ink, modifier = Modifier.size(20.dp).hop(liked))
                            val count = w?.likes?.takeIf { it >= 0 }?.let { VidsText.count(it + if (liked) 1 else 0) }
                            if (count != null) Text(count, style = Type.button, color = V.ink, modifier = Modifier.padding(start = 8.dp))
                        }
                        Box(Modifier.width(1.dp).height(24.dp).background(V.line))
                        Box(Modifier.fillMaxHeight().clickable { account.dislike(v, !disliked) }.padding(start = 12.dp, end = 14.dp), contentAlignment = Alignment.Center) {
                            Icon(if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Dislike", tint = V.ink, modifier = Modifier.size(20.dp).hop(disliked))
                        }
                    }
                }
                item {
                    Pill(Icons.AutoMirrored.Outlined.Reply, "Share", mirror = true) { shareAt = player.exo.currentPosition.coerceAtLeast(0) / 1000 }
                }
                item {
                    Pill(if (later) Icons.AutoMirrored.Filled.PlaylistAddCheck else Icons.AutoMirrored.Outlined.PlaylistAdd, if (later) "Saved" else "Save") { if (accountState.signedIn) saving = true else lib.toggleLater(v) }
                }
            }
        }
        if (v.live) item(key = "chat") { ChatCard(v.id) }
        else item(key = "comments") {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(V.chip).clickable { onSheet("comments") }.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Comments", style = Type.rowTitle, color = V.ink)
                    if (comments.total > 0) Text("  " + VidsText.count(comments.total.toLong()), style = Type.body, color = V.ink2)
                }
                val first = comments.items.firstOrNull()
                when {
                    first != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(first.avatar, first.author, 24.dp)
                        Text(first.text, style = Type.meta.copy(fontSize = 13.sp, lineHeight = 18.sp), color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                    }
                    comments.loading -> Box(Modifier.fillMaxWidth().height(24.dp))
                    comments.error != null -> Text("Comments are turned off.", style = Type.meta, color = V.ink2)
                    else -> Text("No comments yet.", style = Type.meta, color = V.ink2)
                }
            }
        }
        if (!beside) item(key = "queue") { QueuePanel(nav) }
        if (!beside) item(key = "upnext") {
            val chips = listOfNotNull("All", v.channel.takeIf { it.isNotBlank() && v.channelUrl.isNotBlank() }?.let { "From $it" })
            ChipRow(chips, upNext, onSelect = { upNext = it }, modifier = Modifier.padding(top = 14.dp, bottom = 12.dp))
        }
        if (beside) Unit
        else if (upNext == "All") {
            if (side.note.isNotBlank()) item(key = "note") { NoteBar(side.note, Modifier.padding(bottom = 6.dp)) { player.reloadSide() } }
            if (side.loading) item(key = "loading") { SkeletonCards(2) }
            else hitGrid(side.items, columns, prefix = "r") { h ->
                when (h) {
                    is Hit.V -> h.video.let { r -> VideoCard(r, onClick = { nav.openVideo(r) }, onChannel = { nav.openChannel(r.channelUrl, r.channel) }, onMore = { menu = r }) }
                    is Hit.P -> ListCard(h.playlist) { nav.openList(h.playlist) }
                    is Hit.S -> ShortsShelf(h.shorts) { s -> nav.openVideo(s.copy(short = true), h.shorts, "Shorts") }
                    is Hit.C -> Unit
                }
            }
            if (!side.loading) item(key = "more") { LaunchedEffect(side.items.size) { player.loadMoreRelated() } }
        } else {
            videoGrid(fromChannel.items.filter { it.id != v.id }, columns, prefix = "c") { r ->
                VideoCard(r, onClick = { nav.openVideo(r) }, onChannel = null, onMore = { menu = r })
            }
            item { ListFooter(fromChannel) }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
    menu?.let { r -> VideoMenu(r, onDismiss = { menu = null }, onChannel = { nav.openChannel(r.channelUrl, r.channel) }) }
    if (saving) SaveSheet(v, onDismiss = { saving = false })
}

/** "Save video to...": Watch later on this device, your YouTube playlists, or a new one. */
@Composable
internal fun SaveSheet(v: Video, onDismiss: () -> Unit) {
    val app = VidsApp.app
    val lib = app.library
    val data by lib.data.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var added by remember { mutableStateOf(setOf<String>()) }
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var privacy by remember { mutableStateOf("Private") }
    fun toast(m: String) = android.widget.Toast.makeText(ctx, m, android.widget.Toast.LENGTH_SHORT).show()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.fillMaxWidth().imePadding().padding(bottom = 16.dp)) {
            Text("Save video to...", style = Type.rowTitle.copy(fontSize = 16.sp), color = V.ink, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            HorizontalDivider(color = V.line, thickness = 0.5.dp)
            CheckRow(Icons.Outlined.WatchLater, "Watch later", "On this device", checked = data.later.any { it.id == v.id }) { lib.toggleLater(v) }
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                items(data.ytPlaylists, key = { it.url }) { p ->
                    CheckRow(if (p.by == "Private") Icons.Outlined.Lock else Icons.AutoMirrored.Outlined.PlaylistPlay, p.name, listOf(p.by, if (p.count >= 0) "${p.count} videos" else "").filter { it.isNotBlank() }.joinToString(" · "), checked = p.url in added) {
                        if (p.url !in added) scope.launch {
                            app.account.addToPlaylist(p, v).onSuccess { added = added + p.url; toast("Saved to ${p.name}") }.onFailure { toast(it.message ?: "Couldn't save.") }
                        }
                    }
                }
            }
            HorizontalDivider(color = V.line, thickness = 0.5.dp)
            if (!creating) {
                SheetRow(Icons.Rounded.Add, "New playlist") { creating = true }
            } else {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(V.chip).padding(horizontal = 14.dp, vertical = 12.dp)) {
                        if (title.isEmpty()) Text("Title", style = Type.body, color = V.ink2)
                        BasicTextField(title, { title = it.take(150) }, singleLine = true, textStyle = Type.body.copy(color = V.ink), cursorBrush = SolidColor(V.ink), modifier = Modifier.fillMaxWidth())
                    }
                    ChipRow(listOf("Private", "Unlisted", "Public"), privacy, onSelect = { privacy = it }, modifier = Modifier.padding(start = 0.dp))
                    Box(
                        Modifier.align(Alignment.End).height(36.dp).clip(RoundedCornerShape(50)).background(if (title.isNotBlank()) V.on else V.chip)
                            .clickable(enabled = title.isNotBlank()) {
                                scope.launch {
                                    app.account.createPlaylist(title.trim(), privacy.lowercase(), v)
                                        .onSuccess { toast("Saved to ${title.trim()}"); onDismiss() }
                                        .onFailure { toast(it.message ?: "Couldn't make the playlist.") }
                                }
                            }.padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Create", style = Type.button, color = if (title.isNotBlank()) V.onInk else V.ink3) }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(icon: ImageVector, title: String, sub: String, checked: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = V.ink, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Text(title, style = Type.body.copy(fontSize = 15.sp), color = V.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, style = Type.meta, color = V.ink2)
        }
        Checkbox(checked = checked, onCheckedChange = { onClick() }, colors = CheckboxDefaults.colors(checkedColor = V.link))
    }
}

@Composable
internal fun Pill(icon: ImageVector, label: String, mirror: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(V.chip).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = V.ink, modifier = Modifier.size(20.dp).graphicsLayer { scaleX = if (mirror) -1f else 1f })
        Text(label, style = Type.button, color = V.ink, modifier = Modifier.padding(start = 8.dp))
    }
}

// ---- Sheets --------------------------------------------------------------------------------------

@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) { content() }
    }
}

@Composable
private fun SheetHeader(title: String, sub: String = "") {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Text(title, style = Type.rowTitle.copy(fontSize = 16.sp), color = V.ink)
        if (sub.isNotBlank()) Text(sub, style = Type.meta, color = V.ink2, modifier = Modifier.padding(top = 2.dp))
    }
    HorizontalDivider(color = V.line, thickness = 0.5.dp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@Composable
private fun RadioRow(title: String, sub: String = "", selected: Boolean, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = V.ink, unselectedColor = V.ink2))
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = Type.body.copy(fontSize = 15.sp), color = V.ink)
            if (sub.isNotBlank()) Text(sub, style = Type.meta, color = V.ink2)
        }
        trailing?.invoke()
    }
}

@Composable
private fun SettingsSheet(onDismiss: () -> Unit, open: (String) -> Unit) {
    val player = VidsApp.app.player
    val source by player.source.collectAsState()
    val mode by player.mode.collectAsState()
    val speed by player.speed.collectAsState()
    val caption by player.caption.collectAsState()
    val loop by player.loop.collectAsState()
    Sheet(onDismiss) {
        val playing = player.label(source)
        val quality = when (mode) {
            QualityMode.AUTO -> "Auto" + if (playing.isNotBlank()) " ($playing)" else ""
            QualityMode.HIGHER -> "Higher picture quality" + if (playing.isNotBlank()) " ($playing)" else ""
            QualityMode.SAVER -> "Data saver" + if (playing.isNotBlank()) " ($playing)" else ""
            QualityMode.ADVANCED -> playing
        }
        ValueRow(Icons.Outlined.Tune, "Quality", quality) { open("quality") }
        ValueRow(Icons.Outlined.SlowMotionVideo, "Playback speed", if (speed == 1f) "Normal" else speedText(speed)) { open("speed") }
        val song = player.upNext.collectAsState().value.song
        ValueRow(Icons.Outlined.Bedtime, "Sleep timer", sleepWords(song)) { open("sleep") }
        ValueRow(Icons.Outlined.Lock, "Lock screen", "Touches do nothing") { open("lock") }
        ValueRow(Icons.Outlined.ClosedCaption, "Captions", caption?.let { it.language + if (it.auto) " (auto-generated)" else "" } ?: "Off") { open("captions") }
        Row(Modifier.fillMaxWidth().clickable { player.setLoop(!loop) }.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Repeat, null, tint = V.ink, modifier = Modifier.size(24.dp))
            Text("Loop video", style = Type.body.copy(fontSize = 15.sp), color = V.ink, modifier = Modifier.weight(1f).padding(start = 22.dp))
            Switch(checked = loop, onCheckedChange = { player.setLoop(it) }, colors = SwitchDefaults.colors(checkedTrackColor = V.link))
        }
    }
}

private fun speedText(s: Float): String = (if (s * 100 % 25 == 0f && s * 100 % 100 != 0f) "%.2f" else "%.1f").format(s).trimEnd('0').trimEnd('.') + "x"

@Composable
private fun ValueRow(icon: ImageVector, label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = V.ink, modifier = Modifier.size(24.dp))
        Text(label, style = Type.body.copy(fontSize = 15.sp), color = V.ink, modifier = Modifier.padding(start = 22.dp))
        Text(" · $value", style = Type.body.copy(fontSize = 15.sp), color = V.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.KeyboardArrowRight, null, tint = V.ink2)
    }
}

@Composable
private fun QualitySheet(onDismiss: () -> Unit, open: (String) -> Unit, onSettings: () -> Unit) {
    val player = VidsApp.app.player
    val watch by player.watch.collectAsState()
    val mode by player.mode.collectAsState()
    val source by player.source.collectAsState()
    val w = watch
    Sheet(onDismiss) {
        val playing = player.label(source)
        SheetHeader("Quality for current video", if (playing.isNotBlank()) "Playing $playing" else "")
        if (w != null && w.hls.isNotBlank()) {
            Text("Live streams choose their quality on their own.", style = Type.body, color = V.ink2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            return@Sheet
        }
        RadioRow("Auto (recommended)", "Adjusts to your screen and connection", mode == QualityMode.AUTO) { player.setMode(QualityMode.AUTO); onDismiss() }
        RadioRow("Higher picture quality", "Uses more data", mode == QualityMode.HIGHER) { player.setMode(QualityMode.HIGHER); onDismiss() }
        RadioRow("Data saver", "Lower picture quality", mode == QualityMode.SAVER) { player.setMode(QualityMode.SAVER); onDismiss() }
        RadioRow("Advanced", "Pick a specific resolution", mode == QualityMode.ADVANCED, trailing = { Icon(Icons.Rounded.KeyboardArrowRight, null, tint = V.ink2) }) { open("advanced") }
        HorizontalDivider(color = V.line, thickness = 0.5.dp, modifier = Modifier.padding(top = 6.dp))
        Text(
            "This changes the quality of this video only. To change it for all videos, go to Settings.",
            style = Type.meta, color = V.ink2, modifier = Modifier.clickable(onClick = onSettings).padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun AdvancedSheet(onDismiss: () -> Unit) {
    val player = VidsApp.app.player
    val watch by player.watch.collectAsState()
    val mode by player.mode.collectAsState()
    val manual by player.manual.collectAsState()
    val manualHdr by player.manualHdr.collectAsState()
    val w = watch ?: return
    val up = player.upright(w)
    Sheet(onDismiss) {
        SheetHeader("Quality for current video", "Pick a specific resolution")
        Column(Modifier.fillMaxWidth()) {
            player.sizes(w).forEach { s ->
                val step = Quality.step(s.height, up)
                val hdr = Quality.isHdr(s.codec)
                RadioRow(Quality.full(s.height, s.fps, up, hdr), selected = mode == QualityMode.ADVANCED && manual == step && manualHdr == hdr) {
                    player.setMode(QualityMode.ADVANCED, step, hdr); onDismiss()
                }
            }
        }
        if (player.sizes(w).map { Quality.step(it.height, up) }.distinct().size < w.sources.map { Quality.step(it.height, up) }.distinct().size) Text(
            "Resolutions this phone can't play smoothly aren't shown.", style = Type.meta, color = V.ink2,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun SpeedSheet(onDismiss: () -> Unit) {
    val player = VidsApp.app.player
    val speed by player.speed.collectAsState()
    Sheet(onDismiss) {
        SheetHeader("Playback speed")
        Text("%.2fx".format(speed), style = Type.header.copy(fontSize = 26.sp), color = V.ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(V.chip).clickable { player.setSpeed((speed - 0.05f).coerceAtLeast(0.25f)) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Remove, "Slower", tint = V.ink)
            }
            Slider(
                value = speed, onValueChange = { player.setSpeed((Math.round(it * 20) / 20f).coerceIn(0.25f, 3f)) }, valueRange = 0.25f..3f,
                colors = SliderDefaults.colors(thumbColor = V.ink, activeTrackColor = V.ink, inactiveTrackColor = V.chip),
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            Box(Modifier.size(40.dp).clip(CircleShape).background(V.chip).clickable { player.setSpeed((speed + 0.05f).coerceAtMost(3f)) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, "Faster", tint = V.ink)
            }
        }
        ChipRow(listOf("1.0x", "1.25x", "1.5x", "2.0x", "3.0x"), "%.2fx".format(speed).let { s -> listOf("1.0x", "1.25x", "1.5x", "2.0x", "3.0x").firstOrNull { it.removeSuffix("x").toFloat() == speed } ?: s },
            onSelect = { player.setSpeed(it.removeSuffix("x").toFloat()) }, modifier = Modifier.padding(vertical = 14.dp))
    }
}

@Composable
private fun CaptionsSheet(onDismiss: () -> Unit) {
    val player = VidsApp.app.player
    val watch by player.watch.collectAsState()
    val caption by player.caption.collectAsState()
    val list = watch?.captions.orEmpty().filter { it.mime.contains("vtt") }.distinctBy { it.tag + it.auto }
    Sheet(onDismiss) {
        SheetHeader("Captions")
        RadioRow("Turn off captions", selected = caption == null) { player.setCaption(null); onDismiss() }
        if (list.isEmpty()) Text("This video doesn't have captions.", style = Type.meta, color = V.ink2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        list.forEach { c ->
            RadioRow(c.language.ifBlank { c.tag } + if (c.auto) " (auto-generated)" else "", selected = caption?.url == c.url) { player.setCaption(c); onDismiss() }
        }
    }
}

@Composable
private fun DescriptionSheet(v: Video, nav: Nav, onDismiss: () -> Unit, onTranscript: () -> Unit) {
    val player = VidsApp.app.player
    val watch by player.watch.collectAsState()
    val w = watch
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Description", style = Type.header, color = V.ink, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = V.ink) }
            }
            HorizontalDivider(color = V.line, thickness = 0.5.dp)
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
                item { Text(v.title, style = Type.watchTitle, color = V.ink) }
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Stat(w?.likes?.takeIf { it >= 0 }?.let { VidsText.count(it) } ?: "", "Likes")
                        Stat(if (v.views >= 0) NumberFormat.getIntegerInstance().format(v.views) else "", if (v.live) "Watching now" else "Views")
                        val date = v.uploadedAt.takeIf { it > 0 }?.let { Date(it) }
                        Stat(date?.let { SimpleDateFormat("d MMM", Locale.getDefault()).format(it) } ?: v.uploaded, date?.let { SimpleDateFormat("yyyy", Locale.getDefault()).format(it) } ?: "")
                    }
                }
                if (!v.live) item {
                    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(14.dp)).background(V.chip).clickable(onClick = onTranscript).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Transcript", style = Type.rowTitle, color = V.ink); Text("Read what's said, and look for a word", style = Type.meta, color = V.ink2) }
                        Icon(Icons.Rounded.KeyboardArrowRight, null, tint = V.ink2)
                    }
                }
                item {
                    SelectionContainer {
                        Text(
                            w?.description?.ifBlank { "No description." } ?: "Loading",
                            style = Type.body, color = V.ink,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(V.chip).padding(12.dp),
                        )
                    }
                }
                if (w != null && w.chapters.size > 1) {
                    item { Text("Chapters", style = Type.header.copy(fontSize = 18.sp), color = V.ink, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp)) }
                    items(w.chapters) { c ->
                        Row(Modifier.fillMaxWidth().clickable { player.exo.seekTo(c.startSec * 1000L); onDismiss() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(VidsText.duration(c.startSec.toLong()).ifBlank { "0:00" }, style = Type.button, color = V.link, modifier = Modifier.width(64.dp))
                            Text(c.title, style = Type.body, color = V.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 20.dp).clickable { onDismiss(); nav.openChannel(v.channelUrl, v.channel) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(v.channelAvatar, v.channel, 48.dp)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(v.channel, style = Type.cardTitle, color = V.ink)
                            w?.subscribers?.takeIf { it >= 0 }?.let { Text(VidsText.subscribers(it), style = Type.meta, color = V.ink2) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.ifBlank { " " }, style = Type.header.copy(fontSize = 18.sp), color = V.ink)
        Text(label, style = Type.meta, color = V.ink2)
    }
}

@Composable
fun CommentsSheet(videoId: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val pager = remember(videoId) { Pager(scope, { it.author + it.text.take(40) + it.time }) { VidsApp.app.catalog.comments(videoId) }.also { it.load() } }
    val state = rememberLazyListState()
    LoadMore(state, pager)
    var replyTo by remember { mutableStateOf<Comment?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = V.sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Comments", style = Type.header, color = V.ink)
                if (pager.total > 0) Text("  " + VidsText.count(pager.total.toLong()), style = Type.body.copy(fontSize = 16.sp), color = V.ink2, modifier = Modifier.weight(1f))
                else Spacer(Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = V.ink) }
            }
            ChipRow(listOf("Top"), "Top", onSelect = {}, modifier = Modifier.padding(vertical = 8.dp))
            HorizontalDivider(color = V.line, thickness = 0.5.dp)
            LazyColumn(state = state, modifier = Modifier.weight(1f)) {
                items(pager.items) { c -> CommentRow(c, onReply = { replyTo = c }) }
                item {
                    when {
                        pager.loading -> SkeletonCards(3, rows = true)
                        pager.error != null && pager.items.isEmpty() -> EmptyBox("Comments are turned off", "You can't see comments on this video.")
                        pager.loaded && pager.items.isEmpty() -> EmptyBox("No comments yet", "Nobody has commented on this video.")
                        pager.loadingMore -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = V.ink2, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        }
                        else -> Spacer(Modifier.height(16.dp))
                    }
                }
            }
            HorizontalDivider(color = V.line, thickness = 0.5.dp)
            Composer(videoId, replyTo, onCancelReply = { replyTo = null }) { posted, isReply ->
                if (!isReply) pager.prepend(posted)
                replyTo = null
            }
        }
    }
}

/** "Add a comment..." (or a reply) as your YouTube channel; asks you to sign in first. */
@Composable
private fun Composer(videoId: String, replyTo: Comment?, onCancelReply: () -> Unit, onPosted: (Comment, Boolean) -> Unit) {
    val account = VidsApp.app.account
    val st by account.state.collectAsState()
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    if (!st.signedIn) {
        Row(Modifier.fillMaxWidth().clickable { account.requestSignIn() }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AccountCircle, null, tint = V.ink2, modifier = Modifier.size(28.dp))
            Text("Sign in to comment", style = Type.button, color = V.link, modifier = Modifier.padding(start = 12.dp))
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (replyTo != null) Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Replying to ${replyTo.author}", style = Type.meta, color = V.ink2, modifier = Modifier.weight(1f))
            Text("Cancel", style = Type.button.copy(fontSize = 13.sp), color = V.link, modifier = Modifier.clickable(onClick = onCancelReply).padding(4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(st.avatar, st.name, 28.dp)
            Box(Modifier.weight(1f).padding(start = 12.dp).clip(RoundedCornerShape(20.dp)).background(V.chip).padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (text.isEmpty()) Text(if (replyTo != null) "Add a reply..." else "Add a comment...", style = Type.body, color = V.ink2)
                BasicTextField(text, { text = it.take(10_000) }, maxLines = 5, textStyle = Type.body.copy(color = V.ink), cursorBrush = SolidColor(V.ink), modifier = Modifier.fillMaxWidth())
            }
            IconButton(enabled = text.isNotBlank() && !sending, onClick = {
                val body = text.trim()
                sending = true
                scope.launch {
                    val r = if (replyTo != null) account.reply(videoId, replyTo.id, body) else account.comment(videoId, body)
                    sending = false
                    r.onSuccess { id ->
                        onPosted(Comment(id, st.handle.ifBlank { st.name }, st.avatar, body, 0, "now", 0, false, false), replyTo != null)
                        text = ""
                        android.widget.Toast.makeText(ctx, if (replyTo != null) "Reply posted" else "Comment posted", android.widget.Toast.LENGTH_SHORT).show()
                    }.onFailure { android.widget.Toast.makeText(ctx, it.message ?: "Couldn't post.", android.widget.Toast.LENGTH_LONG).show() }
                }
            }) {
                if (sending) CircularProgressIndicator(color = V.ink2, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                else Icon(Icons.AutoMirrored.Rounded.Send, "Post", tint = if (text.isNotBlank()) V.link else V.ink3)
            }
        }
    }
}

@Composable
private fun CommentRow(c: Comment, onReply: (() -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
        Avatar(c.avatar, c.author, 28.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (c.pinned) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PushPin, null, tint = V.ink2, modifier = Modifier.size(12.dp))
                Text(" Pinned", style = Type.meta, color = V.ink2)
            }
            Text(listOf(c.author, c.time).filter { it.isNotBlank() }.joinToString(" · "), style = Type.meta, color = V.ink2, maxLines = 1)
            Text(c.text, style = Type.body, color = V.ink, maxLines = if (open) 100 else 4, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Icon(Icons.Outlined.ThumbUp, "Like", tint = V.ink, modifier = Modifier.size(16.dp))
                Text(if (c.likes > 0) "  " + VidsText.count(c.likes.toLong()) else "", style = Type.meta, color = V.ink2, modifier = Modifier.padding(end = 18.dp))
                Icon(Icons.Outlined.ThumbDown, "Dislike", tint = V.ink, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(22.dp))
                Icon(Icons.Outlined.Comment, "Reply", tint = V.ink, modifier = Modifier.size(16.dp).clickable(enabled = onReply != null && c.id.isNotBlank()) { onReply?.invoke() })
                if (c.hearted) Icon(Icons.Rounded.Favorite, "Hearted by the creator", tint = V.red, modifier = Modifier.padding(start = 22.dp).size(15.dp))
            }
            if (c.replies > 0) Text(
                "${c.replies} ${if (c.replies == 1) "reply" else "replies"}", style = Type.button, color = V.link,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
