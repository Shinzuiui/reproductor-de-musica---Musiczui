package com.example.musiczui.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialInputField
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

@Composable
fun AddToPlaylistDialog(
    song: Song,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onAddToPlaylist: (String, Song) -> Unit,
    onCreatePlaylistAndAdd: (String, Song) -> Unit
) {
    var showCreateField by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "Agregar a playlist",
        subtitle = song.title,
        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
        content = {
            if (showCreateField) {
                SpatialInputField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = "Nombre de la nueva playlist",
                    placeholder = "Ej. Favoritas, Chill..."
                )
            } else {
                SpatialActionButton(
                    text = "Crear nueva playlist",
                    icon = Icons.Rounded.Add,
                    primary = false,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showCreateField = true }
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (playlists.isEmpty()) {
                    Text(
                        text = "No tienes playlists aún. Crea una arriba para guardar tus canciones.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextSecondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Text(
                        text = "Tus playlists",
                        style = MaterialTheme.typography.labelMedium,
                        color = SpatialTextMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            val alreadyIn = playlist.songs.any { it.id == song.id }
                            SpatialGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                containerColor = if (alreadyIn) {
                                    SpatialGlassSurface.copy(alpha = 0.04f)
                                } else {
                                    SpatialGlassSurfaceRaised
                                },
                                enabled = !alreadyIn,
                                onClick = {
                                    onAddToPlaylist(playlist.id, song)
                                    onDismiss()
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (alreadyIn) SpatialTextSecondary else SpatialTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${playlist.songs.size} canciones",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SpatialTextMuted
                                        )
                                    }
                                    if (alreadyIn) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = SpatialIce,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Agregada",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SpatialIce
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        actions = {
            if (showCreateField) {
                TextButton(onClick = { showCreateField = false }) {
                    Text("Atrás", color = SpatialTextSecondary)
                }
                SpatialActionButton(
                    text = "Crear y agregar",
                    enabled = newPlaylistName.isNotBlank(),
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylistAndAdd(newPlaylistName.trim(), song)
                            onDismiss()
                        }
                    }
                )
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Cerrar", color = SpatialTextSecondary)
                }
            }
        }
    )
}

@Composable
fun AddAlbumToPlaylistDialog(
    albumTitle: String,
    songs: List<Song>,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onAddSongsToPlaylist: (String, List<Song>) -> Unit,
    onCreatePlaylistAndAddSongs: (String, List<Song>) -> Unit
) {
    var showCreateField by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "Agregar álbum a playlist",
        subtitle = "$albumTitle • ${songs.size} pistas",
        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
        content = {
            if (showCreateField) {
                SpatialInputField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = "Nombre de la nueva playlist",
                    placeholder = albumTitle
                )
            } else {
                SpatialActionButton(
                    text = "Crear playlist con este álbum",
                    icon = Icons.Rounded.Add,
                    primary = false,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        newPlaylistName = albumTitle
                        showCreateField = true
                    }
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (playlists.isEmpty()) {
                    Text(
                        text = "No tienes playlists aún. Crea una arriba para guardar todas las pistas del álbum.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextSecondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    Text(
                        text = "Tus playlists",
                        style = MaterialTheme.typography.labelMedium,
                        color = SpatialTextMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            SpatialGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                containerColor = SpatialGlassSurfaceRaised,
                                onClick = {
                                    onAddSongsToPlaylist(playlist.id, songs)
                                    onDismiss()
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SpatialTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${playlist.songs.size} canciones",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SpatialTextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        actions = {
            if (showCreateField) {
                TextButton(onClick = { showCreateField = false }) {
                    Text("Atrás", color = SpatialTextSecondary)
                }
                SpatialActionButton(
                    text = "Crear y agregar",
                    enabled = newPlaylistName.isNotBlank() && songs.isNotEmpty(),
                    onClick = {
                        if (newPlaylistName.isNotBlank() && songs.isNotEmpty()) {
                            onCreatePlaylistAndAddSongs(newPlaylistName.trim(), songs)
                            onDismiss()
                        }
                    }
                )
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Cerrar", color = SpatialTextSecondary)
                }
            }
        }
    )
}
