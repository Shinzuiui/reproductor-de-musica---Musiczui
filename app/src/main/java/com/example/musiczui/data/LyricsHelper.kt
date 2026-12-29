package com.example.musiczui.data

import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String
)

@Immutable
data class LyricsResult(
    val plainLyrics: String? = null,
    val syncedLyrics: List<LyricLine> = emptyList(),
    val isInstrumental: Boolean = false,
    val source: String = "LrcLib"
)

object LyricsHelper {
    private val client = NetworkClient.sharedHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, LyricsResult>()
    private val notFoundKeys = ConcurrentHashMap.newKeySet<String>()

    private val REGEX_PARENS_TAGS = Regex("""(?i)\((?:official\s*(?:music\s*)?video|video\s*oficial|audio\s*oficial|lyric\s*video|visualizer|official\s*audio|remastered|remaster|hd|4k)\)""")
    private val REGEX_BRACKETS_TAGS = Regex("""(?i)\[(?:official\s*(?:music\s*)?video|video\s*oficial|audio\s*oficial|lyric\s*video|visualizer|official\s*audio|remastered|remaster|hd|4k)\]""")
    private val REGEX_STANDALONE_TAGS = Regex("""(?i)\b(?:official\s+(?:music\s+)?video|video\s+oficial|audio\s+oficial|lyric\s+video|official\s+audio)\b""")
    private val REGEX_FEAT = Regex("""(?i)(?:\((?:ft\.|feat\.)[^)]*\)|\[(?:ft\.|feat\.)[^\]]*\])""")
    private val REGEX_WHITESPACE = Regex("""\s+""")
    private val REGEX_TOPIC = Regex("""(?i)\s*-\s*topic$""")
    private val REGEX_VEVO = Regex("""(?i)\s*vevo$""")
    private val REGEX_LRC_TIMESTAMP = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]""")

    fun cleanTitle(raw: String): String {
        return raw
            .replace(REGEX_PARENS_TAGS, "")
            .replace(REGEX_BRACKETS_TAGS, "")
            .replace(REGEX_STANDALONE_TAGS, "")
            .replace(REGEX_FEAT, "")
            .replace(REGEX_WHITESPACE, " ")
            .trim()
    }

    fun cleanArtist(raw: String): String {
        return raw
            .replace(REGEX_TOPIC, "")
            .replace(REGEX_VEVO, "")
            .trim()
    }

    fun parseLrc(lrcText: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()

        lrcText.lines().forEach { rawLine ->
            val trimmed = rawLine.trim()
            val matches = REGEX_LRC_TIMESTAMP.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val text = trimmed.substring(matches.last().range.last + 1).trim()
                if (text.isNotEmpty()) {
                    for (match in matches) {
                        val min = match.groupValues[1].toLongOrNull() ?: 0L
                        val sec = match.groupValues[2].toLongOrNull() ?: 0L
                        val fracStr = match.groupValues[3]
                        val fracMs = when (fracStr.length) {
                            1 -> fracStr.toLong() * 100
                            2 -> fracStr.toLong() * 10
                            3 -> fracStr.toLong()
                            else -> 0L
                        }
                        val totalMs = (min * 60 + sec) * 1000L + fracMs
                        lines.add(LyricLine(totalMs, text))
                    }
                }
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    suspend fun getLyrics(
        title: String,
        artist: String,
        durationSec: Int = 0,
        forceRefresh: Boolean = false
    ): LyricsResult? = withContext(Dispatchers.IO) {
        val cTitle = cleanTitle(title)
        val cArtist = cleanArtist(artist)
        val cacheKey = "$cArtist||$cTitle".lowercase()

        if (forceRefresh) {
            notFoundKeys.remove(cacheKey)
        }
        cache[cacheKey]?.let { return@withContext it }
        if (notFoundKeys.contains(cacheKey)) {
            return@withContext null
        }

        var getTerminalResponse = false
        var searchTerminalResponse = false
        try {
            // 1. Intento directo con /api/get
            val encTitle = URLEncoder.encode(cTitle, StandardCharsets.UTF_8.toString())
            val encArtist = URLEncoder.encode(cArtist, StandardCharsets.UTF_8.toString())
            var url = "https://lrclib.net/api/get?track_name=$encTitle&artist_name=$encArtist"
            if (durationSec > 0) {
                url += "&duration=$durationSec"
            }

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Musiczui-Player/1.0 (Android; Audiophile DSP)")
                .build()

            client.newCall(request).execute().use { response ->
                getTerminalResponse = response.code in 200..299 || response.code == 404
                if (response.isSuccessful) {
                    val body = response.body?.string() ?: ""
                    val json = JSONObject(body)
                    val result = parseLyricsJson(json)
                    if (result != null) {
                        cache[cacheKey] = result
                        return@withContext result
                    }
                }
            }

            // 2. Fallback con búsqueda flexible /api/search?q=
            val query = "$cTitle $cArtist".trim()
            val encQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.toString())
            val searchUrl = "https://lrclib.net/api/search?q=$encQuery"

            val searchReq = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Musiczui-Player/1.0 (Android; Audiophile DSP)")
                .build()

            client.newCall(searchReq).execute().use { searchResp ->
                searchTerminalResponse = searchResp.code in 200..299 || searchResp.code == 404
                if (searchResp.isSuccessful) {
                    val body = searchResp.body?.string() ?: ""
                    val arr = JSONArray(body)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val result = parseLyricsJson(obj)
                        if (result != null && (result.syncedLyrics.isNotEmpty() || !result.plainLyrics.isNullOrBlank() || result.isInstrumental)) {
                            cache[cacheKey] = result
                            return@withContext result
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            getTerminalResponse = false
            searchTerminalResponse = false
            Log.w("Musiczui", "Fallo al buscar letras: ${t.message}")
        }

        if (getTerminalResponse && searchTerminalResponse) {
            notFoundKeys.add(cacheKey)
        }
        null
    }

    private fun JSONObject.optNonBlankString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun parseLyricsJson(json: JSONObject): LyricsResult? {
        val instrumental = json.optBoolean("instrumental", false)
        val synced = json.optNonBlankString("syncedLyrics")
        val plain = json.optNonBlankString("plainLyrics")

        if (instrumental) {
            return LyricsResult(isInstrumental = true)
        }

        if (synced == null && plain == null) return null

        val parsedLines = if (synced != null) parseLrc(synced) else emptyList()
        return LyricsResult(
            plainLyrics = plain,
            syncedLyrics = parsedLines,
            isInstrumental = false
        )
    }
}

