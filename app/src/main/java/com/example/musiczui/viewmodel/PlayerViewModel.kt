package com.example.musiczui.viewmodel

import android.app.Application
import android.content.ComponentName
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.common.PlaybackException
import com.example.musiczui.PlaybackService
import com.example.musiczui.SoundCloudClient
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.BackupManager
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.data.DspSettings
import com.example.musiczui.data.GitHubReleaseInfo
import com.example.musiczui.data.GitHubUpdater
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.data.OfflineDownloadManager
import com.example.musiczui.data.RouteDspProfile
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
import com.example.musiczui.model.playlistOrderKey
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
import com.example.musiczui.data.SettingsDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlinx.coroutines.Job
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsDataStore = SettingsDataStore(context)

    private val context get() = getApplication<Application>()

    // Controlador Media3 y token
    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private var activeToast: Toast? = null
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
    private var syncSpeedJob: Job? = null
    private var persistDspJob: Job? = null
    private var persistPlaylistsJob: Job? = null
    private var refreshCacheJob: Job? = null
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

    // Efectos DSP nativos (RubberBand / Freeverb)
    var speed by mutableFloatStateOf(1f)
        private set

    var pitchSemiTones by mutableFloatStateOf(0f)
        private set

    var reverbWet by mutableFloatStateOf(0f)
        private set

    var isVinylLinked by mutableStateOf(false)
        private set

    var isFormantPreserved by mutableStateOf(false)
        private set

    var transientMode by mutableIntStateOf(1) // 0: Crisp (Short Window), 1: Balanced, 2: Smooth
        private set

    var reverbRoomSize by mutableFloatStateOf(0.55f)
        private set

    var reverbLowCutHz by mutableFloatStateOf(150f)
        private set

    var reverbHighCutHz by mutableFloatStateOf(6500f)
        private set

    var reverbPreDelayMs by mutableFloatStateOf(18f)
        private set

    var spatialMode by mutableIntStateOf(0) // 0: Off, 1: Estudio, 2: Sala 3D, 3: HRTF, 4: 8D Orbital
        private set

    var spatialIntensity by mutableFloatStateOf(0.65f)
        private set

    var normalizationEnabled by mutableStateOf(true)
        private set

    var crossfadeSeconds by mutableIntStateOf(0)
        private set

    var autoRouteProfilesEnabled by mutableStateOf(false)
        private set

    var currentOutputRoute by mutableStateOf(PlaybackService.outputRouteFlow.value)
        private set

    val customDspPresets = mutableStateListOf<CustomDspPreset>()

    private var hasInitializedOutputRoute = false

    private var isUiForeground: Boolean = true
    private val tickerActiveFlow = MutableStateFlow(false)

    // Bucles A-B
    var loopA by mutableStateOf<Long?>(null)
        private set

    var loopB by mutableStateOf<Long?>(null)
        private set

    var isLoopActive by mutableStateOf(false)
        private set

    // Caché de color de carátulas (primario + secundario para degradados espaciales)
    val paletteCache = mutableStateMapOf<Long, Color>()
    val secondaryPaletteCache = mutableStateMapOf<Long, Color>()

    // --- ESTADO PERSISTENTE DE NAVEGACIÓN, TEMA Y BÚSQUEDA ---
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

    var liveAudioLevel by mutableFloatStateOf(0f)
        private set

    var selectedPlaylistId by mutableStateOf<String?>(null)
        private set

    var playbackOrigin by mutableStateOf<PlaybackOrigin?>(settingsDataStore.getSavedPlaybackOriginSync())
        private set

    val playlistPendingNewCounts = mutableStateMapOf<String, Int>()
    private val playlistLastNewCheckMs = HashMap<String, Long>()
    private val playlistCheckJobs = HashMap<String, Job>()

    private data class YtSearchSnapshot(
        val query: String,
        val artist: YouTubeArtistResult?,
        val results: List<YouTubeSearchResult>
    )

    // Estado persistente de la pestaña YouTube (sobrevive cambios de tab y segundo plano)
    var ytQuery by mutableStateOf(settingsDataStore.getSavedYtQuerySync())
        private set
    private var lastCompletedYtQuery: String = ytQuery
    private val ytSearchHistoryStack = mutableStateListOf<YtSearchSnapshot>()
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
    private val scSearchHistoryStack = mutableStateListOf<YtSearchSnapshot>()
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

    private var scArtistLoadJob: Job? = null
    private var scAlbumLoadJob: Job? = null
    private var scAllSongsLoadJob: Job? = null
    private var scAllAlbumsLoadJob: Job? = null
    private var scHomeFeedJob: Job? = null

    // --- ESTADOS DEL ECUALIZADOR NATIVO ---
    var isEqEnabled by mutableStateOf(false)
        private set

    var eqBandFrequencies = mutableStateListOf<Int>() // Frecuencias en Hz (ej: 60, 230, 910, 3600, 14000)
    var eqBandLevels = mutableStateListOf<Int>()      // Niveles en mB (-1500 a 1500)
    var eqMinLevel by mutableIntStateOf(-1500)
    var eqMaxLevel by mutableIntStateOf(1500)

    var bassBoostStrength by mutableFloatStateOf(0f)  // 0.0 a 1.0 (0% a 100%)
        private set

    var eqPresets = mutableStateListOf<String>()
        private set

    var preAmpGainDb by mutableFloatStateOf(0f)
        private set

    // --- FAVORITOS REACTIVOS ---
    val favoriteSongs = mutableStateListOf<Song>()
    var isCurrentSongFavorite by mutableStateOf(false)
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

    var downloadState by mutableStateOf(PlaylistDownloadState())
        private set

    // --- RECIENTES DE YOUTUBE ---
    val recentYouTubeSongs = mutableStateListOf<YouTubeSearchResult>()

    // --- PLAYLISTS LOCALES Y ÁLBUMES GUARDADOS ---
    val playlists = mutableStateListOf<Playlist>()
    val savedAlbums = mutableStateListOf<SavedAlbum>().apply {
        addAll(settingsDataStore.getSavedAlbumsSync())
    }
    var syncingPlaylistIds by mutableStateOf<Set<String>>(emptySet())
        private set

    private var lastSavedTickerSec = 0L

    private fun showToast(message: String) {
        activeToast?.cancel()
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
                    recordAffinityForSong(prevSong, deltaScore = 2.5)
                } else if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && prevPositionMs in 1_000L..25_000L) {
                    recordAffinityForSong(prevSong, deltaScore = -1.5, isSkip = true)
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
                isCurrentSongFavorite = favoriteSongs.any { it.isSameTrackAs(resolvedSong) }
                clearLoop()
                if (!stopForSleepTimer) {
                    recordAffinityForSong(resolvedSong, deltaScore = 1.0, isPlay = true)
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
        loadSavedDspSettings()
        connectMediaController()
        startProgressTicker()
        observeFavorites()
        observePlaylists()
        observeRecentYouTubeSongs()
        observeCacheSettings()
        observeOfflineDownloads()
        restoreLastSession()
        refreshCacheSize()
        viewModelScope.launch {
            delay(500L)
            syncEqualizerFromHardware()
        }
    }

    private fun loadSavedDspSettings() {
        viewModelScope.launch {
            val saved = settingsDataStore.dspSettingsFlow.first()
            speed = saved.speed
            pitchSemiTones = saved.pitchSemiTones
            reverbWet = saved.reverbWet
            isVinylLinked = saved.isVinylLinked
            isFormantPreserved = saved.isFormantPreserved
            transientMode = saved.transientMode
            reverbRoomSize = saved.reverbRoomSize
            reverbLowCutHz = saved.reverbLowCutHz
            reverbHighCutHz = saved.reverbHighCutHz
            reverbPreDelayMs = saved.reverbPreDelayMs
            spatialMode = saved.spatialMode
            spatialIntensity = saved.spatialIntensity
            normalizationEnabled = saved.normalizationEnabled

            val savedPreamp = settingsDataStore.preAmpGainFlow.first()
            preAmpGainDb = savedPreamp

            crossfadeSeconds = settingsDataStore.crossfadeSecondsFlow.first()
            PlaybackService.setCrossfadeSeconds(crossfadeSeconds)

            autoRouteProfilesEnabled = settingsDataStore.autoRouteProfilesFlow.first()
            customDspPresets.clear()
            customDspPresets.addAll(settingsDataStore.getCustomDspPresetsSync())

            PlaybackService.isAbLoopActiveProvider = { isLoopActive && loopA != null && loopB != null }
            applyCurrentDspToHardware()
            PlaybackService.preAmpProcessor?.setGain(savedPreamp)
            PlaybackService.preAmpProcessor?.setNormalizationEnabled(normalizationEnabled)

            val savedShuffle = settingsDataStore.shuffleEnabledFlow.first()
            val savedRepeat = settingsDataStore.repeatModeFlow.first()
            isShuffleEnabled = savedShuffle
            repeatMode = savedRepeat
            mediaController?.let { controller ->
                syncControllerRepeatMode(controller)
            }

            viewModelScope.launch {
                PlaybackService.outputRouteFlow.collect { newRoute ->
                    val prevRoute = currentOutputRoute
                    if (!hasInitializedOutputRoute) {
                        hasInitializedOutputRoute = true
                        currentOutputRoute = newRoute
                        return@collect
                    }
                    if (newRoute == prevRoute) return@collect
                    if (autoRouteProfilesEnabled) {
                        settingsDataStore.saveRouteProfileSync(prevRoute, buildCurrentRouteProfile())
                        currentOutputRoute = newRoute
                        val targetProfile = settingsDataStore.getRouteProfileSync(newRoute)
                        if (targetProfile != null) {
                            applyRouteProfile(targetProfile)
                            showToast("Perfil DSP cambiado a ${newRoute.label}")
                        } else {
                            settingsDataStore.saveRouteProfileSync(newRoute, buildCurrentRouteProfile())
                            showToast("Perfil ${newRoute.label} inicializado")
                        }
                    } else {
                        currentOutputRoute = newRoute
                    }
                }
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

    private fun persistDspSettings() {
        persistDspJob?.cancel()
        persistDspJob = viewModelScope.launch {
            delay(250L)
            settingsDataStore.saveDspSettings(
                speed = speed,
                pitch = pitchSemiTones,
                reverb = reverbWet,
                vinyl = isVinylLinked,
                formant = isFormantPreserved,
                transientMode = transientMode,
                reverbRoomSize = reverbRoomSize,
                reverbLowCutHz = reverbLowCutHz,
                reverbHighCutHz = reverbHighCutHz,
                reverbPreDelayMs = reverbPreDelayMs,
                spatialMode = spatialMode,
                spatialIntensity = spatialIntensity,
                normalizationEnabled = normalizationEnabled
            )
            if (autoRouteProfilesEnabled) {
                settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            }
        }
    }

    private fun buildCurrentDspSettings(): DspSettings = DspSettings(
        speed = speed,
        pitchSemiTones = pitchSemiTones,
        reverbWet = reverbWet,
        isVinylLinked = isVinylLinked,
        isFormantPreserved = isFormantPreserved,
        transientMode = transientMode,
        reverbRoomSize = reverbRoomSize,
        reverbLowCutHz = reverbLowCutHz,
        reverbHighCutHz = reverbHighCutHz,
        reverbPreDelayMs = reverbPreDelayMs,
        spatialMode = spatialMode,
        spatialIntensity = spatialIntensity,
        normalizationEnabled = normalizationEnabled
    )

    private fun buildCurrentRouteProfile(): RouteDspProfile = RouteDspProfile(
        dsp = buildCurrentDspSettings(),
        preAmpGainDb = preAmpGainDb,
        eqEnabled = isEqEnabled,
        eqBands = eqBandLevels.toList(),
        bassBoost = bassBoostStrength
    )

    private fun applyDspSnapshot(dsp: DspSettings, newPreAmpGainDb: Float) {
        speed = dsp.speed
        pitchSemiTones = dsp.pitchSemiTones
        reverbWet = dsp.reverbWet
        isVinylLinked = dsp.isVinylLinked
        isFormantPreserved = dsp.isFormantPreserved
        transientMode = dsp.transientMode
        reverbRoomSize = dsp.reverbRoomSize
        reverbLowCutHz = dsp.reverbLowCutHz
        reverbHighCutHz = dsp.reverbHighCutHz
        reverbPreDelayMs = dsp.reverbPreDelayMs
        spatialMode = dsp.spatialMode
        spatialIntensity = dsp.spatialIntensity
        normalizationEnabled = dsp.normalizationEnabled
        preAmpGainDb = newPreAmpGainDb
        applyCurrentDspToHardware()
        viewModelScope.launch {
            settingsDataStore.savePreAmpGain(newPreAmpGainDb)
        }
    }

    private fun applyRouteProfile(profile: RouteDspProfile) {
        applyDspSnapshot(profile.dsp, profile.preAmpGainDb)
        isEqEnabled = profile.eqEnabled
        bassBoostStrength = profile.bassBoost
        try {
            val eq = PlaybackService.equalizer
            if (eq != null && profile.eqBands.size == eq.numberOfBands.toInt()) {
                eqBandLevels.clear()
                for (i in profile.eqBands.indices) {
                    val lvl = profile.eqBands[i]
                    eqBandLevels.add(lvl)
                    eq.setBandLevel(i.toShort(), lvl.toShort())
                }
            }
            eq?.enabled = profile.eqEnabled
            PlaybackService.bassBoost?.apply {
                setStrength((profile.bassBoost * 1000f).toInt().coerceIn(0, 1000).toShort())
                enabled = profile.eqEnabled && profile.bassBoost > 0f
            }
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al aplicar perfil EQ de salida", e)
        }
        persistEqSettings()
        persistDspSettings()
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
        isCurrentSongFavorite = currentSong?.let { song -> favoriteSongs.any { it.isSameTrackAs(song) } } ?: false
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

    private fun observeFavorites() {
        viewModelScope.launch {
            settingsDataStore.favoritesFlow.collectLatest { list ->
                favoriteSongs.clear()
                favoriteSongs.addAll(list)
                currentSong?.let { current ->
                    isCurrentSongFavorite = list.any { it.isSameTrackAs(current) }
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

                currentSong?.let { song ->
                    isCurrentSongFavorite = favoriteSongs.any { it.isSameTrackAs(song) }
                }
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
                isCurrentSongFavorite = favoriteSongs.any { it.isSameTrackAs(restoredSong) }
            }

            // Precarga en ExoPlayer si el MediaController ya conectó
            loadWaveformForSong(currentSong)
            prepareRestoredTrackInPlayer()
        }
    }

    fun updatePreAmpGain(newGainDb: Float) {
        preAmpGainDb = newGainDb
        PlaybackService.preAmpProcessor?.setGain(newGainDb)
        viewModelScope.launch {
            settingsDataStore.savePreAmpGain(newGainDb)
            if (autoRouteProfilesEnabled) {
                settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            }
        }
    }

    fun toggleNormalization() {
        normalizationEnabled = !normalizationEnabled
        PlaybackService.preAmpProcessor?.setNormalizationEnabled(normalizationEnabled)
        persistDspSettings()
    }

    fun updateCrossfadeSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(0, 8)
        crossfadeSeconds = clamped
        PlaybackService.setCrossfadeSeconds(clamped)
        viewModelScope.launch {
            settingsDataStore.saveCrossfadeSeconds(clamped)
        }
    }

    fun toggleAutoRouteProfiles() {
        val next = !autoRouteProfilesEnabled
        autoRouteProfilesEnabled = next
        if (next) {
            settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            showToast("Perfil automático activo para ${currentOutputRoute.label}")
        }
        viewModelScope.launch {
            settingsDataStore.saveAutoRouteProfiles(next)
        }
    }

    fun saveCustomDspPreset(rawName: String) {
        val name = rawName.trim().take(28)
        if (name.isBlank()) return
        val preset = CustomDspPreset(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            dsp = buildCurrentDspSettings(),
            preAmpGainDb = preAmpGainDb
        )
        customDspPresets.add(0, preset)
        while (customDspPresets.size > 16) {
            customDspPresets.removeAt(customDspPresets.lastIndex)
        }
        settingsDataStore.saveCustomDspPresetsSync(customDspPresets.toList())
        showToast("Preset \"$name\" guardado")
    }

    fun applyCustomDspPreset(preset: CustomDspPreset) {
        applyDspSnapshot(preset.dsp, preset.preAmpGainDb)
        persistDspSettings()
        showToast("Preset \"${preset.name}\" aplicado")
    }

    fun deleteCustomDspPreset(presetId: String) {
        customDspPresets.removeAll { it.id == presetId }
        settingsDataStore.saveCustomDspPresetsSync(customDspPresets.toList())
    }

    fun syncEqualizerFromHardware() {
        val eq = PlaybackService.equalizer ?: return
        val bb = PlaybackService.bassBoost

        viewModelScope.launch {
            try {
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                if (range.size >= 2) {
                    eqMinLevel = range[0].toInt()
                    eqMaxLevel = range[1].toInt()
                }

                // Carga frecuencias si aún no están inicializadas
                if (eqBandFrequencies.isEmpty()) {
                    for (i in 0 until numBands) {
                        eqBandFrequencies.add(eq.getCenterFreq(i.toShort()) / 1000)
                        eqBandLevels.add(eq.getBandLevel(i.toShort()).toInt())
                    }

                    // Presets nativos (Rock, Pop, Jazz, etc.)
                    val presetCount = eq.numberOfPresets.toInt()
                    eqPresets.clear()
                    for (p in 0 until presetCount) {
                        eqPresets.add(eq.getPresetName(p.toShort()))
                    }
                }

                // Carga valores guardados en DataStore si existen
                val savedEnabled = settingsDataStore.eqEnabledFlow.first()
                val savedBands = settingsDataStore.eqBandsFlow.first()
                val savedBass = settingsDataStore.bassBoostFlow.first()

                isEqEnabled = savedEnabled
                eq.enabled = savedEnabled

                if (savedBands.size == numBands) {
                    for (i in 0 until numBands) {
                        eqBandLevels[i] = savedBands[i]
                        eq.setBandLevel(i.toShort(), savedBands[i].toShort())
                    }
                }

                bassBoostStrength = savedBass
                bb?.enabled = savedEnabled && savedBass > 0f
                bb?.setStrength((savedBass * 1000f).toInt().coerceIn(0, 1000).toShort())
            } catch (e: Exception) {
                Log.e("Musiczui", "Error sincronizando Equalizer nativo", e)
            }
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        isEqEnabled = enabled
        try {
            PlaybackService.equalizer?.enabled = enabled
            PlaybackService.bassBoost?.enabled = enabled && bassBoostStrength > 0f
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al alternar Equalizer/BassBoost nativo", e)
        }
        persistEqSettings()
    }

    fun setBandLevel(bandIndex: Int, level: Int) {
        if (bandIndex in eqBandLevels.indices) {
            eqBandLevels[bandIndex] = level
            try {
                PlaybackService.equalizer?.setBandLevel(bandIndex.toShort(), level.toShort())
            } catch (e: Exception) {
                Log.w("Musiczui", "Fallo al ajustar banda $bandIndex del Equalizer", e)
            }
            persistEqSettings()
        }
    }

    fun setBassBoost(strength: Float) {
        bassBoostStrength = strength
        try {
            PlaybackService.bassBoost?.apply {
                enabled = isEqEnabled && strength > 0f
                setStrength((strength * 1000f).toInt().coerceIn(0, 1000).toShort())
            }
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al ajustar BassBoost nativo", e)
        }
        persistEqSettings()
    }

    fun applyEqPreset(presetIndex: Int) {
        val eq = PlaybackService.equalizer ?: return
        try {
            if (presetIndex in 0 until eq.numberOfPresets.toInt()) {
                eq.usePreset(presetIndex.toShort())
                for (i in 0 until eq.numberOfBands.toInt()) {
                    if (i in eqBandLevels.indices) {
                        eqBandLevels[i] = eq.getBandLevel(i.toShort()).toInt()
                    }
                }
                persistEqSettings()
            }
        } catch (e: Exception) {
            Log.w("Musiczui", "Fallo al aplicar preset $presetIndex del Equalizer", e)
        }
    }

    private fun persistEqSettings() {
        viewModelScope.launch {
            settingsDataStore.saveEqSettings(
                enabled = isEqEnabled,
                bands = eqBandLevels.toList(),
                bassBoost = bassBoostStrength
            )
            if (autoRouteProfilesEnabled) {
                settingsDataStore.saveRouteProfileSync(currentOutputRoute, buildCurrentRouteProfile())
            }
        }
    }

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
        isCurrentSongFavorite = favoriteSongs.any { it.isSameTrackAs(selectedSong) }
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

    fun updateSelectedTab(index: Int) {
        val clamped = index.coerceIn(0, 3)
        selectedTab = clamped
        settingsDataStore.saveSelectedTabSync(clamped)
    }

    fun updatePlayerSheetOpen(open: Boolean) {
        isPlayerSheetOpen = open
        settingsDataStore.savePlayerSheetOpenSync(open)
        refreshTickerAndMetering()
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

    fun updateSelectedPlaylistId(id: String?) {
        selectedPlaylistId = id
    }

    fun updateYtQuery(newQuery: String) {
        ytQuery = newQuery
        if (ytSearchError != null) ytSearchError = null
        settingsDataStore.saveYtQueryOnlySync(newQuery)
    }

    fun dismissYtSearchError() {
        ytSearchError = null
    }

    private fun extractCleanSeedArtist(raw: String): String? {
        val cleaned = raw
            .replace(Regex("(?i)\\s*-\\s*topic$"), "")
            .replace(Regex("(?i)\\s*vevo$"), "")
            .split(Regex("""\s*(?:,|&|\by\b|\band\b|\bfeat\.?\b|\bft\.?\b)\s*"""))
            .firstOrNull()
            ?.trim()
            .orEmpty()
        if (cleaned.length < 2) return null
        val lower = cleaned.lowercase()
        if (lower in setOf("varios", "desconocido", "unknown", "artista", "youtube music", "youtube", "audio de youtube")) {
            return null
        }
        return cleaned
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
                    YtSearchSnapshot(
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

    private fun resolveSongSource(song: Song): MusicSource = when {
        NetworkClient.isSoundCloudUrl(song.sourceUrl) -> MusicSource.SOUNDCLOUD
        !song.sourceUrl.isNullOrBlank() -> MusicSource.YOUTUBE
        else -> MusicSource.LOCAL
    }

    fun recordGlobalHistory(song: Song) {
        val source = resolveSongSource(song)
        viewModelScope.launch(Dispatchers.IO) {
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
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = settingsDataStore.getListeningStatsSync()
            withContext(Dispatchers.Main) {
                listeningStats = loaded
            }
        }
    }

    fun resetListeningStats() {
        settingsDataStore.clearListeningStatsSync()
        listeningStats = ListeningStats()
        showToast("Estadísticas reiniciadas")
    }

    fun exportBackupToUri(uri: android.net.Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = runCatching {
                val json = BackupManager.exportJson(
                    settingsDataStore = settingsDataStore,
                    playlists = playlists.toList(),
                    favorites = favoriteSongs.toList(),
                    dspSettings = buildCurrentDspSettings(),
                    preAmpGainDb = preAmpGainDb,
                    crossfadeSeconds = crossfadeSeconds,
                    autoRouteProfilesEnabled = autoRouteProfilesEnabled,
                    eqEnabled = isEqEnabled,
                    eqBands = eqBandLevels.toList(),
                    bassBoost = bassBoostStrength
                )
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("No se pudo abrir el archivo de destino")
            }
            withContext(Dispatchers.Main) {
                res.onSuccess {
                    showToast("Backup JSON exportado correctamente")
                }.onFailure { err ->
                    showToast("Error exportando backup: ${err.message ?: "desconocido"}")
                }
            }
        }
    }

    fun importBackupFromUri(uri: android.net.Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val raw = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: throw IllegalStateException("No se pudo leer el archivo")
            }.getOrElse { err ->
                withContext(Dispatchers.Main) {
                    showToast("Error leyendo backup: ${err.message ?: "desconocido"}")
                }
                return@launch
            }
            val parsed = BackupManager.parseBackup(raw).getOrElse {
                withContext(Dispatchers.Main) {
                    showToast("El archivo no es un backup válido de Musiczui")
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
                // Fusionar playlists sin perder las existentes
                val existingIds = playlists.map { it.id }.toHashSet()
                var mergedPlaylists = 0
                for (bp in parsed.playlists) {
                    if (bp.id !in existingIds) {
                        playlists.add(bp)
                        existingIds.add(bp.id)
                        mergedPlaylists++
                    }
                }
                if (mergedPlaylists > 0) persistPlaylistsSnapshot()

                // Fusionar álbumes guardados sin duplicar
                val existingAlbumUrls = savedAlbums.map { it.url }.toHashSet()
                var mergedAlbums = 0
                for (sa in parsed.savedAlbums) {
                    if (existingAlbumUrls.add(sa.url)) {
                        savedAlbums.add(sa)
                        mergedAlbums++
                    }
                }
                if (mergedAlbums > 0) persistSavedAlbums()

                // Fusionar favoritos sin duplicar
                val favKeys = favoriteSongs.map { "${it.id}|${it.sourceUrl.orEmpty()}" }.toHashSet()
                var mergedFavs = 0
                for (fs in parsed.favorites) {
                    if (favKeys.add("${fs.id}|${fs.sourceUrl.orEmpty()}")) {
                        favoriteSongs.add(fs)
                        mergedFavs++
                    }
                }
                if (mergedFavs > 0) {
                    val snapshot = favoriteSongs.toList()
                    viewModelScope.launch { settingsDataStore.saveFavorites(snapshot) }
                }

                // Fusionar presets personalizados
                val presetIds = customDspPresets.map { it.id }.toHashSet()
                var mergedPresets = 0
                for (cp in parsed.customPresets) {
                    if (cp.id !in presetIds) {
                        customDspPresets.add(cp)
                        presetIds.add(cp.id)
                        mergedPresets++
                    }
                }
                if (mergedPresets > 0) {
                    settingsDataStore.saveCustomDspPresetsSync(customDspPresets.toList())
                }

                parsed.dsp?.let { dsp ->
                    applyDspSnapshot(dsp, parsed.preAmpGainDb ?: preAmpGainDb)
                    persistDspSettings()
                }
                parsed.crossfadeSeconds?.let { updateCrossfadeSeconds(it) }
                parsed.autoRouteProfilesEnabled?.let { enabled ->
                    autoRouteProfilesEnabled = enabled
                    viewModelScope.launch { settingsDataStore.saveAutoRouteProfiles(enabled) }
                }
                if (parsed.eqEnabled != null && parsed.eqBands != null && parsed.bassBoost != null) {
                    isEqEnabled = parsed.eqEnabled
                    bassBoostStrength = parsed.bassBoost
                    if (parsed.eqBands.size == eqBandLevels.size && parsed.eqBands.isNotEmpty()) {
                        eqBandLevels.clear()
                        eqBandLevels.addAll(parsed.eqBands)
                    }
                    persistEqSettings()
                }

                globalHistory.clear()
                globalHistory.addAll(updatedHistory)
                listeningStats = updatedStats

                showToast("Backup restaurado: +$mergedPlaylists playlists, +$mergedFavs favoritos, +$mergedPresets presets")
            }
        }
    }

    fun checkForGitHubUpdate() {
        if (!YouTubeHelper.isYouTubeSupported) return
        if (isCheckingUpdate) return
        isCheckingUpdate = true
        updateError = null
        latestRelease = null
        viewModelScope.launch {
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
        viewModelScope.launch {
            val res = GitHubUpdater.downloadApk(context, dlUrl) { progress ->
                updateDownloadProgress = progress
            }
            isDownloadingUpdate = false
            res.onSuccess { file ->
                val launched = runCatching { GitHubUpdater.launchApkInstall(context, file) }.getOrNull()
                when (launched) {
                    true -> showToast("Abriendo instalador de actualización...")
                    false -> showToast("Activa 'Instalar apps desconocidas' para completar la actualización")
                    null -> showToast("Descargado en caché, pero no se pudo abrir el instalador")
                }
            }.onFailure { err ->
                showToast("Error descargando actualización: ${err.message ?: "desconocido"}")
            }
        }
    }

    fun openReleasePage(url: String) {
        runCatching { GitHubUpdater.openReleasePage(context, url) }
    }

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

    private fun recordAffinityForSong(
        song: Song,
        deltaScore: Double,
        isPlay: Boolean = false,
        isSkip: Boolean = false
    ) {
        if (NetworkClient.isSoundCloudUrl(song.sourceUrl)) {
            settingsDataStore.recordSoundCloudAffinitySignal(
                artistRaw = song.artist,
                trackUrl = song.sourceUrl,
                trackTitle = song.title,
                deltaScore = deltaScore,
                isPlay = isPlay,
                isSkip = isSkip
            )
        } else {
            settingsDataStore.recordAffinitySignal(
                artistRaw = song.artist,
                videoId = YouTubeHelper.extractVideoId(song.sourceUrl),
                trackTitle = song.title,
                deltaScore = deltaScore,
                isPlay = isPlay,
                isSkip = isSkip
            )
        }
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
                    YtSearchSnapshot(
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

    fun checkLinkedPlaylistForNewTracks(playlistId: String, force: Boolean = false) {
        val target = playlists.firstOrNull { it.id == playlistId } ?: return
        val sourceUrl = target.sourceUrl?.takeIf { it.isNotBlank() } ?: return
        if (!YouTubeHelper.isYouTubeSupported || !YouTubeHelper.isNetworkAvailable(context)) return
        if (syncingPlaylistIds.contains(playlistId)) return

        val now = System.currentTimeMillis()
        val lastCheck = playlistLastNewCheckMs[playlistId] ?: 0L
        if (!force && (now - lastCheck) < 30L * 60L * 1000L) return
        if (playlistCheckJobs[playlistId]?.isActive == true) return

        playlistLastNewCheckMs[playlistId] = now
        playlistCheckJobs[playlistId] = viewModelScope.launch {
            try {
                val cleanUrl = normalizePlaylistUrl(sourceUrl)
                val isSoundCloud = NetworkClient.isSoundCloudUrl(cleanUrl)
                val res = if (isSoundCloud) {
                    SoundCloudClient.extractPlaylistOrLikes(cleanUrl)
                } else {
                    YouTubeHelper.extractPlaylist(cleanUrl)
                }
                res.onSuccess { remotePlaylist ->
                    val current = playlists.firstOrNull { it.id == playlistId } ?: return@onSuccess
                    val existingVideoIds = current.songs
                        .mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }
                        .toHashSet()
                    val existingCacheKeys = current.songs
                        .mapNotNull { NetworkClient.buildCacheKey(it.sourceUrl) }
                        .toHashSet()
                    val existingUrls = current.songs.mapNotNull { it.sourceUrl }.toHashSet()
                    val existingIds = current.songs.map { it.id }.toHashSet()
                    val dismissed = current.dismissedVideoIds
                    val dismissedCanonical = dismissed
                        .filter { NetworkClient.isSoundCloudUrl(it) }
                        .map { NetworkClient.canonicalizeSoundCloudUrl(it) }
                        .toHashSet()

                    val seenNewKeys = HashSet<String>()
                    for (track in remotePlaylist.tracks) {
                        val vid = if (isSoundCloud) null else YouTubeHelper.extractVideoId(track.url)
                        val cKey = NetworkClient.buildCacheKey(track.url)
                        val dedupKey = if (isSoundCloud) (cKey ?: track.url) else (vid ?: track.url)
                        val songId = YouTubeHelper.buildStableSongId(track.url)
                        val alreadyExists = (vid != null && vid in existingVideoIds) ||
                            (cKey != null && cKey in existingCacheKeys) ||
                            track.url in existingUrls ||
                            songId in existingIds ||
                            track.url.hashCode().toLong() in existingIds
                        val isDismissed = (vid != null && vid in dismissed) ||
                            track.url in dismissed ||
                            (isSoundCloud && NetworkClient.canonicalizeSoundCloudUrl(track.url) in dismissedCanonical)
                        if (!alreadyExists && !isDismissed) {
                            seenNewKeys.add(dedupKey)
                        }
                    }
                    val count = seenNewKeys.size
                    if (count > 0) {
                        playlistPendingNewCounts[playlistId] = count
                    } else {
                        playlistPendingNewCounts.remove(playlistId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Verificación discreta: nunca molesta con toast si falla en segundo plano
            }
        }
    }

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

    // --- ACCIONES DSP ---

    private fun syncPlaybackSpeedToAudioEngine(
        targetSpeed: Float,
        immediateControllerSync: Boolean = false
    ) {
        val clamped = targetSpeed.coerceIn(0.25f, 4.0f)
        // Aplica el tempo directo en RubberBand junto al pitch para cambios instantáneos y sin pausas
        PlaybackService.rubberBandProcessor?.setTempo(clamped)
        val controller = mediaController ?: return
        syncSpeedJob?.cancel()
        if (abs(controller.playbackParameters.speed - clamped) <= 0.001f) {
            return
        }
        if (immediateControllerSync) {
            controller.setPlaybackSpeed(clamped)
        } else {
            syncSpeedJob = viewModelScope.launch {
                delay(90L)
                mediaController?.let { live ->
                    val latest = speed.coerceIn(0.25f, 4.0f)
                    if (abs(live.playbackParameters.speed - latest) > 0.001f) {
                        live.setPlaybackSpeed(latest)
                    }
                }
            }
        }
    }

    fun applyCurrentDspToHardware() {
        PlaybackService.rubberBandProcessor?.let { dsp ->
            dsp.setVinylLinked(isVinylLinked)
            dsp.setPitchSemiTones(pitchSemiTones)
            dsp.setFormantPreserved(isFormantPreserved)
            dsp.setTransientMode(transientMode)
            dsp.updateReverbAdvanced(
                roomSize = reverbRoomSize,
                damp = 0.25f,
                wet = reverbWet,
                lowCutHz = reverbLowCutHz,
                highCutHz = reverbHighCutHz,
                preDelayMs = reverbPreDelayMs
            )
            dsp.updateSpatial3D(spatialMode, spatialIntensity)
        }
        syncPlaybackSpeedToAudioEngine(speed, immediateControllerSync = true)
        PlaybackService.preAmpProcessor?.apply {
            setGain(preAmpGainDb)
            setNormalizationEnabled(normalizationEnabled)
        }
    }

    fun updateTransientMode(mode: Int) {
        transientMode = mode
        PlaybackService.rubberBandProcessor?.setTransientMode(mode)
        persistDspSettings()
    }
    fun updateSpeed(newSpeed: Float) {
        speed = newSpeed
        if (isVinylLinked) {
            pitchSemiTones = (12.0 * log2(newSpeed.toDouble())).toFloat()
            PlaybackService.rubberBandProcessor?.setPitchSemiTones(pitchSemiTones)
        }
        syncPlaybackSpeedToAudioEngine(newSpeed)
        persistDspSettings()
    }

    fun updatePitch(newPitch: Float) {
        pitchSemiTones = newPitch
        if (isVinylLinked) {
            speed = (2.0.pow(newPitch.toDouble() / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            syncPlaybackSpeedToAudioEngine(speed)
        }
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        persistDspSettings()
    }

    fun updateReverb(newReverb: Float) {
        updateReverbAdvanced(
            wet = newReverb,
            roomSize = reverbRoomSize,
            lowCutHz = reverbLowCutHz,
            highCutHz = reverbHighCutHz,
            preDelayMs = reverbPreDelayMs
        )
    }

    fun updateReverbAdvanced(
        wet: Float = reverbWet,
        roomSize: Float = reverbRoomSize,
        lowCutHz: Float = reverbLowCutHz,
        highCutHz: Float = reverbHighCutHz,
        preDelayMs: Float = reverbPreDelayMs
    ) {
        reverbWet = wet.coerceIn(0f, 1f)
        reverbRoomSize = roomSize.coerceIn(0.15f, 0.92f)
        reverbLowCutHz = lowCutHz.coerceIn(20f, 500f)
        reverbHighCutHz = highCutHz.coerceIn(1500f, 16000f)
        reverbPreDelayMs = preDelayMs.coerceIn(0f, 80f)
        PlaybackService.rubberBandProcessor?.updateReverbAdvanced(
            roomSize = reverbRoomSize,
            damp = 0.25f,
            wet = reverbWet,
            lowCutHz = reverbLowCutHz,
            highCutHz = reverbHighCutHz,
            preDelayMs = reverbPreDelayMs
        )
        persistDspSettings()
    }

    fun applyReverbPreset(
        roomSize: Float,
        lowCutHz: Float,
        highCutHz: Float,
        preDelayMs: Float,
        wet: Float = reverbWet.takeIf { it > 0.05f } ?: 0.35f
    ) {
        updateReverbAdvanced(
            wet = wet,
            roomSize = roomSize,
            lowCutHz = lowCutHz,
            highCutHz = highCutHz,
            preDelayMs = preDelayMs
        )
    }

    fun updateSpatialMode(mode: Int) {
        spatialMode = mode.coerceIn(0, 4)
        PlaybackService.rubberBandProcessor?.updateSpatial3D(spatialMode, spatialIntensity)
        persistDspSettings()
    }

    fun updateSpatialIntensity(intensity: Float) {
        spatialIntensity = intensity.coerceIn(0f, 1f)
        PlaybackService.rubberBandProcessor?.updateSpatial3D(spatialMode, spatialIntensity)
        persistDspSettings()
    }

    fun toggleVinylLinked() {
        isVinylLinked = !isVinylLinked
        PlaybackService.rubberBandProcessor?.setVinylLinked(isVinylLinked)
        persistDspSettings()
    }

    fun toggleFormant() {
        isFormantPreserved = !isFormantPreserved
        PlaybackService.rubberBandProcessor?.setFormantPreserved(isFormantPreserved)
        persistDspSettings()
    }

    fun applyPreset(newSpeed: Float, newPitch: Float, newReverb: Float) {
        speed = newSpeed
        pitchSemiTones = newPitch
        reverbWet = newReverb
        isVinylLinked = false
        PlaybackService.rubberBandProcessor?.setVinylLinked(false)
        syncPlaybackSpeedToAudioEngine(newSpeed, immediateControllerSync = true)
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        PlaybackService.rubberBandProcessor?.updateReverbAdvanced(
            roomSize = reverbRoomSize,
            damp = 0.25f,
            wet = newReverb,
            lowCutHz = reverbLowCutHz,
            highCutHz = reverbHighCutHz,
            preDelayMs = reverbPreDelayMs
        )
        persistDspSettings()
    }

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

    // --- ACCIONES DE FAVORITOS ---

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            val exists = favoriteSongs.any { it.isSameTrackAs(song) }
            val updatedList = if (exists) {
                favoriteSongs.filterNot { it.isSameTrackAs(song) }
            } else {
                favoriteSongs + song
            }
            settingsDataStore.saveFavorites(updatedList)
            recordAffinityForSong(song, deltaScore = if (!exists) 4.0 else -2.0)
            if (currentSong?.let { it.isSameTrackAs(song) } == true) {
                isCurrentSongFavorite = !exists
            }
        }
    }

    // --- ACCIONES DE CACHÉ DE YOUTUBE ---

    fun refreshCacheSize() {
        refreshCacheJob?.cancel()
        refreshCacheJob = viewModelScope.launch {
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

    private fun observeOfflineDownloads() {
        viewModelScope.launch {
            var lastVersion = OfflineDownloadManager.state.value.offlineVersion
            OfflineDownloadManager.state.collectLatest { dlState ->
                downloadState = dlState
                if (dlState.offlineVersion != lastVersion) {
                    lastVersion = dlState.offlineVersion
                    refreshCacheSize()
                }
            }
        }
    }

    fun updateCacheMaxMb(mb: Int) {
        cacheMaxMb = mb
        viewModelScope.launch {
            settingsDataStore.saveCacheMaxMb(mb)
            withContext(Dispatchers.IO) {
                PlaybackService.reconfigureCacheLimit(context, mb)
            }
            refreshCacheSize()
        }
    }

    fun clearYouTubeCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                PlaybackService.clearCache(context)
            }
            refreshCacheSize()
            SpatialToastManager.show("Caché temporal de YouTube vaciado")
        }
    }

    fun clearAllOfflineDownloads() {
        var changed = false
        for (i in playlists.indices) {
            if (playlists[i].isDownloadedOffline) {
                playlists[i] = playlists[i].copy(isDownloadedOffline = false)
                changed = true
            }
        }
        val snapshot = playlists.toList()
        if (changed) {
            viewModelScope.launch { settingsDataStore.savePlaylists(snapshot) }
        }
        OfflineDownloadManager.clearAllAndReset(context) {
            viewModelScope.launch {
                refreshCacheSize()
                showToast("Descargas internas eliminadas")
            }
        }
    }

    private fun observePlaylists() {
        viewModelScope.launch {
            settingsDataStore.playlistsFlow.collectLatest { list ->
                playlists.clear()
                playlists.addAll(list)
            }
        }
    }

    private fun observeRecentYouTubeSongs() {
        viewModelScope.launch {
            settingsDataStore.recentYouTubeSongsFlow.collectLatest { list ->
                recentYouTubeSongs.clear()
                recentYouTubeSongs.addAll(list)
            }
        }
    }

    private fun observeCacheSettings() {
        viewModelScope.launch {
            settingsDataStore.cacheMaxMbFlow.collectLatest { mb ->
                cacheMaxMb = mb
                refreshCacheSize()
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

    // --- GESTIÓN DE PLAYLISTS LOCALES ---

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val newPlaylist = Playlist(name = clean)
        playlists.add(0, newPlaylist)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Playlist \"$clean\" creada")
    }

    fun createPlaylistAndAddSong(name: String, song: Song) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        val key = song.playlistOrderKey()
        val newPlaylist = Playlist(
            name = clean,
            songs = listOf(song),
            customOrderKeys = listOf(key),
            songAddedAtMs = mapOf(key to now)
        )
        playlists.add(0, newPlaylist)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Playlist \"$clean\" creada y canción agregada")
    }

    fun renamePlaylist(id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        val idx = playlists.indexOfFirst { it.id == id }
        if (idx != -1) {
            playlists[idx] = playlists[idx].copy(name = clean)
            persistPlaylistsSnapshot()
            SpatialToastManager.show("Playlist renombrada")
        }
    }

    fun removeFavoriteWithUndo(song: Song) {
        viewModelScope.launch {
            val prevIndex = favoriteSongs.indexOfFirst { it.isSameTrackAs(song) }
            if (prevIndex < 0) return@launch
            val removed = favoriteSongs[prevIndex]
            val updatedList = favoriteSongs.filterNot { it.isSameTrackAs(song) }
            settingsDataStore.saveFavorites(updatedList)
            if (currentSong?.let { it.isSameTrackAs(song) } == true) {
                isCurrentSongFavorite = false
            }
            SpatialToastManager.show(
                message = "Quitada de Favoritos",
                actionLabel = "Deshacer",
                onAction = {
                    viewModelScope.launch {
                        if (favoriteSongs.none { it.isSameTrackAs(removed) }) {
                            val restored = favoriteSongs.toMutableList()
                            restored.add(prevIndex.coerceIn(0, restored.size), removed)
                            settingsDataStore.saveFavorites(restored)
                            if (currentSong?.let { it.isSameTrackAs(removed) } == true) {
                                isCurrentSongFavorite = true
                            }
                        }
                    }
                }
            )
        }
    }

    fun deletePlaylist(id: String) {
        val target = playlists.firstOrNull { it.id == id }
        val removedHadOffline = target?.isDownloadedOffline == true
        target?.customArtworkPath?.takeIf { it.isNotBlank() }?.let { path ->
            runCatching { java.io.File(path).delete() }
        }
        OfflineDownloadManager.cancelPlaylistDownload(id)
        playlists.removeAll { it.id == id }
        persistPlaylistsSnapshot()
        if (removedHadOffline) {
            val keepKeys = collectActiveOfflineKeys()
            OfflineDownloadManager.pruneAfterWait(context, { keepKeys }) {
                viewModelScope.launch { refreshCacheSize() }
            }
        }
        SpatialToastManager.show("Playlist eliminada")
    }

    fun togglePinPlaylist(playlistId: String) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        val nextPinned = !current.isPinned
        playlists[idx] = current.copy(isPinned = nextPinned)
        persistPlaylistsSnapshot()
        SpatialToastManager.show(if (nextPinned) "Playlist fijada arriba" else "Playlist desfijada")
    }

    fun sortPlaylist(playlistId: String, mode: PlaylistSortMode) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        if (current.songs.size <= 1) return

        // Si aún no había orden personalizado guardado, preserva el orden inicial antes de reordenar
        val savedCustomKeys = current.customOrderKeys.ifEmpty {
            current.songs.map { it.playlistOrderKey() }
        }
        val customRank = HashMap<String, Int>(savedCustomKeys.size)
        savedCustomKeys.forEachIndexed { index, key ->
            customRank.putIfAbsent(key, index)
        }

        val sorted = when (mode) {
            PlaylistSortMode.CUSTOM -> current.songs
                .mapIndexed { curIdx, song -> Triple(song, customRank[song.playlistOrderKey()] ?: Int.MAX_VALUE, curIdx) }
                .sortedWith(compareBy<Triple<Song, Int, Int>> { it.second }.thenBy { it.third })
                .map { it.first }
            PlaylistSortMode.RECENT -> current.songs
                .mapIndexed { curIdx, song ->
                    val addedTs = current.songAddedAtMs[song.playlistOrderKey()] ?: 0L
                    val fallbackRank = customRank[song.playlistOrderKey()] ?: curIdx
                    Triple(song, addedTs, fallbackRank)
                }
                .sortedWith(compareByDescending<Triple<Song, Long, Int>> { it.second }.thenBy { it.third })
                .map { it.first }
            PlaylistSortMode.TITLE_ASC -> current.songs.sortedBy { it.title.lowercase() }
            PlaylistSortMode.TITLE_DESC -> current.songs.sortedByDescending { it.title.lowercase() }
            PlaylistSortMode.ARTIST -> current.songs.sortedWith(
                compareBy<Song> { cleanArtistDisplayName(it.artist).ifBlank { it.artist }.lowercase() }
                    .thenBy { it.title.lowercase() }
            )
            PlaylistSortMode.REVERSE -> current.songs.reversed()
        }
        playlists[idx] = current.copy(songs = sorted, customOrderKeys = savedCustomKeys)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Ordenado: ${mode.label}")
    }

    fun setPlaylistCustomArtwork(playlistId: String, sourceUri: android.net.Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val coversDir = java.io.File(context.filesDir, "playlist_covers").apply { mkdirs() }
                val resolver = context.contentResolver
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(sourceUri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    withContext(Dispatchers.Main) { showToast("No se pudo leer la imagen") }
                    return@launch
                }
                var sample = 1
                val maxSource = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxSource / sample > 1280) {
                    sample *= 2
                }
                val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = resolver.openInputStream(sourceUri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, decodeOpts)
                }
                if (decoded == null) {
                    withContext(Dispatchers.Main) { showToast("No se pudo abrir la imagen") }
                    return@launch
                }
                val side = minOf(decoded.width, decoded.height)
                val x = (decoded.width - side) / 2
                val y = (decoded.height - side) / 2
                val squared = android.graphics.Bitmap.createBitmap(decoded, x, y, side, side)
                val targetSide = side.coerceAtMost(640)
                val finalBmp = if (squared.width > targetSide) {
                    android.graphics.Bitmap.createScaledBitmap(squared, targetSide, targetSide, true)
                } else {
                    squared
                }
                val outFile = java.io.File(coversDir, "${playlistId}_${System.currentTimeMillis()}.jpg")
                outFile.outputStream().use { fos ->
                    finalBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, fos)
                }
                if (finalBmp !== squared) finalBmp.recycle()
                if (squared !== decoded) squared.recycle()
                decoded.recycle()

                withContext(Dispatchers.Main) {
                    val idx = playlists.indexOfFirst { it.id == playlistId }
                    if (idx != -1) {
                        val oldPath = playlists[idx].customArtworkPath
                        if (!oldPath.isNullOrBlank() && oldPath != outFile.absolutePath) {
                            runCatching { java.io.File(oldPath).delete() }
                        }
                        playlists[idx] = playlists[idx].copy(customArtworkPath = outFile.absolutePath)
                        persistPlaylistsSnapshot()
                        SpatialToastManager.show("Portada de playlist actualizada")
                    } else {
                        runCatching { outFile.delete() }
                    }
                }
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) { showToast("Error al guardar la portada") }
            }
        }
    }

    fun clearPlaylistCustomArtwork(playlistId: String) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val oldPath = playlists[idx].customArtworkPath
        if (!oldPath.isNullOrBlank()) {
            runCatching { java.io.File(oldPath).delete() }
        }
        playlists[idx] = playlists[idx].copy(customArtworkPath = null)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Portada restablecida")
    }

    fun addSongsToPlaylist(playlistId: String, songs: List<Song>) {
        if (songs.isEmpty()) return
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        val toAdd = songs.filter { candidate -> current.songs.none { it.isSameTrackAs(candidate) } }
        if (toAdd.isEmpty()) {
            SpatialToastManager.show("Todas ya estaban en \"${current.name}\"")
            return
        }
        val restoreKeys = toAdd.mapNotNull { trackDismissKey(it) }.toSet()
        val now = System.currentTimeMillis()
        val addedKeys = toAdd.map { it.playlistOrderKey() }
        val updatedTimestamps = current.songAddedAtMs.toMutableMap().apply {
            toAdd.forEachIndexed { offset, song ->
                put(song.playlistOrderKey(), now + (toAdd.size - offset))
            }
        }
        val updatedCustomKeys = if (current.customOrderKeys.isNotEmpty()) {
            current.customOrderKeys + addedKeys.filter { it !in current.customOrderKeys }
        } else {
            emptyList()
        }
        val updated = current.copy(
            songs = current.songs + toAdd,
            dismissedVideoIds = current.dismissedVideoIds - restoreKeys,
            customOrderKeys = updatedCustomKeys,
            songAddedAtMs = updatedTimestamps
        )
        playlists[idx] = updated
        persistPlaylistsSnapshot()
        SpatialToastManager.show("${toAdd.size} pistas agregadas a \"${current.name}\"")
        if (updated.isDownloadedOffline && toAdd.any { !it.sourceUrl.isNullOrBlank() }) {
            startPlaylistDownloadInternal(updated, autoSilent = true)
        }
    }

    fun createPlaylistAndAddSongs(name: String, songs: List<Song>) {
        val clean = name.trim()
        if (clean.isBlank() || songs.isEmpty()) return
        val now = System.currentTimeMillis()
        val newPlaylist = Playlist(
            name = clean,
            songs = songs,
            customOrderKeys = songs.map { it.playlistOrderKey() },
            songAddedAtMs = songs.mapIndexed { offset, song ->
                song.playlistOrderKey() to (now + (songs.size - offset))
            }.toMap()
        )
        playlists.add(0, newPlaylist)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Playlist \"$clean\" creada (${songs.size} pistas)")
    }

    // --- ÁLBUMES / EPs GUARDADOS EN BIBLIOTECA ---

    private fun persistSavedAlbums() {
        settingsDataStore.saveSavedAlbumsSync(savedAlbums.toList())
    }

    fun isAlbumSaved(url: String): Boolean = savedAlbums.any { it.url == url }

    fun toggleSaveAlbum(album: YouTubeAlbumResult, source: MusicSource) {
        val existingIdx = savedAlbums.indexOfFirst { it.url == album.url }
        if (existingIdx >= 0) {
            savedAlbums.removeAt(existingIdx)
            persistSavedAlbums()
            SpatialToastManager.show("Álbum quitado de biblioteca")
        } else {
            savedAlbums.add(
                0,
                SavedAlbum(
                    url = album.url,
                    title = album.title,
                    artist = album.artist,
                    thumbnailUrl = album.thumbnailUrl,
                    trackCountText = album.trackCountText,
                    source = source,
                    isPinned = false,
                    savedAtMs = System.currentTimeMillis()
                )
            )
            persistSavedAlbums()
            SpatialToastManager.show("Guardado en Biblioteca")
        }
    }

    fun togglePinSavedAlbum(url: String) {
        val idx = savedAlbums.indexOfFirst { it.url == url }
        if (idx == -1) return
        val current = savedAlbums[idx]
        val nextPinned = !current.isPinned
        savedAlbums[idx] = current.copy(isPinned = nextPinned)
        persistSavedAlbums()
        SpatialToastManager.show(if (nextPinned) "Álbum fijado arriba" else "Álbum desfijado")
    }

    fun removeSavedAlbum(url: String) {
        val removed = savedAlbums.removeAll { it.url == url }
        if (removed) {
            persistSavedAlbums()
            SpatialToastManager.show("Álbum quitado de biblioteca")
        }
    }

    fun openSavedAlbum(saved: SavedAlbum) {
        val albumResult = saved.toYouTubeAlbumResult()
        if (saved.source == MusicSource.SOUNDCLOUD) {
            updateSelectedTab(2)
            openSoundCloudAlbum(albumResult)
        } else {
            updateSelectedTab(1)
            openYouTubeAlbum(albumResult)
        }
    }

    private fun trackDismissKey(song: Song): String? =
        YouTubeHelper.extractVideoId(song.sourceUrl) ?: song.sourceUrl?.takeIf { it.isNotBlank() }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1) {
            val current = playlists[idx]
            if (current.songs.none { it.isSameTrackAs(song) }) {
                val restoreKey = trackDismissKey(song)
                val updatedDismissed = if (restoreKey != null && restoreKey in current.dismissedVideoIds) {
                    current.dismissedVideoIds - restoreKey
                } else {
                    current.dismissedVideoIds
                }
                val now = System.currentTimeMillis()
                val addedKey = song.playlistOrderKey()
                val updatedTimestamps = current.songAddedAtMs.toMutableMap().apply {
                    put(addedKey, now)
                }
                val updatedCustomKeys = if (current.customOrderKeys.isNotEmpty()) {
                    listOf(addedKey) + current.customOrderKeys.filterNot { it == addedKey }
                } else {
                    emptyList()
                }
                val updated = current.copy(
                    songs = listOf(song) + current.songs,
                    dismissedVideoIds = updatedDismissed,
                    customOrderKeys = updatedCustomKeys,
                    songAddedAtMs = updatedTimestamps
                )
                playlists[idx] = updated
                persistPlaylistsSnapshot()
                SpatialToastManager.show("Agregada a \"${current.name}\"")
                if (updated.isDownloadedOffline && !song.sourceUrl.isNullOrBlank()) {
                    startPlaylistDownloadInternal(updated, autoSilent = true)
                }
            } else {
                SpatialToastManager.show("Ya está en \"${current.name}\"")
            }
        }
    }

    private fun persistPlaylistsSnapshot(debounceMs: Long = 0L) {
        persistPlaylistsJob?.cancel()
        val snapshot = playlists.toList()
        persistPlaylistsJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            settingsDataStore.savePlaylists(snapshot)
        }
    }

    fun removeSongFromPlaylist(playlistId: String, songId: Long) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1) {
            val current = playlists[idx]
            val removedIndex = current.songs.indexOfFirst { it.id == songId }
            val removedSong = if (removedIndex >= 0) current.songs[removedIndex] else null
            val dismissKey = removedSong?.let { trackDismissKey(it) }
            val addedDismissKey = dismissKey != null && dismissKey !in current.dismissedVideoIds
            val updatedDismissed = if (dismissKey != null) {
                current.dismissedVideoIds + dismissKey
            } else {
                current.dismissedVideoIds
            }
            val updated = current.copy(
                songs = current.songs.filter { it.id != songId },
                dismissedVideoIds = updatedDismissed
            )
            playlists[idx] = updated
            persistPlaylistsSnapshot()
            if (current.isDownloadedOffline && !removedSong?.sourceUrl.isNullOrBlank()) {
                val keepKeys = collectActiveOfflineKeys()
                OfflineDownloadManager.pruneAfterWait(context, { keepKeys }) {
                    viewModelScope.launch { refreshCacheSize() }
                }
            }
            if (removedSong != null) {
                SpatialToastManager.show(
                    message = "Quitada de \"${current.name}\"",
                    actionLabel = "Deshacer",
                    onAction = {
                        val restoreIdx = playlists.indexOfFirst { it.id == playlistId }
                        if (restoreIdx != -1) {
                            val targetPl = playlists[restoreIdx]
                            if (targetPl.songs.none { it.isSameTrackAs(removedSong) }) {
                                val nextSongs = targetPl.songs.toMutableList()
                                nextSongs.add(removedIndex.coerceIn(0, nextSongs.size), removedSong)
                                val nextDismissed = if (addedDismissKey && dismissKey != null) {
                                    targetPl.dismissedVideoIds - dismissKey
                                } else {
                                    targetPl.dismissedVideoIds
                                }
                                playlists[restoreIdx] = targetPl.copy(
                                    songs = nextSongs,
                                    dismissedVideoIds = nextDismissed
                                )
                                persistPlaylistsSnapshot()
                            }
                        }
                    }
                )
            }
        }
    }

    fun movePlaylistSong(playlistId: String, fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        if (fromIndex !in current.songs.indices || toIndex !in current.songs.indices) return

        val reordered = current.songs.toMutableList()
        val moved = reordered.removeAt(fromIndex)
        reordered.add(toIndex, moved)
        playlists[idx] = current.copy(
            songs = reordered,
            customOrderKeys = reordered.map { it.playlistOrderKey() }
        )
        persistPlaylistsSnapshot(debounceMs = 300L)
    }

    fun restorePlaylistOrder(
        playlistId: String,
        originalSongs: List<Song>,
        originalCustomOrderKeys: List<String> = emptyList()
    ) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        playlists[idx] = playlists[idx].copy(
            songs = originalSongs,
            customOrderKeys = originalCustomOrderKeys
        )
        persistPlaylistsSnapshot()
    }

    // --- DESCARGAS PROTEGIDAS DE PLAYLISTS (OPCIÓN A) ---

    private fun collectActiveOfflineKeys(): Set<String> {
        return playlists
            .asSequence()
            .filter { it.isDownloadedOffline }
            .flatMap { it.songs.asSequence() }
            .mapNotNull { YouTubeHelper.buildCacheKey(it.sourceUrl) }
            .toHashSet()
    }

    fun downloadPlaylistOffline(playlistId: String) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        if (downloadState.activePlaylistId == playlistId || playlistId in downloadState.queuedPlaylistIds) {
            return
        }

        val remoteTracks = current.songs.filter { !it.sourceUrl.isNullOrBlank() }
        if (remoteTracks.isEmpty()) {
            showToast("Esta playlist solo tiene canciones locales (ya disponibles sin conexión)")
            return
        }

        val missingCount = remoteTracks.count {
            !PlaybackService.isTrackOfflineDownloaded(context, it.sourceUrl)
        }
        val alreadyCount = remoteTracks.size - missingCount

        if (missingCount > 0 && alreadyCount == 0 && !YouTubeHelper.isNetworkAvailable(context)) {
            showToast("Sin conexión a internet para iniciar la descarga")
            return
        }

        val target = if (!current.isDownloadedOffline) {
            current.copy(isDownloadedOffline = true).also { updated ->
                playlists[idx] = updated
                val snapshot = playlists.toList()
                viewModelScope.launch { settingsDataStore.savePlaylists(snapshot) }
            }
        } else {
            current
        }

        if (missingCount == 0) {
            OfflineDownloadManager.bumpOfflineVersion()
            showToast("\"${target.name}\" ya está disponible sin conexión")
            return
        }

        startPlaylistDownloadInternal(target, autoSilent = false)
    }

    fun cancelPlaylistDownload(playlistId: String) {
        OfflineDownloadManager.cancelPlaylistDownload(playlistId)
        showToast("Cancelando descarga...")
    }

    fun removePlaylistOfflineDownload(playlistId: String) {
        OfflineDownloadManager.cancelPlaylistDownload(playlistId)
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1 && playlists[idx].isDownloadedOffline) {
            playlists[idx] = playlists[idx].copy(isDownloadedOffline = false)
            persistPlaylistsSnapshot()
        }
        val keepKeys = collectActiveOfflineKeys()
        OfflineDownloadManager.pruneAfterWait(context, { keepKeys }) {
            viewModelScope.launch { refreshCacheSize() }
        }
        showToast("Descarga sin conexión eliminada")
    }

    private fun startPlaylistDownloadInternal(target: Playlist, autoSilent: Boolean) {
        val remoteTracks = target.songs.filter { !it.sourceUrl.isNullOrBlank() }
        if (remoteTracks.isEmpty()) return

        val missingCount = remoteTracks.count {
            !PlaybackService.isTrackOfflineDownloaded(context, it.sourceUrl)
        }
        if (missingCount == 0) return

        if (!YouTubeHelper.isNetworkAvailable(context)) {
            if (!autoSilent) {
                showToast("Sin conexión a internet para descargar $missingCount pistas")
            }
            return
        }

        if (!autoSilent) {
            showToast("Descargando \"${target.name}\" ($missingCount pistas)...")
        }

        OfflineDownloadManager.enqueuePlaylist(context, target) { summary ->
            viewModelScope.launch {
                if (summary.canceled && summary.alreadyDownloaded == 0 && summary.newlyDownloaded == 0) {
                    val curIdx = playlists.indexOfFirst { it.id == summary.playlistId }
                    if (curIdx != -1 && playlists[curIdx].isDownloadedOffline) {
                        playlists[curIdx] = playlists[curIdx].copy(isDownloadedOffline = false)
                        settingsDataStore.savePlaylists(playlists.toList())
                    }
                }
                refreshCacheSize()
                if (!autoSilent) {
                    val msg = when {
                        summary.canceled -> "Descarga cancelada (${summary.newlyDownloaded} guardadas)"
                        summary.offlineAborted -> "Sin conexión: ${summary.newlyDownloaded} guardadas"
                        summary.failed > 0 -> "\"${summary.playlistName}\": ${summary.alreadyDownloaded + summary.newlyDownloaded} listas (${summary.failed} con error)"
                        else -> "\"${summary.playlistName}\" disponible sin conexión"
                    }
                    showToast(msg)
                }
            }
        }
    }

    private fun normalizePlaylistUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (NetworkClient.isSoundCloudUrl(trimmed)) {
            return trimmed.substringBefore('#').trimEnd('/')
        }
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
        val listId = parsed.getQueryParameter("list")?.takeIf { it.isNotBlank() }
        return if (listId != null && !trimmed.contains("/playlist", ignoreCase = true)) {
            "https://music.youtube.com/playlist?list=$listId"
        } else {
            trimmed
        }
    }

    fun importYouTubePlaylist(url: String, onComplete: ((Boolean, String) -> Unit)? = null) {
        val cleanUrl = normalizePlaylistUrl(url)
        if (cleanUrl.isBlank()) {
            onComplete?.invoke(false, "El enlace está vacío")
            return
        }
        val isSoundCloud = NetworkClient.isSoundCloudUrl(cleanUrl)
        viewModelScope.launch {
            SpatialToastManager.show(
                if (isSoundCloud) "Extrayendo desde SoundCloud..." else "Extrayendo playlist de YouTube..."
            )
            try {
                val res = if (isSoundCloud) {
                    SoundCloudClient.extractPlaylistOrLikes(cleanUrl)
                } else {
                    YouTubeHelper.extractPlaylist(cleanUrl)
                }
                res.onSuccess { remotePlaylist ->
                    val playlistSongs = remotePlaylist.tracks
                        .distinctBy {
                            if (isSoundCloud) {
                                NetworkClient.buildCacheKey(it.url) ?: it.url
                            } else {
                                YouTubeHelper.extractVideoId(it.url) ?: it.url
                            }
                        }
                        .map { it.toSong() }
                    val newPlaylist = Playlist(
                        name = remotePlaylist.title.takeIf { it.isNotBlank() }
                            ?: if (isSoundCloud) "SoundCloud Playlist" else "YouTube Playlist",
                        songs = playlistSongs,
                        sourceUrl = cleanUrl,
                        lastSyncedAt = System.currentTimeMillis()
                    )
                    playlists.add(0, newPlaylist)
                    settingsDataStore.savePlaylists(playlists.toList())
                    onComplete?.invoke(true, "Playlist \"${newPlaylist.name}\" importada con ${playlistSongs.size} canciones")
                }.onFailure { err ->
                    onComplete?.invoke(false, YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onComplete?.invoke(false, YouTubeHelper.getFriendlyErrorMessage(t, context))
            }
        }
    }

    fun syncYouTubePlaylist(
        playlistId: String,
        overrideSourceUrl: String? = null,
        silent: Boolean = false,
        onComplete: ((Boolean, String) -> Unit)? = null
    ) {
        val existing = playlists.firstOrNull { it.id == playlistId } ?: run {
            onComplete?.invoke(false, "Playlist no encontrada")
            return
        }
        val rawTarget = overrideSourceUrl ?: existing.sourceUrl
        if (rawTarget.isNullOrBlank()) {
            onComplete?.invoke(false, "Esta playlist no tiene un enlace vinculado")
            return
        }
        val targetUrl = normalizePlaylistUrl(rawTarget)
        val isSoundCloud = NetworkClient.isSoundCloudUrl(targetUrl)
        if (!isSoundCloud && !targetUrl.contains("list=")) {
            onComplete?.invoke(false, "Pega una playlist de YouTube o un perfil/set de SoundCloud")
            return
        }
        if (syncingPlaylistIds.contains(playlistId)) return

        syncingPlaylistIds = syncingPlaylistIds + playlistId
        viewModelScope.launch {
            try {
                val res = if (isSoundCloud) {
                    SoundCloudClient.extractPlaylistOrLikes(targetUrl)
                } else {
                    YouTubeHelper.extractPlaylist(targetUrl)
                }
                res.onSuccess { remotePlaylist ->
                    val curIdx = playlists.indexOfFirst { it.id == playlistId }
                    if (curIdx == -1) return@onSuccess

                    val current = playlists[curIdx]
                    val existingVideoIds = current.songs
                        .mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }
                        .toHashSet()
                    val existingCacheKeys = current.songs
                        .mapNotNull { NetworkClient.buildCacheKey(it.sourceUrl) }
                        .toHashSet()
                    val existingUrls = current.songs.mapNotNull { it.sourceUrl }.toHashSet()
                    val existingIds = current.songs.map { it.id }.toHashSet()
                    val dismissed = current.dismissedVideoIds
                    val dismissedCanonical = dismissed
                        .filter { NetworkClient.isSoundCloudUrl(it) }
                        .map { NetworkClient.canonicalizeSoundCloudUrl(it) }
                        .toHashSet()

                    val seenNewKeys = HashSet<String>()
                    var firstExistingIdx = -1
                    var firstNewIdx = -1
                    val rawNewSongs = mutableListOf<Song>()
                    remotePlaylist.tracks.forEachIndexed { trackIdx, track ->
                        val vid = if (isSoundCloud) null else YouTubeHelper.extractVideoId(track.url)
                        val cKey = NetworkClient.buildCacheKey(track.url)
                        val dedupKey = if (isSoundCloud) (cKey ?: track.url) else (vid ?: track.url)
                        val songId = YouTubeHelper.buildStableSongId(track.url)
                        val legacyHashId = track.url.hashCode().toLong()
                        val alreadyExists = (vid != null && vid in existingVideoIds) ||
                            (cKey != null && cKey in existingCacheKeys) ||
                            track.url in existingUrls ||
                            songId in existingIds ||
                            legacyHashId in existingIds
                        val isDismissed = (vid != null && vid in dismissed) ||
                            track.url in dismissed ||
                            (isSoundCloud && NetworkClient.canonicalizeSoundCloudUrl(track.url) in dismissedCanonical)
                        if (alreadyExists) {
                            if (firstExistingIdx == -1) firstExistingIdx = trackIdx
                        } else if (!isDismissed && seenNewKeys.add(dedupKey)) {
                            if (firstNewIdx == -1) firstNewIdx = trackIdx
                            rawNewSongs.add(track.toSong())
                        }
                    }

                    // Si las canciones nuevas se agregan al final (YouTube / sets), invertir para dejar la más reciente en #1
                    val orderedNewSongs = if (rawNewSongs.size > 1 && firstExistingIdx != -1 && firstNewIdx > firstExistingIdx) {
                        rawNewSongs.asReversed()
                    } else {
                        rawNewSongs
                    }

                    val syncNow = System.currentTimeMillis()
                    val updatedSongs = if (orderedNewSongs.isNotEmpty()) {
                        orderedNewSongs + current.songs
                    } else {
                        current.songs
                    }
                    val updatedTimestamps = if (orderedNewSongs.isNotEmpty()) {
                        current.songAddedAtMs.toMutableMap().apply {
                            orderedNewSongs.forEachIndexed { offset, song ->
                                put(song.playlistOrderKey(), syncNow + (orderedNewSongs.size - offset))
                            }
                        }
                    } else {
                        current.songAddedAtMs
                    }
                    val updatedCustomKeys = if (orderedNewSongs.isNotEmpty() && current.customOrderKeys.isNotEmpty()) {
                        val addedKeys = orderedNewSongs.map { it.playlistOrderKey() }
                        addedKeys + current.customOrderKeys.filterNot { it in addedKeys }
                    } else {
                        current.customOrderKeys
                    }
                    val updatedPlaylist = current.copy(
                        songs = updatedSongs,
                        sourceUrl = targetUrl,
                        lastSyncedAt = syncNow,
                        customOrderKeys = updatedCustomKeys,
                        songAddedAtMs = updatedTimestamps
                    )
                    playlists[curIdx] = updatedPlaylist
                    playlistPendingNewCounts.remove(playlistId)
                    persistPlaylistsSnapshot()
                    if (updatedPlaylist.isDownloadedOffline &&
                        orderedNewSongs.any { !it.sourceUrl.isNullOrBlank() }
                    ) {
                        startPlaylistDownloadInternal(updatedPlaylist, autoSilent = true)
                    }

                    val msg = if (orderedNewSongs.isEmpty()) {
                        "\"${current.name}\" ya está al día"
                    } else {
                        "🔄 +${orderedNewSongs.size} nuevas canciones en \"${current.name}\""
                    }
                    if (onComplete != null) {
                        onComplete.invoke(true, msg)
                    } else if (!silent || orderedNewSongs.isNotEmpty()) {
                        showToast(msg)
                    }
                }.onFailure { err ->
                    val errMsg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    if (onComplete != null) {
                        onComplete.invoke(false, errMsg)
                    } else if (!silent) {
                        showToast(errMsg)
                    } else {
                        Log.w("Musiczui", "Sync silencioso de playlist falló: ${err.message}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val errMsg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                if (onComplete != null) {
                    onComplete.invoke(false, errMsg)
                } else if (!silent) {
                    showToast(errMsg)
                } else {
                    Log.w("Musiczui", "Sync silencioso de playlist falló: ${t.message}")
                }
            } finally {
                syncingPlaylistIds = syncingPlaylistIds - playlistId
            }
        }
    }
}