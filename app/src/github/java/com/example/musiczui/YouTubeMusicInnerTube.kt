package com.example.musiczui

import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistDetails
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeBrowseEndpoint
import com.example.musiczui.model.YouTubePlaylistResult
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.cleanArtistDisplayName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Cliente ligero de InnerTube (WEB_REMIX) de YouTube Music sobre OkHttp + org.json.
 * Permite obtener perfiles oficiales, discografía verificada (álbumes, EPs y sencillos),
 * lista completa de canciones y detalle de álbumes (MPREb_...) sin dependencias externas.
 */
object YouTubeMusicInnerTube {
    private const val BASE_URL = "https://music.youtube.com/youtubei/v1"
    private const val ORIGIN = "https://music.youtube.com"
    private const val CLIENT_NAME = "WEB_REMIX"
    private const val CLIENT_VERSION = "1.20260101.01.00"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private const val PARAMS_SEARCH_ARTISTS = "EgWKAQIgAWoKEAkQBRAKEAMQBA=="
    private const val PARAMS_SEARCH_SONGS = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val CHANNEL_ID_REGEX = Regex("""(?:channel/|/)(UC[A-Za-z0-9_-]{20,})""")
    private val ALBUM_BROWSE_ID_REGEX = Regex("""/browse/(MPREb_[A-Za-z0-9_-]+)""")
    private val DURATION_REGEX = Regex("""^\d+:\d{2}(?::\d{2})?$""")
    private val LOW_RES_THUMB_REGEX = Regex("""=w\d+-h\d+""")
    private val VIEW_COUNT_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*(k|mil|m|b)?\s*(?:vistas|views|reproducciones|plays)""",
        RegexOption.IGNORE_CASE
    )
    private val RADIO_SPAM_KEYWORDS = listOf(
        "podcast", "gameplay", "resumen", "review", "reacción", "reaccion", "reaction",
        "tutorial", "vlog", "entrevista", "interview", "parodia", "documental",
        "slowed", "sped up", "speed up", "nightcore", "8d audio", "tiktok", "tik tok",
        "full album", "compilación", "live stream", "en vivo", "capítulo", "episodio",
        "instrumental", "karaoke"
    )

    fun extractChannelId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        if (trimmed.startsWith("UC") && trimmed.length >= 22 && !trimmed.contains("/")) {
            return trimmed
        }
        return CHANNEL_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    fun extractAlbumBrowseId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        if (trimmed.startsWith("MPREb_") && !trimmed.contains("/")) {
            return trimmed
        }
        return ALBUM_BROWSE_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    private fun upgradeThumbnailUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val normalized = if (raw.startsWith("//")) "https:$raw" else raw
        return if (normalized.contains("googleusercontent.com") && LOW_RES_THUMB_REGEX.containsMatchIn(normalized)) {
            LOW_RES_THUMB_REGEX.replace(normalized, "=w544-h544")
        } else {
            normalized
        }
    }

    private fun post(endpoint: String, payload: JSONObject): JSONObject {
        val contextObj = JSONObject().put(
            "client",
            JSONObject()
                .put("clientName", CLIENT_NAME)
                .put("clientVersion", CLIENT_VERSION)
                .put("hl", "es-419")
                .put("gl", "CL")
        )
        payload.put("context", contextObj)

        val request = Request.Builder()
            .url("$BASE_URL/$endpoint?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .header("Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "es-419,es;q=0.9,en;q=0.8")
            .build()

        NetworkClient.sharedHttpClient.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                throw IOException("InnerTube $endpoint HTTP ${response.code}")
            }
            if (bodyStr.isBlank()) {
                throw IOException("Respuesta vacía de YouTube Music")
            }
            return JSONObject(bodyStr)
        }
    }

    private fun joinRuns(textObj: JSONObject?): String {
        val runs = textObj?.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text", "") ?: "")
        }
        return sb.toString().trim()
    }

    private fun extractLastThumbnailUrl(container: JSONObject?): String? {
        if (container == null) return null
        val thumbs = container.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: container.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
            ?: container.optJSONArray("thumbnails")
            ?: return null
        if (thumbs.length() == 0) return null
        val last = thumbs.optJSONObject(thumbs.length() - 1) ?: return null
        return upgradeThumbnailUrl(last.optString("url", ""))
    }

    private fun collectObjectsByKey(node: Any?, targetKey: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                val matched = node.optJSONObject(targetKey)
                if (matched != null) {
                    out.add(matched)
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == targetKey) continue
                    val child = node.opt(key)
                    if (child is JSONObject || child is JSONArray) {
                        collectObjectsByKey(child, targetKey, out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val child = node.opt(i)
                    if (child is JSONObject || child is JSONArray) {
                        collectObjectsByKey(child, targetKey, out)
                    }
                }
            }
        }
    }

    private fun extractFlexColumnText(item: JSONObject, index: Int): String {
        val flexCols = item.optJSONArray("flexColumns") ?: return ""
        val col = flexCols.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        return joinRuns(col)
    }

    private fun extractFixedColumnText(item: JSONObject, index: Int): String {
        val fixedCols = item.optJSONArray("fixedColumns") ?: return ""
        val col = fixedCols.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
            ?.optJSONObject("text")
        return joinRuns(col)
    }

    private fun extractVideoIdFromItem(item: JSONObject): String? {
        val fromPlaylistData = item.optJSONObject("playlistItemData")
            ?.optString("videoId", "")
            ?.takeIf { it.isNotBlank() }
        if (fromPlaylistData != null) return fromPlaylistData

        val fromOverlay = item.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId", "")
            ?.takeIf { it.isNotBlank() }
        if (fromOverlay != null) return fromOverlay

        val flex0Nav = item.optJSONArray("flexColumns")
            ?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
            ?.optJSONObject(0)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId", "")
            ?.takeIf { it.isNotBlank() }
        if (flex0Nav != null) return flex0Nav

        return item.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId", "")
            ?.takeIf { it.isNotBlank() }
    }

    private fun parseSongRow(
        item: JSONObject,
        fallbackArtist: String,
        fallbackThumb: String? = null
    ): YouTubeSearchResult? {
        val videoId = extractVideoIdFromItem(item) ?: return null
        val title = extractFlexColumnText(item, 0).ifBlank { return null }
        val metaCol = extractFlexColumnText(item, 1)
        val metaParts = metaCol
            .split("•")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val fixedDuration = extractFixedColumnText(item, 0).takeIf { DURATION_REGEX.matches(it) }
        val inlineDuration = metaParts.lastOrNull { DURATION_REGEX.matches(it) }
        val durationText = fixedDuration ?: inlineDuration ?: ""

        val artistCandidate = metaParts.firstOrNull { part ->
            !DURATION_REGEX.matches(part) &&
                !part.contains("reproducciones", ignoreCase = true) &&
                !part.contains("vistas", ignoreCase = true) &&
                !part.contains("views", ignoreCase = true) &&
                !part.contains("plays", ignoreCase = true)
        }
        val uploader = cleanArtistDisplayName(artistCandidate).ifBlank {
            cleanArtistDisplayName(fallbackArtist).ifBlank { fallbackArtist }
        }

        val thumb = extractLastThumbnailUrl(item.optJSONObject("thumbnail")) ?: fallbackThumb

        return YouTubeSearchResult(
            title = title,
            uploader = uploader,
            url = "https://music.youtube.com/watch?v=$videoId",
            thumbnailUrl = thumb,
            durationText = durationText
        )
    }

    private fun parseTwoRowAlbumCard(card: JSONObject, fallbackArtist: String): YouTubeAlbumResult? {
        val browseId = card.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId", "")
            ?.takeIf { it.startsWith("MPREb_") }
            ?: return null

        val title = joinRuns(card.optJSONObject("title")).ifBlank { return null }
        val subtitle = joinRuns(card.optJSONObject("subtitle"))
        val subtitleParts = subtitle.split("•").map { it.trim() }.filter { it.isNotEmpty() }

        val artistFromSub = subtitleParts.firstOrNull { part ->
            !part.equals("Álbum", ignoreCase = true) &&
                !part.equals("Album", ignoreCase = true) &&
                !part.equals("Sencillo", ignoreCase = true) &&
                !part.equals("Single", ignoreCase = true) &&
                !part.equals("EP", ignoreCase = true) &&
                !part.matches(Regex("""^\d{4}$"""))
        }

        val thumb = extractLastThumbnailUrl(card.optJSONObject("thumbnailRenderer"))
        val displayMeta = if (subtitle.isNotBlank()) subtitle else "Álbum / EP"

        return YouTubeAlbumResult(
            title = title,
            artist = artistFromSub ?: fallbackArtist,
            url = "https://music.youtube.com/browse/$browseId",
            thumbnailUrl = thumb,
            trackCountText = displayMeta
        )
    }

    private fun parseBrowseEndpoint(obj: JSONObject?): YouTubeBrowseEndpoint? {
        val bid = obj?.optString("browseId", "")?.takeIf { it.isNotBlank() } ?: return null
        val params = obj.optString("params", "").takeIf { it.isNotBlank() }
        return YouTubeBrowseEndpoint(browseId = bid, params = params)
    }

    private fun extractContinuationToken(root: JSONObject): String? {
        val contItems = mutableListOf<JSONObject>()
        collectObjectsByKey(root, "continuationItemRenderer", contItems)
        for (ci in contItems) {
            val token = ci.optJSONObject("continuationEndpoint")
                ?.optJSONObject("continuationCommand")
                ?.optString("token", "")
                ?.takeIf { it.isNotBlank() }
            if (token != null) return token
        }

        val nextConts = mutableListOf<JSONObject>()
        collectObjectsByKey(root, "nextContinuationData", nextConts)
        for (nc in nextConts) {
            val token = nc.optString("continuation", "").takeIf { it.isNotBlank() }
            if (token != null) return token
        }
        return null
    }

    suspend fun searchArtist(query: String): YouTubeArtistResult? = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("query", query)
                .put("params", PARAMS_SEARCH_ARTISTS)
            val root = post("search", payload)
            val items = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicResponsiveListItemRenderer", items)

            for (item in items) {
                val browseId = item.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId", "")
                    ?.takeIf { it.startsWith("UC") }
                    ?: continue
                val name = extractFlexColumnText(item, 0).ifBlank { query }
                val thumb = extractLastThumbnailUrl(item.optJSONObject("thumbnail"))
                return@withContext YouTubeArtistResult(
                    name = name,
                    url = "https://music.youtube.com/channel/$browseId",
                    thumbnailUrl = thumb
                )
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    data class YouTubeSearchSongsPage(
        val songs: List<YouTubeSearchResult>,
        val continuationToken: String?
    )

    suspend fun searchSongsPage(
        query: String? = null,
        continuationToken: String? = null,
        limit: Int = 25
    ): Result<YouTubeSearchSongsPage> =
        withContext(Dispatchers.IO) {
            try {
                val payload = if (!continuationToken.isNullOrBlank()) {
                    JSONObject().put("continuation", continuationToken)
                } else {
                    JSONObject()
                        .put("query", query.orEmpty())
                        .put("params", PARAMS_SEARCH_SONGS)
                }
                val root = post("search", payload)
                val items = mutableListOf<JSONObject>()
                collectObjectsByKey(root, "musicResponsiveListItemRenderer", items)

                val results = mutableListOf<YouTubeSearchResult>()
                val seen = HashSet<String>()
                for (item in items) {
                    val parsed = parseSongRow(item, fallbackArtist = "Artista") ?: continue
                    if (seen.add(parsed.url)) {
                        results.add(parsed)
                        if (results.size >= limit) break
                    }
                }
                val nextToken = extractContinuationToken(root)
                    ?.takeIf { it != continuationToken }
                Result.success(YouTubeSearchSongsPage(results, nextToken))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun searchSongs(query: String, limit: Int = 25): Result<List<YouTubeSearchResult>> =
        searchSongsPage(query = query, continuationToken = null, limit = limit).map { it.songs }

    suspend fun resolveArtistChannelId(artistName: String, artistUrl: String?): String? {
        extractChannelId(artistUrl)?.let { return it }
        return searchArtist(artistName)?.let { extractChannelId(it.url) }
    }

    suspend fun fetchArtistOverview(
        artistName: String,
        artistUrl: String
    ): Result<YouTubeArtistDetails> = withContext(Dispatchers.IO) {
        try {
            val channelId = resolveArtistChannelId(artistName, artistUrl)
                ?: return@withContext Result.failure(IOException("No se encontró el canal oficial del artista"))

            val root = post("browse", JSONObject().put("browseId", channelId))

            val songs = mutableListOf<YouTubeSearchResult>()
            val seenSongUrls = HashSet<String>()
            var songsEndpoint: YouTubeBrowseEndpoint? = null

            val shelves = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicShelfRenderer", shelves)
            for (shelf in shelves) {
                val title = joinRuns(shelf.optJSONObject("title")).lowercase()
                val looksLikeSongs = title.contains("canci") || title.contains("song") ||
                    title.contains("top") || songs.isEmpty()
                if (!looksLikeSongs) continue

                val items = mutableListOf<JSONObject>()
                collectObjectsByKey(shelf, "musicResponsiveListItemRenderer", items)
                val shelfSongs = items.mapNotNull { parseSongRow(it, fallbackArtist = artistName) }
                if (shelfSongs.isNotEmpty()) {
                    for (song in shelfSongs) {
                        if (seenSongUrls.add(song.url)) {
                            songs.add(song)
                        }
                    }
                    songsEndpoint = parseBrowseEndpoint(
                        shelf.optJSONObject("bottomEndpoint")?.optJSONObject("browseEndpoint")
                    )
                    break
                }
            }

            val albums = mutableListOf<YouTubeAlbumResult>()
            val singles = mutableListOf<YouTubeAlbumResult>()
            val seenAlbumUrls = HashSet<String>()
            val seenSingleUrls = HashSet<String>()
            var albumsEndpoint: YouTubeBrowseEndpoint? = null
            var singlesEndpoint: YouTubeBrowseEndpoint? = null

            val carousels = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicCarouselShelfRenderer", carousels)
            for (car in carousels) {
                val header = car.optJSONObject("header")
                    ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                val headerTitle = joinRuns(header?.optJSONObject("title")).lowercase()
                val moreEndpoint = parseBrowseEndpoint(
                    header?.optJSONObject("moreContentButton")
                        ?.optJSONObject("buttonRenderer")
                        ?.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                )

                val isAlbums = headerTitle.contains("lbum") || headerTitle.contains("album")
                val isSingles = headerTitle.contains("sencillo") || headerTitle.contains("single") ||
                    headerTitle.contains("ep")
                if (!isAlbums && !isSingles) continue

                val cards = mutableListOf<JSONObject>()
                collectObjectsByKey(car, "musicTwoRowItemRenderer", cards)
                for (card in cards) {
                    val parsed = parseTwoRowAlbumCard(card, fallbackArtist = artistName) ?: continue
                    if (isAlbums) {
                        if (seenAlbumUrls.add(parsed.url)) albums.add(parsed)
                    } else {
                        if (seenSingleUrls.add(parsed.url)) singles.add(parsed)
                    }
                }
                if (isAlbums && albumsEndpoint == null) {
                    albumsEndpoint = moreEndpoint
                } else if (isSingles && singlesEndpoint == null) {
                    singlesEndpoint = moreEndpoint
                }
            }

            if (songs.isEmpty() && albums.isEmpty() && singles.isEmpty()) {
                return@withContext Result.failure(IOException("Perfil de artista vacío"))
            }

            val newRelease = runCatching {
                fetchLatestArtistRelease(albums = albums, singles = singles)
            }.getOrNull()

            Result.success(
                YouTubeArtistDetails(
                    songs = songs,
                    albums = albums,
                    singles = singles,
                    songsEndpoint = songsEndpoint,
                    albumsEndpoint = albumsEndpoint,
                    singlesEndpoint = singlesEndpoint,
                    newRelease = newRelease
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun fetchLatestArtistRelease(
        albums: List<YouTubeAlbumResult>,
        singles: List<YouTubeAlbumResult>
    ): ArtistNewRelease? {
        val now = java.time.Instant.now()
        val nowMs = now.toEpochMilli()
        val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L
        val curYear = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).year
        val recentYears = listOf(curYear.toString(), (curYear - 1).toString())

        val candidates = buildList {
            albums.firstOrNull()?.let { add(it to false) }
            singles.firstOrNull()?.let { add(it to true) }
        }

        var best: ArtistNewRelease? = null
        for ((candidate, isSingleShelf) in candidates) {
            // Filtrar por año reciente antes de hacer consulta de fecha exacta
            if (recentYears.none { candidate.trackCountText.contains(it) }) continue
            val browseId = extractAlbumBrowseId(candidate.url) ?: continue
            val albumRoot = runCatching { post("browse", JSONObject().put("browseId", browseId)) }
                .getOrNull() ?: continue
            val videoId = Regex(""""videoId"\s*:\s*"([A-Za-z0-9_-]{11})"""")
                .find(albumRoot.toString())
                ?.groupValues
                ?.getOrNull(1)
                ?: continue
            val playerRoot = runCatching { post("player", JSONObject().put("videoId", videoId)) }
                .getOrNull() ?: continue
            val mf = playerRoot.optJSONObject("microformat")
                ?.optJSONObject("microformatDataRenderer")
                ?: continue
            val rawDate = mf.optString("publishDate", "").takeIf { it.isNotBlank() }
                ?: mf.optString("uploadDate", "").takeIf { it.isNotBlank() }
                ?: continue
            val tsMs = runCatching {
                java.time.OffsetDateTime.parse(rawDate.trim()).toInstant().toEpochMilli()
            }.getOrElse {
                runCatching { java.time.Instant.parse(rawDate.trim()).toEpochMilli() }.getOrNull()
            } ?: continue

            val ageMs = nowMs - tsMs
            if (ageMs < -86_400_000L || ageMs > sevenDaysMs) continue

            val metaLower = candidate.trackCountText.lowercase()
            val badge = when {
                metaLower.contains("ep") -> "¡Dale play al nuevo EP!"
                metaLower.contains("single") || metaLower.contains("sencillo") -> "¡Dale play al nuevo sencillo!"
                !isSingleShelf || metaLower.contains("lbum") || metaLower.contains("album") ->
                    "¡Dale play al nuevo álbum!"
                else -> "¡Dale play al nuevo lanzamiento!"
            }
            if (best == null || tsMs > best.publishedAtMs) {
                best = ArtistNewRelease(
                    badgeTitle = badge,
                    title = candidate.title,
                    thumbnailUrl = candidate.thumbnailUrl,
                    targetAlbum = candidate,
                    publishedAtMs = tsMs
                )
            }
        }
        return best
    }

    suspend fun fetchAllArtistSongs(
        endpoint: YouTubeBrowseEndpoint,
        fallbackArtist: String,
        maxItems: Int = 500
    ): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        try {
            val initialPayload = JSONObject().put("browseId", endpoint.browseId)
            if (!endpoint.params.isNullOrBlank()) {
                initialPayload.put("params", endpoint.params)
            }

            val collected = mutableListOf<YouTubeSearchResult>()
            val seen = HashSet<String>()

            var root = post("browse", initialPayload)
            var pageCount = 0
            val maxPages = 6

            while (true) {
                val items = mutableListOf<JSONObject>()
                collectObjectsByKey(root, "musicResponsiveListItemRenderer", items)
                var addedThisPage = 0
                for (item in items) {
                    val song = parseSongRow(item, fallbackArtist = fallbackArtist) ?: continue
                    if (seen.add(song.url)) {
                        collected.add(song)
                        addedThisPage++
                        if (collected.size >= maxItems) break
                    }
                }

                if (collected.size >= maxItems || pageCount >= maxPages || addedThisPage == 0) {
                    break
                }
                val token = extractContinuationToken(root) ?: break
                root = post("browse", JSONObject().put("continuation", token))
                pageCount++
            }

            Result.success(collected)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun fetchDiscographyCards(
        endpoint: YouTubeBrowseEndpoint,
        fallbackArtist: String
    ): List<YouTubeAlbumResult> {
        val payload = JSONObject().put("browseId", endpoint.browseId)
        if (!endpoint.params.isNullOrBlank()) {
            payload.put("params", endpoint.params)
        }
        val root = post("browse", payload)
        val cards = mutableListOf<JSONObject>()
        collectObjectsByKey(root, "musicTwoRowItemRenderer", cards)
        val out = mutableListOf<YouTubeAlbumResult>()
        val seen = HashSet<String>()
        for (card in cards) {
            val parsed = parseTwoRowAlbumCard(card, fallbackArtist = fallbackArtist) ?: continue
            if (seen.add(parsed.url)) {
                out.add(parsed)
            }
        }
        return out
    }

    suspend fun fetchAllArtistAlbums(
        initialAlbums: List<YouTubeAlbumResult>,
        initialSingles: List<YouTubeAlbumResult>,
        albumsEndpoint: YouTubeBrowseEndpoint?,
        singlesEndpoint: YouTubeBrowseEndpoint?,
        fallbackArtist: String
    ): Result<List<YouTubeAlbumResult>> = withContext(Dispatchers.IO) {
        try {
            val fullAlbums = if (albumsEndpoint != null) {
                runCatching { fetchDiscographyCards(albumsEndpoint, fallbackArtist) }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: initialAlbums
            } else {
                initialAlbums
            }

            val fullSingles = if (singlesEndpoint != null) {
                runCatching { fetchDiscographyCards(singlesEndpoint, fallbackArtist) }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: initialSingles
            } else {
                initialSingles
            }

            val merged = mutableListOf<YouTubeAlbumResult>()
            val seen = HashSet<String>()
            for (item in fullAlbums + fullSingles) {
                val key = extractAlbumBrowseId(item.url) ?: item.url
                if (seen.add(key)) {
                    merged.add(item)
                }
            }

            Result.success(merged)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun extractAlbumAudioPlaylistId(header: JSONObject?, trackItems: List<JSONObject>): String? {
        fun findPlaylistIdInNode(node: JSONObject?): String? {
            if (node == null) return null
            val watchEndpoints = mutableListOf<JSONObject>()
            collectObjectsByKey(node, "watchEndpoint", watchEndpoints)
            for (we in watchEndpoints) {
                val pid = we.optString("playlistId", "")
                if (pid.startsWith("OLAK5uy_")) return pid
            }
            val watchPlaylists = mutableListOf<JSONObject>()
            collectObjectsByKey(node, "watchPlaylistEndpoint", watchPlaylists)
            for (wp in watchPlaylists) {
                val pid = wp.optString("playlistId", "")
                if (pid.startsWith("OLAK5uy_")) return pid
            }
            return null
        }

        // 1. Botón de reproducir en la cabecera del álbum (playlist de audio oficial OLAK5uy_)
        findPlaylistIdInNode(header)?.let { return it }
        // 2. watchEndpoint.playlistId de la primera pista del álbum
        for (item in trackItems.take(3)) {
            findPlaylistIdInNode(item)?.let { return it }
        }
        return null
    }

    suspend fun fetchAlbumByBrowseId(
        browseId: String,
        fallbackArtist: String = "Artista"
    ): Result<YouTubePlaylistResult> = withContext(Dispatchers.IO) {
        try {
            val root = post("browse", JSONObject().put("browseId", browseId))

            val headers = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicResponsiveHeaderRenderer", headers)
            val header = headers.firstOrNull()

            val title = joinRuns(header?.optJSONObject("title")).ifBlank { "Álbum" }
            val uploader = joinRuns(header?.optJSONObject("straplineTextOne"))
                .ifBlank { fallbackArtist }
            val bannerUrl = extractLastThumbnailUrl(header?.optJSONObject("thumbnail"))

            val trackItems = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicResponsiveListItemRenderer", trackItems)

            // Preferir siempre la playlist de audio oficial (VLOLAK5uy_...):
            // MPREb_ suele sustituir pistas por OMV (videoclips originales/otro idioma o recaps en vivo),
            // mientras que VLOLAK5uy_ devuelve exclusivamente los videoId ATV (audio oficial del álbum).
            val audioPlaylistId = extractAlbumAudioPlaylistId(header, trackItems)
            val tracks = mutableListOf<YouTubeSearchResult>()
            val seen = HashSet<String>()

            if (audioPlaylistId != null) {
                runCatching {
                    var plRoot = post("browse", JSONObject().put("browseId", "VL$audioPlaylistId"))
                    var page = 0
                    while (page < 4) {
                        val plItems = mutableListOf<JSONObject>()
                        collectObjectsByKey(plRoot, "musicResponsiveListItemRenderer", plItems)
                        var added = 0
                        for (item in plItems) {
                            val track = parseSongRow(
                                item = item,
                                fallbackArtist = uploader,
                                fallbackThumb = bannerUrl
                            ) ?: continue
                            if (seen.add(track.url)) {
                                tracks.add(track)
                                added++
                            }
                        }
                        if (added == 0) break
                        val token = extractContinuationToken(plRoot) ?: break
                        plRoot = post("browse", JSONObject().put("continuation", token))
                        page++
                    }
                }
            }

            if (tracks.isEmpty()) {
                for (item in trackItems) {
                    val track = parseSongRow(
                        item = item,
                        fallbackArtist = uploader,
                        fallbackThumb = bannerUrl
                    ) ?: continue
                    if (seen.add(track.url)) {
                        tracks.add(track)
                    }
                }
            }

            if (tracks.isEmpty()) {
                return@withContext Result.failure(IOException("Álbum sin canciones disponibles"))
            }

            Result.success(
                YouTubePlaylistResult(
                    title = title,
                    uploader = uploader,
                    bannerUrl = bannerUrl,
                    tracks = tracks
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun parseDurationToSeconds(durationText: String): Int {
        val parts = durationText.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> -1
        }
    }

    private fun isTooLowViews(metaText: String): Boolean {
        val normalized = metaText.replace('\u00A0', ' ')
        val match = VIEW_COUNT_REGEX.find(normalized) ?: return false
        val numStr = match.groupValues[1].trim()
        val suffix = match.groupValues[2].trim().lowercase()
        val numeric = if (suffix.isNotEmpty()) {
            numStr.replace(",", ".").toDoubleOrNull() ?: return false
        } else {
            numStr.replace(".", "").replace(",", "").toDoubleOrNull() ?: return false
        }
        val total = when {
            suffix.startsWith("b") -> numeric * 1_000_000_000.0
            suffix.startsWith("m") -> numeric * 1_000_000.0
            suffix.startsWith("k") || suffix == "mil" -> numeric * 1_000.0
            else -> numeric
        }
        return total < 5_000.0
    }

    private fun parseRelatedArtistCard(card: JSONObject): YouTubeArtistResult? {
        val browseId = card.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId", "")
            ?.takeIf { it.startsWith("UC") }
            ?: return null
        val name = joinRuns(card.optJSONObject("title")).ifBlank { return null }
        val thumb = extractLastThumbnailUrl(card.optJSONObject("thumbnailRenderer"))
        return YouTubeArtistResult(
            name = name,
            url = "https://music.youtube.com/channel/$browseId",
            thumbnailUrl = thumb
        )
    }

    suspend fun fetchArtistDiscoveryBundle(
        artistName: String,
        artistUrl: String? = null
    ): Result<Pair<String, List<YouTubeArtistResult>>> = withContext(Dispatchers.IO) {
        try {
            val resolvedArtist = if (!artistUrl.isNullOrBlank() && extractChannelId(artistUrl) != null) {
                YouTubeArtistResult(artistName, artistUrl, null)
            } else {
                searchArtist(artistName)
                    ?: return@withContext Result.failure(IOException("No se encontró el artista"))
            }
            val channelId = extractChannelId(resolvedArtist.url)
                ?: return@withContext Result.failure(IOException("Canal inválido"))

            val root = post("browse", JSONObject().put("browseId", channelId))
            val carousels = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicCarouselShelfRenderer", carousels)

            val related = mutableListOf<YouTubeArtistResult>()
            val seenIds = HashSet<String>()
            seenIds.add(channelId)

            for (car in carousels) {
                val header = car.optJSONObject("header")
                    ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                val headerTitle = joinRuns(header?.optJSONObject("title")).lowercase()
                val isRelated = headerTitle.contains("fans") ||
                    headerTitle.contains("gustar") ||
                    headerTitle.contains("similar") ||
                    headerTitle.contains("also like")
                if (!isRelated) continue

                val cards = mutableListOf<JSONObject>()
                collectObjectsByKey(car, "musicTwoRowItemRenderer", cards)
                for (card in cards) {
                    val artist = parseRelatedArtistCard(card) ?: continue
                    val id = extractChannelId(artist.url) ?: continue
                    if (seenIds.add(id)) {
                        related.add(artist)
                    }
                }
            }

            Result.success(resolvedArtist.name to related)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun fetchArtistTopSongsByChannelId(
        artistUrl: String,
        fallbackArtist: String,
        limit: Int = 3
    ): List<YouTubeSearchResult> = withContext(Dispatchers.IO) {
        try {
            val channelId = extractChannelId(artistUrl) ?: return@withContext emptyList()
            val root = post("browse", JSONObject().put("browseId", channelId))
            val shelves = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicShelfRenderer", shelves)

            for (shelf in shelves) {
                val title = joinRuns(shelf.optJSONObject("title")).lowercase()
                val looksLikeSongs = title.contains("canci") || title.contains("song") ||
                    title.contains("top")
                if (!looksLikeSongs && shelf !== shelves.first()) continue

                val items = mutableListOf<JSONObject>()
                collectObjectsByKey(shelf, "musicResponsiveListItemRenderer", items)
                val songs = mutableListOf<YouTubeSearchResult>()
                val seen = HashSet<String>()
                for (item in items) {
                    val song = parseSongRow(item, fallbackArtist = fallbackArtist) ?: continue
                    if (seen.add(song.url)) {
                        songs.add(song)
                        if (songs.size >= limit) break
                    }
                }
                if (songs.isNotEmpty()) return@withContext songs
            }
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun fetchRadioMix(
        videoId: String,
        limit: Int = 20,
        allowInstrumental: Boolean = false
    ): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject()
                .put("videoId", videoId)
                .put("playlistId", "RDAMVM$videoId")
            val root = post("next", payload)
            val items = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "playlistPanelVideoRenderer", items)

            val out = mutableListOf<YouTubeSearchResult>()
            val seen = HashSet<String>()
            seen.add(videoId)

            for (item in items) {
                val vid = item.optString("videoId", "").takeIf { it.isNotBlank() } ?: continue
                if (!seen.add(vid)) continue

                val title = joinRuns(item.optJSONObject("title")).ifBlank { continue }
                val titleLower = title.lowercase()
                val byline = joinRuns(item.optJSONObject("longBylineText"))
                    .ifBlank { joinRuns(item.optJSONObject("shortBylineText")) }
                val bylineLower = byline.lowercase()

                val isSpam = RADIO_SPAM_KEYWORDS.any { kw ->
                    if (allowInstrumental && kw == "instrumental") false
                    else titleLower.contains(kw) || bylineLower.contains(kw)
                }
                if (isSpam) continue

                val durationText = joinRuns(item.optJSONObject("lengthText"))
                val durationSec = parseDurationToSeconds(durationText)
                if (durationSec > 0 && (durationSec < 60 || durationSec > 480)) continue

                if (isTooLowViews(byline)) continue

                val rawUploader = byline.split("•")
                    .firstOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: "YouTube Music"
                val uploader = cleanArtistDisplayName(rawUploader).ifBlank { "YouTube Music" }
                val thumb = extractLastThumbnailUrl(item.optJSONObject("thumbnail"))

                out.add(
                    YouTubeSearchResult(
                        title = title,
                        uploader = uploader,
                        url = "https://music.youtube.com/watch?v=$vid",
                        thumbnailUrl = thumb,
                        durationText = durationText
                    )
                )
                if (out.size >= limit) break
            }

            Result.success(out)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
