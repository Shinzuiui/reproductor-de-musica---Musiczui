package com.example.musiczui

import com.example.musiczui.model.*
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelExtractor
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
import java.util.concurrent.TimeUnit


class OkHttpDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .readTimeout(30, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .build()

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

        val okResponse = client.newCall(okRequestBuilder.build()).execute()
        if (okResponse.code == 429) {
            okResponse.close()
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

object YouTubeHelper {
    private var isInitialized = false

    fun getFriendlyErrorMessage(t: Throwable?, context: Context? = null): String {
        if (context != null) {
            try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val activeNetwork = cm?.activeNetwork
                val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
                val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                if (!hasInternet) {
                    return "No hay conexión a internet"
                }
            } catch (_: Exception) {}
        }

        var cur = t
        while (cur != null) {
            val msg = cur.message ?: ""
            val className = cur.javaClass.simpleName

            if (cur is java.net.UnknownHostException ||
                cur is java.net.ConnectException ||
                cur is java.net.NoRouteToHostException ||
                cur is java.net.PortUnreachableException ||
                cur is java.net.SocketException ||
                msg.contains("UnknownHost", ignoreCase = true) ||
                msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("No address associated", ignoreCase = true) ||
                msg.contains("Failed to connect", ignoreCase = true) ||
                msg.contains("ENETUNREACH", ignoreCase = true) ||
                msg.contains("EHOSTUNREACH", ignoreCase = true) ||
                msg.contains("ECONNREFUSED", ignoreCase = true) ||
                msg.contains("ECONNRESET", ignoreCase = true) ||
                msg.contains("Network is unreachable", ignoreCase = true) ||
                msg.contains("Software caused connection abort", ignoreCase = true) ||
                msg.contains("Connection reset", ignoreCase = true)
            ) {
                return "No hay conexión a internet o la señal es muy débil"
            }

            if (cur is java.net.SocketTimeoutException ||
                cur is java.io.InterruptedIOException ||
                msg.contains("timeout", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true)
            ) {
                return "Conexión lenta o inestable. Intenta de nuevo"
            }

            if (msg.contains("429") ||
                msg.contains("Rate Limit", ignoreCase = true) ||
                msg.contains("ReCaptcha", ignoreCase = true) ||
                className.contains("ReCaptcha", ignoreCase = true)
            ) {
                return "Límite de solicitudes alcanzado. Espera unos momentos"
            }

            if (className.contains("ContentNotAvailable", ignoreCase = true) ||
                msg.contains("not available", ignoreCase = true)
            ) {
                return "El audio no está disponible en este momento"
            }

            cur = cur.cause
        }

        return "No hay conexión a internet o el servicio no responde"
    }

    private fun ensureInit() {
        if (!isInitialized) {
            NewPipe.init(OkHttpDownloader(), Localization("es", "CL"))
            isInitialized = true
        }
    }

    suspend fun extractSongFromUrl(
        youtubeUrl: String,
        fetchRelated: Boolean = true
    ): Result<Pair<Song, List<YouTubeSearchResult>>> {
        return withContext(Dispatchers.IO) {
            try {
                ensureInit()
                val service = ServiceList.YouTube
                val streamInfo = StreamInfo.getInfo(service, youtubeUrl)

                val bestAudioStream = streamInfo.audioStreams
                    .filter { it.content.isNotEmpty() }
                    .maxByOrNull { stream ->
                        val isOpus = stream.format?.name?.contains("WEBM", ignoreCase = true) == true
                        (if (isOpus) 1000 else 0) + stream.averageBitrate
                    }
                    ?: return@withContext Result.failure(Exception("No se encontró stream de audio"))

                val streamAudioUri = Uri.parse(bestAudioStream.content)
                val thumbnailUri = streamInfo.thumbnails.lastOrNull()?.url?.let { Uri.parse(it) }

                val song = Song(
                    id = youtubeUrl.hashCode().toLong(),
                    title = streamInfo.name ?: "Audio de YouTube",
                    artist = streamInfo.uploaderName ?: "YouTube Music",
                    uri = streamAudioUri,
                    albumArtUri = thumbnailUri,
                    sourceUrl = youtubeUrl
                )

                val relatedSongs = if (fetchRelated) {
                    streamInfo.relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .map { item ->
                            val durationSec = item.duration
                            val durationFormatted = if (durationSec > 0) {
                                "%02d:%02d".format(durationSec / 60, durationSec % 60)
                            } else ""

                            YouTubeSearchResult(
                                title = item.name ?: "Sin título",
                                uploader = item.uploaderName ?: "Artista",
                                url = item.url,
                                thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                                durationText = durationFormatted
                            )
                        }
                } else {
                    emptyList()
                }

                Result.success(Pair(song, relatedSongs))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    // Extrae álbumes o playlists completas (soporta listas masivas de 900+ canciones mediante paginación)
    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "Varios",
        maxItems: Int = 2500
    ): Result<YouTubePlaylistResult> {
        return withContext(Dispatchers.IO) {
            try {
                ensureInit()
                val service = ServiceList.YouTube
                val playlistExtractor: PlaylistExtractor = service.getPlaylistExtractor(playlistUrl)
                playlistExtractor.fetchPage()

                val allStreamItems = mutableListOf<StreamInfoItem>()
                var currentPage = playlistExtractor.initialPage
                allStreamItems.addAll(currentPage.items.filterIsInstance<StreamInfoItem>())

                // Paginación continua para extraer la lista completa (sin límite de 100)
                while (currentPage.hasNextPage() && currentPage.nextPage != null && allStreamItems.size < maxItems) {
                    try {
                        currentPage = playlistExtractor.getPage(currentPage.nextPage)
                        val newItems = currentPage.items.filterIsInstance<StreamInfoItem>()
                        if (newItems.isEmpty()) break
                        allStreamItems.addAll(newItems)
                    } catch (_: Exception) {
                        break // En caso de fallo de red en una página, conservamos las ya obtenidas
                    }
                }

                val tracks = allStreamItems.map { item ->
                    val durationSec = item.duration
                    val durationFormatted = if (durationSec > 0) {
                        "%02d:%02d".format(durationSec / 60, durationSec % 60)
                    } else ""

                    YouTubeSearchResult(
                        title = item.name ?: "Sin título",
                        uploader = item.uploaderName ?: fallbackArtist,
                        url = item.url,
                        thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                        durationText = durationFormatted
                    )
                }

                // Protegemos todas las propiedades que puedan fallar en álbumes de YouTube Music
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
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun search(query: String): Result<YouTubeSearchResponse> = withContext(Dispatchers.IO) {
        supervisorScope {
            try {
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
                    } catch (_: Exception) {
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

                        extractor.initialPage.items
                            .filterIsInstance<StreamInfoItem>()
                            .map { item ->
                                val durationSec = item.duration
                                val durationFormatted = if (durationSec > 0) {
                                    "%02d:%02d".format(durationSec / 60, durationSec % 60)
                                } else ""

                                YouTubeSearchResult(
                                    title = item.name ?: "Sin título",
                                    uploader = item.uploaderName ?: "Artista",
                                    url = item.url,
                                    thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                                    durationText = durationFormatted
                                )
                            }
                    } catch (e: Exception) {
                        throw e
                    }
                }

                val foundArtist = artistDeferred.await()
                val songResults = try {
                    songsDeferred.await()
                } catch (e: Exception) {
                    return@supervisorScope Result.failure(e)
                }

                Result.success(YouTubeSearchResponse(artist = foundArtist, songs = songResults))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    // Canciones populares y Álbumes con filtro de autenticidad
    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> = withContext(Dispatchers.IO) {
        try {
            ensureInit()

            // 1. Canciones populares (con paginación y purga de versiones TikTok / fan edits)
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

                    // Paginación de canciones para traer repertorio amplio (hasta 3 páginas)
                    var songPages = 0
                    while (currentSongPage.hasNextPage() && currentSongPage.nextPage != null && songPages < 3) {
                        try {
                            currentSongPage = extractor.getPage(currentSongPage.nextPage)
                            val newItems = currentSongPage.items.filterIsInstance<StreamInfoItem>()
                            if (newItems.isEmpty()) break
                            allStreamItems.addAll(newItems)
                            songPages++
                        } catch (_: Exception) {
                            break
                        }
                    }

                    val rawSongs = allStreamItems
                        .distinctBy { it.url }
                        .map { item ->
                            val durationSec = item.duration
                            val durationFormatted = if (durationSec > 0) {
                                "%02d:%02d".format(durationSec / 60, durationSec % 60)
                            } else ""

                            YouTubeSearchResult(
                                title = item.name ?: "Sin título",
                                uploader = item.uploaderName ?: artistName,
                                url = item.url,
                                thumbnailUrl = item.thumbnails.lastOrNull()?.url,
                                durationText = durationFormatted
                            )
                        }

                    val cleanArtist = artistName.trim().lowercase()
                    val spamKeywords = listOf("tiktok", "tik tok", "sped up", "speed up", "slowed", "nightcore", "bass boost", "8d audio")

                    // Filtro estricto: El canal que sube la pista debe coincidir con el artista y no tener títulos truchos
                    val officialSongs = rawSongs.filter { song ->
                        val uploader = song.uploader.trim().lowercase()
                        val title = song.title.trim().lowercase()

                        val matchesArtist = uploader.contains(cleanArtist) || cleanArtist.contains(uploader)
                        val isSpam = spamKeywords.any { kw -> title.contains(kw) }

                        matchesArtist && !isSpam
                    }

                    if (officialSongs.size >= 3) {
                        officialSongs
                    } else {
                        // Fallback por si el canal oficial está etiquetado con su sello discográfico
                        rawSongs.filter { song ->
                            val title = song.title.trim().lowercase()
                            !spamKeywords.any { kw -> title.contains(kw) }
                        }
                    }
                } catch (_: Exception) {
                    emptyList<YouTubeSearchResult>()
                }
            }

            // 2. Discografía completa: Álbumes, EPs y Singles oficiales paginados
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

                    // Paginación continua para cargar toda la discografía (hasta 10 páginas)
                    var albumPages = 0
                    while (currentAlbumPage.hasNextPage() && currentAlbumPage.nextPage != null && albumPages < 10) {
                        try {
                            currentAlbumPage = albumExtractor.getPage(currentAlbumPage.nextPage)
                            val newItems = currentAlbumPage.items.filterIsInstance<PlaylistInfoItem>()
                            if (newItems.isEmpty()) break
                            allAlbumItems.addAll(newItems)
                            albumPages++
                        } catch (_: Exception) {
                            break
                        }
                    }

                    allAlbumItems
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
                } catch (_: Exception) {
                    emptyList<YouTubeAlbumResult>()
                }
            }

            val songs = songsDeferred.await()
            val albums = albumsDeferred.await()

            Result.success(YouTubeArtistDetails(songs = songs, albums = albums))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}