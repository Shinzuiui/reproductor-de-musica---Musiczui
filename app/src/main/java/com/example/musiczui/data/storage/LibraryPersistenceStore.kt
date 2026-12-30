package com.example.musiczui.data.storage

import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.musiczui.data.LastPlayedTrack
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class LibraryPersistenceStore(
    private val uiPrefsProvider: () -> SharedPreferences,
    private val dataStore: DataStore<Preferences>
) {
    private val uiPrefs: SharedPreferences
        get() = uiPrefsProvider()

    fun getSavedAlbumsSync(): List<SavedAlbum> =
        ModelJsonCodec.parseSavedAlbumsJson(uiPrefs.getString("saved_albums_json", null))

    fun saveSavedAlbumsSync(albums: List<SavedAlbum>) {
        uiPrefs.edit()
            .putString("saved_albums_json", ModelJsonCodec.savedAlbumsToJsonArray(albums).toString())
            .apply()
    }

    val lastPlayedTrackFlow: Flow<LastPlayedTrack?> = dataStore.data.map { prefs ->
        val id = prefs[SettingsDataStore.KEY_LAST_ID] ?: return@map null
        val title = prefs[SettingsDataStore.KEY_LAST_TITLE] ?: ""
        val artist = prefs[SettingsDataStore.KEY_LAST_ARTIST] ?: ""
        val uri = prefs[SettingsDataStore.KEY_LAST_URI] ?: ""
        val artUri = prefs[SettingsDataStore.KEY_LAST_ART_URI]
        val sourceUrl = prefs[SettingsDataStore.KEY_LAST_SOURCE_URL]
        val prefsPos = if (uiPrefs.getLong("last_position_song_id", Long.MIN_VALUE) == id) {
            uiPrefs.getLong("last_position_ms", prefs[SettingsDataStore.KEY_LAST_POSITION_MS] ?: 0L)
        } else {
            prefs[SettingsDataStore.KEY_LAST_POSITION_MS] ?: 0L
        }

        LastPlayedTrack(id, title, artist, uri, artUri, sourceUrl, prefsPos)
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
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_LAST_ID] = id
            prefs[SettingsDataStore.KEY_LAST_TITLE] = title
            prefs[SettingsDataStore.KEY_LAST_ARTIST] = artist
            prefs[SettingsDataStore.KEY_LAST_URI] = uri
            if (albumArtUri != null) {
                prefs[SettingsDataStore.KEY_LAST_ART_URI] = albumArtUri
            } else {
                prefs.remove(SettingsDataStore.KEY_LAST_ART_URI)
            }
            if (sourceUrl != null) {
                prefs[SettingsDataStore.KEY_LAST_SOURCE_URL] = sourceUrl
            } else {
                prefs.remove(SettingsDataStore.KEY_LAST_SOURCE_URL)
            }
            prefs[SettingsDataStore.KEY_LAST_POSITION_MS] = positionMs
        }
    }

    fun updateLastPosition(songId: Long, positionMs: Long) {
        uiPrefs.edit()
            .putLong("last_position_song_id", songId)
            .putLong("last_position_ms", positionMs)
            .apply()
    }

    val favoritesFlow: Flow<List<Song>> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_FAVORITES_JSON] ?: "[]" }
        .distinctUntilChanged()
        .map { rawJson -> ModelJsonCodec.parseSongsJson(rawJson) }

    suspend fun saveFavorites(favorites: List<Song>) {
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_FAVORITES_JSON] =
                ModelJsonCodec.songsToJsonArray(favorites).toString()
        }
    }

    val queueFlow: Flow<List<Song>> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_QUEUE_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson -> ModelJsonCodec.parseSongsJson(rawJson) }

    val queueIndexFlow: Flow<Int> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_QUEUE_INDEX] ?: 0 }
        .distinctUntilChanged()

    val pendingYouTubeQueueFlow: Flow<List<YouTubeSearchResult>> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_PENDING_YT_QUEUE_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson -> ModelJsonCodec.parseYouTubeResultsJson(rawJson) }

    val shuffleEnabledFlow: Flow<Boolean> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_SHUFFLE_ENABLED] ?: false }
        .distinctUntilChanged()

    val repeatModeFlow: Flow<Int> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_REPEAT_MODE] ?: 0 }
        .distinctUntilChanged()

    suspend fun saveFullQueue(queue: List<Song>, index: Int, pendingYt: List<YouTubeSearchResult>) {
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_QUEUE_JSON] =
                ModelJsonCodec.songsToJsonArray(queue).toString()
            prefs[SettingsDataStore.KEY_QUEUE_INDEX] = index
            prefs[SettingsDataStore.KEY_PENDING_YT_QUEUE_JSON] =
                ModelJsonCodec.youTubeResultsToJsonArray(pendingYt).toString()
        }
    }

    suspend fun saveShuffleEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_SHUFFLE_ENABLED] = enabled
        }
    }

    suspend fun saveRepeatMode(mode: Int) {
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_REPEAT_MODE] = mode
        }
    }

    val playlistsFlow: Flow<List<Playlist>> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_PLAYLISTS_JSON] ?: "" }
        .distinctUntilChanged()
        .map { rawJson -> ModelJsonCodec.parsePlaylistsJson(rawJson) }

    suspend fun savePlaylists(playlists: List<Playlist>) {
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_PLAYLISTS_JSON] =
                ModelJsonCodec.playlistsToJsonArray(playlists).toString()
        }
    }
}
