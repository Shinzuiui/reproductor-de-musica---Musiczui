package com.example.musiczui.data.storage

import android.content.SharedPreferences
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.ArtistListeningStat
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.ListeningStats
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.Song
import com.example.musiczui.model.TrackListeningStat
import com.example.musiczui.util.cleanArtistDisplayName
import org.json.JSONArray
import org.json.JSONObject

internal class HistoryAndStatsStore(
    private val uiPrefsProvider: () -> SharedPreferences
) {
    private val uiPrefs: SharedPreferences
        get() = uiPrefsProvider()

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
                out.add(
                    GlobalHistoryEntry(
                        song = ModelJsonCodec.jsonToSong(songObj),
                        source = source,
                        playedAtMs = playedAtMs
                    )
                )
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
                    put("song", ModelJsonCodec.songToJson(entry.song))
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

    fun getRawGlobalHistoryJsonSync(): String = uiPrefs.getString("global_play_history_json", "") ?: ""

    fun saveRawGlobalHistoryJsonSync(json: String) {
        uiPrefs.edit().putString("global_play_history_json", json).apply()
    }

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
}
