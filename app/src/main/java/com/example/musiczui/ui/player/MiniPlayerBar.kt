package com.example.musiczui.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.example.musiczui.util.cleanArtistDisplayName
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MiniPlayerBar(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    isCovered: Boolean = false,
    dominantColor: Color = SpatialFrostWhite,
    canSwipePrevious: Boolean = false,
    canSwipeNext: Boolean = true,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val style = LocalSpatialStyle.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val canPrevState by rememberUpdatedState(canSwipePrevious)
    val canNextState by rememberUpdatedState(canSwipeNext)
    val onPrevState by rememberUpdatedState(onPrevious)
    val onNextState by rememberUpdatedState(onNext)

    val dragOffsetX = remember(song.id) { Animatable(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(song.id) {
        dragOffsetX.snapTo(0f)
    }

    val latestCovered by rememberUpdatedState(isCovered)

    SpatialGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .shadow(
                elevation = 18.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = dominantColor.copy(alpha = 0.25f),
                spotColor = Color.Black.copy(alpha = 0.7f)
            ),
        shape = RoundedCornerShape(24.dp),
        containerColor = style.dockSurfaceColor,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(song.id) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val cur = dragOffsetX.value
                            val damped = when {
                                cur + dragAmount < 0f && !canNextState -> dragAmount * 0.20f
                                cur + dragAmount > 0f && !canPrevState -> dragAmount * 0.20f
                                else -> dragAmount
                            }
                            val nextVal = (cur + damped).coerceIn(-220f, 220f)
                            coroutineScope.launch {
                                dragOffsetX.snapTo(nextVal)
                            }
                        },
                        onDragEnd = {
                            val offset = dragOffsetX.value
                            val threshold = (barWidthPx * 0.18f).coerceAtMost(140f)
                            coroutineScope.launch {
                                when {
                                    offset < -threshold && canNextState -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        dragOffsetX.animateTo(-140f, tween(90))
                                        onNextState()
                                        delay(160L)
                                        dragOffsetX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium))
                                    }
                                    offset > threshold && canPrevState -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        dragOffsetX.animateTo(140f, tween(90))
                                        onPrevState()
                                        delay(160L)
                                        dragOffsetX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium))
                                    }
                                    else -> {
                                        dragOffsetX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium))
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            coroutineScope.launch {
                                dragOffsetX.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium))
                            }
                        }
                    )
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationX = dragOffsetX.value * 0.36f
                    }
                    .padding(start = 10.dp, end = 6.dp, top = 9.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Carátula cuadrada redondeada con borde sutil
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1C1F2B))
                        .border(1.dp, SpatialBorderSubtle, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = SpatialTextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    AsyncImage(
                        model = song.albumArtUri,
                        contentDescription = song.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = SpatialTextPrimary
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = cleanArtistDisplayName(song.artist).ifBlank { song.artist },
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier.size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoading) {
                            val infiniteTransition = rememberInfiniteTransition(label = "miniLoadingRing")
                            val rotation by infiniteTransition.animateFloat(
                                initialValue = 0f,
                                targetValue = 360f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(durationMillis = 850, easing = LinearEasing),
                                    repeatMode = RepeatMode.Restart
                                ),
                                label = "miniLoadingAngle"
                            )
                            val ringColor = style.accentColor
                            Canvas(modifier = Modifier.size(44.dp)) {
                                val strokePx = 2.2.dp.toPx()
                                val inset = strokePx / 2f
                                drawArc(
                                    color = ringColor.copy(alpha = 0.24f),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = Size(size.width - strokePx, size.height - strokePx),
                                    style = Stroke(width = strokePx)
                                )
                                drawArc(
                                    color = ringColor,
                                    startAngle = rotation,
                                    sweepAngle = 110f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = Size(size.width - strokePx, size.height - strokePx),
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                            }
                        }
                        IconButton(
                            onClick = onTogglePlay,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(SpatialGlassSurfaceRaised)
                                .border(1.dp, SpatialBorderSubtle, CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pausa" else "Play",
                                tint = SpatialFrostWhite,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Siguiente",
                            tint = SpatialTextSecondary,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
            }

            // Línea de progreso leída exclusivamente en fase Draw (0 recomposiciones del mini reproductor)
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(2.5.dp)
                    .drawBehind {
                        val radius = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.12f),
                            size = size,
                            cornerRadius = radius
                        )
                        if (!latestCovered) {
                            val dur = durationProvider()
                            val frac = if (dur > 0L) {
                                (positionProvider().toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            if (frac > 0f) {
                                drawRoundRect(
                                    color = SpatialFrostWhite.copy(alpha = 0.92f),
                                    size = Size(size.width * frac, size.height),
                                    cornerRadius = radius
                                )
                            }
                        }
                    }
            )
            Spacer(modifier = Modifier.height(3.dp))
        }
    }
}
