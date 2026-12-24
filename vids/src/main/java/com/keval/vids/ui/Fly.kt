package com.keval.vids.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.runtime.DisposableEffect
import coil3.compose.AsyncImage
import kotlin.math.roundToInt

/** A picture on its way from the card you tapped to the player, or from there to the small player. */
class Flight(val image: String, val from: Rect, val corner: Dp, /** Back into the small player. */ val home: Boolean = false)

/** Where the small player's cover is, and null while there is none. */
object MiniAt { var now: Rect? = null }

/** Where the pictures of the cards on the screen are, so one can grow into the player. */
object Flights {
    private class Spot(val at: LayoutCoordinates, val image: String, val corner: Dp)
    private val spots = HashMap<String, Spot>()

    internal fun put(id: String, at: LayoutCoordinates, image: String, corner: Dp) { spots[id] = Spot(at, image, corner) }
    internal fun drop(id: String, at: LayoutCoordinates?) { if (spots[id]?.at === at) spots -= id }

    /** Null when that card isn't on the screen: the player then rises from below. */
    fun of(id: String): Flight? {
        val s = spots[id]?.takeIf { it.at.isAttached } ?: return null
        val p = s.at.positionInWindow()
        val r = Rect(p, androidx.compose.ui.geometry.Size(s.at.size.width.toFloat(), s.at.size.height.toFloat()))
        var top: LayoutCoordinates = s.at
        while (true) top = top.parentLayoutCoordinates ?: break
        val seen = Rect(Offset.Zero, androidx.compose.ui.geometry.Size(top.size.width.toFloat(), top.size.height.toFloat()))
        return if (r.width > 0 && r.overlaps(seen)) Flight(s.image, r, s.corner) else null
    }
}

/** This picture can grow into the player. */
fun Modifier.flies(id: String, image: String, corner: Dp): Modifier = composed {
    val mine = remember(id) { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(id) { onDispose { Flights.drop(id, mine[0]) } }
    onPlaced { mine[0] = it; Flights.put(id, it, image, corner) }
}

/** The picture between the two places, above everything; [target] is asked every frame, as the player may still move. */
@Composable
fun FlyingPicture(flight: Flight, target: () -> Rect?, toCorner: () -> Dp, onDone: () -> Unit) {
    val t = remember(flight) { Animatable(0f) }
    val fade = remember(flight) { Animatable(1f) }
    val home = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val density = LocalDensity.current
    val corner = with(density) { flight.corner.toPx() }
    LaunchedEffect(flight) {
        t.animateTo(1f, tween(Motion.FLY_MS, easing = Motion.ACROSS))
        fade.animateTo(0f, tween(140))
        onDone()
    }
    Box(Modifier.fillMaxSize().onPlaced { home[0] = it }) {
        AsyncImage(
            flight.image, null, contentScale = ContentScale.Crop,
            modifier = Modifier
                .layout { m, _ ->
                    val to = target() ?: flight.from
                    val f = t.value
                    val o = home[0]?.takeIf { it.isAttached }?.positionInWindow() ?: Offset.Zero
                    val p = m.measure(Constraints.fixed(lerp(flight.from.width, to.width, f).roundToInt().coerceAtLeast(1), lerp(flight.from.height, to.height, f).roundToInt().coerceAtLeast(1)))
                    layout(p.width, p.height) {
                        p.placeWithLayer((lerp(flight.from.left, to.left, f) - o.x).roundToInt(), (lerp(flight.from.top, to.top, f) - o.y).roundToInt()) {
                            alpha = fade.value
                            val round = lerp(corner, with(density) { toCorner().toPx() }, f)
                            shape = RoundedCornerShape(round)
                            clip = round > 0.5f
                        }
                    }
                },
        )
    }
}
