package com.example.musiczui.ui.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.example.musiczui.ui.theme.CyanNeon
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.util.formatTimeMs

@Composable
fun PlayerTransportBar(
    isPlaying: Boolean,
    currentPosition: Long,
    totalDuration: Long,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }

    val displayTime = if (isScrubbing) scrubPosition.toLong() else currentPosition
    val formattedCurrentTime = remember(displayTime / 1000) {
        formatTimeMs(displayTime)
    }
    val formattedTotalDuration = remember(totalDuration / 1000) {
        formatTimeMs(totalDuration)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Barra de Progreso y Tiempos
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formattedCurrentTime,
                style = MonospaceNumbers,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formattedTotalDuration,
                style = MonospaceNumbers,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
            valueRange = 0f..(if (totalDuration > 0) totalDuration.toFloat() else 1f),
            colors = SliderDefaults.colors(
                thumbColor = CyanNeon,
                activeTrackColor = CyanNeon,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
            )
        )

        Spacer(modifier = Modifier.height(4.dp))

        // Controles de Transporte (Thumb-Friendly)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shuffle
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

            // Anterior
            IconButton(
                onClick = onPrevious,
                modifier = Modifier.size(52.dp)
            ) {
                Text("⏮", fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurface)
            }

            // Play / Pausa Principal (Botón Grande)
            Button(
                onClick = onTogglePlay,
                modifier = Modifier.size(68.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanNeon,
                    contentColor = Color(0xFF0A0C10)
                ),
                contentPadding = PaddingValues(0.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                    modifier = Modifier.size(36.dp)
                )
            }

            // Siguiente
            IconButton(
                onClick = onNext,
                modifier = Modifier.size(52.dp)
            ) {
                Text("⏭", fontSize = 24.sp, color = MaterialTheme.colorScheme.onSurface)
            }

            // Repetición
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

        // Subtítulo de modo de reproducción
        Text(
            text = buildString {
                append(if (isShuffleEnabled) "Aleatorio" else "Secuencial")
                append(" • ")
                append(
                    when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> "Repitiendo pista"
                        Player.REPEAT_MODE_ALL -> "Repitiendo cola"
                        else -> "Sin repetición"
                    }
                )
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        )
    }
}

