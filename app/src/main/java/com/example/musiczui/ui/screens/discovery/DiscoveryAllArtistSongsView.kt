package com.example.musiczui.ui.screens.discovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

@Composable
fun DiscoveryAllArtistSongsView(
    artistKey: String,
    artistName: String,
    allArtistSongs: List<YouTubeSearchResult>,
    isLoadingAllArtistSongs: Boolean,
    isExtractingStream: Boolean,
    selectedThemeMode: SpatialThemeMode,
    bottomContentPadding: Dp,
    title: String,
    loadingSubtitle: String,
    filteredSubtitle: (Int, Int) -> String,
    loadedSubtitle: (Int) -> String,
    playLoadingMessage: String,
    emptyCatalogMessage: String,
    keyPrefix: String,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onCloseAllArtistSongs: () -> Unit,
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onPlayWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (YouTubeSearchResult) -> Unit,
    onAddToQueue: (YouTubeSearchResult) -> Unit,
    onAddToPlaylist: (YouTubeSearchResult) -> Unit
) {
    val style = LocalSpatialStyle.current
    var allArtistSongsFilter by remember(artistKey) { mutableStateOf("") }
    val listState = remember(artistKey) { LazyListState() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpatialPillChip(
            label = artistName,
            icon = Icons.Rounded.ArrowBackIosNew,
            selected = false,
            onClick = onCloseAllArtistSongs
        )
        SpatialThemePickerButton(
            selectedTheme = selectedThemeMode,
            onSelectTheme = onSelectThemeMode
        )
    }

    val filteredAllSongs = remember(allArtistSongs, allArtistSongsFilter) {
        val q = allArtistSongsFilter.trim()
        if (q.isEmpty()) allArtistSongs
        else allArtistSongs.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.uploader.contains(q, ignoreCase = true)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomContentPadding)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = SpatialTextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isLoadingAllArtistSongs) {
                        loadingSubtitle
                    } else if (allArtistSongsFilter.isNotBlank()) {
                        filteredSubtitle(filteredAllSongs.size, allArtistSongs.size)
                    } else {
                        loadedSubtitle(allArtistSongs.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                SpatialSearchBar(
                    query = allArtistSongsFilter,
                    onQueryChange = { allArtistSongsFilter = it },
                    placeholder = "Filtrar en $artistName...",
                    leadingIcon = Icons.Rounded.Search,
                    onSearchAction = {}
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SpatialActionButton(
                        text = "Reproducir",
                        icon = Icons.Rounded.PlayArrow,
                        primary = true,
                        enabled = filteredAllSongs.isNotEmpty() && !isExtractingStream,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (filteredAllSongs.isNotEmpty()) {
                                val first = filteredAllSongs.first()
                                val rest = filteredAllSongs.drop(1)
                                onExtractItem(first, false, playLoadingMessage) { song, _ ->
                                    onPlayWithQueue(song, rest)
                                }
                            }
                        }
                    )
                    SpatialActionButton(
                        text = "Aleatorio",
                        icon = Icons.Rounded.Shuffle,
                        primary = false,
                        enabled = filteredAllSongs.isNotEmpty() && !isExtractingStream,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (filteredAllSongs.isNotEmpty()) {
                                val shuffled = filteredAllSongs.shuffled()
                                val first = shuffled.first()
                                val rest = shuffled.drop(1)
                                onExtractItem(first, false, "Reproduciendo aleatorio...") { song, _ ->
                                    onPlayWithQueue(song, rest)
                                }
                            }
                        }
                    )
                }
                if (isLoadingAllArtistSongs) {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape),
                        color = style.accentColor,
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }

        if (!isLoadingAllArtistSongs && filteredAllSongs.isEmpty()) {
            item {
                Text(
                    text = if (allArtistSongsFilter.isNotBlank()) {
                        "Sin coincidencias para \"$allArtistSongsFilter\"."
                    } else {
                        emptyCatalogMessage
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SpatialTextSecondary,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp)
                )
            }
        }

        itemsIndexed(
            items = filteredAllSongs,
            key = { idx, item -> "${keyPrefix}_${item.url}_$idx" }
        ) { index, item ->
            SpatialSongRowCard(
                title = item.title,
                subtitle = item.uploader,
                artworkUri = item.thumbnailUrl,
                isPlaying = false,
                leadingIndex = index + 1,
                trailingBadge = item.durationText,
                modifier = Modifier.padding(horizontal = 14.dp),
                onClick = {
                    if (!isExtractingStream) {
                        val remainingFromHere = filteredAllSongs.drop(index + 1)
                        onExtractItem(item, false, "Cargando audio...") { song, _ ->
                            onPlayWithQueue(song, remainingFromHere)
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
