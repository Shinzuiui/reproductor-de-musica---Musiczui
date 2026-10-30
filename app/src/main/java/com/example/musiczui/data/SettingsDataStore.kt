package com.example.musiczui.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "user_settings")

data class DspSettings(
    val speed: Float = 1.0f,
    val pitchSemiTones: Float = 0.0f,
    val reverbWet: Float = 0.0f,
    val isVinylLinked: Boolean = false,
    val isFormantPreserved: Boolean = false
)

class SettingsDataStore(private val context: Context) {

    companion object {
        val KEY_SPEED = floatPreferencesKey("dsp_speed")
        val KEY_PITCH = floatPreferencesKey("dsp_pitch")
        val KEY_REVERB = floatPreferencesKey("dsp_reverb")
        val KEY_VINYL = booleanPreferencesKey("dsp_vinyl")
        val KEY_FORMANT = booleanPreferencesKey("dsp_formant")
        val KEY_EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val KEY_EQ_BANDS = stringPreferencesKey("eq_bands_levels") // Guardado como "0,0,0,0,0"
        val KEY_BASS_BOOST = floatPreferencesKey("bass_boost_strength")
        val KEY_PREAMP_GAIN = floatPreferencesKey("dsp_preamp_gain_db")
    }

    val dspSettingsFlow: Flow<DspSettings> = context.dataStore.data.map { prefs ->
        DspSettings(
            speed = prefs[KEY_SPEED] ?: 1.0f,
            pitchSemiTones = prefs[KEY_PITCH] ?: 0.0f,
            reverbWet = prefs[KEY_REVERB] ?: 0.0f,
            isVinylLinked = prefs[KEY_VINYL] ?: false,
            isFormantPreserved = prefs[KEY_FORMANT] ?: false
        )
    }

    suspend fun saveDspSettings(
        speed: Float,
        pitch: Float,
        reverb: Float,
        vinyl: Boolean,
        formant: Boolean
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SPEED] = speed
            prefs[KEY_PITCH] = pitch
            prefs[KEY_REVERB] = reverb
            prefs[KEY_VINYL] = vinyl
            prefs[KEY_FORMANT] = formant
        }
    }

    val eqEnabledFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[KEY_EQ_ENABLED] ?: false
    }

    val eqBandsFlow: Flow<List<Int>> = context.dataStore.data.map { prefs ->
        val raw = prefs[KEY_EQ_BANDS] ?: ""
        if (raw.isNotBlank()) {
            raw.split(",").mapNotNull { it.toIntOrNull() }
        } else {
            emptyList()
        }
    }

    val bassBoostFlow: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_BASS_BOOST] ?: 0.0f
    }

    suspend fun saveEqSettings(enabled: Boolean, bands: List<Int>, bassBoost: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_EQ_ENABLED] = enabled
            prefs[KEY_EQ_BANDS] = bands.joinToString(",")
            prefs[KEY_BASS_BOOST] = bassBoost
        }
    }

    val preAmpGainFlow: Flow<Float> = context.dataStore.data.map { prefs ->
        prefs[KEY_PREAMP_GAIN] ?: 0.0f
    }

    suspend fun savePreAmpGain(gainDb: Float) {
        context.dataStore.edit { prefs ->
            prefs[KEY_PREAMP_GAIN] = gainDb
        }
    }
}