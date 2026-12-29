package com.example.musiczui.data

import android.net.Uri
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.util.cleanArtistDisplayName
import org.json.JSONArray
import org.json.JSONObject

data class BackupImportResult(
    val playlistsMerged: Int,
    val favoritesMerged: Int,
    val presetsMerged: Int,
    val restoredDsp: Boolean,
    val restoredStats: Boolean
)

/**
 * Serialización y restauración segura de backup completo en JSON local
 * (playlists, favoritos, ajustes DSP/EQ, perfiles por salida, presets, tema,
 * historial global y estadísticas de escucha).
 */
object BackupManager {
    private const val BACKUP_VERSION = 1

    private fun songToJson(song: Song): JSONObject = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("uri", song.uri.toString())
        put("albumArtUri", song.albumArtUri?.toString() ?: "")
        put("sourceUrl", song.sourceUrl ?: "")
    }

    private fun jsonToSong(obj: JSONObject): Song? {
        val uriStr = obj.optString("uri", "").takeIf { it.isNotBlank() } ?: return null
        val artistRaw = obj.optString("artist", "Desconocido")
        return Song(
            id = obj.optLong("id", uriStr.hashCode().toLong()),
            title = obj.optString("title", "Sin título"),
            artist = cleanArtistDisplayName(artistRaw).ifBlank { artistRaw },
            uri = Uri.parse(uriStr),
            albumArtUri = obj.optString("albumArtUri", "").takeIf { it.isNotBlank() && it != "null" }?.let(Uri::parse),
            sourceUrl = obj.optString("sourceUrl", "").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun dspToJson(dsp: DspSettings): JSONObject = JSONObject().apply {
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

    private fun jsonToDsp(obj: JSONObject): DspSettings = DspSettings(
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

    fun exportJson(
        settingsDataStore: SettingsDataStore,
        playlists: List<Playlist>,
        favorites: List<Song>,
        dspSettings: DspSettings,
        preAmpGainDb: Float,
        crossfadeSeconds: Int,
        autoRouteProfilesEnabled: Boolean,
        eqEnabled: Boolean,
        eqBands: List<Int>,
        bassBoost: Float
    ): String {
        val root = JSONObject().apply {
            put("app", "Musiczui")
            put("version", BACKUP_VERSION)
            put("exportedAtMs", System.currentTimeMillis())

            put("playlists", JSONArray().apply {
                for (p in playlists) {
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("createdAt", p.createdAt)
                        put("sourceUrl", p.sourceUrl ?: "")
                        p.lastSyncedAt?.let { put("lastSyncedAt", it) }
                        put("isDownloadedOffline", p.isDownloadedOffline)
                        put("isPinned", p.isPinned)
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
                        put("songs", JSONArray().apply {
                            p.songs.forEach { put(songToJson(it)) }
                        })
                    })
                }
            })

            put("favorites", JSONArray().apply {
                favorites.forEach { put(songToJson(it)) }
            })

            put("dsp", dspToJson(dspSettings))
            put("preAmpGainDb", preAmpGainDb.toDouble())
            put("crossfadeSeconds", crossfadeSeconds)
            put("autoRouteProfilesEnabled", autoRouteProfilesEnabled)

            put("eq", JSONObject().apply {
                put("enabled", eqEnabled)
                put("bands", JSONArray(eqBands))
                put("bassBoost", bassBoost.toDouble())
            })

            put("themeId", settingsDataStore.getSavedThemeIdSync())
            put("artworkEffectId", settingsDataStore.getSavedArtworkEffectIdSync())
            put("waveformZoomLevel", settingsDataStore.getSavedWaveformZoomLevelSync().toDouble())

            put("routeProfiles", JSONObject().apply {
                for (route in AudioOutputRoute.entries) {
                    settingsDataStore.getRouteProfileSync(route)?.let { prof ->
                        put(route.id, JSONObject().apply {
                            put("dsp", dspToJson(prof.dsp))
                            put("preAmpGainDb", prof.preAmpGainDb.toDouble())
                            put("eqEnabled", prof.eqEnabled)
                            put("eqBands", JSONArray(prof.eqBands))
                            put("bassBoost", prof.bassBoost.toDouble())
                        })
                    }
                }
            })

            put("customPresets", JSONArray().apply {
                settingsDataStore.getCustomDspPresetsSync().forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("dsp", dspToJson(p.dsp))
                        put("preAmpGainDb", p.preAmpGainDb.toDouble())
                    })
                }
            })

            val rawHistory = settingsDataStore.getRawGlobalHistoryJsonSync()
            if (rawHistory.isNotBlank()) {
                runCatching { put("globalHistory", JSONArray(rawHistory)) }
            }
            val rawStats = settingsDataStore.getListeningStatsRawJsonSync()
            if (rawStats.isNotBlank()) {
                runCatching { put("listeningStats", JSONObject(rawStats)) }
            }
            val savedAlbums = settingsDataStore.getSavedAlbumsSync()
            if (savedAlbums.isNotEmpty()) {
                put("savedAlbums", JSONArray().apply {
                    savedAlbums.forEach { a ->
                        put(JSONObject().apply {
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
                })
            }
        }
        return root.toString(2)
    }

    data class ParsedBackup(
        val playlists: List<Playlist>,
        val savedAlbums: List<SavedAlbum>,
        val favorites: List<Song>,
        val dsp: DspSettings?,
        val preAmpGainDb: Float?,
        val crossfadeSeconds: Int?,
        val autoRouteProfilesEnabled: Boolean?,
        val eqEnabled: Boolean?,
        val eqBands: List<Int>?,
        val bassBoost: Float?,
        val themeId: String?,
        val artworkEffectId: String?,
        val waveformZoomLevel: Float?,
        val routeProfiles: Map<AudioOutputRoute, RouteDspProfile>,
        val customPresets: List<CustomDspPreset>,
        val rawHistoryJson: String?,
        val rawStatsJson: String?
    )

    fun parseBackup(rawJson: String): Result<ParsedBackup> = runCatching {
        val root = JSONObject(rawJson)
        val playlists = mutableListOf<Playlist>()
        root.optJSONArray("playlists")?.let { arr ->
            for (i in 0 until arr.length()) {
                val pObj = arr.optJSONObject(i) ?: continue
                val id = pObj.optString("id", "").takeIf { it.isNotBlank() }
                    ?: java.util.UUID.randomUUID().toString()
                val name = pObj.optString("name", "").takeIf { it.isNotBlank() } ?: continue
                val songs = mutableListOf<Song>()
                pObj.optJSONArray("songs")?.let { sArr ->
                    for (j in 0 until sArr.length()) {
                        sArr.optJSONObject(j)?.let(::jsonToSong)?.let(songs::add)
                    }
                }
                val dismissed = pObj.optJSONArray("dismissedVideoIds")?.let { dArr ->
                    buildSet {
                        for (k in 0 until dArr.length()) {
                            dArr.optString(k).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                } ?: emptySet()
                playlists.add(
                    Playlist(
                        id = id,
                        name = name,
                        songs = songs,
                        createdAt = pObj.optLong("createdAt", System.currentTimeMillis()),
                        sourceUrl = pObj.optString("sourceUrl", "").takeIf { it.isNotBlank() && it != "null" },
                        lastSyncedAt = pObj.optLong("lastSyncedAt", 0L).takeIf { it > 0L },
                        isDownloadedOffline = pObj.optBoolean("isDownloadedOffline", false),
                        isPinned = pObj.optBoolean("isPinned", false),
                        customOrderKeys = pObj.optJSONArray("customOrderKeys")?.let { cArr ->
                            buildList(cArr.length()) {
                                for (k in 0 until cArr.length()) {
                                    cArr.optString(k).takeIf { it.isNotBlank() }?.let(::add)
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
                        dismissedVideoIds = dismissed
                    )
                )
            }
        }

        val savedAlbums = mutableListOf<SavedAlbum>()
        root.optJSONArray("savedAlbums")?.let { arr ->
            for (i in 0 until arr.length()) {
                val aObj = arr.optJSONObject(i) ?: continue
                val url = aObj.optString("url", "").takeIf { it.isNotBlank() } ?: continue
                val title = aObj.optString("title", "").takeIf { it.isNotBlank() } ?: continue
                val source = runCatching {
                    MusicSource.valueOf(aObj.optString("source", MusicSource.YOUTUBE.name))
                }.getOrDefault(MusicSource.YOUTUBE)
                savedAlbums.add(
                    SavedAlbum(
                        url = url,
                        title = title,
                        artist = aObj.optString("artist", "Artista"),
                        thumbnailUrl = aObj.optString("thumbnailUrl", "").takeIf { it.isNotBlank() && it != "null" },
                        trackCountText = aObj.optString("trackCountText", ""),
                        source = source,
                        isPinned = aObj.optBoolean("isPinned", false),
                        savedAtMs = aObj.optLong("savedAtMs", 0L)
                    )
                )
            }
        }

        val favorites = mutableListOf<Song>()
        root.optJSONArray("favorites")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let(::jsonToSong)?.let(favorites::add)
            }
        }

        val dsp = root.optJSONObject("dsp")?.let(::jsonToDsp)
        val eqObj = root.optJSONObject("eq")
        val eqBands = eqObj?.optJSONArray("bands")?.let { bArr ->
            List(bArr.length()) { bArr.optInt(it, 0) }
        }

        val routeProfiles = mutableMapOf<AudioOutputRoute, RouteDspProfile>()
        root.optJSONObject("routeProfiles")?.let { rpObj ->
            for (route in AudioOutputRoute.entries) {
                val pObj = rpObj.optJSONObject(route.id) ?: continue
                val dObj = pObj.optJSONObject("dsp") ?: continue
                val bandsArr = pObj.optJSONArray("eqBands")
                routeProfiles[route] = RouteDspProfile(
                    dsp = jsonToDsp(dObj),
                    preAmpGainDb = pObj.optDouble("preAmpGainDb", 0.0).toFloat().coerceIn(-10f, 10f),
                    eqEnabled = pObj.optBoolean("eqEnabled", false),
                    eqBands = if (bandsArr != null) List(bandsArr.length()) { bandsArr.optInt(it, 0) } else emptyList(),
                    bassBoost = pObj.optDouble("bassBoost", 0.0).toFloat().coerceIn(0f, 1f)
                )
            }
        }

        val customPresets = mutableListOf<CustomDspPreset>()
        root.optJSONArray("customPresets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name", "").takeIf { it.isNotBlank() } ?: continue
                val dObj = obj.optJSONObject("dsp") ?: continue
                customPresets.add(
                    CustomDspPreset(
                        id = id,
                        name = name,
                        dsp = jsonToDsp(dObj),
                        preAmpGainDb = obj.optDouble("preAmpGainDb", 0.0).toFloat().coerceIn(-10f, 10f)
                    )
                )
            }
        }

        ParsedBackup(
            playlists = playlists,
            savedAlbums = savedAlbums,
            favorites = favorites,
            dsp = dsp,
            preAmpGainDb = if (root.has("preAmpGainDb")) root.optDouble("preAmpGainDb", 0.0).toFloat().coerceIn(-10f, 10f) else null,
            crossfadeSeconds = if (root.has("crossfadeSeconds")) root.optInt("crossfadeSeconds", 0).coerceIn(0, 8) else null,
            autoRouteProfilesEnabled = if (root.has("autoRouteProfilesEnabled")) root.optBoolean("autoRouteProfilesEnabled", false) else null,
            eqEnabled = eqObj?.optBoolean("enabled", false),
            eqBands = eqBands,
            bassBoost = eqObj?.optDouble("bassBoost", 0.0)?.toFloat()?.coerceIn(0f, 1f),
            themeId = root.optString("themeId", "").takeIf { it.isNotBlank() },
            artworkEffectId = root.optString("artworkEffectId", "").takeIf { it.isNotBlank() },
            waveformZoomLevel = if (root.has("waveformZoomLevel")) root.optDouble("waveformZoomLevel", 1.0).toFloat().coerceIn(0f, 1f) else null,
            routeProfiles = routeProfiles,
            customPresets = customPresets,
            rawHistoryJson = root.optJSONArray("globalHistory")?.toString(),
            rawStatsJson = root.optJSONObject("listeningStats")?.toString()
        )
    }
}
