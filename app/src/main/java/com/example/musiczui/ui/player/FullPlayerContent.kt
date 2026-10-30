package com.example.musiczui.ui.player

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.formatTimeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.filled.Favorite

@Composable
fun FullPlayerContent(
    song: Song,
    isPlaying: Boolean,
    currentPosition: Long,
    totalDuration: Long,
    isFavorite: Boolean = false,              // <-- Nuevo parámetro
    onToggleFavorite: (Song) -> Unit = {},
    speed: Float,
    pitchSemiTones: Float,
    reverbWet: Float,
    isVinylLinked: Boolean,
    isFormantPreserved: Boolean,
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

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }
    var showQueueTab by remember { mutableStateOf(false) }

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

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.88f,
        animationSpec = tween(durationMillis = 350),
        label = "coverScale"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        dominantColor.copy(alpha = 0.5f),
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
            // Selector superior con scroll horizontal para que no corte botones
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !showQueueTab,
                    onClick = { showQueueTab = false },
                    label = { Text("🎛️ Controles", style = MaterialTheme.typography.bodySmall) }
                )
                FilterChip(
                    selected = showQueueTab,
                    onClick = { showQueueTab = true },
                    label = { Text("📋 Cola (${queueList.size})", style = MaterialTheme.typography.bodySmall) }
                )
                FilterChip(
                    selected = sleepTimerRemainingSeconds != null || isSleepTimerAtEndOfSong,
                    onClick = onOpenSleepTimer,
                    label = {
                        val timerLabel = when {
                            sleepTimerRemainingSeconds != null -> "🌙 ${formatTimeMs(sleepTimerRemainingSeconds * 1000L)}"
                            isSleepTimerAtEndOfSong -> "🌙 Fin tema"
                            else -> "🌙"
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

            if (showQueueTab) {
                QueueSheetView(
                    queueList = queueList,
                    currentQueueIndex = currentQueueIndex,
                    pendingYouTubeQueue = pendingYouTubeQueue,
                    onSelectQueueIndex = onSelectQueueIndex,
                    onSelectPendingTrack = onSelectPendingTrack,
                    onMoveToNext = onMoveQueueItemToNext,
                    onRemoveItem = onRemoveQueueItem
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(185.dp)
                            .scale(coverScale)
                            .shadow(16.dp, RoundedCornerShape(20.dp))
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = song.albumArtUri,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Text("🎵", style = MaterialTheme.typography.displayMedium)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }

                        IconButton(onClick = { onToggleFavorite(song) }) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = if (isFavorite) "Quitar de favoritos" else "Guardar en favoritos",
                                tint = if (isFavorite) Color(0xFFE91E63) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SuggestionChip(
                            onClick = { onApplyPreset(1.0f, 0f, 0f) },
                            label = { Text("Original") }
                        )
                        SuggestionChip(
                            onClick = { onApplyPreset(1.15f, 2.0f, 0f) },
                            label = { Text("⚡ Nightcore") }
                        )
                        SuggestionChip(
                            onClick = { onApplyPreset(0.85f, -2.0f, 0.35f) },
                            label = { Text("🌊 Slowed + Reverb") }
                        )
                        SuggestionChip(
                            onClick = { onApplyPreset(1.0f, -0.32f, 0f) },
                            label = { Text("✨ 432 Hz") }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val displayTime = if (isScrubbing) scrubPosition.toLong() else currentPosition
                    val formattedCurrentTime = remember(displayTime / 1000) {
                        formatTimeMs(displayTime)
                    }
                    val formattedTotalDuration = remember(totalDuration / 1000) {
                        formatTimeMs(totalDuration)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = formattedCurrentTime, style = MaterialTheme.typography.bodySmall)
                        Text(text = formattedTotalDuration, style = MaterialTheme.typography.bodySmall)
                    }

                    Slider(
                        value = if (totalDuration > 0) displayTime.toFloat().coerceIn(0f, totalDuration.toFloat()) else 0f,
                        onValueChange = {
                            isScrubbing = true
                            scrubPosition = it
                        },
                        onValueChangeFinished = {
                            onSeek(scrubPosition.toLong())
                            isScrubbing = false
                        },
                        valueRange = 0f..(if (totalDuration > 0) totalDuration.toFloat() else 1f)
                    )

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onSetLoopA) {
                                Text(if (loopA != null) "A: ${formatTimeMs(loopA)}" else "[ A ]")
                            }

                            TextButton(onClick = onSetLoopB) {
                                Text(if (loopB != null) "B: ${formatTimeMs(loopB)}" else "[ B ]")
                            }

                            FilterChip(
                                selected = isLoopActive,
                                onClick = onToggleLoop,
                                enabled = loopA != null && loopB != null && loopB > loopA,
                                label = { Text(if (isLoopActive) "🔁 Activo" else "Bucle A-B") }
                            )

                            if (loopA != null || loopB != null) {
                                TextButton(onClick = onClearLoop) {
                                    Text("Limpiar", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { onSpeedChange((speed - 0.05f).coerceAtLeast(0.5f)) }) {
                            Text("-0.05")
                        }

                        Text(
                            text = "Velocidad: ${"%.2f".format(speed)}x",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onSpeedChange(1f) }
                        )

                        TextButton(onClick = { onSpeedChange((speed + 0.05f).coerceAtMost(2.0f)) }) {
                            Text("+0.05")
                        }
                    }

                    Slider(
                        value = speed,
                        onValueChange = onSpeedChange,
                        valueRange = 0.5f..2.0f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { onPitchChange((pitchSemiTones - 0.1f).coerceAtLeast(-12f)) }) {
                            Text("-0.1")
                        }

                        Text(
                            text = "Pitch: ${if (pitchSemiTones > 0) "+" else ""}${"%.2f".format(pitchSemiTones)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onPitchChange(0f) }
                        )

                        TextButton(onClick = { onPitchChange((pitchSemiTones + 0.1f).coerceAtMost(12f)) }) {
                            Text("+0.1")
                        }
                    }

                    Slider(
                        value = pitchSemiTones,
                        onValueChange = onPitchChange,
                        valueRange = -12f..12f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        FilterChip(
                            selected = isVinylLinked,
                            onClick = onVinylLinkedToggle,
                            label = { Text("🔗 Modo Vinilo", style = MaterialTheme.typography.bodySmall) }
                        )
                        FilterChip(
                            selected = isFormantPreserved,
                            onClick = onFormantToggle,
                            label = { Text("🎙️ Voz Natural", style = MaterialTheme.typography.bodySmall) }
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reverb: ${(reverbWet * 100).toInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.clickable { onReverbChange(0f) }
                        )
                    }

                    Slider(
                        value = reverbWet,
                        onValueChange = onReverbChange,
                        valueRange = 0f..0.8f
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Pre-Amp / Ganancia (+/- 10 dB)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ganancia Pre-Amp: ${if (preAmpGainDb > 0) "+" else ""}${"%.1f".format(preAmpGainDb)} dB",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onPreAmpChange(0f) }
                        )
                        TextButton(onClick = { onPreAmpChange(0f) }) {
                            Text("0 dB", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Slider(
                        value = preAmpGainDb,
                        onValueChange = onPreAmpChange,
                        valueRange = -10.0f..10.0f
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = onShuffleToggle,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isShuffleEnabled)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    Color.Transparent
                            )
                        ) {
                            Text(
                                text = "🔀",
                                fontSize = 20.sp,
                                color = if (isShuffleEnabled)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.size(50.dp)
                        ) {
                            Text("⏮", style = MaterialTheme.typography.headlineMedium)
                        }

                        Button(
                            onClick = onTogglePlay,
                            modifier = Modifier.size(66.dp),
                            shape = RoundedCornerShape(33.dp),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(50.dp)
                        ) {
                            Text("⏭", style = MaterialTheme.typography.headlineMedium)
                        }

                        val repeatIcon = when (repeatMode) {
                            Player.REPEAT_MODE_ONE -> "🔂"
                            else -> "🔁"
                        }
                        val isRepeatActive = repeatMode != Player.REPEAT_MODE_OFF

                        FilledTonalIconButton(
                            onClick = onRepeatToggle,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isRepeatActive)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    Color.Transparent
                            )
                        ) {
                            Text(
                                text = repeatIcon,
                                fontSize = 20.sp,
                                color = if (isRepeatActive)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = buildString {
                            append(if (isShuffleEnabled) "Aleatorio activado" else "Orden secuencial")
                            append(" • ")
                            append(
                                when (repeatMode) {
                                    Player.REPEAT_MODE_ONE -> "Repitiendo 1 canción"
                                    Player.REPEAT_MODE_ALL -> "Repitiendo toda la cola"
                                    else -> "Sin repetición"
                                }
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
                    )
                }
            }
        }
    }
}