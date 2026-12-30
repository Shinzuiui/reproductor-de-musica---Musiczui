package com.example.musiczui.soundcloud

import com.example.musiczui.data.NetworkClient
import com.example.musiczui.util.BoundedLruCache
import com.example.musiczui.util.WAVEFORM_BAR_COUNT
import com.example.musiczui.util.shapeWaveformPeaks
import java.io.IOException
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

internal object SoundCloudStreamResolver {
    private data class CachedStream(val url: String, val expiresAtMs: Long)

    private val trackIdByUrl = BoundedLruCache<String, Long>(500)
    private val userIdByUrl = BoundedLruCache<String, Long>(300)
    private val waveformUrlByKey = BoundedLruCache<String, String>(500)
    private val waveformPeaksByKey = BoundedLruCache<String, FloatArray>(150)
    private val streamCacheByKey = BoundedLruCache<String, CachedStream>(200)

    fun rememberTrackMetadata(track: JSONObject) {
        val id = track.optLong("id", 0L)
        val permalink = track.optNonNullString("permalink_url")
        if (id > 0L && permalink != null) {
            trackIdByUrl[permalink] = id
            val key = NetworkClient.buildCacheKey(permalink)
            val wfUrl = track.optNonNullString("waveform_url")
            if (key != null && wfUrl != null) {
                waveformUrlByKey[key] = wfUrl
            }
        }
        val user = track.optJSONObject("user")
        val uid = user?.optLong("id", 0L) ?: 0L
        val uPermalink = user?.optNonNullString("permalink_url")
        if (uid > 0L && uPermalink != null) {
            userIdByUrl[uPermalink] = uid
        }
    }

    fun rememberUserId(permalink: String, uid: Long) {
        if (uid > 0L && permalink.isNotBlank()) {
            userIdByUrl[permalink] = uid
        }
    }

    @Throws(IOException::class)
    fun resolveTrackObjectByUrl(trackUrl: String): JSONObject {
        val knownId = trackIdByUrl[trackUrl]
        val obj = if (knownId != null && knownId > 0L) {
            SoundCloudApiClient.apiGetJson("/tracks/$knownId")
        } else {
            SoundCloudApiClient.apiGetJson("/resolve", mapOf("url" to trackUrl))
        }
        rememberTrackMetadata(obj)
        return obj
    }

    @Throws(IOException::class)
    fun resolveUserId(artistName: String, artistUrl: String?): Pair<Long, String>? {
        if (!artistUrl.isNullOrBlank()) {
            userIdByUrl[artistUrl]?.let { return it to artistName }
            runCatching {
                val resolved = SoundCloudApiClient.apiGetJson("/resolve", mapOf("url" to artistUrl))
                val uid = resolved.optLong("id", 0L)
                if (uid > 0L) {
                    val uname = resolved.optString("username", artistName).ifBlank { artistName }
                    userIdByUrl[artistUrl] = uid
                    return uid to uname
                }
            }
        }
        val searchObj = SoundCloudApiClient.apiGetJson("/search/users", mapOf("q" to artistName, "limit" to "10"))
        val coll = searchObj.optJSONArray("collection") ?: return null
        val best = SoundCloudRanking.pickBestArtistObject(coll, artistName) ?: return null
        val uid = best.optLong("id", 0L)
        if (uid <= 0L) return null
        val uname = best.optString("username", artistName).ifBlank { artistName }
        best.optNonNullString("permalink_url")?.let {
            userIdByUrl[it] = uid
        }
        return uid to uname
    }

    @Throws(IOException::class)
    fun resolveTranscodingUrl(track: JSONObject): String {
        val policy = track.optString("policy", "ALLOW").uppercase()
        if (policy == "SNIP") {
            throw IOException("Solo para SoundCloud Go+ (preview de 30 s)")
        }
        if (policy == "BLOCK") {
            throw IOException("No disponible en tu región")
        }
        val best = SoundCloudParsers.pickBestTranscoding(track)
            ?: throw IOException("Audio protegido por DRM o solo SoundCloud Go+")
        val trUrl = best.optString("url", "")
        val auth = track.optString("track_authorization", "")
        val params = if (auth.isNotBlank()) mapOf("track_authorization" to auth) else emptyMap()
        val resp = SoundCloudApiClient.apiGetJson(trUrl, params)
        val mediaUrl = resp.optString("url", "")
        if (mediaUrl.isBlank()) {
            throw IOException("No se encontró stream de audio en SoundCloud")
        }
        return mediaUrl
    }

    fun cacheResolvedStream(key: String, mediaUrl: String, ttlMs: Long = 10L * 60L * 1000L) {
        streamCacheByKey[key] = CachedStream(mediaUrl, System.currentTimeMillis() + ttlMs)
    }

    @Throws(IOException::class)
    fun resolveAudioStreamUrlSync(trackUrl: String): String {
        val key = NetworkClient.buildCacheKey(trackUrl)
        val now = System.currentTimeMillis()
        if (key != null) {
            val cached = streamCacheByKey[key]
            if (cached != null && cached.expiresAtMs > now + 60_000L) {
                return cached.url
            }
        }
        val trackObj = resolveTrackObjectByUrl(trackUrl)
        val mediaUrl = resolveTranscodingUrl(trackObj)
        if (key != null) {
            streamCacheByKey[key] = CachedStream(mediaUrl, now + 10L * 60L * 1000L)
        }
        return mediaUrl
    }

    fun invalidateCachedStream(cacheKey: String?) {
        if (!cacheKey.isNullOrBlank()) {
            streamCacheByKey.remove(cacheKey)
        }
    }

    fun getCachedWaveformInMemory(
        sourceUrl: String?,
        barCount: Int = WAVEFORM_BAR_COUNT
    ): FloatArray? {
        if (!NetworkClient.isSoundCloudUrl(sourceUrl) || sourceUrl.isNullOrBlank()) return null
        val key = NetworkClient.buildCacheKey(sourceUrl) ?: return null
        return waveformPeaksByKey[key]?.takeIf { it.size == barCount }
    }

    suspend fun getOrFetchWaveformPeaks(
        sourceUrl: String?,
        barCount: Int = WAVEFORM_BAR_COUNT
    ): FloatArray? = withContext(Dispatchers.IO) {
        if (!NetworkClient.isSoundCloudUrl(sourceUrl) || sourceUrl.isNullOrBlank()) return@withContext null
        val key = NetworkClient.buildCacheKey(sourceUrl) ?: return@withContext null
        waveformPeaksByKey[key]?.takeIf { it.size == barCount }?.let { return@withContext it }

        try {
            withTimeout(8_000L) {
                var wfUrl = waveformUrlByKey[key]
                if (wfUrl.isNullOrBlank()) {
                    val trackObj = runCatching { resolveTrackObjectByUrl(sourceUrl) }.getOrNull()
                    wfUrl = trackObj?.optNonNullString("waveform_url")
                }
                if (wfUrl.isNullOrBlank()) return@withTimeout null

                val (code, body) = SoundCloudApiClient.httpGetText(wfUrl)
                if (code !in 200..299 || body.isBlank()) return@withTimeout null
                val wfObj = JSONObject(body)
                val samples = wfObj.optJSONArray("samples") ?: return@withTimeout null
                val total = samples.length()
                if (total < 16) return@withTimeout null

                val rawBuckets = FloatArray(barCount)
                for (b in 0 until barCount) {
                    val start = (b * total) / barCount
                    val end = (((b + 1) * total) / barCount).coerceAtLeast(start + 1).coerceAtMost(total)
                    var peak = 0f
                    var sumSq = 0.0
                    val count = end - start
                    for (idx in start until end) {
                        val v = samples.optDouble(idx, 0.0).toFloat().coerceAtLeast(0f)
                        if (v > peak) peak = v
                        sumSq += (v * v).toDouble()
                    }
                    val rms = sqrt(sumSq / count.coerceAtLeast(1)).toFloat()
                    // Prioriza el pico real para que los drops y golpes resalten con claridad
                    rawBuckets[b] = peak * 0.88f + rms * 0.12f
                }

                val normalized = shapeWaveformPeaks(rawBuckets)
                waveformPeaksByKey[key] = normalized
                normalized
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
}
