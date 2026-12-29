package com.example.musiczui.ui.screens.youtube

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialDropdownMenu
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialRightScrollbar
import com.example.musiczui.ui.components.SpatialScrollToTopButton
import com.example.musiczui.ui.components.spatialOuterGlow
import com.example.musiczui.ui.screens.discovery.DiscoveryTrackMenuItems
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import kotlinx.coroutines.launch

@Composable
internal fun YouTubeSearchResultsSection(
    searchResults: List<YouTubeSearchResult>,
    foundArtist: YouTubeArtistResult?,
    isExtractingStream: Boolean,
    isLoadingMoreSearch: Boolean,
    searchReachedEnd: Boolean,
    currentPlayingSongUrl: String?,
    bottomContentPadding: Dp,
    onLoadMoreSearchResults: () -> Unit,
    onOpenArtist: (YouTubeArtistResult) -> Unit,
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (YouTubeSearchResult) -> Unit,
    onAddToQueue: (YouTubeSearchResult) -> Unit,
    onAddToPlaylist: (YouTubeSearchResult) -> Unit
) {
    val style = LocalSpatialStyle.current
    val searchListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val firstSearchResultUrl = searchResults.firstOrNull()?.url
    LaunchedEffect(foundArtist?.url, firstSearchResultUrl) {
        if (firstSearchResultUrl != null || foundArtist != null) {
            searchListState.scrollToItem(0)
        }
    }

    val shouldLoadMoreYt by remember(searchListState, searchResults.size) {
        derivedStateOf {
            val total = searchListState.layoutInfo.totalItemsCount
            val last = searchListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && searchResults.isNotEmpty() && last >= total - 4
        }
    }

    LaunchedEffect(shouldLoadMoreYt, isLoadingMoreSearch, searchReachedEnd) {
        if (shouldLoadMoreYt && !isLoadingMoreSearch && !searchReachedEnd) {
            onLoadMoreSearchResults()
        }
    }

    val showScrollToTop by remember(searchListState) {
        derivedStateOf { searchListState.firstVisibleItemIndex > 2 }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = searchListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 22.dp, top = 6.dp, bottom = bottomContentPadding)
        ) {
            foundArtist?.let { artistResult ->
                item {
                    SpatialGlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        shape = RoundedCornerShape(20.dp),
                        containerColor = SpatialGlassSurfaceRaised,
                        selected = true,
                        accentColor = style.accentColor,
                        onClick = { onOpenArtist(artistResult) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1C1F2B))
                                    .border(1.dp, SpatialBorderSubtle, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = SpatialTextMuted,
                                    modifier = Modifier.size(26.dp)
                                )
                                AsyncImage(
                                    model = artistResult.thumbnailUrl,
                                    contentDescription = artistResult.name,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = artistResult.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = SpatialTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Artista oficial • Ver discografía",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = style.accentColor
                                )
                            }

                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Abrir artista",
                                tint = style.accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Text(
                        text = "Canciones",
                        style = MaterialTheme.typography.titleMedium,
                        color = SpatialTextPrimary,
                        modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 6.dp)
                    )
                }
            }

            itemsIndexed(
                items = searchResults,
                key = { idx, item -> "${item.url}_$idx" }
            ) { _, item ->
                var menuExpanded by remember { mutableStateOf(false) }
                val isRowPlaying = currentPlayingSongUrl != null && currentPlayingSongUrl == item.url

                SpatialGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.5.dp)
                        .spatialOuterGlow(
                            enabled = isRowPlaying,
                            color = style.accentColor,
                            cornerRadius = 18.dp,
                            spread = 2.8.dp
                        ),
                    shape = RoundedCornerShape(18.dp),
                    containerColor = if (isRowPlaying) SpatialGlassSurfaceRaised.copy(alpha = 0.10f) else SpatialGlassSurfaceRaised.copy(alpha = 0.08f),
                    selected = isRowPlaying,
                    accentColor = style.accentColor,
                    borderWidth = if (isRowPlaying) 1.25.dp else 1.dp,
                    enabled = !isExtractingStream,
                    onClick = {
                        onExtractItem(item, true, "") { song, related ->
                            onPlayYouTubeWithQueue(song, related)
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(82.dp)
                                .height(50.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Color(0xFF1A1D27)),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = item.thumbnailUrl,
                                contentDescription = item.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            if (item.durationText.isNotEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp),
                                    color = SpatialGlassRecessed,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = item.durationText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SpatialFrostWhite,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = SpatialTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.uploader,
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Opciones",
                                    tint = SpatialTextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            SpatialDropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DiscoveryTrackMenuItems(
                                    onPlayNextClick = {
                                        menuExpanded = false
                                        onPlayNext(item)
                                    },
                                    onAddToQueueClick = {
                                        menuExpanded = false
                                        onAddToQueue(item)
                                    },
                                    onAddToPlaylistClick = {
                                        menuExpanded = false
                                        onAddToPlaylist(item)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (isLoadingMoreSearch) {
                item(key = "yt_search_loading_more") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                            .clip(CircleShape),
                        color = style.accentColor,
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }
            } else if (searchReachedEnd && searchResults.isNotEmpty()) {
                item(key = "yt_search_end") {
                    Text(
                        text = "No se encontraron más resultados",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp)
                    )
                }
            }
        }

        SpatialRightScrollbar(
            listState = searchListState,
            itemCount = searchResults.size + (if (foundArtist != null) 1 else 0),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(top = 8.dp, bottom = bottomContentPadding + 8.dp, end = 2.dp)
        )

        SpatialScrollToTopButton(
            visible = showScrollToTop,
            onClick = {
                coroutineScope.launch {
                    searchListState.animateScrollToItem(0)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = bottomContentPadding + 10.dp)
        )
    }
}
