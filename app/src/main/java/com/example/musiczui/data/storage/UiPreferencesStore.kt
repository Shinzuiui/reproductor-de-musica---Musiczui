package com.example.musiczui.data.storage

import android.content.SharedPreferences
import com.example.musiczui.model.PlaybackOrigin

internal class UiPreferencesStore(
    private val uiPrefsProvider: () -> SharedPreferences
) {
    private val uiPrefs: SharedPreferences
        get() = uiPrefsProvider()

    fun getSavedTabSync(): Int = uiPrefs.getInt("last_selected_tab", 0).coerceIn(0, 3)

    fun saveSelectedTabSync(tabIndex: Int) {
        uiPrefs.edit().putInt("last_selected_tab", tabIndex.coerceIn(0, 3)).apply()
    }

    fun getSavedThemeIdSync(): String =
        uiPrefs.getString("spatial_theme_id", "DYNAMIC_ARTWORK") ?: "DYNAMIC_ARTWORK"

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

    fun getSavedArtworkEffectIdSync(): String =
        uiPrefs.getString("artwork_effect_id", "AURA") ?: "AURA"

    fun saveArtworkEffectIdSync(effectId: String) {
        uiPrefs.edit().putString("artwork_effect_id", effectId).apply()
    }

    fun getSavedPlayerSheetOpenSync(): Boolean =
        uiPrefs.getBoolean("was_player_sheet_open", false)

    fun savePlayerSheetOpenSync(isOpen: Boolean) {
        uiPrefs.edit().putBoolean("was_player_sheet_open", isOpen).apply()
    }

    fun getSavedPlaybackOriginSync(): PlaybackOrigin? =
        ModelJsonCodec.parsePlaybackOriginJson(uiPrefs.getString("last_playback_origin_json", null))

    fun savePlaybackOriginSync(origin: PlaybackOrigin?) {
        if (origin == null) {
            uiPrefs.edit().remove("last_playback_origin_json").apply()
            return
        }
        val obj = ModelJsonCodec.playbackOriginToJson(origin)
        uiPrefs.edit().putString("last_playback_origin_json", obj.toString()).apply()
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
}
