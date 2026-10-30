package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RubberBandAudioProcessor : BaseAudioProcessor() {

    private var handle: Long = 0L
    private var pitchSemiTones: Float = 0f
    private var tempo: Float = 1.0f
    private var reverbWet: Float = 0f
    private var formantPreserved: Boolean = false

    fun setPitchSemiTones(semiTones: Float) {
        if (pitchSemiTones != semiTones) {
            pitchSemiTones = semiTones
            if (handle != 0L) {
                RubberBandNative.setPitchSemiTones(handle, pitchSemiTones)
            }
        }
    }

    fun setTempo(newTempo: Float) {
        if (tempo != newTempo) {
            tempo = newTempo
            if (handle != 0L) {
                RubberBandNative.setTempo(handle, tempo)
            }
        }
    }

    fun setFormantPreserved(preserved: Boolean) {
        if (formantPreserved != preserved) {
            formantPreserved = preserved
            if (handle != 0L) {
                RubberBandNative.setFormantPreserved(handle, formantPreserved)
            }
        }
    }

    fun updateReverb(roomSize: Float, damp: Float, wet: Float) {
        reverbWet = wet
        RubberBandNative.setReverbParams(roomSize, damp, wet)
    }

    fun resetEffects() {
        pitchSemiTones = 0f
        tempo = 1.0f
        reverbWet = 0f
        formantPreserved = false

        if (handle != 0L) {
            RubberBandNative.setPitchSemiTones(handle, 0f)
            RubberBandNative.setTempo(handle, 1.0f)
            RubberBandNative.setFormantPreserved(handle, false)
            RubberBandNative.reset(handle)
        }
        RubberBandNative.setReverbParams(0.5f, 0.2f, 0f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

        if (handle != 0L) {
            RubberBandNative.deleteInstance(handle)
        }
        handle = RubberBandNative.createInstance(
            inputAudioFormat.sampleRate,
            inputAudioFormat.channelCount
        )
        RubberBandNative.setPitchSemiTones(handle, pitchSemiTones)
        RubberBandNative.setTempo(handle, tempo)
        RubberBandNative.setFormantPreserved(handle, formantPreserved)

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        if (tempo == 1.0f && pitchSemiTones == 0f && reverbWet <= 0.001f) {
            val bytes = inputBuffer.remaining()
            val outBuffer = replaceOutputBuffer(bytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()

            if (handle != 0L && RubberBandNative.available(handle) > 0) {
                RubberBandNative.reset(handle)
            }
            return
        }

        if (handle == 0L) return

        val channelCount = inputAudioFormat.channelCount
        val bytesToRead = inputBuffer.remaining()
        val numFrames = (bytesToRead / 2) / channelCount

        RubberBandNative.processDirect(
            handle,
            inputBuffer,
            inputBuffer.position(),
            numFrames
        )
        inputBuffer.position(inputBuffer.position() + bytesToRead)

        val availableFrames = RubberBandNative.available(handle)
        if (availableFrames > 512) {
            drainOutput(channelCount, availableFrames)
        }
    }

    override fun onQueueEndOfStream() {
        if (handle != 0L) {
            val availableFrames = RubberBandNative.available(handle)
            if (availableFrames > 0) {
                drainOutput(inputAudioFormat.channelCount, availableFrames)
            }
        }
    }

    private fun drainOutput(channelCount: Int, availableFrames: Int) {
        val bytesNeeded = availableFrames * channelCount * 2
        val outBuffer = replaceOutputBuffer(bytesNeeded)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val retrievedFrames = RubberBandNative.retrieveDirect(
            handle,
            outBuffer,
            availableFrames
        )

        if (retrievedFrames > 0) {
            outBuffer.position(0)
            outBuffer.limit(retrievedFrames * channelCount * 2)
        }
    }

    override fun onFlush() {
        if (handle != 0L) {
            RubberBandNative.reset(handle)
        }
    }

    override fun onReset() {
        if (handle != 0L) {
            RubberBandNative.deleteInstance(handle)
            handle = 0L
        }
    }
}