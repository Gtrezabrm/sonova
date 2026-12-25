package app.unstream.android.data

import app.unstream.android.core.SearchResults
import app.unstream.android.core.Source
import app.unstream.android.core.Track
import java.net.SocketException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Regression harness for the v1.0.2 search failure seen on a Redmi 9T:
 * Deezer answered in 872ms, Apple hung and died with Socket closed
 * after ten seconds, and the screen showed total failure with no
 * results. These tests simulate exactly that shape with scaled delays.
 */
class SearchOrchestratorTest {

    private fun item(source: Source, id: String, title: String) = SearchItem(
        kind = "track",
        name = title,
        subtitle = "Poppy",
        source = source,
        track = Track(
            id = "${source.name.lowercase()}:track:$id",
            title = title,
            artists = listOf("Poppy"),
            source = source,
        ),
    )

    @Test
    fun deezerResultsSurviveAppleSocketFailure() = runBlocking {
        val partials = mutableListOf<SearchResults>()
        val partialBeforeAppleFailed = mutableListOf<Boolean>()
        var appleFailed = false
        val results = runSearchProviders(
            query = "poppy",
            providers = listOf(
                SearchProviderSpec(Source.DEEZER, 5_000) {
                    delay(30)
                    listOf(item(Source.DEEZER, "1", "Poppy Song"))
                },
                SearchProviderSpec(Source.APPLE, 5_000) {
                    delay(400)
                    appleFailed = true
                    throw SocketException("Socket closed")
                },
                SearchProviderSpec(Source.SOUNDCLOUD, 5_000) {
                    delay(200)
                    throw ProviderException("network: could not reach SoundCloud")
                },
                SearchProviderSpec(Source.YOUTUBE, 5_000) {
                    delay(300)
                    emptyList()
                },
            ),
            onPartial = {
                partials += it
                partialBeforeAppleFailed += !appleFailed
            },
        )
        // Partial Deezer results are emitted fast, before the slow Apple
        // provider fails. Check ordering rather than wall-clock time so a
        // loaded CI machine cannot make this flaky.
        assertTrue("no partial emitted", partials.isNotEmpty())
        assertTrue(
            "first partial arrived only after Apple failed",
            partialBeforeAppleFailed.first(),
        )
        assertEquals(1, partials.first().tracks.size)
        assertTrue(partials.first().isPartial)
        // Final keeps Deezer, names both failures, exact errors present.
        assertEquals(1, results.tracks.size)
        assertEquals("Poppy Song", results.tracks.first().title)
        assertEquals(
            listOf(Source.APPLE, Source.SOUNDCLOUD),
            results.failedSources,
        )
        assertTrue(results.providerErrors[Source.APPLE]!!.contains("Socket closed"))
        assertTrue(!results.isPartial)
    }

    @Test
    fun hangingProviderTimesOutAlone() = runBlocking {
        val results = runSearchProviders(
            query = "poppy",
            providers = listOf(
                SearchProviderSpec(Source.DEEZER, 5_000) {
                    listOf(item(Source.DEEZER, "2", "Fast Song"))
                },
                SearchProviderSpec(Source.APPLE, 250) {
                    delay(60_000)
                    listOf(item(Source.APPLE, "3", "Never"))
                },
            ),
        )
        assertEquals(1, results.tracks.size)
        assertEquals(listOf(Source.APPLE), results.failedSources)
        assertTrue(results.providerErrors[Source.APPLE]!!.contains("timed out"))
    }

    @Test
    fun allFailThrowsWithExactPerProviderErrors() = runBlocking {
        try {
            runSearchProviders(
                query = "poppy",
                providers = listOf(
                    SearchProviderSpec(Source.DEEZER, 5_000) {
                        throw SocketException("Socket closed")
                    },
                    SearchProviderSpec(Source.APPLE, 5_000) {
                        throw ProviderException("other: iTunes returned HTTP 403")
                    },
                ),
            )
            fail("expected ProviderException")
        } catch (e: ProviderException) {
            val message = e.message.orEmpty()
            assertTrue(message.contains("deezer"))
            assertTrue(message.contains("Socket closed"))
            assertTrue(message.contains("apple"))
            assertTrue(message.contains("HTTP 403"))
        }
    }

    @Test
    fun allEmptyIsTrueNoMatchNotError() = runBlocking {
        val results = runSearchProviders(
            query = "zzzznope",
            providers = listOf(
                SearchProviderSpec(Source.DEEZER, 5_000) { emptyList() },
                SearchProviderSpec(Source.APPLE, 5_000) { emptyList() },
            ),
        )
        assertTrue(results.tracks.isEmpty())
        assertTrue(results.failedSources.isEmpty())
    }

    @Test
    fun laterProviderMergesIntoFinal() = runBlocking {
        val partials = mutableListOf<SearchResults>()
        val results = runSearchProviders(
            query = "poppy",
            providers = listOf(
                SearchProviderSpec(Source.DEEZER, 5_000) {
                    listOf(item(Source.DEEZER, "1", "First Song"))
                },
                SearchProviderSpec(Source.SOUNDCLOUD, 5_000) {
                    delay(250)
                    listOf(item(Source.SOUNDCLOUD, "9", "Second Song"))
                },
            ),
            onPartial = { partials += it },
        )
        assertEquals(1, partials.first().tracks.size)
        assertEquals(2, results.tracks.size)
    }

    @Test
    fun errorInOneProviderNeverKillsSearchAndReportCapturesStack() = runBlocking {
        var report = ""
        val results = runSearchProviders(
            query = "poppy",
            providers = listOf(
                SearchProviderSpec(Source.DEEZER, 5_000) {
                    throw UnsatisfiedLinkError("dlopen failed")
                },
                SearchProviderSpec(Source.APPLE, 5_000) {
                    delay(50)
                    listOf(item(Source.APPLE, "9", "Apple Song"))
                },
                SearchProviderSpec(Source.YOUTUBE, 5_000) {
                    throw NoClassDefFoundError("com.yausername.youtubedl_android.YoutubeDL")
                },
            ),
            onReport = { report = it },
        )
        assertEquals(1, results.tracks.size)
        assertEquals("Apple Song", results.tracks[0].title)
        assertTrue(results.failedSources.contains(Source.DEEZER))
        assertTrue(results.failedSources.contains(Source.YOUTUBE))
        assertTrue(report.contains("APPLE OK 1 items"))
        assertTrue(report.contains("UnsatisfiedLinkError"))
        assertTrue(report.contains("NoClassDefFoundError"))
    }
}
