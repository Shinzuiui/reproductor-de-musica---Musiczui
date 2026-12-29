package com.example.musiczui.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.musiczui.data.storage.DiscoveryPersistenceStore
import com.example.musiczui.data.storage.DspSettingsStore
import com.example.musiczui.data.storage.HistoryAndStatsStore
import com.example.musiczui.data.storage.LibraryPersistenceStore
import com.example.musiczui.data.storage.UiPreferencesStore
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.ListeningStats
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import kotlinx.coroutines.flow.Flow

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

    private val appContext: Context
        get() = context.applicationContext

    private val uiPrefs by lazy {
        appContext.getSharedPreferences("user_ui_state", Context.MODE_PRIVATE)
    }

    private val uiStore by lazy { UiPreferencesStore { uiPrefs } }
    private val discoveryStore by lazy { DiscoveryPersistenceStore({ uiPrefs }, context.dataStore) }
    private val historyStatsStore by lazy { HistoryAndStatsStore { uiPrefs } }
    private val libraryStore by lazy { LibraryPersistenceStore({ uiPrefs }, context.dataStore) }
    private val dspStore by lazy { DspSettingsStore(appContext, { uiPrefs }, context.dataStore) }

    // --- UI Preferences ---

    fun getSavedTabSync(): Int = uiStore.getSavedTabSync()
    fun saveSelectedTabSync(tabIndex: Int) = uiStore.saveSelectedTabSync(tabIndex)
    fun getSavedThemeIdSync(): String = uiStore.getSavedThemeIdSync()
    fun saveThemeIdSync(themeId: String) = uiStore.saveThemeIdSync(themeId)
    fun getSavedWaveformZoomLevelSync(): Float = uiStore.getSavedWaveformZoomLevelSync()
    fun saveWaveformZoomLevelSync(zoomLevel: Float) = uiStore.saveWaveformZoomLevelSync(zoomLevel)
    fun getSavedArtworkEffectIdSync(): String = uiStore.getSavedArtworkEffectIdSync()
    fun saveArtworkEffectIdSync(effectId: String) = uiStore.saveArtworkEffectIdSync(effectId)
    fun getSavedPlayerSheetOpenSync(): Boolean = uiStore.getSavedPlayerSheetOpenSync()
    fun savePlayerSheetOpenSync(isOpen: Boolean) = uiStore.savePlayerSheetOpenSync(isOpen)
    fun getSavedPlaybackOriginSync(): PlaybackOrigin? = uiStore.getSavedPlaybackOriginSync()
    fun savePlaybackOriginSync(origin: PlaybackOrigin?) = uiStore.savePlaybackOriginSync(origin)
    fun getSavedWidgetState(): Triple<String, String, String> = uiStore.getSavedWidgetState()
    fun saveWidgetState(title: String, artist: String, sourceLabel: String) =
        uiStore.saveWidgetState(title, artist, sourceLabel)

    // --- Discovery, Search, Recents & Affinity ---

    fun getSavedYtQuerySync(): String = discoveryStore.getSavedYtQuerySync()
    fun getSavedYtResultsSync(): List<YouTubeSearchResult> = discoveryStore.getSavedYtResultsSync()
    fun getSavedYtArtistSync(): YouTubeArtistResult? = discoveryStore.getSavedYtArtistSync()
    fun saveYtQueryOnlySync(query: String) = discoveryStore.saveYtQueryOnlySync(query)
    fun saveYouTubeSearchStateSync(
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) = discoveryStore.saveYouTubeSearchStateSync(query, artist, results)

    fun getSavedScQuerySync(): String = discoveryStore.getSavedScQuerySync()
    fun getSavedScResultsSync(): List<YouTubeSearchResult> = discoveryStore.getSavedScResultsSync()
    fun getSavedScArtistSync(): YouTubeArtistResult? = discoveryStore.getSavedScArtistSync()
    fun saveScQueryOnlySync(query: String) = discoveryStore.saveScQueryOnlySync(query)
    fun saveSoundCloudSearchStateSync(
        query: String,
        artist: YouTubeArtistResult?,
        results: List<YouTubeSearchResult>
    ) = discoveryStore.saveSoundCloudSearchStateSync(query, artist, results)

    fun getRecentSoundCloudSongsSync(): List<YouTubeSearchResult> =
        discoveryStore.getRecentSoundCloudSongsSync()
    fun addRecentSoundCloudSongSync(item: YouTubeSearchResult): List<YouTubeSearchResult> =
        discoveryStore.addRecentSoundCloudSongSync(item)
    fun clearRecentSoundCloudSongsSync() = discoveryStore.clearRecentSoundCloudSongsSync()

    val recentYouTubeSongsFlow: Flow<List<YouTubeSearchResult>>
        get() = discoveryStore.recentYouTubeSongsFlow
    suspend fun addRecentYouTubeSong(item: YouTubeSearchResult) =
        discoveryStore.addRecentYouTubeSong(item)
    suspend fun clearRecentYouTubeSongs() = discoveryStore.clearRecentYouTubeSongs()

    fun recordAffinitySignal(
        artistRaw: String,
        videoId: String?,
        trackTitle: String?,
        deltaScore: Double,
        isPlay: Boolean = false,
        isSkip: Boolean = false
    ) = discoveryStore.recordAffinitySignal(artistRaw, videoId, trackTitle, deltaScore, isPlay, isSkip)

    fun recordSoundCloudAffinitySignal(
        artistRaw: String,
        trackUrl: String?,
        trackTitle: String?,
        deltaScore: Double,
        isPlay: Boolean = false,
        isSkip: Boolean = false
    ) = discoveryStore.recordSoundCloudAffinitySignal(artistRaw, trackUrl, trackTitle, deltaScore, isPlay, isSkip)

    fun getTopAffinityArtists(limit: Int = 15): List<String> = discoveryStore.getTopAffinityArtists(limit)
    fun getTopAffinityVideoIds(limit: Int = 10): List<String> = discoveryStore.getTopAffinityVideoIds(limit)
    fun getTopScAffinityArtists(limit: Int = 15): List<String> = discoveryStore.getTopScAffinityArtists(limit)
    fun getTopScAffinityTrackUrls(limit: Int = 10): List<String> = discoveryStore.getTopScAffinityTrackUrls(limit)

    fun getRecentDiscoverySeeds(): List<String> = discoveryStore.getRecentDiscoverySeeds()
    fun pushDiscoverySeed(artistName: String) = discoveryStore.pushDiscoverySeed(artistName)
    fun getRecentScDiscoverySeeds(): List<String> = discoveryStore.getRecentScDiscoverySeeds()
    fun pushScDiscoverySeed(artistName: String) = discoveryStore.pushScDiscoverySeed(artistName)

    fun getCachedHomeFeedSync(): YouTubeHomeFeed? = discoveryStore.getCachedHomeFeedSync()
    fun saveCachedHomeFeedSync(feed: YouTubeHomeFeed) = discoveryStore.saveCachedHomeFeedSync(feed)
    fun getCachedScHomeFeedSync(): YouTubeHomeFeed? = discoveryStore.getCachedScHomeFeedSync()
    fun saveCachedScHomeFeedSync(feed: YouTubeHomeFeed) = discoveryStore.saveCachedScHomeFeedSync(feed)

    // --- Global History & Listening Stats ---

    fun getGlobalHistorySync(): List<GlobalHistoryEntry> = historyStatsStore.getGlobalHistorySync()
    fun addGlobalHistoryEntrySync(song: Song, source: MusicSource): List<GlobalHistoryEntry> =
        historyStatsStore.addGlobalHistoryEntrySync(song, source)
    fun clearGlobalHistorySync() = historyStatsStore.clearGlobalHistorySync()
    fun getRawGlobalHistoryJsonSync(): String = historyStatsStore.getRawGlobalHistoryJsonSync()
    fun saveRawGlobalHistoryJsonSync(json: String) = historyStatsStore.saveRawGlobalHistoryJsonSync(json)

    fun getListeningStatsRawJsonSync(): String = historyStatsStore.getListeningStatsRawJsonSync()
    fun saveListeningStatsRawJsonSync(json: String) = historyStatsStore.saveListeningStatsRawJsonSync(json)
    fun getListeningStatsSync(): ListeningStats = historyStatsStore.getListeningStatsSync()
    fun recordListeningDeltaSync(
        song: Song,
        source: MusicSource,
        deltaMs: Long,
        incrementPlayCount: Boolean
    ) = historyStatsStore.recordListeningDeltaSync(song, source, deltaMs, incrementPlayCount)
    fun clearListeningStatsSync() = historyStatsStore.clearListeningStatsSync()

    // --- Library, Favorites, Queue, Albums & Playlists ---

    fun getSavedAlbumsSync(): List<SavedAlbum> = libraryStore.getSavedAlbumsSync()
    fun saveSavedAlbumsSync(albums: List<SavedAlbum>) = libraryStore.saveSavedAlbumsSync(albums)

    val lastPlayedTrackFlow: Flow<LastPlayedTrack?>
        get() = libraryStore.lastPlayedTrackFlow
    suspend fun saveLastPlayedTrack(
        id: Long,
        title: String,
        artist: String,
        uri: String,
        albumArtUri: String?,
        sourceUrl: String?,
        positionMs: Long
    ) = libraryStore.saveLastPlayedTrack(id, title, artist, uri, albumArtUri, sourceUrl, positionMs)
    fun updateLastPosition(songId: Long, positionMs: Long) =
        libraryStore.updateLastPosition(songId, positionMs)

    val favoritesFlow: Flow<List<Song>>
        get() = libraryStore.favoritesFlow
    suspend fun saveFavorites(favorites: List<Song>) = libraryStore.saveFavorites(favorites)

    val queueFlow: Flow<List<Song>>
        get() = libraryStore.queueFlow
    val queueIndexFlow: Flow<Int>
        get() = libraryStore.queueIndexFlow
    val pendingYouTubeQueueFlow: Flow<List<YouTubeSearchResult>>
        get() = libraryStore.pendingYouTubeQueueFlow
    val shuffleEnabledFlow: Flow<Boolean>
        get() = libraryStore.shuffleEnabledFlow
    val repeatModeFlow: Flow<Int>
        get() = libraryStore.repeatModeFlow
    suspend fun saveFullQueue(queue: List<Song>, index: Int, pendingYt: List<YouTubeSearchResult>) =
        libraryStore.saveFullQueue(queue, index, pendingYt)
    suspend fun saveShuffleEnabled(enabled: Boolean) = libraryStore.saveShuffleEnabled(enabled)
    suspend fun saveRepeatMode(mode: Int) = libraryStore.saveRepeatMode(mode)

    val playlistsFlow: Flow<List<Playlist>>
        get() = libraryStore.playlistsFlow
    suspend fun savePlaylists(playlists: List<Playlist>) = libraryStore.savePlaylists(playlists)

    // --- DSP, EQ, Route Profiles, Presets & Cache ---

    val dspSettingsFlow: Flow<DspSettings>
        get() = dspStore.dspSettingsFlow
    val crossfadeSecondsFlow: Flow<Int>
        get() = dspStore.crossfadeSecondsFlow
    val autoRouteProfilesFlow: Flow<Boolean>
        get() = dspStore.autoRouteProfilesFlow
    val preAmpGainFlow: Flow<Float>
        get() = dspStore.preAmpGainFlow
    val eqEnabledFlow: Flow<Boolean>
        get() = dspStore.eqEnabledFlow
    val eqBandsFlow: Flow<List<Int>>
        get() = dspStore.eqBandsFlow
    val bassBoostFlow: Flow<Float>
        get() = dspStore.bassBoostFlow
    val cacheMaxMbFlow: Flow<Int>
        get() = dspStore.cacheMaxMbFlow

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
    ) = dspStore.saveDspSettings(
        speed,
        pitch,
        reverb,
        vinyl,
        formant,
        transientMode,
        reverbRoomSize,
        reverbLowCutHz,
        reverbHighCutHz,
        reverbPreDelayMs,
        spatialMode,
        spatialIntensity,
        normalizationEnabled
    )

    suspend fun saveCrossfadeSeconds(seconds: Int) = dspStore.saveCrossfadeSeconds(seconds)
    suspend fun saveAutoRouteProfiles(enabled: Boolean) = dspStore.saveAutoRouteProfiles(enabled)
    fun getRouteProfileSync(route: AudioOutputRoute): RouteDspProfile? =
        dspStore.getRouteProfileSync(route)
    fun saveRouteProfileSync(route: AudioOutputRoute, profile: RouteDspProfile) =
        dspStore.saveRouteProfileSync(route, profile)
    fun getCustomDspPresetsSync(): List<CustomDspPreset> = dspStore.getCustomDspPresetsSync()
    fun saveCustomDspPresetsSync(presets: List<CustomDspPreset>) =
        dspStore.saveCustomDspPresetsSync(presets)
    suspend fun savePreAmpGain(gainDb: Float) = dspStore.savePreAmpGain(gainDb)
    suspend fun saveEqSettings(enabled: Boolean, bands: List<Int>, bassBoost: Float) =
        dspStore.saveEqSettings(enabled, bands, bassBoost)
    suspend fun saveCacheMaxMb(mb: Int) = dspStore.saveCacheMaxMb(mb)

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
}
