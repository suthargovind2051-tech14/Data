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

    /** Whole steps in [sum] degrees, and what's left over. */
    fun steps(sum: Float, each: Float): Pair<Int, Float> { val n = (sum / each).toInt(); return n to sum - n * each }
}

/**
 * A finger that slides round the middle of the screen, between [from] and [to] away from it. It's
 * only taken once it clearly goes round: a tap stays a tap, and a swipe across still goes back.
 * It hears the finger before anything under it does.
 */
internal fun Modifier.turns(from: Dp, to: Dp, lift: Dp = 0.dp, begin: () -> Boolean, turn: (Float) -> Unit, end: (Boolean) -> Unit): Modifier = composed {
    val start by rememberUpdatedState(begin); val move by rememberUpdatedState(turn); val stop by rememberUpdatedState(end)
    pointerInput(from, to) {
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
                        if ((p.position - d.position).getDistance() < viewConfiguration.touchSlop) continue
                        if (!Turn.goes(d.position, p.position, c) || !start()) break
                        on = true; before = p.position; e.changes.forEach { it.consume() }
                        continue
                    }
                    e.changes.forEach { it.consume() }
                    move(Turn.turned(before, p.position, c)); before = p.position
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
