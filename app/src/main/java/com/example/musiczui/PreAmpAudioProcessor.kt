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
    private var sampleArray = ShortArray(4096)

    @Volatile
    var liveAudioLevel: Float = 0.0f
        private set

    fun setGain(db: Float) {
        if (gainDb != db) {
            gainDb = db.coerceIn(-10.0f, 10.0f)
            gainFactor = 10.0.pow(gainDb / 20.0).toFloat()
        }
    }

    fun resetLevel() {
        liveAudioLevel = 0.0f
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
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

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val remainingBytes = inputBuffer.remaining()
        val totalSamples = remainingBytes / 2

        // Muestreo rápido lock-free para animar el visualizador de onda sin perturbar el audio ni asignar memoria
        if (totalSamples > 0) {
            val startPos = inputBuffer.position()
            val stride = (totalSamples / 16).coerceAtLeast(1)
            var peak = 0f
            var idx = 0
            while (idx < totalSamples) {
                val byteIndex = startPos + idx * 2
                if (byteIndex + 1 < inputBuffer.limit()) {
                    val sample = abs(inputBuffer.getShort(byteIndex).toInt()) / 32768.0f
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

        // 1. Bypass transparente: si la ganancia es 0 dB, copia el bloque sin tocar muestras
        if (gainDb == 0.0f) {
            val outBuffer = replaceOutputBuffer(remainingBytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        val outBuffer = replaceOutputBuffer(remainingBytes)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        if (sampleArray.size < totalSamples) {
            sampleArray = ShortArray(totalSamples)
        }

        val shortBuffer = inputBuffer.asShortBuffer()
        shortBuffer.get(sampleArray, 0, totalSamples)
        inputBuffer.position(inputBuffer.position() + remainingBytes)

        val factor = gainFactor
        val invMax = 1.0f / 32768.0f

        // Multiplicación en coma flotante con limitador de estudio analógico anti-clipping
        for (i in 0 until totalSamples) {
            val sampleF = (sampleArray[i] * invMax) * factor
            val limited = studioSoftLimit(sampleF)
            sampleArray[i] = (limited * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
        }

        outBuffer.asShortBuffer().put(sampleArray, 0, totalSamples)
        outBuffer.position(0)
        outBuffer.limit(remainingBytes)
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
