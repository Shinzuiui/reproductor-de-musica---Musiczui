package com.example.musiczui.ui.player

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.util.toSong

@Composable
fun QueueSheetView(
    queueList: List<Song>,
    currentQueueIndex: Int,
    pendingYouTubeQueue: List<YouTubeSearchResult> = emptyList(),
    onSelectQueueIndex: (Int) -> Unit,
    onSelectPendingTrack: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onMovePendingItem: (Int, Int) -> Unit = { _, _ -> },
    onAddToPlaylist: (Song) -> Unit = {},
    onRemoveItem: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentQueueIndex.coerceIn(0, (queueList.size - 1).coerceAtLeast(0))
    )

    var draggingQueueIdx by remember { mutableStateOf<Int?>(null) }
    var draggingQueueOffsetY by remember { mutableFloatStateOf(0f) }
    var draggingPendingIdx by remember { mutableStateOf<Int?>(null) }
    var draggingPendingOffsetY by remember { mutableFloatStateOf(0f) }

    val latestQueueSize by rememberUpdatedState(queueList.size)
    val latestPendingSize by rememberUpdatedState(pendingYouTubeQueue.size)
    val latestOnMoveQueue by rememberUpdatedState(onMoveQueueItem)
    val latestOnMovePending by rememberUpdatedState(onMovePendingItem)

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cola (${queueList.size + pendingYouTubeQueue.size})",
                style = MaterialTheme.typography.titleLarge,
                color = SpatialTextPrimary
            )
            if (pendingYouTubeQueue.isNotEmpty()) {
                SpatialGlassSurface(
                    shape = CircleShape,
                    containerColor = SpatialGlassSurfaceRaised
                ) {
                    Text(
                        text = "${pendingYouTubeQueue.size} pendientes",
                        style = MaterialTheme.typography.labelMedium,
                        color = SpatialTextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp)
        ) {
            itemsIndexed(
                items = queueList,
                key = { index, song ->
                    val occ = queueList.subList(0, index).count { it.id == song.id }
                    "ready_${song.id}_$occ"
                }
            ) { index, itemSong ->
                val isCurrent = index == currentQueueIndex
                val isDragging = draggingQueueIdx == index
                val liveIndex by rememberUpdatedState(index)
                val stableKey = "ready_drag_${itemSong.id}_${queueList.subList(0, index).count { it.id == itemSong.id }}"

                SpatialGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.5.dp)
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) draggingQueueOffsetY else 0f
                            val scale = if (isDragging) 1.02f else 1f
                            scaleX = scale
                            scaleY = scale
                        },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = when {
                        isDragging -> SpatialGlassSurfaceRaised.copy(alpha = 0.28f)
                        isCurrent -> SpatialGlassSurfaceRaised
                        else -> SpatialGlassSurface.copy(alpha = 0.06f)
                    },
                    selected = isCurrent || isDragging,
                    accentColor = SpatialFrostWhite,
                    onClick = { onSelectQueueIndex(index) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Reproduciendo",
                                tint = SpatialRose,
                                modifier = Modifier.width(30.dp)
                            )
                        } else {
                            Text(
                                text = "${index + 1}",
                                style = MonospaceNumbers,
                                color = SpatialTextMuted,
                                modifier = Modifier.width(30.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = itemSong.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isCurrent) SpatialRose else SpatialTextPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = itemSong.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (!isCurrent) {
                                IconButton(
                                    onClick = { onRemoveItem(index) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Quitar de la cola",
                                        tint = SpatialTextMuted.copy(alpha = 0.72f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = { onAddToPlaylist(itemSong) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = "Guardar en playlist",
                                    tint = SpatialTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .pointerInput(stableKey) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                draggingQueueIdx = liveIndex
                                                draggingQueueOffsetY = 0f
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                draggingQueueOffsetY += dragAmount
                                                val cur = draggingQueueIdx ?: return@detectVerticalDragGestures
                                                val curInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == cur }
                                                    ?: return@detectVerticalDragGestures
                                                val draggedCenter = curInfo.offset + draggingQueueOffsetY + curInfo.size / 2f

                                                val nextInfo = if (cur + 1 < latestQueueSize) {
                                                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == cur + 1 }
                                                } else null
                                                val prevInfo = if (cur - 1 >= 0) {
                                                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == cur - 1 }
                                                } else null

                                                if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                                                    latestOnMoveQueue(cur, cur + 1)
                                                    draggingQueueIdx = cur + 1
                                                    draggingQueueOffsetY -= (nextInfo.offset - curInfo.offset).toFloat()
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                } else if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                                                    latestOnMoveQueue(cur, cur - 1)
                                                    draggingQueueIdx = cur - 1
                                                    draggingQueueOffsetY -= (prevInfo.offset - curInfo.offset).toFloat()
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            },
                                            onDragEnd = {
                                                draggingQueueIdx = null
                                                draggingQueueOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                draggingQueueIdx = null
                                                draggingQueueOffsetY = 0f
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = "Arrastrar para reordenar",
                                    tint = if (isDragging) {
                                        SpatialFrostWhite.copy(alpha = 0.88f)
                                    } else {
                                        SpatialTextMuted.copy(alpha = 0.42f)
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (pendingYouTubeQueue.isNotEmpty()) {
                item(key = "pending_section_header") {
                    Text(
                        text = "A continuación desde YouTube",
                        style = MaterialTheme.typography.labelLarge,
                        color = SpatialTextSecondary,
                        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp)
                    )
                }

                itemsIndexed(
                    items = pendingYouTubeQueue,
                    key = { pIdx, pItem ->
                        val occ = pendingYouTubeQueue.subList(0, pIdx).count { it.url == pItem.url }
                        "pending_${pItem.url}_$occ"
                    }
                ) { pIndex, pTrack ->
                    val isDraggingPending = draggingPendingIdx == pIndex
                    val livePIdx by rememberUpdatedState(pIndex)
                    val stablePendingKey = "pend_drag_${pTrack.url}_${pendingYouTubeQueue.subList(0, pIndex).count { it.url == pTrack.url }}"

                    SpatialGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .zIndex(if (isDraggingPending) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDraggingPending) draggingPendingOffsetY else 0f
                                val scale = if (isDraggingPending) 1.02f else 1f
                                scaleX = scale
                                scaleY = scale
                            },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = if (isDraggingPending) {
                            SpatialGlassSurfaceRaised.copy(alpha = 0.25f)
                        } else {
                            SpatialGlassSurface.copy(alpha = 0.05f)
                        },
                        selected = isDraggingPending,
                        onClick = { onSelectPendingTrack(pIndex) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${queueList.size + pIndex + 1}",
                                style = MonospaceNumbers,
                                color = SpatialTextMuted,
                                modifier = Modifier.width(30.dp)
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pTrack.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = SpatialTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${pTrack.uploader} • ${pTrack.durationText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SpatialTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { onAddToPlaylist(pTrack.toSong()) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        contentDescription = "Guardar en playlist",
                                        tint = SpatialTextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .pointerInput(stablePendingKey) {
                                            detectVerticalDragGestures(
                                                onDragStart = {
                                                    draggingPendingIdx = livePIdx
                                                    draggingPendingOffsetY = 0f
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    draggingPendingOffsetY += dragAmount
                                                    val curP = draggingPendingIdx ?: return@detectVerticalDragGestures
                                                    val sectionOffset = latestQueueSize + 1
                                                    val curLayoutIdx = sectionOffset + curP
                                                    val curInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == curLayoutIdx }
                                                        ?: return@detectVerticalDragGestures
                                                    val draggedCenter = curInfo.offset + draggingPendingOffsetY + curInfo.size / 2f

                                                    val nextInfo = if (curP + 1 < latestPendingSize) {
                                                        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == curLayoutIdx + 1 }
                                                    } else null
                                                    val prevInfo = if (curP - 1 >= 0) {
                                                        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == curLayoutIdx - 1 }
                                                    } else null

                                                    if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                                                        latestOnMovePending(curP, curP + 1)
                                                        draggingPendingIdx = curP + 1
                                                        draggingPendingOffsetY -= (nextInfo.offset - curInfo.offset).toFloat()
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                                                        latestOnMovePending(curP, curP - 1)
                                                        draggingPendingIdx = curP - 1
                                                        draggingPendingOffsetY -= (prevInfo.offset - curInfo.offset).toFloat()
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                },
                                                onDragEnd = {
                                                    draggingPendingIdx = null
                                                    draggingPendingOffsetY = 0f
                                                },
                                                onDragCancel = {
                                                    draggingPendingIdx = null
                                                    draggingPendingOffsetY = 0f
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = "Arrastrar para reordenar",
                                        tint = if (isDraggingPending) {
                                            SpatialFrostWhite.copy(alpha = 0.88f)
                                        } else {
                                            SpatialTextMuted.copy(alpha = 0.42f)
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
