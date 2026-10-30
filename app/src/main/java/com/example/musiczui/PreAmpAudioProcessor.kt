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
    private var sampleArray = ShortArray(4096)

    fun setGain(db: Float) {
        if (gainDb != db) {
            gainDb = db.coerceIn(-10.0f, 10.0f)
            gainFactor = 10.0.pow(gainDb / 20.0).toFloat()
        }
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        // 1. Bypass ultra-rápido: si la ganancia es 0 dB, copia el bloque directo sin tocar muestras
        if (gainDb == 0.0f) {
            val bytes = inputBuffer.remaining()
            val outBuffer = replaceOutputBuffer(bytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val remainingBytes = inputBuffer.remaining()
        val totalSamples = remainingBytes / 2

        val outBuffer = replaceOutputBuffer(remainingBytes)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        // Redimensiona el búfer temporal solo si llega un bloque más grande
        if (sampleArray.size < totalSamples) {
            sampleArray = ShortArray(totalSamples)
        }

        // 2. Lee todo el bloque de audio a un array local de un golpe
        val shortBuffer = inputBuffer.asShortBuffer()
        shortBuffer.get(sampleArray, 0, totalSamples)
        inputBuffer.position(inputBuffer.position() + remainingBytes)

        val factor = gainFactor

        // 3. Multiplicación escalar optimizada en memoria contigua (sin sobrecarga JNI/ByteBuffer)
        for (i in 0 until totalSamples) {
            val amplified = (sampleArray[i] * factor).toInt()
            sampleArray[i] = when {
                amplified > 32767 -> 32767.toShort()
                amplified < -32768 -> (-32768).toShort()
                else -> amplified.toShort()
            }
        }

        // 4. Escribe el bloque completo de salida
        outBuffer.asShortBuffer().put(sampleArray, 0, totalSamples)
        outBuffer.position(0)
        outBuffer.limit(remainingBytes)
    }
}