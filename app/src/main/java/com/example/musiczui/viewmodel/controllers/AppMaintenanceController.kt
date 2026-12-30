package com.example.musiczui.viewmodel.controllers

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.example.musiczui.PlaybackService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.BackupManager
import com.example.musiczui.data.GitHubReleaseInfo
import com.example.musiczui.data.GitHubUpdater
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.ListeningStats
import com.example.musiczui.model.Song
import com.example.musiczui.ui.theme.ArtworkEffect
import com.example.musiczui.ui.theme.SpatialThemeMode
import com.example.musiczui.util.SpatialToastManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
class AppMaintenanceController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsDataStore: SettingsDataStore,
    private val dspController: DspAndEqController,
    private val libraryProvider: () -> LibraryController,
    private val onPlayerSheetOpenChanged: () -> Unit
) {
    private var refreshCacheJob: Job? = null

    // Caché de color de carátulas (primario + secundario para degradados espaciales)
    val paletteCache = mutableStateMapOf<Long, Color>()
    val secondaryPaletteCache = mutableStateMapOf<Long, Color>()

    // --- ESTADO PERSISTENTE DE NAVEGACIÓN Y TEMA ---
    var selectedTab by mutableIntStateOf(settingsDataStore.getSavedTabSync())
        private set

    var isPlayerSheetOpen by mutableStateOf(settingsDataStore.getSavedPlayerSheetOpenSync())
        private set

    var selectedThemeMode by mutableStateOf(SpatialThemeMode.fromId(settingsDataStore.getSavedThemeIdSync()))
        private set

    var waveformZoomLevel by mutableFloatStateOf(settingsDataStore.getSavedWaveformZoomLevelSync())
        private set

    var artworkEffect by mutableStateOf(ArtworkEffect.fromId(settingsDataStore.getSavedArtworkEffectIdSync()))
        private set

    // --- HISTORIAL, ESTADÍSTICAS Y ACTUALIZACIONES ---
    val globalHistory = mutableStateListOf<GlobalHistoryEntry>().apply {
        addAll(settingsDataStore.getGlobalHistorySync())
    }
    var listeningStats by mutableStateOf(settingsDataStore.getListeningStatsSync())
        private set
    var isCheckingUpdate by mutableStateOf(false)
        private set
    var updateError by mutableStateOf<String?>(null)
        private set
    var latestRelease by mutableStateOf<GitHubReleaseInfo?>(null)
        private set
    var isDownloadingUpdate by mutableStateOf(false)
        private set
    var updateDownloadProgress by mutableFloatStateOf(0f)
        private set

    // --- GESTIÓN DE CACHÉ DE YOUTUBE ---
    var cacheSizeFormatted by mutableStateOf("0.0 MB")
        private set

    var cacheMaxMb by mutableIntStateOf(500)
        private set

    var cacheUsedMb by mutableFloatStateOf(0f)
        private set

    var offlineUsedMb by mutableFloatStateOf(0f)
        private set

    fun start() {
        observeCacheSettings()
        refreshCacheSize()
    }

    private fun observeCacheSettings() {
        scope.launch {
            settingsDataStore.cacheMaxMbFlow.collectLatest { mb ->
                cacheMaxMb = mb
                refreshCacheSize()
            }
        }
    }

    fun updateSelectedTab(index: Int) {
        val clamped = index.coerceIn(0, 3)
        selectedTab = clamped
        settingsDataStore.saveSelectedTabSync(clamped)
    }

    fun updatePlayerSheetOpen(open: Boolean) {
        isPlayerSheetOpen = open
        settingsDataStore.savePlayerSheetOpenSync(open)
        onPlayerSheetOpenChanged()
    }

    fun updateSpatialThemeMode(mode: SpatialThemeMode) {
        selectedThemeMode = mode
        settingsDataStore.saveThemeIdSync(mode.id)
    }

    fun updateArtworkEffect(effect: ArtworkEffect) {
        artworkEffect = effect
        settingsDataStore.saveArtworkEffectIdSync(effect.id)
    }

    fun updateWaveformZoomLevel(zoomLevel: Float) {
        val clamped = zoomLevel.coerceIn(0f, 1f)
        waveformZoomLevel = clamped
        settingsDataStore.saveWaveformZoomLevelSync(clamped)
    }

    // --- ACCIONES DE CACHÉ DE YOUTUBE ---

    fun refreshCacheSize() {
        refreshCacheJob?.cancel()
        refreshCacheJob = scope.launch {
            val (tempBytes, offlineBytes) = withContext(Dispatchers.IO) {
                PlaybackService.getCacheSizeBytes(context) to
                    PlaybackService.getOfflineCacheSizeBytes(context)
            }
            val mb = (tempBytes / (1024.0 * 1024.0)).toFloat()
            val offlineMb = (offlineBytes / (1024.0 * 1024.0)).toFloat()
            cacheUsedMb = mb
            offlineUsedMb = offlineMb
            cacheSizeFormatted = "%.1f MB / %d MB".format(mb, cacheMaxMb)
        }
    }

    fun updateCacheMaxMb(mb: Int) {
        cacheMaxMb = mb
        scope.launch {
            settingsDataStore.saveCacheMaxMb(mb)
            withContext(Dispatchers.IO) {
                PlaybackService.reconfigureCacheLimit(context, mb)
            }
            refreshCacheSize()
        }
    }

    fun clearYouTubeCache() {
        scope.launch {
            withContext(Dispatchers.IO) {
                PlaybackService.clearCache(context)
            }
            refreshCacheSize()
            SpatialToastManager.show("Caché temporal de YouTube vaciado")
        }
    }

    // --- HISTORIAL GLOBAL Y ESTADÍSTICAS ---

    fun recordGlobalHistory(song: Song) {
        val source = resolveSongSource(song)
        scope.launch(Dispatchers.IO) {
            val updated = settingsDataStore.addGlobalHistoryEntrySync(song, source)
            settingsDataStore.recordListeningDeltaSync(
                song = song,
                source = source,
                deltaMs = 0L,
                incrementPlayCount = true
            )
            withContext(Dispatchers.Main) {
                globalHistory.clear()
                globalHistory.addAll(updated)
            }
        }
    }

    fun clearGlobalHistory() {
        settingsDataStore.clearGlobalHistorySync()
        globalHistory.clear()
    }

    fun refreshListeningStats() {
        scope.launch(Dispatchers.IO) {
            val loaded = settingsDataStore.getListeningStatsSync()
            withContext(Dispatchers.Main) {
                listeningStats = loaded
            }
        }
    }

    fun resetListeningStats() {
        settingsDataStore.clearListeningStatsSync()
        listeningStats = ListeningStats()
        SpatialToastManager.show("Estadísticas reiniciadas")
    }

    // --- BACKUP JSON ---

    fun exportBackupToUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val lib = libraryProvider()
            val res = runCatching {
                val json = BackupManager.exportJson(
                    settingsDataStore = settingsDataStore,
                    playlists = lib.playlists.toList(),
                    favorites = lib.favoriteSongs.toList(),
                    dspSettings = dspController.buildCurrentDspSettings(),
                    preAmpGainDb = dspController.preAmpGainDb,
                    crossfadeSeconds = dspController.crossfadeSeconds,
                    autoRouteProfilesEnabled = dspController.autoRouteProfilesEnabled,
                    eqEnabled = dspController.isEqEnabled,
                    eqBands = dspController.eqBandLevels.toList(),
                    bassBoost = dspController.bassBoostStrength
                )
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("No se pudo abrir el archivo de destino")
            }
            withContext(Dispatchers.Main) {
                res.onSuccess {
                    SpatialToastManager.show("Backup JSON exportado correctamente")
                }.onFailure { err ->
                    SpatialToastManager.show("Error exportando backup: ${err.message ?: "desconocido"}")
                }
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw IllegalStateException("No se pudo leer el archivo")
            }.getOrElse { err ->
                withContext(Dispatchers.Main) {
                    SpatialToastManager.show("Error leyendo backup: ${err.message ?: "desconocido"}")
                }
                return@launch
            }
            val parsed = BackupManager.parseBackup(raw).getOrElse {
                withContext(Dispatchers.Main) {
                    SpatialToastManager.show("El archivo no es un backup válido de Musiczui")
                }
                return@launch
            }

            parsed.rawHistoryJson?.let { settingsDataStore.saveRawGlobalHistoryJsonSync(it) }
            parsed.rawStatsJson?.let { settingsDataStore.saveListeningStatsRawJsonSync(it) }
            parsed.themeId?.let { settingsDataStore.saveThemeIdSync(it) }
            parsed.artworkEffectId?.let { settingsDataStore.saveArtworkEffectIdSync(it) }
            parsed.waveformZoomLevel?.let { settingsDataStore.saveWaveformZoomLevelSync(it) }
            parsed.routeProfiles.forEach { (route, profile) ->
                settingsDataStore.saveRouteProfileSync(route, profile)
            }

            val updatedHistory = settingsDataStore.getGlobalHistorySync()
            val updatedStats = settingsDataStore.getListeningStatsSync()

            withContext(Dispatchers.Main) {
                val (mergedPlaylists, mergedFavs) = libraryProvider().mergeFromBackup(
                    importedPlaylists = parsed.playlists,
                    importedSavedAlbums = parsed.savedAlbums,
                    importedFavorites = parsed.favorites
                )
                val mergedPresets = dspController.mergeAndRestoreFromBackup(
                    customPresets = parsed.customPresets,
                    dsp = parsed.dsp,
                    preAmpGainDb = parsed.preAmpGainDb,
                    crossfadeSeconds = parsed.crossfadeSeconds,
                    autoRouteProfilesEnabled = parsed.autoRouteProfilesEnabled,
                    eqEnabled = parsed.eqEnabled,
                    eqBands = parsed.eqBands,
                    bassBoost = parsed.bassBoost
                )

                globalHistory.clear()
                globalHistory.addAll(updatedHistory)
                listeningStats = updatedStats
                parsed.themeId?.let { selectedThemeMode = SpatialThemeMode.fromId(it) }
                parsed.artworkEffectId?.let { artworkEffect = ArtworkEffect.fromId(it) }
                parsed.waveformZoomLevel?.let { waveformZoomLevel = it.coerceIn(0f, 1f) }

                SpatialToastManager.show("Backup restaurado: +$mergedPlaylists playlists, +$mergedFavs favoritos, +$mergedPresets presets")
            }
        }
    }

    // --- ACTUALIZACIONES GITHUB ---

    fun checkForGitHubUpdate() {
        if (!YouTubeHelper.isYouTubeSupported) return
        if (isCheckingUpdate) return
        isCheckingUpdate = true
        updateError = null
        latestRelease = null
        scope.launch {
            val res = GitHubUpdater.checkLatestRelease(context)
            res.onSuccess { info ->
                latestRelease = info
            }.onFailure { err ->
                updateError = err.message ?: "No se pudo consultar GitHub Releases"
            }
            isCheckingUpdate = false
        }
    }

    fun downloadAndInstallUpdate(release: GitHubReleaseInfo) {
        val dlUrl = release.apkDownloadUrl ?: return
        if (isDownloadingUpdate) return
        isDownloadingUpdate = true
        updateDownloadProgress = 0f
        scope.launch {
            val res = GitHubUpdater.downloadApk(context, dlUrl) { progress ->
                updateDownloadProgress = progress
            }
            isDownloadingUpdate = false
            res.onSuccess { file ->
                val launched = runCatching { GitHubUpdater.launchApkInstall(context, file) }.getOrNull()
                when (launched) {
                    true -> SpatialToastManager.show("Abriendo instalador de actualización...")
                    false -> SpatialToastManager.show("Activa 'Instalar apps desconocidas' para completar la actualización")
                    null -> SpatialToastManager.show("Descargado en caché, pero no se pudo abrir el instalador")
                }
            }.onFailure { err ->
                SpatialToastManager.show("Error descargando actualización: ${err.message ?: "desconocido"}")
            }
        }
    }

    fun openReleasePage(url: String) {
        runCatching { GitHubUpdater.openReleasePage(context, url) }
    }
}
