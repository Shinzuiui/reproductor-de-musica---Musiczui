package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

class PreAmpAudioProcessor : BaseAudioProcessor() {

    var gainDb: Float = 0.0f
        private set

    private var gainFactor: Float = 1.0f
    private var shortSampleArray = ShortArray(4096)
    private var floatSampleArray = FloatArray(4096)

    fun setGain(db: Float) {
        if (gainDb != db) {
            gainDb = db.coerceIn(-10.0f, 10.0f)
            gainFactor = 10.0.pow(gainDb / 20.0).toFloat()
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        // 1. Bypass transparente: si la ganancia es 0 dB, copia el bloque sin tocar muestras
        if (gainDb == 0.0f) {
            val bytes = inputBuffer.remaining()
            val outBuffer = replaceOutputBuffer(bytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val remainingBytes = inputBuffer.remaining()
        val encoding = inputAudioFormat.encoding

        val outBuffer = replaceOutputBuffer(remainingBytes)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val factor = gainFactor

        if (encoding == C.ENCODING_PCM_FLOAT) {
            val totalSamples = remainingBytes / 4
            if (floatSampleArray.size < totalSamples) {
                floatSampleArray = FloatArray(totalSamples)
            }
            val floatBuffer = inputBuffer.asFloatBuffer()
            floatBuffer.get(floatSampleArray, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + remainingBytes)

            // Multiplicación en coma flotante nativa de 32-bit con limitador analógico suave
            for (i in 0 until totalSamples) {
                val amplified = floatSampleArray[i] * factor
                floatSampleArray[i] = studioSoftLimit(amplified)
            }

            outBuffer.asFloatBuffer().put(floatSampleArray, 0, totalSamples)
            outBuffer.position(0)
            outBuffer.limit(remainingBytes)
        } else {
            // Fallback para PCM 16-bit
            val totalSamples = remainingBytes / 2
            if (shortSampleArray.size < totalSamples) {
                shortSampleArray = ShortArray(totalSamples)
            }
            val shortBuffer = inputBuffer.asShortBuffer()
            shortBuffer.get(shortSampleArray, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + remainingBytes)

            val invMax = 1.0f / 32768.0f
            for (i in 0 until totalSamples) {
                val sampleF = (shortSampleArray[i] * invMax) * factor
                val limited = studioSoftLimit(sampleF)
                shortSampleArray[i] = (limited * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
            }

            outBuffer.asShortBuffer().put(shortSampleArray, 0, totalSamples)
            outBuffer.position(0)
            outBuffer.limit(remainingBytes)
        }
    }

    /**
     * Limitador suave de estudio (Soft-Knee Studio Limiter):
     * - Para |x| <= 0.85 (-1.4 dBFS): 100% bit-perfect y transparente (cero alteración armónica).
     * - Para |x| > 0.85: Saturación suave de rodilla analógica asintótica (nunca pasa de 1.0f / 0 dBFS).
     */
    private fun studioSoftLimit(x: Float): Float {
        val threshold = 0.85f
        val margin = 0.15f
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
