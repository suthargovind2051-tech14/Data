package app.cricfy.ui

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import app.cricfy.R

/** Section 10.2. Every text and background pair here reaches 4.5:1. */
@Immutable data class Palette(
    val dark: Boolean, val bg: Color, val surface: Color, val raised: Color, val line: Color, val ink: Color, val ink2: Color, val primary: Color, val onPrimary: Color, val accent: Color,
    val yes: Color, val onYes: Color, val yesSoft: Color, val no: Color, val onNo: Color, val noSoft: Color, val wait: Color, val waitSoft: Color, val turf: Color, val turfDark: Color,
)
private fun c(v: Long) = Color(0xFF000000 or v)
val LightPalette = Palette(false, c(0xF3F6FC), c(0xFFFFFF), c(0xE8EDF8), c(0xD5DCEC), c(0x0B1437), c(0x4A5578), c(0x1D3FD8), c(0xFFFFFF), c(0xC2410C),
    c(0x0B7A3E), c(0xFFFFFF), c(0xDDF5E6), c(0xC42B2B), c(0xFFFFFF), c(0xFCE4E2), c(0x8A5A00), c(0xFFF0CC), c(0x1F7A45), c(0x1A6A3B))
val DarkPalette = Palette(true, c(0x080E24), c(0x111A3A), c(0x1B2650), c(0x2B3766), c(0xF2F5FF), c(0xA9B4D6), c(0x8DA2FF), c(0x0A1235), c(0xFF9A52),
    c(0x4ADE8B), c(0x06230F), c(0x0F3A2A), c(0xFF8A80), c(0x2B0705), c(0x45181C), c(0xFFC94D), c(0x3D3010), c(0x17603A), c(0x124D2E))

val LocalPalette = staticCompositionLocalOf { LightPalette }
val pal: Palette @Composable get() = LocalPalette.current

/** True when the phone is set to remove animations. */
val LocalStill = compositionLocalOf { false }

val Archivo = FontFamily(Font(R.font.archivo_regular, FontWeight.Normal), Font(R.font.archivo_medium, FontWeight.Medium), Font(R.font.archivo_bold, FontWeight.Bold))
val ArchivoWide = FontFamily(Font(R.font.archivo_wide, FontWeight.ExtraBold))

object Type {
    private const val TNUM = "tnum"
    val amount = TextStyle(fontFamily = ArchivoWide, fontWeight = FontWeight.ExtraBold, fontSize = 44.sp, lineHeight = 48.sp, fontFeatureSettings = TNUM)
    val title = TextStyle(fontFamily = ArchivoWide, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 34.sp, lineBreak = LineBreak.Heading, fontFeatureSettings = TNUM)
    val heading = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, lineBreak = LineBreak.Heading, fontFeatureSettings = TNUM)
    val body = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, fontFeatureSettings = TNUM)
    val strong = body.copy(fontWeight = FontWeight.Bold)
    val button = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp, fontFeatureSettings = TNUM)
    val small = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = TNUM)
}

private fun scheme(p: Palette): ColorScheme = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = p.primary, onPrimary = p.onPrimary, background = p.bg, onBackground = p.ink, surface = p.surface, onSurface = p.ink, surfaceVariant = p.raised, onSurfaceVariant = p.ink2,
    outline = p.line, outlineVariant = p.line, error = p.no, onError = p.onNo, secondaryContainer = p.raised, onSecondaryContainer = p.ink, primaryContainer = p.raised, onPrimaryContainer = p.ink,
    surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerHighest = p.raised, surfaceContainerLow = p.surface, surfaceContainerLowest = p.surface, scrim = Color(0xFF050918),
)

@Composable fun isDark(choice: String) = when (choice) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }

@Composable fun CricFyTheme(dark: Boolean, still: Boolean = animationsOff(), content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
    MaterialTheme(colorScheme = scheme(p)) {
        CompositionLocalProvider(LocalPalette provides p, LocalContentColor provides p.ink, LocalTextStyle provides Type.body, LocalStill provides still, content = content)
    }
}

@Composable fun animationsOff(): Boolean {
    val c = LocalContext.current
    return remember(c) { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
