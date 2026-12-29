package com.example.musiczui.ui.theme

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb

private fun Color.vividBoost(): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(this.toArgb(), hsv)
    if (hsv[1] > 0.05f) {
        hsv[1] = (hsv[1] * 1.08f).coerceIn(0.42f, 0.82f)
    }
    hsv[2] = (hsv[2] * 1.03f).coerceIn(0.42f, 0.80f)
    return Color(AndroidColor.HSVToColor(hsv))
}

// Spatial UI (visionOS Frosted Glass) Palette
val SpatialObsidian = Color(0xFF0A0B10)
val SpatialCanvasDark = Color(0xFF12141C)
val SpatialGlassSurface = Color(0x18FFFFFF)       // ~9.5% white frost over ambient canvas
val SpatialGlassSurfaceRaised = Color(0x24FFFFFF) // ~14% white frost
val SpatialGlassActive = Color(0x32FFFFFF)        // ~20% active frosted highlight
val SpatialGlassDock = Color(0xF511131B)          // ~96% smoked obsidian glass for floating docks & mini-player
val SpatialGlassSheet = Color(0xEC12141C)         // ~92.5% smoked glass for sheets & dialogs
val SpatialGlassRecessed = Color(0x4A000000)      // Recessed input/search capsule fill

// Specular Rim Borders (top-left light catch -> subtle bottom fade)
val SpatialBorderLight = Color(0x52FFFFFF)        // ~32% specular top rim
val SpatialBorderSubtle = Color(0x28FFFFFF)       // ~16% uniform hairline
val SpatialBorderFaint = Color(0x14FFFFFF)        // ~8% bottom rim
val SpatialBorderActive = Color(0x78FFFFFF)       // ~47% selected rim

// Typography & Ink
val SpatialFrostWhite = Color(0xFFFFFFFF)
val SpatialTextPrimary = Color(0xFFF8FAFC)
val SpatialTextSecondary = Color(0xC2F8FAFC)      // ~76%
val SpatialTextMuted = Color(0x82F8FAFC)          // ~51%

// Refined Accents
val SpatialRose = Color(0xFFFF375F)
val SpatialRoseSoft = Color(0xFFFF6482)
val SpatialRoseContainer = Color(0x33FF375F)

val SpatialIce = Color(0xFFB8E1FF)
val SpatialIceContainer = Color(0x2994D2FF)

val SpatialAmber = Color(0xFFFFBD6B)
val SpatialAmberContainer = Color(0x2EFFBD6B)

val SpatialDanger = Color(0xFFFF6978)
val SpatialDangerContainer = Color(0x33FF4D63)

enum class SpatialThemeMode(
    val id: String,
    val label: String,
    val subtitle: String,
    val topColor: Color,
    val midColor: Color,
    val bottomColor: Color,
    val accentColor: Color
) {
    DYNAMIC_ARTWORK(
        id = "DYNAMIC_ARTWORK",
        label = "Carátula viva",
        subtitle = "Se funde con la portada actual",
        topColor = Color(0xFF28355E),
        midColor = Color(0xFF1A203A),
        bottomColor = Color(0xFF0E111C),
        accentColor = Color(0xFFB8E1FF)
    ),
    AURORA_BLUE(
        id = "AURORA_BLUE",
        label = "Aurora Azul",
        subtitle = "Degradado oceánico y cristal ártico",
        topColor = Color(0xFF114478),
        midColor = Color(0xFF10284D),
        bottomColor = Color(0xFF091224),
        accentColor = Color(0xFF8BE2FF)
    ),
    VIOLET_NEBULA(
        id = "VIOLET_NEBULA",
        label = "Nebulosa Violeta",
        subtitle = "Púrpura espacial e índigo profundo",
        topColor = Color(0xFF4F2082),
        midColor = Color(0xFF2A154A),
        bottomColor = Color(0xFF120B21),
        accentColor = Color(0xFFD8B4FE)
    ),
    SUNSET_AMBER(
        id = "SUNSET_AMBER",
        label = "Ámbar Cálido",
        subtitle = "Tonos madera y coral estilo visionOS",
        topColor = Color(0xFF6B2D1A),
        midColor = Color(0xFF3A1A14),
        bottomColor = Color(0xFF160D0B),
        accentColor = Color(0xFFFFC178)
    ),
    EMERALD_MIST(
        id = "EMERALD_MIST",
        label = "Esmeralda",
        subtitle = "Bruma verde jade y turquesa oscuro",
        topColor = Color(0xFF0E5346),
        midColor = Color(0xFF0C2E2B),
        bottomColor = Color(0xFF081615),
        accentColor = Color(0xFF7BEAC6)
    ),
    OBSIDIAN_GLASS(
        id = "OBSIDIAN_GLASS",
        label = "Obsidiana",
        subtitle = "Gris grafito sobrio y minimalista",
        topColor = Color(0xFF292E40),
        midColor = Color(0xFF181B26),
        bottomColor = Color(0xFF0C0E14),
        accentColor = Color(0xFFFFFFFF)
    );

    companion object {
        fun fromId(id: String?): SpatialThemeMode =
            entries.firstOrNull { it.id == id } ?: DYNAMIC_ARTWORK
    }
}

@Immutable
data class SpatialResolvedStyle(
    val mode: SpatialThemeMode,
    val topGlow: Color,
    val midGlow: Color,
    val bottomBase: Color,
    val accentColor: Color,
    val menuSurfaceColor: Color,
    val menuBorderColor: Color,
    val dockSurfaceColor: Color,
    val usesArtworkBlend: Boolean
)

fun resolveSpatialStyle(
    mode: SpatialThemeMode,
    artworkPrimary: Color? = null,
    artworkSecondary: Color? = null
): SpatialResolvedStyle {
    return if (mode == SpatialThemeMode.DYNAMIC_ARTWORK && artworkPrimary != null) {
        val vividPrimary = artworkPrimary.vividBoost()
        val vividSecondary = (artworkSecondary ?: lerp(vividPrimary, Color(0xFF283058), 0.30f)).vividBoost()
        val primaryGlow = lerp(vividPrimary, Color.White, 0.06f)
        val midTone = lerp(vividSecondary, Color(0xFF0E1019), 0.30f)
        val bottomTone = lerp(vividPrimary, Color(0xFF090A10), 0.62f)
        val accent = lerp(vividSecondary, Color.White, 0.50f)
        val menuBase = lerp(primaryGlow, Color(0xFF10121B), 0.68f).copy(alpha = 0.95f)
        val dockBase = lerp(primaryGlow, Color(0xFF0D0F16), 0.80f).copy(alpha = 0.96f)
        SpatialResolvedStyle(
            mode = mode,
            topGlow = primaryGlow,
            midGlow = midTone,
            bottomBase = bottomTone,
            accentColor = accent,
            menuSurfaceColor = menuBase,
            menuBorderColor = accent.copy(alpha = 0.36f),
            dockSurfaceColor = dockBase,
            usesArtworkBlend = true
        )
    } else {
        val top = mode.topColor
        val mid = mode.midColor
        val bottom = mode.bottomColor
        val accent = mode.accentColor
        SpatialResolvedStyle(
            mode = mode,
            topGlow = top,
            midGlow = mid,
            bottomBase = bottom,
            accentColor = accent,
            menuSurfaceColor = lerp(mid, Color(0xFF11131B), 0.38f).copy(alpha = 0.95f),
            menuBorderColor = accent.copy(alpha = 0.34f),
            dockSurfaceColor = lerp(mid, Color(0xFF0D0F16), 0.68f).copy(alpha = 0.96f),
            usesArtworkBlend = mode == SpatialThemeMode.DYNAMIC_ARTWORK
        )
    }
}
