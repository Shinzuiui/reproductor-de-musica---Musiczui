package com.example.musiczui.ui.player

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
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialReorderDragHandle
import com.example.musiczui.ui.components.rememberSpatialDragReorderState
import com.example.musiczui.ui.components.spatialReorderItemGraphics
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
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentQueueIndex.coerceIn(0, (queueList.size - 1).coerceAtLeast(0))
    )

    val readyReorderState = rememberSpatialDragReorderState(listState)
    val pendingReorderState = rememberSpatialDragReorderState(listState)



    val readyItemKeys by remember {
        derivedStateOf {
            val counts = HashMap<Long, Int>(queueList.size)
            queueList.map { song ->
                val occ = counts[song.id] ?: 0
                counts[song.id] = occ + 1
                "ready_${song.id}_$occ"
            }
        }
    }

    val pendingItemKeys by remember {
        derivedStateOf {
            val counts = HashMap<String, Int>(pendingYouTubeQueue.size)
            pendingYouTubeQueue.map { item ->
                val occ = counts[item.url] ?: 0
                counts[item.url] = occ + 1
                "pending_${item.url}_$occ"
            }
        }
    }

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
                key = { index, _ -> readyItemKeys.getOrElse(index) { "ready_fallback_$index" } }
            ) { index, itemSong ->
                val isCurrent = index == currentQueueIndex
                val isDragging = readyReorderState.draggingIndex == index
                val stableKey = readyItemKeys.getOrElse(index) { "ready_fallback_$index" }

                SpatialGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.5.dp)
                        .spatialReorderItemGraphics(isDragging, readyReorderState.dragOffsetY),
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

                            SpatialReorderDragHandle(
                                state = readyReorderState,
                                itemKey = stableKey,
                                index = index,
                                itemCount = queueList.size,
                                handleSize = 34.dp,
                                onMove = onMoveQueueItem
                            )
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
                    key = { pIdx, _ -> pendingItemKeys.getOrElse(pIdx) { "pending_fallback_$pIdx" } }
                ) { pIndex, pTrack ->
                    val isDraggingPending = pendingReorderState.draggingIndex == pIndex
                    val stablePendingKey = pendingItemKeys.getOrElse(pIndex) { "pending_fallback_$pIndex" }

                    SpatialGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .spatialReorderItemGraphics(isDraggingPending, pendingReorderState.dragOffsetY),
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

                                SpatialReorderDragHandle(
                                    state = pendingReorderState,
                                    itemKey = stablePendingKey,
                                    index = pIndex,
                                    itemCount = pendingYouTubeQueue.size,
                                    headerOffset = queueList.size + 1,
                                    handleSize = 34.dp,
                                    onMove = onMovePendingItem
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
