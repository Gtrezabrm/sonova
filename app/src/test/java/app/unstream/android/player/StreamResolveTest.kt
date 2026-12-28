package app.unstream.android.player

import app.unstream.android.core.Source
import app.unstream.android.core.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamResolveTest {

    private fun track(sourceUrl: String?) = Track(
        id = "t1",
        title = "push go",
        artists = listOf("Poppy"),
        source = Source.DEEZER,
        sourceUrl = sourceUrl,
    )

    @Test
    fun catalogPagesAreNotYtDlpInputs() {
        assertFalse(StreamResolver.isYtDlpPage("https://www.deezer.com/track/123"))
        assertFalse(StreamResolver.isYtDlpPage("https://music.apple.com/us/song/x/1"))
        assertFalse(StreamResolver.isYtDlpPage("https://open.spotify.com/track/abc"))
        assertEquals(
            "ytsearch8:Poppy push go",
            StreamResolver.inputFor(track("https://www.deezer.com/track/123")),
        )
    }

    @Test
    fun youtubeAndSoundCloudPagesPassThrough() {
        assertTrue(StreamResolver.isYtDlpPage("https://www.youtube.com/watch?v=abc"))
        assertTrue(StreamResolver.isYtDlpPage("https://youtu.be/abc"))
        assertTrue(StreamResolver.isYtDlpPage("https://soundcloud.com/artist/track"))
        assertEquals(
            "https://www.youtube.com/watch?v=abc",
            StreamResolver.inputFor(track("https://www.youtube.com/watch?v=abc")),
        )
    }

    @Test
    fun craftedPageUrlsAreRejected() {
        assertFalse(StreamResolver.isYtDlpPage("--config-location youtube.com/"))
        assertFalse(StreamResolver.isYtDlpPage("https://evil.example/?next=youtube.com/watch"))
        assertFalse(StreamResolver.isYtDlpPage("http://www.youtube.com/watch?v=abc"))
        assertEquals(
            "ytsearch8:Poppy push go",
            StreamResolver.inputFor(track("https://evil.example/?next=youtube.com/watch")),
        )
    }

    @Test
    fun directStreamHostsAreCheckedNotSubstrings() {
        assertTrue(StreamResolver.isDirectPlayable("https://rr1.googlevideo.com/videoplayback?id=1"))
        assertTrue(StreamResolver.isDirectPlayable("https://cdn.example/song.mp3?token=1"))
        assertTrue(StreamResolver.isDirectPlayable("content://media/external/audio/media/1"))
        assertFalse(StreamResolver.isDirectPlayable("https://evil.example/googlevideo.com/videoplayback"))
        assertFalse(StreamResolver.isDirectPlayable("https://evil.example/?u=googlevideo.com"))
        assertFalse(StreamResolver.isDirectPlayable("javascript:alert(1)"))
    }

    @Test
    fun extractStreamUrlPicksFirstHttpLine() {
        val out = "WARNING: noise\nhttps://rr1.googlevideo.com/videoplayback?expire=1\nhttps://other"
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?expire=1",
            StreamResolver.extractStreamUrl(out),
        )
        assertNull(StreamResolver.extractStreamUrl("no urls here"))
        assertNull(StreamResolver.extractStreamUrl(null))
    }

    @Test
    fun pickTranscodingPrefersProgressive() {
        val options = listOf(
            Triple("https://api.soundcloud.com/hls", "hls", "audio/mpegurl"),
            Triple("https://api.soundcloud.com/prog", "progressive", "audio/mpeg"),
        )
        assertEquals(
            "https://api.soundcloud.com/prog",
            app.unstream.android.data.pickTranscoding(options),
        )
        assertNull(app.unstream.android.data.pickTranscoding(emptyList()))
    }

    @Test
    fun pickTranscodingSkipsDrmAndAllowsPlainHls() {
        val drmOnly = listOf(
            Triple("https://api.soundcloud.com/drm1", "cbc-encrypted-hls", "audio/mp4"),
            Triple("https://api.soundcloud.com/drm2", "ctr-encrypted-hls", "audio/mpegurl"),
        )
        assertNull(app.unstream.android.data.pickTranscoding(drmOnly))
        val withHls = drmOnly + Triple(
            "https://api.soundcloud.com/plain", "hls", "audio/mpegurl",
        )
        assertEquals(
            "https://api.soundcloud.com/plain",
            app.unstream.android.data.pickTranscoding(withHls),
        )
    }

    @Test
    fun cleanYtErrorKeepsSpecificReason() {
        val raw = "WARNING: x\nERROR: [youtube] abc: Requested format is not available"
        assertEquals(
            "[youtube] abc: Requested format is not available",
            StreamResolver.cleanYtError(raw),
        )
        assertEquals("stream resolve failed", StreamResolver.cleanYtError(""))
    }
}
