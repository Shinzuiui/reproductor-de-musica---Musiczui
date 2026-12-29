package com.example.musiczui.soundcloud

import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubePlaylistResult
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.cleanArtistDisplayName
import com.example.musiczui.util.formatDurationSec
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.optNonNullString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val v = optString(key, "").trim()
    return v.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

internal object SoundCloudParsers {
    private const val NEW_RELEASE_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L

    fun upgradeArtworkUrl(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.equals("null", ignoreCase = true)) return null
        return raw
            .replace("-large.", "-t500x500.")
            .replace("-t50x50.", "-t500x500.")
            .replace("-badge.", "-t500x500.")
            .replace("-small.", "-t500x500.")
    }

    fun pickBestTranscoding(track: JSONObject): JSONObject? {
        val policy = track.optString("policy", "ALLOW").uppercase()
        if (policy == "BLOCK" || policy == "SNIP") return null

        val transcodings = track.optJSONObject("media")?.optJSONArray("transcodings") ?: return null
        var bestHlsAac: JSONObject? = null
        var bestHlsMp3: JSONObject? = null
        var bestProgressive: JSONObject? = null

        for (i in 0 until transcodings.length()) {
            val tr = transcodings.optJSONObject(i) ?: continue
            if (tr.optBoolean("snipped", false)) continue
            val fmt = tr.optJSONObject("format") ?: continue
            val proto = fmt.optString("protocol", "").lowercase()
            val mime = fmt.optString("mime_type", "").lowercase()
            val url = tr.optString("url", "")
            if (url.isBlank()) continue

            when (proto) {
                "hls" -> {
                    if (mime.contains("mp4") || mime.contains("mp4a") || mime.contains("aac")) {
                        if (bestHlsAac == null) bestHlsAac = tr
                    } else if (bestHlsMp3 == null) {
                        bestHlsMp3 = tr
                    }
                }
                "progressive" -> {
                    if (bestProgressive == null) bestProgressive = tr
                }
            }
        }

        // Priorizar HLS AAC 160k (máxima calidad), luego HLS MP3 y por último progresivo
        return bestHlsAac ?: bestHlsMp3 ?: bestProgressive
    }

    fun isTrackPlayable(track: JSONObject): Boolean = pickBestTranscoding(track) != null

    fun getTrackUnavailableReason(track: JSONObject): String? {
        val policy = track.optString("policy", "ALLOW").uppercase()
        if (policy == "SNIP") return "Go+"
        if (policy == "BLOCK") return "Región"
        if (pickBestTranscoding(track) != null) return null

        val transcodings = track.optJSONObject("media")?.optJSONArray("transcodings")
        if (transcodings != null) {
            var hasEncrypted = false
            var hasSnipped = false
            for (i in 0 until transcodings.length()) {
                val tr = transcodings.optJSONObject(i) ?: continue
                if (tr.optBoolean("snipped", false)) hasSnipped = true
                val proto = tr.optJSONObject("format")?.optString("protocol", "")?.lowercase().orEmpty()
                if (proto.contains("encrypted")) hasEncrypted = true
            }
            if (hasEncrypted) return "DRM"
            if (hasSnipped) return "Go+"
        }
        return "DRM"
    }

    fun parseTrackToSearchResult(
        track: JSONObject,
        fallbackArtist: String = "SoundCloud",
        requirePlayable: Boolean = true,
        unavailableReason: String? = null
    ): YouTubeSearchResult? {
        if (requirePlayable && !isTrackPlayable(track)) return null
        val title = track.optNonNullString("title") ?: return null
        val permalink = track.optNonNullString("permalink_url") ?: return null
        SoundCloudStreamResolver.rememberTrackMetadata(track)

        val user = track.optJSONObject("user")
        val rawArtist = user?.optNonNullString("username").orEmpty()
        val uploader = cleanArtistDisplayName(rawArtist).ifBlank { fallbackArtist }

        val rawArt = track.optNonNullString("artwork_url")
            ?: user?.optNonNullString("avatar_url")
        val durationSec = (track.optLong("duration", 0L) / 1000L).coerceAtLeast(0L)

        return YouTubeSearchResult(
            title = title,
            uploader = uploader,
            url = permalink,
            thumbnailUrl = upgradeArtworkUrl(rawArt),
            durationText = formatDurationSec(durationSec),
            unavailableReason = unavailableReason
        )
    }

    fun parseUserToArtistResult(user: JSONObject): YouTubeArtistResult? {
        val uid = user.optLong("id", 0L)
        val name = user.optNonNullString("username") ?: return null
        val permalink = user.optNonNullString("permalink_url") ?: return null
        if (uid > 0L) {
            SoundCloudStreamResolver.rememberUserId(permalink, uid)
        }
        val avatar = upgradeArtworkUrl(user.optNonNullString("avatar_url"))
        return YouTubeArtistResult(
            name = cleanArtistDisplayName(name).ifBlank { name },
            url = permalink,
            thumbnailUrl = avatar
        )
    }

    fun findFirstTrackArtwork(playlist: JSONObject): String? {
        val tracks = playlist.optJSONArray("tracks") ?: return null
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val tArt = t.optNonNullString("artwork_url")
            if (tArt != null) return tArt
        }
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val uAvatar = t.optJSONObject("user")?.optNonNullString("avatar_url")
            if (uAvatar != null) return uAvatar
        }
        return null
    }

    fun isOfficialRelease(playlist: JSONObject): Boolean {
        val isAlbum = playlist.optBoolean("is_album", false)
        val setType = playlist.optString("set_type", "").lowercase()
        return isAlbum || setType == "album" || setType == "ep" || setType == "single"
    }

    fun parsePlaylistToAlbumResult(
        playlist: JSONObject,
        fallbackArtist: String = "SoundCloud"
    ): YouTubeAlbumResult? {
        val title = playlist.optNonNullString("title") ?: return null
        val permalink = playlist.optNonNullString("permalink_url") ?: return null
        val user = playlist.optJSONObject("user")
        val artist = cleanArtistDisplayName(user?.optNonNullString("username")).ifBlank { fallbackArtist }
        val trackCount = playlist.optInt("track_count", 0)
        val isAlbum = playlist.optBoolean("is_album", false)
        val setType = playlist.optString("set_type", "").lowercase()
        val kindLabel = when {
            setType == "ep" -> "EP"
            setType == "single" -> "Single"
            isAlbum || setType == "album" -> "Álbum"
            else -> "Playlist"
        }
        val meta = if (trackCount > 0) "$kindLabel • $trackCount canciones" else kindLabel

        val rawArt = playlist.optNonNullString("artwork_url")
            ?: findFirstTrackArtwork(playlist)
            ?: user?.optNonNullString("avatar_url")

        return YouTubeAlbumResult(
            title = title,
            artist = artist,
            url = permalink,
            thumbnailUrl = upgradeArtworkUrl(rawArt),
            trackCountText = meta
        )
    }

    private fun parseIsoTimestampMs(raw: String?): Long? {
        if (raw.isNullOrBlank() || raw.equals("null", ignoreCase = true)) return null
        return runCatching {
            OffsetDateTime.parse(raw.trim()).toInstant().toEpochMilli()
        }.getOrElse {
            runCatching {
                Instant.parse(raw.trim()).toEpochMilli()
            }.getOrNull()
        }
    }

    private fun extractReleaseTimestampMs(obj: JSONObject): Long? {
        val raw = obj.optNonNullString("release_date")
            ?: obj.optNonNullString("display_date")
            ?: obj.optNonNullString("created_at")
        return parseIsoTimestampMs(raw)
    }

    fun pickNewReleaseBanner(
        rawPlaylists: List<JSONObject>,
        recentTracks: List<JSONObject>,
        officialName: String
    ): ArtistNewRelease? {
        val nowMs = System.currentTimeMillis()
        val minMs = nowMs - NEW_RELEASE_WINDOW_MS

        var bestRelease: ArtistNewRelease? = null
        var bestPriority = Int.MAX_VALUE

        for (pl in rawPlaylists) {
            val ts = extractReleaseTimestampMs(pl) ?: continue
            if (ts < minMs || ts > nowMs + 86_400_000L) continue
            val parsed = parsePlaylistToAlbumResult(pl, fallbackArtist = officialName) ?: continue
            val setType = pl.optString("set_type", "").lowercase()
            val isAlbum = pl.optBoolean("is_album", false)
            val (badge, prio) = when {
                setType == "ep" -> "¡Dale play al nuevo EP!" to 1
                setType == "single" -> "¡Dale play al nuevo sencillo!" to 2
                isAlbum || setType == "album" -> "¡Dale play al nuevo álbum!" to 0
                else -> "¡Nuevo set disponible!" to 3
            }
            if (prio < bestPriority || (prio == bestPriority && ts > (bestRelease?.publishedAtMs ?: 0L))) {
                bestPriority = prio
                bestRelease = ArtistNewRelease(
                    badgeTitle = badge,
                    title = parsed.title,
                    thumbnailUrl = parsed.thumbnailUrl,
                    targetAlbum = parsed,
                    publishedAtMs = ts
                )
            }
        }

        if (bestRelease != null && bestPriority <= 2) {
            return bestRelease
        }

        var newestTrack: ArtistNewRelease? = null
        for (tr in recentTracks) {
            if (!isTrackPlayable(tr)) continue
            val ts = extractReleaseTimestampMs(tr) ?: continue
            if (ts < minMs || ts > nowMs + 86_400_000L) continue
            val parsed = parseTrackToSearchResult(tr, fallbackArtist = officialName, requirePlayable = false)
                ?: continue
            if (newestTrack == null || ts > newestTrack.publishedAtMs) {
                newestTrack = ArtistNewRelease(
                    badgeTitle = "¡Dale play al nuevo lanzamiento!",
                    title = parsed.title,
                    thumbnailUrl = parsed.thumbnailUrl,
                    targetSong = parsed,
                    publishedAtMs = ts
                )
            }
        }
        return newestTrack ?: bestRelease
    }

    fun parseRepostsCollection(
        obj: JSONObject,
        fallbackArtist: String
    ): Triple<List<YouTubeSearchResult>, List<YouTubeAlbumResult>, String?> {
        val coll = obj.optJSONArray("collection") ?: JSONArray()
        val repTracks = mutableListOf<YouTubeSearchResult>()
        val repPlaylists = mutableListOf<YouTubeAlbumResult>()
        val seenTracks = HashSet<String>()
        val seenPlaylists = HashSet<String>()
        for (i in 0 until coll.length()) {
            val item = coll.optJSONObject(i) ?: continue
            val trackObj = item.optJSONObject("track")
            val playlistObj = item.optJSONObject("playlist")
            when {
                trackObj != null -> {
                    val parsed = parseTrackToSearchResult(
                        trackObj,
                        fallbackArtist = fallbackArtist,
                        requirePlayable = true
                    ) ?: continue
                    if (seenTracks.add(parsed.url)) {
                        repTracks.add(parsed)
                    }
                }
                playlistObj != null -> {
                    val parsed = parsePlaylistToAlbumResult(
                        playlistObj,
                        fallbackArtist = fallbackArtist
                    ) ?: continue
                    if (seenPlaylists.add(parsed.url)) {
                        repPlaylists.add(parsed)
                    }
                }
            }
        }
        val nextHref = obj.optNonNullString("next_href")
        return Triple(repTracks, repPlaylists, nextHref)
    }

    fun parsePlaylistObject(
        obj: JSONObject,
        fallbackArtist: String = "SoundCloud",
        includeUnavailable: Boolean = false
    ): Result<YouTubePlaylistResult> {
        val title = obj.optNonNullString("title") ?: "Set de SoundCloud"
        val user = obj.optJSONObject("user")
        val uploader = cleanArtistDisplayName(user?.optNonNullString("username")).ifBlank { fallbackArtist }
        val rawBanner = obj.optNonNullString("artwork_url")
            ?: findFirstTrackArtwork(obj)
            ?: user?.optNonNullString("avatar_url")
        val bannerUrl = upgradeArtworkUrl(rawBanner)

        val tracksArr = obj.optJSONArray("tracks") ?: JSONArray()
        val fullById = HashMap<Long, JSONObject>()
        val orderedIds = mutableListOf<Long>()
        val missingIds = mutableListOf<Long>()

        for (i in 0 until tracksArr.length()) {
            val t = tracksArr.optJSONObject(i) ?: continue
            val id = t.optLong("id", 0L)
            if (id <= 0L) continue
            orderedIds.add(id)
            if (t.has("title") && t.has("media")) {
                fullById[id] = t
            } else {
                missingIds.add(id)
            }
        }

        // SoundCloud devuelve solo stubs {id} tras las primeras 5 pistas: hidratar en lotes de 50
        var hydrateFailed = false
        for (chunk in missingIds.chunked(50)) {
            val res = runCatching {
                val hydrated = SoundCloudApiClient.apiGetJsonArray(
                    "/tracks",
                    mapOf("ids" to chunk.joinToString(","))
                )
                for (i in 0 until hydrated.length()) {
                    val t = hydrated.optJSONObject(i) ?: continue
                    val id = t.optLong("id", 0L)
                    if (id > 0L) fullById[id] = t
                }
            }
            if (res.isFailure) hydrateFailed = true
        }

        val parsedTracks = mutableListOf<YouTubeSearchResult>()
        val seen = HashSet<String>()
        var hasSnip = false
        var hasDrm = false
        var hasBlock = false
        for (id in orderedIds) {
            val t = fullById[id] ?: continue
            val reason = getTrackUnavailableReason(t)
            when (reason) {
                "Go+" -> hasSnip = true
                "DRM" -> hasDrm = true
                "Región" -> hasBlock = true
            }
            if (reason != null && !includeUnavailable) continue
            val parsed = parseTrackToSearchResult(
                track = t,
                fallbackArtist = uploader,
                requirePlayable = false,
                unavailableReason = reason
            ) ?: continue
            if (seen.add(parsed.url)) {
                parsedTracks.add(
                    if (parsed.thumbnailUrl == null && bannerUrl != null) {
                        parsed.copy(thumbnailUrl = bannerUrl)
                    } else {
                        parsed
                    }
                )
            }
        }

        if (parsedTracks.isEmpty()) {
            val msg = when {
                hydrateFailed && missingIds.isNotEmpty() ->
                    "No se pudieron cargar las pistas del set"
                hasDrm && !hasSnip && !hasBlock ->
                    "Las pistas de este álbum están protegidas por DRM (solo app oficial de SoundCloud)"
                hasSnip && !hasDrm && !hasBlock ->
                    "Solo para SoundCloud Go+ (sin pistas gratuitas en este set)"
                hasBlock && !hasSnip && !hasDrm ->
                    "Este set no está disponible en tu región"
                hasDrm ->
                    "Este set no tiene pistas reproducibles sin DRM"
                else ->
                    "Este set no tiene pistas gratuitas reproducibles"
            }
            return Result.failure(IOException(msg))
        }

        val resolvedBanner = bannerUrl ?: parsedTracks.firstNotNullOfOrNull { it.thumbnailUrl }
        return Result.success(
            YouTubePlaylistResult(
                title = title,
                uploader = uploader,
                bannerUrl = resolvedBanner,
                tracks = parsedTracks
            )
        )
    }

    fun parseUserLikes(
        userObj: JSONObject,
        maxItems: Int = 500
    ): Result<YouTubePlaylistResult> {
        val uid = userObj.optLong("id", 0L)
        if (uid <= 0L) {
            return Result.failure(IOException("Perfil de SoundCloud inválido"))
        }
        val username = cleanArtistDisplayName(userObj.optString("username", ""))
            .ifBlank { "SoundCloud" }
        val avatarUrl = upgradeArtworkUrl(
            userObj.optNonNullString("avatar_url")
        )

        val collected = mutableListOf<YouTubeSearchResult>()
        val seen = HashSet<String>()
        var nextUrl: String? = "${SoundCloudApiClient.API_BASE}/users/$uid/track_likes?limit=50"
        var pages = 0

        while (nextUrl != null && collected.size < maxItems && pages < 10) {
            val obj = SoundCloudApiClient.apiGetJson(nextUrl)
            val coll = obj.optJSONArray("collection") ?: JSONArray()
            var added = 0
            for (i in 0 until coll.length()) {
                val item = coll.optJSONObject(i) ?: continue
                val trackObj = item.optJSONObject("track") ?: item
                val parsed = parseTrackToSearchResult(
                    trackObj,
                    fallbackArtist = username,
                    requirePlayable = true
                ) ?: continue
                if (seen.add(parsed.url)) {
                    collected.add(parsed)
                    added++
                    if (collected.size >= maxItems) break
                }
            }
            if (added == 0 && coll.length() == 0) break
            nextUrl = obj.optNonNullString("next_href")
            pages++
        }

        if (collected.isEmpty()) {
            return Result.failure(IOException("No se encontraron Me gusta públicos reproducibles en SoundCloud"))
        }

        return Result.success(
            YouTubePlaylistResult(
                title = "Me gusta de $username",
                uploader = username,
                bannerUrl = collected.firstOrNull()?.thumbnailUrl ?: avatarUrl,
                tracks = collected
            )
        )
    }
}
