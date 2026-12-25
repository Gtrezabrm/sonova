package app.unstream.android.data

import app.unstream.android.core.Source
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioTest {

    @Test
    fun parsesStationAndBuildsTrack() {
        val obj = org.json.JSONObject(
            """
            {
              "stationuuid": "abc-123",
              "name": "  Radio   Paradise ",
              "url": "http://example.org/fallback",
              "url_resolved": "https://stream.radioparadise.com/aac-320",
              "favicon": "https://img/fav.png",
              "tags": "ambient, chillout, 80s, , very-long-tag-that-is-ignored-here",
              "country": "United States",
              "countrycode": "us",
              "language": "english",
              "codec": "aac",
              "bitrate": "320",
              "homepage": "https://radioparadise.com",
              "lastcheckok": 1,
              "hls": 0,
              "votes": 15
            }
            """.trimIndent(),
        )
        val station = parseStation(obj)
        assertNotNull(station)
        station!!
        assertEquals("abc-123", station.id)
        assertEquals("Radio Paradise", station.name)
        assertEquals("https://stream.radioparadise.com/aac-320", station.streamUrl)
        assertEquals("US", station.countryCode)
        assertEquals("AAC", station.codec)
        assertEquals(320, station.bitrateKbps)
        assertEquals(listOf("ambient", "chillout", "80s"), station.tags)
        assertEquals("ambient · chillout", station.genreLine)

        val track = station.toTrack()
        assertEquals("radio:abc-123", track.id)
        assertEquals("Radio Paradise", track.title)
        assertEquals(Source.RADIO, track.source)
        assertEquals(station.streamUrl, track.sourceUrl)
        assertNull(track.durationSec)
        assertTrue(track.isRadio)
    }

    @Test
    fun stationWithoutUuidFallsBackToUrlHash() {
        val station = parseStation(
            org.json.JSONObject("""{"name":"X","url":"https://a.example/stream"}"""),
        )
        assertNotNull(station)
        assertEquals("https://a.example/stream".hashCode().toString(), station!!.id)
        assertEquals("https://a.example/stream", station.streamUrl)
    }

    @Test
    fun rejectsBrokenPlaylistAndHlsStations() {
        assertNull(parseStation(org.json.JSONObject("""{"name":"","url":"https://a/x"}""")))
        assertNull(parseStation(org.json.JSONObject("""{"name":"No URL"}""")))
        assertNull(parseStation(org.json.JSONObject("""{"name":"List","url":"https://a/x.m3u8"}""")))
        assertNull(parseStation(org.json.JSONObject("""{"name":"Dead","url":"https://a/x","lastcheckok":0}""")))
        assertNull(parseStation(org.json.JSONObject("""{"name":"Hls","url":"https://a/x","hls":1}""")))
        assertNull(parseStation(org.json.JSONObject("""{"name":"Ftp","url":"ftp://a/x"}""")))
    }

    @Test
    fun resolvesFallbackToUrlAndDeduplicatesByStream() {
        val array = JSONArray(
            """
            [
              {"stationuuid":"1","name":"One","url":"https://a/1.m3u"},
              {"stationuuid":"2","name":"Two","url":"https://a/2"},
              {"stationuuid":"3","name":"Two Copy","url":"https://a/2"},
              {"stationuuid":"4","name":"","url":"https://a/4"},
              null,
              {"stationuuid":"5","name":"Http","url":"http://a/5","favicon":"http://a/f.png"}
            ]
            """.trimIndent(),
        )
        val stations = parseStations(array)
        assertEquals(listOf("Two", "Http"), stations.map { it.name })
        assertNull(stations.last().faviconUrl?.takeIf { it.startsWith("https://") })
    }

    @Test
    fun directStreamUrlFilter() {
        assertTrue(isDirectStreamUrl("https://host/stream"))
        assertTrue(isDirectStreamUrl("http://host:8000/live?token=1"))
        assertFalse(isDirectStreamUrl("https://host/list.m3u"))
        assertFalse(isDirectStreamUrl("https://host/list.M3U8?x=1"))
        assertFalse(isDirectStreamUrl("https://host/file.pls"))
        assertFalse(isDirectStreamUrl("https://host/file.xspf"))
        assertFalse(isDirectStreamUrl("https://host/file.asx"))
        assertFalse(isDirectStreamUrl("ftp://host/stream"))
        assertFalse(isDirectStreamUrl(null))
        assertFalse(isDirectStreamUrl("  "))
    }

    @Test
    fun extractsStreamTitleFromIcyBlock() {
        val block = "StreamTitle='Daft Punk - One More Time';StreamUrl='';"
            .padEnd(80, '\u0000')
        assertEquals("Daft Punk - One More Time", parseStreamTitle(block))
        assertEquals(
            "Artist - Title",
            parseStreamTitle("StreamTitle='Artist - Title';"),
        )
        assertEquals(
            "Tight Spaced",
            parseStreamTitle("StreamTitle='Tight\u0000\u0000 Spaced';"),
        )
        assertNull(parseStreamTitle(""))
        assertNull(parseStreamTitle("StreamUrl='x';"))
        assertNull(parseStreamTitle("StreamTitle='   ';"))
    }

    @Test
    fun splitsIcyTitleOnCommonSeparators() {
        assertEquals(IcyTrack("Daft Punk", "One More Time"), splitIcyTitle("Daft Punk - One More Time"))
        assertEquals(IcyTrack("Artist", "Title"), splitIcyTitle("Artist – Title"))
        assertEquals(IcyTrack("Artist", "Title"), splitIcyTitle("Artist — Title"))
        assertEquals(IcyTrack("Artist", "Title"), splitIcyTitle("Artist | Title"))
        assertEquals(IcyTrack("Artist", "Title"), splitIcyTitle("Artist ~ Title"))
        assertEquals(IcyTrack(null, "Just A Title"), splitIcyTitle("Just A Title"))
        assertEquals(IcyTrack("A", "B - C"), splitIcyTitle("A - B - C"))
        assertNull(splitIcyTitle("   "))
        assertNull(splitIcyTitle(null))
    }
}
