package com.example.musiczui.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.ui.theme.CyanNeon

@Composable
fun PlaylistTabScreen(
    playlists: List<Playlist>,
    currentPlayingSongId: Long?,
    onSongSelected: (Song, List<Song>) -> Unit,
    onShufflePlayAll: (List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveSongFromPlaylist: (String, Long) -> Unit,
    onImportYouTubePlaylist: (String, ((Boolean, String) -> Unit)?) -> Unit,
    syncingPlaylistIds: Set<String> = emptySet(),
    onSyncYouTubePlaylist: (String, String?, Boolean, ((Boolean, String) -> Unit)?) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current

    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    val activePlaylist = remember(selectedPlaylistId, playlists) {
        playlists.firstOrNull { it.id == selectedPlaylistId }
    }

    LaunchedEffect(activePlaylist?.id) {
        val pl = activePlaylist ?: return@LaunchedEffect
        if (!pl.sourceUrl.isNullOrBlank() && YouTubeHelper.isNetworkAvailable(context)) {
            val elapsed = System.currentTimeMillis() - (pl.lastSyncedAt ?: 0L)
            if (elapsed >= 5 * 60_000L && !syncingPlaylistIds.contains(pl.id)) {
                onSyncYouTubePlaylist(pl.id, null, true, null)
            }
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    var playlistToRename by remember { mutableStateOf<Playlist?>(null) }
    var renameValue by remember { mutableStateOf("") }

    var showImportDialog by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }

    var playlistToLinkUrl by remember { mutableStateOf<Playlist?>(null) }
    var linkUrlValue by remember { mutableStateOf("") }
    var isLinkingAndSyncing by remember { mutableStateOf(false) }

    // --- DIÁLOGO: CREAR PLAYLIST ---
    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Nueva Playlist", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Nombre de la playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylist(newPlaylistName.trim())
                            showCreateDialog = false
                            newPlaylistName = ""
                        }
                    },
                    enabled = newPlaylistName.isNotBlank()
                ) {
                    Text("Crear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // --- DIÁLOGO: RENOMBRAR PLAYLIST ---
    if (playlistToRename != null) {
        AlertDialog(
            onDismissRequest = { playlistToRename = null },
            title = { Text("Renombrar Playlist", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("Nuevo nombre") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameValue.isNotBlank()) {
                            onRenamePlaylist(playlistToRename!!.id, renameValue.trim())
                            playlistToRename = null
                        }
                    },
                    enabled = renameValue.isNotBlank()
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistToRename = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // --- DIÁLOGO: IMPORTAR PLAYLIST DE YOUTUBE / YOUTUBE MUSIC ---
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { if (!isImporting) showImportDialog = false },
            title = { Text("📥 Importar Playlist de YouTube", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Pega el enlace de una playlist Pública u Oculta (No listada) de YouTube o YouTube Music (ej: https://music.youtube.com/playlist?list=...):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = importUrl,
                        onValueChange = { importUrl = it },
                        placeholder = { Text("https://music.youtube.com/playlist?list=...") },
                        singleLine = true,
                        enabled = !isImporting,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Las listas importadas se podrán sincronizar después para sumar canciones nuevas.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                    if (isImporting) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Extrayendo todas las canciones de la lista...",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (importUrl.isNotBlank() && !isImporting) {
                            isImporting = true
                            onImportYouTubePlaylist(importUrl.trim()) { success, msg ->
                                isImporting = false
                                if (success) {
                                    showImportDialog = false
                                    importUrl = ""
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    enabled = importUrl.isNotBlank() && !isImporting
                ) {
                    Text(if (isImporting) "Importando..." else "Importar")
                }
            },
            dismissButton = {
                if (!isImporting) {
                    TextButton(onClick = { showImportDialog = false }) {
                        Text("Cancelar")
                    }
                }
            }
        )
    }

    // --- DIÁLOGO: VINCULAR ENLACE DE YOUTUBE PARA SINCRONIZACIÓN ---
    if (playlistToLinkUrl != null) {
        val targetPlaylist = playlistToLinkUrl!!
        AlertDialog(
            onDismissRequest = { if (!isLinkingAndSyncing) playlistToLinkUrl = null },
            title = { Text("🔗 Vincular Playlist de YouTube", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        text = "Pega el enlace Público u Oculto (No listado) de YouTube Music para sincronizar nuevas canciones en \"${targetPlaylist.name}\":",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = linkUrlValue,
                        onValueChange = { linkUrlValue = it },
                        placeholder = { Text("https://music.youtube.com/playlist?list=...") },
                        singleLine = true,
                        enabled = !isLinkingAndSyncing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (isLinkingAndSyncing) {
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (linkUrlValue.isNotBlank() && !isLinkingAndSyncing) {
                            isLinkingAndSyncing = true
                            onSyncYouTubePlaylist(targetPlaylist.id, linkUrlValue.trim(), false) { success, msg ->
                                isLinkingAndSyncing = false
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                if (success) {
                                    playlistToLinkUrl = null
                                    linkUrlValue = ""
                                }
                            }
                        }
                    },
                    enabled = linkUrlValue.isNotBlank() && !isLinkingAndSyncing
                ) {
                    Text(if (isLinkingAndSyncing) "Sincronizando..." else "Vincular y sincronizar")
                }
            },
            dismissButton = {
                if (!isLinkingAndSyncing) {
                    TextButton(onClick = { playlistToLinkUrl = null }) {
                        Text("Cancelar")
                    }
                }
            }
        )
    }

    // --- VISTA 1: DETALLE DE UNA PLAYLIST SELECCIONADA ---
    if (activePlaylist != null) {
        val isSyncingActive = syncingPlaylistIds.contains(activePlaylist.id)
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { selectedPlaylistId = null }) {
                    Text("← Todas las playlists", fontWeight = FontWeight.SemiBold)
                }

                if (activePlaylist.sourceUrl.isNullOrBlank()) {
                    TextButton(onClick = {
                        linkUrlValue = ""
                        playlistToLinkUrl = activePlaylist
                    }) {
                        Text("🔗 Vincular YT", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activePlaylist.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("${activePlaylist.songs.size} canciones")
                            if (!activePlaylist.sourceUrl.isNullOrBlank()) {
                                append(if (isSyncingActive) " • Sincronizando…" else " • 🔗 YouTube")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!activePlaylist.sourceUrl.isNullOrBlank()) {
                        FilledTonalIconButton(
                            onClick = {
                                onSyncYouTubePlaylist(activePlaylist.id, null, false) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = !isSyncingActive
                        ) {
                            Text(if (isSyncingActive) "⏳" else "🔄", fontSize = 16.sp)
                        }
                    }

                    if (activePlaylist.songs.isNotEmpty()) {
                        Button(
                            onClick = {
                                onSongSelected(activePlaylist.songs.first(), activePlaylist.songs)
                            },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("▶ Reproducir", fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = { onShufflePlayAll(activePlaylist.songs) },
                            shape = RoundedCornerShape(16.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("🔀", fontSize = 16.sp)
                        }
                    }
                }
            }

            if (isSyncingActive) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (activePlaylist.songs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🎵", fontSize = 48.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Esta playlist está vacía",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Usa el menú de opciones (⋮) en cualquier canción local o de YouTube para agregarla aquí.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp)
                ) {
                    itemsIndexed(
                        items = activePlaylist.songs,
                        key = { index, song -> "pl_${song.id}_$index" }
                    ) { _, song ->
                        val isPlayingThis = song.id == currentPlayingSongId

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .then(
                                    if (isPlayingThis) Modifier.border(
                                        width = 1.dp,
                                        color = CyanNeon.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(14.dp)
                                    ) else Modifier
                                )
                                .clickable { onSongSelected(song, activePlaylist.songs) },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isPlayingThis)
                                    CyanNeon.copy(alpha = 0.14f)
                                else
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (isPlayingThis) "🔊" else "🎵", fontSize = 18.sp)
                                    AsyncImage(
                                        model = song.albumArtUri,
                                        contentDescription = song.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (isPlayingThis) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isPlayingThis) CyanNeon else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = song.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                var songMenuExpanded by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { songMenuExpanded = true }) {
                                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                    }

                                    DropdownMenu(
                                        expanded = songMenuExpanded,
                                        onDismissRequest = { songMenuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("⏭ Reproducir a continuación") },
                                            onClick = {
                                                songMenuExpanded = false
                                                onPlayNext(song)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("➕ Agregar al final de la cola") },
                                            onClick = {
                                                songMenuExpanded = false
                                                onAddToQueue(song)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("🗑 Quitar de la playlist") },
                                            onClick = {
                                                songMenuExpanded = false
                                                onRemoveSongFromPlaylist(activePlaylist.id, song.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // --- VISTA 2: LISTA DE PLAYLISTS ---
    else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("➕ Nueva Playlist", fontWeight = FontWeight.Bold)
                }

                FilledTonalButton(
                    onClick = { showImportDialog = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("📥 Importar YT", fontWeight = FontWeight.Bold)
                }
            }

            if (playlists.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("📑", fontSize = 52.sp)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Aún no tienes playlists",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Crea una playlist local o importa tus listas favoritas de YouTube Music con su enlace.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = { showCreateDialog = true },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("Crear mi primera playlist")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 96.dp)
                ) {
                    itemsIndexed(
                        items = playlists,
                        key = { _, p -> p.id }
                    ) { _, playlist ->
                        var menuExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable { selectedPlaylistId = playlist.id },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val firstArt = playlist.songs.firstOrNull { it.albumArtUri != null }?.albumArtUri
                                    if (firstArt != null) {
                                        AsyncImage(
                                            model = firstArt,
                                            contentDescription = playlist.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Text("📑", fontSize = 24.sp)
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    val isSyncingItem = syncingPlaylistIds.contains(playlist.id)
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = buildString {
                                            append("${playlist.songs.size} canciones")
                                            if (!playlist.sourceUrl.isNullOrBlank()) {
                                                append(if (isSyncingItem) " • Sincronizando…" else " • 🔗 YT")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Box {
                                    val isSyncingItem = syncingPlaylistIds.contains(playlist.id)
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        if (playlist.songs.isNotEmpty()) {
                                            DropdownMenuItem(
                                                text = { Text("▶ Reproducir todo") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onSongSelected(playlist.songs.first(), playlist.songs)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("🔀 Reproducción aleatoria") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onShufflePlayAll(playlist.songs)
                                                }
                                            )
                                        }
                                        if (!playlist.sourceUrl.isNullOrBlank()) {
                                            DropdownMenuItem(
                                                text = { Text(if (isSyncingItem) "⏳ Sincronizando…" else "🔄 Sincronizar con YouTube") },
                                                enabled = !isSyncingItem,
                                                onClick = {
                                                    menuExpanded = false
                                                    onSyncYouTubePlaylist(playlist.id, null, false) { _, msg ->
                                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            )
                                        } else {
                                            DropdownMenuItem(
                                                text = { Text("🔗 Vincular enlace YouTube") },
                                                onClick = {
                                                    menuExpanded = false
                                                    linkUrlValue = ""
                                                    playlistToLinkUrl = playlist
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("✏️ Renombrar") },
                                            onClick = {
                                                menuExpanded = false
                                                renameValue = playlist.name
                                                playlistToRename = playlist
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("🗑 Eliminar playlist") },
                                            onClick = {
                                                menuExpanded = false
                                                onDeletePlaylist(playlist.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

