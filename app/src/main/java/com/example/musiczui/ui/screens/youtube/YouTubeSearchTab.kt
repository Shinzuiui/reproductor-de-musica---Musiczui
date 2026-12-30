package com.example.musiczui.ui.screens.youtube

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSectionHeader
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.screens.AddAlbumToPlaylistDialog
import com.example.musiczui.ui.screens.AddToPlaylistDialog
import com.example.musiczui.ui.screens.CacheSettingsDialog
import com.example.musiczui.ui.screens.discovery.DiscoveryAlbumDetailView
import com.example.musiczui.ui.screens.discovery.DiscoveryAllArtistAlbumsView
import com.example.musiczui.ui.screens.discovery.DiscoveryAllArtistSongsView
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.util.toSong
import com.example.musiczui.viewmodel.controllers.AppMaintenanceController
import com.example.musiczui.viewmodel.controllers.LibraryController
import com.example.musiczui.viewmodel.controllers.PlaybackController
import com.example.musiczui.viewmodel.controllers.YouTubeBrowseController

@Composable
fun YouTubeSearchTab(
    youtube: YouTubeBrowseController,
    playback: PlaybackController,
    library: LibraryController,
    maintenance: AppMaintenanceController,
    onOpenGlobalHistory: () -> Unit = {},
    isTabVisible: Boolean = true,
    bottomContentPadding: Dp = 156.dp
) {
    val style = LocalSpatialStyle.current
    var showCacheDialog by remember { mutableStateOf(false) }
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }
    var showAddAlbumToPlaylist by remember { mutableStateOf(false) }

    val viewingAlbum = youtube.ytViewingAlbum
    val viewingArtist = youtube.ytViewingArtist
    val viewingAllArtistAlbums = youtube.ytViewingAllArtistAlbums
    val viewingAllArtistSongs = youtube.ytViewingAllArtistSongs
    val albumTracks = youtube.ytAlbumTracks
    val recentSongs = youtube.recentYouTubeSongs
    val isExtractingStream = youtube.ytIsExtractingStream

    val searchListState = rememberLazyListState()
    val artistProfileListState = remember(viewingArtist?.url) { LazyListState() }
    val allArtistAlbumsListState = remember(viewingArtist?.url) { LazyListState() }
    val allArtistSongsListState = remember(viewingArtist?.url) { LazyListState() }
    var allArtistSongsFilter by remember(viewingArtist?.url, viewingAllArtistSongs) { mutableStateOf("") }

    val firstSearchResultUrl = youtube.ytSearchResults.firstOrNull()?.url
    LaunchedEffect(youtube.ytFoundArtist?.url, firstSearchResultUrl) {
        if (firstSearchResultUrl != null || youtube.ytFoundArtist != null) {
            searchListState.scrollToItem(0)
        }
    }

    val savedAlbumUrls by remember(library) {
        derivedStateOf { library.savedAlbums.mapTo(HashSet()) { it.url } }
    }

    BackHandler(
        enabled = isTabVisible && (
            viewingAlbum != null ||
                viewingAllArtistAlbums ||
                viewingAllArtistSongs ||
                viewingArtist != null
            )
    ) {
        when {
            viewingAlbum != null -> youtube.closeYouTubeAlbum()
            viewingAllArtistAlbums -> youtube.closeAllArtistAlbums()
            viewingAllArtistSongs -> youtube.closeAllArtistSongs()
            viewingArtist != null -> youtube.closeYouTubeArtist()
        }
    }

    LaunchedEffect(isTabVisible, library.favoriteSongs.size, recentSongs.size) {
        if (isTabVisible) {
            youtube.loadYouTubeHomeFeedIfNeeded(false)
        }
    }

    val performSearchOrExtract: () -> Unit = {
        youtube.submitYouTubeSearchOrUrl { song, pending ->
            playback.playYouTubeWithQueue(song, pending)
            maintenance.updatePlayerSheetOpen(true)
        }
    }

    val playYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit = { song, pending ->
        val origin = when {
            youtube.ytViewingAlbum != null -> PlaybackOrigin(
                PlaybackOriginKind.YOUTUBE_ALBUM,
                youtube.ytViewingAlbum!!.title,
                album = youtube.ytViewingAlbum
            )
            youtube.ytViewingArtist != null -> PlaybackOrigin(
                PlaybackOriginKind.YOUTUBE_ARTIST,
                youtube.ytViewingArtist!!.name,
                artist = youtube.ytViewingArtist
            )
            youtube.ytSearchResults.isNotEmpty() || youtube.ytQuery.isNotBlank() ->
                PlaybackOrigin(PlaybackOriginKind.YOUTUBE_SEARCH, "YouTube")
            else -> PlaybackOrigin(PlaybackOriginKind.YOUTUBE_HOME, "YouTube Music")
        }
        playback.updatePlaybackOrigin(origin)
        playback.playYouTubeWithQueue(song, pending)
        maintenance.updatePlayerSheetOpen(true)
    }

    val playAlbumTrackWithQueue: (Song, List<YouTubeSearchResult>, List<YouTubeSearchResult>) -> Unit =
        { song, nextTracks, previousTracks ->
            val origin = when {
                youtube.ytViewingAlbum != null -> PlaybackOrigin(
                    PlaybackOriginKind.YOUTUBE_ALBUM,
                    youtube.ytViewingAlbum!!.title,
                    album = youtube.ytViewingAlbum
                )
                else -> PlaybackOrigin(PlaybackOriginKind.YOUTUBE_SEARCH, "YouTube")
            }
            playback.updatePlaybackOrigin(origin)
            playback.playYouTubeWithQueue(
                firstSong = song,
                pendingTracks = nextTracks,
                previousTracks = previousTracks,
                shuffleAlbum = playback.isShuffleEnabled
            )
            maintenance.updatePlayerSheetOpen(true)
        }

    val extractAndAction: (YouTubeSearchResult, (Song) -> Unit) -> Unit = { item, action ->
        youtube.launchYouTubeItemExtraction(item, false, "Cargando audio...") { song, _ ->
            action(song)
        }
    }
    val onPlayNextItem: (YouTubeSearchResult) -> Unit = { extractAndAction(it, playback::playNextInQueue) }
    val onAddToQueueItem: (YouTubeSearchResult) -> Unit = { extractAndAction(it, playback::addToEndOfQueue) }
    val onAddToPlaylistItem: (YouTubeSearchResult) -> Unit = { item ->
        extractAndAction(item) { song -> songToAddToPlaylist = song }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // --- MODO 1: VISTA DE ÁLBUM / EP ---
        if (viewingAlbum != null) {
            DiscoveryAlbumDetailView(
                viewingAlbum = viewingAlbum,
                viewingArtistName = viewingArtist?.name,
                albumTracks = albumTracks,
                isLoadingAlbumTracks = youtube.ytIsLoadingAlbumTracks,
                isExtractingStream = isExtractingStream,
                currentPlayingSongUrl = playback.currentSong?.sourceUrl,
                isAlbumSaved = viewingAlbum.url in savedAlbumUrls,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseAlbum = youtube::closeYouTubeAlbum,
                onToggleSaveAlbum = { album -> library.toggleSaveAlbum(album, MusicSource.YOUTUBE) },
                onOpenAddAlbumToPlaylist = { showAddAlbumToPlaylist = true },
                onExtractItem = youtube::launchYouTubeItemExtraction,
                onPlayWithQueue = playYouTubeWithQueue,
                onPlayAlbumTrackWithQueue = playAlbumTrackWithQueue,
                onPlayNext = onPlayNextItem,
                onAddToQueue = onAddToQueueItem,
                onAddToPlaylist = onAddToPlaylistItem,
                playButtonText = "Reproducir álbum",
                playLoadingMessage = "Reproduciendo álbum...",
                trackKeyPrefix = "alb",
                useTrackUploaderAsSubtitle = false
            )
        }
        // --- MODO 2B: DISCOGRAFÍA COMPLETA DEL ARTISTA (ÁLBUMES, EPs Y SENCILLOS) ---
        else if (viewingArtist != null && viewingAllArtistAlbums) {
            DiscoveryAllArtistAlbumsView(
                artistName = viewingArtist.name,
                allArtistAlbums = youtube.ytAllArtistAlbums,
                isLoadingAllArtistAlbums = youtube.ytIsLoadingAllArtistAlbums,
                listState = allArtistAlbumsListState,
                activePlaybackOrigin = playback.playbackOrigin,
                albumOriginKind = PlaybackOriginKind.YOUTUBE_ALBUM,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                title = "Álbumes y EPs",
                loadingSubtitle = "Cargando discografía verificada de YouTube Music...",
                loadedSubtitle = { "$it lanzamientos oficiales" },
                keyPrefix = "all",
                splitSinglesAndEps = true,
                emptyStateMessage = "No se encontraron álbumes ni sencillos para este artista.",
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseAllArtistAlbums = youtube::closeAllArtistAlbums,
                onOpenAlbum = youtube::openYouTubeAlbum
            )
        }
        // --- MODO 2C: TODAS LAS CANCIONES OFICIALES DEL ARTISTA ---
        else if (viewingArtist != null && viewingAllArtistSongs) {
            DiscoveryAllArtistSongsView(
                artistName = viewingArtist.name,
                allArtistSongs = youtube.ytAllArtistSongs,
                isLoadingAllArtistSongs = youtube.ytIsLoadingAllArtistSongs,
                isExtractingStream = isExtractingStream,
                filterQuery = allArtistSongsFilter,
                onFilterQueryChange = { allArtistSongsFilter = it },
                listState = allArtistSongsListState,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                title = "Todas las canciones",
                loadingSubtitle = "Cargando catálogo completo de YouTube Music...",
                filteredSubtitle = { filtered, total -> "$filtered de $total canciones" },
                loadedSubtitle = { "$it canciones oficiales" },
                playLoadingMessage = "Reproduciendo canciones...",
                emptyCatalogMessage = "No se encontraron canciones para este artista.",
                keyPrefix = "all_song",
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseAllArtistSongs = youtube::closeAllArtistSongs,
                onExtractItem = youtube::launchYouTubeItemExtraction,
                onPlayWithQueue = playYouTubeWithQueue,
                onPlayNext = onPlayNextItem,
                onAddToQueue = onAddToQueueItem,
                onAddToPlaylist = onAddToPlaylistItem
            )
        }
        // --- MODO 2: PERFIL DEL ARTISTA ---
        else if (viewingArtist != null) {
            YouTubeArtistView(
                viewingArtist = viewingArtist,
                listState = artistProfileListState,
                artistTracks = youtube.ytArtistTracks,
                artistAlbums = youtube.ytArtistAlbums,
                artistSingles = youtube.ytArtistSingles,
                artistNewRelease = youtube.ytArtistNewRelease,
                isLoadingArtistDetails = youtube.ytIsLoadingArtistDetails,
                isExtractingStream = isExtractingStream,
                activePlaybackOrigin = playback.playbackOrigin,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseArtist = youtube::closeYouTubeArtist,
                onOpenAllArtistAlbums = youtube::openAllArtistAlbums,
                onOpenAllArtistSongs = youtube::openAllArtistSongs,
                onOpenAlbum = youtube::openYouTubeAlbum,
                onExtractItem = youtube::launchYouTubeItemExtraction,
                onPlayYouTubeWithQueue = playYouTubeWithQueue,
                onPlayNext = onPlayNextItem,
                onAddToQueue = onAddToQueueItem,
                onAddToPlaylist = onAddToPlaylistItem
            )
        }
        // --- MODO 3: BUSCADOR Y DESCUBRIMIENTO ---
        else {
            val ytQuery = youtube.ytQuery
            val isSearching = youtube.ytIsSearching
            val searchResults = youtube.ytSearchResults
            val foundArtist = youtube.ytFoundArtist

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
                        selectedTheme = maintenance.selectedThemeMode,
                        onSelectTheme = maintenance::updateSpatialThemeMode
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
                    onQueryChange = youtube::updateYtQuery,
                    placeholder = "Canción, artista o playlist...",
                    leadingIcon = Icons.Rounded.Search,
                    onSearchAction = performSearchOrExtract,
                    modifier = Modifier.weight(1f)
                )

                val canBack = youtube.canGoBackInYouTubeSearch && !isSearching
                SpatialGlassIconButton(
                    onClick = youtube::goBackInYouTubeSearch,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Retroceder en YouTube",
                    size = 44.dp,
                    iconSize = 19.dp,
                    enabled = canBack,
                    tint = if (canBack) SpatialTextPrimary else SpatialTextMuted.copy(alpha = 0.45f)
                )

                val canSearch = ytQuery.isNotBlank() && !isSearching && !isExtractingStream
                SpatialGlassIconButton(
                    onClick = performSearchOrExtract,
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
                YouTubeHomeFeedSection(
                    ytQuery = ytQuery,
                    isSearching = isSearching,
                    isExtractingStream = isExtractingStream,
                    searchError = youtube.ytSearchError,
                    recentSongs = recentSongs,
                    homeFeed = youtube.ytHomeFeed,
                    isLoadingHomeFeed = youtube.ytIsLoadingHomeFeed,
                    homeFeedError = youtube.ytHomeFeedError,
                    favoriteSongs = library.favoriteSongs,
                    bottomContentPadding = bottomContentPadding,
                    onDismissSearchError = youtube::dismissYtSearchError,
                    onQueryAndSearch = { query ->
                        youtube.updateYtQuery(query)
                        performSearchOrExtract()
                    },
                    onPerformSearchOrExtract = performSearchOrExtract,
                    onClearRecentSongs = youtube::clearRecentYouTubeSongs,
                    onLoadHomeFeed = youtube::loadYouTubeHomeFeedIfNeeded,
                    onOpenArtist = youtube::openYouTubeArtist,
                    onExtractItem = youtube::launchYouTubeItemExtraction,
                    onPlayYouTubeWithQueue = playYouTubeWithQueue,
                    onPlayNext = onPlayNextItem,
                    onAddToQueue = onAddToQueueItem,
                    onAddToPlaylist = onAddToPlaylistItem
                )
            } else {
                YouTubeSearchResultsSection(
                    searchListState = searchListState,
                    searchResults = searchResults,
                    foundArtist = foundArtist,
                    isExtractingStream = isExtractingStream,
                    isLoadingMoreSearch = youtube.ytIsLoadingMoreSearch,
                    searchReachedEnd = youtube.ytSearchReachedEnd,
                    currentPlayingSongUrl = playback.currentSong?.sourceUrl,
                    bottomContentPadding = bottomContentPadding,
                    onLoadMoreSearchResults = youtube::loadMoreYouTubeSearchResults,
                    onOpenArtist = youtube::openYouTubeArtist,
                    onExtractItem = youtube::launchYouTubeItemExtraction,
                    onPlayYouTubeWithQueue = playYouTubeWithQueue,
                    onPlayNext = onPlayNextItem,
                    onAddToQueue = onAddToQueueItem,
                    onAddToPlaylist = onAddToPlaylistItem
                )
            }
        }
    }

    if (showCacheDialog) {
        CacheSettingsDialog(
            cacheMaxMb = maintenance.cacheMaxMb,
            cacheUsedMb = maintenance.cacheUsedMb,
            offlineUsedMb = maintenance.offlineUsedMb,
            onSetCacheMaxMb = maintenance::updateCacheMaxMb,
            onClearCache = maintenance::clearYouTubeCache,
            onClearOfflineDownloads = library::clearAllOfflineDownloads,
            onDismiss = { showCacheDialog = false }
        )
    }

    songToAddToPlaylist?.let { pendingSong ->
        AddToPlaylistDialog(
            song = pendingSong,
            playlists = library.playlists,
            onDismiss = { songToAddToPlaylist = null },
            onAddToPlaylist = library::addSongToPlaylist,
            onCreatePlaylistAndAdd = library::createPlaylistAndAddSong
        )
    }

    if (showAddAlbumToPlaylist && viewingAlbum != null && albumTracks.isNotEmpty()) {
        val albumSongs = remember(albumTracks) { albumTracks.map { it.toSong() } }
        AddAlbumToPlaylistDialog(
            albumTitle = viewingAlbum.title,
            songs = albumSongs,
            playlists = library.playlists,
            onDismiss = { showAddAlbumToPlaylist = false },
            onAddSongsToPlaylist = library::addSongsToPlaylist,
            onCreatePlaylistAndAddSongs = library::createPlaylistAndAddSongs
        )
    }
}
