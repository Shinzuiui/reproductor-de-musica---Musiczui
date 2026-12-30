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

enum class MusicSource(val label: String) {
    LOCAL("Local"),
    YOUTUBE("YouTube"),
    SOUNDCLOUD("SoundCloud")
}

enum class AudioOutputRoute(val id: String, val label: String) {
    SPEAKER("SPEAKER", "Altavoz"),
    WIRED("WIRED", "Cable / USB"),
    BLUETOOTH("BLUETOOTH", "Bluetooth")
}

@Immutable
data class GlobalHistoryEntry(
    val song: Song,
    val source: MusicSource,
    val playedAtMs: Long
)

@Immutable
data class ArtistListeningStat(
    val name: String,
    val plays: Int,
    val listeningMs: Long
)

@Immutable
data class TrackListeningStat(
    val key: String,
    val title: String,
    val artist: String,
    val source: MusicSource,
    val plays: Int,
    val listeningMs: Long,
    val thumbnailUrl: String? = null
)

@Immutable
data class ListeningStats(
    val totalListeningMs: Long = 0L,
    val localListeningMs: Long = 0L,
    val youtubeListeningMs: Long = 0L,
    val soundcloudListeningMs: Long = 0L,
    val localPlays: Int = 0,
    val youtubePlays: Int = 0,
    val soundcloudPlays: Int = 0,
    val topArtists: List<ArtistListeningStat> = emptyList(),
    val topTracks: List<TrackListeningStat> = emptyList()
) {
    val totalPlays: Int get() = localPlays + youtubePlays + soundcloudPlays
}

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

@Immutable
data class YouTubeSearchResult(
    val title: String,
    val uploader: String,
    val url: String,
    val thumbnailUrl: String?,
    val durationText: String,
    val unavailableReason: String? = null
)

@Immutable
data class YouTubeArtistResult(
    val name: String,
    val url: String,
    val thumbnailUrl: String?
)

@Immutable
data class YouTubeAlbumResult(
    val title: String,
    val artist: String,
    val url: String,
    val thumbnailUrl: String?,
    val trackCountText: String
)

@Immutable
data class YouTubeBrowseEndpoint(
    val browseId: String,
    val params: String? = null
)

@Immutable
data class ArtistNewRelease(
    val badgeTitle: String,
    val title: String,
    val thumbnailUrl: String?,
    val targetAlbum: YouTubeAlbumResult? = null,
    val targetSong: YouTubeSearchResult? = null,
    val publishedAtMs: Long = 0L
)

enum class PlaybackOriginKind {
    LOCAL,
    YOUTUBE_HOME,
    YOUTUBE_SEARCH,
    YOUTUBE_ARTIST,
    YOUTUBE_ALBUM,
    SOUNDCLOUD_HOME,
    SOUNDCLOUD_SEARCH,
    SOUNDCLOUD_ARTIST,
    SOUNDCLOUD_ALBUM,
    PLAYLIST,
    FAVORITES
}

@Immutable
data class PlaybackOrigin(
    val kind: PlaybackOriginKind,
    val label: String,
    val playlistId: String? = null,
    val artist: YouTubeArtistResult? = null,
    val album: YouTubeAlbumResult? = null
)

@Immutable
data class YouTubeArtistDetails(
    val songs: List<YouTubeSearchResult>,
    val albums: List<YouTubeAlbumResult>,
    val singles: List<YouTubeAlbumResult> = emptyList(),
    val songsEndpoint: YouTubeBrowseEndpoint? = null,
    val albumsEndpoint: YouTubeBrowseEndpoint? = null,
    val singlesEndpoint: YouTubeBrowseEndpoint? = null,
    val playlists: List<YouTubeAlbumResult> = emptyList(),
    val reposts: List<YouTubeSearchResult> = emptyList(),
    val repostedPlaylists: List<YouTubeAlbumResult> = emptyList(),
    val repostsEndpoint: YouTubeBrowseEndpoint? = null,
    val relatedArtists: List<YouTubeArtistResult> = emptyList(),
    val newRelease: ArtistNewRelease? = null
)

@Immutable
data class YouTubeSearchResponse(
    val artist: YouTubeArtistResult?,
    val songs: List<YouTubeSearchResult>,
    val nextContinuation: String? = null
)

@Immutable
data class YouTubePlaylistResult(
    val title: String,
    val uploader: String,
    val bannerUrl: String?,
    val tracks: List<YouTubeSearchResult>
)

fun Song.playlistOrderKey(): String =
    sourceUrl?.takeIf { it.isNotBlank() }?.let { "u:$it" } ?: "id:$id"

@Immutable
data class Playlist(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val songs: List<Song> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val sourceUrl: String? = null,
    val lastSyncedAt: Long? = null,
    val isDownloadedOffline: Boolean = false,
    val dismissedVideoIds: Set<String> = emptySet(),
    val isPinned: Boolean = false,
    val customArtworkPath: String? = null,
    val customOrderKeys: List<String> = emptyList(),
    val songAddedAtMs: Map<String, Long> = emptyMap()
)

@Immutable
data class SavedAlbum(
    val url: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val trackCountText: String = "",
    val source: MusicSource,
    val isPinned: Boolean = false,
    val savedAtMs: Long = System.currentTimeMillis()
) {
    fun toYouTubeAlbumResult(): YouTubeAlbumResult = YouTubeAlbumResult(
        title = title,
        artist = artist,
        url = url,
        thumbnailUrl = thumbnailUrl,
        trackCountText = trackCountText
    )
}

enum class PlaylistSortMode(val label: String) {
    CUSTOM("Personalizado"),
    RECENT("Reciente"),
    TITLE_ASC("A-Z"),
    TITLE_DESC("Z-A"),
    ARTIST("Artista"),
    REVERSE("Invertir")
}

@Immutable
data class YouTubeHomeFeed(
    val generatedAtMs: Long,
    val quickPicks: List<YouTubeSearchResult> = emptyList(),
    val becauseArtistName: String? = null,
    val becauseArtistSongs: List<YouTubeSearchResult> = emptyList(),
    val relatedArtists: List<YouTubeArtistResult> = emptyList(),
    val moreForYou: List<YouTubeSearchResult> = emptyList()
) {
    val isEmpty: Boolean
        get() = quickPicks.isEmpty() &&
            becauseArtistSongs.isEmpty() &&
            relatedArtists.isEmpty() &&
            moreForYou.isEmpty()
}

@Immutable
data class PlaylistDownloadState(
    val activePlaylistId: String? = null,
    val activePlaylistName: String = "",
    val queuedPlaylistIds: Set<String> = emptySet(),
    val currentTrackTitle: String = "",
    val completedTracks: Int = 0,
    val totalTracks: Int = 0,
    val currentTrackProgress: Float = 0f,
    val failedTracks: Int = 0,
    val offlineVersion: Int = 0
)

@Immutable
data class WaveformData(
    val songId: Long,
    val bars: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WaveformData) return false
        return songId == other.songId && bars === other.bars
    }

    override fun hashCode(): Int = 31 * songId.hashCode() + System.identityHashCode(bars)
}
