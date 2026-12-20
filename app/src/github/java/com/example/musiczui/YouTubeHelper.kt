package com.example.musiczui

import android.content.Context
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
import com.example.musiczui.util.cleanArtistDisplayName
import com.example.musiczui.util.formatDurationSec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NewPipeRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistExtractor
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException

class OkHttpDownloader : Downloader() {
    private val client = NetworkClient.sharedHttpClient.newBuilder().build()

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: NewPipeRequest): Response {
        val httpMethod = request.httpMethod()
        val dataToSend = request.dataToSend()

        val requestBody = when {
            dataToSend != null -> dataToSend.toRequestBody(null)
            httpMethod == "POST" -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val okRequestBuilder = Request.Builder()
            .url(request.url())
            .method(httpMethod, requestBody)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"
            )
            .header("Accept-Language", "es-CL,es;q=0.9,en;q=0.8")

        request.headers().forEach { (key, values) ->
            okRequestBuilder.removeHeader(key)
            values.forEach { value -> okRequestBuilder.addHeader(key, value) }
        }

        client.newCall(okRequestBuilder.build()).execute().use { okResponse ->
            if (okResponse.code == 429) {
                throw ReCaptchaException("Rate Limit Exceeded", request.url())
            }

            val responseBodyString = okResponse.body?.string()
            return Response(
                okResponse.code,
                okResponse.message,
                okResponse.headers.toMultimap(),
                responseBodyString,
                okResponse.request.url.toString()
            )
        }
    }
}

object YouTubeHelper {
    const val isYouTubeSupported: Boolean = true
    private var isInitialized = false

    fun isNetworkAvailable(context: Context): Boolean = NetworkClient.isNetworkAvailable(context)

    fun extractVideoId(url: String?): String? = NetworkClient.extractVideoId(url)

    fun extractAlbumBrowseId(url: String?): String? = YouTubeMusicInnerTube.extractAlbumBrowseId(url)

    fun buildCacheKey(sourceUrl: String?): String? = NetworkClient.buildCacheKey(sourceUrl)

    fun buildStableSongId(url: String): Long = NetworkClient.buildStableYouTubeSongId(url)

    fun getFriendlyErrorMessage(t: Throwable?, context: Context? = null): String =
        NetworkClient.getFriendlyErrorMessage(t, context)

    fun getShortPlaybackErrorReason(t: Throwable?, context: Context? = null): String =
        NetworkClient.getShortPlaybackErrorReason(t, context)

    @Synchronized
    private fun ensureInit() {
        if (!isInitialized) {
            NewPipe.init(OkHttpDownloader(), Localization("es", "CL"))
            isInitialized = true
        }
    }

    private fun selectBestAudioStreamUrl(streamInfo: StreamInfo): String? {
        return streamInfo.audioStreams
            .filter { it.content.isNotEmpty() }
            .maxByOrNull { stream ->
                val isOpus = stream.format?.name?.contains("WEBM", ignoreCase = true) == true
                (if (isOpus) 1000 else 0) + stream.averageBitrate
            }?.content
    }

    private fun StreamInfoItem.toSearchResult(fallbackArtist: String = "Artista"): YouTubeSearchResult {
        return YouTubeSearchResult(
            title = name ?: "Sin título",
            uploader = cleanArtistDisplayName(uploaderName).ifBlank { fallbackArtist },
            url = url,
            thumbnailUrl = thumbnails.lastOrNull()?.url,
            durationText = formatDurationSec(duration)
        )
    }

    private fun hasNonLatinForeignScript(text: String): Boolean {
        for (ch in text) {
            val block = Character.UnicodeBlock.of(ch)
            if (block == Character.UnicodeBlock.CYRILLIC ||
                block == Character.UnicodeBlock.CYRILLIC_SUPPLEMENTARY ||
                block == Character.UnicodeBlock.ARABIC ||
                block == Character.UnicodeBlock.DEVANAGARI ||
                block == Character.UnicodeBlock.THAI ||
                block == Character.UnicodeBlock.HEBREW
            ) {
                return true
            }
        }
        return false
    }

    private fun scoreMusicCandidate(
        item: StreamInfoItem,
        seedArtist: String,
        seedTitle: String,
        allowLongForm: Boolean
    ): Int {
        val streamType = item.streamType
        if (streamType == StreamType.LIVE_STREAM ||
            streamType == StreamType.POST_LIVE_STREAM ||
            streamType == StreamType.AUDIO_LIVE_STREAM
        ) {
            return -1
        }

        val durationSec = item.duration
        if (durationSec <= 0L || durationSec < 45L || (!allowLongForm && durationSec > 540L)) {
            return -1
        }

        val rawTitle = item.name ?: ""
        val rawUploader = item.uploaderName ?: ""
        val titleLower = rawTitle.lowercase()
        val uploaderLower = rawUploader.lowercase()

        val blockedKeywords = listOf(
            "gameplay", "resumen", "review", "reacción", "reaccion", "reaction",
            "podcast", "capítulo", "capitulo", "episodio", "episode",
            "tutorial", "vlog", "curiosidades", "historia de", "trailer", "tráiler",
            "entrevista", "interview", "noticias", "unboxing", "top 10",
            "explicado", "iceberg", "teoría", "teoria", "parodia", "documental", "resumido"
        )
        if (blockedKeywords.any { kw -> titleLower.contains(kw) || uploaderLower.contains(kw) }) {
            return -1
        }

        val seedHasForeignScript = hasNonLatinForeignScript("$seedTitle $seedArtist")
        if (!seedHasForeignScript && hasNonLatinForeignScript(rawTitle)) {
            return -1
        }

        var score = 0
        if (uploaderLower.endsWith(" - topic") || uploaderLower.contains("vevo")) {
            score += 50
        }

        val cleanSeedArtist = seedArtist.replace(Regex("(?i)\\s*-\\s*topic$"), "").trim().lowercase()
        val cleanUploader = uploaderLower.replace(Regex("(?i)\\s*-\\s*topic$"), "").trim()
        if (cleanSeedArtist.length >= 3 &&
            (cleanUploader.contains(cleanSeedArtist) || (cleanUploader.length >= 3 && cleanSeedArtist.contains(cleanUploader)))
        ) {
            score += 35
        }

        if (durationSec in 120L..360L) {
            score += 20
        }

        val spamEditKeywords = listOf("tiktok", "tik tok", "sped up", "speed up", "8d audio")
        if (spamEditKeywords.any { kw -> titleLower.contains(kw) }) {
            score -= 25
        }

        return score.coerceAtLeast(0)
    }

    private suspend fun buildFilteredMusicRadioQueue(
        streamInfo: StreamInfo,
        youtubeUrl: String
    ): List<YouTubeSearchResult> {
        val currentVideoId = extractVideoId(youtubeUrl)
        val seedTitle = streamInfo.name ?: ""
        val seedArtist = streamInfo.uploaderName ?: ""
        val allowLongForm = listOf("mix", "set", "full album", "ost", "medley", "concierto", "session")
            .any { seedTitle.contains(it, ignoreCase = true) }

        val collected = mutableListOf<YouTubeSearchResult>()
        val seenKeys = HashSet<String>()
        if (currentVideoId != null) {
            seenKeys.add(currentVideoId)
        } else {
            seenKeys.add(youtubeUrl)
        }

        fun appendValidItems(items: List<StreamInfoItem>, sortByScore: Boolean) {
            val scored = items.mapNotNull { candidate ->
                val url = candidate.url ?: return@mapNotNull null
                val key = extractVideoId(url) ?: url
                if (key in seenKeys) return@mapNotNull null
                val score = scoreMusicCandidate(candidate, seedArtist, seedTitle, allowLongForm)
                if (score < 0) null else Triple(candidate, key, score)
            }
            val ordered = if (sortByScore) scored.sortedByDescending { it.third } else scored
            for ((candidate, key, _) in ordered) {
                if (collected.size >= 25) break
                if (seenKeys.add(key)) {
                    collected.add(candidate.toSearchResult())
                }
            }
        }

        // 1. Radio/Mix musical de YouTube (RDAMVM<id>, fallback a RD<id>)
        if (currentVideoId != null) {
            val radioUrls = listOf(
                "https://music.youtube.com/playlist?list=RDAMVM$currentVideoId",
                "https://www.youtube.com/watch?v=$currentVideoId&list=RD$currentVideoId"
            )
            for (radioUrl in radioUrls) {
                val radioItems = withTimeoutOrNull(6_000L) {
                    runCatching {
                        val extractor: PlaylistExtractor = ServiceList.YouTube.getPlaylistExtractor(radioUrl)
                        extractor.fetchPage()
                        extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
                    }.getOrNull()
                }
                if (!radioItems.isNullOrEmpty()) {
                    appendValidItems(radioItems, sortByScore = false)
                    if (collected.size >= 12) break
                }
            }
        }

        // 2. Relacionados filtrados por score musical si faltan pistas
        if (collected.size < 12) {
            val rawRelated = streamInfo.relatedItems.filterIsInstance<StreamInfoItem>()
            appendValidItems(rawRelated, sortByScore = true)
        }

        // 3. Fallback a búsqueda MUSIC_SONGS por artista limpio si aún hay pocas pistas
        if (collected.size < 8) {
            val query = seedArtist
                .replace(Regex("(?i)\\s*-\\s*topic$"), "")
                .trim()
                .ifBlank { seedTitle.trim() }
            if (query.isNotBlank()) {
                val musicSearchItems = withTimeoutOrNull(5_000L) {
                    runCatching {
                        val extractor: SearchExtractor = ServiceList.YouTube.getSearchExtractor(
                            query,
                            listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                            ""
                        )
                        extractor.fetchPage()
                        extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
                    }.getOrNull()
                }
                if (!musicSearchItems.isNullOrEmpty()) {
                    appendValidItems(musicSearchItems, sortByScore = true)
                }
            }
        }

        return collected
    }

    @Throws(IOException::class)
    fun extractAudioStreamUrlSync(youtubeUrl: String): String {
        if (NetworkClient.isSoundCloudUrl(youtubeUrl)) {
            return SoundCloudClient.resolveAudioStreamUrlSync(youtubeUrl)
        }
        try {
            ensureInit()
            val service = ServiceList.YouTube
            val streamInfo = StreamInfo.getInfo(service, youtubeUrl)
            return selectBestAudioStreamUrl(streamInfo)
                ?: throw IOException("No se encontró stream de audio para $youtubeUrl")
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (t is InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Extracción interrumpida", t)
            }
            if (t is IOException) throw t
            throw IOException(t.message ?: "Error al extraer stream de audio", t)
        }
    }

    suspend fun extractSongFromUrl(
        youtubeUrl: String,
        fetchRelated: Boolean = true
    ): Result<Pair<Song, List<YouTubeSearchResult>>> {
        if (NetworkClient.isSoundCloudUrl(youtubeUrl)) {
            return SoundCloudClient.extractSongFromUrl(youtubeUrl, fetchRelated = fetchRelated)
        }
        return withContext(Dispatchers.IO) {
            try {
                withTimeout(22_000L) {
                    ensureInit()
                    val service = ServiceList.YouTube
                    val streamInfo = StreamInfo.getInfo(service, youtubeUrl)

                    val bestUrl = selectBestAudioStreamUrl(streamInfo)
                        ?: return@withTimeout Result.failure(Exception("No se encontró stream de audio"))

                    val streamAudioUri = Uri.parse(bestUrl)
                    val thumbnailUri = streamInfo.thumbnails.lastOrNull()?.url?.let { Uri.parse(it) }

                    val song = Song(
                        id = buildStableSongId(youtubeUrl),
                        title = streamInfo.name ?: "Audio de YouTube",
                        artist = cleanArtistDisplayName(streamInfo.uploaderName).ifBlank { "YouTube Music" },
                        uri = streamAudioUri,
                        albumArtUri = thumbnailUri,
                        sourceUrl = youtubeUrl
                    )

                    val relatedSongs = if (fetchRelated) {
                        buildFilteredMusicRadioQueue(streamInfo, youtubeUrl)
                    } else {
                        emptyList()
                    }

                    Result.success(Pair(song, relatedSongs))
                }
            } catch (e: TimeoutCancellationException) {
                Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
    }

    // Extrae álbumes (MPREb_ vía InnerTube) o playlists completas con límite de tiempo y paginación segura
    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "Varios",
        maxItems: Int = 2500
    ): Result<YouTubePlaylistResult> {
        return withContext(Dispatchers.IO) {
            try {
                withTimeout(45_000L) {
                    val albumBrowseId = YouTubeMusicInnerTube.extractAlbumBrowseId(playlistUrl)
                    if (albumBrowseId != null) {
                        return@withTimeout YouTubeMusicInnerTube.fetchAlbumByBrowseId(
                            browseId = albumBrowseId,
                            fallbackArtist = fallbackArtist
                        )
                    }

                    ensureInit()
                    val service = ServiceList.YouTube
                    val playlistExtractor: PlaylistExtractor = service.getPlaylistExtractor(playlistUrl)
                    playlistExtractor.fetchPage()

                    val allStreamItems = mutableListOf<StreamInfoItem>()
                    var currentPage = playlistExtractor.initialPage
                    allStreamItems.addAll(currentPage.items.filterIsInstance<StreamInfoItem>())

                    var pageCount = 0
                    val maxPages = 35
                    while (currentPage.hasNextPage() &&
                        currentPage.nextPage != null &&
                        allStreamItems.size < maxItems &&
                        pageCount < maxPages
                    ) {
                        try {
                            currentPage = playlistExtractor.getPage(currentPage.nextPage)
                            val newItems = currentPage.items.filterIsInstance<StreamInfoItem>()
                            if (newItems.isEmpty()) break
                            allStreamItems.addAll(newItems)
                            pageCount++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            break
                        }
                    }

                    val tracks = allStreamItems.map { it.toSearchResult(fallbackArtist) }

                    val title = runCatching { playlistExtractor.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Álbum"
                    val uploader = cleanArtistDisplayName(
                        runCatching { playlistExtractor.uploaderName }.getOrNull()
                    ).ifBlank { fallbackArtist }
                    val bannerUrl = runCatching { playlistExtractor.thumbnails.lastOrNull()?.url }.getOrNull()

                    val result = YouTubePlaylistResult(
                        title = title,
                        uploader = uploader,
                        bannerUrl = bannerUrl,
                        tracks = tracks
                    )

                    Result.success(result)
                }
            } catch (e: TimeoutCancellationException) {
                Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
    }

    suspend fun search(query: String): Result<YouTubeSearchResponse> = withContext(Dispatchers.IO) {
        try {
            withTimeout(22_000L) {
                supervisorScope {
                    val artistDeferred = async {
                        YouTubeMusicInnerTube.searchArtist(query) ?: try {
                            ensureInit()
                            val artistExtractor = ServiceList.YouTube.getSearchExtractor(
                                query,
                                listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS),
                                ""
                            )
                            artistExtractor.fetchPage()
                            artistExtractor.initialPage.items
                                .filterIsInstance<ChannelInfoItem>()
                                .firstOrNull()?.let { item ->
                                    YouTubeArtistResult(
                                        name = item.name ?: query,
                                        url = item.url,
                                        thumbnailUrl = item.thumbnails.lastOrNull()?.url
                                    )
                                }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }

                    val songsDeferred = async {
                        val innerTubePage = YouTubeMusicInnerTube.searchSongsPage(query)
                        if (innerTubePage.isSuccess && !innerTubePage.getOrNull()?.songs.isNullOrEmpty()) {
                            innerTubePage
                        } else {
                            try {
                                ensureInit()
                                val extractor: SearchExtractor = ServiceList.YouTube.getSearchExtractor(
                                    query,
                                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                                    ""
                                )
                                extractor.fetchPage()

                                val list = extractor.initialPage.items
                                    .filterIsInstance<StreamInfoItem>()
                                    .map { it.toSearchResult() }
                                Result.success(YouTubeMusicInnerTube.YouTubeSearchSongsPage(list, null))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                innerTubePage.takeIf { it.isFailure } ?: Result.failure(t)
                            }
                        }
                    }

                    val foundArtist = artistDeferred.await()
                    val songsResult = songsDeferred.await()
                    if (songsResult.isFailure) {
                        val err = songsResult.exceptionOrNull() ?: IOException("Error buscando canciones")
                        return@supervisorScope Result.failure(err)
                    }
                    val page = songsResult.getOrNull()

                    Result.success(
                        YouTubeSearchResponse(
                            artist = foundArtist,
                            songs = page?.songs.orEmpty(),
                            nextContinuation = page?.continuationToken
                        )
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun searchMoreSongs(continuationToken: String): Result<Pair<List<YouTubeSearchResult>, String?>> =
        withContext(Dispatchers.IO) {
            try {
                withTimeout(18_000L) {
                    YouTubeMusicInnerTube.searchSongsPage(
                        query = null,
                        continuationToken = continuationToken,
                        limit = 30
                    ).map { it.songs to it.continuationToken }
                }
            } catch (e: TimeoutCancellationException) {
                Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun findArtistByName(artistName: String): YouTubeArtistResult? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(12_000L) {
            YouTubeMusicInnerTube.searchArtist(artistName)
        }
    }

    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> = withContext(Dispatchers.IO) {
        try {
            withTimeout(30_000L) {
                val innerTubeOverview = YouTubeMusicInnerTube.fetchArtistOverview(artistName, artistUrl)
                if (innerTubeOverview.isSuccess) {
                    return@withTimeout innerTubeOverview
                }

                supervisorScope {
                    ensureInit()

                    val songsDeferred = async {
                        try {
                            val extractor = ServiceList.YouTube.getSearchExtractor(
                                artistName,
                                listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                                ""
                            )
                            extractor.fetchPage()

                            val allStreamItems = mutableListOf<StreamInfoItem>()
                            var currentSongPage = extractor.initialPage
                            allStreamItems.addAll(currentSongPage.items.filterIsInstance<StreamInfoItem>())

                            var songPages = 0
                            while (currentSongPage.hasNextPage() && currentSongPage.nextPage != null && songPages < 1) {
                                try {
                                    currentSongPage = extractor.getPage(currentSongPage.nextPage)
                                    val newItems = currentSongPage.items.filterIsInstance<StreamInfoItem>()
                                    if (newItems.isEmpty()) break
                                    allStreamItems.addAll(newItems)
                                    songPages++
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    break
                                }
                            }

                            val rawSongs = allStreamItems
                                .distinctBy { it.url }
                                .map { it.toSearchResult(fallbackArtist = artistName) }

                            val cleanArtist = artistName.trim().lowercase()
                            val spamKeywords = listOf("tiktok", "tik tok", "sped up", "speed up", "slowed", "nightcore", "bass boost", "8d audio")

                            val officialSongs = rawSongs.filter { song ->
                                val uploader = song.uploader.trim().lowercase()
                                val title = song.title.trim().lowercase()

                                val matchesArtist = uploader.contains(cleanArtist) || cleanArtist.contains(uploader)
                                val isSpam = spamKeywords.any { kw -> title.contains(kw) }

                                matchesArtist && !isSpam
                            }

                            Result.success(officialSongs)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Result.failure(t)
                        }
                    }

                    val albumsDeferred = async {
                        try {
                            val albumExtractor = ServiceList.YouTube.getSearchExtractor(
                                artistName,
                                listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS),
                                ""
                            )
                            albumExtractor.fetchPage()

                            val allAlbumItems = mutableListOf<PlaylistInfoItem>()
                            var currentAlbumPage = albumExtractor.initialPage
                            allAlbumItems.addAll(currentAlbumPage.items.filterIsInstance<PlaylistInfoItem>())

                            var albumPages = 0
                            while (currentAlbumPage.hasNextPage() && currentAlbumPage.nextPage != null && albumPages < 2) {
                                try {
                                    currentAlbumPage = albumExtractor.getPage(currentAlbumPage.nextPage)
                                    val newItems = currentAlbumPage.items.filterIsInstance<PlaylistInfoItem>()
                                    if (newItems.isEmpty()) break
                                    allAlbumItems.addAll(newItems)
                                    albumPages++
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    break
                                }
                            }

                            val cleanArtist = artistName.trim().lowercase()
                            val list = allAlbumItems
                                .distinctBy { it.url }
                                .filter { item ->
                                    val uploader = item.uploaderName?.trim()?.lowercase() ?: ""
                                    cleanArtist.length >= 2 &&
                                        (uploader.contains(cleanArtist) ||
                                            (uploader.length >= 2 && cleanArtist.contains(uploader)))
                                }
                                .map { item ->
                                    val count = item.streamCount
                                    val countText = if (count > 0) "$count canciones" else "Álbum / EP"
                                    YouTubeAlbumResult(
                                        title = item.name ?: "Álbum",
                                        artist = item.uploaderName ?: artistName,
                                        url = item.url,
                                        thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                                        trackCountText = countText
                                    )
                                }
                            Result.success(list)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Result.failure(t)
                        }
                    }

                    val songsRes = songsDeferred.await()
                    val albumsRes = albumsDeferred.await()

                    if (songsRes.isFailure && albumsRes.isFailure) {
                        val err = songsRes.exceptionOrNull() ?: albumsRes.exceptionOrNull() ?: IOException("Error cargando artista")
                        return@supervisorScope Result.failure(err)
                    }

                    Result.success(
                        YouTubeArtistDetails(
                            songs = songsRes.getOrDefault(emptyList()),
                            albums = albumsRes.getOrDefault(emptyList())
                        )
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun getAllArtistSongs(
        endpoint: YouTubeBrowseEndpoint,
        fallbackArtist: String,
        maxItems: Int = 500
    ): Result<List<YouTubeSearchResult>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(30_000L) {
                YouTubeMusicInnerTube.fetchAllArtistSongs(
                    endpoint = endpoint,
                    fallbackArtist = fallbackArtist,
                    maxItems = maxItems
                )
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun getAllArtistAlbums(
        initialAlbums: List<YouTubeAlbumResult>,
        initialSingles: List<YouTubeAlbumResult>,
        albumsEndpoint: YouTubeBrowseEndpoint?,
        singlesEndpoint: YouTubeBrowseEndpoint?,
        fallbackArtist: String
    ): Result<List<YouTubeAlbumResult>> = withContext(Dispatchers.IO) {
        try {
            withTimeout(25_000L) {
                YouTubeMusicInnerTube.fetchAllArtistAlbums(
                    initialAlbums = initialAlbums,
                    initialSingles = initialSingles,
                    albumsEndpoint = albumsEndpoint,
                    singlesEndpoint = singlesEndpoint,
                    fallbackArtist = fallbackArtist
                )
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun normalizeArtistText(raw: String): String {
        return raw
            .replace(Regex("(?i)\\s*-\\s*topic$"), "")
            .replace(Regex("(?i)\\s*vevo$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()
    }

    private fun matchesExcludedArtist(text: String, excludedSeedNorm: String): Boolean {
        if (excludedSeedNorm.length < 2) return false
        val normalized = normalizeArtistText(text)
        if (normalized.isBlank()) return false
        if (normalized == excludedSeedNorm) return true
        val boundaryRegex = Regex("""(?:^|[^\p{L}\p{N}])${Regex.escape(excludedSeedNorm)}(?:$|[^\p{L}\p{N}])""")
        return boundaryRegex.containsMatchIn(normalized)
    }

    private fun primaryArtistKey(uploader: String): String {
        return normalizeArtistText(uploader)
            .split(Regex("""\s*(?:,|&|\by\b|\band\b|\bfeat\.?\b|\bft\.?\b|\bx\b)\s*"""))
            .firstOrNull()
            ?.trim()
            .orEmpty()
            .ifBlank { normalizeArtistText(uploader) }
    }

    private fun appendWithVariety(
        source: List<YouTubeSearchResult>,
        target: MutableList<YouTubeSearchResult>,
        seenVideoIds: MutableSet<String>,
        artistCounts: MutableMap<String, Int>,
        maxTotal: Int,
        maxPerArtist: Int,
        excludedArtistNorm: String? = null
    ) {
        for (song in source) {
            if (target.size >= maxTotal) break
            val key = extractVideoId(song.url) ?: song.url
            if (key in seenVideoIds) continue
            if (excludedArtistNorm != null &&
                (matchesExcludedArtist(song.uploader, excludedArtistNorm) ||
                    matchesExcludedArtist(song.title, excludedArtistNorm))
            ) {
                continue
            }
            val aKey = primaryArtistKey(song.uploader)
            val currentCount = artistCounts[aKey] ?: 0
            if (currentCount >= maxPerArtist) continue

            if (seenVideoIds.add(key)) {
                artistCounts[aKey] = currentCount + 1
                target.add(song)
            }
        }
    }

    suspend fun buildPersonalizedHomeFeed(
        seedVideoIds: List<String>,
        discoveryArtistCandidates: List<String>,
        recentlyExcludedVideoIds: Set<String>,
        favoriteVideoIds: Set<String>
    ): Result<YouTubeHomeFeed> = withContext(Dispatchers.IO) {
        try {
            withTimeout(28_000L) {
                supervisorScope {
                    val globalExcluded = HashSet<String>(recentlyExcludedVideoIds.size + favoriteVideoIds.size + seedVideoIds.size)
                    globalExcluded.addAll(recentlyExcludedVideoIds)
                    globalExcluded.addAll(favoriteVideoIds)
                    globalExcluded.addAll(seedVideoIds)

                    // 1. Radios semilla en paralelo para Selección rápida y Basado en tus gustos
                    val distinctSeeds = seedVideoIds.distinct().take(3)
                    val radioDeferreds = distinctSeeds.map { vid ->
                        async {
                            runCatching { YouTubeMusicInnerTube.fetchRadioMix(vid, limit = 20).getOrDefault(emptyList()) }
                                .getOrDefault(emptyList())
                        }
                    }

                    // 2. Descubrimiento "Porque escuchaste a <artista>" (sin incluir al propio artista)
                    val discoveryDeferred = async {
                        for (candidateName in discoveryArtistCandidates.take(3)) {
                            val cleanCandidate = candidateName.replace(Regex("(?i)\\s*-\\s*topic$"), "").trim()
                            if (cleanCandidate.length < 2) continue
                            val bundle = runCatching {
                                YouTubeMusicInnerTube.fetchArtistDiscoveryBundle(cleanCandidate).getOrNull()
                            }.getOrNull() ?: continue

                            val (officialName, relatedArtists) = bundle
                            val excludedNorm = normalizeArtistText(officialName)
                            val filteredRelated = relatedArtists.filterNot { rel ->
                                matchesExcludedArtist(rel.name, excludedNorm)
                            }
                            if (filteredRelated.isEmpty()) continue

                            val sampledRelated = filteredRelated.shuffled().take(6)
                            val topSongsPerArtist = sampledRelated.map { relArtist ->
                                async {
                                    YouTubeMusicInnerTube.fetchArtistTopSongsByChannelId(
                                        artistUrl = relArtist.url,
                                        fallbackArtist = relArtist.name,
                                        limit = 3
                                    )
                                }
                            }.map { it.await() }

                            // Intercala 1ª canción de cada artista, luego 2ª, para máxima variedad
                            val interleaved = mutableListOf<YouTubeSearchResult>()
                            val maxLen = topSongsPerArtist.maxOfOrNull { it.size } ?: 0
                            for (round in 0 until maxLen) {
                                for (list in topSongsPerArtist) {
                                    if (round < list.size) interleaved.add(list[round])
                                }
                            }

                            val discoverySongs = mutableListOf<YouTubeSearchResult>()
                            val discSeen = globalExcluded.toMutableSet()
                            val discArtistCounts = mutableMapOf<String, Int>()
                            appendWithVariety(
                                source = interleaved,
                                target = discoverySongs,
                                seenVideoIds = discSeen,
                                artistCounts = discArtistCounts,
                                maxTotal = 12,
                                maxPerArtist = 2,
                                excludedArtistNorm = excludedNorm
                            )

                            if (discoverySongs.isNotEmpty() || filteredRelated.isNotEmpty()) {
                                return@async Triple(officialName, discoverySongs, filteredRelated.take(8))
                            }
                        }
                        null
                    }

                    val radioResults = radioDeferreds.map { it.await() }
                    val discoveryResult = discoveryDeferred.await()

                    val feedSeen = globalExcluded.toMutableSet()
                    val becauseSongs = discoveryResult?.second.orEmpty()
                    val becauseArtist = discoveryResult?.first
                    val relatedArtists = discoveryResult?.third.orEmpty()

                    // Evita duplicar canciones de "Porque escuchaste a..." en las otras filas
                    becauseSongs.forEach { song ->
                        feedSeen.add(extractVideoId(song.url) ?: song.url)
                    }

                    val quickPicks = mutableListOf<YouTubeSearchResult>()
                    val quickArtistCounts = mutableMapOf<String, Int>()
                    val primaryRadioPool = radioResults.firstOrNull().orEmpty()
                    appendWithVariety(
                        source = primaryRadioPool,
                        target = quickPicks,
                        seenVideoIds = feedSeen,
                        artistCounts = quickArtistCounts,
                        maxTotal = 12,
                        maxPerArtist = 2
                    )
                    // Completa Selección rápida con la 2ª semilla si la 1ª devolvió pocas pistas
                    if (quickPicks.size < 8 && radioResults.size > 1) {
                        appendWithVariety(
                            source = radioResults[1],
                            target = quickPicks,
                            seenVideoIds = feedSeen,
                            artistCounts = quickArtistCounts,
                            maxTotal = 12,
                            maxPerArtist = 2
                        )
                    }

                    val morePool = mutableListOf<YouTubeSearchResult>()
                    val restRadios = radioResults.drop(1)
                    val maxRadioLen = restRadios.maxOfOrNull { it.size } ?: 0
                    for (idx in 0 until maxRadioLen) {
                        for (list in restRadios) {
                            if (idx < list.size) morePool.add(list[idx])
                        }
                    }
                    morePool.addAll(primaryRadioPool)

                    val moreForYou = mutableListOf<YouTubeSearchResult>()
                    val moreArtistCounts = mutableMapOf<String, Int>()
                    appendWithVariety(
                        source = morePool,
                        target = moreForYou,
                        seenVideoIds = feedSeen,
                        artistCounts = moreArtistCounts,
                        maxTotal = 14,
                        maxPerArtist = 2
                    )

                    // Si aún faltan resultados para un usuario nuevo que solo tenía artista en favoritos
                    if (quickPicks.isEmpty() && becauseSongs.isEmpty() && moreForYou.isEmpty()) {
                        return@supervisorScope Result.failure(IOException("No se pudieron generar recomendaciones"))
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
            Result.failure(java.net.SocketTimeoutException("Tiempo de espera agotado"))
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
