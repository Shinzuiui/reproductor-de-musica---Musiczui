package com.example.musiczui.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.theme.SpatialBorderActive
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassActive
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Cápsula interactiva de vidrio (filtros, categorías, presets, acciones secundarias).
 */
@Composable
fun SpatialPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    accentColor: Color = SpatialFrostWhite
) {
    val contentColor = when {
        !enabled -> SpatialTextMuted.copy(alpha = 0.5f)
        selected && accentColor == SpatialFrostWhite -> SpatialObsidian
        selected -> accentColor
        else -> SpatialTextSecondary
    }
    val fillBrush = when {
        !enabled -> Brush.horizontalGradient(
            listOf(SpatialGlassSurface.copy(alpha = 0.04f), SpatialGlassSurface.copy(alpha = 0.04f))
        )
        selected && accentColor == SpatialFrostWhite -> Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.84f))
        )
        selected -> Brush.horizontalGradient(
            listOf(accentColor.copy(alpha = 0.24f), accentColor.copy(alpha = 0.14f))
        )
        else -> Brush.horizontalGradient(
            listOf(SpatialGlassSurface, SpatialGlassSurface.copy(alpha = 0.05f))
        )
    }
    val borderBrush = if (selected) {
        Brush.linearGradient(listOf(accentColor.copy(alpha = 0.7f), accentColor.copy(alpha = 0.25f)))
    } else {
        Brush.linearGradient(listOf(SpatialBorderSubtle, SpatialBorderFaint))
    }

    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(fillBrush)
            .border(1.dp, borderBrush, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Botón de acción luminoso (blanco esmerilado visionOS) o secundario de vidrio.
 */
@Composable
fun SpatialActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    enabled: Boolean = true
) {
    val bgBrush = when {
        !enabled -> Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.05f))
        )
        primary -> Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.86f))
        )
        else -> Brush.horizontalGradient(
            listOf(SpatialGlassSurfaceRaised, SpatialGlassSurface)
        )
    }
    val fgColor = when {
        !enabled -> SpatialTextMuted
        primary -> SpatialObsidian
        else -> SpatialTextPrimary
    }
    val borderColor = if (primary && enabled) SpatialBorderActive else SpatialBorderSubtle

    Row(
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.dp, borderColor, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Botón circular de cristal translúcido para cabeceras y docks de herramientas.
 */
@Composable
fun SpatialGlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    selected: Boolean = false,
    enabled: Boolean = true,
    tint: Color = if (selected) SpatialFrostWhite else SpatialTextSecondary,
    containerColor: Color = if (selected) SpatialGlassActive else SpatialGlassSurfaceRaised
) {
    SpatialGlassSurface(
        modifier = modifier.size(size),
        shape = CircleShape,
        containerColor = containerColor,
        selected = selected,
        enabled = enabled,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else SpatialTextMuted,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Cabecera espacial inspirada en Original 1X (eyebrow + título grande + subtítulo + acciones circulares).
 */
@Composable
fun SpatialSectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = SpatialTextMuted
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = SpatialTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SpatialTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

@Composable
fun SpatialRightScrollbar(
    listState: LazyListState,
    itemCount: Int,
    modifier: Modifier = Modifier
) {
    if (itemCount < 6) return
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thumbSizeDp = 52.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val scrollFraction by remember(listState, itemCount) {
        derivedStateOf {
            if (itemCount <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (itemCount - 1).toFloat()).coerceIn(0f, 1f)
        }
    }
    val activeFraction = if (isDragging) dragFraction else scrollFraction

    Box(
        modifier = modifier
            .width(24.dp)
            .fillMaxHeight()
            .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(itemCount) {
                detectTapGestures { offset ->
                    val frac = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                    dragFraction = frac
                    val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                    coroutineScope.launch { listState.scrollToItem(idx) }
                }
            }
            .pointerInput(itemCount) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val frac = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        coroutineScope.launch { listState.scrollToItem(idx) }
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.y / trackHeightPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        coroutineScope.launch { listState.scrollToItem(idx) }
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(3.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
        )
        val maxOffsetPx = (trackHeightPx - thumbSizePx).coerceAtLeast(0f)
        val thumbOffsetY = (activeFraction * maxOffsetPx).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                .align(Alignment.TopCenter)
                .width(if (isDragging) 10.dp else 6.dp)
                .height(thumbSizeDp)
                .clip(CircleShape)
                .background(if (isDragging) SpatialFrostWhite else Color.White.copy(alpha = 0.55f))
        )
    }
}

@Composable
fun SpatialScrollToTopButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.85f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f),
        modifier = modifier
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .size(44.dp)
                .shadow(14.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.7f)),
            shape = CircleShape,
            color = SpatialFrostWhite
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "Subir al inicio",
                    tint = SpatialObsidian,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
