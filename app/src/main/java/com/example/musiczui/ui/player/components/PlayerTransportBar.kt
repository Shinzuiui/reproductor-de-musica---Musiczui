package com.example.musiczui.ui.player.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.musiczui.model.WaveformData
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.LocalSpatialWaveformConfig
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialBorderActive
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.util.formatTimeMs
import kotlinx.coroutines.delay
import kotlin.math.abs

private class SmoothClockAnchor(
    var posMs: Long,
    var wallNs: Long
)

@Composable
fun PlayerTransportBar(
    songId: Long = 0L,
    realWaveform: WaveformData? = null,
    preferRealWaveformStyle: Boolean = false,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    speed: Float = 1f,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    audioLevelProvider: () -> Float = { 0f },
    showWaveform: Boolean = true,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PlayerProgressSection(
            songId = songId,
            realWaveform = realWaveform,
            preferRealWaveformStyle = preferRealWaveformStyle,
            isPlaying = isPlaying,
            positionProvider = positionProvider,
            durationProvider = durationProvider,
            speed = speed,
            audioLevelProvider = audioLevelProvider,
            showWaveform = showWaveform,
            onSeek = onSeek
        )

        Spacer(modifier = Modifier.height(8.dp))

        PlayerControlButtonsRow(
            isPlaying = isPlaying,
            isLoading = isLoading,
            isShuffleEnabled = isShuffleEnabled,
            repeatMode = repeatMode,
            onTogglePlay = onTogglePlay,
            onPrevious = onPrevious,
            onNext = onNext,
            onShuffleToggle = onShuffleToggle,
            onRepeatToggle = onRepeatToggle
        )
    }
}

@Composable
private fun PlayerProgressSection(
    songId: Long,
    realWaveform: WaveformData?,
    preferRealWaveformStyle: Boolean,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    speed: Float,
    audioLevelProvider: () -> Float,
    showWaveform: Boolean,
    onSeek: (Long) -> Unit
) {
    val style = LocalSpatialStyle.current
    val waveformConfig = LocalSpatialWaveformConfig.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    // Interpolación a 120 FPS solo cuando el waveform está visible con zoom/arrastre; ~30 FPS en vista fija
    val smoothPositionState = remember(songId) {
        mutableLongStateOf(Snapshot.withoutReadObservation { positionProvider() })
    }
    val smoothAnchor = remember(songId) {
        SmoothClockAnchor(smoothPositionState.longValue, System.nanoTime())
    }
    val latestSpeed by rememberUpdatedState(speed.coerceIn(0.25f, 4.0f))
    val positionProviderState by rememberUpdatedState(positionProvider)
    val durationProviderState by rememberUpdatedState(durationProvider)
    val latestIsScrubbing by rememberUpdatedState(isScrubbing)
    val latestZoomLevel by rememberUpdatedState(waveformConfig.zoomLevel)

    LaunchedEffect(songId, isPlaying) {
        snapshotFlow { positionProviderState() }.collect { currentPosition ->
            val nowNs = System.nanoTime()
            val curSmooth = smoothPositionState.longValue
            val drift = currentPosition - curSmooth
            if (!isPlaying || abs(drift) > 180L || currentPosition < curSmooth) {
                smoothPositionState.longValue = currentPosition
                smoothAnchor.posMs = currentPosition
            } else {
                smoothAnchor.posMs = curSmooth + (drift * 0.45f).toLong()
            }
            smoothAnchor.wallNs = nowNs
        }
    }

    LaunchedEffect(songId, isPlaying, showWaveform) {
        if (!isPlaying || !showWaveform) return@LaunchedEffect
        while (true) {
            delay(if (latestZoomLevel < 0.05f) 66L else 25L)
            withFrameMillis {
                if (!latestIsScrubbing) {
                    val elapsedMs = ((System.nanoTime() - smoothAnchor.wallNs).coerceAtLeast(0L)) / 1_000_000L
                    val predicted = smoothAnchor.posMs + (elapsedMs * latestSpeed).toLong()
                    val dur = durationProviderState()
                    smoothPositionState.longValue = if (dur > 0L) {
                        predicted.coerceIn(0L, dur)
                    } else {
                        predicted.coerceAtLeast(0L)
                    }
                }
            }
        }
    }

    if (showWaveform) {
        SoundCloudWaveformSeekBar(
            songId = songId,
            realWaveform = realWaveform,
            preferRealWaveformStyle = preferRealWaveformStyle,
            progressProvider = {
                val dur = durationProviderState()
                when {
                    isScrubbing -> scrubFraction
                    dur > 0L -> (smoothPositionState.longValue.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }
            },
            isPlaying = isPlaying,
            audioLevelProvider = audioLevelProvider,
            isScrubbing = isScrubbing,
            zoomLevel = waveformConfig.zoomLevel,
            onZoomLevelChange = waveformConfig.onSelectZoomLevel,
            accentColor = style.accentColor,
            onScrubStart = { isScrubbing = true },
            onScrubChange = { scrubFraction = it },
            onScrubEnd = {
                val dur = durationProviderState()
                if (dur > 0L) {
                    val seekMs = (scrubFraction * dur).toLong()
                    smoothPositionState.longValue = seekMs
                    smoothAnchor.posMs = seekMs
                    smoothAnchor.wallNs = System.nanoTime()
                    onSeek(seekMs)
                }
                isScrubbing = false
            },
            onScrubCancel = { isScrubbing = false },
            onTapSeek = { frac ->
                val dur = durationProviderState()
                if (dur > 0L) {
                    val seekMs = (frac * dur).toLong()
                    smoothPositionState.longValue = seekMs
                    smoothAnchor.posMs = seekMs
                    smoothAnchor.wallNs = System.nanoTime()
                    onSeek(seekMs)
                }
            }
        )
    } else {
        SpatialSlimProgressSlider(
            progressProvider = {
                val dur = durationProviderState()
                when {
                    isScrubbing -> scrubFraction
                    dur > 0L -> (positionProviderState().toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    else -> 0f
                }
            },
            accentColor = style.accentColor,
            isScrubbing = isScrubbing,
            onScrubStart = { isScrubbing = true },
            onScrubChange = { scrubFraction = it },
            onScrubEnd = {
                val dur = durationProviderState()
                if (dur > 0L) {
                    onSeek((scrubFraction * dur).toLong())
                }
                isScrubbing = false
            },
            onTapSeek = { frac ->
                val dur = durationProviderState()
                if (dur > 0L) {
                    onSeek((frac * dur).toLong())
                }
            }
        )
    }

    Spacer(modifier = Modifier.height(4.dp))

    PlayerTimeLabelsRow(
        isScrubbingProvider = { isScrubbing },
        scrubFractionProvider = { scrubFraction },
        positionProvider = positionProviderState,
        durationProvider = durationProviderState,
        accentColor = style.accentColor
    )
}

@Composable
private fun PlayerTimeLabelsRow(
    isScrubbingProvider: () -> Boolean,
    scrubFractionProvider: () -> Float,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    accentColor: Color
) {
    val isScrubbingState by rememberUpdatedState(isScrubbingProvider)
    val scrubFractionState by rememberUpdatedState(scrubFractionProvider)
    val positionState by rememberUpdatedState(positionProvider)
    val durationState by rememberUpdatedState(durationProvider)

    val isScrubbing by remember { derivedStateOf { isScrubbingState() } }
    val displaySecond by remember {
        derivedStateOf {
            val dur = durationState()
            val ms = if (isScrubbingState() && dur > 0L) {
                (scrubFractionState() * dur).toLong()
            } else {
                positionState()
            }
            ms / 1000L
        }
    }
    val totalSecond by remember {
        derivedStateOf { durationState() / 1000L }
    }
    val formattedCurrentTime = remember(displaySecond) {
        formatTimeMs(displaySecond * 1000L)
    }
    val formattedTotalDuration = remember(totalSecond) {
        formatTimeMs(totalSecond * 1000L)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = formattedCurrentTime,
            style = MonospaceNumbers,
            color = if (isScrubbing) accentColor else SpatialTextSecondary
        )
        Text(
            text = formattedTotalDuration,
            style = MonospaceNumbers,
            color = SpatialTextSecondary
        )
    }
}

@Composable
private fun PlayerControlButtonsRow(
    isPlaying: Boolean,
    isLoading: Boolean,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit
) {
    val style = LocalSpatialStyle.current

    // Controles de transporte espaciales
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpatialModeToggleButton(
            onClick = onShuffleToggle,
            icon = Icons.Rounded.Shuffle,
            contentDescription = "Modo aleatorio",
            active = isShuffleEnabled,
            accentColor = style.accentColor
        )

        IconButton(
            onClick = onPrevious,
            modifier = Modifier.size(52.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Anterior",
                tint = SpatialTextPrimary,
                modifier = Modifier.size(34.dp)
            )
        }

        // Botón hero luminoso Play/Pausa con aro giratorio de carga pegado al borde
        Box(
            modifier = Modifier.size(72.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                val infiniteTransition = rememberInfiniteTransition(label = "playLoadingRing")
                val rotation by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 850, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "playLoadingAngle"
                )
                val ringColor = style.accentColor
                Canvas(modifier = Modifier.size(72.dp)) {
                    val strokePx = 2.8.dp.toPx()
                    val inset = strokePx / 2f
                    drawArc(
                        color = ringColor.copy(alpha = 0.22f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        style = Stroke(width = strokePx)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(Color.Transparent, ringColor.copy(alpha = 0.65f), Color.White)
                        ),
                        startAngle = rotation,
                        sweepAngle = 115f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .shadow(
                        elevation = 20.dp,
                        shape = CircleShape,
                        ambientColor = style.accentColor.copy(alpha = 0.38f),
                        spotColor = Color.White.copy(alpha = 0.35f)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.White, Color(0xFFE7E9F0))
                        )
                    )
                    .border(1.dp, SpatialBorderActive, CircleShape)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                    tint = SpatialObsidian,
                    modifier = Modifier.size(35.dp)
                )
            }
        }

        IconButton(
            onClick = onNext,
            modifier = Modifier.size(52.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Siguiente",
                tint = SpatialTextPrimary,
                modifier = Modifier.size(34.dp)
            )
        }

        val isRepeatActive = repeatMode != Player.REPEAT_MODE_OFF
        val repeatIcon = if (repeatMode == Player.REPEAT_MODE_ONE) {
            Icons.Rounded.RepeatOne
        } else {
            Icons.Rounded.Repeat
        }

        SpatialModeToggleButton(
            onClick = onRepeatToggle,
            icon = repeatIcon,
            contentDescription = "Repetir",
            active = isRepeatActive,
            accentColor = style.accentColor
        )
    }

    Text(
        text = buildString {
            append(if (isShuffleEnabled) "Aleatorio" else "Secuencial")
            append(" • ")
            append(
                when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> "Repitiendo pista"
                    Player.REPEAT_MODE_ALL -> "Repitiendo cola"
                    else -> "Sin repetición"
                }
            )
        },
        style = MaterialTheme.typography.bodySmall,
        color = SpatialTextMuted,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun SpatialModeToggleButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val activeFillTop = lerp(accentColor, Color.White, 0.30f)
    val activeFillBottom = lerp(accentColor, Color.White, 0.08f)

    Box(
        modifier = modifier.size(42.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .then(
                    if (active) {
                        Modifier.shadow(
                            elevation = 10.dp,
                            shape = CircleShape,
                            ambientColor = accentColor.copy(alpha = 0.50f),
                            spotColor = accentColor.copy(alpha = 0.50f)
                        )
                    } else {
                        Modifier
                    }
                )
                .clip(CircleShape)
                .background(
                    if (active) {
                        Brush.verticalGradient(listOf(activeFillTop, activeFillBottom))
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.07f),
                                Color.White.copy(alpha = 0.04f)
                            )
                        )
                    }
                )
                .border(
                    width = 1.dp,
                    color = if (active) Color.White.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.12f),
                    shape = CircleShape
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) SpatialObsidian else SpatialTextMuted.copy(alpha = 0.62f),
                modifier = Modifier.size(20.dp)
            )
        }
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 8.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(activeFillTop)
            )
        }
    }
}
