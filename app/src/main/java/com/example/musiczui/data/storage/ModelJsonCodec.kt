package com.example.musiczui.data.storage

import android.net.Uri
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.data.DspSettings
import com.example.musiczui.data.RouteDspProfile
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.cleanArtistDisplayName
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.optNullableString(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

data class SongWireData(
    val id: Long,
    val title: String,
    val artist: String,
    val uriString: String,
    val albumArtUriString: String?,
    val sourceUrl: String?
)

object ModelJsonCodec {

    fun songWireToJson(wire: SongWireData): JSONObject = JSONObject().apply {
        put("id", wire.id)
        put("title", wire.title)
        put("artist", wire.artist)
        put("uri", wire.uriString)
        put("albumArtUri", wire.albumArtUriString ?: "")
        put("sourceUrl", wire.sourceUrl ?: "")
    }

    fun jsonToSongWire(obj: JSONObject): SongWireData {
        val rawArtist = obj.getString("artist")
        return SongWireData(
            id = obj.getLong("id"),
            title = obj.getString("title"),
            artist = cleanArtistDisplayName(rawArtist).ifBlank { rawArtist },
            uriString = obj.getString("uri"),
            albumArtUriString = obj.optNullableString("albumArtUri"),
            sourceUrl = obj.optNullableString("sourceUrl")
        )
    }

    fun songToJson(song: Song): JSONObject = songWireToJson(
        SongWireData(
            id = song.id,
            title = song.title,
            artist = song.artist,
            uriString = song.uri.toString(),
            albumArtUriString = song.albumArtUri?.toString(),
            sourceUrl = song.sourceUrl
        )
    )

    fun jsonToSong(obj: JSONObject): Song {
        val wire = jsonToSongWire(obj)
        return Song(
            id = wire.id,
            title = wire.title,
            artist = wire.artist,
            uri = Uri.parse(wire.uriString),
            albumArtUri = wire.albumArtUriString?.let { Uri.parse(it) },
            sourceUrl = wire.sourceUrl
        )
    }

    fun parseSongsJson(rawJson: String): List<Song> {
        if (rawJson.isBlank()) return emptyList()
        val list = mutableListOf<Song>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                list.add(jsonToSong(jsonArray.getJSONObject(i)))
            }
        } catch (_: Exception) {}
        return list
    }

    fun songsToJsonArray(songs: List<Song>): JSONArray = JSONArray().apply {
        for (song in songs) {
            put(songToJson(song))
        }
    }

    fun youTubeResultToJson(item: YouTubeSearchResult): JSONObject = JSONObject().apply {
        put("title", item.title)
        put("uploader", item.uploader)
        put("url", item.url)
        put("thumbnailUrl", item.thumbnailUrl ?: "")
        put("durationText", item.durationText)
    }

    fun jsonToYouTubeResult(obj: JSONObject): YouTubeSearchResult {
        val rawUploader = obj.getString("uploader")
        return YouTubeSearchResult(
            title = obj.getString("title"),
            uploader = cleanArtistDisplayName(rawUploader).ifBlank { rawUploader },
            url = obj.getString("url"),
            thumbnailUrl = obj.optNullableString("thumbnailUrl"),
            durationText = obj.optString("durationText", "")
        )
    }

    fun parseYouTubeResultsJson(rawJson: String): List<YouTubeSearchResult> {
        if (rawJson.isBlank()) return emptyList()
        val list = mutableListOf<YouTubeSearchResult>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                list.add(jsonToYouTubeResult(jsonArray.getJSONObject(i)))
            }
        } catch (_: Exception) {}
        return list
    }

    fun youTubeResultsToJsonArray(items: List<YouTubeSearchResult>): JSONArray = JSONArray().apply {
        for (item in items) {
            put(youTubeResultToJson(item))
        }
    }

    fun artistToJson(artist: YouTubeArtistResult): JSONObject = JSONObject().apply {
        put("name", artist.name)
        put("url", artist.url)
        put("thumbnailUrl", artist.thumbnailUrl ?: "")
    }

    fun jsonToArtist(obj: JSONObject): YouTubeArtistResult? {
        val name = obj.optString("name", "")
        val url = obj.optString("url", "")
        if (name.isBlank() || url.isBlank()) return null
        return YouTubeArtistResult(
            name = name,
            url = url,
            thumbnailUrl = obj.optNullableString("thumbnailUrl")
        )
    }

    fun parseArtistJson(raw: String?): YouTubeArtistResult? {
        if (raw.isNullOrBlank()) return null
        return try {
            jsonToArtist(JSONObject(raw))
        } catch (_: Exception) {
            null
        }
    }

    fun artistsToJsonArray(artists: List<YouTubeArtistResult>): JSONArray = JSONArray().apply {
        for (a in artists) {
            put(artistToJson(a))
        }
    }

    fun parseArtistsJsonArray(arr: JSONArray?): List<YouTubeArtistResult> {
        if (arr == null) return emptyList()
        val out = mutableListOf<YouTubeArtistResult>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            jsonToArtist(obj)?.let(out::add)
        }
        return out
    }

    fun homeFeedToJson(feed: YouTubeHomeFeed): JSONObject = JSONObject().apply {
        put("generatedAtMs", feed.generatedAtMs)
        put("quickPicks", youTubeResultsToJsonArray(feed.quickPicks))
        put("becauseArtistName", feed.becauseArtistName ?: "")
        put("becauseArtistSongs", youTubeResultsToJsonArray(feed.becauseArtistSongs))
        put("relatedArtists", artistsToJsonArray(feed.relatedArtists))
        put("moreForYou", youTubeResultsToJsonArray(feed.moreForYou))
    }

    fun parseHomeFeedJson(raw: String?): YouTubeHomeFeed? {
        if (raw.isNullOrBlank()) return null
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

    fun playbackOriginToJson(origin: PlaybackOrigin): JSONObject = JSONObject().apply {
        put("kind", origin.kind.name)
        put("label", origin.label)
        origin.playlistId?.let { put("playlistId", it) }
        origin.artist?.let { a ->
            put("artist", artistToJson(a))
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

    fun parsePlaybackOriginJson(raw: String?): PlaybackOrigin? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val kind = PlaybackOriginKind.valueOf(obj.optString("kind", ""))
            val label = obj.optString("label", "").takeIf { it.isNotBlank() } ?: return null
            val playlistId = obj.optNullableString("playlistId")
            val artist = obj.optJSONObject("artist")?.let { jsonToArtist(it) }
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

    fun savedAlbumsToJsonArray(albums: List<SavedAlbum>): JSONArray = JSONArray().apply {
        for (a in albums) {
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
    }

    fun parseSavedAlbumsJson(raw: String?): List<SavedAlbum> {
        if (raw.isNullOrBlank()) return emptyList()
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

    fun dspSettingsToJson(dsp: DspSettings): JSONObject = JSONObject().apply {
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

    fun parseDspSettingsJson(obj: JSONObject): DspSettings = DspSettings(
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

    fun routeProfileToJson(profile: RouteDspProfile): JSONObject = JSONObject().apply {
        put("dsp", dspSettingsToJson(profile.dsp))
        put("preAmpGainDb", profile.preAmpGainDb.toDouble())
        put("eqEnabled", profile.eqEnabled)
        put("eqBands", JSONArray(profile.eqBands))
        put("bassBoost", profile.bassBoost.toDouble())
    }

    fun parseRouteProfileJson(raw: String?): RouteDspProfile? {
        if (raw.isNullOrBlank()) return null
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

    fun customDspPresetsToJsonArray(presets: List<CustomDspPreset>): JSONArray = JSONArray().apply {
        for (p in presets.take(16)) {
            put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("dsp", dspSettingsToJson(p.dsp))
                    put("preAmpGainDb", p.preAmpGainDb.toDouble())
                }
            )
        }
    }

    fun parseCustomDspPresetsJson(raw: String?): List<CustomDspPreset> {
        if (raw.isNullOrBlank()) return emptyList()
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

    fun playlistsToJsonArray(playlists: List<Playlist>): JSONArray = JSONArray().apply {
        for (p in playlists) {
            put(
                JSONObject().apply {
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
            )
        }
    }

    fun parsePlaylistsJson(rawJson: String): List<Playlist> {
        if (rawJson.isBlank()) return emptyList()
        val list = mutableListOf<Playlist>()
        try {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                val pObj = jsonArray.getJSONObject(i)
                val songsArray = pObj.optJSONArray("songs") ?: JSONArray()
                val songs = mutableListOf<Song>()
                for (j in 0 until songsArray.length()) {
                    songs.add(jsonToSong(songsArray.getJSONObject(j)))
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
        return list
    }
}
