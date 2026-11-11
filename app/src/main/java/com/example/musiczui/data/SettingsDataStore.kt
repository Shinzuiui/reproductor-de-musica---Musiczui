package com.example.musiczui.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import kotlinx.coroutines.flow.Flow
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
    val transientMode: Int = 1 // 0: Crisp (Beats), 1: Balanced (Mixed), 2: Smooth (Acoustic)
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

    companion object {
        // DSP Keys
        val KEY_SPEED = floatPreferencesKey("dsp_speed")
        val KEY_PITCH = floatPreferencesKey("dsp_pitch")
        val KEY_REVERB = floatPreferencesKey("dsp_reverb")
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

        // Cache Configuration Key
        val KEY_CACHE_MAX_MB = intPreferencesKey("cache_max_mb")

        // Recent YouTube Songs Key (JSON Array)
        val KEY_RECENT_YT_SONGS_JSON = stringPreferencesKey("recent_yt_songs_json")

        // Playlists Key (JSON Array)
        val KEY_PLAYLISTS_JSON = stringPreferencesKey("user_playlists_json")
    }

    val dspSettingsFlow: Flow<DspSettings> = context.dataStore.data.map { prefs ->
        DspSettings(
            speed = prefs[KEY_SPEED] ?: 1.0f,
            pitchSemiTones = prefs[KEY_PITCH] ?: 0.0f,
            reverbWet = prefs[KEY_REVERB] ?: 0.0f,
            isVinylLinked = prefs[KEY_VINYL] ?: false,
            isFormantPreserved = prefs[KEY_FORMANT] ?: false,
            transientMode = prefs[KEY_TRANSIENT_MODE] ?: 1
        )
    }

    val preAmpGainFlow: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_PREAMP_GAIN] ?: 0.0f
    }

    val eqEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_EQ_ENABLED] ?: false
    }

    val eqBandsFlow: Flow<List<Int>> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_EQ_BANDS] ?: ""
        if (raw.isNotBlank()) raw.split(",").mapNotNull { it.toIntOrNull() } else emptyList()
    }

    val bassBoostFlow: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_BASS_BOOST] ?: 0.0f
    }

    val lastPlayedTrackFlow: Flow<LastPlayedTrack?> = context.dataStore.data.map { prefs ->
        val id = prefs[KEY_LAST_ID] ?: return@map null
        val title = prefs[KEY_LAST_TITLE] ?: ""
        val artist = prefs[KEY_LAST_ARTIST] ?: ""
        val uri = prefs[KEY_LAST_URI] ?: ""
        val artUri = prefs[KEY_LAST_ART_URI]
        val sourceUrl = prefs[KEY_LAST_SOURCE_URL]
        val position = prefs[KEY_LAST_POSITION_MS] ?: 0L

        LastPlayedTrack(id, title, artist, uri, artUri, sourceUrl, position)
    }

    val favoritesFlow: Flow<List<Song>> = context.dataStore.data.map { prefs ->
        val rawJson = prefs[KEY_FAVORITES_JSON] ?: "[]"
        val list = mutableListOf<Song>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    Song(
                        id = obj.getLong("id"),
                        title = obj.getString("title"),
                        artist = obj.getString("artist"),
                        uri = Uri.parse(obj.getString("uri")),
                        albumArtUri = obj.optString("albumArtUri").takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
                        sourceUrl = obj.optString("sourceUrl").takeIf { it.isNotBlank() }
                    )
                )
            }
        } catch (_: Exception) {}
        list
    }

    val queueFlow: Flow<List<Song>> = context.dataStore.data.map { prefs ->
        val rawJson = prefs[KEY_QUEUE_JSON] ?: ""
        if (rawJson.isBlank()) return@map emptyList<Song>()
        val list = mutableListOf<Song>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    Song(
                        id = obj.getLong("id"),
                        title = obj.getString("title"),
                        artist = obj.getString("artist"),
                        uri = Uri.parse(obj.getString("uri")),
                        albumArtUri = obj.optString("albumArtUri").takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
                        sourceUrl = obj.optString("sourceUrl").takeIf { it.isNotBlank() }
                    )
                )
            }
        } catch (_: Exception) {}
        list
    }

    val queueIndexFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_QUEUE_INDEX] ?: 0
    }

    val pendingYouTubeQueueFlow: Flow<List<YouTubeSearchResult>> = context.dataStore.data.map { prefs ->
        val rawJson = prefs[KEY_PENDING_YT_QUEUE_JSON] ?: ""
        if (rawJson.isBlank()) return@map emptyList<YouTubeSearchResult>()
        val list = mutableListOf<YouTubeSearchResult>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    YouTubeSearchResult(
                        title = obj.getString("title"),
                        uploader = obj.getString("uploader"),
                        url = obj.getString("url"),
                        thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                        durationText = obj.optString("durationText", "")
                    )
                )
            }
        } catch (_: Exception) {}
        list
    }

    val cacheMaxMbFlow: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[KEY_CACHE_MAX_MB] ?: 500
    }

    val recentYouTubeSongsFlow: Flow<List<YouTubeSearchResult>> = context.dataStore.data.map { prefs ->
        val rawJson = prefs[KEY_RECENT_YT_SONGS_JSON] ?: ""
        if (rawJson.isBlank()) return@map emptyList<YouTubeSearchResult>()
        val list = mutableListOf<YouTubeSearchResult>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    YouTubeSearchResult(
                        title = obj.getString("title"),
                        uploader = obj.getString("uploader"),
                        url = obj.getString("url"),
                        thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                        durationText = obj.optString("durationText", "")
                    )
                )
            }
        } catch (_: Exception) {}
        list
    }

    val playlistsFlow: Flow<List<Playlist>> = context.dataStore.data.map { prefs ->
        val rawJson = prefs[KEY_PLAYLISTS_JSON] ?: ""
        if (rawJson.isBlank()) return@map emptyList<Playlist>()
        val list = mutableListOf<Playlist>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                val pObj = jsonArray.getJSONObject(i)
                val songsArray = pObj.optJSONArray("songs") ?: JSONArray()
                val songs = mutableListOf<Song>()
                for (j in 0 until songsArray.length()) {
                    val sObj = songsArray.getJSONObject(j)
                    songs.add(
                        Song(
                            id = sObj.getLong("id"),
                            title = sObj.getString("title"),
                            artist = sObj.getString("artist"),
                            uri = Uri.parse(sObj.getString("uri")),
                            albumArtUri = sObj.optString("albumArtUri").takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
                            sourceUrl = sObj.optString("sourceUrl").takeIf { it.isNotBlank() }
                        )
                    )
                }
                list.add(
                    Playlist(
                        id = pObj.getString("id"),
                        name = pObj.getString("name"),
                        songs = songs,
                        createdAt = pObj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        } catch (_: Exception) {}
        list
    }

    suspend fun saveDspSettings(speed: Float, pitch: Float, reverb: Float, vinyl: Boolean, formant: Boolean, transientMode: Int = 1) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SPEED] = speed
            prefs[KEY_PITCH] = pitch
            prefs[KEY_REVERB] = reverb
            prefs[KEY_VINYL] = vinyl
            prefs[KEY_FORMANT] = formant
            prefs[KEY_TRANSIENT_MODE] = transientMode
        }
    }

    suspend fun savePreAmpGain(gainDb: Float) {
        context.dataStore.edit { prefs -> prefs[KEY_PREAMP_GAIN] = gainDb }
    }

    suspend fun saveEqSettings(enabled: Boolean, bands: List<Int>, bassBoost: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_EQ_ENABLED] = enabled
            prefs[KEY_EQ_BANDS] = bands.joinToString(",")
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

    suspend fun updateLastPosition(positionMs: Long) {
        context.dataStore.edit { prefs ->
            if (prefs.contains(KEY_LAST_ID)) {
                prefs[KEY_LAST_POSITION_MS] = positionMs
            }
        }
    }

    suspend fun saveFavorites(favorites: List<Song>) {
        context.dataStore.edit { prefs ->
            val jsonArray = JSONArray()
            for (song in favorites) {
                val obj = JSONObject().apply {
                    put("id", song.id)
                    put("title", song.title)
                    put("artist", song.artist)
                    put("uri", song.uri.toString())
                    put("albumArtUri", song.albumArtUri?.toString() ?: "")
                    put("sourceUrl", song.sourceUrl ?: "")
                }
                jsonArray.put(obj)
            }
            prefs[KEY_FAVORITES_JSON] = jsonArray.toString()
        }
    }

    suspend fun saveFullQueue(queue: List<Song>, index: Int, pendingYt: List<YouTubeSearchResult>) {
        context.dataStore.edit { prefs ->
            val queueArray = JSONArray()
            for (song in queue) {
                val obj = JSONObject().apply {
                    put("id", song.id)
                    put("title", song.title)
                    put("artist", song.artist)
                    put("uri", song.uri.toString())
                    put("albumArtUri", song.albumArtUri?.toString() ?: "")
                    put("sourceUrl", song.sourceUrl ?: "")
                }
                queueArray.put(obj)
            }

            val pendingArray = JSONArray()
            for (yt in pendingYt) {
                val obj = JSONObject().apply {
                    put("title", yt.title)
                    put("uploader", yt.uploader)
                    put("url", yt.url)
                    put("thumbnailUrl", yt.thumbnailUrl ?: "")
                    put("durationText", yt.durationText)
                }
                pendingArray.put(obj)
            }

            prefs[KEY_QUEUE_JSON] = queueArray.toString()
            prefs[KEY_QUEUE_INDEX] = index
            prefs[KEY_PENDING_YT_QUEUE_JSON] = pendingArray.toString()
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
            val currentList = mutableListOf<YouTubeSearchResult>()
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    currentList.add(
                        YouTubeSearchResult(
                            title = obj.getString("title"),
                            uploader = obj.getString("uploader"),
                            url = obj.getString("url"),
                            thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                            durationText = obj.optString("durationText", "")
                        )
                    )
                }
            } catch (_: Exception) {}

            currentList.removeAll { it.url == item.url }
            currentList.add(0, item)
            val trimmed = currentList.take(30)

            val newArr = JSONArray()
            for (yt in trimmed) {
                val obj = JSONObject().apply {
                    put("title", yt.title)
                    put("uploader", yt.uploader)
                    put("url", yt.url)
                    put("thumbnailUrl", yt.thumbnailUrl ?: "")
                    put("durationText", yt.durationText)
                }
                newArr.put(obj)
            }
            prefs[KEY_RECENT_YT_SONGS_JSON] = newArr.toString()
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
                    val sArray = JSONArray()
                    for (song in p.songs) {
                        val sObj = JSONObject().apply {
                            put("id", song.id)
                            put("title", song.title)
                            put("artist", song.artist)
                            put("uri", song.uri.toString())
                            put("albumArtUri", song.albumArtUri?.toString() ?: "")
                            put("sourceUrl", song.sourceUrl ?: "")
                        }
                        sArray.put(sObj)
                    }
                    put("songs", sArray)
                }
                pArray.put(pObj)
            }
            prefs[KEY_PLAYLISTS_JSON] = pArray.toString()
        }
    }
}
