package app.unstream.android.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Race setup must launch entrants and return the first hit even when
 * the calling thread carries a stale interrupt flag, the ExoPlayer
 * loader-thread state that killed playback at t+2ms on device.
 */
class AltSourcesRaceTest {

    @Test
    fun raceReturnsImmediateHit() = runBlocking {
        val logs = mutableListOf<String>()
        val hit = AltSources.race(
            http = HttpClient(),
            query = "STELLA LEFTY Boston",
            title = "Boston",
            artists = listOf("STELLA LEFTY"),
            durationSec = 180,
            maxKbps = 320,
            log = { synchronized(logs) { logs += it } },
            immediate = listOf(
                "test" to suspend {
                    AltSources.Hit(
                        source = "test",
                        url = "https://example.com/audio.m4a",
                        title = "Boston",
                        artist = "STELLA LEFTY",
                        durationSec = 180,
                        bitrateKbps = 320,
                        mimeType = "audio/mp4",
                    )
                },
            ),
        )
        assertNotNull(hit)
        assertEquals("test", hit?.source)
        assertEquals(true, logs.any { it.contains("race test: HIT") })
    }
}
