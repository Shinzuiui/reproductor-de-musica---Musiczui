package com.example.musiczui.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeSearchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "user_settings")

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
    val spatialIntensity: Float = 0.65f
)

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
            putString("last_yt_query", query)
            if (artistJson != null) putString("last_yt_artist_json", artistJson) else remove("last_yt_artist_json")
            putString("last_yt_results_json", youTubeResultsToJsonArray(trimmedResults).toString())
        }.apply()
    }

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
        artist = getString("artist"),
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
        uploader = getString("uploader"),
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
            spatialIntensity = prefs[KEY_SPATIAL_INTENSITY] ?: 0.65f
        )
    }.distinctUntilChanged()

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
        spatialIntensity: Float = 0.65f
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
        }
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
