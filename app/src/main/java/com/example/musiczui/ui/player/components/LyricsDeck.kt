package com.example.musiczui.ui.player.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musiczui.data.LyricsHelper
import com.example.musiczui.data.LyricsResult
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

@Composable
fun LyricsDeck(
    song: Song,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    dominantColor: Color,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val positionProviderState by rememberUpdatedState(positionProvider)
    val durationProviderState by rememberUpdatedState(durationProvider)
    var lyricsResult by remember { mutableStateOf<LyricsResult?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var retryTrigger by remember(song.id) { mutableIntStateOf(0) }

    LaunchedEffect(song.id, song.title, song.artist, retryTrigger) {
        isLoading = true
        val durationSec = (durationProviderState() / 1000L).toInt()
        val result = LyricsHelper.getLyrics(
            title = song.title,
            artist = song.artist,
            durationSec = durationSec,
            forceRefresh = retryTrigger > 0
        )
        lyricsResult = result
        isLoading = false
    }

    SpatialGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        containerColor = dominantColor.copy(alpha = 0.14f)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            color = SpatialFrostWhite,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Buscando letras...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SpatialTextSecondary
                        )
                    }
                }

                lyricsResult?.isInstrumental == true -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = SpatialFrostWhite,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Tema instrumental",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Esta pista no tiene letra vocal registrada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                lyricsResult?.syncedLyrics?.isNotEmpty() == true -> {
                    val synced = lyricsResult!!.syncedLyrics
                    val activeIndex by remember(synced) {
                        derivedStateOf {
                            val pos = positionProviderState()
                            synced.indexOfLast { it.timeMs <= pos + 250L }
                        }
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
                            .padding(horizontal = 22.dp),
                        contentPadding = PaddingValues(top = 36.dp, bottom = 52.dp)
                    ) {
                        itemsIndexed(
                            items = synced,
                            key = { idx, line -> "sync_${line.timeMs}_$idx" }
                        ) { index, line ->
                            val isActive = index == activeIndex
                            val isPast = index < activeIndex

                            val targetAlpha = if (isActive) 1.0f else if (isPast) 0.50f else 0.32f
                            val animatedAlpha by animateFloatAsState(
                                targetValue = targetAlpha,
                                animationSpec = tween(durationMillis = 220),
                                label = "lineAlpha"
                            )

                            Text(
                                text = line.text,
                                style = if (isActive) {
                                    MaterialTheme.typography.headlineSmall
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = SpatialFrostWhite,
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
                            .padding(horizontal = 24.dp, vertical = 22.dp)
                    ) {
                        Text(
                            text = lyricsResult!!.plainLyrics!!,
                            style = MaterialTheme.typography.bodyLarge,
                            lineHeight = 28.sp,
                            color = SpatialTextPrimary.copy(alpha = 0.90f),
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
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = SpatialTextSecondary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Letras no disponibles",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "No se encontraron letras registradas para \"${song.title}\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        SpatialPillChip(
                            label = "Reintentar",
                            icon = Icons.Rounded.Refresh,
                            selected = false,
                            onClick = { retryTrigger++ }
                        )
                    }
                }
            }
        }
    }
}
