package com.example.musiczui.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Song
import com.example.musiczui.ui.player.FullPlayerContent
import com.example.musiczui.viewmodel.PlayerViewModel
import kotlinx.coroutines.launch

@Composable
internal fun LivePlayerSheetOverlay(
    viewModel: PlayerViewModel,
    isVisible: Boolean,
    lastDisplayedPlayerSong: Song?,
    extractedPrimaryColor: Color,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit
) {
    val maintenance = viewModel.maintenance

    BackHandler(enabled = isVisible) {
        maintenance.updatePlayerSheetOpen(false)
    }

    val sheetDragY = remember { Animatable(0f) }
    val sheetScope = rememberCoroutineScope()
    var sheetHeightPx by remember { mutableFloatStateOf(1600f) }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            sheetDragY.snapTo(0f)
        }
    }

    val dismissVelocityThresholdPx = 700f
    val resolveDismissThresholdPx = { (sheetHeightPx * 0.13f).coerceAtLeast(140f) }

    val playerSheetNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val cur = sheetDragY.value
                if (cur > 0f && available.y < 0f) {
                    val consumedY = available.y.coerceAtLeast(-cur)
                    sheetScope.launch {
                        sheetDragY.snapTo((cur + consumedY).coerceAtLeast(0f))
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    val cur = sheetDragY.value
                    sheetScope.launch {
                        sheetDragY.snapTo((cur + available.y).coerceAtLeast(0f))
                    }
                    return Offset(0f, available.y)
                }
                return if (available.y < 0f) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val cur = sheetDragY.value
                if (cur > 0f) {
                    if (cur > resolveDismissThresholdPx() || available.y > dismissVelocityThresholdPx) {
                        maintenance.updatePlayerSheetOpen(false)
                    } else {
                        sheetDragY.animateTo(
                            0f,
                            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                        )
                    }
                    return available
                }
                return if (available.y < 0f) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(260)) { it },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { it }
    ) {
        val activePlayerSong = lastDisplayedPlayerSong ?: return@AnimatedVisibility
        Box(modifier = Modifier.fillMaxSize()) {
            // Fondo atenuado progresivo según el desplazamiento vertical de la lámina
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val dragFraction = (sheetDragY.value / sheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val scrimAlpha = (0.70f * (1f - dragFraction)).coerceIn(0f, 0.70f)
                        if (scrimAlpha > 0f) {
                            drawRect(color = Color.Black, alpha = scrimAlpha)
                        }
                    }
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { maintenance.updatePlayerSheetOpen(false) }
            )

            // Contenedor estacionario que captura arrastre y velocidad real 1:1 en todas las pestañas
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .onSizeChanged { sheetHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                    .nestedScroll(playerSheetNestedScroll)
                    .pointerInput(Unit) {
                        val velocityTracker = VelocityTracker()
                        var seededStart = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                seededStart = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (!seededStart) {
                                    velocityTracker.addPosition(change.previousUptimeMillis, change.previousPosition)
                                    seededStart = true
                                }
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val cur = sheetDragY.value
                                if (dragAmount > 0f || cur > 0f) {
                                    change.consume()
                                    sheetScope.launch {
                                        sheetDragY.snapTo((cur + dragAmount).coerceAtLeast(0f))
                                    }
                                }
                            },
                            onDragEnd = {
                                val cur = sheetDragY.value
                                if (cur > 0f) {
                                    val velocityY = velocityTracker.calculateVelocity().y
                                    if (cur > resolveDismissThresholdPx() || velocityY > dismissVelocityThresholdPx) {
                                        maintenance.updatePlayerSheetOpen(false)
                                    } else {
                                        sheetScope.launch {
                                            sheetDragY.animateTo(
                                                0f,
                                                spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                if (sheetDragY.value > 0f) {
                                    sheetScope.launch {
                                        sheetDragY.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                }
                            }
                        )
                    }
            ) {
                // Superficie visual animada sin interferir con el tracking de coordenadas del gesto
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = sheetDragY.value.coerceAtLeast(0f)
                        }
                        .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                ) {
                    FullPlayerContent(
                        song = activePlayerSong,
                        playback = viewModel.playback,
                        dsp = viewModel.dsp,
                        library = viewModel.library,
                        maintenance = maintenance,
                        extractedPrimaryColor = extractedPrimaryColor,
                        onOpenSleepTimer = onOpenSleepTimer,
                        onOpenEqualizer = onOpenEqualizer,
                        onDismiss = { maintenance.updatePlayerSheetOpen(false) },
                        onArtistClick = viewModel::openArtistFromPlayer,
                        onOpenPlaybackOrigin = viewModel::openPlaybackOrigin
                    )
                }
            }
        }
    }
}
