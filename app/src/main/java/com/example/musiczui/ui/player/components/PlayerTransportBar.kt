package com.example.musiczui.ui.player.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.musiczui.model.WaveformData
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.LocalSpatialWaveformConfig
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialBorderActive
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.util.WAVEFORM_BAR_COUNT
import com.example.musiczui.util.formatTimeMs
import kotlin.math.PI
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private fun generateWaveformEnvelope(songId: Long, barCount: Int): FloatArray {
    var state = songId * 6364136223846793005L + 1442695040888963407L
    if (state == 0L) state = 0x5DEECE66DL
    val phaseA = ((state ushr 12) and 0xFFL) / 255f * (2f * PI.toFloat())
    val phaseB = ((state ushr 24) and 0xFFL) / 255f * (2f * PI.toFloat())

    return FloatArray(barCount) { idx ->
        state = state * 6364136223846793005L + 1442695040888963407L
        val norm = idx / (barCount - 1).coerceAtLeast(1).toFloat()
        // Contorno musical con entrada progresiva, secciones intensas y caída al final
        val introOutro = (sin(norm * PI).toFloat()).coerceIn(0.32f, 1.0f)
        val phrase = 0.55f + 0.30f * sin(norm * 6.5f + phaseA) + 0.15f * sin(norm * 15f + phaseB)
        val jitter = ((state ushr 33) and 0xFFFFL) / 65535f
        val barVal = (phrase * 0.65f + jitter * 0.42f) * introOutro
        barVal.coerceIn(0.16f, 1.0f)
    }
}

private data class WaveformViewport(
    val viewStart: Float,
    val viewEnd: Float,
    val windowSpan: Float
)

private fun computeWaveformViewport(progressFraction: Float, zoomLevel: Float): WaveformViewport {
    val clampedFrac = progressFraction.coerceIn(0f, 1f)
    val clampedZoom = zoomLevel.coerceIn(0f, 1f)
    val zExp = clampedZoom.toDouble().pow(1.35).toFloat()
    val windowSpan = 1f / (1f + zExp * 6.42f)
    val centerBlend = (clampedZoom * 2.2f).coerceIn(0f, 1f)
    val playheadScreenFrac = clampedFrac * (1f - centerBlend) + 0.5f * centerBlend
    val viewStart = clampedFrac - playheadScreenFrac * windowSpan
    return WaveformViewport(
        viewStart = viewStart,
        viewEnd = viewStart + windowSpan,
        windowSpan = windowSpan
    )
}

private fun generateCalmLoadingEnvelope(barCount: Int): FloatArray = FloatArray(barCount) { idx ->
    val norm = idx / (barCount - 1).coerceAtLeast(1).toFloat()
    val gentleWave = 0.5f + 0.5f * sin(norm * 10f * PI.toFloat())
    (0.11f + 0.08f * gentleWave).coerceIn(0.08f, 0.22f)
}

@Composable
private fun SoundCloudWaveformSeekBar(
    songId: Long,
    realWaveform: WaveformData? = null,
    preferRealWaveformStyle: Boolean = false,
    progressProvider: () -> Float,
    isPlaying: Boolean,
    audioLevelProvider: () -> Float,
    isScrubbing: Boolean,
    zoomLevel: Float,
    onZoomLevelChange: (Float) -> Unit,
    accentColor: Color,
    onScrubStart: () -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    onScrubCancel: () -> Unit,
    onTapSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    // Alta resolución (600 barras reales) con morphing fluido entre YouTube, SoundCloud y Local
    val barCount = WAVEFORM_BAR_COUNT
    val rawBars = realWaveform?.bars
    val isRealWaveform = rawBars != null && rawBars.size == barCount
    val useSoundCloudStyle = isRealWaveform || preferRealWaveformStyle
    val loadingEnvelope = remember { generateCalmLoadingEnvelope(barCount) }

    val targetBars = remember(songId, realWaveform, preferRealWaveformStyle) {
        when {
            rawBars != null && rawBars.size == barCount -> rawBars
            preferRealWaveformStyle -> loadingEnvelope
            else -> generateWaveformEnvelope(songId, barCount)
        }
    }

    // Mipmap de picos para que en vista general (zoom=0) ningún drop ni golpe se pierda
    val targetGroupMaxBars = remember(targetBars) {
        FloatArray(barCount) { i ->
            val groupStart = (i / 5) * 5
            val groupEnd = (groupStart + 5).coerceAtMost(barCount)
            var peak = targetBars[i]
            for (k in groupStart until groupEnd) {
                if (targetBars[k] > peak) peak = targetBars[k]
            }
            peak
        }
    }

    // Transición suave de densidad, ancho y amplitudes al cambiar de fuente/canción o llegar ondas reales
    val styleBlendState = animateFloatAsState(
        targetValue = if (useSoundCloudStyle) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "waveformStyleBlend"
    )

    val morphFromBars = remember { targetBars.copyOf() }
    val morphFromGroupMax = remember { targetGroupMaxBars.copyOf() }
    val lastTargetRef = remember { arrayOf(targetBars) }
    val morphProgress = remember { Animatable(1f) }

    LaunchedEffect(targetBars) {
        if (lastTargetRef[0] === targetBars) return@LaunchedEffect
        val curP = morphProgress.value.coerceIn(0f, 1f)
        val prevTarget = lastTargetRef[0]
        for (i in 0 until barCount) {
            morphFromBars[i] = morphFromBars[i] + (prevTarget[i] - morphFromBars[i]) * curP
            val groupStart = (i / 5) * 5
            val groupEnd = (groupStart + 5).coerceAtMost(barCount)
            var gMax = morphFromBars[i]
            for (k in groupStart until groupEnd) {
                val curVal = morphFromBars[k]
                if (curVal > gMax) gMax = curVal
            }
            morphFromGroupMax[i] = gMax
        }
        lastTargetRef[0] = targetBars
        morphProgress.snapTo(0f)
        morphProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
        )
    }

    val haptic = LocalHapticFeedback.current
    val audioLevelProviderState by rememberUpdatedState(audioLevelProvider)
    val smoothedAudioLevelAnim = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            smoothedAudioLevelAnim.animateTo(0f, tween(85))
        } else {
            snapshotFlow { audioLevelProviderState().coerceIn(0f, 1f) }.collectLatest { target ->
                smoothedAudioLevelAnim.animateTo(target, tween(durationMillis = 85))
            }
        }
    }

    var isPinching by remember { mutableStateOf(false) }
    var localZoomTarget by remember { mutableFloatStateOf(zoomLevel.coerceIn(0f, 1f)) }
    LaunchedEffect(zoomLevel) {
        if (!isPinching) {
            localZoomTarget = zoomLevel.coerceIn(0f, 1f)
        }
    }
    val animatedZoomState = animateFloatAsState(
        targetValue = localZoomTarget,
        animationSpec = tween(durationMillis = if (isPinching) 0 else 280),
        label = "waveformPinchZoom"
    )

    val progressProviderState by rememberUpdatedState(progressProvider)
    val onZoomCommitState by rememberUpdatedState(onZoomLevelChange)
    val onScrubStartState by rememberUpdatedState(onScrubStart)
    val onScrubChangeState by rememberUpdatedState(onScrubChange)
    val onScrubEndState by rememberUpdatedState(onScrubEnd)
    val onScrubCancelState by rememberUpdatedState(onScrubCancel)
    val onTapSeekState by rememberUpdatedState(onTapSeek)

    val playedColor = lerp(SpatialFrostWhite, accentColor, 0.38f)
    val unplayedColor = Color.White.copy(alpha = 0.22f)
    val cursorGlowColor = SpatialFrostWhite

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(78.dp)
            .pointerInput(songId) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    var mode = 0 // 0: toque pendiente, 1: arrastre horizontal, 2: pinch-to-zoom (2+ dedos)
                    var cancelledByVertical = false
                    var totalDragX = 0f
                    var totalDragY = 0f
                    var prevPinchSpan = 0f
                    var prevDragX = firstDown.position.x
                    var scrubFrac = progressProviderState().coerceIn(0f, 1f)
                    var activeZoom = animatedZoomState.value
                    val slop = viewConfiguration.touchSlop
                    var lastHapticBar = -1
                    var lastBoundaryHaptic = -1

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            val p0 = pressed[0].position
                            val p1 = pressed[1].position
                            val dxSpan = abs(p0.x - p1.x)
                            val dySpan = abs(p0.y - p1.y)
                            val span = maxOf(hypot(dxSpan, dySpan), dxSpan * 1.15f)

                            if (mode != 2) {
                                if (mode == 1) {
                                    onScrubCancelState()
                                }
                                mode = 2
                                isPinching = true
                                activeZoom = animatedZoomState.value
                                prevPinchSpan = span
                            } else if (prevPinchSpan > 18f && span > 18f) {
                                val deltaZoom = (span - prevPinchSpan) / (size.width.coerceAtLeast(1) * 0.42f)
                                val nextZoom = (activeZoom + deltaZoom).coerceIn(0f, 1f)
                                if (nextZoom != activeZoom) {
                                    activeZoom = nextZoom
                                    localZoomTarget = nextZoom
                                    val edgeHit = when {
                                        nextZoom <= 0.02f -> 0
                                        nextZoom >= 0.98f -> 1
                                        else -> -1
                                    }
                                    if (edgeHit != -1 && edgeHit != lastBoundaryHaptic) {
                                        lastBoundaryHaptic = edgeHit
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (edgeHit == -1) {
                                        lastBoundaryHaptic = -1
                                    }
                                }
                                prevPinchSpan = span
                            } else {
                                prevPinchSpan = span
                            }
                            pressed.forEach { it.consume() }
                            continue
                        }

                        if (mode == 2) {
                            pressed.forEach { it.consume() }
                            continue
                        }

                        val pointer = pressed[0]
                        val dx = pointer.position.x - prevDragX
                        val dy = pointer.position.y - pointer.previousPosition.y
                        prevDragX = pointer.position.x
                        totalDragX += dx
                        totalDragY += dy

                        if (mode == 0) {
                            if (abs(totalDragX) > slop && abs(totalDragX) >= abs(totalDragY)) {
                                mode = 1
                                activeZoom = animatedZoomState.value
                                scrubFrac = progressProviderState().coerceIn(0f, 1f)
                                onScrubStartState()
                                onScrubChangeState(scrubFrac)
                            } else if (abs(totalDragY) > slop && abs(totalDragY) > abs(totalDragX)) {
                                cancelledByVertical = true
                                break
                            }
                        }

                        if (mode == 1) {
                            pointer.consume()
                            val w = size.width.coerceAtLeast(1).toFloat()
                            val viewport = computeWaveformViewport(scrubFrac, activeZoom)
                            scrubFrac = if (activeZoom < 0.16f) {
                                (pointer.position.x / w).coerceIn(0f, 1f)
                            } else {
                                (scrubFrac - (dx / w) * viewport.windowSpan).coerceIn(0f, 1f)
                            }
                            val hoveredBar = (scrubFrac * (barCount - 1)).roundToInt()
                            if (hoveredBar != lastHapticBar) {
                                lastHapticBar = hoveredBar
                                if (activeZoom >= 0.4f || hoveredBar % 4 == 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            onScrubChangeState(scrubFrac)
                        }
                    }

                    when (mode) {
                        2 -> {
                            isPinching = false
                            val snapped = when {
                                activeZoom <= 0.06f -> 0f
                                activeZoom >= 0.94f -> 1f
                                else -> activeZoom
                            }
                            localZoomTarget = snapped
                            onZoomCommitState(snapped)
                        }
                        1 -> onScrubEndState()
                        0 -> {
                            if (!cancelledByVertical) {
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val curFrac = progressProviderState().coerceIn(0f, 1f)
                                val viewport = computeWaveformViewport(curFrac, animatedZoomState.value)
                                val targetFrac = (viewport.viewStart + (firstDown.position.x / w) * viewport.windowSpan)
                                    .coerceIn(0f, 1f)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTapSeekState(targetFrac)
                            }
                        }
                    }
                }
            }
    ) {
        val totalW = size.width
        val totalH = size.height
        if (totalW <= 0f || totalH <= 0f) return@Canvas

        val horizonY = totalH * 0.68f
        val maxUpperH = horizonY - 6.dp.toPx()
        val maxLowerH = (totalH - horizonY) - 4.dp.toPx()

        // Línea base horizonte SoundCloud
        drawLine(
            color = Color.White.copy(alpha = 0.10f),
            start = Offset(0f, horizonY),
            end = Offset(totalW, horizonY),
            strokeWidth = 1.dp.toPx()
        )

        val morphP = morphProgress.value.coerceIn(0f, 1f)
        val sb = styleBlendState.value.coerceIn(0f, 1f)
        val smoothedAudioLevel = smoothedAudioLevelAnim.value
        val currentFrac = progressProvider().coerceIn(0f, 1f)
        val z = animatedZoomState.value.coerceIn(0f, 1f)
        val viewport = computeWaveformViewport(currentFrac, z)
        val totalIndices = (barCount - 1).toFloat()
        val fineStepPx = totalW / (viewport.windowSpan * totalIndices)
        val fineStepDp = fineStepPx / density

        // Transición suave entre 60 barras gruesas (YouTube) y 120 finas / 600 con zoom (SoundCloud y Local)
        val detailLodAlphaDefault = ((fineStepDp - 1.4f) / 1.8f).coerceIn(0f, 1f)
        val detailLodAlphaSc = ((fineStepDp - 0.9f) / 1.4f).coerceIn(0f, 1f)
        val detailLodAlpha = detailLodAlphaDefault * (1f - sb) + detailLodAlphaSc * sb
        val midLodAlpha = ((fineStepDp - 0.7f) / 0.9f).coerceIn(0f, 1f)
        val secondaryBaseAlpha = (sb + midLodAlpha * (1f - sb)).coerceIn(0f, 1f)

        val defaultBarWDp = 2.8f + 1.4f * z
        val scBarWDp = 1.7f + 0.95f * z
        val barW = (defaultBarWDp * (1f - sb) + scBarWDp * sb).dp.toPx()
        val corner = CornerRadius(barW / 2f, barW / 2f)

        val minIdx = floor(viewport.viewStart * totalIndices).toInt().coerceAtLeast(0)
        val maxIdx = ceil(viewport.viewEnd * totalIndices).toInt().coerceAtMost(barCount - 1)
        val cursorFloat = currentFrac * totalIndices

        val minAmp = 0.16f * (1f - sb) + 0.06f * sb
        val minUpperPx = (4.0f * (1f - sb) + 2.0f * sb).dp.toPx()
        val minLowerPx = (2.2f * (1f - sb) + 1.5f * sb).dp.toPx()
        val pulseScale = 0.30f * (1f - sb) + 0.16f * sb

        for (i in minIdx..maxIdx) {
            val isMajorBase = i % 10 == 0
            val isSecondaryBase = i % 5 == 0 && !isMajorBase
            val lodAlpha = when {
                isMajorBase -> 1f
                isSecondaryBase -> secondaryBaseAlpha
                (i % 5 == 2 || i % 5 == 3) -> midLodAlpha * sb + detailLodAlpha * (1f - sb)
                else -> detailLodAlpha
            }
            if (lodAlpha <= 0.02f) continue

            val barFrac = i / totalIndices
            val screenCenterX = ((barFrac - viewport.viewStart) / viewport.windowSpan) * totalW
            if (screenCenterX < -barW || screenCenterX > totalW + barW) continue

            val distFromEdgeNorm = abs((screenCenterX / totalW) - 0.5f) * 2f
            val edgeAlpha = if (z <= 0.02f) {
                1f
            } else {
                val edgeFade = (1f - ((distFromEdgeNorm - 0.74f).coerceAtLeast(0f) / 0.30f)).coerceIn(0f, 1f)
                (1f - z) + z * edgeFade
            }
            val combinedAlpha = lodAlpha * edgeAlpha
            if (combinedAlpha <= 0.02f) continue

            val distPx = abs(screenCenterX - (((currentFrac - viewport.viewStart) / viewport.windowSpan) * totalW))
            val pulseRadiusPx = (3.8f + 1.8f * z) * barW
            val windowFactor = (1f - (distPx / pulseRadiusPx)).coerceIn(0f, 1f)
            val livePulse = if (isPlaying && !isScrubbing) {
                smoothedAudioLevel * windowFactor * pulseScale
            } else if (isScrubbing) {
                windowFactor * 0.16f
            } else {
                0f
            }

            // Altura interpolada entre el estado previo y el nuevo (cero cortes visuales)
            val exactSample = morphFromBars[i] + (targetBars[i] - morphFromBars[i]) * morphP
            val groupPeakSample = morphFromGroupMax[i] + (targetGroupMaxBars[i] - morphFromGroupMax[i]) * morphP
            val baseSample = if ((isMajorBase || isSecondaryBase) && sb > 0.05f && detailLodAlpha < 0.7f) {
                val mipBlend = sb * (1f - detailLodAlpha)
                exactSample * (1f - mipBlend) + groupPeakSample * mipBlend
            } else {
                exactSample
            }
            val amp = (baseSample + livePulse).coerceIn(minAmp, 1.0f) * (0.45f + 0.55f * lodAlpha)
            val upperH = (maxUpperH * amp).coerceAtLeast(minUpperPx)
            val lowerH = (maxLowerH * amp * 0.74f).coerceAtLeast(minLowerPx)

            val cursorTolerance = if (detailLodAlpha > 0.4f) 1.0f else (5.2f * (1f - sb) + 2.6f * sb)
            val isPlayed = barFrac <= currentFrac + 0.002f
            val isCursorBar = abs(i - cursorFloat) < cursorTolerance

            val baseTop = when {
                isCursorBar -> cursorGlowColor
                isPlayed -> playedColor
                else -> unplayedColor
            }
            val topBarColor = baseTop.copy(alpha = baseTop.alpha * combinedAlpha)
            val reflectionAlpha = when {
                isCursorBar -> 0.45f
                isPlayed -> 0.34f
                else -> 0.16f
            } * combinedAlpha
            val reflectionColor = baseTop.copy(alpha = reflectionAlpha)

            val x = screenCenterX - barW / 2f
            drawRoundRect(
                color = topBarColor,
                topLeft = Offset(x, horizonY - upperH - 0.8.dp.toPx()),
                size = Size(barW, upperH),
                cornerRadius = corner
            )
            drawRoundRect(
                color = reflectionColor,
                topLeft = Offset(x, horizonY + 1.2.dp.toPx()),
                size = Size(barW, lowerH),
                cornerRadius = corner
            )
        }

        // Aguja luminosa central cuando hay zoom aplicado
        val needleAlpha = (z * 3.5f).coerceIn(0f, 1f)
        if (needleAlpha > 0.02f) {
            val playheadX = ((currentFrac - viewport.viewStart) / viewport.windowSpan) * totalW
            drawRoundRect(
                color = accentColor.copy(alpha = (if (isScrubbing) 0.40f else 0.24f) * needleAlpha),
                topLeft = Offset(playheadX - 3.dp.toPx(), 4.dp.toPx()),
                size = Size(6.dp.toPx(), totalH - 8.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            drawRoundRect(
                color = SpatialFrostWhite.copy(alpha = needleAlpha),
                topLeft = Offset(playheadX - 1.dp.toPx(), 6.dp.toPx()),
                size = Size(2.dp.toPx(), totalH - 12.dp.toPx()),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}

@Composable
private fun SpatialSlimProgressSlider(
    progressProvider: () -> Float,
    accentColor: Color,
    isScrubbing: Boolean,
    onScrubStart: () -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    onTapSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val onScrubStartState by rememberUpdatedState(onScrubStart)
    val onScrubChangeState by rememberUpdatedState(onScrubChange)
    val onScrubEndState by rememberUpdatedState(onScrubEnd)
    val onTapSeekState by rememberUpdatedState(onTapSeek)

    val thumbRadiusTarget by animateFloatAsState(
        targetValue = if (isScrubbing) 8.5f else 6f,
        animationSpec = tween(140),
        label = "slimThumbRadius"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTapSeekState(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        onScrubStartState()
                        onScrubChangeState((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onScrubChangeState((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                    },
                    onDragEnd = { onScrubEndState() },
                    onDragCancel = { onScrubEndState() }
                )
            }
    ) {
        val trackH = 4.dp.toPx()
        val centerY = size.height / 2f
        val thumbR = thumbRadiusTarget.dp.toPx()
        val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
        val clampedFrac = progressProvider().coerceIn(0f, 1f)
        val thumbX = thumbR + usableW * clampedFrac

        drawRoundRect(
            color = Color.White.copy(alpha = 0.18f),
            topLeft = Offset(thumbR, centerY - trackH / 2f),
            size = Size(usableW, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
        )
        if (clampedFrac > 0f) {
            drawRoundRect(
                color = SpatialFrostWhite,
                topLeft = Offset(thumbR, centerY - trackH / 2f),
                size = Size(usableW * clampedFrac, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
        }
        drawCircle(
            color = accentColor.copy(alpha = if (isScrubbing) 0.45f else 0.25f),
            radius = thumbR * 1.65f,
            center = Offset(thumbX, centerY)
        )
        drawCircle(
            color = SpatialFrostWhite,
            radius = thumbR,
            center = Offset(thumbX, centerY)
        )
    }
}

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
