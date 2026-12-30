package com.example.musiczui.viewmodel.controllers

import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeSearchResult

internal data class DiscoverySearchSnapshot(
    val query: String,
    val artist: YouTubeArtistResult?,
    val results: List<YouTubeSearchResult>
)

internal fun resolveSongSource(song: Song): MusicSource = when {
    NetworkClient.isSoundCloudUrl(song.sourceUrl) -> MusicSource.SOUNDCLOUD
    !song.sourceUrl.isNullOrBlank() -> MusicSource.YOUTUBE
    else -> MusicSource.LOCAL
}

internal fun recordAffinityForSong(
    settingsDataStore: SettingsDataStore,
    song: Song,
    deltaScore: Double,
    isPlay: Boolean = false,
    isSkip: Boolean = false
) {
    if (NetworkClient.isSoundCloudUrl(song.sourceUrl)) {
        settingsDataStore.recordSoundCloudAffinitySignal(
            artistRaw = song.artist,
            trackUrl = song.sourceUrl,
            trackTitle = song.title,
            deltaScore = deltaScore,
            isPlay = isPlay,
            isSkip = isSkip
        )
    } else {
        settingsDataStore.recordAffinitySignal(
            artistRaw = song.artist,
            videoId = YouTubeHelper.extractVideoId(song.sourceUrl),
            trackTitle = song.title,
            deltaScore = deltaScore,
            isPlay = isPlay,
            isSkip = isSkip
        )
    }
}

internal fun extractCleanSeedArtist(raw: String): String? {
    val cleaned = raw
        .replace(Regex("(?i)\\s*-\\s*topic$"), "")
        .replace(Regex("(?i)\\s*vevo$"), "")
        .split(Regex("""\s*(?:,|&|\by\b|\band\b|\bfeat\.?\b|\bft\.?\b)\s*"""))
        .firstOrNull()
        ?.trim()
        .orEmpty()
    if (cleaned.length < 2) return null
    val lower = cleaned.lowercase()
    if (lower in setOf("varios", "desconocido", "unknown", "artista", "youtube music", "youtube", "audio de youtube")) {
        return null
    }
    return cleaned
}
