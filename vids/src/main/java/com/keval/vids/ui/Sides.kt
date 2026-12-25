package com.keval.vids.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/*
 * The app is two apps in one: Video and Music, each with its own look, tabs, search, You page and
 * settings. Changing sides, the new one opens in a drop of light out of its half of the switch.
 */

/** How long the change of sides takes. */
const val SIDE_MS = 820

/** Both sides' versions of something while the change is on its way, and one of them the rest of the time. */
@Composable
fun BothSides(nav: Nav, content: @Composable (music: Boolean) -> Unit) {
    val going by remember(nav) { derivedStateOf { nav.side.value != (if (nav.music) 1f else 0f) } }
    for (music in listOf(false, true)) if (going || nav.music == music) key(music) { SideTheme(music) { content(music) } }
}

/** The drop the new side opens in: a circle whose edge still swings a little on the way out. */
private class Drop {
    val path = Path()
    private val x = FloatArray(N); private val y = FloatArray(N)
    fun set(c: Offset, r: Float, p: Float) {
        val swing = 0.05f * sin(PI.toFloat() * p)
        for (i in 0 until N) {
            val a = 2 * PI.toFloat() * i / N
            val q = r * (1f + swing * (0.6f * sin(3 * a + 5 * p) + 0.4f * sin(5 * a - 7 * p)))
            x[i] = c.x + q * cos(a); y[i] = c.y + q * sin(a)
        }
        path.reset()
        path.moveTo((x[N - 1] + x[0]) / 2, (y[N - 1] + y[0]) / 2)
        for (i in 0 until N) { val n = (i + 1) % N; path.quadraticTo(x[i], y[i], (x[i] + x[n]) / 2, (y[i] + y[n]) / 2) }
        path.close()
    }
    private companion object { const val N = 40 }
}

/** From [c] to the farthest corner, and a little more. */
private fun reach(c: Offset, w: Float, h: Float) = 1.03f * maxOf(hypot(c.x, c.y), hypot(w - c.x, c.y), hypot(c.x, h - c.y), hypot(w - c.x, h - c.y))

/**
 * Draws only the part of this that belongs to its side: the new one's inside the drop, where it
 * comes forward, the old one's outside it, where it steps back. [still] is for what fills the screen.
 */
fun Modifier.ofSide(nav: Nav, music: Boolean, still: Boolean = false): Modifier = composed {
    val me = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val drop = remember { Drop() }
    onPlaced { me[0] = it }.drawWithContent {
        val f = nav.side.value
        val at = me[0]?.takeIf { it.isAttached }
        when {
            f <= 0f || f >= 1f || at == null -> if ((f >= 1f) == music || at == null && nav.music == music) drawContent()
            else -> {
                val p = if (nav.opens) f else 1f - f
                val root = at.findRootCoordinates().size
                val c = nav.sideAt(nav.opens, root.width.toFloat())
                val from = at.positionInWindow()
                drop.set(c - from, reach(c, root.width.toFloat(), root.height.toFloat()) * p, p)
                val new = music == nav.opens
                val s = if (still) 1f else if (new) 1.08f - 0.08f * p else 1f - 0.07f * p
                // Around the switch, so that itself stays where it is under your finger.
                clipPath(drop.path, if (new) ClipOp.Intersect else ClipOp.Difference) {
                    scale(s, c - from) { this@drawWithContent.drawContent() }
                }
            }
        }
    }
}

/**
 * The light of the change: the new side comes out of the switch as a drop of its own colour that
 * clears as it grows, with a bright edge, a fainter wave ahead of it and sparks along it.
 * [p] is how far it is, 0 to 1. [thick] keeps the colour longer, over something that changes underneath.
 */
@Composable
private fun DropLight(half: Half, c: (Float) -> Offset, thick: Boolean, p: () -> Float) {
    val drop = remember { Drop() }
    val wave = remember { Drop() }
    Canvas(Modifier.fillMaxSize()) {
        val t = p()
        if (t <= 0f || t >= 1f) return@Canvas
        val at = c(size.width)
        val r = reach(at, size.width, size.height) * t
        drop.set(at, r, t)
        val glow = sin(PI.toFloat() * t).pow(0.6f)
        // What's left behind gets darker.
        clipPath(drop.path, ClipOp.Difference) { drawRect(Color.Black, alpha = 0.5f * t) }
        clipPath(drop.path) {
            val a = if (thick) (1f - ((t - 0.35f) / 0.6f).coerceIn(0f, 1f)) else (1f - t / 0.8f).coerceIn(0f, 1f).pow(1.3f)
            drawRect(Brush.radialGradient(0f to half.to.copy(alpha = a), 0.6f to half.from.copy(alpha = a), 1f to half.from.copy(alpha = a * 0.75f), center = at, radius = r.coerceAtLeast(1f)))
        }
        val run = Brush.linearGradient(listOf(half.from, half.to, half.from), at - Offset(r, r), at + Offset(r, r))
        listOf(60f to 0.10f, 30f to 0.18f, 12f to 0.45f).forEach { (w, a) -> drawPath(drop.path, run, alpha = a * glow, style = Stroke(w.dp.toPx())) }
        drawPath(drop.path, Color.White, alpha = 0.85f * glow, style = Stroke(2.dp.toPx()))
        wave.set(at, r * 1.1f + 34.dp.toPx() * t, 1f - t)
        drawPath(wave.path, half.to, alpha = 0.35f * glow * (1f - t), style = Stroke(1.5.dp.toPx()))
        for (i in 0 until 22) {
            // The same sparks every time, spread by the golden angle.
            val turn = i * 2.39996f + t * (if (i % 2 == 0) 0.5f else -0.4f)
            val out = r * (1f + 0.02f * (i % 5)) + (6f + 9f * (i % 7)).dp.toPx() * t
            drawCircle(if (i % 3 == 0) Color.White else half.to, (1.2f + 0.7f * (i % 4)).dp.toPx(), at + Offset(cos(turn), sin(turn)) * out, alpha = 0.8f * glow)
        }
    }
}

/** Over both sides while they change places. */
@Composable
fun SideLight(nav: Nav) {
    val going by remember(nav) { derivedStateOf { nav.side.value.let { it > 0f && it < 1f } } }
    if (going) DropLight(if (nav.opens) MUSIC_HALF else VIDEO_HALF, { nav.sideAt(nav.opens, it) }, thick = false) { if (nav.opens) nav.side.value else 1f - nav.side.value }
}

/** In the player: the song turning into its video, or back. */
class Swap(val video: Boolean, val at: Offset)

@Composable
fun SwapLight(nav: Nav) {
    val s = nav.swap ?: return
    val p = remember(s) { Animatable(0.001f) }
    LaunchedEffect(s) { p.animateTo(1f, tween(760, easing = SIDE_EASE)); if (nav.swap === s) nav.swap = null }
    key(s) { DropLight(if (s.video) VIDEO_HALF else SONG_HALF, { _ -> s.at }, thick = true) { p.value } }
}

/** Leaves the switch slowly, crosses the screen fast and lands softly. */
val SIDE_EASE = CubicBezierEasing(0.42f, 0f, 0.16f, 1f)

/** One half of a [GlassSwitch]: its name, picture and the two colours of the light behind it. */
class Half(val label: String, val icon: ImageVector, val from: Color, val to: Color)

val VIDEO_HALF = Half("Video", Icons.Rounded.PlayArrow, Color(0xFFFF2E47), Color(0xFFF4622A))
val MUSIC_HALF = Half("Music", Icons.Outlined.MusicNote, Color(0xFF9A45F5), Color(0xFFEE4590))
val SONG_HALF = Half("Song", Icons.Outlined.MusicNote, MUSIC_HALF.from, MUSIC_HALF.to)

/** Where the light part's two edges are when it's [f] of the way: the front one runs ahead, so it stretches like a drop. */
internal fun ahead(f: Float) = smooth((f * 1.55f).coerceIn(0f, 1f))
internal fun behind(f: Float) = 1f - ahead(1f - f)
private fun smooth(x: Float) = x * x * (3 - 2 * x)

/**
 * Two choices on glass. A lit drop flows from one to the other and changes colour on the way.
 * [at] is where it is, from 0 to 1; [able] is false when there's nothing behind the second one.
 */
@Composable
fun GlassSwitch(first: Half, second: Half, at: () -> Float, able: Boolean = true, onPlaced: ((Int, Offset) -> Unit)? = null, onPick: (Boolean) -> Unit) {
    val spots = remember { arrayOf(mutableStateOf(0f to 0f), mutableStateOf(0f to 0f)) }
    val dark = V.dark
    val shape = RoundedCornerShape(50)
    val feel = LocalHapticFeedback.current
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val give = animateFloatAsState(if (down) 0.955f else 1f, spring(dampingRatio = 0.55f, stiffness = 900f), label = "give")
    val glass = if (dark) listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)) else listOf(Color(0x14000000), Color(0x0A000000))
    val rim = if (dark) listOf(Color(0x66FFFFFF), Color(0x14FFFFFF)) else listOf(Color(0x1F000000), Color(0x0F000000))
    Row(
        Modifier.graphicsLayer { scaleX = give.value; scaleY = give.value }.height(42.dp).clip(shape).background(Brush.verticalGradient(glass)).border(1.dp, Brush.verticalGradient(rim), shape).padding(4.dp).drawBehind {
            val (x0, w0) = spots[0].value; val (x1, w1) = spots[1].value
            if (w0 <= 0f || w1 <= 0f) return@drawBehind
            val f = at().coerceIn(0f, 1f)
            val left = x0 + (x1 - x0) * behind(f)
            val right = x0 + w0 + (x1 + w1 - x0 - w0) * ahead(f)
            // Stretched it gets a little thinner, as a drop does.
            val thin = size.height * 0.1f * (4 * f * (1 - f))
            val round = CornerRadius((size.height - thin) / 2)
            val spot = Size(right - left, size.height - thin)
            val o = Offset(left, thin / 2)
            drawRoundRect(Brush.linearGradient(listOf(lerp(first.from, second.from, f), lerp(first.to, second.to, f)), o, o + Offset(spot.width, spot.height)), o, spot, round)
            drawRoundRect(Brush.verticalGradient(0f to Color(0x59FFFFFF), 0.5f to Color(0x0DFFFFFF), 1f to Color(0x00FFFFFF), startY = o.y, endY = o.y + spot.height), o, spot, round)
        },
    ) {
        listOf(first, second).forEachIndexed { i, half ->
            val mine = (if (i == 0) 1f - at() else at()).coerceIn(0f, 1f)
            val ink = lerp(V.ink2, Color.White, mine)
            Row(
                Modifier.onPlaced { c ->
                    spots[i].value = c.positionInParent().x to c.size.width.toFloat()
                    onPlaced?.invoke(i, c.boundsInWindow().center)
                }
                    .fillMaxHeight().clip(shape).semantics { selected = mine > 0.5f }.graphicsLayer { alpha = if (i == 1 && !able) 0.42f else 1f }
                    .clickable(touch, indication = null) { feel.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPick(i == 1) }
                    .padding(start = 11.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(half.icon, null, tint = ink, modifier = Modifier.padding(end = 5.dp).size(18.dp).graphicsLayer { val s = 0.88f + 0.16f * mine; scaleX = s; scaleY = s })
                Text(half.label, style = Type.chip, color = ink, maxLines = 1)
            }
        }
    }
}

/** Video or Music: the whole app changes sides. */
@Composable
fun SideSwitch(nav: Nav) = GlassSwitch(VIDEO_HALF, MUSIC_HALF, { nav.side.value }, onPlaced = { i, o -> nav.halves[i] = o }) { nav.goSide(it) }
