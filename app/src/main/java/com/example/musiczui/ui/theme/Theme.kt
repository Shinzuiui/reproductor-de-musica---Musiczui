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

/** Efectos visuales animados alrededor de la carátula mientras suena la música. */
enum class ArtworkEffect(
    val id: String,
    val label: String,
    val subtitle: String
) {
    NONE("NONE", "Sin efecto", "Carátula limpia"),
    AURA("AURA", "Olas fluidas", "Capas traslúcidas estilo Huawei Music"),
    CLOUDS("CLOUDS", "Nubes suaves", "Olas onduladas en movimiento por el borde"),
    PARTICLES("PARTICLES", "Partículas", "Destellos saliendo desde el centro"),
    PULSES("PULSES", "Aura pulsante", "Brillo y ondas que laten con la música");

    companion object {
        fun fromId(id: String?): ArtworkEffect = when (id) {
            "RADIAL_BARS" -> CLOUDS
            "ORBIT_LINES" -> PULSES
            else -> entries.firstOrNull { it.id == id } ?: AURA
        }
    }
}

@Immutable
data class SpatialArtworkEffectConfig(
    val effect: ArtworkEffect = ArtworkEffect.AURA,
    val onSelectEffect: (ArtworkEffect) -> Unit = {}
)

val LocalSpatialArtworkEffectConfig = compositionLocalOf {
    SpatialArtworkEffectConfig()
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
