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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ipopulse.app.R
import com.ipopulse.app.data.Prefs

/*
 * Direction (unslop by @heydamir, CC BY 4.0):
 *  Product   Tracks Indian IPOs and checks allotment across a family's PAN cards
 *  Character precise, calm, ledger-like
 *  World     bank passbook and exchange bid book: ink neutrals, one cobalt accent
 *  Moments   the Today card's date stamp; the GMP figure and its trend line
 *  Signature a small status dot before every status line
 */

// IBM Plex Sans for the interface; Plex Sans Condensed as the partner for names and figures.
val Plex = FontFamily(
    Font(R.font.plex_400, FontWeight.Normal),
    Font(R.font.plex_500, FontWeight.Medium),
    Font(R.font.plex_600, FontWeight.SemiBold),
)
val PlexCond = FontFamily(
    Font(R.font.plexcond_500, FontWeight.Medium),
    Font(R.font.plexcond_600, FontWeight.SemiBold),
)

/** Tabular figures so prices and percentages line up. */
val Figures = TextStyle(fontFamily = PlexCond, fontFeatureSettings = "tnum")

// "Ink" neutral ramp + one cobalt accent.
private val Light = lightColorScheme(
    primary = Color(0xFF2346C9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFECEFF4),
    onPrimaryContainer = Color(0xFF111827),
    secondary = Color(0xFF4B5565),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECEFF4),
    onSecondaryContainer = Color(0xFF111827),
    background = Color(0xFFF5F7FA),
    onBackground = Color(0xFF111827),
    surface = Color.White,
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFECEFF4),
    onSurfaceVariant = Color(0xFF4B5565),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF5F7FA),
    surfaceContainerHighest = Color(0xFFECEFF4),
    outline = Color(0xFFD6DAE2),
    outlineVariant = Color(0xFFE7E8EB),
    error = Color(0xFFDC2626),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8EA2FF),
    onPrimary = Color(0xFF0B0D14),
    primaryContainer = Color(0xFF1A1E28),
    onPrimaryContainer = Color(0xFFEEF0F5),
    secondary = Color(0xFFA3A9B8),
    onSecondary = Color(0xFF0B0D14),
    secondaryContainer = Color(0xFF1A1E28),
    onSecondaryContainer = Color(0xFFEEF0F5),
    background = Color(0xFF0B0D14),
    onBackground = Color(0xFFEEF0F5),
    surface = Color(0xFF11141C),
    onSurface = Color(0xFFEEF0F5),
    surfaceVariant = Color(0xFF1A1E28),
    onSurfaceVariant = Color(0xFFA3A9B8),
    surfaceContainerLowest = Color(0xFF07080D),
    surfaceContainerLow = Color(0xFF11141C),
    surfaceContainer = Color(0xFF11141C),
    surfaceContainerHigh = Color(0xFF1A1E28),
    surfaceContainerHighest = Color(0xFF1A1E28),
    outline = Color(0xFF2C3242),
    outlineVariant = Color(0xFF1F2430),
    error = Color(0xFFE5484D),
)

val LocalDark = staticCompositionLocalOf { false }

/** Semantic and text-role colours. Semantic colours are muted and used sparingly. */
object Palette {
    @Composable fun gain(): Color = if (LocalDark.current) Color(0xFF4CC38A) else Color(0xFF16A34A)
    @Composable fun loss(): Color = if (LocalDark.current) Color(0xFFE5484D) else Color(0xFFDC2626)
    @Composable fun today(): Color = if (LocalDark.current) Color(0xFFE8B44A) else Color(0xFFB45309)
    @Composable fun secondary(): Color = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun muted(): Color = if (LocalDark.current) Color(0xFF7A8296) else Color(0xFF6B7487)
    @Composable fun idle(): Color = if (LocalDark.current) Color(0xFF4A5164) else Color(0xFFB8BFCC)
    @Composable fun hairline(): Color = MaterialTheme.colorScheme.outlineVariant
    @Composable fun raised(): Color = MaterialTheme.colorScheme.surfaceVariant
}

private fun typography(): Typography {
    val b = Typography()
    fun TextStyle.p(size: Int, line: Int, w: FontWeight = FontWeight.Normal, fam: FontFamily = Plex, track: Double = 0.0) =
        copy(fontFamily = fam, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = track.em)
    return b.copy(
        displaySmall = b.displaySmall.p(44, 48, FontWeight.Medium, PlexCond, -0.02),
        headlineLarge = b.headlineLarge.p(36, 40, FontWeight.Medium, PlexCond),
        headlineMedium = b.headlineMedium.p(30, 36, FontWeight.Medium, PlexCond),
        headlineSmall = b.headlineSmall.p(28, 32, FontWeight.Medium),
        titleLarge = b.titleLarge.p(22, 28, FontWeight.Medium, PlexCond),
        titleMedium = b.titleMedium.p(18, 24, FontWeight.Medium, PlexCond),
        titleSmall = b.titleSmall.p(15, 20, FontWeight.Medium),
        bodyLarge = b.bodyLarge.p(16, 24),
        bodyMedium = b.bodyMedium.p(15, 22),
        bodySmall = b.bodySmall.p(13, 20),
        labelLarge = b.labelLarge.p(15, 20, FontWeight.Medium),
        labelMedium = b.labelMedium.p(13, 16),
        labelSmall = b.labelSmall.p(12, 16),
    )
}

private val AppTypography = typography()

fun isDarkMode(mode: String, systemDark: Boolean): Boolean = when (mode) {
    "dark" -> true
    "system" -> systemDark
    else -> false
}

@Composable
fun IpoTheme(content: @Composable () -> Unit) {
    val mode by Prefs.theme.collectAsState()
    val dark = isDarkMode(mode, isSystemInDarkTheme())
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = AppTypography, content = content)
    }
}
