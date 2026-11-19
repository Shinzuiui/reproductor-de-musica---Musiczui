package com.example.musiczui.ui.player.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musiczui.data.LyricsHelper
import com.example.musiczui.data.LyricsResult
import com.example.musiczui.model.Song
import com.example.musiczui.ui.theme.CyanNeon

@Composable
fun LyricsDeck(
    song: Song,
    currentPosition: Long,
    totalDuration: Long,
    dominantColor: Color,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var lyricsResult by remember { mutableStateOf<LyricsResult?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var retryTrigger by remember(song.id) { mutableIntStateOf(0) }

    LaunchedEffect(song.id, song.title, song.artist, retryTrigger) {
        isLoading = true
        val durationSec = (totalDuration / 1000L).toInt()
        val result = LyricsHelper.getLyrics(
            title = song.title,
            artist = song.artist,
            durationSec = durationSec,
            forceRefresh = retryTrigger > 0
        )
        lyricsResult = result
        isLoading = false
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 380.dp, max = 560.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        dominantColor.copy(alpha = 0.22f),
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        MaterialTheme.colorScheme.surface
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoading -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        color = CyanNeon
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Buscando letras...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            lyricsResult?.isInstrumental == true -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text("🎸", fontSize = 48.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Tema instrumental",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Esta pista no tiene letra vocal registrada.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            lyricsResult?.syncedLyrics?.isNotEmpty() == true -> {
                val synced = lyricsResult!!.syncedLyrics
                val activeIndex = remember(currentPosition, synced) {
                    synced.indexOfLast { it.timeMs <= currentPosition + 250L }
                }

                val listState = rememberLazyListState()

                LaunchedEffect(activeIndex) {
                    if (activeIndex >= 0) {
                        listState.animateScrollToItem(
                            (activeIndex - 2).coerceAtLeast(0)
                        )
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    contentPadding = PaddingValues(top = 40.dp, bottom = 60.dp)
                ) {
                    itemsIndexed(
                        items = synced,
                        key = { idx, line -> "sync_${line.timeMs}_$idx" }
                    ) { index, line ->
                        val isActive = index == activeIndex
                        val isPast = index < activeIndex

                        val targetAlpha = if (isActive) 1.0f else if (isPast) 0.55f else 0.35f
                        val animatedAlpha by animateFloatAsState(
                            targetValue = targetAlpha,
                            animationSpec = tween(durationMillis = 200),
                            label = "lineAlpha"
                        )

                        Text(
                            text = line.text,
                            style = if (isActive)
                                MaterialTheme.typography.titleLarge
                            else
                                MaterialTheme.typography.titleMedium,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (isActive) CyanNeon else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                                .alpha(animatedAlpha)
                                .clickable { onSeek(line.timeMs) }
                        )
                    }
                }
            }

            lyricsResult?.plainLyrics?.isNotBlank() == true -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = lyricsResult!!.plainLyrics!!,
                        style = MaterialTheme.typography.bodyLarge,
                        lineHeight = 28.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text("📝", fontSize = 44.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Letras no disponibles",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "No se encontraron letras registradas para \"${song.title}\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { retryTrigger++ },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("🔄 Reintentar")
                    }
                }
            }
        }
    }
}

