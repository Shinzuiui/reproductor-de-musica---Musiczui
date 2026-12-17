package com.example.musiczui

import com.example.musiczui.model.*
import com.example.musiczui.util.formatDurationSec
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.media3.common.PlaybackException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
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
import java.util.concurrent.TimeUnit


class OkHttpDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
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
    private var isInitialized = false

    fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNetwork = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    fun extractVideoId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val parsed = Uri.parse(url)
            val fromQuery = parsed.getQueryParameter("v")?.takeIf { it.isNotBlank() }
            if (fromQuery != null) return fromQuery

            val host = parsed.host?.lowercase() ?: ""
            val segments = parsed.pathSegments
            when {
                host.contains("youtu.be") -> segments.firstOrNull()?.takeIf { it.isNotBlank() }
                segments.size >= 2 && (segments[0] == "shorts" || segments[0] == "embed" || segments[0] == "live") ->
                    segments[1].takeIf { it.isNotBlank() }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun buildCacheKey(sourceUrl: String?): String? {
        if (sourceUrl.isNullOrBlank()) return null
        val videoId = extractVideoId(sourceUrl)
        return if (videoId != null) {
            "yt_$videoId"
        } else {
            "yt_h_${sourceUrl.hashCode().toUInt().toString(16)}"
        }
    }

    fun getFriendlyErrorMessage(t: Throwable?, context: Context? = null): String =
        classifyErrorMessage(
            t = t,
            context = context,
            fallbackOnline = "No hay conexión a internet o el servicio no responde",
            shortForm = false
        )

    fun getShortPlaybackErrorReason(t: Throwable?, context: Context? = null): String =
        classifyErrorMessage(
            t = t,
            context = context,
            fallbackOnline = "No se puede reproducir actualmente",
            shortForm = true
        )

    private fun classifyErrorMessage(
        t: Throwable?,
        context: Context?,
        fallbackOnline: String,
        shortForm: Boolean
    ): String {
        if (context != null && !isNetworkAvailable(context)) {
            return "No hay conexión a internet"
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
                return if (shortForm) "Sin conexión o señal débil" else "No hay conexión a internet o la señal es muy débil"
            }

            if (cur is java.net.SocketTimeoutException ||
                cur is java.io.InterruptedIOException ||
                cur is TimeoutCancellationException ||
                msg.contains("timeout", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true)
            ) {
                return if (shortForm) "Tiempo de espera agotado" else "Conexión lenta o inestable. Intenta de nuevo"
            }

            if (className.contains("AgeRestricted", ignoreCase = true) ||
                msg.contains("sign in to confirm your age", ignoreCase = true) ||
                msg.contains("age-restricted", ignoreCase = true) ||
                msg.contains("age restricted", ignoreCase = true)
            ) {
                return "Restringida por edad"
            }

            if (className.contains("PaidContent", ignoreCase = true) ||
                className.contains("MusicPremium", ignoreCase = true) ||
                msg.contains("YouTube Music Premium", ignoreCase = true) ||
                msg.contains("members-only", ignoreCase = true) ||
                msg.contains("members only", ignoreCase = true) ||
                msg.contains("requires payment", ignoreCase = true)
            ) {
                return "Solo para YouTube Premium"
            }

            if (className.contains("GeographicRestriction", ignoreCase = true) ||
                msg.contains("your country", ignoreCase = true) ||
                msg.contains("in your region", ignoreCase = true) ||
                msg.contains("blocked it in your country", ignoreCase = true)
            ) {
                return "No disponible en tu región"
            }

            if (msg.contains("copyright", ignoreCase = true)) {
                return "Bloqueada por derechos de autor"
            }

            if (className.contains("PrivateContent", ignoreCase = true) ||
                msg.contains("private video", ignoreCase = true) ||
                msg.contains("video is private", ignoreCase = true) ||
                msg.contains("has been removed", ignoreCase = true) ||
                msg.contains("deleted", ignoreCase = true)
            ) {
                return "Video privado o eliminado"
            }

            if (className.contains("ReCaptcha", ignoreCase = true) ||
                msg.contains("Rate Limit", ignoreCase = true) ||
                msg.contains("ReCaptcha", ignoreCase = true) ||
                msg.contains("429")
            ) {
                return if (shortForm) "Límite de YouTube alcanzado" else "Límite de solicitudes alcanzado. Espera unos momentos"
            }

            if (className.contains("ContentNotAvailable", ignoreCase = true) ||
                msg.contains("not available", ignoreCase = true) ||
                msg.contains("unavailable", ignoreCase = true)
            ) {
                return "No disponible en este momento"
            }

            if (className.contains("InvalidResponseCodeException", ignoreCase = true) ||
                msg.contains("Response code: 403", ignoreCase = true) ||
                msg.contains("Response code: 404", ignoreCase = true) ||
                msg.contains("Response code: 410", ignoreCase = true)
            ) {
                return "Enlace rechazado o no disponible"
            }

            if (msg.contains("No se encontró stream", ignoreCase = true) ||
                className.contains("ParsingException", ignoreCase = true) ||
                className.contains("LiveNotStart", ignoreCase = true)
            ) {
                return "Audio no disponible"
            }

            cur = cur.cause
        }

        if (t is PlaybackException) {
            return when (t.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                    if (shortForm) "Fallo de conexión" else "No hay conexión a internet o la señal es muy débil"
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Tiempo de espera agotado"
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ->
                    "Enlace no disponible o rechazado"
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                    "Formato de audio incompatible"
                else -> fallbackOnline
            }
        }

        return fallbackOnline
    }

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
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        break // En caso de fallo de red en una página, conservamos las ya obtenidas
                    }
                }

                val tracks = allStreamItems.map { it.toSearchResult(fallbackArtist) }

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

    // Canciones populares y Álbumes con filtro de autenticidad
    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> = withContext(Dispatchers.IO) {
        try {
            withTimeout(30_000L) {
                supervisorScope {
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

                            // Filtro estricto: El canal que sube la pista debe coincidir con el artista y no tener títulos truchos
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
                                // Fallback por si el canal oficial está etiquetado con su sello discográfico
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