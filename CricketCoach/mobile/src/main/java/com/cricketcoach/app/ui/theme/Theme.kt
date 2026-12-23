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
 * Night outfield, willow and leather, the same as the watch. Batting is willow, bowling is leather.
 * Timing always has the same three colours and places: early left, on time middle, late right. The three stay apart for
 * colour-blind eyes, and every one is also written as a word.
 */
data class Pal(
    val dark: Boolean, val bg: Color, val sf: Color, val sf2: Color, val tr: Color, val line: Color, val tx: Color, val mu: Color, val mu2: Color,
    /** main action and its ink */ val act: Color, val on: Color,
    val early: Color, val good: Color, val late: Color, val willow: Color, val ink: Color, val leather: Color, val onLeather: Color,
    val grass: Color, val grass2: Color, val rope: Color,
) { fun of(t: Timing) = when (t) { Timing.EARLY -> early; Timing.ON_TIME -> good; Timing.LATE -> late; Timing.MISS -> mu; Timing.UNKNOWN -> willow } }

val Dark = Pal(true, Color(0xFF07110D), Color(0xFF0F1C16), Color(0xFF172A21), Color(0xFF22382D), Color(0x1FF7F2E4), Color(0xFFF7F2E4), Color(0xFF9DB0A5), Color(0xFFD3DBD4),
    Color(0xFFF0DDB0), Color(0xFF1C1608), Color(0xFF55AEFF), Color(0xFFC4EE4A), Color(0xFFFF7A3D), Color(0xFFF0DDB0), Color(0xFF1C1608), Color(0xFFC4301F), Color(0xFFFFF1E2),
    Color(0xFF12291D), Color(0xFF163224), Color(0xFF2C4A3A))
val Light = Pal(false, Color(0xFFEAF0EA), Color(0xFFFFFFFF), Color(0xFFE0E9E1), Color(0xFFCDD9D0), Color(0x1F0D1A14), Color(0xFF0D1A14), Color(0xFF4F6258), Color(0xFF2A3B32),
    Color(0xFF17402F), Color(0xFFF7F2E4), Color(0xFF1668B8), Color(0xFF6E9E12), Color(0xFFB23A08), Color(0xFFEBD29C), Color(0xFF1C1608), Color(0xFFB3261E), Color(0xFFFFF1E2),
    Color(0xFFCFE3CF), Color(0xFFC3DBC4), Color(0xFF9CBCA2))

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
