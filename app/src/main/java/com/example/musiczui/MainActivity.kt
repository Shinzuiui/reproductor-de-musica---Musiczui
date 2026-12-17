package com.example.musiczui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.musiczui.model.Song
import com.example.musiczui.ui.player.FullPlayerContent
import com.example.musiczui.ui.player.MiniPlayerBar
import com.example.musiczui.ui.screens.AudioPermissionScreen
import com.example.musiczui.ui.screens.SongListScreen
import com.example.musiczui.ui.theme.MusiczuiTheme
import com.example.musiczui.viewmodel.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerContainer(
    allSongs: List<Song>,
    viewModel: PlayerViewModel
) {
    var showPlayerSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            SongListScreen(
                songs = allSongs,
                favoriteSongs = viewModel.favoriteSongs,
                currentPlayingSongId = viewModel.currentSong?.id,
                onSongSelected = { song, activeQueue ->
                    viewModel.playSongQueue(song, activeQueue, viewModel.isShuffleEnabled)
                    showPlayerSheet = true
                },
                onPlayYouTubeWithQueue = { song, pending ->
                    viewModel.playYouTubeWithQueue(song, pending)
                    showPlayerSheet = true
                },
                onShufflePlayAll = { activeQueue ->
                    if (activeQueue.isNotEmpty()) {
                        viewModel.playShuffledQueue(activeQueue)
                        showPlayerSheet = true
                    }
                },
                onPlayNext = { viewModel.playNextInQueue(it) },
                onAddToQueue = { viewModel.addToEndOfQueue(it) },
                playlists = viewModel.playlists,
                onCreatePlaylist = { viewModel.createPlaylist(it) },
                onRenamePlaylist = { id, name -> viewModel.renamePlaylist(id, name) },
                onDeletePlaylist = { viewModel.deletePlaylist(it) },
                onAddSongToPlaylist = { id, song -> viewModel.addSongToPlaylist(id, song) },
                onCreatePlaylistAndAdd = { name, song -> viewModel.createPlaylistAndAddSong(name, song) },
                onRemoveSongFromPlaylist = { id, songId -> viewModel.removeSongFromPlaylist(id, songId) },
                onImportYouTubePlaylist = { url, cb -> viewModel.importYouTubePlaylist(url, cb) },
                syncingPlaylistIds = viewModel.syncingPlaylistIds,
                onSyncYouTubePlaylist = { id, url, silent, cb ->
                    viewModel.syncYouTubePlaylist(id, url, silent, cb)
                },
                recentYouTubeSongs = viewModel.recentYouTubeSongs,
                cacheMaxMb = viewModel.cacheMaxMb,
                cacheUsedMb = viewModel.cacheUsedMb,
                onSetCacheMaxMb = { viewModel.updateCacheMaxMb(it) },
                onClearCache = { viewModel.clearYouTubeCache() },
                onClearRecentSongs = { viewModel.clearRecentYouTubeSongs() }
            )

            AnimatedVisibility(
                visible = viewModel.currentSong != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                viewModel.currentSong?.let { song ->
                    MiniPlayerBar(
                        song = song,
                        isPlaying = viewModel.isPlaying,
                        currentPosition = viewModel.currentPosition,
                        totalDuration = viewModel.totalDuration,
                        onTogglePlay = { viewModel.togglePlayPause() },
                        onNext = { viewModel.skipToNextTrack() },
                        onClick = { showPlayerSheet = true }
                    )
                }
            }
        }

        if (showPlayerSheet && viewModel.currentSong != null) {
            ModalBottomSheet(
                onDismissRequest = { showPlayerSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface,
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                FullPlayerContent(
                    song = viewModel.currentSong!!,
                    isPlaying = viewModel.isPlaying,
                    currentPosition = viewModel.currentPosition,
                    totalDuration = viewModel.totalDuration,
                    isFavorite = viewModel.isCurrentSongFavorite,            // <-- Conectar estado
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    speed = viewModel.speed,
                    pitchSemiTones = viewModel.pitchSemiTones,
                    reverbWet = viewModel.reverbWet,
                    isVinylLinked = viewModel.isVinylLinked,
                    isFormantPreserved = viewModel.isFormantPreserved,
                    transientMode = viewModel.transientMode,
                    isShuffleEnabled = viewModel.isShuffleEnabled,
                    repeatMode = viewModel.repeatMode,
                    queueList = viewModel.queueList,
                    currentQueueIndex = viewModel.currentQueueIndex,
                    paletteCache = viewModel.paletteCache,
                    onSpeedChange = { viewModel.updateSpeed(it) },
                    onPitchChange = { viewModel.updatePitch(it) },
                    onReverbChange = { viewModel.updateReverb(it) },
                    onVinylLinkedToggle = { viewModel.toggleVinylLinked() },
                    onFormantToggle = { viewModel.toggleFormant() },
                    onTransientModeChange = { viewModel.updateTransientMode(it) },
                    onShuffleToggle = { viewModel.toggleShuffle() },
                    onRepeatToggle = { viewModel.toggleRepeat() },
                    onApplyPreset = { s, p, r -> viewModel.applyPreset(s, p, r) },
                    onSelectQueueIndex = { viewModel.skipToQueueIndex(it) },
                    onMoveQueueItemToNext = { viewModel.moveQueueItemToNext(it) },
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
                    onNext = { viewModel.skipToNextTrack() },
                    onSeek = { viewModel.seekTo(it) },
                    sleepTimerRemainingSeconds = viewModel.sleepTimerRemainingSeconds,
                    isSleepTimerAtEndOfSong = viewModel.isSleepTimerAtEndOfSong,
                    onOpenSleepTimer = { showSleepTimerSheet = true },
                    onOpenEqualizer = {
                        viewModel.syncEqualizerFromHardware()
                        showEqualizerSheet = true
                    },
                    preAmpGainDb = viewModel.preAmpGainDb,
                    onPreAmpChange = { viewModel.updatePreAmpGain(it) },
                )
            }
        }
        if (showSleepTimerSheet) {
            com.example.musiczui.ui.player.SleepTimerSheet(
                onDismiss = { showSleepTimerSheet = false },
                remainingSeconds = viewModel.sleepTimerRemainingSeconds,
                isEndOfSongActive = viewModel.isSleepTimerAtEndOfSong,
                onSetTimerMinutes = { viewModel.setSleepTimer(it) },
                onSetTimerEndOfSong = { viewModel.setSleepTimerEndOfSong() },
                onCancelTimer = { viewModel.cancelSleepTimer() }
            )
        }

        if (showEqualizerSheet) {
            com.example.musiczui.ui.player.EqualizerSheet(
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
    }
}