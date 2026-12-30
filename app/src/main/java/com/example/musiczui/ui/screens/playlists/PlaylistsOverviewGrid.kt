package com.example.musiczui.ui.screens.playlists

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.PlaybackService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.PlaylistDownloadState
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialDropdownMenu
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSectionHeader
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.components.spatialOuterGlow
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode
import com.example.musiczui.util.SpatialToastManager
import java.io.File

@Composable
internal fun PlaylistsOverviewGrid(
    playlists: List<Playlist>,
    savedAlbums: List<SavedAlbum>,
    favoriteSongs: List<Song>,
    playlistSearchQuery: String,
    onPlaylistSearchQueryChange: (String) -> Unit,
    gridState: LazyGridState,
    activePlaybackOrigin: PlaybackOrigin?,
    syncingPlaylistIds: Set<String>,
    pendingNewCounts: Map<String, Int>,
    downloadState: PlaylistDownloadState,
    selectedThemeMode: SpatialThemeMode,
    bottomContentPadding: Dp,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onOpenGlobalHistory: () -> Unit,
    onOpenCreateDialog: () -> Unit,
    onOpenImportDialog: () -> Unit,
    onOpenRenameDialog: (Playlist) -> Unit,
    onOpenLinkDialog: (Playlist) -> Unit,
    onOpenRemoveOfflineDialog: (Playlist) -> Unit,
    onSelectPlaylistId: (String?) -> Unit,
    onSongSelected: (Song, List<Song>) -> Unit,
    onShufflePlayAll: (List<Song>) -> Unit,
    onTogglePinPlaylist: (String) -> Unit,
    onClearPlaylistCustomArtwork: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onSyncYouTubePlaylist: (String, String?, Boolean, ((Boolean, String) -> Unit)?) -> Unit,
    onDownloadPlaylist: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onOpenSavedAlbum: (SavedAlbum) -> Unit,
    onTogglePinSavedAlbum: (String) -> Unit,
    onRemoveSavedAlbum: (String) -> Unit
) {
    val context = LocalContext.current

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
                if (YouTubeHelper.isYouTubeSupported) {
                    SpatialGlassIconButton(
                        onClick = onOpenImportDialog,
                        icon = Icons.Rounded.Download,
                        contentDescription = "Importar playlist"
                    )
                }
                SpatialGlassIconButton(
                    onClick = onOpenCreateDialog,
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
                onQueryChange = onPlaylistSearchQueryChange,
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
            state = gridState,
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
                                onClick = onOpenCreateDialog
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
                        playlist.customArtworkPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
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
                                    if (YouTubeHelper.isYouTubeSupported) {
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
                                                    onOpenLinkDialog(playlist)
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
                                                            onOpenRemoveOfflineDialog(playlist)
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
                                                            onOpenRemoveOfflineDialog(playlist)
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
                                            onOpenRenameDialog(playlist)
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

            savedAlbumsGridItems(
                filteredSavedAlbums = filteredSavedAlbums,
                activePlaybackOrigin = activePlaybackOrigin,
                onOpenSavedAlbum = onOpenSavedAlbum,
                onTogglePinSavedAlbum = onTogglePinSavedAlbum,
                onRemoveSavedAlbum = onRemoveSavedAlbum
            )
        }
    }
}
