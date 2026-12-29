package com.example.musiczui.soundcloud

import com.example.musiczui.model.YouTubeSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundCloudRankingTest {

    @Test
    fun normalizeAndTokenizeApplyDiacriticsAndSynonyms() {
        assertEquals("cancion 4 u", SoundCloudRanking.normalizeSearchText("Canción 4 U!!"))
        val tokens = SoundCloudRanking.tokenizeForMatch(SoundCloudRanking.normalizeSearchText("2 u n ur"))
        assertEquals(setOf("to", "you", "and", "your"), tokens)
    }

    @Test
    fun buildDedupTitleKeyStripsNoiseAndPreservesVersionTags() {
        assertEquals(
            "midnight",
            SoundCloudRanking.buildDedupTitleKey("Artist - Midnight (Official Audio)", "Artist")
        )
        assertEquals(
            "midnight slowed reverb",
            SoundCloudRanking.buildDedupTitleKey("Midnight (Slowed + Reverb)", "Other")
        )
    }

    @Test
    fun scoreArtistPrefersVerifiedExactMatchOverSpamFanAccount() {
        val official = ArtistCandidateInput(
            id = 1L,
            username = "Bladee",
            permalink = "bladee",
            isVerified = true,
            followersCount = 200_000L,
            trackCount = 120L
        )
        val fan = ArtistCandidateInput(
            id = 2L,
            username = "Bladee Nightcore Archive",
            permalink = "bladee-nightcore",
            isVerified = false,
            followersCount = 500L,
            trackCount = 20L
        )
        assertTrue(SoundCloudRanking.scoreArtist(official, "bladee") > SoundCloudRanking.scoreArtist(fan, "bladee"))
        assertEquals(-10_000.0, SoundCloudRanking.scoreArtist(official.copy(id = 0L), "bladee"), 0.001)
    }

    @Test
    fun scoreTrackPenalizesUnrequestedEditsAndShortSnippets() {
        val qNorm = SoundCloudRanking.normalizeSearchText("be nice 2 me")
        val qTokens = SoundCloudRanking.tokenizeForMatch(qNorm)
        val original = TrackCandidateInput(
            title = "Be Nice 2 Me",
            artistUsername = "Bladee",
            isArtistVerified = true,
            artistFollowersCount = 200_000L,
            playbackCount = 1_000_000L,
            likesCount = 50_000L,
            durationMs = 130_000L
        )
        val slowed = original.copy(
            title = "Be Nice 2 Me (Slowed + Reverb)",
            isArtistVerified = false,
            playbackCount = 10_000L,
            likesCount = 200L
        )
        val snippet = original.copy(durationMs = 25_000L)

        val originalScore = SoundCloudRanking.scoreTrack(original, qNorm, qTokens, false)
        assertTrue(originalScore > SoundCloudRanking.scoreTrack(slowed, qNorm, qTokens, false))
        assertTrue(originalScore > SoundCloudRanking.scoreTrack(snippet, qNorm, qTokens, false))
    }

    @Test
    fun releaseSortPriorityOrdersAlbumEpSinglePlaylistAndPenalizesEmpty() {
        val album = SoundCloudRanking.releaseSortPriority(isAlbum = true, setType = "album", trackCount = 10)
        val ep = SoundCloudRanking.releaseSortPriority(isAlbum = false, setType = "ep", trackCount = 5)
        val single = SoundCloudRanking.releaseSortPriority(isAlbum = false, setType = "single", trackCount = 1)
        val playlist = SoundCloudRanking.releaseSortPriority(isAlbum = false, setType = "", trackCount = 20)
        val emptyAlbum = SoundCloudRanking.releaseSortPriority(isAlbum = true, setType = "album", trackCount = 0)

        assertTrue(album < ep)
        assertTrue(ep < single)
        assertTrue(single < playlist)
        assertTrue(playlist < emptyAlbum)
    }

    @Test
    fun deduplicateTrackResultsRemovesSameUrlAndNearDuplicateDuration() {
        val candidates = listOf(
            Triple(YouTubeSearchResult("Song A", "Art", "url1", null, "03:00"), "song a", 180_000L),
            Triple(YouTubeSearchResult("Song A Dup Url", "Art", "url1", null, "03:00"), "song a", 180_000L),
            Triple(YouTubeSearchResult("Song A Reupload", "Other", "url2", null, "03:02"), "song a", 182_000L),
            Triple(YouTubeSearchResult("Song A Extended", "Art", "url3", null, "04:00"), "song a", 240_000L),
            Triple(YouTubeSearchResult("Song B", "Art", "url4", null, "02:30"), "song b", 150_000L)
        )
        val deduped = SoundCloudRanking.deduplicateTrackResults(candidates, maxItems = 10)
        assertEquals(listOf("url1", "url3", "url4"), deduped.map { it.url })
        assertEquals(2, SoundCloudRanking.deduplicateTrackResults(candidates, maxItems = 2).size)
    }
}
