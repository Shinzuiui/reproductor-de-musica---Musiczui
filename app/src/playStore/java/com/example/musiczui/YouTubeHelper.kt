package com.example.musiczui

import android.content.Context
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistDetails
import com.example.musiczui.model.YouTubeBrowseEndpoint
import com.example.musiczui.model.YouTubePlaylistResult
import com.example.musiczui.model.YouTubeSearchResponse
import com.example.musiczui.model.YouTubeSearchResult
import java.io.IOException

/**
 * Implementación segura de YouTubeHelper para el flavor playStore (sin NewPipeExtractor).
 */
object YouTubeHelper {
    const val isYouTubeSupported: Boolean = false

    fun isNetworkAvailable(context: Context): Boolean = NetworkClient.isNetworkAvailable(context)

    fun extractVideoId(url: String?): String? = NetworkClient.extractVideoId(url)

    fun extractAlbumBrowseId(url: String?): String? = null

    fun buildCacheKey(sourceUrl: String?): String? = NetworkClient.buildCacheKey(sourceUrl)

    fun buildStableSongId(url: String): Long = NetworkClient.buildStableYouTubeSongId(url)

    fun getFriendlyErrorMessage(t: Throwable?, context: Context? = null): String =
        NetworkClient.getFriendlyErrorMessage(t, context)

    fun getShortPlaybackErrorReason(t: Throwable?, context: Context? = null): String =
        NetworkClient.getShortPlaybackErrorReason(t, context)

    @Throws(IOException::class)
    fun extractAudioStreamUrlSync(youtubeUrl: String): String {
        throw IOException("No disponible en esta edición")
    }

    suspend fun extractSongFromUrl(
        youtubeUrl: String,
        fetchRelated: Boolean = true
    ): Result<Pair<Song, List<YouTubeSearchResult>>> =
        Result.failure(UnsupportedOperationException("No disponible en esta edición"))

    suspend fun extractPlaylist(
        playlistUrl: String,
        fallbackArtist: String = "Varios",
        maxItems: Int = 2500
    ): Result<YouTubePlaylistResult> =
        Result.failure(UnsupportedOperationException("No disponible en esta edición"))

    suspend fun search(query: String): Result<YouTubeSearchResponse> =
        Result.failure(UnsupportedOperationException("No disponible en esta edición"))

    suspend fun getArtistDetails(artistName: String, artistUrl: String): Result<YouTubeArtistDetails> =
        Result.failure(UnsupportedOperationException("No disponible en esta edición"))

    suspend fun getAllArtistSongs(
        endpoint: YouTubeBrowseEndpoint,
        fallbackArtist: String,
        maxItems: Int = 500
    ): Result<List<YouTubeSearchResult>> =
        Result.failure(UnsupportedOperationException("No disponible en esta edición"))

    suspend fun getAllArtistAlbums(
        initialAlbums: List<YouTubeAlbumResult>,
        initialSingles: List<YouTubeAlbumResult>,
        albumsEndpoint: YouTubeBrowseEndpoint?,
        singlesEndpoint: YouTubeBrowseEndpoint?,
        fallbackArtist: String
    ): Result<List<YouTubeAlbumResult>> =
        Result.failure(UnsupportedOperationException("No disponible en esta edición"))
}
