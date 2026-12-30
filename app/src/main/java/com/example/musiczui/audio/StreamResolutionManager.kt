package com.example.musiczui.audio

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import com.example.musiczui.SoundCloudClient
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.util.BoundedLruCache
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

object StreamResolutionManager {
    private data class ResolvedStream(val url: String, val expireAtSec: Long)

    private val resolvedStreamCache = BoundedLruCache<String, ResolvedStream>(250)
    private val sourceUrlByCacheKey = BoundedLruCache<String, String>(500)
    private val forceResolveKeys = ConcurrentHashMap.newKeySet<String>()
    private val resolveLocks = BoundedLruCache<String, Any>(250)

    @Volatile
    private var appContext: Context? = null

    fun attachAppContext(context: Context) {
        appContext = context.applicationContext
    }

    fun detachAppContext() {
        appContext = null
    }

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
            .setCache(PlaybackCacheManager.getCache(context))
            .setUpstreamDataSourceFactory(createResolvingDataSourceFactory())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    fun createOfflineDownloadCacheDataSourceFactory(context: Context): CacheDataSource.Factory {
        val tempReadUpstream = CacheDataSource.Factory()
            .setCache(PlaybackCacheManager.getCache(context))
            .setUpstreamDataSourceFactory(createResolvingDataSourceFactory())
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return CacheDataSource.Factory()
            .setCache(PlaybackCacheManager.getOfflineCache(context))
            .setUpstreamDataSourceFactory(tempReadUpstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun createPlaybackDataSourceFactories(
        context: Context
    ): Pair<CacheDataSource.Factory, DefaultDataSource.Factory> {
        val tempCacheFactory = createTempCacheDataSourceFactory(context)
        val offlineReadPlaybackFactory = CacheDataSource.Factory()
            .setCache(PlaybackCacheManager.getOfflineCache(context))
            .setUpstreamDataSourceFactory(tempCacheFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val hybridDataSourceFactory = DefaultDataSource.Factory(context, offlineReadPlaybackFactory)
        return tempCacheFactory to hybridDataSourceFactory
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

    fun clearAll() {
        resolvedStreamCache.clear()
        forceResolveKeys.clear()
    }

    fun resolveFreshStreamUrl(cacheKey: String?, fallbackUri: Uri): String {
        if (fallbackUri.scheme.equals("file", ignoreCase = true)) {
            return fallbackUri.toString()
        }
        appContext?.let { ctx ->
            PlaybackCacheManager.getOfflineSoundCloudLocalFile(ctx, cacheKey)?.let { local ->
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
        val lockObj = resolveLocks.getOrPut(lockKey) { Any() }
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
}

internal class NextTrackPreWarmer(
    private val appContext: Context,
    private val scope: CoroutineScope
) {
    private var cacheDataSourceFactory: CacheDataSource.Factory? = null
    private var preWarmJob: Job? = null
    private var activeCacheWriter: CacheWriter? = null
    private var preWarmingKey: String? = null

    fun setCacheDataSourceFactory(factory: CacheDataSource.Factory) {
        cacheDataSourceFactory = factory
    }

    fun preWarmNextTrack(player: Player) {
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
            if (PlaybackCacheManager.isSoundCloudOfflineDownloaded(appContext, cacheKey)) return
            if (preWarmingKey == cacheKey && preWarmJob?.isActive == true) return
            preWarmJob?.cancel()
            preWarmingKey = cacheKey
            preWarmJob = scope.launch {
                try {
                    if (!YouTubeHelper.isNetworkAvailable(appContext)) return@launch
                    StreamResolutionManager.resolveFreshStreamUrl(cacheKey, uri)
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
        if (PlaybackCacheManager.isTrackOfflineDownloadedByKey(appContext, cacheKey) ||
            PlaybackCacheManager.hasMinimumCachedDataByKey(appContext, cacheKey, 512L * 1024L)
        ) {
            return
        }
        if (preWarmingKey == cacheKey && preWarmJob?.isActive == true) return

        val factory = cacheDataSourceFactory ?: return

        activeCacheWriter?.cancel()
        preWarmJob?.cancel()
        preWarmingKey = cacheKey

        preWarmJob = scope.launch {
            try {
                if (PlaybackCacheManager.hasMinimumCachedDataByKey(appContext, cacheKey, 512L * 1024L)) {
                    return@launch
                }
                if (!YouTubeHelper.isNetworkAvailable(appContext)) return@launch

                val resolvedUrl = StreamResolutionManager.resolveFreshStreamUrl(cacheKey, uri)
                if (PlaybackCacheManager.hasMinimumCachedDataByKey(appContext, cacheKey, 512L * 1024L)) {
                    return@launch
                }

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

    fun cancel() {
        activeCacheWriter?.cancel()
        preWarmJob?.cancel()
        preWarmingKey = null
        activeCacheWriter = null
    }
}
