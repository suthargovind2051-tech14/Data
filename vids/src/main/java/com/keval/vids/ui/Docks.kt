package com.keval.vids.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import android.os.Build
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.keval.music.core.vids.Video
import com.keval.vids.VidsApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * The bars at the bottom of the Music side: the song that plays and the tabs, in six looks to
 * choose from in Music settings. [song] and [tabs] are how high those parts are; [corner] is the
 * cover's, for the picture that flies into it.
 */
enum class DockLook(val title: String, val line: String, val song: Dp, val tabs: Dp, val corner: Dp) {
    GLASS("Clear glass", "One softly blurred bar. Hold it and slide to jump", 68.dp, 58.dp, 14.dp),
    ISLANDS("Two islands", "The song in its cover's colours. Hold it and slide to jump", 73.dp, 58.dp, 23.dp),
    LINE("One line", "The tabs fold away. Hold the cover and turn it to jump", 62.dp, 0.dp, 20.dp),
    MIDDLE("Cover in the middle", "Tap the cover to pause, swipe it for another song, hold and turn it to jump", 32.dp, 64.dp, 36.dp),
    WAVE("Sound wave", "A moving wave you can pull to jump", 108.dp, 52.dp, 15.dp),
    EDGE("Quiet edge", "No box, just the end of the page. Hold it and slide to jump", 78.dp, 50.dp, 10.dp);

    companion object {
        const val FIRST = 1
        fun of(n: Int) = entries.getOrElse(n) { entries[FIRST] }
    }
}

/** What the page under a glass bar looks like right now. Only kept while that bar is chosen, and only where Android can blur it. */
class Behind {
    internal var page by mutableStateOf<GraphicsLayer?>(null)
    companion object { val can = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
}

/** Keeps what's drawn here for [glassOver]. */
fun Modifier.keptFor(behind: Behind): Modifier = composed {
    val layer = rememberGraphicsLayer()
    DisposableEffect(layer) { behind.page = layer; onDispose { behind.page = null } }
    drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }
}

private fun Modifier.glassOver(behind: Behind?, base: Color): Modifier = composed {
    if (behind == null) return@composed background(base.copy(alpha = 1f))
    val soft = rememberGraphicsLayer()
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    onPlaced { at[0] = it }.drawBehind {
        drawRect(base.copy(alpha = 1f))
        val page = behind.page
        val me = at[0]?.takeIf { it.isAttached }
        if (page != null && me != null) {
            val p = me.positionInRoot()
            soft.renderEffect = BlurEffect(22.dp.toPx(), 22.dp.toPx(), TileMode.Clamp)
            soft.record(size = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))) { translate(-p.x, -p.y) { drawLayer(page) } }
            drawLayer(soft)
        }
        drawRect(base.copy(alpha = 0.66f))
    }
}

/** With "One line" the tabs fold away as you go down a list, and come back when you go up. */
class Folding : NestedScrollConnection {
    var open by mutableStateOf(true)
    private var run = 0f
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y != 0f) {
            run = if (run * consumed.y < 0f) consumed.y else run + consumed.y
            if (run < -40f) open = false else if (run > 40f) open = true
        }
        return Offset.Zero
    }
}

/** How much of the page's end the bar covers, above the system's own bar. */
internal fun dockRoom(look: DockLook, song: Boolean, tabs: Boolean): Dp {
    val line = look == DockLook.LINE && !song && tabs
    val h = (if (song) look.song else 0.dp) + (if (line) look.song else if (tabs) look.tabs else 0.dp)
    return if (h == 0.dp) 8.dp else h + if (look == DockLook.EDGE) 12.dp else 20.dp
}

// ---- What every bar needs from the player ----------------------------------------------------------

private class Now(val v: Video, val playing: Boolean, val cover: Boolean, val filmed: Boolean, val pull: DockPull, val at: () -> Float)

@Composable
private fun rememberNow(): Now? {
    val player = VidsApp.app.player
    val video by player.video.collectAsState()
    val playing by player.playing.collectAsState()
    val up by player.upNext.collectAsState()
    val picture by player.picture.collectAsState()
    val watch by player.watch.collectAsState()
    val at = remember { mutableFloatStateOf(0f) }
    val v = video ?: return null
    val pull = remember(v.id) {
        val exo = player.exo
        DockPull({ if (exo.isCurrentMediaItemLive) 0 else exo.duration.coerceAtLeast(0) }, { if (exo.duration > 0) (exo.currentPosition.toFloat() / exo.duration).coerceIn(0f, 1f) else 0f }) { f ->
            at.floatValue = f
            if (exo.duration > 0) exo.seekTo((f * exo.duration).toLong())
        }
    }
    LaunchedEffect(v.id) {
        while (true) {
            val d = player.exo.duration
            at.floatValue = if (d > 0) (player.exo.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }
    return Now(v, playing, up.song && !picture, watch != null, pull) { pull.to ?: at.floatValue }
}

/** Up opens the song, a swipe to either side closes it. */
private fun Modifier.songGestures(onOpen: () -> Unit, onClose: () -> Unit): Modifier = composed {
    val scope = rememberCoroutineScope()
    val aside = remember { Animatable(0f) }
    val open by rememberUpdatedState(onOpen)
    val close by rememberUpdatedState(onClose)
    graphicsLayer { translationX = aside.value; alpha = 1f - (abs(aside.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f) * 0.7f }
        .pointerInput(Unit) {
            var up = 0f
            detectVerticalDragGestures(onDragStart = { up = 0f }) { c, dy -> c.consume(); up -= dy; if (up > 18.dp.toPx()) { up = Float.NEGATIVE_INFINITY; open() } }
        }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    scope.launch {
                        if (abs(aside.value) > size.width * 0.3f) { aside.animateTo(if (aside.value > 0) size.width.toFloat() else -size.width.toFloat(), tween(160)); close() }
                        else aside.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 500f))
                    }
                },
                onDragCancel = { scope.launch { aside.animateTo(0f) } },
            ) { c, dx -> c.consume(); scope.launch { aside.snapTo(aside.value + dx) } }
        }
        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Open the player") { open() }
}

/** The song's cover, or the video itself where there's room for it. */
@Composable
private fun Cover(now: Now, look: DockLook, size: Dp, round: Boolean = false) {
    DisposableEffect(Unit) { onDispose { MiniAt.now = null } }
    val place = Modifier.flies(MINI_ID, now.v.image, look.corner).onPlaced { MiniAt.now = it.boundsInWindow() }
    if (now.cover || round) SongCover(now.v, Modifier.size(size).then(place), if (round) size / 2 else look.corner)
    else Box(Modifier.width(size * 16 / 9).height(size).clip(RoundedCornerShape(minOf(look.corner, 14.dp))).background(Color.Black)) {
        if (now.filmed) PlayerSurface(VidsApp.app.player.exo, Modifier.fillMaxSize())
        else AsyncImage(now.v.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun RowScope.Words(now: Now, ink: Color, dim: Color) = AnimatedContent(now.pull.to != null && !now.pull.turning, Modifier.weight(1f).padding(horizontal = 12.dp), label = "words", contentAlignment = Alignment.CenterStart, transitionSpec = {
    (slideInVertically(tween(220, easing = Motion.IN)) { it / 3 } + fadeIn(tween(160))) togetherWith (slideOutVertically(tween(160)) { -it / 3 } + fadeOut(tween(100)))
}) { held -> if (held) PullWords(now.pull, ink, dim) else NameWords(now, ink, dim) }

/** Where you'd go, in place of the name while you hold the song. */
@Composable
private fun PullWords(pull: DockPull, ink: Color, dim: Color) {
    var w by remember { mutableStateOf(pull.words()) }
    if (pull.to != null) w = pull.words()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(w.first, style = Type.header.copy(fontSize = 23.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = ink, maxLines = 1)
        Text("${w.second} of ${pull.whole()}", style = Type.meta, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NameWords(now: Now, ink: Color, dim: Color) = Column {
    Text(now.v.title.ifBlank { "Loading" }, style = Type.rowTitle, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(now.v.channel, style = Type.meta, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun PauseButton(now: Now, ink: Color, size: Dp = 28.dp) = IconButton(onClick = { VidsApp.app.player.toggle() }) { PlayPauseIcon(now.playing, ink, Modifier.size(size)) }

/** On to the next song; a video from the other side is closed instead. */
@Composable
private fun NextButton(now: Now, ink: Color, onClose: () -> Unit) = IconButton(onClick = { if (now.cover) VidsApp.app.player.next() else onClose() }) {
    Icon(if (now.cover) Icons.Rounded.SkipNext else Icons.Rounded.Close, if (now.cover) "Next" else "Close", tint = ink, modifier = Modifier.size(28.dp))
}

/** How far the song is, as a ring round [content]. Only the drawing follows the song. */
@Composable
private fun Ring(size: Dp, width: Dp, color: Color, at: () -> Float, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(
    modifier.size(size).drawBehind {
        val w = width.toPx()
        val o = Offset(w / 2, w / 2); val s = Size(this.size.width - w, this.size.height - w)
        drawArc(color, 0f, 360f, false, o, s, alpha = 0.22f, style = Stroke(w))
        drawArc(color, -90f, 360f * at(), false, o, s, style = Stroke(w, cap = StrokeCap.Round))
    },
    contentAlignment = Alignment.Center, content = content,
)

private fun Modifier.floating(corner: Dp): Modifier = shadow(14.dp, RoundedCornerShape(corner), ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.5f)).clip(RoundedCornerShape(corner))

/** The bar's own colour, with a breath of what's playing. Solid, so no words of the page come through. */
@Composable
private fun dockColor(image: String?, much: Float = 0.3f): Color {
    val tint = rememberSteadyTint(image)?.deep
    val base = V.sheet
    return animateColorAsState(if (tint == null) base else lerp(base, tint, if (V.dark) much else 0.1f), tween(MELT_MS), label = "dock").value
}

@Composable
private fun Modifier.solid(corner: Dp, color: Color): Modifier = floating(corner).drawBehind { drawRect(color) }.border(1.dp, V.rim, RoundedCornerShape(corner))

/** The page fades behind a bar made of several parts, so its words don't show in the gaps between them. */
@Composable
private fun Modifier.calm(on: Boolean): Modifier {
    if (!on) return this
    val bg = V.bg
    return drawBehind {
        val up = 26.dp.toPx(); val side = 40.dp.toPx(); val h = size.height + up + 60.dp.toPx()
        drawRect(Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.4f to bg.copy(alpha = 0.9f), 1f to bg, startY = -up, endY = h - up), Offset(-side, -up), Size(size.width + 2 * side, h))
    }
}

// ---- The tabs --------------------------------------------------------------------------------------

private fun Modifier.tab(nav: Nav, tab: Tab, on: Boolean): Modifier = composed {
    semantics { selected = on; contentDescription = tab.label }.clickable(remember { MutableInteractionSource() }, indication = null) { nav.watchOpen = false; nav.goTab(tab.id) }
}

/** Pictures only, with a spot that slides to the one you're on; [name] writes that one's name beside it. */
@Composable
private fun DockTabs(nav: Nav, height: Dp, spot: Color, on: Color, name: Boolean = false, line: Brush? = null) {
    val here = MUSIC_TABS.indexOfFirst { it.id == nav.tab }.coerceAtLeast(0)
    val at = animateFloatAsState(here.toFloat(), spring(dampingRatio = 0.72f, stiffness = 420f), label = "spot")
    Row(
        Modifier.fillMaxWidth().height(height).padding(horizontal = 8.dp).drawBehind {
            if (name) return@drawBehind
            val w = size.width / MUSIC_TABS.size
            val mid = w * (at.value + 0.5f)
            if (line != null) { val l = 18.dp.toPx(); val h = 3.dp.toPx(); translate(mid - l / 2, size.height - 9.dp.toPx()) { drawRoundRect(line, size = Size(l, h), cornerRadius = CornerRadius(h)) } }
            else { val sw = 62.dp.toPx().coerceAtMost(w); val sh = size.height - 16.dp.toPx(); drawRoundRect(spot, Offset(mid - sw / 2, 8.dp.toPx()), Size(sw, sh), CornerRadius(sh / 2)) }
        },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        MUSIC_TABS.forEachIndexed { n, tab ->
            val me = n == here
            val c by animateColorAsState(if (me) on else V.ink2, tween(200), label = "tab")
            if (name) Row(
                Modifier.animateContentSize(spring(dampingRatio = 0.8f, stiffness = 500f)).height(44.dp).clip(CircleShape).background(if (me) spot else spot.copy(alpha = 0f)).tab(nav, tab, me).padding(horizontal = if (me) 17.dp else 20.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(if (me) tab.on else tab.icon, null, tint = c, modifier = Modifier.size(24.dp).hop(me))
                if (me) Text(tab.label, style = Type.button, color = c, maxLines = 1)
            } else Box(Modifier.weight(1f).fillMaxHeight().tab(nav, tab, me), contentAlignment = Alignment.Center) { Icon(if (me) tab.on else tab.icon, null, tint = c, modifier = Modifier.size(25.dp).hop(me)) }
        }
    }
}

// ---- The six ---------------------------------------------------------------------------------------

/** [docked]: a song is on and its player is closed. [wide]: the tabs lie along the left edge instead. */
@Composable
internal fun MusicDock(nav: Nav, look: DockLook, docked: Boolean, wide: Boolean, behind: Behind, modifier: Modifier, onOpen: () -> Unit, onClose: () -> Unit) {
    val now = rememberNow()
    val image = now?.v?.image
    val song = docked && !nav.watchOpen && now != null
    if (wide && !docked) return
    val low = Modifier.padding(start = if (wide) 100.dp else 12.dp, end = 12.dp).navigationBarsPadding().padding(bottom = 8.dp).then(modifier).widthIn(max = if (wide) 720.dp else 560.dp).fillMaxWidth()
    val comes: @Composable (@Composable (Now) -> Unit) -> Unit = { part ->
        // Its last song stays on the bar while that folds away.
        var last by remember { mutableStateOf(now) }
        if (now != null) last = now
        AnimatedVisibility(song, enter = expandVertically(tween(260, easing = Motion.IN), Alignment.Top) + fadeIn(tween(160)), exit = shrinkVertically(tween(200), Alignment.Top) + fadeOut(tween(120))) { last?.let { part(it) } }
    }
    val ink = V.ink
    when (look) {
        DockLook.GLASS -> Column(low.floating(32.dp).glassOver(behind.takeIf { Behind.can }, dockColor(image)).border(1.dp, V.rim, RoundedCornerShape(32.dp))) {
            comes { n ->
                Column {
                    Row(Modifier.fillMaxWidth().height(66.dp).slidesTo(n.pull).songGestures(onOpen, onClose).padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { Cover(n, look, 46.dp); Words(n, ink, V.ink2); PauseButton(n, ink); NextButton(n, ink, onClose) }
                    val line = V.line
                    val glow = light(n); val held = rememberPulled(n.pull)
                    // Held, the thin line swells into a glowing slider.
                    Box(Modifier.fillMaxWidth().height(2.dp).drawBehind {
                        val k = held(); val up = 7.dp.toPx() * k; val x = size.width * n.at()
                        drawRect(line, Offset(0f, -up), Size(size.width, size.height + up))
                        if (k > 0.01f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, glow.copy(alpha = 0.35f * k.coerceIn(0f, 1f))), -up - 16.dp.toPx(), -up), Offset(0f, -up - 16.dp.toPx()), Size(x, 16.dp.toPx()))
                        drawRect(lerp(ink, glow, k.coerceIn(0f, 1f)), Offset(0f, -up), Size(x, size.height + up))
                        if (k > 0.01f) drawCircle(Color.White, 8.dp.toPx() * k, Offset(x.coerceIn(10.dp.toPx(), size.width - 10.dp.toPx()), (size.height - up) / 2))
                    })
                }
            }
            if (!wide) DockTabs(nav, look.tabs, V.chip, ink, name = true)
        }

        DockLook.ISLANDS -> Column(low.calm(!wide)) {
            comes { n ->
                val deep = rememberSteadyTint(n.v.image)?.deep ?: Color(0xFF3A2F42)
                val a by animateColorAsState(lerp(deep, Color.White, 0.07f), tween(500), label = "island")
                val b by animateColorAsState(lerp(deep, Color.Black, 0.42f), tween(500), label = "island")
                val held = rememberPulled(n.pull); val liquid = lerp(deep, Color.White, 0.34f); val sway = rememberSway(n.pull)
                Row(
                    Modifier.padding(bottom = if (wide) 0.dp else 9.dp).fillMaxWidth().height(64.dp).slidesTo(n.pull).songGestures(onOpen, onClose).floating(32.dp).drawBehind { drawRect(Brush.linearGradient(listOf(a, b))); fill(n.at(), held().coerceIn(0f, 1f), sway(), liquid) }
                        .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(32.dp)).padding(start = 9.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(n, look, 46.dp); Words(n, Color.White, Color(0xC8FFFFFF)); NextButton(n, Color(0xE6FFFFFF), onClose)
                    Ring(48.dp, 3.dp, lerp(deep, Color.White, 0.78f), n.at) { PauseButton(n, Color.White, 24.dp) }
                }
            }
            if (!wide) Box(Modifier.solid(29.dp, dockColor(null))) { DockTabs(nav, look.tabs, V.on, V.onInk) }
        }

        DockLook.LINE -> Column(low.calm(!wide), horizontalAlignment = Alignment.Start) {
            val color = dockColor(image)
            // Without a song there's nothing to fold away for.
            val open = nav.folding.open || !song
            if (!wide) AnimatedVisibility(open, enter = expandVertically(tween(260, easing = Motion.IN), Alignment.Top) + fadeIn(tween(180)), exit = shrinkVertically(tween(220), Alignment.Top) + fadeOut(tween(120))) {
                Box(Modifier.padding(bottom = if (song) 9.dp else 0.dp).solid(31.dp, color)) { DockTabs(nav, look.song, V.chip, ink) }
            }
            comes { n ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (!wide) {
                        val tab = MUSIC_TABS.firstOrNull { it.id == nav.tab } ?: MUSIC_TABS[0]
                        Box(Modifier.size(look.song).solid(31.dp, color).semantics { contentDescription = if (open) "Hide tabs" else "Show tabs" }.clickable { nav.folding.open = !open }, contentAlignment = Alignment.Center) {
                            Icon(if (open) Icons.Rounded.KeyboardArrowDown else tab.on, null, tint = ink, modifier = Modifier.size(27.dp))
                        }
                    }
                    Row(Modifier.weight(1f).height(look.song).slidesTo(n.pull, but = 58.dp).songGestures(onOpen, onClose).solid(31.dp, color).padding(start = 7.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        // The cover hears the hold itself, so there it's a turn and on the name a slide.
                        Box(Modifier.turnsTo(n.pull, HIGH)) {
                            Ring(48.dp, 2.5.dp, light(n), n.at, Modifier.graphicsLayer { alpha = if (n.pull.dial) 0f else 1f }) { Cover(n, look, 39.dp, round = true) }
                            RingDial(n.v, n.pull, 48.dp, light(n), color, HIGH)
                        }
                        Words(n, ink, V.ink2); PauseButton(n, ink)
                    }
                    Box(Modifier.size(look.song).solid(31.dp, color), contentAlignment = Alignment.Center) { NextButton(n, ink, onClose) }
                }
            }
        }

        DockLook.MIDDLE -> {
            val color = dockColor(image)
            Column(low.calm(!wide), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.BottomCenter) {
                    androidx.compose.animation.AnimatedVisibility(song, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(200, 80)) + expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 380f), Alignment.CenterHorizontally), exit = fadeOut(tween(120)) + shrinkHorizontally(tween(160), Alignment.CenterHorizontally)) {
                        now?.let { n -> Wings(n, color, onOpen, onClose) }
                    }
                    // The cover stands out over the bar, so it isn't clipped by it.
                    Row(Modifier.padding(top = if (song) 32.dp else 0.dp).then(if (wide) Modifier.width(260.dp) else Modifier.fillMaxWidth()).height(look.tabs).solid(32.dp, color), verticalAlignment = Alignment.CenterVertically) {
                        if (wide) {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { IconButton(onClick = { VidsApp.app.player.previous() }) { Icon(Icons.Rounded.SkipNext, "Previous", tint = ink, modifier = Modifier.size(28.dp).graphicsLayer { scaleX = -1f }) } }
                            Spacer(Modifier.width(92.dp))
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { now?.let { NextButton(it, ink, onClose) } }
                        } else MUSIC_TABS.forEachIndexed { i, tab ->
                            val me = nav.tab == tab.id
                            Box(Modifier.weight(1f).fillMaxHeight().tab(nav, tab, me), contentAlignment = Alignment.Center) { Icon(if (me) tab.on else tab.icon, null, tint = animateColorAsState(if (me) ink else V.ink2, tween(200), label = "tab").value, modifier = Modifier.size(26.dp).hop(me)) }
                            if (i == 1) AnimatedVisibility(song, enter = expandHorizontally(), exit = shrinkHorizontally()) { Spacer(Modifier.width(92.dp)) }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(song, enter = fadeIn(tween(160)) + androidx.compose.animation.scaleIn(spring(dampingRatio = 0.65f, stiffness = 420f), 0.6f), exit = fadeOut(tween(120)) + androidx.compose.animation.scaleOut(tween(160), 0.6f)) {
                        now?.let { n -> CoverKnob(n, look, color) }
                    }
                }
            }
        }

        DockLook.WAVE -> Column(low.solid(32.dp, dockColor(image)).padding(bottom = if (wide) 6.dp else 0.dp)) {
            comes { n ->
                Column {
                    Row(Modifier.fillMaxWidth().height(68.dp).slidesTo(n.pull).songGestures(onOpen, onClose).padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(n, look, 48.dp); Words(n, ink, V.ink2)
                        Box(Modifier.size(44.dp).clip(CircleShape).background(V.on), contentAlignment = Alignment.Center) { PauseButton(n, V.onInk, 25.dp) }
                        NextButton(n, ink, onClose)
                    }
                    MovingWave(n, Modifier.padding(horizontal = 16.dp).height(40.dp))
                }
            }
            if (!wide) DockTabs(nav, look.tabs, V.chip, ink, line = Brush.horizontalGradient(WAVE_COLORS))
        }

        DockLook.EDGE -> {
            val c = dockColor(image, 0.22f)
            Column(
                Modifier.padding(start = if (wide) 88.dp else 0.dp).then(modifier).fillMaxWidth()
                    // It fades in over the page above the words, never under them.
                    .drawBehind { val up = 34.dp.toPx(); drawRect(Brush.verticalGradient(listOf(c.copy(alpha = 0f), c), startY = -up, endY = 0f), Offset(0f, -up), Size(size.width, up)); drawRect(c) }
                    .navigationBarsPadding(),
            ) {
                comes { n ->
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Row(Modifier.fillMaxWidth().height(66.dp).slidesTo(n.pull).songGestures(onOpen, onClose), verticalAlignment = Alignment.CenterVertically) { Cover(n, look, 50.dp); Words(n, ink, V.ink2); PauseButton(n, ink, 31.dp); NextButton(n, ink, onClose) }
                        val line = V.line; val at = light(n)
                        val held = rememberPulled(n.pull)
                        Box(Modifier.fillMaxWidth().height(3.dp).drawBehind { thread(n.at(), held(), line, at) })
                        Spacer(Modifier.height(if (wide) 12.dp else 4.dp))
                    }
                }
                if (!wide) Row(Modifier.fillMaxWidth().height(look.tabs)) {
                    MUSIC_TABS.forEach { tab ->
                        val me = nav.tab == tab.id
                        val t = if (me) ink else V.ink2
                        Column(Modifier.weight(1f).fillMaxHeight().tab(nav, tab, me), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(if (me) tab.on else tab.icon, null, tint = t, modifier = Modifier.size(24.dp).hop(me))
                            Text(tab.label, style = Type.tab, color = t, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** Moves while the song is held, and rests otherwise. */
@Composable
private fun rememberSway(pull: DockPull): () -> Float {
    val t = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(pull, pull.to != null) { if (pull.to != null) while (true) { delay(16); t.floatValue += 0.016f } }
    return { t.floatValue }
}

/** The island fills up to where you'd go, with a moving edge like a liquid's. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.fill(to: Float, much: Float, t: Float, color: Color) {
    if (much <= 0.01f) return
    val x = size.width * to; val wide = 5.dp.toPx() * much
    val p = Path().apply {
        moveTo(0f, 0f); val steps = 16
        for (i in 0..steps) { val y = size.height * i / steps; lineTo((x + wide * sin(t * 7f + i * 0.55f)).coerceAtLeast(0f), y) }
        lineTo(0f, size.height); close()
    }
    drawPath(p, Brush.horizontalGradient(listOf(color.copy(alpha = 0.35f), color), 0f, x.coerceAtLeast(1f)), alpha = much * 0.85f)
}

/** The quiet edge's line; held, it lifts at your place like a pulled thread. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.thread(to: Float, much: Float, rest: Color, played: Color) {
    val y = size.height / 2; val x = size.width * to; val up = 12.dp.toPx() * much; val wide = 26.dp.toPx()
    fun line(a: Float, b: Float) = Path().apply {
        moveTo(a, y - up * exp(a, x, wide)); val step = 4.dp.toPx(); var q = a + step
        while (q < b) { lineTo(q, y - up * exp(q, x, wide)); q += step }
        lineTo(b, y - up * exp(b, x, wide))
    }
    val s = Stroke(size.height * (1f + 0.35f * much.coerceIn(0f, 1f)), cap = StrokeCap.Round)
    drawPath(line(0f, size.width), rest, style = s)
    if (x > 1f) drawPath(line(0f, x), played, style = s)
    if (much > 0.01f) drawCircle(Color.White, 7.dp.toPx() * much, Offset(x.coerceIn(0f, size.width), y - up))
}
private fun exp(at: Float, x: Float, wide: Float): Float { val d = (at - x) / wide; return kotlin.math.exp(-d * d) }

/** What's cut off at the sides fades instead. */
private fun Modifier.softEnds(): Modifier = graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val f = (12.dp.toPx() / size.width.coerceAtLeast(1f)).coerceAtMost(0.4f)
    drawRect(Brush.horizontalGradient(0f to Color.Transparent, f to Color.Black, 1f - f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
}

/** The song's name on one side of the cover and the singer on the other, on two thin strips that grow out of it. Long names slide by. */
@Composable
private fun Wings(n: Now, color: Color, onOpen: () -> Unit, onClose: () -> Unit) {
    val strip = lerp(color, V.ink, 0.07f)
    Row(
        Modifier.padding(horizontal = 10.dp).widthIn(max = 420.dp).fillMaxWidth().height(29.dp).songGestures(onOpen, onClose)
            .drawBehind { drawRoundRect(Brush.horizontalGradient(0f to strip.copy(alpha = 0f), 0.16f to strip, 0.84f to strip, 1f to strip.copy(alpha = 0f)), cornerRadius = CornerRadius(size.height / 2)) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val slides = Modifier.basicMarquee(iterations = 3, initialDelayMillis = 1_600, repeatDelayMillis = 1_600, velocity = 28.dp).padding(horizontal = 8.dp)
        Box(Modifier.weight(1f).softEnds(), contentAlignment = Alignment.CenterEnd) { Text(n.v.title.ifBlank { "Loading" }, style = Type.meta.copy(fontWeight = Type.button.fontWeight, fontSize = Type.button.fontSize), color = V.ink, maxLines = 1, softWrap = false, modifier = slides) }
        Spacer(Modifier.width(76.dp))
        Box(Modifier.weight(1f).softEnds(), contentAlignment = Alignment.CenterStart) { Text(n.v.channel, style = Type.meta, color = V.ink2, maxLines = 1, softWrap = false, modifier = slides) }
    }
}

/** A light colour of the cover on a dark bar, a deep one on a white bar. */
@Composable
private fun light(n: Now): Color { val d = rememberSteadyTint(n.v.image)?.deep ?: return V.red; return if (V.dark) lerp(d, Color.White, 0.6f) else d }

/** The round cover in the middle: tap for pause, a swipe for the next or the last song, hold and turn for another place in it. */
@Composable
private fun CoverKnob(n: Now, look: DockLook, color: Color) {
    val player = VidsApp.app.player
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    Ring(
        86.dp, 4.dp, light(n), n.at,
        Modifier.offset(y = (-5).dp).graphicsLayer { alpha = if (n.pull.dial) 0f else 1f; translationX = x.value * 0.6f; rotationZ = x.value * 0.05f }.shadow(12.dp, CircleShape).background(color, CircleShape)
            .pointerInput(Unit) {
                val far = 44.dp.toPx()
                detectHorizontalDragGestures(
                    onDragEnd = { val d = x.value; if (d > far) player.next() else if (d < -far) player.back(); scope.launch { x.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 420f)) } },
                    onDragCancel = { scope.launch { x.animateTo(0f) } },
                ) { c, dx -> c.consume(); scope.launch { x.snapTo((x.value + dx).coerceIn(-far * 1.8f, far * 1.8f)) } }
            }.turnsTo(n.pull),
    ) {
        RingDial(n.v, n.pull, 86.dp, light(n), color)
        Cover(n, look, 72.dp, round = true)
        Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0x52000000)).clickable { player.toggle() }, contentAlignment = Alignment.Center) { PlayPauseIcon(n.playing, Color.White, Modifier.size(34.dp)) }
    }
}

private val WAVE_COLORS = listOf(Color(0xFF9A45F5), Color(0xFFEE4590), Color(0xFFFF8A5C))

/** The song's place as a wave that moves while it plays. Its shape is drawn from the song's id, not measured. */
@Composable
private fun MovingWave(n: Now, modifier: Modifier) {
    val exo = VidsApp.app.player.exo
    val shape = remember(n.v.id) { waveOf(n.v.id) }
    val rest = V.ink
    val held = rememberPulled(n.pull)
    val time = remember { mutableFloatStateOf(0f) }
    // Thirty steps a second are plenty here, and spare the battery.
    LaunchedEffect(n.playing) { while (n.playing) { delay(33); time.floatValue += 0.033f } }
    fun go(f: Float) { if (exo.duration > 0) exo.seekTo((f * exo.duration).toLong()) }
    Box(
        modifier.fillMaxWidth().semantics { contentDescription = "Seek" }
            .pointerInput(n.v.id) { detectTapGestures { go((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(n.v.id) {
                detectHorizontalDragGestures(onDragStart = { if (n.pull.begin(false)) n.pull.move(it.x / size.width) }, onDragEnd = { n.pull.end() }, onDragCancel = { n.pull.drop() }) { c, _ -> c.consume(); n.pull.move(c.position.x / size.width) }
            }.drawBehind {
                val w = 3.dp.toPx(); val count = (size.width / 6.5.dp.toPx()).toInt().coerceAtLeast(2)
                val step = (size.width - w) / (count - 1)
                val here = n.at() * count; val k = held()
                val paint = Brush.horizontalGradient(WAVE_COLORS, 0f, size.width)
                val t = time.floatValue
                for (i in 0 until count) {
                    val sway = 0.78f + 0.22f * sin(t * 2f * PI.toFloat() * 0.9f + i * 0.55f)
                    // Held, it rises under the finger.
                    val near = (i - here) / 4.5f; val rise = 1f + 0.9f * k * kotlin.math.exp(-near * near)
                    val h = (size.height * 0.72f * shape[i % shape.size] * sway * rise).coerceIn(w, size.height * 1.15f)
                    val o = Offset(i * step, (size.height - h) / 2); val s = Size(w, h); val r = CornerRadius(w / 2)
                    val full = (here - i).coerceIn(0f, 1f)
                    if (full < 1f) drawRoundRect(rest, o, s, r, alpha = 0.24f)
                    if (full > 0f) drawRoundRect(paint, o, s, r, alpha = full)
                }
            },
    )
}

// ---- The choice in Music settings ------------------------------------------------------------------

/** Small drawings of the six bars; a tap changes the real one at once. */
@Composable
internal fun DockChoice(now: Int, onPick: (Int) -> Unit) {
    val ink = V.ink; val dim = V.ink2; val quiet = V.chip; val dark = V.dark
    val chosen = DockLook.of(now)
    val two = !wideScreen
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DockLook.entries.chunked(if (two) 2 else 3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { look ->
                    val on = look == chosen
                    val edge by animateColorAsState(if (on) ink else V.line, tween(200), label = "edge")
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { selected = on }.press { onPick(look.ordinal) }) {
                        Box(Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(20.dp)).background(if (dark) Color(0xFF141117) else Color(0xFFEFEAEC)).border(if (on) 2.dp else 1.dp, edge, RoundedCornerShape(20.dp)).drawBehind { sketch(look, ink, quiet, dark) })
                        Text(look.title, style = Type.rowTitle, color = ink, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
                        Text(look.line, style = Type.meta, color = dim, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 6.dp))
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.sketch(look: DockLook, ink: Color, quiet: Color, dark: Boolean) {
    val u = 1.dp.toPx(); val w = size.width; val h = size.height
    val bar = if (dark) Color(0xFF2E2833) else Color.White
    val warm = Color(0xFFE8804A); val deep = Color(0xFF7A3440)
    fun box(x: Float, y: Float, bw: Float, bh: Float, c: Color, r: Float = bh / 2) = drawRoundRect(c, Offset(x, y), Size(bw, bh), CornerRadius(r))
    fun dots(y: Float, x0: Float, x1: Float, on: Int = 0, c: Color = ink) = repeat(4) { i -> drawCircle(c, 3.2f * u, Offset(x0 + (x1 - x0) * (i + 0.5f) / 4, y), alpha = if (i == on) 1f else 0.45f) }
    fun words(x: Float, y: Float, c: Color, l: Float = 40 * u) { box(x, y - 5 * u, l, 4 * u, c); drawRoundRect(c, Offset(x, y + 2 * u), Size(l * 0.65f, 3 * u), CornerRadius(2 * u), alpha = 0.5f) }
    // A bit of the page above it.
    repeat(3) { box(12 * u + it * (w - 24 * u) / 3, 10 * u, (w - 24 * u) / 3 - 6 * u, 26 * u, quiet, 6 * u) }
    val l = 10 * u; val r = w - 10 * u; val full = r - l
    when (look) {
        DockLook.GLASS -> { box(l, h - 58 * u, full, 48 * u, bar, 14 * u); box(l + 6 * u, h - 53 * u, 17 * u, 17 * u, warm, 5 * u); words(l + 29 * u, h - 44 * u, ink); box(l, h - 33 * u, full, 1.5f * u, quiet, 0f); box(l, h - 33 * u, full * 0.4f, 1.5f * u, ink, 0f); box(l + 6 * u, h - 28 * u, 36 * u, 14 * u, quiet); dots(h - 21 * u, l + 4 * u, r) }
        DockLook.ISLANDS -> { drawRoundRect(Brush.horizontalGradient(listOf(warm, deep)), Offset(l, h - 60 * u), Size(full, 26 * u), CornerRadius(13 * u)); drawCircle(Color(0xFFFFD9A8), 9 * u, Offset(l + 13 * u, h - 47 * u)); words(l + 28 * u, h - 47 * u, Color.White); drawCircle(Color.White, 7 * u, Offset(r - 13 * u, h - 47 * u), style = Stroke(2 * u)); box(l, h - 31 * u, full, 21 * u, bar); box(l + full / 8 - 10 * u, h - 28 * u, 20 * u, 15 * u, ink); dots(h - 20.5f * u, l, r, c = if (dark) Color.White else Color.Black); drawCircle(bar, 3.2f * u, Offset(l + full / 8, h - 20.5f * u)) }
        DockLook.LINE -> { val s = 26 * u; val y = h - 38 * u; box(l, y, s, s, bar); drawCircle(ink, 4 * u, Offset(l + s / 2, y + s / 2)); box(l + s + 5 * u, y, full - 2 * s - 10 * u, s, bar); drawCircle(warm, 9 * u, Offset(l + s + 18 * u, y + s / 2)); words(l + s + 32 * u, y + s / 2, ink, 30 * u); box(r - s, y, s, s, bar); drawCircle(ink, 4 * u, Offset(r - s / 2, y + s / 2)) }
        DockLook.MIDDLE -> { box(l, h - 36 * u, full, 26 * u, bar); listOf(0.12f, 0.29f, 0.71f, 0.88f).forEachIndexed { i, f -> drawCircle(ink, 3.2f * u, Offset(l + full * f, h - 23 * u), alpha = if (i == 0) 1f else 0.45f) }; val c = Offset(w / 2, h - 29 * u); drawCircle(bar, 19 * u, c); drawCircle(warm, 15 * u, c); drawArc(warm, -90f, 140f, false, c - Offset(18 * u, 18 * u), Size(36 * u, 36 * u), style = Stroke(2 * u, cap = StrokeCap.Round)) }
        DockLook.WAVE -> { box(l, h - 62 * u, full, 52 * u, bar, 14 * u); box(l + 6 * u, h - 57 * u, 15 * u, 15 * u, warm, 4 * u); words(l + 27 * u, h - 49 * u, ink); drawCircle(ink, 7 * u, Offset(r - 14 * u, h - 49 * u)); val n = (full / (5 * u)).toInt() - 2; val s = waveOf("sketch"); repeat(n) { i -> val bh = 12 * u * s[i % s.size].coerceAtLeast(0.2f); val o = Offset(l + 6 * u + i * 5 * u, h - 32 * u - bh / 2); if (i < n * 0.4f) drawRoundRect(Brush.horizontalGradient(WAVE_COLORS), o, Size(2.4f * u, bh), CornerRadius(2 * u)) else drawRoundRect(ink, o, Size(2.4f * u, bh), CornerRadius(2 * u), alpha = 0.28f) }; dots(h - 18 * u, l, r) }
        DockLook.EDGE -> { drawRect(Brush.verticalGradient(listOf(bar.copy(alpha = 0f), bar), startY = h - 74 * u, endY = h - 56 * u), Offset(0f, h - 74 * u), Size(w, 74 * u)); box(l, h - 54 * u, 19 * u, 19 * u, warm, 4 * u); words(l + 26 * u, h - 44 * u, ink); box(l, h - 30 * u, full, 2 * u, quiet); box(l, h - 30 * u, full * 0.4f, 2 * u, warm); dots(h - 16 * u, l, r) }
    }
}
