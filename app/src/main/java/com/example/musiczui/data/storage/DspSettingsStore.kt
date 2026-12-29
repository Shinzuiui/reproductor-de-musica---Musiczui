package com.example.musiczui.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.data.DspSettings
import com.example.musiczui.data.RouteDspProfile
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.AudioOutputRoute
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class DspSettingsStore(
    private val appContext: Context,
    private val uiPrefsProvider: () -> SharedPreferences,
    private val dataStore: DataStore<Preferences>
) {
    private val uiPrefs: SharedPreferences
        get() = uiPrefsProvider()

    val dspSettingsFlow: Flow<DspSettings> = dataStore.data.map { prefs ->
        DspSettings(
            speed = prefs[SettingsDataStore.KEY_SPEED] ?: 1.0f,
            pitchSemiTones = prefs[SettingsDataStore.KEY_PITCH] ?: 0.0f,
            reverbWet = prefs[SettingsDataStore.KEY_REVERB] ?: 0.0f,
            isVinylLinked = prefs[SettingsDataStore.KEY_VINYL] ?: false,
            isFormantPreserved = prefs[SettingsDataStore.KEY_FORMANT] ?: false,
            transientMode = prefs[SettingsDataStore.KEY_TRANSIENT_MODE] ?: 1,
            reverbRoomSize = prefs[SettingsDataStore.KEY_REVERB_ROOM] ?: 0.55f,
            reverbLowCutHz = prefs[SettingsDataStore.KEY_REVERB_LOW_CUT] ?: 150f,
            reverbHighCutHz = prefs[SettingsDataStore.KEY_REVERB_HIGH_CUT] ?: 6500f,
            reverbPreDelayMs = prefs[SettingsDataStore.KEY_REVERB_PREDELAY] ?: 18f,
            spatialMode = prefs[SettingsDataStore.KEY_SPATIAL_MODE] ?: 0,
            spatialIntensity = prefs[SettingsDataStore.KEY_SPATIAL_INTENSITY] ?: 0.65f,
            normalizationEnabled = prefs[SettingsDataStore.KEY_NORMALIZATION_ENABLED] ?: true
        )
    }.distinctUntilChanged()

    val crossfadeSecondsFlow: Flow<Int> = dataStore.data
        .map { prefs -> (prefs[SettingsDataStore.KEY_CROSSFADE_SECONDS] ?: 0).coerceIn(0, 8) }
        .distinctUntilChanged()

    val autoRouteProfilesFlow: Flow<Boolean> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_AUTO_ROUTE_PROFILES] ?: false }
        .distinctUntilChanged()

    val preAmpGainFlow: Flow<Float> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_PREAMP_GAIN] ?: 0.0f }
        .distinctUntilChanged()

    val eqEnabledFlow: Flow<Boolean> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_EQ_ENABLED] ?: false }
        .distinctUntilChanged()

    val eqBandsFlow: Flow<List<Int>> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_EQ_BANDS] ?: "" }
        .distinctUntilChanged()
        .map { raw ->
            if (raw.isNotBlank()) raw.split(",").mapNotNull { it.toIntOrNull() } else emptyList()
        }

    val bassBoostFlow: Flow<Float> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_BASS_BOOST] ?: 0.0f }
        .distinctUntilChanged()

    val cacheMaxMbFlow: Flow<Int> = dataStore.data
        .map { prefs -> prefs[SettingsDataStore.KEY_CACHE_MAX_MB] ?: 500 }
        .distinctUntilChanged()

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
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_SPEED] = speed
            prefs[SettingsDataStore.KEY_PITCH] = pitch
            prefs[SettingsDataStore.KEY_REVERB] = reverb
            prefs[SettingsDataStore.KEY_VINYL] = vinyl
            prefs[SettingsDataStore.KEY_FORMANT] = formant
            prefs[SettingsDataStore.KEY_TRANSIENT_MODE] = transientMode
            prefs[SettingsDataStore.KEY_REVERB_ROOM] = reverbRoomSize
            prefs[SettingsDataStore.KEY_REVERB_LOW_CUT] = reverbLowCutHz
            prefs[SettingsDataStore.KEY_REVERB_HIGH_CUT] = reverbHighCutHz
            prefs[SettingsDataStore.KEY_REVERB_PREDELAY] = reverbPreDelayMs
            prefs[SettingsDataStore.KEY_SPATIAL_MODE] = spatialMode
            prefs[SettingsDataStore.KEY_SPATIAL_INTENSITY] = spatialIntensity
            prefs[SettingsDataStore.KEY_NORMALIZATION_ENABLED] = normalizationEnabled
        }
    }

    suspend fun saveCrossfadeSeconds(seconds: Int) {
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_CROSSFADE_SECONDS] = seconds.coerceIn(0, 8)
        }
    }

    suspend fun saveAutoRouteProfiles(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[SettingsDataStore.KEY_AUTO_ROUTE_PROFILES] = enabled }
    }

    fun getRouteProfileSync(route: AudioOutputRoute): RouteDspProfile? =
        ModelJsonCodec.parseRouteProfileJson(uiPrefs.getString("dsp_route_profile_${route.id}", null))

    fun saveRouteProfileSync(route: AudioOutputRoute, profile: RouteDspProfile) {
        uiPrefs.edit()
            .putString("dsp_route_profile_${route.id}", ModelJsonCodec.routeProfileToJson(profile).toString())
            .apply()
    }

    fun getCustomDspPresetsSync(): List<CustomDspPreset> =
        ModelJsonCodec.parseCustomDspPresetsJson(uiPrefs.getString("custom_dsp_presets_json", null))

    fun saveCustomDspPresetsSync(presets: List<CustomDspPreset>) {
        uiPrefs.edit()
            .putString("custom_dsp_presets_json", ModelJsonCodec.customDspPresetsToJsonArray(presets).toString())
            .apply()
    }

    suspend fun savePreAmpGain(gainDb: Float) {
        dataStore.edit { prefs -> prefs[SettingsDataStore.KEY_PREAMP_GAIN] = gainDb }
    }

    suspend fun saveEqSettings(enabled: Boolean, bands: List<Int>, bassBoost: Float) {
        val bandsJoined = bands.joinToString(",")
        try {
            val eqPrefs = appContext.getSharedPreferences("user_eq_sync", Context.MODE_PRIVATE)
            eqPrefs.edit()
                .putBoolean("eq_enabled", enabled)
                .putString("eq_bands", bandsJoined)
                .putFloat("bass_boost", bassBoost)
                .apply()
        } catch (_: Exception) {}
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_EQ_ENABLED] = enabled
            prefs[SettingsDataStore.KEY_EQ_BANDS] = bandsJoined
            prefs[SettingsDataStore.KEY_BASS_BOOST] = bassBoost
        }
    }

    suspend fun saveCacheMaxMb(mb: Int) {
        try {
            val sp = appContext.getSharedPreferences("user_settings_cache", Context.MODE_PRIVATE)
            sp.edit().putInt("cache_max_mb", mb).apply()
        } catch (_: Exception) {}
        dataStore.edit { prefs ->
            prefs[SettingsDataStore.KEY_CACHE_MAX_MB] = mb
        }
    }
}
