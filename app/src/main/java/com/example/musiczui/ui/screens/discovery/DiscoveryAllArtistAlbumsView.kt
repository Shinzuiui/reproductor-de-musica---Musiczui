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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

@Composable
fun DiscoveryAllArtistAlbumsView(
    artistKey: String,
    artistName: String,
    allArtistAlbums: List<YouTubeAlbumResult>,
    isLoadingAllArtistAlbums: Boolean,
    activePlaybackOrigin: PlaybackOrigin?,
    albumOriginKind: PlaybackOriginKind,
    selectedThemeMode: SpatialThemeMode,
    bottomContentPadding: Dp,
    title: String,
    loadingSubtitle: String,
    loadedSubtitle: (Int) -> String,
    keyPrefix: String,
    splitSinglesAndEps: Boolean = false,
    emptyStateMessage: String? = null,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onCloseAllArtistAlbums: () -> Unit,
    onOpenAlbum: (YouTubeAlbumResult) -> Unit
) {
    val style = LocalSpatialStyle.current
    val listState = remember(artistKey) { LazyListState() }
    val singleOrEpRegex = remember { Regex("""\b(sencillo|single|ep)\b""", RegexOption.IGNORE_CASE) }
    val fullAlbumsSection = remember(allArtistAlbums, splitSinglesAndEps) {
        if (splitSinglesAndEps) allArtistAlbums.filterNot { singleOrEpRegex.containsMatchIn(it.trackCountText) }
        else allArtistAlbums
    }
    val fullSinglesSection = remember(allArtistAlbums, splitSinglesAndEps) {
        if (splitSinglesAndEps) allArtistAlbums.filter { singleOrEpRegex.containsMatchIn(it.trackCountText) }
        else emptyList()
    }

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
            onClick = onCloseAllArtistAlbums
        )
        SpatialThemePickerButton(
            selectedTheme = selectedThemeMode,
            onSelectTheme = onSelectThemeMode
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = SpatialTextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isLoadingAllArtistAlbums) loadingSubtitle else loadedSubtitle(allArtistAlbums.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary
                )
                if (isLoadingAllArtistAlbums) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape),
                        color = style.accentColor,
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }
                if (!splitSinglesAndEps) {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }

        if (splitSinglesAndEps) {
            if (fullAlbumsSection.isNotEmpty()) {
                item {
                    Text(
                        text = "Álbumes (${fullAlbumsSection.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = SpatialTextPrimary,
                        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp, start = 2.dp)
                    )
                }
                items(
                    items = fullAlbumsSection.chunked(2),
                    key = { row -> "${keyPrefix}_alb_row_${row.first().url}" }
                ) { rowItems ->
                    AlbumGridRow(
                        rowItems = rowItems,
                        activePlaybackOrigin = activePlaybackOrigin,
                        albumOriginKind = albumOriginKind,
                        onOpenAlbum = onOpenAlbum
                    )
                }
            }

            if (fullSinglesSection.isNotEmpty()) {
                item {
                    Text(
                        text = "Sencillos y EPs (${fullSinglesSection.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = SpatialTextPrimary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp, start = 2.dp)
                    )
                }
                items(
                    items = fullSinglesSection.chunked(2),
                    key = { row -> "${keyPrefix}_sng_row_${row.first().url}" }
                ) { rowItems ->
                    AlbumGridRow(
                        rowItems = rowItems,
                        activePlaybackOrigin = activePlaybackOrigin,
                        albumOriginKind = albumOriginKind,
                        onOpenAlbum = onOpenAlbum
                    )
                }
            }

            if (!isLoadingAllArtistAlbums && allArtistAlbums.isEmpty() && emptyStateMessage != null) {
                item {
                    Text(
                        text = emptyStateMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SpatialTextMuted,
                        modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp)
                    )
                }
            }
        } else {
            items(
                items = allArtistAlbums.chunked(2),
                key = { row -> "${keyPrefix}_alb_${row.first().url}" }
            ) { rowItems ->
                AlbumGridRow(
                    rowItems = rowItems,
                    activePlaybackOrigin = activePlaybackOrigin,
                    albumOriginKind = albumOriginKind,
                    onOpenAlbum = onOpenAlbum
                )
            }
        }
    }
}

@Composable
private fun AlbumGridRow(
    rowItems: List<YouTubeAlbumResult>,
    activePlaybackOrigin: PlaybackOrigin?,
    albumOriginKind: PlaybackOriginKind,
    onOpenAlbum: (YouTubeAlbumResult) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        for (album in rowItems) {
            val isAlbumActive = activePlaybackOrigin?.kind == albumOriginKind &&
                activePlaybackOrigin.album?.url == album.url
            SpatialSquareMediaCard(
                title = album.title,
                subtitle = album.trackCountText,
                artworkModel = album.thumbnailUrl,
                fallbackIcon = Icons.Rounded.Album,
                isActive = isAlbumActive,
                modifier = Modifier.weight(1f),
                onClick = { onOpenAlbum(album) }
            )
        }
        if (rowItems.size == 1) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
