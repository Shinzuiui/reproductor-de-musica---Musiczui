package com.example.musiczui.ui.player

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.player.components.ArtworkDeck
import com.example.musiczui.ui.player.components.DspStudioRack
import com.example.musiczui.ui.player.components.LyricsDeck
import com.example.musiczui.ui.player.components.PlayerTransportBar
import com.example.musiczui.util.formatTimeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PlayerViewTab {
    NOW_PLAYING,
    LYRICS,
    DSP_STUDIO,
    QUEUE
}

@Composable
fun FullPlayerContent(
    song: Song,
    isPlaying: Boolean,
    currentPosition: Long,
    totalDuration: Long,
    isFavorite: Boolean = false,
    onToggleFavorite: (Song) -> Unit = {},
    speed: Float,
    pitchSemiTones: Float,
    reverbWet: Float,
    isVinylLinked: Boolean,
    isFormantPreserved: Boolean,
    transientMode: Int = 1,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    queueList: List<Song>,
    currentQueueIndex: Int,
    pendingYouTubeQueue: List<YouTubeSearchResult> = emptyList(),
    paletteCache: MutableMap<Long, Color>,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onVinylLinkedToggle: () -> Unit,
    onFormantToggle: () -> Unit,
    onTransientModeChange: (Int) -> Unit = {},
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onApplyPreset: (Float, Float, Float) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onSelectPendingTrack: (Int) -> Unit = {},
    onMoveQueueItemToNext: (Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    loopA: Long?,
    loopB: Long?,
    isLoopActive: Boolean,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    sleepTimerRemainingSeconds: Long? = null,
    isSleepTimerAtEndOfSong: Boolean = false,
    onOpenSleepTimer: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    preAmpGainDb: Float = 0f,
    onPreAmpChange: (Float) -> Unit = {},
) {
    val context = LocalContext.current

    // Estado del Tab activo en el reproductor (Reproductor vs Rack DSP vs Cola)
    var selectedTab by remember { mutableStateOf(PlayerViewTab.NOW_PLAYING) }

    val defaultBgColor = MaterialTheme.colorScheme.surface
    var dominantColor by remember(song.id) {
        mutableStateOf(paletteCache[song.id] ?: defaultBgColor)
    }

    LaunchedEffect(song.id, song.albumArtUri) {
        if (paletteCache.containsKey(song.id)) {
            dominantColor = paletteCache[song.id]!!
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            val loader = ImageLoader(context)
            val req = ImageRequest.Builder(context)
                .data(song.albumArtUri)
                .allowHardware(false)
                .build()
            val result = loader.execute(req).drawable
            if (result is BitmapDrawable) {
                val palette = Palette.from(result.bitmap).generate()
                val colorInt = palette.dominantSwatch?.rgb
                    ?: palette.vibrantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                if (colorInt != null) {
                    val extractedColor = Color(colorInt)
                    paletteCache[song.id] = extractedColor
                    dominantColor = extractedColor
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        dominantColor.copy(alpha = 0.45f),
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header: Selector Superior de Modos (Estudio, Reproductor, Cola, Timer, EQ)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedTab == PlayerViewTab.NOW_PLAYING,
                    onClick = { selectedTab = PlayerViewTab.NOW_PLAYING },
                    label = { Text("🎵 Reproductor", style = MaterialTheme.typography.bodySmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                FilterChip(
                    selected = selectedTab == PlayerViewTab.LYRICS,
                    onClick = { selectedTab = PlayerViewTab.LYRICS },
                    label = { Text("📝 Letras", style = MaterialTheme.typography.bodySmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                FilterChip(
                    selected = selectedTab == PlayerViewTab.DSP_STUDIO,
                    onClick = { selectedTab = PlayerViewTab.DSP_STUDIO },
                    label = { Text("🎛️ DSP Studio", style = MaterialTheme.typography.bodySmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                FilterChip(
                    selected = selectedTab == PlayerViewTab.QUEUE,
                    onClick = { selectedTab = PlayerViewTab.QUEUE },
                    label = { Text("📋 Cola (${queueList.size})", style = MaterialTheme.typography.bodySmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                FilterChip(
                    selected = sleepTimerRemainingSeconds != null || isSleepTimerAtEndOfSong,
                    onClick = onOpenSleepTimer,
                    label = {
                        val timerLabel = when {
                            sleepTimerRemainingSeconds != null -> "🌙 ${formatTimeMs(sleepTimerRemainingSeconds * 1000L)}"
                            isSleepTimerAtEndOfSong -> "🌙 Fin tema"
                            else -> "🌙 Timer"
                        }
                        Text(timerLabel, style = MaterialTheme.typography.bodySmall)
                    }
                )
                FilterChip(
                    selected = false,
                    onClick = onOpenEqualizer,
                    label = { Text("🎚️ EQ", style = MaterialTheme.typography.bodySmall) }
                )
            }

            // Contenido según Tab Activo
            Crossfade(
                targetState = selectedTab,
                label = "PlayerTabTransition"
            ) { tab ->
                when (tab) {
                    PlayerViewTab.QUEUE -> {
                        QueueSheetView(
                            queueList = queueList,
                            currentQueueIndex = currentQueueIndex,
                            pendingYouTubeQueue = pendingYouTubeQueue,
                            onSelectQueueIndex = onSelectQueueIndex,
                            onSelectPendingTrack = onSelectPendingTrack,
                            onMoveToNext = onMoveQueueItemToNext,
                            onRemoveItem = onRemoveQueueItem
                        )
                    }

                    PlayerViewTab.LYRICS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 380.dp, max = 580.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LyricsDeck(
                                song = song,
                                currentPosition = currentPosition,
                                totalDuration = totalDuration,
                                dominantColor = dominantColor,
                                onSeek = onSeek,
                                modifier = Modifier.weight(1f)
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            PlayerTransportBar(
                                isPlaying = isPlaying,
                                currentPosition = currentPosition,
                                totalDuration = totalDuration,
                                isShuffleEnabled = isShuffleEnabled,
                                repeatMode = repeatMode,
                                onTogglePlay = onTogglePlay,
                                onPrevious = onPrevious,
                                onNext = onNext,
                                onSeek = onSeek,
                                onShuffleToggle = onShuffleToggle,
                                onRepeatToggle = onRepeatToggle
                            )
                        }
                    }

                    PlayerViewTab.NOW_PLAYING -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ArtworkDeck(
                                song = song,
                                isPlaying = isPlaying,
                                isFavorite = isFavorite,
                                dominantColor = dominantColor,
                                currentPosition = currentPosition,
                                totalDuration = totalDuration,
                                onSeek = onSeek,
                                onToggleFavorite = onToggleFavorite,
                                onApplyPreset = onApplyPreset,
                                onOpenDspStudio = { selectedTab = PlayerViewTab.DSP_STUDIO }
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            PlayerTransportBar(
                                isPlaying = isPlaying,
                                currentPosition = currentPosition,
                                totalDuration = totalDuration,
                                isShuffleEnabled = isShuffleEnabled,
                                repeatMode = repeatMode,
                                onTogglePlay = onTogglePlay,
                                onPrevious = onPrevious,
                                onNext = onNext,
                                onSeek = onSeek,
                                onShuffleToggle = onShuffleToggle,
                                onRepeatToggle = onRepeatToggle
                            )
                        }
                    }

                    PlayerViewTab.DSP_STUDIO -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            DspStudioRack(
                                speed = speed,
                                pitchSemiTones = pitchSemiTones,
                                reverbWet = reverbWet,
                                preAmpGainDb = preAmpGainDb,
                                isVinylLinked = isVinylLinked,
                                isFormantPreserved = isFormantPreserved,
                                transientMode = transientMode,
                                onSpeedChange = onSpeedChange,
                                onPitchChange = onPitchChange,
                                onReverbChange = onReverbChange,
                                onPreAmpChange = onPreAmpChange,
                                onVinylLinkedToggle = onVinylLinkedToggle,
                                onFormantToggle = onFormantToggle,
                                onTransientModeChange = onTransientModeChange,
                                loopA = loopA,
                                loopB = loopB,
                                isLoopActive = isLoopActive,
                                onSetLoopA = onSetLoopA,
                                onSetLoopB = onSetLoopB,
                                onToggleLoop = onToggleLoop,
                                onClearLoop = onClearLoop
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            // Transport bar disponible directamente en el estudio para escuchar cambios
                            PlayerTransportBar(
                                isPlaying = isPlaying,
                                currentPosition = currentPosition,
                                totalDuration = totalDuration,
                                isShuffleEnabled = isShuffleEnabled,
                                repeatMode = repeatMode,
                                onTogglePlay = onTogglePlay,
                                onPrevious = onPrevious,
                                onNext = onNext,
                                onSeek = onSeek,
                                onShuffleToggle = onShuffleToggle,
                                onRepeatToggle = onRepeatToggle
                            )
                        }
                    }
                }
            }
        }
    }
}
