package com.keval.vids.ui

import com.keval.vids.player.WatchTime
import com.keval.music.core.vids.Hit
import androidx.compose.runtime.mutableStateMapOf
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.Quality
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.music.core.vids.Watch
import com.keval.vids.VidsApp
import com.keval.vids.player.Codecs
import com.keval.vids.player.QualityMode
import com.keval.vids.player.Sources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun tvTime(ms: Long): String = VidsText.duration(ms / 1000).ifBlank { "0:00" }

/**
 * The TV player, all on the remote. With the controls hidden: OK pauses or plays and shows
 * them, left and right skip back and forward, up and down show them. With the controls up,
 * the remote moves between the buttons, the progress bar (left and right seek) and Up next;
 * Back hides them, Back again leaves the video.
 */
@Composable
fun TvWatch(nav: Nav) {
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
    val skipSec by app.settings.skipSec.flow.collectAsState()
    val v = video ?: return
    val coming by player.coming.collectAsState()
    val comingBtn = remember { FocusRequester() }
    val skips by player.skips.collectAsState()
    var controls by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<String?>(null) }
    var poke by remember { mutableIntStateOf(0) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var seekSide by remember { mutableIntStateOf(0) }
    var seekTotal by remember { mutableIntStateOf(0) }
    var seekKey by remember { mutableIntStateOf(0) }
    val root = remember { FocusRequester() }
    var started by remember(v.id) { mutableStateOf(false) }
    LaunchedEffect(v.id, playing, watch) { if (playing && watch?.video?.id == v.id) { delay(150); started = true } }
    val playBtn = remember { FocusRequester() }
    val retryBtn = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        while (true) {
            pos = exo.currentPosition.coerceAtLeast(0)
            dur = exo.duration.coerceAtLeast(0)
            buffered = exo.bufferedPosition.coerceAtLeast(0)
            delay(250)
        }
    }
    LaunchedEffect(coming?.id) { if (coming != null) { controls = false; panel = null } }
    LaunchedEffect(controls, panel, error, coming?.id) {
        delay(60)
        runCatching {
            when {
                error != null && error != "retry" -> retryBtn.requestFocus()
                coming != null -> comingBtn.requestFocus()
                panel != null -> Unit
                controls -> playBtn.requestFocus()
                else -> root.requestFocus()
            }
        }
    }
    LaunchedEffect(controls, playing, poke, panel) { if (controls && playing && panel == null) { delay(5_000); controls = false } }
    LaunchedEffect(seekKey) { if (seekSide != 0) { delay(900); seekSide = 0; seekTotal = 0 } }

    /** Holding left or right goes on, in bigger steps the longer it's held. */
    fun seek(side: Int, held: Int = 0) {
        if (held % 4 != 0) return
        val step = skipSec * if (held > 60) 6 else if (held > 20) 3 else 1
        player.seekBy(side * step * 1000L)
        pos = exo.currentPosition.coerceAtLeast(0)
        seekTotal = if (seekSide == side) seekTotal + step else step
        seekSide = side
        seekKey++
    }

    BackHandler {
        when {
            coming != null -> { player.dropComing(); controls = true }
            panel != null -> panel = null
            controls && error == null -> controls = false
            // Music goes on while you look for more; its button is in the left menu.
            else -> { if (!player.upNext.value.song) exo.pause(); nav.watchOpen = false }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                poke++
                // The remote's media buttons work everywhere in the player.
                when (e.key) {
                    Key.MediaPlayPause -> { player.toggle(); controls = true; return@onPreviewKeyEvent true }
                    Key.MediaPlay -> { player.exo.play(); return@onPreviewKeyEvent true }
                    Key.MediaPause -> { player.exo.pause(); controls = true; return@onPreviewKeyEvent true }
                    Key.MediaFastForward -> { seek(1, e.nativeKeyEvent.repeatCount); return@onPreviewKeyEvent true }
                    Key.MediaRewind -> { seek(-1, e.nativeKeyEvent.repeatCount); return@onPreviewKeyEvent true }
                    Key.MediaNext -> { player.next(); return@onPreviewKeyEvent true }
                    Key.MediaPrevious -> { player.previous(); return@onPreviewKeyEvent true }
                }
                if (controls || coming != null || panel != null || (error != null && error != "retry")) return@onPreviewKeyEvent false
                when {
                    isOk(e.key) -> { if (e.nativeKeyEvent.repeatCount == 0) { player.toggle(); controls = true }; true }
                    e.key == Key.DirectionLeft && e.nativeKeyEvent.repeatCount == 0 && player.jumped.value != null -> { player.undoSkip(); true }
                    e.key == Key.DirectionLeft -> { seek(-1, e.nativeKeyEvent.repeatCount); true }
                    e.key == Key.DirectionRight -> { seek(1, e.nativeKeyEvent.repeatCount); true }
                    e.key == Key.DirectionUp || e.key == Key.DirectionDown -> { controls = true; true }
                    else -> false
                }
            }
            .focusRequester(root).focusable(),
    ) {
        if (watch != null && error == null) PlayerSurface(exo, Modifier.fillMaxSize())
        // The video's picture until the first moments of it play, instead of a black screen.
        AnimatedVisibility(!started && error == null, enter = fadeIn(tween(0)), exit = fadeOut(tween(260))) {
            AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0x59000000)))
        }
        if ((loading || buffering) && error == null) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.align(Alignment.Center).offset(y = if (controls) (-90).dp else 0.dp).size(56.dp))
        }
        // Skipping with the controls hidden: the red line comes up with the jump on it.
        AnimatedVisibility(seekSide != 0 && !controls && dur > 0, enter = fadeIn(tween(90)), exit = fadeOut(tween(260)), modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            val red = V.red
            Box(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000)))).padding(start = 56.dp, end = 56.dp, top = 60.dp, bottom = 44.dp).height(36.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val h = 6.dp.toPx(); val y = (size.height - h) / 2
                    drawRect(Color(0x4DFFFFFF), Offset(0f, y), Size(size.width, h))
                    drawRect(Color(0x80FFFFFF), Offset(0f, y), Size(size.width * (buffered.toFloat() / dur).coerceIn(0f, 1f), h))
                    drawRect(red, Offset(0f, y), Size(size.width * (pos.toFloat() / dur).coerceIn(0f, 1f), h))
                    skips.forEach { s -> drawRect(SPONSOR, Offset(size.width * s.from / dur, y), Size(size.width * (s.to - s.from) / dur, h)) }
                }
                JumpPill(seekSide, seekTotal, pos.toFloat() / dur, big = true, Modifier)
            }
        }
        if (error != null && error != "retry") {
            Column(Modifier.align(Alignment.Center).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error ?: "", color = Color.White, fontSize = 20.sp)
                Spacer(Modifier.height(18.dp))
                TvButton("Try again", fr = retryBtn) { player.retry() }
                if (Official.fits(error)) video?.let { b -> Spacer(Modifier.height(12.dp)); val c = androidx.compose.ui.platform.LocalContext.current; TvButton("Open in YouTube") { Official.open(c, b.id, song = false) } }
            }
        }
        AnimatedVisibility(controls && error == null, enter = fadeIn(tween(150)), exit = fadeOut(tween(250)), modifier = Modifier.fillMaxSize()) {
            TvControls(
                nav, v, watch, playing, pos, dur, buffered, playBtn,
                onSeek = { exo.seekTo(it); poke++ },
                onPanel = { panel = it },
                onOpen = { r -> controls = true; nav.openVideo(r) },
                onChannel = { nav.watchOpen = false; nav.openChannel(v.channelUrl, v.channel) },
                poke = { poke++ },
            )
        }
        if (seekSide != 0 && !controls && dur > 0 && watch?.glances != null) Glance(
            watch?.glances, pos, tvTime(pos), 232.dp, Modifier.align(Alignment.BottomStart).padding(horizontal = 56.dp).padding(bottom = 92.dp).along(pos.toFloat() / dur),
        )
        if (!controls) SponsorSkipped(Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 56.dp), big = true)
        coming?.let { next ->
            Box(Modifier.fillMaxSize().background(Color(0xCC000000)))
            Row(Modifier.align(Alignment.Center).width(760.dp).arrive(key = next.id, y = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(320.dp).height(180.dp).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    AsyncImage(next.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    ComingRing(next.id, 72.dp)
                }
                Column(Modifier.padding(start = 28.dp)) {
                    Text("Up next", color = Color(0xCCFFFFFF), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Text(next.title, color = Color.White, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Text(next.channel, color = Color(0xFFDADADA), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton("Play now", fr = comingBtn) { player.playComing() }
                        TvButton("Cancel") { player.dropComing(); controls = true }
                    }
                }
            }
        }
        if (panel != null) TvPanel(panel!!, onPanel = { panel = it })
    }
}

@Composable
private fun TvControls(
    nav: Nav,
    v: Video,
    w: Watch?,
    playing: Boolean,
    pos: Long,
    dur: Long,
    buffered: Long,
    playBtn: FocusRequester,
    onSeek: (Long) -> Unit,
    onPanel: (String) -> Unit,
    onOpen: (Video) -> Unit,
    onChannel: () -> Unit,
    poke: () -> Unit,
) {
    val app = VidsApp.app
    val player = app.player
    val lib = app.library
    val data by lib.data.collectAsState()
    val caption by player.caption.collectAsState()
    val liked = data.likes(v.id)
    val dislikedSet by app.account.disliked.collectAsState()
    val disliked = v.id in dislikedSet
    val subscribed = data.subs.any { it.url.trimEnd('/') == v.channelUrl.trimEnd('/') }
    val later = data.later.any { it.id == v.id }
    val side by player.side.collectAsState()
    val up by player.upNext.collectAsState()
    // In a Mix or playlist what follows in it comes first, then YouTube's suggestions.
    val related = remember(side.items, up.queue, up.place) { (up.left.map { Hit.V(it) } + side.items.filter { it is Hit.V || it is Hit.P }).distinctBy(::hitKey) }
    // Up next peeks in from below and opens up when the remote goes down to it.
    var inNext by remember { mutableStateOf(false) }
    val nextHeight by animateDpAsState(if (inNext) 212.dp else 46.dp, label = "next")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xB3000000), 0.22f to Color(0x33000000), 0.45f to Color(0x59000000), 1f to Color(0xF5000000)))) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 56.dp)) {
                Text(v.title, color = Color.White, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(v.channelAvatar, v.channel, 32.dp)
                    Text(VidsText.meta(v), color = Color(0xFFDADADA), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).weight(1f))
                }
                TvSeekBar(pos, dur, buffered, live = w?.hls?.isNotBlank() == true, onSeek = onSeek, onToggle = { player.toggle() })
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TvRound(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", fr = playBtn) { player.toggle(); poke() }
                    // Goes to the start first, then to the video before, like a music player.
                    TvRound(Icons.Rounded.SkipPrevious, "Previous") { player.previous(); poke() }
                    TvRound(Icons.Rounded.SkipNext, "Next") { player.next() }
                    if (up.song) TvRound(Icons.Outlined.MusicNote, "Song") { player.showPicture(false) }
                    Spacer(Modifier.weight(1f))
                    TvRound(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, if (liked) "Liked" else "Like") { lib.toggleLiked(v); poke() }
                    TvRound(if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, if (disliked) "Disliked" else "Dislike") { app.account.dislike(v, !disliked); poke() }
                    TvRound(if (later) Icons.Filled.WatchLater else Icons.Outlined.WatchLater, if (later) "Saved" else "Watch later") { lib.toggleLater(v); poke() }
                    TvRound(if (caption != null) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaption, "Captions") { onPanel("captions") }
                    TvRound(Icons.AutoMirrored.Outlined.Comment, "Comments") { onPanel("comments") }
                    if (v.channelUrl.isNotBlank()) {
                        TvRound(if (subscribed) Icons.Filled.Subscriptions else Icons.Outlined.Subscriptions, if (subscribed) "Subscribed" else "Subscribe") {
                            lib.toggleSub(Channel(v.channelUrl, v.channel, v.channelAvatar, w?.subscribers ?: -1, v.verified)); poke()
                        }
                        TvRound(Icons.Outlined.AccountCircle, "Channel") { onChannel() }
                    }
                    TvRound(Icons.Outlined.Settings, "Settings") { onPanel("settings") }
                }
            }
            if (related.isNotEmpty()) {
                Row(Modifier.padding(start = 56.dp, top = 2.dp, end = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (up.title.isNotBlank() && up.left.isNotEmpty()) "Up next in ${up.title}" else "Up next", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (side.note.isNotBlank()) Text(side.note, color = Color(0xFFDADADA), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp))
                }
                Box(Modifier.fillMaxWidth().height(nextHeight).clipToBounds().onFocusChanged { inNext = it.hasFocus }) {
                    Box(Modifier.padding(start = 56.dp - TV_START).wrapContentHeight(Alignment.Top, unbounded = true)) {
                        TvRow(related, ::hitKey, more = { player.loadMoreRelated() }) { _, r -> TvHitCard(r, nav, "next", lines = 1, onOpen = onOpen, onFocus = { poke() }) }
                    }
                }
            } else Spacer(Modifier.height(TV_TOP))
        }
    }
}

/** A round player button: white with a dark icon and its name below when the remote is on it. */
@Composable
internal fun TvRound(icon: ImageVector, label: String, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(Modifier.width(52.dp).height(78.dp)) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(if (focused) TvColors.on else TvColors.card)
                .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
                .onFocusChanged { focused = it.isFocused }
                .tvClick(onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (focused) TvColors.onInk else TvColors.strong, modifier = Modifier.size(28.dp)) }
        if (focused) Text(label, color = TvColors.strong, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.align(Alignment.BottomCenter).wrapContentWidth(unbounded = true))
    }
}

/** The progress bar: with the remote on it, left and right seek and OK pauses. */
@Composable
internal fun TvSeekBar(pos: Long, dur: Long, buffered: Long, live: Boolean, onSeek: (Long) -> Unit, onToggle: () -> Unit, wave: String? = null) {
    val shape = remember(wave) { wave?.let(::waveOf) }
    val ink = TvColors.strong
    val skip = VidsApp.app.settings.skipSec.value * 1000L
    var focused by remember { mutableStateOf(false) }
    val red = V.red
    Column {
        Box(
            Modifier.fillMaxWidth().height(if (wave != null) 44.dp else 24.dp)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown || live || dur <= 0) return@onKeyEvent false
                    when {
                        e.key == Key.DirectionLeft || e.key == Key.DirectionRight -> {
                            val held = e.nativeKeyEvent.repeatCount
                            // Further with every step while it's held: about a minute of a long film at a time.
                            val step = if (held > 20) maxOf(skip * 3, dur / 100) else skip
                            if (held % 3 == 0) onSeek((pos + if (e.key == Key.DirectionLeft) -step else step).coerceIn(0, dur))
                            true
                        }
                        isOk(e.key) -> { onToggle(); true }
                        else -> false
                    }
                }
                .focusable(),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val y = size.height / 2
                val h = if (focused) 6.dp.toPx() else 4.dp.toPx()
                val frac = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else if (live) 1f else 0f
                val buf = if (dur > 0) (buffered.toFloat() / dur).coerceIn(0f, 1f) else 0f
                if (shape != null) {
                    val w = 3.dp.toPx(); val n = (size.width / 5.dp.toPx()).toInt().coerceAtLeast(2); val gap = (size.width - w) / (n - 1)
                    for (i in 0 until n) {
                        val near = if (focused) (1f - kotlin.math.abs(i - frac * n) / 6f).coerceIn(0f, 1f) * 0.3f else 0f
                        val t = size.height * (shape[i % shape.size] * 0.8f + near).coerceAtMost(1f)
                        val quiet = if (i < buf * n) 0.34f else 0.2f
                        drawRoundRect(if (focused && i < frac * n) red else ink, Offset(i * gap, y - t / 2), Size(w, t), androidx.compose.ui.geometry.CornerRadius(w / 2), alpha = quiet + (1f - quiet) * (frac * n - i).coerceIn(0f, 1f))
                    }
                    return@Canvas
                }
                drawRect(Color(0x4DFFFFFF), Offset(0f, y - h / 2), Size(size.width, h))
                drawRect(Color(0x80FFFFFF), Offset(0f, y - h / 2), Size(size.width * buf, h))
                drawRect(red, Offset(0f, y - h / 2), Size(size.width * frac, h))
                if (focused) drawCircle(red, radius = 9.dp.toPx(), center = Offset(size.width * frac, y))
            }
        }
        Row {
            Text(if (live) "LIVE" else tvTime(pos), color = if (live) red else ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            if (!live) Text(tvTime(dur), color = TvColors.ink2, fontSize = 16.sp)
        }
    }
}

// ---- The side panel: quality, speed, captions -----------------------------------------------------

@Composable
private fun TvPanel(kind: String, onPanel: (String?) -> Unit) {
    val player = VidsApp.app.player
    val watch by player.watch.collectAsState()
    val source by player.source.collectAsState()
    val mode by player.mode.collectAsState()
    val manual by player.manual.collectAsState()
    val manualHdr by player.manualHdr.collectAsState()
    val speed by player.speed.collectAsState()
    val caption by player.caption.collectAsState()
    val loop by player.loop.collectAsState()
    val first = remember(kind) { FocusRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val videoId = player.video.collectAsState().value?.id.orEmpty()
    val comments = remember(videoId, kind) { if (kind == "comments") Pager(scope, { it.author + it.text.take(40) + it.time }) { VidsApp.app.catalog.comments(videoId) }.also { it.load() } else null }
    LaunchedEffect(kind) { delay(60); runCatching { first.requestFocus() } }
    val w = watch
    TvPanelBox(onBack = { onPanel(if (kind == "advanced") "quality" else null) }) {
            val playing = player.label(source)
            when (kind) {
                "settings" -> {
                    item { TvPanelTitle("Settings") }
                    item {
                        val q = when (mode) {
                            QualityMode.AUTO -> "Auto" + if (playing.isNotBlank()) " ($playing)" else ""
                            QualityMode.HIGHER -> "Higher picture quality"
                            QualityMode.SAVER -> "Data saver"
                            QualityMode.ADVANCED -> playing
                        }
                        TvPanelRow("Quality", q, fr = first, more = true) { onPanel("quality") }
                    }
                    item { TvPanelRow("Playback speed", if (speed == 1f) "Normal" else "${speed}x", more = true) { onPanel("speed") } }
                    item { TvPanelRow("Captions", caption?.language ?: "Off", more = true) { onPanel("captions") } }
                    item { TvPanelRow("Sleep timer", sleepWords(player.upNext.value.song), more = true) { onPanel("sleep") } }
                    item { TvPanelRow("Loop video", if (loop) "On" else "Off") { player.setLoop(!loop) } }
                }
                "quality" -> {
                    item { TvPanelTitle("Quality for current video", if (playing.isNotBlank()) "Playing $playing" else "") }
                    if (w != null && w.hls.isNotBlank()) item { Text("Live streams choose their quality on their own.", color = TvColors.ink2, fontSize = 15.sp) }
                    else {
                        item { TvPanelRow("Auto (recommended)", "Adjusts to your screen and connection", selected = mode == QualityMode.AUTO, fr = first) { player.setMode(QualityMode.AUTO); onPanel(null) } }
                        item { TvPanelRow("Higher picture quality", "Uses more data", selected = mode == QualityMode.HIGHER) { player.setMode(QualityMode.HIGHER); onPanel(null) } }
                        item { TvPanelRow("Data saver", "Lower picture quality", selected = mode == QualityMode.SAVER) { player.setMode(QualityMode.SAVER); onPanel(null) } }
                        item { TvPanelRow("Advanced", "Pick a specific resolution", selected = mode == QualityMode.ADVANCED, more = true) { onPanel("advanced") } }
                    }
                }
                "advanced" -> {
                    item { TvPanelTitle("Quality for current video", "Pick a specific resolution") }
                    if (w != null) {
                        val up = player.upright(w)
                        itemsIndexed(player.sizes(w)) { i, s ->
                            val step = Quality.step(s.height, up)
                            val hdr = Quality.isHdr(s.codec)
                            TvPanelRow(Quality.full(s.height, s.fps, up, hdr), selected = mode == QualityMode.ADVANCED && manual == step && manualHdr == hdr, fr = if (i == 0) first else null) {
                                player.setMode(QualityMode.ADVANCED, step, hdr); onPanel(null)
                            }
                        }
                    }
                }
                "speed" -> {
                    item { TvPanelTitle("Playback speed") }
                    val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                    val focusOn = if (speed in speeds) speed else 1f
                    items(speeds) { s ->
                        TvPanelRow(if (s == 1f) "Normal" else "${s}x", selected = speed == s, fr = if (s == focusOn) first else null) { player.setSpeed(s); onPanel(null) }
                    }
                }
                "sleep" -> {
                    item { TvPanelTitle("Sleep timer", "The sound goes quiet, and then it stops by itself") }
                    item { TvPanelRow("Off", selected = player.sleep.value == null, fr = first) { player.sleepIn(null); onPanel(null) } }
                    item { TvPanelRow("When this ends", selected = player.sleep.value?.ends == true) { player.sleepIn(0); onPanel(null) } }
                    items(SLEEPS) { m -> TvPanelRow("$m minutes") { player.sleepIn(m); onPanel(null) } }
                }
                "comments" -> {
                    item { TvPanelTitle("Comments", if ((comments?.total ?: -1) > 0) VidsText.count(comments!!.total.toLong()) else "") }
                    val list = comments?.items.orEmpty()
                    if (comments?.loading == true) item { CircularProgressIndicator(color = Color.White, modifier = Modifier.padding(16.dp)) }
                    else if (list.isEmpty()) item { Text(if (comments?.error != null) "Comments are turned off." else "No comments yet.", color = TvColors.ink2, fontSize = 17.sp, modifier = Modifier.padding(12.dp)) }
                    itemsIndexed(list) { i, c ->
                        if (i >= list.size - 4) LaunchedEffect(list.size) { comments?.more() }
                        TvPanelRow(c.text, "${c.author} · ${c.time}" + if (c.likes > 0) " · ${VidsText.count(c.likes.toLong())} likes" else "", fr = if (i == 0) first else null) {}
                    }
                }
                "captions" -> {
                    item { TvPanelTitle("Captions") }
                    item { TvPanelRow("Off", selected = caption == null, fr = first) { player.setCaption(null); onPanel(null) } }
                    val list = w?.captions.orEmpty().filter { it.mime.contains("vtt") }.distinctBy { it.tag + it.auto }
                    if (list.isEmpty()) item { Text("This video doesn't have captions.", color = TvColors.ink2, fontSize = 17.sp, modifier = Modifier.padding(12.dp)) }
                    items(list, key = { it.url }) { c ->
                        TvPanelRow(c.language.ifBlank { c.tag } + if (c.auto) " (auto-generated)" else "", selected = caption?.url == c.url) { player.setCaption(c); onPanel(null) }
                    }
                }
            }
    }
}

// ---- Shorts on TV --------------------------------------------------------------------------------

/** Shorts on TV: the upright video in the middle; up and down change the Short, OK pauses. */
@Composable
fun TvShorts(model: AppModel, nav: Nav) {
    val app = VidsApp.app
    val pager = model.shorts
    LaunchedEffect(Unit) { pager.ensure() }
    val ctx = LocalContext.current
    val exo = remember { Sources.newPlayer(ctx, app.player.dataSources, focus = true).apply { repeatMode = Player.REPEAT_MODE_ONE } }
    val time = remember { WatchTime(exo, app.account) }
    val cache = remember { mutableStateMapOf<String, Watch>() }
    var index by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focus = remember { FocusRequester() }
    val lib = app.library
    val data by lib.data.collectAsState()

    DisposableEffect(Unit) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) exo.pause() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); time.end(); exo.release() }
    }
    LaunchedEffect(pager.items.isNotEmpty()) {
        if (pager.items.isNotEmpty()) {
            model.shortsStart?.let { id -> index = pager.items.indexOfFirst { it.id == id }.coerceAtLeast(0) }
            model.shortsStart = null
            delay(60)
            runCatching { focus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val d = exo.duration
            progress = if (d > 0) (exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            time.tick()
            delay(100)
        }
    }
    LaunchedEffect(index, pager.items.isNotEmpty()) {
        val v = pager.items.getOrNull(index) ?: return@LaunchedEffect
        if (index >= pager.items.size - 4) pager.more()
        time.end()
        exo.stop()
        exo.clearMediaItems()
        val w = cache[v.id] ?: runCatching { app.player.details.get(v.id) }.getOrNull()?.also { cache[v.id] = it }
        if (w != null) withContext(Dispatchers.Main) {
            val picture = Quality.pick(w.sources, 1080, upright = true, rank = Codecs::rank) { Codecs.canPlay(it, upright = true) }
            exo.setMediaSource(Sources.build(app.player.dataSources, w, picture, null))
            time.begin(w.video.copy(short = true), 0)
            exo.prepare()
            app.player.exo.pause()
            exo.play()
            lib.watched(w.video.copy(short = true))
        }
        // The next one is made ready halfway through this one.
        while (exo.duration <= 0 || exo.currentPosition < exo.duration / 2) delay(200)
        if (!app.player.details.resting) pager.items.getOrNull(index + 1)?.let { n ->
            if (cache[n.id] == null) runCatching { app.player.details.get(n.id) }.getOrNull()?.let { cache[n.id] = it }
        }
    }

    val step: (Int) -> Unit = { by -> index = (index + by).coerceIn(0, (pager.items.size - 1).coerceAtLeast(0)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            // Up and down change the Short from anywhere on the page.
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionDown -> { if (e.nativeKeyEvent.repeatCount == 0) step(1); true }
                    Key.DirectionUp -> { if (e.nativeKeyEvent.repeatCount == 0) step(-1); true }
                    Key.MediaPlayPause -> { if (exo.isPlaying) exo.pause() else exo.play(); true }
                    else -> false
                }
            },
    ) {
        val v = pager.items.getOrNull(index)?.let { it.filled(cache[it.id]) }
        if (v == null) {
            if (pager.error != null || pager.loaded) Column(Modifier.padding(start = TV_START, top = 200.dp)) { TvEmpty(pager.error ?: "No Shorts right now.", "Try again") { pager.load() } }
            else CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        // The picture fills the sides, dimmed, so the upright video doesn't sit in a black hall.
        AsyncImage(v.image, null, contentScale = ContentScale.Crop, alpha = 0.22f, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to TvColors.bg, 0.3f to Color(0x66000000), 1f to Color(0xB3000000))))
        var focused by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxSize().padding(vertical = 22.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.fillMaxHeight().aspectRatio(9f / 16f).clip(RoundedCornerShape(18.dp)).background(TvColors.card)
                    .then(if (focused) Modifier.border(2.dp, Color(0xB3FFFFFF), RoundedCornerShape(18.dp)) else Modifier)
                    .focusRequester(focus).onFocusChanged { focused = it.isFocused }
                    .tvClick({ if (exo.isPlaying) exo.pause() else exo.play() }),
            ) {
                AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                PlayerSurface(exo, Modifier.fillMaxSize())
                if (progress <= 0f) AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x4DFFFFFF))) {
                    Box(Modifier.fillMaxWidth(progress).height(4.dp).background(V.red))
                }
            }
            Column(Modifier.padding(start = 36.dp).width(330.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(v.channelAvatar, v.channel, 48.dp)
                    Text(v.channel, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp))
                }
                Text(v.title, color = Color.White, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                val likes = cache[v.id]?.likes ?: -1
                if (likes >= 0) Text(VidsText.count(likes) + " likes", color = Color(0xFFDADADA), fontSize = 16.sp)
                val liked = data.likes(v.id)
                val subscribed = data.subs.any { it.url.trimEnd('/') == v.channelUrl.trimEnd('/') }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                    TvButton(if (liked) "Liked" else "Like", if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, on = liked) { lib.toggleLiked(v) }
                    if (v.channelUrl.isNotBlank()) TvButton(if (subscribed) "Subscribed" else "Subscribe", on = subscribed) { lib.toggleSub(Channel(v.channelUrl, v.channel, v.channelAvatar)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                    Icon(Icons.Rounded.UnfoldMore, null, tint = Color(0xFFDADADA), modifier = Modifier.size(24.dp))
                    Text("Up and down for more Shorts", color = Color(0xFFDADADA), fontSize = 16.sp, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}
