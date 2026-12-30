package com.example.musiczui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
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
import com.example.musiczui.audio.AudioHardwareManager
import com.example.musiczui.audio.NextTrackPreWarmer
import com.example.musiczui.audio.PlaybackCacheManager
import com.example.musiczui.audio.StreamResolutionManager
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.widget.MusicWidgetProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var hardwareManager: AudioHardwareManager? = null
    private var preWarmer: NextTrackPreWarmer? = null

    private var consecutiveSkipFailures = 0
    private var retryCountForCurrentItem = 0
    private val underrunTimestamps = ArrayDeque<Long>()
    private var lastUnderrunRecoveryMs = 0L
    private var currentWakeMode: Int = C.WAKE_MODE_LOCAL
    private var activePlayerRef: ExoPlayer? = null

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "musiczui_playback_channel"

        var rubberBandProcessor: RubberBandAudioProcessor? = null
        var preAmpProcessor: PreAmpAudioProcessor? = null

        val outputRouteFlow: StateFlow<AudioOutputRoute>
            get() = AudioHardwareManager.outputRouteFlow

        val crossfadeDurationSec: Int
            get() = AudioHardwareManager.crossfadeDurationSec

        var isAbLoopActiveProvider: () -> Boolean
            get() = AudioHardwareManager.isAbLoopActiveProvider
            set(value) {
                AudioHardwareManager.isAbLoopActiveProvider = value
            }

        val equalizer: Equalizer?
            get() = AudioHardwareManager.equalizer

        val bassBoost: BassBoost?
            get() = AudioHardwareManager.bassBoost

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
            AudioHardwareManager.crossfadeDurationSec = clamped
            activeServiceInstance?.hardwareManager?.onCrossfadeSecondsChanged(clamped)
        }

        fun skipWithCrossfade(isNext: Boolean, fallbackDirect: () -> Unit) {
            val svc = activeServiceInstance
            val hw = svc?.hardwareManager
            val player = svc?.activePlayerRef
            if (svc == null || hw == null || player == null || crossfadeDurationSec <= 0 || !player.isPlaying) {
                fallbackDirect()
                return
            }
            hw.performManualCrossfadeSkip(isNext, fallbackDirect)
        }

        fun getOfflineSoundCloudDir(context: Context): File =
            PlaybackCacheManager.getOfflineSoundCloudDir(context)

        fun getOfflineSoundCloudEntryDir(context: Context, cacheKey: String): File =
            PlaybackCacheManager.getOfflineSoundCloudEntryDir(context, cacheKey)

        fun getOfflineSoundCloudLocalFile(context: Context, cacheKey: String?): File? =
            PlaybackCacheManager.getOfflineSoundCloudLocalFile(context, cacheKey)

        fun isSoundCloudOfflineDownloaded(context: Context, cacheKey: String?): Boolean =
            PlaybackCacheManager.isSoundCloudOfflineDownloaded(context, cacheKey)

        fun registerSourceUrl(cacheKey: String?, sourceUrl: String?) =
            StreamResolutionManager.registerSourceUrl(cacheKey, sourceUrl)

        fun createHttpDataSourceFactory(): DefaultHttpDataSource.Factory =
            StreamResolutionManager.createHttpDataSourceFactory()

        fun createResolvingDataSourceFactory(): ResolvingDataSource.Factory =
            StreamResolutionManager.createResolvingDataSourceFactory()

        fun createTempCacheDataSourceFactory(context: Context): CacheDataSource.Factory =
            StreamResolutionManager.createTempCacheDataSourceFactory(context)

        fun createOfflineDownloadCacheDataSourceFactory(context: Context): CacheDataSource.Factory =
            StreamResolutionManager.createOfflineDownloadCacheDataSourceFactory(context)

        fun invalidateResolvedStream(cacheKey: String?) =
            StreamResolutionManager.invalidateResolvedStream(cacheKey)

        fun resolveFreshStreamUrl(cacheKey: String?, fallbackUri: Uri): String =
            StreamResolutionManager.resolveFreshStreamUrl(cacheKey, fallbackUri)

        fun initAudioEffects(audioSessionId: Int, context: Context) =
            AudioHardwareManager.initAudioEffects(audioSessionId, context)

        fun releaseAudioEffects() = AudioHardwareManager.releaseAudioEffects()

        fun getCache(context: Context): SimpleCache = PlaybackCacheManager.getCache(context)

        fun getOfflineCache(context: Context): SimpleCache = PlaybackCacheManager.getOfflineCache(context)

        fun reconfigureCacheLimit(context: Context, newMaxMb: Int) =
            PlaybackCacheManager.reconfigureCacheLimit(context, newMaxMb)

        fun getCacheSizeBytes(context: Context? = null): Long =
            PlaybackCacheManager.getCacheSizeBytes(context)

        fun getOfflineCacheSizeBytes(context: Context): Long =
            PlaybackCacheManager.getOfflineCacheSizeBytes(context)

        fun isTrackOfflineDownloadedByKey(context: Context, cacheKey: String?): Boolean =
            PlaybackCacheManager.isTrackOfflineDownloadedByKey(context, cacheKey)

        fun isTrackOfflineDownloaded(context: Context, sourceUrl: String?): Boolean =
            PlaybackCacheManager.isTrackOfflineDownloaded(context, sourceUrl)

        fun hasMinimumCachedDataByKey(
            context: Context,
            cacheKey: String?,
            minBytes: Long = 32L * 1024L
        ): Boolean = PlaybackCacheManager.hasMinimumCachedDataByKey(context, cacheKey, minBytes)

        fun hasAnyCachedDataByKey(context: Context, cacheKey: String?): Boolean =
            PlaybackCacheManager.hasAnyCachedDataByKey(context, cacheKey)

        fun hasAnyCachedData(context: Context, sourceUrl: String?): Boolean =
            PlaybackCacheManager.hasAnyCachedData(context, sourceUrl)

        fun isTrackFullyCached(context: Context, sourceUrl: String?): Boolean =
            PlaybackCacheManager.isTrackFullyCached(context, sourceUrl)

        fun pruneUnusedOfflineCache(context: Context, activeOfflineKeys: Set<String>) =
            PlaybackCacheManager.pruneUnusedOfflineCache(context, activeOfflineKeys)

        fun clearOfflineCache(context: Context) = PlaybackCacheManager.clearOfflineCache(context)

        fun clearCache(context: Context) = PlaybackCacheManager.clearTempCache(context) {
            StreamResolutionManager.clearAll()
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeServiceInstance = this
        StreamResolutionManager.attachAppContext(applicationContext)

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
        val (tempCacheFactory, hybridDataSourceFactory) =
            StreamResolutionManager.createPlaybackDataSourceFactories(this)

        val warner = NextTrackPreWarmer(applicationContext, serviceScope).apply {
            setCacheDataSourceFactory(tempCacheFactory)
        }
        preWarmer = warner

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

        val hw = AudioHardwareManager(this, mainHandler)
        hw.attachPlayer(player)
        hw.setupAudioFocus(player)
        hw.setupAudioRouteObserver()
        hardwareManager = hw
        activePlayerRef = player

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initAudioEffects(audioSessionId, applicationContext)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) {
                    if (!hw.hasAudioFocus) {
                        hw.requestAppAudioFocus()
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
                    warner.preWarmNextTrack(player)
                } else if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    preAmpProcessor?.resetLevel()
                    hw.onPlaybackStateIdleOrEnded(player)
                }
                updateWakeModeForPlayback(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) {
                    preAmpProcessor?.resetLevel()
                }
                hw.onIsPlayingChanged(player, isPlaying)
                pushWidgetUpdate(player)
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (player.playbackState != Player.STATE_IDLE) {
                    warner.preWarmNextTrack(player)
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
                hw.onMediaItemTransition(player, reason)
                warner.preWarmNextTrack(player)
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

                    StreamResolutionManager.registerSourceUrl(cacheKey, sourceUrl)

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

    private fun showPlaybackErrorToast(message: String) {
        mainHandler.post {
            SpatialToastManager.show(message)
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
        StreamResolutionManager.detachAppContext()
        hardwareManager?.release()
        hardwareManager = null
        preWarmer?.cancel()
        preWarmer = null
        serviceScope.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        mediaSession?.player?.release()
        mediaSession?.release()
        mediaSession = null
        rubberBandProcessor = null
        preAmpProcessor = null
        super.onDestroy()
    }
}
