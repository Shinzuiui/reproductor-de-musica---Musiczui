package com.example.musiczui.ui.screens.playlists

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.viewmodel.controllers.AppMaintenanceController
import com.example.musiczui.viewmodel.controllers.LibraryController
import com.example.musiczui.viewmodel.controllers.PlaybackController

const val FAVORITES_PLAYLIST_ID = "__favorites_special__"

@Composable
fun PlaylistTabScreen(
    library: LibraryController,
    playback: PlaybackController,
    maintenance: AppMaintenanceController,
    onOpenGlobalHistory: () -> Unit = {},
    onOpenLocalSong: (Song, List<Song>) -> Unit,
    onShufflePlayList: (List<Song>) -> Unit,
    isTabVisible: Boolean = true,
    bottomContentPadding: Dp = 156.dp
) {
    val playlists = library.playlists
    val favoriteSongs = library.favoriteSongs
    val selectedPlaylistId = library.selectedPlaylistId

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

    var isEditMode by remember(activePlaylist?.id) { mutableStateOf(false) }
    var editBackupSongs by remember(activePlaylist?.id) { mutableStateOf<List<Song>?>(null) }
    var editBackupCustomKeys by remember(activePlaylist?.id) { mutableStateOf<List<String>?>(null) }

    BackHandler(enabled = isTabVisible && activePlaylist != null) {
        if (isEditMode) {
            editBackupSongs?.let { original ->
                activePlaylist?.let {
                    library.restorePlaylistOrder(it.id, original, editBackupCustomKeys.orEmpty())
                }
            }
            editBackupSongs = null
            editBackupCustomKeys = null
            isEditMode = false
        } else {
            library.updateSelectedPlaylistId(null)
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistToRename by remember { mutableStateOf<Playlist?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var playlistToLinkUrl by remember { mutableStateOf<Playlist?>(null) }
    var playlistToRemoveOffline by remember { mutableStateOf<Playlist?>(null) }
    var playlistSearchQuery by remember { mutableStateOf("") }
    val overviewGridState = rememberLazyGridState()
    var pendingCoverPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }

    // Launcher registrado incondicionalmente para cumplir con el ciclo de vida de ActivityResult
    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val plId = pendingCoverPlaylistId ?: activePlaylist?.id
        pendingCoverPlaylistId = null
        if (uri != null && plId != null && plId != FAVORITES_PLAYLIST_ID) {
            library.setPlaylistCustomArtwork(plId, uri)
        }
    }

    val resolvePlaylistOrigin: (List<Song>) -> PlaybackOrigin = { queue ->
        val selId = library.selectedPlaylistId
        val matched = when {
            selId == FAVORITES_PLAYLIST_ID -> null
            selId != null -> library.playlists.firstOrNull { it.id == selId }
            else -> library.playlists.firstOrNull { it.songs == queue }
        }
        when {
            selId == FAVORITES_PLAYLIST_ID || (selId == null && matched == null && queue == library.favoriteSongs) ->
                PlaybackOrigin(PlaybackOriginKind.FAVORITES, "Favoritos", playlistId = FAVORITES_PLAYLIST_ID)
            matched != null ->
                PlaybackOrigin(PlaybackOriginKind.PLAYLIST, matched.name, playlistId = matched.id)
            else ->
                PlaybackOrigin(PlaybackOriginKind.PLAYLIST, "Playlists")
        }
    }

    val onSongSelected: (Song, List<Song>) -> Unit = { song, activeQueue ->
        playback.updatePlaybackOrigin(resolvePlaylistOrigin(activeQueue))
        onOpenLocalSong(song, activeQueue)
    }
    val onShufflePlayAll: (List<Song>) -> Unit = { activeQueue ->
        playback.updatePlaybackOrigin(resolvePlaylistOrigin(activeQueue))
        onShufflePlayList(activeQueue)
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onCreatePlaylist = library::createPlaylist
        )
    }
    playlistToRename?.let { target ->
        RenamePlaylistDialog(
            playlist = target,
            onDismiss = { playlistToRename = null },
            onRenamePlaylist = library::renamePlaylist
        )
    }
    if (showImportDialog) {
        ImportPlaylistDialog(
            onDismiss = { showImportDialog = false },
            onImportYouTubePlaylist = library::importYouTubePlaylist
        )
    }
    playlistToLinkUrl?.let { target ->
        LinkPlaylistUrlDialog(
            targetPlaylist = target,
            onDismiss = { playlistToLinkUrl = null },
            onSyncYouTubePlaylist = library::syncYouTubePlaylist
        )
    }
    playlistToRemoveOffline?.let { target ->
        RemoveOfflineDownloadDialog(
            targetPlaylist = target,
            onDismiss = { playlistToRemoveOffline = null },
            onConfirmRemove = library::removePlaylistOfflineDownload
        )
    }

    if (activePlaylist != null) {
        PlaylistDetailView(
            activePlaylist = activePlaylist,
            isFavoritesSpecial = isFavoritesSpecial,
            isEditMode = isEditMode,
            currentPlayingSongId = playback.currentSong?.id,
            syncingPlaylistIds = library.syncingPlaylistIds,
            pendingNewCounts = library.playlistPendingNewCounts,
            downloadState = library.downloadState,
            selectedThemeMode = maintenance.selectedThemeMode,
            bottomContentPadding = bottomContentPadding,
            onSelectThemeMode = maintenance::updateSpatialThemeMode,
            onBackToOverview = { library.updateSelectedPlaylistId(null) },
            onEnterEditMode = {
                editBackupSongs = activePlaylist.songs.toList()
                editBackupCustomKeys = activePlaylist.customOrderKeys.toList()
                isEditMode = true
            },
            onCancelEditMode = {
                editBackupSongs?.let { original ->
                    library.restorePlaylistOrder(activePlaylist.id, original, editBackupCustomKeys.orEmpty())
                }
                editBackupSongs = null
                editBackupCustomKeys = null
                isEditMode = false
            },
            onSaveEditMode = {
                editBackupSongs = null
                editBackupCustomKeys = null
                isEditMode = false
            },
            onPickCustomCover = {
                pendingCoverPlaylistId = activePlaylist.id
                coverPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onOpenLinkDialog = { playlistToLinkUrl = it },
            onOpenRemoveOfflineDialog = { playlistToRemoveOffline = it },
            onCheckLinkedPlaylistUpdates = { id -> library.checkLinkedPlaylistForNewTracks(id) },
            onSyncYouTubePlaylist = library::syncYouTubePlaylist,
            onDownloadPlaylist = library::downloadPlaylistOffline,
            onCancelDownload = library::cancelPlaylistDownload,
            onSortPlaylist = library::sortPlaylist,
            onSongSelected = onSongSelected,
            onShufflePlayAll = onShufflePlayAll,
            onPlayNext = playback::playNextInQueue,
            onAddToQueue = playback::addToEndOfQueue,
            onRemoveFavoriteWithUndo = library::removeFavoriteWithUndo,
            onRemoveSongFromPlaylist = library::removeSongFromPlaylist,
            onMovePlaylistSong = library::movePlaylistSong
        )
    } else {
        PlaylistsOverviewGrid(
            playlists = playlists,
            savedAlbums = library.savedAlbums,
            favoriteSongs = favoriteSongs,
            playlistSearchQuery = playlistSearchQuery,
            onPlaylistSearchQueryChange = { playlistSearchQuery = it },
            gridState = overviewGridState,
            activePlaybackOrigin = playback.playbackOrigin,
            syncingPlaylistIds = library.syncingPlaylistIds,
            pendingNewCounts = library.playlistPendingNewCounts,
            downloadState = library.downloadState,
            selectedThemeMode = maintenance.selectedThemeMode,
            bottomContentPadding = bottomContentPadding,
            onSelectThemeMode = maintenance::updateSpatialThemeMode,
            onOpenGlobalHistory = onOpenGlobalHistory,
            onOpenCreateDialog = { showCreateDialog = true },
            onOpenImportDialog = { showImportDialog = true },
            onOpenRenameDialog = { playlistToRename = it },
            onOpenLinkDialog = { playlistToLinkUrl = it },
            onOpenRemoveOfflineDialog = { playlistToRemoveOffline = it },
            onSelectPlaylistId = library::updateSelectedPlaylistId,
            onSongSelected = onSongSelected,
            onShufflePlayAll = onShufflePlayAll,
            onTogglePinPlaylist = library::togglePinPlaylist,
            onClearPlaylistCustomArtwork = library::clearPlaylistCustomArtwork,
            onDeletePlaylist = library::deletePlaylist,
            onSyncYouTubePlaylist = library::syncYouTubePlaylist,
            onDownloadPlaylist = library::downloadPlaylistOffline,
            onCancelDownload = library::cancelPlaylistDownload,
            onOpenSavedAlbum = library::openSavedAlbum,
            onTogglePinSavedAlbum = library::togglePinSavedAlbum,
            onRemoveSavedAlbum = library::removeSavedAlbum
        )
    }
}
