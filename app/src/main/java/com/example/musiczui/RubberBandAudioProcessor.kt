package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow

class RubberBandAudioProcessor : BaseAudioProcessor() {

    private val nativeLock = Any()
    private var handle: Long = 0L
    private var configuredSampleRate: Int = 0
    private var configuredChannelCount: Int = 0
    private var configuredInputEncoding: Int = C.ENCODING_PCM_16BIT

    @Volatile
    private var pitchSemiTones: Float = 0f
    @Volatile
    private var tempo: Float = 1.0f
    @Volatile
    private var vinylLinked: Boolean = false
    @Volatile
    private var reverbRoomSize: Float = 0.55f
    @Volatile
    private var reverbDamp: Float = 0.25f
    @Volatile
    private var reverbWet: Float = 0f
    @Volatile
    private var reverbLowCutHz: Float = 150f
    @Volatile
    private var reverbHighCutHz: Float = 6500f
    @Volatile
    private var reverbPreDelayMs: Float = 18f
    @Volatile
    private var reverbWidth: Float = 0.85f
    @Volatile
    private var spatialMode: Int = 0
    @Volatile
    private var spatialIntensity: Float = 0.65f
    @Volatile
    private var formantPreserved: Boolean = false
    @Volatile
    private var transientMode: Int = 1 // 0: Crisp (Short Window), 1: Balance, 2: Smooth

    // 0: Bypass / Reverb / Spatial only, 1: Pure Sinc Vinyl Mode, 2: RubberBand R3 Stretcher
    private var activeMode: Int = 0
    private var directInputScratch: ByteBuffer? = null

    private fun isStretcherActive(): Boolean =
        abs(tempo - 1.0f) > 0.0005f || abs(pitchSemiTones) > 0.0005f

    // Pure sinc resampling cannot decouple formants from pitch, so route through R3 when Voz Natural is on
    private fun isVinylDirectActive(): Boolean =
        vinylLinked && !formantPreserved && isStretcherActive() &&
            abs(2.0.pow(pitchSemiTones.toDouble() / 12.0) - tempo.toDouble()) < 0.02

    private fun ensureDirectInput(inputBuffer: ByteBuffer): Pair<ByteBuffer, Int> {
        if (inputBuffer.isDirect) {
            return inputBuffer to inputBuffer.position()
        }
        val remaining = inputBuffer.remaining()
        var scratch = directInputScratch
        if (scratch == null || scratch.capacity() < remaining) {
            scratch = ByteBuffer.allocateDirect(remaining).order(ByteOrder.LITTLE_ENDIAN)
            directInputScratch = scratch
        }
        scratch.clear()
        scratch.put(inputBuffer.duplicate())
        scratch.flip()
        return scratch to 0
    }

    private fun ensureNativeHandleLocked(): Long {
        if (handle == 0L && configuredSampleRate > 0 && configuredChannelCount > 0) {
            handle = RubberBandNative.createInstance(configuredSampleRate, configuredChannelCount)
            RubberBandNative.setPitchSemiTones(handle, pitchSemiTones)
            RubberBandNative.setTempo(handle, tempo)
            RubberBandNative.setFormantPreserved(handle, formantPreserved)
            RubberBandNative.setTransientsOption(handle, transientMode)
            RubberBandNative.setReverbAdvancedParams(
                handle,
                reverbRoomSize,
                reverbDamp,
                reverbWet,
                reverbLowCutHz,
                reverbHighCutHz,
                reverbPreDelayMs,
                reverbWidth
            )
            RubberBandNative.setSpatialParams(handle, spatialMode, spatialIntensity)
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

    fun setVinylLinked(linked: Boolean) {
        synchronized(nativeLock) {
            vinylLinked = linked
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
        updateReverbAdvanced(
            roomSize = roomSize,
            damp = damp,
            wet = wet,
            lowCutHz = reverbLowCutHz,
            highCutHz = reverbHighCutHz,
            preDelayMs = reverbPreDelayMs,
            width = reverbWidth
        )
    }

    fun updateReverbAdvanced(
        roomSize: Float,
        damp: Float,
        wet: Float,
        lowCutHz: Float,
        highCutHz: Float,
        preDelayMs: Float,
        width: Float = 0.85f
    ) {
        synchronized(nativeLock) {
            reverbRoomSize = roomSize.coerceIn(0.0f, 0.95f)
            reverbDamp = damp.coerceIn(0.0f, 1.0f)
            reverbWet = wet.coerceIn(0.0f, 1.0f)
            reverbLowCutHz = lowCutHz.coerceIn(20f, 500f)
            reverbHighCutHz = highCutHz.coerceIn(1500f, 16000f)
            reverbPreDelayMs = preDelayMs.coerceIn(0f, 80f)
            reverbWidth = width.coerceIn(0f, 1f)
            if (handle != 0L) {
                RubberBandNative.setReverbAdvancedParams(
                    handle,
                    reverbRoomSize,
                    reverbDamp,
                    reverbWet,
                    reverbLowCutHz,
                    reverbHighCutHz,
                    reverbPreDelayMs,
                    reverbWidth
                )
            }
        }
    }

    fun updateSpatial3D(mode: Int, intensity: Float) {
        synchronized(nativeLock) {
            spatialMode = mode.coerceIn(0, 4)
            spatialIntensity = intensity.coerceIn(0f, 1f)
            if (handle != 0L) {
                RubberBandNative.setSpatialParams(handle, spatialMode, spatialIntensity)
            }
        }
    }

    fun resetEffects() {
        synchronized(nativeLock) {
            pitchSemiTones = 0f
            tempo = 1.0f
            vinylLinked = false
            reverbRoomSize = 0.55f
            reverbDamp = 0.25f
            reverbWet = 0f
            reverbLowCutHz = 150f
            reverbHighCutHz = 6500f
            reverbPreDelayMs = 18f
            reverbWidth = 0.85f
            spatialMode = 0
            spatialIntensity = 0.65f
            formantPreserved = false
            transientMode = 1
            activeMode = 0

            if (handle != 0L) {
                RubberBandNative.setPitchSemiTones(handle, 0f)
                RubberBandNative.setTempo(handle, 1.0f)
                RubberBandNative.setFormantPreserved(handle, false)
                RubberBandNative.setTransientsOption(handle, 1)
                RubberBandNative.setReverbAdvancedParams(
                    handle,
                    reverbRoomSize,
                    reverbDamp,
                    0f,
                    reverbLowCutHz,
                    reverbHighCutHz,
                    reverbPreDelayMs,
                    reverbWidth
                )
                RubberBandNative.setSpatialParams(handle, 0, spatialIntensity)
                RubberBandNative.reset(handle)
            }
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

        synchronized(nativeLock) {
            configuredSampleRate = inputAudioFormat.sampleRate
            configuredChannelCount = inputAudioFormat.channelCount
            configuredInputEncoding = inputAudioFormat.encoding
            if (handle != 0L) {
                RubberBandNative.deleteInstance(handle)
                handle = 0L
            }
            activeMode = 0
            ensureNativeHandleLocked()
        }

        // End-to-end 32-bit PCM Float audiophile output
        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount,
            C.ENCODING_PCM_FLOAT
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        synchronized(nativeLock) {
            val currentHandle = ensureNativeHandleLocked()
            if (currentHandle == 0L) return

            val channelCount = inputAudioFormat.channelCount
            val inputIsFloat = configuredInputEncoding == C.ENCODING_PCM_FLOAT
            val inBytesPerSample = if (inputIsFloat) 4 else 2
            val outBytesPerSample = 4 // PCM Float32 output
            val bytesToRead = inputBuffer.remaining()
            val numFrames = bytesToRead / (channelCount * inBytesPerSample)
            if (numFrames <= 0) return

            val inFrameBytes = numFrames * channelCount * inBytesPerSample
            val (srcBuffer, srcPosition) = ensureDirectInput(inputBuffer)

            if (!isStretcherActive()) {
                if (activeMode != 0) {
                    RubberBandNative.transitionToBypass(currentHandle)
                    activeMode = 0
                }
                val outBytes = numFrames * channelCount * outBytesPerSample
                val outBuffer = replaceOutputBuffer(outBytes)
                outBuffer.order(ByteOrder.LITTLE_ENDIAN)
                RubberBandNative.processBypassOrEffectsToFloat(
                    currentHandle,
                    srcBuffer,
                    srcPosition,
                    inputIsFloat,
                    outBuffer,
                    numFrames
                )
                inputBuffer.position(inputBuffer.position() + inFrameBytes)
                outBuffer.position(0)
                outBuffer.limit(outBytes)
                return
            }

            if (isVinylDirectActive()) {
                if (activeMode == 2) {
                    RubberBandNative.transitionToBypass(currentHandle)
                }
                activeMode = 1
                val maxOutFrames = ceil(numFrames.toDouble() / tempo.coerceIn(0.25f, 4.0f).toDouble()).toInt() + 256
                val outBuffer = replaceOutputBuffer(maxOutFrames * channelCount * outBytesPerSample)
                outBuffer.order(ByteOrder.LITTLE_ENDIAN)
                val writtenFrames = RubberBandNative.processVinylToFloat(
                    currentHandle,
                    srcBuffer,
                    srcPosition,
                    inputIsFloat,
                    outBuffer,
                    maxOutFrames,
                    numFrames
                )
                inputBuffer.position(inputBuffer.position() + inFrameBytes)
                outBuffer.position(0)
                outBuffer.limit((writtenFrames.coerceAtLeast(0)) * channelCount * outBytesPerSample)
                return
            }

            if (activeMode == 1) {
                RubberBandNative.transitionToBypass(currentHandle)
            }
            activeMode = 2
            RubberBandNative.processStretcherInput(
                currentHandle,
                srcBuffer,
                srcPosition,
                inputIsFloat,
                numFrames
            )
            inputBuffer.position(inputBuffer.position() + inFrameBytes)

            val availableFrames = RubberBandNative.available(currentHandle)
            if (availableFrames > 0) {
                drainOutputLocked(currentHandle, channelCount, availableFrames)
            }
        }
    }

    override fun onQueueEndOfStream() {
        synchronized(nativeLock) {
            if (handle != 0L) {
                if (activeMode == 2) {
                    RubberBandNative.finishStream(handle)
                    val availableFrames = RubberBandNative.available(handle)
                    if (availableFrames > 0) {
                        drainOutputLocked(handle, inputAudioFormat.channelCount, availableFrames)
                    }
                } else if (activeMode == 1) {
                    RubberBandNative.transitionToBypass(handle)
                }
                activeMode = 0
            }
        }
    }

    private fun drainOutputLocked(currentHandle: Long, channelCount: Int, availableFrames: Int) {
        val bytesNeeded = availableFrames * channelCount * 4
        val outBuffer = replaceOutputBuffer(bytesNeeded)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val retrievedFrames = RubberBandNative.retrieveDirectFloat(
            currentHandle,
            outBuffer,
            availableFrames
        )

        if (retrievedFrames > 0) {
            outBuffer.position(0)
            outBuffer.limit(retrievedFrames * channelCount * 4)
        } else {
            outBuffer.position(0)
            outBuffer.limit(0)
        }
    }

    override fun onFlush() {
        synchronized(nativeLock) {
            activeMode = 0
            if (handle != 0L) {
                RubberBandNative.reset(handle)
            }
        }
    }

    override fun onReset() {
        synchronized(nativeLock) {
            activeMode = 0
            if (handle != 0L) {
                RubberBandNative.deleteInstance(handle)
                handle = 0L
            }
            configuredSampleRate = 0
            configuredChannelCount = 0
            configuredInputEncoding = C.ENCODING_PCM_16BIT
            directInputScratch = null
        }
    }
}
