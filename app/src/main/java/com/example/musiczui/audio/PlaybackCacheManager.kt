package com.example.musiczui.audio

import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.example.musiczui.YouTubeHelper
import java.io.File
import java.util.TreeSet

internal class DynamicLruCacheEvictor(initialMaxBytes: Long) : CacheEvictor {
    @Volatile
    private var maxBytes: Long = initialMaxBytes.coerceAtLeast(16L * 1024L * 1024L)
    private val lock = Any()
    private val leastRecentlyUsed = TreeSet<CacheSpan> { lhs, rhs ->
        val delta = lhs.lastTouchTimestamp - rhs.lastTouchTimestamp
        if (delta == 0L) {
            lhs.compareTo(rhs)
        } else if (delta < 0L) {
            -1
        } else {
            1
        }
    }
    private var currentSize: Long = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {}

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) {
            evictCache(cache, length)
        }
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            if (leastRecentlyUsed.add(span)) {
                currentSize += span.length
            }
        }
        evictCache(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(lock) {
            if (leastRecentlyUsed.remove(span)) {
                currentSize = (currentSize - span.length).coerceAtLeast(0L)
            }
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    fun updateMaxBytes(cache: Cache?, newMaxBytes: Long) {
        maxBytes = newMaxBytes.coerceAtLeast(16L * 1024L * 1024L)
        if (cache != null) {
            evictCache(cache, 0L)
        }
    }

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        val unremovable = HashSet<CacheSpan>()
        while (true) {
            val candidate: CacheSpan = synchronized(lock) {
                if (currentSize + requiredSpace <= maxBytes) return
                leastRecentlyUsed.firstOrNull { !unremovable.contains(it) } ?: return
            }

            val sizeBefore = synchronized(lock) { leastRecentlyUsed.size }
            try {
                cache.removeSpan(candidate)
            } catch (_: Exception) {
                unremovable.add(candidate)
            }

            val stillPresent = synchronized(lock) {
                leastRecentlyUsed.size >= sizeBefore && leastRecentlyUsed.contains(candidate)
            }
            if (stillPresent) {
                unremovable.add(candidate)
            }
        }
    }
}

object PlaybackCacheManager {
    private var sharedDatabaseProvider: StandaloneDatabaseProvider? = null
    private var downloadCache: SimpleCache? = null
    private var offlineCache: SimpleCache? = null
    private var cacheEvictor: DynamicLruCacheEvictor? = null

    private fun getCacheDir(context: Context): File =
        File(context.noBackupFilesDir, "youtube_media_cache")

    private fun getOfflineCacheDir(context: Context): File =
        File(context.noBackupFilesDir, "offline_media_cache")

    fun getOfflineSoundCloudDir(context: Context): File =
        File(context.noBackupFilesDir, "offline_sc_hls")

    fun getOfflineSoundCloudEntryDir(context: Context, cacheKey: String): File =
        File(getOfflineSoundCloudDir(context), cacheKey)

    fun getOfflineSoundCloudLocalFile(context: Context, cacheKey: String?): File? {
        if (cacheKey.isNullOrBlank() || !cacheKey.startsWith("sc_")) return null
        val entryDir = getOfflineSoundCloudEntryDir(context, cacheKey)
        val marker = File(entryDir, ".complete")
        if (!marker.exists()) return null
        val m3u8 = File(entryDir, "playlist.m3u8")
        if (m3u8.exists() && m3u8.length() > 0L) return m3u8
        val audio = entryDir.listFiles()?.firstOrNull {
            it.isFile && it.name.startsWith("audio.") && it.length() > 0L
        }
        return audio
    }

    fun isSoundCloudOfflineDownloaded(context: Context, cacheKey: String?): Boolean =
        getOfflineSoundCloudLocalFile(context, cacheKey) != null

    @Synchronized
    private fun getDatabaseProvider(context: Context): StandaloneDatabaseProvider {
        if (sharedDatabaseProvider == null) {
            sharedDatabaseProvider = StandaloneDatabaseProvider(context.applicationContext)
        }
        return sharedDatabaseProvider!!
    }

    @Synchronized
    fun getCache(context: Context): SimpleCache {
        if (downloadCache == null) {
            val appCtx = context.applicationContext
            val cacheDir = getCacheDir(appCtx)
            val sp = appCtx.getSharedPreferences("user_settings_cache", Context.MODE_PRIVATE)
            val maxMb = sp.getInt("cache_max_mb", 500)
            val evictor = DynamicLruCacheEvictor(maxMb.toLong() * 1024L * 1024L)
            cacheEvictor = evictor
            downloadCache = SimpleCache(cacheDir, evictor, getDatabaseProvider(appCtx))

            // Limpia la ubicación antigua en cacheDir (volátil bajo presión de almacenamiento)
            val legacyDir = File(appCtx.cacheDir, "youtube_media_cache")
            if (legacyDir.exists()) {
                Thread {
                    try {
                        legacyDir.deleteRecursively()
                    } catch (_: Exception) {}
                }.start()
            }
        }
        return downloadCache!!
    }

    @Synchronized
    fun getOfflineCache(context: Context): SimpleCache {
        if (offlineCache == null) {
            val appCtx = context.applicationContext
            offlineCache = SimpleCache(
                getOfflineCacheDir(appCtx),
                NoOpCacheEvictor(),
                getDatabaseProvider(appCtx)
            )
        }
        return offlineCache!!
    }

    fun reconfigureCacheLimit(context: Context, newMaxMb: Int) {
        try {
            val appCtx = context.applicationContext
            val sp = appCtx.getSharedPreferences("user_settings_cache", Context.MODE_PRIVATE)
            sp.edit().putInt("cache_max_mb", newMaxMb).apply()
            val activeCache = downloadCache
            val activeEvictor = cacheEvictor
            if (activeCache != null && activeEvictor != null) {
                val targetBytes = newMaxMb.toLong() * 1024L * 1024L
                activeEvictor.updateMaxBytes(activeCache, targetBytes)
            }
        } catch (e: Exception) {
            Log.e("Musiczui", "Fallo al reconfigurar SimpleCache", e)
        }
    }

    private fun walkDirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
    }

    fun getCacheSizeBytes(context: Context? = null): Long {
        downloadCache?.let { return it.cacheSpace }
        if (context != null) {
            return walkDirSize(getCacheDir(context.applicationContext))
        }
        return 0L
    }

    fun getOfflineCacheSizeBytes(context: Context): Long {
        val ytBytes = offlineCache?.cacheSpace ?: walkDirSize(getOfflineCacheDir(context.applicationContext))
        val scBytes = walkDirSize(getOfflineSoundCloudDir(context.applicationContext))
        return ytBytes + scBytes
    }

    private fun isCacheFullyPopulated(cache: SimpleCache, key: String): Boolean {
        val contentLength = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        if (contentLength <= 0L) return false
        val totalCached = cache.getCachedSpans(key).sumOf { it.length }
        return totalCached >= contentLength
    }

    private fun hasMinBytesInCache(cache: SimpleCache, key: String, minBytes: Long): Boolean {
        return cache.getCachedSpans(key).sumOf { it.length } >= minBytes
    }

    fun isTrackOfflineDownloadedByKey(context: Context, cacheKey: String?): Boolean {
        if (cacheKey.isNullOrBlank()) return false
        if (cacheKey.startsWith("sc_")) {
            return isSoundCloudOfflineDownloaded(context, cacheKey)
        }
        return try {
            isCacheFullyPopulated(getOfflineCache(context), cacheKey)
        } catch (_: Exception) {
            false
        }
    }

    fun isTrackOfflineDownloaded(context: Context, sourceUrl: String?): Boolean {
        return isTrackOfflineDownloadedByKey(context, YouTubeHelper.buildCacheKey(sourceUrl))
    }

    fun hasMinimumCachedDataByKey(
        context: Context,
        cacheKey: String?,
        minBytes: Long = 32L * 1024L
    ): Boolean {
        if (cacheKey.isNullOrBlank()) return false
        if (cacheKey.startsWith("sc_") && isSoundCloudOfflineDownloaded(context, cacheKey)) {
            return true
        }
        return try {
            hasMinBytesInCache(getOfflineCache(context), cacheKey, minBytes) ||
                hasMinBytesInCache(getCache(context), cacheKey, minBytes)
        } catch (_: Exception) {
            false
        }
    }

    fun hasAnyCachedDataByKey(context: Context, cacheKey: String?): Boolean {
        return hasMinimumCachedDataByKey(context, cacheKey, 32L * 1024L)
    }

    fun hasAnyCachedData(context: Context, sourceUrl: String?): Boolean {
        return hasAnyCachedDataByKey(context, YouTubeHelper.buildCacheKey(sourceUrl))
    }

    fun isTrackFullyCached(context: Context, sourceUrl: String?): Boolean {
        val key = YouTubeHelper.buildCacheKey(sourceUrl) ?: return false
        return try {
            isCacheFullyPopulated(getOfflineCache(context), key) ||
                isCacheFullyPopulated(getCache(context), key)
        } catch (_: Exception) {
            false
        }
    }

    fun pruneUnusedOfflineCache(context: Context, activeOfflineKeys: Set<String>) {
        try {
            val cache = getOfflineCache(context)
            for (key in cache.keys.toList()) {
                if (key !in activeOfflineKeys) {
                    cache.removeResource(key)
                }
            }
        } catch (e: Exception) {
            Log.e("Musiczui", "Fallo al limpiar descargas huérfanas", e)
        }
        try {
            val scRoot = getOfflineSoundCloudDir(context)
            if (scRoot.exists()) {
                scRoot.listFiles()?.forEach { dir ->
                    val cleanKey = dir.name.removeSuffix(".tmp")
                    if (cleanKey !in activeOfflineKeys) {
                        dir.deleteRecursively()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("Musiczui", "Fallo al limpiar descargas HLS de SoundCloud", e)
        }
    }

    fun clearOfflineCache(context: Context) {
        try {
            val cache = getOfflineCache(context)
            for (key in cache.keys.toList()) {
                cache.removeResource(key)
            }
        } catch (e: Exception) {
            Log.e("Musiczui", "Fallo al vaciar descargas offline", e)
        }
        try {
            val scRoot = getOfflineSoundCloudDir(context)
            if (scRoot.exists()) {
                scRoot.deleteRecursively()
            }
        } catch (e: Exception) {
            Log.e("Musiczui", "Fallo al vaciar descargas HLS de SoundCloud", e)
        }
    }

    fun clearTempCache(context: Context, onCleared: () -> Unit = {}) {
        try {
            val cache = getCache(context)
            val keys = cache.keys.toList()
            for (key in keys) {
                cache.removeResource(key)
            }
            onCleared()
        } catch (e: Exception) {
            Log.e("Musiczui", "Fallo al vaciar SimpleCache", e)
        }
    }
}
