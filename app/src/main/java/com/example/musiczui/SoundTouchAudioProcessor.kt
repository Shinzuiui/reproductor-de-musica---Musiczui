package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SoundTouchAudioProcessor : BaseAudioProcessor() {

    private var soundTouchHandle: Long = 0L
    private var pitchSemiTones: Float = 0f
    private var tempo: Float = 1.0f

    fun setPitchSemiTones(semiTones: Float) {
        if (pitchSemiTones != semiTones) {
            pitchSemiTones = semiTones
            if (soundTouchHandle != 0L) {
                SoundTouchNative.setPitchSemiTones(soundTouchHandle, pitchSemiTones)
            }
        }
    }

    fun setTempo(newTempo: Float) {
        if (tempo != newTempo) {
            tempo = newTempo
            if (soundTouchHandle != 0L) {
                SoundTouchNative.setTempo(soundTouchHandle, tempo)
            }
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

        if (soundTouchHandle != 0L) {
            SoundTouchNative.deleteInstance(soundTouchHandle)
        }
        soundTouchHandle = SoundTouchNative.createInstance()
        SoundTouchNative.setSampleRate(soundTouchHandle, inputAudioFormat.sampleRate)
        SoundTouchNative.setChannels(soundTouchHandle, inputAudioFormat.channelCount)
        SoundTouchNative.setPitchSemiTones(soundTouchHandle, pitchSemiTones)
        SoundTouchNative.setTempo(soundTouchHandle, tempo)

        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (soundTouchHandle == 0L || !inputBuffer.hasRemaining()) return

        val channelCount = inputAudioFormat.channelCount
        val bytesToRead = inputBuffer.remaining()
        val numSamples = (bytesToRead / 2) / channelCount

        // Envío directo de puntero C++
        SoundTouchNative.putSamplesDirect(
            soundTouchHandle,
            inputBuffer,
            inputBuffer.position(),
            numSamples
        )
        inputBuffer.position(inputBuffer.position() + bytesToRead)

        drainOutput(channelCount)
    }

    private fun drainOutput(channelCount: Int) {
        val availableSamples = SoundTouchNative.numSamples(soundTouchHandle)
        if (availableSamples <= 0) return

        val bytesNeeded = availableSamples * channelCount * 2
        val outBuffer = replaceOutputBuffer(bytesNeeded)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        // Escritura directa al buffer de Media3
        val received = SoundTouchNative.receiveSamplesDirect(
            soundTouchHandle,
            outBuffer,
            availableSamples
        )

        if (received > 0) {
            outBuffer.position(0)
            outBuffer.limit(received * channelCount * 2)
        }
    }

    override fun onFlush() {
        if (soundTouchHandle != 0L) {
            SoundTouchNative.flush(soundTouchHandle)
            SoundTouchNative.clear(soundTouchHandle)
        }
    }

    override fun onReset() {
        if (soundTouchHandle != 0L) {
            SoundTouchNative.deleteInstance(soundTouchHandle)
            soundTouchHandle = 0L
        }
    }
}