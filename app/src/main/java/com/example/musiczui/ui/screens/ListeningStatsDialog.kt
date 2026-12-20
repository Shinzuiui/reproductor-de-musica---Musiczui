package com.example.musiczui.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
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
import com.example.musiczui.model.ListeningStats
import com.example.musiczui.model.MusicSource
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

private val SoundCloudAccent = Color(0xFFFF8A4C)

private fun formatListeningDuration(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return when {
        hours > 0L -> "${hours} h ${mins} min"
        totalMin > 0L -> "$totalMin min"
        ms > 0L -> "${(ms / 1000L).coerceAtLeast(1L)} s"
        else -> "0 min"
    }
}

@Composable
fun ListeningStatsDialog(
    stats: ListeningStats,
    onDismiss: () -> Unit,
    onResetStats: () -> Unit
) {
    val style = LocalSpatialStyle.current
    var showConfirmReset by remember { mutableStateOf(false) }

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
                    .padding(20.dp)
            ) {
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
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = null,
                            tint = style.accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tu resumen",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = SpatialTextPrimary
                        )
                        Text(
                            text = "Tiempo y hábitos entre Local, YT y SoundCloud",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Tarjeta total
                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        containerColor = SpatialGlassSurfaceRaised
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Tiempo escuchado",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SpatialTextSecondary
                                )
                                Text(
                                    text = formatListeningDuration(stats.totalListeningMs),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = SpatialTextPrimary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Reproducciones",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SpatialTextSecondary
                                )
                                Text(
                                    text = "${stats.totalPlays}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = style.accentColor
                                )
                            }
                        }
                    }

                    // Desglose por fuente
                    val totalWeight = stats.totalListeningMs.takeIf { it > 0L }?.toFloat()
                        ?: stats.totalPlays.takeIf { it > 0 }?.toFloat()
                        ?: 1f
                    val useTime = stats.totalListeningMs > 0L
                    val localFrac = ((if (useTime) stats.localListeningMs else stats.localPlays.toLong()) / totalWeight).coerceIn(0f, 1f)
                    val ytFrac = ((if (useTime) stats.youtubeListeningMs else stats.youtubePlays.toLong()) / totalWeight).coerceIn(0f, 1f)
                    val scFrac = ((if (useTime) stats.soundcloudListeningMs else stats.soundcloudPlays.toLong()) / totalWeight).coerceIn(0f, 1f)

                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        containerColor = SpatialGlassSurfaceRaised
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Por plataforma",
                                style = MaterialTheme.typography.titleSmall,
                                color = SpatialTextPrimary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                            ) {
                                if (localFrac > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(localFrac)
                                            .fillMaxHeight()
                                            .background(SpatialIce)
                                    )
                                }
                                if (ytFrac > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(ytFrac)
                                            .fillMaxHeight()
                                            .background(SpatialRose)
                                    )
                                }
                                if (scFrac > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(scFrac)
                                            .fillMaxHeight()
                                            .background(SoundCloudAccent)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SourceStatPill("Local", SpatialIce, stats.localListeningMs, stats.localPlays)
                                SourceStatPill("YouTube", SpatialRose, stats.youtubeListeningMs, stats.youtubePlays)
                                SourceStatPill("SoundCloud", SoundCloudAccent, stats.soundcloudListeningMs, stats.soundcloudPlays)
                            }
                        }
                    }

                    // Top artistas
                    if (stats.topArtists.isNotEmpty()) {
                        SpatialGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = style.accentColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Artistas más escuchados",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = SpatialTextPrimary
                                    )
                                }
                                stats.topArtists.take(5).forEachIndexed { idx, artist ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MonospaceNumbers,
                                            color = style.accentColor,
                                            modifier = Modifier.width(18.dp)
                                        )
                                        Text(
                                            text = artist.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = SpatialTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${artist.plays}× • ${formatListeningDuration(artist.listeningMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SpatialTextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Top canciones
                    if (stats.topTracks.isNotEmpty()) {
                        SpatialGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        tint = style.accentColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Canciones más repetidas",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = SpatialTextPrimary
                                    )
                                }
                                stats.topTracks.take(5).forEachIndexed { idx, tr ->
                                    val srcColor = when (tr.source) {
                                        MusicSource.LOCAL -> SpatialIce
                                        MusicSource.YOUTUBE -> SpatialRose
                                        MusicSource.SOUNDCLOUD -> SoundCloudAccent
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(Color(0xFF1A1D27)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MusicNote,
                                                contentDescription = null,
                                                tint = SpatialTextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            if (!tr.thumbnailUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = tr.thumbnailUrl,
                                                    contentDescription = tr.title,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${idx + 1}. ${tr.title}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = SpatialTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = tr.artist,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SpatialTextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Surface(
                                                    shape = CircleShape,
                                                    color = srcColor.copy(alpha = 0.2f)
                                                ) {
                                                    Text(
                                                        text = tr.source.label,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = srcColor,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "${tr.plays}×",
                                            style = MonospaceNumbers,
                                            color = style.accentColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (stats.totalPlays == 0 && stats.totalListeningMs == 0L) {
                        Text(
                            text = "Reproduce unas cuantas canciones para ver aquí tu tiempo escuchado, artistas favoritos y desglose por plataforma.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (stats.totalPlays > 0 || stats.totalListeningMs > 0L) {
                        TextButton(onClick = { showConfirmReset = true }) {
                            Text("Reiniciar", color = SpatialDanger)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Cerrar", color = SpatialTextSecondary)
                    }
                }
            }
        }
    }

    if (showConfirmReset) {
        SpatialDialog(
            onDismissRequest = { showConfirmReset = false },
            title = "Reiniciar estadísticas",
            subtitle = "Acción irreversible",
            icon = Icons.Rounded.BarChart,
            content = {
                Text(
                    text = "Se pondrán en cero el tiempo escuchado y los rankings de artistas y canciones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary
                )
            },
            actions = {
                TextButton(onClick = { showConfirmReset = false }) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
                TextButton(
                    onClick = {
                        showConfirmReset = false
                        onResetStats()
                    }
                ) {
                    Text("Reiniciar", color = SpatialDanger)
                }
            }
        )
    }
}

@Composable
private fun SourceStatPill(
    label: String,
    color: Color,
    listeningMs: Long,
    plays: Int
) {
    Column(horizontalAlignment = Alignment.Start) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = SpatialTextPrimary
            )
        }
        Text(
            text = "${plays}× • ${formatListeningDuration(listeningMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = SpatialTextMuted
        )
    }
}
