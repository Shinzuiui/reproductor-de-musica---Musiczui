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
import androidx.media3.datasource.HttpDataSource
import com.example.musiczui.PlaybackService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.toMediaItem
import com.example.musiczui.data.SettingsDataStore
import kotlinx.coroutines.flow.first
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log2
import kotlin.math.pow
import kotlinx.coroutines.Job
import android.net.Uri
import kotlinx.coroutines.flow.collectLatest

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsDataStore = SettingsDataStore(context)

    private val context get() = getApplication<Application>()

    // Controlador Media3 y token
    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private var isRecoveringStream = false

    // --- ESTADOS DEL TEMPORIZADOR DE APAGADO ---
    var sleepTimerRemainingSeconds by mutableStateOf<Long?>(null)
        private set

    var isSleepTimerAtEndOfSong by mutableStateOf(false)
        private set

    val isSleepTimerActive: Boolean
        get() = sleepTimerRemainingSeconds != null || isSleepTimerAtEndOfSong

    private var sleepTimerJob: Job? = null
    private var persistQueueJob: Job? = null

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
    private var isPrefetchingYouTube = false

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

    var transientMode by mutableIntStateOf(1) // 0: Crisp (Beats), 1: Balanced (Mixed), 2: Smooth (Acoustic)
        private set

    // Bucles A-B
    var loopA by mutableStateOf<Long?>(null)
        private set

    var loopB by mutableStateOf<Long?>(null)
        private set

    var isLoopActive by mutableStateOf(false)
        private set

    // Caché de color de carátulas
    val paletteCache = mutableStateMapOf<Long, Color>()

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

    // --- RECIENTES DE YOUTUBE ---
    val recentYouTubeSongs = mutableStateListOf<YouTubeSearchResult>()

    // --- PLAYLISTS LOCALES ---
    val playlists = mutableStateListOf<Playlist>()

    private var lastSavedTickerSec = 0L
    private var isPreResolvingNext = false

    fun isStreamNeedingResolution(song: Song): Boolean {
        if (song.sourceUrl == null) return false
        val scheme = song.uri.scheme
        if (scheme.equals("content", ignoreCase = true) || scheme.equals("file", ignoreCase = true)) {
            return false
        }
        val uriStr = song.uri.toString()
        if (!uriStr.contains("googlevideo.com")) {
            return true
        }
        val expireSec = song.uri.getQueryParameter("expire")?.toLongOrNull()
        if (expireSec != null) {
            val nowSec = System.currentTimeMillis() / 1000L
            if (nowSec >= (expireSec - 120L)) {
                return true
            }
        }
        return false
    }

    private fun preResolveNextQueueTrack(targetIndex: Int) {
        if (isPreResolvingNext) return
        val nextSong = queueList.getOrNull(targetIndex) ?: return
        if (!isStreamNeedingResolution(nextSong)) return
        val originalUrl = nextSong.sourceUrl ?: return

        isPreResolvingNext = true
        viewModelScope.launch {
            try {
                val res = YouTubeHelper.extractSongFromUrl(originalUrl, fetchRelated = false)
                isPreResolvingNext = false
                res.onSuccess { (extractedSong, _) ->
                    if (targetIndex in queueList.indices && queueList[targetIndex].id == nextSong.id) {
                        val resolvedSong = nextSong.copy(uri = extractedSong.uri)
                        queueList[targetIndex] = resolvedSong
                        mediaController?.let { controller ->
                            if (targetIndex < controller.mediaItemCount) {
                                val refreshedMediaItem = resolvedSong.toMediaItem()
                                try {
                                    controller.replaceMediaItem(targetIndex, refreshedMediaItem)
                                } catch (_: NoSuchMethodError) {
                                    // replaceMediaItem no disponible
                                }
                            }
                        }
                        persistQueue()
                    }
                }
            } catch (e: Exception) {
                isPreResolvingNext = false
                Log.w("Musiczui", "No se pudo pre-resolver pista $targetIndex: ${e.message}")
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val controller = mediaController ?: return
            val failingIndex = controller.currentMediaItemIndex
            val songToFix = queueList.getOrNull(failingIndex) ?: currentSong ?: return
            val originalUrl = songToFix.sourceUrl

            // Detecta si es un error de URL expirada (403 Forbidden), fallo de enlace HTTP o enlace web pendiente
            val isExpiredOrNetworkError = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                    || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                    || error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                    || error.cause is HttpDataSource.InvalidResponseCodeException
                    || error.cause?.message?.contains("403") == true
                    || isStreamNeedingResolution(songToFix)

            if (originalUrl != null && isExpiredOrNetworkError && !isRecoveringStream) {
                isRecoveringStream = true
                val playerPos = controller.currentPosition
                val resumePosition = if (playerPos > 2000L) playerPos else 0L

                Toast.makeText(context, "Renovando enlace de YouTube...", Toast.LENGTH_SHORT).show()

                viewModelScope.launch {
                    val result = YouTubeHelper.extractSongFromUrl(originalUrl, fetchRelated = false)
                    isRecoveringStream = false

                    result.onSuccess { (refreshedSong, _) ->
                        val updatedSong = songToFix.copy(uri = refreshedSong.uri)
                        currentSong = updatedSong

                        if (failingIndex in queueList.indices) {
                            queueList[failingIndex] = updatedSong
                        }

                        val refreshedMediaItem = updatedSong.toMediaItem()
                        try {
                            controller.replaceMediaItem(failingIndex, refreshedMediaItem)
                        } catch (_: NoSuchMethodError) {
                            controller.removeMediaItem(failingIndex)
                            controller.addMediaItem(failingIndex, refreshedMediaItem)
                        }

                        controller.seekTo(failingIndex, resumePosition)
                        controller.prepare()
                        controller.play()
                        persistQueue()

                        // Pre-resolver inmediatamente la siguiente pista
                        preResolveNextQueueTrack(failingIndex + 1)
                    }.onFailure { err ->
                        Log.e("Musiczui", "Fallo al renovar stream de YouTube: ${songToFix.title}", err)
                        Toast.makeText(context, "Pista no disponible, pasando a la siguiente...", Toast.LENGTH_SHORT).show()
                        skipToNextTrack()
                    }
                }
            } else {
                Log.e("Musiczui", "Error de ExoPlayer: ${error.errorCodeName}", error)
                if (queueList.size > 1 && controller.hasNextMediaItem()) {
                    controller.seekToNextMediaItem()
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            currentPosition = 0L

            // Si estaba configurado apagar al terminar la canción actual:
            if (isSleepTimerAtEndOfSong && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                mediaController?.pause()
                cancelSleepTimer()
                Toast.makeText(context, "🌙 Temporizador: Reproducción finalizada", Toast.LENGTH_SHORT).show()
                return
            }

            mediaController?.let { controller ->
                currentQueueIndex = controller.currentMediaItemIndex.coerceAtLeast(0)
                val remainingInPlayer = controller.mediaItemCount - (currentQueueIndex + 1)
                if (pendingYouTubeQueue.isNotEmpty() && remainingInPlayer < 2) {
                    prefetchNextYouTubeTrack()
                }
                persistQueue()

                // Pre-resolver proactivamente la siguiente canción de la cola
                preResolveNextQueueTrack(currentQueueIndex + 1)
            }

            val nextId = mediaItem?.mediaId?.toLongOrNull()
            if (nextId != null) {
                val found = queueList.getOrNull(currentQueueIndex)?.takeIf { it.id == nextId }
                    ?: queueList.find { it.id == nextId }
                if (found != null) {
                    currentSong = found
                    isCurrentSongFavorite = favoriteSongs.any { it.id == found.id }
                    clearLoop()
                    found.sourceUrl?.let { url ->
                        recordRecentYouTubeSong(
                            YouTubeSearchResult(
                                title = found.title,
                                uploader = found.artist,
                                url = url,
                                thumbnailUrl = found.albumArtUri?.toString(),
                                durationText = ""
                            )
                        )
                    }
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                if (currentQueueIndex + 1 in queueList.indices) {
                    skipToQueueIndex(currentQueueIndex + 1)
                } else if (pendingYouTubeQueue.isNotEmpty()) {
                    playPendingYouTubeTrack(0)
                } else if (repeatMode == Player.REPEAT_MODE_ALL && queueList.isNotEmpty()) {
                    skipToQueueIndex(0)
                }
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
        }

        override fun onShuffleModeEnabledChanged(shuffleEnabled: Boolean) {
            isShuffleEnabled = shuffleEnabled
        }

        override fun onRepeatModeChanged(mode: Int) {
            repeatMode = mode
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

            val savedPreamp = settingsDataStore.preAmpGainFlow.first()
            preAmpGainDb = savedPreamp
            applyCurrentDspToHardware()
            PlaybackService.preAmpProcessor?.setGain(savedPreamp)
        }
    }

    private fun persistDspSettings() {
        viewModelScope.launch {
            settingsDataStore.saveDspSettings(
                speed = speed,
                pitch = pitchSemiTones,
                reverb = reverbWet,
                vinyl = isVinylLinked,
                formant = isFormantPreserved,
                transientMode = transientMode
            )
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
                        isShuffleEnabled = controller.shuffleModeEnabled
                        repeatMode = controller.repeatMode
                        controller.addListener(playerListener)
                        applyCurrentDspToHardware()
                        prepareRestoredTrackInPlayer()
                    }
                } catch (e: Exception) {
                    Log.e("Musiczui", "Error conectando MediaController en ViewModel", e)
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (e: Exception) {
            Log.e("Musiczui", "Error inicializando SessionToken", e)
        }
    }

    private fun startProgressTicker() {
        viewModelScope.launch {
            while (isActive) {
                val player = mediaController
                if (player != null && isPlaying) {
                    currentPosition = player.currentPosition
                    totalDuration = player.duration.coerceAtLeast(0L)
                    currentQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0)

                    val currentSec = currentPosition / 5000L
                    if (currentSec != lastSavedTickerSec) {
                        lastSavedTickerSec = currentSec
                        settingsDataStore.updateLastPosition(currentPosition)
                    }

                    if (isLoopActive && loopA != null && loopB != null && loopB!! > loopA!!) {
                        if (currentPosition >= loopB!! || currentPosition < loopA!!) {
                            player.seekTo(loopA!!)
                        }
                    }
                    delay(120)
                } else {
                    delay(1000)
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
                    isCurrentSongFavorite = list.any { it.id == current.id }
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

            if (savedQueue.isNotEmpty()) {
                queueList.clear()
                queueList.addAll(savedQueue)
                currentQueueIndex = savedIndex.coerceIn(0, queueList.size - 1)
                currentSong = queueList[currentQueueIndex]
                currentPosition = lastTrack?.positionMs ?: 0L

                pendingYouTubeQueue.clear()
                pendingYouTubeQueue.addAll(savedPendingYt)

                currentSong?.let { song ->
                    isCurrentSongFavorite = favoriteSongs.any { it.id == song.id }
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
                isCurrentSongFavorite = favoriteSongs.any { it.id == restoredSong.id }
            }

            // Precarga en ExoPlayer si el MediaController ya conectó
            prepareRestoredTrackInPlayer()
        }
    }

    fun updatePreAmpGain(newGainDb: Float) {
        preAmpGainDb = newGainDb
        PlaybackService.preAmpProcessor?.setGain(newGainDb)
        viewModelScope.launch {
            settingsDataStore.savePreAmpGain(newGainDb)
        }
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
        PlaybackService.equalizer?.enabled = enabled
        PlaybackService.bassBoost?.enabled = enabled && bassBoostStrength > 0f
        persistEqSettings()
    }

    fun setBandLevel(bandIndex: Int, level: Int) {
        if (bandIndex in eqBandLevels.indices) {
            eqBandLevels[bandIndex] = level
            PlaybackService.equalizer?.setBandLevel(bandIndex.toShort(), level.toShort())
            persistEqSettings()
        }
    }

    fun setBassBoost(strength: Float) {
        bassBoostStrength = strength
        PlaybackService.bassBoost?.apply {
            enabled = isEqEnabled && strength > 0f
            setStrength((strength * 1000f).toInt().coerceIn(0, 1000).toShort())
        }
        persistEqSettings()
    }

    fun applyEqPreset(presetIndex: Int) {
        val eq = PlaybackService.equalizer ?: return
        if (presetIndex in 0 until eq.numberOfPresets.toInt()) {
            eq.usePreset(presetIndex.toShort())
            for (i in 0 until eq.numberOfBands.toInt()) {
                eqBandLevels[i] = eq.getBandLevel(i.toShort()).toInt()
            }
            persistEqSettings()
        }
    }

    private fun persistEqSettings() {
        viewModelScope.launch {
            settingsDataStore.saveEqSettings(
                enabled = isEqEnabled,
                bands = eqBandLevels.toList(),
                bassBoost = bassBoostStrength
            )
        }
    }

    // --- ACCIONES DE REPRODUCCIÓN Y COLA ---

    fun playSongQueue(selectedSong: Song, queue: List<Song>, shuffleStart: Boolean = false) {
        val targetSong = queue.find { it.id == selectedSong.id } ?: selectedSong
        if (isStreamNeedingResolution(targetSong)) {
            Toast.makeText(context, "Cargando audio de YouTube...", Toast.LENGTH_SHORT).show()
            viewModelScope.launch {
                val res = YouTubeHelper.extractSongFromUrl(targetSong.sourceUrl!!, fetchRelated = false)
                res.onSuccess { (extractedSong, _) ->
                    val resolvedSong = targetSong.copy(uri = extractedSong.uri)
                    val updatedQueue = queue.map { if (it.id == targetSong.id) resolvedSong else it }
                    playSongQueueInternal(resolvedSong, updatedQueue, shuffleStart)
                }.onFailure { err ->
                    Toast.makeText(context, YouTubeHelper.getFriendlyErrorMessage(err, context), Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        playSongQueueInternal(targetSong, queue, shuffleStart)
    }

    private fun playSongQueueInternal(selectedSong: Song, queue: List<Song>, shuffleStart: Boolean = false) {
        currentSong = selectedSong
        currentPosition = 0L
        clearLoop()

        queueList.clear()
        queueList.addAll(queue)

        mediaController?.let { controller ->
            val mediaItems = queue.map { it.toMediaItem() }
            val startIndex = queue.indexOfFirst { it.id == selectedSong.id }.coerceAtLeast(0)
            currentQueueIndex = startIndex

            controller.shuffleModeEnabled = shuffleStart
            isShuffleEnabled = shuffleStart

            controller.setMediaItems(mediaItems, startIndex, 0L)
            controller.prepare()
            controller.play()
            isPlaying = true

            // Pre-resolución anticipada e inmediata de la siguiente pista
            preResolveNextQueueTrack(startIndex + 1)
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
        isCurrentSongFavorite = favoriteSongs.any { it.id == selectedSong.id }

        selectedSong.sourceUrl?.let { url ->
            recordRecentYouTubeSong(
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

    fun playYouTubeWithQueue(firstSong: Song, pendingTracks: List<YouTubeSearchResult>) {
        pendingYouTubeQueue.clear()
        pendingYouTubeQueue.addAll(pendingTracks)
        playSongQueue(firstSong, listOf(firstSong), false)
        firstSong.sourceUrl?.let { url ->
            recordRecentYouTubeSong(
                YouTubeSearchResult(
                    title = firstSong.title,
                    uploader = firstSong.artist,
                    url = url,
                    thumbnailUrl = firstSong.albumArtUri?.toString(),
                    durationText = ""
                )
            )
        }
        prefetchNextYouTubeTrack()
        prefetchNextYouTubeTrack()
    }

    fun prefetchNextYouTubeTrack() {
        if (pendingYouTubeQueue.isNotEmpty() && !isPrefetchingYouTube) {
            val nextTrack = pendingYouTubeQueue.removeAt(0)
            isPrefetchingYouTube = true
            viewModelScope.launch {
                val res = YouTubeHelper.extractSongFromUrl(nextTrack.url, fetchRelated = false)
                isPrefetchingYouTube = false
                res.onSuccess { (song, _) ->
                    mediaController?.let { controller ->
                        controller.addMediaItem(song.toMediaItem())
                        queueList.add(song)
                        persistQueue()
                    }
                }
            }
        }
    }

    fun playPendingYouTubeTrack(pendingIndex: Int) {
        if (pendingIndex in pendingYouTubeQueue.indices && !isPrefetchingYouTube) {
            val targetTrack = pendingYouTubeQueue.removeAt(pendingIndex)
            isPrefetchingYouTube = true
            Toast.makeText(context, "Cargando: ${targetTrack.title}", Toast.LENGTH_SHORT).show()
            viewModelScope.launch {
                val res = YouTubeHelper.extractSongFromUrl(targetTrack.url, fetchRelated = false)
                isPrefetchingYouTube = false
                res.onSuccess { (song, _) ->
                    mediaController?.let { controller ->
                        val insertIndex = controller.mediaItemCount
                        controller.addMediaItem(song.toMediaItem())
                        queueList.add(song)
                        controller.seekToDefaultPosition(insertIndex)
                        controller.play()
                        currentQueueIndex = insertIndex
                        currentSong = song
                        persistQueue()
                    }
                    prefetchNextYouTubeTrack()
                }.onFailure { err ->
                    Toast.makeText(context, YouTubeHelper.getFriendlyErrorMessage(err, context), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun playNextInQueue(songToInsert: Song) {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToInsert, listOf(songToInsert), false)
        } else {
            val insertIndex = (controller.currentMediaItemIndex + 1).coerceAtMost(controller.mediaItemCount)
            controller.addMediaItem(insertIndex, songToInsert.toMediaItem())
            if (insertIndex <= queueList.size) {
                queueList.add(insertIndex, songToInsert)
            } else {
                queueList.add(songToInsert)
            }
            persistQueue()
            Toast.makeText(context, "⏭ Siguiente: ${songToInsert.title}", Toast.LENGTH_SHORT).show()
        }
    }

    fun addToEndOfQueue(songToAdd: Song) {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToAdd, listOf(songToAdd), false)
        } else {
            controller.addMediaItem(songToAdd.toMediaItem())
            queueList.add(songToAdd)
            persistQueue()
            Toast.makeText(context, "➕ En cola: ${songToAdd.title}", Toast.LENGTH_SHORT).show()
        }
    }

    fun skipToQueueIndex(targetIndex: Int) {
        val controller = mediaController ?: return
        val targetSong = queueList.getOrNull(targetIndex) ?: return

        if (isStreamNeedingResolution(targetSong)) {
            val originalUrl = targetSong.sourceUrl
            if (originalUrl != null) {
                Toast.makeText(context, "Cargando: ${targetSong.title}", Toast.LENGTH_SHORT).show()
                viewModelScope.launch {
                    val res = YouTubeHelper.extractSongFromUrl(originalUrl, fetchRelated = false)
                    res.onSuccess { (extractedSong, _) ->
                        val resolved = targetSong.copy(uri = extractedSong.uri)
                        if (targetIndex in queueList.indices) {
                            queueList[targetIndex] = resolved
                        }
                        if (targetIndex < controller.mediaItemCount) {
                            try {
                                controller.replaceMediaItem(targetIndex, resolved.toMediaItem())
                            } catch (_: NoSuchMethodError) {
                                controller.removeMediaItem(targetIndex)
                                controller.addMediaItem(targetIndex, resolved.toMediaItem())
                            }
                        }
                        controller.seekToDefaultPosition(targetIndex)
                        controller.play()
                        currentQueueIndex = targetIndex
                        currentSong = resolved
                        currentPosition = 0L
                        persistQueue()
                        preResolveNextQueueTrack(targetIndex + 1)
                    }.onFailure { err ->
                        Toast.makeText(context, YouTubeHelper.getFriendlyErrorMessage(err, context), Toast.LENGTH_SHORT).show()
                    }
                }
                return
            }
        }

        if (targetIndex in 0 until controller.mediaItemCount) {
            controller.seekToDefaultPosition(targetIndex)
            controller.play()
            currentQueueIndex = targetIndex
            currentSong = targetSong
            currentPosition = 0L
            persistQueue()
            preResolveNextQueueTrack(targetIndex + 1)
        }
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
                Toast.makeText(context, "Movida a siguiente", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun removeQueueItem(indexToRemove: Int) {
        mediaController?.let { controller ->
            if (indexToRemove in 0 until controller.mediaItemCount && indexToRemove != controller.currentMediaItemIndex) {
                controller.removeMediaItem(indexToRemove)
                if (indexToRemove in queueList.indices) {
                    queueList.removeAt(indexToRemove)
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

        // Si ExoPlayer está vacío pero hay una canción restaurada en pantalla
        if (controller.mediaItemCount == 0 && currentSong != null) {
            val song = currentSong!!
            controller.setMediaItem(song.toMediaItem(), currentPosition)
            controller.prepare()
            controller.volume = 1f
            controller.play()
            isPlaying = true
            return
        }

        if (controller.isPlaying) {
            controller.pause()
            isPlaying = false
        } else {
            controller.volume = 1f
            controller.play()
            isPlaying = true
        }
    }

    fun skipToNextTrack() {
        val controller = mediaController ?: return
        val nextIdx = currentQueueIndex + 1
        if (nextIdx in queueList.indices) {
            skipToQueueIndex(nextIdx)
        } else if (pendingYouTubeQueue.isNotEmpty()) {
            playPendingYouTubeTrack(0)
        } else if (repeatMode == Player.REPEAT_MODE_ALL && queueList.isNotEmpty()) {
            skipToQueueIndex(0)
        }
    }

    fun skipToPreviousTrack() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3000L || !controller.hasPreviousMediaItem()) {
            controller.seekTo(0L)
        } else {
            controller.seekToPreviousMediaItem()
        }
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

        mediaController?.let { controller ->
            if (pendingYouTubeQueue.isNotEmpty()) {
                controller.shuffleModeEnabled = false
                if (newShuffle) {
                    pendingYouTubeQueue.shuffle()
                    Toast.makeText(context, "🔀 Playlist barajada", Toast.LENGTH_SHORT).show()
                }
            } else {
                controller.shuffleModeEnabled = newShuffle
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

        mediaController?.let { controller ->
            if (pendingYouTubeQueue.isNotEmpty()) {
                controller.repeatMode = if (newMode == Player.REPEAT_MODE_ONE) {
                    Player.REPEAT_MODE_ONE
                } else {
                    Player.REPEAT_MODE_OFF
                }
            } else {
                controller.repeatMode = newMode
            }
        }
    }

    // --- ACCIONES DSP ---

    fun applyCurrentDspToHardware() {
        PlaybackService.rubberBandProcessor?.let { dsp ->
            dsp.setTempo(speed)
            dsp.setPitchSemiTones(pitchSemiTones)
            dsp.setFormantPreserved(isFormantPreserved)
            dsp.setTransientMode(transientMode)
            dsp.updateReverb(0.65f, 0.25f, reverbWet)
        }
        PlaybackService.preAmpProcessor?.setGain(preAmpGainDb)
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
        PlaybackService.rubberBandProcessor?.setTempo(newSpeed)
        persistDspSettings()
    }

    fun updatePitch(newPitch: Float) {
        pitchSemiTones = newPitch
        if (isVinylLinked) {
            speed = (2.0.pow(newPitch.toDouble() / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            PlaybackService.rubberBandProcessor?.setTempo(speed)
        }
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        persistDspSettings()
    }

    fun updateReverb(newReverb: Float) {
        reverbWet = newReverb
        PlaybackService.rubberBandProcessor?.updateReverb(0.65f, 0.25f, newReverb)
        persistDspSettings()
    }

    fun toggleVinylLinked() {
        isVinylLinked = !isVinylLinked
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
        PlaybackService.rubberBandProcessor?.setTempo(newSpeed)
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        PlaybackService.rubberBandProcessor?.updateReverb(0.65f, 0.25f, newReverb)
        persistDspSettings()
    }

    // --- ACCIONES LOOPER A-B ---

    fun setLoopA() {
        loopA = currentPosition
    }

    fun setLoopB() {
        loopB = currentPosition
        isLoopActive = (loopA != null && currentPosition > loopA!!)
    }

    fun toggleLoop() {
        isLoopActive = !isLoopActive
    }

    fun clearLoop() {
        loopA = null
        loopB = null
        isLoopActive = false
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
        Toast.makeText(context, "🌙 Apagado en $minutes minutos", Toast.LENGTH_SHORT).show()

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
                Toast.makeText(context, "🌙 Música pausada por temporizador", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun setSleepTimerEndOfSong() {
        cancelSleepTimer()
        isSleepTimerAtEndOfSong = true
        Toast.makeText(context, "🌙 Se apagará al terminar esta canción", Toast.LENGTH_SHORT).show()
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
            val exists = favoriteSongs.any { it.id == song.id }
            val updatedList = if (exists) {
                favoriteSongs.filter { it.id != song.id }
            } else {
                favoriteSongs + song
            }
            settingsDataStore.saveFavorites(updatedList)
            if (currentSong?.id == song.id) {
                isCurrentSongFavorite = !exists
            }
            Toast.makeText(
                context,
                if (!exists) "❤️ Agregada a favoritos" else "🤍 Eliminada de favoritos",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // --- ACCIONES DE CACHÉ DE YOUTUBE ---

    fun refreshCacheSize() {
        val bytes = PlaybackService.getCacheSizeBytes(context)
        val mb = (bytes / (1024.0 * 1024.0)).toFloat()
        cacheUsedMb = mb
        cacheSizeFormatted = "%.1f MB / %d MB".format(mb, cacheMaxMb)
    }

    fun updateCacheMaxMb(mb: Int) {
        cacheMaxMb = mb
        viewModelScope.launch {
            settingsDataStore.saveCacheMaxMb(mb)
            PlaybackService.reconfigureCacheLimit(context, mb)
            refreshCacheSize()
        }
    }

    fun clearYouTubeCache() {
        PlaybackService.clearCache()
        refreshCacheSize()
        Toast.makeText(context, "Caché de YouTube vaciado", Toast.LENGTH_SHORT).show()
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
        viewModelScope.launch {
            settingsDataStore.savePlaylists(playlists.toList())
        }
        Toast.makeText(context, "Playlist \"$clean\" creada", Toast.LENGTH_SHORT).show()
    }

    fun renamePlaylist(id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        val idx = playlists.indexOfFirst { it.id == id }
        if (idx != -1) {
            playlists[idx] = playlists[idx].copy(name = clean)
            viewModelScope.launch {
                settingsDataStore.savePlaylists(playlists.toList())
            }
            Toast.makeText(context, "Playlist renombrada", Toast.LENGTH_SHORT).show()
        }
    }

    fun deletePlaylist(id: String) {
        playlists.removeAll { it.id == id }
        viewModelScope.launch {
            settingsDataStore.savePlaylists(playlists.toList())
        }
        Toast.makeText(context, "Playlist eliminada", Toast.LENGTH_SHORT).show()
    }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1) {
            val current = playlists[idx]
            if (current.songs.none { it.id == song.id }) {
                playlists[idx] = current.copy(songs = current.songs + song)
                viewModelScope.launch {
                    settingsDataStore.savePlaylists(playlists.toList())
                }
                Toast.makeText(context, "Agregada a \"${current.name}\"", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Ya está en \"${current.name}\"", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun removeSongFromPlaylist(playlistId: String, songId: Long) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1) {
            val current = playlists[idx]
            playlists[idx] = current.copy(songs = current.songs.filter { it.id != songId })
            viewModelScope.launch {
                settingsDataStore.savePlaylists(playlists.toList())
            }
        }
    }

    fun importYouTubePlaylist(url: String, onComplete: ((Boolean, String) -> Unit)? = null) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            onComplete?.invoke(false, "El enlace está vacío")
            return
        }
        viewModelScope.launch {
            Toast.makeText(context, "Extrayendo playlist de YouTube...", Toast.LENGTH_SHORT).show()
            val res = YouTubeHelper.extractPlaylist(cleanUrl)
            res.onSuccess { ytPlaylist ->
                val playlistSongs = ytPlaylist.tracks.map { track ->
                    Song(
                        id = track.url.hashCode().toLong(),
                        title = track.title,
                        artist = track.uploader,
                        uri = Uri.parse(track.url),
                        albumArtUri = track.thumbnailUrl?.let { Uri.parse(it) },
                        sourceUrl = track.url
                    )
                }
                val newPlaylist = Playlist(
                    name = ytPlaylist.title.takeIf { it.isNotBlank() } ?: "YouTube Playlist",
                    songs = playlistSongs
                )
                playlists.add(0, newPlaylist)
                settingsDataStore.savePlaylists(playlists.toList())
                onComplete?.invoke(true, "Playlist \"${newPlaylist.name}\" importada con ${playlistSongs.size} canciones")
            }.onFailure { err ->
                onComplete?.invoke(false, YouTubeHelper.getFriendlyErrorMessage(err, context))
            }
        }
    }
}