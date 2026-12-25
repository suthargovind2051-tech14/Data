@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.keval.vids.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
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
    /** Panels that float over the backdrop: the dock, a list of songs. Nearly solid, so nothing has to be blurred while you scroll. */
    val glass: Color,
    /** The thin light edge around them. */
    val rim: Color,
    /** The Video side's look: flat pages and pictures from edge to edge. Music has the light of its covers. */
    val clean: Boolean = false,
    /** The part of a card under its picture. */
    val panel: Color = chip,
)

/** The Video side. */
val CleanLight = VColors(
    bg = Color(0xFFFFFFFF), sheet = Color(0xFFFFFFFF), chip = Color(0xFFF2F2F2),
    ink = Color(0xFF0F0F0F), ink2 = Color(0xFF606060), ink3 = Color(0xFF909090), line = Color(0xFFE2E2E2),
    on = Color(0xFF0F0F0F), onInk = Color(0xFFFFFFFF), red = Color(0xFFFF0033), link = Color(0xFF065FD4),
    brand = Color(0xFF2F5BFF), dark = false, glass = Color(0xF5FFFFFF), rim = Color(0x1A000000), clean = true, panel = Color(0xFFF4F4F5),
)

val CleanDark = VColors(
    bg = Color(0xFF0F0F0F), sheet = Color(0xFF212121), chip = Color(0xFF272727),
    ink = Color(0xFFF1F1F1), ink2 = Color(0xFFAAAAAA), ink3 = Color(0xFF7E7E7E), line = Color(0xFF303030),
    on = Color(0xFFF1F1F1), onInk = Color(0xFF0F0F0F), red = Color(0xFFFF0033), link = Color(0xFF3EA6FF),
    brand = Color(0xFF5C7DFF), dark = true, glass = Color(0xF20F0F0F), rim = Color(0x1FFFFFFF), clean = true, panel = Color(0xFF1C1C1E),
)

/** The colours of one side of the app inside the other's. */
@Composable
fun SideTheme(music: Boolean, content: @Composable () -> Unit) {
    if (V.clean == !music) content() else VidsTheme(V.dark, clean = !music, content)
}

val LightColors = VColors(
    bg = Color(0xFFFBF8F7), sheet = Color(0xFFFFFFFF), chip = Color(0x12141116),
    ink = Color(0xFF141116), ink2 = Color(0xB3141116), ink3 = Color(0x80141116), line = Color(0x24141116),
    on = Color(0xFF141116), onInk = Color(0xFFFFFFFF), red = Color(0xFFE8142A), link = Color(0xFF065FD4),
    brand = Color(0xFF2F5BFF), dark = false, glass = Color(0xE6FFFFFF), rim = Color(0x1F141116),
)

val DarkColors = VColors(
    bg = Color(0xFF0B0A0D), sheet = Color(0xFF1D1A22), chip = Color(0x1FFFFFFF),
    ink = Color(0xFFFAF8FB), ink2 = Color(0xB3FFFFFF), ink3 = Color(0x80FFFFFF), line = Color(0x2EFFFFFF),
    on = Color(0xFFFFFFFF), onInk = Color(0xFF0B0A0D), red = Color(0xFFFF2B3A), link = Color(0xFF3EA6FF),
    brand = Color(0xFF5C7DFF), dark = true, glass = Color(0xE01D1A22), rim = Color(0x26FFFFFF),
)

val LocalV = staticCompositionLocalOf { DarkColors }

/** The app's name (set in gradle.properties). */
const val APP_NAME = com.keval.vids.BuildConfig.APP_NAME

/** Shortcut: the current colours. */
val V: VColors @Composable get() = LocalV.current

/** Instrument Sans (SIL Open Font License, docs/licences); scripts it lacks, such as Hindi, use the system's font. */
val Sans = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { w ->
        Font(com.keval.vids.R.font.instrument_sans, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    },
)

/** Type sizes of the touch layout. */
object Type {
    private fun of(weight: FontWeight, size: Float, line: Float = size * 1.3f, tight: Float = 0f) =
        TextStyle(fontFamily = Sans, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tight.sp)
    val logo = of(FontWeight.Bold, 20f, tight = -0.6f)
    /** The big words on the first cards and over a page. */
    val hero = of(FontWeight.SemiBold, 26f, 29f, -0.8f)
    /** Over a row on the Video side. */
    val section = of(FontWeight.Bold, 21f, 26f, -0.7f)
    val header = of(FontWeight.SemiBold, 21f, 26f, -0.4f)
    val watchTitle = of(FontWeight.SemiBold, 19f, 25f, -0.3f)
    val cardTitle = of(FontWeight.SemiBold, 15.5f, 20f, -0.1f)
    val rowTitle = of(FontWeight.SemiBold, 14.5f, 19f, -0.1f)
    val body = of(FontWeight.Normal, 14.5f, 20.5f)
    val meta = of(FontWeight.Normal, 12.5f, 17f)
    val button = of(FontWeight.SemiBold, 14f)
    val chip = of(FontWeight.SemiBold, 14f)
    val tab = of(FontWeight.SemiBold, 11f)
    val badge = of(FontWeight.SemiBold, 12f)
}

@Composable
fun VidsTheme(dark: Boolean, clean: Boolean = false, content: @Composable () -> Unit) {
    val c = if (clean) { if (dark) CleanDark else CleanLight } else if (dark) DarkColors else LightColors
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
    MaterialTheme(colorScheme = scheme, typography = remember { typography() }) {
        CompositionLocalProvider(LocalV provides c, LocalContentColor provides c.ink) { content() }
    }
}

/** Material's own texts (buttons, dialogs) in the app's font. */
private fun typography(): Typography = Typography().run {
    fun TextStyle.sans() = copy(fontFamily = Sans)
    Typography(
        displayLarge.sans(), displayMedium.sans(), displaySmall.sans(), headlineLarge.sans(), headlineMedium.sans(), headlineSmall.sans(),
        titleLarge.sans(), titleMedium.sans(), titleSmall.sans(), bodyLarge.sans(), bodyMedium.sans(), bodySmall.sans(), labelLarge.sans(), labelMedium.sans(), labelSmall.sans(),
    )
}
