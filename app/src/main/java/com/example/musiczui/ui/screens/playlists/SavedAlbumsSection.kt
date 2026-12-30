package com.example.musiczui.ui.screens.playlists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialDropdownMenu
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

internal fun LazyGridScope.savedAlbumsGridItems(
    filteredSavedAlbums: List<SavedAlbum>,
    activePlaybackOrigin: PlaybackOrigin?,
    onOpenSavedAlbum: (SavedAlbum) -> Unit,
    onTogglePinSavedAlbum: (String) -> Unit,
    onRemoveSavedAlbum: (String) -> Unit
) {
    if (filteredSavedAlbums.isEmpty()) return

    item(
        key = "saved_albums_header",
        span = { GridItemSpan(2) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 2.dp, start = 2.dp, end = 2.dp)
        ) {
            Text(
                text = "Álbumes y EPs guardados",
                style = MaterialTheme.typography.titleLarge,
                color = SpatialTextPrimary
            )
            Text(
                text = if (filteredSavedAlbums.size == 1) "1 lanzamiento guardado" else "${filteredSavedAlbums.size} lanzamientos guardados",
                style = MaterialTheme.typography.bodySmall,
                color = SpatialTextMuted
            )
        }
    }

    items(
        items = filteredSavedAlbums,
        key = { "saved_alb_${it.url}" }
    ) { savedAlbum ->
        var albumMenuExpanded by remember { mutableStateOf(false) }
        val isSavedAlbumActive = activePlaybackOrigin?.album?.url == savedAlbum.url &&
            (activePlaybackOrigin.kind == PlaybackOriginKind.YOUTUBE_ALBUM ||
                activePlaybackOrigin.kind == PlaybackOriginKind.SOUNDCLOUD_ALBUM)
        val isScAlbum = savedAlbum.source == MusicSource.SOUNDCLOUD

        SpatialSquareMediaCard(
            title = savedAlbum.title,
            subtitle = savedAlbum.artist,
            artworkModel = savedAlbum.thumbnailUrl,
            fallbackIcon = Icons.Rounded.Album,
            isActive = isSavedAlbumActive,
            onClick = { onOpenSavedAlbum(savedAlbum) },
            overlayBadge = {
                if (savedAlbum.isPinned) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        shape = CircleShape,
                        color = SpatialGlassRecessed
                    ) {
                        Box(modifier = Modifier.padding(5.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Fijado",
                                tint = LocalSpatialStyle.current.accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    shape = CircleShape,
                    color = SpatialGlassRecessed
                ) {
                    Text(
                        text = if (isScAlbum) "SC" else "YT",
                        style = MaterialTheme.typography.labelSmall,
                        color = SpatialFrostWhite,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            },
            trailingControl = {
                Box {
                    IconButton(
                        onClick = { albumMenuExpanded = true },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Opciones del álbum",
                            tint = SpatialTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    SpatialDropdownMenu(
                        expanded = albumMenuExpanded,
                        onDismissRequest = { albumMenuExpanded = false }
                    ) {
                        SpatialDropdownItem(
                            text = "Abrir álbum",
                            icon = Icons.Rounded.Album,
                            onClick = {
                                albumMenuExpanded = false
                                onOpenSavedAlbum(savedAlbum)
                            }
                        )
                        SpatialDropdownItem(
                            text = if (savedAlbum.isPinned) "Desfijar" else "Fijar arriba",
                            icon = Icons.Rounded.PushPin,
                            onClick = {
                                albumMenuExpanded = false
                                onTogglePinSavedAlbum(savedAlbum.url)
                            }
                        )
                        SpatialDropdownItem(
                            text = "Quitar de biblioteca",
                            icon = Icons.Rounded.DeleteOutline,
                            tint = SpatialDanger,
                            onClick = {
                                albumMenuExpanded = false
                                onRemoveSavedAlbum(savedAlbum.url)
                            }
                        )
                    }
                }
            }
        )
    }
}
