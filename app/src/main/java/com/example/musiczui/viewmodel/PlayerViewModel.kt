package com.example.musiczui.viewmodel

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.musiczui.PlaybackService
import com.example.musiczui.SoundCloudClient
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.data.GitHubReleaseInfo
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.ListeningStats
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.PlaylistDownloadState
import com.example.musiczui.model.PlaylistSortMode
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.model.WaveformData
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeBrowseEndpoint
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.theme.ArtworkEffect
import com.example.musiczui.ui.theme.SpatialThemeMode
import com.example.musiczui.util.LocalWaveformExtractor
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.util.WAVEFORM_BAR_COUNT
import com.example.musiczui.util.cleanArtistDisplayName
import com.example.musiczui.util.extractPrimaryArtistName
import com.example.musiczui.util.isSameTrackAs
import com.example.musiczui.util.toMediaItem
import com.example.musiczui.util.toSong
import com.example.musiczui.viewmodel.controllers.AppMaintenanceController
import com.example.musiczui.viewmodel.controllers.DiscoverySearchSnapshot
import com.example.musiczui.viewmodel.controllers.DspAndEqController
import com.example.musiczui.viewmodel.controllers.LibraryController
import com.example.musiczui.viewmodel.controllers.extractCleanSeedArtist
import com.example.musiczui.viewmodel.controllers.recordAffinityForSong
import com.example.musiczui.viewmodel.controllers.resolveSongSource
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsDataStore = SettingsDataStore(context)

    private val context get() = getApplication<Application>()

    // Controladores de dominio (@Stable)
    val dsp: DspAndEqController = DspAndEqController(
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        mediaControllerProvider = { mediaController },
        isAbLoopActiveProvider = { isLoopActive && loopA != null && loopB != null }
    )
    val maintenance: AppMaintenanceController = AppMaintenanceController(
        context = context,
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        dspController = dsp,
        libraryProvider = { library },
        onPlayerSheetOpenChanged = { refreshTickerAndMetering() }
    )
    val library: LibraryController = LibraryController(
        context = context,
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        currentSongProvider = { currentSong },
        onRefreshCacheSize = { maintenance.refreshCacheSize() },
        onOpenSavedAlbum = { saved ->
            val albumResult = saved.toYouTubeAlbumResult()
            if (saved.source == MusicSource.SOUNDCLOUD) {
                updateSelectedTab(2)
                openSoundCloudAlbum(albumResult)
            } else {
                updateSelectedTab(1)
                openYouTubeAlbum(albumResult)
            }
        }
    )

    // Controlador Media3 y token
    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private var unshuffledQueue: List<Song> = emptyList()
    private var pendingPrefetchFailures = 0
    private var queueEpoch: Long = 0L
    private var prefetchJob: Job? = null
    private var pendingPlayJob: Job? = null

    // --- ESTADOS DEL TEMPORIZADOR DE APAGADO ---
    var sleepTimerRemainingSeconds by mutableStateOf<Long?>(null)
        private set

    var isSleepTimerAtEndOfSong by mutableStateOf(false)
        private set

    val isSleepTimerActive: Boolean
        get() = sleepTimerRemainingSeconds != null || isSleepTimerAtEndOfSong

    private var sleepTimerJob: Job? = null
    private var persistQueueJob: Job? = null
    private var hasSyncedFromLiveController = false

    // Estados reactivos de reproducción
    var currentSong by mutableStateOf<Song?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    var currentPosition by mutableLongStateOf(0L)
        private set

    var totalDuration by mutableLongStateOf(0L)
        private set

    // Cola, Aleatorio y Repetición
    val queueList = mutableStateListOf<Song>()
    var currentQueueIndex by mutableIntStateOf(0)
        private set

    var isShuffleEnabled by mutableStateOf(false)
        private set

    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set

    val pendingYouTubeQueue = mutableStateListOf<YouTubeSearchResult>()
    val pendingPreviousRemoteTracks = mutableStateListOf<YouTubeSearchResult>()
    val hasPendingPreviousRemote: Boolean
        get() = pendingPreviousRemoteTracks.isNotEmpty()
    private var isPrefetchingYouTube = false
    var isPlaybackBuffering by mutableStateOf(false)
        private set
    private var isLoadingDirectTrack by mutableStateOf(false)
    val isPlayButtonLoading: Boolean
        get() = isPlaybackBuffering || isLoadingDirectTrack || ytIsExtractingStream || scIsExtractingStream

    // --- DELEGADOS TEMPORALES DSP / EQ (eliminados en Etapa 8) ---
    val speed: Float get() = dsp.speed
    val pitchSemiTones: Float get() = dsp.pitchSemiTones
    val reverbWet: Float get() = dsp.reverbWet
    val isVinylLinked: Boolean get() = dsp.isVinylLinked
    val isFormantPreserved: Boolean get() = dsp.isFormantPreserved
    val transientMode: Int get() = dsp.transientMode
    val reverbRoomSize: Float get() = dsp.reverbRoomSize
    val reverbLowCutHz: Float get() = dsp.reverbLowCutHz
    val reverbHighCutHz: Float get() = dsp.reverbHighCutHz
    val reverbPreDelayMs: Float get() = dsp.reverbPreDelayMs
    val spatialMode: Int get() = dsp.spatialMode
    val spatialIntensity: Float get() = dsp.spatialIntensity
    val normalizationEnabled: Boolean get() = dsp.normalizationEnabled
    val crossfadeSeconds: Int get() = dsp.crossfadeSeconds
    val autoRouteProfilesEnabled: Boolean get() = dsp.autoRouteProfilesEnabled
    val currentOutputRoute: AudioOutputRoute get() = dsp.currentOutputRoute
    val customDspPresets get() = dsp.customDspPresets

    private var isUiForeground: Boolean = true
    private val tickerActiveFlow = MutableStateFlow(false)

    // Bucles A-B
    var loopA by mutableStateOf<Long?>(null)
        private set

    var loopB by mutableStateOf<Long?>(null)
        private set

    var isLoopActive by mutableStateOf(false)
        private set

    // --- DELEGADOS TEMPORALES MANTENIMIENTO / UI (eliminados en Etapa 8) ---
    val paletteCache get() = maintenance.paletteCache
    val secondaryPaletteCache get() = maintenance.secondaryPaletteCache
    val selectedTab: Int get() = maintenance.selectedTab
    val isPlayerSheetOpen: Boolean get() = maintenance.isPlayerSheetOpen
    val selectedThemeMode: SpatialThemeMode get() = maintenance.selectedThemeMode
    val waveformZoomLevel: Float get() = maintenance.waveformZoomLevel
    val artworkEffect: ArtworkEffect get() = maintenance.artworkEffect

    var liveAudioLevel by mutableFloatStateOf(0f)
        private set

    val selectedPlaylistId: String? get() = library.selectedPlaylistId

    var playbackOrigin by mutableStateOf<PlaybackOrigin?>(settingsDataStore.getSavedPlaybackOriginSync())
        private set

    val playlistPendingNewCounts get() = library.playlistPendingNewCounts

    // Estado persistente de la pestaña YouTube (sobrevive cambios de tab y segundo plano)
    var ytQuery by mutableStateOf(settingsDataStore.getSavedYtQuerySync())
        private set
    private var lastCompletedYtQuery: String = ytQuery
    private val ytSearchHistoryStack = mutableStateListOf<DiscoverySearchSnapshot>()
    val canGoBackInYouTubeSearch: Boolean
        get() = ytSearchHistoryStack.isNotEmpty() ||
            ytSearchResults.isNotEmpty() ||
            ytFoundArtist != null ||
            ytSearchError != null ||
            ytQuery.isNotBlank()
    var ytIsSearching by mutableStateOf(false)
        private set
    var ytIsExtractingStream by mutableStateOf(false)
        private set
    var ytSearchError by mutableStateOf<String?>(null)
        private set
    private var ytSearchContinuation: String? = null
    var ytIsLoadingMoreSearch by mutableStateOf(false)
        private set
    var ytSearchReachedEnd by mutableStateOf(false)
        private set
    private var ytLoadMoreJob: Job? = null
    var ytSearchResults by mutableStateOf(settingsDataStore.getSavedYtResultsSync())
        private set
    var ytFoundArtist by mutableStateOf(settingsDataStore.getSavedYtArtistSync())
        private set
    var ytViewingArtist by mutableStateOf<YouTubeArtistResult?>(null)
        private set
    var ytArtistTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var ytArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var ytArtistSingles by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var ytArtistNewRelease by mutableStateOf<ArtistNewRelease?>(null)
        private set
    private var ytArtistSongsEndpoint: YouTubeBrowseEndpoint? = null
    private var ytArtistAlbumsEndpoint: YouTubeBrowseEndpoint? = null
    private var ytArtistSinglesEndpoint: YouTubeBrowseEndpoint? = null
    var ytViewingAllArtistSongs by mutableStateOf(false)
        private set
    var ytViewingAllArtistAlbums by mutableStateOf(false)
        private set
    var ytAllArtistSongs by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var ytAllArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var ytIsLoadingAllArtistSongs by mutableStateOf(false)
        private set
    var ytIsLoadingAllArtistAlbums by mutableStateOf(false)
        private set
    var ytIsLoadingArtistDetails by mutableStateOf(false)
        private set
    var ytViewingAlbum by mutableStateOf<YouTubeAlbumResult?>(null)
        private set
    var ytAlbumTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var ytIsLoadingAlbumTracks by mutableStateOf(false)
        private set
    var ytHomeFeed by mutableStateOf<YouTubeHomeFeed?>(settingsDataStore.getCachedHomeFeedSync())
        private set
    var ytIsLoadingHomeFeed by mutableStateOf(false)
        private set
    var ytHomeFeedError by mutableStateOf<String?>(null)
        private set

    private var ytArtistLoadJob: Job? = null
    private var ytAlbumLoadJob: Job? = null
    private var ytAllSongsLoadJob: Job? = null
    private var ytAllAlbumsLoadJob: Job? = null
    private var ytHomeFeedJob: Job? = null

    // --- FORMA DE ONDA REAL (SOUNDCLOUD) ---
    var currentWaveform by mutableStateOf<WaveformData?>(null)
        private set
    private var waveformLoadJob: Job? = null

    // --- ESTADO PERSISTENTE DE LA PESTAÑA SOUNDCLOUD ---
    var scQuery by mutableStateOf(settingsDataStore.getSavedScQuerySync())
        private set
    private var lastCompletedScQuery: String = scQuery
    private val scSearchHistoryStack = mutableStateListOf<DiscoverySearchSnapshot>()
    val canGoBackInSoundCloudSearch: Boolean
        get() = scSearchHistoryStack.isNotEmpty() ||
            scSearchResults.isNotEmpty() ||
            scFoundArtist != null ||
            scSearchError != null ||
            scQuery.isNotBlank()
    var scIsSearching by mutableStateOf(false)
        private set
    var scIsExtractingStream by mutableStateOf(false)
        private set
    var scSearchError by mutableStateOf<String?>(null)
        private set
    private var scSearchNextHref: String? = null
    var scIsLoadingMoreSearch by mutableStateOf(false)
        private set
    var scSearchReachedEnd by mutableStateOf(false)
        private set
    private var scLoadMoreJob: Job? = null
    var scSearchResults by mutableStateOf(settingsDataStore.getSavedScResultsSync())
        private set
    var scFoundArtist by mutableStateOf(settingsDataStore.getSavedScArtistSync())
        private set
    var scViewingArtist by mutableStateOf<YouTubeArtistResult?>(null)
        private set
    var scArtistTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scArtistPlaylists by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scArtistRepostTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scArtistRepostPlaylists by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scArtistRelatedArtists by mutableStateOf<List<YouTubeArtistResult>>(emptyList())
        private set
    var scArtistNewRelease by mutableStateOf<ArtistNewRelease?>(null)
        private set
    var scArtistRepostsNextHref by mutableStateOf<String?>(null)
        private set
    var scIsLoadingMoreReposts by mutableStateOf(false)
        private set
    private var scMoreRepostsJob: Job? = null
    private var scArtistSongsEndpoint: YouTubeBrowseEndpoint? = null
    private var scArtistAlbumsEndpoint: YouTubeBrowseEndpoint? = null
    var scViewingAllArtistSongs by mutableStateOf(false)
        private set
    var scViewingAllArtistAlbums by mutableStateOf(false)
        private set
    var scAllArtistSongs by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scAllArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scIsLoadingAllArtistSongs by mutableStateOf(false)
        private set
    var scIsLoadingAllArtistAlbums by mutableStateOf(false)
        private set
    var scIsLoadingArtistDetails by mutableStateOf(false)
        private set
    var scViewingAlbum by mutableStateOf<YouTubeAlbumResult?>(null)
        private set
    var scAlbumTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scIsLoadingAlbumTracks by mutableStateOf(false)
        private set
    var scHomeFeed by mutableStateOf<YouTubeHomeFeed?>(settingsDataStore.getCachedScHomeFeedSync())
        private set
    var scIsLoadingHomeFeed by mutableStateOf(false)
        private set
    var scHomeFeedError by mutableStateOf<String?>(null)
        private set
    val recentSoundCloudSongs = mutableStateListOf<YouTubeSearchResult>().apply {
        addAll(settingsDataStore.getRecentSoundCloudSongsSync())
    }
    val globalHistory get() = maintenance.globalHistory
    val listeningStats: ListeningStats get() = maintenance.listeningStats
    val isCheckingUpdate: Boolean get() = maintenance.isCheckingUpdate
    val updateError: String? get() = maintenance.updateError
    val latestRelease: GitHubReleaseInfo? get() = maintenance.latestRelease
    val isDownloadingUpdate: Boolean get() = maintenance.isDownloadingUpdate
    val updateDownloadProgress: Float get() = maintenance.updateDownloadProgress

    private var scArtistLoadJob: Job? = null
    private var scAlbumLoadJob: Job? = null
    private var scAllSongsLoadJob: Job? = null
    private var scAllAlbumsLoadJob: Job? = null
    private var scHomeFeedJob: Job? = null

    // --- DELEGADOS TEMPORALES EQ / BIBLIOTECA / CACHÉ (eliminados en Etapa 8) ---
    val isEqEnabled: Boolean get() = dsp.isEqEnabled
    val eqBandFrequencies get() = dsp.eqBandFrequencies
    val eqBandLevels get() = dsp.eqBandLevels
    val eqMinLevel: Int get() = dsp.eqMinLevel
    val eqMaxLevel: Int get() = dsp.eqMaxLevel
    val bassBoostStrength: Float get() = dsp.bassBoostStrength
    val eqPresets get() = dsp.eqPresets
    val preAmpGainDb: Float get() = dsp.preAmpGainDb

    val favoriteSongs get() = library.favoriteSongs
    val isCurrentSongFavorite: Boolean get() = library.isCurrentSongFavorite

    val cacheSizeFormatted: String get() = maintenance.cacheSizeFormatted
    val cacheMaxMb: Int get() = maintenance.cacheMaxMb
    val cacheUsedMb: Float get() = maintenance.cacheUsedMb
    val offlineUsedMb: Float get() = maintenance.offlineUsedMb
    val downloadState: PlaylistDownloadState get() = library.downloadState

    // --- RECIENTES DE YOUTUBE ---
    val recentYouTubeSongs = mutableStateListOf<YouTubeSearchResult>()

    // --- PLAYLISTS LOCALES Y ÁLBUMES GUARDADOS ---
    val playlists get() = library.playlists
    val savedAlbums get() = library.savedAlbums
    val syncingPlaylistIds: Set<String> get() = library.syncingPlaylistIds

    private var lastSavedTickerSec = 0L

    private fun showToast(message: String) {
        SpatialToastManager.show(message)
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            Log.w("Musiczui", "Error de reproducción (${error.errorCodeName}): ${error.message}")
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val prevSong = currentSong
            val prevPositionMs = currentPosition
            currentPosition = 0L

            if (prevSong != null) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    recordAffinityForSong(settingsDataStore, prevSong, deltaScore = 2.5)
                } else if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && prevPositionMs in 1_000L..25_000L) {
                    recordAffinityForSong(settingsDataStore, prevSong, deltaScore = -1.5, isSkip = true)
                }
            }

            // Si estaba configurado apagar al terminar la canción actual:
            val stopForSleepTimer = isSleepTimerAtEndOfSong && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            if (stopForSleepTimer) {
                mediaController?.pause()
                cancelSleepTimer()
                SpatialToastManager.show("🌙 Temporizador: Reproducción finalizada")
            }

            mediaController?.let { controller ->
                if (controller.mediaItemCount > 0 && controller.mediaItemCount != queueList.size) {
                    val synced = (0 until controller.mediaItemCount).map { idx ->
                        controller.getMediaItemAt(idx).toSong()
                    }
                    queueList.clear()
                    queueList.addAll(synced)
                }
                currentQueueIndex = controller.currentMediaItemIndex.coerceAtLeast(0)
                val remainingInPlayer = controller.mediaItemCount - (currentQueueIndex + 1)
                if (!stopForSleepTimer && pendingYouTubeQueue.isNotEmpty() && remainingInPlayer < 2) {
                    prefetchNextYouTubeTrack()
                }
                syncControllerRepeatMode(controller)
                persistQueue()
            }

            val nextId = mediaItem?.mediaId?.toLongOrNull()
            val resolvedSong = when {
                mediaItem == null -> null
                nextId != null -> queueList.getOrNull(currentQueueIndex)?.takeIf { it.id == nextId }
                    ?: queueList.find { it.id == nextId }
                    ?: mediaItem.toSong()
                else -> mediaItem.toSong()
            }
            if (resolvedSong != null) {
                currentSong = resolvedSong
                loadWaveformForSong(resolvedSong)
                settingsDataStore.updateLastPosition(resolvedSong.id, 0L)
                library.refreshCurrentSongFavorite(resolvedSong)
                clearLoop()
                if (!stopForSleepTimer) {
                    recordAffinityForSong(settingsDataStore, resolvedSong, deltaScore = 1.0, isPlay = true)
                    recordGlobalHistory(resolvedSong)
                    resolvedSong.sourceUrl?.let { url ->
                        recordRecentRemoteSong(
                            YouTubeSearchResult(
                                title = resolvedSong.title,
                                uploader = resolvedSong.artist,
                                url = url,
                                thumbnailUrl = resolvedSong.albumArtUri?.toString(),
                                durationText = ""
                            )
                        )
                    }
                }
            }
            refreshCacheSize()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            isPlaybackBuffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_ENDED) {
                if (isSleepTimerAtEndOfSong) {
                    cancelSleepTimer()
                    SpatialToastManager.show("🌙 Temporizador: Reproducción finalizada")
                    return
                }
                if (pendingYouTubeQueue.isNotEmpty()) {
                    playPendingYouTubeTrack(0, autoAdvanceSkipLimit = 3)
                }
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (!playing) {
                val pos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: currentPosition
                currentSong?.id?.let { songId ->
                    settingsDataStore.updateLastPosition(songId, pos)
                }
            }
            refreshTickerAndMetering()
        }

        override fun onShuffleModeEnabledChanged(shuffleEnabled: Boolean) {
            // El modo aleatorio se gestiona reordenando queueList directamente para mantener coherencia con la Cola visual
        }

        override fun onRepeatModeChanged(mode: Int) {
            if (pendingYouTubeQueue.isEmpty()) {
                repeatMode = mode
            }
        }
    }

    init {
        dsp.start()
        loadSavedPlaybackModes()
        connectMediaController()
        startProgressTicker()
        library.start()
        observeRecentYouTubeSongs()
        maintenance.start()
        restoreLastSession()
    }

    private fun loadSavedPlaybackModes() {
        viewModelScope.launch {
            val savedShuffle = settingsDataStore.shuffleEnabledFlow.first()
            val savedRepeat = settingsDataStore.repeatModeFlow.first()
            isShuffleEnabled = savedShuffle
            repeatMode = savedRepeat
            mediaController?.let { controller ->
                syncControllerRepeatMode(controller)
            }
        }
    }

    private fun syncControllerRepeatMode(controller: MediaController? = mediaController) {
        val active = controller ?: return
        active.repeatMode = if (pendingYouTubeQueue.isNotEmpty()) {
            if (repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        } else {
            repeatMode
        }
    }

    private fun persistQueue() {
        persistQueueJob?.cancel()
        persistQueueJob = viewModelScope.launch {
            delay(250L) // Debounce para no saturar DataStore ante cambios continuos
            settingsDataStore.saveFullQueue(
                queue = queueList.toList(),
                index = currentQueueIndex,
                pendingYt = pendingYouTubeQueue.toList()
            )
        }
    }

    private fun prepareRestoredTrackInPlayer() {
        val controller = mediaController ?: return
        if (controller.mediaItemCount == 0) {
            if (queueList.isNotEmpty()) {
                val mediaItems = queueList.map { it.toMediaItem() }
                val startIdx = currentQueueIndex.coerceIn(0, queueList.size - 1)
                controller.setMediaItems(mediaItems, startIdx, currentPosition)
                controller.prepare()
            } else if (currentSong != null) {
                controller.setMediaItem(currentSong!!.toMediaItem(), currentPosition)
                controller.prepare()
            }
        }
    }

    private fun syncFromActiveController(controller: MediaController) {
        hasSyncedFromLiveController = true
        isPlaying = controller.isPlaying
        currentPosition = controller.currentPosition.coerceAtLeast(0L)
        totalDuration = controller.duration.coerceAtLeast(0L)
        currentQueueIndex = controller.currentMediaItemIndex.coerceAtLeast(0)

        val activeQueue = (0 until controller.mediaItemCount).map { idx ->
            controller.getMediaItemAt(idx).toSong()
        }
        queueList.clear()
        queueList.addAll(activeQueue)

        currentSong = queueList.getOrNull(currentQueueIndex) ?: controller.currentMediaItem?.toSong()
        library.refreshCurrentSongFavorite(currentSong)
        refreshTickerAndMetering()
    }

    private fun connectMediaController() {
        try {
            val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, sessionToken).buildAsync()
            controllerFuture = future

            future.addListener({
                try {
                    if (future.isDone && !future.isCancelled) {
                        val controller = future.get()
                        mediaController = controller
                        controller.shuffleModeEnabled = false
                        syncControllerRepeatMode(controller)
                        controller.addListener(playerListener)
                        applyCurrentDspToHardware()
                        if (controller.mediaItemCount > 0) {
                            syncFromActiveController(controller)
                        } else {
                            prepareRestoredTrackInPlayer()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("Musiczui", "Error conectando MediaController en ViewModel", e)
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (e: Exception) {
            Log.e("Musiczui", "Error inicializando SessionToken", e)
        }
    }

    private fun refreshTickerAndMetering() {
        val shouldTick = isPlaying && (isUiForeground || isLoopActive)
        tickerActiveFlow.value = shouldTick
        val shouldMeter = isUiForeground && isPlayerSheetOpen && isPlaying
        PlaybackService.preAmpProcessor?.meteringEnabled = shouldMeter
        if (!shouldMeter) {
            liveAudioLevel = 0f
        }
    }

    fun setUiForeground(foreground: Boolean) {
        if (isUiForeground == foreground) return
        isUiForeground = foreground
        if (!foreground) {
            val pos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: currentPosition
            currentSong?.id?.let { songId ->
                settingsDataStore.updateLastPosition(songId, pos)
            }
        } else {
            mediaController?.let { player ->
                val activeMediaId = player.currentMediaItem?.mediaId?.toLongOrNull()
                if ((activeMediaId != null && activeMediaId != currentSong?.id) ||
                    (player.mediaItemCount > 0 && player.mediaItemCount != queueList.size)
                ) {
                    syncFromActiveController(player)
                } else {
                    isPlaying = player.isPlaying
                    currentPosition = player.currentPosition.coerceAtLeast(0L)
                    totalDuration = player.duration.coerceAtLeast(0L)
                    currentQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                }
            }
        }
        refreshTickerAndMetering()
    }

    private fun startProgressTicker() {
        viewModelScope.launch {
            while (isActive) {
                if (!tickerActiveFlow.value) {
                    // Suspends with zero CPU wakeups when paused or screen is off without A-B loop
                    tickerActiveFlow.first { it }
                }
                val player = mediaController
                if (player == null || !isPlaying) {
                    refreshTickerAndMetering()
                    continue
                }

                if (isUiForeground) {
                    val activeMediaId = player.currentMediaItem?.mediaId?.toLongOrNull()
                    if ((activeMediaId != null && activeMediaId != currentSong?.id) ||
                        (player.mediaItemCount > 0 && player.mediaItemCount != queueList.size)
                    ) {
                        syncFromActiveController(player)
                    }

                    val pos = player.currentPosition.coerceAtLeast(0L)
                    currentPosition = pos
                    totalDuration = player.duration.coerceAtLeast(0L)
                    currentQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                    liveAudioLevel = if (isPlayerSheetOpen) {
                        PlaybackService.preAmpProcessor?.liveAudioLevel ?: 0f
                    } else {
                        0f
                    }

                    val currentSec = pos / 5000L
                    if (currentSec != lastSavedTickerSec) {
                        val prevSec = lastSavedTickerSec
                        lastSavedTickerSec = currentSec
                        val activeSong = currentSong
                        activeSong?.id?.let { songId ->
                            settingsDataStore.updateLastPosition(songId, pos)
                        }
                        if (activeSong != null && currentSec == prevSec + 1L) {
                            val src = resolveSongSource(activeSong)
                            viewModelScope.launch(Dispatchers.IO) {
                                settingsDataStore.recordListeningDeltaSync(
                                    song = activeSong,
                                    source = src,
                                    deltaMs = 5_000L,
                                    incrementPlayCount = false
                                )
                            }
                        }
                    }

                    if (isLoopActive && loopA != null && loopB != null && loopB!! > loopA!!) {
                        if (pos >= loopB!! || pos < loopA!!) {
                            player.seekTo(loopA!!)
                        }
                    }
                    delay(if (isPlayerSheetOpen) 70L else 150L)
                } else if (isLoopActive && loopA != null && loopB != null && loopB!! > loopA!!) {
                    // Minimal background loop check without mutating UI states
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    if (pos >= loopB!! || pos < loopA!!) {
                        player.seekTo(loopA!!)
                    }
                    delay(150L)
                } else {
                    refreshTickerAndMetering()
                }
            }
        }
    }

    private fun restoreLastSession() {
        viewModelScope.launch {
            val savedQueue = settingsDataStore.queueFlow.first()
            val savedIndex = settingsDataStore.queueIndexFlow.first()
            val savedPendingYt = settingsDataStore.pendingYouTubeQueueFlow.first()
            val lastTrack = settingsDataStore.lastPlayedTrackFlow.first()

            if (hasSyncedFromLiveController || (mediaController?.mediaItemCount ?: 0) > 0) {
                if (pendingYouTubeQueue.isEmpty() && savedPendingYt.isNotEmpty()) {
                    pendingYouTubeQueue.addAll(savedPendingYt)
                }
                return@launch
            }

            if (savedQueue.isNotEmpty()) {
                queueList.clear()
                queueList.addAll(savedQueue)
                currentQueueIndex = savedIndex.coerceIn(0, queueList.size - 1)
                currentSong = queueList[currentQueueIndex]
                currentPosition = lastTrack?.positionMs ?: 0L

                pendingYouTubeQueue.clear()
                pendingYouTubeQueue.addAll(savedPendingYt)

                library.refreshCurrentSongFavorite(currentSong)
            } else if (lastTrack != null) {
                val restoredSong = Song(
                    id = lastTrack.id,
                    title = lastTrack.title,
                    artist = lastTrack.artist,
                    uri = Uri.parse(lastTrack.uriString),
                    albumArtUri = lastTrack.albumArtUriString?.let { Uri.parse(it) },
                    sourceUrl = lastTrack.sourceUrl
                )
                currentSong = restoredSong
                currentPosition = lastTrack.positionMs
                queueList.clear()
                queueList.add(restoredSong)
                library.refreshCurrentSongFavorite(restoredSong)
            }

            // Precarga en ExoPlayer si el MediaController ya conectó
            loadWaveformForSong(currentSong)
            prepareRestoredTrackInPlayer()
        }
    }

    fun updatePreAmpGain(newGainDb: Float) = dsp.updatePreAmpGain(newGainDb)

    fun toggleNormalization() = dsp.toggleNormalization()

    fun updateCrossfadeSeconds(seconds: Int) = dsp.updateCrossfadeSeconds(seconds)

    fun toggleAutoRouteProfiles() = dsp.toggleAutoRouteProfiles()

    fun saveCustomDspPreset(rawName: String) = dsp.saveCustomDspPreset(rawName)

    fun applyCustomDspPreset(preset: CustomDspPreset) = dsp.applyCustomDspPreset(preset)

    fun deleteCustomDspPreset(presetId: String) = dsp.deleteCustomDspPreset(presetId)

    fun syncEqualizerFromHardware() = dsp.syncEqualizerFromHardware()

    fun setEqualizerEnabled(enabled: Boolean) = dsp.setEqualizerEnabled(enabled)

    fun setBandLevel(bandIndex: Int, level: Int) = dsp.setBandLevel(bandIndex, level)

    fun setBassBoost(strength: Float) = dsp.setBassBoost(strength)

    fun applyEqPreset(presetIndex: Int) = dsp.applyEqPreset(presetIndex)

    // --- ACCIONES DE REPRODUCCIÓN Y COLA ---

    private fun isOfflineUncached(song: Song): Boolean {
        val url = song.sourceUrl ?: return false
        return !PlaybackService.hasAnyCachedData(context, url) && !YouTubeHelper.isNetworkAvailable(context)
    }

    private fun buildShuffledQueue(anchorSong: Song, source: List<Song>): List<Song> {
        val remaining = source.toMutableList()
        val anchorIdx = remaining.indexOfFirst { it.id == anchorSong.id && it.uri == anchorSong.uri }
            .let { if (it >= 0) it else remaining.indexOfFirst { s -> s.isSameTrackAs(anchorSong) } }
        val head = if (anchorIdx >= 0) remaining.removeAt(anchorIdx) else anchorSong
        remaining.shuffle()
        return listOf(head) + remaining
    }

    private fun applyReorderedQueueToController(
        controller: MediaController,
        newQueue: List<Song>,
        targetIndex: Int
    ) {
        if (controller.mediaItemCount == 0 || targetIndex !in newQueue.indices) return
        val ctrlIdx = controller.currentMediaItemIndex
        if (ctrlIdx !in 0 until controller.mediaItemCount) return

        val suffixStart = ctrlIdx + 1
        if (suffixStart < controller.mediaItemCount) {
            controller.removeMediaItems(suffixStart, controller.mediaItemCount)
        }
        if (ctrlIdx > 0) {
            controller.removeMediaItems(0, ctrlIdx)
        }

        val before = newQueue.subList(0, targetIndex).map { it.toMediaItem() }
        val after = newQueue.subList(targetIndex + 1, newQueue.size).map { it.toMediaItem() }
        if (before.isNotEmpty()) {
            controller.addMediaItems(0, before)
        }
        if (after.isNotEmpty()) {
            controller.addMediaItems(after)
        }
    }

    fun playShuffledQueue(queue: List<Song>) {
        if (queue.isEmpty()) return
        val offlinePlayable = queue.filterNot { isOfflineUncached(it) }
        val randomSong = (if (offlinePlayable.isNotEmpty()) offlinePlayable else queue).random()
        playSongQueue(randomSong, queue, shuffleStart = true, clearPendingYouTube = true)
    }

    fun playSongQueue(
        selectedSong: Song,
        queue: List<Song>,
        shuffleStart: Boolean = false,
        clearPendingYouTube: Boolean = true
    ) {
        val targetSong = queue.find { it.id == selectedSong.id && it.uri == selectedSong.uri }
            ?: queue.find { it.id == selectedSong.id }
            ?: selectedSong
        if (isOfflineUncached(targetSong)) {
            SpatialToastManager.show("Sin conexión: esta canción no está guardada en caché")
            return
        }
        playSongQueueInternal(targetSong, queue, shuffleStart, clearPendingYouTube)
    }

    private fun cancelPendingYouTubeFetches() {
        queueEpoch++
        prefetchJob?.cancel()
        prefetchJob = null
        pendingPlayJob?.cancel()
        pendingPlayJob = null
        isPrefetchingYouTube = false
        pendingPrefetchFailures = 0
    }

    private fun playSongQueueInternal(
        selectedSong: Song,
        queue: List<Song>,
        shuffleStart: Boolean = false,
        clearPendingYouTube: Boolean = true
    ) {
        cancelPendingYouTubeFetches()
        if (clearPendingYouTube) {
            pendingYouTubeQueue.clear()
            pendingPreviousRemoteTracks.clear()
        }
        unshuffledQueue = if (clearPendingYouTube) queue.toList() else emptyList()

        val effectiveQueue = if (shuffleStart && queue.size > 1) {
            buildShuffledQueue(selectedSong, queue)
        } else {
            queue
        }

        currentSong = selectedSong
        loadWaveformForSong(selectedSong)
        currentPosition = 0L
        clearLoop()

        queueList.clear()
        queueList.addAll(effectiveQueue)

        val startIndex = if (shuffleStart && effectiveQueue.size > 1) {
            0
        } else {
            effectiveQueue.indexOfFirst { it.id == selectedSong.id && it.uri == selectedSong.uri }
                .let { if (it >= 0) it else effectiveQueue.indexOfFirst { s -> s.id == selectedSong.id }.coerceAtLeast(0) }
        }
        currentQueueIndex = startIndex

        isShuffleEnabled = shuffleStart
        viewModelScope.launch { settingsDataStore.saveShuffleEnabled(shuffleStart) }

        mediaController?.let { controller ->
            val mediaItems = effectiveQueue.map { it.toMediaItem() }
            controller.shuffleModeEnabled = false
            syncControllerRepeatMode(controller)

            controller.setMediaItems(mediaItems, startIndex, 0L)
            if (abs(controller.playbackParameters.speed - speed) > 0.001f) {
                controller.setPlaybackSpeed(speed)
            }
            controller.prepare()
            controller.play()
            isPlaying = true
        }
        persistQueue()

        viewModelScope.launch {
            settingsDataStore.saveLastPlayedTrack(
                id = selectedSong.id,
                title = selectedSong.title,
                artist = selectedSong.artist,
                uri = selectedSong.uri.toString(),
                albumArtUri = selectedSong.albumArtUri?.toString(),
                sourceUrl = selectedSong.sourceUrl,
                positionMs = 0L
            )
        }
        library.refreshCurrentSongFavorite(selectedSong)
        recordGlobalHistory(selectedSong)

        selectedSong.sourceUrl?.let { url ->
            recordRecentRemoteSong(
                YouTubeSearchResult(
                    title = selectedSong.title,
                    uploader = selectedSong.artist,
                    url = url,
                    thumbnailUrl = selectedSong.albumArtUri?.toString(),
                    durationText = ""
                )
            )
        }
    }

    fun playYouTubeWithQueue(
        firstSong: Song,
        pendingTracks: List<YouTubeSearchResult>,
        previousTracks: List<YouTubeSearchResult> = emptyList(),
        shuffleAlbum: Boolean = false
    ) {
        cancelPendingYouTubeFetches()
        pendingPreviousRemoteTracks.clear()
        pendingYouTubeQueue.clear()
        if (shuffleAlbum) {
            val combined = (previousTracks + pendingTracks).shuffled()
            pendingYouTubeQueue.addAll(combined)
        } else {
            pendingPreviousRemoteTracks.addAll(previousTracks)
            pendingYouTubeQueue.addAll(pendingTracks)
        }
        playSongQueue(firstSong, listOf(firstSong), shuffleStart = shuffleAlbum, clearPendingYouTube = false)
        prefetchNextYouTubeTrack()
    }

    fun prefetchNextYouTubeTrack() {
        if (pendingYouTubeQueue.isNotEmpty() && !isPrefetchingYouTube) {
            val activeEpoch = queueEpoch
            val nextTrack = pendingYouTubeQueue.removeAt(0)
            isPrefetchingYouTube = true
            prefetchJob = viewModelScope.launch {
                var shouldTryNext = false
                try {
                    val res = YouTubeHelper.extractSongFromUrl(nextTrack.url, fetchRelated = false)
                    if (activeEpoch != queueEpoch || !isActive) return@launch
                    res.onSuccess { (song, _) ->
                        if (activeEpoch != queueEpoch) return@onSuccess
                        pendingPrefetchFailures = 0
                        mediaController?.let { controller ->
                            controller.addMediaItem(song.toMediaItem())
                            queueList.add(song)
                            syncControllerRepeatMode(controller)
                            persistQueue()
                        }
                    }.onFailure { err ->
                        if (activeEpoch == queueEpoch) {
                            shouldTryNext = handlePrefetchFailure(nextTrack.title, err)
                            syncControllerRepeatMode()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (activeEpoch == queueEpoch) {
                        Log.w("Musiczui", "Fallo al pre-cargar siguiente pista: ${t.message}")
                        shouldTryNext = handlePrefetchFailure(nextTrack.title, t)
                        syncControllerRepeatMode()
                    }
                } finally {
                    if (activeEpoch == queueEpoch) {
                        isPrefetchingYouTube = false
                    }
                }
                if (shouldTryNext && activeEpoch == queueEpoch) {
                    prefetchNextYouTubeTrack()
                }
            }
        }
    }

    private fun handlePrefetchFailure(title: String, error: Throwable): Boolean {
        var retryNext = false
        if (YouTubeHelper.isNetworkAvailable(context)) {
            val reason = YouTubeHelper.getShortPlaybackErrorReason(error, context)
            val shortTitle = nextTrackTitleOrSelf(title)
            showToast("No se puede reproducir \"$shortTitle\" ($reason), saltando…")
            pendingPrefetchFailures++
            retryNext = pendingPrefetchFailures < 3 && pendingYouTubeQueue.isNotEmpty()
        }
        persistQueue()
        return retryNext
    }

    fun playPendingYouTubeTrack(pendingIndex: Int, autoAdvanceSkipLimit: Int = 0) {
        if (pendingPlayJob?.isActive == true) return
        val activeEpoch = queueEpoch
        if (pendingIndex == 0 && prefetchJob?.isActive == true) {
            pendingPlayJob = viewModelScope.launch {
                prefetchJob?.join()
                if (activeEpoch != queueEpoch || !isActive) return@launch
                val controller = mediaController
                if (controller != null && controller.hasNextMediaItem()) {
                    controller.seekToNextMediaItem()
                    controller.play()
                    return@launch
                }
                if (pendingYouTubeQueue.isNotEmpty()) {
                    playPendingYouTubeTrack(0, autoAdvanceSkipLimit)
                }
            }
            return
        }
        if (pendingIndex in pendingYouTubeQueue.indices && !isPrefetchingYouTube) {
            val targetTrack = pendingYouTubeQueue.removeAt(pendingIndex)
            val hasCached = PlaybackService.hasAnyCachedData(context, targetTrack.url)
            if (hasCached && !YouTubeHelper.isNetworkAvailable(context)) {
                val cachedSong = Song(
                    id = YouTubeHelper.buildStableSongId(targetTrack.url),
                    title = targetTrack.title,
                    artist = targetTrack.uploader,
                    uri = Uri.parse(targetTrack.url),
                    albumArtUri = targetTrack.thumbnailUrl?.let { Uri.parse(it) },
                    sourceUrl = targetTrack.url
                )
                mediaController?.let { controller ->
                    val insertIndex = controller.mediaItemCount
                    controller.addMediaItem(cachedSong.toMediaItem())
                    queueList.add(cachedSong)
                    controller.seekToDefaultPosition(insertIndex)
                    controller.play()
                    currentQueueIndex = insertIndex
                    currentSong = cachedSong
                    syncControllerRepeatMode(controller)
                    persistQueue()
                }
                return
            }

            isPrefetchingYouTube = true
            isLoadingDirectTrack = true
            pendingPlayJob = viewModelScope.launch {
                var shouldSkipToNext = false
                try {
                    val res = YouTubeHelper.extractSongFromUrl(targetTrack.url, fetchRelated = false)
                    if (activeEpoch != queueEpoch || !isActive) return@launch
                    res.onSuccess { (song, _) ->
                        if (activeEpoch != queueEpoch) return@onSuccess
                        mediaController?.let { controller ->
                            val insertIndex = controller.mediaItemCount
                            controller.addMediaItem(song.toMediaItem())
                            queueList.add(song)
                            controller.seekToDefaultPosition(insertIndex)
                            controller.play()
                            currentQueueIndex = insertIndex
                            currentSong = song
                            syncControllerRepeatMode(controller)
                            persistQueue()
                        }
                        prefetchNextYouTubeTrack()
                    }.onFailure { err ->
                        if (activeEpoch == queueEpoch) {
                            shouldSkipToNext = handlePendingTrackFailure(targetTrack.title, err, autoAdvanceSkipLimit)
                            syncControllerRepeatMode()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (activeEpoch == queueEpoch) {
                        shouldSkipToNext = handlePendingTrackFailure(targetTrack.title, t, autoAdvanceSkipLimit)
                        syncControllerRepeatMode()
                    }
                } finally {
                    if (activeEpoch == queueEpoch) {
                        isPrefetchingYouTube = false
                        isLoadingDirectTrack = false
                    }
                }
                if (shouldSkipToNext && activeEpoch == queueEpoch) {
                    playPendingYouTubeTrack(0, autoAdvanceSkipLimit = autoAdvanceSkipLimit - 1)
                }
            }
        }
    }

    private fun handlePendingTrackFailure(
        title: String,
        error: Throwable,
        autoAdvanceSkipLimit: Int
    ): Boolean {
        val reason = YouTubeHelper.getShortPlaybackErrorReason(error, context)
        val shortTitle = nextTrackTitleOrSelf(title)
        val canSkip = autoAdvanceSkipLimit > 0 && YouTubeHelper.isNetworkAvailable(context) && pendingYouTubeQueue.isNotEmpty()
        showToast("No se puede reproducir \"$shortTitle\" ($reason)" + if (canSkip) ", saltando…" else "")
        persistQueue()
        return canSkip
    }

    private fun nextTrackTitleOrSelf(title: String): String =
        if (title.length > 26) title.take(25) + "…" else title

    fun playNextInQueue(songToInsert: Song) {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToInsert, listOf(songToInsert), isShuffleEnabled)
        } else {
            val insertIndex = (controller.currentMediaItemIndex + 1).coerceAtMost(controller.mediaItemCount)
            controller.addMediaItem(insertIndex, songToInsert.toMediaItem())
            if (insertIndex <= queueList.size) {
                queueList.add(insertIndex, songToInsert)
            } else {
                queueList.add(songToInsert)
            }
            if (unshuffledQueue.isNotEmpty() && unshuffledQueue.none { it.id == songToInsert.id && it.uri == songToInsert.uri }) {
                unshuffledQueue = unshuffledQueue + songToInsert
            }
            persistQueue()
            SpatialToastManager.show("⏭ Siguiente: ${songToInsert.title}")
        }
    }

    fun addToEndOfQueue(songToAdd: Song) {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToAdd, listOf(songToAdd), isShuffleEnabled)
        } else {
            controller.addMediaItem(songToAdd.toMediaItem())
            queueList.add(songToAdd)
            if (unshuffledQueue.isNotEmpty() && unshuffledQueue.none { it.id == songToAdd.id && it.uri == songToAdd.uri }) {
                unshuffledQueue = unshuffledQueue + songToAdd
            }
            persistQueue()
            SpatialToastManager.show("➕ En cola: ${songToAdd.title}")
        }
    }

    fun skipToQueueIndex(targetIndex: Int) {
        val controller = mediaController ?: return
        val targetSong = queueList.getOrNull(targetIndex) ?: return

        if (isOfflineUncached(targetSong)) {
            SpatialToastManager.show("Sin conexión: esta canción no está guardada en caché")
            return
        }

        if (targetIndex in 0 until controller.mediaItemCount) {
            controller.seekToDefaultPosition(targetIndex)
            controller.play()
            currentQueueIndex = targetIndex
            currentSong = targetSong
            currentPosition = 0L
            persistQueue()
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val controller = mediaController ?: return
        if (fromIndex == toIndex) return
        if (fromIndex !in queueList.indices || toIndex !in queueList.indices) return
        if (fromIndex !in 0 until controller.mediaItemCount || toIndex !in 0 until controller.mediaItemCount) return

        controller.moveMediaItem(fromIndex, toIndex)
        val movedSong = queueList.removeAt(fromIndex)
        queueList.add(toIndex, movedSong)
        currentQueueIndex = controller.currentMediaItemIndex.coerceAtLeast(0)
        persistQueue()
    }

    fun movePendingYouTubeItem(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        if (fromIndex !in pendingYouTubeQueue.indices || toIndex !in pendingYouTubeQueue.indices) return
        val moved = pendingYouTubeQueue.removeAt(fromIndex)
        pendingYouTubeQueue.add(toIndex, moved)
        persistQueue()
    }

    fun moveQueueItemToNext(fromIndex: Int) {
        mediaController?.let { controller ->
            val currentIdx = controller.currentMediaItemIndex
            if (fromIndex in 0 until controller.mediaItemCount && fromIndex != currentIdx) {
                val targetIndex = if (fromIndex < currentIdx) currentIdx else (currentIdx + 1).coerceAtMost(controller.mediaItemCount - 1)
                controller.moveMediaItem(fromIndex, targetIndex)
                if (fromIndex in queueList.indices) {
                    val movedSong = queueList.removeAt(fromIndex)
                    queueList.add(targetIndex.coerceIn(0, queueList.size), movedSong)
                }
                currentQueueIndex = controller.currentMediaItemIndex
                persistQueue()
                SpatialToastManager.show("Movida a siguiente")
            }
        }
    }

    fun removeQueueItem(indexToRemove: Int) {
        mediaController?.let { controller ->
            if (indexToRemove in 0 until controller.mediaItemCount && indexToRemove != controller.currentMediaItemIndex) {
                controller.removeMediaItem(indexToRemove)
                if (indexToRemove in queueList.indices) {
                    val removed = queueList.removeAt(indexToRemove)
                    if (unshuffledQueue.isNotEmpty()) {
                        unshuffledQueue = unshuffledQueue.filterNot { it.id == removed.id && it.uri == removed.uri }
                    }
                }
                currentQueueIndex = controller.currentMediaItemIndex
                persistQueue()
            }
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return

        // Asegura que los filtros y DSP estén activos en el hardware
        applyCurrentDspToHardware()

        // Si ExoPlayer está vacío pero hay una cola o canción restaurada en pantalla
        if (controller.mediaItemCount == 0 && (queueList.isNotEmpty() || currentSong != null)) {
            currentSong?.let { song ->
                if (isOfflineUncached(song)) {
                    SpatialToastManager.show("Sin conexión: esta canción no está guardada en caché")
                    return
                }
            }
            prepareRestoredTrackInPlayer()
            controller.volume = 1f
            controller.play()
            isPlaying = true
            return
        }

        if (controller.isPlaying) {
            controller.pause()
            isPlaying = false
        } else {
            currentSong?.let { song ->
                if (isOfflineUncached(song)) {
                    SpatialToastManager.show("Sin conexión: esta canción no está guardada en caché")
                    return
                }
            }
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            } else if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekToDefaultPosition(controller.currentMediaItemIndex.coerceAtLeast(0))
            }
            controller.volume = 1f
            controller.play()
            isPlaying = true
        }
    }

    fun skipToNextTrack() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            PlaybackService.skipWithCrossfade(isNext = true) {
                controller.seekToNextMediaItem()
                controller.play()
            }
        } else if (pendingYouTubeQueue.isNotEmpty()) {
            playPendingYouTubeTrack(0, autoAdvanceSkipLimit = 3)
        } else if (repeatMode == Player.REPEAT_MODE_ALL && controller.mediaItemCount > 0) {
            PlaybackService.skipWithCrossfade(isNext = false) {
                controller.seekToDefaultPosition(0)
                controller.play()
            }
        }
    }

    fun skipToPreviousTrack() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            PlaybackService.skipWithCrossfade(isNext = false) {
                controller.seekToPreviousMediaItem()
            }
        } else if (pendingPreviousRemoteTracks.isNotEmpty()) {
            playPreviousPendingRemoteTrack()
        } else {
            controller.seekTo(0L)
        }
    }

    /**
     * Retrocede directo a la pista anterior al deslizar la carátula (estilo YouTube Music).
     */
    fun skipToPreviousTrackDirect() {
        val controller = mediaController ?: return
        if (controller.hasPreviousMediaItem()) {
            PlaybackService.skipWithCrossfade(isNext = false) {
                controller.seekToPreviousMediaItem()
                controller.play()
            }
        } else if (pendingPreviousRemoteTracks.isNotEmpty()) {
            playPreviousPendingRemoteTrack()
        } else {
            controller.seekTo(0L)
        }
    }

    private fun playPreviousPendingRemoteTrack() {
        if (pendingPreviousRemoteTracks.isEmpty() || isLoadingDirectTrack) return
        val activeEpoch = queueEpoch
        val prevTrack = pendingPreviousRemoteTracks.removeAt(pendingPreviousRemoteTracks.lastIndex)
        isLoadingDirectTrack = true
        pendingPlayJob = viewModelScope.launch {
            try {
                val res = if (NetworkClient.isSoundCloudUrl(prevTrack.url)) {
                    SoundCloudClient.extractSongFromUrl(prevTrack.url, fetchRelated = false)
                } else {
                    YouTubeHelper.extractSongFromUrl(prevTrack.url, fetchRelated = false)
                }
                if (activeEpoch != queueEpoch || !isActive) return@launch
                res.onSuccess { (song, _) ->
                    if (activeEpoch != queueEpoch) return@onSuccess
                    mediaController?.let { controller ->
                        controller.addMediaItem(0, song.toMediaItem())
                        queueList.add(0, song)
                        controller.seekToDefaultPosition(0)
                        controller.play()
                        currentQueueIndex = 0
                        currentSong = song
                        currentPosition = 0L
                        syncControllerRepeatMode(controller)
                        persistQueue()
                    }
                }.onFailure { err ->
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                if (activeEpoch == queueEpoch) {
                    isLoadingDirectTrack = false
                }
            }
        }
    }

    fun updateSelectedTab(index: Int): Unit = maintenance.updateSelectedTab(index)

    fun updatePlayerSheetOpen(open: Boolean): Unit = maintenance.updatePlayerSheetOpen(open)

    fun updateSpatialThemeMode(mode: SpatialThemeMode): Unit = maintenance.updateSpatialThemeMode(mode)

    fun updateArtworkEffect(effect: ArtworkEffect): Unit = maintenance.updateArtworkEffect(effect)

    fun updateWaveformZoomLevel(zoomLevel: Float): Unit = maintenance.updateWaveformZoomLevel(zoomLevel)

    fun updateSelectedPlaylistId(id: String?): Unit = library.updateSelectedPlaylistId(id)

    fun updateYtQuery(newQuery: String) {
        ytQuery = newQuery
        if (ytSearchError != null) ytSearchError = null
        settingsDataStore.saveYtQueryOnlySync(newQuery)
    }

    fun dismissYtSearchError() {
        ytSearchError = null
    }

    fun loadYouTubeHomeFeedIfNeeded(forceRefresh: Boolean = false) {
        if (ytIsLoadingHomeFeed && !forceRefresh) return

        val cacheTtlMs = 4L * 60L * 60L * 1000L
        val cached = ytHomeFeed
        if (!forceRefresh && cached != null && !cached.isEmpty) {
            val ageMs = System.currentTimeMillis() - cached.generatedAtMs
            if (ageMs in 0L..cacheTtlMs) return
        }

        val recentVidIds = recentYouTubeSongs.mapNotNull { YouTubeHelper.extractVideoId(it.url) }
        val favVidIds = favoriteSongs.mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }
        val playlistVidIds = playlists.flatMap { it.songs }.mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }

        val seedPool = buildList {
            addAll(settingsDataStore.getTopAffinityVideoIds(10))
            addAll(recentVidIds.take(10))
            addAll(favVidIds.take(10))
            addAll(playlistVidIds.take(10))
        }.distinct()

        val candidateArtistPool = buildList {
            addAll(settingsDataStore.getTopAffinityArtists(15))
            favoriteSongs.forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
            recentYouTubeSongs.forEach { extractCleanSeedArtist(it.uploader)?.let(::add) }
            playlists.forEach { pl ->
                pl.songs.take(15).forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
            }
        }.distinctBy { it.lowercase() }

        if (seedPool.isEmpty() && candidateArtistPool.isEmpty()) return

        if (!YouTubeHelper.isNetworkAvailable(context)) {
            if (forceRefresh) {
                showToast("No hay conexión a internet")
            }
            return
        }

        val seedVideoIds = if (forceRefresh && seedPool.size > 3) {
            seedPool.shuffled().take(3)
        } else {
            seedPool.take(3)
        }

        val recentSeeds = settingsDataStore.getRecentDiscoverySeeds().map { it.lowercase() }.toMutableSet()
        val currentFeatured = ytHomeFeed?.becauseArtistName?.lowercase()
        if (forceRefresh && currentFeatured != null) {
            recentSeeds.add(currentFeatured)
        }

        val notRecentlyFeatured = candidateArtistPool.filterNot { it.lowercase() in recentSeeds }
        val alreadyFeatured = candidateArtistPool.filter { it.lowercase() in recentSeeds }
        val discoveryCandidates = buildList {
            addAll(notRecentlyFeatured.take(8).shuffled())
            addAll(alreadyFeatured.filterNot { forceRefresh && it.lowercase() == currentFeatured }.reversed())
            if (currentFeatured != null) {
                candidateArtistPool.firstOrNull { it.lowercase() == currentFeatured }?.let(::add)
            }
        }.distinctBy { it.lowercase() }

        ytHomeFeedJob?.cancel()
        ytIsLoadingHomeFeed = true
        ytHomeFeedError = null
        ytHomeFeedJob = viewModelScope.launch {
            try {
                val res = YouTubeHelper.buildPersonalizedHomeFeed(
                    seedVideoIds = seedVideoIds,
                    discoveryArtistCandidates = discoveryCandidates,
                    recentlyExcludedVideoIds = recentVidIds.toSet(),
                    favoriteVideoIds = favVidIds.toSet()
                )
                res.onSuccess { feed ->
                    ytHomeFeed = feed
                    ytHomeFeedError = null
                    settingsDataStore.saveCachedHomeFeedSync(feed)
                    feed.becauseArtistName?.let { settingsDataStore.pushDiscoverySeed(it) }
                }.onFailure { err ->
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    if (ytHomeFeed == null) {
                        ytHomeFeedError = msg
                    }
                    if (forceRefresh) {
                        showToast(msg)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                if (ytHomeFeed == null) {
                    ytHomeFeedError = msg
                }
                if (forceRefresh) {
                    showToast(msg)
                }
            } finally {
                ytIsLoadingHomeFeed = false
            }
        }
    }

    fun launchYouTubeItemExtraction(
        item: YouTubeSearchResult,
        fetchRelated: Boolean,
        loadingMessage: String = "Cargando audio...",
        onResolved: (Song, List<YouTubeSearchResult>) -> Unit
    ) {
        if (ytIsExtractingStream) return
        val hasCached = PlaybackService.hasAnyCachedData(context, item.url)
        if (hasCached && !YouTubeHelper.isNetworkAvailable(context)) {
            onResolved(item.toSong(), emptyList())
            return
        }

        ytIsExtractingStream = true
        viewModelScope.launch {
            try {
                val res = YouTubeHelper.extractSongFromUrl(item.url, fetchRelated = fetchRelated)
                res.onSuccess { (song, related) ->
                    onResolved(song, related)
                }.onFailure { err ->
                    if (PlaybackService.hasAnyCachedData(context, item.url)) {
                        onResolved(item.toSong(), emptyList())
                    } else {
                        showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (PlaybackService.hasAnyCachedData(context, item.url)) {
                    onResolved(item.toSong(), emptyList())
                } else {
                    showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
                }
            } finally {
                ytIsExtractingStream = false
            }
        }
    }

    private fun resetArtistSubViews() {
        ytAllSongsLoadJob?.cancel()
        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = false
        ytIsLoadingAllArtistAlbums = false
        ytViewingAllArtistSongs = false
        ytViewingAllArtistAlbums = false
    }

    fun submitYouTubeSearchOrUrl(onPlayTrackWithQueue: (Song, List<YouTubeSearchResult>) -> Unit) {
        val cleanInput = ytQuery.trim()
        if (cleanInput.isEmpty() || ytIsSearching || ytIsExtractingStream) return

        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytIsLoadingArtistDetails = false
        ytIsLoadingAlbumTracks = false
        ytViewingArtist = null
        ytViewingAlbum = null
        ytSearchError = null

        val albumBrowseId = YouTubeHelper.extractAlbumBrowseId(cleanInput)
        val isAlbumOrPlaylistUrl = albumBrowseId != null ||
            (cleanInput.contains("list=") && !cleanInput.contains("list=RD"))

        if (isAlbumOrPlaylistUrl) {
            openYouTubeAlbumFromUrl(cleanInput)
        } else if (cleanInput.startsWith("http://") || cleanInput.startsWith("https://") || cleanInput.contains("youtu.be")) {
            ytIsExtractingStream = true
            viewModelScope.launch {
                try {
                    val res = YouTubeHelper.extractSongFromUrl(cleanInput, fetchRelated = true)
                    res.onSuccess { (song, related) ->
                        onPlayTrackWithQueue(song, related)
                    }.onFailure { err ->
                        showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
                } finally {
                    ytIsExtractingStream = false
                }
            }
        } else {
            val prevArtist = ytFoundArtist
            val prevResults = ytSearchResults
            if ((prevArtist != null || prevResults.isNotEmpty()) && !cleanInput.equals(lastCompletedYtQuery, ignoreCase = true)) {
                if (ytSearchHistoryStack.size >= 15) {
                    ytSearchHistoryStack.removeAt(0)
                }
                ytSearchHistoryStack.add(
                    DiscoverySearchSnapshot(
                        query = lastCompletedYtQuery,
                        artist = prevArtist,
                        results = prevResults
                    )
                )
            }
            ytIsSearching = true
            ytLoadMoreJob?.cancel()
            ytSearchContinuation = null
            ytIsLoadingMoreSearch = false
            ytSearchReachedEnd = false
            ytFoundArtist = null
            ytSearchResults = emptyList()
            viewModelScope.launch {
                try {
                    val res = YouTubeHelper.search(cleanInput)
                    res.onSuccess { response ->
                        lastCompletedYtQuery = cleanInput
                        ytFoundArtist = response.artist
                        ytSearchResults = response.songs
                        ytSearchContinuation = response.nextContinuation
                        ytSearchReachedEnd = response.nextContinuation.isNullOrBlank()
                        ytSearchError = null
                        settingsDataStore.saveYouTubeSearchStateSync(cleanInput, response.artist, response.songs)
                        if (response.songs.isEmpty()) {
                            showToast("No se encontraron canciones")
                        }
                    }.onFailure { err ->
                        val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                        ytSearchError = msg
                        showToast(msg)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                    ytSearchError = msg
                    showToast(msg)
                } finally {
                    ytIsSearching = false
                }
            }
        }
    }

    fun loadMoreYouTubeSearchResults() {
        val token = ytSearchContinuation
        if (token.isNullOrBlank() || ytIsLoadingMoreSearch || ytSearchReachedEnd || ytIsSearching) return
        val expectedQuery = lastCompletedYtQuery
        ytIsLoadingMoreSearch = true
        ytLoadMoreJob = viewModelScope.launch {
            try {
                val res = YouTubeHelper.searchMoreSongs(token)
                if (expectedQuery != lastCompletedYtQuery) return@launch
                res.onSuccess { (moreSongs, nextToken) ->
                    val existingUrls = ytSearchResults.mapTo(HashSet()) { it.url }
                    val uniqueNew = moreSongs.filter { existingUrls.add(it.url) }
                    if (uniqueNew.isEmpty()) {
                        ytSearchContinuation = null
                        ytSearchReachedEnd = true
                    } else {
                        ytSearchResults = ytSearchResults + uniqueNew
                        ytSearchContinuation = nextToken
                        ytSearchReachedEnd = nextToken.isNullOrBlank()
                    }
                }.onFailure {
                    ytSearchReachedEnd = true
                    ytSearchContinuation = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                ytSearchReachedEnd = true
                ytSearchContinuation = null
            } finally {
                if (expectedQuery == lastCompletedYtQuery) {
                    ytIsLoadingMoreSearch = false
                }
            }
        }
    }

    fun goBackInYouTubeSearch() {
        if (ytIsSearching) return
        ytLoadMoreJob?.cancel()
        ytSearchContinuation = null
        ytIsLoadingMoreSearch = false
        ytSearchReachedEnd = false
        ytSearchError = null
        if (ytSearchHistoryStack.isNotEmpty()) {
            val prev = ytSearchHistoryStack.removeAt(ytSearchHistoryStack.lastIndex)
            ytQuery = prev.query
            lastCompletedYtQuery = prev.query
            ytFoundArtist = prev.artist
            ytSearchResults = prev.results
            settingsDataStore.saveYouTubeSearchStateSync(prev.query, prev.artist, prev.results)
        } else {
            ytQuery = ""
            lastCompletedYtQuery = ""
            ytFoundArtist = null
            ytSearchResults = emptyList()
            settingsDataStore.saveYouTubeSearchStateSync("", null, emptyList())
        }
    }

    fun openYouTubeArtist(artist: YouTubeArtistResult) {
        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytViewingArtist = artist
        ytViewingAlbum = null
        ytIsLoadingArtistDetails = true
        ytIsLoadingAlbumTracks = false
        ytArtistTracks = emptyList()
        ytArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistNewRelease = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
        ytArtistLoadJob = viewModelScope.launch {
            try {
                val res = YouTubeHelper.getArtistDetails(artist.name, artist.url)
                res.onSuccess { details ->
                    ytArtistTracks = details.songs
                    ytArtistAlbums = details.albums
                    ytArtistSingles = details.singles
                    ytArtistNewRelease = details.newRelease
                    ytArtistSongsEndpoint = details.songsEndpoint
                    ytArtistAlbumsEndpoint = details.albumsEndpoint
                    ytArtistSinglesEndpoint = details.singlesEndpoint
                }.onFailure { err ->
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingArtistDetails = false
            }
        }
    }

    private fun loadWaveformForSong(song: Song?) {
        waveformLoadJob?.cancel()
        if (song == null) {
            currentWaveform = null
            return
        }
        val url = song.sourceUrl
        val uriScheme = song.uri.scheme?.lowercase() ?: ""
        val isSoundCloud = NetworkClient.isSoundCloudUrl(url)
        val isLocal = url.isNullOrBlank() && (uriScheme == "content" || uriScheme == "file")

        if (!isSoundCloud && !isLocal) {
            currentWaveform = null
            return
        }

        // Si ya está en memoria, aplica al instante para hacer morphing directo sin pasar por estado de carga
        val cachedNow = if (isSoundCloud) {
            SoundCloudClient.getCachedWaveformInMemory(url, WAVEFORM_BAR_COUNT)
        } else {
            LocalWaveformExtractor.getCachedInMemory(song.id, WAVEFORM_BAR_COUNT)
        }
        if (cachedNow != null) {
            currentWaveform = WaveformData(song.id, cachedNow)
            preWarmNextTrackWaveform()
            return
        }

        currentWaveform = null
        val targetId = song.id
        waveformLoadJob = viewModelScope.launch {
            val peaks = if (isSoundCloud) {
                SoundCloudClient.getOrFetchWaveformPeaks(url, barCount = WAVEFORM_BAR_COUNT)
            } else {
                LocalWaveformExtractor.extractWaveform(context, targetId, song.uri, WAVEFORM_BAR_COUNT)
            }
            if (currentSong?.id == targetId && peaks != null) {
                currentWaveform = WaveformData(targetId, peaks)
            }
            preWarmNextTrackWaveform()
        }
    }

    private fun preWarmNextTrackWaveform() {
        val nextSong = queueList.getOrNull(currentQueueIndex + 1) ?: return
        val nextUrl = nextSong.sourceUrl
        val nextScheme = nextSong.uri.scheme?.lowercase() ?: ""
        val nextIsSc = NetworkClient.isSoundCloudUrl(nextUrl)
        val nextIsLocal = nextUrl.isNullOrBlank() && (nextScheme == "content" || nextScheme == "file")
        if (!nextIsSc && !nextIsLocal) return
        if (nextIsSc && SoundCloudClient.getCachedWaveformInMemory(nextUrl, WAVEFORM_BAR_COUNT) != null) return
        if (nextIsLocal && LocalWaveformExtractor.getCachedInMemory(nextSong.id, WAVEFORM_BAR_COUNT) != null) return

        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (nextIsSc) {
                    SoundCloudClient.getOrFetchWaveformPeaks(nextUrl, WAVEFORM_BAR_COUNT)
                } else {
                    LocalWaveformExtractor.extractWaveform(context, nextSong.id, nextSong.uri, WAVEFORM_BAR_COUNT)
                }
            }
        }
    }

    fun recordGlobalHistory(song: Song) = maintenance.recordGlobalHistory(song)

    fun clearGlobalHistory() = maintenance.clearGlobalHistory()

    fun refreshListeningStats() = maintenance.refreshListeningStats()

    fun resetListeningStats() = maintenance.resetListeningStats()

    fun exportBackupToUri(uri: Uri) = maintenance.exportBackupToUri(uri)

    fun importBackupFromUri(uri: Uri) = maintenance.importBackupFromUri(uri)

    fun checkForGitHubUpdate() = maintenance.checkForGitHubUpdate()

    fun downloadAndInstallUpdate(release: GitHubReleaseInfo) = maintenance.downloadAndInstallUpdate(release)

    fun openReleasePage(url: String) = maintenance.openReleasePage(url)

    fun resetYouTubeToHome() {
        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytIsLoadingArtistDetails = false
        ytIsLoadingAlbumTracks = false
        ytViewingArtist = null
        ytViewingAlbum = null
        ytSearchError = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
        ytLoadMoreJob?.cancel()
        ytSearchContinuation = null
        ytIsLoadingMoreSearch = false
        ytSearchReachedEnd = false
        ytSearchHistoryStack.clear()
        ytQuery = ""
        lastCompletedYtQuery = ""
        ytFoundArtist = null
        ytSearchResults = emptyList()
        settingsDataStore.saveYouTubeSearchStateSync("", null, emptyList())
    }

    fun resetSoundCloudToHome() {
        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        resetScArtistSubViews()
        scIsLoadingArtistDetails = false
        scIsLoadingAlbumTracks = false
        scViewingArtist = null
        scViewingAlbum = null
        scSearchError = null
        scAllArtistSongs = emptyList()
        scAllArtistAlbums = emptyList()
        scArtistSongsEndpoint = null
        scArtistAlbumsEndpoint = null
        scLoadMoreJob?.cancel()
        scSearchNextHref = null
        scIsLoadingMoreSearch = false
        scSearchReachedEnd = false
        scSearchHistoryStack.clear()
        scQuery = ""
        lastCompletedScQuery = ""
        scFoundArtist = null
        scSearchResults = emptyList()
        settingsDataStore.saveSoundCloudSearchStateSync("", null, emptyList())
    }

    private fun recordRecentRemoteSong(item: YouTubeSearchResult) {
        if (NetworkClient.isSoundCloudUrl(item.url)) {
            recordRecentSoundCloudSong(item)
        } else {
            recordRecentYouTubeSong(item)
        }
    }

    fun recordRecentSoundCloudSong(item: YouTubeSearchResult) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = settingsDataStore.addRecentSoundCloudSongSync(item)
            withContext(Dispatchers.Main) {
                recentSoundCloudSongs.clear()
                recentSoundCloudSongs.addAll(updated)
            }
        }
    }

    fun clearRecentSoundCloudSongs() {
        settingsDataStore.clearRecentSoundCloudSongsSync()
        recentSoundCloudSongs.clear()
    }

    fun updateScQuery(query: String) {
        scQuery = query
        settingsDataStore.saveScQueryOnlySync(query)
    }

    fun dismissScSearchError() {
        scSearchError = null
    }

    private fun resetScArtistSubViews() {
        scAllSongsLoadJob?.cancel()
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = false
        scIsLoadingAllArtistAlbums = false
        scViewingAllArtistSongs = false
        scViewingAllArtistAlbums = false
    }

    fun launchSoundCloudItemExtraction(
        item: YouTubeSearchResult,
        fetchRelated: Boolean,
        loadingMessage: String = "Cargando audio...",
        onResolved: (Song, List<YouTubeSearchResult>) -> Unit
    ) {
        if (scIsExtractingStream) return
        scIsExtractingStream = true
        viewModelScope.launch {
            try {
                val res = SoundCloudClient.extractSongFromUrl(item.url, fetchRelated = fetchRelated)
                res.onSuccess { (song, related) ->
                    onResolved(song, related)
                }.onFailure { err ->
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsExtractingStream = false
            }
        }
    }

    fun submitSoundCloudSearchOrUrl(onPlayTrackWithQueue: (Song, List<YouTubeSearchResult>) -> Unit) {
        val cleanInput = scQuery.trim()
        if (cleanInput.isEmpty() || scIsSearching || scIsExtractingStream) return

        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        resetScArtistSubViews()
        scIsLoadingArtistDetails = false
        scIsLoadingAlbumTracks = false
        scViewingArtist = null
        scViewingAlbum = null
        scSearchError = null

        val isUrl = cleanInput.startsWith("http://") ||
            cleanInput.startsWith("https://") ||
            NetworkClient.isSoundCloudUrl(cleanInput)

        if (isUrl) {
            if (!NetworkClient.isSoundCloudUrl(cleanInput)) {
                showToast("Pega un enlace válido de SoundCloud")
                return
            }
            scIsSearching = true
            viewModelScope.launch {
                try {
                    val isSet = SoundCloudClient.isPlaylistOrSetUrl(cleanInput)
                    if (isSet) {
                        scIsSearching = false
                        openSoundCloudAlbumFromUrl(cleanInput)
                    } else {
                        scIsSearching = false
                        scIsExtractingStream = true
                        val res = SoundCloudClient.extractSongFromUrl(cleanInput, fetchRelated = true)
                        res.onSuccess { (song, related) ->
                            onPlayTrackWithQueue(song, related)
                        }.onFailure { err ->
                            showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
                } finally {
                    scIsSearching = false
                    scIsExtractingStream = false
                }
            }
        } else {
            val prevArtist = scFoundArtist
            val prevResults = scSearchResults
            if ((prevArtist != null || prevResults.isNotEmpty()) && !cleanInput.equals(lastCompletedScQuery, ignoreCase = true)) {
                if (scSearchHistoryStack.size >= 15) {
                    scSearchHistoryStack.removeAt(0)
                }
                scSearchHistoryStack.add(
                    DiscoverySearchSnapshot(
                        query = lastCompletedScQuery,
                        artist = prevArtist,
                        results = prevResults
                    )
                )
            }
            scIsSearching = true
            scLoadMoreJob?.cancel()
            scSearchNextHref = null
            scIsLoadingMoreSearch = false
            scSearchReachedEnd = false
            scFoundArtist = null
            scSearchResults = emptyList()
            viewModelScope.launch {
                try {
                    val res = SoundCloudClient.search(cleanInput)
                    res.onSuccess { response ->
                        lastCompletedScQuery = cleanInput
                        scFoundArtist = response.artist
                        scSearchResults = response.songs
                        scSearchNextHref = response.nextContinuation
                        scSearchReachedEnd = response.nextContinuation.isNullOrBlank()
                        scSearchError = null
                        settingsDataStore.saveSoundCloudSearchStateSync(cleanInput, response.artist, response.songs)
                        if (response.songs.isEmpty()) {
                            showToast("No se encontraron pistas gratuitas reproducibles")
                        }
                    }.onFailure { err ->
                        val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                        scSearchError = msg
                        showToast(msg)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                    scSearchError = msg
                    showToast(msg)
                } finally {
                    scIsSearching = false
                }
            }
        }
    }

    fun loadMoreSoundCloudSearchResults() {
        val nextHref = scSearchNextHref
        if (nextHref.isNullOrBlank() || scIsLoadingMoreSearch || scSearchReachedEnd || scIsSearching) return
        val expectedQuery = lastCompletedScQuery
        scIsLoadingMoreSearch = true
        scLoadMoreJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.searchMoreTracks(nextHref, expectedQuery)
                if (expectedQuery != lastCompletedScQuery) return@launch
                res.onSuccess { (moreSongs, updatedNextHref) ->
                    val existingUrls = scSearchResults.mapTo(HashSet()) { it.url }
                    val uniqueNew = moreSongs.filter { existingUrls.add(it.url) }
                    if (uniqueNew.isEmpty()) {
                        scSearchNextHref = null
                        scSearchReachedEnd = true
                    } else {
                        scSearchResults = scSearchResults + uniqueNew
                        scSearchNextHref = updatedNextHref
                        scSearchReachedEnd = updatedNextHref.isNullOrBlank()
                    }
                }.onFailure {
                    scSearchReachedEnd = true
                    scSearchNextHref = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                scSearchReachedEnd = true
                scSearchNextHref = null
            } finally {
                if (expectedQuery == lastCompletedScQuery) {
                    scIsLoadingMoreSearch = false
                }
            }
        }
    }

    fun goBackInSoundCloudSearch() {
        if (scIsSearching) return
        scLoadMoreJob?.cancel()
        scSearchNextHref = null
        scIsLoadingMoreSearch = false
        scSearchReachedEnd = false
        scSearchError = null
        if (scSearchHistoryStack.isNotEmpty()) {
            val prev = scSearchHistoryStack.removeAt(scSearchHistoryStack.lastIndex)
            scQuery = prev.query
            lastCompletedScQuery = prev.query
            scFoundArtist = prev.artist
            scSearchResults = prev.results
            settingsDataStore.saveSoundCloudSearchStateSync(prev.query, prev.artist, prev.results)
        } else {
            scQuery = ""
            lastCompletedScQuery = ""
            scFoundArtist = null
            scSearchResults = emptyList()
            settingsDataStore.saveSoundCloudSearchStateSync("", null, emptyList())
        }
    }

    fun openSoundCloudArtist(artist: YouTubeArtistResult) {
        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        scMoreRepostsJob?.cancel()
        scIsLoadingMoreReposts = false
        resetScArtistSubViews()
        scViewingArtist = artist
        scViewingAlbum = null
        scIsLoadingArtistDetails = true
        scIsLoadingAlbumTracks = false
        scArtistTracks = emptyList()
        scArtistAlbums = emptyList()
        scArtistPlaylists = emptyList()
        scArtistRepostTracks = emptyList()
        scArtistRepostPlaylists = emptyList()
        scArtistRelatedArtists = emptyList()
        scArtistNewRelease = null
        scArtistRepostsNextHref = null
        scAllArtistSongs = emptyList()
        scAllArtistAlbums = emptyList()
        scArtistSongsEndpoint = null
        scArtistAlbumsEndpoint = null
        scArtistLoadJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.getArtistDetails(artist.name, artist.url)
                res.onSuccess { details ->
                    scArtistTracks = details.songs
                    scArtistAlbums = details.albums
                    scArtistPlaylists = details.playlists
                    scArtistRepostTracks = details.reposts
                    scArtistRepostPlaylists = details.repostedPlaylists
                    scArtistRelatedArtists = details.relatedArtists
                    scArtistNewRelease = details.newRelease
                    scArtistRepostsNextHref = details.repostsEndpoint?.params
                    scArtistSongsEndpoint = details.songsEndpoint
                    scArtistAlbumsEndpoint = details.albumsEndpoint
                }.onFailure { err ->
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingArtistDetails = false
            }
        }
    }

    fun loadMoreScArtistReposts() {
        val nextHref = scArtistRepostsNextHref ?: return
        val artistName = scViewingArtist?.name ?: "SoundCloud"
        if (scIsLoadingMoreReposts) return
        scIsLoadingMoreReposts = true
        scMoreRepostsJob?.cancel()
        scMoreRepostsJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.loadMoreArtistReposts(nextHref, artistName)
                res.onSuccess { (newTracks, newPlaylists, nextUrl) ->
                    if (newTracks.isNotEmpty()) {
                        val seen = scArtistRepostTracks.map { it.url }.toHashSet()
                        val addTracks = newTracks.filter { seen.add(it.url) }
                        scArtistRepostTracks = scArtistRepostTracks + addTracks
                    }
                    if (newPlaylists.isNotEmpty()) {
                        val seenPl = scArtistRepostPlaylists.map { it.url }.toHashSet()
                        val addPls = newPlaylists.filter { seenPl.add(it.url) }
                        scArtistRepostPlaylists = scArtistRepostPlaylists + addPls
                    }
                    scArtistRepostsNextHref = nextUrl
                }.onFailure { err ->
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingMoreReposts = false
            }
        }
    }

    fun closeSoundCloudArtist() {
        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        scMoreRepostsJob?.cancel()
        scIsLoadingMoreReposts = false
        resetScArtistSubViews()
        scIsLoadingArtistDetails = false
        scIsLoadingAlbumTracks = false
        scViewingArtist = null
        scArtistTracks = emptyList()
        scArtistAlbums = emptyList()
        scArtistPlaylists = emptyList()
        scArtistRepostTracks = emptyList()
        scArtistRepostPlaylists = emptyList()
        scArtistRelatedArtists = emptyList()
        scArtistNewRelease = null
        scArtistRepostsNextHref = null
        scAllArtistSongs = emptyList()
        scAllArtistAlbums = emptyList()
        scArtistSongsEndpoint = null
        scArtistAlbumsEndpoint = null
    }

    fun openAllScArtistSongs() {
        val artist = scViewingArtist ?: return
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistAlbums = false
        scViewingAllArtistAlbums = false
        scViewingAllArtistSongs = true
        if (scAllArtistSongs.isNotEmpty()) return

        val endpoint = scArtistSongsEndpoint
        if (endpoint == null) {
            scAllArtistSongs = scArtistTracks
            return
        }
        scAllSongsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = true
        scAllSongsLoadJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.getAllArtistSongs(endpoint, fallbackArtist = artist.name)
                res.onSuccess { list ->
                    scAllArtistSongs = if (list.isNotEmpty()) list else scArtistTracks
                }.onFailure { err ->
                    if (scAllArtistSongs.isEmpty()) scAllArtistSongs = scArtistTracks
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (scAllArtistSongs.isEmpty()) scAllArtistSongs = scArtistTracks
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingAllArtistSongs = false
            }
        }
    }

    fun closeAllScArtistSongs() {
        scAllSongsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = false
        scViewingAllArtistSongs = false
    }

    fun openAllScArtistAlbums() {
        val artist = scViewingArtist ?: return
        scAllSongsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = false
        scViewingAllArtistSongs = false
        scViewingAllArtistAlbums = true
        if (scAllArtistAlbums.isNotEmpty()) return

        val endpoint = scArtistAlbumsEndpoint
        if (endpoint == null) {
            scAllArtistAlbums = scArtistAlbums
            return
        }
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistAlbums = true
        scAllAlbumsLoadJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.getAllArtistAlbums(endpoint, scArtistAlbums, fallbackArtist = artist.name)
                res.onSuccess { list ->
                    scAllArtistAlbums = list
                }.onFailure { err ->
                    scAllArtistAlbums = scArtistAlbums
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                scAllArtistAlbums = scArtistAlbums
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingAllArtistAlbums = false
            }
        }
    }

    fun closeAllScArtistAlbums() {
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistAlbums = false
        scViewingAllArtistAlbums = false
    }

    private fun openSoundCloudAlbumFromUrl(url: String) {
        scAlbumLoadJob?.cancel()
        val placeholder = YouTubeAlbumResult(
            title = "Cargando set...",
            artist = "SoundCloud",
            url = url,
            thumbnailUrl = null,
            trackCountText = "Cargando pistas..."
        )
        scViewingAlbum = placeholder
        scIsLoadingAlbumTracks = true
        scAlbumTracks = emptyList()
        scAlbumLoadJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.extractPlaylist(
                    playlistUrl = url,
                    fallbackArtist = "SoundCloud",
                    includeUnavailable = true
                )
                res.onSuccess { playlist ->
                    val playableCount = playlist.tracks.count { it.unavailableReason == null }
                    val meta = if (playableCount < playlist.tracks.size) {
                        "$playableCount/${playlist.tracks.size} reproducibles"
                    } else {
                        "${playlist.tracks.size} canciones"
                    }
                    scViewingAlbum = placeholder.copy(
                        title = playlist.title,
                        artist = playlist.uploader,
                        thumbnailUrl = playlist.bannerUrl,
                        trackCountText = meta
                    )
                    scAlbumTracks = playlist.tracks
                }.onFailure { err ->
                    scViewingAlbum = null
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    scSearchError = msg
                    showToast(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                scViewingAlbum = null
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                scSearchError = msg
                showToast(msg)
            } finally {
                scIsLoadingAlbumTracks = false
            }
        }
    }

    fun openSoundCloudAlbum(album: YouTubeAlbumResult) {
        scAlbumLoadJob?.cancel()
        scViewingAlbum = album
        scIsLoadingAlbumTracks = true
        scAlbumTracks = emptyList()
        scAlbumLoadJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.extractPlaylist(
                    playlistUrl = album.url,
                    fallbackArtist = album.artist,
                    includeUnavailable = true
                )
                res.onSuccess { playlist ->
                    val playableCount = playlist.tracks.count { it.unavailableReason == null }
                    val meta = if (playableCount < playlist.tracks.size) {
                        "$playableCount/${playlist.tracks.size} reproducibles"
                    } else {
                        "${playlist.tracks.size} canciones"
                    }
                    scAlbumTracks = playlist.tracks
                    scViewingAlbum = album.copy(
                        title = playlist.title.ifBlank { album.title },
                        artist = playlist.uploader.ifBlank { album.artist },
                        thumbnailUrl = album.thumbnailUrl ?: playlist.bannerUrl,
                        trackCountText = meta
                    )
                }.onFailure { err ->
                    scViewingAlbum = null
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                scViewingAlbum = null
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingAlbumTracks = false
            }
        }
    }

    fun closeSoundCloudAlbum() {
        scAlbumLoadJob?.cancel()
        scIsLoadingAlbumTracks = false
        scViewingAlbum = null
    }

    fun loadSoundCloudHomeFeedIfNeeded(forceRefresh: Boolean = false) {
        if (scIsLoadingHomeFeed && !forceRefresh) return

        val cacheTtlMs = 4L * 60L * 60L * 1000L
        val cached = scHomeFeed
        if (!forceRefresh && cached != null && !cached.isEmpty) {
            val ageMs = System.currentTimeMillis() - cached.generatedAtMs
            if (ageMs in 0L..cacheTtlMs) return
        }

        val recentUrls = recentSoundCloudSongs.map { it.url }
        val favScSongs = favoriteSongs.filter { NetworkClient.isSoundCloudUrl(it.sourceUrl) }
        val favUrls = favScSongs.mapNotNull { it.sourceUrl }
        val plScSongs = playlists.flatMap { it.songs }.filter { NetworkClient.isSoundCloudUrl(it.sourceUrl) }
        val plUrls = plScSongs.mapNotNull { it.sourceUrl }

        val seedPool = buildList {
            addAll(settingsDataStore.getTopScAffinityTrackUrls(10))
            addAll(recentUrls.take(10))
            addAll(favUrls.take(10))
            addAll(plUrls.take(10))
        }.distinct()

        val candidateArtistPool = buildList {
            addAll(settingsDataStore.getTopScAffinityArtists(15))
            favScSongs.forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
            recentSoundCloudSongs.forEach { extractCleanSeedArtist(it.uploader)?.let(::add) }
            plScSongs.take(20).forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
        }.distinctBy { it.lowercase() }

        if (seedPool.isEmpty() && candidateArtistPool.isEmpty()) return

        if (!YouTubeHelper.isNetworkAvailable(context)) {
            if (forceRefresh) showToast("No hay conexión a internet")
            return
        }

        val seedUrls = if (forceRefresh && seedPool.size > 3) {
            seedPool.shuffled().take(3)
        } else {
            seedPool.take(3)
        }

        val recentSeeds = settingsDataStore.getRecentScDiscoverySeeds().map { it.lowercase() }.toMutableSet()
        val currentFeatured = scHomeFeed?.becauseArtistName?.lowercase()
        if (forceRefresh && currentFeatured != null) {
            recentSeeds.add(currentFeatured)
        }

        val notRecentlyFeatured = candidateArtistPool.filterNot { it.lowercase() in recentSeeds }
        val alreadyFeatured = candidateArtistPool.filter { it.lowercase() in recentSeeds }
        val discoveryCandidates = buildList {
            addAll(notRecentlyFeatured.take(8).shuffled())
            addAll(alreadyFeatured.filterNot { forceRefresh && it.lowercase() == currentFeatured }.reversed())
            if (currentFeatured != null) {
                candidateArtistPool.firstOrNull { it.lowercase() == currentFeatured }?.let(::add)
            }
        }.distinctBy { it.lowercase() }

        scHomeFeedJob?.cancel()
        scIsLoadingHomeFeed = true
        scHomeFeedError = null
        scHomeFeedJob = viewModelScope.launch {
            try {
                val res = SoundCloudClient.buildPersonalizedHomeFeed(
                    seedTrackUrls = seedUrls,
                    discoveryArtistCandidates = discoveryCandidates,
                    recentlyExcludedUrls = recentUrls.toSet(),
                    favoriteUrls = favUrls.toSet()
                )
                res.onSuccess { feed ->
                    scHomeFeed = feed
                    scHomeFeedError = null
                    settingsDataStore.saveCachedScHomeFeedSync(feed)
                    feed.becauseArtistName?.let { settingsDataStore.pushScDiscoverySeed(it) }
                }.onFailure { err ->
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    if (scHomeFeed == null) scHomeFeedError = msg
                    if (forceRefresh) showToast(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                if (scHomeFeed == null) scHomeFeedError = msg
                if (forceRefresh) showToast(msg)
            } finally {
                scIsLoadingHomeFeed = false
            }
        }
    }

    fun openArtistFromPlayer(rawArtistName: String) {
        val primaryArtist = extractPrimaryArtistName(rawArtistName)
        if (primaryArtist == null) {
            showToast("No hay información oficial del artista")
            return
        }
        if (!YouTubeHelper.isNetworkAvailable(context)) {
            showToast("No hay conexión a internet")
            return
        }

        val isFromSoundCloud = NetworkClient.isSoundCloudUrl(currentSong?.sourceUrl)
        if (isFromSoundCloud) {
            scArtistLoadJob?.cancel()
            scAlbumLoadJob?.cancel()
            resetScArtistSubViews()
            scViewingAlbum = null
            scArtistTracks = emptyList()
            scArtistAlbums = emptyList()
            scArtistPlaylists = emptyList()
            scArtistRepostTracks = emptyList()
            scArtistRepostPlaylists = emptyList()
            scArtistRelatedArtists = emptyList()
            scAllArtistSongs = emptyList()
            scAllArtistAlbums = emptyList()
            scArtistSongsEndpoint = null
            scArtistAlbumsEndpoint = null
            scViewingArtist = YouTubeArtistResult(
                name = cleanArtistDisplayName(rawArtistName).ifBlank { primaryArtist },
                url = "",
                thumbnailUrl = null
            )
            scIsLoadingArtistDetails = true

            updatePlayerSheetOpen(false)
            updateSelectedTab(2)

            scArtistLoadJob = viewModelScope.launch {
                try {
                    val resolved = SoundCloudClient.findArtistByName(primaryArtist)
                    if (resolved != null) {
                        openSoundCloudArtist(resolved)
                    } else {
                        scViewingArtist = null
                        scIsLoadingArtistDetails = false
                        showToast("No se encontró el perfil de $primaryArtist en SoundCloud")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    scViewingArtist = null
                    scIsLoadingArtistDetails = false
                    showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
                }
            }
            return
        }

        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytViewingAlbum = null
        ytArtistTracks = emptyList()
        ytArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistNewRelease = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
        ytViewingArtist = YouTubeArtistResult(
            name = cleanArtistDisplayName(rawArtistName).ifBlank { primaryArtist },
            url = "",
            thumbnailUrl = null
        )
        ytIsLoadingArtistDetails = true

        updatePlayerSheetOpen(false)
        updateSelectedTab(1)

        ytArtistLoadJob = viewModelScope.launch {
            try {
                val resolved = YouTubeHelper.findArtistByName(primaryArtist)
                if (resolved != null) {
                    openYouTubeArtist(resolved)
                } else {
                    ytViewingArtist = null
                    ytIsLoadingArtistDetails = false
                    showToast("No se encontró el perfil oficial de $primaryArtist")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ytViewingArtist = null
                ytIsLoadingArtistDetails = false
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            }
        }
    }

    fun closeYouTubeArtist() {
        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytIsLoadingArtistDetails = false
        ytIsLoadingAlbumTracks = false
        ytViewingArtist = null
        ytArtistNewRelease = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
    }

    fun updatePlaybackOrigin(origin: PlaybackOrigin) {
        playbackOrigin = origin
        settingsDataStore.savePlaybackOriginSync(origin)
    }

    fun openPlaybackOrigin() {
        val origin = playbackOrigin ?: run {
            val src = currentSong?.sourceUrl
            val targetTab = when {
                NetworkClient.isSoundCloudUrl(src) -> 2
                !src.isNullOrBlank() -> 1
                else -> 0
            }
            updatePlayerSheetOpen(false)
            updateSelectedTab(targetTab)
            return
        }
        updatePlayerSheetOpen(false)
        when (origin.kind) {
            PlaybackOriginKind.LOCAL -> updateSelectedTab(0)
            PlaybackOriginKind.YOUTUBE_HOME,
            PlaybackOriginKind.YOUTUBE_SEARCH -> {
                updateSelectedTab(1)
                closeYouTubeAlbum()
                closeYouTubeArtist()
            }
            PlaybackOriginKind.YOUTUBE_ARTIST -> {
                updateSelectedTab(1)
                origin.artist?.let { art ->
                    if (ytViewingArtist?.url != art.url || ytViewingAlbum != null) {
                        openYouTubeArtist(art)
                    }
                }
            }
            PlaybackOriginKind.YOUTUBE_ALBUM -> {
                updateSelectedTab(1)
                origin.album?.let { alb ->
                    if (ytViewingAlbum?.url != alb.url) {
                        openYouTubeAlbum(alb)
                    }
                }
            }
            PlaybackOriginKind.SOUNDCLOUD_HOME,
            PlaybackOriginKind.SOUNDCLOUD_SEARCH -> {
                updateSelectedTab(2)
                closeSoundCloudAlbum()
                closeSoundCloudArtist()
            }
            PlaybackOriginKind.SOUNDCLOUD_ARTIST -> {
                updateSelectedTab(2)
                origin.artist?.let { art ->
                    if (scViewingArtist?.url != art.url || scViewingAlbum != null) {
                        openSoundCloudArtist(art)
                    }
                }
            }
            PlaybackOriginKind.SOUNDCLOUD_ALBUM -> {
                updateSelectedTab(2)
                origin.album?.let { alb ->
                    if (scViewingAlbum?.url != alb.url) {
                        openSoundCloudAlbum(alb)
                    }
                }
            }
            PlaybackOriginKind.PLAYLIST,
            PlaybackOriginKind.FAVORITES -> {
                updateSelectedTab(3)
                updateSelectedPlaylistId(origin.playlistId)
            }
        }
    }

    fun searchTrackOnYouTubeFromSoundCloud(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.isBlank()) return
        if (!YouTubeHelper.isYouTubeSupported) {
            showToast("YouTube no disponible en esta versión")
            return
        }
        closeYouTubeAlbum()
        closeYouTubeArtist()
        updateSelectedTab(1)
        updateYtQuery(clean)
        submitYouTubeSearchOrUrl { song, pending ->
            updatePlaybackOrigin(PlaybackOrigin(PlaybackOriginKind.YOUTUBE_SEARCH, "YouTube"))
            playYouTubeWithQueue(song, pending)
            updatePlayerSheetOpen(true)
        }
    }

    fun checkLinkedPlaylistForNewTracks(playlistId: String, force: Boolean = false) =
        library.checkLinkedPlaylistForNewTracks(playlistId, force)

    fun openAllArtistSongs() {
        val artist = ytViewingArtist ?: return
        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistAlbums = false
        ytViewingAllArtistAlbums = false
        ytViewingAllArtistSongs = true

        if (ytAllArtistSongs.isNotEmpty()) return

        val endpoint = ytArtistSongsEndpoint
        if (endpoint == null) {
            ytAllArtistSongs = ytArtistTracks
            return
        }

        ytAllSongsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = true
        ytAllSongsLoadJob = viewModelScope.launch {
            try {
                val res = YouTubeHelper.getAllArtistSongs(endpoint, fallbackArtist = artist.name)
                res.onSuccess { list ->
                    ytAllArtistSongs = if (list.isNotEmpty()) list else ytArtistTracks
                }.onFailure { err ->
                    if (ytAllArtistSongs.isEmpty()) {
                        ytAllArtistSongs = ytArtistTracks
                    }
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (ytAllArtistSongs.isEmpty()) {
                    ytAllArtistSongs = ytArtistTracks
                }
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingAllArtistSongs = false
            }
        }
    }

    fun closeAllArtistSongs() {
        ytAllSongsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = false
        ytViewingAllArtistSongs = false
    }

    fun openAllArtistAlbums() {
        val artist = ytViewingArtist ?: return
        ytAllSongsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = false
        ytViewingAllArtistSongs = false
        ytViewingAllArtistAlbums = true

        if (ytAllArtistAlbums.isNotEmpty()) return

        if (ytArtistAlbumsEndpoint == null && ytArtistSinglesEndpoint == null) {
            ytAllArtistAlbums = (ytArtistAlbums + ytArtistSingles).distinctBy { it.url }
            return
        }

        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistAlbums = true
        ytAllAlbumsLoadJob = viewModelScope.launch {
            try {
                val res = YouTubeHelper.getAllArtistAlbums(
                    initialAlbums = ytArtistAlbums,
                    initialSingles = ytArtistSingles,
                    albumsEndpoint = ytArtistAlbumsEndpoint,
                    singlesEndpoint = ytArtistSinglesEndpoint,
                    fallbackArtist = artist.name
                )
                res.onSuccess { list ->
                    ytAllArtistAlbums = list
                }.onFailure { err ->
                    ytAllArtistAlbums = (ytArtistAlbums + ytArtistSingles).distinctBy { it.url }
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ytAllArtistAlbums = (ytArtistAlbums + ytArtistSingles).distinctBy { it.url }
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingAllArtistAlbums = false
            }
        }
    }

    fun closeAllArtistAlbums() {
        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistAlbums = false
        ytViewingAllArtistAlbums = false
    }

    private fun openYouTubeAlbumFromUrl(url: String) {
        ytAlbumLoadJob?.cancel()
        val placeholder = YouTubeAlbumResult(
            title = "Cargando álbum...",
            artist = "YouTube Music",
            url = url,
            thumbnailUrl = null,
            trackCountText = "Cargando pistas..."
        )
        ytViewingAlbum = placeholder
        ytIsLoadingAlbumTracks = true
        ytAlbumTracks = emptyList()
        ytAlbumLoadJob = viewModelScope.launch {
            try {
                val res = YouTubeHelper.extractPlaylist(url, fallbackArtist = "YouTube Music")
                res.onSuccess { playlist ->
                    if (playlist.tracks.isEmpty()) {
                        ytViewingAlbum = null
                        val msg = "Álbum o playlist sin canciones"
                        ytSearchError = msg
                        showToast(msg)
                    } else {
                        ytViewingAlbum = placeholder.copy(
                            title = playlist.title.ifBlank { "Álbum / Playlist" },
                            artist = playlist.uploader.ifBlank { "YouTube Music" },
                            thumbnailUrl = playlist.bannerUrl ?: playlist.tracks.firstOrNull()?.thumbnailUrl,
                            trackCountText = "${playlist.tracks.size} canciones"
                        )
                        ytAlbumTracks = playlist.tracks
                    }
                }.onFailure { err ->
                    ytViewingAlbum = null
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    ytSearchError = msg
                    showToast(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ytViewingAlbum = null
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                ytSearchError = msg
                showToast(msg)
            } finally {
                ytIsLoadingAlbumTracks = false
            }
        }
    }

    fun openYouTubeAlbum(album: YouTubeAlbumResult) {
        ytAlbumLoadJob?.cancel()
        ytViewingAlbum = album
        ytIsLoadingAlbumTracks = true
        ytAlbumTracks = emptyList()
        ytAlbumLoadJob = viewModelScope.launch {
            try {
                val res = YouTubeHelper.extractPlaylist(album.url, fallbackArtist = album.artist)
                res.onSuccess { playlist ->
                    ytAlbumTracks = playlist.tracks
                    val countSuffix = if (playlist.tracks.isNotEmpty() && !album.trackCountText.contains("canci", ignoreCase = true)) {
                        "${album.trackCountText} • ${playlist.tracks.size} canciones"
                    } else if (playlist.tracks.isNotEmpty()) {
                        "${playlist.tracks.size} canciones"
                    } else {
                        album.trackCountText
                    }
                    ytViewingAlbum = album.copy(
                        title = playlist.title.takeIf { it.isNotBlank() && it != "Álbum" } ?: album.title,
                        artist = playlist.uploader.takeIf { it.isNotBlank() && it != "Varios" } ?: album.artist,
                        thumbnailUrl = album.thumbnailUrl ?: playlist.bannerUrl,
                        trackCountText = countSuffix
                    )
                }.onFailure { err ->
                    showToast(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                showToast(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingAlbumTracks = false
            }
        }
    }

    fun closeYouTubeAlbum() {
        ytAlbumLoadJob?.cancel()
        ytIsLoadingAlbumTracks = false
        ytViewingAlbum = null
    }

    fun seekTo(positionMs: Long) {
        currentPosition = positionMs
        val controller = mediaController ?: return

        if (controller.mediaItemCount == 0 && currentSong != null) {
            controller.setMediaItem(currentSong!!.toMediaItem(), positionMs)
            controller.prepare()
        } else {
            controller.seekTo(positionMs)
        }
    }

    fun toggleShuffle() {
        val newShuffle = !isShuffleEnabled
        isShuffleEnabled = newShuffle
        viewModelScope.launch { settingsDataStore.saveShuffleEnabled(newShuffle) }

        val controller = mediaController
        controller?.shuffleModeEnabled = false

        if (pendingYouTubeQueue.isNotEmpty()) {
            if (newShuffle) {
                pendingYouTubeQueue.shuffle()
                val curIdx = (controller?.currentMediaItemIndex ?: currentQueueIndex)
                    .coerceIn(0, (queueList.size - 1).coerceAtLeast(0))
                if (curIdx + 2 < queueList.size) {
                    val prefix = queueList.subList(0, curIdx + 1).toList()
                    val shuffledSuffix = queueList.subList(curIdx + 1, queueList.size).shuffled()
                    val updated = prefix + shuffledSuffix
                    queueList.clear()
                    queueList.addAll(updated)
                    controller?.let { applyReorderedQueueToController(it, updated, curIdx) }
                }
            }
            persistQueue()
            return
        }

        if (queueList.size <= 1) {
            return
        }

        if (newShuffle) {
            if (unshuffledQueue.isEmpty()) {
                unshuffledQueue = queueList.toList()
            }
            val curIdx = (controller?.currentMediaItemIndex ?: currentQueueIndex)
                .coerceIn(0, queueList.lastIndex)
            val activeSong = queueList[curIdx]
            val shuffledRest = queueList.filterIndexed { index, _ -> index != curIdx }.shuffled()
            val newQueue = listOf(activeSong) + shuffledRest

            queueList.clear()
            queueList.addAll(newQueue)
            currentQueueIndex = 0
            currentSong = activeSong

            controller?.let { applyReorderedQueueToController(it, newQueue, 0) }
            persistQueue()
        } else {
            if (unshuffledQueue.isNotEmpty()) {
                val curIdx = (controller?.currentMediaItemIndex ?: currentQueueIndex)
                    .coerceIn(0, queueList.lastIndex)
                val activeSong = queueList[curIdx]
                val restoredIdx = unshuffledQueue.indexOfFirst { it.id == activeSong.id && it.uri == activeSong.uri }
                    .let { if (it >= 0) it else unshuffledQueue.indexOfFirst { s -> s.isSameTrackAs(activeSong) } }

                if (restoredIdx >= 0) {
                    val restoredQueue = unshuffledQueue.toList()
                    queueList.clear()
                    queueList.addAll(restoredQueue)
                    currentQueueIndex = restoredIdx
                    currentSong = restoredQueue[restoredIdx]

                    controller?.let { applyReorderedQueueToController(it, restoredQueue, restoredIdx) }
                    persistQueue()
                }
            }
        }
    }

    fun toggleRepeat() {
        val newMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        repeatMode = newMode
        viewModelScope.launch { settingsDataStore.saveRepeatMode(newMode) }

        syncControllerRepeatMode()
    }

    // --- ACCIONES DSP (delegadas en DspAndEqController) ---

    fun applyCurrentDspToHardware() = dsp.applyCurrentDspToHardware()

    fun updateTransientMode(mode: Int) = dsp.updateTransientMode(mode)

    fun updateSpeed(newSpeed: Float) = dsp.updateSpeed(newSpeed)

    fun updatePitch(newPitch: Float) = dsp.updatePitch(newPitch)

    fun updateReverb(newReverb: Float) = dsp.updateReverb(newReverb)

    fun updateReverbAdvanced(
        wet: Float = reverbWet,
        roomSize: Float = reverbRoomSize,
        lowCutHz: Float = reverbLowCutHz,
        highCutHz: Float = reverbHighCutHz,
        preDelayMs: Float = reverbPreDelayMs
    ) = dsp.updateReverbAdvanced(
        wet = wet,
        roomSize = roomSize,
        lowCutHz = lowCutHz,
        highCutHz = highCutHz,
        preDelayMs = preDelayMs
    )

    fun applyReverbPreset(
        roomSize: Float,
        lowCutHz: Float,
        highCutHz: Float,
        preDelayMs: Float,
        wet: Float = reverbWet.takeIf { it > 0.05f } ?: 0.35f
    ) = dsp.applyReverbPreset(
        roomSize = roomSize,
        lowCutHz = lowCutHz,
        highCutHz = highCutHz,
        preDelayMs = preDelayMs,
        wet = wet
    )

    fun updateSpatialMode(mode: Int) = dsp.updateSpatialMode(mode)

    fun updateSpatialIntensity(intensity: Float) = dsp.updateSpatialIntensity(intensity)

    fun toggleVinylLinked() = dsp.toggleVinylLinked()

    fun toggleFormant() = dsp.toggleFormant()

    fun applyPreset(newSpeed: Float, newPitch: Float, newReverb: Float) =
        dsp.applyPreset(newSpeed, newPitch, newReverb)

    // --- ACCIONES LOOPER A-B ---

    fun setLoopA() {
        loopA = currentPosition
    }

    fun setLoopB() {
        loopB = currentPosition
        isLoopActive = (loopA != null && currentPosition > loopA!!)
        refreshTickerAndMetering()
    }

    fun toggleLoop() {
        isLoopActive = !isLoopActive
        refreshTickerAndMetering()
    }

    fun clearLoop() {
        loopA = null
        loopB = null
        isLoopActive = false
        refreshTickerAndMetering()
    }

    override fun onCleared() {
        super.onCleared()
        mediaController?.removeListener(playerListener)
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }

    // --- ACCIONES DEL TEMPORIZADOR DE APAGADO ---

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val totalSeconds = minutes * 60L
        sleepTimerRemainingSeconds = totalSeconds
        isSleepTimerAtEndOfSong = false
        SpatialToastManager.show("🌙 Apagado en $minutes minutos")

        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                sleepTimerRemainingSeconds = remaining

                // Fade-out suave en los últimos 10 segundos
                if (remaining <= 10L) {
                    val volumeFraction = (remaining.toFloat() / 10f).coerceIn(0f, 1f)
                    mediaController?.volume = volumeFraction
                }
            }

            if (isActive) {
                mediaController?.pause()
                mediaController?.volume = 1.0f // Restaura el volumen para la próxima reproducción
                cancelSleepTimer()
                SpatialToastManager.show("🌙 Música pausada por temporizador")
            }
        }
    }

    fun setSleepTimerEndOfSong() {
        cancelSleepTimer()
        isSleepTimerAtEndOfSong = true
        SpatialToastManager.show("🌙 Se apagará al terminar esta canción")
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerRemainingSeconds = null
        isSleepTimerAtEndOfSong = false
        mediaController?.volume = 1.0f
    }

    // --- ACCIONES DE FAVORITOS (delegadas en LibraryController) ---

    fun toggleFavorite(song: Song) = library.toggleFavorite(song)

    // --- ACCIONES DE CACHÉ DE YOUTUBE (delegadas en AppMaintenanceController) ---

    fun refreshCacheSize() = maintenance.refreshCacheSize()

    fun updateCacheMaxMb(mb: Int) = maintenance.updateCacheMaxMb(mb)

    fun clearYouTubeCache() = maintenance.clearYouTubeCache()

    fun clearAllOfflineDownloads() = library.clearAllOfflineDownloads()

    private fun observeRecentYouTubeSongs() {
        viewModelScope.launch {
            settingsDataStore.recentYouTubeSongsFlow.collectLatest { list ->
                recentYouTubeSongs.clear()
                recentYouTubeSongs.addAll(list)
            }
        }
    }

    fun recordRecentYouTubeSong(yt: YouTubeSearchResult) {
        viewModelScope.launch {
            settingsDataStore.addRecentYouTubeSong(yt)
        }
    }

    fun clearRecentYouTubeSongs() {
        viewModelScope.launch {
            settingsDataStore.clearRecentYouTubeSongs()
            recentYouTubeSongs.clear()
        }
    }

    // --- GESTIÓN DE PLAYLISTS LOCALES Y ÁLBUMES GUARDADOS (delegadas en LibraryController) ---

    fun createPlaylist(name: String) = library.createPlaylist(name)

    fun createPlaylistAndAddSong(name: String, song: Song) = library.createPlaylistAndAddSong(name, song)

    fun renamePlaylist(id: String, newName: String) = library.renamePlaylist(id, newName)

    fun removeFavoriteWithUndo(song: Song) = library.removeFavoriteWithUndo(song)

    fun deletePlaylist(id: String) = library.deletePlaylist(id)

    fun togglePinPlaylist(playlistId: String) = library.togglePinPlaylist(playlistId)

    fun sortPlaylist(playlistId: String, mode: PlaylistSortMode) = library.sortPlaylist(playlistId, mode)

    fun setPlaylistCustomArtwork(playlistId: String, sourceUri: Uri) =
        library.setPlaylistCustomArtwork(playlistId, sourceUri)

    fun clearPlaylistCustomArtwork(playlistId: String) = library.clearPlaylistCustomArtwork(playlistId)

    fun addSongsToPlaylist(playlistId: String, songs: List<Song>) =
        library.addSongsToPlaylist(playlistId, songs)

    fun createPlaylistAndAddSongs(name: String, songs: List<Song>) =
        library.createPlaylistAndAddSongs(name, songs)

    fun isAlbumSaved(url: String): Boolean = library.isAlbumSaved(url)

    fun toggleSaveAlbum(album: YouTubeAlbumResult, source: MusicSource) =
        library.toggleSaveAlbum(album, source)

    fun togglePinSavedAlbum(url: String) = library.togglePinSavedAlbum(url)

    fun removeSavedAlbum(url: String) = library.removeSavedAlbum(url)

    fun openSavedAlbum(saved: SavedAlbum) = library.openSavedAlbum(saved)

    fun addSongToPlaylist(playlistId: String, song: Song) = library.addSongToPlaylist(playlistId, song)

    fun removeSongFromPlaylist(playlistId: String, songId: Long) =
        library.removeSongFromPlaylist(playlistId, songId)

    fun movePlaylistSong(playlistId: String, fromIndex: Int, toIndex: Int) =
        library.movePlaylistSong(playlistId, fromIndex, toIndex)

    fun restorePlaylistOrder(
        playlistId: String,
        originalSongs: List<Song>,
        originalCustomOrderKeys: List<String> = emptyList()
    ) = library.restorePlaylistOrder(playlistId, originalSongs, originalCustomOrderKeys)

    fun downloadPlaylistOffline(playlistId: String) = library.downloadPlaylistOffline(playlistId)

    fun cancelPlaylistDownload(playlistId: String) = library.cancelPlaylistDownload(playlistId)

    fun removePlaylistOfflineDownload(playlistId: String) =
        library.removePlaylistOfflineDownload(playlistId)

    fun importYouTubePlaylist(url: String, onComplete: ((Boolean, String) -> Unit)? = null) =
        library.importYouTubePlaylist(url, onComplete)

    fun syncYouTubePlaylist(
        playlistId: String,
        overrideSourceUrl: String? = null,
        silent: Boolean = false,
        onComplete: ((Boolean, String) -> Unit)? = null
    ) = library.syncYouTubePlaylist(playlistId, overrideSourceUrl, silent, onComplete)
}