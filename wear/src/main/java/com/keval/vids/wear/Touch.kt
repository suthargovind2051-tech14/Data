package com.keval.vids.wear

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

/** Sums about a finger going round the middle of the screen. */
object Turn {
    /** Degrees from [a] to [b] as seen from [c]; clockwise is more. */
    fun turned(a: Offset, b: Offset, c: Offset): Float {
        if ((a - c).getDistance() < 1f || (b - c).getDistance() < 1f) return 0f
        var d = (atan2(b.y - c.y, b.x - c.x) - atan2(a.y - c.y, a.x - c.x)) * 180f / PI.toFloat()
        if (d > 180f) d -= 360f else if (d < -180f) d += 360f
        return d
    }

    /** A finger that came down at [from] and went to [to] goes round [c], not towards it or away. */
    fun goes(from: Offset, to: Offset, c: Offset): Boolean {
        val r = (from - c).let { it / it.getDistance().coerceAtLeast(1f) }; val m = to - from
        return abs(m.x * r.y - m.y * r.x) > abs(m.x * r.x + m.y * r.y)
    }

    /**
     * The same for the edge of the glass, where a thumb starts less exactly: a good part of the way
     * round is enough, except from the sides straight in, which means something else.
     */
    fun edges(from: Offset, to: Offset, c: Offset): Boolean {
        val m = to - from
        // From either side straight in: back, or a video's time line, whose ends are here.
        val side = abs(from.y - c.y) < (from - c).getDistance() * 0.62f && m.x * (c.x - from.x) > 0
        if (side && abs(m.x) > abs(m.y) * 0.8f) return false
        val r = (from - c).let { it / it.getDistance().coerceAtLeast(1f) }
        return abs(m.x * r.y - m.y * r.x) > abs(m.x * r.x + m.y * r.y) * 0.45f
    }

    /** The volume after [turned] more degrees, [out] from the middle where the strip starts at [edge]: nearer the middle a small move is a large angle, so it counts less. */
    fun louder(level: Float, turned: Float, max: Int, out: Float, edge: Float): Float =
        (level + turned * (out / edge).coerceAtMost(1f) * max / WHOLE).coerceIn(0f, max.toFloat())
    /** From silence to the loudest, in degrees, however many steps there are in between. */
    const val WHOLE = 190f
}

/**
 * A finger that slides round the middle of the screen, between [from] and [to] away from it. It's
 * only taken once it clearly goes round: a tap stays a tap, and a swipe across still goes back.
 * It hears the finger before anything under it does.
 */
internal fun Modifier.turns(from: Dp, to: Dp, lift: Dp = 0.dp, edge: Boolean = false, begin: () -> Boolean, turn: (Float, Float) -> Unit, end: (Boolean) -> Unit): Modifier = composed {
    val start by rememberUpdatedState(begin); val move by rememberUpdatedState(turn); val stop by rememberUpdatedState(end)
    pointerInput(from, to, edge) {
        awaitEachGesture {
            val c = Offset(size.width / 2f, size.height / 2f - lift.toPx())
            val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if ((d.position - c).getDistance() !in from.toPx()..to.toPx()) return@awaitEachGesture
            var before = d.position; var on = false; var done = false
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val p = e.changes.firstOrNull { it.id == d.id } ?: break
                    if (!p.pressed) { if (on) { p.consume(); done = true; stop(true) }; break }
                    if (!on) {
                        val gone = (p.position - d.position).getDistance(); val slop = viewConfiguration.touchSlop
                        if (gone < if (edge) slop * 0.6f else slop) continue
                        if (!(if (edge) Turn.edges(d.position, p.position, c) else Turn.goes(d.position, p.position, c))) {
                            // A thumb that wobbles as it lands gets a little longer to show where it goes.
                            if (edge && gone < slop) continue else break
                        }
                        if (!start()) break
                        on = true; e.changes.forEach { it.consume() }
                        if (edge) move(Turn.turned(before, p.position, c), (p.position - c).getDistance())
                        before = p.position
                        continue
                    }
                    e.changes.forEach { it.consume() }
                    move(Turn.turned(before, p.position, c), (p.position - c).getDistance()); before = p.position
                }
            } finally { if (on && !done) stop(false) }
        }
    }
}

/** A bar to pull along, or to tap at a place: [move] hears where from 0 to 1, [end] whether it was let go there. */
internal fun Modifier.pulls(edge: Dp, begin: () -> Boolean, move: (Float) -> Unit, end: (Boolean) -> Unit): Modifier = composed {
    val start by rememberUpdatedState(begin); val go by rememberUpdatedState(move); val stop by rememberUpdatedState(end)
    pointerInput(edge) {
        fun at(x: Float) = ((x - edge.toPx()) / (size.width - 2 * edge.toPx())).coerceIn(0f, 1f)
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!start()) return@awaitEachGesture
            d.consume(); go(at(d.position.x)); var done = false
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    val p = e.changes.firstOrNull { it.id == d.id } ?: break
                    e.changes.forEach { it.consume() }
                    if (!p.pressed) { done = true; stop(true); break }
                    go(at(p.position.x))
                }
            } finally { if (!done) stop(false) }
        }
    }
}

/** A light tick in the wrist. */
@androidx.compose.runtime.Composable
internal fun rememberTick(): () -> Unit { val v = LocalView.current; return { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
