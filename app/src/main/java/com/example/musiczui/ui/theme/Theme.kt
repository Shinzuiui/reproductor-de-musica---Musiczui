package com.example.musiczui.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalSpatialStyle = compositionLocalOf {
    resolveSpatialStyle(SpatialThemeMode.DYNAMIC_ARTWORK)
}

@Immutable
data class SpatialWaveformConfig(
    val zoomLevel: Float = 1f,
    val onSelectZoomLevel: (Float) -> Unit = {}
)

val LocalSpatialWaveformConfig = compositionLocalOf {
    SpatialWaveformConfig()
}

private val SpatialDarkColorScheme = darkColorScheme(
    primary = SpatialFrostWhite,
    onPrimary = SpatialObsidian,
    primaryContainer = SpatialGlassActive,
    onPrimaryContainer = SpatialFrostWhite,
    secondary = SpatialRose,
    onSecondary = SpatialFrostWhite,
    secondaryContainer = SpatialRoseContainer,
    onSecondaryContainer = SpatialRoseSoft,
    tertiary = SpatialIce,
    onTertiary = SpatialObsidian,
    tertiaryContainer = SpatialIceContainer,
    onTertiaryContainer = SpatialIce,
    error = SpatialDanger,
    onError = SpatialFrostWhite,
    errorContainer = SpatialDangerContainer,
    onErrorContainer = Color(0xFFFFB4BC),
    background = SpatialObsidian,
    onBackground = SpatialTextPrimary,
    surface = SpatialCanvasDark,
    onSurface = SpatialTextPrimary,
    surfaceVariant = Color(0xFF1D202C),
    onSurfaceVariant = SpatialTextSecondary,
    outline = SpatialBorderSubtle,
    outlineVariant = SpatialBorderFaint
)

@Composable
fun MusiczuiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SpatialDarkColorScheme,
        typography = Typography,
        content = content
    )
}
