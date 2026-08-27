package com.waylens.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val WayLensDarkColorScheme = darkColorScheme(
    primary = WayLensPurple,
    onPrimary = TextPrimary,
    primaryContainer = WayLensPurpleDark,
    onPrimaryContainer = WayLensPurpleLight,

    secondary = WayLensCyan,
    onSecondary = BackgroundDeep,
    secondaryContainer = WayLensCyanDark,
    onSecondaryContainer = TextPrimary,

    tertiary = WayLensGold,
    onTertiary = BackgroundDeep,

    background = BackgroundDeep,
    onBackground = TextPrimary,

    surface = BackgroundMid,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = TextSecondary,

    error = WayLensRed,
    onError = Color.White,
    errorContainer = Color(0xFF3D0000),
    onErrorContainer = WayLensRed,

    outline = OutlineColor,
    outlineVariant = Color(0xFF2A2A4A),

    inverseSurface = TextPrimary,
    inverseOnSurface = BackgroundDeep,
    inversePrimary = WayLensPurpleDark
)

@Composable
fun WayLensTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = WayLensDarkColorScheme,
        typography = WayLensTypography,
        content = content
    )
}
