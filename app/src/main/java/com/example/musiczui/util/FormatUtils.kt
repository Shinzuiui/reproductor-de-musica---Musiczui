package com.example.musiczui.util

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult

private val TOPIC_SUFFIX_REGEX = Regex("""\s*[-–—]\s*topic\s*$""", RegexOption.IGNORE_CASE)
private val INVALID_ARTIST_NAMES = setOf(
    "desconocido", "varios", "unknown", "artista", "youtube music", "youtube", "audio de youtube"
)

fun cleanArtistDisplayName(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return TOPIC_SUFFIX_REGEX.replace(raw.trim(), "").trim()
}

fun extractPrimaryArtistName(raw: String?): String? {
    val cleaned = cleanArtistDisplayName(raw)
        .replace(Regex("(?i)\\s*vevo$"), "")
        .split(Regex("""\s*(?:,|&|\by\b|\band\b|\bfeat\.?\b|\bft\.?\b)\s*"""))
        .firstOrNull()
        ?.trim()
        .orEmpty()
    if (cleaned.length < 2) return null
    if (cleaned.lowercase() in INVALID_ARTIST_NAMES) return null
    return cleaned
}

fun Song.toMediaItem(): MediaItem {
    val cacheKey = YouTubeHelper.buildCacheKey(sourceUrl)
    val extras = Bundle().apply {
        sourceUrl?.let { putString("sourceUrl", it) }
        cacheKey?.let { putString("cacheKey", it) }
    }

    val cleanArtist = cleanArtistDisplayName(artist).ifBlank { artist }
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(cleanArtist)
        .setArtworkUri(albumArtUri)
        .setExtras(extras)
        .build()

    val requestMetadata = MediaItem.RequestMetadata.Builder()
        .setMediaUri(uri)
        .build()

    val isSoundCloud = NetworkClient.isSoundCloudUrl(sourceUrl) ||
        NetworkClient.isSoundCloudUrl(uri.toString())
    val isSoundCloudHls = isSoundCloud && !uri.toString().contains(".mp3", ignoreCase = true)

    val builder = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setTag(sourceUrl)
        .setRequestMetadata(requestMetadata)
        .setMediaMetadata(metadata)

    if (isSoundCloudHls) {
        builder.setMimeType(MimeTypes.APPLICATION_M3U8)
    } else if (cacheKey != null) {
        builder.setCustomCacheKey(cacheKey)
    }

    return builder.build()
}

fun YouTubeSearchResult.toSong(): Song = Song(
    id = YouTubeHelper.buildStableSongId(url),
    title = title,
    artist = cleanArtistDisplayName(uploader).ifBlank { uploader },
    uri = Uri.parse(url),
    albumArtUri = thumbnailUrl?.let { Uri.parse(it) },
    sourceUrl = url
)

fun Song.isSameTrackAs(other: Song): Boolean {
    if (id == other.id) return true
    val k1 = YouTubeHelper.buildCacheKey(sourceUrl)
    val k2 = YouTubeHelper.buildCacheKey(other.sourceUrl)
    return k1 != null && k1 == k2
}

fun MediaItem.toSong(): Song {
    val extras = mediaMetadata.extras
    val sourceUrl = extras?.getString("sourceUrl")
    val resolvedUri = localConfiguration?.uri
        ?: requestMetadata.mediaUri
        ?: sourceUrl?.let { Uri.parse(it) }
        ?: Uri.EMPTY
    val resolvedId = mediaId.toLongOrNull()
        ?: YouTubeHelper.buildStableSongId(sourceUrl ?: resolvedUri.toString())

    return Song(
        id = resolvedId,
        title = mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() } ?: "Sin título",
        artist = cleanArtistDisplayName(mediaMetadata.artist?.toString()).ifBlank { "Desconocido" },
        uri = resolvedUri,
        albumArtUri = mediaMetadata.artworkUri,
        sourceUrl = sourceUrl
    )
}

fun formatDurationSec(durationSec: Long): String {
    if (durationSec <= 0L) return ""
    val hours = durationSec / 3600L
    val minutes = (durationSec % 3600L) / 60L
    val seconds = durationSec % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

fun formatTimeMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}