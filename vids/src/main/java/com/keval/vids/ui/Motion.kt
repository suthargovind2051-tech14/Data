package com.keval.vids.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How the app moves. Everything here only shifts, fades or scales what's already drawn, so it
 * stays light on slow TV boxes, and all of it follows Android's own "remove animations" setting
 * (Compose stretches or skips every one of these by it).
 */
object Motion {
    /** Quick to start, gentle to land: for things that come in. */
    val IN = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Sets off gently, moves fast, lands softly: for the player, which crosses the whole screen. */
    private val ACROSS = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    const val PAGE_MS = 300
    const val PLAYER_MS = 360

    /** The player rises from the small player at the bottom, and goes back into it. The picture keeps moving on the way. */
    val playerIn = slideInVertically(tween(PLAYER_MS, easing = ACROSS)) { it }
    val playerOut = slideOutVertically(tween(300, easing = ACROSS)) { it }

    /** Deeper pages come in from the right and leave to the right; tabs fade through. */
    fun page(scope: AnimatedContentTransitionScope<PageAt>): ContentTransform = with(scope) {
        val deeper = targetState.depth - initialState.depth
        when {
            deeper > 0 -> slideInHorizontally(tween(PAGE_MS, easing = IN)) { it / 6 } + fadeIn(tween(180)) togetherWith fadeOut(tween(120))
            deeper < 0 -> fadeIn(tween(200, 40)) togetherWith slideOutHorizontally(tween(220, easing = FastOutLinearInEasing)) { it / 6 } + fadeOut(tween(160))
            else -> fadeIn(tween(210, 60, LinearEasing)) + scaleIn(tween(270, easing = IN), initialScale = 0.985f) togetherWith fadeOut(tween(80))
        }
    }
}

/** A page and how deep it is, so that going in and coming back move opposite ways. */
class PageAt(val key: String, val depth: Int, val page: Page?, val tab: Int)

/** Comes into place once when it first shows: from [x] to the right and [y] below, fading in. */
fun Modifier.arrive(key: Any? = Unit, x: Dp = 0.dp, y: Dp = 0.dp, from: Float = 1f, ms: Int = Motion.PAGE_MS): Modifier = composed {
    val t = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { t.animateTo(1f, tween(ms, easing = Motion.IN)) }
    graphicsLayer {
        val left = 1f - t.value
        alpha = t.value.coerceIn(0f, 1f)
        translationX = x.toPx() * left
        translationY = y.toPx() * left
        if (from != 1f) { scaleX = from + (1f - from) * t.value; scaleY = scaleX }
    }
}

/** A small hop when [on] turns on: a like, a save, the tab you picked. */
fun Modifier.hop(on: Boolean): Modifier = composed {
    val s = remember { Animatable(1f) }
    var seen by remember { mutableIntStateOf(0) }
    LaunchedEffect(on) {
        if (seen++ > 0 && on) { s.snapTo(0.72f); s.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow)) } else s.snapTo(1f)
    }
    graphicsLayer { scaleX = s.value; scaleY = s.value }
}

/** The light that runs over grey blocks while a list loads. One clock moves all blocks, and only the drawing repeats. */
class Shimmer(private val at: () -> Float, private val base: Color, private val light: Color) {
    val block: Modifier = Modifier.drawBehind {
        drawRect(base)
        val w = 420.dp.toPx()
        val x = at() * (w * 3) - w
        drawRect(Brush.horizontalGradient(listOf(base.copy(alpha = 0f), light, base.copy(alpha = 0f)), startX = x, endX = x + w), Offset.Zero)
    }
}

@Composable
fun rememberShimmer(base: Color, light: Color): Shimmer {
    val t: InfiniteTransition = rememberInfiniteTransition(label = "shimmer")
    val at = t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_300, easing = LinearEasing)), label = "at")
    return remember(base, light) { Shimmer({ at.value }, base, light) }
}
