package com.example.musiczui.remote

import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.cleanArtistDisplayName

object FeedVarietyHelper {
    private val VEVO_SUFFIX_REGEX = Regex("""(?i)\s*vevo$""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val ARTIST_SPLIT_REGEX = Regex("""\s*(?:,|&|\by\b|\band\b|\bfeat\.?\b|\bft\.?\b|\bx\b)\s*""")

    fun normalizeArtistText(raw: String): String =
        cleanArtistDisplayName(raw)
            .replace(VEVO_SUFFIX_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .lowercase()

    fun matchesExcludedArtist(text: String, excludedNorm: String): Boolean {
        if (excludedNorm.length < 2) return false
        val normalized = normalizeArtistText(text)
        if (normalized.isBlank()) return false
        if (normalized == excludedNorm) return true
        val boundaryRegex = Regex("""(?:^|[^\p{L}\p{N}])${Regex.escape(excludedNorm)}(?:$|[^\p{L}\p{N}])""")
        return boundaryRegex.containsMatchIn(normalized)
    }

    fun primaryArtistKey(uploader: String): String {
        val norm = normalizeArtistText(uploader)
        return norm
            .split(ARTIST_SPLIT_REGEX)
            .firstOrNull()
            ?.trim()
            .orEmpty()
            .ifBlank { norm }
    }

    fun appendWithVariety(
        source: List<YouTubeSearchResult>,
        target: MutableList<YouTubeSearchResult>,
        seenKeys: MutableSet<String>,
        artistCounts: MutableMap<String, Int>,
        maxTotal: Int,
        maxPerArtist: Int,
        excludedArtistNorm: String? = null,
        keySelector: (YouTubeSearchResult) -> String = { it.url }
    ) {
        for (song in source) {
            if (target.size >= maxTotal) break
            val key = keySelector(song)
            if (key in seenKeys) continue
            if (excludedArtistNorm != null &&
                (matchesExcludedArtist(song.uploader, excludedArtistNorm) ||
                    matchesExcludedArtist(song.title, excludedArtistNorm))
            ) {
                continue
            }
            val aKey = primaryArtistKey(song.uploader)
            val currentCount = artistCounts[aKey] ?: 0
            if (currentCount >= maxPerArtist) continue

            if (seenKeys.add(key)) {
                artistCounts[aKey] = currentCount + 1
                target.add(song)
            }
        }
    }

    fun interleavePools(pools: List<List<YouTubeSearchResult>>): List<YouTubeSearchResult> {
        val maxLen = pools.maxOfOrNull { it.size } ?: 0
        if (maxLen == 0) return emptyList()
        val interleaved = mutableListOf<YouTubeSearchResult>()
        for (round in 0 until maxLen) {
            for (list in pools) {
                if (round < list.size) {
                    interleaved.add(list[round])
                }
            }
        }
        return interleaved
    }
}
