package com.example.musiczui.ui.screens.playlists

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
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
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.PlaybackService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.PlaylistDownloadState
import com.example.musiczui.model.PlaylistSortMode
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialReorderDragHandle
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.components.rememberSpatialDragReorderState
import com.example.musiczui.ui.components.spatialReorderItemGraphics
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode
import com.example.musiczui.util.SpatialToastManager
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun PlaylistDetailView(
    activePlaylist: Playlist,
    isFavoritesSpecial: Boolean,
    isEditMode: Boolean,
    currentPlayingSongId: Long?,
    syncingPlaylistIds: Set<String>,
    pendingNewCounts: Map<String, Int>,
    downloadState: PlaylistDownloadState,
    selectedThemeMode: SpatialThemeMode,
    bottomContentPadding: Dp,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onBackToOverview: () -> Unit,
    onEnterEditMode: () -> Unit,
    onCancelEditMode: () -> Unit,
    onSaveEditMode: () -> Unit,
    onPickCustomCover: () -> Unit,
    onOpenLinkDialog: (Playlist) -> Unit,
    onOpenRemoveOfflineDialog: (Playlist) -> Unit,
    onCheckLinkedPlaylistUpdates: (String) -> Unit,
    onSyncYouTubePlaylist: (String, String?, Boolean, ((Boolean, String) -> Unit)?) -> Unit,
    onDownloadPlaylist: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onSortPlaylist: (String, PlaylistSortMode) -> Unit,
    onSongSelected: (Song, List<Song>) -> Unit,
    onShufflePlayAll: (List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onRemoveFavoriteWithUndo: (Song) -> Unit,
    onRemoveSongFromPlaylist: (String, Long) -> Unit,
    onMovePlaylistSong: (String, Int, Int) -> Unit
) {
    val context = LocalContext.current
    var songSearchQuery by remember(activePlaylist.id) { mutableStateOf("") }

    val isSyncingActive = !isFavoritesSpecial && syncingPlaylistIds.contains(activePlaylist.id)
    val pendingNewActive = if (isFavoritesSpecial) 0 else (pendingNewCounts[activePlaylist.id] ?: 0)
    LaunchedEffect(activePlaylist.id, activePlaylist.sourceUrl) {
        if (!isFavoritesSpecial && !activePlaylist.sourceUrl.isNullOrBlank()) {
            onCheckLinkedPlaylistUpdates(activePlaylist.id)
        }
    }
    val firstArt = activePlaylist.songs.firstOrNull { it.albumArtUri != null }?.albumArtUri
    val customCoverFile = remember(activePlaylist.customArtworkPath) {
        activePlaylist.customArtworkPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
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

    val editScrimAlpha by animateFloatAsState(
        targetValue = if (isEditMode) 0.44f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "playlistEditScrim"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                if (editScrimAlpha > 0.005f) {
                    drawRect(color = Color.Black, alpha = editScrimAlpha)
                }
            }
    ) {
        // Barra superior: en modo edición muestra solo ✕ (cancelar) y ✓ (guardar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isEditMode) {
                val editStyle = LocalSpatialStyle.current
                SpatialGlassIconButton(
                    onClick = onCancelEditMode,
                    icon = Icons.Rounded.Close,
                    contentDescription = "Cancelar edición",
                    tint = SpatialFrostWhite,
                    size = 40.dp,
                    iconSize = 20.dp
                )
                SpatialGlassIconButton(
                    onClick = onSaveEditMode,
                    icon = Icons.Rounded.Check,
                    contentDescription = "Guardar orden",
                    selected = true,
                    tint = editStyle.accentColor,
                    size = 40.dp,
                    iconSize = 20.dp
                )
            } else {
                SpatialPillChip(
                    label = "Playlists",
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = onBackToOverview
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
                                onClick = { onOpenLinkDialog(activePlaylist) }
                            )
                        }
                    }
                    if (!isFavoritesSpecial && activePlaylist.songs.isNotEmpty()) {
                        SpatialGlassIconButton(
                            onClick = onEnterEditMode,
                            icon = Icons.Rounded.Edit,
                            contentDescription = "Editar orden de playlist",
                            tint = SpatialFrostWhite,
                            size = 38.dp,
                            iconSize = 18.dp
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
                                        onOpenRemoveOfflineDialog(activePlaylist)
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
                                        .clickable(onClick = onPickCustomCover),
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

                        if (hasRemoteTracks && (isDownloadingThis || isQueuedThis)) {
                            Spacer(modifier = Modifier.height(10.dp))
                            if (isDownloadingThis) {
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
                            } else {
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
    val gapPx = with(density) { 8.dp.toPx() }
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

    val drag = (-offsetX.value).coerceAtLeast(0f)
    val progress = (drag / revealWidthPx).coerceIn(0f, 1f)
    val eased = progress * progress * (3f - 2f * progress)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
    ) {
        if (isRevealed || drag > 0.5f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp, top = 3.5.dp, bottom = 3.5.dp)
                    .size(56.dp)
                    .graphicsLayer {
                        alpha = eased
                        val s = (0.72f + 0.28f * eased) * buttonScale
                        scaleX = s
                        scaleY = s
                        // Se mantiene siempre estrictamente a la derecha de la fila (nunca detrás del vidrio)
                        translationX = (revealWidthPx - drag).coerceAtLeast(0f) + gapPx * (1f - eased)
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(buttonBg)
                    .border(
                        width = if (isArmed) 1.4.dp else 1.dp,
                        color = buttonBorder,
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable(enabled = progress > 0.35f) {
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
                .offset { IntOffset(x = -drag.roundToInt(), y = 0) }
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
