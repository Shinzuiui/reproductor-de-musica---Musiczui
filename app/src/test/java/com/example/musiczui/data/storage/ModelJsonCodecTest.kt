package com.example.musiczui.data.storage

import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.data.DspSettings
import com.example.musiczui.data.RouteDspProfile
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelJsonCodecTest {

    @Test
    fun optNullableStringHandlesNullBlankAndValues() {
        val obj = JSONObject()
            .put("nullField", JSONObject.NULL)
            .put("blankField", "   ")
            .put("emptyField", "")
            .put("validField", "https://example.com")

        assertNull(obj.optNullableString("missing"))
        assertNull(obj.optNullableString("nullField"))
        assertNull(obj.optNullableString("blankField"))
        assertNull(obj.optNullableString("emptyField"))
        assertEquals("https://example.com", obj.optNullableString("validField"))
    }

    @Test
    fun songWireRoundTripCleansTopicAndPreservesNullables() {
        val wire = SongWireData(
            id = 42L,
            title = "Midnight",
            artist = "Synth Artist - Topic",
            uriString = "https://example.com/audio.mp3",
            albumArtUriString = null,
            sourceUrl = "https://youtube.com/watch?v=abc"
        )
        val json = ModelJsonCodec.songWireToJson(wire)
        val decoded = ModelJsonCodec.jsonToSongWire(json)

        assertEquals(42L, decoded.id)
        assertEquals("Midnight", decoded.title)
        assertEquals("Synth Artist", decoded.artist)
        assertEquals("https://example.com/audio.mp3", decoded.uriString)
        assertNull(decoded.albumArtUriString)
        assertEquals("https://youtube.com/watch?v=abc", decoded.sourceUrl)
    }

    @Test
    fun youTubeResultsRoundTripAndHandleBlankInput() {
        assertTrue(ModelJsonCodec.parseYouTubeResultsJson("").isEmpty())
        assertTrue(ModelJsonCodec.parseYouTubeResultsJson("not-json").isEmpty())

        val items = listOf(
            YouTubeSearchResult(
                title = "Track One",
                uploader = "Band - Topic",
                url = "https://music.youtube.com/watch?v=1",
                thumbnailUrl = "https://img.example/1.jpg",
                durationText = "03:20"
            ),
            YouTubeSearchResult(
                title = "Track Two",
                uploader = "Solo",
                url = "https://music.youtube.com/watch?v=2",
                thumbnailUrl = null,
                durationText = ""
            )
        )
        val raw = ModelJsonCodec.youTubeResultsToJsonArray(items).toString()
        val parsed = ModelJsonCodec.parseYouTubeResultsJson(raw)

        assertEquals(2, parsed.size)
        assertEquals("Band", parsed[0].uploader)
        assertEquals("https://img.example/1.jpg", parsed[0].thumbnailUrl)
        assertEquals("03:20", parsed[0].durationText)
        assertNull(parsed[1].thumbnailUrl)
    }

    @Test
    fun artistSerializationValidatesRequiredFields() {
        val artist = YouTubeArtistResult("Artist Name", "https://example.com/a", "https://img/a.jpg")
        val raw = ModelJsonCodec.artistToJson(artist).toString()
        assertEquals(artist, ModelJsonCodec.parseArtistJson(raw))
        assertNull(ModelJsonCodec.parseArtistJson("""{"name":"","url":"https://x"}"""))
        assertNull(ModelJsonCodec.parseArtistJson("""{"name":"OnlyName","url":""}"""))
        assertNull(ModelJsonCodec.parseArtistJson("invalid"))
    }

    @Test
    fun homeFeedRoundTripAndReturnsNullWhenEmpty() {
        val emptyFeed = YouTubeHomeFeed(generatedAtMs = 100L)
        assertNull(ModelJsonCodec.parseHomeFeedJson(ModelJsonCodec.homeFeedToJson(emptyFeed).toString()))

        val feed = YouTubeHomeFeed(
            generatedAtMs = 12345L,
            quickPicks = listOf(
                YouTubeSearchResult("Pick", "Creator - Topic", "https://yt/1", null, "02:10")
            ),
            becauseArtistName = "Seed Artist",
            relatedArtists = listOf(
                YouTubeArtistResult("Rel Artist", "https://yt/artist", null)
            )
        )
        val raw = ModelJsonCodec.homeFeedToJson(feed).toString()
        val decoded = ModelJsonCodec.parseHomeFeedJson(raw)
        assertNotNull(decoded)
        assertEquals(12345L, decoded!!.generatedAtMs)
        assertEquals("Creator", decoded.quickPicks.first().uploader)
        assertEquals("Seed Artist", decoded.becauseArtistName)
        assertEquals(1, decoded.relatedArtists.size)
    }

    @Test
    fun playbackOriginRoundTripAndRejectsInvalidKind() {
        val origin = PlaybackOrigin(
            kind = PlaybackOriginKind.YOUTUBE_ALBUM,
            label = "Greatest Hits",
            playlistId = "pl_1",
            artist = YouTubeArtistResult("Artist", "https://yt/a", null),
            album = YouTubeAlbumResult("Greatest Hits", "Artist", "https://yt/al", "https://img", "10 songs")
        )
        val raw = ModelJsonCodec.playbackOriginToJson(origin).toString()
        assertEquals(origin, ModelJsonCodec.parsePlaybackOriginJson(raw))

        assertNull(ModelJsonCodec.parsePlaybackOriginJson("""{"kind":"UNKNOWN_KIND","label":"X"}"""))
        assertNull(ModelJsonCodec.parsePlaybackOriginJson("""{"kind":"LOCAL_LIBRARY","label":""}"""))
    }

    @Test
    fun savedAlbumsRoundTripWithFallbackSource() {
        val albums = listOf(
            SavedAlbum("https://sc/al", "EP 1", "SC Artist", "https://img", "EP • 4", MusicSource.SOUNDCLOUD, true, 500L)
        )
        val raw = ModelJsonCodec.savedAlbumsToJsonArray(albums).toString()
        assertEquals(albums, ModelJsonCodec.parseSavedAlbumsJson(raw))

        val fallbackRaw = """[{"url":"https://x","title":"T","source":"INVALID_SOURCE"}]"""
        val parsedFallback = ModelJsonCodec.parseSavedAlbumsJson(fallbackRaw)
        assertEquals(1, parsedFallback.size)
        assertEquals(MusicSource.YOUTUBE, parsedFallback[0].source)
    }

    @Test
    fun dspSettingsClampsOutOfRangeValuesAndUsesDefaults() {
        val defaults = ModelJsonCodec.parseDspSettingsJson(JSONObject())
        assertEquals(1.0f, defaults.speed, 0.0001f)
        assertTrue(defaults.normalizationEnabled)

        val extreme = DspSettings(
            speed = 5.0f,
            pitchSemiTones = -99f,
            reverbWet = 3.0f,
            isVinylLinked = true,
            isFormantPreserved = true,
            transientMode = 99,
            reverbRoomSize = 0.01f,
            reverbLowCutHz = 5f,
            reverbHighCutHz = 40000f,
            reverbPreDelayMs = -10f,
            spatialMode = 12,
            spatialIntensity = -1f,
            normalizationEnabled = false
        )
        val clamped = ModelJsonCodec.parseDspSettingsJson(ModelJsonCodec.dspSettingsToJson(extreme))
        assertEquals(2.0f, clamped.speed, 0.0001f)
        assertEquals(-12f, clamped.pitchSemiTones, 0.0001f)
        assertEquals(1f, clamped.reverbWet, 0.0001f)
        assertEquals(2, clamped.transientMode)
        assertEquals(0.15f, clamped.reverbRoomSize, 0.0001f)
        assertEquals(20f, clamped.reverbLowCutHz, 0.0001f)
        assertEquals(16000f, clamped.reverbHighCutHz, 0.0001f)
        assertEquals(0f, clamped.reverbPreDelayMs, 0.0001f)
        assertEquals(4, clamped.spatialMode)
        assertEquals(0f, clamped.spatialIntensity, 0.0001f)
        assertFalse(clamped.normalizationEnabled)
    }

    @Test
    fun routeProfileAndCustomPresetsRoundTripAndCapAt16() {
        val profile = RouteDspProfile(
            dsp = DspSettings(speed = 1.25f, pitchSemiTones = 2f),
            preAmpGainDb = 25f,
            eqEnabled = true,
            eqBands = listOf(100, -200, 300),
            bassBoost = 2.0f
        )
        val parsedProfile = ModelJsonCodec.parseRouteProfileJson(ModelJsonCodec.routeProfileToJson(profile).toString())
        assertNotNull(parsedProfile)
        assertEquals(10f, parsedProfile!!.preAmpGainDb, 0.0001f)
        assertEquals(1f, parsedProfile.bassBoost, 0.0001f)
        assertEquals(listOf(100, -200, 300), parsedProfile.eqBands)
        assertTrue(parsedProfile.eqEnabled)

        val presets = (1..20).map { i ->
            CustomDspPreset(id = "id_$i", name = "Preset $i", dsp = DspSettings(), preAmpGainDb = -15f)
        }
        val encoded = ModelJsonCodec.customDspPresetsToJsonArray(presets).toString()
        val parsedPresets = ModelJsonCodec.parseCustomDspPresetsJson(encoded)
        assertEquals(16, parsedPresets.size)
        assertEquals(-10f, parsedPresets.first().preAmpGainDb, 0.0001f)
        assertEquals("id_16", parsedPresets.last().id)

        val skippedInvalid = ModelJsonCodec.parseCustomDspPresetsJson(
            """[{"id":"","name":"NoId","dsp":{}},{"id":"ok","name":"","dsp":{}}]"""
        )
        assertTrue(skippedInvalid.isEmpty())
    }
}
