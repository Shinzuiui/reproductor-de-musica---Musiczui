package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RubberBandAudioProcessor : BaseAudioProcessor() {

    private val nativeLock = Any()
    private var handle: Long = 0L
    private var configuredSampleRate: Int = 0
    private var configuredChannelCount: Int = 0

    @Volatile
    private var pitchSemiTones: Float = 0f
    @Volatile
    private var tempo: Float = 1.0f
    @Volatile
    private var reverbWet: Float = 0f
    @Volatile
    private var formantPreserved: Boolean = false
    @Volatile
    private var transientMode: Int = 1 // 0: Crisp (Beats), 1: Balanced (Mixed), 2: Smooth (Acoustic)

    private fun isEffectActive(): Boolean =
        tempo != 1.0f || pitchSemiTones != 0f || reverbWet > 0.001f

    private fun ensureNativeHandleLocked(): Long {
        if (handle == 0L && configuredSampleRate > 0 && configuredChannelCount > 0) {
            handle = RubberBandNative.createInstance(configuredSampleRate, configuredChannelCount)
            RubberBandNative.setPitchSemiTones(handle, pitchSemiTones)
            RubberBandNative.setTempo(handle, tempo)
            RubberBandNative.setFormantPreserved(handle, formantPreserved)
            RubberBandNative.setTransientsOption(handle, transientMode)
        }
        return handle
    }

    fun setPitchSemiTones(semiTones: Float) {
        synchronized(nativeLock) {
            if (pitchSemiTones != semiTones) {
                pitchSemiTones = semiTones
                if (handle != 0L) {
                    RubberBandNative.setPitchSemiTones(handle, pitchSemiTones)
                }
            }
        }
    }

    fun setTempo(newTempo: Float) {
        val clamped = newTempo.coerceIn(0.25f, 4.0f)
        synchronized(nativeLock) {
            if (tempo != clamped) {
                tempo = clamped
                if (handle != 0L) {
                    RubberBandNative.setTempo(handle, tempo)
                }
            }
        }
    }

    fun getMediaDurationUs(playoutDurationUs: Long): Long {
        if (playoutDurationUs <= 0L) return playoutDurationUs
        val currentTempo = tempo.coerceIn(0.25f, 4.0f)
        return Math.round(playoutDurationUs.toDouble() * currentTempo.toDouble())
    }

    fun setFormantPreserved(preserved: Boolean) {
        synchronized(nativeLock) {
            if (formantPreserved != preserved) {
                formantPreserved = preserved
                if (handle != 0L) {
                    RubberBandNative.setFormantPreserved(handle, formantPreserved)
                }
            }
        }
    }

    fun setTransientMode(mode: Int) {
        synchronized(nativeLock) {
            if (transientMode != mode) {
                transientMode = mode
                if (handle != 0L) {
                    RubberBandNative.setTransientsOption(handle, transientMode)
                }
            }
        }
    }

    fun updateReverb(roomSize: Float, damp: Float, wet: Float) {
        synchronized(nativeLock) {
            reverbWet = wet
            RubberBandNative.setReverbParams(roomSize, damp, wet)
        }
    }

    fun resetEffects() {
        synchronized(nativeLock) {
            pitchSemiTones = 0f
            tempo = 1.0f
            reverbWet = 0f
            formantPreserved = false
            transientMode = 1

            if (handle != 0L) {
                RubberBandNative.setPitchSemiTones(handle, 0f)
                RubberBandNative.setTempo(handle, 1.0f)
                RubberBandNative.setFormantPreserved(handle, false)
                RubberBandNative.setTransientsOption(handle, 1)
                RubberBandNative.reset(handle)
            }
            RubberBandNative.setReverbParams(0.5f, 0.2f, 0f)
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

        synchronized(nativeLock) {
            configuredSampleRate = inputAudioFormat.sampleRate
            configuredChannelCount = inputAudioFormat.channelCount
            if (handle != 0L) {
                RubberBandNative.deleteInstance(handle)
                handle = 0L
            }
            // Inicialización perezosa: solo reserva FFT R3 en memoria nativa si hay efectos activos
            if (isEffectActive()) {
                ensureNativeHandleLocked()
            }
        }

        // Salida 16-bit PCM estándar compatible con toda la cadena interna de Media3
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        // 1. Bypass ultra-rápido: Si no hay efectos de pitch/tempo/reverb, pasamos el bloque directo
        if (!isEffectActive()) {
            val bytes = inputBuffer.remaining()
            val outBuffer = replaceOutputBuffer(bytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()

            if (handle != 0L) {
                synchronized(nativeLock) {
                    if (handle != 0L && RubberBandNative.available(handle) > 0) {
                        RubberBandNative.reset(handle)
                    }
                }
            }
            return
        }

        synchronized(nativeLock) {
            val currentHandle = ensureNativeHandleLocked()
            if (currentHandle == 0L) return

            val channelCount = inputAudioFormat.channelCount
            val bytesToRead = inputBuffer.remaining()
            val numFrames = (bytesToRead / 2) / channelCount
            if (numFrames <= 0) return

            RubberBandNative.processDirect(
                currentHandle,
                inputBuffer,
                inputBuffer.position(),
                numFrames
            )
            inputBuffer.position(inputBuffer.position() + bytesToRead)

            val availableFrames = RubberBandNative.available(currentHandle)
            if (availableFrames > 0) {
                drainOutputLocked(currentHandle, channelCount, availableFrames)
            }
        }
    }

    override fun onQueueEndOfStream() {
        synchronized(nativeLock) {
            if (handle != 0L) {
                val availableFrames = RubberBandNative.available(handle)
                if (availableFrames > 0) {
                    drainOutputLocked(handle, inputAudioFormat.channelCount, availableFrames)
                }
            }
        }
    }

    private fun drainOutputLocked(currentHandle: Long, channelCount: Int, availableFrames: Int) {
        val bytesNeeded = availableFrames * channelCount * 2
        val outBuffer = replaceOutputBuffer(bytesNeeded)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val retrievedFrames = RubberBandNative.retrieveDirect(
            currentHandle,
            outBuffer,
            availableFrames
        )

        if (retrievedFrames > 0) {
            outBuffer.position(0)
            outBuffer.limit(retrievedFrames * channelCount * 2)
        } else {
            outBuffer.position(0)
            outBuffer.limit(0)
        }
    }

    override fun onFlush() {
        synchronized(nativeLock) {
            if (handle != 0L) {
                RubberBandNative.reset(handle)
            }
        }
    }

    override fun onReset() {
        synchronized(nativeLock) {
            if (handle != 0L) {
                RubberBandNative.deleteInstance(handle)
                handle = 0L
            }
            configuredSampleRate = 0
            configuredChannelCount = 0
        }
    }
}
