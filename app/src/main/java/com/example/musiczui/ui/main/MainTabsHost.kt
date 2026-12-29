package com.example.musiczui.ui.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Song
import com.example.musiczui.ui.player.MiniPlayerBar
import com.example.musiczui.ui.screens.FAVORITES_PLAYLIST_ID
import com.example.musiczui.ui.screens.PlaylistTabScreen
import com.example.musiczui.ui.screens.SongListScreen
import com.example.musiczui.ui.screens.SoundCloudSearchTab
import com.example.musiczui.ui.screens.YouTubeSearchTab
import com.example.musiczui.viewmodel.PlayerViewModel
import com.example.musiczui.viewmodel.controllers.AppMaintenanceController
import com.example.musiczui.viewmodel.controllers.PlaybackController

@Composable
internal fun MainTabsHost(
    allSongs: List<Song>,
    selectedTab: Int,
    bottomReservedPadding: Dp,
    onOpenGlobalHistory: () -> Unit,
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val normalizedTab = selectedTab.coerceIn(0, 3).let {
        if (!YouTubeHelper.isYouTubeSupported && it == 1) 0 else it
    }
    // Mantiene compuestas como máximo las 2 pestañas más recientes para reducir CPU y RAM
    val retainedHistory = remember { ArrayList<Int>(2) }
    val activeTabs = remember(normalizedTab) {
        retainedHistory.remove(normalizedTab)
        retainedHistory.add(normalizedTab)
        while (retainedHistory.size > 2) {
            retainedHistory.removeAt(0)
        }
        retainedHistory.toList()
    }

    val openLocalSong: (Song, List<Song>) -> Unit = remember(viewModel) {
        { song, activeQueue ->
            viewModel.playback.playSongQueue(song, activeQueue, viewModel.playback.isShuffleEnabled)
            viewModel.maintenance.updatePlayerSheetOpen(true)
        }
    }
    val shufflePlayList: (List<Song>) -> Unit = remember(viewModel) {
        { activeQueue ->
            if (activeQueue.isNotEmpty()) {
                viewModel.playback.playShuffledQueue(activeQueue)
                viewModel.maintenance.updatePlayerSheetOpen(true)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        for (tabIndex in activeTabs) {
            val isSelected = normalizedTab == tabIndex
            key(tabIndex) {
                CachedTabSlot(isSelected = isSelected) {
                    when (tabIndex) {
                        1 -> if (YouTubeHelper.isYouTubeSupported) {
                            YouTubeTabSlot(
                                viewModel = viewModel,
                                isSelected = isSelected,
                                bottomReservedPadding = bottomReservedPadding,
                                onOpenGlobalHistory = onOpenGlobalHistory
                            )
                        }

                        2 -> if (YouTubeHelper.isYouTubeSupported) {
                            SoundCloudTabSlot(
                                viewModel = viewModel,
                                isSelected = isSelected,
                                bottomReservedPadding = bottomReservedPadding,
                                onOpenGlobalHistory = onOpenGlobalHistory
                            )
                        }

                        3 -> PlaylistsTabSlot(
                            viewModel = viewModel,
                            isSelected = isSelected,
                            bottomReservedPadding = bottomReservedPadding,
                            onOpenGlobalHistory = onOpenGlobalHistory,
                            openLocalSong = openLocalSong,
                            shufflePlayList = shufflePlayList
                        )

                        else -> LocalMusicTabSlot(
                            allSongs = allSongs,
                            viewModel = viewModel,
                            bottomReservedPadding = bottomReservedPadding,
                            onOpenGlobalHistory = onOpenGlobalHistory,
                            openLocalSong = openLocalSong,
                            shufflePlayList = shufflePlayList
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalMusicTabSlot(
    allSongs: List<Song>,
    viewModel: PlayerViewModel,
    bottomReservedPadding: Dp,
    onOpenGlobalHistory: () -> Unit,
    openLocalSong: (Song, List<Song>) -> Unit,
    shufflePlayList: (List<Song>) -> Unit
) {
    val library = viewModel.library
    val playback = viewModel.playback
    val maintenance = viewModel.maintenance

    SongListScreen(
        songs = allSongs,
        favoriteSongs = library.favoriteSongs,
        isFavoritesMode = false,
        currentPlayingSongId = playback.currentSong?.id,
        playlists = library.playlists,
        selectedThemeMode = maintenance.selectedThemeMode,
        onSelectThemeMode = maintenance::updateSpatialThemeMode,
        onOpenGlobalHistory = onOpenGlobalHistory,
        onNavigateToLocal = { maintenance.updateSelectedTab(0) },
        bottomContentPadding = bottomReservedPadding,
        onSongSelected = { song, activeQueue ->
            playback.updatePlaybackOrigin(PlaybackOrigin(PlaybackOriginKind.LOCAL, "Música local"))
            openLocalSong(song, activeQueue)
        },
        onShufflePlayAll = { activeQueue ->
            playback.updatePlaybackOrigin(PlaybackOrigin(PlaybackOriginKind.LOCAL, "Música local"))
            shufflePlayList(activeQueue)
        },
        onPlayNext = { playback.playNextInQueue(it) },
        onAddToQueue = { playback.addToEndOfQueue(it) },
        onAddSongToPlaylist = { id, song -> library.addSongToPlaylist(id, song) },
        onCreatePlaylistAndAdd = { name, song -> library.createPlaylistAndAddSong(name, song) }
    )
}

@Composable
private fun YouTubeTabSlot(
    viewModel: PlayerViewModel,
    isSelected: Boolean,
    bottomReservedPadding: Dp,
    onOpenGlobalHistory: () -> Unit
) {
    val youtube = viewModel.youtube
    val playback = viewModel.playback
    val library = viewModel.library
    val maintenance = viewModel.maintenance

    val savedAlbumUrls by remember(library) {
        derivedStateOf { library.savedAlbums.mapTo(HashSet()) { it.url } }
    }
    YouTubeSearchTab(
        ytQuery = youtube.ytQuery,
        onYtQueryChange = youtube::updateYtQuery,
        isSearching = youtube.ytIsSearching,
        isExtractingStream = youtube.ytIsExtractingStream,
        searchError = youtube.ytSearchError,
        onDismissSearchError = youtube::dismissYtSearchError,
        searchResults = youtube.ytSearchResults,
        foundArtist = youtube.ytFoundArtist,
        viewingArtist = youtube.ytViewingArtist,
        artistTracks = youtube.ytArtistTracks,
        artistAlbums = youtube.ytArtistAlbums,
        artistSingles = youtube.ytArtistSingles,
        artistNewRelease = youtube.ytArtistNewRelease,
        isLoadingArtistDetails = youtube.ytIsLoadingArtistDetails,
        viewingAllArtistSongs = youtube.ytViewingAllArtistSongs,
        allArtistSongs = youtube.ytAllArtistSongs,
        isLoadingAllArtistSongs = youtube.ytIsLoadingAllArtistSongs,
        viewingAllArtistAlbums = youtube.ytViewingAllArtistAlbums,
        allArtistAlbums = youtube.ytAllArtistAlbums,
        isLoadingAllArtistAlbums = youtube.ytIsLoadingAllArtistAlbums,
        viewingAlbum = youtube.ytViewingAlbum,
        albumTracks = youtube.ytAlbumTracks,
        isLoadingAlbumTracks = youtube.ytIsLoadingAlbumTracks,
        onPerformSearchOrExtract = {
            youtube.submitYouTubeSearchOrUrl { song, pending ->
                playback.playYouTubeWithQueue(song, pending)
                maintenance.updatePlayerSheetOpen(true)
            }
        },
        canGoBackSearch = youtube.canGoBackInYouTubeSearch,
        onGoBackSearch = youtube::goBackInYouTubeSearch,
        onExtractItem = youtube::launchYouTubeItemExtraction,
        onOpenArtist = youtube::openYouTubeArtist,
        onCloseArtist = youtube::closeYouTubeArtist,
        onOpenAllArtistSongs = youtube::openAllArtistSongs,
        onCloseAllArtistSongs = youtube::closeAllArtistSongs,
        onOpenAllArtistAlbums = youtube::openAllArtistAlbums,
        onCloseAllArtistAlbums = youtube::closeAllArtistAlbums,
        onOpenAlbum = youtube::openYouTubeAlbum,
        onCloseAlbum = youtube::closeYouTubeAlbum,
        selectedThemeMode = maintenance.selectedThemeMode,
        onSelectThemeMode = maintenance::updateSpatialThemeMode,
        onPlayYouTubeWithQueue = { song, pending ->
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
        },
        onPlayAlbumTrackWithQueue = { song, nextTracks, previousTracks ->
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
        },
        isLoadingMoreSearch = youtube.ytIsLoadingMoreSearch,
        searchReachedEnd = youtube.ytSearchReachedEnd,
        onLoadMoreSearchResults = youtube::loadMoreYouTubeSearchResults,
        currentPlayingSongUrl = playback.currentSong?.sourceUrl,
        activePlaybackOrigin = playback.playbackOrigin,
        onPlayNext = { playback.playNextInQueue(it) },
        onAddToQueue = { playback.addToEndOfQueue(it) },
        recentSongs = youtube.recentYouTubeSongs,
        homeFeed = youtube.ytHomeFeed,
        isLoadingHomeFeed = youtube.ytIsLoadingHomeFeed,
        homeFeedError = youtube.ytHomeFeedError,
        onLoadHomeFeed = youtube::loadYouTubeHomeFeedIfNeeded,
        cacheMaxMb = maintenance.cacheMaxMb,
        cacheUsedMb = maintenance.cacheUsedMb,
        offlineUsedMb = maintenance.offlineUsedMb,
        onSetCacheMaxMb = { maintenance.updateCacheMaxMb(it) },
        onClearCache = { maintenance.clearYouTubeCache() },
        onClearOfflineDownloads = { library.clearAllOfflineDownloads() },
        onClearRecentSongs = { youtube.clearRecentYouTubeSongs() },
        onOpenGlobalHistory = onOpenGlobalHistory,
        favoriteSongs = library.favoriteSongs,
        playlists = library.playlists,
        onAddSongToPlaylist = { id, song -> library.addSongToPlaylist(id, song) },
        onCreatePlaylistAndAdd = { name, song -> library.createPlaylistAndAddSong(name, song) },
        savedAlbumUrls = savedAlbumUrls,
        onToggleSaveAlbum = { album -> library.toggleSaveAlbum(album, MusicSource.YOUTUBE) },
        onAddSongsToPlaylist = library::addSongsToPlaylist,
        onCreatePlaylistAndAddSongs = library::createPlaylistAndAddSongs,
        isTabVisible = isSelected,
        bottomContentPadding = bottomReservedPadding
    )
}

@Composable
private fun SoundCloudTabSlot(
    viewModel: PlayerViewModel,
    isSelected: Boolean,
    bottomReservedPadding: Dp,
    onOpenGlobalHistory: () -> Unit
) {
    val soundcloud = viewModel.soundcloud
    val playback = viewModel.playback
    val library = viewModel.library
    val maintenance = viewModel.maintenance

    val savedAlbumUrls by remember(library) {
        derivedStateOf { library.savedAlbums.mapTo(HashSet()) { it.url } }
    }
    SoundCloudSearchTab(
        scQuery = soundcloud.scQuery,
        onScQueryChange = soundcloud::updateScQuery,
        isSearching = soundcloud.scIsSearching,
        isExtractingStream = soundcloud.scIsExtractingStream,
        searchError = soundcloud.scSearchError,
        onDismissSearchError = soundcloud::dismissScSearchError,
        searchResults = soundcloud.scSearchResults,
        foundArtist = soundcloud.scFoundArtist,
        viewingArtist = soundcloud.scViewingArtist,
        artistTracks = soundcloud.scArtistTracks,
        artistAlbums = soundcloud.scArtistAlbums,
        artistPlaylists = soundcloud.scArtistPlaylists,
        artistRepostTracks = soundcloud.scArtistRepostTracks,
        artistRepostPlaylists = soundcloud.scArtistRepostPlaylists,
        artistRelatedArtists = soundcloud.scArtistRelatedArtists,
        artistNewRelease = soundcloud.scArtistNewRelease,
        hasMoreReposts = soundcloud.scArtistRepostsNextHref != null,
        isLoadingMoreReposts = soundcloud.scIsLoadingMoreReposts,
        onLoadMoreReposts = soundcloud::loadMoreScArtistReposts,
        onSearchOnYouTube = viewModel::searchTrackOnYouTubeFromSoundCloud,
        isLoadingArtistDetails = soundcloud.scIsLoadingArtistDetails,
        viewingAllArtistSongs = soundcloud.scViewingAllArtistSongs,
        allArtistSongs = soundcloud.scAllArtistSongs,
        isLoadingAllArtistSongs = soundcloud.scIsLoadingAllArtistSongs,
        viewingAllArtistAlbums = soundcloud.scViewingAllArtistAlbums,
        allArtistAlbums = soundcloud.scAllArtistAlbums,
        isLoadingAllArtistAlbums = soundcloud.scIsLoadingAllArtistAlbums,
        viewingAlbum = soundcloud.scViewingAlbum,
        albumTracks = soundcloud.scAlbumTracks,
        isLoadingAlbumTracks = soundcloud.scIsLoadingAlbumTracks,
        onPerformSearchOrExtract = {
            soundcloud.submitSoundCloudSearchOrUrl { song, pending ->
                playback.playYouTubeWithQueue(song, pending)
                maintenance.updatePlayerSheetOpen(true)
            }
        },
        canGoBackSearch = soundcloud.canGoBackInSoundCloudSearch,
        onGoBackSearch = soundcloud::goBackInSoundCloudSearch,
        onExtractItem = soundcloud::launchSoundCloudItemExtraction,
        onOpenArtist = soundcloud::openSoundCloudArtist,
        onCloseArtist = soundcloud::closeSoundCloudArtist,
        onOpenAllArtistSongs = soundcloud::openAllScArtistSongs,
        onCloseAllArtistSongs = soundcloud::closeAllScArtistSongs,
        onOpenAllArtistAlbums = soundcloud::openAllScArtistAlbums,
        onCloseAllArtistAlbums = soundcloud::closeAllScArtistAlbums,
        onOpenAlbum = soundcloud::openSoundCloudAlbum,
        onCloseAlbum = soundcloud::closeSoundCloudAlbum,
        selectedThemeMode = maintenance.selectedThemeMode,
        onSelectThemeMode = maintenance::updateSpatialThemeMode,
        onPlayWithQueue = { song, pending ->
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
        },
        onPlayAlbumTrackWithQueue = { song, nextTracks, previousTracks ->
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
        },
        isLoadingMoreSearch = soundcloud.scIsLoadingMoreSearch,
        searchReachedEnd = soundcloud.scSearchReachedEnd,
        onLoadMoreSearchResults = soundcloud::loadMoreSoundCloudSearchResults,
        currentPlayingSongUrl = playback.currentSong?.sourceUrl,
        activePlaybackOrigin = playback.playbackOrigin,
        onPlayNext = { playback.playNextInQueue(it) },
        onAddToQueue = { playback.addToEndOfQueue(it) },
        recentSongs = soundcloud.recentSoundCloudSongs,
        homeFeed = soundcloud.scHomeFeed,
        isLoadingHomeFeed = soundcloud.scIsLoadingHomeFeed,
        homeFeedError = soundcloud.scHomeFeedError,
        onLoadHomeFeed = soundcloud::loadSoundCloudHomeFeedIfNeeded,
        onClearRecentSongs = soundcloud::clearRecentSoundCloudSongs,
        onOpenGlobalHistory = onOpenGlobalHistory,
        playlists = library.playlists,
        onAddSongToPlaylist = { id, song -> library.addSongToPlaylist(id, song) },
        onCreatePlaylistAndAdd = { name, song -> library.createPlaylistAndAddSong(name, song) },
        savedAlbumUrls = savedAlbumUrls,
        onToggleSaveAlbum = { album -> library.toggleSaveAlbum(album, MusicSource.SOUNDCLOUD) },
        onAddSongsToPlaylist = library::addSongsToPlaylist,
        onCreatePlaylistAndAddSongs = library::createPlaylistAndAddSongs,
        isTabVisible = isSelected,
        bottomContentPadding = bottomReservedPadding
    )
}

@Composable
private fun PlaylistsTabSlot(
    viewModel: PlayerViewModel,
    isSelected: Boolean,
    bottomReservedPadding: Dp,
    onOpenGlobalHistory: () -> Unit,
    openLocalSong: (Song, List<Song>) -> Unit,
    shufflePlayList: (List<Song>) -> Unit
) {
    val library = viewModel.library
    val playback = viewModel.playback
    val maintenance = viewModel.maintenance

    val resolvePlaylistOrigin: (List<Song>) -> PlaybackOrigin = { queue ->
        val selId = library.selectedPlaylistId
        val matched = when {
            selId == FAVORITES_PLAYLIST_ID -> null
            selId != null -> library.playlists.firstOrNull { it.id == selId }
            else -> library.playlists.firstOrNull { it.songs == queue }
        }
        when {
            selId == FAVORITES_PLAYLIST_ID || (selId == null && matched == null && queue == library.favoriteSongs) ->
                PlaybackOrigin(PlaybackOriginKind.FAVORITES, "Favoritos", playlistId = FAVORITES_PLAYLIST_ID)
            matched != null ->
                PlaybackOrigin(PlaybackOriginKind.PLAYLIST, matched.name, playlistId = matched.id)
            else ->
                PlaybackOrigin(PlaybackOriginKind.PLAYLIST, "Playlists")
        }
    }
    PlaylistTabScreen(
        playlists = library.playlists,
        savedAlbums = library.savedAlbums,
        favoriteSongs = library.favoriteSongs,
        onToggleFavorite = library::toggleFavorite,
        onRemoveFavoriteWithUndo = library::removeFavoriteWithUndo,
        currentPlayingSongId = playback.currentSong?.id,
        activePlaybackOrigin = playback.playbackOrigin,
        onSongSelected = { song, activeQueue ->
            playback.updatePlaybackOrigin(resolvePlaylistOrigin(activeQueue))
            openLocalSong(song, activeQueue)
        },
        onShufflePlayAll = { activeQueue ->
            playback.updatePlaybackOrigin(resolvePlaylistOrigin(activeQueue))
            shufflePlayList(activeQueue)
        },
        onPlayNext = { playback.playNextInQueue(it) },
        onAddToQueue = { playback.addToEndOfQueue(it) },
        onCreatePlaylist = { library.createPlaylist(it) },
        onRenamePlaylist = { id, name -> library.renamePlaylist(id, name) },
        onDeletePlaylist = { library.deletePlaylist(it) },
        onTogglePinPlaylist = library::togglePinPlaylist,
        onSortPlaylist = library::sortPlaylist,
        onRestorePlaylistOrder = library::restorePlaylistOrder,
        onSetPlaylistCustomArtwork = library::setPlaylistCustomArtwork,
        onClearPlaylistCustomArtwork = library::clearPlaylistCustomArtwork,
        onOpenSavedAlbum = library::openSavedAlbum,
        onTogglePinSavedAlbum = library::togglePinSavedAlbum,
        onRemoveSavedAlbum = library::removeSavedAlbum,
        onRemoveSongFromPlaylist = { id, songId -> library.removeSongFromPlaylist(id, songId) },
        onMovePlaylistSong = library::movePlaylistSong,
        onImportYouTubePlaylist = { url, cb -> library.importYouTubePlaylist(url, cb) },
        syncingPlaylistIds = library.syncingPlaylistIds,
        pendingNewCounts = library.playlistPendingNewCounts,
        onCheckLinkedPlaylistUpdates = { id -> library.checkLinkedPlaylistForNewTracks(id) },
        onSyncYouTubePlaylist = { id, url, silent, cb ->
            library.syncYouTubePlaylist(id, url, silent, cb)
        },
        downloadState = library.downloadState,
        onDownloadPlaylist = { library.downloadPlaylistOffline(it) },
        onCancelDownload = { library.cancelPlaylistDownload(it) },
        onRemoveOfflineDownload = { library.removePlaylistOfflineDownload(it) },
        selectedPlaylistId = library.selectedPlaylistId,
        onSelectPlaylistId = library::updateSelectedPlaylistId,
        selectedThemeMode = maintenance.selectedThemeMode,
        onSelectThemeMode = maintenance::updateSpatialThemeMode,
        onOpenGlobalHistory = onOpenGlobalHistory,
        isTabVisible = isSelected,
        bottomContentPadding = bottomReservedPadding
    )
}

@Composable
private fun CachedTabSlot(
    isSelected: Boolean,
    content: @Composable () -> Unit
) {
    val alpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(durationMillis = 100),
        label = "TabVisibilityFade"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isSelected) 1f else 0f)
            .layout { measurable, constraints ->
                if (!isSelected && alpha <= 0.01f) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.place(0, 0)
                    }
                }
            }
            .graphicsLayer {
                this.alpha = alpha
            }
    ) {
        content()
    }
}

@Composable
internal fun LiveMiniPlayerDockSlot(
    playback: PlaybackController,
    maintenance: AppMaintenanceController,
    dominantColor: Color
) {
    val song = playback.currentSong ?: return
    val miniCanNext by remember(playback) {
        derivedStateOf {
            playback.currentQueueIndex + 1 in playback.queueList.indices ||
                playback.pendingYouTubeQueue.isNotEmpty() ||
                (playback.repeatMode == Player.REPEAT_MODE_ALL && playback.queueList.size > 1)
        }
    }
    val miniCanPrev by remember(playback) {
        derivedStateOf {
            playback.currentQueueIndex > 0 || playback.hasPendingPreviousRemote
        }
    }
    MiniPlayerBar(
        song = song,
        isPlaying = playback.isPlaying,
        isLoading = playback.isPlayButtonLoading,
        positionProvider = { playback.currentPosition },
        durationProvider = { playback.totalDuration },
        isCovered = maintenance.isPlayerSheetOpen,
        dominantColor = dominantColor,
        canSwipePrevious = miniCanPrev,
        canSwipeNext = miniCanNext,
        onTogglePlay = { playback.togglePlayPause() },
        onPrevious = { playback.skipToPreviousTrackDirect() },
        onNext = { playback.skipToNextTrack() },
        onClick = { maintenance.updatePlayerSheetOpen(true) }
    )
}
