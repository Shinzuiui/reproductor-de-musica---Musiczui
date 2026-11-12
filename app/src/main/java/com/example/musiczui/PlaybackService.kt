package com.example.musiczui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.File

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    companion object {
        var rubberBandProcessor: RubberBandAudioProcessor? = null
        var preAmpProcessor: PreAmpAudioProcessor? = null
        private var downloadCache: SimpleCache? = null

        var equalizer: Equalizer? = null
            private set
        var bassBoost: BassBoost? = null
            private set


        fun initAudioEffects(audioSessionId: Int) {
            if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
            try {
                equalizer?.release()
                bassBoost?.release()

                // Se inicializan desactivados para evitar que AudioFlinger cargue librerías de efectos pesadas
                // que degradan o entrecortan el audio al abrir la cámara. Se activan solo si el usuario los habilita.
                equalizer = Equalizer(0, audioSessionId).apply {
                    enabled = false
                }
                bassBoost = BassBoost(0, audioSessionId).apply {
                    enabled = false
                }
            } catch (e: Exception) {
                android.util.Log.e("Musiczui", "Fallo al inicializar AudioEffects nativos", e)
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
        fun getCache(context: Context): SimpleCache {
            if (downloadCache == null) {
                val cacheDir = File(context.cacheDir, "youtube_media_cache")
                val sp = context.getSharedPreferences("user_settings_cache", Context.MODE_PRIVATE)
                val maxMb = sp.getInt("cache_max_mb", 500)
                val evictor = LeastRecentlyUsedCacheEvictor(maxMb.toLong() * 1024 * 1024L)
                val databaseProvider = StandaloneDatabaseProvider(context)
                downloadCache = SimpleCache(cacheDir, evictor, databaseProvider)
            }
            return downloadCache!!
        }

        @Synchronized
        fun reconfigureCacheLimit(context: Context, newMaxMb: Int) {
            try {
                val sp = context.getSharedPreferences("user_settings_cache", Context.MODE_PRIVATE)
                sp.edit().putInt("cache_max_mb", newMaxMb).apply()
                downloadCache?.release()
                downloadCache = null
                val cacheDir = File(context.cacheDir, "youtube_media_cache")
                val evictor = LeastRecentlyUsedCacheEvictor(newMaxMb.toLong() * 1024 * 1024L)
                val databaseProvider = StandaloneDatabaseProvider(context)
                downloadCache = SimpleCache(cacheDir, evictor, databaseProvider)
            } catch (e: Exception) {
                android.util.Log.e("Musiczui", "Fallo al reconfigurar SimpleCache", e)
            }
        }

        fun getCacheSizeBytes(context: Context? = null): Long {
            downloadCache?.let { return it.cacheSpace }
            if (context != null) {
                val cacheDir = File(context.cacheDir, "youtube_media_cache")
                if (cacheDir.exists()) {
                    return cacheDir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
                }
            }
            return 0L
        }

        fun clearCache() {
            try {
                downloadCache?.let { cache ->
                    val keys = cache.keys.toList()
                    for (key in keys) {
                        cache.removeResource(key)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("Musiczui", "Fallo al vaciar SimpleCache", e)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        } catch (_: Exception) {}

        rubberBandProcessor = RubberBandAudioProcessor()
        preAmpProcessor = PreAmpAudioProcessor()

        // 1. Búfer de salida ultra-amplio (1.5s a 4s) para evitar underruns por picos de CPU al abrir la cámara
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(1_500_000)
            .setMaxPcmBufferDurationUs(4_000_000)
            .setPcmBufferMultiplicationFactor(16)
            .build()

        // 2. RenderersFactory con cadena DSP (sin forzar Sonic interno para preservar la ruta directa y calidad de audio)
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    .setAudioProcessors(arrayOf(rubberBandProcessor!!, preAmpProcessor!!))
                    .build()
            }
        }

        // 3. Control de búfer para inicio rápido y estabilidad en segundo plano (30s mínimo, recuperación rápida de 1.5s)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                30_000,
                60_000,
                500,
                1_500
            )
            .build()

        // 4. Fuente HTTP y Caché de disco para YouTube
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)

        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(getCache(this))
            .setUpstreamDataSourceFactory(httpDataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val hybridDataSourceFactory = DefaultDataSource.Factory(this, cacheDataSourceFactory)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(hybridDataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        // Manejador de AudioFocus personalizado: no duckea ni corta la música al abrir la cámara
        var wasPlayingBeforeTransientLoss = false
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        val audioFocusChangeListener = android.media.AudioManager.OnAudioFocusChangeListener { focusChange ->
            when (focusChange) {
                android.media.AudioManager.AUDIOFOCUS_LOSS -> {
                    wasPlayingBeforeTransientLoss = false
                    player.pause()
                }
                android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    wasPlayingBeforeTransientLoss = player.isPlaying
                    player.pause()
                }
                android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    // Ignora duckeo de cámara o notificaciones breves para mantener reproducción fluida
                }
                android.media.AudioManager.AUDIOFOCUS_GAIN -> {
                    player.volume = 1f
                    if (wasPlayingBeforeTransientLoss) {
                        wasPlayingBeforeTransientLoss = false
                        player.play()
                    }
                }
            }
        }
        if (audioManager != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val focusRequest = android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build()
                audioManager.requestAudioFocus(focusRequest)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    audioFocusChangeListener,
                    android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.AUDIOFOCUS_GAIN
                )
            }
        }

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                initAudioEffects(audioSessionId)
            }
        })

        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
            initAudioEffects(player.audioSessionId)
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        releaseAudioEffects()
        mediaSession?.player?.release()
        mediaSession?.release()
        mediaSession = null
        rubberBandProcessor = null
        preAmpProcessor = null
        super.onDestroy()
    }
}