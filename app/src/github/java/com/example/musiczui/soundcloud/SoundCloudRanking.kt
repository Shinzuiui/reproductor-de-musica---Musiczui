package com.example.musiczui.soundcloud

import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.cleanArtistDisplayName
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.log10
import org.json.JSONArray
import org.json.JSONObject

internal data class ArtistCandidateInput(
    val id: Long,
    val username: String,
    val permalink: String,
    val isVerified: Boolean,
    val followersCount: Long,
    val trackCount: Long
)

internal data class TrackCandidateInput(
    val title: String,
    val artistUsername: String,
    val isArtistVerified: Boolean,
    val artistFollowersCount: Long,
    val playbackCount: Long,
    val likesCount: Long,
    val durationMs: Long
)

internal object SoundCloudRanking {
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
    private val MIX_QUERY_TERMS = listOf("mix", "set", "session", "radio", "boiler room", "podcast")

    fun normalizeSearchText(raw: String): String {
        val decomposed = Normalizer.normalize(
            cleanArtistDisplayName(raw),
            Normalizer.Form.NFD
        )
        return DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase()
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTISPACE_REGEX, " ")
            .trim()
    }

    fun normalizeToken(token: String): String = TOKEN_SYNONYMS[token] ?: token

    fun tokenizeForMatch(normalized: String): Set<String> {
        if (normalized.isBlank()) return emptySet()
        return normalized.split(' ')
            .filter { it.isNotBlank() }
            .map(::normalizeToken)
            .toSet()
    }

    fun containsTerm(haystackNorm: String, term: String): Boolean {
        if (haystackNorm.isBlank() || term.isBlank()) return false
        return if (' ' in term) {
            haystackNorm.contains(term)
        } else {
            Regex("""(?:^| )${Regex.escape(term)}(?:$| )""").containsMatchIn(haystackNorm)
        }
    }

    fun queryWantsMix(queryNorm: String): Boolean =
        MIX_QUERY_TERMS.any { containsTerm(queryNorm, it) }

    fun buildDedupTitleKey(rawTitle: String, artistName: String): String {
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

    fun scoreArtist(candidate: ArtistCandidateInput, query: String): Double {
        if (candidate.id <= 0L) return -10_000.0
        val usernameRaw = candidate.username.trim()
        if (usernameRaw.isBlank()) return -10_000.0

        val qNorm = normalizeSearchText(query)
        val qTokens = tokenizeForMatch(qNorm)
        val uNorm = normalizeSearchText(usernameRaw)
        val permNorm = normalizeSearchText(candidate.permalink.replace('-', ' ').replace('_', ' '))
        val permCompact = candidate.permalink.lowercase().replace(Regex("[^a-z0-9]"), "")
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

        if (candidate.isVerified) {
            score += 80.0
        }

        val followers = candidate.followersCount.coerceAtLeast(0L)
        val trackCount = candidate.trackCount.coerceAtLeast(0L)
        score += log10(followers.toDouble() + 1.0) * 18.0
        score += if (trackCount > 0L) {
            25.0 + log10(trackCount.toDouble() + 1.0) * 4.0
        } else {
            -60.0
        }

        if (!candidate.isVerified) {
            val combinedUser = "$uNorm $permNorm"
            for (term in SPAM_USER_TERMS) {
                if (containsTerm(combinedUser, term) && !containsTerm(qNorm, term)) {
                    score -= 45.0
                }
            }
        }
        return score
    }

    fun scoreArtistCandidate(user: JSONObject, query: String): Double =
        scoreArtist(
            candidate = ArtistCandidateInput(
                id = user.optLong("id", 0L),
                username = user.optString("username", ""),
                permalink = user.optString("permalink", ""),
                isVerified = user.optBoolean("verified", false),
                followersCount = user.optLong("followers_count", 0L),
                trackCount = user.optLong("track_count", 0L)
            ),
            query = query
        )

    fun pickBestArtistObject(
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

    fun trackPopularityValue(playbackCount: Long, likesCount: Long): Double {
        val plays = playbackCount.coerceAtLeast(0L).toDouble()
        val likes = likesCount.coerceAtLeast(0L).toDouble()
        return plays + likes * 20.0
    }

    fun trackPopularityValue(track: JSONObject): Double =
        trackPopularityValue(
            playbackCount = track.optLong("playback_count", 0L),
            likesCount = track.optLong("likes_count", 0L)
        )

    fun scoreTrack(
        candidate: TrackCandidateInput,
        queryNorm: String,
        queryTokens: Set<String>,
        queryWantsMix: Boolean
    ): Double {
        val titleRaw = candidate.title.trim()
        val artistRaw = candidate.artistUsername
        val isVerified = candidate.isArtistVerified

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

        val plays = candidate.playbackCount.coerceAtLeast(0L)
        val likes = candidate.likesCount.coerceAtLeast(0L)
        val followers = candidate.artistFollowersCount.coerceAtLeast(0L)
        score += log10(plays.toDouble() + 1.0) * 14.0
        score += log10(likes.toDouble() + 1.0) * 8.0
        score += log10(followers.toDouble() + 1.0) * 6.0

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
        for (term in VERSION_EDIT_WORDS) {
            if (containsTerm(titleNorm, term) && !containsTerm(queryNorm, term) && !containsTerm(queryNorm, "flip")) {
                score -= if (isVerified) 38.0 else 44.0
            }
        }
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

        val durationMs = candidate.durationMs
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

    fun scoreTrackCandidate(
        track: JSONObject,
        queryNorm: String,
        queryTokens: Set<String>,
        queryWantsMix: Boolean
    ): Double {
        val user = track.optJSONObject("user")
        return scoreTrack(
            candidate = TrackCandidateInput(
                title = track.optString("title", ""),
                artistUsername = user?.optString("username", "").orEmpty(),
                isArtistVerified = user?.optBoolean("verified", false) ?: false,
                artistFollowersCount = user?.optLong("followers_count", 0L) ?: 0L,
                playbackCount = track.optLong("playback_count", 0L),
                likesCount = track.optLong("likes_count", 0L),
                durationMs = track.optLong("duration", 0L)
            ),
            queryNorm = queryNorm,
            queryTokens = queryTokens,
            queryWantsMix = queryWantsMix
        )
    }

    fun releaseSortPriority(isAlbum: Boolean, setType: String, trackCount: Int): Int {
        val emptyPenalty = if (trackCount <= 0) 10 else 0
        val typeLower = setType.lowercase()
        val base = when {
            typeLower == "album" || (isAlbum && typeLower != "ep" && typeLower != "single") -> 0
            typeLower == "ep" -> 1
            typeLower == "single" -> 2
            else -> 3
        }
        return base + emptyPenalty
    }

    fun releaseSortPriority(playlist: JSONObject): Int =
        releaseSortPriority(
            isAlbum = playlist.optBoolean("is_album", false),
            setType = playlist.optString("set_type", ""),
            trackCount = playlist.optInt("track_count", 0)
        )

    fun deduplicateTrackResults(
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
}
