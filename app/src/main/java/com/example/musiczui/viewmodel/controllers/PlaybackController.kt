package com.example.musiczui.viewmodel.controllers

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.musiczui.PlaybackService
import com.example.musiczui.SoundCloudClient
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.Song
import com.example.musiczui.model.WaveformData
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.LocalWaveformExtractor
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.util.WAVEFORM_BAR_COUNT
import com.example.musiczui.util.isSameTrackAs
import com.example.musiczui.util.toMediaItem
import com.example.musiczui.util.toSong
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

@Stable
class PlaybackController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsDataStore: SettingsDataStore,
    private val isPlayerSheetOpenProvider: () -> Boolean,
    private val isExtractingRemoteStreamProvider: () -> Boolean,
    private val currentDspSpeedProvider: () -> Float,
    private val onApplyDspToHardware: () -> Unit,
    private val onCurrentSongChanged: (Song?) -> Unit,
    private val onRecordGlobalHistory: (Song) -> Unit,
    private val onRecordRecentRemoteSong: (YouTubeSearchResult) -> Unit,
    private val onRefreshCacheSize: () -> Unit
) {
    // Controlador Media3 y token
    private var mediaController: MediaController? = null
    internal val activeMediaController: MediaController? get() = mediaController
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
        get() = isPlaybackBuffering || isLoadingDirectTrack || isExtractingRemoteStreamProvider()

    private var isUiForeground: Boolean = true
    private val tickerActiveFlow = MutableStateFlow(false)

    // Bucles A-B
    var loopA by mutableStateOf<Long?>(null)
        private set

    var loopB by mutableStateOf<Long?>(null)
        private set

    var isLoopActive by mutableStateOf(false)
        private set

    var liveAudioLevel by mutableFloatStateOf(0f)
        private set

    var playbackOrigin by mutableStateOf<PlaybackOrigin?>(settingsDataStore.getSavedPlaybackOriginSync())
        private set

    // --- FORMA DE ONDA REAL (SOUNDCLOUD / LOCAL) ---
    var currentWaveform by mutableStateOf<WaveformData?>(null)
        private set
    private var waveformLoadJob: Job? = null

    private var lastSavedTickerSec = 0L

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
                onCurrentSongChanged(resolvedSong)
                clearLoop()
                if (!stopForSleepTimer) {
                    recordAffinityForSong(settingsDataStore, resolvedSong, deltaScore = 1.0, isPlay = true)
                    onRecordGlobalHistory(resolvedSong)
                    resolvedSong.sourceUrl?.let { url ->
                        onRecordRecentRemoteSong(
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
            onRefreshCacheSize()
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

    fun start() {
        loadSavedPlaybackModes()
        connectMediaController()
        startProgressTicker()
        restoreLastSession()
    }

    fun release() {
        mediaController?.removeListener(playerListener)
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }

    private fun loadSavedPlaybackModes() {
        scope.launch {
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
        persistQueueJob = scope.launch {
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
        onCurrentSongChanged(currentSong)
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
                        onApplyDspToHardware()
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

    fun refreshTickerAndMetering() {
        val shouldTick = isPlaying && (isUiForeground || isLoopActive)
        tickerActiveFlow.value = shouldTick
        val shouldMeter = isUiForeground && isPlayerSheetOpenProvider() && isPlaying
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
        scope.launch {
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
                    liveAudioLevel = if (isPlayerSheetOpenProvider()) {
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
                            scope.launch(Dispatchers.IO) {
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
                    delay(if (isPlayerSheetOpenProvider()) 70L else 150L)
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
        scope.launch {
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

                onCurrentSongChanged(currentSong)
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
                onCurrentSongChanged(restoredSong)
            }

            // Precarga en ExoPlayer si el MediaController ya conectó
            loadWaveformForSong(currentSong)
            prepareRestoredTrackInPlayer()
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
        scope.launch { settingsDataStore.saveShuffleEnabled(shuffleStart) }

        val targetSpeed = currentDspSpeedProvider()
        mediaController?.let { controller ->
            val mediaItems = effectiveQueue.map { it.toMediaItem() }
            controller.shuffleModeEnabled = false
            syncControllerRepeatMode(controller)

            controller.setMediaItems(mediaItems, startIndex, 0L)
            if (abs(controller.playbackParameters.speed - targetSpeed) > 0.001f) {
                controller.setPlaybackSpeed(targetSpeed)
            }
            controller.prepare()
            controller.play()
            isPlaying = true
        }
        persistQueue()

        scope.launch {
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
        onCurrentSongChanged(selectedSong)
        onRecordGlobalHistory(selectedSong)

        selectedSong.sourceUrl?.let { url ->
            onRecordRecentRemoteSong(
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
            prefetchJob = scope.launch {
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
            SpatialToastManager.show("No se puede reproducir \"$shortTitle\" ($reason), saltando…")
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
            pendingPlayJob = scope.launch {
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
            pendingPlayJob = scope.launch {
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
        SpatialToastManager.show("No se puede reproducir \"$shortTitle\" ($reason)" + if (canSkip) ", saltando…" else "")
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
        onApplyDspToHardware()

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
        pendingPlayJob = scope.launch {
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
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                if (activeEpoch == queueEpoch) {
                    isLoadingDirectTrack = false
                }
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
        waveformLoadJob = scope.launch {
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

        scope.launch(Dispatchers.IO) {
            runCatching {
                if (nextIsSc) {
                    SoundCloudClient.getOrFetchWaveformPeaks(nextUrl, WAVEFORM_BAR_COUNT)
                } else {
                    LocalWaveformExtractor.extractWaveform(context, nextSong.id, nextSong.uri, WAVEFORM_BAR_COUNT)
                }
            }
        }
    }

    fun updatePlaybackOrigin(origin: PlaybackOrigin) {
        playbackOrigin = origin
        settingsDataStore.savePlaybackOriginSync(origin)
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
        scope.launch { settingsDataStore.saveShuffleEnabled(newShuffle) }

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
        scope.launch { settingsDataStore.saveRepeatMode(newMode) }

        syncControllerRepeatMode()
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

    // --- ACCIONES DEL TEMPORIZADOR DE APAGADO ---

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val totalSeconds = minutes * 60L
        sleepTimerRemainingSeconds = totalSeconds
        isSleepTimerAtEndOfSong = false
        SpatialToastManager.show("🌙 Apagado en $minutes minutos")

        sleepTimerJob = scope.launch {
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
}
