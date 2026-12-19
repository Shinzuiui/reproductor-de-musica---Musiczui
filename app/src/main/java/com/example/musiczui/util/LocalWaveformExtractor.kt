package com.example.musiczui.util

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

const val WAVEFORM_BAR_COUNT = 600

/**
 * Moldea la envolvente cruda (peak + rms) con percentil 99 y curva exponencial
 * para que las partes suaves queden bajas y los drops/golpes resalten como en SoundCloud.
 */
fun shapeWaveformPeaks(rawBuckets: FloatArray): FloatArray {
    val n = rawBuckets.size
    if (n == 0) return rawBuckets
    val sorted = rawBuckets.clone().apply { sort() }
    val p99Idx = ((n - 1) * 0.99f).toInt().coerceIn(0, n - 1)
    val refPeak = sorted[p99Idx].coerceAtLeast(sorted.last().coerceAtLeast(1e-4f))

    return FloatArray(n) { idx ->
        val norm = (rawBuckets[idx] / refPeak).coerceIn(0f, 1f)
        val contrasted = norm.toDouble().pow(1.42).toFloat()
        (contrasted * 0.94f + 0.06f).coerceIn(0.06f, 1.0f)
    }
}

/**
 * Decodifica el archivo local de audio con MediaExtractor + MediaCodec en segundo plano
 * para obtener la forma de onda real (600 barras), guardándola en caché persistente.
 */
object LocalWaveformExtractor {
    private val memoryCache = ConcurrentHashMap<Long, FloatArray>()

    fun getCachedInMemory(songId: Long, barCount: Int = WAVEFORM_BAR_COUNT): FloatArray? =
        memoryCache[songId]?.takeIf { it.size == barCount }

    private fun cacheFile(context: Context, songId: Long, barCount: Int): File {
        val dir = File(context.noBackupFilesDir, "waveforms")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "local_${songId}_$barCount.bin")
    }

    private fun readCachedFromDisk(file: File, barCount: Int): FloatArray? {
        if (!file.exists() || file.length() != (barCount * 4L)) return null
        return runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { dis ->
                FloatArray(barCount) { dis.readFloat() }
            }
        }.getOrNull()
    }

    private fun writeCacheToDisk(file: File, peaks: FloatArray) {
        runCatching {
            DataOutputStream(BufferedOutputStream(FileOutputStream(file))).use { dos ->
                for (v in peaks) dos.writeFloat(v)
            }
        }
    }

    suspend fun extractWaveform(
        context: Context,
        songId: Long,
        uri: Uri,
        barCount: Int = WAVEFORM_BAR_COUNT
    ): FloatArray? = withContext(Dispatchers.IO) {
        val scheme = uri.scheme?.lowercase() ?: ""
        if (scheme != "content" && scheme != "file") return@withContext null

        memoryCache[songId]?.takeIf { it.size == barCount }?.let { return@withContext it }

        val diskFile = cacheFile(context.applicationContext, songId, barCount)
        readCachedFromDisk(diskFile, barCount)?.let { cached ->
            memoryCache[songId] = cached
            return@withContext cached
        }

        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            extractor = MediaExtractor()
            extractor.setDataSource(context.applicationContext, uri, null)

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) return@withContext null

            val durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            if (durationUs <= 0L) return@withContext null

            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return@withContext null
            extractor.selectTrack(audioTrackIndex)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val bucketPeak = FloatArray(barCount)
            val bucketSumSq = DoubleArray(barCount)
            val bucketCount = IntArray(barCount)

            var channelCount = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                1
            }
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            // Para mezclas largas (>12 min) muestrea más rápido sin perder precisión visual
            val strideSamples = when {
                durationUs > 20L * 60L * 1_000_000L -> 4
                durationUs > 10L * 60L * 1_000_000L -> 2
                else -> 1
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val timeoutUs = 10_000L
            var hasSamples = false

            while (!outputDone && currentCoroutineContext().isActive) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val readSize = extractor.readSampleData(inBuf, 0)
                            if (readSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(
                                    inIdx,
                                    0,
                                    readSize,
                                    extractor.sampleTime.coerceAtLeast(0L),
                                    0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, timeoutUs)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                        ) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val bucket = ((info.presentationTimeUs.coerceAtLeast(0L) * barCount) / durationUs)
                                .toInt()
                                .coerceIn(0, barCount - 1)
                            var localPeak = bucketPeak[bucket]
                            var localSumSq = bucketSumSq[bucket]
                            var localCount = bucketCount[bucket]

                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)

                            if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val fb = outBuf.asFloatBuffer()
                                val step = (channelCount * strideSamples).coerceAtLeast(1)
                                var i = 0
                                val rem = fb.remaining()
                                while (i < rem) {
                                    val s = abs(fb.get(i)).coerceIn(0f, 1f)
                                    if (s > localPeak) localPeak = s
                                    localSumSq += (s * s).toDouble()
                                    localCount++
                                    i += step
                                }
                            } else {
                                val sb = outBuf.asShortBuffer()
                                val step = (channelCount * strideSamples).coerceAtLeast(1)
                                var i = 0
                                val rem = sb.remaining()
                                while (i < rem) {
                                    val s = (abs(sb.get(i).toInt()) / 32768f).coerceIn(0f, 1f)
                                    if (s > localPeak) localPeak = s
                                    localSumSq += (s * s).toDouble()
                                    localCount++
                                    i += step
                                }
                            }

                            bucketPeak[bucket] = localPeak
                            bucketSumSq[bucket] = localSumSq
                            bucketCount[bucket] = localCount
                            hasSamples = true
                        }

                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (!currentCoroutineContext().isActive || !hasSamples) return@withContext null

            val raw = FloatArray(barCount) { b ->
                val cnt = bucketCount[b]
                if (cnt > 0) {
                    val rms = sqrt(bucketSumSq[b] / cnt).toFloat()
                    bucketPeak[b] * 0.88f + rms * 0.12f
                } else {
                    0f
                }
            }

            // Relleno mínimo en huecos vacíos entre frames de archivos muy cortos
            for (b in 1 until barCount - 1) {
                if (raw[b] <= 0f && raw[b - 1] > 0f && raw[b + 1] > 0f) {
                    raw[b] = (raw[b - 1] + raw[b + 1]) * 0.5f
                }
            }

            val shaped = shapeWaveformPeaks(raw)
            if (memoryCache.size >= 16) {
                memoryCache.keys().nextElement()?.let { memoryCache.remove(it) }
            }
            memoryCache[songId] = shaped
            writeCacheToDisk(diskFile, shaped)
            shaped
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor?.release() }
        }
    }
}
