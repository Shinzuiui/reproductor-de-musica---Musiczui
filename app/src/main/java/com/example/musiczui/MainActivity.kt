package com.example.musiczui

import android.Manifest
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import com.example.musiczui.data.GitHubUpdater
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SoundCloudBrandIcon
import com.example.musiczui.ui.components.SpatialAmbientBackdrop
import com.example.musiczui.ui.components.SpatialBottomNavDock
import com.example.musiczui.ui.components.SpatialNavItem
import com.example.musiczui.ui.components.SpatialToastHost
import com.example.musiczui.ui.components.YouTubeBrandIcon
import com.example.musiczui.ui.components.rememberArtworkPaletteColors
import com.example.musiczui.ui.player.EqualizerSheet
import com.example.musiczui.ui.player.FullPlayerContent
import com.example.musiczui.ui.player.MiniPlayerBar
import com.example.musiczui.ui.player.SleepTimerSheet
import com.example.musiczui.ui.screens.AddToPlaylistDialog
import com.example.musiczui.ui.screens.AudioPermissionScreen
import com.example.musiczui.ui.screens.BackupDialog
import com.example.musiczui.ui.screens.FAVORITES_PLAYLIST_ID
import com.example.musiczui.ui.screens.GlobalHistoryDialog
import com.example.musiczui.ui.screens.ListeningStatsDialog
import com.example.musiczui.ui.screens.PlaylistTabScreen
import com.example.musiczui.ui.screens.SongListScreen
import com.example.musiczui.ui.screens.SoundCloudSearchTab
import com.example.musiczui.ui.screens.UpdateCheckerDialog
import com.example.musiczui.ui.screens.YouTubeSearchTab
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.LocalSpatialArtworkEffectConfig
import com.example.musiczui.ui.theme.LocalSpatialWaveformConfig
import com.example.musiczui.ui.theme.SpatialArtworkEffectConfig
import com.example.musiczui.ui.theme.MusiczuiTheme
import com.example.musiczui.ui.theme.SpatialWaveformConfig
import com.example.musiczui.ui.theme.resolveSpatialStyle
import com.example.musiczui.viewmodel.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            MusiczuiTheme {
                MainAppHost()
            }
        }
    }
}

@Composable
fun MainAppHost() {
    val context = LocalContext.current
    val permissionToCheck = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var isPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permissionToCheck) == PackageManager.PERMISSION_GRANTED
        )
    }
    var songList by remember { mutableStateOf(emptyList<Song>()) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(isPermissionGranted) {
        if (isPermissionGranted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            songList = withContext(Dispatchers.IO) {
                getLocalSongs(context)
            }
        }
    }

    val mediaObserverScope = rememberCoroutineScope()
    DisposableEffect(isPermissionGranted, context) {
        if (!isPermissionGranted) {
            return@DisposableEffect onDispose {}
        }
        var reloadJob: Job? = null
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reloadJob?.cancel()
                reloadJob = mediaObserverScope.launch {
                    delay(600L)
                    songList = withContext(Dispatchers.IO) {
                        getLocalSongs(context)
                    }
                }
            }
        }
        val mediaUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        try {
            context.contentResolver.registerContentObserver(mediaUri, true, observer)
        } catch (_: Exception) {}
        onDispose {
            reloadJob?.cancel()
            try {
                context.contentResolver.unregisterContentObserver(observer)
            } catch (_: Exception) {}
        }
    }

    if (!isPermissionGranted) {
        AudioPermissionScreen(
            onPermissionGranted = { isPermissionGranted = true }
        )
    } else {
        val playerViewModel: PlayerViewModel = viewModel()
        MusicPlayerContainer(
            allSongs = songList,
            viewModel = playerViewModel
        )
    }
}

@Composable
fun MusicPlayerContainer(
    allSongs: List<Song>,
    viewModel: PlayerViewModel
) {
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showGlobalHistoryDialog by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showUpdaterDialog by remember { mutableStateOf(false) }
    var historySongPendingPlaylist by remember { mutableStateOf<Song?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri)
        }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackupFromUri(uri)
        }
    }

    val rawTab = viewModel.selectedTab
    val selectedTab = if (!YouTubeHelper.isYouTubeSupported && rawTab == 1) 0 else rawTab
    val showPlayerSheet = viewModel.isPlayerSheetOpen
    val selectedThemeMode = viewModel.selectedThemeMode
    val currentSong = viewModel.currentSong
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.setUiForeground(true)
                Lifecycle.Event.ON_STOP -> viewModel.setUiForeground(false)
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
        paletteCache = viewModel.paletteCache,
        secondaryPaletteCache = viewModel.secondaryPaletteCache
    )

    val resolvedStyle = remember(selectedThemeMode, primaryGlow, secondaryGlow, currentSong?.id) {
        resolveSpatialStyle(
            mode = selectedThemeMode,
            artworkPrimary = if (currentSong != null) primaryGlow else null,
            artworkSecondary = if (currentSong != null) secondaryGlow else null
        )
    }

    val density = LocalDensity.current
    val isKeyboardOpen = WindowInsets.ime.getBottom(density) > 0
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

    val waveformZoomLevel = viewModel.waveformZoomLevel

    CompositionLocalProvider(
        LocalSpatialStyle provides resolvedStyle,
        LocalSpatialWaveformConfig provides SpatialWaveformConfig(
            zoomLevel = waveformZoomLevel,
            onSelectZoomLevel = viewModel::updateWaveformZoomLevel
        ),
        LocalSpatialArtworkEffectConfig provides SpatialArtworkEffectConfig(
            effect = viewModel.artworkEffect,
            onSelectEffect = viewModel::updateArtworkEffect
        )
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
                                    viewModel = viewModel,
                                    dominantColor = resolvedStyle.topGlow
                                )
                            }

                            SpatialBottomNavDock(
                                items = navItems,
                                selectedIndex = selectedTab,
                                onSelect = { index ->
                                    if (index == selectedTab) {
                                        when (index) {
                                            1 -> viewModel.resetYouTubeToHome()
                                            2 -> viewModel.resetSoundCloudToHome()
                                            3 -> viewModel.updateSelectedPlaylistId(null)
                                        }
                                    } else {
                                        viewModel.updateSelectedTab(index)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            val isPlayerOverlayVisible = showPlayerSheet && currentSong != null
            var lastDisplayedPlayerSong by remember { mutableStateOf(currentSong) }
            if (currentSong != null) {
                lastDisplayedPlayerSong = currentSong
            }

            LivePlayerSheetOverlay(
                viewModel = viewModel,
                isVisible = isPlayerOverlayVisible,
                lastDisplayedPlayerSong = lastDisplayedPlayerSong,
                onOpenSleepTimer = { showSleepTimerSheet = true },
                onOpenEqualizer = {
                    viewModel.syncEqualizerFromHardware()
                    showEqualizerSheet = true
                }
            )

            if (showSleepTimerSheet) {
                SleepTimerSheet(
                    onDismiss = { showSleepTimerSheet = false },
                    remainingSeconds = viewModel.sleepTimerRemainingSeconds,
                    isEndOfSongActive = viewModel.isSleepTimerAtEndOfSong,
                    onSetTimerMinutes = { viewModel.setSleepTimer(it) },
                    onSetTimerEndOfSong = { viewModel.setSleepTimerEndOfSong() },
                    onCancelTimer = { viewModel.cancelSleepTimer() }
                )
            }

            if (showEqualizerSheet) {
                EqualizerSheet(
                    onDismiss = { showEqualizerSheet = false },
                    isEnabled = viewModel.isEqEnabled,
                    frequencies = viewModel.eqBandFrequencies,
                    levels = viewModel.eqBandLevels,
                    minLevel = viewModel.eqMinLevel,
                    maxLevel = viewModel.eqMaxLevel,
                    bassBoostStrength = viewModel.bassBoostStrength,
                    presets = viewModel.eqPresets,
                    onToggleEnabled = { viewModel.setEqualizerEnabled(it) },
                    onBandChange = { band, level -> viewModel.setBandLevel(band, level) },
                    onBassBoostChange = { viewModel.setBassBoost(it) },
                    onSelectPreset = { viewModel.applyEqPreset(it) }
                )
            }

            if (showGlobalHistoryDialog) {
                val extractRemoteEntry: (com.example.musiczui.model.GlobalHistoryEntry, Boolean, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit =
                    { entry, fetchRelated, cb ->
                        val url = entry.song.sourceUrl ?: ""
                        val ytItem = YouTubeSearchResult(
                            title = entry.song.title,
                            uploader = entry.song.artist,
                            url = url,
                            thumbnailUrl = entry.song.albumArtUri?.toString(),
                            durationText = ""
                        )
                        when (entry.source) {
                            MusicSource.SOUNDCLOUD -> viewModel.launchSoundCloudItemExtraction(
                                item = ytItem,
                                fetchRelated = fetchRelated,
                                onResolved = cb
                            )
                            MusicSource.YOUTUBE -> viewModel.launchYouTubeItemExtraction(
                                item = ytItem,
                                fetchRelated = fetchRelated,
                                onResolved = cb
                            )
                            MusicSource.LOCAL -> cb(entry.song, emptyList())
                        }
                    }

                GlobalHistoryDialog(
                    history = viewModel.globalHistory,
                    onDismiss = { showGlobalHistoryDialog = false },
                    onPlayEntry = { entry ->
                        if (entry.source == MusicSource.LOCAL) {
                            viewModel.playSongQueue(entry.song, listOf(entry.song), false)
                            viewModel.updatePlayerSheetOpen(true)
                        } else {
                            extractRemoteEntry(entry, true) { song, related ->
                                viewModel.playYouTubeWithQueue(song, related)
                                viewModel.updatePlayerSheetOpen(true)
                            }
                        }
                    },
                    onPlayNext = { entry ->
                        if (entry.source == MusicSource.LOCAL) {
                            viewModel.playNextInQueue(entry.song)
                        } else {
                            extractRemoteEntry(entry, false) { song, _ ->
                                viewModel.playNextInQueue(song)
                            }
                        }
                    },
                    onAddToQueue = { entry ->
                        if (entry.source == MusicSource.LOCAL) {
                            viewModel.addToEndOfQueue(entry.song)
                        } else {
                            extractRemoteEntry(entry, false) { song, _ ->
                                viewModel.addToEndOfQueue(song)
                            }
                        }
                    },
                    onAddToPlaylist = { entry ->
                        if (entry.source == MusicSource.LOCAL) {
                            historySongPendingPlaylist = entry.song
                        } else {
                            extractRemoteEntry(entry, false) { song, _ ->
                                historySongPendingPlaylist = song
                            }
                        }
                    },
                    onClearHistory = viewModel::clearGlobalHistory,
                    onOpenStats = {
                        showGlobalHistoryDialog = false
                        viewModel.refreshListeningStats()
                        showStatsDialog = true
                    },
                    onOpenBackup = {
                        showGlobalHistoryDialog = false
                        showBackupDialog = true
                    },
                    onOpenUpdater = if (YouTubeHelper.isYouTubeSupported) {
                        {
                            showGlobalHistoryDialog = false
                            showUpdaterDialog = true
                            viewModel.checkForGitHubUpdate()
                        }
                    } else {
                        null
                    }
                )
            }

            if (showStatsDialog) {
                ListeningStatsDialog(
                    stats = viewModel.listeningStats,
                    onDismiss = { showStatsDialog = false },
                    onResetStats = viewModel::resetListeningStats
                )
            }

            if (showBackupDialog) {
                BackupDialog(
                    onDismiss = { showBackupDialog = false },
                    onExportClick = {
                        val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                            .format(java.util.Date())
                        exportBackupLauncher.launch("musiczui-backup-$stamp.json")
                    },
                    onImportClick = {
                        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                )
            }

            if (showUpdaterDialog && YouTubeHelper.isYouTubeSupported) {
                val context = LocalContext.current
                val currentVer = remember(context) { GitHubUpdater.getCurrentVersionName(context) }
                UpdateCheckerDialog(
                    currentVersion = currentVer,
                    isChecking = viewModel.isCheckingUpdate,
                    errorMessage = viewModel.updateError,
                    releaseInfo = viewModel.latestRelease,
                    isDownloading = viewModel.isDownloadingUpdate,
                    downloadProgress = viewModel.updateDownloadProgress,
                    onDismiss = { showUpdaterDialog = false },
                    onCheckAgain = viewModel::checkForGitHubUpdate,
                    onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
                    onOpenReleasePage = viewModel::openReleasePage
                )
            }

            historySongPendingPlaylist?.let { pendingSong ->
                AddToPlaylistDialog(
                    song = pendingSong,
                    playlists = viewModel.playlists,
                    onDismiss = { historySongPendingPlaylist = null },
                    onAddToPlaylist = { id, s -> viewModel.addSongToPlaylist(id, s) },
                    onCreatePlaylistAndAdd = { name, s -> viewModel.createPlaylistAndAddSong(name, s) }
                )
            }

            SpatialToastHost()
        }
    }
}

@Composable
private fun MainTabsHost(
    allSongs: List<Song>,
    selectedTab: Int,
    bottomReservedPadding: androidx.compose.ui.unit.Dp,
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
            viewModel.playSongQueue(song, activeQueue, viewModel.isShuffleEnabled)
            viewModel.updatePlayerSheetOpen(true)
        }
    }
    val shufflePlayList: (List<Song>) -> Unit = remember(viewModel) {
        { activeQueue ->
            if (activeQueue.isNotEmpty()) {
                viewModel.playShuffledQueue(activeQueue)
                viewModel.updatePlayerSheetOpen(true)
            }
        }
    }

    val currentPlayingId = viewModel.currentSong?.id
    val selectedThemeMode = viewModel.selectedThemeMode

    Box(modifier = modifier.fillMaxSize()) {
        for (tabIndex in activeTabs) {
            val isSelected = normalizedTab == tabIndex
            key(tabIndex) {
                CachedTabSlot(isSelected = isSelected) {
                    when (tabIndex) {
                        1 -> if (YouTubeHelper.isYouTubeSupported) {
                            YouTubeSearchTab(
                            ytQuery = viewModel.ytQuery,
                            onYtQueryChange = viewModel::updateYtQuery,
                            isSearching = viewModel.ytIsSearching,
                            isExtractingStream = viewModel.ytIsExtractingStream,
                            searchError = viewModel.ytSearchError,
                            onDismissSearchError = viewModel::dismissYtSearchError,
                            searchResults = viewModel.ytSearchResults,
                            foundArtist = viewModel.ytFoundArtist,
                            viewingArtist = viewModel.ytViewingArtist,
                            artistTracks = viewModel.ytArtistTracks,
                            artistAlbums = viewModel.ytArtistAlbums,
                            artistSingles = viewModel.ytArtistSingles,
                            artistNewRelease = viewModel.ytArtistNewRelease,
                            isLoadingArtistDetails = viewModel.ytIsLoadingArtistDetails,
                            viewingAllArtistSongs = viewModel.ytViewingAllArtistSongs,
                            allArtistSongs = viewModel.ytAllArtistSongs,
                            isLoadingAllArtistSongs = viewModel.ytIsLoadingAllArtistSongs,
                            viewingAllArtistAlbums = viewModel.ytViewingAllArtistAlbums,
                            allArtistAlbums = viewModel.ytAllArtistAlbums,
                            isLoadingAllArtistAlbums = viewModel.ytIsLoadingAllArtistAlbums,
                            viewingAlbum = viewModel.ytViewingAlbum,
                            albumTracks = viewModel.ytAlbumTracks,
                            isLoadingAlbumTracks = viewModel.ytIsLoadingAlbumTracks,
                            onPerformSearchOrExtract = {
                                viewModel.submitYouTubeSearchOrUrl { song, pending ->
                                    viewModel.playYouTubeWithQueue(song, pending)
                                    viewModel.updatePlayerSheetOpen(true)
                                }
                            },
                            canGoBackSearch = viewModel.canGoBackInYouTubeSearch,
                            onGoBackSearch = viewModel::goBackInYouTubeSearch,
                            onExtractItem = viewModel::launchYouTubeItemExtraction,
                            onOpenArtist = viewModel::openYouTubeArtist,
                            onCloseArtist = viewModel::closeYouTubeArtist,
                            onOpenAllArtistSongs = viewModel::openAllArtistSongs,
                            onCloseAllArtistSongs = viewModel::closeAllArtistSongs,
                            onOpenAllArtistAlbums = viewModel::openAllArtistAlbums,
                            onCloseAllArtistAlbums = viewModel::closeAllArtistAlbums,
                            onOpenAlbum = viewModel::openYouTubeAlbum,
                            onCloseAlbum = viewModel::closeYouTubeAlbum,
                            selectedThemeMode = selectedThemeMode,
                            onSelectThemeMode = viewModel::updateSpatialThemeMode,
                            onPlayYouTubeWithQueue = { song, pending ->
                                val origin = when {
                                    viewModel.ytViewingAlbum != null -> PlaybackOrigin(
                                        PlaybackOriginKind.YOUTUBE_ALBUM,
                                        viewModel.ytViewingAlbum!!.title,
                                        album = viewModel.ytViewingAlbum
                                    )
                                    viewModel.ytViewingArtist != null -> PlaybackOrigin(
                                        PlaybackOriginKind.YOUTUBE_ARTIST,
                                        viewModel.ytViewingArtist!!.name,
                                        artist = viewModel.ytViewingArtist
                                    )
                                    viewModel.ytSearchResults.isNotEmpty() || viewModel.ytQuery.isNotBlank() ->
                                        PlaybackOrigin(PlaybackOriginKind.YOUTUBE_SEARCH, "YouTube")
                                    else -> PlaybackOrigin(PlaybackOriginKind.YOUTUBE_HOME, "YouTube Music")
                                }
                                viewModel.updatePlaybackOrigin(origin)
                                viewModel.playYouTubeWithQueue(song, pending)
                                viewModel.updatePlayerSheetOpen(true)
                            },
                            onPlayAlbumTrackWithQueue = { song, nextTracks, previousTracks ->
                                val origin = when {
                                    viewModel.ytViewingAlbum != null -> PlaybackOrigin(
                                        PlaybackOriginKind.YOUTUBE_ALBUM,
                                        viewModel.ytViewingAlbum!!.title,
                                        album = viewModel.ytViewingAlbum
                                    )
                                    else -> PlaybackOrigin(PlaybackOriginKind.YOUTUBE_SEARCH, "YouTube")
                                }
                                viewModel.updatePlaybackOrigin(origin)
                                viewModel.playYouTubeWithQueue(
                                    firstSong = song,
                                    pendingTracks = nextTracks,
                                    previousTracks = previousTracks,
                                    shuffleAlbum = viewModel.isShuffleEnabled
                                )
                                viewModel.updatePlayerSheetOpen(true)
                            },
                            isLoadingMoreSearch = viewModel.ytIsLoadingMoreSearch,
                            searchReachedEnd = viewModel.ytSearchReachedEnd,
                            onLoadMoreSearchResults = viewModel::loadMoreYouTubeSearchResults,
                            currentPlayingSongUrl = viewModel.currentSong?.sourceUrl,
                            activePlaybackOrigin = viewModel.playbackOrigin,
                            onPlayNext = { viewModel.playNextInQueue(it) },
                            onAddToQueue = { viewModel.addToEndOfQueue(it) },
                            recentSongs = viewModel.recentYouTubeSongs,
                            homeFeed = viewModel.ytHomeFeed,
                            isLoadingHomeFeed = viewModel.ytIsLoadingHomeFeed,
                            homeFeedError = viewModel.ytHomeFeedError,
                            onLoadHomeFeed = viewModel::loadYouTubeHomeFeedIfNeeded,
                            cacheMaxMb = viewModel.cacheMaxMb,
                            cacheUsedMb = viewModel.cacheUsedMb,
                            offlineUsedMb = viewModel.offlineUsedMb,
                            onSetCacheMaxMb = { viewModel.updateCacheMaxMb(it) },
                            onClearCache = { viewModel.clearYouTubeCache() },
                            onClearOfflineDownloads = { viewModel.clearAllOfflineDownloads() },
                            onClearRecentSongs = { viewModel.clearRecentYouTubeSongs() },
                            onOpenGlobalHistory = onOpenGlobalHistory,
                            favoriteSongs = viewModel.favoriteSongs,
                            playlists = viewModel.playlists,
                            onAddSongToPlaylist = { id, song -> viewModel.addSongToPlaylist(id, song) },
                            onCreatePlaylistAndAdd = { name, song -> viewModel.createPlaylistAndAddSong(name, song) },
                            savedAlbumUrls = viewModel.savedAlbums.map { it.url }.toSet(),
                            onToggleSaveAlbum = { album -> viewModel.toggleSaveAlbum(album, MusicSource.YOUTUBE) },
                            onAddSongsToPlaylist = viewModel::addSongsToPlaylist,
                            onCreatePlaylistAndAddSongs = viewModel::createPlaylistAndAddSongs,
                            isTabVisible = isSelected,
                            bottomContentPadding = bottomReservedPadding
                        )
                        }

                        2 -> if (YouTubeHelper.isYouTubeSupported) {
                            SoundCloudSearchTab(
                                scQuery = viewModel.scQuery,
                                onScQueryChange = viewModel::updateScQuery,
                                isSearching = viewModel.scIsSearching,
                                isExtractingStream = viewModel.scIsExtractingStream,
                                searchError = viewModel.scSearchError,
                                onDismissSearchError = viewModel::dismissScSearchError,
                                searchResults = viewModel.scSearchResults,
                                foundArtist = viewModel.scFoundArtist,
                                viewingArtist = viewModel.scViewingArtist,
                                artistTracks = viewModel.scArtistTracks,
                                artistAlbums = viewModel.scArtistAlbums,
                                artistPlaylists = viewModel.scArtistPlaylists,
                                artistRepostTracks = viewModel.scArtistRepostTracks,
                                artistRepostPlaylists = viewModel.scArtistRepostPlaylists,
                                artistRelatedArtists = viewModel.scArtistRelatedArtists,
                                artistNewRelease = viewModel.scArtistNewRelease,
                                hasMoreReposts = viewModel.scArtistRepostsNextHref != null,
                                isLoadingMoreReposts = viewModel.scIsLoadingMoreReposts,
                                onLoadMoreReposts = viewModel::loadMoreScArtistReposts,
                                onSearchOnYouTube = viewModel::searchTrackOnYouTubeFromSoundCloud,
                                isLoadingArtistDetails = viewModel.scIsLoadingArtistDetails,
                                viewingAllArtistSongs = viewModel.scViewingAllArtistSongs,
                                allArtistSongs = viewModel.scAllArtistSongs,
                                isLoadingAllArtistSongs = viewModel.scIsLoadingAllArtistSongs,
                                viewingAllArtistAlbums = viewModel.scViewingAllArtistAlbums,
                                allArtistAlbums = viewModel.scAllArtistAlbums,
                                isLoadingAllArtistAlbums = viewModel.scIsLoadingAllArtistAlbums,
                                viewingAlbum = viewModel.scViewingAlbum,
                                albumTracks = viewModel.scAlbumTracks,
                                isLoadingAlbumTracks = viewModel.scIsLoadingAlbumTracks,
                                onPerformSearchOrExtract = {
                                    viewModel.submitSoundCloudSearchOrUrl { song, pending ->
                                        viewModel.playYouTubeWithQueue(song, pending)
                                        viewModel.updatePlayerSheetOpen(true)
                                    }
                                },
                                canGoBackSearch = viewModel.canGoBackInSoundCloudSearch,
                                onGoBackSearch = viewModel::goBackInSoundCloudSearch,
                                onExtractItem = viewModel::launchSoundCloudItemExtraction,
                                onOpenArtist = viewModel::openSoundCloudArtist,
                                onCloseArtist = viewModel::closeSoundCloudArtist,
                                onOpenAllArtistSongs = viewModel::openAllScArtistSongs,
                                onCloseAllArtistSongs = viewModel::closeAllScArtistSongs,
                                onOpenAllArtistAlbums = viewModel::openAllScArtistAlbums,
                                onCloseAllArtistAlbums = viewModel::closeAllScArtistAlbums,
                                onOpenAlbum = viewModel::openSoundCloudAlbum,
                                onCloseAlbum = viewModel::closeSoundCloudAlbum,
                                selectedThemeMode = selectedThemeMode,
                                onSelectThemeMode = viewModel::updateSpatialThemeMode,
                                onPlayWithQueue = { song, pending ->
                                    val origin = when {
                                        viewModel.scViewingAlbum != null -> PlaybackOrigin(
                                            PlaybackOriginKind.SOUNDCLOUD_ALBUM,
                                            viewModel.scViewingAlbum!!.title,
                                            album = viewModel.scViewingAlbum
                                        )
                                        viewModel.scViewingArtist != null -> PlaybackOrigin(
                                            PlaybackOriginKind.SOUNDCLOUD_ARTIST,
                                            viewModel.scViewingArtist!!.name,
                                            artist = viewModel.scViewingArtist
                                        )
                                        viewModel.scSearchResults.isNotEmpty() || viewModel.scQuery.isNotBlank() ->
                                            PlaybackOrigin(PlaybackOriginKind.SOUNDCLOUD_SEARCH, "SoundCloud")
                                        else -> PlaybackOrigin(PlaybackOriginKind.SOUNDCLOUD_HOME, "SoundCloud")
                                    }
                                    viewModel.updatePlaybackOrigin(origin)
                                    viewModel.playYouTubeWithQueue(song, pending)
                                    viewModel.updatePlayerSheetOpen(true)
                                },
                                onPlayAlbumTrackWithQueue = { song, nextTracks, previousTracks ->
                                    val origin = when {
                                        viewModel.scViewingAlbum != null -> PlaybackOrigin(
                                            PlaybackOriginKind.SOUNDCLOUD_ALBUM,
                                            viewModel.scViewingAlbum!!.title,
                                            album = viewModel.scViewingAlbum
                                        )
                                        else -> PlaybackOrigin(PlaybackOriginKind.SOUNDCLOUD_SEARCH, "SoundCloud")
                                    }
                                    viewModel.updatePlaybackOrigin(origin)
                                    viewModel.playYouTubeWithQueue(
                                        firstSong = song,
                                        pendingTracks = nextTracks,
                                        previousTracks = previousTracks,
                                        shuffleAlbum = viewModel.isShuffleEnabled
                                    )
                                    viewModel.updatePlayerSheetOpen(true)
                                },
                                isLoadingMoreSearch = viewModel.scIsLoadingMoreSearch,
                                searchReachedEnd = viewModel.scSearchReachedEnd,
                                onLoadMoreSearchResults = viewModel::loadMoreSoundCloudSearchResults,
                                currentPlayingSongUrl = viewModel.currentSong?.sourceUrl,
                                activePlaybackOrigin = viewModel.playbackOrigin,
                                onPlayNext = { viewModel.playNextInQueue(it) },
                                onAddToQueue = { viewModel.addToEndOfQueue(it) },
                                recentSongs = viewModel.recentSoundCloudSongs,
                                homeFeed = viewModel.scHomeFeed,
                                isLoadingHomeFeed = viewModel.scIsLoadingHomeFeed,
                                homeFeedError = viewModel.scHomeFeedError,
                                onLoadHomeFeed = viewModel::loadSoundCloudHomeFeedIfNeeded,
                                onClearRecentSongs = viewModel::clearRecentSoundCloudSongs,
                                onOpenGlobalHistory = onOpenGlobalHistory,
                                playlists = viewModel.playlists,
                                onAddSongToPlaylist = { id, song -> viewModel.addSongToPlaylist(id, song) },
                                onCreatePlaylistAndAdd = { name, song -> viewModel.createPlaylistAndAddSong(name, song) },
                                savedAlbumUrls = viewModel.savedAlbums.map { it.url }.toSet(),
                                onToggleSaveAlbum = { album -> viewModel.toggleSaveAlbum(album, MusicSource.SOUNDCLOUD) },
                                onAddSongsToPlaylist = viewModel::addSongsToPlaylist,
                                onCreatePlaylistAndAddSongs = viewModel::createPlaylistAndAddSongs,
                                isTabVisible = isSelected,
                                bottomContentPadding = bottomReservedPadding
                            )
                        }

                        3 -> {
                            val resolvePlaylistOrigin: (List<Song>) -> PlaybackOrigin = { queue ->
                                val selId = viewModel.selectedPlaylistId
                                val matched = when {
                                    selId == FAVORITES_PLAYLIST_ID -> null
                                    selId != null -> viewModel.playlists.firstOrNull { it.id == selId }
                                    else -> viewModel.playlists.firstOrNull { it.songs == queue }
                                }
                                when {
                                    selId == FAVORITES_PLAYLIST_ID || (selId == null && matched == null && queue == viewModel.favoriteSongs) ->
                                        PlaybackOrigin(PlaybackOriginKind.FAVORITES, "Favoritos", playlistId = FAVORITES_PLAYLIST_ID)
                                    matched != null ->
                                        PlaybackOrigin(PlaybackOriginKind.PLAYLIST, matched.name, playlistId = matched.id)
                                    else ->
                                        PlaybackOrigin(PlaybackOriginKind.PLAYLIST, "Playlists")
                                }
                            }
                            PlaylistTabScreen(
                                playlists = viewModel.playlists,
                                savedAlbums = viewModel.savedAlbums,
                                favoriteSongs = viewModel.favoriteSongs,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onRemoveFavoriteWithUndo = viewModel::removeFavoriteWithUndo,
                                currentPlayingSongId = currentPlayingId,
                                activePlaybackOrigin = viewModel.playbackOrigin,
                                onSongSelected = { song, activeQueue ->
                                    viewModel.updatePlaybackOrigin(resolvePlaylistOrigin(activeQueue))
                                    openLocalSong(song, activeQueue)
                                },
                                onShufflePlayAll = { activeQueue ->
                                    viewModel.updatePlaybackOrigin(resolvePlaylistOrigin(activeQueue))
                                    shufflePlayList(activeQueue)
                                },
                                onPlayNext = { viewModel.playNextInQueue(it) },
                                onAddToQueue = { viewModel.addToEndOfQueue(it) },
                                onCreatePlaylist = { viewModel.createPlaylist(it) },
                                onRenamePlaylist = { id, name -> viewModel.renamePlaylist(id, name) },
                                onDeletePlaylist = { viewModel.deletePlaylist(it) },
                                onTogglePinPlaylist = viewModel::togglePinPlaylist,
                                onSortPlaylist = viewModel::sortPlaylist,
                                onRestorePlaylistOrder = viewModel::restorePlaylistOrder,
                                onSetPlaylistCustomArtwork = viewModel::setPlaylistCustomArtwork,
                                onClearPlaylistCustomArtwork = viewModel::clearPlaylistCustomArtwork,
                                onOpenSavedAlbum = viewModel::openSavedAlbum,
                                onTogglePinSavedAlbum = viewModel::togglePinSavedAlbum,
                                onRemoveSavedAlbum = viewModel::removeSavedAlbum,
                                onRemoveSongFromPlaylist = { id, songId -> viewModel.removeSongFromPlaylist(id, songId) },
                                onMovePlaylistSong = viewModel::movePlaylistSong,
                                onImportYouTubePlaylist = { url, cb -> viewModel.importYouTubePlaylist(url, cb) },
                                syncingPlaylistIds = viewModel.syncingPlaylistIds,
                                pendingNewCounts = viewModel.playlistPendingNewCounts,
                                onCheckLinkedPlaylistUpdates = { id -> viewModel.checkLinkedPlaylistForNewTracks(id) },
                                onSyncYouTubePlaylist = { id, url, silent, cb ->
                                    viewModel.syncYouTubePlaylist(id, url, silent, cb)
                                },
                                downloadState = viewModel.downloadState,
                                onDownloadPlaylist = { viewModel.downloadPlaylistOffline(it) },
                                onCancelDownload = { viewModel.cancelPlaylistDownload(it) },
                                onRemoveOfflineDownload = { viewModel.removePlaylistOfflineDownload(it) },
                                selectedPlaylistId = viewModel.selectedPlaylistId,
                                onSelectPlaylistId = viewModel::updateSelectedPlaylistId,
                                selectedThemeMode = selectedThemeMode,
                                onSelectThemeMode = viewModel::updateSpatialThemeMode,
                                onOpenGlobalHistory = onOpenGlobalHistory,
                                isTabVisible = isSelected,
                                bottomContentPadding = bottomReservedPadding
                            )
                        }

                        else -> SongListScreen(
                            songs = allSongs,
                            favoriteSongs = viewModel.favoriteSongs,
                            isFavoritesMode = false,
                            currentPlayingSongId = currentPlayingId,
                            playlists = viewModel.playlists,
                            selectedThemeMode = selectedThemeMode,
                            onSelectThemeMode = viewModel::updateSpatialThemeMode,
                            onOpenGlobalHistory = onOpenGlobalHistory,
                            onNavigateToLocal = { viewModel.updateSelectedTab(0) },
                            bottomContentPadding = bottomReservedPadding,
                            onSongSelected = { song, activeQueue ->
                                viewModel.updatePlaybackOrigin(PlaybackOrigin(PlaybackOriginKind.LOCAL, "Música local"))
                                openLocalSong(song, activeQueue)
                            },
                            onShufflePlayAll = { activeQueue ->
                                viewModel.updatePlaybackOrigin(PlaybackOrigin(PlaybackOriginKind.LOCAL, "Música local"))
                                shufflePlayList(activeQueue)
                            },
                            onPlayNext = { viewModel.playNextInQueue(it) },
                            onAddToQueue = { viewModel.addToEndOfQueue(it) },
                            onAddSongToPlaylist = { id, song -> viewModel.addSongToPlaylist(id, song) },
                            onCreatePlaylistAndAdd = { name, song -> viewModel.createPlaylistAndAddSong(name, song) }
                        )
                    }
                }
            }
        }
    }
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
private fun LiveMiniPlayerDockSlot(
    viewModel: PlayerViewModel,
    dominantColor: Color
) {
    val song = viewModel.currentSong ?: return
    val miniCanNext = viewModel.currentQueueIndex + 1 in viewModel.queueList.indices ||
        viewModel.pendingYouTubeQueue.isNotEmpty() ||
        (viewModel.repeatMode == Player.REPEAT_MODE_ALL && viewModel.queueList.size > 1)
    val miniCanPrev = viewModel.currentQueueIndex > 0 || viewModel.hasPendingPreviousRemote
    MiniPlayerBar(
        song = song,
        isPlaying = viewModel.isPlaying,
        isLoading = viewModel.isPlayButtonLoading,
        positionProvider = { viewModel.currentPosition },
        durationProvider = { viewModel.totalDuration },
        isCovered = viewModel.isPlayerSheetOpen,
        dominantColor = dominantColor,
        canSwipePrevious = miniCanPrev,
        canSwipeNext = miniCanNext,
        onTogglePlay = { viewModel.togglePlayPause() },
        onPrevious = { viewModel.skipToPreviousTrackDirect() },
        onNext = { viewModel.skipToNextTrack() },
        onClick = { viewModel.updatePlayerSheetOpen(true) }
    )
}

@Composable
private fun LivePlayerSheetOverlay(
    viewModel: PlayerViewModel,
    isVisible: Boolean,
    lastDisplayedPlayerSong: Song?,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit
) {
    BackHandler(enabled = isVisible) {
        viewModel.updatePlayerSheetOpen(false)
    }

    val sheetDragY = remember { Animatable(0f) }
    val sheetScope = rememberCoroutineScope()
    var sheetHeightPx by remember { mutableFloatStateOf(1600f) }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            sheetDragY.snapTo(0f)
        }
    }

    val dismissVelocityThresholdPx = 700f
    val resolveDismissThresholdPx = { (sheetHeightPx * 0.13f).coerceAtLeast(140f) }

    val playerSheetNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val cur = sheetDragY.value
                if (cur > 0f && available.y < 0f) {
                    val consumedY = available.y.coerceAtLeast(-cur)
                    sheetScope.launch {
                        sheetDragY.snapTo((cur + consumedY).coerceAtLeast(0f))
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    val cur = sheetDragY.value
                    sheetScope.launch {
                        sheetDragY.snapTo((cur + available.y).coerceAtLeast(0f))
                    }
                    return Offset(0f, available.y)
                }
                return if (available.y < 0f) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val cur = sheetDragY.value
                if (cur > 0f) {
                    if (cur > resolveDismissThresholdPx() || available.y > dismissVelocityThresholdPx) {
                        viewModel.updatePlayerSheetOpen(false)
                    } else {
                        sheetDragY.animateTo(
                            0f,
                            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                        )
                    }
                    return available
                }
                return if (available.y < 0f) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(260)) { it },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(220)) { it }
    ) {
        val activePlayerSong = lastDisplayedPlayerSong ?: return@AnimatedVisibility
        Box(modifier = Modifier.fillMaxSize()) {
            // Fondo atenuado progresivo según el desplazamiento vertical de la lámina
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val dragFraction = (sheetDragY.value / sheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val scrimAlpha = (0.70f * (1f - dragFraction)).coerceIn(0f, 0.70f)
                        if (scrimAlpha > 0f) {
                            drawRect(color = Color.Black, alpha = scrimAlpha)
                        }
                    }
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { viewModel.updatePlayerSheetOpen(false) }
            )

            // Contenedor estacionario que captura arrastre y velocidad real 1:1 en todas las pestañas
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .onSizeChanged { sheetHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                    .nestedScroll(playerSheetNestedScroll)
                    .pointerInput(Unit) {
                        val velocityTracker = VelocityTracker()
                        var seededStart = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                seededStart = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (!seededStart) {
                                    velocityTracker.addPosition(change.previousUptimeMillis, change.previousPosition)
                                    seededStart = true
                                }
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val cur = sheetDragY.value
                                if (dragAmount > 0f || cur > 0f) {
                                    change.consume()
                                    sheetScope.launch {
                                        sheetDragY.snapTo((cur + dragAmount).coerceAtLeast(0f))
                                    }
                                }
                            },
                            onDragEnd = {
                                val cur = sheetDragY.value
                                if (cur > 0f) {
                                    val velocityY = velocityTracker.calculateVelocity().y
                                    if (cur > resolveDismissThresholdPx() || velocityY > dismissVelocityThresholdPx) {
                                        viewModel.updatePlayerSheetOpen(false)
                                    } else {
                                        sheetScope.launch {
                                            sheetDragY.animateTo(
                                                0f,
                                                spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                if (sheetDragY.value > 0f) {
                                    sheetScope.launch {
                                        sheetDragY.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                }
                            }
                        )
                    }
            ) {
                // Superficie visual animada sin interferir con el tracking de coordenadas del gesto
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationY = sheetDragY.value.coerceAtLeast(0f)
                        }
                        .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                ) {
                    FullPlayerContent(
                        song = activePlayerSong,
                        isPlaying = viewModel.isPlaying,
                        isLoading = viewModel.isPlayButtonLoading,
                        hasPendingPreviousRemote = viewModel.hasPendingPreviousRemote,
                        positionProvider = { viewModel.currentPosition },
                        durationProvider = { viewModel.totalDuration },
                        isFavorite = viewModel.isCurrentSongFavorite,
                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                        speed = viewModel.speed,
                        pitchSemiTones = viewModel.pitchSemiTones,
                        reverbWet = viewModel.reverbWet,
                        reverbRoomSize = viewModel.reverbRoomSize,
                        reverbLowCutHz = viewModel.reverbLowCutHz,
                        reverbHighCutHz = viewModel.reverbHighCutHz,
                        reverbPreDelayMs = viewModel.reverbPreDelayMs,
                        spatialMode = viewModel.spatialMode,
                        spatialIntensity = viewModel.spatialIntensity,
                        isVinylLinked = viewModel.isVinylLinked,
                        isFormantPreserved = viewModel.isFormantPreserved,
                        transientMode = viewModel.transientMode,
                        isShuffleEnabled = viewModel.isShuffleEnabled,
                        repeatMode = viewModel.repeatMode,
                        audioLevelProvider = { viewModel.liveAudioLevel },
                        selectedThemeMode = viewModel.selectedThemeMode,
                        onSelectThemeMode = viewModel::updateSpatialThemeMode,
                        queueList = viewModel.queueList,
                        currentQueueIndex = viewModel.currentQueueIndex,
                        paletteCache = viewModel.paletteCache,
                        onSpeedChange = { viewModel.updateSpeed(it) },
                        onPitchChange = { viewModel.updatePitch(it) },
                        onReverbChange = { viewModel.updateReverb(it) },
                        onReverbRoomSizeChange = { viewModel.updateReverbAdvanced(roomSize = it) },
                        onReverbLowCutChange = { viewModel.updateReverbAdvanced(lowCutHz = it) },
                        onReverbHighCutChange = { viewModel.updateReverbAdvanced(highCutHz = it) },
                        onReverbPreDelayChange = { viewModel.updateReverbAdvanced(preDelayMs = it) },
                        onApplyReverbPreset = { room, low, high, preDelay ->
                            viewModel.applyReverbPreset(room, low, high, preDelay)
                        },
                        onSpatialModeChange = { viewModel.updateSpatialMode(it) },
                        onSpatialIntensityChange = { viewModel.updateSpatialIntensity(it) },
                        onVinylLinkedToggle = { viewModel.toggleVinylLinked() },
                        onFormantToggle = { viewModel.toggleFormant() },
                        onTransientModeChange = { viewModel.updateTransientMode(it) },
                        onShuffleToggle = { viewModel.toggleShuffle() },
                        onRepeatToggle = { viewModel.toggleRepeat() },
                        onApplyPreset = { s, p, r -> viewModel.applyPreset(s, p, r) },
                        onSelectQueueIndex = { viewModel.skipToQueueIndex(it) },
                        onMoveQueueItem = { from, to -> viewModel.moveQueueItem(from, to) },
                        onMovePendingItem = { from, to -> viewModel.movePendingYouTubeItem(from, to) },
                        onRemoveQueueItem = { viewModel.removeQueueItem(it) },
                        loopA = viewModel.loopA,
                        loopB = viewModel.loopB,
                        isLoopActive = viewModel.isLoopActive,
                        onSetLoopA = { viewModel.setLoopA() },
                        onSetLoopB = { viewModel.setLoopB() },
                        onToggleLoop = { viewModel.toggleLoop() },
                        onClearLoop = { viewModel.clearLoop() },
                        pendingYouTubeQueue = viewModel.pendingYouTubeQueue,
                        onSelectPendingTrack = { viewModel.playPendingYouTubeTrack(it) },
                        onTogglePlay = { viewModel.togglePlayPause() },
                        onPrevious = { viewModel.skipToPreviousTrack() },
                        onSwipePrevious = { viewModel.skipToPreviousTrackDirect() },
                        onNext = { viewModel.skipToNextTrack() },
                        onSeek = { viewModel.seekTo(it) },
                        sleepTimerRemainingSeconds = viewModel.sleepTimerRemainingSeconds,
                        isSleepTimerAtEndOfSong = viewModel.isSleepTimerAtEndOfSong,
                        isEqEnabled = viewModel.isEqEnabled,
                        onOpenSleepTimer = onOpenSleepTimer,
                        onOpenEqualizer = onOpenEqualizer,
                        onDismiss = { viewModel.updatePlayerSheetOpen(false) },
                        preAmpGainDb = viewModel.preAmpGainDb,
                        onPreAmpChange = { viewModel.updatePreAmpGain(it) },
                        normalizationEnabled = viewModel.normalizationEnabled,
                        onToggleNormalization = { viewModel.toggleNormalization() },
                        crossfadeSeconds = viewModel.crossfadeSeconds,
                        onCrossfadeSecondsChange = { viewModel.updateCrossfadeSeconds(it) },
                        currentOutputRoute = viewModel.currentOutputRoute,
                        autoRouteProfilesEnabled = viewModel.autoRouteProfilesEnabled,
                        onToggleAutoRouteProfiles = { viewModel.toggleAutoRouteProfiles() },
                        customPresets = viewModel.customDspPresets,
                        onSaveCustomPreset = { viewModel.saveCustomDspPreset(it) },
                        onApplyCustomPreset = { viewModel.applyCustomDspPreset(it) },
                        onDeleteCustomPreset = { viewModel.deleteCustomDspPreset(it) },
                        playlists = viewModel.playlists,
                        onAddSongToPlaylist = { id, s -> viewModel.addSongToPlaylist(id, s) },
                        onCreatePlaylistAndAdd = { name, s -> viewModel.createPlaylistAndAddSong(name, s) },
                        onArtistClick = viewModel::openArtistFromPlayer,
                        playbackOrigin = viewModel.playbackOrigin,
                        onOpenPlaybackOrigin = viewModel::openPlaybackOrigin,
                        realWaveformBars = viewModel.currentWaveformBars
                    )
                }
            }
        }
    }
}
