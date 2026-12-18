package com.example.musiczui

import android.content.Context
import android.net.Uri
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistDetails
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubePlaylistResult
import com.example.musiczui.model.YouTubeSearchResponse
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.formatDurationSec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
            uploader = uploaderName ?: fallbackArtist,
            url = url,
            thumbnailUrl = thumbnails.lastOrNull()?.url,
            durationText = formatDurationSec(duration)
        )
    }

    @Throws(IOException::class)
    fun extractAudioStreamUrlSync(youtubeUrl: String): String {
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
                        artist = streamInfo.uploaderName ?: "YouTube Music",
                        uri = streamAudioUri,
                        albumArtUri = thumbnailUri,
                        sourceUrl = youtubeUrl
                    )

                    val relatedSongs = if (fetchRelated) {
                        streamInfo.relatedItems
                            .filterIsInstance<StreamInfoItem>()
                            .map { it.toSearchResult() }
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

    // Extrae álbumes o playlists completas con límite de tiempo y paginación segura
    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "Varios",
        maxItems: Int = 2500
    ): Result<YouTubePlaylistResult> {
        return withContext(Dispatchers.IO) {
            try {
                withTimeout(45_000L) {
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
                    val uploader = runCatching { playlistExtractor.uploaderName }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallbackArtist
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
                    ensureInit()

                    val artistDeferred = async {
                        try {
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
                        try {
                            val extractor: SearchExtractor = ServiceList.YouTube.getSearchExtractor(
                                query,
                                listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                                ""
                            )
                            extractor.fetchPage()

                            val list = extractor.initialPage.items
                                .filterIsInstance<StreamInfoItem>()
                                .map { it.toSearchResult() }
                            Result.success(list)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Result.failure(t)
                        }
                    }

                    val foundArtist = artistDeferred.await()
                    val songsResult = songsDeferred.await()
                    if (songsResult.isFailure) {
                        val err = songsResult.exceptionOrNull() ?: IOException("Error buscando canciones")
                        return@supervisorScope Result.failure(err)
                    }

                    Result.success(
                        YouTubeSearchResponse(
                            artist = foundArtist,
                            songs = songsResult.getOrDefault(emptyList())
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

    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> = withContext(Dispatchers.IO) {
        try {
            withTimeout(30_000L) {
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
                            while (currentSongPage.hasNextPage() && currentSongPage.nextPage != null && songPages < 3) {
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

                            val filtered = if (officialSongs.size >= 3) {
                                officialSongs
                            } else {
                                rawSongs.filter { song ->
                                    val title = song.title.trim().lowercase()
                                    !spamKeywords.any { kw -> title.contains(kw) }
                                }
                            }
                            Result.success(filtered)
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
                            while (currentAlbumPage.hasNextPage() && currentAlbumPage.nextPage != null && albumPages < 10) {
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

                            val list = allAlbumItems
                                .distinctBy { it.url }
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
}
