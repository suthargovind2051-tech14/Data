package com.keval.vids.ui

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.keval.music.core.vids.Video
import com.keval.music.core.vids.VidsText
import com.keval.vids.VidsApp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Press and hold the song on the bar, then move, to go to another place in it (the owner, 29
 * December 2026). The song plays on until you let go. [to] is where that would be, from 0 to 1.
 */
class DockPull(private val length: () -> Long, private val here: () -> Float, private val go: (Float) -> Unit) {
    var to by mutableStateOf<Float?>(null)
        internal set
    /** By turning the cover rather than sliding. */
    var turning by mutableStateOf(false)
        internal set
    /** The dial is on the screen, also while it folds back into the bar. */
    var dial by mutableStateOf(false)
        internal set
    var from = 0f
        private set

    /** False when there's nowhere to go: a live stream, or a song that isn't there yet. */
    fun begin(turn: Boolean): Boolean {
        if (length() <= 0) return false
        from = here(); turning = turn; to = from
        return true
    }
    fun move(f: Float) { if (to != null) to = f.coerceIn(0f, 1f) }
    fun end() { to?.let(go); to = null }
    fun drop() { to = null }

    /** "2:04" and "+1:17". */
    fun words(): Pair<String, String> {
        val l = length(); fun s(f: Float) = Math.round(f * l / 1000.0)
        val at = s(to ?: from); val by = at - s(from)
        return clock(at) to (if (by < 0) "-" else "+") + clock(abs(by))
    }
    fun whole() = clock(length() / 1000)
    private fun clock(s: Long) = VidsText.duration(s).ifBlank { "0:00" }

    companion object {
        /** Sliding from [x0], where you pressed, to either end of the bar reaches that end of the song, and nothing jumps at first. */
        fun slid(from: Float, x0: Float, x: Float, width: Float, margin: Float): Float =
            if (x >= x0) from + (1f - from) * ((x - x0) / (width - margin - x0).coerceAtLeast(margin)).coerceIn(0f, 1f)
            else from - from * ((x0 - x) / (x0 - margin).coerceAtLeast(margin)).coerceIn(0f, 1f)

        /** How much of a turn it is from [a] to [b] round [c]; clockwise is ahead. Nothing counts close to the middle, where a hair is half a turn. */
        fun turned(a: Offset, b: Offset, c: Offset, near: Float): Float {
            if ((a - c).getDistance() < near || (b - c).getDistance() < near) return 0f
            var d = atan2(b.y - c.y, b.x - c.x) - atan2(a.y - c.y, a.x - c.x)
            val whole = 2 * PI.toFloat()
            if (d > PI) d -= whole else if (d < -PI) d += whole
            return d / whole
        }
    }
}

/**
 * A press that stays where it is, and then everything the finger does, before anything else on the
 * bar hears of it: a tap, a swipe and its buttons stay as they were.
 */
private suspend fun PointerInputScope.held(pull: DockPull, turn: Boolean, view: View, but: Float = 0f, move: (from: Offset, before: Offset, now: Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    if (down.position.x < but) return@awaitEachGesture
    val moved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
            if (c == null || !c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
        }
        true
    }
    if (moved == true || !pull.begin(turn)) return@awaitEachGesture
    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    var before = down.position; var notch = (pull.from * NOTCHES).toInt()
    try {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val c = e.changes.firstOrNull { it.id == down.id }
            e.changes.forEach { it.consume() }
            if (c == null) break
            if (!c.pressed) { pull.end(); view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); break }
            move(down.position, before, c.position); before = c.position
            val k = ((pull.to ?: 0f) * NOTCHES).toInt()
            if (k != notch) { notch = k; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        }
    } finally { pull.drop() }
}
private const val NOTCHES = 50

/** Hold, then slide to either side. Not where [but] is: that's the cover's, which is turned instead. */
internal fun Modifier.slidesTo(pull: DockPull, but: Dp = 0.dp): Modifier = composed {
    val view = LocalView.current
    pointerInput(pull) { held(pull, false, view, but.toPx()) { from, _, now -> pull.move(DockPull.slid(pull.from, from.x, now.x, size.width.toFloat(), 20.dp.toPx())) } }
}

/** Hold, then turn round the cover: one whole turn is the whole song. */
internal fun Modifier.turnsTo(pull: DockPull, lift: Dp = LIFT): Modifier = composed {
    val view = LocalView.current
    pointerInput(pull) {
        // The thumb begins on the cover: its way out to the ring isn't a turn yet, however it goes there.
        var on = false; var way = 0f
        held(pull, true, view) { from, before, now ->
            if (before == from) { on = false; way = 0f }
            val c = Offset(size.width / 2f, size.height / 2f - lift.toPx())
            if (on) pull.move((pull.to ?: 0f) + DockPull.turned(before, now, c, 16.dp.toPx()))
            else { way += (now - before).getDistance(); on = (now - c).getDistance() > 46.dp.toPx() || way > 80.dp.toPx() }
        }
    }
}

/**
 * The ring round the pause button of the song page: pull it round right away, or hold the button and
 * then turn. One whole turn is the whole song. A tap on the button stays a tap.
 */
internal fun Modifier.ringTo(pull: DockPull): Modifier = composed {
    val view = LocalView.current
    pointerInput(pull) {
        awaitEachGesture {
            val c = Offset(size.width / 2f, size.height / 2f)
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val far = (down.position - c).getDistance()
            if (far > 76.dp.toPx()) return@awaitEachGesture
            val onRing = far >= 37.dp.toPx()
            val moved = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val p = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    if (p == null || !p.pressed) return@withTimeoutOrNull false
                    if ((p.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull onRing
                }
                @Suppress("UNREACHABLE_CODE") false
            }
            if (moved == false || !pull.begin(true)) return@awaitEachGesture
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            var before = down.position; var notch = (pull.from * NOTCHES).toInt()
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val p = e.changes.firstOrNull { it.id == down.id }
                    e.changes.forEach { it.consume() }
                    if (p == null) break
                    if (!p.pressed) { pull.end(); view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); break }
                    pull.move((pull.to ?: 0f) + DockPull.turned(before, p.position, c, 16.dp.toPx())); before = p.position
                    val k = ((pull.to ?: 0f) * NOTCHES).toInt()
                    if (k != notch) { notch = k; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                }
            } finally { pull.drop() }
        }
    }
}

/** The song's place as a ring with notches, drawn in the middle of whatever it's put on; [at] from 0 to 1, [held] how far it's taken hold of. */
internal fun Modifier.songRing(light: Color, ink: Color, at: () -> Float, held: () -> Float): Modifier = drawBehind {
    val h = held().coerceIn(0f, 1.15f); val part = at(); val c = center
    val w = (7.dp + 2.dp * h).toPx(); val r = (49.dp + 4.dp * h).toPx(); val out = r + w / 2 + (4.dp + 1.5.dp * h).toPx(); val turn = part * 360f - 90f
    for (i in 0 until 48) {
        val a = i * 7.5f - 90f; val far = abs((a - turn + 540f) % 360f - 180f) / 57.3f; val near = exp(-far * far * 16f) * h.coerceAtMost(1f)
        val rad = a / 180f * PI.toFloat(); val d = Offset(cos(rad), sin(rad)); val on = i / 48f <= part && part > 0f
        drawLine(if (on) light else ink, c + d * out, c + d * (out + (5.dp + 7.dp * near).toPx()), (1.5.dp + 0.8.dp * near).toPx(), StrokeCap.Round, alpha = if (on) 1f else 0.34f)
    }
    val o = Offset(c.x - r, c.y - r); val s = Size(2 * r, 2 * r)
    drawArc(ink, 0f, 360f, false, o, s, alpha = 0.2f, style = Stroke(w))
    if (part > 0f) {
        drawArc(light, -90f, 360f * part, false, o, s, alpha = 0.16f + 0.14f * h, style = Stroke(w * 2f, cap = StrokeCap.Round))
        drawArc(light, -90f, 360f * part, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
    }
    val rad = turn / 180f * PI.toFloat()
    drawCircle(Color.White, w * (0.68f + 0.25f * h), c + Offset(cos(rad), sin(rad)) * r)
}

/** What's at hand of the song that's loaded, for a dial or a slide to move. */
internal fun pullOf(exo: androidx.media3.common.Player, went: (Float) -> Unit = {}) = DockPull(
    { if (exo.isCurrentMediaItemLive) 0 else exo.duration.coerceAtLeast(0) }, { if (exo.duration > 0) (exo.currentPosition.toFloat() / exo.duration).coerceIn(0f, 1f) else 0f },
) { f -> went(f); if (exo.duration > 0) exo.seekTo((f * exo.duration).toLong()) }

/** 0 to 1 while the song is held, with a little spring. */
@Composable
internal fun rememberPulled(pull: DockPull): () -> Float {
    val a = remember(pull) { Animatable(0f) }
    LaunchedEffect(pull, pull.to != null) { a.animateTo(if (pull.to != null) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 420f)) }
    return { a.value }
}

private val LIFT = 34.dp
/** On a bar whose song lies at the very bottom. */
internal val HIGH = 54.dp
private val DISC = 150.dp
private val ROOM = 302.dp
private val BELOW = 112.dp

/** The cover grown out of the bar, in a ring with notches; it stands over everything while you turn it. [knob]: how large it is on the bar. */
@Composable
internal fun RingDial(v: Video, pull: DockPull, knob: Dp, light: Color, bar: Color, lift: Dp = LIFT) {
    val h = remember(pull) { Animatable(0f) }
    val open = pull.turning && pull.to != null
    // What it says while it folds away is what you chose.
    var words by remember(pull) { mutableStateOf("" to "") }
    var shown by remember(pull) { mutableStateOf(0f) }
    pull.to?.let { shown = it; words = pull.words() }
    LaunchedEffect(open) {
        if (open) { pull.dial = true; h.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 380f)) }
        else if (pull.dial) { h.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 520f)); pull.dial = false }
    }
    if (!pull.dial) return
    val shade = if (V.dark) 1f else 0.4f; val notch = if (V.dark) Color.White else V.ink
    val place = remember { object : PopupPositionProvider { override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        IntOffset(anchorBounds.center.x - popupContentSize.width / 2, anchorBounds.center.y - popupContentSize.height * (ROOM - BELOW).value.toInt() / ROOM.value.toInt()) } }
    Popup(place, properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        Box(
            Modifier.size(ROOM).drawBehind {
                val c = Offset(size.width / 2, size.height - BELOW.toPx() - lift.toPx() * h.value)
                drawRect(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.55f * shade * h.value.coerceIn(0f, 1f)), 0.55f to Color.Black.copy(alpha = 0.35f * shade * h.value.coerceIn(0f, 1f)), 1f to Color.Transparent, center = c, radius = size.width / 2))
            },
        ) {
            Row(
                Modifier.align(Alignment.TopCenter).offset(y = 2.dp + (HIGH - lift)).graphicsLayer { val k = h.value; alpha = k.coerceIn(0f, 1f); scaleX = 0.7f + 0.3f * k; scaleY = scaleX; translationY = 24.dp.toPx() * (1 - k) }
                    .shadow(10.dp, CircleShape).background(bar, CircleShape).border(1.dp, V.rim, CircleShape).padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Text(words.first, style = Type.header.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = V.ink, maxLines = 1)
                Text(words.second, style = Type.button, color = light, maxLines = 1)
            }
            Box(
                Modifier.align(Alignment.BottomCenter).offset(y = -(BELOW - DISC / 2)).size(DISC)
                    .graphicsLayer { val k = h.value; val s = knob / DISC; scaleX = s + (1 - s) * k; scaleY = scaleX; translationY = -lift.toPx() * k; clip = false }
                    .drawBehind {
                        val c = center; val r = size.width / 2; val at = shown * 360f - 90f
                        for (i in 0 until NOTCHES) {
                            val a = i * 360f / NOTCHES - 90f
                            val far = abs((a - at + 540f) % 360f - 180f) / 57.3f
                            val near = exp(-far * far * 14f) * h.value.coerceIn(0f, 1f)
                            val rad = a / 180f * PI.toFloat(); val d = Offset(cos(rad), sin(rad))
                            drawLine(lerp(notch, light, near), c + d * (r + 7.dp.toPx()), c + d * (r + (11.dp + 7.dp * near).toPx()), 1.6.dp.toPx(), StrokeCap.Round, alpha = (0.28f + 0.72f * near) * h.value.coerceIn(0f, 1f))
                        }
                    }
                    .shadow(16.dp, CircleShape).background(bar, CircleShape)
                    .drawBehind {
                        val w = 9.dp.toPx(); val e = 4.dp.toPx() + w / 2; val o = Offset(e, e); val s = Size(size.width - 2 * e, size.height - 2 * e)
                        drawArc(light, 0f, 360f, false, o, s, alpha = 0.22f, style = Stroke(w))
                        // A soft glow under what's been played.
                        drawArc(light, -90f, 360f * shown, false, o, s, alpha = 0.25f, style = Stroke(w * 1.8f))
                        drawArc(light, -90f, 360f * shown, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
                        val a = (shown * 360f - 90f) / 180f * PI.toFloat(); val p = center + Offset(cos(a), sin(a)) * (s.width / 2)
                        drawCircle(Color.White, 8.dp.toPx() * h.value.coerceIn(0f, 1.2f), p)
                    },
                contentAlignment = Alignment.Center,
            ) { SongCover(v, Modifier.size(118.dp).graphicsLayer { rotationZ = (shown - pull.from) * 216f * h.value }, 59.dp) }
        }
    }
}
