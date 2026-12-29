package com.example.musiczui.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised

/**
 * Contenedor de vidrio esmerilado espacial con reflejo especular superior y presión táctil física.
 */
@Composable
fun SpatialGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = SpatialGlassSurface,
    selected: Boolean = false,
    accentColor: Color = SpatialFrostWhite,
    borderWidth: Dp = 1.dp,
    elevationShadow: Dp = 0.dp,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (onClick != null && isPressed && enabled) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glassPressScale"
    )

    val topTint = if (selected) {
        accentColor.copy(alpha = 0.20f)
    } else {
        containerColor.copy(alpha = (containerColor.alpha + 0.04f).coerceAtMost(1f))
    }
    val bottomTint = if (selected) {
        accentColor.copy(alpha = 0.09f)
    } else {
        containerColor
    }

    val rimBrush = if (selected) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.55f),
                SpatialBorderSubtle,
                accentColor.copy(alpha = 0.22f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                SpatialBorderLight,
                SpatialBorderFaint,
                SpatialBorderSubtle
            )
        )
    }

    Box(
        modifier = modifier
            .scale(pressScale)
            .then(
                if (elevationShadow > 0.dp) {
                    Modifier.shadow(
                        elevation = elevationShadow,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = 0.65f),
                        spotColor = Color.Black.copy(alpha = 0.65f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(colors = listOf(topTint, bottomTint))
            )
            .border(
                width = borderWidth,
                brush = rimBrush,
                shape = shape
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        enabled = enabled,
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        content = content
    )
}

fun Modifier.spatialOuterGlow(
    enabled: Boolean,
    color: Color,
    cornerRadius: Dp = 18.dp,
    spread: Dp = 3.dp
): Modifier = if (!enabled) this else this.drawBehind {
    val radiusPx = cornerRadius.toPx()
    val innerPath = Path().apply {
        addRoundRect(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        )
    }
    clipPath(innerPath, clipOp = ClipOp.Difference) {
        val outerPad = spread.toPx()
        val innerPad = outerPad * 0.48f
        drawRoundRect(
            color = color.copy(alpha = 0.22f),
            topLeft = Offset(-outerPad, -outerPad),
            size = Size(size.width + outerPad * 2f, size.height + outerPad * 2f),
            cornerRadius = CornerRadius(radiusPx + outerPad, radiusPx + outerPad)
        )
        drawRoundRect(
            color = color.copy(alpha = 0.48f),
            topLeft = Offset(-innerPad, -innerPad),
            size = Size(size.width + innerPad * 2f, size.height + innerPad * 2f),
            cornerRadius = CornerRadius(radiusPx + innerPad, radiusPx + innerPad)
        )
    }
}

/**
 * Contenedor estándar para tarjetas de vidrio en ajustes / DSP Studio / diálogos.
 */
@Composable
fun SpatialPanelCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    SpatialGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        containerColor = SpatialGlassSurfaceRaised
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}
