package com.example.musiczui.ui.screens.soundcloud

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
import com.example.musiczui.viewmodel.controllers.SoundCloudBrowseController

@Composable
fun SoundCloudSearchTab(
    soundcloud: SoundCloudBrowseController,
    playback: PlaybackController,
    library: LibraryController,
    maintenance: AppMaintenanceController,
    onSearchOnYouTube: (String) -> Unit = {},
    onOpenGlobalHistory: () -> Unit = {},
    isTabVisible: Boolean = true,
    bottomContentPadding: Dp = 156.dp
) {
    val style = LocalSpatialStyle.current
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }
    var showAddAlbumToPlaylist by remember { mutableStateOf(false) }

    val viewingAlbum = soundcloud.scViewingAlbum
    val viewingArtist = soundcloud.scViewingArtist
    val viewingAllArtistAlbums = soundcloud.scViewingAllArtistAlbums
    val viewingAllArtistSongs = soundcloud.scViewingAllArtistSongs
    val albumTracks = soundcloud.scAlbumTracks
    val recentSongs = soundcloud.recentSoundCloudSongs
    val isExtractingStream = soundcloud.scIsExtractingStream

    val searchListState = rememberLazyListState()
    val artistProfileListState = remember(viewingArtist?.url) { LazyListState() }
    val allArtistAlbumsListState = remember(viewingArtist?.url) { LazyListState() }
    val allArtistSongsListState = remember(viewingArtist?.url) { LazyListState() }
    var allArtistSongsFilter by remember(viewingArtist?.url, viewingAllArtistSongs) { mutableStateOf("") }

    val firstSearchResultUrl = soundcloud.scSearchResults.firstOrNull()?.url
    LaunchedEffect(soundcloud.scFoundArtist?.url, firstSearchResultUrl) {
        if (firstSearchResultUrl != null || soundcloud.scFoundArtist != null) {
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
            viewingAlbum != null -> soundcloud.closeSoundCloudAlbum()
            viewingAllArtistAlbums -> soundcloud.closeAllScArtistAlbums()
            viewingAllArtistSongs -> soundcloud.closeAllScArtistSongs()
            viewingArtist != null -> soundcloud.closeSoundCloudArtist()
        }
    }

    LaunchedEffect(isTabVisible, recentSongs.size) {
        if (isTabVisible) {
            soundcloud.loadSoundCloudHomeFeedIfNeeded(false)
        }
    }

    val performSearchOrExtract: () -> Unit = {
        soundcloud.submitSoundCloudSearchOrUrl { song, pending ->
            playback.playYouTubeWithQueue(song, pending)
            maintenance.updatePlayerSheetOpen(true)
        }
    }

    val playWithQueue: (Song, List<YouTubeSearchResult>) -> Unit = { song, pending ->
        val origin = when {
            soundcloud.scViewingAlbum != null -> PlaybackOrigin(
                PlaybackOriginKind.SOUNDCLOUD_ALBUM,
                soundcloud.scViewingAlbum!!.title,
                album = soundcloud.scViewingAlbum
            )
            soundcloud.scViewingArtist != null -> PlaybackOrigin(
                PlaybackOriginKind.SOUNDCLOUD_ARTIST,
                soundcloud.scViewingArtist!!.name,
                artist = soundcloud.scViewingArtist
            )
            soundcloud.scSearchResults.isNotEmpty() || soundcloud.scQuery.isNotBlank() ->
                PlaybackOrigin(PlaybackOriginKind.SOUNDCLOUD_SEARCH, "SoundCloud")
            else -> PlaybackOrigin(PlaybackOriginKind.SOUNDCLOUD_HOME, "SoundCloud")
        }
        playback.updatePlaybackOrigin(origin)
        playback.playYouTubeWithQueue(song, pending)
        maintenance.updatePlayerSheetOpen(true)
    }

    val playAlbumTrackWithQueue: (Song, List<YouTubeSearchResult>, List<YouTubeSearchResult>) -> Unit =
        { song, nextTracks, previousTracks ->
            val origin = when {
                soundcloud.scViewingAlbum != null -> PlaybackOrigin(
                    PlaybackOriginKind.SOUNDCLOUD_ALBUM,
                    soundcloud.scViewingAlbum!!.title,
                    album = soundcloud.scViewingAlbum
                )
                else -> PlaybackOrigin(PlaybackOriginKind.SOUNDCLOUD_SEARCH, "SoundCloud")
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
        soundcloud.launchSoundCloudItemExtraction(item, false, "Cargando audio...") { song, _ ->
            action(song)
        }
    }
    val onPlayNextItem: (YouTubeSearchResult) -> Unit = { extractAndAction(it, playback::playNextInQueue) }
    val onAddToQueueItem: (YouTubeSearchResult) -> Unit = { extractAndAction(it, playback::addToEndOfQueue) }
    val onAddToPlaylistItem: (YouTubeSearchResult) -> Unit = { item ->
        extractAndAction(item) { song -> songToAddToPlaylist = song }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // --- MODO 1: VISTA DE SET / ÁLBUM ---
        if (viewingAlbum != null) {
            DiscoveryAlbumDetailView(
                viewingAlbum = viewingAlbum,
                viewingArtistName = viewingArtist?.name,
                albumTracks = albumTracks,
                isLoadingAlbumTracks = soundcloud.scIsLoadingAlbumTracks,
                isExtractingStream = isExtractingStream,
                currentPlayingSongUrl = playback.currentSong?.sourceUrl,
                isAlbumSaved = viewingAlbum.url in savedAlbumUrls,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseAlbum = soundcloud::closeSoundCloudAlbum,
                onToggleSaveAlbum = { album -> library.toggleSaveAlbum(album, MusicSource.SOUNDCLOUD) },
                onOpenAddAlbumToPlaylist = { showAddAlbumToPlaylist = true },
                onExtractItem = soundcloud::launchSoundCloudItemExtraction,
                onPlayWithQueue = playWithQueue,
                onPlayAlbumTrackWithQueue = playAlbumTrackWithQueue,
                onPlayNext = onPlayNextItem,
                onAddToQueue = onAddToQueueItem,
                onAddToPlaylist = onAddToPlaylistItem,
                playButtonText = "Reproducir set",
                unavailableOnlyButtonText = "Solo en SoundCloud",
                playLoadingMessage = "Reproduciendo set...",
                trackKeyPrefix = "sc_alb",
                useTrackUploaderAsSubtitle = true,
                onSearchUnavailableOnYouTube = onSearchOnYouTube
            )
        }
        // --- MODO 2B: TODOS LOS SETS Y ÁLBUMES DEL ARTISTA ---
        else if (viewingArtist != null && viewingAllArtistAlbums) {
            DiscoveryAllArtistAlbumsView(
                artistName = viewingArtist.name,
                allArtistAlbums = soundcloud.scAllArtistAlbums,
                isLoadingAllArtistAlbums = soundcloud.scIsLoadingAllArtistAlbums,
                listState = allArtistAlbumsListState,
                activePlaybackOrigin = playback.playbackOrigin,
                albumOriginKind = PlaybackOriginKind.SOUNDCLOUD_ALBUM,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                title = "Sets y Álbumes",
                loadingSubtitle = "Cargando lanzamientos de SoundCloud...",
                loadedSubtitle = { "$it sets y álbumes" },
                keyPrefix = "sc_all",
                splitSinglesAndEps = false,
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseAllArtistAlbums = soundcloud::closeAllScArtistAlbums,
                onOpenAlbum = soundcloud::openSoundCloudAlbum
            )
        }
        // --- MODO 2C: TODAS LAS CANCIONES DEL ARTISTA ---
        else if (viewingArtist != null && viewingAllArtistSongs) {
            DiscoveryAllArtistSongsView(
                artistName = viewingArtist.name,
                allArtistSongs = soundcloud.scAllArtistSongs,
                isLoadingAllArtistSongs = soundcloud.scIsLoadingAllArtistSongs,
                isExtractingStream = isExtractingStream,
                filterQuery = allArtistSongsFilter,
                onFilterQueryChange = { allArtistSongsFilter = it },
                listState = allArtistSongsListState,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                title = "Todas las pistas",
                loadingSubtitle = "Cargando catálogo completo...",
                filteredSubtitle = { filtered, total -> "$filtered de $total pistas" },
                loadedSubtitle = { "$it pistas reproducibles" },
                playLoadingMessage = "Reproduciendo pistas...",
                emptyCatalogMessage = "No se encontraron pistas para este artista.",
                keyPrefix = "sc_all_song",
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseAllArtistSongs = soundcloud::closeAllScArtistSongs,
                onExtractItem = soundcloud::launchSoundCloudItemExtraction,
                onPlayWithQueue = playWithQueue,
                onPlayNext = onPlayNextItem,
                onAddToQueue = onAddToQueueItem,
                onAddToPlaylist = onAddToPlaylistItem
            )
        }
        // --- MODO 2: PERFIL DEL ARTISTA ---
        else if (viewingArtist != null) {
            SoundCloudArtistView(
                viewingArtist = viewingArtist,
                listState = artistProfileListState,
                artistTracks = soundcloud.scArtistTracks,
                artistAlbums = soundcloud.scArtistAlbums,
                artistPlaylists = soundcloud.scArtistPlaylists,
                artistRepostTracks = soundcloud.scArtistRepostTracks,
                artistRepostPlaylists = soundcloud.scArtistRepostPlaylists,
                artistRelatedArtists = soundcloud.scArtistRelatedArtists,
                artistNewRelease = soundcloud.scArtistNewRelease,
                hasMoreReposts = soundcloud.scArtistRepostsNextHref != null,
                isLoadingMoreReposts = soundcloud.scIsLoadingMoreReposts,
                isLoadingArtistDetails = soundcloud.scIsLoadingArtistDetails,
                isExtractingStream = isExtractingStream,
                activePlaybackOrigin = playback.playbackOrigin,
                selectedThemeMode = maintenance.selectedThemeMode,
                bottomContentPadding = bottomContentPadding,
                onSelectThemeMode = maintenance::updateSpatialThemeMode,
                onCloseArtist = soundcloud::closeSoundCloudArtist,
                onOpenAllArtistAlbums = soundcloud::openAllScArtistAlbums,
                onOpenAllArtistSongs = soundcloud::openAllScArtistSongs,
                onOpenAlbum = soundcloud::openSoundCloudAlbum,
                onOpenArtist = soundcloud::openSoundCloudArtist,
                onLoadMoreReposts = soundcloud::loadMoreScArtistReposts,
                onExtractItem = soundcloud::launchSoundCloudItemExtraction,
                onPlayWithQueue = playWithQueue,
                onPlayNext = onPlayNextItem,
                onAddToQueue = onAddToQueueItem,
                onAddToPlaylist = onAddToPlaylistItem
            )
        }
        // --- MODO 3: BUSCADOR, RECIENTES Y FEED PERSONALIZADO ---
        else {
            val scQuery = soundcloud.scQuery
            val isSearching = soundcloud.scIsSearching
            val searchResults = soundcloud.scSearchResults
            val foundArtist = soundcloud.scFoundArtist

            SpatialSectionHeader(
                eyebrow = "Underground & Indie",
                title = "SoundCloud",
                subtitle = "Pistas completas, sets y ondas reales",
                actions = {
                    SpatialGlassIconButton(
                        onClick = onOpenGlobalHistory,
                        icon = Icons.Rounded.History,
                        contentDescription = "Historial global",
                        size = 40.dp,
                        iconSize = 19.dp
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
                    query = scQuery,
                    onQueryChange = soundcloud::updateScQuery,
                    placeholder = "Canción, artista o set de SoundCloud...",
                    leadingIcon = Icons.Rounded.Search,
                    onSearchAction = performSearchOrExtract,
                    modifier = Modifier.weight(1f)
                )

                val canBack = soundcloud.canGoBackInSoundCloudSearch && !isSearching
                SpatialGlassIconButton(
                    onClick = soundcloud::goBackInSoundCloudSearch,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Retroceder en SoundCloud",
                    size = 44.dp,
                    iconSize = 19.dp,
                    enabled = canBack,
                    tint = if (canBack) SpatialTextPrimary else SpatialTextMuted.copy(alpha = 0.45f)
                )

                val canSearch = scQuery.isNotBlank() && !isSearching && !isExtractingStream
                SpatialGlassIconButton(
                    onClick = performSearchOrExtract,
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Buscar en SoundCloud",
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
                SoundCloudHomeFeedSection(
                    scQuery = scQuery,
                    isSearching = isSearching,
                    isExtractingStream = isExtractingStream,
                    searchError = soundcloud.scSearchError,
                    recentSongs = recentSongs,
                    homeFeed = soundcloud.scHomeFeed,
                    isLoadingHomeFeed = soundcloud.scIsLoadingHomeFeed,
                    homeFeedError = soundcloud.scHomeFeedError,
                    bottomContentPadding = bottomContentPadding,
                    onDismissSearchError = soundcloud::dismissScSearchError,
                    onQueryAndSearch = { query ->
                        soundcloud.updateScQuery(query)
                        performSearchOrExtract()
                    },
                    onPerformSearchOrExtract = performSearchOrExtract,
                    onClearRecentSongs = soundcloud::clearRecentSoundCloudSongs,
                    onLoadHomeFeed = soundcloud::loadSoundCloudHomeFeedIfNeeded,
                    onOpenArtist = soundcloud::openSoundCloudArtist,
                    onExtractItem = soundcloud::launchSoundCloudItemExtraction,
                    onPlayWithQueue = playWithQueue,
                    onPlayNext = onPlayNextItem,
                    onAddToQueue = onAddToQueueItem,
                    onAddToPlaylist = onAddToPlaylistItem
                )
            } else {
                SoundCloudSearchResultsSection(
                    searchListState = searchListState,
                    searchResults = searchResults,
                    foundArtist = foundArtist,
                    isExtractingStream = isExtractingStream,
                    isLoadingMoreSearch = soundcloud.scIsLoadingMoreSearch,
                    searchReachedEnd = soundcloud.scSearchReachedEnd,
                    currentPlayingSongUrl = playback.currentSong?.sourceUrl,
                    bottomContentPadding = bottomContentPadding,
                    onLoadMoreSearchResults = soundcloud::loadMoreSoundCloudSearchResults,
                    onOpenArtist = soundcloud::openSoundCloudArtist,
                    onExtractItem = soundcloud::launchSoundCloudItemExtraction,
                    onPlayWithQueue = playWithQueue,
                    onPlayNext = onPlayNextItem,
                    onAddToQueue = onAddToQueueItem,
                    onAddToPlaylist = onAddToPlaylistItem
                )
            }
        }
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

    if (showAddAlbumToPlaylist && viewingAlbum != null) {
        val playableSongs = remember(albumTracks) {
            albumTracks.filter { it.unavailableReason == null }.map { it.toSong() }
        }
        if (playableSongs.isNotEmpty()) {
            AddAlbumToPlaylistDialog(
                albumTitle = viewingAlbum.title,
                songs = playableSongs,
                playlists = library.playlists,
                onDismiss = { showAddAlbumToPlaylist = false },
                onAddSongsToPlaylist = library::addSongsToPlaylist,
                onCreatePlaylistAndAddSongs = library::createPlaylistAndAddSongs
            )
        }
    }
}
