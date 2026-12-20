package com.example.musiczui

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

class PreAmpAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var gainDb: Float = 0.0f
        private set

    @Volatile
    private var gainFactor: Float = 1.0f

    @Volatile
    var normalizationEnabled: Boolean = true
        private set

    @Volatile
    private var sourceTrimDb: Float = 0.0f

    @Volatile
    private var currentNormDb: Float = 0.0f

    @Volatile
    var liveNormCorrectionDb: Float = 0.0f
        private set

    private var normRmsSq: Float = 0.025f // ~ -16 dBFS
    private var normMeasuredSamples: Long = 0L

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

    fun setNormalizationEnabled(enabled: Boolean) {
        if (normalizationEnabled != enabled) {
            normalizationEnabled = enabled
            if (!enabled) {
                liveNormCorrectionDb = 0.0f
            } else {
                liveNormCorrectionDb = currentNormDb
            }
        }
    }

    fun setSourceTrimDb(trimDb: Float) {
        sourceTrimDb = trimDb.coerceIn(-4.0f, 4.0f)
    }

    fun resetNormalizationForNewTrack(initialTrimDb: Float = sourceTrimDb) {
        sourceTrimDb = initialTrimDb.coerceIn(-4.0f, 4.0f)
        currentNormDb = sourceTrimDb
        liveNormCorrectionDb = if (normalizationEnabled) currentNormDb else 0.0f
        normRmsSq = 0.025f
        normMeasuredSamples = 0L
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
        // Conserva la corrección aprendida al hacer seek dentro de la misma pista
    }

    override fun onReset() {
        liveAudioLevel = 0.0f
        resetNormalizationForNewTrack(sourceTrimDb)
    }

    private fun updateNormalizationGain(
        bufferRmsSq: Float,
        bufferFrames: Int,
        sampleRate: Int,
        activeCount: Int
    ): Float {
        if (!normalizationEnabled) {
            liveNormCorrectionDb = 0.0f
            return 1.0f
        }
        val durationSec = (bufferFrames.toFloat() / sampleRate.coerceAtLeast(8000).toFloat())
            .coerceIn(0.002f, 0.25f)
        if (activeCount >= 8) {
            val isWarmup = normMeasuredSamples < (sampleRate.toLong() * 3L)
            val alpha = if (isWarmup) 0.14f else 0.025f
            normRmsSq = normRmsSq * (1f - alpha) + bufferRmsSq * alpha
            normMeasuredSamples += bufferFrames.toLong()

            val rms = sqrt(normRmsSq.coerceAtLeast(1e-7f))
            // Objetivo suave -16 dBFS (0.158) acotado en [-9 dB, +5 dB] para no inflar ruido ni aplastar dinámicas
            val targetRms = 0.158f
            val desiredDb = (20.0 * log10((targetRms / rms).toDouble())).toFloat()
                .coerceIn(-9.0f, 5.0f)

            val delta = desiredDb - currentNormDb
            val maxDownStep = (if (isWarmup) 4.0f else 1.8f) * durationSec
            val maxUpStep = (if (isWarmup) 2.5f else 0.9f) * durationSec
            currentNormDb += delta.coerceIn(-maxDownStep, maxUpStep)
            liveNormCorrectionDb = currentNormDb
        }
        return 10.0.pow(currentNormDb / 20.0).toFloat()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val remainingBytes = inputBuffer.remaining()

        // Zero-work transparent passthrough when screen/waveform isn't metering, gain is 0 dB and norm is off
        if (!meteringEnabled && gainDb == 0.0f && !normalizationEnabled) {
            val outBuffer = replaceOutputBuffer(remainingBytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val bytesPerSample = if (isFloat) 4 else 2
        val totalSamples = remainingBytes / bytesPerSample
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frames = totalSamples / channels
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)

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

        if (gainDb == 0.0f && !normalizationEnabled) {
            val outBuffer = replaceOutputBuffer(remainingBytes)
            outBuffer.put(inputBuffer)
            outBuffer.flip()
            return
        }

        val outBuffer = replaceOutputBuffer(remainingBytes)
        outBuffer.order(ByteOrder.LITTLE_ENDIAN)

        if (isFloat) {
            if (floatArray.size < totalSamples) {
                floatArray = FloatArray(totalSamples)
            }
            inputBuffer.asFloatBuffer().get(floatArray, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + remainingBytes)

            var normFactor = 1.0f
            if (normalizationEnabled && totalSamples > 0) {
                var sumSq = 0.0
                var activeCount = 0
                val gateSq = 0.008f * 0.008f // -42 dBFS
                var i = 0
                while (i < totalSamples) {
                    val raw = floatArray[i]
                    if (raw.isFinite()) {
                        val sq = raw * raw
                        if (sq >= gateSq) {
                            sumSq += sq
                            activeCount++
                        }
                    }
                    i += 4
                }
                val rmsSq = if (activeCount > 0) (sumSq / activeCount).toFloat() else 0f
                normFactor = updateNormalizationGain(rmsSq, frames, sampleRate, activeCount)
            }

            val totalFactor = gainFactor * normFactor
            if (totalFactor == 1.0f) {
                outBuffer.asFloatBuffer().put(floatArray, 0, totalSamples)
            } else {
                for (i in 0 until totalSamples) {
                    val raw = floatArray[i]
                    val safe = if (raw.isFinite()) raw * totalFactor else 0f
                    floatArray[i] = studioSoftLimit(safe, threshold = 0.90f)
                }
                outBuffer.asFloatBuffer().put(floatArray, 0, totalSamples)
            }
        } else {
            if (sampleArray.size < totalSamples) {
                sampleArray = ShortArray(totalSamples)
            }
            inputBuffer.asShortBuffer().get(sampleArray, 0, totalSamples)
            inputBuffer.position(inputBuffer.position() + remainingBytes)

            val invMax = 1.0f / 32768.0f
            var normFactor = 1.0f
            if (normalizationEnabled && totalSamples > 0) {
                var sumSq = 0.0
                var activeCount = 0
                val gateSq = 0.008f * 0.008f
                var i = 0
                while (i < totalSamples) {
                    val f = sampleArray[i] * invMax
                    val sq = f * f
                    if (sq >= gateSq) {
                        sumSq += sq
                        activeCount++
                    }
                    i += 4
                }
                val rmsSq = if (activeCount > 0) (sumSq / activeCount).toFloat() else 0f
                normFactor = updateNormalizationGain(rmsSq, frames, sampleRate, activeCount)
            }

            val totalFactor = gainFactor * normFactor
            if (totalFactor != 1.0f) {
                for (i in 0 until totalSamples) {
                    val sampleF = (sampleArray[i] * invMax) * totalFactor
                    val limited = studioSoftLimit(sampleF, threshold = 0.85f)
                    sampleArray[i] = (limited * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
                }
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
