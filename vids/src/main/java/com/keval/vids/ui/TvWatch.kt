package com.keval.vids.ui

import androidx.compose.runtime.mutableStateMapOf
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.outlined.Comment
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

private fun isOk(k: Key) = k == Key.DirectionCenter || k == Key.Enter || k == Key.NumPadEnter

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
    LaunchedEffect(controls, panel, error) {
        delay(60)
        runCatching {
            when {
                error != null && error != "retry" -> retryBtn.requestFocus()
                panel != null -> Unit
                controls -> playBtn.requestFocus()
                else -> root.requestFocus()
            }
        }
    }
    LaunchedEffect(controls, playing, poke, panel) { if (controls && playing && panel == null) { delay(5_000); controls = false } }
    LaunchedEffect(seekKey) { if (seekSide != 0) { delay(900); seekSide = 0; seekTotal = 0 } }

    fun seek(side: Int) {
        player.seekBy(side * skipSec * 1000L)
        seekTotal = if (seekSide == side) seekTotal + skipSec else skipSec
        seekSide = side
        seekKey++
    }

    BackHandler {
        when {
            panel != null -> panel = null
            controls && error == null -> controls = false
            else -> { exo.pause(); nav.watchOpen = false }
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
                    Key.MediaFastForward -> { seek(1); return@onPreviewKeyEvent true }
                    Key.MediaRewind -> { seek(-1); return@onPreviewKeyEvent true }
                    Key.MediaNext -> { player.next(); return@onPreviewKeyEvent true }
                    Key.MediaPrevious -> { player.previous(); return@onPreviewKeyEvent true }
                }
                if (controls || panel != null || (error != null && error != "retry")) return@onPreviewKeyEvent false
                when {
                    isOk(e.key) -> { player.toggle(); controls = true; true }
                    e.key == Key.DirectionLeft -> { seek(-1); true }
                    e.key == Key.DirectionRight -> { seek(1); true }
                    e.key == Key.DirectionUp || e.key == Key.DirectionDown -> { controls = true; true }
                    else -> false
                }
            }
            .focusRequester(root).focusable(),
    ) {
        if (watch != null && error == null) PlayerSurface(exo, Modifier.fillMaxSize())
        if (watch == null || (loading && source == null && watch?.hls.isNullOrBlank())) {
            AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if ((loading || buffering) && error == null) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.align(Alignment.Center).size(56.dp))
        }
        if (seekSide != 0) {
            Row(
                Modifier.align(if (seekSide < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 80.dp)
                    .clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (seekSide < 0) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(30.dp))
                Text("  $seekTotal seconds", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (error != null && error != "retry") {
            Column(Modifier.align(Alignment.Center).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error ?: "", color = Color.White, fontSize = 18.sp)
                Spacer(Modifier.height(18.dp))
                TvButton("Retry", fr = retryBtn) { player.retry() }
            }
        }
        AnimatedVisibility(controls && error == null, enter = fadeIn(tween(150)), exit = fadeOut(tween(250)), modifier = Modifier.fillMaxSize()) {
            TvControls(
                v, watch, playing, pos, dur, buffered, playBtn,
                onSeek = { exo.seekTo(it); poke++ },
                onPanel = { panel = it },
                onOpen = { r -> controls = true; nav.openVideo(r) },
                onChannel = { nav.watchOpen = false; nav.openChannel(v.channelUrl, v.channel) },
                poke = { poke++ },
            )
        }
        if (panel != null) TvPanel(panel!!, onPanel = { panel = it })
    }
}

@Composable
private fun TvControls(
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
    val liked = data.liked.any { it.id == v.id }
    val dislikedSet by app.account.disliked.collectAsState()
    val disliked = v.id in dislikedSet
    val subscribed = data.subs.any { it.url.trimEnd('/') == v.channelUrl.trimEnd('/') }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x99000000), 0.25f to Color.Transparent, 0.45f to Color.Transparent, 1f to Color(0xF2000000)))) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(v.channelAvatar, v.channel, 44.dp)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(v.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(VidsText.meta(v), color = Color(0xFFCCCCCC), fontSize = 14.sp, maxLines = 1)
                }
            }
            Spacer(Modifier.height(14.dp))
            TvSeekBar(pos, dur, buffered, live = w?.hls?.isNotBlank() == true, onSeek = onSeek, onToggle = { player.toggle() })
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvRound(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", fr = playBtn) { player.toggle(); poke() }
                TvRound(Icons.Rounded.SkipPrevious, "Play from the start") { player.exo.seekTo(0); poke() }
                TvRound(Icons.Rounded.SkipNext, "Next") { player.next() }
                Spacer(Modifier.weight(1f))
                TvRound(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like") { lib.toggleLiked(v); poke() }
                TvRound(if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Dislike") { app.account.dislike(v, !disliked); poke() }
                TvRound(if (caption != null) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaption, "Captions") { onPanel("captions") }
                TvRound(Icons.Outlined.Comment, "Comments") { onPanel("comments") }
                TvRound(Icons.Outlined.Settings, "Settings") { onPanel("settings") }
                if (v.channelUrl.isNotBlank()) TvButton(if (subscribed) "Subscribed" else "Subscribe", on = subscribed) {
                    lib.toggleSub(Channel(v.channelUrl, v.channel, v.channelAvatar, w?.subscribers ?: -1, v.verified)); poke()
                }
                TvButton("Channel") { onChannel() }
            }
            val related = w?.related.orEmpty()
            if (related.isNotEmpty()) {
                Text("Up next", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
                LazyRow(contentPadding = PaddingValues(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(related, key = { it.id }) { r -> TvVideoCard(r, onClick = { onOpen(r) }, width = 200.dp, onFocus = poke) }
                    item(key = "more") { LaunchedEffect(related.size) { player.loadMoreRelated() } }
                }
            }
        }
    }
}

/** A round player button: white with a dark icon when the remote is on it. */
@Composable
private fun TvRound(icon: ImageVector, label: String, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(if (focused) Color.White else Color(0x33FFFFFF))
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (focused) Color.Black else Color.White, modifier = Modifier.size(28.dp)) }
}

/** The progress bar: with the remote on it, left and right seek and OK pauses. */
@Composable
private fun TvSeekBar(pos: Long, dur: Long, buffered: Long, live: Boolean, onSeek: (Long) -> Unit, onToggle: () -> Unit) {
    val skip = VidsApp.app.settings.skipSec.value * 1000L
    var focused by remember { mutableStateOf(false) }
    val red = V.red
    Column {
        Box(
            Modifier.fillMaxWidth().height(24.dp)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown || live || dur <= 0) return@onKeyEvent false
                    when {
                        e.key == Key.DirectionLeft -> { onSeek((pos - skip).coerceAtLeast(0)); true }
                        e.key == Key.DirectionRight -> { onSeek((pos + skip).coerceAtMost(dur)); true }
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
                drawRect(Color(0x4DFFFFFF), Offset(0f, y - h / 2), Size(size.width, h))
                drawRect(Color(0x80FFFFFF), Offset(0f, y - h / 2), Size(size.width * buf, h))
                drawRect(red, Offset(0f, y - h / 2), Size(size.width * frac, h))
                if (focused) drawCircle(red, radius = 9.dp.toPx(), center = Offset(size.width * frac, y))
            }
        }
        Row {
            Text(if (live) "LIVE" else tvTime(pos), color = if (live) red else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            if (!live) Text(tvTime(dur), color = Color(0xFFCCCCCC), fontSize = 14.sp)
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
    Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
        LazyColumn(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(400.dp).background(Color(0xF2212121)),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val playing = player.label(source)
            when (kind) {
                "settings" -> {
                    item { PanelTitle("Settings") }
                    item {
                        val q = when (mode) {
                            QualityMode.AUTO -> "Auto" + if (playing.isNotBlank()) " ($playing)" else ""
                            QualityMode.HIGHER -> "Higher picture quality"
                            QualityMode.SAVER -> "Data saver"
                            QualityMode.ADVANCED -> playing
                        }
                        PanelRow("Quality", q, fr = first, more = true) { onPanel("quality") }
                    }
                    item { PanelRow("Playback speed", if (speed == 1f) "Normal" else "${speed}x", more = true) { onPanel("speed") } }
                    item { PanelRow("Captions", caption?.language ?: "Off", more = true) { onPanel("captions") } }
                    item { PanelRow("Loop video", if (loop) "On" else "Off") { player.setLoop(!loop) } }
                }
                "quality" -> {
                    item { PanelTitle("Quality for current video", if (playing.isNotBlank()) "Playing $playing" else "") }
                    if (w != null && w.hls.isNotBlank()) item { Text("Live streams choose their quality on their own.", color = TvColors.ink2, fontSize = 15.sp) }
                    else {
                        item { PanelRow("Auto (recommended)", "Adjusts to your screen and connection", selected = mode == QualityMode.AUTO, fr = first) { player.setMode(QualityMode.AUTO); onPanel(null) } }
                        item { PanelRow("Higher picture quality", "Uses more data", selected = mode == QualityMode.HIGHER) { player.setMode(QualityMode.HIGHER); onPanel(null) } }
                        item { PanelRow("Data saver", "Lower picture quality", selected = mode == QualityMode.SAVER) { player.setMode(QualityMode.SAVER); onPanel(null) } }
                        item { PanelRow("Advanced", "Pick a specific resolution", selected = mode == QualityMode.ADVANCED, more = true) { onPanel("advanced") } }
                    }
                }
                "advanced" -> {
                    item { PanelTitle("Quality for current video", "Pick a specific resolution") }
                    if (w != null) {
                        val up = player.upright(w)
                        itemsIndexed(player.sizes(w)) { i, s ->
                            val step = Quality.step(s.height, up)
                            val hdr = Quality.isHdr(s.codec)
                            PanelRow(Quality.full(s.height, s.fps, up, hdr), selected = mode == QualityMode.ADVANCED && manual == step && manualHdr == hdr, fr = if (i == 0) first else null) {
                                player.setMode(QualityMode.ADVANCED, step, hdr); onPanel(null)
                            }
                        }
                    }
                }
                "speed" -> {
                    item { PanelTitle("Playback speed") }
                    val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                    val focusOn = if (speed in speeds) speed else 1f
                    items(speeds) { s ->
                        PanelRow(if (s == 1f) "Normal" else "${s}x", selected = speed == s, fr = if (s == focusOn) first else null) { player.setSpeed(s); onPanel(null) }
                    }
                }
                "comments" -> {
                    item { PanelTitle("Comments", if ((comments?.total ?: -1) > 0) VidsText.count(comments!!.total.toLong()) else "") }
                    val list = comments?.items.orEmpty()
                    if (comments?.loading == true) item { CircularProgressIndicator(color = Color.White, modifier = Modifier.padding(16.dp)) }
                    else if (list.isEmpty()) item { Text(if (comments?.error != null) "Comments are turned off." else "No comments yet.", color = TvColors.ink2, fontSize = 15.sp, modifier = Modifier.padding(8.dp)) }
                    itemsIndexed(list) { i, c ->
                        if (i >= list.size - 4) LaunchedEffect(list.size) { comments?.more() }
                        PanelRow(c.text, "${c.author} · ${c.time}" + if (c.likes > 0) " · ${VidsText.count(c.likes.toLong())} likes" else "", fr = if (i == 0) first else null) {}
                    }
                }
                "captions" -> {
                    item { PanelTitle("Captions") }
                    item { PanelRow("Off", selected = caption == null, fr = first) { player.setCaption(null); onPanel(null) } }
                    val list = w?.captions.orEmpty().filter { it.mime.contains("vtt") }.distinctBy { it.tag + it.auto }
                    if (list.isEmpty()) item { Text("This video doesn't have captions.", color = TvColors.ink2, fontSize = 15.sp, modifier = Modifier.padding(8.dp)) }
                    items(list, key = { it.url }) { c ->
                        PanelRow(c.language.ifBlank { c.tag } + if (c.auto) " (auto-generated)" else "", selected = caption?.url == c.url) { player.setCaption(c); onPanel(null) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelTitle(title: String, sub: String = "") {
    Column(Modifier.padding(start = 8.dp, bottom = 12.dp)) {
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (sub.isNotBlank()) Text(sub, color = TvColors.ink2, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun PanelRow(title: String, sub: String = "", selected: Boolean = false, more: Boolean = false, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (focused) Color.White else Color.Transparent)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Rounded.Check, null, tint = if (focused) Color.Black else Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, color = if (focused) Color.Black else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (sub.isNotBlank()) Text(sub, color = if (focused) Color(0xFF505050) else TvColors.ink2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (more) Icon(Icons.Rounded.KeyboardArrowRight, null, tint = if (focused) Color.Black else TvColors.ink2)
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
        onDispose { lifecycle.removeObserver(obs); exo.release() }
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
            delay(100)
        }
    }
    LaunchedEffect(index, pager.items.isNotEmpty()) {
        val v = pager.items.getOrNull(index) ?: return@LaunchedEffect
        if (index >= pager.items.size - 4) pager.more()
        exo.stop()
        exo.clearMediaItems()
        val w = cache[v.id] ?: withContext(Dispatchers.IO) { runCatching { app.catalog.watch(v.id) }.getOrNull() }?.also { cache[v.id] = it }
        if (w != null) withContext(Dispatchers.Main) {
            val picture = Quality.pick(w.sources, 1080, upright = true, rank = Codecs::rank) { Codecs.canPlay(it, upright = true) }
            exo.setMediaSource(Sources.build(app.player.dataSources, w, picture, null))
            exo.prepare()
            app.player.exo.pause()
            exo.play()
            lib.watched(w.video.copy(short = true))
        }
        pager.items.getOrNull(index + 1)?.let { n ->
            if (cache[n.id] == null) launch(Dispatchers.IO) { runCatching { app.catalog.watch(n.id) }.getOrNull()?.let { cache[n.id] = it } }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when {
                    e.key == Key.DirectionDown -> { if (index < pager.items.size - 1) index++; true }
                    e.key == Key.DirectionUp -> { if (index > 0) index--; true }
                    isOk(e.key) -> { if (exo.isPlaying) exo.pause() else exo.play(); true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        val v = pager.items.getOrNull(index)?.let { it.filled(cache[it.id]) }
        if (v == null) {
            if (pager.error != null) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(pager.error ?: "", color = TvColors.ink2, fontSize = 16.sp)
                Spacer(Modifier.height(12.dp))
                TvButton("Retry") { pager.load() }
            } else CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        Row(Modifier.fillMaxSize().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().aspectRatio(9f / 16f).clip(RoundedCornerShape(16.dp)).background(TvColors.card)) {
                AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                PlayerSurface(exo, Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x4DFFFFFF))) {
                    Box(Modifier.fillMaxWidth(progress).height(3.dp).background(V.red))
                }
            }
            Column(Modifier.padding(start = 28.dp).width(300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(v.channelAvatar, v.channel, 40.dp)
                    Text(v.channel, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
                }
                Text(v.title, color = Color.White, fontSize = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                val likes = cache[v.id]?.likes ?: -1
                if (likes >= 0) Text(VidsText.count(likes) + " likes", color = TvColors.ink2, fontSize = 14.sp)
                val liked = data.liked.any { it.id == v.id }
                val subscribed = data.subs.any { it.url.trimEnd('/') == v.channelUrl.trimEnd('/') }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(if (liked) "Liked" else "Like", if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, on = liked) { lib.toggleLiked(v) }
                    if (v.channelUrl.isNotBlank()) TvButton(if (subscribed) "Subscribed" else "Subscribe", on = subscribed) { lib.toggleSub(Channel(v.channelUrl, v.channel, v.channelAvatar)) }
                }
                Text("Press up or down for another Short", color = TvColors.ink2, fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp))
            }
        }
    }
}
