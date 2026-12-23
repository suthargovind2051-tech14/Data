package com.keval.vids.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The video-app palette: near-black or white pages, grey chips, red progress. */
@Immutable
data class VColors(
    val bg: Color,
    /** Sheets and menus. */
    val sheet: Color,
    /** Chips, pill buttons, the comments card. */
    val chip: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val line: Color,
    /** The Subscribe button and the selected chip. */
    val on: Color,
    val onInk: Color,
    /** Progress bars, seek bar, LIVE. */
    val red: Color,
    /** "12 replies", "All". */
    val link: Color,
    /** The Vids mark. */
    val brand: Color,
    val dark: Boolean,
)

val LightColors = VColors(
    bg = Color(0xFFFFFFFF), sheet = Color(0xFFFFFFFF), chip = Color(0xFFF2F2F2),
    ink = Color(0xFF0F0F0F), ink2 = Color(0xFF606060), ink3 = Color(0xFF909090), line = Color(0xFFE5E5E5),
    on = Color(0xFF0F0F0F), onInk = Color(0xFFFFFFFF), red = Color(0xFFFF1E2D), link = Color(0xFF065FD4),
    brand = Color(0xFF2F5BFF), dark = false,
)

val DarkColors = VColors(
    bg = Color(0xFF0F0F0F), sheet = Color(0xFF212121), chip = Color(0xFF272727),
    ink = Color(0xFFF1F1F1), ink2 = Color(0xFFAAAAAA), ink3 = Color(0xFF717171), line = Color(0xFF3F3F3F),
    on = Color(0xFFF1F1F1), onInk = Color(0xFF0F0F0F), red = Color(0xFFFF1E2D), link = Color(0xFF3EA6FF),
    brand = Color(0xFF5C7DFF), dark = true,
)

val LocalV = staticCompositionLocalOf { DarkColors }

/** The app's name (set in gradle.properties). */
const val APP_NAME = com.keval.vids.BuildConfig.APP_NAME

/** Shortcut: the current colours. */
val V: VColors @Composable get() = LocalV.current

/** Type sizes of the phone video app (the system font). */
object Type {
    val logo = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.6).sp)
    val header = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp)
    val watchTitle = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp)
    val cardTitle = TextStyle(fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp)
    val rowTitle = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp)
    val body = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val meta = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
    val button = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp)
    val chip = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp)
    val tab = TextStyle(fontWeight = FontWeight.Normal, fontSize = 10.sp)
    val badge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp)
}

@Composable
fun VidsTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.ink, onPrimary = c.onInk, background = c.bg, onBackground = c.ink, surface = c.bg,
            onSurface = c.ink, surfaceVariant = c.chip, onSurfaceVariant = c.ink2, outline = c.line,
            surfaceContainerLow = c.sheet, surfaceContainer = c.sheet, surfaceContainerHigh = c.sheet, surfaceContainerHighest = c.chip,
        )
    } else {
        lightColorScheme(
            primary = c.ink, onPrimary = c.onInk, background = c.bg, onBackground = c.ink, surface = c.bg,
            onSurface = c.ink, surfaceVariant = c.chip, onSurfaceVariant = c.ink2, outline = c.line,
            surfaceContainerLow = c.sheet, surfaceContainer = c.sheet, surfaceContainerHigh = c.sheet, surfaceContainerHighest = c.chip,
        )
    }
    MaterialTheme(colorScheme = scheme, typography = Typography()) {
        CompositionLocalProvider(LocalV provides c, LocalContentColor provides c.ink) { content() }
    }
}
