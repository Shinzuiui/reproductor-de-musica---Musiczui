package com.example.musiczui.ui.screens.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextSecondary

@Composable
fun DiscoveryHistoryDialog(
    title: String,
    countLabel: (Int) -> String,
    emptyDescription: String,
    keyPrefix: String,
    recentSongs: List<YouTubeSearchResult>,
    isExtractingStream: Boolean,
    onDismiss: () -> Unit,
    onClearRecentSongs: () -> Unit,
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onPlayWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (YouTubeSearchResult) -> Unit,
    onAddToQueue: (YouTubeSearchResult) -> Unit,
    onAddToPlaylist: (YouTubeSearchResult) -> Unit
) {
    SpatialDialog(
        onDismissRequest = onDismiss,
        title = title,
        subtitle = if (recentSongs.isEmpty()) "Sin reproducciones recientes" else countLabel(recentSongs.size),
        icon = Icons.Rounded.History,
        content = {
            if (recentSongs.isEmpty()) {
                Text(
                    text = emptyDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(recentSongs, key = { "${keyPrefix}_${it.url}" }) { item ->
                        SpatialSongRowCard(
                            title = item.title,
                            subtitle = item.uploader,
                            artworkUri = item.thumbnailUrl,
                            isPlaying = false,
                            onClick = {
                                if (!isExtractingStream) {
                                    onDismiss()
                                    onExtractItem(item, true, "Cargando audio...") { song, related ->
                                        onPlayWithQueue(song, related)
                                    }
                                }
                            },
                            menuContent = { dismissMenu ->
                                DiscoveryTrackMenuItems(
                                    onPlayNextClick = {
                                        dismissMenu()
                                        onPlayNext(item)
                                    },
                                    onAddToQueueClick = {
                                        dismissMenu()
                                        onAddToQueue(item)
                                    },
                                    onAddToPlaylistClick = {
                                        dismissMenu()
                                        onAddToPlaylist(item)
                                    }
                                )
                            }
                        )
                    }
                }
            }
        },
        actions = {
            if (recentSongs.isNotEmpty()) {
                TextButton(onClick = onClearRecentSongs) {
                    Text("Limpiar", color = SpatialTextMuted)
                }
            }
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = SpatialTextSecondary)
            }
        }
    )
}
