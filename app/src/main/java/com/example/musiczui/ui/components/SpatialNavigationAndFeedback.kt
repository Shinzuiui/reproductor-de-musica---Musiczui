package com.example.musiczui.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.util.SpatialToastManager
import kotlinx.coroutines.delay

val YouTubeBrandIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "YouTubeBrandIcon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.White),
            pathFillType = PathFillType.EvenOdd
        ) {
            // Contorno redondeado oficial de YouTube
            moveTo(21.58f, 7.19f)
            curveTo(21.35f, 6.32f, 20.68f, 5.65f, 19.81f, 5.42f)
            curveTo(18.25f, 5.0f, 12.0f, 5.0f, 12.0f, 5.0f)
            curveTo(12.0f, 5.0f, 5.75f, 5.0f, 4.19f, 5.42f)
            curveTo(3.32f, 5.65f, 2.65f, 6.32f, 2.42f, 7.19f)
            curveTo(2.0f, 8.75f, 2.0f, 12.0f, 2.0f, 12.0f)
            curveTo(2.0f, 12.0f, 2.0f, 15.25f, 2.42f, 16.81f)
            curveTo(2.65f, 17.68f, 3.32f, 18.35f, 4.19f, 18.58f)
            curveTo(5.75f, 19.0f, 12.0f, 19.0f, 12.0f, 19.0f)
            curveTo(12.0f, 19.0f, 18.25f, 19.0f, 19.81f, 18.58f)
            curveTo(20.68f, 18.35f, 21.35f, 17.68f, 21.58f, 16.81f)
            curveTo(22.0f, 15.25f, 22.0f, 12.0f, 22.0f, 12.0f)
            curveTo(22.0f, 12.0f, 22.0f, 8.75f, 21.58f, 7.19f)
            close()
            // Recorte del triángulo de reproducción central
            moveTo(10.0f, 15.0f)
            lineTo(15.2f, 12.0f)
            lineTo(10.0f, 9.0f)
            close()
        }
    }.build()
}

val SoundCloudBrandIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "SoundCloudBrandIcon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.White)) {
            // Nube derecha característica de SoundCloud
            moveTo(11.6f, 17.2f)
            lineTo(18.8f, 17.2f)
            curveTo(20.85f, 17.2f, 22.5f, 15.55f, 22.5f, 13.5f)
            curveTo(22.5f, 11.65f, 21.12f, 10.12f, 19.32f, 9.86f)
            curveTo(18.82f, 7.32f, 16.58f, 5.4f, 13.9f, 5.4f)
            curveTo(13.02f, 5.4f, 12.18f, 5.61f, 11.44f, 5.99f)
            curveTo(11.12f, 6.15f, 10.92f, 6.48f, 10.92f, 6.84f)
            lineTo(10.92f, 16.52f)
            curveTo(10.92f, 16.9f, 11.22f, 17.2f, 11.6f, 17.2f)
            close()
            // Barra 4 (más cercana a la nube)
            moveTo(8.55f, 7.9f)
            lineTo(9.35f, 7.9f)
            curveTo(9.65f, 7.9f, 9.9f, 8.15f, 9.9f, 8.45f)
            lineTo(9.9f, 16.65f)
            curveTo(9.9f, 16.95f, 9.65f, 17.2f, 9.35f, 17.2f)
            lineTo(8.55f, 17.2f)
            curveTo(8.25f, 17.2f, 8.0f, 16.95f, 8.0f, 16.65f)
            lineTo(8.0f, 8.45f)
            curveTo(8.0f, 8.15f, 8.25f, 7.9f, 8.55f, 7.9f)
            close()
            // Barra 3
            moveTo(5.95f, 9.9f)
            lineTo(6.75f, 9.9f)
            curveTo(7.05f, 9.9f, 7.3f, 10.15f, 7.3f, 10.45f)
            lineTo(7.3f, 16.65f)
            curveTo(7.3f, 16.95f, 7.05f, 17.2f, 6.75f, 17.2f)
            lineTo(5.95f, 17.2f)
            curveTo(5.65f, 17.2f, 5.4f, 16.95f, 5.4f, 16.65f)
            lineTo(5.4f, 10.45f)
            curveTo(5.4f, 10.15f, 5.65f, 9.9f, 5.95f, 9.9f)
            close()
            // Barra 2
            moveTo(3.45f, 11.4f)
            lineTo(4.15f, 11.4f)
            curveTo(4.45f, 11.4f, 4.7f, 11.65f, 4.7f, 11.95f)
            lineTo(4.7f, 16.65f)
            curveTo(4.7f, 16.95f, 4.45f, 17.2f, 4.15f, 17.2f)
            lineTo(3.45f, 17.2f)
            curveTo(3.15f, 17.2f, 2.9f, 16.95f, 2.9f, 16.65f)
            lineTo(2.9f, 11.95f)
            curveTo(2.9f, 11.65f, 3.15f, 11.4f, 3.45f, 11.4f)
            close()
            // Barra 1 (izquierda)
            moveTo(1.55f, 13.0f)
            lineTo(2.15f, 13.0f)
            curveTo(2.4f, 13.0f, 2.6f, 13.2f, 2.6f, 13.45f)
            lineTo(2.6f, 16.65f)
            curveTo(2.6f, 16.95f, 2.38f, 17.2f, 2.08f, 17.2f)
            lineTo(1.55f, 17.2f)
            curveTo(1.25f, 17.2f, 1.0f, 16.95f, 1.0f, 16.65f)
            lineTo(1.0f, 13.55f)
            curveTo(1.0f, 13.25f, 1.25f, 13.0f, 1.55f, 13.0f)
            close()
        }
    }.build()
}

@Immutable
data class SpatialNavItem(
    val index: Int,
    val label: String,
    val icon: ImageVector
)

/**
 * Cápsula flotante inferior de navegación minimalista (solo íconos).
 */
@Composable
fun SpatialBottomNavDock(
    items: List<SpatialNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val style = LocalSpatialStyle.current
    SpatialGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        shape = CircleShape,
        containerColor = style.dockSurfaceColor,
        elevationShadow = 20.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val isSelected = item.index == selectedIndex
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) SpatialFrostWhite else Color(0xB8F8FAFC),
                    animationSpec = tween(220),
                    label = "navFg"
                )
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                    animationSpec = tween(220),
                    label = "navBg"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(bgColor)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 1.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(SpatialBorderLight, SpatialBorderFaint)
                                    ),
                                    shape = CircleShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onSelect(item.index) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = fgColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SpatialToastHost(modifier: Modifier = Modifier) {
    val event by SpatialToastManager.events.collectAsState()
    val style = LocalSpatialStyle.current

    LaunchedEffect(event?.id) {
        val current = event ?: return@LaunchedEffect
        delay(current.durationMs)
        SpatialToastManager.dismiss(current.id)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 12.dp, start = 20.dp, end = 20.dp)
            .zIndex(50f),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = event != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 } + scaleIn(tween(220), initialScale = 0.94f),
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 2 } + scaleOut(tween(160), targetScale = 0.96f)
        ) {
            val active = event ?: return@AnimatedVisibility
            val borderAccent = if (active.isError) SpatialDanger else style.accentColor
            SpatialGlassSurface(
                shape = CircleShape,
                containerColor = style.menuSurfaceColor.copy(alpha = 0.94f),
                borderWidth = 0.dp,
                elevationShadow = 16.dp,
                onClick = { SpatialToastManager.dismiss(active.id) }
            ) {
                Row(
                    modifier = Modifier
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    borderAccent.copy(alpha = 0.16f),
                                    Color(0x140A0C12)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    borderAccent.copy(alpha = 0.55f),
                                    SpatialBorderSubtle
                                )
                            ),
                            shape = CircleShape
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(
                        imageVector = if (active.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Info,
                        contentDescription = null,
                        tint = borderAccent,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = active.message,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = SpatialTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!active.actionLabel.isNullOrBlank() && active.onAction != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(borderAccent.copy(alpha = 0.22f))
                                .border(1.dp, borderAccent.copy(alpha = 0.50f), CircleShape)
                                .clickable {
                                    SpatialToastManager.dismiss(active.id)
                                    active.onAction.invoke()
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = active.actionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = borderAccent,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
