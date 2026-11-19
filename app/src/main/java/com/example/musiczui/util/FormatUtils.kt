package com.example.musiczui.util

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.Song

fun Song.toMediaItem(): MediaItem {
    val cacheKey = YouTubeHelper.buildCacheKey(sourceUrl)
    val extras = Bundle().apply {
        sourceUrl?.let { putString("sourceUrl", it) }
        cacheKey?.let { putString("cacheKey", it) }
    }

    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setArtworkUri(albumArtUri)
        .setExtras(extras)
        .build()

    val requestMetadata = MediaItem.RequestMetadata.Builder()
        .setMediaUri(uri)
        .build()

    val builder = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setTag(sourceUrl)
        .setRequestMetadata(requestMetadata)
        .setMediaMetadata(metadata)

    if (cacheKey != null) {
        builder.setCustomCacheKey(cacheKey)
    }

    return builder.build()
}

fun formatTimeMs(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d", minutes, seconds)
}