package com.example.musiczui.ui.main

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.GitHubUpdater
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.player.EqualizerSheet
import com.example.musiczui.ui.player.SleepTimerSheet
import com.example.musiczui.ui.screens.AddToPlaylistDialog
import com.example.musiczui.ui.screens.BackupDialog
import com.example.musiczui.ui.screens.GlobalHistoryDialog
import com.example.musiczui.ui.screens.ListeningStatsDialog
import com.example.musiczui.ui.screens.UpdateCheckerDialog
import com.example.musiczui.viewmodel.PlayerViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun AppDialogsHost(
    viewModel: PlayerViewModel,
    showSleepTimerSheet: Boolean,
    onDismissSleepTimer: () -> Unit,
    showEqualizerSheet: Boolean,
    onDismissEqualizer: () -> Unit,
    showGlobalHistoryDialog: Boolean,
    onDismissGlobalHistory: () -> Unit,
    showStatsDialog: Boolean,
    onOpenStats: () -> Unit,
    onDismissStats: () -> Unit,
    showBackupDialog: Boolean,
    onOpenBackup: () -> Unit,
    onDismissBackup: () -> Unit,
    showUpdaterDialog: Boolean,
    onOpenUpdater: () -> Unit,
    onDismissUpdater: () -> Unit,
    historySongPendingPlaylist: Song?,
    onHistorySongPendingPlaylistChange: (Song?) -> Unit
) {
    val playback = viewModel.playback
    val dsp = viewModel.dsp
    val maintenance = viewModel.maintenance
    val library = viewModel.library
    val youtube = viewModel.youtube
    val soundcloud = viewModel.soundcloud

    // Launchers registrados incondicionalmente para cumplir con el ciclo de vida de ActivityResult
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            maintenance.exportBackupToUri(uri)
        }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            maintenance.importBackupFromUri(uri)
        }
    }

    if (showSleepTimerSheet) {
        SleepTimerSheet(
            onDismiss = onDismissSleepTimer,
            remainingSeconds = playback.sleepTimerRemainingSeconds,
            isEndOfSongActive = playback.isSleepTimerAtEndOfSong,
            onSetTimerMinutes = { playback.setSleepTimer(it) },
            onSetTimerEndOfSong = { playback.setSleepTimerEndOfSong() },
            onCancelTimer = { playback.cancelSleepTimer() }
        )
    }

    if (showEqualizerSheet) {
        EqualizerSheet(
            onDismiss = onDismissEqualizer,
            isEnabled = dsp.isEqEnabled,
            frequencies = dsp.eqBandFrequencies,
            levels = dsp.eqBandLevels,
            minLevel = dsp.eqMinLevel,
            maxLevel = dsp.eqMaxLevel,
            bassBoostStrength = dsp.bassBoostStrength,
            presets = dsp.eqPresets,
            onToggleEnabled = { dsp.setEqualizerEnabled(it) },
            onBandChange = { band, level -> dsp.setBandLevel(band, level) },
            onBassBoostChange = { dsp.setBassBoost(it) },
            onSelectPreset = { dsp.applyEqPreset(it) }
        )
    }

    if (showGlobalHistoryDialog) {
        val extractRemoteEntry: (GlobalHistoryEntry, Boolean, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit =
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
                    MusicSource.SOUNDCLOUD -> soundcloud.launchSoundCloudItemExtraction(
                        item = ytItem,
                        fetchRelated = fetchRelated,
                        onResolved = cb
                    )
                    MusicSource.YOUTUBE -> youtube.launchYouTubeItemExtraction(
                        item = ytItem,
                        fetchRelated = fetchRelated,
                        onResolved = cb
                    )
                    MusicSource.LOCAL -> cb(entry.song, emptyList())
                }
            }

        GlobalHistoryDialog(
            history = maintenance.globalHistory,
            onDismiss = onDismissGlobalHistory,
            onPlayEntry = { entry ->
                if (entry.source == MusicSource.LOCAL) {
                    playback.playSongQueue(entry.song, listOf(entry.song), false)
                    maintenance.updatePlayerSheetOpen(true)
                } else {
                    extractRemoteEntry(entry, true) { song, related ->
                        playback.playYouTubeWithQueue(song, related)
                        maintenance.updatePlayerSheetOpen(true)
                    }
                }
            },
            onPlayNext = { entry ->
                if (entry.source == MusicSource.LOCAL) {
                    playback.playNextInQueue(entry.song)
                } else {
                    extractRemoteEntry(entry, false) { song, _ ->
                        playback.playNextInQueue(song)
                    }
                }
            },
            onAddToQueue = { entry ->
                if (entry.source == MusicSource.LOCAL) {
                    playback.addToEndOfQueue(entry.song)
                } else {
                    extractRemoteEntry(entry, false) { song, _ ->
                        playback.addToEndOfQueue(song)
                    }
                }
            },
            onAddToPlaylist = { entry ->
                if (entry.source == MusicSource.LOCAL) {
                    onHistorySongPendingPlaylistChange(entry.song)
                } else {
                    extractRemoteEntry(entry, false) { song, _ ->
                        onHistorySongPendingPlaylistChange(song)
                    }
                }
            },
            onClearHistory = maintenance::clearGlobalHistory,
            onOpenStats = onOpenStats,
            onOpenBackup = onOpenBackup,
            onOpenUpdater = if (YouTubeHelper.isYouTubeSupported) onOpenUpdater else null
        )
    }

    if (showStatsDialog) {
        ListeningStatsDialog(
            stats = maintenance.listeningStats,
            onDismiss = onDismissStats,
            onResetStats = maintenance::resetListeningStats
        )
    }

    if (showBackupDialog) {
        BackupDialog(
            onDismiss = onDismissBackup,
            onExportClick = {
                val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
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
            isChecking = maintenance.isCheckingUpdate,
            errorMessage = maintenance.updateError,
            releaseInfo = maintenance.latestRelease,
            isDownloading = maintenance.isDownloadingUpdate,
            downloadProgress = maintenance.updateDownloadProgress,
            onDismiss = onDismissUpdater,
            onCheckAgain = maintenance::checkForGitHubUpdate,
            onDownloadAndInstall = maintenance::downloadAndInstallUpdate,
            onOpenReleasePage = maintenance::openReleasePage
        )
    }

    historySongPendingPlaylist?.let { pendingSong ->
        AddToPlaylistDialog(
            song = pendingSong,
            playlists = library.playlists,
            onDismiss = { onHistorySongPendingPlaylistChange(null) },
            onAddToPlaylist = { id, s -> library.addSongToPlaylist(id, s) },
            onCreatePlaylistAndAdd = { name, s -> library.createPlaylistAndAddSong(name, s) }
        )
    }
}
