package com.example.musiczui

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.player.FullPlayerContent
import com.example.musiczui.ui.player.MiniPlayerBar
import com.example.musiczui.ui.screens.AudioPermissionScreen
import com.example.musiczui.ui.screens.SongListScreen
import com.example.musiczui.ui.theme.MusiczuiTheme
import com.example.musiczui.util.toMediaItem
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.log2
import kotlin.math.pow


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

    LaunchedEffect(isPermissionGranted) {
        if (isPermissionGranted) {
            songList = withContext(Dispatchers.IO) {
                getLocalSongs(context)
            }
        }
    }

    if (!isPermissionGranted) {
        AudioPermissionScreen(
            onPermissionGranted = {
                isPermissionGranted = true
            }
        )
    } else {
        MusicPlayerContainer(allSongs = songList)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerContainer(allSongs: List<Song>) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val latestSongs by rememberUpdatedState(allSongs)

    var currentSong by remember { mutableStateOf<Song?>(null) }
    var showPlayerSheet by remember { mutableStateOf(false) }

    var mediaController by remember { mutableStateOf<MediaController?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var totalDuration by remember { mutableLongStateOf(0L) }

    // Estados de Cola, Shuffle y Repeat
    val queueList = remember { mutableStateListOf<Song>() }
    var currentQueueIndex by remember { mutableIntStateOf(0) }
    var isShuffleEnabled by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }

    val coroutineScope = rememberCoroutineScope()
    val pendingYouTubeQueue = remember { mutableStateListOf<YouTubeSearchResult>() }
    var isPrefetchingYouTube by remember { mutableStateOf(false) }

    // Estados persistentes de DSP
    var speed by remember { mutableFloatStateOf(1f) }
    var pitchSemiTones by remember { mutableFloatStateOf(0f) }
    var reverbWet by remember { mutableFloatStateOf(0f) }
    var isVinylLinked by remember { mutableStateOf(false) }
    var isFormantPreserved by remember { mutableStateOf(false) }

    // Caché en RAM de colores dominantes
    val paletteCache = remember { mutableStateMapOf<Long, Color>() }

    // Estados de repetición de bucle A-B
    var loopA by remember { mutableStateOf<Long?>(null) }
    var loopB by remember { mutableStateOf<Long?>(null) }
    var isLoopActive by remember { mutableStateOf(false) }

    // Inicia reproducción cargando la cola activa
    val playSongQueue: (Song, List<Song>, Boolean) -> Unit = { selectedSong, queue, shuffleStart ->
        currentSong = selectedSong
        loopA = null
        loopB = null
        isLoopActive = false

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
        }
    }

    // Función que precarga la siguiente canción en segundo plano para evitar silencios
    val prefetchNextYouTubeTrack: () -> Unit = {
        if (pendingYouTubeQueue.isNotEmpty() && !isPrefetchingYouTube) {
            val nextTrack = pendingYouTubeQueue.removeAt(0)
            isPrefetchingYouTube = true
            coroutineScope.launch {
                val res = YouTubeHelper.extractSongFromUrl(nextTrack.url, fetchRelated = false)
                isPrefetchingYouTube = false
                res.onSuccess { (song, _) ->
                    mediaController?.let { controller ->
                        controller.addMediaItem(song.toMediaItem())
                        queueList.add(song)
                    }
                }
            }
        }
    }

    val playPendingYouTubeTrack: (Int) -> Unit = { pendingIndex ->
        if (pendingIndex in pendingYouTubeQueue.indices && !isPrefetchingYouTube) {
            val targetTrack = pendingYouTubeQueue.removeAt(pendingIndex)
            isPrefetchingYouTube = true
            Toast.makeText(context, "Cargando: ${targetTrack.title}", Toast.LENGTH_SHORT).show()
            coroutineScope.launch {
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
                    }
                    prefetchNextYouTubeTrack()
                }.onFailure { err ->
                    Toast.makeText(context, "Error: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val skipToNextTrack: () -> Unit = {
        val controller = mediaController
        if (controller != null) {
            // Si ExoPlayer ya tiene la siguiente canción precargada en su memoria, avanza de inmediato
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
            }
            // Si la precarga aún no terminaba o estamos al final, extrae y reproduce la siguiente de la playlist
            else if (pendingYouTubeQueue.isNotEmpty()) {
                playPendingYouTubeTrack(0)
            }
            else if (repeatMode == Player.REPEAT_MODE_ALL && queueList.isNotEmpty()) {
                controller.seekToDefaultPosition(0)
                controller.play()
            }
        }
    }

    val skipToPreviousTrack: () -> Unit = {
        val controller = mediaController
        if (controller != null) {
            if (controller.currentPosition > 3000L || !controller.hasPreviousMediaItem()) {
                controller.seekTo(0L)
            } else {
                controller.seekToPreviousMediaItem()
            }
        }
    }

    val playYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit = { firstSong, pendingTracks ->
        pendingYouTubeQueue.clear()
        pendingYouTubeQueue.addAll(pendingTracks)
        playSongQueue(firstSong, listOf(firstSong), false)
        // Precarga de inmediato la segunda canción para que ExoPlayer no se detenga al terminar la primera
        prefetchNextYouTubeTrack()
        prefetchNextYouTubeTrack()
    }

    val playerListener = remember {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val controller = mediaController
                if (controller != null) {
                    currentQueueIndex = controller.currentMediaItemIndex.coerceAtLeast(0)

                    // Mantenemos siempre un colchón de 2 canciones precargadas por delante
                    val remainingInPlayer = controller.mediaItemCount - (currentQueueIndex + 1)
                    if (pendingYouTubeQueue.isNotEmpty() && remainingInPlayer < 2) {
                        prefetchNextYouTubeTrack()
                    }
                }
                val nextId = mediaItem?.mediaId?.toLongOrNull()
                if (nextId != null) {
                    val found = queueList.getOrNull(currentQueueIndex)?.takeIf { it.id == nextId }
                        ?: latestSongs.find { it.id == nextId }
                    if (found != null) {
                        currentSong = found
                        loopA = null
                        loopB = null
                        isLoopActive = false
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Si la canción actual terminó y ExoPlayer no tenía otra encolada de inmediato:
                if (playbackState == Player.STATE_ENDED) {
                    if (pendingYouTubeQueue.isNotEmpty()) {
                        playPendingYouTubeTrack(0)
                    } else if (repeatMode == Player.REPEAT_MODE_ALL && queueList.isNotEmpty()) {
                        mediaController?.seekToDefaultPosition(0)
                        mediaController?.play()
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
    }

    val applyPreset: (Float, Float, Float) -> Unit = { newSpeed, newPitch, newReverb ->
        speed = newSpeed
        pitchSemiTones = newPitch
        reverbWet = newReverb
        isVinylLinked = false
        PlaybackService.rubberBandProcessor?.setTempo(newSpeed)
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
        PlaybackService.rubberBandProcessor?.updateReverb(0.65f, 0.25f, newReverb)
    }

    val updateSpeed: (Float) -> Unit = { newSpeed ->
        speed = newSpeed
        if (isVinylLinked) {
            pitchSemiTones = (12.0 * log2(newSpeed.toDouble())).toFloat()
            PlaybackService.rubberBandProcessor?.setPitchSemiTones(pitchSemiTones)
        }
        PlaybackService.rubberBandProcessor?.setTempo(newSpeed)
    }

    val updatePitch: (Float) -> Unit = { newPitch ->
        pitchSemiTones = newPitch
        if (isVinylLinked) {
            speed = (2.0.pow(newPitch.toDouble() / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
            PlaybackService.rubberBandProcessor?.setTempo(speed)
        }
        PlaybackService.rubberBandProcessor?.setPitchSemiTones(newPitch)
    }

    val updateReverb: (Float) -> Unit = { newReverb ->
        reverbWet = newReverb
        PlaybackService.rubberBandProcessor?.updateReverb(0.65f, 0.25f, newReverb)
    }

    val toggleFormant: () -> Unit = {
        isFormantPreserved = !isFormantPreserved
        PlaybackService.rubberBandProcessor?.setFormantPreserved(isFormantPreserved)
    }

    val toggleShuffle: () -> Unit = {
        val newShuffle = !isShuffleEnabled
        isShuffleEnabled = newShuffle

        mediaController?.let { controller ->
            if (pendingYouTubeQueue.isNotEmpty()) {
                // En YouTube barajamos la lista en memoria; ExoPlayer debe reproducir secuencialmente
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

    val toggleRepeat: () -> Unit = {
        mediaController?.let { controller ->
            val newMode = when (repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            repeatMode = newMode

            if (pendingYouTubeQueue.isNotEmpty()) {
                // Si hay playlist de YouTube en curso, solo dejamos que ExoPlayer repita si es REPEAT_ONE
                // Para REPEAT_ALL, dejamos que STATE_ENDED controle la transición completa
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

    DisposableEffect(Unit) {
        var localFuture: ListenableFuture<MediaController>? = null
        try {
            val sessionToken = SessionToken(context.applicationContext, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context.applicationContext, sessionToken).buildAsync()
            localFuture = future

            future.addListener({
                try {
                    if (future.isDone && !future.isCancelled) {
                        val controller = future.get()
                        mediaController = controller
                        isShuffleEnabled = controller.shuffleModeEnabled
                        repeatMode = controller.repeatMode
                        controller.addListener(playerListener)
                    }
                } catch (e: Exception) {
                    Log.e("Musiczui", "Error conectando MediaController", e)
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (e: Exception) {
            Log.e("Musiczui", "Error creando SessionToken", e)
        }

        onDispose {
            try {
                mediaController?.removeListener(playerListener)
                mediaController = null
                localFuture?.let { MediaController.releaseFuture(it) }
            } catch (e: Exception) {
                Log.e("Musiczui", "Error liberando MediaController", e)
            }
        }
    }

    LaunchedEffect(mediaController, lifecycleOwner, isLoopActive, loopA, loopB) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                mediaController?.let { player ->
                    isPlaying = player.isPlaying
                    currentPosition = player.currentPosition
                    totalDuration = player.duration.coerceAtLeast(0L)
                    currentQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0)

                    if (isLoopActive && loopA != null && loopB != null && loopB!! > loopA!!) {
                        if (currentPosition >= loopB!! || currentPosition < loopA!!) {
                            player.seekTo(loopA!!)
                        }
                    }
                }
                delay(120)
            }
        }
    }

    // Inserta una canción justo después de la actual ("Reproducir a continuación" estilo YouTube)
    val playNextInQueue: (Song) -> Unit = { songToInsert ->
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToInsert, listOf(songToInsert), false)
            showPlayerSheet = true
        } else {
            val insertIndex = (controller.currentMediaItemIndex + 1).coerceAtMost(controller.mediaItemCount)
            controller.addMediaItem(insertIndex, songToInsert.toMediaItem())
            if (insertIndex <= queueList.size) {
                queueList.add(insertIndex, songToInsert)
            } else {
                queueList.add(songToInsert)
            }
            Toast.makeText(context, "⏭ Siguiente: ${songToInsert.title}", Toast.LENGTH_SHORT).show()
        }
    }

    // Agrega una canción al final de la cola actual
    val addToEndOfQueue: (Song) -> Unit = { songToAdd ->
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0 || currentSong == null) {
            playSongQueue(songToAdd, listOf(songToAdd), false)
            showPlayerSheet = true
        } else {
            controller.addMediaItem(songToAdd.toMediaItem())
            queueList.add(songToAdd)
            Toast.makeText(context, "➕ En cola: ${songToAdd.title}", Toast.LENGTH_SHORT).show()
        }
    }

    // Salta a un índice específico dentro de la cola actual
    val skipToQueueIndex: (Int) -> Unit = { targetIndex ->
        mediaController?.let { controller ->
            if (targetIndex in 0 until controller.mediaItemCount) {
                controller.seekToDefaultPosition(targetIndex)
                controller.play()
                currentQueueIndex = targetIndex
                queueList.getOrNull(targetIndex)?.let { currentSong = it }
            }
        }
    }

    // Mueve una canción de la cola para que suene inmediatamente después de la actual
    val moveQueueItemToNext: (Int) -> Unit = { fromIndex ->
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
                Toast.makeText(context, "Movida a siguiente", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Elimina una canción de la cola
    val removeQueueItem: (Int) -> Unit = { indexToRemove ->
        mediaController?.let { controller ->
            if (indexToRemove in 0 until controller.mediaItemCount && indexToRemove != controller.currentMediaItemIndex) {
                controller.removeMediaItem(indexToRemove)
                if (indexToRemove in queueList.indices) {
                    queueList.removeAt(indexToRemove)
                }
                currentQueueIndex = controller.currentMediaItemIndex
            }
        }
    }

    val togglePlayPause: () -> Unit = {
        mediaController?.let { controller ->
            if (controller.isPlaying) {
                controller.pause()
                isPlaying = false
            } else {
                controller.play()
                isPlaying = true
            }
        }
    }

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
                currentPlayingSongId = currentSong?.id,
                onSongSelected = { song, activeQueue ->
                    pendingYouTubeQueue.clear() // Limpia radio si se elige un tema local
                    playSongQueue(song, activeQueue, false)
                    showPlayerSheet = true
                },
                onPlayYouTubeWithQueue = { song, pending ->
                    playYouTubeWithQueue(song, pending)
                    showPlayerSheet = true
                },
                onShufflePlayAll = { activeQueue ->
                    if (activeQueue.isNotEmpty()) {
                        val randomSong = activeQueue.random()
                        playSongQueue(randomSong, activeQueue, true)
                        showPlayerSheet = true
                    }
                },
                onPlayNext = playNextInQueue,
                onAddToQueue = addToEndOfQueue
            )

            AnimatedVisibility(
                visible = currentSong != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                currentSong?.let { song ->
                    MiniPlayerBar(
                        song = song,
                        isPlaying = isPlaying,
                        currentPosition = currentPosition,
                        totalDuration = totalDuration,
                        onTogglePlay = togglePlayPause,
                        onNext = skipToNextTrack,
                        onClick = { showPlayerSheet = true }
                    )
                }
            }
        }

        if (showPlayerSheet && currentSong != null) {
            ModalBottomSheet(
                onDismissRequest = { showPlayerSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surface,
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                FullPlayerContent(
                    song = currentSong!!,
                    isPlaying = isPlaying,
                    currentPosition = currentPosition,
                    totalDuration = totalDuration,
                    speed = speed,
                    pitchSemiTones = pitchSemiTones,
                    reverbWet = reverbWet,
                    isVinylLinked = isVinylLinked,
                    isFormantPreserved = isFormantPreserved,
                    isShuffleEnabled = isShuffleEnabled,
                    repeatMode = repeatMode,
                    queueList = queueList,
                    currentQueueIndex = currentQueueIndex,
                    paletteCache = paletteCache,
                    onSpeedChange = updateSpeed,
                    onPitchChange = updatePitch,
                    onReverbChange = updateReverb,
                    onVinylLinkedToggle = { isVinylLinked = !isVinylLinked },
                    onFormantToggle = toggleFormant,
                    onShuffleToggle = toggleShuffle,
                    onRepeatToggle = toggleRepeat,
                    onApplyPreset = applyPreset,
                    onSelectQueueIndex = skipToQueueIndex,
                    onMoveQueueItemToNext = moveQueueItemToNext,
                    onRemoveQueueItem = removeQueueItem,
                    loopA = loopA,
                    loopB = loopB,
                    isLoopActive = isLoopActive,
                    onSetLoopA = { loopA = currentPosition },
                    onSetLoopB = { loopB = currentPosition; isLoopActive = (loopA != null && currentPosition > loopA!!) },
                    onToggleLoop = { isLoopActive = !isLoopActive },
                    onClearLoop = {
                        loopA = null
                        loopB = null
                        isLoopActive = false
                    },
                    pendingYouTubeQueue = pendingYouTubeQueue,
                    onSelectPendingTrack = playPendingYouTubeTrack,
                    onTogglePlay = togglePlayPause,
                    onPrevious = skipToPreviousTrack,
                    onNext = skipToNextTrack,
                    onSeek = { mediaController?.seekTo(it) }
                )
            }
        }
    }
}