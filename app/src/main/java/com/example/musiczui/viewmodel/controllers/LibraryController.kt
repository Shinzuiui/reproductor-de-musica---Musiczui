package com.example.musiczui.viewmodel.controllers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.musiczui.PlaybackService
import com.example.musiczui.SoundCloudClient
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.data.OfflineDownloadManager
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.PlaylistDownloadState
import com.example.musiczui.model.PlaylistSortMode
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.playlistOrderKey
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.util.cleanArtistDisplayName
import com.example.musiczui.util.isSameTrackAs
import com.example.musiczui.util.toSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Stable
class LibraryController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsDataStore: SettingsDataStore,
    private val currentSongProvider: () -> Song?,
    private val onRefreshCacheSize: () -> Unit,
    private val onOpenSavedAlbum: (SavedAlbum) -> Unit
) {
    private val playlistLastNewCheckMs = HashMap<String, Long>()
    private val playlistCheckJobs = HashMap<String, Job>()
    private var persistPlaylistsJob: Job? = null

    // --- FAVORITOS REACTIVOS ---
    val favoriteSongs = mutableStateListOf<Song>()
    var isCurrentSongFavorite by mutableStateOf(false)
        private set

    // --- PLAYLISTS LOCALES Y ÁLBUMES GUARDADOS ---
    val playlists = mutableStateListOf<Playlist>()
    val savedAlbums = mutableStateListOf<SavedAlbum>().apply {
        addAll(settingsDataStore.getSavedAlbumsSync())
    }
    var selectedPlaylistId by mutableStateOf<String?>(null)
        private set
    var syncingPlaylistIds by mutableStateOf<Set<String>>(emptySet())
        private set
    val playlistPendingNewCounts = mutableStateMapOf<String, Int>()
    var downloadState by mutableStateOf(PlaylistDownloadState())
        private set

    fun start() {
        observeFavorites()
        observePlaylists()
        observeOfflineDownloads()
    }

    fun refreshCurrentSongFavorite(song: Song?) {
        isCurrentSongFavorite = song?.let { s -> favoriteSongs.any { it.isSameTrackAs(s) } } ?: false
    }

    fun updateSelectedPlaylistId(id: String?) {
        selectedPlaylistId = id
    }

    private fun observeFavorites() {
        scope.launch {
            settingsDataStore.favoritesFlow.collectLatest { list ->
                favoriteSongs.clear()
                favoriteSongs.addAll(list)
                currentSongProvider()?.let { current ->
                    isCurrentSongFavorite = list.any { it.isSameTrackAs(current) }
                }
            }
        }
    }

    private fun observePlaylists() {
        scope.launch {
            settingsDataStore.playlistsFlow.collectLatest { list ->
                playlists.clear()
                playlists.addAll(list)
            }
        }
    }

    private fun observeOfflineDownloads() {
        scope.launch {
            var lastVersion = OfflineDownloadManager.state.value.offlineVersion
            OfflineDownloadManager.state.collectLatest { dlState ->
                downloadState = dlState
                if (dlState.offlineVersion != lastVersion) {
                    lastVersion = dlState.offlineVersion
                    onRefreshCacheSize()
                }
            }
        }
    }

    // --- ACCIONES DE FAVORITOS ---

    fun toggleFavorite(song: Song) {
        scope.launch {
            val exists = favoriteSongs.any { it.isSameTrackAs(song) }
            val updatedList = if (exists) {
                favoriteSongs.filterNot { it.isSameTrackAs(song) }
            } else {
                favoriteSongs + song
            }
            settingsDataStore.saveFavorites(updatedList)
            recordAffinityForSong(settingsDataStore, song, deltaScore = if (!exists) 4.0 else -2.0)
            if (currentSongProvider()?.let { it.isSameTrackAs(song) } == true) {
                isCurrentSongFavorite = !exists
            }
        }
    }

    fun removeFavoriteWithUndo(song: Song) {
        scope.launch {
            val prevIndex = favoriteSongs.indexOfFirst { it.isSameTrackAs(song) }
            if (prevIndex < 0) return@launch
            val removed = favoriteSongs[prevIndex]
            val updatedList = favoriteSongs.filterNot { it.isSameTrackAs(song) }
            settingsDataStore.saveFavorites(updatedList)
            if (currentSongProvider()?.let { it.isSameTrackAs(song) } == true) {
                isCurrentSongFavorite = false
            }
            SpatialToastManager.show(
                message = "Quitada de Favoritos",
                actionLabel = "Deshacer",
                onAction = {
                    scope.launch {
                        if (favoriteSongs.none { it.isSameTrackAs(removed) }) {
                            val restored = favoriteSongs.toMutableList()
                            restored.add(prevIndex.coerceIn(0, restored.size), removed)
                            settingsDataStore.saveFavorites(restored)
                            if (currentSongProvider()?.let { it.isSameTrackAs(removed) } == true) {
                                isCurrentSongFavorite = true
                            }
                        }
                    }
                }
            )
        }
    }

    // --- GESTIÓN DE PLAYLISTS LOCALES ---

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val newPlaylist = Playlist(name = clean)
        playlists.add(0, newPlaylist)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Playlist \"$clean\" creada")
    }

    fun createPlaylistAndAddSong(name: String, song: Song) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        val key = song.playlistOrderKey()
        val newPlaylist = Playlist(
            name = clean,
            songs = listOf(song),
            customOrderKeys = listOf(key),
            songAddedAtMs = mapOf(key to now)
        )
        playlists.add(0, newPlaylist)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Playlist \"$clean\" creada y canción agregada")
    }

    fun renamePlaylist(id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank()) return
        val idx = playlists.indexOfFirst { it.id == id }
        if (idx != -1) {
            playlists[idx] = playlists[idx].copy(name = clean)
            persistPlaylistsSnapshot()
            SpatialToastManager.show("Playlist renombrada")
        }
    }

    fun deletePlaylist(id: String) {
        val target = playlists.firstOrNull { it.id == id }
        val removedHadOffline = target?.isDownloadedOffline == true
        target?.customArtworkPath?.takeIf { it.isNotBlank() }?.let { path ->
            runCatching { File(path).delete() }
        }
        OfflineDownloadManager.cancelPlaylistDownload(id)
        playlists.removeAll { it.id == id }
        persistPlaylistsSnapshot()
        if (removedHadOffline) {
            val keepKeys = collectActiveOfflineKeys()
            OfflineDownloadManager.pruneAfterWait(context, { keepKeys }) {
                scope.launch { onRefreshCacheSize() }
            }
        }
        SpatialToastManager.show("Playlist eliminada")
    }

    fun togglePinPlaylist(playlistId: String) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        val nextPinned = !current.isPinned
        playlists[idx] = current.copy(isPinned = nextPinned)
        persistPlaylistsSnapshot()
        SpatialToastManager.show(if (nextPinned) "Playlist fijada arriba" else "Playlist desfijada")
    }

    fun sortPlaylist(playlistId: String, mode: PlaylistSortMode) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        if (current.songs.size <= 1) return

        // Si aún no había orden personalizado guardado, preserva el orden inicial antes de reordenar
        val savedCustomKeys = current.customOrderKeys.ifEmpty {
            current.songs.map { it.playlistOrderKey() }
        }
        val customRank = HashMap<String, Int>(savedCustomKeys.size)
        savedCustomKeys.forEachIndexed { index, key ->
            customRank.putIfAbsent(key, index)
        }

        val sorted = when (mode) {
            PlaylistSortMode.CUSTOM -> current.songs
                .mapIndexed { curIdx, song -> Triple(song, customRank[song.playlistOrderKey()] ?: Int.MAX_VALUE, curIdx) }
                .sortedWith(compareBy<Triple<Song, Int, Int>> { it.second }.thenBy { it.third })
                .map { it.first }
            PlaylistSortMode.RECENT -> current.songs
                .mapIndexed { curIdx, song ->
                    val addedTs = current.songAddedAtMs[song.playlistOrderKey()] ?: 0L
                    val fallbackRank = customRank[song.playlistOrderKey()] ?: curIdx
                    Triple(song, addedTs, fallbackRank)
                }
                .sortedWith(compareByDescending<Triple<Song, Long, Int>> { it.second }.thenBy { it.third })
                .map { it.first }
            PlaylistSortMode.TITLE_ASC -> current.songs.sortedBy { it.title.lowercase() }
            PlaylistSortMode.TITLE_DESC -> current.songs.sortedByDescending { it.title.lowercase() }
            PlaylistSortMode.ARTIST -> current.songs.sortedWith(
                compareBy<Song> { cleanArtistDisplayName(it.artist).ifBlank { it.artist }.lowercase() }
                    .thenBy { it.title.lowercase() }
            )
            PlaylistSortMode.REVERSE -> current.songs.reversed()
        }
        playlists[idx] = current.copy(songs = sorted, customOrderKeys = savedCustomKeys)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Ordenado: ${mode.label}")
    }

    fun setPlaylistCustomArtwork(playlistId: String, sourceUri: Uri) {
        scope.launch(Dispatchers.IO) {
            try {
                val coversDir = File(context.filesDir, "playlist_covers").apply { mkdirs() }
                val resolver = context.contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    withContext(Dispatchers.Main) { SpatialToastManager.show("No se pudo leer la imagen") }
                    return@launch
                }
                var sample = 1
                val maxSource = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxSource / sample > 1280) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = resolver.openInputStream(sourceUri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                }
                if (decoded == null) {
                    withContext(Dispatchers.Main) { SpatialToastManager.show("No se pudo abrir la imagen") }
                    return@launch
                }
                val side = minOf(decoded.width, decoded.height)
                val x = (decoded.width - side) / 2
                val y = (decoded.height - side) / 2
                val squared = Bitmap.createBitmap(decoded, x, y, side, side)
                val targetSide = side.coerceAtMost(640)
                val finalBmp = if (squared.width > targetSide) {
                    Bitmap.createScaledBitmap(squared, targetSide, targetSide, true)
                } else {
                    squared
                }
                val outFile = File(coversDir, "${playlistId}_${System.currentTimeMillis()}.jpg")
                outFile.outputStream().use { fos ->
                    finalBmp.compress(Bitmap.CompressFormat.JPEG, 86, fos)
                }
                if (finalBmp !== squared) finalBmp.recycle()
                if (squared !== decoded) squared.recycle()
                decoded.recycle()

                withContext(Dispatchers.Main) {
                    val idx = playlists.indexOfFirst { it.id == playlistId }
                    if (idx != -1) {
                        val oldPath = playlists[idx].customArtworkPath
                        if (!oldPath.isNullOrBlank() && oldPath != outFile.absolutePath) {
                            runCatching { File(oldPath).delete() }
                        }
                        playlists[idx] = playlists[idx].copy(customArtworkPath = outFile.absolutePath)
                        persistPlaylistsSnapshot()
                        SpatialToastManager.show("Portada de playlist actualizada")
                    } else {
                        runCatching { outFile.delete() }
                    }
                }
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) { SpatialToastManager.show("Error al guardar la portada") }
            }
        }
    }

    fun clearPlaylistCustomArtwork(playlistId: String) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val oldPath = playlists[idx].customArtworkPath
        if (!oldPath.isNullOrBlank()) {
            runCatching { File(oldPath).delete() }
        }
        playlists[idx] = playlists[idx].copy(customArtworkPath = null)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Portada restablecida")
    }

    fun addSongsToPlaylist(playlistId: String, songs: List<Song>) {
        if (songs.isEmpty()) return
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        val toAdd = songs.filter { candidate -> current.songs.none { it.isSameTrackAs(candidate) } }
        if (toAdd.isEmpty()) {
            SpatialToastManager.show("Todas ya estaban en \"${current.name}\"")
            return
        }
        val restoreKeys = toAdd.mapNotNull { trackDismissKey(it) }.toSet()
        val now = System.currentTimeMillis()
        val addedKeys = toAdd.map { it.playlistOrderKey() }
        val updatedTimestamps = current.songAddedAtMs.toMutableMap().apply {
            toAdd.forEachIndexed { offset, song ->
                put(song.playlistOrderKey(), now + (toAdd.size - offset))
            }
        }
        val updatedCustomKeys = if (current.customOrderKeys.isNotEmpty()) {
            current.customOrderKeys + addedKeys.filter { it !in current.customOrderKeys }
        } else {
            emptyList()
        }
        val updated = current.copy(
            songs = current.songs + toAdd,
            dismissedVideoIds = current.dismissedVideoIds - restoreKeys,
            customOrderKeys = updatedCustomKeys,
            songAddedAtMs = updatedTimestamps
        )
        playlists[idx] = updated
        persistPlaylistsSnapshot()
        SpatialToastManager.show("${toAdd.size} pistas agregadas a \"${current.name}\"")
        if (updated.isDownloadedOffline && toAdd.any { !it.sourceUrl.isNullOrBlank() }) {
            startPlaylistDownloadInternal(updated, autoSilent = true)
        }
    }

    fun createPlaylistAndAddSongs(name: String, songs: List<Song>) {
        val clean = name.trim()
        if (clean.isBlank() || songs.isEmpty()) return
        val now = System.currentTimeMillis()
        val newPlaylist = Playlist(
            name = clean,
            songs = songs,
            customOrderKeys = songs.map { it.playlistOrderKey() },
            songAddedAtMs = songs.mapIndexed { offset, song ->
                song.playlistOrderKey() to (now + (songs.size - offset))
            }.toMap()
        )
        playlists.add(0, newPlaylist)
        persistPlaylistsSnapshot()
        SpatialToastManager.show("Playlist \"$clean\" creada (${songs.size} pistas)")
    }

    // --- ÁLBUMES / EPs GUARDADOS EN BIBLIOTECA ---

    private fun persistSavedAlbums() {
        settingsDataStore.saveSavedAlbumsSync(savedAlbums.toList())
    }

    fun isAlbumSaved(url: String): Boolean = savedAlbums.any { it.url == url }

    fun toggleSaveAlbum(album: YouTubeAlbumResult, source: MusicSource) {
        val existingIdx = savedAlbums.indexOfFirst { it.url == album.url }
        if (existingIdx >= 0) {
            savedAlbums.removeAt(existingIdx)
            persistSavedAlbums()
            SpatialToastManager.show("Álbum quitado de biblioteca")
        } else {
            savedAlbums.add(
                0,
                SavedAlbum(
                    url = album.url,
                    title = album.title,
                    artist = album.artist,
                    thumbnailUrl = album.thumbnailUrl,
                    trackCountText = album.trackCountText,
                    source = source,
                    isPinned = false,
                    savedAtMs = System.currentTimeMillis()
                )
            )
            persistSavedAlbums()
            SpatialToastManager.show("Guardado en Biblioteca")
        }
    }

    fun togglePinSavedAlbum(url: String) {
        val idx = savedAlbums.indexOfFirst { it.url == url }
        if (idx == -1) return
        val current = savedAlbums[idx]
        val nextPinned = !current.isPinned
        savedAlbums[idx] = current.copy(isPinned = nextPinned)
        persistSavedAlbums()
        SpatialToastManager.show(if (nextPinned) "Álbum fijado arriba" else "Álbum desfijado")
    }

    fun removeSavedAlbum(url: String) {
        val removed = savedAlbums.removeAll { it.url == url }
        if (removed) {
            persistSavedAlbums()
            SpatialToastManager.show("Álbum quitado de biblioteca")
        }
    }

    fun openSavedAlbum(saved: SavedAlbum) {
        onOpenSavedAlbum(saved)
    }

    private fun trackDismissKey(song: Song): String? =
        YouTubeHelper.extractVideoId(song.sourceUrl) ?: song.sourceUrl?.takeIf { it.isNotBlank() }

    fun addSongToPlaylist(playlistId: String, song: Song) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1) {
            val current = playlists[idx]
            if (current.songs.none { it.isSameTrackAs(song) }) {
                val restoreKey = trackDismissKey(song)
                val updatedDismissed = if (restoreKey != null && restoreKey in current.dismissedVideoIds) {
                    current.dismissedVideoIds - restoreKey
                } else {
                    current.dismissedVideoIds
                }
                val now = System.currentTimeMillis()
                val addedKey = song.playlistOrderKey()
                val updatedTimestamps = current.songAddedAtMs.toMutableMap().apply {
                    put(addedKey, now)
                }
                val updatedCustomKeys = if (current.customOrderKeys.isNotEmpty()) {
                    listOf(addedKey) + current.customOrderKeys.filterNot { it == addedKey }
                } else {
                    emptyList()
                }
                val updated = current.copy(
                    songs = listOf(song) + current.songs,
                    dismissedVideoIds = updatedDismissed,
                    customOrderKeys = updatedCustomKeys,
                    songAddedAtMs = updatedTimestamps
                )
                playlists[idx] = updated
                persistPlaylistsSnapshot()
                SpatialToastManager.show("Agregada a \"${current.name}\"")
                if (updated.isDownloadedOffline && !song.sourceUrl.isNullOrBlank()) {
                    startPlaylistDownloadInternal(updated, autoSilent = true)
                }
            } else {
                SpatialToastManager.show("Ya está en \"${current.name}\"")
            }
        }
    }

    private fun persistPlaylistsSnapshot(debounceMs: Long = 0L) {
        persistPlaylistsJob?.cancel()
        val snapshot = playlists.toList()
        persistPlaylistsJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            settingsDataStore.savePlaylists(snapshot)
        }
    }

    fun removeSongFromPlaylist(playlistId: String, songId: Long) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1) {
            val current = playlists[idx]
            val removedIndex = current.songs.indexOfFirst { it.id == songId }
            val removedSong = if (removedIndex >= 0) current.songs[removedIndex] else null
            val dismissKey = removedSong?.let { trackDismissKey(it) }
            val addedDismissKey = dismissKey != null && dismissKey !in current.dismissedVideoIds
            val updatedDismissed = if (dismissKey != null) {
                current.dismissedVideoIds + dismissKey
            } else {
                current.dismissedVideoIds
            }
            val updated = current.copy(
                songs = current.songs.filter { it.id != songId },
                dismissedVideoIds = updatedDismissed
            )
            playlists[idx] = updated
            persistPlaylistsSnapshot()
            if (current.isDownloadedOffline && !removedSong?.sourceUrl.isNullOrBlank()) {
                val keepKeys = collectActiveOfflineKeys()
                OfflineDownloadManager.pruneAfterWait(context, { keepKeys }) {
                    scope.launch { onRefreshCacheSize() }
                }
            }
            if (removedSong != null) {
                SpatialToastManager.show(
                    message = "Quitada de \"${current.name}\"",
                    actionLabel = "Deshacer",
                    onAction = {
                        val restoreIdx = playlists.indexOfFirst { it.id == playlistId }
                        if (restoreIdx != -1) {
                            val targetPl = playlists[restoreIdx]
                            if (targetPl.songs.none { it.isSameTrackAs(removedSong) }) {
                                val nextSongs = targetPl.songs.toMutableList()
                                nextSongs.add(removedIndex.coerceIn(0, nextSongs.size), removedSong)
                                val nextDismissed = if (addedDismissKey && dismissKey != null) {
                                    targetPl.dismissedVideoIds - dismissKey
                                } else {
                                    targetPl.dismissedVideoIds
                                }
                                playlists[restoreIdx] = targetPl.copy(
                                    songs = nextSongs,
                                    dismissedVideoIds = nextDismissed
                                )
                                persistPlaylistsSnapshot()
                            }
                        }
                    }
                )
            }
        }
    }

    fun movePlaylistSong(playlistId: String, fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        if (fromIndex !in current.songs.indices || toIndex !in current.songs.indices) return

        val reordered = current.songs.toMutableList()
        val moved = reordered.removeAt(fromIndex)
        reordered.add(toIndex, moved)
        playlists[idx] = current.copy(
            songs = reordered,
            customOrderKeys = reordered.map { it.playlistOrderKey() }
        )
        persistPlaylistsSnapshot(debounceMs = 300L)
    }

    fun restorePlaylistOrder(
        playlistId: String,
        originalSongs: List<Song>,
        originalCustomOrderKeys: List<String> = emptyList()
    ) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        playlists[idx] = playlists[idx].copy(
            songs = originalSongs,
            customOrderKeys = originalCustomOrderKeys
        )
        persistPlaylistsSnapshot()
    }

    // --- DESCARGAS PROTEGIDAS DE PLAYLISTS (OPCIÓN A) ---

    private fun collectActiveOfflineKeys(): Set<String> {
        return playlists
            .asSequence()
            .filter { it.isDownloadedOffline }
            .flatMap { it.songs.asSequence() }
            .mapNotNull { YouTubeHelper.buildCacheKey(it.sourceUrl) }
            .toHashSet()
    }

    fun downloadPlaylistOffline(playlistId: String) {
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx == -1) return
        val current = playlists[idx]
        if (downloadState.activePlaylistId == playlistId || playlistId in downloadState.queuedPlaylistIds) {
            return
        }

        val remoteTracks = current.songs.filter { !it.sourceUrl.isNullOrBlank() }
        if (remoteTracks.isEmpty()) {
            SpatialToastManager.show("Esta playlist solo tiene canciones locales (ya disponibles sin conexión)")
            return
        }

        val missingCount = remoteTracks.count {
            !PlaybackService.isTrackOfflineDownloaded(context, it.sourceUrl)
        }
        val alreadyCount = remoteTracks.size - missingCount

        if (missingCount > 0 && alreadyCount == 0 && !YouTubeHelper.isNetworkAvailable(context)) {
            SpatialToastManager.show("Sin conexión a internet para iniciar la descarga")
            return
        }

        val target = if (!current.isDownloadedOffline) {
            current.copy(isDownloadedOffline = true).also { updated ->
                playlists[idx] = updated
                val snapshot = playlists.toList()
                scope.launch { settingsDataStore.savePlaylists(snapshot) }
            }
        } else {
            current
        }

        if (missingCount == 0) {
            OfflineDownloadManager.bumpOfflineVersion()
            SpatialToastManager.show("\"${target.name}\" ya está disponible sin conexión")
            return
        }

        startPlaylistDownloadInternal(target, autoSilent = false)
    }

    fun cancelPlaylistDownload(playlistId: String) {
        OfflineDownloadManager.cancelPlaylistDownload(playlistId)
        SpatialToastManager.show("Cancelando descarga...")
    }

    fun removePlaylistOfflineDownload(playlistId: String) {
        OfflineDownloadManager.cancelPlaylistDownload(playlistId)
        val idx = playlists.indexOfFirst { it.id == playlistId }
        if (idx != -1 && playlists[idx].isDownloadedOffline) {
            playlists[idx] = playlists[idx].copy(isDownloadedOffline = false)
            persistPlaylistsSnapshot()
        }
        val keepKeys = collectActiveOfflineKeys()
        OfflineDownloadManager.pruneAfterWait(context, { keepKeys }) {
            scope.launch { onRefreshCacheSize() }
        }
        SpatialToastManager.show("Descarga sin conexión eliminada")
    }

    fun clearAllOfflineDownloads() {
        var changed = false
        for (i in playlists.indices) {
            if (playlists[i].isDownloadedOffline) {
                playlists[i] = playlists[i].copy(isDownloadedOffline = false)
                changed = true
            }
        }
        val snapshot = playlists.toList()
        if (changed) {
            scope.launch { settingsDataStore.savePlaylists(snapshot) }
        }
        OfflineDownloadManager.clearAllAndReset(context) {
            scope.launch {
                onRefreshCacheSize()
                SpatialToastManager.show("Descargas internas eliminadas")
            }
        }
    }

    private fun startPlaylistDownloadInternal(target: Playlist, autoSilent: Boolean) {
        val remoteTracks = target.songs.filter { !it.sourceUrl.isNullOrBlank() }
        if (remoteTracks.isEmpty()) return

        val missingCount = remoteTracks.count {
            !PlaybackService.isTrackOfflineDownloaded(context, it.sourceUrl)
        }
        if (missingCount == 0) return

        if (!YouTubeHelper.isNetworkAvailable(context)) {
            if (!autoSilent) {
                SpatialToastManager.show("Sin conexión a internet para descargar $missingCount pistas")
            }
            return
        }

        if (!autoSilent) {
            SpatialToastManager.show("Descargando \"${target.name}\" ($missingCount pistas)...")
        }

        OfflineDownloadManager.enqueuePlaylist(context, target) { summary ->
            scope.launch {
                if (summary.canceled && summary.alreadyDownloaded == 0 && summary.newlyDownloaded == 0) {
                    val curIdx = playlists.indexOfFirst { it.id == summary.playlistId }
                    if (curIdx != -1 && playlists[curIdx].isDownloadedOffline) {
                        playlists[curIdx] = playlists[curIdx].copy(isDownloadedOffline = false)
                        settingsDataStore.savePlaylists(playlists.toList())
                    }
                }
                onRefreshCacheSize()
                if (!autoSilent) {
                    val msg = when {
                        summary.canceled -> "Descarga cancelada (${summary.newlyDownloaded} guardadas)"
                        summary.offlineAborted -> "Sin conexión: ${summary.newlyDownloaded} guardadas"
                        summary.failed > 0 -> "\"${summary.playlistName}\": ${summary.alreadyDownloaded + summary.newlyDownloaded} listas (${summary.failed} con error)"
                        else -> "\"${summary.playlistName}\" disponible sin conexión"
                    }
                    SpatialToastManager.show(msg)
                }
            }
        }
    }

    private fun normalizePlaylistUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (NetworkClient.isSoundCloudUrl(trimmed)) {
            return trimmed.substringBefore('#').trimEnd('/')
        }
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
        val listId = parsed.getQueryParameter("list")?.takeIf { it.isNotBlank() }
        return if (listId != null && !trimmed.contains("/playlist", ignoreCase = true)) {
            "https://music.youtube.com/playlist?list=$listId"
        } else {
            trimmed
        }
    }

    fun importYouTubePlaylist(url: String, onComplete: ((Boolean, String) -> Unit)? = null) {
        val cleanUrl = normalizePlaylistUrl(url)
        if (cleanUrl.isBlank()) {
            onComplete?.invoke(false, "El enlace está vacío")
            return
        }
        val isSoundCloud = NetworkClient.isSoundCloudUrl(cleanUrl)
        scope.launch {
            SpatialToastManager.show(
                if (isSoundCloud) "Extrayendo desde SoundCloud..." else "Extrayendo playlist de YouTube..."
            )
            try {
                val res = if (isSoundCloud) {
                    SoundCloudClient.extractPlaylistOrLikes(cleanUrl)
                } else {
                    YouTubeHelper.extractPlaylist(cleanUrl)
                }
                res.onSuccess { remotePlaylist ->
                    val playlistSongs = remotePlaylist.tracks
                        .distinctBy {
                            if (isSoundCloud) {
                                NetworkClient.buildCacheKey(it.url) ?: it.url
                            } else {
                                YouTubeHelper.extractVideoId(it.url) ?: it.url
                            }
                        }
                        .map { it.toSong() }
                    val newPlaylist = Playlist(
                        name = remotePlaylist.title.takeIf { it.isNotBlank() }
                            ?: if (isSoundCloud) "SoundCloud Playlist" else "YouTube Playlist",
                        songs = playlistSongs,
                        sourceUrl = cleanUrl,
                        lastSyncedAt = System.currentTimeMillis()
                    )
                    playlists.add(0, newPlaylist)
                    settingsDataStore.savePlaylists(playlists.toList())
                    onComplete?.invoke(true, "Playlist \"${newPlaylist.name}\" importada con ${playlistSongs.size} canciones")
                }.onFailure { err ->
                    onComplete?.invoke(false, YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onComplete?.invoke(false, YouTubeHelper.getFriendlyErrorMessage(t, context))
            }
        }
    }

    fun syncYouTubePlaylist(
        playlistId: String,
        overrideSourceUrl: String? = null,
        silent: Boolean = false,
        onComplete: ((Boolean, String) -> Unit)? = null
    ) {
        val existing = playlists.firstOrNull { it.id == playlistId } ?: run {
            onComplete?.invoke(false, "Playlist no encontrada")
            return
        }
        val rawTarget = overrideSourceUrl ?: existing.sourceUrl
        if (rawTarget.isNullOrBlank()) {
            onComplete?.invoke(false, "Esta playlist no tiene un enlace vinculado")
            return
        }
        val targetUrl = normalizePlaylistUrl(rawTarget)
        val isSoundCloud = NetworkClient.isSoundCloudUrl(targetUrl)
        if (!isSoundCloud && !targetUrl.contains("list=")) {
            onComplete?.invoke(false, "Pega una playlist de YouTube o un perfil/set de SoundCloud")
            return
        }
        if (syncingPlaylistIds.contains(playlistId)) return

        syncingPlaylistIds = syncingPlaylistIds + playlistId
        scope.launch {
            try {
                val res = if (isSoundCloud) {
                    SoundCloudClient.extractPlaylistOrLikes(targetUrl)
                } else {
                    YouTubeHelper.extractPlaylist(targetUrl)
                }
                res.onSuccess { remotePlaylist ->
                    val curIdx = playlists.indexOfFirst { it.id == playlistId }
                    if (curIdx == -1) return@onSuccess

                    val current = playlists[curIdx]
                    val existingVideoIds = current.songs
                        .mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }
                        .toHashSet()
                    val existingCacheKeys = current.songs
                        .mapNotNull { NetworkClient.buildCacheKey(it.sourceUrl) }
                        .toHashSet()
                    val existingUrls = current.songs.mapNotNull { it.sourceUrl }.toHashSet()
                    val existingIds = current.songs.map { it.id }.toHashSet()
                    val dismissed = current.dismissedVideoIds
                    val dismissedCanonical = dismissed
                        .filter { NetworkClient.isSoundCloudUrl(it) }
                        .map { NetworkClient.canonicalizeSoundCloudUrl(it) }
                        .toHashSet()

                    val seenNewKeys = HashSet<String>()
                    var firstExistingIdx = -1
                    var firstNewIdx = -1
                    val rawNewSongs = mutableListOf<Song>()
                    remotePlaylist.tracks.forEachIndexed { trackIdx, track ->
                        val vid = if (isSoundCloud) null else YouTubeHelper.extractVideoId(track.url)
                        val cKey = NetworkClient.buildCacheKey(track.url)
                        val dedupKey = if (isSoundCloud) (cKey ?: track.url) else (vid ?: track.url)
                        val songId = YouTubeHelper.buildStableSongId(track.url)
                        val legacyHashId = track.url.hashCode().toLong()
                        val alreadyExists = (vid != null && vid in existingVideoIds) ||
                            (cKey != null && cKey in existingCacheKeys) ||
                            track.url in existingUrls ||
                            songId in existingIds ||
                            legacyHashId in existingIds
                        val isDismissed = (vid != null && vid in dismissed) ||
                            track.url in dismissed ||
                            (isSoundCloud && NetworkClient.canonicalizeSoundCloudUrl(track.url) in dismissedCanonical)
                        if (alreadyExists) {
                            if (firstExistingIdx == -1) firstExistingIdx = trackIdx
                        } else if (!isDismissed && seenNewKeys.add(dedupKey)) {
                            if (firstNewIdx == -1) firstNewIdx = trackIdx
                            rawNewSongs.add(track.toSong())
                        }
                    }

                    // Si las canciones nuevas se agregan al final (YouTube / sets), invertir para dejar la más reciente en #1
                    val orderedNewSongs = if (rawNewSongs.size > 1 && firstExistingIdx != -1 && firstNewIdx > firstExistingIdx) {
                        rawNewSongs.asReversed()
                    } else {
                        rawNewSongs
                    }

                    val syncNow = System.currentTimeMillis()
                    val updatedSongs = if (orderedNewSongs.isNotEmpty()) {
                        orderedNewSongs + current.songs
                    } else {
                        current.songs
                    }
                    val updatedTimestamps = if (orderedNewSongs.isNotEmpty()) {
                        current.songAddedAtMs.toMutableMap().apply {
                            orderedNewSongs.forEachIndexed { offset, song ->
                                put(song.playlistOrderKey(), syncNow + (orderedNewSongs.size - offset))
                            }
                        }
                    } else {
                        current.songAddedAtMs
                    }
                    val updatedCustomKeys = if (orderedNewSongs.isNotEmpty() && current.customOrderKeys.isNotEmpty()) {
                        val addedKeys = orderedNewSongs.map { it.playlistOrderKey() }
                        addedKeys + current.customOrderKeys.filterNot { it in addedKeys }
                    } else {
                        current.customOrderKeys
                    }
                    val updatedPlaylist = current.copy(
                        songs = updatedSongs,
                        sourceUrl = targetUrl,
                        lastSyncedAt = syncNow,
                        customOrderKeys = updatedCustomKeys,
                        songAddedAtMs = updatedTimestamps
                    )
                    playlists[curIdx] = updatedPlaylist
                    playlistPendingNewCounts.remove(playlistId)
                    persistPlaylistsSnapshot()
                    if (updatedPlaylist.isDownloadedOffline &&
                        orderedNewSongs.any { !it.sourceUrl.isNullOrBlank() }
                    ) {
                        startPlaylistDownloadInternal(updatedPlaylist, autoSilent = true)
                    }

                    val msg = if (orderedNewSongs.isEmpty()) {
                        "\"${current.name}\" ya está al día"
                    } else {
                        "🔄 +${orderedNewSongs.size} nuevas canciones en \"${current.name}\""
                    }
                    if (onComplete != null) {
                        onComplete.invoke(true, msg)
                    } else if (!silent || orderedNewSongs.isNotEmpty()) {
                        SpatialToastManager.show(msg)
                    }
                }.onFailure { err ->
                    val errMsg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    if (onComplete != null) {
                        onComplete.invoke(false, errMsg)
                    } else if (!silent) {
                        SpatialToastManager.show(errMsg)
                    } else {
                        Log.w("Musiczui", "Sync silencioso de playlist falló: ${err.message}")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val errMsg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                if (onComplete != null) {
                    onComplete.invoke(false, errMsg)
                } else if (!silent) {
                    SpatialToastManager.show(errMsg)
                } else {
                    Log.w("Musiczui", "Sync silencioso de playlist falló: ${t.message}")
                }
            } finally {
                syncingPlaylistIds = syncingPlaylistIds - playlistId
            }
        }
    }

    fun checkLinkedPlaylistForNewTracks(playlistId: String, force: Boolean = false) {
        val target = playlists.firstOrNull { it.id == playlistId } ?: return
        val sourceUrl = target.sourceUrl?.takeIf { it.isNotBlank() } ?: return
        if (!YouTubeHelper.isYouTubeSupported || !YouTubeHelper.isNetworkAvailable(context)) return
        if (syncingPlaylistIds.contains(playlistId)) return

        val now = System.currentTimeMillis()
        val lastCheck = playlistLastNewCheckMs[playlistId] ?: 0L
        if (!force && (now - lastCheck) < 30L * 60L * 1000L) return
        if (playlistCheckJobs[playlistId]?.isActive == true) return

        playlistLastNewCheckMs[playlistId] = now
        playlistCheckJobs[playlistId] = scope.launch {
            try {
                val cleanUrl = normalizePlaylistUrl(sourceUrl)
                val isSoundCloud = NetworkClient.isSoundCloudUrl(cleanUrl)
                val res = if (isSoundCloud) {
                    SoundCloudClient.extractPlaylistOrLikes(cleanUrl)
                } else {
                    YouTubeHelper.extractPlaylist(cleanUrl)
                }
                res.onSuccess { remotePlaylist ->
                    val current = playlists.firstOrNull { it.id == playlistId } ?: return@onSuccess
                    val existingVideoIds = current.songs
                        .mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }
                        .toHashSet()
                    val existingCacheKeys = current.songs
                        .mapNotNull { NetworkClient.buildCacheKey(it.sourceUrl) }
                        .toHashSet()
                    val existingUrls = current.songs.mapNotNull { it.sourceUrl }.toHashSet()
                    val existingIds = current.songs.map { it.id }.toHashSet()
                    val dismissed = current.dismissedVideoIds
                    val dismissedCanonical = dismissed
                        .filter { NetworkClient.isSoundCloudUrl(it) }
                        .map { NetworkClient.canonicalizeSoundCloudUrl(it) }
                        .toHashSet()

                    val seenNewKeys = HashSet<String>()
                    for (track in remotePlaylist.tracks) {
                        val vid = if (isSoundCloud) null else YouTubeHelper.extractVideoId(track.url)
                        val cKey = NetworkClient.buildCacheKey(track.url)
                        val dedupKey = if (isSoundCloud) (cKey ?: track.url) else (vid ?: track.url)
                        val songId = YouTubeHelper.buildStableSongId(track.url)
                        val alreadyExists = (vid != null && vid in existingVideoIds) ||
                            (cKey != null && cKey in existingCacheKeys) ||
                            track.url in existingUrls ||
                            songId in existingIds ||
                            track.url.hashCode().toLong() in existingIds
                        val isDismissed = (vid != null && vid in dismissed) ||
                            track.url in dismissed ||
                            (isSoundCloud && NetworkClient.canonicalizeSoundCloudUrl(track.url) in dismissedCanonical)
                        if (!alreadyExists && !isDismissed) {
                            seenNewKeys.add(dedupKey)
                        }
                    }
                    val count = seenNewKeys.size
                    if (count > 0) {
                        playlistPendingNewCounts[playlistId] = count
                    } else {
                        playlistPendingNewCounts.remove(playlistId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Verificación discreta: nunca molesta con toast si falla en segundo plano
            }
        }
    }

    fun mergeFromBackup(
        importedPlaylists: List<Playlist>,
        importedSavedAlbums: List<SavedAlbum>,
        importedFavorites: List<Song>
    ): Pair<Int, Int> {
        // Fusionar playlists sin perder las existentes
        val existingIds = playlists.map { it.id }.toHashSet()
        var mergedPlaylists = 0
        for (bp in importedPlaylists) {
            if (bp.id !in existingIds) {
                playlists.add(bp)
                existingIds.add(bp.id)
                mergedPlaylists++
            }
        }
        if (mergedPlaylists > 0) persistPlaylistsSnapshot()

        // Fusionar álbumes guardados sin duplicar
        val existingAlbumUrls = savedAlbums.map { it.url }.toHashSet()
        var mergedAlbums = 0
        for (sa in importedSavedAlbums) {
            if (existingAlbumUrls.add(sa.url)) {
                savedAlbums.add(sa)
                mergedAlbums++
            }
        }
        if (mergedAlbums > 0) persistSavedAlbums()

        // Fusionar favoritos sin duplicar
        val favKeys = favoriteSongs.map { "${it.id}|${it.sourceUrl.orEmpty()}" }.toHashSet()
        var mergedFavs = 0
        for (fs in importedFavorites) {
            if (favKeys.add("${fs.id}|${fs.sourceUrl.orEmpty()}")) {
                favoriteSongs.add(fs)
                mergedFavs++
            }
        }
        if (mergedFavs > 0) {
            val snapshot = favoriteSongs.toList()
            scope.launch { settingsDataStore.saveFavorites(snapshot) }
        }
        return mergedPlaylists to mergedFavs
    }
}
