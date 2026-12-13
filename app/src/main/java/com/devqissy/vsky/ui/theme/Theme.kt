package com.devqissy.vsky.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val VSkyGlassScheme = darkColorScheme(
    primary = SkyPrimary,
    onPrimary = Color(0xFF0B0E24),
    primaryContainer = Color(0xFF312E81).copy(alpha = 0.78f),
    onPrimaryContainer = LunarWhite,
    secondary = SkySecondary,
    onSecondary = Color(0xFF1B0D33),
    secondaryContainer = Color(0xFF44236B).copy(alpha = 0.74f),
    onSecondaryContainer = LunarWhite,
    tertiary = SunsetAccent,
    onTertiary = Color(0xFF281004),
    tertiaryContainer = Color(0xFF6B2D4B).copy(alpha = 0.72f),
    onTertiaryContainer = Color(0xFFFFF1E6),
    background = Color.Transparent,
    onBackground = SkyTextPrimary,
    surface = GlassFill,
    onSurface = SkyTextPrimary,
    surfaceVariant = GlassFillSoft,
    onSurfaceVariant = SkyTextSecondary,
    surfaceContainerLowest = Color(0xFF0A0D22).copy(alpha = 0.46f),
    surfaceContainerLow = Color(0xFF10132E).copy(alpha = 0.54f),
    surfaceContainer = Color(0xFF15193A).copy(alpha = 0.60f),
    surfaceContainerHigh = Color(0xFF1B2047).copy(alpha = 0.68f),
    surfaceContainerHighest = GlassDialogBg,
    inverseSurface = GlassDialogBg,
    inverseOnSurface = SkyTextPrimary,
    inversePrimary = SkyPrimary,
    outline = GlassRimLight,
    outlineVariant = GlassRimMid,
    error = SkyRed,
    onError = Color.White
)

@Composable
fun VSkyTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VSkyGlassScheme,
        typography = Typography,
        content = content
    )
}
