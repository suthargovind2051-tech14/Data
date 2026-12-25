package com.keval.vids.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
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
import kotlin.math.hypot

/*
 * The app is two apps in one: Video and Music, each with its own look, tabs, search, You page and
 * settings. Changing sides, Music opens in a circle out of the switch, and closes back into it.
 */

/** How long the circle takes. */
const val SIDE_MS = 560

/** Both sides' versions of something while the circle is on its way, and one of them the rest of the time. */
@Composable
fun BothSides(nav: Nav, content: @Composable (music: Boolean) -> Unit) {
    val going by remember(nav) { derivedStateOf { nav.side.value != (if (nav.music) 1f else 0f) } }
    for (music in listOf(false, true)) if (going || nav.music == music) key(music) { SideTheme(music) { content(music) } }
}

/** Draws only the part of this that belongs to its side: Music's inside the circle, Video's outside it. */
fun Modifier.ofSide(nav: Nav, music: Boolean): Modifier = composed {
    val me = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val hole = remember { Path() }
    onPlaced { me[0] = it }.drawWithContent {
        val f = nav.side.value
        val at = me[0]?.takeIf { it.isAttached }
        when {
            f <= 0f || f >= 1f || at == null -> if ((f >= 1f) == music || at == null && nav.music == music) drawContent()
            else -> {
                val root = at.findRootCoordinates().size
                val c = nav.sideAt ?: Offset(root.width / 2f, 0f)
                val far = maxOf(hypot(c.x, c.y), hypot(root.width - c.x, c.y), hypot(c.x, root.height - c.y), hypot(root.width - c.x, root.height - c.y))
                val here = c - at.positionInWindow()
                hole.reset()
                hole.addOval(Rect(here, far * f))
                clipPath(hole, if (music) ClipOp.Intersect else ClipOp.Difference) { this@drawWithContent.drawContent() }
            }
        }
    }
}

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
fun GlassSwitch(first: Half, second: Half, at: () -> Float, able: Boolean = true, onPlaced: ((Offset) -> Unit)? = null, onPick: (Boolean) -> Unit) {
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
                    if (i == 1) onPlaced?.invoke(c.boundsInWindow().center)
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
fun SideSwitch(nav: Nav) = GlassSwitch(VIDEO_HALF, MUSIC_HALF, { nav.side.value }, onPlaced = { nav.sideAt = it }) { nav.goSide(it) }
