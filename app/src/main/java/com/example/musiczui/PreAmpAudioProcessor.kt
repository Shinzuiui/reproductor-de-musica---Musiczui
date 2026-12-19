package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow

class PreAmpAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var gainDb: Float = 0.0f
        private set

    @Volatile
    private var gainFactor: Float = 1.0f

    @Volatile
    var meteringEnabled: Boolean = false

    private var sampleArray = ShortArray(4096)
    private var floatArray = FloatArray(4096)

    @Volatile
    var liveAudioLevel: Float = 0.0f
        private set

    fun setGain(db: Float) {
        val clamped = db.coerceIn(-10.0f, 10.0f)
        if (gainDb != clamped) {
            gainDb = clamped
            gainFactor = 10.0.pow(clamped / 20.0).toFloat()
        }
    }

    fun resetLevel() {
        liveAudioLevel = 0.0f
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        liveAudioLevel = 0.0f
    }

    override fun onReset() {
        liveAudioLevel = 0.0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val remainingBytes = inputBuffer.remaining()

        // Zero-work transparent passthrough when screen/waveform isn't metering and gain is 0 dB
        if (!meteringEnabled && gainDb == 0.0f) {
            val outBuffer = replaceOutputBuffer(remainingBytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val bytesPerSample = if (isFloat) 4 else 2
        val totalSamples = remainingBytes / bytesPerSample

        if (meteringEnabled && totalSamples > 0) {
            val startPos = inputBuffer.position()
            val stride = (totalSamples / 16).coerceAtLeast(1)
            var peak = 0f
            var idx = 0
            while (idx < totalSamples) {
                val byteIndex = startPos + idx * bytesPerSample
                if (byteIndex + bytesPerSample <= inputBuffer.limit()) {
                    val sample = if (isFloat) {
                        val f = inputBuffer.getFloat(byteIndex)
                        if (f.isFinite()) abs(f) else 0f
                    } else {
                        abs(inputBuffer.getShort(byteIndex).toInt()) / 32768.0f
                    }
                    if (sample > peak) peak = sample
                }
                idx += stride
            }
            val boosted = (peak * 1.45f).coerceIn(0f, 1f)
            val prev = liveAudioLevel
            liveAudioLevel = if (boosted >= prev) {
                prev * 0.45f + boosted * 0.55f
            } else {
                prev * 0.80f + boosted * 0.20f
            }
        }

        if (gainDb == 0.0f) {
            val outBuffer = replaceOutputBuffer(remainingBytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        val outBuffer = replaceOutputBuffer(remainingBytes)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val factor = gainFactor

        if (isFloat) {
            if (floatArray.size < totalSamples) {
                floatArray = FloatArray(totalSamples)
            }
            inputBuffer.asFloatBuffer().get(floatArray, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + remainingBytes)

            for (i in 0 until totalSamples) {
                val raw = floatArray[i]
                val safe = if (raw.isFinite()) raw * factor else 0f
                floatArray[i] = studioSoftLimit(safe, threshold = 0.90f)
            }
            outBuffer.asFloatBuffer().put(floatArray, 0, totalSamples)
        } else {
            if (sampleArray.size < totalSamples) {
                sampleArray = ShortArray(totalSamples)
            }
            inputBuffer.asShortBuffer().get(sampleArray, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + remainingBytes)

            val invMax = 1.0f / 32768.0f
            for (i in 0 until totalSamples) {
                val sampleF = (sampleArray[i] * invMax) * factor
                val limited = studioSoftLimit(sampleF, threshold = 0.85f)
                sampleArray[i] = (limited * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
            }
            outBuffer.asShortBuffer().put(sampleArray, 0, totalSamples)
        }

        outBuffer.position(0)
        outBuffer.limit(remainingBytes)
    }

    private fun studioSoftLimit(x: Float, threshold: Float): Float {
        val margin = 1.0f - threshold
        return when {
            x > threshold -> {
                val diff = x - threshold
                threshold + margin * (diff / (margin + diff))
            }
            x < -threshold -> {
                val diff = -x - threshold
                -(threshold + margin * (diff / (margin + diff)))
            }
            else -> x
        }
    }
}
