package com.example.musiczui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultDataSource

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    companion object {
        var rubberBandProcessor: RubberBandAudioProcessor? = null
    }

    override fun onCreate() {
        super.onCreate()

        rubberBandProcessor = RubberBandAudioProcessor()

        // 1. Búfer de salida corto (factor 2): cambios de Pitch/Tempo/Reverb casi al instante
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setPcmBufferMultiplicationFactor(2)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    .setAudioProcessors(arrayOf(rubberBandProcessor!!))
                    .build()
            }
        }

        // 2. Arranque rápido para streaming de YouTube (suena al acumular solo 400ms)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000, // Búfer mínimo que mantiene en segundo plano (15s)
                50_000, // Búfer máximo a descargar por adelantado (50s)
                400,    // Empieza a sonar con solo 0.4s descargados (antes era 2.5s)
                1_000   // Si se corta el internet, reanuda con 1s
            )
            .build()

        // 1. Configuración HTTP para YouTube (User-Agent de escritorio y timeouts)
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)

        // 2. Envoltorio híbrido: Lee archivos locales (content://) y usa HTTP para YouTube
        val hybridDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(hybridDataSourceFactory)

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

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
        mediaSession?.player?.release()
        mediaSession?.release()
        mediaSession = null
        rubberBandProcessor = null
        super.onDestroy()
    }
}