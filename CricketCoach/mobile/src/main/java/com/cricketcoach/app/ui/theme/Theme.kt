package com.cricketcoach.app.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.cricketcoach.app.R
import com.cricketcoach.core.BallEvent.Timing

/**
 * Two looks, dark and light: black, white and greys, the same on the watch. Batting is plain ([willow]), bowling is ball red.
 * Colour is kept for timing.
 * Timing always has the same three colours and places: early left, on time middle, late right. The three stay apart for
 * colour-blind eyes, and every one is also written as a word.
 */
data class Pal(
    val dark: Boolean, val bg: Color, val sf: Color, val sf2: Color, val tr: Color, val line: Color, val tx: Color, val mu: Color, val mu2: Color,
    /** main action and its ink */ val act: Color, val on: Color,
    val early: Color, val good: Color, val late: Color, val willow: Color, val ink: Color, val leather: Color, val onLeather: Color,
    val grass: Color, val grass2: Color, val rope: Color,
) { fun of(t: Timing) = when (t) { Timing.EARLY -> early; Timing.ON_TIME -> good; Timing.LATE -> late; Timing.MISS -> mu; Timing.UNKNOWN -> willow } }

val Dark = Pal(true, Color(0xFF0B0B0D), Color(0xFF17171A), Color(0xFF222226), Color(0xFF303036), Color(0x1FFFFFFF), Color(0xFFF5F5F7), Color(0xFFA1A1AA), Color(0xFFD4D4D8),
    Color(0xFFF5F5F7), Color(0xFF111113), Color(0xFF4DA3FF), Color(0xFFFFD24A), Color(0xFFFF5D4D), Color(0xFFF5F5F7), Color(0xFF111113), Color(0xFFC4301F), Color(0xFFFFF4F0),
    Color(0xFF1A1A1E), Color(0xFF202025), Color(0xFF3C3C43))
val Light = Pal(false, Color(0xFFF3F3F5), Color(0xFFFFFFFF), Color(0xFFE6E6EA), Color(0xFFD5D5DB), Color(0x1F111113), Color(0xFF111113), Color(0xFF5E5E67), Color(0xFF36363C),
    Color(0xFF111113), Color(0xFFFFFFFF), Color(0xFF1668D8), Color(0xFFD29400), Color(0xFFC22F1D), Color(0xFF111113), Color(0xFFFFFFFF), Color(0xFFB3261E), Color(0xFFFFF4F0),
    Color(0xFFFFFFFF), Color(0xFFF4F4F7), Color(0xFFD5D5DB))

val LocalPal = staticCompositionLocalOf { Dark }

object Type {
    val numFace = FontFamily(Font(R.font.archivo_num)); val wideFace = FontFamily(Font(R.font.archivo_wide)); val body = FontFamily(Font(R.font.archivo_regular)); val semi = FontFamily(Font(R.font.archivo_semibold))
    fun num(size: Int) = TextStyle(fontFamily = numFace, fontSize = size.sp, lineHeight = size.sp)
    fun wide(size: Int) = TextStyle(fontFamily = wideFace, fontSize = size.sp, lineHeight = (size * 1.12).sp, letterSpacing = (-0.2).sp)
    fun text(size: Int = 15) = TextStyle(fontFamily = body, fontSize = size.sp, lineHeight = (size * 1.42).sp)
    fun strong(size: Int = 15) = TextStyle(fontFamily = semi, fontSize = size.sp, lineHeight = (size * 1.3).sp)
}

@Composable
fun CricketTheme(light: Boolean, content: @Composable () -> Unit) = CompositionLocalProvider(LocalPal provides if (light) Light else Dark, LocalTextStyle provides Type.text(), content = content)
