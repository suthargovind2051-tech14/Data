package com.ipopulse.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Dark = darkColorScheme(
    primary = Color(0xFF8AA4FF),
    onPrimary = Color(0xFF0B1020),
    primaryContainer = Color(0xFF26346B),
    onPrimaryContainer = Color(0xFFDDE3FF),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF04120C),
    background = Color(0xFF0B0F17),
    onBackground = Color(0xFFE6E9F0),
    surface = Color(0xFF0B0F17),
    onSurface = Color(0xFFE6E9F0),
    surfaceVariant = Color(0xFF1A2130),
    onSurfaceVariant = Color(0xFF9AA4B8),
    surfaceContainerLowest = Color(0xFF080B12),
    surfaceContainerLow = Color(0xFF10151F),
    surfaceContainer = Color(0xFF141A26),
    surfaceContainerHigh = Color(0xFF1A2130),
    surfaceContainerHighest = Color(0xFF212A3B),
    outline = Color(0xFF3A4558),
    outlineVariant = Color(0xFF242D3E),
)

private val Light = lightColorScheme(
    primary = Color(0xFF3355D6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3FF),
    onPrimaryContainer = Color(0xFF0B1A55),
    secondary = Color(0xFF0E9F6E),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFF6F7FB),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE8EBF3),
    onSurfaceVariant = Color(0xFF5B6476),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFCFE),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0F2F8),
    surfaceContainerHighest = Color(0xFFE8EBF3),
    outline = Color(0xFFC3C9D6),
    outlineVariant = Color(0xFFE3E6EE),
)

object Palette {
    val Up = Color(0xFF22C55E)
    val Down = Color(0xFFEF4444)
    val Warn = Color(0xFFF59E0B)
    val Info = Color(0xFF3B82F6)
    val Purple = Color(0xFFA855F7)
}

@Composable
fun IpoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Typography(),
        content = content,
    )
}
