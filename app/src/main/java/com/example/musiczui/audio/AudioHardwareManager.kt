package com.example.musiczui.audio

import android.content.Context
import android.media.AudioAttributes as SystemAudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.musiczui.model.AudioOutputRoute
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class AudioHardwareManager(
    private val context: Context,
    private val mainHandler: Handler
) {
    companion object {
        var equalizer: Equalizer? = null
            private set
        var bassBoost: BassBoost? = null
            private set

        private val _outputRouteFlow = MutableStateFlow(AudioOutputRoute.SPEAKER)
        val outputRouteFlow: StateFlow<AudioOutputRoute> = _outputRouteFlow.asStateFlow()

        @Volatile
        var crossfadeDurationSec: Int = 0
            internal set

        @Volatile
        var isAbLoopActiveProvider: () -> Boolean = { false }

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
    }

    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var audioFocusChangeListener: AudioManager.OnAudioFocusChangeListener? = null
    private var wasPlayingBeforeTransientLoss = false

    var hasAudioFocus: Boolean = false
        private set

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

            val now = SystemClock.elapsedRealtime()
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

    fun attachPlayer(player: ExoPlayer) {
        activePlayerRef = player
    }

    fun setupAudioFocus(player: ExoPlayer) {
        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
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

    fun requestAppAudioFocus() {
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

    fun abandonAppAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioFocusChangeListener?.let { am.abandonAudioFocus(it) }
        }
        hasAudioFocus = false
    }

    fun setupAudioRouteObserver() {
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

    fun refreshAudioOutputRoute(am: AudioManager) {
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

    fun onCrossfadeSecondsChanged(clamped: Int) {
        mainHandler.post {
            if (clamped == 0) {
                manualFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
                manualFadeOutRunnable = null
                isManualCrossfading = false
                isTrackEndFading = false
                fadeInDurationMs = 0L
                mainHandler.removeCallbacks(crossfadeTickRunnable)
                activePlayerRef?.volume = 1f
            } else if (activePlayerRef?.isPlaying == true) {
                mainHandler.removeCallbacks(crossfadeTickRunnable)
                mainHandler.post(crossfadeTickRunnable)
            }
        }
    }

    fun onPlaybackStateIdleOrEnded(player: ExoPlayer) {
        if (!isManualCrossfading) {
            isTrackEndFading = false
            fadeInDurationMs = 0L
            player.volume = 1f
        }
    }

    fun onIsPlayingChanged(player: ExoPlayer, isPlaying: Boolean) {
        if (!isPlaying) {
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
    }

    fun onMediaItemTransition(player: ExoPlayer, reason: Int) {
        if (crossfadeDurationSec > 0 && !isManualCrossfading &&
            (isTrackEndFading || reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        ) {
            isTrackEndFading = false
            fadeInStartMs = SystemClock.elapsedRealtime()
            fadeInDurationMs = (crossfadeDurationSec * 450L).coerceIn(450L, 1_800L)
            player.volume = 0.05f
            mainHandler.removeCallbacks(crossfadeTickRunnable)
            mainHandler.post(crossfadeTickRunnable)
        } else if (!isManualCrossfading) {
            isTrackEndFading = false
            fadeInDurationMs = 0L
            player.volume = 1f
        }
    }

    fun performManualCrossfadeSkip(isNext: Boolean, fallbackDirect: () -> Unit) {
        val player = activePlayerRef ?: run {
            fallbackDirect()
            return
        }
        manualFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
        isManualCrossfading = true
        isTrackEndFading = false
        val startVol = player.volume.coerceIn(0f, 1f)
        val fadeOutMs = 240L
        val startTime = SystemClock.elapsedRealtime()
        val runnable = object : Runnable {
            override fun run() {
                val p = activePlayerRef
                if (p == null) {
                    isManualCrossfading = false
                    manualFadeOutRunnable = null
                    return
                }
                val elapsed = (SystemClock.elapsedRealtime() - startTime).coerceAtLeast(0L)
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
                    fadeInStartMs = SystemClock.elapsedRealtime()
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

    fun release() {
        manualFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
        manualFadeOutRunnable = null
        mainHandler.removeCallbacks(crossfadeTickRunnable)
        audioDeviceCallback?.let { cb ->
            runCatching { audioManager?.unregisterAudioDeviceCallback(cb) }
        }
        audioDeviceCallback = null
        abandonAppAudioFocus()
        activePlayerRef = null
        releaseAudioEffects()
    }
}
