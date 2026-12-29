package com.example.musiczui.data.storage

import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import kotlin.math.pow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class AffinityEntry(
    val key: String,
    val displayName: String,
    val score: Double,
    val plays: Int,
    val skips: Int,
    val lastUpdatedMs: Long,
    val extra: String = ""
)

internal class DiscoveryPersistenceStore(
    private val uiPrefsProvider: () -> SharedPreferences,
    private val dataStore: DataStore<Preferences>
) {
    private val uiPrefs: SharedPreferences
        get() = uiPrefsProvider()

    fun getSavedYtQuerySync(): String = uiPrefs.getString("last_yt_query", "") ?: ""

    fun getSavedYtResultsSync(): List<YouTubeSearchResult> =
        ModelJsonCodec.parseYouTubeResultsJson(uiPrefs.getString("last_yt_results_json", "") ?: "")

    fun getSavedYtArtistSync(): YouTubeArtistResult? =
        ModelJsonCodec.parseArtistJson(uiPrefs.getString("last_yt_artist_json", null))

    fun saveYtQueryOnlySync(query: String) {
        uiPrefs.edit().putString("last_yt_query", query).apply()
    }

    fun saveYouTubeSearchStateSync(
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) = saveSearchStateByPrefix("last_yt", query, artist, results)

    private fun getSavedArtistByPrefix(key: String): YouTubeArtistResult? =
        ModelJsonCodec.parseArtistJson(uiPrefs.getString(key, null))

    private fun saveSearchStateByPrefix(
        prefix: String,
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) {
        val artistJson = artist?.let { ModelJsonCodec.artistToJson(it).toString() }
        val trimmedResults = results.take(25)
        uiPrefs.edit().apply {
            putString("${prefix}_query", query)
            if (artistJson != null) putString("${prefix}_artist_json", artistJson) else remove("${prefix}_artist_json")
            putString("${prefix}_results_json", ModelJsonCodec.youTubeResultsToJsonArray(trimmedResults).toString())
        }.apply()
    }

    fun getSavedScQuerySync(): String = uiPrefs.getString("last_sc_query", "") ?: ""

    fun getSavedScResultsSync(): List<YouTubeSearchResult> =
        ModelJsonCodec.parseYouTubeResultsJson(uiPrefs.getString("last_sc_results_json", "") ?: "")

    fun getSavedScArtistSync(): YouTubeArtistResult? = getSavedArtistByPrefix("last_sc_artist_json")

    fun saveScQueryOnlySync(query: String) {
        uiPrefs.edit().putString("last_sc_query", query).apply()
    }

    fun saveSoundCloudSearchStateSync(
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) = saveSearchStateByPrefix("last_sc", query, artist, results)

    fun getRecentSoundCloudSongsSync(): List<YouTubeSearchResult> =
        ModelJsonCodec.parseYouTubeResultsJson(uiPrefs.getString("sc_recent_songs_json", "") ?: "")

    @Synchronized
    fun addRecentSoundCloudSongSync(item: YouTubeSearchResult): List<YouTubeSearchResult> {
        val currentList = getRecentSoundCloudSongsSync().toMutableList()
        currentList.removeAll { it.url == item.url }
        currentList.add(0, item)
        val trimmed = currentList.take(30)
        uiPrefs.edit()
            .putString("sc_recent_songs_json", ModelJsonCodec.youTubeResultsToJsonArray(trimmed).toString())
            .apply()
        return trimmed
    }

    fun clearRecentSoundCloudSongsSync() {
        uiPrefs.edit().remove("sc_recent_songs_json").apply()
    }

    val recentYouTubeSongsFlow: Flow<List<YouTubeSearchResult>> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_RECENT_YT_SONGS_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson -> ModelJsonCodec.parseYouTubeResultsJson(rawJson) }

    suspend fun addRecentYouTubeSong(item: YouTubeSearchResult) {
        dataStore.edit { prefs ->
            val raw = prefs[SettingsDataStore.KEY_RECENT_YT_SONGS_JSON] ?: "[]"
            val currentList = ModelJsonCodec.parseYouTubeResultsJson(raw).toMutableList()

            currentList.removeAll { it.url == item.url }
            currentList.add(0, item)
            val trimmed = currentList.take(30)

            prefs[SettingsDataStore.KEY_RECENT_YT_SONGS_JSON] =
                ModelJsonCodec.youTubeResultsToJsonArray(trimmed).toString()
        }
    }

    suspend fun clearRecentYouTubeSongs() {
        dataStore.edit { prefs ->
            prefs.remove(SettingsDataStore.KEY_RECENT_YT_SONGS_JSON)
        }
    }

    // --- RECOMENDACIONES PERSONALES (AFINIDAD LOCAL, ROTACIÓN Y CACHÉ DE FEED) ---

    private fun normalizeAffinityArtist(raw: String): String? {
        val cleaned = raw
            .replace(Regex("(?i)\\s*-\\s*topic$"), "")
            .replace(Regex("(?i)\\s*vevo$"), "")
            .split(Regex("""\s*(?:,|&|\by\b|\band\b|\bfeat\.?\b|\bft\.?\b)\s*"""))
            .firstOrNull()
            ?.trim()
            .orEmpty()
        if (cleaned.length < 2) return null
        val lower = cleaned.lowercase()
        if (lower in setOf("varios", "desconocido", "unknown", "artista", "youtube music", "youtube", "audio de youtube")) {
            return null
        }
        return cleaned
    }

    private fun decayedScore(score: Double, lastUpdatedMs: Long, nowMs: Long): Double {
        val ageDays = ((nowMs - lastUpdatedMs).coerceAtLeast(0L)).toDouble() / (24.0 * 60.0 * 60.0 * 1000.0)
        return score * 0.5.pow(ageDays / 14.0)
    }

    private fun parseAffinityArray(raw: String): MutableList<AffinityEntry> {
        if (raw.isBlank()) return mutableListOf()
        val out = mutableListOf<AffinityEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key", "")
                val name = obj.optString("name", "")
                if (key.isBlank() || name.isBlank()) continue
                out.add(
                    AffinityEntry(
                        key = key,
                        displayName = name,
                        score = obj.optDouble("score", 0.0),
                        plays = obj.optInt("plays", 0),
                        skips = obj.optInt("skips", 0),
                        lastUpdatedMs = obj.optLong("lastMs", 0L),
                        extra = obj.optString("extra", "")
                    )
                )
            }
        } catch (_: Exception) {}
        return out
    }

    private fun affinityListToJson(list: List<AffinityEntry>): String {
        val arr = JSONArray()
        for (e in list) {
            arr.put(
                JSONObject().apply {
                    put("key", e.key)
                    put("name", e.displayName)
                    put("score", e.score)
                    put("plays", e.plays)
                    put("skips", e.skips)
                    put("lastMs", e.lastUpdatedMs)
                    put("extra", e.extra)
                }
            )
        }
        return arr.toString()
    }

    @Synchronized
    private fun recordAffinitySignalForPrefix(
        prefix: String,
        artistRaw: String,
        trackKey: String?,
        trackTitle: String?,
        trackExtra: String?,
        deltaScore: Double,
        isPlay: Boolean,
        isSkip: Boolean
    ) {
        val now = System.currentTimeMillis()
        val editor = uiPrefs.edit()

        val cleanArtist = normalizeAffinityArtist(artistRaw)
        if (cleanArtist != null) {
            val aKey = cleanArtist.lowercase()
            val prefKey = "${prefix}_artist_affinity_json"
            val artists = parseAffinityArray(uiPrefs.getString(prefKey, "") ?: "")
            val idx = artists.indexOfFirst { it.key == aKey }
            if (idx >= 0) {
                val prev = artists[idx]
                val decayed = decayedScore(prev.score, prev.lastUpdatedMs, now)
                artists[idx] = prev.copy(
                    displayName = cleanArtist,
                    score = (decayed + deltaScore).coerceIn(-10.0, 200.0),
                    plays = prev.plays + if (isPlay) 1 else 0,
                    skips = prev.skips + if (isSkip) 1 else 0,
                    lastUpdatedMs = now
                )
            } else {
                artists.add(
                    AffinityEntry(
                        key = aKey,
                        displayName = cleanArtist,
                        score = deltaScore.coerceIn(-10.0, 200.0),
                        plays = if (isPlay) 1 else 0,
                        skips = if (isSkip) 1 else 0,
                        lastUpdatedMs = now
                    )
                )
            }
            val trimmedArtists = artists
                .sortedByDescending { decayedScore(it.score, it.lastUpdatedMs, now) }
                .take(60)
            editor.putString(prefKey, affinityListToJson(trimmedArtists))
        }

        if (!trackKey.isNullOrBlank()) {
            val prefKey = "${prefix}_track_affinity_json"
            val tracks = parseAffinityArray(uiPrefs.getString(prefKey, "") ?: "")
            val idx = tracks.indexOfFirst { it.key == trackKey }
            val safeTitle = trackTitle?.takeIf { it.isNotBlank() } ?: trackKey
            val resolvedExtra = trackExtra?.takeIf { it.isNotBlank() } ?: cleanArtist ?: ""
            if (idx >= 0) {
                val prev = tracks[idx]
                val decayed = decayedScore(prev.score, prev.lastUpdatedMs, now)
                tracks[idx] = prev.copy(
                    displayName = safeTitle,
                    score = (decayed + deltaScore).coerceIn(-10.0, 200.0),
                    plays = prev.plays + if (isPlay) 1 else 0,
                    skips = prev.skips + if (isSkip) 1 else 0,
                    lastUpdatedMs = now,
                    extra = resolvedExtra.ifBlank { prev.extra }
                )
            } else {
                tracks.add(
                    AffinityEntry(
                        key = trackKey,
                        displayName = safeTitle,
                        score = deltaScore.coerceIn(-10.0, 200.0),
                        plays = if (isPlay) 1 else 0,
                        skips = if (isSkip) 1 else 0,
                        lastUpdatedMs = now,
                        extra = resolvedExtra
                    )
                )
            }
            val trimmedTracks = tracks
                .sortedByDescending { decayedScore(it.score, it.lastUpdatedMs, now) }
                .take(120)
            editor.putString(prefKey, affinityListToJson(trimmedTracks))
        }

        editor.apply()
    }

    fun recordAffinitySignal(
        artistRaw: String,
        videoId: String?,
        trackTitle: String?,
        deltaScore: Double,
        isPlay: Boolean = false,
        isSkip: Boolean = false
    ) = recordAffinitySignalForPrefix("yt", artistRaw, videoId, trackTitle, null, deltaScore, isPlay, isSkip)

    fun recordSoundCloudAffinitySignal(
        artistRaw: String,
        trackUrl: String?,
        trackTitle: String?,
        deltaScore: Double,
        isPlay: Boolean = false,
        isSkip: Boolean = false
    ) = recordAffinitySignalForPrefix("sc", artistRaw, trackUrl, trackTitle, trackUrl, deltaScore, isPlay, isSkip)

    private fun getTopAffinityArtistsForPrefix(prefix: String, limit: Int): List<String> {
        val now = System.currentTimeMillis()
        return parseAffinityArray(uiPrefs.getString("${prefix}_artist_affinity_json", "") ?: "")
            .filter { decayedScore(it.score, it.lastUpdatedMs, now) > 0.2 }
            .sortedByDescending { decayedScore(it.score, it.lastUpdatedMs, now) }
            .map { it.displayName }
            .take(limit)
    }

    private fun getTopAffinityTrackKeysForPrefix(prefix: String, limit: Int): List<String> {
        val now = System.currentTimeMillis()
        return parseAffinityArray(uiPrefs.getString("${prefix}_track_affinity_json", "") ?: "")
            .filter { decayedScore(it.score, it.lastUpdatedMs, now) > 0.2 }
            .sortedByDescending { decayedScore(it.score, it.lastUpdatedMs, now) }
            .map { it.key }
            .take(limit)
    }

    fun getTopAffinityArtists(limit: Int = 15): List<String> = getTopAffinityArtistsForPrefix("yt", limit)

    fun getTopAffinityVideoIds(limit: Int = 10): List<String> = getTopAffinityTrackKeysForPrefix("yt", limit)

    fun getTopScAffinityArtists(limit: Int = 15): List<String> = getTopAffinityArtistsForPrefix("sc", limit)

    fun getTopScAffinityTrackUrls(limit: Int = 10): List<String> = getTopAffinityTrackKeysForPrefix("sc", limit)

    private fun getRecentDiscoverySeedsForPrefix(prefix: String): List<String> {
        val raw = uiPrefs.getString("${prefix}_recent_discovery_seeds", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun pushDiscoverySeedForPrefix(prefix: String, artistName: String) {
        val trimmed = artistName.trim()
        if (trimmed.isBlank()) return
        val updated = getRecentDiscoverySeedsForPrefix(prefix).toMutableList()
        updated.removeAll { it.equals(trimmed, ignoreCase = true) }
        updated.add(0, trimmed)
        val arr = JSONArray()
        updated.take(6).forEach { arr.put(it) }
        uiPrefs.edit().putString("${prefix}_recent_discovery_seeds", arr.toString()).apply()
    }

    fun getRecentDiscoverySeeds(): List<String> = getRecentDiscoverySeedsForPrefix("yt")

    fun pushDiscoverySeed(artistName: String) = pushDiscoverySeedForPrefix("yt", artistName)

    fun getRecentScDiscoverySeeds(): List<String> = getRecentDiscoverySeedsForPrefix("sc")

    fun pushScDiscoverySeed(artistName: String) = pushDiscoverySeedForPrefix("sc", artistName)

    private fun getCachedHomeFeedForPrefix(key: String): YouTubeHomeFeed? =
        ModelJsonCodec.parseHomeFeedJson(uiPrefs.getString(key, null))

    private fun saveCachedHomeFeedForPrefix(key: String, feed: YouTubeHomeFeed) {
        uiPrefs.edit().putString(key, ModelJsonCodec.homeFeedToJson(feed).toString()).apply()
    }

    fun getCachedHomeFeedSync(): YouTubeHomeFeed? = getCachedHomeFeedForPrefix("yt_home_feed_json")

    fun saveCachedHomeFeedSync(feed: YouTubeHomeFeed) = saveCachedHomeFeedForPrefix("yt_home_feed_json", feed)

    fun getCachedScHomeFeedSync(): YouTubeHomeFeed? = getCachedHomeFeedForPrefix("sc_home_feed_json")

    fun saveCachedScHomeFeedSync(feed: YouTubeHomeFeed) = saveCachedHomeFeedForPrefix("sc_home_feed_json", feed)
}
