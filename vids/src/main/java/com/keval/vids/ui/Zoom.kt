package com.keval.vids.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * How far the picture is zoomed, and which part of it you see. 1 shows the whole picture; [fill] is
 * where the black bars are gone. Two fingers zoom around the point between them, one moves the
 * picture once it's larger than the screen. Letting go near the whole picture or [fill] snaps to it.
 */
@Stable
class ZoomState(private val scope: CoroutineScope) {
    var scale by mutableFloatStateOf(1f); private set
    var at by mutableStateOf(Offset.Zero); private set
    /** Goes up with every pinch, so the amount can be shown for a moment. */
    var changes by mutableIntStateOf(0); private set
    /** Goes up when the picture reaches a place it snaps to: a small tick in the hand. */
    var ticks by mutableIntStateOf(0); private set
    private var box = Size.Zero
    private var ratio = 16f / 9f
    private var job: Job? = null

    /** The picture at scale 1, inside the box. */
    private val whole: Size get() {
        if (box.width <= 0f || box.height <= 0f) return Size(1f, 1f)
        return if (box.width / box.height > ratio) Size(box.height * ratio, box.height) else Size(box.width, box.width / ratio)
    }
    val fill: Float get() = maxOf(box.width / whole.width, box.height / whole.height).coerceIn(1f, MAX)
    val zoomed: Boolean get() = scale > 1.01f
    val filled: Boolean get() = fill > 1.02f && abs(scale - fill) < 0.01f

    fun measure(size: Size, video: Float) {
        if (size == box && video == ratio) return
        val was = filled
        box = size
        ratio = video.takeIf { it > 0.1f && it.isFinite() } ?: ratio
        if (was) scale = fill
        at = within(at, scale)
    }

    private fun within(o: Offset, s: Float): Offset {
        val x = ((whole.width * s - box.width) / 2).coerceAtLeast(0f)
        val y = ((whole.height * s - box.height) / 2).coerceAtLeast(0f)
        return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
    }

    fun pinch(center: Offset, by: Float, pan: Offset) {
        job?.cancel()
        val next = (scale * by).coerceIn(MIN, MAX)
        if (fill > 1.02f && (scale < fill) != (next < fill)) ticks++
        val c = center - Offset(box.width / 2, box.height / 2)
        val moved = c - (c - at) * (next / scale) + pan
        scale = next
        at = within(moved, next)
        changes++
    }

    fun pan(by: Offset) { job?.cancel(); at = within(at + by, scale) }

    fun release() {
        val to = when {
            scale < 1.08f -> 1f
            fill > 1.02f && abs(scale / fill - 1f) < 0.1f -> fill
            else -> return
        }
        go(to)
    }

    fun toggleFill() = go(if (filled || zoomed) 1f else fill)

    fun reset(animated: Boolean = false) {
        if (animated) { if (scale != 1f) go(1f); return }
        job?.cancel(); scale = 1f; at = Offset.Zero
    }

    private fun go(to: Float) {
        job?.cancel()
        val from = scale
        val start = at
        val end = within(at, to)
        job = scope.launch {
            Animatable(0f).animateTo(1f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) {
                scale = lerp(from, to, value)
                at = Offset(lerp(start.x, end.x, value), lerp(start.y, end.y, value))
            }
        }
    }

    companion object { const val MIN = 0.85f; const val MAX = 6f }
}

/** Two fingers zoom, wherever they land; one finger moves a zoomed picture, if nothing on top of it wants the touch. */
fun Modifier.pinchToZoom(zoom: ZoomState): Modifier = this
    .pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pinching = false
            do {
                // Before anyone else: a tap, a scrub or the pull to minimise must not run during a pinch.
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val two = e.changes.count { it.pressed && it.previousPressed } >= 2
                if (two) {
                    pinching = true
                    val c = e.calculateCentroid(useCurrent = false)
                    if (c != Offset.Unspecified) zoom.pinch(c, e.calculateZoom(), e.calculatePan())
                }
                // The finger that's still down after a pinch doesn't start something else.
                if (pinching) e.changes.forEach { it.consume() }
            } while (e.changes.any { it.pressed })
            if (pinching) zoom.release()
        }
    }
    .pointerInput(zoom) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!zoom.zoomed) return@awaitEachGesture
            var far = Offset.Zero
            var moving = false
            while (true) {
                val e = awaitPointerEvent()
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed || c.isConsumed) break
                far += c.positionChange()
                if (!moving && far.getDistance() > viewConfiguration.touchSlop) moving = true
                if (moving) { zoom.pan(c.positionChange()); c.consume() }
            }
        }
    }
