package com.example.musiczui

import android.net.Uri
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistDetails
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeBrowseEndpoint
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubePlaylistResult
import com.example.musiczui.model.YouTubeSearchResponse
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.WAVEFORM_BAR_COUNT
import com.example.musiczui.util.cleanArtistDisplayName
import com.example.musiczui.util.formatDurationSec
import com.example.musiczui.util.shapeWaveformPeaks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Cliente ligero de SoundCloud (api-v2.soundcloud.com) sobre OkHttp + org.json.
 * Extrae client_id público automáticamente, filtra pistas Go+/DRM no reproducibles,
 * resuelve streams HLS 160 kbps AAC / progresivos, discografías, sets, recomendaciones
 * y formas de onda reales (waveform_url).
 */
object SoundCloudClient {
    private const val API_BASE = "https://api-v2.soundcloud.com"
    private const val WEB_HOME = "https://soundcloud.com"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val JS_BUNDLE_REGEX = Regex("""https://a-v2\.sndcdn\.com/assets/[^"]+\.js""")
    private val CLIENT_ID_REGEX_1 = Regex("""client_id:"([a-zA-Z0-9]{20,40})"""")
    private val CLIENT_ID_REGEX_2 = Regex("""client_id=([a-zA-Z0-9]{20,40})""")

    private val clientIdLock = Any()
    @Volatile
    private var cachedClientId: String? = null

    private data class CachedStream(val url: String, val expiresAtMs: Long)

    private val trackIdByUrl = ConcurrentHashMap<String, Long>()
    private val userIdByUrl = ConcurrentHashMap<String, Long>()
    private val waveformUrlByKey = ConcurrentHashMap<String, String>()
    private val waveformPeaksByKey = ConcurrentHashMap<String, FloatArray>()
    private val streamCacheByKey = ConcurrentHashMap<String, CachedStream>()

    private fun httpGetText(url: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Origin", WEB_HOME)
            .header("Referer", "$WEB_HOME/")
            .build()
        NetworkClient.sharedHttpClient.newCall(req).execute().use { resp ->
            return resp.code to (resp.body?.string() ?: "")
        }
    }

    @Throws(IOException::class)
    private fun getClientId(forceRefresh: Boolean = false): String {
        if (!forceRefresh) {
            cachedClientId?.let { return it }
        }
        synchronized(clientIdLock) {
            if (!forceRefresh) {
                cachedClientId?.let { return it }
            }
            val (code, html) = httpGetText(WEB_HOME)
            if (code !in 200..299 || html.isBlank()) {
                throw IOException("No se pudo conectar con SoundCloud (HTTP $code)")
            }
            val bundles = JS_BUNDLE_REGEX.findAll(html).map { it.value }.toList()
            for (bundleUrl in bundles.takeLast(12).asReversed()) {
                val (bCode, js) = runCatching { httpGetText(bundleUrl) }.getOrNull() ?: continue
                if (bCode !in 200..299 || js.isBlank()) continue
                val match = CLIENT_ID_REGEX_1.find(js) ?: CLIENT_ID_REGEX_2.find(js)
                val found = match?.groupValues?.getOrNull(1)
                if (!found.isNullOrBlank()) {
                    cachedClientId = found
                    return found
                }
            }
            throw IOException("No se pudo obtener el identificador de SoundCloud")
        }
    }

    @Throws(IOException::class)
    private fun apiGetJson(urlOrPath: String, params: Map<String, String> = emptyMap()): JSONObject {
        fun executeWithClientId(cid: String): Pair<Int, String> {
            val base = if (urlOrPath.startsWith("http")) urlOrPath else "$API_BASE$urlOrPath"
            val builder = base.toHttpUrlOrNull()?.newBuilder()
                ?: throw IOException("URL de SoundCloud inválida: $base")
            params.forEach { (k, v) -> builder.setQueryParameter(k, v) }
            builder.setQueryParameter("client_id", cid)
            return httpGetText(builder.build().toString())
        }

        var cid = getClientId(forceRefresh = false)
        var (code, body) = executeWithClientId(cid)
        if (code == 401 || code == 403) {
            cid = getClientId(forceRefresh = true)
            val retry = executeWithClientId(cid)
            code = retry.first
            body = retry.second
        }
        if (code !in 200..299) {
            throw IOException("SoundCloud HTTP $code")
        }
        if (body.isBlank()) {
            throw IOException("Respuesta vacía de SoundCloud")
        }
        return JSONObject(body)
    }

    @Throws(IOException::class)
    private fun apiGetJsonArray(urlOrPath: String, params: Map<String, String> = emptyMap()): JSONArray {
        fun executeWithClientId(cid: String): Pair<Int, String> {
            val base = if (urlOrPath.startsWith("http")) urlOrPath else "$API_BASE$urlOrPath"
            val builder = base.toHttpUrlOrNull()?.newBuilder()
                ?: throw IOException("URL de SoundCloud inválida: $base")
            params.forEach { (k, v) -> builder.setQueryParameter(k, v) }
            builder.setQueryParameter("client_id", cid)
            return httpGetText(builder.build().toString())
        }

        var cid = getClientId(forceRefresh = false)
        var (code, body) = executeWithClientId(cid)
        if (code == 401 || code == 403) {
            cid = getClientId(forceRefresh = true)
            val retry = executeWithClientId(cid)
            code = retry.first
            body = retry.second
        }
        if (code !in 200..299 || body.isBlank()) {
            throw IOException("SoundCloud HTTP $code")
        }
        return JSONArray(body)
    }

    private fun JSONObject.optNonNullString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val v = optString(key, "").trim()
        return v.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun upgradeArtworkUrl(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.equals("null", ignoreCase = true)) return null
        return raw
            .replace("-large.", "-t500x500.")
            .replace("-t50x50.", "-t500x500.")
            .replace("-badge.", "-t500x500.")
            .replace("-small.", "-t500x500.")
    }

    private fun pickBestTranscoding(track: JSONObject): JSONObject? {
        val policy = track.optString("policy", "ALLOW").uppercase()
        if (policy == "BLOCK" || policy == "SNIP") return null

        val transcodings = track.optJSONObject("media")?.optJSONArray("transcodings") ?: return null
        var bestHlsAac: JSONObject? = null
        var bestHlsMp3: JSONObject? = null
        var bestProgressive: JSONObject? = null

        for (i in 0 until transcodings.length()) {
            val tr = transcodings.optJSONObject(i) ?: continue
            if (tr.optBoolean("snipped", false)) continue
            val fmt = tr.optJSONObject("format") ?: continue
            val proto = fmt.optString("protocol", "").lowercase()
            val mime = fmt.optString("mime_type", "").lowercase()
            val url = tr.optString("url", "")
            if (url.isBlank()) continue

            when (proto) {
                "hls" -> {
                    if (mime.contains("mp4") || mime.contains("mp4a") || mime.contains("aac")) {
                        if (bestHlsAac == null) bestHlsAac = tr
                    } else if (bestHlsMp3 == null) {
                        bestHlsMp3 = tr
                    }
                }
                "progressive" -> {
                    if (bestProgressive == null) bestProgressive = tr
                }
            }
        }

        // Priorizar HLS AAC 160k (máxima calidad), luego HLS MP3 y por último progresivo
        return bestHlsAac ?: bestHlsMp3 ?: bestProgressive
    }

    private fun isTrackPlayable(track: JSONObject): Boolean = pickBestTranscoding(track) != null

    private fun rememberTrackMetadata(track: JSONObject) {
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

    private fun getTrackUnavailableReason(track: JSONObject): String? {
        val policy = track.optString("policy", "ALLOW").uppercase()
        if (policy == "SNIP") return "Go+"
        if (policy == "BLOCK") return "Región"
        if (pickBestTranscoding(track) != null) return null

        val transcodings = track.optJSONObject("media")?.optJSONArray("transcodings")
        if (transcodings != null) {
            var hasEncrypted = false
            var hasSnipped = false
            for (i in 0 until transcodings.length()) {
                val tr = transcodings.optJSONObject(i) ?: continue
                if (tr.optBoolean("snipped", false)) hasSnipped = true
                val proto = tr.optJSONObject("format")?.optString("protocol", "")?.lowercase().orEmpty()
                if (proto.contains("encrypted")) hasEncrypted = true
            }
            if (hasEncrypted) return "DRM"
            if (hasSnipped) return "Go+"
        }
        return "DRM"
    }

    private fun parseTrackToSearchResult(
        track: JSONObject,
        fallbackArtist: String = "SoundCloud",
        requirePlayable: Boolean = true,
        unavailableReason: String? = null
    ): YouTubeSearchResult? {
        if (requirePlayable && !isTrackPlayable(track)) return null
        val title = track.optNonNullString("title") ?: return null
        val permalink = track.optNonNullString("permalink_url") ?: return null
        rememberTrackMetadata(track)

        val user = track.optJSONObject("user")
        val rawArtist = user?.optNonNullString("username").orEmpty()
        val uploader = cleanArtistDisplayName(rawArtist).ifBlank { fallbackArtist }

        val rawArt = track.optNonNullString("artwork_url")
            ?: user?.optNonNullString("avatar_url")
        val durationSec = (track.optLong("duration", 0L) / 1000L).coerceAtLeast(0L)

        return YouTubeSearchResult(
            title = title,
            uploader = uploader,
            url = permalink,
            thumbnailUrl = upgradeArtworkUrl(rawArt),
            durationText = formatDurationSec(durationSec),
            unavailableReason = unavailableReason
        )
    }

    private fun parseUserToArtistResult(user: JSONObject): YouTubeArtistResult? {
        val uid = user.optLong("id", 0L)
        val name = user.optNonNullString("username") ?: return null
        val permalink = user.optNonNullString("permalink_url") ?: return null
        if (uid > 0L) {
            userIdByUrl[permalink] = uid
        }
        val avatar = upgradeArtworkUrl(user.optNonNullString("avatar_url"))
        return YouTubeArtistResult(
            name = cleanArtistDisplayName(name).ifBlank { name },
            url = permalink,
            thumbnailUrl = avatar
        )
    }

    private val DIACRITICS_REGEX = Regex("""\p{Mn}+""")
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
    private val MULTISPACE_REGEX = Regex("""\s+""")
    private val DEDUP_NOISE_REGEX = Regex(
        """\b(?:official\s+(?:audio|video|music\s+video|visualizer|lyric\s+video|lyrics)|lyric\s+video|lyrics?|audio|visualizer|hq|hd|high\s+quality|master(?:ed)?|free\s+download|out\s+now|prod\.?\s*(?:by)?\s*[\p{L}\p{N}_.-]+)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SPAM_TRACK_PENALTIES: List<Pair<String, Double>> = listOf(
        "slowed" to 70.0,
        "reverb" to 60.0,
        "nightcore" to 80.0,
        "sped up" to 75.0,
        "speed up" to 75.0,
        "spedup" to 75.0,
        "slowedreverb" to 80.0,
        "bass boosted" to 65.0,
        "bassboosted" to 65.0,
        "hardstyle" to 70.0,
        "type beat" to 85.0,
        "free beat" to 80.0,
        "karaoke" to 80.0,
        "8d audio" to 70.0,
        "8d" to 45.0,
        "1 hour" to 75.0,
        "loop" to 45.0,
        "snippet" to 55.0,
        "cover" to 45.0,
        "mashup" to 50.0,
        "bootleg" to 45.0,
        "flip" to 40.0,
        "instrumental" to 35.0,
        "acapella" to 35.0,
        "leak" to 14.0,
        "unreleased" to 12.0
    )
    private val VERSION_EDIT_WORDS = listOf("remix", "edit", "vip")
    private val SPAM_USER_TERMS = listOf(
        "nightcore", "slowed", "sped up", "speed up", "repost", "archive",
        "fan", "type beat", "beats", "karaoke", "bass boosted", "hardstyle",
        "lyrics", "alt", "fanboy", "unofficial"
    )
    private val TOKEN_SYNONYMS = mapOf(
        "2" to "to",
        "4" to "for",
        "u" to "you",
        "n" to "and",
        "ur" to "your",
        "w" to "with"
    )

    private fun normalizeSearchText(raw: String): String {
        val decomposed = java.text.Normalizer.normalize(
            cleanArtistDisplayName(raw),
            java.text.Normalizer.Form.NFD
        )
        return DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTISPACE_REGEX, " ")
            .trim()
    }

    private fun normalizeToken(token: String): String = TOKEN_SYNONYMS[token] ?: token

    private fun tokenizeForMatch(normalized: String): Set<String> {
        if (normalized.isBlank()) return emptySet()
        return normalized.split(' ')
            .filter { it.isNotBlank() }
            .map(::normalizeToken)
            .toSet()
    }

    private fun containsTerm(haystackNorm: String, term: String): Boolean {
        if (haystackNorm.isBlank() || term.isBlank()) return false
        return if (' ' in term) {
            haystackNorm.contains(term)
        } else {
            Regex("""(?:^| )${Regex.escape(term)}(?:$| )""").containsMatchIn(haystackNorm)
        }
    }

    private fun buildDedupTitleKey(rawTitle: String, artistName: String): String {
        var cleaned = rawTitle.trim()
        val artistClean = cleanArtistDisplayName(artistName).trim()
        if (artistClean.length >= 2) {
            val prefixRegex = Regex("""^${Regex.escape(artistClean)}\s*[-–—:]\s*""", RegexOption.IGNORE_CASE)
            cleaned = cleaned.replaceFirst(prefixRegex, "")
        }
        cleaned = cleaned
            .replace(Regex("""[\(\[\{]([^\)\]\}]*)[\)\]\}]""")) { m ->
                val inner = m.groupValues[1].trim()
                if (DEDUP_NOISE_REGEX.containsMatchIn(inner) &&
                    !Regex("""\b(remix|slowed|reverb|nightcore|sped\s*up|speed\s*up|live|acoustic|demo|instrumental|edit|flip|hardstyle|vip|pt\.?\s*\d|part\s*\d|feat\.?|ft\.?)\b""", RegexOption.IGNORE_CASE).containsMatchIn(inner)
                ) {
                    " "
                } else {
                    " $inner "
                }
            }
            .replace(DEDUP_NOISE_REGEX, " ")
        return normalizeSearchText(cleaned)
    }

    private fun scoreArtistCandidate(user: JSONObject, query: String): Double {
        val uid = user.optLong("id", 0L)
        if (uid <= 0L) return -10_000.0
        val usernameRaw = user.optString("username", "").trim()
        if (usernameRaw.isBlank()) return -10_000.0

        val qNorm = normalizeSearchText(query)
        val qTokens = tokenizeForMatch(qNorm)
        val uNorm = normalizeSearchText(usernameRaw)
        val permNorm = normalizeSearchText(user.optString("permalink", "").replace('-', ' ').replace('_', ' '))
        val permCompact = user.optString("permalink", "").lowercase().replace(Regex("[^a-z0-9]"), "")
        val qCompact = qNorm.replace(" ", "")

        var score = 0.0
        when {
            qNorm.isNotEmpty() && (uNorm == qNorm || permNorm == qNorm || (qCompact.isNotEmpty() && permCompact == qCompact)) -> {
                score += 110.0
            }
            qNorm.isNotEmpty() && (uNorm.startsWith(qNorm) || permNorm.startsWith(qNorm) || uNorm.contains(qNorm) || permCompact.contains(qCompact)) -> {
                score += 55.0
            }
            qTokens.isNotEmpty() -> {
                val uTokens = tokenizeForMatch("$uNorm $permNorm")
                val overlap = qTokens.count { it in uTokens }
                score += (overlap.toDouble() / qTokens.size.toDouble()) * 40.0
            }
        }

        if (user.optBoolean("verified", false)) {
            score += 80.0
        }

        val followers = user.optLong("followers_count", 0L).coerceAtLeast(0L)
        val trackCount = user.optLong("track_count", 0L).coerceAtLeast(0L)
        score += log10(followers.toDouble() + 1.0) * 18.0
        score += if (trackCount > 0L) {
            25.0 + log10(trackCount.toDouble() + 1.0) * 4.0
        } else {
            -60.0
        }

        // Penalizar cuentas fan / nightcore / archive / repost salvo que el usuario lo busque
        val isVerified = user.optBoolean("verified", false)
        if (!isVerified) {
            val combinedUser = "$uNorm $permNorm"
            for (term in SPAM_USER_TERMS) {
                if (containsTerm(combinedUser, term) && !containsTerm(qNorm, term)) {
                    score -= 45.0
                }
            }
        }
        return score
    }

    private fun pickBestArtistObject(
        coll: JSONArray,
        query: String,
        minScore: Double = Double.NEGATIVE_INFINITY
    ): JSONObject? {
        var bestObj: JSONObject? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (i in 0 until coll.length()) {
            val u = coll.optJSONObject(i) ?: continue
            if (u.optLong("id", 0L) <= 0L) continue
            val s = scoreArtistCandidate(u, query)
            if (s > bestScore) {
                bestScore = s
                bestObj = u
            }
        }
        return if (bestScore >= minScore) bestObj else null
    }

    private fun trackPopularityValue(track: JSONObject): Double {
        val plays = track.optLong("playback_count", 0L).coerceAtLeast(0L).toDouble()
        val likes = track.optLong("likes_count", 0L).coerceAtLeast(0L).toDouble()
        return plays + likes * 20.0
    }

    private fun scoreTrackCandidate(
        track: JSONObject,
        queryNorm: String,
        queryTokens: Set<String>,
        queryWantsMix: Boolean
    ): Double {
        val titleRaw = track.optString("title", "").trim()
        val user = track.optJSONObject("user")
        val artistRaw = user?.optString("username", "").orEmpty()
        val isVerified = user?.optBoolean("verified", false) ?: false

        val titleNorm = normalizeSearchText(titleRaw)
        val cleanTitleNorm = normalizeSearchText(
            titleRaw
                .replace(Regex("""(?://|\||[-–—])?\s*\bprod\.?\s*(?:by)?\s*[^\(\)\[\]]+$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""[\(\[]\s*prod\.?\s*(?:by)?\s*[^\)\]]+[\)\]]""", RegexOption.IGNORE_CASE), "")
        ).ifBlank { titleNorm }
        val artistNorm = normalizeSearchText(artistRaw)
        val titleTokens = tokenizeForMatch(titleNorm)
        val artistTokens = tokenizeForMatch(artistNorm)
        val combinedTokens = titleTokens + artistTokens
        val combinedNorm = "$titleNorm $artistNorm"

        var score = 0.0
        if (queryNorm.isNotEmpty()) {
            fun canonical(n: String): String =
                n.split(' ').filter { it.isNotBlank() }.joinToString(" ", transform = ::normalizeToken)

            val titleCanonical = canonical(cleanTitleNorm)
            val artistCanonical = canonical(artistNorm)
            val artistPlusTitleCanonical = when {
                artistCanonical.isBlank() -> titleCanonical
                titleCanonical.startsWith(artistCanonical) -> titleCanonical
                else -> "$artistCanonical $titleCanonical"
            }
            val queryCanonical = canonical(queryNorm)

            when {
                titleCanonical == queryCanonical || artistPlusTitleCanonical == queryCanonical -> {
                    score += 120.0
                }
                titleCanonical.startsWith(queryCanonical) || artistPlusTitleCanonical.startsWith(queryCanonical) -> {
                    score += 70.0
                }
                titleCanonical.contains(queryCanonical) || artistPlusTitleCanonical.contains(queryCanonical) -> {
                    score += 45.0
                }
            }
            if (queryTokens.isNotEmpty()) {
                val overlap = queryTokens.count { it in combinedTokens }
                val ratio = overlap.toDouble() / queryTokens.size.toDouble()
                score += ratio * 65.0
                if (overlap == queryTokens.size) {
                    score += 25.0
                }
                val titleOverlap = queryTokens.count { it in titleTokens }
                score += (titleOverlap.toDouble() / queryTokens.size.toDouble()) * 10.0
                if (artistTokens.isNotEmpty() && queryTokens.any { it in artistTokens }) {
                    score += 20.0
                }
            }
        }

        if (isVerified) {
            score += 48.0
        }

        val plays = track.optLong("playback_count", 0L).coerceAtLeast(0L)
        val likes = track.optLong("likes_count", 0L).coerceAtLeast(0L)
        val followers = user?.optLong("followers_count", 0L)?.coerceAtLeast(0L) ?: 0L
        score += log10(plays.toDouble() + 1.0) * 14.0
        score += log10(likes.toDouble() + 1.0) * 8.0
        score += log10(followers.toDouble() + 1.0) * 6.0

        // Penalizar edits/spam cuando el usuario no los pidió explícitamente
        for ((term, penalty) in SPAM_TRACK_PENALTIES) {
            val inTitle = containsTerm(titleNorm, term)
            val inUser = !isVerified && containsTerm(artistNorm, term)
            if ((inTitle || inUser) && !containsTerm(queryNorm, term)) {
                val effective = if (isVerified && (term == "instrumental" || term == "unreleased" || term == "leak")) {
                    penalty * 0.35
                } else {
                    penalty
                }
                score -= effective
            }
        }
        // Penalizar remixes/edits/vip si el usuario no los pidió (incluso de cuentas verificadas de terceros)
        for (term in VERSION_EDIT_WORDS) {
            if (containsTerm(titleNorm, term) && !containsTerm(queryNorm, term) && !containsTerm(queryNorm, "flip")) {
                score -= if (isVerified) 38.0 else 44.0
            }
        }
        // Penalizar usuarios spam (ej. "Bladee Nightcore", "rira's fanboy alt") cuando el usuario no lo pide
        if (!isVerified) {
            for (term in SPAM_USER_TERMS) {
                if (containsTerm(artistNorm, term) && !containsTerm(queryNorm, term)) {
                    score -= 22.0
                }
            }
            if (artistNorm == queryNorm && plays < 10_000L && followers < 500L) {
                score -= 10.0
            }
        }

        val durationMs = track.optLong("duration", 0L)
        if (durationMs in 1L..44_999L) {
            score -= 35.0
        } else if (durationMs > 600_000L && !queryWantsMix) {
            score -= 22.0
        }
        if (combinedNorm.contains("snippet") && !containsTerm(queryNorm, "snippet")) {
            score -= 15.0
        }

        return score
    }

    private fun releaseSortPriority(playlist: JSONObject): Int {
        val trackCount = playlist.optInt("track_count", 0)
        val emptyPenalty = if (trackCount <= 0) 10 else 0
        val isAlbum = playlist.optBoolean("is_album", false)
        val setType = playlist.optString("set_type", "").lowercase()
        val base = when {
            setType == "album" || (isAlbum && setType != "ep" && setType != "single") -> 0
            setType == "ep" -> 1
            setType == "single" -> 2
            else -> 3
        }
        return base + emptyPenalty
    }

    private fun deduplicateTrackResults(
        candidates: List<Triple<YouTubeSearchResult, String, Long>>,
        maxItems: Int
    ): List<YouTubeSearchResult> {
        val out = mutableListOf<YouTubeSearchResult>()
        val seenUrls = HashSet<String>()
        val seenDurationsByTitle = HashMap<String, MutableList<Long>>()

        for ((result, dedupKey, durationMs) in candidates) {
            if (!seenUrls.add(result.url)) continue
            if (dedupKey.length >= 2 && durationMs > 0L) {
                val existingDurs = seenDurationsByTitle.getOrPut(dedupKey) { mutableListOf() }
                if (existingDurs.any { abs(it - durationMs) <= 4_000L }) {
                    continue
                }
                existingDurs.add(durationMs)
            }
            out.add(result)
            if (out.size >= maxItems) break
        }
        return out
    }

    private fun findFirstTrackArtwork(playlist: JSONObject): String? {
        val tracks = playlist.optJSONArray("tracks") ?: return null
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val tArt = t.optNonNullString("artwork_url")
            if (tArt != null) return tArt
        }
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val uAvatar = t.optJSONObject("user")?.optNonNullString("avatar_url")
            if (uAvatar != null) return uAvatar
        }
        return null
    }

    private fun isOfficialRelease(playlist: JSONObject): Boolean {
        val isAlbum = playlist.optBoolean("is_album", false)
        val setType = playlist.optString("set_type", "").lowercase()
        return isAlbum || setType == "album" || setType == "ep" || setType == "single"
    }

    private fun parsePlaylistToAlbumResult(
        playlist: JSONObject,
        fallbackArtist: String = "SoundCloud"
    ): YouTubeAlbumResult? {
        val title = playlist.optNonNullString("title") ?: return null
        val permalink = playlist.optNonNullString("permalink_url") ?: return null
        val user = playlist.optJSONObject("user")
        val artist = cleanArtistDisplayName(user?.optNonNullString("username")).ifBlank { fallbackArtist }
        val trackCount = playlist.optInt("track_count", 0)
        val isAlbum = playlist.optBoolean("is_album", false)
        val setType = playlist.optString("set_type", "").lowercase()
        val kindLabel = when {
            setType == "ep" -> "EP"
            setType == "single" -> "Single"
            isAlbum || setType == "album" -> "Álbum"
            else -> "Playlist"
        }
        val meta = if (trackCount > 0) "$kindLabel • $trackCount canciones" else kindLabel

        val rawArt = playlist.optNonNullString("artwork_url")
            ?: findFirstTrackArtwork(playlist)
            ?: user?.optNonNullString("avatar_url")

        return YouTubeAlbumResult(
            title = title,
            artist = artist,
            url = permalink,
            thumbnailUrl = upgradeArtworkUrl(rawArt),
            trackCountText = meta
        )
    }

    @Throws(IOException::class)
    private fun resolveTrackObjectByUrl(trackUrl: String): JSONObject {
        val knownId = trackIdByUrl[trackUrl]
        val obj = if (knownId != null && knownId > 0L) {
            apiGetJson("/tracks/$knownId")
        } else {
            apiGetJson("/resolve", mapOf("url" to trackUrl))
        }
        rememberTrackMetadata(obj)
        return obj
    }

    @Throws(IOException::class)
    private fun resolveUserId(artistName: String, artistUrl: String?): Pair<Long, String>? {
        if (!artistUrl.isNullOrBlank()) {
            userIdByUrl[artistUrl]?.let { return it to artistName }
            runCatching {
                val resolved = apiGetJson("/resolve", mapOf("url" to artistUrl))
                val uid = resolved.optLong("id", 0L)
                if (uid > 0L) {
                    val uname = resolved.optString("username", artistName).ifBlank { artistName }
                    userIdByUrl[artistUrl] = uid
                    return uid to uname
                }
            }
        }
        val searchObj = apiGetJson("/search/users", mapOf("q" to artistName, "limit" to "10"))
        val coll = searchObj.optJSONArray("collection") ?: return null
        val best = pickBestArtistObject(coll, artistName) ?: return null
        val uid = best.optLong("id", 0L)
        if (uid <= 0L) return null
        val uname = best.optString("username", artistName).ifBlank { artistName }
        best.optNonNullString("permalink_url")?.let {
            userIdByUrl[it] = uid
        }
        return uid to uname
    }

    @Throws(IOException::class)
    private fun resolveTranscodingUrl(track: JSONObject): String {
        val policy = track.optString("policy", "ALLOW").uppercase()
        if (policy == "SNIP") {
            throw IOException("Solo para SoundCloud Go+ (preview de 30 s)")
        }
        if (policy == "BLOCK") {
            throw IOException("No disponible en tu región")
        }
        val best = pickBestTranscoding(track)
            ?: throw IOException("Audio protegido por DRM o solo SoundCloud Go+")
        val trUrl = best.optString("url", "")
        val auth = track.optString("track_authorization", "")
        val params = if (auth.isNotBlank()) mapOf("track_authorization" to auth) else emptyMap()
        val resp = apiGetJson(trUrl, params)
        val mediaUrl = resp.optString("url", "")
        if (mediaUrl.isBlank()) {
            throw IOException("No se encontró stream de audio en SoundCloud")
        }
        return mediaUrl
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

                val (code, body) = httpGetText(wfUrl)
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

    suspend fun extractSongFromUrl(
        trackUrl: String,
        fetchRelated: Boolean = true
    ): Result<Pair<Song, List<YouTubeSearchResult>>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(22_000L) {
                val trackObj = resolveTrackObjectByUrl(trackUrl)
                val mediaUrl = resolveTranscodingUrl(trackObj)
                val permalink = trackObj.optNonNullString("permalink_url") ?: trackUrl
                val key = NetworkClient.buildCacheKey(permalink)
                if (key != null) {
                    streamCacheByKey[key] = CachedStream(mediaUrl, System.currentTimeMillis() + 10L * 60L * 1000L)
                }

                val title = trackObj.optNonNullString("title") ?: "Audio de SoundCloud"
                val user = trackObj.optJSONObject("user")
                val artist = cleanArtistDisplayName(user?.optNonNullString("username")).ifBlank { "SoundCloud" }
                val art = upgradeArtworkUrl(
                    trackObj.optNonNullString("artwork_url")
                        ?: user?.optNonNullString("avatar_url")
                )

                val song = Song(
                    id = NetworkClient.buildStableOnlineSongId(permalink),
                    title = title,
                    artist = artist,
                    uri = Uri.parse(mediaUrl),
                    albumArtUri = art?.let { Uri.parse(it) },
                    sourceUrl = permalink
                )

                val trackId = trackObj.optLong("id", 0L)
                val related = if (fetchRelated && trackId > 0L) {
                    withTimeoutOrNull(7_000L) {
                        runCatching {
                            val relObj = apiGetJson("/tracks/$trackId/related", mapOf("limit" to "25"))
                            val arr = relObj.optJSONArray("collection") ?: JSONArray()
                            buildList {
                                val seen = HashSet<String>()
                                seen.add(permalink)
                                for (i in 0 until arr.length()) {
                                    val t = arr.optJSONObject(i) ?: continue
                                    val parsed = parseTrackToSearchResult(t, requirePlayable = true) ?: continue
                                    if (seen.add(parsed.url)) {
                                        add(parsed)
                                        if (size >= 20) break
                                    }
                                }
                            }
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                } else {
                    emptyList()
                }

                Result.success(song to related)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun search(query: String): Result<YouTubeSearchResponse> = withContext(Dispatchers.IO) {
        try {
            withTimeout(22_000L) {
                supervisorScope {
                    val artistDeferred = async {
                        runCatching {
                            val obj = apiGetJson("/search/users", mapOf("q" to query, "limit" to "10"))
                            val coll = obj.optJSONArray("collection") ?: return@runCatching null
                            val best = pickBestArtistObject(coll, query, minScore = 145.0) ?: return@runCatching null
                            parseUserToArtistResult(best)
                        }.getOrNull()
                    }

                    val tracksDeferred = async {
                        try {
                            val queryNorm = normalizeSearchText(query)
                            val queryTokens = tokenizeForMatch(queryNorm)
                            val queryWantsMix = listOf("mix", "set", "session", "radio", "boiler room", "podcast")
                                .any { containsTerm(queryNorm, it) }

                            val rawPool = mutableListOf<JSONObject>()
                            val seenRawUrls = HashSet<String>()
                            var nextUrl: String? = null
                            var pages = 0

                            while (pages < 2) {
                                val obj = if (pages == 0) {
                                    apiGetJson("/search/tracks", mapOf("q" to query, "limit" to "80"))
                                } else {
                                    val url = nextUrl ?: break
                                    apiGetJson(url)
                                }
                                val coll = obj.optJSONArray("collection") ?: JSONArray()
                                for (i in 0 until coll.length()) {
                                    val t = coll.optJSONObject(i) ?: continue
                                    if (!isTrackPlayable(t)) continue
                                    val permalink = t.optNonNullString("permalink_url") ?: continue
                                    if (!seenRawUrls.add(permalink)) continue
                                    rawPool.add(t)
                                }
                                nextUrl = obj.optNonNullString("next_href")
                                pages++
                                if (rawPool.size >= 18 || nextUrl == null) break
                            }

                            val ranked = rawPool
                                .map { t ->
                                    t to scoreTrackCandidate(t, queryNorm, queryTokens, queryWantsMix)
                                }
                                .sortedByDescending { it.second }
                                .mapNotNull { (t, _) ->
                                    val parsed = parseTrackToSearchResult(t, requirePlayable = false)
                                        ?: return@mapNotNull null
                                    val dedupKey = buildDedupTitleKey(
                                        parsed.title,
                                        t.optJSONObject("user")?.optString("username", "").orEmpty()
                                    )
                                    val durMs = t.optLong("duration", 0L)
                                    Triple(parsed, dedupKey, durMs)
                                }

                            Result.success(deduplicateTrackResults(ranked, maxItems = 25) to nextUrl)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Result.failure(t)
                        }
                    }

                    val artist = artistDeferred.await()
                    val tracksRes = tracksDeferred.await()
                    if (tracksRes.isFailure) {
                        return@supervisorScope Result.failure(
                            tracksRes.exceptionOrNull() ?: IOException("Error buscando en SoundCloud")
                        )
                    }
                    val (songs, nextHref) = tracksRes.getOrDefault(emptyList<YouTubeSearchResult>() to null)

                    Result.success(
                        YouTubeSearchResponse(
                            artist = artist,
                            songs = songs,
                            nextContinuation = nextHref
                        )
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun searchMoreTracks(
        nextHref: String,
        query: String
    ): Result<Pair<List<YouTubeSearchResult>, String?>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(18_000L) {
                val queryNorm = normalizeSearchText(query)
                val queryTokens = tokenizeForMatch(queryNorm)
                val queryWantsMix = listOf("mix", "set", "session", "radio", "boiler room", "podcast")
                    .any { containsTerm(queryNorm, it) }

                val obj = apiGetJson(nextHref)
                val coll = obj.optJSONArray("collection") ?: JSONArray()
                val rawPool = mutableListOf<JSONObject>()
                val seenRawUrls = HashSet<String>()
                for (i in 0 until coll.length()) {
                    val t = coll.optJSONObject(i) ?: continue
                    if (!isTrackPlayable(t)) continue
                    val permalink = t.optNonNullString("permalink_url") ?: continue
                    if (!seenRawUrls.add(permalink)) continue
                    rawPool.add(t)
                }
                val ranked = rawPool
                    .map { t -> t to scoreTrackCandidate(t, queryNorm, queryTokens, queryWantsMix) }
                    .sortedByDescending { it.second }
                    .mapNotNull { (t, _) ->
                        val parsed = parseTrackToSearchResult(t, requirePlayable = false) ?: return@mapNotNull null
                        val dedupKey = buildDedupTitleKey(
                            parsed.title,
                            t.optJSONObject("user")?.optString("username", "").orEmpty()
                        )
                        Triple(parsed, dedupKey, t.optLong("duration", 0L))
                    }
                val nextUrl = obj.optNonNullString("next_href")?.takeIf { it != nextHref }
                Result.success(deduplicateTrackResults(ranked, maxItems = 40) to nextUrl)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun findArtistByName(artistName: String): YouTubeArtistResult? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(12_000L) {
            runCatching {
                val obj = apiGetJson("/search/users", mapOf("q" to artistName, "limit" to "10"))
                val coll = obj.optJSONArray("collection") ?: return@runCatching null
                val best = pickBestArtistObject(coll, artistName, minScore = 60.0) ?: return@runCatching null
                parseUserToArtistResult(best)
            }.getOrNull()
        }
    }

    private const val NEW_RELEASE_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L

    private fun parseIsoTimestampMs(raw: String?): Long? {
        if (raw.isNullOrBlank() || raw.equals("null", ignoreCase = true)) return null
        return runCatching {
            java.time.OffsetDateTime.parse(raw.trim()).toInstant().toEpochMilli()
        }.getOrElse {
            runCatching {
                java.time.Instant.parse(raw.trim()).toEpochMilli()
            }.getOrNull()
        }
    }

    private fun extractReleaseTimestampMs(obj: JSONObject): Long? {
        val raw = obj.optNonNullString("release_date")
            ?: obj.optNonNullString("display_date")
            ?: obj.optNonNullString("created_at")
        return parseIsoTimestampMs(raw)
    }

    private fun pickNewReleaseBanner(
        rawPlaylists: List<JSONObject>,
        recentTracks: List<JSONObject>,
        officialName: String
    ): ArtistNewRelease? {
        val nowMs = System.currentTimeMillis()
        val minMs = nowMs - NEW_RELEASE_WINDOW_MS

        var bestRelease: ArtistNewRelease? = null
        var bestPriority = Int.MAX_VALUE

        for (pl in rawPlaylists) {
            val ts = extractReleaseTimestampMs(pl) ?: continue
            if (ts < minMs || ts > nowMs + 86_400_000L) continue
            val parsed = parsePlaylistToAlbumResult(pl, fallbackArtist = officialName) ?: continue
            val setType = pl.optString("set_type", "").lowercase()
            val isAlbum = pl.optBoolean("is_album", false)
            val (badge, prio) = when {
                setType == "ep" -> "¡Dale play al nuevo EP!" to 1
                setType == "single" -> "¡Dale play al nuevo sencillo!" to 2
                isAlbum || setType == "album" -> "¡Dale play al nuevo álbum!" to 0
                else -> "¡Nuevo set disponible!" to 3
            }
            if (prio < bestPriority || (prio == bestPriority && ts > (bestRelease?.publishedAtMs ?: 0L))) {
                bestPriority = prio
                bestRelease = ArtistNewRelease(
                    badgeTitle = badge,
                    title = parsed.title,
                    thumbnailUrl = parsed.thumbnailUrl,
                    targetAlbum = parsed,
                    publishedAtMs = ts
                )
            }
        }

        if (bestRelease != null && bestPriority <= 2) {
            return bestRelease
        }

        var newestTrack: ArtistNewRelease? = null
        for (tr in recentTracks) {
            if (!isTrackPlayable(tr)) continue
            val ts = extractReleaseTimestampMs(tr) ?: continue
            if (ts < minMs || ts > nowMs + 86_400_000L) continue
            val parsed = parseTrackToSearchResult(tr, fallbackArtist = officialName, requirePlayable = false)
                ?: continue
            if (newestTrack == null || ts > newestTrack.publishedAtMs) {
                newestTrack = ArtistNewRelease(
                    badgeTitle = "¡Dale play al nuevo lanzamiento!",
                    title = parsed.title,
                    thumbnailUrl = parsed.thumbnailUrl,
                    targetSong = parsed,
                    publishedAtMs = ts
                )
            }
        }
        return newestTrack ?: bestRelease
    }

    private fun parseRepostsCollection(
        obj: JSONObject,
        fallbackArtist: String
    ): Triple<List<YouTubeSearchResult>, List<YouTubeAlbumResult>, String?> {
        val coll = obj.optJSONArray("collection") ?: JSONArray()
        val repTracks = mutableListOf<YouTubeSearchResult>()
        val repPlaylists = mutableListOf<YouTubeAlbumResult>()
        val seenTracks = HashSet<String>()
        val seenPlaylists = HashSet<String>()
        for (i in 0 until coll.length()) {
            val item = coll.optJSONObject(i) ?: continue
            val trackObj = item.optJSONObject("track")
            val playlistObj = item.optJSONObject("playlist")
            when {
                trackObj != null -> {
                    val parsed = parseTrackToSearchResult(
                        trackObj,
                        fallbackArtist = fallbackArtist,
                        requirePlayable = true
                    ) ?: continue
                    if (seenTracks.add(parsed.url)) {
                        repTracks.add(parsed)
                    }
                }
                playlistObj != null -> {
                    val parsed = parsePlaylistToAlbumResult(
                        playlistObj,
                        fallbackArtist = fallbackArtist
                    ) ?: continue
                    if (seenPlaylists.add(parsed.url)) {
                        repPlaylists.add(parsed)
                    }
                }
            }
        }
        val nextHref = obj.optNonNullString("next_href")
        return Triple(repTracks, repPlaylists, nextHref)
    }

    suspend fun loadMoreArtistReposts(
        nextHref: String,
        fallbackArtist: String
    ): Result<Triple<List<YouTubeSearchResult>, List<YouTubeAlbumResult>, String?>> =
        withContext(Dispatchers.IO) {
            try {
                withTimeout(18_000L) {
                    val obj = apiGetJson(nextHref)
                    Result.success(parseRepostsCollection(obj, fallbackArtist))
                }
            } catch (e: TimeoutCancellationException) {
                Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> =
        withContext(Dispatchers.IO) {
            try {
                withTimeout(25_000L) {
                    val (uid, officialName) = resolveUserId(artistName, artistUrl)
                        ?: return@withTimeout Result.failure(IOException("No se encontró el perfil en SoundCloud"))

                    supervisorScope {
                        val tracksDeferred = async {
                            runCatching {
                                fun extractTopTracks(coll: JSONArray, sortByPopularity: Boolean): List<YouTubeSearchResult> {
                                    val playable = mutableListOf<JSONObject>()
                                    for (i in 0 until coll.length()) {
                                        val t = coll.optJSONObject(i) ?: continue
                                        if (isTrackPlayable(t)) playable.add(t)
                                    }
                                    val ordered = if (sortByPopularity) {
                                        playable.sortedByDescending(::trackPopularityValue)
                                    } else {
                                        playable
                                    }
                                    val candidates = ordered.mapNotNull { t ->
                                        val parsed = parseTrackToSearchResult(
                                            t,
                                            fallbackArtist = officialName,
                                            requirePlayable = false
                                        ) ?: return@mapNotNull null
                                        Triple(
                                            parsed,
                                            buildDedupTitleKey(parsed.title, officialName),
                                            t.optLong("duration", 0L)
                                        )
                                    }
                                    return deduplicateTrackResults(candidates, maxItems = 10)
                                }

                                val topRes = runCatching {
                                    val topObj = apiGetJson("/users/$uid/toptracks", mapOf("limit" to "30"))
                                    extractTopTracks(topObj.optJSONArray("collection") ?: JSONArray(), sortByPopularity = false)
                                }.getOrDefault(emptyList())

                                if (topRes.isNotEmpty()) {
                                    topRes
                                } else {
                                    val fallbackObj = apiGetJson("/users/$uid/tracks", mapOf("limit" to "50"))
                                    extractTopTracks(fallbackObj.optJSONArray("collection") ?: JSONArray(), sortByPopularity = true)
                                }
                            }.getOrDefault(emptyList())
                        }

                        val playlistsDeferred = async {
                            runCatching {
                                val obj = apiGetJson("/users/$uid/playlists", mapOf("limit" to "50"))
                                val coll = obj.optJSONArray("collection") ?: JSONArray()
                                val rawPlaylists = mutableListOf<JSONObject>()
                                for (i in 0 until coll.length()) {
                                    val pl = coll.optJSONObject(i) ?: continue
                                    rawPlaylists.add(pl)
                                }
                                val officialReleases = mutableListOf<YouTubeAlbumResult>()
                                val casualLists = mutableListOf<YouTubeAlbumResult>()
                                val seen = HashSet<String>()
                                for (pl in rawPlaylists.sortedBy(::releaseSortPriority)) {
                                    val parsed = parsePlaylistToAlbumResult(pl, fallbackArtist = officialName)
                                        ?: continue
                                    if (!seen.add(parsed.url)) continue
                                    if (isOfficialRelease(pl)) {
                                        officialReleases.add(parsed)
                                    } else {
                                        casualLists.add(parsed)
                                    }
                                }
                                Triple(officialReleases, casualLists, rawPlaylists)
                            }.getOrDefault(
                                Triple(
                                    emptyList<YouTubeAlbumResult>(),
                                    emptyList<YouTubeAlbumResult>(),
                                    emptyList<JSONObject>()
                                )
                            )
                        }

                        val latestTracksDeferred = async {
                            runCatching {
                                val obj = apiGetJson("/users/$uid/tracks", mapOf("limit" to "5"))
                                val coll = obj.optJSONArray("collection") ?: JSONArray()
                                buildList {
                                    for (i in 0 until coll.length()) {
                                        coll.optJSONObject(i)?.let(::add)
                                    }
                                }
                            }.getOrDefault(emptyList())
                        }

                        val repostsDeferred = async {
                            runCatching {
                                val obj = apiGetJson("/stream/users/$uid/reposts", mapOf("limit" to "25"))
                                parseRepostsCollection(obj, officialName)
                            }.getOrDefault(
                                Triple(
                                    emptyList<YouTubeSearchResult>(),
                                    emptyList<YouTubeAlbumResult>(),
                                    null as String?
                                )
                            )
                        }

                        val relatedArtistsDeferred = async {
                            runCatching {
                                val excludedNorm = normalizeArtistText(officialName)
                                val relObj = apiGetJson("/users/$uid/relatedartists", mapOf("limit" to "15"))
                                val coll = relObj.optJSONArray("collection") ?: JSONArray()
                                val rawUsers = mutableListOf<JSONObject>()
                                val seenU = HashSet<Long>()
                                seenU.add(uid)
                                for (i in 0 until coll.length()) {
                                    val u = coll.optJSONObject(i) ?: continue
                                    val relId = u.optLong("id", 0L)
                                    if (relId <= 0L || !seenU.add(relId)) continue
                                    rawUsers.add(u)
                                }
                                rawUsers
                                    .sortedWith(
                                        compareByDescending<JSONObject> { it.optBoolean("verified", false) }
                                            .thenByDescending { it.optLong("followers_count", 0L) }
                                    )
                                    .mapNotNull { u ->
                                        val parsed = parseUserToArtistResult(u) ?: return@mapNotNull null
                                        if (matchesExcludedArtist(parsed.name, excludedNorm)) return@mapNotNull null
                                        if (u.optLong("track_count", 1L) <= 0L) return@mapNotNull null
                                        parsed
                                    }
                                    .take(10)
                            }.getOrDefault(emptyList())
                        }

                        val songs = tracksDeferred.await()
                        val (albums, playlists, rawPlaylists) = playlistsDeferred.await()
                        val latestTracks = latestTracksDeferred.await()
                        val (repostTracks, repostPlaylists, repostsNextHref) = repostsDeferred.await()
                        val relatedArtists = relatedArtistsDeferred.await()
                        val newRelease = pickNewReleaseBanner(rawPlaylists, latestTracks, officialName)
                        Result.success(
                            YouTubeArtistDetails(
                                songs = songs,
                                albums = albums,
                                singles = emptyList(),
                                songsEndpoint = YouTubeBrowseEndpoint(browseId = "sc_user_tracks:$uid"),
                                albumsEndpoint = YouTubeBrowseEndpoint(browseId = "sc_user_playlists:$uid"),
                                singlesEndpoint = null,
                                playlists = playlists,
                                reposts = repostTracks,
                                repostedPlaylists = repostPlaylists,
                                repostsEndpoint = repostsNextHref?.let {
                                    YouTubeBrowseEndpoint(browseId = "sc_reposts:$uid", params = it)
                                },
                                relatedArtists = relatedArtists,
                                newRelease = newRelease
                            )
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun getAllArtistSongs(
        endpoint: YouTubeBrowseEndpoint,
        fallbackArtist: String,
        maxItems: Int = 200
    ): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(28_000L) {
                val uid = endpoint.browseId.removePrefix("sc_user_tracks:").toLongOrNull()
                    ?: return@withTimeout Result.failure(IOException("Artista inválido"))

                val collected = mutableListOf<Pair<YouTubeSearchResult, Double>>()
                val seen = HashSet<String>()
                var nextUrl: String? = "$API_BASE/users/$uid/tracks?limit=50"
                var pages = 0

                while (nextUrl != null && collected.size < maxItems && pages < 5) {
                    val obj = apiGetJson(nextUrl)
                    val coll = obj.optJSONArray("collection") ?: JSONArray()
                    var added = 0
                    for (i in 0 until coll.length()) {
                        val t = coll.optJSONObject(i) ?: continue
                        val parsed = parseTrackToSearchResult(t, fallbackArtist = fallbackArtist, requirePlayable = true)
                            ?: continue
                        if (seen.add(parsed.url)) {
                            collected.add(parsed to trackPopularityValue(t))
                            added++
                            if (collected.size >= maxItems) break
                        }
                    }
                    if (added == 0) break
                    nextUrl = obj.optNonNullString("next_href")
                    pages++
                }
                Result.success(collected.sortedByDescending { it.second }.map { it.first })
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun getAllArtistAlbums(
        endpoint: YouTubeBrowseEndpoint?,
        initialAlbums: List<YouTubeAlbumResult>,
        fallbackArtist: String
    ): Result<List<YouTubeAlbumResult>> = withContext(Dispatchers.IO) {
        try {
            val uid = endpoint?.browseId?.removePrefix("sc_user_playlists:")?.toLongOrNull()
                ?: return@withContext Result.success(initialAlbums)

            withTimeout(25_000L) {
                val collected = mutableListOf<Pair<YouTubeAlbumResult, Int>>()
                val seen = HashSet<String>()
                var nextUrl: String? = "$API_BASE/users/$uid/playlists?limit=50"
                var pages = 0

                while (nextUrl != null && collected.size < 100 && pages < 4) {
                    val obj = apiGetJson(nextUrl)
                    val coll = obj.optJSONArray("collection") ?: JSONArray()
                    var added = 0
                    for (i in 0 until coll.length()) {
                        val pl = coll.optJSONObject(i) ?: continue
                        val parsed = parsePlaylistToAlbumResult(pl, fallbackArtist = fallbackArtist) ?: continue
                        if (seen.add(parsed.url)) {
                            collected.add(parsed to releaseSortPriority(pl))
                            added++
                        }
                    }
                    if (added == 0) break
                    nextUrl = obj.optNonNullString("next_href")
                    pages++
                }
                Result.success(
                    if (collected.isNotEmpty()) {
                        collected.sortedBy { it.second }.map { it.first }
                    } else {
                        initialAlbums
                    }
                )
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun parsePlaylistObject(
        obj: JSONObject,
        fallbackArtist: String = "SoundCloud",
        includeUnavailable: Boolean = false
    ): Result<YouTubePlaylistResult> {
        val title = obj.optNonNullString("title") ?: "Set de SoundCloud"
        val user = obj.optJSONObject("user")
        val uploader = cleanArtistDisplayName(user?.optNonNullString("username")).ifBlank { fallbackArtist }
        val rawBanner = obj.optNonNullString("artwork_url")
            ?: findFirstTrackArtwork(obj)
            ?: user?.optNonNullString("avatar_url")
        val bannerUrl = upgradeArtworkUrl(rawBanner)

        val tracksArr = obj.optJSONArray("tracks") ?: JSONArray()
        val fullById = HashMap<Long, JSONObject>()
        val orderedIds = mutableListOf<Long>()
        val missingIds = mutableListOf<Long>()

        for (i in 0 until tracksArr.length()) {
            val t = tracksArr.optJSONObject(i) ?: continue
            val id = t.optLong("id", 0L)
            if (id <= 0L) continue
            orderedIds.add(id)
            if (t.has("title") && t.has("media")) {
                fullById[id] = t
            } else {
                missingIds.add(id)
            }
        }

        // SoundCloud devuelve solo stubs {id} tras las primeras 5 pistas: hidratar en lotes de 50
        var hydrateFailed = false
        for (chunk in missingIds.chunked(50)) {
            val res = runCatching {
                val hydrated = apiGetJsonArray(
                    "/tracks",
                    mapOf("ids" to chunk.joinToString(","))
                )
                for (i in 0 until hydrated.length()) {
                    val t = hydrated.optJSONObject(i) ?: continue
                    val id = t.optLong("id", 0L)
                    if (id > 0L) fullById[id] = t
                }
            }
            if (res.isFailure) hydrateFailed = true
        }

        val parsedTracks = mutableListOf<YouTubeSearchResult>()
        val seen = HashSet<String>()
        var hasSnip = false
        var hasDrm = false
        var hasBlock = false
        for (id in orderedIds) {
            val t = fullById[id] ?: continue
            val reason = getTrackUnavailableReason(t)
            when (reason) {
                "Go+" -> hasSnip = true
                "DRM" -> hasDrm = true
                "Región" -> hasBlock = true
            }
            if (reason != null && !includeUnavailable) continue
            val parsed = parseTrackToSearchResult(
                track = t,
                fallbackArtist = uploader,
                requirePlayable = false,
                unavailableReason = reason
            ) ?: continue
            if (seen.add(parsed.url)) {
                parsedTracks.add(
                    if (parsed.thumbnailUrl == null && bannerUrl != null) {
                        parsed.copy(thumbnailUrl = bannerUrl)
                    } else {
                        parsed
                    }
                )
            }
        }

        if (parsedTracks.isEmpty()) {
            val msg = when {
                hydrateFailed && missingIds.isNotEmpty() ->
                    "No se pudieron cargar las pistas del set"
                hasDrm && !hasSnip && !hasBlock ->
                    "Las pistas de este álbum están protegidas por DRM (solo app oficial de SoundCloud)"
                hasSnip && !hasDrm && !hasBlock ->
                    "Solo para SoundCloud Go+ (sin pistas gratuitas en este set)"
                hasBlock && !hasSnip && !hasDrm ->
                    "Este set no está disponible en tu región"
                hasDrm ->
                    "Este set no tiene pistas reproducibles sin DRM"
                else ->
                    "Este set no tiene pistas gratuitas reproducibles"
            }
            return Result.failure(IOException(msg))
        }

        val resolvedBanner = bannerUrl ?: parsedTracks.firstNotNullOfOrNull { it.thumbnailUrl }
        return Result.success(
            YouTubePlaylistResult(
                title = title,
                uploader = uploader,
                bannerUrl = resolvedBanner,
                tracks = parsedTracks
            )
        )
    }

    private fun parseUserLikes(
        userObj: JSONObject,
        maxItems: Int = 500
    ): Result<YouTubePlaylistResult> {
        val uid = userObj.optLong("id", 0L)
        if (uid <= 0L) {
            return Result.failure(IOException("Perfil de SoundCloud inválido"))
        }
        val username = cleanArtistDisplayName(userObj.optString("username", ""))
            .ifBlank { "SoundCloud" }
        val avatarUrl = upgradeArtworkUrl(
            userObj.optNonNullString("avatar_url")
        )

        val collected = mutableListOf<YouTubeSearchResult>()
        val seen = HashSet<String>()
        var nextUrl: String? = "$API_BASE/users/$uid/track_likes?limit=50"
        var pages = 0

        while (nextUrl != null && collected.size < maxItems && pages < 10) {
            val obj = apiGetJson(nextUrl)
            val coll = obj.optJSONArray("collection") ?: JSONArray()
            var added = 0
            for (i in 0 until coll.length()) {
                val item = coll.optJSONObject(i) ?: continue
                val trackObj = item.optJSONObject("track") ?: item
                val parsed = parseTrackToSearchResult(
                    trackObj,
                    fallbackArtist = username,
                    requirePlayable = true
                ) ?: continue
                if (seen.add(parsed.url)) {
                    collected.add(parsed)
                    added++
                    if (collected.size >= maxItems) break
                }
            }
            if (added == 0 && coll.length() == 0) break
            nextUrl = obj.optNonNullString("next_href")
            pages++
        }

        if (collected.isEmpty()) {
            return Result.failure(IOException("No se encontraron Me gusta públicos reproducibles en SoundCloud"))
        }

        return Result.success(
            YouTubePlaylistResult(
                title = "Me gusta de $username",
                uploader = username,
                bannerUrl = collected.firstOrNull()?.thumbnailUrl ?: avatarUrl,
                tracks = collected
            )
        )
    }

    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "SoundCloud",
        includeUnavailable: Boolean = false
    ): Result<YouTubePlaylistResult> = withContext(Dispatchers.IO) {
        try {
            withTimeout(30_000L) {
                val obj = apiGetJson("/resolve", mapOf("url" to playlistUrl))
                if (obj.optString("kind", "") != "playlist") {
                    return@withTimeout Result.failure(IOException("El enlace no corresponde a un álbum o set"))
                }
                parsePlaylistObject(obj, fallbackArtist, includeUnavailable = includeUnavailable)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Importa un set/álbum de SoundCloud (/sets/...) o los "Me gusta" públicos
     * a partir de la URL de perfil (https://soundcloud.com/usuario) o /likes.
     */
    suspend fun extractPlaylistOrLikes(
        url: String,
        fallbackArtist: String = "SoundCloud"
    ): Result<YouTubePlaylistResult> = withContext(Dispatchers.IO) {
        try {
            withTimeout(45_000L) {
                val cleanBase = url.trim()
                    .substringBefore('?')
                    .substringBefore('#')
                    .trimEnd('/')
                    .replace(Regex("/likes$", RegexOption.IGNORE_CASE), "")
                if (Regex("^https?://(?:m\\.)?soundcloud\\.com/you(?:/.*)?$", RegexOption.IGNORE_CASE).matches(cleanBase)) {
                    return@withTimeout Result.failure(
                        IOException("Usa el enlace real de tu perfil (soundcloud.com/tu-usuario), no /you/likes")
                    )
                }
                val obj = apiGetJson("/resolve", mapOf("url" to cleanBase))
                when (obj.optString("kind", "")) {
                    "playlist" -> parsePlaylistObject(obj, fallbackArtist)
                    "user" -> parseUserLikes(obj)
                    else -> Result.failure(
                        IOException("Pega un enlace de perfil, /likes o set (/sets/...) de SoundCloud")
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun isPlaylistOrSetUrl(url: String): Boolean = withContext(Dispatchers.IO) {
        if (!NetworkClient.isSoundCloudUrl(url)) return@withContext false
        if (url.contains("/sets/", ignoreCase = true)) return@withContext true
        if (url.contains("on.soundcloud.com", ignoreCase = true)) {
            val resolved = withTimeoutOrNull(8_000L) {
                runCatching { apiGetJson("/resolve", mapOf("url" to url)).optString("kind", "") }.getOrNull()
            }
            return@withContext resolved == "playlist"
        }
        false
    }

    private fun normalizeArtistText(raw: String): String =
        cleanArtistDisplayName(raw)
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()

    private fun matchesExcludedArtist(text: String, excludedNorm: String): Boolean {
        if (excludedNorm.length < 2) return false
        val norm = normalizeArtistText(text)
        if (norm.isBlank()) return false
        if (norm == excludedNorm) return true
        val regex = Regex("""(?:^|[^\p{L}\p{N}])${Regex.escape(excludedNorm)}(?:$|[^\p{L}\p{N}])""")
        return regex.containsMatchIn(norm)
    }

    private fun primaryArtistKey(uploader: String): String =
        normalizeArtistText(uploader)
            .split(Regex("""\s*(?:,|&|\by\b|\band\b|\bfeat\.?\b|\bft\.?\b|\bx\b)\s*"""))
            .firstOrNull()
            ?.trim()
            .orEmpty()
            .ifBlank { normalizeArtistText(uploader) }

    private fun appendWithVariety(
        source: List<YouTubeSearchResult>,
        target: MutableList<YouTubeSearchResult>,
        seenKeys: MutableSet<String>,
        artistCounts: MutableMap<String, Int>,
        maxTotal: Int,
        maxPerArtist: Int,
        excludedArtistNorm: String? = null
    ) {
        for (song in source) {
            if (target.size >= maxTotal) break
            val key = NetworkClient.buildCacheKey(song.url) ?: song.url
            if (key in seenKeys) continue
            if (excludedArtistNorm != null &&
                (matchesExcludedArtist(song.uploader, excludedArtistNorm) ||
                    matchesExcludedArtist(song.title, excludedArtistNorm))
            ) {
                continue
            }
            val aKey = primaryArtistKey(song.uploader)
            val count = artistCounts[aKey] ?: 0
            if (count >= maxPerArtist) continue

            if (seenKeys.add(key)) {
                artistCounts[aKey] = count + 1
                target.add(song)
            }
        }
    }

    suspend fun buildPersonalizedHomeFeed(
        seedTrackUrls: List<String>,
        discoveryArtistCandidates: List<String>,
        recentlyExcludedUrls: Set<String>,
        favoriteUrls: Set<String>
    ): Result<YouTubeHomeFeed> = withContext(Dispatchers.IO) {
        try {
            withTimeout(28_000L) {
                supervisorScope {
                    val globalExcluded = HashSet<String>()
                    (recentlyExcludedUrls + favoriteUrls + seedTrackUrls).forEach { u ->
                        NetworkClient.buildCacheKey(u)?.let { globalExcluded.add(it) }
                        globalExcluded.add(u)
                    }

                    // 1. Pistas relacionadas desde semillas
                    val distinctSeeds = seedTrackUrls.distinct().take(3)
                    val relatedDeferreds = distinctSeeds.map { seedUrl ->
                        async {
                            runCatching {
                                val trackObj = resolveTrackObjectByUrl(seedUrl)
                                val tid = trackObj.optLong("id", 0L)
                                if (tid <= 0L) return@runCatching emptyList<YouTubeSearchResult>()
                                val relObj = apiGetJson("/tracks/$tid/related", mapOf("limit" to "25"))
                                val coll = relObj.optJSONArray("collection") ?: JSONArray()
                                buildList {
                                    for (i in 0 until coll.length()) {
                                        val t = coll.optJSONObject(i) ?: continue
                                        parseTrackToSearchResult(t, requirePlayable = true)?.let(::add)
                                    }
                                }
                            }.getOrDefault(emptyList())
                        }
                    }

                    // 2. Descubrimiento "Porque escuchaste a <artista>" sin incluir al artista semilla
                    val discoveryDeferred = async {
                        for (candidateName in discoveryArtistCandidates.take(3)) {
                            val cleanCandidate = cleanArtistDisplayName(candidateName).trim()
                            if (cleanCandidate.length < 2) continue
                            val resolved = runCatching { resolveUserId(cleanCandidate, null) }.getOrNull() ?: continue
                            val (uid, officialName) = resolved
                            val excludedNorm = normalizeArtistText(officialName)

                            val relArtists = runCatching {
                                val relObj = apiGetJson("/users/$uid/relatedartists", mapOf("limit" to "12"))
                                val coll = relObj.optJSONArray("collection") ?: JSONArray()
                                buildList {
                                    val seenU = HashSet<Long>()
                                    seenU.add(uid)
                                    for (i in 0 until coll.length()) {
                                        val u = coll.optJSONObject(i) ?: continue
                                        val relId = u.optLong("id", 0L)
                                        if (relId <= 0L || !seenU.add(relId)) continue
                                        val artistRes = parseUserToArtistResult(u) ?: continue
                                        if (!matchesExcludedArtist(artistRes.name, excludedNorm)) {
                                            add(relId to artistRes)
                                        }
                                    }
                                }
                            }.getOrDefault(emptyList())

                            if (relArtists.isEmpty()) continue

                            val sampled = relArtists.shuffled().take(6)
                            val topTracksPerArtist = sampled.map { (relId, relArtist) ->
                                async {
                                    runCatching {
                                        val obj = apiGetJson("/users/$relId/tracks", mapOf("limit" to "8"))
                                        val coll = obj.optJSONArray("collection") ?: JSONArray()
                                        buildList {
                                            for (i in 0 until coll.length()) {
                                                val t = coll.optJSONObject(i) ?: continue
                                                val parsed = parseTrackToSearchResult(
                                                    t,
                                                    fallbackArtist = relArtist.name,
                                                    requirePlayable = true
                                                ) ?: continue
                                                add(parsed)
                                                if (size >= 3) break
                                            }
                                        }
                                    }.getOrDefault(emptyList())
                                }
                            }.map { it.await() }

                            val interleaved = mutableListOf<YouTubeSearchResult>()
                            val maxLen = topTracksPerArtist.maxOfOrNull { it.size } ?: 0
                            for (round in 0 until maxLen) {
                                for (list in topTracksPerArtist) {
                                    if (round < list.size) interleaved.add(list[round])
                                }
                            }

                            val discoverySongs = mutableListOf<YouTubeSearchResult>()
                            val discSeen = globalExcluded.toMutableSet()
                            val discArtistCounts = mutableMapOf<String, Int>()
                            appendWithVariety(
                                source = interleaved,
                                target = discoverySongs,
                                seenKeys = discSeen,
                                artistCounts = discArtistCounts,
                                maxTotal = 12,
                                maxPerArtist = 2,
                                excludedArtistNorm = excludedNorm
                            )

                            if (discoverySongs.isNotEmpty() || relArtists.isNotEmpty()) {
                                return@async Triple(
                                    officialName,
                                    discoverySongs,
                                    relArtists.map { it.second }.take(8)
                                )
                            }
                        }
                        null
                    }

                    val relatedPools = relatedDeferreds.map { it.await() }
                    val discovery = discoveryDeferred.await()

                    val feedSeen = globalExcluded.toMutableSet()
                    val becauseArtist = discovery?.first
                    val becauseSongs = discovery?.second.orEmpty()
                    val relatedArtists = discovery?.third.orEmpty()
                    becauseSongs.forEach { s ->
                        NetworkClient.buildCacheKey(s.url)?.let { feedSeen.add(it) }
                        feedSeen.add(s.url)
                    }

                    val quickPicks = mutableListOf<YouTubeSearchResult>()
                    val quickCounts = mutableMapOf<String, Int>()
                    val primaryPool = relatedPools.firstOrNull().orEmpty()
                    appendWithVariety(primaryPool, quickPicks, feedSeen, quickCounts, 12, 2)
                    if (quickPicks.size < 8 && relatedPools.size > 1) {
                        appendWithVariety(relatedPools[1], quickPicks, feedSeen, quickCounts, 12, 2)
                    }

                    val morePool = mutableListOf<YouTubeSearchResult>()
                    val restPools = relatedPools.drop(1)
                    val maxLen = restPools.maxOfOrNull { it.size } ?: 0
                    for (i in 0 until maxLen) {
                        for (list in restPools) {
                            if (i < list.size) morePool.add(list[i])
                        }
                    }
                    morePool.addAll(primaryPool)

                    val moreForYou = mutableListOf<YouTubeSearchResult>()
                    val moreCounts = mutableMapOf<String, Int>()
                    appendWithVariety(morePool, moreForYou, feedSeen, moreCounts, 14, 2)

                    if (quickPicks.isEmpty() && becauseSongs.isEmpty() && moreForYou.isEmpty()) {
                        return@supervisorScope Result.failure(IOException("Sin recomendaciones disponibles en SoundCloud"))
                    }

                    Result.success(
                        YouTubeHomeFeed(
                            generatedAtMs = System.currentTimeMillis(),
                            quickPicks = quickPicks,
                            becauseArtistName = becauseArtist,
                            becauseArtistSongs = becauseSongs,
                            relatedArtists = relatedArtists,
                            moreForYou = moreForYou
                        )
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
