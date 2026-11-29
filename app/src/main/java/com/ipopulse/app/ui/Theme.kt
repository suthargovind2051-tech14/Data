package com.ipopulse.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ipopulse.app.R
import com.ipopulse.app.data.Prefs

// IBM Plex Sans for reading; Plex Sans Condensed for long company names and big figures.
val Plex = FontFamily(
    Font(R.font.plex_400, FontWeight.Normal),
    Font(R.font.plex_500, FontWeight.Medium),
    Font(R.font.plex_600, FontWeight.SemiBold),
    Font(R.font.plex_700, FontWeight.Bold),
)
val PlexCond = FontFamily(
    Font(R.font.plexcond_500, FontWeight.Medium),
    Font(R.font.plexcond_600, FontWeight.SemiBold),
    Font(R.font.plexcond_700, FontWeight.Bold),
)

/** Tabular figures so prices and percentages line up in lists. */
val Figures = TextStyle(fontFamily = PlexCond, fontFeatureSettings = "tnum")

// Indigo ink for structure, saffron for "today", green/red only for gains and losses.
private val Light = lightColorScheme(
    primary = Color(0xFF2B3A9E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E2A78),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFA35F00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E8F8),
    onSecondaryContainer = Color(0xFF1E2A78),
    background = Color(0xFFF1F3F8),
    onBackground = Color(0xFF0F1530),
    surface = Color.White,
    onSurface = Color(0xFF0F1530),
    surfaceVariant = Color(0xFFE8EBF3),
    onSurfaceVariant = Color(0xFF4E566E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF5F6FA),
    surfaceContainerHighest = Color(0xFFE8EBF3),
    outline = Color(0xFFB4BBCE),
    outlineVariant = Color(0xFFE0E4ED),
    error = Color(0xFFC0303A),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFAEB9FF),
    onPrimary = Color(0xFF111843),
    primaryContainer = Color(0xFF1B2358),
    onPrimaryContainer = Color(0xFFF2F4FF),
    secondary = Color(0xFFFFBA52),
    onSecondary = Color(0xFF2B1A00),
    secondaryContainer = Color(0xFF2B336A),
    onSecondaryContainer = Color(0xFFE8EBFF),
    background = Color(0xFF0C0F1E),
    onBackground = Color(0xFFEEF1FA),
    surface = Color(0xFF161A2F),
    onSurface = Color(0xFFEEF1FA),
    surfaceVariant = Color(0xFF242A45),
    onSurfaceVariant = Color(0xFFB7BED6),
    surfaceContainerLowest = Color(0xFF0C0F1E),
    surfaceContainerLow = Color(0xFF161A2F),
    surfaceContainer = Color(0xFF161A2F),
    surfaceContainerHigh = Color(0xFF1D2239),
    surfaceContainerHighest = Color(0xFF272D4A),
    outline = Color(0xFF4C5476),
    outlineVariant = Color(0xFF2A3052),
    error = Color(0xFFFF7B83),
)

val LocalDark = staticCompositionLocalOf { false }

/** Meaning-carrying colours, tuned per theme and for the indigo band. */
object Palette {
    @Composable fun gain(): Color = if (LocalDark.current) Color(0xFF4ADE80) else Color(0xFF0A7F45)
    @Composable fun loss(): Color = if (LocalDark.current) Color(0xFFFF8A8A) else Color(0xFFC0303A)
    @Composable fun today(): Color = MaterialTheme.colorScheme.secondary
    @Composable fun muted(): Color = MaterialTheme.colorScheme.onSurfaceVariant

    // On the indigo band
    val bandGain = Color(0xFF7CF0B0)
    val bandLoss = Color(0xFFFFA3A8)
    val bandToday = Color(0xFFFFC65C)
    val bandMuted = Color(0xFFC3CAF0)
}

private fun typography(): Typography {
    val b = Typography()
    fun TextStyle.p(size: Int, line: Int, w: FontWeight = FontWeight.Normal, fam: FontFamily = Plex) =
        copy(fontFamily = fam, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = 0.sp)
    return b.copy(
        displaySmall = b.displaySmall.p(44, 48, FontWeight.Bold, PlexCond),
        headlineLarge = b.headlineLarge.p(34, 38, FontWeight.Bold, PlexCond),
        headlineMedium = b.headlineMedium.p(28, 32, FontWeight.Bold, PlexCond),
        headlineSmall = b.headlineSmall.p(24, 28, FontWeight.Bold, PlexCond),
        titleLarge = b.titleLarge.p(21, 26, FontWeight.SemiBold, PlexCond),
        titleMedium = b.titleMedium.p(19, 24, FontWeight.SemiBold, PlexCond),
        titleSmall = b.titleSmall.p(16, 21, FontWeight.SemiBold),
        bodyLarge = b.bodyLarge.p(17, 25),
        bodyMedium = b.bodyMedium.p(15, 22),
        bodySmall = b.bodySmall.p(13, 18),
        labelLarge = b.labelLarge.p(15, 20, FontWeight.SemiBold),
        labelMedium = b.labelMedium.p(13, 17, FontWeight.Medium),
        labelSmall = b.labelSmall.p(12, 16, FontWeight.Medium),
    )
}

private val AppTypography = typography()

@Composable
fun IpoTheme(content: @Composable () -> Unit) {
    val mode by Prefs.theme.collectAsState()
    val dark = when (mode) {
        "dark" -> true
        "system" -> isSystemInDarkTheme()
        else -> false
    }
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, content = content)
    }
}
