package com.example.musiczui

import android.net.Uri
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistDetails
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeBrowseEndpoint
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubePlaylistResult
import com.example.musiczui.model.YouTubeSearchResponse
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.remote.FeedVarietyHelper
import com.example.musiczui.soundcloud.SoundCloudApiClient
import com.example.musiczui.soundcloud.SoundCloudParsers
import com.example.musiczui.soundcloud.SoundCloudRanking
import com.example.musiczui.soundcloud.SoundCloudStreamResolver
import com.example.musiczui.soundcloud.optNonNullString
import com.example.musiczui.util.WAVEFORM_BAR_COUNT
import com.example.musiczui.util.cleanArtistDisplayName
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cliente ligero de SoundCloud (api-v2.soundcloud.com) sobre OkHttp + org.json.
 * Extrae client_id público automáticamente, filtra pistas Go+/DRM no reproducibles,
 * resuelve streams HLS 160 kbps AAC / progresivos, discografías, sets, recomendaciones
 * y formas de onda reales (waveform_url).
 */
object SoundCloudClient {

    @Throws(IOException::class)
    fun resolveAudioStreamUrlSync(trackUrl: String): String =
        SoundCloudStreamResolver.resolveAudioStreamUrlSync(trackUrl)

    fun invalidateCachedStream(cacheKey: String?) =
        SoundCloudStreamResolver.invalidateCachedStream(cacheKey)

    fun getCachedWaveformInMemory(
        sourceUrl: String?,
        barCount: Int = WAVEFORM_BAR_COUNT
    ): FloatArray? = SoundCloudStreamResolver.getCachedWaveformInMemory(sourceUrl, barCount)

    suspend fun getOrFetchWaveformPeaks(
        sourceUrl: String?,
        barCount: Int = WAVEFORM_BAR_COUNT
    ): FloatArray? = SoundCloudStreamResolver.getOrFetchWaveformPeaks(sourceUrl, barCount)

    suspend fun extractSongFromUrl(
        trackUrl: String,
        fetchRelated: Boolean = true
    ): Result<Pair<Song, List<YouTubeSearchResult>>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(22_000L) {
                val trackObj = SoundCloudStreamResolver.resolveTrackObjectByUrl(trackUrl)
                val mediaUrl = SoundCloudStreamResolver.resolveTranscodingUrl(trackObj)
                val permalink = trackObj.optNonNullString("permalink_url") ?: trackUrl
                val key = NetworkClient.buildCacheKey(permalink)
                if (key != null) {
                    SoundCloudStreamResolver.cacheResolvedStream(key, mediaUrl)
                }

                val title = trackObj.optNonNullString("title") ?: "Audio de SoundCloud"
                val user = trackObj.optJSONObject("user")
                val artist = cleanArtistDisplayName(user?.optNonNullString("username")).ifBlank { "SoundCloud" }
                val art = SoundCloudParsers.upgradeArtworkUrl(
                    trackObj.optNonNullString("artwork_url")
                        ?: user?.optNonNullString("avatar_url")
                )

                val song = Song(
                    id = NetworkClient.buildStableOnlineSongId(permalink),
                    title = title,
                    artist = artist,
                    uri = Uri.parse(mediaUrl),
                    albumArtUri = art?.let { Uri.parse(it) },
                    sourceUrl = permalink
                )

                val trackId = trackObj.optLong("id", 0L)
                val related = if (fetchRelated && trackId > 0L) {
                    withTimeoutOrNull(7_000L) {
                        runCatching {
                            val relObj = SoundCloudApiClient.apiGetJson(
                                "/tracks/$trackId/related",
                                mapOf("limit" to "25")
                            )
                            val arr = relObj.optJSONArray("collection") ?: JSONArray()
                            buildList {
                                val seen = HashSet<String>()
                                seen.add(permalink)
                                for (i in 0 until arr.length()) {
                                    val t = arr.optJSONObject(i) ?: continue
                                    val parsed = SoundCloudParsers.parseTrackToSearchResult(
                                        t,
                                        requirePlayable = true
                                    ) ?: continue
                                    if (seen.add(parsed.url)) {
                                        add(parsed)
                                        if (size >= 20) break
                                    }
                                }
                            }
                        }.getOrDefault(emptyList())
                    }.orEmpty()
                } else {
                    emptyList()
                }

                Result.success(song to related)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun rankAndDedupTracks(
        rawPool: List<JSONObject>,
        queryNorm: String,
        queryTokens: Set<String>,
        queryWantsMix: Boolean,
        maxItems: Int
    ): List<YouTubeSearchResult> {
        val ranked = rawPool
            .map { t -> t to SoundCloudRanking.scoreTrackCandidate(t, queryNorm, queryTokens, queryWantsMix) }
            .sortedByDescending { it.second }
            .mapNotNull { (t, _) ->
                val parsed = SoundCloudParsers.parseTrackToSearchResult(t, requirePlayable = false)
                    ?: return@mapNotNull null
                val dedupKey = SoundCloudRanking.buildDedupTitleKey(
                    parsed.title,
                    t.optJSONObject("user")?.optString("username", "").orEmpty()
                )
                Triple(parsed, dedupKey, t.optLong("duration", 0L))
            }
        return SoundCloudRanking.deduplicateTrackResults(ranked, maxItems = maxItems)
    }

    suspend fun search(query: String): Result<YouTubeSearchResponse> = withContext(Dispatchers.IO) {
        try {
            withTimeout(22_000L) {
                supervisorScope {
                    val artistDeferred = async {
                        runCatching {
                            val obj = SoundCloudApiClient.apiGetJson(
                                "/search/users",
                                mapOf("q" to query, "limit" to "10")
                            )
                            val coll = obj.optJSONArray("collection") ?: return@runCatching null
                            val best = SoundCloudRanking.pickBestArtistObject(coll, query, minScore = 145.0)
                                ?: return@runCatching null
                            SoundCloudParsers.parseUserToArtistResult(best)
                        }.getOrNull()
                    }

                    val tracksDeferred = async {
                        try {
                            val queryNorm = SoundCloudRanking.normalizeSearchText(query)
                            val queryTokens = SoundCloudRanking.tokenizeForMatch(queryNorm)
                            val queryWantsMix = SoundCloudRanking.queryWantsMix(queryNorm)

                            val rawPool = mutableListOf<JSONObject>()
                            val seenRawUrls = HashSet<String>()
                            var nextUrl: String? = null
                            var pages = 0

                            while (pages < 2) {
                                val obj = if (pages == 0) {
                                    SoundCloudApiClient.apiGetJson(
                                        "/search/tracks",
                                        mapOf("q" to query, "limit" to "80")
                                    )
                                } else {
                                    val url = nextUrl ?: break
                                    SoundCloudApiClient.apiGetJson(url)
                                }
                                val coll = obj.optJSONArray("collection") ?: JSONArray()
                                for (i in 0 until coll.length()) {
                                    val t = coll.optJSONObject(i) ?: continue
                                    if (!SoundCloudParsers.isTrackPlayable(t)) continue
                                    val permalink = t.optNonNullString("permalink_url") ?: continue
                                    if (!seenRawUrls.add(permalink)) continue
                                    rawPool.add(t)
                                }
                                nextUrl = obj.optNonNullString("next_href")
                                pages++
                                if (rawPool.size >= 18 || nextUrl == null) break
                            }

                            val deduped = rankAndDedupTracks(rawPool, queryNorm, queryTokens, queryWantsMix, 25)
                            Result.success(deduped to nextUrl)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Result.failure(t)
                        }
                    }

                    val artist = artistDeferred.await()
                    val tracksRes = tracksDeferred.await()
                    if (tracksRes.isFailure) {
                        return@supervisorScope Result.failure(
                            tracksRes.exceptionOrNull() ?: IOException("Error buscando en SoundCloud")
                        )
                    }
                    val (songs, nextHref) = tracksRes.getOrDefault(emptyList<YouTubeSearchResult>() to null)

                    Result.success(
                        YouTubeSearchResponse(
                            artist = artist,
                            songs = songs,
                            nextContinuation = nextHref
                        )
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun searchMoreTracks(
        nextHref: String,
        query: String
    ): Result<Pair<List<YouTubeSearchResult>, String?>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(18_000L) {
                val queryNorm = SoundCloudRanking.normalizeSearchText(query)
                val queryTokens = SoundCloudRanking.tokenizeForMatch(queryNorm)
                val queryWantsMix = SoundCloudRanking.queryWantsMix(queryNorm)

                val obj = SoundCloudApiClient.apiGetJson(nextHref)
                val coll = obj.optJSONArray("collection") ?: JSONArray()
                val rawPool = mutableListOf<JSONObject>()
                val seenRawUrls = HashSet<String>()
                for (i in 0 until coll.length()) {
                    val t = coll.optJSONObject(i) ?: continue
                    if (!SoundCloudParsers.isTrackPlayable(t)) continue
                    val permalink = t.optNonNullString("permalink_url") ?: continue
                    if (!seenRawUrls.add(permalink)) continue
                    rawPool.add(t)
                }
                val deduped = rankAndDedupTracks(rawPool, queryNorm, queryTokens, queryWantsMix, 40)
                val nextUrl = obj.optNonNullString("next_href")?.takeIf { it != nextHref }
                Result.success(deduped to nextUrl)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun findArtistByName(artistName: String): YouTubeArtistResult? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(12_000L) {
            runCatching {
                val obj = SoundCloudApiClient.apiGetJson(
                    "/search/users",
                    mapOf("q" to artistName, "limit" to "10")
                )
                val coll = obj.optJSONArray("collection") ?: return@runCatching null
                val best = SoundCloudRanking.pickBestArtistObject(coll, artistName, minScore = 60.0)
                    ?: return@runCatching null
                SoundCloudParsers.parseUserToArtistResult(best)
            }.getOrNull()
        }
    }

    suspend fun loadMoreArtistReposts(
        nextHref: String,
        fallbackArtist: String
    ): Result<Triple<List<YouTubeSearchResult>, List<YouTubeAlbumResult>, String?>> =
        withContext(Dispatchers.IO) {
            try {
                withTimeout(18_000L) {
                    val obj = SoundCloudApiClient.apiGetJson(nextHref)
                    Result.success(SoundCloudParsers.parseRepostsCollection(obj, fallbackArtist))
                }
            } catch (e: TimeoutCancellationException) {
                Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> =
        withContext(Dispatchers.IO) {
            try {
                withTimeout(25_000L) {
                    val (uid, officialName) = SoundCloudStreamResolver.resolveUserId(artistName, artistUrl)
                        ?: return@withTimeout Result.failure(IOException("No se encontró el perfil en SoundCloud"))

                    supervisorScope {
                        val tracksDeferred = async {
                            runCatching {
                                fun extractTopTracks(
                                    coll: JSONArray,
                                    sortByPopularity: Boolean
                                ): List<YouTubeSearchResult> {
                                    val playable = mutableListOf<JSONObject>()
                                    for (i in 0 until coll.length()) {
                                        val t = coll.optJSONObject(i) ?: continue
                                        if (SoundCloudParsers.isTrackPlayable(t)) playable.add(t)
                                    }
                                    val ordered = if (sortByPopularity) {
                                        playable.sortedByDescending { SoundCloudRanking.trackPopularityValue(it) }
                                    } else {
                                        playable
                                    }
                                    val candidates = ordered.mapNotNull { t ->
                                        val parsed = SoundCloudParsers.parseTrackToSearchResult(
                                            t,
                                            fallbackArtist = officialName,
                                            requirePlayable = false
                                        ) ?: return@mapNotNull null
                                        Triple(
                                            parsed,
                                            SoundCloudRanking.buildDedupTitleKey(parsed.title, officialName),
                                            t.optLong("duration", 0L)
                                        )
                                    }
                                    return SoundCloudRanking.deduplicateTrackResults(candidates, maxItems = 10)
                                }

                                val topRes = runCatching {
                                    val topObj = SoundCloudApiClient.apiGetJson(
                                        "/users/$uid/toptracks",
                                        mapOf("limit" to "30")
                                    )
                                    extractTopTracks(
                                        topObj.optJSONArray("collection") ?: JSONArray(),
                                        sortByPopularity = false
                                    )
                                }.getOrDefault(emptyList())

                                if (topRes.isNotEmpty()) {
                                    topRes
                                } else {
                                    val fallbackObj = SoundCloudApiClient.apiGetJson(
                                        "/users/$uid/tracks",
                                        mapOf("limit" to "50")
                                    )
                                    extractTopTracks(
                                        fallbackObj.optJSONArray("collection") ?: JSONArray(),
                                        sortByPopularity = true
                                    )
                                }
                            }.getOrDefault(emptyList())
                        }

                        val playlistsDeferred = async {
                            runCatching {
                                val obj = SoundCloudApiClient.apiGetJson(
                                    "/users/$uid/playlists",
                                    mapOf("limit" to "50")
                                )
                                val coll = obj.optJSONArray("collection") ?: JSONArray()
                                val rawPlaylists = mutableListOf<JSONObject>()
                                for (i in 0 until coll.length()) {
                                    val pl = coll.optJSONObject(i) ?: continue
                                    rawPlaylists.add(pl)
                                }
                                val officialReleases = mutableListOf<YouTubeAlbumResult>()
                                val casualLists = mutableListOf<YouTubeAlbumResult>()
                                val seen = HashSet<String>()
                                for (pl in rawPlaylists.sortedBy { SoundCloudRanking.releaseSortPriority(it) }) {
                                    val parsed = SoundCloudParsers.parsePlaylistToAlbumResult(
                                        pl,
                                        fallbackArtist = officialName
                                    ) ?: continue
                                    if (!seen.add(parsed.url)) continue
                                    if (SoundCloudParsers.isOfficialRelease(pl)) {
                                        officialReleases.add(parsed)
                                    } else {
                                        casualLists.add(parsed)
                                    }
                                }
                                Triple(officialReleases, casualLists, rawPlaylists)
                            }.getOrDefault(
                                Triple(
                                    emptyList<YouTubeAlbumResult>(),
                                    emptyList<YouTubeAlbumResult>(),
                                    emptyList<JSONObject>()
                                )
                            )
                        }

                        val latestTracksDeferred = async {
                            runCatching {
                                val obj = SoundCloudApiClient.apiGetJson(
                                    "/users/$uid/tracks",
                                    mapOf("limit" to "5")
                                )
                                val coll = obj.optJSONArray("collection") ?: JSONArray()
                                buildList {
                                    for (i in 0 until coll.length()) {
                                        coll.optJSONObject(i)?.let(::add)
                                    }
                                }
                            }.getOrDefault(emptyList())
                        }

                        val repostsDeferred = async {
                            runCatching {
                                val obj = SoundCloudApiClient.apiGetJson(
                                    "/stream/users/$uid/reposts",
                                    mapOf("limit" to "25")
                                )
                                SoundCloudParsers.parseRepostsCollection(obj, officialName)
                            }.getOrDefault(
                                Triple(
                                    emptyList<YouTubeSearchResult>(),
                                    emptyList<YouTubeAlbumResult>(),
                                    null as String?
                                )
                            )
                        }

                        val relatedArtistsDeferred = async {
                            runCatching {
                                val excludedNorm = FeedVarietyHelper.normalizeArtistText(officialName)
                                val relObj = SoundCloudApiClient.apiGetJson(
                                    "/users/$uid/relatedartists",
                                    mapOf("limit" to "15")
                                )
                                val coll = relObj.optJSONArray("collection") ?: JSONArray()
                                val rawUsers = mutableListOf<JSONObject>()
                                val seenU = HashSet<Long>()
                                seenU.add(uid)
                                for (i in 0 until coll.length()) {
                                    val u = coll.optJSONObject(i) ?: continue
                                    val relId = u.optLong("id", 0L)
                                    if (relId <= 0L || !seenU.add(relId)) continue
                                    rawUsers.add(u)
                                }
                                rawUsers
                                    .sortedWith(
                                        compareByDescending<JSONObject> { it.optBoolean("verified", false) }
                                            .thenByDescending { it.optLong("followers_count", 0L) }
                                    )
                                    .mapNotNull { u ->
                                        val parsed = SoundCloudParsers.parseUserToArtistResult(u)
                                            ?: return@mapNotNull null
                                        if (FeedVarietyHelper.matchesExcludedArtist(parsed.name, excludedNorm)) {
                                            return@mapNotNull null
                                        }
                                        if (u.optLong("track_count", 1L) <= 0L) return@mapNotNull null
                                        parsed
                                    }
                                    .take(10)
                            }.getOrDefault(emptyList())
                        }

                        val songs = tracksDeferred.await()
                        val (albums, playlists, rawPlaylists) = playlistsDeferred.await()
                        val latestTracks = latestTracksDeferred.await()
                        val (repostTracks, repostPlaylists, repostsNextHref) = repostsDeferred.await()
                        val relatedArtists = relatedArtistsDeferred.await()
                        val newRelease = SoundCloudParsers.pickNewReleaseBanner(
                            rawPlaylists,
                            latestTracks,
                            officialName
                        )
                        Result.success(
                            YouTubeArtistDetails(
                                songs = songs,
                                albums = albums,
                                singles = emptyList(),
                                songsEndpoint = YouTubeBrowseEndpoint(browseId = "sc_user_tracks:$uid"),
                                albumsEndpoint = YouTubeBrowseEndpoint(browseId = "sc_user_playlists:$uid"),
                                singlesEndpoint = null,
                                playlists = playlists,
                                reposts = repostTracks,
                                repostedPlaylists = repostPlaylists,
                                repostsEndpoint = repostsNextHref?.let {
                                    YouTubeBrowseEndpoint(browseId = "sc_reposts:$uid", params = it)
                                },
                                relatedArtists = relatedArtists,
                                newRelease = newRelease
                            )
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun getAllArtistSongs(
        endpoint: YouTubeBrowseEndpoint,
        fallbackArtist: String,
        maxItems: Int = 200
    ): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(28_000L) {
                val uid = endpoint.browseId.removePrefix("sc_user_tracks:").toLongOrNull()
                    ?: return@withTimeout Result.failure(IOException("Artista inválido"))

                val collected = mutableListOf<Pair<YouTubeSearchResult, Double>>()
                val seen = HashSet<String>()
                var nextUrl: String? = "${SoundCloudApiClient.API_BASE}/users/$uid/tracks?limit=50"
                var pages = 0

                while (nextUrl != null && collected.size < maxItems && pages < 5) {
                    val obj = SoundCloudApiClient.apiGetJson(nextUrl)
                    val coll = obj.optJSONArray("collection") ?: JSONArray()
                    var added = 0
                    for (i in 0 until coll.length()) {
                        val t = coll.optJSONObject(i) ?: continue
                        val parsed = SoundCloudParsers.parseTrackToSearchResult(
                            t,
                            fallbackArtist = fallbackArtist,
                            requirePlayable = true
                        ) ?: continue
                        if (seen.add(parsed.url)) {
                            collected.add(parsed to SoundCloudRanking.trackPopularityValue(t))
                            added++
                            if (collected.size >= maxItems) break
                        }
                    }
                    if (added == 0) break
                    nextUrl = obj.optNonNullString("next_href")
                    pages++
                }
                Result.success(collected.sortedByDescending { it.second }.map { it.first })
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun getAllArtistAlbums(
        endpoint: YouTubeBrowseEndpoint?,
        initialAlbums: List<YouTubeAlbumResult>,
        fallbackArtist: String
    ): Result<List<YouTubeAlbumResult>> = withContext(Dispatchers.IO) {
        try {
            val uid = endpoint?.browseId?.removePrefix("sc_user_playlists:")?.toLongOrNull()
                ?: return@withContext Result.success(initialAlbums)

            withTimeout(25_000L) {
                val collected = mutableListOf<Pair<YouTubeAlbumResult, Int>>()
                val seen = HashSet<String>()
                var nextUrl: String? = "${SoundCloudApiClient.API_BASE}/users/$uid/playlists?limit=50"
                var pages = 0

                while (nextUrl != null && collected.size < 100 && pages < 4) {
                    val obj = SoundCloudApiClient.apiGetJson(nextUrl)
                    val coll = obj.optJSONArray("collection") ?: JSONArray()
                    var added = 0
                    for (i in 0 until coll.length()) {
                        val pl = coll.optJSONObject(i) ?: continue
                        val parsed = SoundCloudParsers.parsePlaylistToAlbumResult(
                            pl,
                            fallbackArtist = fallbackArtist
                        ) ?: continue
                        if (seen.add(parsed.url)) {
                            collected.add(parsed to SoundCloudRanking.releaseSortPriority(pl))
                            added++
                        }
                    }
                    if (added == 0) break
                    nextUrl = obj.optNonNullString("next_href")
                    pages++
                }
                Result.success(
                    if (collected.isNotEmpty()) {
                        collected.sortedBy { it.second }.map { it.first }
                    } else {
                        initialAlbums
                    }
                )
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "SoundCloud",
        includeUnavailable: Boolean = false
    ): Result<YouTubePlaylistResult> = withContext(Dispatchers.IO) {
        try {
            withTimeout(30_000L) {
                val obj = SoundCloudApiClient.apiGetJson("/resolve", mapOf("url" to playlistUrl))
                if (obj.optString("kind", "") != "playlist") {
                    return@withTimeout Result.failure(IOException("El enlace no corresponde a un álbum o set"))
                }
                SoundCloudParsers.parsePlaylistObject(obj, fallbackArtist, includeUnavailable = includeUnavailable)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Importa un set/álbum de SoundCloud (/sets/...) o los "Me gusta" públicos
     * a partir de la URL de perfil (https://soundcloud.com/usuario) o /likes.
     */
    suspend fun extractPlaylistOrLikes(
        url: String,
        fallbackArtist: String = "SoundCloud"
    ): Result<YouTubePlaylistResult> = withContext(Dispatchers.IO) {
        try {
            withTimeout(45_000L) {
                val cleanBase = url.trim()
                    .substringBefore('?')
                    .substringBefore('#')
                    .trimEnd('/')
                    .replace(Regex("/likes$", RegexOption.IGNORE_CASE), "")
                if (Regex("^https?://(?:m\\.)?soundcloud\\.com/you(?:/.*)?$", RegexOption.IGNORE_CASE).matches(cleanBase)) {
                    return@withTimeout Result.failure(
                        IOException("Usa el enlace real de tu perfil (soundcloud.com/tu-usuario), no /you/likes")
                    )
                }
                val obj = SoundCloudApiClient.apiGetJson("/resolve", mapOf("url" to cleanBase))
                when (obj.optString("kind", "")) {
                    "playlist" -> SoundCloudParsers.parsePlaylistObject(obj, fallbackArtist)
                    "user" -> SoundCloudParsers.parseUserLikes(obj)
                    else -> Result.failure(
                        IOException("Pega un enlace de perfil, /likes o set (/sets/...) de SoundCloud")
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun isPlaylistOrSetUrl(url: String): Boolean = withContext(Dispatchers.IO) {
        if (!NetworkClient.isSoundCloudUrl(url)) return@withContext false
        if (url.contains("/sets/", ignoreCase = true)) return@withContext true
        if (url.contains("on.soundcloud.com", ignoreCase = true)) {
            val resolved = withTimeoutOrNull(8_000L) {
                runCatching {
                    SoundCloudApiClient.apiGetJson("/resolve", mapOf("url" to url)).optString("kind", "")
                }.getOrNull()
            }
            return@withContext resolved == "playlist"
        }
        false
    }

    suspend fun buildPersonalizedHomeFeed(
        seedTrackUrls: List<String>,
        discoveryArtistCandidates: List<String>,
        recentlyExcludedUrls: Set<String>,
        favoriteUrls: Set<String>
    ): Result<YouTubeHomeFeed> = withContext(Dispatchers.IO) {
        try {
            withTimeout(28_000L) {
                supervisorScope {
                    val keySelector: (YouTubeSearchResult) -> String = {
                        NetworkClient.buildCacheKey(it.url) ?: it.url
                    }
                    val globalExcluded = HashSet<String>()
                    (recentlyExcludedUrls + favoriteUrls + seedTrackUrls).forEach { u ->
                        NetworkClient.buildCacheKey(u)?.let { globalExcluded.add(it) }
                        globalExcluded.add(u)
                    }

                    // 1. Pistas relacionadas desde semillas
                    val distinctSeeds = seedTrackUrls.distinct().take(3)
                    val relatedDeferreds = distinctSeeds.map { seedUrl ->
                        async {
                            runCatching {
                                val trackObj = SoundCloudStreamResolver.resolveTrackObjectByUrl(seedUrl)
                                val tid = trackObj.optLong("id", 0L)
                                if (tid <= 0L) return@runCatching emptyList<YouTubeSearchResult>()
                                val relObj = SoundCloudApiClient.apiGetJson(
                                    "/tracks/$tid/related",
                                    mapOf("limit" to "25")
                                )
                                val coll = relObj.optJSONArray("collection") ?: JSONArray()
                                buildList {
                                    for (i in 0 until coll.length()) {
                                        val t = coll.optJSONObject(i) ?: continue
                                        SoundCloudParsers.parseTrackToSearchResult(t, requirePlayable = true)?.let(::add)
                                    }
                                }
                            }.getOrDefault(emptyList())
                        }
                    }

                    // 2. Descubrimiento "Porque escuchaste a <artista>" sin incluir al artista semilla
                    val discoveryDeferred = async {
                        for (candidateName in discoveryArtistCandidates.take(3)) {
                            val cleanCandidate = cleanArtistDisplayName(candidateName).trim()
                            if (cleanCandidate.length < 2) continue
                            val resolved = runCatching {
                                SoundCloudStreamResolver.resolveUserId(cleanCandidate, null)
                            }.getOrNull() ?: continue
                            val (uid, officialName) = resolved
                            val excludedNorm = FeedVarietyHelper.normalizeArtistText(officialName)

                            val relArtists = runCatching {
                                val relObj = SoundCloudApiClient.apiGetJson(
                                    "/users/$uid/relatedartists",
                                    mapOf("limit" to "12")
                                )
                                val coll = relObj.optJSONArray("collection") ?: JSONArray()
                                buildList {
                                    val seenU = HashSet<Long>()
                                    seenU.add(uid)
                                    for (i in 0 until coll.length()) {
                                        val u = coll.optJSONObject(i) ?: continue
                                        val relId = u.optLong("id", 0L)
                                        if (relId <= 0L || !seenU.add(relId)) continue
                                        val artistRes = SoundCloudParsers.parseUserToArtistResult(u) ?: continue
                                        if (!FeedVarietyHelper.matchesExcludedArtist(artistRes.name, excludedNorm)) {
                                            add(relId to artistRes)
                                        }
                                    }
                                }
                            }.getOrDefault(emptyList())

                            if (relArtists.isEmpty()) continue

                            val sampled = relArtists.shuffled().take(6)
                            val topTracksPerArtist = sampled.map { (relId, relArtist) ->
                                async {
                                    runCatching {
                                        val obj = SoundCloudApiClient.apiGetJson(
                                            "/users/$relId/tracks",
                                            mapOf("limit" to "8")
                                        )
                                        val coll = obj.optJSONArray("collection") ?: JSONArray()
                                        buildList {
                                            for (i in 0 until coll.length()) {
                                                val t = coll.optJSONObject(i) ?: continue
                                                val parsed = SoundCloudParsers.parseTrackToSearchResult(
                                                    t,
                                                    fallbackArtist = relArtist.name,
                                                    requirePlayable = true
                                                ) ?: continue
                                                add(parsed)
                                                if (size >= 3) break
                                            }
                                        }
                                    }.getOrDefault(emptyList())
                                }
                            }.map { it.await() }

                            val interleaved = FeedVarietyHelper.interleavePools(topTracksPerArtist)
                            val discoverySongs = mutableListOf<YouTubeSearchResult>()
                            val discSeen = globalExcluded.toMutableSet()
                            val discArtistCounts = mutableMapOf<String, Int>()
                            FeedVarietyHelper.appendWithVariety(
                                source = interleaved,
                                target = discoverySongs,
                                seenKeys = discSeen,
                                artistCounts = discArtistCounts,
                                maxTotal = 12,
                                maxPerArtist = 2,
                                excludedArtistNorm = excludedNorm,
                                keySelector = keySelector
                            )

                            if (discoverySongs.isNotEmpty() || relArtists.isNotEmpty()) {
                                return@async Triple(
                                    officialName,
                                    discoverySongs,
                                    relArtists.map { it.second }.take(8)
                                )
                            }
                        }
                        null
                    }

                    val relatedPools = relatedDeferreds.map { it.await() }
                    val discovery = discoveryDeferred.await()

                    val feedSeen = globalExcluded.toMutableSet()
                    val becauseArtist = discovery?.first
                    val becauseSongs = discovery?.second.orEmpty()
                    val relatedArtists = discovery?.third.orEmpty()
                    becauseSongs.forEach { s ->
                        NetworkClient.buildCacheKey(s.url)?.let { feedSeen.add(it) }
                        feedSeen.add(s.url)
                    }

                    val quickPicks = mutableListOf<YouTubeSearchResult>()
                    val quickCounts = mutableMapOf<String, Int>()
                    val primaryPool = relatedPools.firstOrNull().orEmpty()
                    FeedVarietyHelper.appendWithVariety(
                        primaryPool, quickPicks, feedSeen, quickCounts, 12, 2,
                        keySelector = keySelector
                    )
                    if (quickPicks.size < 8 && relatedPools.size > 1) {
                        FeedVarietyHelper.appendWithVariety(
                            relatedPools[1], quickPicks, feedSeen, quickCounts, 12, 2,
                            keySelector = keySelector
                        )
                    }

                    val morePool = FeedVarietyHelper.interleavePools(relatedPools.drop(1)) + primaryPool
                    val moreForYou = mutableListOf<YouTubeSearchResult>()
                    val moreCounts = mutableMapOf<String, Int>()
                    FeedVarietyHelper.appendWithVariety(
                        morePool, moreForYou, feedSeen, moreCounts, 14, 2,
                        keySelector = keySelector
                    )

                    if (quickPicks.isEmpty() && becauseSongs.isEmpty() && moreForYou.isEmpty()) {
                        return@supervisorScope Result.failure(IOException("Sin recomendaciones disponibles en SoundCloud"))
                    }

                    Result.success(
                        YouTubeHomeFeed(
                            generatedAtMs = System.currentTimeMillis(),
                            quickPicks = quickPicks,
                            becauseArtistName = becauseArtist,
                            becauseArtistSongs = becauseSongs,
                            relatedArtists = relatedArtists,
                            moreForYou = moreForYou
                        )
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
