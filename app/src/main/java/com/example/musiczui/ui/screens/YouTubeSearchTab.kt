package com.example.musiczui.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.ArtistNewReleaseBanner
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialDropdownMenu
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialRightScrollbar
import com.example.musiczui.ui.components.SpatialScrollToTopButton
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSectionHeader
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.components.spatialOuterGlow
import com.example.musiczui.util.toSong
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialDangerContainer
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

private data class YouTubeGenreShortcut(
    val label: String,
    val query: String,
    val icon: ImageVector
)

@Composable
private fun YouTubeTrackMenuItems(
    onPlayNextClick: () -> Unit,
    onAddToQueueClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit
) {
    SpatialDropdownItem(
        text = "Reproducir a continuación",
        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
        onClick = onPlayNextClick
    )
    SpatialDropdownItem(
        text = "Agregar al final de la cola",
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        onClick = onAddToQueueClick
    )
    SpatialDropdownItem(
        text = "Agregar a playlist",
        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
        onClick = onAddToPlaylistClick
    )
}

@Composable
fun YouTubeSearchTab(
    ytQuery: String,
    onYtQueryChange: (String) -> Unit,
    isSearching: Boolean,
    isExtractingStream: Boolean,
    searchError: String?,
    onDismissSearchError: () -> Unit,
    searchResults: List<YouTubeSearchResult>,
    foundArtist: YouTubeArtistResult?,
    viewingArtist: YouTubeArtistResult?,
    artistTracks: List<YouTubeSearchResult>,
    artistAlbums: List<YouTubeAlbumResult>,
    artistSingles: List<YouTubeAlbumResult> = emptyList(),
    artistNewRelease: ArtistNewRelease? = null,
    isLoadingArtistDetails: Boolean,
    viewingAllArtistSongs: Boolean = false,
    allArtistSongs: List<YouTubeSearchResult> = emptyList(),
    isLoadingAllArtistSongs: Boolean = false,
    viewingAllArtistAlbums: Boolean = false,
    allArtistAlbums: List<YouTubeAlbumResult> = emptyList(),
    isLoadingAllArtistAlbums: Boolean = false,
    viewingAlbum: YouTubeAlbumResult?,
    albumTracks: List<YouTubeSearchResult>,
    isLoadingAlbumTracks: Boolean,
    onPerformSearchOrExtract: () -> Unit,
    canGoBackSearch: Boolean = false,
    onGoBackSearch: () -> Unit = {},
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onOpenArtist: (YouTubeArtistResult) -> Unit,
    onCloseArtist: () -> Unit,
    onOpenAllArtistSongs: () -> Unit = {},
    onCloseAllArtistSongs: () -> Unit = {},
    onOpenAllArtistAlbums: () -> Unit = {},
    onCloseAllArtistAlbums: () -> Unit = {},
    onOpenAlbum: (YouTubeAlbumResult) -> Unit,
    onCloseAlbum: () -> Unit,
    selectedThemeMode: SpatialThemeMode,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayAlbumTrackWithQueue: (Song, List<YouTubeSearchResult>, List<YouTubeSearchResult>) -> Unit = { song, next, _ ->
        onPlayYouTubeWithQueue(song, next)
    },
    isLoadingMoreSearch: Boolean = false,
    searchReachedEnd: Boolean = false,
    onLoadMoreSearchResults: () -> Unit = {},
    currentPlayingSongUrl: String? = null,
    activePlaybackOrigin: PlaybackOrigin? = null,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    recentSongs: List<YouTubeSearchResult> = emptyList(),
    homeFeed: YouTubeHomeFeed? = null,
    isLoadingHomeFeed: Boolean = false,
    homeFeedError: String? = null,
    onLoadHomeFeed: (Boolean) -> Unit = {},
    cacheMaxMb: Int = 500,
    cacheUsedMb: Float = 0f,
    offlineUsedMb: Float = 0f,
    onSetCacheMaxMb: (Int) -> Unit = {},
    onClearCache: () -> Unit = {},
    onClearOfflineDownloads: () -> Unit = {},
    onClearRecentSongs: () -> Unit = {},
    onOpenGlobalHistory: () -> Unit = {},
    favoriteSongs: List<Song> = emptyList(),
    playlists: List<Playlist> = emptyList(),
    onAddSongToPlaylist: (String, Song) -> Unit = { _, _ -> },
    onCreatePlaylistAndAdd: (String, Song) -> Unit = { _, _ -> },
    savedAlbumUrls: Set<String> = emptySet(),
    onToggleSaveAlbum: (YouTubeAlbumResult) -> Unit = {},
    onAddSongsToPlaylist: (String, List<Song>) -> Unit = { _, _ -> },
    onCreatePlaylistAndAddSongs: (String, List<Song>) -> Unit = { _, _ -> },
    isTabVisible: Boolean = true,
    bottomContentPadding: Dp = 156.dp
) {
    val style = LocalSpatialStyle.current
    var showCacheDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var allArtistSongsFilter by remember(viewingArtist?.url, viewingAllArtistSongs) { mutableStateOf("") }
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }
    var showAddAlbumToPlaylist by remember { mutableStateOf(false) }

    val searchListState = rememberLazyListState()
    val allArtistAlbumsListState = remember(viewingArtist?.url) { LazyListState() }
    val allArtistSongsListState = remember(viewingArtist?.url) { LazyListState() }
    val coroutineScope = rememberCoroutineScope()

    BackHandler(
        enabled = isTabVisible && (
            viewingAlbum != null ||
                viewingAllArtistAlbums ||
                viewingAllArtistSongs ||
                viewingArtist != null
            )
    ) {
        when {
            viewingAlbum != null -> onCloseAlbum()
            viewingAllArtistAlbums -> onCloseAllArtistAlbums()
            viewingAllArtistSongs -> onCloseAllArtistSongs()
            viewingArtist != null -> onCloseArtist()
        }
    }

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

    LaunchedEffect(isTabVisible, favoriteSongs.size, recentSongs.size) {
        if (isTabVisible) {
            onLoadHomeFeed(false)
        }
    }

    val recommendedGenres = remember {
        listOf(
            YouTubeGenreShortcut("Hits del momento", "Hits del Momento", Icons.Rounded.Whatshot),
            YouTubeGenreShortcut("Lo-Fi Beats", "Lo-Fi Beats", Icons.Rounded.Headphones),
            YouTubeGenreShortcut("Rock Clásico", "Rock Clásico", Icons.Rounded.MusicNote),
            YouTubeGenreShortcut("Synthwave", "Synthwave Retrowave", Icons.Rounded.NightlightRound),
            YouTubeGenreShortcut("Reggaeton", "Reggaeton Urbano", Icons.Rounded.GraphicEq),
            YouTubeGenreShortcut("Acústico & Chill", "Acústico & Chill", Icons.Rounded.LocalCafe),
            YouTubeGenreShortcut("EDM & Dance", "EDM & Dance", Icons.Rounded.Bolt),
            YouTubeGenreShortcut("Jazz & Soul", "Jazz & Soul", Icons.Rounded.Piano),
            YouTubeGenreShortcut("Anime OST", "Anime OST", Icons.Rounded.AutoAwesome)
        )
    }

    val favoriteArtists = remember(favoriteSongs) {
        favoriteSongs.map { it.artist }
            .filter { it.isNotBlank() && it != "Varios" && it != "Desconocido" }
            .distinct()
            .take(6)
    }

    val extractAndAction: (YouTubeSearchResult, (Song) -> Unit) -> Unit = { item, action ->
        onExtractItem(item, false, "Cargando audio...") { song, _ ->
            action(song)
        }
    }

    val extractAndAddToPlaylist: (YouTubeSearchResult) -> Unit = { item ->
        extractAndAction(item) { song ->
            songToAddToPlaylist = song
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // --- MODO 1: VISTA DE ÁLBUM / EP ---
        if (viewingAlbum != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = viewingArtist?.name ?: "Búsqueda",
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = onCloseAlbum
                )
                SpatialThemePickerButton(
                    selectedTheme = selectedThemeMode,
                    onSelectTheme = onSelectThemeMode
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomContentPadding)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(164.dp)
                                .shadow(22.dp, RoundedCornerShape(24.dp), spotColor = Color.Black.copy(alpha = 0.7f))
                                .clip(RoundedCornerShape(24.dp))
                                .background(SpatialGlassSurfaceRaised)
                                .border(
                                    1.dp,
                                    Brush.linearGradient(listOf(SpatialBorderLight, SpatialBorderSubtle)),
                                    RoundedCornerShape(24.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Album,
                                contentDescription = null,
                                tint = SpatialTextMuted,
                                modifier = Modifier.size(48.dp)
                            )
                            AsyncImage(
                                model = viewingAlbum.thumbnailUrl,
                                contentDescription = viewingAlbum.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = viewingAlbum.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = SpatialTextPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${viewingAlbum.artist} • ${viewingAlbum.trackCountText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        SpatialActionButton(
                            text = "Reproducir álbum",
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            enabled = albumTracks.isNotEmpty() && !isExtractingStream,
                            modifier = Modifier.fillMaxWidth(0.75f),
                            onClick = {
                                if (albumTracks.isNotEmpty()) {
                                    val first = albumTracks.first()
                                    val rest = albumTracks.drop(1)
                                    onExtractItem(first, false, "Reproduciendo álbum...") { song, _ ->
                                        onPlayYouTubeWithQueue(song, rest)
                                    }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val isAlbumSaved = viewingAlbum.url in savedAlbumUrls
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpatialPillChip(
                                label = if (isAlbumSaved) "Guardado" else "Guardar",
                                icon = if (isAlbumSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
                                selected = isAlbumSaved,
                                accentColor = style.accentColor,
                                onClick = { onToggleSaveAlbum(viewingAlbum) }
                            )
                            SpatialPillChip(
                                label = "A playlist",
                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                selected = false,
                                enabled = albumTracks.isNotEmpty(),
                                onClick = { showAddAlbumToPlaylist = true }
                            )
                        }

                        if (isLoadingAlbumTracks) {
                            Spacer(modifier = Modifier.height(14.dp))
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

                itemsIndexed(
                    items = albumTracks,
                    key = { idx, item -> "alb_${item.url}_$idx" }
                ) { index, item ->
                    SpatialSongRowCard(
                        title = item.title,
                        subtitle = viewingAlbum.artist,
                        artworkUri = item.thumbnailUrl ?: viewingAlbum.thumbnailUrl,
                        isPlaying = currentPlayingSongUrl != null && currentPlayingSongUrl == item.url,
                        leadingIndex = index + 1,
                        trailingBadge = item.durationText,
                        onClick = {
                            if (!isExtractingStream) {
                                val previousTracks = albumTracks.subList(0, index).toList()
                                val nextTracks = albumTracks.drop(index + 1)
                                onExtractItem(item, false, "") { song, _ ->
                                    onPlayAlbumTrackWithQueue(song, nextTracks, previousTracks)
                                }
                            }
                        },
                        menuContent = { dismissMenu ->
                            YouTubeTrackMenuItems(
                                onPlayNextClick = {
                                    dismissMenu()
                                    extractAndAction(item, onPlayNext)
                                },
                                onAddToQueueClick = {
                                    dismissMenu()
                                    extractAndAction(item, onAddToQueue)
                                },
                                onAddToPlaylistClick = {
                                    dismissMenu()
                                    extractAndAddToPlaylist(item)
                                }
                            )
                        }
                    )
                }
            }
        }
        // --- MODO 2B: DISCOGRAFÍA COMPLETA DEL ARTISTA (ÁLBUMES, EPs Y SENCILLOS) ---
        else if (viewingArtist != null && viewingAllArtistAlbums) {
            val singleOrEpRegex = remember { Regex("""\b(sencillo|single|ep)\b""", RegexOption.IGNORE_CASE) }
            val fullAlbumsSection = remember(allArtistAlbums) {
                allArtistAlbums.filterNot { singleOrEpRegex.containsMatchIn(it.trackCountText) }
            }
            val fullSinglesSection = remember(allArtistAlbums) {
                allArtistAlbums.filter { singleOrEpRegex.containsMatchIn(it.trackCountText) }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = viewingArtist.name,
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
                state = allArtistAlbumsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding)
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)) {
                        Text(
                            text = "Álbumes y EPs",
                            style = MaterialTheme.typography.headlineSmall,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isLoadingAllArtistAlbums) {
                                "Cargando discografía verificada de YouTube Music..."
                            } else {
                                "${allArtistAlbums.size} lanzamientos oficiales"
                            },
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
                    }
                }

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
                        key = { row -> "all_alb_row_${row.first().url}" }
                    ) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            for (album in rowItems) {
                                val isAlbumActive = activePlaybackOrigin?.kind == PlaybackOriginKind.YOUTUBE_ALBUM &&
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
                        key = { row -> "all_sng_row_${row.first().url}" }
                    ) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            for (single in rowItems) {
                                val isSingleActive = activePlaybackOrigin?.kind == PlaybackOriginKind.YOUTUBE_ALBUM &&
                                    activePlaybackOrigin.album?.url == single.url
                                SpatialSquareMediaCard(
                                    title = single.title,
                                    subtitle = single.trackCountText,
                                    artworkModel = single.thumbnailUrl,
                                    fallbackIcon = Icons.Rounded.Album,
                                    isActive = isSingleActive,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpenAlbum(single) }
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (!isLoadingAllArtistAlbums && allArtistAlbums.isEmpty()) {
                    item {
                        Text(
                            text = "No se encontraron álbumes ni sencillos para este artista.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SpatialTextMuted,
                            modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp)
                        )
                    }
                }
            }
        }
        // --- MODO 2C: TODAS LAS CANCIONES OFICIALES DEL ARTISTA ---
        else if (viewingArtist != null && viewingAllArtistSongs) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = viewingArtist.name,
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
                state = allArtistSongsListState,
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
                            text = "Todas las canciones",
                            style = MaterialTheme.typography.headlineSmall,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isLoadingAllArtistSongs) {
                                "Cargando catálogo completo de YouTube Music..."
                            } else if (allArtistSongsFilter.isNotBlank()) {
                                "${filteredAllSongs.size} de ${allArtistSongs.size} canciones"
                            } else {
                                "${allArtistSongs.size} canciones oficiales"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        SpatialSearchBar(
                            query = allArtistSongsFilter,
                            onQueryChange = { allArtistSongsFilter = it },
                            placeholder = "Filtrar en ${viewingArtist.name}...",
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
                                        onExtractItem(first, false, "Reproduciendo canciones...") { song, _ ->
                                            onPlayYouTubeWithQueue(song, rest)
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
                                            onPlayYouTubeWithQueue(song, rest)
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
                                "No se encontraron canciones para este artista."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = SpatialTextSecondary,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp)
                        )
                    }
                }

                itemsIndexed(
                    items = filteredAllSongs,
                    key = { idx, item -> "all_song_${item.url}_$idx" }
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
                                    onPlayYouTubeWithQueue(song, remainingFromHere)
                                }
                            }
                        },
                        menuContent = { dismissMenu ->
                            YouTubeTrackMenuItems(
                                onPlayNextClick = {
                                    dismissMenu()
                                    extractAndAction(item, onPlayNext)
                                },
                                onAddToQueueClick = {
                                    dismissMenu()
                                    extractAndAction(item, onAddToQueue)
                                },
                                onAddToPlaylistClick = {
                                    dismissMenu()
                                    extractAndAddToPlaylist(item)
                                }
                            )
                        }
                    )
                }

                if (!isLoadingAllArtistSongs && allArtistSongs.isEmpty()) {
                    item {
                        Text(
                            text = "No se encontraron canciones para este artista.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SpatialTextMuted,
                            modifier = Modifier.padding(vertical = 24.dp, horizontal = 18.dp)
                        )
                    }
                }
            }
        }
        // --- MODO 2: PERFIL DEL ARTISTA ---
        else if (viewingArtist != null) {
            val previewReleases = remember(artistAlbums, artistSingles) {
                (artistAlbums + artistSingles).distinctBy { it.url }.take(12)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = "Búsqueda",
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = onCloseArtist
                )
                SpatialThemePickerButton(
                    selectedTheme = selectedThemeMode,
                    onSelectTheme = onSelectThemeMode
                )
            }

            LazyColumn(
                state = allArtistSongsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .shadow(20.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.7f))
                                .clip(CircleShape)
                                .background(SpatialGlassSurfaceRaised)
                                .border(
                                    1.5.dp,
                                    Brush.linearGradient(listOf(SpatialBorderLight, SpatialBorderSubtle)),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = SpatialTextMuted,
                                modifier = Modifier.size(44.dp)
                            )
                            AsyncImage(
                                model = viewingArtist.thumbnailUrl,
                                contentDescription = viewingArtist.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = viewingArtist.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = SpatialTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        SpatialGlassSurface(
                            shape = CircleShape,
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = style.accentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Artista oficial • YouTube Music",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SpatialTextSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SpatialActionButton(
                                text = "Populares",
                                icon = Icons.Rounded.PlayArrow,
                                primary = true,
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val first = artistTracks.first()
                                        val rest = artistTracks.drop(1)
                                        onExtractItem(first, false, "Reproduciendo canciones...") { song, _ ->
                                            onPlayYouTubeWithQueue(song, rest)
                                        }
                                    }
                                }
                            )

                            SpatialActionButton(
                                text = "Aleatorio",
                                icon = Icons.Rounded.Shuffle,
                                primary = false,
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val shuffled = artistTracks.shuffled()
                                        val first = shuffled.first()
                                        val rest = shuffled.drop(1)
                                        onExtractItem(first, false, "Reproduciendo aleatorio...") { song, _ ->
                                            onPlayYouTubeWithQueue(song, rest)
                                        }
                                    }
                                }
                            )
                        }

                        if (isLoadingArtistDetails) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                                color = style.accentColor,
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                        }
                        artistNewRelease?.let { latest ->
                            Spacer(modifier = Modifier.height(14.dp))
                            ArtistNewReleaseBanner(
                                badgeTitle = latest.badgeTitle,
                                releaseTitle = latest.title,
                                thumbnailUrl = latest.thumbnailUrl,
                                onClick = {
                                    when {
                                        latest.targetAlbum != null -> onOpenAlbum(latest.targetAlbum)
                                        latest.targetSong != null && !isExtractingStream -> {
                                            onExtractItem(latest.targetSong, true, "Cargando nuevo lanzamiento...") { song, related ->
                                                onPlayYouTubeWithQueue(song, related)
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                if (previewReleases.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Álbumes y EPs",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = SpatialTextPrimary
                                )
                                TextButton(onClick = onOpenAllArtistAlbums) {
                                    Text(
                                        text = "Mostrar más",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = style.accentColor
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Ver todos los álbumes y EPs",
                                        tint = style.accentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(previewReleases, key = { "alb_card_${it.url}" }) { album ->
                                    val isAlbumActive = activePlaybackOrigin?.kind == PlaybackOriginKind.YOUTUBE_ALBUM &&
                                        activePlaybackOrigin.album?.url == album.url
                                    SpatialSquareMediaCard(
                                        title = album.title,
                                        subtitle = album.trackCountText,
                                        artworkModel = album.thumbnailUrl,
                                        fallbackIcon = Icons.Rounded.Album,
                                        isActive = isAlbumActive,
                                        modifier = Modifier.width(142.dp),
                                        onClick = { onOpenAlbum(album) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (artistTracks.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Canciones populares",
                                style = MaterialTheme.typography.titleLarge,
                                color = SpatialTextPrimary
                            )
                            TextButton(onClick = onOpenAllArtistSongs) {
                                Text(
                                    text = "Mostrar más",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = style.accentColor
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Ver todas las canciones",
                                    tint = style.accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = artistTracks,
                        key = { idx, item -> "art_${item.url}_$idx" }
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
                                    onExtractItem(item, true, "Cargando audio...") { song, related ->
                                        onPlayYouTubeWithQueue(song, related)
                                    }
                                }
                            },
                            menuContent = { dismissMenu ->
                                YouTubeTrackMenuItems(
                                    onPlayNextClick = {
                                        dismissMenu()
                                        extractAndAction(item, onPlayNext)
                                    },
                                    onAddToQueueClick = {
                                        dismissMenu()
                                        extractAndAction(item, onAddToQueue)
                                    },
                                    onAddToPlaylistClick = {
                                        dismissMenu()
                                        extractAndAddToPlaylist(item)
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
        // --- MODO 3: BUSCADOR Y DESCUBRIMIENTO ---
        else {
            SpatialSectionHeader(
                eyebrow = "Streaming sin anuncios",
                title = "YouTube",
                subtitle = "Busca música, artistas o pega enlaces",
                actions = {
                    SpatialGlassIconButton(
                        onClick = onOpenGlobalHistory,
                        icon = Icons.Rounded.History,
                        contentDescription = "Historial global",
                        size = 40.dp,
                        iconSize = 19.dp
                    )
                    SpatialGlassIconButton(
                        onClick = { showCacheDialog = true },
                        icon = Icons.Rounded.Storage,
                        contentDescription = "Caché de YouTube",
                        size = 40.dp,
                        iconSize = 18.dp
                    )
                    SpatialThemePickerButton(
                        selectedTheme = selectedThemeMode,
                        onSelectTheme = onSelectThemeMode
                    )
                }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpatialSearchBar(
                    query = ytQuery,
                    onQueryChange = onYtQueryChange,
                    placeholder = "Canción, artista o playlist...",
                    leadingIcon = Icons.Rounded.Search,
                    onSearchAction = onPerformSearchOrExtract,
                    modifier = Modifier.weight(1f)
                )

                val canBack = canGoBackSearch && !isSearching
                SpatialGlassIconButton(
                    onClick = onGoBackSearch,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Retroceder en YouTube",
                    size = 44.dp,
                    iconSize = 19.dp,
                    enabled = canBack,
                    tint = if (canBack) SpatialTextPrimary else SpatialTextMuted.copy(alpha = 0.45f)
                )

                val canSearch = ytQuery.isNotBlank() && !isSearching && !isExtractingStream
                SpatialGlassIconButton(
                    onClick = onPerformSearchOrExtract,
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Buscar en YouTube",
                    size = 44.dp,
                    iconSize = 20.dp,
                    selected = canSearch,
                    enabled = canSearch,
                    tint = if (canSearch) SpatialObsidian else SpatialTextMuted,
                    containerColor = if (canSearch) SpatialFrostWhite else SpatialGlassSurfaceRaised
                )
            }

            if (isSearching || isExtractingStream) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                        .clip(CircleShape),
                    color = style.accentColor,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )
            }

            if (searchResults.isEmpty() && foundArtist == null && !isSearching) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                ) {
                    searchError?.let { errorText ->
                        item {
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(22.dp),
                                containerColor = SpatialDangerContainer,
                                accentColor = SpatialDanger,
                                selected = true
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = SpatialDanger,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = errorText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SpatialTextPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SpatialPillChip(
                                            label = "Reintentar",
                                            icon = Icons.Rounded.Refresh,
                                            selected = false,
                                            enabled = ytQuery.isNotBlank() && !isSearching && !isExtractingStream,
                                            onClick = onPerformSearchOrExtract
                                        )
                                        TextButton(onClick = onDismissSearchError) {
                                            Text("Cerrar", color = SpatialTextSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (recentSongs.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = SpatialTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Escuchadas recientemente",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SpatialTextPrimary
                                    )
                                }
                                TextButton(onClick = onClearRecentSongs) {
                                    Text(
                                        text = "Borrar",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SpatialTextMuted
                                    )
                                }
                            }
                        }

                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(recentSongs, key = { "recent_${it.url}" }) { songItem ->
                                    SpatialSquareMediaCard(
                                        title = songItem.title,
                                        subtitle = songItem.uploader,
                                        artworkModel = songItem.thumbnailUrl,
                                        modifier = Modifier.width(138.dp),
                                        onClick = {
                                            if (!isExtractingStream) {
                                                onExtractItem(songItem, true, "Cargando audio...") { song, related ->
                                                    onPlayYouTubeWithQueue(song, related)
                                                }
                                            }
                                        },
                                        overlayBadge = {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(8.dp)
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(style.dockSurfaceColor)
                                                    .border(1.dp, SpatialBorderSubtle, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = SpatialFrostWhite,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // --- FEED PERSONALIZADO (NIVEL 1 + 2 + DESCUBRIMIENTO SIN ARTISTA SEMILLA) ---
                    val hasFeedContent = homeFeed != null && !homeFeed.isEmpty
                    if (hasFeedContent || isLoadingHomeFeed || homeFeedError != null) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 14.dp, top = 16.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = style.accentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Para ti",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = SpatialTextPrimary
                                        )
                                    }
                                    Text(
                                        text = if (isLoadingHomeFeed) {
                                            "Actualizando recomendaciones según lo que escuchas..."
                                        } else {
                                            "Recomendaciones locales + YouTube Music"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SpatialTextMuted
                                    )
                                }
                                SpatialGlassIconButton(
                                    onClick = { onLoadHomeFeed(true) },
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = "Actualizar recomendaciones",
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                    enabled = !isLoadingHomeFeed,
                                    tint = if (isLoadingHomeFeed) SpatialTextMuted else style.accentColor
                                )
                            }
                        }

                        if (isLoadingHomeFeed) {
                            item {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 6.dp)
                                        .clip(CircleShape),
                                    color = style.accentColor,
                                    trackColor = Color.White.copy(alpha = 0.14f)
                                )
                            }
                        }

                        if (!hasFeedContent && !isLoadingHomeFeed && homeFeedError != null) {
                            item {
                                SpatialGlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    containerColor = SpatialGlassSurfaceRaised
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = homeFeedError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SpatialTextSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { onLoadHomeFeed(true) }) {
                                            Text("Reintentar", color = style.accentColor)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (homeFeed != null && homeFeed.quickPicks.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = "Selección rápida",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SpatialTextPrimary
                                )
                                Text(
                                    text = "Basado en tus canciones con mayor afinidad",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SpatialTextMuted
                                )
                            }
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(homeFeed.quickPicks, key = { "qp_${it.url}" }) { songItem ->
                                    SpatialSquareMediaCard(
                                        title = songItem.title,
                                        subtitle = songItem.uploader,
                                        artworkModel = songItem.thumbnailUrl,
                                        modifier = Modifier.width(138.dp),
                                        onClick = {
                                            if (!isExtractingStream) {
                                                onExtractItem(songItem, true, "Iniciando radio...") { song, related ->
                                                    onPlayYouTubeWithQueue(song, related)
                                                }
                                            }
                                        },
                                        overlayBadge = {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(8.dp)
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(style.dockSurfaceColor)
                                                    .border(1.dp, SpatialBorderSubtle, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = SpatialFrostWhite,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (homeFeed != null &&
                        !homeFeed.becauseArtistName.isNullOrBlank() &&
                        (homeFeed.becauseArtistSongs.isNotEmpty() || homeFeed.relatedArtists.isNotEmpty())
                    ) {
                        val seedArtistLabel = homeFeed.becauseArtistName
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = "Porque escuchaste a $seedArtistLabel",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SpatialTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Nuevos artistas con estilo similar • sin $seedArtistLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = style.accentColor.copy(alpha = 0.9f)
                                )
                            }
                        }

                        if (homeFeed.becauseArtistSongs.isNotEmpty()) {
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(homeFeed.becauseArtistSongs, key = { "bc_${it.url}" }) { songItem ->
                                        SpatialSquareMediaCard(
                                            title = songItem.title,
                                            subtitle = songItem.uploader,
                                            artworkModel = songItem.thumbnailUrl,
                                            modifier = Modifier.width(138.dp),
                                            onClick = {
                                                if (!isExtractingStream) {
                                                    onExtractItem(songItem, true, "Cargando descubrimiento...") { song, related ->
                                                        onPlayYouTubeWithQueue(song, related)
                                                    }
                                                }
                                            },
                                            overlayBadge = {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(8.dp)
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(style.dockSurfaceColor)
                                                        .border(1.dp, SpatialBorderSubtle, CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = null,
                                                        tint = SpatialFrostWhite,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (homeFeed.relatedArtists.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Artistas similares para descubrir",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SpatialTextSecondary,
                                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 6.dp)
                                )
                            }
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(homeFeed.relatedArtists, key = { "rel_${it.url}" }) { relArtist ->
                                        SpatialGlassSurface(
                                            modifier = Modifier.width(96.dp),
                                            shape = RoundedCornerShape(18.dp),
                                            containerColor = style.menuSurfaceColor.copy(alpha = 0.68f),
                                            onClick = { onOpenArtist(relArtist) }
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(64.dp)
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
                                                        model = relArtist.thumbnailUrl,
                                                        contentDescription = relArtist.name,
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = relArtist.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SpatialTextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (homeFeed != null && homeFeed.moreForYou.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = "Basado en tus gustos",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SpatialTextPrimary
                                )
                                Text(
                                    text = "Mezcla variada sin repetir canciones recientes",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SpatialTextMuted
                                )
                            }
                        }
                        itemsIndexed(
                            items = homeFeed.moreForYou,
                            key = { idx, item -> "mfy_${item.url}_$idx" }
                        ) { _, songItem ->
                            SpatialSongRowCard(
                                title = songItem.title,
                                subtitle = songItem.uploader,
                                artworkUri = songItem.thumbnailUrl,
                                isPlaying = false,
                                trailingBadge = songItem.durationText,
                                modifier = Modifier.padding(horizontal = 14.dp),
                                onClick = {
                                    if (!isExtractingStream) {
                                        onExtractItem(songItem, true, "Cargando audio...") { song, related ->
                                            onPlayYouTubeWithQueue(song, related)
                                        }
                                    }
                                },
                                menuContent = { dismissMenu ->
                                    YouTubeTrackMenuItems(
                                        onPlayNextClick = {
                                            dismissMenu()
                                            extractAndAction(songItem, onPlayNext)
                                        },
                                        onAddToQueueClick = {
                                            dismissMenu()
                                            extractAndAction(songItem, onAddToQueue)
                                        },
                                        onAddToPlaylistClick = {
                                            dismissMenu()
                                            extractAndAddToPlaylist(songItem)
                                        }
                                    )
                                }
                            )
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp)
                        ) {
                            Text(
                                text = "Explorar por estilo",
                                style = MaterialTheme.typography.titleMedium,
                                color = SpatialTextPrimary
                            )
                            Text(
                                text = "Toca una categoría para iniciar radio al instante",
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextMuted
                            )
                        }
                    }

                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(recommendedGenres) { genre ->
                                SpatialPillChip(
                                    label = genre.label,
                                    icon = genre.icon,
                                    selected = false,
                                    onClick = {
                                        onYtQueryChange(genre.query)
                                        onPerformSearchOrExtract()
                                    }
                                )
                            }
                        }
                    }

                    if (favoriteArtists.isNotEmpty()) {
                        item {
                            Text(
                                text = "Tus artistas favoritos",
                                style = MaterialTheme.typography.titleMedium,
                                color = SpatialTextPrimary,
                                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp)
                            )
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(favoriteArtists) { artist ->
                                    SpatialPillChip(
                                        label = artist,
                                        icon = Icons.Rounded.Person,
                                        selected = false,
                                        onClick = {
                                            onYtQueryChange(artist)
                                            onPerformSearchOrExtract()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp),
                            shape = RoundedCornerShape(22.dp),
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SpatialGlassSurface(
                                    modifier = Modifier.size(40.dp),
                                    shape = CircleShape,
                                    containerColor = SpatialGlassSurfaceRaised
                                ) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = style.accentColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Motor Hi-Fi + Pre-búfer Continuo",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = SpatialTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Pre-carga inteligente de la siguiente pista y caché persistente para escuchar sin pausas ni cortes.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SpatialTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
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
                                        YouTubeTrackMenuItems(
                                            onPlayNextClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onPlayNext)
                                            },
                                            onAddToQueueClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onAddToQueue)
                                            },
                                            onAddToPlaylistClick = {
                                                menuExpanded = false
                                                extractAndAddToPlaylist(item)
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
        }
    }

    if (showHistoryDialog) {
        SpatialDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = "Historial de YouTube",
            subtitle = if (recentSongs.isEmpty()) "Sin reproducciones recientes" else "${recentSongs.size} canciones escuchadas",
            icon = Icons.Rounded.History,
            content = {
                if (recentSongs.isEmpty()) {
                    Text(
                        text = "Las canciones que escuches en YouTube aparecerán aquí para volver a reproducirlas rápido.",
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
                        items(recentSongs, key = { "dlg_hist_${it.url}" }) { item ->
                            SpatialSongRowCard(
                                title = item.title,
                                subtitle = item.uploader,
                                artworkUri = item.thumbnailUrl,
                                isPlaying = false,
                                onClick = {
                                    if (!isExtractingStream) {
                                        showHistoryDialog = false
                                        onExtractItem(item, true, "Cargando audio...") { song, related ->
                                            onPlayYouTubeWithQueue(song, related)
                                        }
                                    }
                                },
                                menuContent = { dismissMenu ->
                                    YouTubeTrackMenuItems(
                                        onPlayNextClick = {
                                            dismissMenu()
                                            extractAndAction(item, onPlayNext)
                                        },
                                        onAddToQueueClick = {
                                            dismissMenu()
                                            extractAndAction(item, onAddToQueue)
                                        },
                                        onAddToPlaylistClick = {
                                            dismissMenu()
                                            extractAndAddToPlaylist(item)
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
                TextButton(onClick = { showHistoryDialog = false }) {
                    Text("Cerrar", color = SpatialTextSecondary)
                }
            }
        )
    }

    if (showCacheDialog) {
        CacheSettingsDialog(
            cacheMaxMb = cacheMaxMb,
            cacheUsedMb = cacheUsedMb,
            offlineUsedMb = offlineUsedMb,
            onSetCacheMaxMb = onSetCacheMaxMb,
            onClearCache = onClearCache,
            onClearOfflineDownloads = onClearOfflineDownloads,
            onDismiss = { showCacheDialog = false }
        )
    }

    songToAddToPlaylist?.let { pendingSong ->
        AddToPlaylistDialog(
            song = pendingSong,
            playlists = playlists,
            onDismiss = { songToAddToPlaylist = null },
            onAddToPlaylist = onAddSongToPlaylist,
            onCreatePlaylistAndAdd = onCreatePlaylistAndAdd
        )
    }

    if (showAddAlbumToPlaylist && viewingAlbum != null && albumTracks.isNotEmpty()) {
        val albumSongs = remember(albumTracks) { albumTracks.map { it.toSong() } }
        AddAlbumToPlaylistDialog(
            albumTitle = viewingAlbum.title,
            songs = albumSongs,
            playlists = playlists,
            onDismiss = { showAddAlbumToPlaylist = false },
            onAddSongsToPlaylist = onAddSongsToPlaylist,
            onCreatePlaylistAndAddSongs = onCreatePlaylistAndAddSongs
        )
    }
}
