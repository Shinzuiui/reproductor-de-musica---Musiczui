package com.example.musiczui.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialDropdownMenu
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.util.cleanArtistDisplayName

private fun formatRelativePlayedTime(playedAtMs: Long): String {
    if (playedAtMs <= 0L) return ""
    val diffSec = ((System.currentTimeMillis() - playedAtMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Ahora"
        diffSec < 3600L -> "Hace ${diffSec / 60L} min"
        diffSec < 86_400L -> "Hace ${diffSec / 3600L} h"
        diffSec < 172_800L -> "Ayer"
        else -> "Hace ${diffSec / 86_400L} d"
    }
}

private fun sourceBadgeColor(source: MusicSource): Color = when (source) {
    MusicSource.LOCAL -> SpatialIce
    MusicSource.YOUTUBE -> SpatialRose
    MusicSource.SOUNDCLOUD -> Color(0xFFFF8A4C)
}

@Composable
fun GlobalHistoryDialog(
    history: List<GlobalHistoryEntry>,
    onDismiss: () -> Unit,
    onPlayEntry: (GlobalHistoryEntry) -> Unit,
    onPlayNext: (GlobalHistoryEntry) -> Unit,
    onAddToQueue: (GlobalHistoryEntry) -> Unit,
    onAddToPlaylist: (GlobalHistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onOpenStats: (() -> Unit)? = null,
    onOpenBackup: (() -> Unit)? = null,
    onOpenUpdater: (() -> Unit)? = null
) {
    val style = LocalSpatialStyle.current
    var selectedFilter by remember { mutableStateOf<MusicSource?>(null) }

    val filtered = remember(history, selectedFilter) {
        if (selectedFilter == null) history else history.filter { it.source == selectedFilter }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SpatialGlassSurface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(30.dp),
            containerColor = style.menuSurfaceColor,
            elevationShadow = 28.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp)
            ) {
                // Cabecera
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(SpatialGlassSurfaceRaised)
                            .border(1.dp, SpatialBorderSubtle, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = style.accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Historial global",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = SpatialTextPrimary
                        )
                        Text(
                            text = if (history.isEmpty()) {
                                "Local, YouTube y SoundCloud"
                            } else {
                                "${history.size} canciones escuchadas recientemente"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Accesos rápidos: Resumen, Backup y Actualizaciones
                if (onOpenStats != null || onOpenBackup != null || onOpenUpdater != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onOpenStats != null) {
                            SpatialPillChip(
                                label = "Tu resumen",
                                icon = Icons.Rounded.BarChart,
                                selected = false,
                                accentColor = style.accentColor,
                                onClick = onOpenStats
                            )
                        }
                        if (onOpenBackup != null) {
                            SpatialPillChip(
                                label = "Backup",
                                icon = Icons.Rounded.Backup,
                                selected = false,
                                accentColor = style.accentColor,
                                onClick = onOpenBackup
                            )
                        }
                        if (onOpenUpdater != null) {
                            SpatialPillChip(
                                label = "Actualizaciones",
                                icon = Icons.Rounded.SystemUpdate,
                                selected = false,
                                accentColor = style.accentColor,
                                onClick = onOpenUpdater
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Filtros por origen
                if (history.isNotEmpty()) {
                    val localCount = remember(history) { history.count { it.source == MusicSource.LOCAL } }
                    val ytCount = remember(history) { history.count { it.source == MusicSource.YOUTUBE } }
                    val scCount = remember(history) { history.count { it.source == MusicSource.SOUNDCLOUD } }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SpatialPillChip(
                            label = "Todo (${history.size})",
                            selected = selectedFilter == null,
                            onClick = { selectedFilter = null }
                        )
                        if (localCount > 0) {
                            SpatialPillChip(
                                label = "Local ($localCount)",
                                selected = selectedFilter == MusicSource.LOCAL,
                                accentColor = SpatialIce,
                                onClick = { selectedFilter = MusicSource.LOCAL }
                            )
                        }
                        if (ytCount > 0) {
                            SpatialPillChip(
                                label = "YouTube ($ytCount)",
                                selected = selectedFilter == MusicSource.YOUTUBE,
                                accentColor = SpatialRose,
                                onClick = { selectedFilter = MusicSource.YOUTUBE }
                            )
                        }
                        if (scCount > 0) {
                            SpatialPillChip(
                                label = "SoundCloud ($scCount)",
                                selected = selectedFilter == MusicSource.SOUNDCLOUD,
                                accentColor = Color(0xFFFF8A4C),
                                onClick = { selectedFilter = MusicSource.SOUNDCLOUD }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (history.isEmpty()) {
                                "Aquí aparecerán todas las canciones que escuches en Local, YouTube y SoundCloud, indicando el origen de cada una."
                            } else {
                                "No hay canciones en este origen todavía."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = SpatialTextSecondary
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 500.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(
                            items = filtered,
                            key = { idx, e -> "gh_${e.source}_${e.song.id}_${e.playedAtMs}_$idx" }
                        ) { _, entry ->
                            var menuExpanded by remember { mutableStateOf(false) }
                            val badgeColor = sourceBadgeColor(entry.source)
                            val relTime = remember(entry.playedAtMs) { formatRelativePlayedTime(entry.playedAtMs) }
                            val artistClean = remember(entry.song.artist) {
                                cleanArtistDisplayName(entry.song.artist).ifBlank { entry.song.artist }
                            }

                            SpatialGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                containerColor = SpatialGlassSurfaceRaised.copy(alpha = 0.35f),
                                onClick = {
                                    onDismiss()
                                    onPlayEntry(entry)
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(Color(0xFF1A1D27)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = SpatialTextMuted,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        if (entry.song.albumArtUri != null) {
                                            AsyncImage(
                                                model = entry.song.albumArtUri,
                                                contentDescription = entry.song.title,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.song.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SpatialTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = artistClean,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SpatialTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = badgeColor.copy(alpha = 0.18f),
                                                modifier = Modifier.border(
                                                    width = 0.75.dp,
                                                    color = badgeColor.copy(alpha = 0.45f),
                                                    shape = CircleShape
                                                )
                                            ) {
                                                Text(
                                                    text = entry.source.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = badgeColor,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (relTime.isNotBlank()) {
                                                Text(
                                                    text = relTime,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SpatialTextMuted
                                                )
                                            }
                                        }
                                    }

                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = "Opciones",
                                                tint = SpatialTextSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        SpatialDropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            SpatialDropdownItem(
                                                text = "Reproducir a continuación",
                                                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                                onClick = {
                                                    menuExpanded = false
                                                    onPlayNext(entry)
                                                }
                                            )
                                            SpatialDropdownItem(
                                                text = "Agregar al final de la cola",
                                                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                                onClick = {
                                                    menuExpanded = false
                                                    onAddToQueue(entry)
                                                }
                                            )
                                            SpatialDropdownItem(
                                                text = "Agregar a playlist",
                                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                                onClick = {
                                                    menuExpanded = false
                                                    onAddToPlaylist(entry)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (history.isNotEmpty()) {
                        TextButton(onClick = onClearHistory) {
                            Text("Limpiar historial", color = SpatialTextMuted)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Cerrar", color = SpatialFrostWhite, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
