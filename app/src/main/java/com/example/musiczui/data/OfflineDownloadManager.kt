package com.example.musiczui.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import coil.Coil
import coil.request.ImageRequest
import com.example.musiczui.PlaybackService
import com.example.musiczui.PlaylistDownloadService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.PlaylistDownloadState
import com.example.musiczui.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class PlaylistDownloadSummary(
    val playlistId: String,
    val playlistName: String,
    val newlyDownloaded: Int,
    val alreadyDownloaded: Int,
    val failed: Int,
    val canceled: Boolean,
    val offlineAborted: Boolean
)

private data class QueuedPlaylistDownload(
    val playlistId: String,
    val playlistName: String,
    val remoteTracks: List<Song>,
    val onFinished: ((PlaylistDownloadSummary) -> Unit)? = null
)

/**
 * Gestor secuencial en segundo plano para descargar playlists dentro del almacenamiento
 * privado protegido de la app (sin archivos visibles ni borrado por LRU).
 */
object OfflineDownloadManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<QueuedPlaylistDownload>()
    private val canceledIds = ConcurrentHashMap.newKeySet<String>()

    private var workerJob: Job? = null
    @Volatile
    private var activeCacheWriter: CacheWriter? = null

    private val _state = MutableStateFlow(PlaylistDownloadState())
    val state: StateFlow<PlaylistDownloadState> = _state.asStateFlow()

    fun enqueuePlaylist(
        context: Context,
        playlist: Playlist,
        onFinished: ((PlaylistDownloadSummary) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        val remoteTracks = playlist.songs
            .filter { !it.sourceUrl.isNullOrBlank() && !NetworkClient.isSoundCloudUrl(it.sourceUrl) }
            .distinctBy { YouTubeHelper.buildCacheKey(it.sourceUrl) ?: it.sourceUrl }

        if (remoteTracks.isEmpty()) return

        canceledIds.remove(playlist.id)

        val shouldStartWorker: Boolean
        synchronized(queueLock) {
            val currentActive = _state.value.activePlaylistId
            val alreadyQueued = currentActive == playlist.id ||
                pendingQueue.any { it.playlistId == playlist.id }
            if (alreadyQueued) {
                return
            }
            pendingQueue.addLast(
                QueuedPlaylistDownload(
                    playlistId = playlist.id,
                    playlistName = playlist.name,
                    remoteTracks = remoteTracks,
                    onFinished = onFinished
                )
            )
            publishQueuedIdsLocked()
            shouldStartWorker = workerJob?.isActive != true
        }

        PlaylistDownloadService.start(appCtx)

        if (shouldStartWorker) {
            startWorker(appCtx)
        }
    }

    fun cancelPlaylistDownload(playlistId: String) {
        canceledIds.add(playlistId)
        synchronized(queueLock) {
            pendingQueue.removeAll { it.playlistId == playlistId }
            publishQueuedIdsLocked()
        }
        if (_state.value.activePlaylistId == playlistId) {
            try {
                activeCacheWriter?.cancel()
            } catch (_: Exception) {}
        }
    }

    fun cancelAll() {
        val activeId = _state.value.activePlaylistId
        if (activeId != null) canceledIds.add(activeId)
        synchronized(queueLock) {
            for (item in pendingQueue) {
                canceledIds.add(item.playlistId)
            }
            pendingQueue.clear()
            publishQueuedIdsLocked()
        }
        try {
            activeCacheWriter?.cancel()
        } catch (_: Exception) {}
    }

    fun pruneAfterWait(
        context: Context,
        activeKeepKeysProvider: () -> Set<String>,
        onComplete: (() -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        scope.launch {
            // Si hay descarga activa recién cancelada, esperamos a que libere su CacheSpan
            val deadlineMs = System.currentTimeMillis() + 2_500L
            while (activeCacheWriter != null && System.currentTimeMillis() < deadlineMs) {
                delay(50L)
            }
            PlaybackService.pruneUnusedOfflineCache(appCtx, activeKeepKeysProvider())
            bumpOfflineVersion()
            onComplete?.invoke()
        }
    }

    fun clearAllAndReset(context: Context, onComplete: (() -> Unit)? = null) {
        val appCtx = context.applicationContext
        cancelAll()
        scope.launch {
            try {
                workerJob?.join()
            } catch (_: Exception) {}
            PlaybackService.clearOfflineCache(appCtx)
            bumpOfflineVersion()
            onComplete?.invoke()
        }
    }

    fun bumpOfflineVersion() {
        val prev = _state.value
        _state.value = prev.copy(offlineVersion = prev.offlineVersion + 1)
    }

    private fun publishQueuedIdsLocked() {
        val ids = pendingQueue.map { it.playlistId }.toSet()
        _state.value = _state.value.copy(queuedPlaylistIds = ids)
    }

    private fun startWorker(appCtx: Context) {
        workerJob = scope.launch {
            try {
                val downloadFactory = PlaybackService.createOfflineDownloadCacheDataSourceFactory(appCtx)
                while (isActive) {
                    val task: QueuedPlaylistDownload? = synchronized(queueLock) {
                        val next = if (pendingQueue.isEmpty()) null else pendingQueue.removeFirst()
                        publishQueuedIdsLocked()
                        next
                    }
                    if (task == null) break

                    processPlaylistTask(appCtx, downloadFactory, task)
                }
            } finally {
                val queued = synchronized(queueLock) { pendingQueue.map { it.playlistId }.toSet() }
                _state.value = _state.value.copy(
                    activePlaylistId = null,
                    activePlaylistName = "",
                    queuedPlaylistIds = queued,
                    currentTrackTitle = "",
                    completedTracks = 0,
                    totalTracks = 0,
                    currentTrackProgress = 0f,
                    failedTracks = 0
                )
            }
        }
    }

    private suspend fun processPlaylistTask(
        appCtx: Context,
        downloadFactory: CacheDataSource.Factory,
        task: QueuedPlaylistDownload
    ) {
        val totalCount = task.remoteTracks.size
        val alreadyDone = task.remoteTracks.count {
            PlaybackService.isTrackOfflineDownloaded(appCtx, it.sourceUrl)
        }
        val toDownload = task.remoteTracks.filterNot {
            PlaybackService.isTrackOfflineDownloaded(appCtx, it.sourceUrl)
        }

        var completedCount = alreadyDone
        var newlyDownloadedCount = 0
        var failedCount = 0
        var wasCanceled = canceledIds.contains(task.playlistId)
        var wasOfflineAborted = false

        _state.value = _state.value.copy(
            activePlaylistId = task.playlistId,
            activePlaylistName = task.playlistName,
            currentTrackTitle = toDownload.firstOrNull()?.title ?: "",
            completedTracks = completedCount,
            totalTracks = totalCount,
            currentTrackProgress = 0f,
            failedTracks = 0
        )

        if (!wasCanceled && toDownload.isNotEmpty()) {
            for (index in toDownload.indices) {
                if (!currentCoroutineContext().isActive || canceledIds.contains(task.playlistId)) {
                    wasCanceled = true
                    break
                }
                if (!YouTubeHelper.isNetworkAvailable(appCtx)) {
                    wasOfflineAborted = true
                    break
                }

                val song = toDownload[index]
                val sourceUrl = song.sourceUrl ?: continue
                val cacheKey = YouTubeHelper.buildCacheKey(sourceUrl) ?: continue

                _state.value = _state.value.copy(
                    currentTrackTitle = song.title,
                    currentTrackProgress = 0f,
                    completedTracks = completedCount,
                    failedTracks = failedCount
                )

                PlaybackService.registerSourceUrl(cacheKey, sourceUrl)

                val ok = downloadSingleTrackWithRetry(
                    appCtx = appCtx,
                    playlistId = task.playlistId,
                    downloadFactory = downloadFactory,
                    sourceUrl = sourceUrl,
                    cacheKey = cacheKey
                ) { frac ->
                    _state.value = _state.value.copy(currentTrackProgress = frac)
                }

                if (canceledIds.contains(task.playlistId) || !currentCoroutineContext().isActive) {
                    wasCanceled = true
                    break
                }

                if (ok) {
                    newlyDownloadedCount++
                    completedCount++
                    prefetchTrackArtwork(appCtx, song)
                    _state.value = _state.value.copy(
                        completedTracks = completedCount,
                        currentTrackProgress = 1f,
                        offlineVersion = _state.value.offlineVersion + 1
                    )
                } else {
                    failedCount++
                    _state.value = _state.value.copy(failedTracks = failedCount)
                }

                if (index + 1 < toDownload.size && !canceledIds.contains(task.playlistId)) {
                    // Pausa breve entre pistas para evitar bloqueos 429 de YouTube
                    delay(450L)
                }
            }
        }

        canceledIds.remove(task.playlistId)

        task.onFinished?.invoke(
            PlaylistDownloadSummary(
                playlistId = task.playlistId,
                playlistName = task.playlistName,
                newlyDownloaded = newlyDownloadedCount,
                alreadyDownloaded = alreadyDone,
                failed = failedCount,
                canceled = wasCanceled,
                offlineAborted = wasOfflineAborted
            )
        )
    }

    private suspend fun downloadSingleTrackWithRetry(
        appCtx: Context,
        playlistId: String,
        downloadFactory: CacheDataSource.Factory,
        sourceUrl: String,
        cacheKey: String,
        onProgress: (Float) -> Unit
    ): Boolean {
        for (attempt in 0..1) {
            if (!currentCoroutineContext().isActive || canceledIds.contains(playlistId)) return false
            try {
                runCacheWriterForTrack(
                    playlistId = playlistId,
                    downloadFactory = downloadFactory,
                    sourceUrl = sourceUrl,
                    cacheKey = cacheKey,
                    onProgress = onProgress
                )
                return PlaybackService.isTrackOfflineDownloadedByKey(appCtx, cacheKey) ||
                    PlaybackService.getOfflineCache(appCtx).getCachedSpans(cacheKey).sumOf { it.length } >= 64L * 1024L
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (canceledIds.contains(playlistId) || !currentCoroutineContext().isActive) {
                    return false
                }
                Log.w("Musiczui", "Fallo descargando $cacheKey (intento ${attempt + 1}): ${t.message}")
                PlaybackService.invalidateResolvedStream(cacheKey)
                if (attempt == 0 && YouTubeHelper.isNetworkAvailable(appCtx)) {
                    delay(2_200L)
                } else {
                    return false
                }
            }
        }
        return false
    }

    private fun runCacheWriterForTrack(
        playlistId: String,
        downloadFactory: CacheDataSource.Factory,
        sourceUrl: String,
        cacheKey: String,
        onProgress: (Float) -> Unit
    ) {
        val spec = DataSpec.Builder()
            .setUri(Uri.parse(sourceUrl))
            .setKey(cacheKey)
            .setFlags(DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION)
            .setPosition(0L)
            .setLength(C.LENGTH_UNSET.toLong())
            .build()

        var lastProgressEmitMs = 0L
        val writer = CacheWriter(
            downloadFactory.createDataSourceForDownloading(),
            spec,
            null
        ) { requestLength, bytesCached, _ ->
            if (canceledIds.contains(playlistId)) {
                activeCacheWriter?.cancel()
                return@CacheWriter
            }
            val now = System.currentTimeMillis()
            if (now - lastProgressEmitMs >= 110L && requestLength > 0L) {
                lastProgressEmitMs = now
                onProgress((bytesCached.toFloat() / requestLength.toFloat()).coerceIn(0f, 1f))
            }
        }
        activeCacheWriter = writer
        try {
            writer.cache()
        } finally {
            if (activeCacheWriter === writer) {
                activeCacheWriter = null
            }
        }
    }

    private fun prefetchTrackArtwork(context: Context, song: Song) {
        val artUri = song.albumArtUri ?: return
        runCatching {
            Coil.imageLoader(context).enqueue(
                ImageRequest.Builder(context)
                    .data(artUri)
                    .size(384)
                    .build()
            )
        }
    }
}
