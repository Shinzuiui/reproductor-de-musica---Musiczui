package com.example.musiczui.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.musiczui.model.ArtistListeningStat
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.ListeningStats
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.model.TrackListeningStat
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.cleanArtistDisplayName
import kotlin.math.pow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "user_settings")

@Immutable
data class DspSettings(
    val speed: Float = 1.0f,
    val pitchSemiTones: Float = 0.0f,
    val reverbWet: Float = 0.0f,
    val isVinylLinked: Boolean = false,
    val isFormantPreserved: Boolean = false,
    val transientMode: Int = 1, // 0: Crisp (Short Window), 1: Balanced, 2: Smooth
    val reverbRoomSize: Float = 0.55f,
    val reverbLowCutHz: Float = 150f,
    val reverbHighCutHz: Float = 6500f,
    val reverbPreDelayMs: Float = 18f,
    val spatialMode: Int = 0, // 0: Off, 1: Estudio, 2: Sala 3D, 3: HRTF, 4: 8D Orbital
    val spatialIntensity: Float = 0.65f,
    val normalizationEnabled: Boolean = true
)

@Immutable
data class RouteDspProfile(
    val dsp: DspSettings,
    val preAmpGainDb: Float = 0.0f,
    val eqEnabled: Boolean = false,
    val eqBands: List<Int> = emptyList(),
    val bassBoost: Float = 0.0f
)

@Immutable
data class CustomDspPreset(
    val id: String,
    val name: String,
    val dsp: DspSettings,
    val preAmpGainDb: Float = 0.0f
)

@Immutable
data class LastPlayedTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val uriString: String,
    val albumArtUriString: String?,
    val sourceUrl: String?,
    val positionMs: Long
)

class SettingsDataStore(private val context: Context) {

    private val uiPrefs by lazy {
        context.applicationContext.getSharedPreferences("user_ui_state", Context.MODE_PRIVATE)
    }

    fun getSavedTabSync(): Int = uiPrefs.getInt("last_selected_tab", 0).coerceIn(0, 3)

    fun saveSelectedTabSync(tabIndex: Int) {
        uiPrefs.edit().putInt("last_selected_tab", tabIndex.coerceIn(0, 3)).apply()
    }

    fun getSavedThemeIdSync(): String = uiPrefs.getString("spatial_theme_id", "DYNAMIC_ARTWORK") ?: "DYNAMIC_ARTWORK"

    fun saveThemeIdSync(themeId: String) {
        uiPrefs.edit().putString("spatial_theme_id", themeId).apply()
    }

    fun getSavedWaveformZoomLevelSync(): Float {
        return if (uiPrefs.contains("waveform_zoom_level")) {
            uiPrefs.getFloat("waveform_zoom_level", 1f).coerceIn(0f, 1f)
        } else {
            if (uiPrefs.getBoolean("waveform_zoom_mode", true)) 1f else 0f
        }
    }

    fun saveWaveformZoomLevelSync(zoomLevel: Float) {
        uiPrefs.edit().putFloat("waveform_zoom_level", zoomLevel.coerceIn(0f, 1f)).apply()
    }

    fun getSavedArtworkEffectIdSync(): String = uiPrefs.getString("artwork_effect_id", "AURA") ?: "AURA"

    fun saveArtworkEffectIdSync(effectId: String) {
        uiPrefs.edit().putString("artwork_effect_id", effectId).apply()
    }

    fun getSavedPlayerSheetOpenSync(): Boolean = uiPrefs.getBoolean("was_player_sheet_open", false)

    fun savePlayerSheetOpenSync(isOpen: Boolean) {
        uiPrefs.edit().putBoolean("was_player_sheet_open", isOpen).apply()
    }

    fun getSavedPlaybackOriginSync(): PlaybackOrigin? {
        val raw = uiPrefs.getString("last_playback_origin_json", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val kind = PlaybackOriginKind.valueOf(obj.optString("kind", ""))
            val label = obj.optString("label", "").takeIf { it.isNotBlank() } ?: return null
            val playlistId = obj.optNullableString("playlistId")
            val artist = obj.optJSONObject("artist")?.let { a ->
                val n = a.optString("name", "")
                val u = a.optString("url", "")
                if (n.isNotBlank() && u.isNotBlank()) {
                    YouTubeArtistResult(n, u, a.optNullableString("thumbnailUrl"))
                } else null
            }
            val album = obj.optJSONObject("album")?.let { al ->
                val t = al.optString("title", "")
                val u = al.optString("url", "")
                if (t.isNotBlank() && u.isNotBlank()) {
                    YouTubeAlbumResult(
                        title = t,
                        artist = al.optString("artist", ""),
                        url = u,
                        thumbnailUrl = al.optNullableString("thumbnailUrl"),
                        trackCountText = al.optString("trackCountText", "")
                    )
                } else null
            }
            PlaybackOrigin(
                kind = kind,
                label = label,
                playlistId = playlistId,
                artist = artist,
                album = album
            )
        }.getOrNull()
    }

    fun savePlaybackOriginSync(origin: PlaybackOrigin?) {
        if (origin == null) {
            uiPrefs.edit().remove("last_playback_origin_json").apply()
            return
        }
        val obj = JSONObject().apply {
            put("kind", origin.kind.name)
            put("label", origin.label)
            origin.playlistId?.let { put("playlistId", it) }
            origin.artist?.let { a ->
                put("artist", JSONObject().apply {
                    put("name", a.name)
                    put("url", a.url)
                    put("thumbnailUrl", a.thumbnailUrl ?: "")
                })
            }
            origin.album?.let { al ->
                put("album", JSONObject().apply {
                    put("title", al.title)
                    put("artist", al.artist)
                    put("url", al.url)
                    put("thumbnailUrl", al.thumbnailUrl ?: "")
                    put("trackCountText", al.trackCountText)
                })
            }
        }
        uiPrefs.edit().putString("last_playback_origin_json", obj.toString()).apply()
    }

    fun getSavedYtQuerySync(): String = uiPrefs.getString("last_yt_query", "") ?: ""

    fun getSavedYtResultsSync(): List<YouTubeSearchResult> {
        val raw = uiPrefs.getString("last_yt_results_json", "") ?: ""
        return parseYouTubeResultsJson(raw)
    }

    fun getSavedYtArtistSync(): YouTubeArtistResult? {
        val raw = uiPrefs.getString("last_yt_artist_json", null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val name = obj.optString("name", "")
            val url = obj.optString("url", "")
            if (name.isBlank() || url.isBlank()) null
            else YouTubeArtistResult(
                name = name,
                url = url,
                thumbnailUrl = obj.optNullableString("thumbnailUrl")
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveYtQueryOnlySync(query: String) {
        uiPrefs.edit().putString("last_yt_query", query).apply()
    }

    fun saveYouTubeSearchStateSync(
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) = saveSearchStateByPrefix("last_yt", query, artist, results)

    private fun getSavedArtistByPrefix(key: String): YouTubeArtistResult? {
        val raw = uiPrefs.getString(key, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val name = obj.optString("name", "")
            val url = obj.optString("url", "")
            if (name.isBlank() || url.isBlank()) null
            else YouTubeArtistResult(
                name = name,
                url = url,
                thumbnailUrl = obj.optNullableString("thumbnailUrl")
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun saveSearchStateByPrefix(
        prefix: String,
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) {
        val artistJson = artist?.let { a ->
            JSONObject().apply {
                put("name", a.name)
                put("url", a.url)
                put("thumbnailUrl", a.thumbnailUrl ?: "")
            }.toString()
        }
        val trimmedResults = results.take(25)
        uiPrefs.edit().apply {
            putString("${prefix}_query", query)
            if (artistJson != null) putString("${prefix}_artist_json", artistJson) else remove("${prefix}_artist_json")
            putString("${prefix}_results_json", youTubeResultsToJsonArray(trimmedResults).toString())
        }.apply()
    }

    fun getSavedScQuerySync(): String = uiPrefs.getString("last_sc_query", "") ?: ""

    fun getSavedScResultsSync(): List<YouTubeSearchResult> =
        parseYouTubeResultsJson(uiPrefs.getString("last_sc_results_json", "") ?: "")

    fun getSavedScArtistSync(): YouTubeArtistResult? = getSavedArtistByPrefix("last_sc_artist_json")

    fun saveScQueryOnlySync(query: String) {
        uiPrefs.edit().putString("last_sc_query", query).apply()
    }

    fun saveSoundCloudSearchStateSync(
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) = saveSearchStateByPrefix("last_sc", query, artist, results)

    // --- ÁLBUMES / EPs GUARDADOS EN BIBLIOTECA ---

    fun getSavedAlbumsSync(): List<SavedAlbum> {
        val raw = uiPrefs.getString("saved_albums_json", null) ?: return emptyList()
        val out = mutableListOf<SavedAlbum>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url", "").takeIf { it.isNotBlank() } ?: continue
                val title = obj.optString("title", "").takeIf { it.isNotBlank() } ?: continue
                val source = runCatching {
                    MusicSource.valueOf(obj.optString("source", MusicSource.YOUTUBE.name))
                }.getOrDefault(MusicSource.YOUTUBE)
                out.add(
                    SavedAlbum(
                        url = url,
                        title = title,
                        artist = obj.optString("artist", "Artista"),
                        thumbnailUrl = obj.optNullableString("thumbnailUrl"),
                        trackCountText = obj.optString("trackCountText", ""),
                        source = source,
                        isPinned = obj.optBoolean("isPinned", false),
                        savedAtMs = obj.optLong("savedAtMs", 0L)
                    )
                )
            }
        } catch (_: Exception) {}
        return out
    }

    fun saveSavedAlbumsSync(albums: List<SavedAlbum>) {
        val arr = JSONArray()
        for (a in albums) {
            arr.put(JSONObject().apply {
                put("url", a.url)
                put("title", a.title)
                put("artist", a.artist)
                put("thumbnailUrl", a.thumbnailUrl ?: "")
                put("trackCountText", a.trackCountText)
                put("source", a.source.name)
                put("isPinned", a.isPinned)
                put("savedAtMs", a.savedAtMs)
            })
        }
        uiPrefs.edit().putString("saved_albums_json", arr.toString()).apply()
    }

    fun getRecentSoundCloudSongsSync(): List<YouTubeSearchResult> =
        parseYouTubeResultsJson(uiPrefs.getString("sc_recent_songs_json", "") ?: "")

    @Synchronized
    fun addRecentSoundCloudSongSync(item: YouTubeSearchResult): List<YouTubeSearchResult> {
        val currentList = getRecentSoundCloudSongsSync().toMutableList()
        currentList.removeAll { it.url == item.url }
        currentList.add(0, item)
        val trimmed = currentList.take(30)
        uiPrefs.edit().putString("sc_recent_songs_json", youTubeResultsToJsonArray(trimmed).toString()).apply()
        return trimmed
    }

    fun clearRecentSoundCloudSongsSync() {
        uiPrefs.edit().remove("sc_recent_songs_json").apply()
    }

    // --- HISTORIAL GLOBAL UNIFICADO (LOCAL + YOUTUBE + SOUNDCLOUD) ---

    private fun historyEntryKey(song: Song, source: MusicSource): String {
        val remoteKey = NetworkClient.buildCacheKey(song.sourceUrl)
        return if (source == MusicSource.LOCAL || remoteKey == null) {
            "local:${song.id}"
        } else {
            "${source.name.lowercase()}:$remoteKey"
        }
    }

    fun getGlobalHistorySync(): List<GlobalHistoryEntry> {
        val raw = uiPrefs.getString("global_play_history_json", null)
        if (raw.isNullOrBlank()) return emptyList()
        val out = mutableListOf<GlobalHistoryEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val songObj = obj.optJSONObject("song") ?: continue
                val srcName = obj.optString("source", MusicSource.LOCAL.name)
                val source = runCatching { MusicSource.valueOf(srcName) }.getOrDefault(MusicSource.LOCAL)
                val playedAtMs = obj.optLong("playedAtMs", 0L)
                out.add(GlobalHistoryEntry(song = songObj.toSong(), source = source, playedAtMs = playedAtMs))
            }
        } catch (_: Exception) {}
        return out
    }

    @Synchronized
    fun addGlobalHistoryEntrySync(song: Song, source: MusicSource): List<GlobalHistoryEntry> {
        val now = System.currentTimeMillis()
        val newEntry = GlobalHistoryEntry(song = song, source = source, playedAtMs = now)
        val newKey = historyEntryKey(song, source)
        val current = getGlobalHistorySync().toMutableList()
        current.removeAll { historyEntryKey(it.song, it.source) == newKey }
        current.add(0, newEntry)
        val trimmed = current.take(80)
        val arr = JSONArray()
        for (entry in trimmed) {
            arr.put(
                JSONObject().apply {
                    put("song", entry.song.toJsonObject())
                    put("source", entry.source.name)
                    put("playedAtMs", entry.playedAtMs)
                }
            )
        }
        uiPrefs.edit().putString("global_play_history_json", arr.toString()).apply()
        return trimmed
    }

    fun clearGlobalHistorySync() {
        uiPrefs.edit().remove("global_play_history_json").apply()
    }

    // --- ESTADÍSTICAS PERSONALES DE ESCUCHA ("TU RESUMEN") ---

    fun getListeningStatsRawJsonSync(): String = uiPrefs.getString("listening_stats_json", "") ?: ""

    fun saveListeningStatsRawJsonSync(json: String) {
        uiPrefs.edit().putString("listening_stats_json", json).apply()
    }

    fun getListeningStatsSync(): ListeningStats {
        val raw = getListeningStatsRawJsonSync()
        if (raw.isBlank()) return ListeningStats()
        return runCatching {
            val obj = JSONObject(raw)
            val artistsObj = obj.optJSONObject("artists") ?: JSONObject()
            val artists = buildList {
                val keys = artistsObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val a = artistsObj.optJSONObject(k) ?: continue
                    val name = a.optString("name", k)
                    add(
                        ArtistListeningStat(
                            name = name,
                            plays = a.optInt("plays", 0),
                            listeningMs = a.optLong("ms", 0L)
                        )
                    )
                }
            }.sortedWith(compareByDescending<ArtistListeningStat> { it.listeningMs }.thenByDescending { it.plays })

            val tracksObj = obj.optJSONObject("tracks") ?: JSONObject()
            val tracks = buildList {
                val keys = tracksObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val t = tracksObj.optJSONObject(k) ?: continue
                    val src = runCatching { MusicSource.valueOf(t.optString("source", MusicSource.LOCAL.name)) }
                        .getOrDefault(MusicSource.LOCAL)
                    add(
                        TrackListeningStat(
                            key = k,
                            title = t.optString("title", "Desconocida"),
                            artist = t.optString("artist", "Desconocido"),
                            source = src,
                            plays = t.optInt("plays", 0),
                            listeningMs = t.optLong("ms", 0L),
                            thumbnailUrl = t.optNullableString("thumb")
                        )
                    )
                }
            }.sortedWith(compareByDescending<TrackListeningStat> { it.listeningMs }.thenByDescending { it.plays })

            ListeningStats(
                totalListeningMs = obj.optLong("totalMs", 0L),
                localListeningMs = obj.optLong("localMs", 0L),
                youtubeListeningMs = obj.optLong("youtubeMs", 0L),
                soundcloudListeningMs = obj.optLong("soundcloudMs", 0L),
                localPlays = obj.optInt("localPlays", 0),
                youtubePlays = obj.optInt("youtubePlays", 0),
                soundcloudPlays = obj.optInt("soundcloudPlays", 0),
                topArtists = artists.take(20),
                topTracks = tracks.take(20)
            )
        }.getOrDefault(ListeningStats())
    }

    @Synchronized
    fun recordListeningDeltaSync(
        song: Song,
        source: MusicSource,
        deltaMs: Long,
        incrementPlayCount: Boolean
    ) {
        val safeDelta = deltaMs.coerceIn(0L, 60_000L)
        if (safeDelta == 0L && !incrementPlayCount) return

        val root = runCatching {
            val raw = getListeningStatsRawJsonSync()
            if (raw.isNotBlank()) JSONObject(raw) else JSONObject()
        }.getOrDefault(JSONObject())

        root.put("totalMs", root.optLong("totalMs", 0L) + safeDelta)
        when (source) {
            MusicSource.LOCAL -> {
                root.put("localMs", root.optLong("localMs", 0L) + safeDelta)
                if (incrementPlayCount) root.put("localPlays", root.optInt("localPlays", 0) + 1)
            }
            MusicSource.YOUTUBE -> {
                root.put("youtubeMs", root.optLong("youtubeMs", 0L) + safeDelta)
                if (incrementPlayCount) root.put("youtubePlays", root.optInt("youtubePlays", 0) + 1)
            }
            MusicSource.SOUNDCLOUD -> {
                root.put("soundcloudMs", root.optLong("soundcloudMs", 0L) + safeDelta)
                if (incrementPlayCount) root.put("soundcloudPlays", root.optInt("soundcloudPlays", 0) + 1)
            }
        }

        val cleanArtist = cleanArtistDisplayName(song.artist).ifBlank { song.artist }.trim()
        if (cleanArtist.length >= 2) {
            val aKey = cleanArtist.lowercase()
            val artistsObj = root.optJSONObject("artists") ?: JSONObject().also { root.put("artists", it) }
            val aObj = artistsObj.optJSONObject(aKey) ?: JSONObject().put("name", cleanArtist)
            aObj.put("name", cleanArtist)
            aObj.put("ms", aObj.optLong("ms", 0L) + safeDelta)
            if (incrementPlayCount) aObj.put("plays", aObj.optInt("plays", 0) + 1)
            artistsObj.put(aKey, aObj)
        }

        val tKey = historyEntryKey(song, source)
        val tracksObj = root.optJSONObject("tracks") ?: JSONObject().also { root.put("tracks", it) }
        val tObj = tracksObj.optJSONObject(tKey) ?: JSONObject()
        tObj.put("title", song.title)
        tObj.put("artist", cleanArtist)
        tObj.put("source", source.name)
        tObj.put("ms", tObj.optLong("ms", 0L) + safeDelta)
        if (incrementPlayCount) tObj.put("plays", tObj.optInt("plays", 0) + 1)
        song.albumArtUri?.toString()?.takeIf { it.isNotBlank() }?.let { tObj.put("thumb", it) }
        tracksObj.put(tKey, tObj)

        // Mantener tamaño acotado en SharedPreferences (máx. 180 artistas y 250 pistas)
        trimStatsObject(root.optJSONObject("artists"), 180)
        trimStatsObject(root.optJSONObject("tracks"), 250)

        saveListeningStatsRawJsonSync(root.toString())
    }

    private fun trimStatsObject(obj: JSONObject?, maxEntries: Int) {
        if (obj == null || obj.length() <= maxEntries) return
        val entries = mutableListOf<Pair<String, Long>>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optJSONObject(k)
            val score = (v?.optLong("ms", 0L) ?: 0L) + (v?.optInt("plays", 0)?.toLong() ?: 0L) * 30_000L
            entries.add(k to score)
        }
        entries.sortBy { it.second }
        val toRemove = entries.size - maxEntries
        for (i in 0 until toRemove) {
            obj.remove(entries[i].first)
        }
    }

    fun clearListeningStatsSync() {
        uiPrefs.edit().remove("listening_stats_json").apply()
    }

    fun getRawGlobalHistoryJsonSync(): String = uiPrefs.getString("global_play_history_json", "") ?: ""

    fun saveRawGlobalHistoryJsonSync(json: String) {
        uiPrefs.edit().putString("global_play_history_json", json).apply()
    }

    fun getSavedWidgetState(): Triple<String, String, String> = Triple(
        uiPrefs.getString("widget_title", "Musiczui") ?: "Musiczui",
        uiPrefs.getString("widget_artist", "Toca para reproducir") ?: "Toca para reproducir",
        uiPrefs.getString("widget_source", "Listo") ?: "Listo"
    )

    fun saveWidgetState(title: String, artist: String, sourceLabel: String) {
        uiPrefs.edit()
            .putString("widget_title", title)
            .putString("widget_artist", artist)
            .putString("widget_source", sourceLabel)
            .apply()
    }

    // --- RECOMENDACIONES PERSONALES (AFINIDAD LOCAL, ROTACIÓN Y CACHÉ DE FEED) ---

    data class AffinityEntry(
        val key: String,
        val displayName: String,
        val score: Double,
        val plays: Int,
        val skips: Int,
        val lastUpdatedMs: Long,
        val extra: String = ""
    )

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

    private fun artistsToJsonArray(artists: List<YouTubeArtistResult>): JSONArray = JSONArray().apply {
        for (a in artists) {
            put(
                JSONObject().apply {
                    put("name", a.name)
                    put("url", a.url)
                    put("thumbnailUrl", a.thumbnailUrl ?: "")
                }
            )
        }
    }

    private fun parseArtistsJsonArray(arr: JSONArray?): List<YouTubeArtistResult> {
        if (arr == null) return emptyList()
        val out = mutableListOf<YouTubeArtistResult>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "")
            val url = obj.optString("url", "")
            if (name.isBlank() || url.isBlank()) continue
            out.add(
                YouTubeArtistResult(
                    name = name,
                    url = url,
                    thumbnailUrl = obj.optNullableString("thumbnailUrl")
                )
            )
        }
        return out
    }

    private fun getCachedHomeFeedForPrefix(key: String): YouTubeHomeFeed? {
        val raw = uiPrefs.getString(key, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val feed = YouTubeHomeFeed(
                generatedAtMs = obj.optLong("generatedAtMs", 0L),
                quickPicks = parseYouTubeResultsJson(obj.optJSONArray("quickPicks")?.toString() ?: ""),
                becauseArtistName = obj.optNullableString("becauseArtistName"),
                becauseArtistSongs = parseYouTubeResultsJson(obj.optJSONArray("becauseArtistSongs")?.toString() ?: ""),
                relatedArtists = parseArtistsJsonArray(obj.optJSONArray("relatedArtists")),
                moreForYou = parseYouTubeResultsJson(obj.optJSONArray("moreForYou")?.toString() ?: "")
            )
            if (feed.isEmpty) null else feed
        } catch (_: Exception) {
            null
        }
    }

    private fun saveCachedHomeFeedForPrefix(key: String, feed: YouTubeHomeFeed) {
        val obj = JSONObject().apply {
            put("generatedAtMs", feed.generatedAtMs)
            put("quickPicks", youTubeResultsToJsonArray(feed.quickPicks))
            put("becauseArtistName", feed.becauseArtistName ?: "")
            put("becauseArtistSongs", youTubeResultsToJsonArray(feed.becauseArtistSongs))
            put("relatedArtists", artistsToJsonArray(feed.relatedArtists))
            put("moreForYou", youTubeResultsToJsonArray(feed.moreForYou))
        }
        uiPrefs.edit().putString(key, obj.toString()).apply()
    }

    fun getCachedHomeFeedSync(): YouTubeHomeFeed? = getCachedHomeFeedForPrefix("yt_home_feed_json")

    fun saveCachedHomeFeedSync(feed: YouTubeHomeFeed) = saveCachedHomeFeedForPrefix("yt_home_feed_json", feed)

    fun getCachedScHomeFeedSync(): YouTubeHomeFeed? = getCachedHomeFeedForPrefix("sc_home_feed_json")

    fun saveCachedScHomeFeedSync(feed: YouTubeHomeFeed) = saveCachedHomeFeedForPrefix("sc_home_feed_json", feed)

    companion object {
        // DSP Keys
        val KEY_SPEED = floatPreferencesKey("dsp_speed")
        val KEY_PITCH = floatPreferencesKey("dsp_pitch")
        val KEY_REVERB = floatPreferencesKey("dsp_reverb")
        val KEY_REVERB_ROOM = floatPreferencesKey("dsp_reverb_room")
        val KEY_REVERB_LOW_CUT = floatPreferencesKey("dsp_reverb_low_cut")
        val KEY_REVERB_HIGH_CUT = floatPreferencesKey("dsp_reverb_high_cut")
        val KEY_REVERB_PREDELAY = floatPreferencesKey("dsp_reverb_predelay")
        val KEY_SPATIAL_MODE = intPreferencesKey("dsp_spatial_mode")
        val KEY_SPATIAL_INTENSITY = floatPreferencesKey("dsp_spatial_intensity")
        val KEY_VINYL = booleanPreferencesKey("dsp_vinyl")
        val KEY_FORMANT = booleanPreferencesKey("dsp_formant")
        val KEY_TRANSIENT_MODE = intPreferencesKey("dsp_transient_mode")
        val KEY_PREAMP_GAIN = floatPreferencesKey("dsp_preamp_gain_db")
        val KEY_NORMALIZATION_ENABLED = booleanPreferencesKey("dsp_normalization_enabled")
        val KEY_CROSSFADE_SECONDS = intPreferencesKey("player_crossfade_seconds")
        val KEY_AUTO_ROUTE_PROFILES = booleanPreferencesKey("dsp_auto_route_profiles")

        // EQ Keys
        val KEY_EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val KEY_EQ_BANDS = stringPreferencesKey("eq_bands_levels")
        val KEY_BASS_BOOST = floatPreferencesKey("bass_boost_strength")

        // Last Track Keys
        val KEY_LAST_ID = longPreferencesKey("last_song_id")
        val KEY_LAST_TITLE = stringPreferencesKey("last_song_title")
        val KEY_LAST_ARTIST = stringPreferencesKey("last_song_artist")
        val KEY_LAST_URI = stringPreferencesKey("last_song_uri")
        val KEY_LAST_ART_URI = stringPreferencesKey("last_song_art_uri")
        val KEY_LAST_SOURCE_URL = stringPreferencesKey("last_song_source_url")
        val KEY_LAST_POSITION_MS = longPreferencesKey("last_position_ms")

        // Favorites Key (JSON Array)
        val KEY_FAVORITES_JSON = stringPreferencesKey("favorite_songs_json")

        // Queue Keys
        val KEY_QUEUE_JSON = stringPreferencesKey("player_queue_json")
        val KEY_QUEUE_INDEX = intPreferencesKey("player_queue_index")
        val KEY_PENDING_YT_QUEUE_JSON = stringPreferencesKey("pending_youtube_queue_json")
        val KEY_SHUFFLE_ENABLED = booleanPreferencesKey("player_shuffle_enabled")
        val KEY_REPEAT_MODE = intPreferencesKey("player_repeat_mode")

        // Cache Configuration Key
        val KEY_CACHE_MAX_MB = intPreferencesKey("cache_max_mb")

        // Recent YouTube Songs Key (JSON Array)
        val KEY_RECENT_YT_SONGS_JSON = stringPreferencesKey("recent_yt_songs_json")

        // Playlists Key (JSON Array)
        val KEY_PLAYLISTS_JSON = stringPreferencesKey("user_playlists_json")
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.toSong(): Song = Song(
        id = getLong("id"),
        title = getString("title"),
        artist = cleanArtistDisplayName(getString("artist")).ifBlank { getString("artist") },
        uri = Uri.parse(getString("uri")),
        albumArtUri = optNullableString("albumArtUri")?.let { Uri.parse(it) },
        sourceUrl = optNullableString("sourceUrl")
    )

    private fun Song.toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("uri", uri.toString())
        put("albumArtUri", albumArtUri?.toString() ?: "")
        put("sourceUrl", sourceUrl ?: "")
    }

    private fun parseSongsJson(rawJson: String): List<Song> {
        if (rawJson.isBlank()) return emptyList()
        val list = mutableListOf<Song>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                list.add(jsonArray.getJSONObject(i).toSong())
            }
        } catch (_: Exception) {}
        return list
    }

    private fun songsToJsonArray(songs: List<Song>): JSONArray = JSONArray().apply {
        for (song in songs) {
            put(song.toJsonObject())
        }
    }

    private fun JSONObject.toYouTubeSearchResult(): YouTubeSearchResult = YouTubeSearchResult(
        title = getString("title"),
        uploader = cleanArtistDisplayName(getString("uploader")).ifBlank { getString("uploader") },
        url = getString("url"),
        thumbnailUrl = optNullableString("thumbnailUrl"),
        durationText = optString("durationText", "")
    )

    private fun YouTubeSearchResult.toJsonObject(): JSONObject = JSONObject().apply {
        put("title", title)
        put("uploader", uploader)
        put("url", url)
        put("thumbnailUrl", thumbnailUrl ?: "")
        put("durationText", durationText)
    }

    private fun parseYouTubeResultsJson(rawJson: String): List<YouTubeSearchResult> {
        if (rawJson.isBlank()) return emptyList()
        val list = mutableListOf<YouTubeSearchResult>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                list.add(jsonArray.getJSONObject(i).toYouTubeSearchResult())
            }
        } catch (_: Exception) {}
        return list
    }

    private fun youTubeResultsToJsonArray(items: List<YouTubeSearchResult>): JSONArray = JSONArray().apply {
        for (item in items) {
            put(item.toJsonObject())
        }
    }

    val dspSettingsFlow: Flow<DspSettings> = context.dataStore.data.map { prefs ->
        DspSettings(
            speed = prefs[KEY_SPEED] ?: 1.0f,
            pitchSemiTones = prefs[KEY_PITCH] ?: 0.0f,
            reverbWet = prefs[KEY_REVERB] ?: 0.0f,
            isVinylLinked = prefs[KEY_VINYL] ?: false,
            isFormantPreserved = prefs[KEY_FORMANT] ?: false,
            transientMode = prefs[KEY_TRANSIENT_MODE] ?: 1,
            reverbRoomSize = prefs[KEY_REVERB_ROOM] ?: 0.55f,
            reverbLowCutHz = prefs[KEY_REVERB_LOW_CUT] ?: 150f,
            reverbHighCutHz = prefs[KEY_REVERB_HIGH_CUT] ?: 6500f,
            reverbPreDelayMs = prefs[KEY_REVERB_PREDELAY] ?: 18f,
            spatialMode = prefs[KEY_SPATIAL_MODE] ?: 0,
            spatialIntensity = prefs[KEY_SPATIAL_INTENSITY] ?: 0.65f,
            normalizationEnabled = prefs[KEY_NORMALIZATION_ENABLED] ?: true
        )
    }.distinctUntilChanged()

    val crossfadeSecondsFlow: Flow<Int> = context.dataStore.data
        .map { prefs -> (prefs[KEY_CROSSFADE_SECONDS] ?: 0).coerceIn(0, 8) }
        .distinctUntilChanged()

    val autoRouteProfilesFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[KEY_AUTO_ROUTE_PROFILES] ?: false }
        .distinctUntilChanged()

    val preAmpGainFlow: Flow<Float> = context.dataStore.data
        .map { prefs -> prefs[KEY_PREAMP_GAIN] ?: 0.0f }
        .distinctUntilChanged()

    val eqEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[KEY_EQ_ENABLED] ?: false }
        .distinctUntilChanged()

    val eqBandsFlow: Flow<List<Int>> = context.dataStore.data
        .map { prefs -> prefs[KEY_EQ_BANDS] ?: "" }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNotBlank()) raw.split(",").mapNotNull { it.toIntOrNull() } else emptyList()
        }

    val bassBoostFlow: Flow<Float> = context.dataStore.data
        .map { prefs -> prefs[KEY_BASS_BOOST] ?: 0.0f }
        .distinctUntilChanged()

    val lastPlayedTrackFlow: Flow<LastPlayedTrack?> = context.dataStore.data.map { prefs ->
        val id = prefs[KEY_LAST_ID] ?: return@map null
        val title = prefs[KEY_LAST_TITLE] ?: ""
        val artist = prefs[KEY_LAST_ARTIST] ?: ""
        val uri = prefs[KEY_LAST_URI] ?: ""
        val artUri = prefs[KEY_LAST_ART_URI]
        val sourceUrl = prefs[KEY_LAST_SOURCE_URL]
        val prefsPos = if (uiPrefs.getLong("last_position_song_id", Long.MIN_VALUE) == id) {
            uiPrefs.getLong("last_position_ms", prefs[KEY_LAST_POSITION_MS] ?: 0L)
        } else {
            prefs[KEY_LAST_POSITION_MS] ?: 0L
        }

        LastPlayedTrack(id, title, artist, uri, artUri, sourceUrl, prefsPos)
    }

    val favoritesFlow: Flow<List<Song>> = context.dataStore.data
        .map { prefs -> prefs[KEY_FAVORITES_JSON] ?: "[]" }
        .distinctUntilChanged()
        .map { rawJson -> parseSongsJson(rawJson) }

    val queueFlow: Flow<List<Song>> = context.dataStore.data
        .map { prefs -> prefs[KEY_QUEUE_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson -> parseSongsJson(rawJson) }

    val queueIndexFlow: Flow<Int> = context.dataStore.data
        .map { prefs -> prefs[KEY_QUEUE_INDEX] ?: 0 }
        .distinctUntilChanged()

    val pendingYouTubeQueueFlow: Flow<List<YouTubeSearchResult>> = context.dataStore.data
        .map { prefs -> prefs[KEY_PENDING_YT_QUEUE_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson -> parseYouTubeResultsJson(rawJson) }

    val shuffleEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { prefs -> prefs[KEY_SHUFFLE_ENABLED] ?: false }
        .distinctUntilChanged()

    val repeatModeFlow: Flow<Int> = context.dataStore.data
        .map { prefs -> prefs[KEY_REPEAT_MODE] ?: 0 }
        .distinctUntilChanged()

    val cacheMaxMbFlow: Flow<Int> = context.dataStore.data
        .map { prefs -> prefs[KEY_CACHE_MAX_MB] ?: 500 }
        .distinctUntilChanged()

    val recentYouTubeSongsFlow: Flow<List<YouTubeSearchResult>> = context.dataStore.data
        .map { prefs -> prefs[KEY_RECENT_YT_SONGS_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson -> parseYouTubeResultsJson(rawJson) }

    val playlistsFlow: Flow<List<Playlist>> = context.dataStore.data
        .map { prefs -> prefs[KEY_PLAYLISTS_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson ->
            if (rawJson.isBlank()) return@map emptyList<Playlist>()
            val list = mutableListOf<Playlist>()
            try {
                val jsonArray = JSONArray(rawJson)
                for (i in 0 until jsonArray.length()) {
                    val pObj = jsonArray.getJSONObject(i)
                    val songsArray = pObj.optJSONArray("songs") ?: JSONArray()
                    val songs = mutableListOf<Song>()
                    for (j in 0 until songsArray.length()) {
                        songs.add(songsArray.getJSONObject(j).toSong())
                    }
                    list.add(
                        Playlist(
                            id = pObj.getString("id"),
                            name = pObj.getString("name"),
                            songs = songs,
                            createdAt = pObj.optLong("createdAt", System.currentTimeMillis()),
                            sourceUrl = pObj.optNullableString("sourceUrl"),
                            lastSyncedAt = if (pObj.has("lastSyncedAt") && !pObj.isNull("lastSyncedAt")) {
                                pObj.optLong("lastSyncedAt", 0L).takeIf { it > 0L }
                            } else {
                                null
                            },
                            isDownloadedOffline = pObj.optBoolean("isDownloadedOffline", false),
                            isPinned = pObj.optBoolean("isPinned", false),
                            customArtworkPath = pObj.optNullableString("customArtworkPath"),
                            customOrderKeys = pObj.optJSONArray("customOrderKeys")?.let { arr ->
                                buildList(arr.length()) {
                                    for (k in 0 until arr.length()) {
                                        arr.optString(k).takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                }
                            } ?: emptyList(),
                            songAddedAtMs = pObj.optJSONObject("songAddedAtMs")?.let { mapObj ->
                                buildMap {
                                    val keys = mapObj.keys()
                                    while (keys.hasNext()) {
                                        val key = keys.next()
                                        put(key, mapObj.optLong(key, 0L))
                                    }
                                }
                            } ?: emptyMap(),
                            dismissedVideoIds = pObj.optJSONArray("dismissedVideoIds")?.let { arr ->
                                buildSet(arr.length()) {
                                    for (k in 0 until arr.length()) {
                                        arr.optString(k).takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                }
                            } ?: emptySet()
                        )
                    )
                }
            } catch (_: Exception) {}
            list
        }

    suspend fun saveDspSettings(
        speed: Float,
        pitch: Float,
        reverb: Float,
        vinyl: Boolean,
        formant: Boolean,
        transientMode: Int = 1,
        reverbRoomSize: Float = 0.55f,
        reverbLowCutHz: Float = 150f,
        reverbHighCutHz: Float = 6500f,
        reverbPreDelayMs: Float = 18f,
        spatialMode: Int = 0,
        spatialIntensity: Float = 0.65f,
        normalizationEnabled: Boolean = true
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SPEED] = speed
            prefs[KEY_PITCH] = pitch
            prefs[KEY_REVERB] = reverb
            prefs[KEY_VINYL] = vinyl
            prefs[KEY_FORMANT] = formant
            prefs[KEY_TRANSIENT_MODE] = transientMode
            prefs[KEY_REVERB_ROOM] = reverbRoomSize
            prefs[KEY_REVERB_LOW_CUT] = reverbLowCutHz
            prefs[KEY_REVERB_HIGH_CUT] = reverbHighCutHz
            prefs[KEY_REVERB_PREDELAY] = reverbPreDelayMs
            prefs[KEY_SPATIAL_MODE] = spatialMode
            prefs[KEY_SPATIAL_INTENSITY] = spatialIntensity
            prefs[KEY_NORMALIZATION_ENABLED] = normalizationEnabled
        }
    }

    suspend fun saveCrossfadeSeconds(seconds: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_CROSSFADE_SECONDS] = seconds.coerceIn(0, 8) }
    }

    suspend fun saveAutoRouteProfiles(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_AUTO_ROUTE_PROFILES] = enabled }
    }

    private fun dspSettingsToJson(dsp: DspSettings): JSONObject = JSONObject().apply {
        put("speed", dsp.speed.toDouble())
        put("pitchSemiTones", dsp.pitchSemiTones.toDouble())
        put("reverbWet", dsp.reverbWet.toDouble())
        put("isVinylLinked", dsp.isVinylLinked)
        put("isFormantPreserved", dsp.isFormantPreserved)
        put("transientMode", dsp.transientMode)
        put("reverbRoomSize", dsp.reverbRoomSize.toDouble())
        put("reverbLowCutHz", dsp.reverbLowCutHz.toDouble())
        put("reverbHighCutHz", dsp.reverbHighCutHz.toDouble())
        put("reverbPreDelayMs", dsp.reverbPreDelayMs.toDouble())
        put("spatialMode", dsp.spatialMode)
        put("spatialIntensity", dsp.spatialIntensity.toDouble())
        put("normalizationEnabled", dsp.normalizationEnabled)
    }

    private fun parseDspSettingsJson(obj: JSONObject): DspSettings = DspSettings(
        speed = obj.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.0f),
        pitchSemiTones = obj.optDouble("pitchSemiTones", 0.0).toFloat().coerceIn(-12f, 12f),
        reverbWet = obj.optDouble("reverbWet", 0.0).toFloat().coerceIn(0f, 1f),
        isVinylLinked = obj.optBoolean("isVinylLinked", false),
        isFormantPreserved = obj.optBoolean("isFormantPreserved", false),
        transientMode = obj.optInt("transientMode", 1).coerceIn(0, 2),
        reverbRoomSize = obj.optDouble("reverbRoomSize", 0.55).toFloat().coerceIn(0.15f, 0.92f),
        reverbLowCutHz = obj.optDouble("reverbLowCutHz", 150.0).toFloat().coerceIn(20f, 500f),
        reverbHighCutHz = obj.optDouble("reverbHighCutHz", 6500.0).toFloat().coerceIn(1500f, 16000f),
        reverbPreDelayMs = obj.optDouble("reverbPreDelayMs", 18.0).toFloat().coerceIn(0f, 80f),
        spatialMode = obj.optInt("spatialMode", 0).coerceIn(0, 4),
        spatialIntensity = obj.optDouble("spatialIntensity", 0.65).toFloat().coerceIn(0f, 1f),
        normalizationEnabled = obj.optBoolean("normalizationEnabled", true)
    )

    fun getRouteProfileSync(route: AudioOutputRoute): RouteDspProfile? {
        val raw = uiPrefs.getString("dsp_route_profile_${route.id}", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val dspObj = obj.optJSONObject("dsp") ?: return null
            val bandsArr = obj.optJSONArray("eqBands")
            val bands = if (bandsArr != null) {
                List(bandsArr.length()) { bandsArr.optInt(it, 0) }
            } else {
                emptyList()
            }
            RouteDspProfile(
                dsp = parseDspSettingsJson(dspObj),
                preAmpGainDb = obj.optDouble("preAmpGainDb", 0.0).toFloat().coerceIn(-10f, 10f),
                eqEnabled = obj.optBoolean("eqEnabled", false),
                eqBands = bands,
                bassBoost = obj.optDouble("bassBoost", 0.0).toFloat().coerceIn(0f, 1f)
            )
        }.getOrNull()
    }

    fun saveRouteProfileSync(route: AudioOutputRoute, profile: RouteDspProfile) {
        val obj = JSONObject().apply {
            put("dsp", dspSettingsToJson(profile.dsp))
            put("preAmpGainDb", profile.preAmpGainDb.toDouble())
            put("eqEnabled", profile.eqEnabled)
            put("eqBands", JSONArray(profile.eqBands))
            put("bassBoost", profile.bassBoost.toDouble())
        }
        uiPrefs.edit().putString("dsp_route_profile_${route.id}", obj.toString()).apply()
    }

    fun getCustomDspPresetsSync(): List<CustomDspPreset> {
        val raw = uiPrefs.getString("custom_dsp_presets_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name", "").takeIf { it.isNotBlank() } ?: continue
                    val dspObj = obj.optJSONObject("dsp") ?: continue
                    add(
                        CustomDspPreset(
                            id = id,
                            name = name,
                            dsp = parseDspSettingsJson(dspObj),
                            preAmpGainDb = obj.optDouble("preAmpGainDb", 0.0).toFloat().coerceIn(-10f, 10f)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomDspPresetsSync(presets: List<CustomDspPreset>) {
        val arr = JSONArray()
        for (p in presets.take(16)) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("dsp", dspSettingsToJson(p.dsp))
                    put("preAmpGainDb", p.preAmpGainDb.toDouble())
                }
            )
        }
        uiPrefs.edit().putString("custom_dsp_presets_json", arr.toString()).apply()
    }

    suspend fun savePreAmpGain(gainDb: Float) {
        context.dataStore.edit { prefs -> prefs[KEY_PREAMP_GAIN] = gainDb }
    }

    suspend fun saveEqSettings(enabled: Boolean, bands: List<Int>, bassBoost: Float) {
        val bandsJoined = bands.joinToString(",")
        try {
            val eqPrefs = context.applicationContext.getSharedPreferences("user_eq_sync", Context.MODE_PRIVATE)
            eqPrefs.edit()
                .putBoolean("eq_enabled", enabled)
                .putString("eq_bands", bandsJoined)
                .putFloat("bass_boost", bassBoost)
                .apply()
        } catch (_: Exception) {}
        context.dataStore.edit { prefs ->
            prefs[KEY_EQ_ENABLED] = enabled
            prefs[KEY_EQ_BANDS] = bandsJoined
            prefs[KEY_BASS_BOOST] = bassBoost
        }
    }

    suspend fun saveLastPlayedTrack(
        id: Long,
        title: String,
        artist: String,
        uri: String,
        albumArtUri: String?,
        sourceUrl: String?,
        positionMs: Long
    ) {
        uiPrefs.edit()
            .putLong("last_position_song_id", id)
            .putLong("last_position_ms", positionMs)
            .apply()
        context.dataStore.edit { prefs ->
            prefs[KEY_LAST_ID] = id
            prefs[KEY_LAST_TITLE] = title
            prefs[KEY_LAST_ARTIST] = artist
            prefs[KEY_LAST_URI] = uri
            if (albumArtUri != null) prefs[KEY_LAST_ART_URI] = albumArtUri else prefs.remove(KEY_LAST_ART_URI)
            if (sourceUrl != null) prefs[KEY_LAST_SOURCE_URL] = sourceUrl else prefs.remove(KEY_LAST_SOURCE_URL)
            prefs[KEY_LAST_POSITION_MS] = positionMs
        }
    }

    fun updateLastPosition(songId: Long, positionMs: Long) {
        uiPrefs.edit()
            .putLong("last_position_song_id", songId)
            .putLong("last_position_ms", positionMs)
            .apply()
    }

    suspend fun saveFavorites(favorites: List<Song>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FAVORITES_JSON] = songsToJsonArray(favorites).toString()
        }
    }

    suspend fun saveFullQueue(queue: List<Song>, index: Int, pendingYt: List<YouTubeSearchResult>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_QUEUE_JSON] = songsToJsonArray(queue).toString()
            prefs[KEY_QUEUE_INDEX] = index
            prefs[KEY_PENDING_YT_QUEUE_JSON] = youTubeResultsToJsonArray(pendingYt).toString()
        }
    }

    suspend fun saveShuffleEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SHUFFLE_ENABLED] = enabled
        }
    }

    suspend fun saveRepeatMode(mode: Int) {
        context.dataStore.edit { prefs ->
            prefs[KEY_REPEAT_MODE] = mode
        }
    }

    suspend fun saveCacheMaxMb(mb: Int) {
        try {
            val sp = context.getSharedPreferences("user_settings_cache", Context.MODE_PRIVATE)
            sp.edit().putInt("cache_max_mb", mb).apply()
        } catch (_: Exception) {}
        context.dataStore.edit { prefs ->
            prefs[KEY_CACHE_MAX_MB] = mb
        }
    }

    suspend fun addRecentYouTubeSong(item: YouTubeSearchResult) {
        context.dataStore.edit { prefs ->
            val raw = prefs[KEY_RECENT_YT_SONGS_JSON] ?: "[]"
            val currentList = parseYouTubeResultsJson(raw).toMutableList()

            currentList.removeAll { it.url == item.url }
            currentList.add(0, item)
            val trimmed = currentList.take(30)

            prefs[KEY_RECENT_YT_SONGS_JSON] = youTubeResultsToJsonArray(trimmed).toString()
        }
    }

    suspend fun clearRecentYouTubeSongs() {
        context.dataStore.edit { prefs ->
            prefs.remove(KEY_RECENT_YT_SONGS_JSON)
        }
    }

    suspend fun savePlaylists(playlists: List<Playlist>) {
        context.dataStore.edit { prefs ->
            val pArray = JSONArray()
            for (p in playlists) {
                val pObj = JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("createdAt", p.createdAt)
                    put("songs", songsToJsonArray(p.songs))
                    put("sourceUrl", p.sourceUrl ?: "")
                    if (p.lastSyncedAt != null) {
                        put("lastSyncedAt", p.lastSyncedAt)
                    }
                    put("isDownloadedOffline", p.isDownloadedOffline)
                    put("isPinned", p.isPinned)
                    if (!p.customArtworkPath.isNullOrBlank()) {
                        put("customArtworkPath", p.customArtworkPath)
                    }
                    if (p.customOrderKeys.isNotEmpty()) {
                        put("customOrderKeys", JSONArray(p.customOrderKeys))
                    }
                    if (p.songAddedAtMs.isNotEmpty()) {
                        put("songAddedAtMs", JSONObject().apply {
                            p.songAddedAtMs.forEach { (k, v) -> put(k, v) }
                        })
                    }
                    if (p.dismissedVideoIds.isNotEmpty()) {
                        put("dismissedVideoIds", JSONArray(p.dismissedVideoIds.toList()))
                    }
                }
                pArray.put(pObj)
            }
            prefs[KEY_PLAYLISTS_JSON] = pArray.toString()
        }
    }
}
