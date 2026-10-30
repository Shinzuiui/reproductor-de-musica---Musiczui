package com.example.musiczui

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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

data class YouTubeSearchResult(
    val title: String,
    val uploader: String,
    val url: String,
    val thumbnailUrl: String?,
    val durationText: String
)

data class YouTubeArtistResult(
    val name: String,
    val url: String,
    val thumbnailUrl: String?
)

data class YouTubeAlbumResult(
    val title: String,
    val artist: String,
    val url: String,
    val thumbnailUrl: String?,
    val trackCountText: String
)

data class YouTubeArtistDetails(
    val songs: List<YouTubeSearchResult>,
    val albums: List<YouTubeAlbumResult>
)

data class YouTubeSearchResponse(
    val artist: YouTubeArtistResult?,
    val songs: List<YouTubeSearchResult>
)

data class YouTubePlaylistResult(
    val title: String,
    val uploader: String,
    val bannerUrl: String?,
    val tracks: List<YouTubeSearchResult>
)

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
                    albumArtUri = thumbnailUri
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

    // Extrae álbumes o playlists protegiendo los getters contra ParsingException
    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "Varios"
    ): Result<YouTubePlaylistResult> {
        return withContext(Dispatchers.IO) {
            try {
                ensureInit()
                val service = ServiceList.YouTube
                val playlistExtractor: PlaylistExtractor = service.getPlaylistExtractor(playlistUrl)
                playlistExtractor.fetchPage()

                val tracks = playlistExtractor.initialPage.items
                    .filterIsInstance<StreamInfoItem>()
                    .map { item ->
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
            }

            val foundArtist = artistDeferred.await()
            val songResults = songsDeferred.await()

            Result.success(YouTubeSearchResponse(artist = foundArtist, songs = songResults))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // Canciones populares y Álbumes con filtro de autenticidad
    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> = withContext(Dispatchers.IO) {
        try {
            ensureInit()

            // 1. Canciones populares (con purga de versiones TikTok / fan edits)
            val songsDeferred = async {
                try {
                    val extractor = ServiceList.YouTube.getSearchExtractor(
                        artistName,
                        listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                        ""
                    )
                    extractor.fetchPage()
                    val rawSongs = extractor.initialPage.items
                        .filterIsInstance<StreamInfoItem>()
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

            // 2. Álbumes y EPs oficiales
            val albumsDeferred = async {
                try {
                    val albumExtractor = ServiceList.YouTube.getSearchExtractor(
                        artistName,
                        listOf(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS),
                        ""
                    )
                    albumExtractor.fetchPage()
                    albumExtractor.initialPage.items
                        .filterIsInstance<PlaylistInfoItem>()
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