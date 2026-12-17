package com.example.musiczui.model

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val uri: Uri,
    val albumArtUri: Uri?,
    val sourceUrl: String? = null
)

enum class SortOrder(val label: String) {
    TITLE_ASC("🔤 A-Z"),
    TITLE_DESC("🔤 Z-A"),
    ARTIST("🎤 Artista"),
    RECENT("🕒 Recientes")
}

enum class SearchScope(val label: String) {
    ALL("Todo"),
    TITLE("Título"),
    ARTIST("Artista")
}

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

@Immutable
data class Playlist(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val songs: List<Song> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val sourceUrl: String? = null,
    val lastSyncedAt: Long? = null
)
