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
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Song
import com.example.musiczui.ui.player.MiniPlayerBar
import com.example.musiczui.ui.screens.SongListScreen
import com.example.musiczui.ui.screens.playlists.PlaylistTabScreen
import com.example.musiczui.ui.screens.soundcloud.SoundCloudSearchTab
import com.example.musiczui.ui.screens.youtube.YouTubeSearchTab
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
                            YouTubeSearchTab(
                                youtube = viewModel.youtube,
                                playback = viewModel.playback,
                                library = viewModel.library,
                                maintenance = viewModel.maintenance,
                                onOpenGlobalHistory = onOpenGlobalHistory,
                                isTabVisible = isSelected,
                                bottomContentPadding = bottomReservedPadding
                            )
                        }

                        2 -> if (YouTubeHelper.isYouTubeSupported) {
                            SoundCloudSearchTab(
                                soundcloud = viewModel.soundcloud,
                                playback = viewModel.playback,
                                library = viewModel.library,
                                maintenance = viewModel.maintenance,
                                onSearchOnYouTube = viewModel::searchTrackOnYouTubeFromSoundCloud,
                                onOpenGlobalHistory = onOpenGlobalHistory,
                                isTabVisible = isSelected,
                                bottomContentPadding = bottomReservedPadding
                            )
                        }

                        3 -> PlaylistTabScreen(
                            library = viewModel.library,
                            playback = viewModel.playback,
                            maintenance = viewModel.maintenance,
                            onOpenGlobalHistory = onOpenGlobalHistory,
                            onOpenLocalSong = openLocalSong,
                            onShufflePlayList = shufflePlayList,
                            isTabVisible = isSelected,
                            bottomContentPadding = bottomReservedPadding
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
