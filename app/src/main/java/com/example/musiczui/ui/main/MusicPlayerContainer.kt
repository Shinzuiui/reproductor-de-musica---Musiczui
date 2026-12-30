package com.example.musiczui.ui.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SoundCloudBrandIcon
import com.example.musiczui.ui.components.SpatialAmbientBackdrop
import com.example.musiczui.ui.components.SpatialBottomNavDock
import com.example.musiczui.ui.components.SpatialNavItem
import com.example.musiczui.ui.components.SpatialToastHost
import com.example.musiczui.ui.components.YouTubeBrandIcon
import com.example.musiczui.ui.components.rememberArtworkPaletteColors
import com.example.musiczui.ui.theme.LocalSpatialArtworkEffectConfig
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.LocalSpatialWaveformConfig
import com.example.musiczui.ui.theme.SpatialArtworkEffectConfig
import com.example.musiczui.ui.theme.SpatialWaveformConfig
import com.example.musiczui.ui.theme.resolveSpatialStyle
import com.example.musiczui.viewmodel.PlayerViewModel

@Composable
fun MusicPlayerContainer(
    allSongs: List<Song>,
    viewModel: PlayerViewModel
) {
    val maintenance = viewModel.maintenance
    val playback = viewModel.playback

    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showGlobalHistoryDialog by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showUpdaterDialog by remember { mutableStateOf(false) }
    var historySongPendingPlaylist by remember { mutableStateOf<Song?>(null) }

    val rawTab = maintenance.selectedTab
    val selectedTab = if (!YouTubeHelper.isYouTubeSupported && rawTab == 1) 0 else rawTab
    val showPlayerSheet = maintenance.isPlayerSheetOpen
    val selectedThemeMode = maintenance.selectedThemeMode
    val currentSong = playback.currentSong
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, playback) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> playback.setUiForeground(true)
                Lifecycle.Event.ON_STOP -> playback.setUiForeground(false)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val (primaryGlow, secondaryGlow) = rememberArtworkPaletteColors(
        songId = currentSong?.id,
        albumArtUri = currentSong?.albumArtUri,
        paletteCache = maintenance.paletteCache,
        secondaryPaletteCache = maintenance.secondaryPaletteCache
    )

    val resolvedStyle = remember(selectedThemeMode, primaryGlow, secondaryGlow, currentSong?.id) {
        resolveSpatialStyle(
            mode = selectedThemeMode,
            artworkPrimary = if (currentSong != null) primaryGlow else null,
            artworkSecondary = if (currentSong != null) secondaryGlow else null
        )
    }

    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val isKeyboardOpen by remember(density, imeInsets) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val bottomReservedPadding = when {
        isKeyboardOpen -> 16.dp
        currentSong != null -> 164.dp
        else -> 92.dp
    }

    val navItems = remember {
        buildList {
            add(SpatialNavItem(0, "Local", Icons.Rounded.LibraryMusic))
            if (YouTubeHelper.isYouTubeSupported) {
                add(SpatialNavItem(1, "YouTube", YouTubeBrandIcon))
                add(SpatialNavItem(2, "SoundCloud", SoundCloudBrandIcon))
            }
            add(SpatialNavItem(3, "Playlists", Icons.AutoMirrored.Rounded.QueueMusic))
        }
    }

    val waveformZoomLevel = maintenance.waveformZoomLevel
    val waveformConfig = remember(waveformZoomLevel, maintenance) {
        SpatialWaveformConfig(
            zoomLevel = waveformZoomLevel,
            onSelectZoomLevel = maintenance::updateWaveformZoomLevel
        )
    }
    val artworkEffect = maintenance.artworkEffect
    val artworkEffectConfig = remember(artworkEffect, maintenance) {
        SpatialArtworkEffectConfig(
            effect = artworkEffect,
            onSelectEffect = maintenance::updateArtworkEffect
        )
    }

    CompositionLocalProvider(
        LocalSpatialStyle provides resolvedStyle,
        LocalSpatialWaveformConfig provides waveformConfig,
        LocalSpatialArtworkEffectConfig provides artworkEffectConfig
    ) {
        SpatialAmbientBackdrop(
            dominantColor = resolvedStyle.topGlow,
            artworkUri = currentSong?.albumArtUri
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                MainTabsHost(
                    allSongs = allSongs,
                    selectedTab = selectedTab,
                    bottomReservedPadding = bottomReservedPadding,
                    onOpenGlobalHistory = { showGlobalHistoryDialog = true },
                    viewModel = viewModel
                )

                // Dock inferior espacial flotante: Minirreproductor + Cápsula de Navegación
                AnimatedVisibility(
                    visible = !isKeyboardOpen,
                    enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .zIndex(5f)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        // Bloquea toques y arrastres accidentales en el hueco inferior, márgenes y entre barras
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Main)
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AnimatedVisibility(
                                visible = currentSong != null,
                                enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
                                exit = fadeOut() + slideOutVertically(targetOffsetY = { it })
                            ) {
                                LiveMiniPlayerDockSlot(
                                    playback = playback,
                                    maintenance = maintenance,
                                    dominantColor = resolvedStyle.topGlow
                                )
                            }

                            SpatialBottomNavDock(
                                items = navItems,
                                selectedIndex = selectedTab,
                                onSelect = { index ->
                                    if (index == selectedTab) {
                                        when (index) {
                                            1 -> viewModel.youtube.resetYouTubeToHome()
                                            2 -> viewModel.soundcloud.resetSoundCloudToHome()
                                            3 -> viewModel.library.updateSelectedPlaylistId(null)
                                        }
                                    } else {
                                        maintenance.updateSelectedTab(index)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            val isPlayerOverlayVisible = showPlayerSheet && currentSong != null
            var lastDisplayedPlayerSong by remember { mutableStateOf(currentSong) }
            var lastDisplayedPrimaryGlow by remember { mutableStateOf(primaryGlow) }
            if (currentSong != null) {
                lastDisplayedPlayerSong = currentSong
                lastDisplayedPrimaryGlow = primaryGlow
            }

            LivePlayerSheetOverlay(
                viewModel = viewModel,
                isVisible = isPlayerOverlayVisible,
                lastDisplayedPlayerSong = lastDisplayedPlayerSong,
                extractedPrimaryColor = lastDisplayedPrimaryGlow,
                onOpenSleepTimer = { showSleepTimerSheet = true },
                onOpenEqualizer = {
                    viewModel.dsp.syncEqualizerFromHardware()
                    showEqualizerSheet = true
                }
            )

            AppDialogsHost(
                viewModel = viewModel,
                showSleepTimerSheet = showSleepTimerSheet,
                onDismissSleepTimer = { showSleepTimerSheet = false },
                showEqualizerSheet = showEqualizerSheet,
                onDismissEqualizer = { showEqualizerSheet = false },
                showGlobalHistoryDialog = showGlobalHistoryDialog,
                onDismissGlobalHistory = { showGlobalHistoryDialog = false },
                showStatsDialog = showStatsDialog,
                onOpenStats = {
                    showGlobalHistoryDialog = false
                    maintenance.refreshListeningStats()
                    showStatsDialog = true
                },
                onDismissStats = { showStatsDialog = false },
                showBackupDialog = showBackupDialog,
                onOpenBackup = {
                    showGlobalHistoryDialog = false
                    showBackupDialog = true
                },
                onDismissBackup = { showBackupDialog = false },
                showUpdaterDialog = showUpdaterDialog,
                onOpenUpdater = {
                    showGlobalHistoryDialog = false
                    showUpdaterDialog = true
                    maintenance.checkForGitHubUpdate()
                },
                onDismissUpdater = { showUpdaterDialog = false },
                historySongPendingPlaylist = historySongPendingPlaylist,
                onHistorySongPendingPlaylistChange = { historySongPendingPlaylist = it }
            )

            SpatialToastHost()
        }
    }
}
