package com.example.musiczui.ui.player.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.musiczui.model.Song
import com.example.musiczui.ui.theme.AmberStudio
import com.example.musiczui.ui.theme.CoralPink
import com.example.musiczui.ui.theme.CyanNeon
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ArtworkDeck(
    song: Song,
    isPlaying: Boolean,
    isFavorite: Boolean,
    dominantColor: Color,
    currentPosition: Long = 0L,
    totalDuration: Long = 0L,
    onSeek: (Long) -> Unit = {},
    onToggleFavorite: (Song) -> Unit,
    onApplyPreset: (Float, Float, Float) -> Unit,
    onOpenDspStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentPosState by rememberUpdatedState(currentPosition)
    val durationState by rememberUpdatedState(totalDuration)
    val onSeekState by rememberUpdatedState(onSeek)

    val coroutineScope = rememberCoroutineScope()
    var seekJob by remember { mutableStateOf<Job?>(null) }
    var seekSide by remember { mutableStateOf<String?>(null) }
    var tapStreak by remember { mutableIntStateOf(0) }
    var accumulatedSeconds by remember { mutableIntStateOf(0) }
    var showSeekRipple by remember { mutableStateOf(false) }
    var baseSeekPosition by remember { mutableStateOf<Long?>(null) }
    var lastTapTime by remember { mutableStateOf(0L) }
    var lastTapSide by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(song.id) {
        seekJob?.cancel()
        seekJob = null
        showSeekRipple = false
        accumulatedSeconds = 0
        tapStreak = 0
        seekSide = null
        baseSeekPosition = null
        lastTapTime = 0L
        lastTapSide = null
    }

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.90f,
        animationSpec = tween(durationMillis = 350),
        label = "coverScale"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Carátula con Glow Ambiental Suave
        Box(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .aspectRatio(1f)
                .scale(coverScale),
            contentAlignment = Alignment.Center
        ) {
            // Fondo de resplandor
            Box(
                modifier = Modifier
                    .fillMaxSize(0.92f)
                    .shadow(32.dp, RoundedCornerShape(28.dp), ambientColor = dominantColor, spotColor = dominantColor)
                .background(dominantColor.copy(alpha = 0.25f), RoundedCornerShape(28.dp))
            )

            // Carátula principal con soporte para doble toque de salto
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .pointerInput(song.id) {
                        detectTapGestures(
                            onTap = { offset ->
                                val isLeft = offset.x < size.width / 2f
                                val side = if (isLeft) "left" else "right"
                                val now = System.currentTimeMillis()

                                val isRippleActive = showSeekRipple && seekSide == side
                                val isDoubleTap = !showSeekRipple && lastTapSide == side && (now - lastTapTime) <= 400L

                                if (isRippleActive || isDoubleTap) {
                                    seekJob?.cancel()

                                    val base = if (isRippleActive && baseSeekPosition != null) {
                                        tapStreak++
                                        baseSeekPosition!!
                                    } else {
                                        seekSide = side
                                        tapStreak = 1
                                        val current = currentPosState
                                        baseSeekPosition = current
                                        current
                                    }

                                    val sec = when (tapStreak) {
                                        1 -> 5
                                        2 -> 10
                                        3 -> 20
                                        else -> 20 + (tapStreak - 3) * 10
                                    }

                                    accumulatedSeconds = if (isLeft) -sec else sec
                                    showSeekRipple = true
                                    lastTapTime = now
                                    lastTapSide = side

                                    val total = durationState
                                    val maxDuration = if (total > 0L) total else Long.MAX_VALUE
                                    val targetMs = (base + accumulatedSeconds * 1000L).coerceIn(0L, maxDuration)
                                    onSeekState(targetMs)

                                    seekJob = coroutineScope.launch {
                                        delay(850L)
                                        showSeekRipple = false
                                        accumulatedSeconds = 0
                                        tapStreak = 0
                                        seekSide = null
                                        baseSeekPosition = null
                                        lastTapTime = 0L
                                        lastTapSide = null
                                    }
                                } else {
                                    if (showSeekRipple) {
                                        seekJob?.cancel()
                                        showSeekRipple = false
                                        accumulatedSeconds = 0
                                        tapStreak = 0
                                        seekSide = null
                                        baseSeekPosition = null
                                    }
                                    lastTapTime = now
                                    lastTapSide = side
                                }
                            }
                        )
                    },
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("🎵", fontSize = 48.sp)
                    AsyncImage(
                        model = song.albumArtUri,
                        contentDescription = song.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )

                    // Overlay animado de salto estilo YouTube Music
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSeekRipple,
                        enter = fadeIn() + scaleIn(initialScale = 0.85f),
                        exit = fadeOut() + scaleOut(targetScale = 1.05f),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val isLeft = seekSide == "left"
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        colors = if (isLeft) listOf(
                                            Color.Black.copy(alpha = 0.70f),
                                            Color.Black.copy(alpha = 0.30f),
                                            Color.Transparent
                                        ) else listOf(
                                            Color.Transparent,
                                            Color.Black.copy(alpha = 0.30f),
                                            Color.Black.copy(alpha = 0.70f)
                                        )
                                    )
                                ),
                            contentAlignment = if (isLeft) Alignment.CenterStart else Alignment.CenterEnd
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = if (isLeft) "⏪" else "⏩",
                                    fontSize = 28.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (isLeft) "$accumulatedSeconds s" else "+$accumulatedSeconds s",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Fila de Metadata (Título + Artista + Favorito)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = { onToggleFavorite(song) }) {
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = if (isFavorite) "Quitar de favoritos" else "Guardar en favoritos",
                    tint = if (isFavorite) CoralPink else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Chips de Presets Rápidos
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SuggestionChip(
                onClick = { onApplyPreset(1.0f, 0f, 0f) },
                label = { Text("Original") },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    labelColor = MaterialTheme.colorScheme.onSurface
                )
            )
            SuggestionChip(
                onClick = { onApplyPreset(1.15f, 2.0f, 0f) },
                label = { Text("⚡ Nightcore") },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    labelColor = CyanNeon
                )
            )
            SuggestionChip(
                onClick = { onApplyPreset(0.85f, -2.0f, 0.35f) },
                label = { Text("🌊 Slowed + Reverb") },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    labelColor = AmberStudio
                )
            )
            SuggestionChip(
                onClick = { onApplyPreset(1.0f, -0.32f, 0f) },
                label = { Text("✨ 432 Hz") },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    labelColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Botón directo para saltar al Rack DSP
        FilledTonalButton(
            onClick = onOpenDspStudio,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = "Abrir Rack de Efectos DSP",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

