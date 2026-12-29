package com.example.musiczui.ui.components

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialTextMuted

/**
 * Estado compartido para arrastrar y reordenar elementos verticalmente dentro de una LazyColumn.
 */
@Stable
class SpatialDragReorderState(val listState: LazyListState) {
    var draggingIndex by mutableStateOf<Int?>(null)
    var dragOffsetY by mutableFloatStateOf(0f)

    fun reset() {
        draggingIndex = null
        dragOffsetY = 0f
    }
}

@Composable
fun rememberSpatialDragReorderState(
    listState: LazyListState,
    vararg keys: Any?
): SpatialDragReorderState = remember(listState, *keys) {
    SpatialDragReorderState(listState)
}

fun Modifier.spatialReorderItemGraphics(
    isDragging: Boolean,
    dragOffsetY: Float
): Modifier = this
    .zIndex(if (isDragging) 1f else 0f)
    .graphicsLayer {
        translationY = if (isDragging) dragOffsetY else 0f
        val scale = if (isDragging) 1.02f else 1f
        scaleX = scale
        scaleY = scale
    }

/**
 * Asa de arrastre reutilizable para reordenar elementos en cola o playlists con retroalimentación háptica.
 */
@Composable
fun SpatialReorderDragHandle(
    state: SpatialDragReorderState,
    itemKey: Any,
    index: Int,
    itemCount: Int,
    headerOffset: Int = 0,
    handleSize: Dp = 32.dp,
    onMove: (from: Int, to: Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val liveIndex by rememberUpdatedState(index)
    val latestCount by rememberUpdatedState(itemCount)
    val latestHeaderOffset by rememberUpdatedState(headerOffset)
    val latestOnMove by rememberUpdatedState(onMove)
    val isDragging = state.draggingIndex == index

    Box(
        modifier = Modifier
            .size(handleSize)
            .pointerInput(itemKey) {
                detectVerticalDragGestures(
                    onDragStart = {
                        state.draggingIndex = liveIndex
                        state.dragOffsetY = 0f
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        state.dragOffsetY += dragAmount
                        val cur = state.draggingIndex ?: return@detectVerticalDragGestures
                        val offset = latestHeaderOffset
                        val visible = state.listState.layoutInfo.visibleItemsInfo
                        val curInfo = visible.firstOrNull { it.index == cur + offset }
                            ?: return@detectVerticalDragGestures
                        val draggedCenter = curInfo.offset + state.dragOffsetY + curInfo.size / 2f

                        val nextInfo = if (cur + 1 < latestCount) {
                            visible.firstOrNull { it.index == cur + 1 + offset }
                        } else null
                        val prevInfo = if (cur - 1 >= 0) {
                            visible.firstOrNull { it.index == cur - 1 + offset }
                        } else null

                        if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                            latestOnMove(cur, cur + 1)
                            state.draggingIndex = cur + 1
                            state.dragOffsetY -= (nextInfo.offset - curInfo.offset).toFloat()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                            latestOnMove(cur, cur - 1)
                            state.draggingIndex = cur - 1
                            state.dragOffsetY -= (prevInfo.offset - curInfo.offset).toFloat()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragEnd = { state.reset() },
                    onDragCancel = { state.reset() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.DragHandle,
            contentDescription = "Arrastrar para reordenar",
            tint = if (isDragging) {
                SpatialFrostWhite.copy(alpha = 0.90f)
            } else {
                SpatialTextMuted.copy(alpha = 0.42f)
            },
            modifier = Modifier.size(20.dp)
        )
    }
}
