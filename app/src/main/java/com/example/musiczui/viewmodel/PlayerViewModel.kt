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
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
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

    private var activeToast: Toast? = null
    private var unshuffledQueue: List<Song> = emptyList()
    private var pendingPrefetchFailures = 0

    // --- ESTADOS DEL TEMPORIZADOR DE APAGADO ---
    var sleepTimerRemainingSeconds by mutableStateOf<Long?>(null)
        private set

    var isSleepTimerAtEndOfSong by mutableStateOf(false)
        private set

    val isSleepTimerActive: Boolean
        get() = sleepTimerRemainingSeconds != null || isSleepTimerAtEndOfSong

    private var sleepTimerJob: Job? = null
    private var persistQueueJob: Job? = null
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
    var syncingPlaylistIds by mutableStateOf<Set<String>>(emptySet())
        private set

    private var lastSavedTickerSec = 0L

    private fun showToast(message: String) {
        activeToast?.cancel()
        activeToast = Toast.makeText(context, message, Toast.LENGTH_SHORT).apply { show() }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            Log.w("Musiczui", "Error de reproducción (${error.errorCodeName}): ${error.message}")
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            currentPosition = 0L

            // Si estaba configurado apagar al terminar la canción actual:
            val stopForSleepTimer = isSleepTimerAtEndOfSong && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
            if (stopForSleepTimer) {
                mediaController?.pause()
                cancelSleepTimer()
                Toast.makeText(context, "🌙 Temporizador: Reproducción finalizada", Toast.LENGTH_SHORT).show()
            }

            mediaController?.let { controller ->
                currentQueueIndex = controller.currentMediaItemIndex.coerceAtLeast(0)
                val remainingInPlayer = controller.mediaItemCount - (currentQueueIndex + 1)
                if (!stopForSleepTimer && pendingYouTubeQueue.isNotEmpty() && remainingInPlayer < 2) {
                    prefetchNextYouTubeTrack()
                }
                persistQueue()
            }

            val nextId = mediaItem?.mediaId?.toLongOrNull()
            if (nextId != null) {
                val found = queueList.getOrNull(currentQueueIndex)?.takeIf { it.id == nextId }
                    ?: queueList.find { it.id == nextId }
                if (found != null) {
                    currentSong = found
                    isCurrentSongFavorite = favoriteSongs.any { it.id == found.id }
                    clearLoop()
                    if (!stopForSleepTimer) {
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
            refreshCacheSize()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                if (isSleepTimerAtEndOfSong) {
                    cancelSleepTimer()
                    Toast.makeText(context, "🌙 Temporizador: Reproducción finalizada", Toast.LENGTH_SHORT).show()
                    return
                }
                if (pendingYouTubeQueue.isNotEmpty()) {
                    playPendingYouTubeTrack(0, autoAdvanceSkipLimit = 3)
                }
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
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

            val savedShuffle = settingsDataStore.shuffleEnabledFlow.first()
            val savedRepeat = settingsDataStore.repeatModeFlow.first()
            isShuffleEnabled = savedShuffle
            repeatMode = savedRepeat
            mediaController?.let { controller ->
                if (pendingYouTubeQueue.isEmpty()) {
                    controller.repeatMode = savedRepeat
                }
            }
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
        isCurrentSongFavorite = currentSong?.let { song -> favoriteSongs.any { it.id == song.id } } ?: false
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
                        if (pendingYouTubeQueue.isEmpty()) {
                            controller.repeatMode = repeatMode
                        }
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
            .let { if (it >= 0) it else remaining.indexOfFirst { s -> s.id == anchorSong.id } }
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
            Toast.makeText(context, "Sin conexión: esta canción no está guardada en caché", Toast.LENGTH_SHORT).show()
            return
        }
        playSongQueueInternal(targetSong, queue, shuffleStart, clearPendingYouTube)
    }

    private fun playSongQueueInternal(
        selectedSong: Song,
        queue: List<Song>,
        shuffleStart: Boolean = false,
        clearPendingYouTube: Boolean = true
    ) {
        if (clearPendingYouTube) {
            pendingYouTubeQueue.clear()
        }
        unshuffledQueue = if (clearPendingYouTube) queue.toList() else emptyList()

        val effectiveQueue = if (shuffleStart && queue.size > 1) {
            buildShuffledQueue(selectedSong, queue)
        } else {
            queue
        }

        currentSong = selectedSong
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
            controller.repeatMode = if (!clearPendingYouTube && pendingYouTubeQueue.isNotEmpty() && repeatMode != Player.REPEAT_MODE_ONE) {
                Player.REPEAT_MODE_OFF
            } else {
                repeatMode
            }

            controller.setMediaItems(mediaItems, startIndex, 0L)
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
        pendingPrefetchFailures = 0
        playSongQueue(firstSong, listOf(firstSong), shuffleStart = false, clearPendingYouTube = false)
        prefetchNextYouTubeTrack()
    }

    fun prefetchNextYouTubeTrack() {
        if (pendingYouTubeQueue.isNotEmpty() && !isPrefetchingYouTube) {
            val nextTrack = pendingYouTubeQueue.removeAt(0)
            isPrefetchingYouTube = true
            viewModelScope.launch {
                var shouldTryNext = false
                try {
                    val res = YouTubeHelper.extractSongFromUrl(nextTrack.url, fetchRelated = false)
                    res.onSuccess { (song, _) ->
                        pendingPrefetchFailures = 0
                        mediaController?.let { controller ->
                            controller.addMediaItem(song.toMediaItem())
                            queueList.add(song)
                            persistQueue()
                        }
                    }.onFailure { err ->
                        shouldTryNext = handlePrefetchFailure(nextTrack.title, err)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w("Musiczui", "Fallo al pre-cargar siguiente pista: ${t.message}")
                    shouldTryNext = handlePrefetchFailure(nextTrack.title, t)
                } finally {
                    isPrefetchingYouTube = false
                }
                if (shouldTryNext) {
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
        if (pendingIndex in pendingYouTubeQueue.indices && !isPrefetchingYouTube) {
            val targetTrack = pendingYouTubeQueue.removeAt(pendingIndex)
            val hasCached = PlaybackService.hasAnyCachedData(context, targetTrack.url)
            if (hasCached && !YouTubeHelper.isNetworkAvailable(context)) {
                val cachedSong = Song(
                    id = targetTrack.url.hashCode().toLong(),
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
                    persistQueue()
                }
                return
            }

            isPrefetchingYouTube = true
            Toast.makeText(context, "Cargando: ${targetTrack.title}", Toast.LENGTH_SHORT).show()
            viewModelScope.launch {
                var shouldSkipToNext = false
                try {
                    val res = YouTubeHelper.extractSongFromUrl(targetTrack.url, fetchRelated = false)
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
                        shouldSkipToNext = handlePendingTrackFailure(targetTrack.title, err, autoAdvanceSkipLimit)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    shouldSkipToNext = handlePendingTrackFailure(targetTrack.title, t, autoAdvanceSkipLimit)
                } finally {
                    isPrefetchingYouTube = false
                }
                if (shouldSkipToNext) {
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
            Toast.makeText(context, "⏭ Siguiente: ${songToInsert.title}", Toast.LENGTH_SHORT).show()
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
            Toast.makeText(context, "➕ En cola: ${songToAdd.title}", Toast.LENGTH_SHORT).show()
        }
    }

    fun skipToQueueIndex(targetIndex: Int) {
        val controller = mediaController ?: return
        val targetSong = queueList.getOrNull(targetIndex) ?: return

        if (isOfflineUncached(targetSong)) {
            Toast.makeText(context, "Sin conexión: esta canción no está guardada en caché", Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(context, "Sin conexión: esta canción no está guardada en caché", Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(context, "Sin conexión: esta canción no está guardada en caché", Toast.LENGTH_SHORT).show()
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
            controller.seekToNextMediaItem()
            controller.play()
        } else if (pendingYouTubeQueue.isNotEmpty()) {
            playPendingYouTubeTrack(0, autoAdvanceSkipLimit = 3)
        } else if (repeatMode == Player.REPEAT_MODE_ALL && controller.mediaItemCount > 0) {
            controller.seekToDefaultPosition(0)
            controller.play()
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
                showToast("🔀 Cola aleatoria activada")
            } else {
                showToast("🔁 Modo aleatorio desactivado")
            }
            persistQueue()
            return
        }

        if (queueList.size <= 1) {
            showToast(if (newShuffle) "🔀 Aleatorio activado" else "🔁 Aleatorio desactivado")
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
            showToast("🔀 Cola aleatoria activada")
        } else {
            if (unshuffledQueue.isNotEmpty()) {
                val curIdx = (controller?.currentMediaItemIndex ?: currentQueueIndex)
                    .coerceIn(0, queueList.lastIndex)
                val activeSong = queueList[curIdx]
                val restoredIdx = unshuffledQueue.indexOfFirst { it.id == activeSong.id && it.uri == activeSong.uri }
                    .let { if (it >= 0) it else unshuffledQueue.indexOfFirst { s -> s.id == activeSong.id } }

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
            showToast("🔁 Orden secuencial restaurado")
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
        refreshCacheJob?.cancel()
        refreshCacheJob = viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                PlaybackService.getCacheSizeBytes(context)
            }
            val mb = (bytes / (1024.0 * 1024.0)).toFloat()
            cacheUsedMb = mb
            cacheSizeFormatted = "%.1f MB / %d MB".format(mb, cacheMaxMb)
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
            Toast.makeText(context, "Caché de YouTube vaciado", Toast.LENGTH_SHORT).show()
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
        viewModelScope.launch {
            settingsDataStore.savePlaylists(playlists.toList())
        }
        Toast.makeText(context, "Playlist \"$clean\" creada", Toast.LENGTH_SHORT).show()
    }

    fun createPlaylistAndAddSong(name: String, song: Song) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val newPlaylist = Playlist(name = clean, songs = listOf(song))
        playlists.add(0, newPlaylist)
        viewModelScope.launch {
            settingsDataStore.savePlaylists(playlists.toList())
        }
        Toast.makeText(context, "Playlist \"$clean\" creada y canción agregada", Toast.LENGTH_SHORT).show()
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
                playlists[idx] = current.copy(songs = listOf(song) + current.songs)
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

    private fun normalizePlaylistUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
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
        viewModelScope.launch {
            Toast.makeText(context, "Extrayendo playlist de YouTube...", Toast.LENGTH_SHORT).show()
            try {
                val res = YouTubeHelper.extractPlaylist(cleanUrl)
                res.onSuccess { ytPlaylist ->
                    val playlistSongs = ytPlaylist.tracks
                        .distinctBy { YouTubeHelper.extractVideoId(it.url) ?: it.url }
                        .map { it.toSong() }
                    val newPlaylist = Playlist(
                        name = ytPlaylist.title.takeIf { it.isNotBlank() } ?: "YouTube Playlist",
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
            onComplete?.invoke(false, "Esta playlist no tiene un enlace de YouTube vinculado")
            return
        }
        val targetUrl = normalizePlaylistUrl(rawTarget)
        if (!targetUrl.contains("list=")) {
            onComplete?.invoke(false, "El enlace no corresponde a una playlist de YouTube")
            return
        }
        if (syncingPlaylistIds.contains(playlistId)) return

        syncingPlaylistIds = syncingPlaylistIds + playlistId
        viewModelScope.launch {
            try {
                val res = YouTubeHelper.extractPlaylist(targetUrl)
                res.onSuccess { ytPlaylist ->
                    val curIdx = playlists.indexOfFirst { it.id == playlistId }
                    if (curIdx == -1) return@onSuccess

                    val current = playlists[curIdx]
                    val existingVideoIds = current.songs
                        .mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }
                        .toHashSet()
                    val existingUrls = current.songs.mapNotNull { it.sourceUrl }.toHashSet()
                    val existingIds = current.songs.map { it.id }.toHashSet()

                    val seenNewKeys = HashSet<String>()
                    val newSongs = ytPlaylist.tracks.mapNotNull { track ->
                        val vid = YouTubeHelper.extractVideoId(track.url)
                        val dedupKey = vid ?: track.url
                        val songId = track.url.hashCode().toLong()
                        val alreadyExists = (vid != null && vid in existingVideoIds) ||
                            track.url in existingUrls ||
                            songId in existingIds
                        if (alreadyExists || !seenNewKeys.add(dedupKey)) {
                            null
                        } else {
                            track.toSong()
                        }
                    }

                    val updatedSongs = if (newSongs.isNotEmpty()) {
                        newSongs + current.songs
                    } else {
                        current.songs
                    }
                    playlists[curIdx] = current.copy(
                        songs = updatedSongs,
                        sourceUrl = targetUrl,
                        lastSyncedAt = System.currentTimeMillis()
                    )
                    settingsDataStore.savePlaylists(playlists.toList())

                    val msg = if (newSongs.isEmpty()) {
                        "\"${current.name}\" ya está al día"
                    } else {
                        "🔄 +${newSongs.size} nuevas canciones en \"${current.name}\""
                    }
                    if (onComplete != null) {
                        onComplete.invoke(true, msg)
                    } else if (!silent || newSongs.isNotEmpty()) {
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