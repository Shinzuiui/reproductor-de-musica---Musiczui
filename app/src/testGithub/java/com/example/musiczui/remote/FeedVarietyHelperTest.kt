package com.example.musiczui.remote

import com.example.musiczui.model.YouTubeSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedVarietyHelperTest {

    @Test
    fun normalizeArtistTextStripsTopicVevoAndWhitespace() {
        assertEquals("daft punk", FeedVarietyHelper.normalizeArtistText("  Daft   Punk - Topic  "))
        assertEquals("rosalia", FeedVarietyHelper.normalizeArtistText("ROSALIA VEVO"))
        assertEquals("bad bunny", FeedVarietyHelper.normalizeArtistText("Bad Bunny — Topic"))
    }

    @Test
    fun matchesExcludedArtistUsesWordBoundaries() {
        assertTrue(FeedVarietyHelper.matchesExcludedArtist("Bad Bunny", "bad bunny"))
        assertTrue(FeedVarietyHelper.matchesExcludedArtist("Track (feat. Bad Bunny)", "bad bunny"))
        assertFalse(FeedVarietyHelper.matchesExcludedArtist("Sia", "s"))
        assertFalse(FeedVarietyHelper.matchesExcludedArtist("Artistia", "art"))
        assertFalse(FeedVarietyHelper.matchesExcludedArtist("   ", "artist"))
    }

    @Test
    fun primaryArtistKeyExtractsFirstCollaborator() {
        assertEquals("bad bunny", FeedVarietyHelper.primaryArtistKey("Bad Bunny, Jhayco"))
        assertEquals("daft punk", FeedVarietyHelper.primaryArtistKey("Daft Punk & Pharrell"))
        assertEquals("feid", FeedVarietyHelper.primaryArtistKey("Feid feat. Mora"))
        assertEquals("fred again", FeedVarietyHelper.primaryArtistKey("Fred again x Baby Keem"))
        assertEquals("rosalia", FeedVarietyHelper.primaryArtistKey("ROSALIA - Topic"))
    }

    @Test
    fun appendWithVarietyEnforcesCapsDeduplicationAndExclusions() {
        val source = listOf(
            YouTubeSearchResult("A1", "Alpha", "id_1", null, "03:00"),
            YouTubeSearchResult("A2", "Alpha", "id_2", null, "03:00"),
            YouTubeSearchResult("A3", "Alpha", "id_3", null, "03:00"),
            YouTubeSearchResult("B1", "Beta", "id_1", null, "03:00"), // dup key
            YouTubeSearchResult("E1", "Excluded Artist", "id_4", null, "03:00"),
            YouTubeSearchResult("Collab Excluded Artist", "Gamma", "id_5", null, "03:00"),
            YouTubeSearchResult("C1", "Delta", "id_6", null, "03:00"),
            YouTubeSearchResult("D1", "Epsilon", "id_7", null, "03:00")
        )
        val target = mutableListOf<YouTubeSearchResult>()
        val seen = mutableSetOf<String>()
        val counts = mutableMapOf<String, Int>()

        FeedVarietyHelper.appendWithVariety(
            source = source,
            target = target,
            seenKeys = seen,
            artistCounts = counts,
            maxTotal = 3,
            maxPerArtist = 2,
            excludedArtistNorm = "excluded artist"
        )

        assertEquals(listOf("id_1", "id_2", "id_6"), target.map { it.url })
        assertEquals(2, counts["alpha"])
        assertEquals(1, counts["delta"])
    }

    @Test
    fun interleavePoolsAlternatesRoundRobin() {
        val p1 = listOf(
            YouTubeSearchResult("1a", "A", "1a", null, ""),
            YouTubeSearchResult("1b", "A", "1b", null, "")
        )
        val p2 = listOf(
            YouTubeSearchResult("2a", "B", "2a", null, ""),
            YouTubeSearchResult("2b", "B", "2b", null, ""),
            YouTubeSearchResult("2c", "B", "2c", null, "")
        )
        assertEquals(
            listOf("1a", "2a", "1b", "2b", "2c"),
            FeedVarietyHelper.interleavePools(listOf(p1, p2)).map { it.url }
        )
        assertTrue(FeedVarietyHelper.interleavePools(emptyList()).isEmpty())
    }
}
