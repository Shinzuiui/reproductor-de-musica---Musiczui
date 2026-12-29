package com.example.musiczui.ui.screens.discovery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialDangerContainer
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

data class DiscoveryGenreShortcut(
    val label: String,
    val query: String,
    val icon: ImageVector
)

@Composable
fun DiscoveryTrackMenuItems(
    onPlayNextClick: () -> Unit,
    onAddToQueueClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit
) {
    SpatialDropdownItem(
        text = "Reproducir a continuación",
        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
        onClick = onPlayNextClick
    )
    SpatialDropdownItem(
        text = "Agregar al final de la cola",
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        onClick = onAddToQueueClick
    )
    SpatialDropdownItem(
        text = "Agregar a playlist",
        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
        onClick = onAddToPlaylistClick
    )
}

@Composable
fun DiscoveryArtistCardRow(
    artists: List<YouTubeArtistResult>,
    keyPrefix: String,
    onOpenArtist: (YouTubeArtistResult) -> Unit,
    cardWidth: Dp = 96.dp,
    avatarSize: Dp = 64.dp
) {
    val style = LocalSpatialStyle.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(artists, key = { "${keyPrefix}_${it.url}" }) { relArtist ->
            SpatialGlassSurface(
                modifier = Modifier.width(cardWidth),
                shape = RoundedCornerShape(18.dp),
                containerColor = style.menuSurfaceColor.copy(alpha = 0.68f),
                onClick = { onOpenArtist(relArtist) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(avatarSize)
                            .clip(CircleShape)
                            .background(Color(0xFF1C1F2B))
                            .border(1.dp, SpatialBorderSubtle, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = SpatialTextMuted,
                            modifier = Modifier.size(26.dp)
                        )
                        AsyncImage(
                            model = relArtist.thumbnailUrl,
                            contentDescription = relArtist.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = relArtist.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = SpatialTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun DiscoverySearchErrorCard(
    errorText: String,
    retryEnabled: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    SpatialGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(22.dp),
        containerColor = SpatialDangerContainer,
        accentColor = SpatialDanger,
        selected = true
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = SpatialDanger,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = SpatialTextPrimary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpatialPillChip(
                    label = "Reintentar",
                    icon = Icons.Rounded.Refresh,
                    selected = false,
                    enabled = retryEnabled,
                    onClick = onRetry
                )
                TextButton(onClick = onDismiss) {
                    Text("Cerrar", color = SpatialTextSecondary)
                }
            }
        }
    }
}
