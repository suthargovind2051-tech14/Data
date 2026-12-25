@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.keval.vids.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import com.keval.music.core.vids.Hit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Channel
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared pieces of the TV layout: sizes, focus, cards, rows, buttons and panels. */
object TvColors {
    /** Only when Light is picked in Settings: many boxes report a light theme nobody chose. Videos are always on dark. */
    var light by mutableStateOf(false)
    /** The Video side: flat and neutral. Music takes the light of its covers. */
    var clean by mutableStateOf(false)
    private fun of(dark: Long, light: Long) = Color(if (this.light) light else dark)
    val bg get() = if (clean) of(0xFF0F0F0F, 0xFFFFFFFF) else of(0xFF0B0A0D, 0xFFFBF8F7)
    val card get() = of(0x24FFFFFF, 0x1717141A)
    val panel get() = of(0xF91B1820, 0xFAFDFBFA)
    val ink get() = of(0xFFF1F1F1, 0xFF1D1A20)
    val ink2 get() = of(0xFFBDB9C1, 0xFF625C66)
    val strong get() = of(0xFFFFFFFF, 0xFF17141A)
    /** What the remote is on: its fill, and the words on that. */
    val on get() = of(0xFFFFFFFF, 0xFF17141A)
    val onInk get() = of(0xFF000000, 0xFFFFFFFF)
    val on2 get() = of(0xFF4A4A4A, 0xFFCFCAD2)
    val glass get() = if (clean) of(0xF5212121, 0xFFF2F2F2) else of(0xE01B1820, 0xE6FFFFFF)
    val rim get() = if (clean) Color(0x00000000) else of(0x24FFFFFF, 0xFFFFFFFF)
}

/** The picture under the remote; the whole screen takes its light. */
val LocalTvGlow = staticCompositionLocalOf { mutableStateOf<String?>(null) }
/** Whether a Home is at its top, where the Video and Music switch has room. */
val LocalTvAtTop = staticCompositionLocalOf { mutableStateOf(true) }

@Composable
fun TvTellsTop(list: androidx.compose.foundation.lazy.LazyListState) {
    val top = LocalTvAtTop.current
    LaunchedEffect(list) { androidx.compose.runtime.snapshotFlow { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 40 }.collect { top.value = it } }
    DisposableEffect(list) { onDispose { top.value = true } }
}

/** The menu's width when closed; everything else starts to its right. */
val TV_RAIL = 88.dp
/** From the menu to the content, and from the content to the edge of the picture (TVs can cut the edges). */
val TV_START = 24.dp
val TV_END = 48.dp
val TV_TOP = 28.dp
val TV_CARD = 186.dp

/**
 * Every TV shows the same layout, 960 by 540, whatever density the box reports: many boxes run a
 * 1080p picture at a phone's or a tablet's density, which made everything tiny or huge.
 */
@Composable
fun TvScale(clear: Boolean = false, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize().then(if (clear) Modifier else Modifier.background(TvColors.bg))) {
        val scale = minOf(constraints.maxWidth / 960f, constraints.maxHeight / 540f)
        val font = LocalDensity.current.fontScale.coerceIn(1f, 1.15f)
        CompositionLocalProvider(LocalDensity provides Density(scale, font), LocalTvScope provides { block -> scope.launch { block() } }) { content() }
    }
}

// ---- Focus ---------------------------------------------------------------------------------------

fun isOk(k: Key) = k == Key.DirectionCenter || k == Key.Enter || k == Key.NumPadEnter || k == Key.ButtonA

/**
 * Makes a TV control selectable with the remote whatever mode the device starts in (a plain
 * clickable only takes focus once the device is in remote mode). OK clicks it, holding OK is
 * [onLong], and a tap or a mouse works too.
 */
fun Modifier.tvClick(onClick: () -> Unit, onLong: (() -> Unit)? = null): Modifier = composed {
    // Only a press that began here counts: letting go after a new screen opened clicks nothing on it.
    var down by remember { mutableStateOf(false) }
    this
        .semantics(mergeDescendants = true) { role = Role.Button; this.onClick { onClick(); true } }
        .onKeyEvent { e ->
            if (!isOk(e.key)) return@onKeyEvent false
            when (e.type) {
                KeyEventType.KeyDown -> if (e.nativeKeyEvent.repeatCount == 0) down = true else if (down && onLong != null) { down = false; onLong() }
                KeyEventType.KeyUp -> if (down) { down = false; onClick() }
            }
            true
        }
        .onFocusChanged { if (!it.isFocused) down = false }
        .focusable()
        .pointerInput(onClick, onLong) { detectTapGestures(onLongPress = onLong?.let { { _ -> it() } }) { onClick() } }
}

/** One screen as the remote left it: which card it was on, and what the screen had loaded or typed. */
class TvPage {
    var spot: String? = null
    val kept = HashMap<String, Any>()
}

/** Where the remote goes when a screen opens again. */
class TvReturn(val spot: String?) { val requester = FocusRequester(); var done = spot == null }

val LocalTvPage = staticCompositionLocalOf { TvPage() }
val LocalTvReturn = staticCompositionLocalOf { TvReturn(null) }
/** How many panels or questions are open; the left menu dims behind them. */
val LocalTvDim = staticCompositionLocalOf { mutableIntStateOf(0) }

@Composable
private fun Dim() { val dim = LocalTvDim.current; DisposableEffect(Unit) { dim.intValue++; onDispose { dim.intValue-- } } }

/** Opens the menu of a video (holding OK on its card). */
val LocalTvMenu = staticCompositionLocalOf<(TvMenuFor) -> Unit> { {} }

/** Runs something after the piece that asked for it is gone. */
val LocalTvScope = staticCompositionLocalOf<(suspend () -> Unit) -> Unit> { {} }

class TvMenuFor(val video: Video, val card: FocusRequester, val history: Boolean)

/** Like remember, but it's still there when you come back to the screen from a video. */
@Composable
@Suppress("UNCHECKED_CAST")
fun <T : Any> keep(name: String, make: () -> T): T = LocalTvPage.current.let { p -> remember(p, name) { p.kept.getOrPut(name, make) as T } }

/** Remembers that the remote was here, and brings it back here. */
fun Modifier.tvSpot(spot: String?): Modifier = if (spot == null) this else composed {
    val page = LocalTvPage.current
    val back = LocalTvReturn.current
    (if (back.spot == spot) Modifier.focusRequester(back.requester) else Modifier).onFocusChanged { if (it.isFocused) page.spot = spot }
}

/** Puts the remote where it was on this screen, or on [first], once there's something to be on. */
@Composable
fun TvFocus(first: FocusRequester, key: Any? = Unit, enabled: Boolean = true) {
    val back = LocalTvReturn.current
    LaunchedEffect(key, enabled) {
        if (!enabled) return@LaunchedEffect
        repeat(6) {
            delay(60)
            if (!back.done && runCatching { back.requester.requestFocus() }.isSuccess) { back.done = true; return@LaunchedEffect }
        }
        back.done = true
        repeat(10) { if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect; delay(60) }
    }
}

/** Requests focus once, a moment after it's laid out. */
@Composable
fun FocusOnce(fr: FocusRequester, key: Any? = Unit, enabled: Boolean = true) {
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(key, enabled) {
        if (!enabled) return@LaunchedEffect
        // On a screen that has only just opened, Android can turn the first request down: ask until it's taken.
        repeat(12) {
            delay(80)
            runCatching { fr.requestFocus() }
            if (view.hasFocus()) return@LaunchedEffect
        }
    }
}

/** Keeps the remote inside a panel or a question until it's closed. */
fun Modifier.tvStay(): Modifier = this.focusProperties { exit = { FocusRequester.Cancel } }.focusGroup()

/** Scrolls so the card under the remote always sits at the same place, the way TV apps do. */
@Composable
fun TvPin(at: Dp, content: @Composable () -> Unit) {
    val px = with(LocalDensity.current) { at.toPx() }
    val spec = remember(px) { object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - px } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** Draws the card under the remote a little larger. Before Android 10 only its outline shows: those can cut it off at the card's edge, and slow boxes stay smooth. */
internal fun Modifier.grow(by: () -> Float): Modifier = if (android.os.Build.VERSION.SDK_INT < 29) this else drawWithContent { val f = by(); if (f == 1f) drawContent() else scale(f) { this@drawWithContent.drawContent() } }

// ---- Cards ---------------------------------------------------------------------------------------

private val CARD = RoundedCornerShape(16.dp)

/** A video card that grows and gets a white outline when the remote is on it. Holding OK opens its menu. */
@Composable
fun TvVideoCard(
    v: Video, onClick: () -> Unit, width: Dp = TV_CARD, progress: Float? = null, fr: FocusRequester? = null,
    spot: String? = null, history: Boolean = false, lines: Int = 2, onFocus: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "card")
    val self = remember { FocusRequester() }
    val menu = LocalTvMenu.current
    Column(
        Modifier.width(width).zIndex(if (focused) 1f else 0f).grow { scale }
            .focusRequester(self)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot(spot)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus?.invoke() }
            .tvClick(onClick) { menu(TvMenuFor(v, self, history)) },
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(CARD).background(TvColors.card)
                .then(if (focused) Modifier.border(3.dp, TvColors.on, CARD) else Modifier),
        ) {
            AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            when {
                v.live -> TimeBadge("LIVE", Modifier.align(Alignment.BottomEnd).padding(8.dp), live = true)
                v.durationSec > 0 -> TimeBadge(VidsText.duration(v.durationSec), Modifier.align(Alignment.BottomEnd).padding(8.dp))
            }
            // What you watched here, else what YouTube says you watched on another device.
            val done = progress ?: v.watched.takeIf { it > 0 }?.div(100f)
            if (done != null && done > 0.01f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color(0x99717171)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(done.coerceIn(0f, 1f)).height(5.dp).background(V.red))
            }
        }
        Text(v.title, color = if (focused) TvColors.on else TvColors.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 19.sp, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        if (v.channel.isNotBlank()) Text(v.channel, color = TvColors.ink2, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Text(VidsText.meta(v.copy(channel = "")), color = TvColors.ink2, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun TvShortCard(v: Video, spot: String? = null, onFocus: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "short")
    Box(
        Modifier.width(118.dp).aspectRatio(9f / 16f).zIndex(if (focused) 1f else 0f).grow { scale }
            .clip(CARD).background(TvColors.card)
            .then(if (focused) Modifier.border(3.dp, TvColors.on, CARD) else Modifier)
            .tvSpot(spot)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus?.invoke() }
            .tvClick(onClick),
    ) {
        AsyncImage(v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xD9000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text(v.title, color = Color.White, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (v.views >= 0) Text(VidsText.views(v.views), color = Color(0xFFDDDDDD), fontSize = 12.sp)
        }
    }
}

/** A channel: its round picture and name. */
@Composable
fun TvChannelCard(c: Channel, fr: FocusRequester? = null, spot: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "channel")
    Column(
        Modifier.width(96.dp).grow { scale }
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot(spot)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(78.dp).then(if (focused) Modifier.border(3.dp, TvColors.on, androidx.compose.foundation.shape.CircleShape) else Modifier), contentAlignment = Alignment.Center) { Avatar(c.avatar, c.name, if (focused) 72.dp else 78.dp) }
        Text(c.name, color = if (focused) TvColors.on else TvColors.ink2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

/** A playlist: a picture with how many videos are in it. */
@Composable
fun TvPlaylistCard(p: PlaylistItem, spot: String? = null, fr: FocusRequester? = null, onFocus: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.07f else 1f, label = "playlist")
    Column(
        Modifier.width(TV_CARD).zIndex(if (focused) 1f else 0f).grow { scale }.then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot(spot).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus?.invoke() }.tvClick(onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(CARD).background(TvColors.card).then(if (focused) Modifier.border(3.dp, TvColors.on, CARD) else Modifier), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, null, tint = TvColors.ink2, modifier = Modifier.size(40.dp))
            if (p.thumb.isNotBlank()) AsyncImage(p.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (p.mix || p.count >= 0) TimeBadge(if (p.mix) "Mix" else "${p.count} videos", Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
        Text(p.name, color = if (focused) TvColors.on else TvColors.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
        if (p.by.isNotBlank()) Text(p.by, color = TvColors.ink2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---- The big cards ---------------------------------------------------------------------------------

/** One of the big cards at the top of a Home. [menu] is what holding OK opens. */
class TvBig(val key: String, val spot: String, val title: String, val line: String, val image: String, val label: String = "", val progress: Float? = null, val live: Boolean = false, val menu: Video? = null, val history: Boolean = false, val open: () -> Unit)

/** The first row: the card under the remote is large, the ones after it stand smaller beside it. Only drawing moves, so slow boxes keep up. */
@Composable
fun TvBigRow(cards: List<TvBig>, width: Dp, height: Dp, fr: FocusRequester? = null, more: (() -> Unit)? = null) {
    var at by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    TvRow(cards, { it.key }, gap = 24.dp, more = more) { i, c -> TvBigCard(c, i, at, width, height, if (i == 0) fr else null) { at = i } }
}

private const val SMALL = 0.82f

@Composable
private fun TvBigCard(c: TvBig, i: Int, at: Int, width: Dp, height: Dp, fr: FocusRequester?, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val big = animateFloatAsState(if (i == at) 1f else 0f, tween(280, easing = Motion.IN), label = "big")
    val after = animateFloatAsState(if (i > at) 1f else 0f, tween(280, easing = Motion.IN), label = "after")
    val ring = animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "ring")
    val self = remember { FocusRequester() }
    val menu = LocalTvMenu.current
    val glow = LocalTvGlow.current
    val on = TvColors.on
    Box(
        Modifier.width(width * SMALL).height(height).zIndex(if (i == at) 1f else 0f).focusRequester(self).then(if (fr != null) Modifier.focusRequester(fr) else Modifier).tvSpot(c.spot)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { onFocus(); glow.value = c.image } }
            .tvClick(c.open, c.menu?.let { v -> { menu(TvMenuFor(v, self, c.history)) } }),
    ) {
        Box(
            Modifier.wrapContentSize(Alignment.BottomStart, unbounded = true).size(width, height)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 1f)
                    val s = SMALL + (1f - SMALL) * big.value
                    scaleX = s; scaleY = s
                    translationX = size.width * (1f - SMALL) * after.value
                }
                .drawBehind {
                    if (ring.value > 0f) { val o = 6.dp.toPx(); drawRoundRect(on, Offset(-o, -o), Size(size.width + 2 * o, size.height + 2 * o), CornerRadius(30.dp.toPx()), style = Stroke(3.dp.toPx()), alpha = ring.value) }
                }
                .clip(RoundedCornerShape(24.dp)).background(Color(0xFF26222B)),
        ) {
            // The large picture when YouTube has one.
            val large = c.menu?.takeIf { width > height }?.let { "https://i.ytimg.com/vi/${it.id}/maxresdefault.jpg" }
            var small by remember(c.image) { mutableStateOf(large == null) }
            AsyncImage(if (small) c.image else large, null, contentScale = ContentScale.Crop, onError = { small = true }, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xD9000000))))
            if (c.label.isNotBlank()) Text(c.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(14.dp).clip(RoundedCornerShape(50)).background(Color(0x80000000)).padding(horizontal = 11.dp, vertical = 5.dp))
            if (c.live) TimeBadge("LIVE", Modifier.align(Alignment.TopEnd).padding(14.dp), live = true)
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 22.dp, end = 20.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.title, color = Color.White, fontSize = if (width > height) 26.sp else 22.sp, lineHeight = if (width > height) 30.sp else 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (c.line.isNotBlank()) Text(c.line, color = Color(0xE0FFFFFF), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
                Box(Modifier.padding(start = 14.dp).size(50.dp).graphicsLayer { alpha = big.value }.clip(androidx.compose.foundation.shape.CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(30.dp)) }
            }
            if (c.progress != null && c.progress in 0.01f..0.97f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color(0x66FFFFFF))) { Box(Modifier.fillMaxWidth(c.progress).height(5.dp).background(V.red)) }
        }
    }
}

// ---- Buttons and titles --------------------------------------------------------------------------

/** A pill button: white with dark text when the remote is on it. */
@Composable
fun TvButton(text: String, icon: ImageVector? = null, fr: FocusRequester? = null, on: Boolean = false, spot: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
            .background(animateColorAsState(if (focused) TvColors.on else if (on) TvColors.ink2.copy(alpha = 0.45f) else TvColors.card, tween(110), label = "button").value)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .tvSpot(spot)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = if (focused) TvColors.onInk else TvColors.strong, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        Text(text, color = if (focused) TvColors.onInk else TvColors.strong, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** A screen's title. */
@Composable
fun TvTitle(text: String, sub: String = "") {
    Column(Modifier.padding(top = TV_TOP, bottom = 16.dp)) {
        Text(text, color = TvColors.ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) Text(sub, color = TvColors.ink2, fontSize = 16.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun TvRowTitle(text: String, icon: ImageVector? = null) {
    Row(Modifier.padding(start = TV_START), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = V.red, modifier = Modifier.padding(end = 6.dp).size(22.dp))
        Text(text, color = TvColors.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** An empty list or an error: what it is, and a way on for the remote. */
@Composable
fun TvEmpty(text: String, button: String, onClick: () -> Unit) {
    val fr = remember { FocusRequester() }
    FocusOnce(fr)
    Column {
        Text(text, color = TvColors.ink2, fontSize = 17.sp, modifier = Modifier.widthIn(max = 560.dp).padding(bottom = 18.dp))
        Row { TvButton(button, fr = fr) { onClick() } }
    }
}

// ---- Rows and grids ------------------------------------------------------------------------------

/** A row that keeps the card under the remote at its left edge, and comes back to the same card. */
@Composable
fun <T> TvRow(items: List<T>, key: (T) -> Any, modifier: Modifier = Modifier, gap: Dp = 18.dp, more: (() -> Unit)? = null, card: @Composable (Int, T) -> Unit) {
    val state = rememberLazyListState()
    val near by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 5 } }
    LaunchedEffect(near, items.size) { if (near) more?.invoke() }
    // Coming back to the row lands on the card you left, unless the whole screen is being brought back.
    var last by remember { mutableStateOf<Any?>(null) }
    val lastCard = remember { FocusRequester() }
    val back = LocalTvReturn.current
    TvPin(TV_START) {
        LazyRow(
            state = state,
            modifier = modifier.focusProperties {
                enter = { if (back.done && last != null && state.layoutInfo.visibleItemsInfo.any { it.key == last }) lastCard else FocusRequester.Default }
            }.focusGroup(),
            contentPadding = PaddingValues(start = TV_START, end = TV_END, top = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            itemsIndexed(items, key = { _, t -> key(t) }) { i, t ->
                val k = key(t)
                Box((if (k == last) Modifier.focusRequester(lastCard) else Modifier).onFocusChanged { if (it.hasFocus) last = k }.focusGroup()) { card(i, t) }
            }
        }
    }
}

/** A titled row of videos that loads more as you move right. [list]: a playlist, which plays through. */
@Composable
fun TvShelf(
    title: String, videos: List<Video>, nav: Nav, name: String = title, progressOf: Map<String, Float> = emptyMap(), fr: FocusRequester? = null,
    history: Boolean = false, list: Boolean = false, onFocus: ((Video) -> Unit)? = null, more: (() -> Unit)? = null,
) {
    if (videos.isEmpty()) return
    Column {
        TvRowTitle(title)
        TvRow(videos, { it.id }, more = more) { i, v ->
            TvVideoCard(v, onClick = { if (list) nav.openVideo(v, videos, title) else nav.openVideo(v) }, progress = progressOf[v.id], fr = if (i == 0) fr else null, spot = "$name/${v.id}", history = history, onFocus = onFocus?.let { f -> { f(v) } })
        }
    }
}

@Composable
fun TvPagerShelf(title: String, pager: Pager<Hit>, nav: Nav, name: String = title, fr: FocusRequester? = null, onFocus: ((Video) -> Unit)? = null) {
    LaunchedEffect(pager) { pager.ensure() }
    if (pager.loading && pager.items.isEmpty()) {
        val light = rememberShimmer(TvColors.card, TvColors.glass).block
        Column {
            TvRowTitle(title)
            Row(Modifier.padding(start = TV_START, top = 12.dp, bottom = 58.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(4) { Box(Modifier.width(TV_CARD).aspectRatio(16f / 9f).clip(CARD).then(light)) }
            }
        }
        return
    }
    // Mixes and playlists keep YouTube's place between the videos; Shorts have a row of their own.
    val hits = remember(pager.items) { pager.items.filter { it is Hit.V || it is Hit.P } }
    if (hits.isEmpty()) return
    Column {
        // Why these aren't YouTube's own for you, with a button that asks again.
        if (pager.note.isBlank()) TvRowTitle(title)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TvRowTitle(title)
            Text(pager.note, color = TvColors.ink2, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Box(Modifier.padding(end = TV_END)) { TvButton("Try again", spot = "$name/note") { pager.load(refresh = true) } }
        }
        TvRow(hits, ::hitKey, more = { pager.more() }) { i, h ->
            TvHitCard(h, nav, name, fr = if (i == 0) fr else null, onFocus = onFocus)
        }
    }
}

/** A video, Mix or playlist on TV. */
@Composable
fun TvHitCard(h: Hit, nav: Nav, name: String, progress: Float? = null, fr: FocusRequester? = null, history: Boolean = false, lines: Int = 2, onOpen: ((Video) -> Unit)? = null, onFocus: ((Video) -> Unit)? = null) {
    when (h) {
        is Hit.V -> TvVideoCard(
            h.video, onClick = { if (onOpen != null) onOpen(h.video) else nav.openVideo(h.video) }, progress = progress, fr = fr, spot = "$name/${h.video.id}",
            history = history, lines = lines, onFocus = onFocus?.let { f -> { f(h.video) } },
        )
        is Hit.P -> TvPlaylistCard(h.playlist, "$name/${h.playlist.url}", fr, onFocus = onFocus?.let { f -> { h.playlist.let { p -> if (p.first.isNotBlank()) f(Video(p.first, p.name, p.by.ifBlank { "Mix" }, thumb = p.thumb)) } } }) { nav.openList(h.playlist) }
        else -> Unit
    }
}

/** Four videos across, loading more as you move down. [list]: the name of the playlist they are, which plays through. */
@Composable
fun TvVideoGrid(
    videos: List<Video>, nav: Nav, header: (@Composable () -> Unit)? = null, fr: FocusRequester? = null, footer: (@Composable () -> Unit)? = null,
    history: Boolean = false, progressOf: Map<String, Float> = emptyMap(), moreKey: Int = 0, list: String? = null, onOpen: ((Video) -> Unit)? = null, more: (() -> Unit)? = null,
) = TvHitGrid(
    remember(videos) { videos.map { Hit.V(it) } }, nav, header, fr, footer, history, progressOf, moreKey,
    onOpen = { v -> onOpen?.invoke(v); if (list != null) nav.openVideo(v, videos, list) else nav.openVideo(v) }, more = more,
)

/** [TvVideoGrid] for lists with Mixes and playlists between the videos. */
@Composable
fun TvHitGrid(
    videos: List<Hit>, nav: Nav, header: (@Composable () -> Unit)? = null, fr: FocusRequester? = null, footer: (@Composable () -> Unit)? = null,
    history: Boolean = false, progressOf: Map<String, Float> = emptyMap(), moreKey: Int = 0, onOpen: (Video) -> Unit, more: (() -> Unit)? = null,
) {
    val state = rememberLazyGridState()
    val near by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 8 } }
    LaunchedEffect(near, videos.size, moreKey) { if (near) more?.invoke() }
    TvPin(150.dp) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4), state = state,
            contentPadding = PaddingValues(start = TV_START, end = TV_END, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
            itemsIndexed(videos, key = { _, h -> hitKey(h) }) { i, h ->
                TvHitCard(h, nav, "grid", progress = (h as? Hit.V)?.let { progressOf[it.video.id] }, fr = if (i == 0) fr else null, history = history, onOpen = onOpen)
            }
            if (footer != null) item(key = "footer", span = { GridItemSpan(maxLineSpan) }) { footer() }
        }
    }
}

@Composable
fun TvFooter(pager: Pager<*>) {
    when {
        pager.loading || pager.loadingMore -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = TvColors.ink2, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
        }
        pager.error != null && pager.items.isEmpty() -> TvEmpty(pager.error ?: "", "Try again") { pager.load() }
        else -> Spacer(Modifier.height(16.dp))
    }
}

// ---- Panels and questions ------------------------------------------------------------------------

/** A list of choices that slides over the right side. Back closes it. */
@Composable
fun TvPanelBox(onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    BackHandler { onBack() }
    Dim()
    Box(Modifier.fillMaxSize().zIndex(5f)) {
        Box(Modifier.fillMaxSize().arrive(ms = 180).background(Color(0x80000000)))
        LazyColumn(
            Modifier.align(Alignment.CenterEnd).arrive(x = 70.dp, ms = 240).fillMaxHeight().width(410.dp).background(TvColors.panel).tvStay(),
            contentPadding = PaddingValues(start = 20.dp, end = TV_END - 12.dp, top = 34.dp, bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
fun TvPanelTitle(title: String, sub: String = "") {
    Column(Modifier.padding(start = 12.dp, bottom = 14.dp)) {
        Text(title, color = TvColors.strong, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) Text(sub, color = TvColors.ink2, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun TvPanelRow(title: String, sub: String = "", selected: Boolean = false, more: Boolean = false, icon: ImageVector? = null, lines: Int = 2, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) TvColors.onInk else TvColors.strong
    Row(
        Modifier.fillMaxWidth().clip(CARD).background(animateColorAsState(if (focused) TvColors.on else Color(0x00FFFFFF), tween(110), label = "row").value)
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .tvClick(onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = ink, modifier = Modifier.padding(end = 16.dp).size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
            if (sub.isNotBlank()) Text(sub, color = if (focused) TvColors.on2 else TvColors.ink2, fontSize = 14.sp, lineHeight = 18.sp, maxLines = lines, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Rounded.Check, "Selected", tint = ink, modifier = Modifier.padding(start = 10.dp).size(22.dp))
        if (more) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = if (focused) TvColors.onInk else TvColors.ink2)
    }
}

/** A question in the middle of the screen; the remote starts on the first button. */
@Composable
fun TvAsk(title: String, text: String, buttons: List<Pair<String, () -> Unit>>, onBack: () -> Unit, picture: (@Composable () -> Unit)? = null, body: (@Composable () -> Unit)? = null) {
    val first = remember { FocusRequester() }
    BackHandler { onBack() }
    Dim()
    FocusOnce(first)
    Box(Modifier.fillMaxSize().zIndex(6f).pointerInput(Unit) { detectTapGestures { } }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().arrive(ms = 180).background(Color(0xB3000000)))
        Column(Modifier.arrive(from = 0.94f, ms = 240).width(540.dp).clip(RoundedCornerShape(20.dp)).background(TvColors.panel).padding(32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (picture != null) Box(Modifier.padding(end = 18.dp)) { picture() }
                Column {
                    Text(title, color = TvColors.strong, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
                    if (text.isNotBlank()) Text(text, color = TvColors.ink2, fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            body?.invoke()
            Row(Modifier.padding(top = 26.dp).tvStay(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                buttons.forEachIndexed { i, (label, act) -> TvButton(label, fr = if (i == 0) first else null) { act() } }
            }
        }
    }
}

/** A problem's details in small print, to read out or take a picture of. */
@Composable
fun TvDetails(text: String, onBack: () -> Unit) = TvAsk(
    "What happened", "Take a picture of this to show what went wrong.", listOf("Done" to onBack), onBack,
    body = {
        Column(Modifier.padding(top = 14.dp).heightIn(max = 290.dp).clip(CARD).background(TvColors.bg).padding(14.dp)) {
            Text(text, color = TvColors.ink, fontSize = 11.sp, lineHeight = 14.sp, overflow = TextOverflow.Ellipsis)
        }
    },
)
