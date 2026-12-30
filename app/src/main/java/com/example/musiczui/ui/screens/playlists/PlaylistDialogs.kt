package com.example.musiczui.ui.screens.playlists

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Playlist
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialInputField
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.util.SpatialToastManager

@Composable
internal fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreatePlaylist: (String) -> Unit
) {
    var newPlaylistName by remember { mutableStateOf("") }
    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "Nueva playlist",
        subtitle = "Organiza tus canciones locales y de YouTube",
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        content = {
            SpatialInputField(
                value = newPlaylistName,
                onValueChange = { newPlaylistName = it },
                label = "Nombre",
                placeholder = "Ej. Nocturnas, Gym, Favoritas..."
            )
        },
        actions = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = SpatialTextSecondary)
            }
            SpatialActionButton(
                text = "Crear",
                enabled = newPlaylistName.isNotBlank(),
                onClick = {
                    if (newPlaylistName.isNotBlank()) {
                        onCreatePlaylist(newPlaylistName.trim())
                        onDismiss()
                    }
                }
            )
        }
    )
}

@Composable
internal fun RenamePlaylistDialog(
    playlist: Playlist,
    onDismiss: () -> Unit,
    onRenamePlaylist: (String, String) -> Unit
) {
    var renameValue by remember(playlist.id) { mutableStateOf(playlist.name) }
    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "Renombrar playlist",
        subtitle = playlist.name,
        icon = Icons.Rounded.Edit,
        content = {
            SpatialInputField(
                value = renameValue,
                onValueChange = { renameValue = it },
                label = "Nuevo nombre",
                placeholder = "Escribe el nombre..."
            )
        },
        actions = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = SpatialTextSecondary)
            }
            SpatialActionButton(
                text = "Guardar",
                enabled = renameValue.isNotBlank(),
                onClick = {
                    if (renameValue.isNotBlank()) {
                        onRenamePlaylist(playlist.id, renameValue.trim())
                        onDismiss()
                    }
                }
            )
        }
    )
}

@Composable
internal fun ImportPlaylistDialog(
    onDismiss: () -> Unit,
    onImportYouTubePlaylist: (String, ((Boolean, String) -> Unit)?) -> Unit
) {
    var importUrl by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }
    SpatialDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = "Importar playlist",
        subtitle = "YouTube o SoundCloud (Likes, Perfil o Set)",
        icon = Icons.Rounded.Download,
        content = {
            Text(
                text = "Pega una playlist pública u oculta de YouTube Music, o tu perfil / /likes / set de SoundCloud para crear una playlist sincronizada:",
                style = MaterialTheme.typography.bodySmall,
                color = SpatialTextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            SpatialInputField(
                value = importUrl,
                onValueChange = { importUrl = it },
                placeholder = "https://music.youtube.com/... o https://soundcloud.com/...",
                enabled = !isImporting
            )
            if (isImporting) {
                Spacer(modifier = Modifier.height(14.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape),
                    color = SpatialFrostWhite,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Extrayendo canciones de la lista...",
                    style = MaterialTheme.typography.labelMedium,
                    color = SpatialFrostWhite
                )
            }
        },
        actions = {
            if (!isImporting) {
                TextButton(onClick = onDismiss) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
            }
            SpatialActionButton(
                text = if (isImporting) "Importando..." else "Importar",
                enabled = importUrl.isNotBlank() && !isImporting,
                onClick = {
                    if (importUrl.isNotBlank() && !isImporting) {
                        isImporting = true
                        onImportYouTubePlaylist(importUrl.trim()) { success, msg ->
                            isImporting = false
                            SpatialToastManager.show(msg, long = true)
                            if (success) {
                                onDismiss()
                            }
                        }
                    }
                }
            )
        }
    )
}

@Composable
internal fun LinkPlaylistUrlDialog(
    targetPlaylist: Playlist,
    onDismiss: () -> Unit,
    onSyncYouTubePlaylist: (String, String?, Boolean, ((Boolean, String) -> Unit)?) -> Unit
) {
    var linkUrlValue by remember(targetPlaylist.id) { mutableStateOf("") }
    var isLinkingAndSyncing by remember { mutableStateOf(false) }
    SpatialDialog(
        onDismissRequest = { if (!isLinkingAndSyncing) onDismiss() },
        title = "Vincular enlace",
        subtitle = targetPlaylist.name,
        icon = Icons.Rounded.Link,
        content = {
            Text(
                text = "Pega una playlist de YouTube Music o un perfil / /likes / set de SoundCloud para sincronizar canciones nuevas en esta lista:",
                style = MaterialTheme.typography.bodySmall,
                color = SpatialTextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            SpatialInputField(
                value = linkUrlValue,
                onValueChange = { linkUrlValue = it },
                placeholder = "https://music.youtube.com/... o https://soundcloud.com/...",
                enabled = !isLinkingAndSyncing
            )
            if (isLinkingAndSyncing) {
                Spacer(modifier = Modifier.height(14.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape),
                    color = SpatialFrostWhite,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )
            }
        },
        actions = {
            if (!isLinkingAndSyncing) {
                TextButton(onClick = onDismiss) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
            }
            SpatialActionButton(
                text = if (isLinkingAndSyncing) "Sincronizando..." else "Vincular",
                enabled = linkUrlValue.isNotBlank() && !isLinkingAndSyncing,
                onClick = {
                    if (linkUrlValue.isNotBlank() && !isLinkingAndSyncing) {
                        isLinkingAndSyncing = true
                        onSyncYouTubePlaylist(targetPlaylist.id, linkUrlValue.trim(), false) { success, msg ->
                            isLinkingAndSyncing = false
                            SpatialToastManager.show(msg, long = true)
                            if (success) {
                                onDismiss()
                            }
                        }
                    }
                }
            )
        }
    )
}

@Composable
internal fun RemoveOfflineDownloadDialog(
    targetPlaylist: Playlist,
    onDismiss: () -> Unit,
    onConfirmRemove: (String) -> Unit
) {
    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "¿Quitar descarga offline?",
        subtitle = targetPlaylist.name,
        icon = Icons.Rounded.DeleteOutline,
        content = {
            Text(
                text = "Se eliminarán del almacenamiento interno de la app las canciones descargadas que no formen parte de otras playlists guardadas sin conexión.",
                style = MaterialTheme.typography.bodySmall,
                color = SpatialTextSecondary
            )
        },
        actions = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = SpatialTextSecondary)
            }
            SpatialActionButton(
                text = "Quitar",
                primary = true,
                onClick = {
                    onDismiss()
                    onConfirmRemove(targetPlaylist.id)
                }
            )
        }
    )
}
