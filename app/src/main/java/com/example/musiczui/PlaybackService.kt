package com.example.musiczui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes as SystemAudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.widget.MusicWidgetProvider
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.TreeSet
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private class DynamicLruCacheEvictor(initialMaxBytes: Long) : CacheEvictor {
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

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioFocusChangeListener: AudioManager.OnAudioFocusChangeListener? = null
    private var hasAudioFocus = false
    private var wasPlayingBeforeTransientLoss = false

    private var consecutiveSkipFailures = 0
    private var retryCountForCurrentItem = 0
    private val underrunTimestamps = ArrayDeque<Long>()
    private var lastUnderrunRecoveryMs = 0L
    private var activeErrorToast: Toast? = null
    private var cacheDataSourceFactory: CacheDataSource.Factory? = null
    private var preWarmJob: Job? = null
    private var activeCacheWriter: CacheWriter? = null
    private var preWarmingKey: String? = null
    private var currentWakeMode: Int = C.WAKE_MODE_LOCAL

    private var activePlayerRef: ExoPlayer? = null
    private var fadeInStartMs = 0L
    private var fadeInDurationMs = 0L
    private var isManualCrossfading = false
    private var isTrackEndFading = false
    private var manualFadeOutRunnable: Runnable? = null
    private val crossfadeTickRunnable = object : Runnable {
        override fun run() {
            val player = activePlayerRef ?: return
            val cfSec = crossfadeDurationSec
            if (cfSec <= 0 || !player.isPlaying) {
                if (!isManualCrossfading && player.volume != 1f) {
                    player.volume = 1f
                }
                isTrackEndFading = false
                return
            }

            val now = android.os.SystemClock.elapsedRealtime()
            if (isManualCrossfading) {
                mainHandler.postDelayed(this, 40L)
                return
            }

            // 1. Fade-in al entrar una pista nueva
            if (fadeInDurationMs > 0L) {
                val elapsed = (now - fadeInStartMs).coerceAtLeast(0L)
                if (elapsed >= fadeInDurationMs) {
                    player.volume = 1f
                    fadeInDurationMs = 0L
                } else {
                    val t = elapsed.toDouble() / fadeInDurationMs.toDouble()
                    player.volume = sin(t * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                }
            } else {
                // 2. Fade-out automático antes de terminar la canción
                val durationMs = player.duration
                val canAutoFade = durationMs != C.TIME_UNSET &&
                    player.repeatMode != Player.REPEAT_MODE_ONE &&
                    player.hasNextMediaItem() &&
                    !isAbLoopActiveProvider()
                val crossfadeMs = cfSec * 1000L
                if (canAutoFade && durationMs >= crossfadeMs * 2L + 2_000L) {
                    val speed = player.playbackParameters.speed.coerceAtLeast(0.25f)
                    val remainingRealMs = ((durationMs - player.currentPosition).coerceAtLeast(0L) / speed).toLong()
                    if (remainingRealMs in 0L..crossfadeMs) {
                        isTrackEndFading = true
                        val progressOut = 1.0 - (remainingRealMs.toDouble() / crossfadeMs.toDouble())
                        player.volume = cos(progressOut * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
                    } else if (isTrackEndFading) {
                        isTrackEndFading = false
                        player.volume = 1f
                    }
                } else if (isTrackEndFading || player.volume != 1f) {
                    isTrackEndFading = false
                    player.volume = 1f
                }
            }

            mainHandler.postDelayed(this, 50L)
        }
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "musiczui_playback_channel"

        var rubberBandProcessor: RubberBandAudioProcessor? = null
        var preAmpProcessor: PreAmpAudioProcessor? = null
        private var sharedDatabaseProvider: StandaloneDatabaseProvider? = null
        private var downloadCache: SimpleCache? = null
        private var offlineCache: SimpleCache? = null
        private var cacheEvictor: DynamicLruCacheEvictor? = null

        private val _outputRouteFlow = MutableStateFlow(AudioOutputRoute.SPEAKER)
        val outputRouteFlow: StateFlow<AudioOutputRoute> = _outputRouteFlow.asStateFlow()

        @Volatile
        var crossfadeDurationSec: Int = 0
            private set

        @Volatile
        var isAbLoopActiveProvider: () -> Boolean = { false }

        @Volatile
        private var activeServiceInstance: PlaybackService? = null

        fun isCurrentlyPlaying(): Boolean =
            activeServiceInstance?.activePlayerRef?.isPlaying == true

        fun handleWidgetAction(action: String?): Boolean {
            val svc = activeServiceInstance ?: return false
            val player = svc.activePlayerRef ?: return false
            svc.mainHandler.post {
                when (action) {
                    MusicWidgetProvider.ACTION_PREV -> {
                        if (player.currentPosition > 3000L || !player.hasPreviousMediaItem()) {
                            player.seekTo(0L)
                        } else {
                            player.seekToPreviousMediaItem()
                        }
                    }
                    MusicWidgetProvider.ACTION_PLAY_PAUSE -> {
                        if (player.isPlaying) {
                            player.pause()
                        } else {
                            if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                                player.prepare()
                            }
                            player.play()
                        }
                    }
                    MusicWidgetProvider.ACTION_NEXT -> {
                        if (player.hasNextMediaItem()) {
                            player.seekToNextMediaItem()
                            player.play()
                        }
                    }
                }
            }
            return true
        }

        fun setCrossfadeSeconds(seconds: Int) {
            val clamped = seconds.coerceIn(0, 8)
            crossfadeDurationSec = clamped
            activeServiceInstance?.let { svc ->
                svc.mainHandler.post {
                    if (clamped == 0) {
                        svc.manualFadeOutRunnable?.let { svc.mainHandler.removeCallbacks(it) }
                        svc.manualFadeOutRunnable = null
                        svc.isManualCrossfading = false
                        svc.isTrackEndFading = false
                        svc.fadeInDurationMs = 0L
                        svc.mainHandler.removeCallbacks(svc.crossfadeTickRunnable)
                        svc.activePlayerRef?.volume = 1f
                    } else if (svc.activePlayerRef?.isPlaying == true) {
                        svc.mainHandler.removeCallbacks(svc.crossfadeTickRunnable)
                        svc.mainHandler.post(svc.crossfadeTickRunnable)
                    }
                }
            }
        }

        fun skipWithCrossfade(isNext: Boolean, fallbackDirect: () -> Unit) {
            val svc = activeServiceInstance
            val player = svc?.activePlayerRef
            if (svc == null || player == null || crossfadeDurationSec <= 0 || !player.isPlaying) {
                fallbackDirect()
                return
            }
            svc.performManualCrossfadeSkip(isNext, fallbackDirect)
        }

        var equalizer: Equalizer? = null
            private set
        var bassBoost: BassBoost? = null
            private set

        private data class ResolvedStream(val url: String, val expireAtSec: Long)

        private val resolvedStreamCache = ConcurrentHashMap<String, ResolvedStream>()
        private val sourceUrlByCacheKey = ConcurrentHashMap<String, String>()
        private val forceResolveKeys = ConcurrentHashMap.newKeySet<String>()
        private val resolveLocks = ConcurrentHashMap<String, Any>()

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

        fun registerSourceUrl(cacheKey: String?, sourceUrl: String?) {
            if (!cacheKey.isNullOrBlank() && !sourceUrl.isNullOrBlank()) {
                sourceUrlByCacheKey[cacheKey] = sourceUrl
            }
        }

        fun createHttpDataSourceFactory(): DefaultHttpDataSource.Factory =
            DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000)
                .setAllowCrossProtocolRedirects(true)

        fun createResolvingDataSourceFactory(): ResolvingDataSource.Factory =
            ResolvingDataSource.Factory(createHttpDataSourceFactory()) { dataSpec ->
                val scheme = dataSpec.uri.scheme
                if (scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)) {
                    val uriStr = dataSpec.uri.toString()
                    val cacheKey = dataSpec.key ?: YouTubeHelper.buildCacheKey(uriStr)
                    val bypass = cacheKey != null && forceResolveKeys.contains(cacheKey)
                    if (!bypass && isFreshSoundCloudMediaUrl(dataSpec.uri)) {
                        return@Factory dataSpec
                    }
                    val resolvedUrl = resolveFreshStreamUrl(cacheKey, dataSpec.uri)
                    dataSpec.withUri(Uri.parse(resolvedUrl))
                } else {
                    dataSpec
                }
            }

        fun createTempCacheDataSourceFactory(context: Context): CacheDataSource.Factory =
            CacheDataSource.Factory()
                .setCache(getCache(context))
                .setUpstreamDataSourceFactory(createResolvingDataSourceFactory())
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        fun createOfflineDownloadCacheDataSourceFactory(context: Context): CacheDataSource.Factory {
            val tempReadUpstream = CacheDataSource.Factory()
                .setCache(getCache(context))
                .setUpstreamDataSourceFactory(createResolvingDataSourceFactory())
                .setCacheWriteDataSinkFactory(null)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            return CacheDataSource.Factory()
                .setCache(getOfflineCache(context))
                .setUpstreamDataSourceFactory(tempReadUpstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        }

        private fun isFreshSoundCloudMediaUrl(uri: Uri): Boolean {
            if (uri.scheme.equals("file", ignoreCase = true)) return true
            val uriStr = uri.toString()
            if (!NetworkClient.isSoundCloudCdnMediaUrl(uriStr)) return false
            val isManifest = uri.path?.endsWith(".m3u8", ignoreCase = true) == true ||
                uriStr.contains(".m3u8", ignoreCase = true)
            if (!isManifest) return true
            val expireSec = uri.getQueryParameter("expires")?.toLongOrNull() ?: return true
            val nowSec = System.currentTimeMillis() / 1000L
            return expireSec > (nowSec + 120L)
        }

        private fun isFreshGoogleVideoUrl(uri: Uri): Boolean {
            val uriStr = uri.toString()
            if (!uriStr.contains("googlevideo.com")) return false
            val expireSec = uri.getQueryParameter("expire")?.toLongOrNull() ?: return true
            val nowSec = System.currentTimeMillis() / 1000L
            return expireSec > (nowSec + 180L)
        }

        fun invalidateResolvedStream(cacheKey: String?) {
            if (cacheKey.isNullOrBlank()) return
            resolvedStreamCache.remove(cacheKey)
            forceResolveKeys.add(cacheKey)
            if (cacheKey.startsWith("sc_")) {
                SoundCloudClient.invalidateCachedStream(cacheKey)
            }
        }

        fun resolveFreshStreamUrl(cacheKey: String?, fallbackUri: Uri): String {
            if (fallbackUri.scheme.equals("file", ignoreCase = true)) {
                return fallbackUri.toString()
            }
            activeServiceInstance?.let { svc ->
                getOfflineSoundCloudLocalFile(svc.applicationContext, cacheKey)?.let { local ->
                    return Uri.fromFile(local).toString()
                }
            }
            val bypassCache = cacheKey != null && forceResolveKeys.contains(cacheKey)
            if (!bypassCache && (isFreshGoogleVideoUrl(fallbackUri) || isFreshSoundCloudMediaUrl(fallbackUri))) {
                return fallbackUri.toString()
            }
            if (cacheKey == null) {
                val uriStr = fallbackUri.toString()
                if (!uriStr.contains("youtube", ignoreCase = true) &&
                    !uriStr.contains("youtu.be", ignoreCase = true) &&
                    !NetworkClient.isSoundCloudUrl(uriStr)
                ) {
                    return uriStr
                }
            }

            val lockKey = cacheKey ?: fallbackUri.toString()
            val lockObj = resolveLocks.computeIfAbsent(lockKey) { Any() }
            synchronized(lockObj) {
                val stillBypass = cacheKey != null && forceResolveKeys.contains(cacheKey)
                val nowSec = System.currentTimeMillis() / 1000L
                if (cacheKey != null && !stillBypass) {
                    val cached = resolvedStreamCache[cacheKey]
                    if (cached != null && cached.expireAtSec > nowSec + 180L) {
                        return cached.url
                    }
                    if (isFreshGoogleVideoUrl(fallbackUri) || isFreshSoundCloudMediaUrl(fallbackUri)) {
                        return fallbackUri.toString()
                    }
                }

                val isSoundCloud = cacheKey?.startsWith("sc_") == true ||
                    NetworkClient.isSoundCloudUrl(fallbackUri.toString())
                val watchUrl = cacheKey?.let { sourceUrlByCacheKey[it] }
                    ?: if (isSoundCloud) {
                        fallbackUri.toString()
                    } else {
                        YouTubeHelper.extractVideoId(fallbackUri.toString())?.let { "https://www.youtube.com/watch?v=$it" }
                            ?: cacheKey?.takeIf { it.startsWith("yt_") && !it.startsWith("yt_h_") }
                                ?.let { "https://www.youtube.com/watch?v=${it.removePrefix("yt_")}" }
                            ?: fallbackUri.toString()
                    }

                val freshUrl = if (isSoundCloud) {
                    SoundCloudClient.resolveAudioStreamUrlSync(watchUrl)
                } else {
                    YouTubeHelper.extractAudioStreamUrlSync(watchUrl)
                }
                val parsedFresh = Uri.parse(freshUrl)
                val expireAtSec = if (isSoundCloud) {
                    parsedFresh.getQueryParameter("expires")?.toLongOrNull() ?: (nowSec + 600L)
                } else {
                    parsedFresh.getQueryParameter("expire")?.toLongOrNull() ?: (nowSec + 18_000L)
                }
                if (cacheKey != null) {
                    resolvedStreamCache[cacheKey] = ResolvedStream(freshUrl, expireAtSec)
                    forceResolveKeys.remove(cacheKey)
                }
                return freshUrl
            }
        }

        fun initAudioEffects(audioSessionId: Int, context: Context) {
            if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
            try {
                equalizer?.release()
                equalizer = null
                bassBoost?.release()
                bassBoost = null

                val eqPrefs = context.applicationContext.getSharedPreferences("user_eq_sync", Context.MODE_PRIVATE)
                val savedEnabled = eqPrefs.getBoolean("eq_enabled", false)
                val savedBandsRaw = eqPrefs.getString("eq_bands", "") ?: ""
                val savedBands = if (savedBandsRaw.isNotBlank()) {
                    savedBandsRaw.split(",").mapNotNull { it.toIntOrNull() }
                } else {
                    emptyList()
                }
                val savedBass = eqPrefs.getFloat("bass_boost", 0f).coerceIn(0f, 1f)

                // Por defecto desactivados para evitar carga innecesaria de AudioFlinger;
                // si el usuario tenía el EQ activado, reaplica bandas y BassBoost al recrearse el audioSessionId.
                equalizer = Equalizer(0, audioSessionId).apply {
                    val numBands = numberOfBands.toInt()
                    if (savedBands.size == numBands) {
                        for (i in 0 until numBands) {
                            setBandLevel(i.toShort(), savedBands[i].toShort())
                        }
                    }
                    enabled = savedEnabled
                }
                bassBoost = BassBoost(0, audioSessionId).apply {
                    setStrength((savedBass * 1000f).toInt().coerceIn(0, 1000).toShort())
                    enabled = savedEnabled && savedBass > 0f
                }
            } catch (e: Exception) {
                Log.e("Musiczui", "Fallo al inicializar AudioEffects nativos", e)
            }
        }

        fun releaseAudioEffects() {
            try {
                equalizer?.release()
                bassBoost?.release()
                equalizer = null
                bassBoost = null
            } catch (_: Exception) {}
        }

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

        fun clearCache(context: Context) {
            try {
                val cache = getCache(context)
                val keys = cache.keys.toList()
                for (key in keys) {
                    cache.removeResource(key)
                }
                resolvedStreamCache.clear()
                forceResolveKeys.clear()
            } catch (e: Exception) {
                Log.e("Musiczui", "Fallo al vaciar SimpleCache", e)
            }
        }
    }

        override fun onCreate() {
        super.onCreate()
        activeServiceInstance = this

        rubberBandProcessor = RubberBandAudioProcessor()
        preAmpProcessor = PreAmpAudioProcessor()

        // 1. Búfer de salida equilibrado (~250-500 ms): respuesta rápida al cambiar DSP/seek sin underruns con cámara
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(250_000)
            .setMaxPcmBufferDurationUs(500_000)
            .setPcmBufferMultiplicationFactor(4)
            .build()

        // 2. RenderersFactory con AudioProcessorChain propio: mantiene RubberBand sin Sonic y calibra el reloj al tempo
        val audioProcessorChain = object : AudioProcessorChain {
            override fun getAudioProcessors(): Array<AudioProcessor> =
                arrayOf(rubberBandProcessor!!, preAmpProcessor!!)

            override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
                val clampedSpeed = playbackParameters.speed.coerceIn(0.25f, 4.0f)
                rubberBandProcessor?.setTempo(clampedSpeed)
                return PlaybackParameters(clampedSpeed, 1.0f)
            }

            override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

            override fun getMediaDuration(playoutDuration: Long): Long =
                rubberBandProcessor?.getMediaDurationUs(playoutDuration) ?: playoutDuration

            override fun getSkippedOutputFrameCount(): Long = 0L
        }

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true)
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    .setAudioProcessorChain(audioProcessorChain)
                    .build()
            }
        }

        // 3. Control de búfer: seek/inicio ágil (100 ms) manteniendo caché larga en segundo plano
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                60_000,
                360_000,
                100,
                1_200
            )
            .setTargetBufferBytes(16 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        // 4. Cadena: descargas protegidas (solo lectura) -> caché temporal LRU -> ResolvingDataSource -> HTTP
        val tempCacheFactory = createTempCacheDataSourceFactory(this)
        cacheDataSourceFactory = tempCacheFactory

        val offlineReadPlaybackFactory = CacheDataSource.Factory()
            .setCache(getOfflineCache(this))
            .setUpstreamDataSourceFactory(tempCacheFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val hybridDataSourceFactory = DefaultDataSource.Factory(this, offlineReadPlaybackFactory)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(hybridDataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                setSeekParameters(SeekParameters.EXACT)
            }

        setupAudioFocus(player)
        setupAudioRouteObserver()
        activePlayerRef = player

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initAudioEffects(audioSessionId, applicationContext)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) {
                    if (!hasAudioFocus) {
                        requestAppAudioFocus()
                    }
                    try {
                        mediaSession?.let { onUpdateNotification(it, true) }
                    } catch (_: Exception) {}
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    consecutiveSkipFailures = 0
                    retryCountForCurrentItem = 0
                    preWarmNextTrack(player)
                } else if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    preAmpProcessor?.resetLevel()
                    if (!isManualCrossfading) {
                        isTrackEndFading = false
                        fadeInDurationMs = 0L
                        player.volume = 1f
                    }
                }
                updateWakeModeForPlayback(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) {
                    preAmpProcessor?.resetLevel()
                    mainHandler.removeCallbacks(crossfadeTickRunnable)
                    if (!isManualCrossfading) {
                        isTrackEndFading = false
                        fadeInDurationMs = 0L
                        player.volume = 1f
                    }
                } else if (crossfadeDurationSec > 0) {
                    mainHandler.removeCallbacks(crossfadeTickRunnable)
                    mainHandler.post(crossfadeTickRunnable)
                }
                pushWidgetUpdate(player)
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (player.playbackState != Player.STATE_IDLE) {
                    preWarmNextTrack(player)
                    updateWakeModeForPlayback(player)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                retryCountForCurrentItem = 0
                val srcUrl = mediaItem?.mediaMetadata?.extras?.getString("sourceUrl")
                val trimDb = when {
                    NetworkClient.isSoundCloudUrl(srcUrl) -> -1.5f
                    !srcUrl.isNullOrBlank() -> -0.5f
                    else -> 0.0f
                }
                preAmpProcessor?.resetNormalizationForNewTrack(trimDb)
                if (crossfadeDurationSec > 0 && !isManualCrossfading &&
                    (isTrackEndFading || reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
                ) {
                    isTrackEndFading = false
                    fadeInStartMs = android.os.SystemClock.elapsedRealtime()
                    fadeInDurationMs = (crossfadeDurationSec * 450L).coerceIn(450L, 1_800L)
                    player.volume = 0.05f
                    mainHandler.removeCallbacks(crossfadeTickRunnable)
                    mainHandler.post(crossfadeTickRunnable)
                } else if (!isManualCrossfading) {
                    isTrackEndFading = false
                    fadeInDurationMs = 0L
                    player.volume = 1f
                }
                preWarmNextTrack(player)
                updateWakeModeForPlayback(player)
                pushWidgetUpdate(player)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!player.playWhenReady) {
                    Log.w("Musiczui", "Error de ExoPlayer en pausa ignorado para auto-salto: ${error.errorCodeName}")
                    return
                }

                val failingIndex = player.currentMediaItemIndex
                val currentItem = player.currentMediaItem
                val cacheKey = currentItem?.localConfiguration?.customCacheKey
                    ?: currentItem?.mediaMetadata?.extras?.getString("cacheKey")
                val networkUp = YouTubeHelper.isNetworkAvailable(this@PlaybackService)

                if (cacheKey != null && retryCountForCurrentItem < 1 && networkUp) {
                    retryCountForCurrentItem++
                    invalidateResolvedStream(cacheKey)
                    val resumePos = player.currentPosition.coerceAtLeast(0L)
                    player.seekTo(failingIndex, resumePos)
                    player.prepare()
                    player.play()
                    return
                }

                val rawTitle = currentItem?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
                val shortTitle = rawTitle?.let { if (it.length > 26) it.take(25) + "…" else it }
                val trackLabel = if (shortTitle != null) "\"$shortTitle\"" else "esta canción"

                if (!networkUp) {
                    val offlineIdx = findNextPlayableOfflineIndex(player, failingIndex)
                    if (offlineIdx != C.INDEX_UNSET) {
                        showPlaybackErrorToast("Sin conexión: $trackLabel sin caché, saltando…")
                        retryCountForCurrentItem = 0
                        player.seekToDefaultPosition(offlineIdx)
                        player.prepare()
                        player.play()
                    } else {
                        showPlaybackErrorToast("Sin conexión: esta canción no está guardada en caché")
                        player.pause()
                    }
                    return
                }

                val reason = YouTubeHelper.getShortPlaybackErrorReason(error, this@PlaybackService)
                retryCountForCurrentItem = 0
                if (consecutiveSkipFailures < 5 && player.hasNextMediaItem()) {
                    consecutiveSkipFailures++
                    showPlaybackErrorToast("No se puede reproducir $trackLabel ($reason), saltando…")
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                } else {
                    showPlaybackErrorToast("No se puede reproducir $trackLabel ($reason)")
                }
            }
        })

        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                val now = System.currentTimeMillis()
                underrunTimestamps.addLast(now)
                while (underrunTimestamps.isNotEmpty() && now - underrunTimestamps.first() > 5_000L) {
                    underrunTimestamps.removeFirst()
                }
                if (underrunTimestamps.size >= 3 && player.isPlaying && (now - lastUnderrunRecoveryMs > 10_000L)) {
                    lastUnderrunRecoveryMs = now
                    underrunTimestamps.clear()
                    Log.w("Musiczui", "Bucle de underrun detectado; re-sincronizando AudioTrack")
                    mainHandler.post {
                        if (player.playbackState != Player.STATE_IDLE && player.playWhenReady) {
                            val pos = player.currentPosition.coerceAtLeast(0L)
                            player.seekTo(player.currentMediaItemIndex, pos)
                        }
                    }
                }
            }
        })

        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
            initAudioEffects(player.audioSessionId, applicationContext)
        }

        // Configurar proveedor de notificación foreground ANTES de crear la MediaSession
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NOTIFICATION_CHANNEL_ID)
            .setChannelName(R.string.app_name)
            .build()
        setMediaNotificationProvider(notificationProvider)

        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                Log.w("Musiczui", "Sistema restringió inicio de ForegroundService en segundo plano")
            }
        })

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val sessionCallback = object : MediaSession.Callback {
            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                val updated = mediaItems.map { item ->
                    val extras = item.mediaMetadata.extras
                    val sourceUrl = extras?.getString("sourceUrl")
                    val cacheKey = item.localConfiguration?.customCacheKey
                        ?: extras?.getString("cacheKey")
                        ?: YouTubeHelper.buildCacheKey(sourceUrl)
                    val playbackUri = item.localConfiguration?.uri
                        ?: item.requestMetadata.mediaUri
                        ?: sourceUrl?.let { Uri.parse(it) }

                    if (cacheKey != null && !sourceUrl.isNullOrBlank()) {
                        sourceUrlByCacheKey[cacheKey] = sourceUrl
                    }

                    val offlineScFile = getOfflineSoundCloudLocalFile(applicationContext, cacheKey)
                    val isSoundCloudHls = if (offlineScFile != null) {
                        offlineScFile.name.endsWith(".m3u8", ignoreCase = true)
                    } else {
                        (NetworkClient.isSoundCloudUrl(sourceUrl) ||
                            NetworkClient.isSoundCloudUrl(playbackUri?.toString())) &&
                            playbackUri?.toString()?.contains(".mp3", ignoreCase = true) != true
                    }

                    val builder = item.buildUpon()
                    if (offlineScFile != null) {
                        builder.setUri(Uri.fromFile(offlineScFile))
                    } else if (playbackUri != null) {
                        builder.setUri(playbackUri)
                    }
                    if (isSoundCloudHls) {
                        builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                    } else if (cacheKey != null) {
                        builder.setCustomCacheKey(cacheKey)
                    }
                    builder.build()
                }.toMutableList()
                return Futures.immediateFuture(updated)
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(sessionCallback)
            .build()
    }

    private fun itemNeedsNetworkWakeLock(item: MediaItem?): Boolean {
        item ?: return false
        val extras = item.mediaMetadata.extras
        val sourceUrl = extras?.getString("sourceUrl")
        val cacheKey = item.localConfiguration?.customCacheKey
            ?: extras?.getString("cacheKey")
            ?: YouTubeHelper.buildCacheKey(sourceUrl)
        val uriScheme = item.localConfiguration?.uri?.scheme?.lowercase()
        val isRemote = !sourceUrl.isNullOrBlank() ||
            !cacheKey.isNullOrBlank() ||
            uriScheme == "http" ||
            uriScheme == "https"
        if (!isRemote) return false
        if (cacheKey != null && isTrackOfflineDownloadedByKey(this, cacheKey)) return false
        if (!sourceUrl.isNullOrBlank() && isTrackFullyCached(this, sourceUrl)) return false
        return true
    }

    private fun updateWakeModeForPlayback(player: ExoPlayer) {
        val currentNeedsNet = itemNeedsNetworkWakeLock(player.currentMediaItem)
        val nextNeedsNet = if (player.bufferedPercentage < 95 && player.nextMediaItemIndex != C.INDEX_UNSET) {
            itemNeedsNetworkWakeLock(player.getMediaItemAt(player.nextMediaItemIndex))
        } else {
            false
        }
        val targetMode = if (currentNeedsNet || nextNeedsNet) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL
        if (targetMode != currentWakeMode) {
            currentWakeMode = targetMode
            player.setWakeMode(targetMode)
        }
    }

    private fun setupAudioFocus(player: ExoPlayer) {
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    hasAudioFocus = false
                    wasPlayingBeforeTransientLoss = false
                    player.pause()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    hasAudioFocus = false
                    wasPlayingBeforeTransientLoss = player.isPlaying
                    player.pause()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    // Ignora duckeo de cámara o notificaciones breves para mantener reproducción fluida
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    player.volume = 1f
                    if (wasPlayingBeforeTransientLoss) {
                        wasPlayingBeforeTransientLoss = false
                        player.play()
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusChangeListener != null) {
            audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    SystemAudioAttributes.Builder()
                        .setUsage(SystemAudioAttributes.USAGE_MEDIA)
                        .setContentType(SystemAudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusChangeListener!!)
                .build()
        }
        requestAppAudioFocus()
    }

    private fun pushWidgetUpdate(player: ExoPlayer) {
        val item = player.currentMediaItem
        val title = item?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() } ?: "Musiczui"
        val artist = item?.mediaMetadata?.artist?.toString()?.takeIf { it.isNotBlank() } ?: "Toca para reproducir"
        val artUri = item?.mediaMetadata?.artworkUri
        MusicWidgetProvider.updateAllWidgets(
            context = applicationContext,
            title = title,
            artist = artist,
            isPlaying = player.isPlaying,
            artworkUri = artUri
        )
    }

    private fun setupAudioRouteObserver() {
        val am = audioManager ?: return
        refreshAudioOutputRoute(am)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                refreshAudioOutputRoute(am)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                refreshAudioOutputRoute(am)
            }
        }
        audioDeviceCallback = callback
        runCatching { am.registerAudioDeviceCallback(callback, mainHandler) }
    }

    private fun refreshAudioOutputRoute(am: AudioManager) {
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return
        var hasBt = false
        var hasWired = false
        for (dev in outputs) {
            when (dev.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID -> hasBt = true
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_LINE_ANALOG,
                AudioDeviceInfo.TYPE_LINE_DIGITAL -> hasWired = true
            }
        }
        val detected = when {
            hasBt -> AudioOutputRoute.BLUETOOTH
            hasWired -> AudioOutputRoute.WIRED
            else -> AudioOutputRoute.SPEAKER
        }
        if (_outputRouteFlow.value != detected) {
            _outputRouteFlow.value = detected
        }
    }

    private fun performManualCrossfadeSkip(isNext: Boolean, fallbackDirect: () -> Unit) {
        val player = activePlayerRef ?: run {
            fallbackDirect()
            return
        }
        manualFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
        isManualCrossfading = true
        isTrackEndFading = false
        val startVol = player.volume.coerceIn(0f, 1f)
        val fadeOutMs = 240L
        val startTime = android.os.SystemClock.elapsedRealtime()
        val runnable = object : Runnable {
            override fun run() {
                val p = activePlayerRef
                if (p == null) {
                    isManualCrossfading = false
                    manualFadeOutRunnable = null
                    return
                }
                val elapsed = (android.os.SystemClock.elapsedRealtime() - startTime).coerceAtLeast(0L)
                if (elapsed < fadeOutMs) {
                    val t = elapsed.toDouble() / fadeOutMs.toDouble()
                    p.volume = (startVol * cos(t * (PI / 2.0)).toFloat()).coerceIn(0f, 1f)
                    mainHandler.postDelayed(this, 24L)
                } else {
                    manualFadeOutRunnable = null
                    p.volume = 0.04f
                    if (isNext) {
                        if (p.hasNextMediaItem()) {
                            p.seekToNextMediaItem()
                            p.play()
                        } else {
                            fallbackDirect()
                        }
                    } else {
                        fallbackDirect()
                    }
                    fadeInStartMs = android.os.SystemClock.elapsedRealtime()
                    fadeInDurationMs = 420L
                    isManualCrossfading = false
                    mainHandler.removeCallbacks(crossfadeTickRunnable)
                    mainHandler.post(crossfadeTickRunnable)
                }
            }
        }
        manualFadeOutRunnable = runnable
        mainHandler.post(runnable)
    }

    private fun requestAppAudioFocus() {
        val am = audioManager ?: return
        val listener = audioFocusChangeListener ?: return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: return
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }

    private fun abandonAppAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioFocusChangeListener?.let { am.abandonAudioFocus(it) }
        }
        hasAudioFocus = false
    }

    private fun showPlaybackErrorToast(message: String) {
        mainHandler.post {
            activeErrorToast?.cancel()
            activeErrorToast = Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).apply {
                show()
            }
        }
    }

    private fun preWarmNextTrack(player: Player) {
        val nextIdx = player.nextMediaItemIndex
        if (nextIdx == C.INDEX_UNSET || nextIdx !in 0 until player.mediaItemCount) {
            activeCacheWriter?.cancel()
            preWarmJob?.cancel()
            preWarmingKey = null
            return
        }
        val nextItem = player.getMediaItemAt(nextIdx)
        val cacheKey = nextItem.localConfiguration?.customCacheKey
            ?: nextItem.mediaMetadata.extras?.getString("cacheKey")
            ?: return
        val uri = nextItem.localConfiguration?.uri ?: nextItem.requestMetadata.mediaUri ?: return

        if (cacheKey.startsWith("sc_")) {
            if (isSoundCloudOfflineDownloaded(applicationContext, cacheKey)) return
            if (preWarmingKey == cacheKey && preWarmJob?.isActive == true) return
            preWarmJob?.cancel()
            preWarmingKey = cacheKey
            preWarmJob = serviceScope.launch {
                try {
                    if (!YouTubeHelper.isNetworkAvailable(applicationContext)) return@launch
                    resolveFreshStreamUrl(cacheKey, uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                } finally {
                    if (preWarmingKey == cacheKey) {
                        preWarmingKey = null
                    }
                }
            }
            return
        }

        if (!cacheKey.startsWith("yt_")) return
        if (isTrackOfflineDownloadedByKey(applicationContext, cacheKey) ||
            hasMinimumCachedDataByKey(applicationContext, cacheKey, 512L * 1024L)
        ) {
            return
        }
        if (preWarmingKey == cacheKey && preWarmJob?.isActive == true) return

        val factory = cacheDataSourceFactory ?: return

        activeCacheWriter?.cancel()
        preWarmJob?.cancel()
        preWarmingKey = cacheKey

        preWarmJob = serviceScope.launch {
            try {
                if (hasMinimumCachedDataByKey(applicationContext, cacheKey, 512L * 1024L)) return@launch
                if (!YouTubeHelper.isNetworkAvailable(applicationContext)) return@launch

                val resolvedUrl = resolveFreshStreamUrl(cacheKey, uri)
                if (hasMinimumCachedDataByKey(applicationContext, cacheKey, 512L * 1024L)) return@launch

                // Pre-carga los primeros ~512 KB (~15-30s de audio + cabecera) en SimpleCache
                // para eliminar la mini-pausa al transicionar a la siguiente pista de YouTube.
                val preBufferSpec = DataSpec.Builder()
                    .setUri(Uri.parse(resolvedUrl))
                    .setKey(cacheKey)
                    .setFlags(DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION)
                    .setPosition(0L)
                    .setLength(512L * 1024L)
                    .build()

                val writer = CacheWriter(
                    factory.createDataSourceForDownloading(),
                    preBufferSpec,
                    null,
                    null
                )
                activeCacheWriter = writer
                writer.cache()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Pre-calentamiento silencioso en segundo plano; se resuelve al transicionar si falla
            } finally {
                if (preWarmingKey == cacheKey) {
                    preWarmingKey = null
                    activeCacheWriter = null
                }
            }
        }
    }

    private fun findNextPlayableOfflineIndex(player: Player, currentIdx: Int): Int {
        val timeline = player.currentTimeline
        if (timeline.isEmpty || player.mediaItemCount <= 1 || currentIdx !in 0 until player.mediaItemCount) {
            return C.INDEX_UNSET
        }
        val visited = HashSet<Int>()
        var idx = timeline.getNextWindowIndex(currentIdx, player.repeatMode, player.shuffleModeEnabled)
        while (idx != C.INDEX_UNSET && visited.add(idx) && visited.size <= player.mediaItemCount) {
            val item = player.getMediaItemAt(idx)
            val uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri
            val scheme = uri?.scheme
            val isLocal = scheme.equals("content", ignoreCase = true) || scheme.equals("file", ignoreCase = true)
            val cacheKey = item.localConfiguration?.customCacheKey
                ?: item.mediaMetadata.extras?.getString("cacheKey")
            if (isLocal || hasAnyCachedDataByKey(this, cacheKey)) {
                return idx
            }
            idx = timeline.getNextWindowIndex(idx, player.repeatMode, player.shuffleModeEnabled)
        }
        return C.INDEX_UNSET
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        activeServiceInstance = null
        activePlayerRef = null
        manualFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
        manualFadeOutRunnable = null
        mainHandler.removeCallbacks(crossfadeTickRunnable)
        audioDeviceCallback?.let { cb ->
            runCatching { audioManager?.unregisterAudioDeviceCallback(cb) }
        }
        audioDeviceCallback = null
        abandonAppAudioFocus()
        activeCacheWriter?.cancel()
        preWarmJob?.cancel()
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        releaseAudioEffects()
        mediaSession?.player?.release()
        mediaSession?.release()
        mediaSession = null
        rubberBandProcessor = null
        preAmpProcessor = null
        super.onDestroy()
    }
}
