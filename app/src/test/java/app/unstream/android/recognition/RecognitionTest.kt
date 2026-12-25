package app.unstream.android.recognition

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionTest {

    private fun tone(freqHz: Double, seconds: Double, rate: Int = 16_000, amp: Double = 12_000.0): ShortArray {
        val count = (seconds * rate).toInt()
        return ShortArray(count) { i -> (amp * sin(2 * PI * freqHz * i / rate)).toInt().toShort() }
    }

    private fun mix(vararg waves: ShortArray): ShortArray {
        val size = waves.minOf { it.size }
        return ShortArray(size) { i ->
            waves.sumOf { it[i].toInt() }.coerceIn(-32768, 32767).toShort()
        }
    }

    /**
     * Music-like test clip: a melodic sequence of overlapping tones plus
     * broadband transients. The peak picker deliberately ignores steady
     * pure tones (their spectra never beat the temporal neighbourhood),
     * so peaks appear on note changes and attacks like real music.
     */
    private fun musicalClip(seconds: Double = 4.0): ShortArray {
        val rate = 16_000
        val count = (seconds * rate).toInt()
        val notes = doubleArrayOf(440.0, 660.0, 880.0, 1320.0, 1760.0, 2640.0)
        val out = ShortArray(count)
        var noise = 0x12345678
        for (i in 0 until count) {
            val t = i.toDouble() / rate
            val noteIdx = (i / 2756) % notes.size // 5.8 notes per second
            val within = (i % 2756).toDouble() / 2756.0
            val env = Math.exp(-4.0 * within) * 0.8 + 0.1
            var v = 6000.0
            for (k in 0 until 3) {
                v += 4200.0 * env * sin(2 * PI * notes[(noteIdx + k) % notes.size] * t + k)
            }
            // Deterministic hiss for broadband transients.
            noise = noise * 1664525 + 1013904223
            v += ((noise ushr 16) and 0x7fff) / 32767.0 * 5000.0 * env
            out[i] = v.toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    @Test
    fun signatureHasShazamHeaderAndValidCrc() {
        val sig = ShazamSignatureGenerator.fromPcm16(musicalClip())

        assertTrue("expected peaks, got ${sig.peakCount}", sig.peakCount > 2)
        assertTrue(sig.uri.startsWith("data:audio/vnd.shazam.sig;base64,"))
        assertTrue(sig.sampleMs in 3_500..4_100)

        val bytes = Base64.getDecoder().decode(sig.uri.substringAfter(","))
        assertTrue(bytes.contentEquals(sig.bytes))
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        // Outer container: 0xCAFE2580 magic, CRC at bytes 4..7, size at 8..11.
        assertEquals(0xcafe2580.toInt(), buf.getInt(0))
        assertEquals(0x94119c00.toInt(), buf.getInt(12))
        val crc = CRC32().apply { update(bytes, 8, bytes.size - 8) }.value.toInt()
        assertEquals(crc, buf.getInt(4))
        // Band chunk markers for at least one of the four bands.
        val markers = (0..3).map { 0x60030040 + it }
        assertTrue(markers.any { m ->
            (0 until bytes.size - 4).any { i -> buf.getInt(i) == m }
        })
    }

    @Test
    fun silenceProducesNoPeaks() {
        val pcm = ShortArray(16_000 * 2)
        val sig = ShazamSignatureGenerator.fromPcm16(pcm)
        assertEquals(0, sig.peakCount)
        assertTrue(sig.bytes.size >= 48)
    }

    @Test
    fun shortClipHasNoPeaksYet() {
        val sig = ShazamSignatureGenerator.fromPcm16(tone(880.0, 0.25))
        assertEquals(0, sig.peakCount)
        assertTrue(sig.sampleMs in 200..260)
    }

    @Test
    fun i16OverloadMatchesShorts() {
        val pcm = tone(1000.0, 1.0)
        val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            .apply { pcm.forEach { putShort(it) } }.array()
        val a = ShazamSignatureGenerator.fromPcm16(pcm)
        val b = ShazamSignatureGenerator.fromI16(bytes)
        assertEquals(a.peakCount, b.peakCount)
        assertEquals(a.uri, b.uri)
        assertEquals(a.sampleMs, b.sampleMs)
    }

    @Test
    fun resampleHalvesLengthFrom48kTo16k() {
        val input = ByteBuffer.allocate(48_000 * 2).order(ByteOrder.LITTLE_ENDIAN)
            .apply { repeat(48_000) { putShort(1000) } }.array()
        val out = AudioPcm.resamplePcm16(input, 48_000, 16_000)
        assertEquals(16_000 * 2, out.size)
        assertTrue(out.all { it == out[0] || it == out[1] })
        val value = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).getShort(200)
        assertEquals(1000.toShort(), value)
    }

    @Test
    fun sameRateIsIdentity() {
        val input = byteArrayOf(1, 2, 3, 4, 5, 6)
        assertTrue(AudioPcm.resamplePcm16(input, 16_000, 16_000) === input)
    }

    @Test
    fun levelTracksLoudness() {
        val quiet = ShortArray(1600) { 100 }
        val loud = ShortArray(1600) { 30_000 }
        val q = AudioPcm.level(ByteBuffer.allocate(3200).order(ByteOrder.LITTLE_ENDIAN)
            .apply { quiet.forEach { putShort(it) } }.array())
        val l = AudioPcm.level(ByteBuffer.allocate(3200).order(ByteOrder.LITTLE_ENDIAN)
            .apply { loud.forEach { putShort(it) } }.array())
        assertTrue(q in 0f..1f)
        assertTrue(l in 0f..1f)
        assertTrue(l > q)
        assertEquals(0f, AudioPcm.level(ByteArray(0)))
    }

    private val sampleResponse = """
        {
          "matches": [],
          "track": {
            "title": "Blinding Lights",
            "subtitle": "The Weeknd",
            "url": "https://www.shazam.com/track/518686784/blinding-lights",
            "isrc": "USUG11904206",
            "images": {
              "coverart": "https://is1-ssl.mzstatic.com/image/thumb/a.jpg",
              "coverarthq": "https://is1-ssl.mzstatic.com/image/thumb/b.jpg"
            },
            "genres": { "primary": "Pop" },
            "sections": [
              {
                "type": "SONG",
                "metadata": [
                  { "title": "Album", "text": "After Hours" },
                  { "title": "Label", "text": "XO / Republic" },
                  { "title": "Released", "text": "2019-11-29" }
                ]
              },
              {
                "type": "LYRICS",
                "text": ["Yeah", "I been tryna call"]
              },
              {
                "type": "MATCH",
                "track": { "match": { "offset": 42 } }
              }
            ],
            "hub": {
              "options": [
                {
                  "providername": "Apple Music",
                  "type": "APPLEMUSIC",
                  "actions": [{ "uri": "https://music.apple.com/us/song/1" }]
                },
                {
                  "providername": "YouTube",
                  "type": "YOUTUBEVIDEO",
                  "actions": [{ "uri": "https://www.youtube.com/watch?v=abc" }]
                }
              ],
              "providers": [
                {
                  "caption": "Open in Spotify",
                  "actions": [{ "uri": "https://open.spotify.com/track/xyz" }]
                }
              ]
            }
          }
        }
    """.trimIndent()

    @Test
    fun parsesFullShazamResponse() {
        val match = parseShazamResponse(sampleResponse)
        assertNotNull(match)
        match!!
        assertEquals("Blinding Lights", match.title)
        assertEquals("The Weeknd", match.artist)
        assertEquals("After Hours", match.album)
        assertEquals("Pop", match.genre)
        assertEquals("2019-11-29", match.releaseDate)
        assertEquals("XO / Republic", match.label)
        assertEquals("USUG11904206", match.isrc)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/b.jpg", match.artwork)
        assertEquals("https://www.shazam.com/track/518686784/blinding-lights", match.shazamUrl)
        assertEquals("https://music.apple.com/us/song/1", match.appleMusicUrl)
        assertEquals("https://www.youtube.com/watch?v=abc", match.youtubeUrl)
        assertEquals("https://open.spotify.com/track/xyz", match.spotifyUrl)
        assertEquals("Yeah\nI been tryna call", match.lyrics)
        assertEquals(42, match.matchScore)
        assertEquals("The Weeknd Blinding Lights", match.query)
    }

    @Test
    fun minimalResponseToleratesMissingSections() {
        val match = parseShazamResponse("""{"track":{"title":"Song","subtitle":"Artist"}}""")
        assertNotNull(match)
        assertEquals("Song", match!!.title)
        assertEquals("Artist", match.artist)
        assertNull(match.album)
        assertNull(match.artwork)
        assertNull(match.shazamUrl)
        assertNull(match.lyrics)
    }

    @Test
    fun rejectsNoMatchAndGarbage() {
        assertNull(parseShazamResponse("{}"))
        assertNull(parseShazamResponse("""{"matches":[],"noresult":true}"""))
        assertNull(parseShazamResponse("""{"track":{"title":"  ","subtitle":"x"}}"""))
        assertNull(parseShazamResponse("not json"))
        assertNull(parseShazamResponse(""))
        assertFalse(parseShazamResponse(sampleResponse) == null)
    }

    @Test
    fun artworkFallsBackToCoverArtAndQueryTrims() {
        val match = RecognitionMatch(
            title = "Song", artist = "Artist",
            artworkUrl = "https://img/a.jpg", artworkHqUrl = " ",
        )
        assertEquals("https://img/a.jpg", match.artwork)
        assertEquals("Artist Song", match.query)
        assertEquals("Song", RecognitionMatch(title = "Song", artist = "").query)
    }
}
