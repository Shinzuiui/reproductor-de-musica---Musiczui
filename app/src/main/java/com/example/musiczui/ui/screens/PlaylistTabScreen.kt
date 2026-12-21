package com.example.musiczui.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.PlaybackService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.PlaylistDownloadState
import com.example.musiczui.model.PlaylistSortMode
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialDropdownMenu
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialInputField
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialReorderDragHandle
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSectionHeader
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.components.rememberSpatialDragReorderState
import com.example.musiczui.ui.components.spatialOuterGlow
import com.example.musiczui.ui.components.spatialReorderItemGraphics
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

const val FAVORITES_PLAYLIST_ID = "__favorites_special__"

@Composable
fun PlaylistTabScreen(
    playlists: List<Playlist>,
    savedAlbums: List<SavedAlbum> = emptyList(),
    favoriteSongs: List<Song> = emptyList(),
    onToggleFavorite: (Song) -> Unit = {},
    onRemoveFavoriteWithUndo: (Song) -> Unit = onToggleFavorite,
    currentPlayingSongId: Long?,
    activePlaybackOrigin: PlaybackOrigin? = null,
    onSongSelected: (Song, List<Song>) -> Unit,
    onShufflePlayAll: (List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onTogglePinPlaylist: (String) -> Unit = {},
    onSortPlaylist: (String, PlaylistSortMode) -> Unit = { _, _ -> },
    onSetPlaylistCustomArtwork: (String, android.net.Uri) -> Unit = { _, _ -> },
    onClearPlaylistCustomArtwork: (String) -> Unit = {},
    onOpenSavedAlbum: (SavedAlbum) -> Unit = {},
    onTogglePinSavedAlbum: (String) -> Unit = {},
    onRemoveSavedAlbum: (String) -> Unit = {},
    onRemoveSongFromPlaylist: (String, Long) -> Unit,
    onMovePlaylistSong: (String, Int, Int) -> Unit = { _, _, _ -> },
    onImportYouTubePlaylist: (String, ((Boolean, String) -> Unit)?) -> Unit,
    syncingPlaylistIds: Set<String> = emptySet(),
    pendingNewCounts: Map<String, Int> = emptyMap(),
    onCheckLinkedPlaylistUpdates: (String) -> Unit = {},
    onSyncYouTubePlaylist: (String, String?, Boolean, ((Boolean, String) -> Unit)?) -> Unit = { _, _, _, _ -> },
    downloadState: PlaylistDownloadState = PlaylistDownloadState(),
    onDownloadPlaylist: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onRemoveOfflineDownload: (String) -> Unit = {},
    selectedPlaylistId: String? = null,
    onSelectPlaylistId: (String?) -> Unit = {},
    selectedThemeMode: SpatialThemeMode = SpatialThemeMode.DYNAMIC_ARTWORK,
    onSelectThemeMode: (SpatialThemeMode) -> Unit = {},
    onOpenGlobalHistory: () -> Unit = {},
    isTabVisible: Boolean = true,
    bottomContentPadding: Dp = 156.dp
) {
    val context = LocalContext.current

    val isFavoritesSpecial = selectedPlaylistId == FAVORITES_PLAYLIST_ID
    val activePlaylist = if (isFavoritesSpecial) {
        Playlist(
            id = FAVORITES_PLAYLIST_ID,
            name = "Favoritos",
            songs = favoriteSongs
        )
    } else {
        playlists.firstOrNull { it.id == selectedPlaylistId }
    }

    BackHandler(enabled = isTabVisible && activePlaylist != null) {
        onSelectPlaylistId(null)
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
    var playlistToRemoveOffline by remember { mutableStateOf<Playlist?>(null) }
    var playlistSearchQuery by remember { mutableStateOf("") }
    var songSearchQuery by remember(activePlaylist?.id) { mutableStateOf("") }
    var isEditMode by remember(activePlaylist?.id) { mutableStateOf(false) }

    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val plId = activePlaylist?.id
        if (uri != null && plId != null && plId != FAVORITES_PLAYLIST_ID) {
            onSetPlaylistCustomArtwork(plId, uri)
        }
    }

    // --- DIÁLOGO: CREAR PLAYLIST ---
    if (showCreateDialog) {
        SpatialDialog(
            onDismissRequest = { showCreateDialog = false },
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
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
                SpatialActionButton(
                    text = "Crear",
                    enabled = newPlaylistName.isNotBlank(),
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylist(newPlaylistName.trim())
                            showCreateDialog = false
                            newPlaylistName = ""
                        }
                    }
                )
            }
        )
    }

    // --- DIÁLOGO: RENOMBRAR PLAYLIST ---
    if (playlistToRename != null) {
        SpatialDialog(
            onDismissRequest = { playlistToRename = null },
            title = "Renombrar playlist",
            subtitle = playlistToRename!!.name,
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
                TextButton(onClick = { playlistToRename = null }) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
                SpatialActionButton(
                    text = "Guardar",
                    enabled = renameValue.isNotBlank(),
                    onClick = {
                        if (renameValue.isNotBlank()) {
                            onRenamePlaylist(playlistToRename!!.id, renameValue.trim())
                            playlistToRename = null
                        }
                    }
                )
            }
        )
    }

    // --- DIÁLOGO: IMPORTAR PLAYLIST (YOUTUBE O SOUNDCLOUD) ---
    if (showImportDialog) {
        SpatialDialog(
            onDismissRequest = { if (!isImporting) showImportDialog = false },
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
                    TextButton(onClick = { showImportDialog = false }) {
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
                                    showImportDialog = false
                                    importUrl = ""
                                }
                            }
                        }
                    }
                )
            }
        )
    }

    // --- DIÁLOGO: VINCULAR ENLACE DE YOUTUBE O SOUNDCLOUD ---
    if (playlistToLinkUrl != null) {
        val targetPlaylist = playlistToLinkUrl!!
        SpatialDialog(
            onDismissRequest = { if (!isLinkingAndSyncing) playlistToLinkUrl = null },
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
                    TextButton(onClick = { playlistToLinkUrl = null }) {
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
                                    playlistToLinkUrl = null
                                    linkUrlValue = ""
                                }
                            }
                        }
                    }
                )
            }
        )
    }

    // --- DIÁLOGO: QUITAR DESCARGA OFFLINE ---
    playlistToRemoveOffline?.let { target ->
        SpatialDialog(
            onDismissRequest = { playlistToRemoveOffline = null },
            title = "¿Quitar descarga offline?",
            subtitle = target.name,
            icon = Icons.Rounded.DeleteOutline,
            content = {
                Text(
                    text = "Se eliminarán del almacenamiento interno de la app las canciones descargadas que no formen parte de otras playlists guardadas sin conexión.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary
                )
            },
            actions = {
                TextButton(onClick = { playlistToRemoveOffline = null }) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
                SpatialActionButton(
                    text = "Quitar",
                    primary = true,
                    onClick = {
                        playlistToRemoveOffline = null
                        onRemoveOfflineDownload(target.id)
                    }
                )
            }
        )
    }

    // --- VISTA 1: DETALLE DE UNA PLAYLIST SELECCIONADA ---
    if (activePlaylist != null) {
        val isSyncingActive = !isFavoritesSpecial && syncingPlaylistIds.contains(activePlaylist.id)
        val pendingNewActive = if (isFavoritesSpecial) 0 else (pendingNewCounts[activePlaylist.id] ?: 0)
        LaunchedEffect(activePlaylist.id, activePlaylist.sourceUrl) {
            if (!isFavoritesSpecial && !activePlaylist.sourceUrl.isNullOrBlank()) {
                onCheckLinkedPlaylistUpdates(activePlaylist.id)
            }
        }
        val firstArt = activePlaylist.songs.firstOrNull { it.albumArtUri != null }?.albumArtUri
        val customCoverFile = remember(activePlaylist.customArtworkPath) {
            activePlaylist.customArtworkPath?.takeIf { it.isNotBlank() }?.let { java.io.File(it) }?.takeIf { it.exists() }
        }
        val displayedPlaylistArt: Any? = customCoverFile ?: firstArt
        val remoteCacheKeys = remember(isFavoritesSpecial, activePlaylist.id, activePlaylist.songs) {
            if (isFavoritesSpecial) emptyList()
            else activePlaylist.songs
                .filter { !it.sourceUrl.isNullOrBlank() }
                .mapNotNull { YouTubeHelper.buildCacheKey(it.sourceUrl) }
                .distinct()
        }
        val offlineDownloadedKeys = remember(activePlaylist.id, activePlaylist.songs, downloadState.offlineVersion) {
            remoteCacheKeys.filter {
                PlaybackService.isTrackOfflineDownloadedByKey(context, it)
            }.toHashSet()
        }
        val isDownloadingThis = !isFavoritesSpecial && YouTubeHelper.isYouTubeSupported && downloadState.activePlaylistId == activePlaylist.id
        val isQueuedThis = !isFavoritesSpecial && YouTubeHelper.isYouTubeSupported && activePlaylist.id in downloadState.queuedPlaylistIds
        val hasRemoteTracks = !isFavoritesSpecial && YouTubeHelper.isYouTubeSupported && remoteCacheKeys.isNotEmpty()
        val missingOfflineCount = (remoteCacheKeys.size - offlineDownloadedKeys.size).coerceAtLeast(0)
        val isAllRemoteOffline = hasRemoteTracks && missingOfflineCount == 0

        Column(modifier = Modifier.fillMaxSize()) {
            // Barra superior de regreso + acciones de YouTube / Offline
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = "Playlists",
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = { onSelectPlaylistId(null) }
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (YouTubeHelper.isYouTubeSupported && !isFavoritesSpecial) {
                        val isScActive = NetworkClient.isSoundCloudUrl(activePlaylist.sourceUrl)
                        if (!activePlaylist.sourceUrl.isNullOrBlank()) {
                            SpatialPillChip(
                                label = when {
                                    isSyncingActive -> "Sincronizando..."
                                    pendingNewActive > 0 -> "+$pendingNewActive nueva(s)"
                                    isScActive -> "Sincronizar SC"
                                    else -> "Sincronizar YT"
                                },
                                icon = Icons.Rounded.Sync,
                                selected = isSyncingActive || pendingNewActive > 0,
                                accentColor = if (pendingNewActive > 0) SpatialIce else SpatialFrostWhite,
                                enabled = !isSyncingActive,
                                onClick = {
                                    onSyncYouTubePlaylist(activePlaylist.id, null, false) { _, msg ->
                                        SpatialToastManager.show(msg)
                                    }
                                }
                            )
                        } else {
                            SpatialPillChip(
                                label = "Vincular",
                                icon = Icons.Rounded.Link,
                                selected = false,
                                onClick = {
                                    linkUrlValue = ""
                                    playlistToLinkUrl = activePlaylist
                                }
                            )
                        }
                    }
                    if (!isFavoritesSpecial && activePlaylist.songs.isNotEmpty()) {
                        val editStyle = LocalSpatialStyle.current
                        SpatialGlassIconButton(
                            onClick = { isEditMode = !isEditMode },
                            icon = if (isEditMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                            contentDescription = if (isEditMode) "Finalizar edición" else "Editar orden de playlist",
                            selected = isEditMode,
                            tint = if (isEditMode) editStyle.accentColor else SpatialFrostWhite
                        )
                    }
                    if (hasRemoteTracks) {
                        val dlIcon = when {
                            isDownloadingThis || isQueuedThis -> Icons.Rounded.Close
                            activePlaylist.isDownloadedOffline && isAllRemoteOffline -> Icons.Rounded.DownloadDone
                            else -> Icons.Rounded.Download
                        }
                        val dlTint = when {
                            isDownloadingThis || isQueuedThis -> SpatialRose
                            activePlaylist.isDownloadedOffline -> SpatialIce
                            else -> SpatialFrostWhite
                        }
                        SpatialGlassIconButton(
                            onClick = {
                                when {
                                    isDownloadingThis || isQueuedThis -> onCancelDownload(activePlaylist.id)
                                    activePlaylist.isDownloadedOffline && isAllRemoteOffline -> {
                                        playlistToRemoveOffline = activePlaylist
                                    }
                                    else -> onDownloadPlaylist(activePlaylist.id)
                                }
                            },
                            icon = dlIcon,
                            contentDescription = "Descarga sin conexión",
                            selected = activePlaylist.isDownloadedOffline || isDownloadingThis,
                            tint = dlTint,
                            size = 38.dp,
                            iconSize = 19.dp
                        )
                    }
                    SpatialThemePickerButton(
                        selectedTheme = selectedThemeMode,
                        onSelectTheme = onSelectThemeMode
                    )
                }
            }

            if (activePlaylist.songs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = bottomContentPadding / 2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(28.dp),
                        containerColor = SpatialGlassSurfaceRaised
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = activePlaylist.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = SpatialTextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (isFavoritesSpecial) {
                                    "Aún no tienes canciones favoritas. Toca el corazón en cualquier canción local, de YouTube o de SoundCloud para guardarla aquí."
                                } else {
                                    "Esta playlist está vacía. Usa el menú de opciones (⋮) en cualquier canción local, de YouTube o SoundCloud para agregarla aquí."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = SpatialTextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                val detailListState = rememberLazyListState()
                var revealedSongKey by remember(activePlaylist.id) { mutableStateOf<String?>(null) }
                var armedDeleteSongKey by remember(activePlaylist.id) { mutableStateOf<String?>(null) }
                LaunchedEffect(detailListState.isScrollInProgress, isEditMode) {
                    if ((detailListState.isScrollInProgress || isEditMode) && revealedSongKey != null) {
                        revealedSongKey = null
                        armedDeleteSongKey = null
                    }
                }
                val canReorder = isEditMode && !isFavoritesSpecial && songSearchQuery.isBlank() && activePlaylist.songs.size > 1
                val reorderState = rememberSpatialDragReorderState(
                    detailListState,
                    activePlaylist.id,
                    canReorder
                )

                val filteredPlaylistSongs = if (songSearchQuery.isBlank()) {
                    activePlaylist.songs
                } else {
                    val q = songSearchQuery.trim()
                    activePlaylist.songs.filter {
                        it.title.contains(q, ignoreCase = true) ||
                            it.artist.contains(q, ignoreCase = true)
                    }
                }

                val detailSongKeys by remember(filteredPlaylistSongs) {
                    derivedStateOf {
                        val counts = HashMap<Long, Int>(filteredPlaylistSongs.size)
                        filteredPlaylistSongs.map { song ->
                            val occ = counts[song.id] ?: 0
                            counts[song.id] = occ + 1
                            "pl_${song.id}_${song.uri}_$occ"
                        }
                    }
                }

                LazyColumn(
                    state = detailListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomContentPadding)
                ) {
                    // Cabecera espacial de la playlist
                    item(key = "playlist_detail_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(164.dp)
                                    .shadow(22.dp, RoundedCornerShape(26.dp), spotColor = if (isFavoritesSpecial) SpatialRose.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.7f))
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(
                                        if (isFavoritesSpecial) {
                                            Brush.linearGradient(
                                                listOf(SpatialRose.copy(alpha = 0.85f), Color(0xFF7B285A))
                                            )
                                        } else {
                                            Brush.linearGradient(
                                                listOf(SpatialGlassSurfaceRaised, SpatialGlassSurfaceRaised)
                                            )
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        Brush.linearGradient(
                                            if (isFavoritesSpecial) {
                                                listOf(SpatialRose.copy(alpha = 0.7f), SpatialBorderSubtle)
                                            } else {
                                                listOf(SpatialBorderLight, SpatialBorderSubtle)
                                            }
                                        ),
                                        RoundedCornerShape(26.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isFavoritesSpecial) {
                                    if (firstArt != null) {
                                        AsyncImage(
                                            model = firstArt,
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop,
                                            alpha = 0.28f
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.Favorite,
                                        contentDescription = "Favoritos",
                                        tint = SpatialFrostWhite,
                                        modifier = Modifier.size(62.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                        contentDescription = null,
                                        tint = SpatialTextMuted,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    if (displayedPlaylistArt != null) {
                                        AsyncImage(
                                            model = displayedPlaylistArt,
                                            contentDescription = activePlaylist.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                    val coverStyle = LocalSpatialStyle.current
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp)
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(coverStyle.dockSurfaceColor)
                                            .border(1.dp, SpatialBorderLight, CircleShape)
                                            .clickable {
                                                coverPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Cambiar portada de playlist",
                                            tint = SpatialFrostWhite,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Text(
                                text = activePlaylist.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = SpatialTextPrimary,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = buildString {
                                    append("${activePlaylist.songs.size} canciones")
                                    if (!activePlaylist.sourceUrl.isNullOrBlank()) {
                                        val isScActive = NetworkClient.isSoundCloudUrl(activePlaylist.sourceUrl)
                                        append(
                                            when {
                                                isSyncingActive -> " • Sincronizando..."
                                                isScActive -> " • Sincronizada con SoundCloud"
                                                else -> " • Sincronizada con YouTube"
                                            }
                                        )
                                    }
                                    if (activePlaylist.isDownloadedOffline && isAllRemoteOffline) {
                                        append(" • Sin conexión")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextSecondary
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SpatialActionButton(
                                    text = "Reproducir",
                                    icon = Icons.Rounded.PlayArrow,
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onSongSelected(activePlaylist.songs.first(), activePlaylist.songs)
                                    }
                                )
                                SpatialActionButton(
                                    text = "Aleatorio",
                                    icon = Icons.Rounded.Shuffle,
                                    primary = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onShufflePlayAll(activePlaylist.songs) }
                                )
                            }

                            if (isSyncingActive) {
                                Spacer(modifier = Modifier.height(12.dp))
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CircleShape),
                                    color = SpatialFrostWhite,
                                    trackColor = Color.White.copy(alpha = 0.14f)
                                )
                            }

                            if (!isFavoritesSpecial && activePlaylist.songs.isNotEmpty()) {
                        val editStyle = LocalSpatialStyle.current
                        SpatialGlassIconButton(
                            onClick = { isEditMode = !isEditMode },
                            icon = if (isEditMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                            contentDescription = if (isEditMode) "Finalizar edición" else "Editar orden de playlist",
                            selected = isEditMode,
                            tint = if (isEditMode) editStyle.accentColor else SpatialFrostWhite
                        )
                    }
                    if (hasRemoteTracks) {
                                Spacer(modifier = Modifier.height(10.dp))
                                when {
                                    isDownloadingThis -> {
                                        SpatialGlassSurface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(16.dp),
                                            containerColor = SpatialGlassSurfaceRaised
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "Descargando sin conexión (${downloadState.completedTracks}/${downloadState.totalTracks})",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            color = SpatialFrostWhite
                                                        )
                                                        if (downloadState.currentTrackTitle.isNotBlank()) {
                                                            Text(
                                                                text = downloadState.currentTrackTitle,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = SpatialTextSecondary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    SpatialPillChip(
                                                        label = "Cancelar",
                                                        icon = Icons.Rounded.Close,
                                                        selected = false,
                                                        onClick = { onCancelDownload(activePlaylist.id) }
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(8.dp))
                                                val total = downloadState.totalTracks.coerceAtLeast(1).toFloat()
                                                val progress = ((downloadState.completedTracks + downloadState.currentTrackProgress) / total)
                                                    .coerceIn(0f, 1f)
                                                LinearProgressIndicator(
                                                    progress = { progress },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(5.dp)
                                                        .clip(CircleShape),
                                                    color = SpatialIce,
                                                    trackColor = Color.White.copy(alpha = 0.14f),
                                                    gapSize = 0.dp,
                                                    drawStopIndicator = {}
                                                )
                                            }
                                        }
                                    }

                                    isQueuedThis -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            SpatialPillChip(
                                                label = "En cola (${remoteCacheKeys.size} pistas)",
                                                icon = Icons.Rounded.Download,
                                                selected = true,
                                                accentColor = SpatialIce,
                                                onClick = {}
                                            )
                                            SpatialPillChip(
                                                label = "Cancelar",
                                                icon = Icons.Rounded.Close,
                                                selected = false,
                                                onClick = { onCancelDownload(activePlaylist.id) }
                                            )
                                        }
                                    }

                                    activePlaylist.isDownloadedOffline && missingOfflineCount > 0 -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            SpatialPillChip(
                                                label = "${offlineDownloadedKeys.size}/${remoteCacheKeys.size} • Descargar faltantes",
                                                icon = Icons.Rounded.Download,
                                                selected = true,
                                                accentColor = SpatialIce,
                                                modifier = Modifier.weight(1f),
                                                onClick = { onDownloadPlaylist(activePlaylist.id) }
                                            )
                                            SpatialPillChip(
                                                label = "Quitar",
                                                icon = Icons.Rounded.DeleteOutline,
                                                selected = false,
                                                onClick = { playlistToRemoveOffline = activePlaylist }
                                            )
                                        }
                                    }

                                    activePlaylist.isDownloadedOffline && isAllRemoteOffline -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            SpatialPillChip(
                                                label = "Disponible sin conexión (${remoteCacheKeys.size})",
                                                icon = Icons.Rounded.DownloadDone,
                                                selected = true,
                                                accentColor = SpatialIce,
                                                onClick = { playlistToRemoveOffline = activePlaylist }
                                            )
                                        }
                                    }

                                    else -> {
                                        SpatialPillChip(
                                            label = "Descargar playlist sin conexión (${remoteCacheKeys.size})",
                                            icon = Icons.Rounded.Download,
                                            selected = false,
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = { onDownloadPlaylist(activePlaylist.id) }
                                        )
                                    }
                                }
                            }

                            if (isEditMode && !isFavoritesSpecial) {
                                Spacer(modifier = Modifier.height(12.dp))
                                val sortStyle = LocalSpatialStyle.current
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PlaylistSortMode.entries.forEach { mode ->
                                        SpatialPillChip(
                                            label = mode.label,
                                            selected = false,
                                            accentColor = sortStyle.accentColor,
                                            onClick = { onSortPlaylist(activePlaylist.id, mode) }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            SpatialSearchBar(
                                query = songSearchQuery,
                                onQueryChange = { songSearchQuery = it },
                                placeholder = "Buscar en esta playlist...",
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    if (filteredPlaylistSongs.isEmpty()) {
                        item(key = "playlist_detail_empty_filter") {
                            Text(
                                text = "No se encontraron canciones para \"$songSearchQuery\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SpatialTextMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp, horizontal = 16.dp)
                            )
                        }
                    }

                    itemsIndexed(
                        items = filteredPlaylistSongs,
                        key = { index, _ -> detailSongKeys.getOrElse(index) { "pl_fallback_$index" } }
                    ) { index, song ->
                        val isPlayingThis = song.id == currentPlayingSongId
                        val isDragging = reorderState.draggingIndex == index
                        val stableKey = detailSongKeys.getOrElse(index) { "pl_fallback_$index" }
                        val trackKey = YouTubeHelper.buildCacheKey(song.sourceUrl)
                        val isTrackOffline = trackKey != null && trackKey in offlineDownloadedKeys
                        val isRevealed = !isEditMode && revealedSongKey == stableKey && !isDragging
                        val isArmed = armedDeleteSongKey == stableKey && isRevealed

                        SwipeToDeletePlaylistRow(
                            itemKey = stableKey,
                            isRevealed = isRevealed,
                            isArmed = isArmed,
                            dragEnabled = !isEditMode && !isDragging,
                            modifier = Modifier.spatialReorderItemGraphics(isDragging, reorderState.dragOffsetY),
                            onRevealChange = { open ->
                                if (open) {
                                    revealedSongKey = stableKey
                                    if (armedDeleteSongKey != stableKey) {
                                        armedDeleteSongKey = null
                                    }
                                } else if (revealedSongKey == stableKey) {
                                    revealedSongKey = null
                                    armedDeleteSongKey = null
                                }
                            },
                            onArmDelete = {
                                armedDeleteSongKey = stableKey
                            },
                            onConfirmDelete = {
                                revealedSongKey = null
                                armedDeleteSongKey = null
                                if (isFavoritesSpecial) {
                                    onRemoveFavoriteWithUndo(song)
                                } else {
                                    onRemoveSongFromPlaylist(activePlaylist.id, song.id)
                                }
                            }
                        ) {
                            SpatialSongRowCard(
                                title = song.title,
                                subtitle = song.artist,
                                artworkUri = song.albumArtUri,
                                isPlaying = isPlayingThis,
                                isOfflineDownloaded = isTrackOffline,
                                onClick = {
                                    if (revealedSongKey != null) {
                                        revealedSongKey = null
                                        armedDeleteSongKey = null
                                    } else {
                                        onSongSelected(song, activePlaylist.songs)
                                    }
                                },
                                trailingContent = if (canReorder) {
                                    {
                                        SpatialReorderDragHandle(
                                            state = reorderState,
                                            itemKey = stableKey,
                                            index = index,
                                            itemCount = activePlaylist.songs.size,
                                            headerOffset = 1,
                                            onMove = { from, to ->
                                                revealedSongKey = null
                                                armedDeleteSongKey = null
                                                onMovePlaylistSong(activePlaylist.id, from, to)
                                            }
                                        )
                                    }
                                } else {
                                    null
                                },
                                menuContent = { dismissMenu ->
                                    SpatialDropdownItem(
                                        text = "Reproducir a continuación",
                                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        onClick = {
                                            dismissMenu()
                                            onPlayNext(song)
                                        }
                                    )
                                    SpatialDropdownItem(
                                        text = "Agregar al final de la cola",
                                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                        onClick = {
                                            dismissMenu()
                                            onAddToQueue(song)
                                        }
                                    )
                                    SpatialDropdownItem(
                                        text = if (isFavoritesSpecial) "Quitar de favoritos" else "Quitar de la playlist",
                                        icon = if (isFavoritesSpecial) Icons.Rounded.FavoriteBorder else Icons.Rounded.PlaylistRemove,
                                        tint = SpatialDanger,
                                        onClick = {
                                            dismissMenu()
                                            revealedSongKey = null
                                            armedDeleteSongKey = null
                                            if (isFavoritesSpecial) {
                                                onRemoveFavoriteWithUndo(song)
                                            } else {
                                                onRemoveSongFromPlaylist(activePlaylist.id, song.id)
                                            }
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
    // --- VISTA 2: GRILLA ESPACIAL DE PLAYLISTS (ESTILO ORIGINAL 1X) ---
    else {
        Column(modifier = Modifier.fillMaxSize()) {
            SpatialSectionHeader(
                eyebrow = "Colecciones",
                title = "Playlists",
                subtitle = "${playlists.size} listas guardadas • Favoritos",
                actions = {
                    SpatialGlassIconButton(
                        onClick = onOpenGlobalHistory,
                        icon = Icons.Rounded.History,
                        contentDescription = "Historial global",
                        size = 40.dp,
                        iconSize = 19.dp
                    )
                    if (YouTubeHelper.isYouTubeSupported && !isFavoritesSpecial) {
                        SpatialGlassIconButton(
                            onClick = { showImportDialog = true },
                            icon = Icons.Rounded.Download,
                            contentDescription = "Importar playlist"
                        )
                    }
                    SpatialGlassIconButton(
                        onClick = { showCreateDialog = true },
                        icon = Icons.Rounded.Add,
                        contentDescription = "Nueva playlist",
                        selected = true,
                        tint = SpatialFrostWhite
                    )
                    SpatialThemePickerButton(
                        selectedTheme = selectedThemeMode,
                        onSelectTheme = onSelectThemeMode
                    )
                }
            )

            if (playlists.isNotEmpty() || savedAlbums.isNotEmpty()) {
                SpatialSearchBar(
                    query = playlistSearchQuery,
                    onQueryChange = { playlistSearchQuery = it },
                    placeholder = "Buscar en biblioteca...",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            val orderedPlaylists = remember(playlists) {
                playlists.sortedByDescending { it.isPinned }
            }
            val orderedSavedAlbums = remember(savedAlbums) {
                savedAlbums.sortedByDescending { it.isPinned }
            }
            val filteredPlaylists = if (playlistSearchQuery.isBlank()) {
                orderedPlaylists
            } else {
                val q = playlistSearchQuery.trim()
                orderedPlaylists.filter { it.name.contains(q, ignoreCase = true) }
            }
            val filteredSavedAlbums = if (playlistSearchQuery.isBlank()) {
                orderedSavedAlbums
            } else {
                val q = playlistSearchQuery.trim()
                orderedSavedAlbums.filter {
                    it.title.contains(q, ignoreCase = true) ||
                        it.artist.contains(q, ignoreCase = true)
                }
            }
            val showFavoritesBanner = playlistSearchQuery.isBlank() ||
                "favoritos".contains(playlistSearchQuery.trim(), ignoreCase = true)

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = bottomContentPadding
                ),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (showFavoritesBanner) {
                    item(
                        key = FAVORITES_PLAYLIST_ID,
                        span = { GridItemSpan(2) }
                    ) {
                        val favFirstArt = favoriteSongs.firstOrNull { it.albumArtUri != null }?.albumArtUri
                        val isFavoritesOriginActive = activePlaybackOrigin?.kind == PlaybackOriginKind.FAVORITES
                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(114.dp)
                                .spatialOuterGlow(
                                    enabled = isFavoritesOriginActive,
                                    color = SpatialRose,
                                    cornerRadius = 24.dp,
                                    spread = 4.dp
                                )
                                .border(
                                    width = if (isFavoritesOriginActive) 1.6.dp else 1.dp,
                                    brush = Brush.linearGradient(
                                        if (isFavoritesOriginActive) {
                                            listOf(SpatialRose, SpatialFrostWhite.copy(alpha = 0.65f))
                                        } else {
                                            listOf(SpatialRose.copy(alpha = 0.55f), SpatialBorderSubtle)
                                        }
                                    ),
                                    shape = RoundedCornerShape(24.dp)
                                ),
                            shape = RoundedCornerShape(24.dp),
                            containerColor = Color.Transparent,
                            elevationShadow = 0.dp,
                            onClick = { onSelectPlaylistId(FAVORITES_PLAYLIST_ID) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                SpatialRose.copy(alpha = 0.30f),
                                                Color(0xFF7B285A).copy(alpha = 0.24f),
                                                SpatialGlassSurfaceRaised
                                            )
                                        )
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(76.dp)
                                            .shadow(12.dp, RoundedCornerShape(20.dp), spotColor = SpatialRose.copy(alpha = 0.5f))
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(SpatialRose, Color(0xFF7B285A))
                                                )
                                            )
                                            .border(
                                                1.dp,
                                                Color.White.copy(alpha = 0.28f),
                                                RoundedCornerShape(20.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (favFirstArt != null) {
                                            AsyncImage(
                                                model = favFirstArt,
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop,
                                                alpha = 0.26f
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.Favorite,
                                            contentDescription = "Favoritos",
                                            tint = SpatialFrostWhite,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "DESTACADA",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SpatialRose.copy(alpha = 0.95f),
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Favoritos",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = SpatialTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (favoriteSongs.size == 1) "1 canción guardada" else "${favoriteSongs.size} canciones guardadas",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SpatialTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (favoriteSongs.isNotEmpty()) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                onClick = { onShufflePlayAll(favoriteSongs) },
                                                modifier = Modifier.size(36.dp),
                                                shape = CircleShape,
                                                color = Color.White.copy(alpha = 0.16f)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Shuffle,
                                                        contentDescription = "Favoritos aleatorio",
                                                        tint = SpatialFrostWhite,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Surface(
                                                onClick = { onSongSelected(favoriteSongs.first(), favoriteSongs) },
                                                modifier = Modifier.size(38.dp),
                                                shape = CircleShape,
                                                color = SpatialFrostWhite.copy(alpha = 0.96f),
                                                shadowElevation = 8.dp
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = "Reproducir favoritos",
                                                        tint = SpatialObsidian,
                                                        modifier = Modifier.size(21.dp)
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

                if (playlists.isEmpty()) {
                    item(
                        key = "empty_playlists_card",
                        span = { GridItemSpan(2) }
                    ) {
                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            shape = RoundedCornerShape(28.dp),
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                SpatialGlassSurface(
                                    modifier = Modifier.size(60.dp),
                                    shape = CircleShape,
                                    containerColor = SpatialGlassSurfaceRaised
                                ) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                            contentDescription = null,
                                            tint = SpatialFrostWhite,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Aún no tienes playlists",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = SpatialTextPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Crea una lista local o importa tus playlists favoritas de YouTube Music.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SpatialTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                SpatialActionButton(
                                    text = "Crear primera playlist",
                                    icon = Icons.Rounded.Add,
                                    primary = true,
                                    onClick = { showCreateDialog = true }
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredPlaylists,
                        key = { it.id }
                    ) { playlist ->
                        var menuExpanded by remember { mutableStateOf(false) }
                        val firstArt = playlist.songs.firstOrNull { it.albumArtUri != null }?.albumArtUri
                        val cardCustomCover = remember(playlist.customArtworkPath) {
                            playlist.customArtworkPath?.takeIf { it.isNotBlank() }?.let { java.io.File(it) }?.takeIf { it.exists() }
                        }
                        val cardArtworkModel: Any? = cardCustomCover ?: firstArt
                        val isSyncingItem = syncingPlaylistIds.contains(playlist.id)
                        val isDlActive = downloadState.activePlaylistId == playlist.id
                        val isDlQueued = playlist.id in downloadState.queuedPlaylistIds
                        val cardRemoteKeys = remember(playlist.id, playlist.songs) {
                            playlist.songs
                                .filter { !it.sourceUrl.isNullOrBlank() }
                                .mapNotNull { YouTubeHelper.buildCacheKey(it.sourceUrl) }
                                .distinct()
                        }
                        val cardOfflineCount = remember(playlist.id, playlist.songs, downloadState.offlineVersion) {
                            cardRemoteKeys.count { PlaybackService.isTrackOfflineDownloadedByKey(context, it) }
                        }
                        val cardIsOfflineComplete = cardRemoteKeys.isNotEmpty() &&
                            playlist.isDownloadedOffline &&
                            cardOfflineCount >= cardRemoteKeys.size

                        val isPlaylistOriginActive = activePlaybackOrigin?.kind == PlaybackOriginKind.PLAYLIST &&
                            activePlaybackOrigin.playlistId == playlist.id

                        SpatialSquareMediaCard(
                            title = playlist.name,
                            isActive = isPlaylistOriginActive,
                            subtitle = buildString {
                                append("${playlist.songs.size} canciones")
                                when {
                                    isDlActive -> append(" • ${downloadState.completedTracks}/${downloadState.totalTracks}")
                                    isDlQueued -> append(" • En cola")
                                    cardIsOfflineComplete -> append(" • Offline")
                                    isSyncingItem -> append(" • Sync...")
                                }
                            },
                            artworkModel = cardArtworkModel,
                            fallbackIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                            onClick = { onSelectPlaylistId(playlist.id) },
                            overlayBadge = {
                                if (playlist.isPinned) {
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
                                                contentDescription = "Fijada",
                                                tint = LocalSpatialStyle.current.accentColor,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                } else if (cardIsOfflineComplete || isDlActive) {
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp),
                                        shape = CircleShape,
                                        color = SpatialGlassRecessed
                                    ) {
                                        Box(modifier = Modifier.padding(5.dp)) {
                                            Icon(
                                                imageVector = if (isDlActive) Icons.Rounded.Download else Icons.Rounded.DownloadDone,
                                                contentDescription = "Sin conexión",
                                                tint = SpatialIce,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                                if (YouTubeHelper.isYouTubeSupported && !playlist.sourceUrl.isNullOrBlank()) {
                                    val isScItem = NetworkClient.isSoundCloudUrl(playlist.sourceUrl)
                                    val pendingCardCount = pendingNewCounts[playlist.id] ?: 0
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp),
                                        shape = CircleShape,
                                        color = if (pendingCardCount > 0) SpatialIce.copy(alpha = 0.9f) else SpatialGlassRecessed
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Sync,
                                                contentDescription = if (isScItem) "SoundCloud Sync" else "YouTube Sync",
                                                tint = when {
                                                    isSyncingItem -> SpatialRose
                                                    pendingCardCount > 0 -> SpatialObsidian
                                                    else -> SpatialFrostWhite
                                                },
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = when {
                                                    isSyncingItem -> "..."
                                                    pendingCardCount > 0 -> "+$pendingCardCount"
                                                    isScItem -> "SC"
                                                    else -> "YT"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (pendingCardCount > 0 && !isSyncingItem) SpatialObsidian else SpatialFrostWhite
                                            )
                                        }
                                    }
                                }
                                if (playlist.songs.isNotEmpty()) {
                                    Surface(
                                        onClick = { onSongSelected(playlist.songs.first(), playlist.songs) },
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp)
                                            .size(34.dp),
                                        shape = CircleShape,
                                        color = SpatialFrostWhite.copy(alpha = 0.96f),
                                        shadowElevation = 8.dp
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Reproducir playlist",
                                                tint = SpatialObsidian,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            },
                            trailingControl = {
                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Opciones de playlist",
                                            tint = SpatialTextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    SpatialDropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        if (playlist.songs.isNotEmpty()) {
                                            SpatialDropdownItem(
                                                text = "Reproducir todo",
                                                icon = Icons.Rounded.PlayArrow,
                                                onClick = {
                                                    menuExpanded = false
                                                    onSongSelected(playlist.songs.first(), playlist.songs)
                                                }
                                            )
                                            SpatialDropdownItem(
                                                text = "Reproducción aleatoria",
                                                icon = Icons.Rounded.Shuffle,
                                                onClick = {
                                                    menuExpanded = false
                                                    onShufflePlayAll(playlist.songs)
                                                }
                                            )
                                        }
                                        if (YouTubeHelper.isYouTubeSupported && !isFavoritesSpecial) {
                                            val isScItem = NetworkClient.isSoundCloudUrl(playlist.sourceUrl)
                                            if (!playlist.sourceUrl.isNullOrBlank()) {
                                                SpatialDropdownItem(
                                                    text = when {
                                                        isSyncingItem -> "Sincronizando..."
                                                        isScItem -> "Sincronizar con SoundCloud"
                                                        else -> "Sincronizar con YouTube"
                                                    },
                                                    icon = Icons.Rounded.Sync,
                                                    enabled = !isSyncingItem,
                                                    onClick = {
                                                        menuExpanded = false
                                                        onSyncYouTubePlaylist(playlist.id, null, false) { _, msg ->
                                                            SpatialToastManager.show(msg)
                                                        }
                                                    }
                                                )
                                            } else {
                                                SpatialDropdownItem(
                                                    text = "Vincular enlace",
                                                    icon = Icons.Rounded.Link,
                                                    onClick = {
                                                        menuExpanded = false
                                                        linkUrlValue = ""
                                                        playlistToLinkUrl = playlist
                                                    }
                                                )
                                            }
                                            if (cardRemoteKeys.isNotEmpty()) {
                                                when {
                                                    isDlActive || isDlQueued -> {
                                                        SpatialDropdownItem(
                                                            text = "Cancelar descarga",
                                                            icon = Icons.Rounded.Close,
                                                            tint = SpatialRose,
                                                            onClick = {
                                                                menuExpanded = false
                                                                onCancelDownload(playlist.id)
                                                            }
                                                        )
                                                    }
                                                    playlist.isDownloadedOffline && cardOfflineCount < cardRemoteKeys.size -> {
                                                        SpatialDropdownItem(
                                                            text = "Descargar faltantes",
                                                            icon = Icons.Rounded.Download,
                                                            onClick = {
                                                                menuExpanded = false
                                                                onDownloadPlaylist(playlist.id)
                                                            }
                                                        )
                                                        SpatialDropdownItem(
                                                            text = "Quitar descarga offline",
                                                            icon = Icons.Rounded.DeleteOutline,
                                                            tint = SpatialDanger,
                                                            onClick = {
                                                                menuExpanded = false
                                                                playlistToRemoveOffline = playlist
                                                            }
                                                        )
                                                    }
                                                    playlist.isDownloadedOffline -> {
                                                        SpatialDropdownItem(
                                                            text = "Quitar descarga offline",
                                                            icon = Icons.Rounded.DeleteOutline,
                                                            tint = SpatialDanger,
                                                            onClick = {
                                                                menuExpanded = false
                                                                playlistToRemoveOffline = playlist
                                                            }
                                                        )
                                                    }
                                                    else -> {
                                                        SpatialDropdownItem(
                                                            text = "Descargar sin conexión",
                                                            icon = Icons.Rounded.Download,
                                                            onClick = {
                                                                menuExpanded = false
                                                                onDownloadPlaylist(playlist.id)
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        SpatialDropdownItem(
                                            text = if (playlist.isPinned) "Desfijar" else "Fijar arriba",
                                            icon = Icons.Rounded.PushPin,
                                            onClick = {
                                                menuExpanded = false
                                                onTogglePinPlaylist(playlist.id)
                                            }
                                        )
                                        if (!playlist.customArtworkPath.isNullOrBlank()) {
                                            SpatialDropdownItem(
                                                text = "Restablecer portada",
                                                icon = Icons.Rounded.Image,
                                                onClick = {
                                                    menuExpanded = false
                                                    onClearPlaylistCustomArtwork(playlist.id)
                                                }
                                            )
                                        }
                                        SpatialDropdownItem(
                                            text = "Renombrar",
                                            icon = Icons.Rounded.Edit,
                                            onClick = {
                                                menuExpanded = false
                                                renameValue = playlist.name
                                                playlistToRename = playlist
                                            }
                                        )
                                        SpatialDropdownItem(
                                            text = "Eliminar playlist",
                                            icon = Icons.Rounded.DeleteOutline,
                                            tint = SpatialDanger,
                                            onClick = {
                                                menuExpanded = false
                                                onDeletePlaylist(playlist.id)
                                            }
                                        )
                                    }
                                }
                            }
                        )
                    }
                }

                if (filteredSavedAlbums.isNotEmpty()) {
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
            }
        }
    }
}

@Composable
private fun SwipeToDeletePlaylistRow(
    itemKey: String,
    isRevealed: Boolean,
    isArmed: Boolean,
    dragEnabled: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onArmDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val style = LocalSpatialStyle.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val revealWidthPx = with(density) { 68.dp.toPx() }
    val offsetX = remember(itemKey) { Animatable(0f) }

    LaunchedEffect(isRevealed) {
        val target = if (isRevealed) -revealWidthPx else 0f
        if (offsetX.value != target) {
            offsetX.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
            )
        }
    }

    val buttonBg by animateColorAsState(
        targetValue = if (isArmed) Color(0xE647111A) else style.dockSurfaceColor,
        animationSpec = tween(durationMillis = 160),
        label = "swipeTrashBg"
    )
    val buttonBorder by animateColorAsState(
        targetValue = if (isArmed) SpatialDanger else SpatialBorderSubtle,
        animationSpec = tween(durationMillis = 160),
        label = "swipeTrashBorder"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isArmed) SpatialDanger else SpatialTextSecondary,
        animationSpec = tween(durationMillis = 160),
        label = "swipeTrashIcon"
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (isArmed) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "swipeTrashScale"
    )

    Box(modifier = modifier.fillMaxWidth()) {
        if (isRevealed || offsetX.value < -1f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp, top = 3.5.dp, bottom = 3.5.dp)
                    .size(56.dp)
                    .scale(buttonScale)
                    .clip(RoundedCornerShape(18.dp))
                    .background(buttonBg)
                    .border(
                        width = if (isArmed) 1.4.dp else 1.dp,
                        color = buttonBorder,
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable {
                        if (isArmed) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onConfirmDelete()
                        } else {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onArmDelete()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isArmed) Icons.Rounded.Delete else Icons.Rounded.DeleteOutline,
                    contentDescription = if (isArmed) "Confirmar eliminación" else "Eliminar de la lista",
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(x = offsetX.value.roundToInt(), y = 0) }
                .then(
                    if (dragEnabled) {
                        Modifier.pointerInput(itemKey, revealWidthPx) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { change, dragAmount ->
                                    val next = (offsetX.value + dragAmount).coerceIn(-revealWidthPx * 1.15f, 0f)
                                    if (next < 0f || offsetX.value < 0f) {
                                        change.consume()
                                        coroutineScope.launch {
                                            offsetX.snapTo(next)
                                        }
                                    }
                                },
                                onDragEnd = {
                                    val shouldOpen = -offsetX.value > revealWidthPx * 0.40f
                                    onRevealChange(shouldOpen)
                                    coroutineScope.launch {
                                        offsetX.animateTo(
                                            targetValue = if (shouldOpen) -revealWidthPx else 0f,
                                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                },
                                onDragCancel = {
                                    val shouldOpen = -offsetX.value > revealWidthPx * 0.40f
                                    onRevealChange(shouldOpen)
                                    coroutineScope.launch {
                                        offsetX.animateTo(
                                            targetValue = if (shouldOpen) -revealWidthPx else 0f,
                                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }
    }
}
