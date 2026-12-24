package app.unstream.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Also present in desktop upstream: downloading Alone by Alan
 * Walker fetched a remix, because duration-closest matching cannot
 * tell a same-length remix from the official track.
 */
class MatchScoringTest {

    private data class Cand(
        val title: String,
        val channel: String?,
        val durationSec: Int?,
        val viewCount: Long?,
        val url: String,
    )

    private fun pick(
        candidates: List<Cand>,
        title: String = "Alone",
        artists: List<String> = listOf("Alan Walker"),
        targetSec: Int? = 161,
    ): Cand? = pickBestMatch(
        entries = candidates,
        catalogTitle = title,
        catalogArtists = artists,
        targetSec = targetSec,
        url = { it.url },
        title = { it.title },
        channel = { it.channel },
        durationSec = { it.durationSec },
        viewCount = { it.viewCount },
    )

    @Test
    fun officialBeatsSameLengthRemix() {
        val remix = Cand(
            "Alan Walker - Alone (Remix)", "Remix Nation", 161,
            50_000_000, "https://youtube.com/watch?v=remix",
        )
        val official = Cand(
            "Alan Walker - Alone (Official Music Video)", "Alan Walker",
            163, 1_400_000_000, "https://youtube.com/watch?v=official",
        )
        assertEquals(official, pick(listOf(remix, official)))
    }

    @Test
    fun topicChannelBeatsCoverAndNightcore() {
        val cover = Cand(
            "Alone - Alan Walker (Cover)", "Some Singer", 160,
            2_000_000, "https://youtube.com/watch?v=cover",
        )
        val nightcore = Cand(
            "Nightcore - Alone", "NightcoreLab", 159,
            9_000_000, "https://youtube.com/watch?v=nightcore",
        )
        val topic = Cand(
            "Alone", "Alan Walker - Topic", 161,
            300_000_000, "https://youtube.com/watch?v=topic",
        )
        assertEquals(topic, pick(listOf(cover, nightcore, topic)))
    }

    @Test
    fun liveAndSpedUpLoseToOfficialAudio() {
        val live = Cand(
            "Alan Walker - Alone (Live at Tomorrowland)", "Alan Walker",
            162, 80_000_000, "https://youtube.com/watch?v=live",
        )
        val sped = Cand(
            "Alone (Sped Up)", "sped sounds", 161,
            20_000_000, "https://youtube.com/watch?v=sped",
        )
        val officialAudio = Cand(
            "Alan Walker - Alone (Official Audio)", "AlanWalkerVEVO",
            161, 500_000_000, "https://youtube.com/watch?v=audio",
        )
        assertEquals(officialAudio, pick(listOf(live, sped, officialAudio)))
    }

    @Test
    fun catalogRemixStillMatchesRemix() {
        val official = Cand(
            "Alan Walker - Alone (Official Music Video)", "Alan Walker",
            163, 1_400_000_000, "https://youtube.com/watch?v=official",
        )
        val remix = Cand(
            "Alan Walker - Alone (Remix)", "Alan Walker", 161,
            50_000_000, "https://youtube.com/watch?v=remix",
        )
        val chosen = pick(
            listOf(official, remix),
            title = "Alone (Remix)",
        )
        assertEquals(remix, chosen)
    }

    @Test
    fun durationStillRequired() {
        val longMix = Cand(
            "Alan Walker - Alone (Official Music Video)", "Alan Walker",
            600, 1_400_000_000, "https://youtube.com/watch?v=long",
        )
        val close = Cand(
            "Alone", "Alan Walker - Topic", 162,
            10_000_000, "https://youtube.com/watch?v=close",
        )
        assertEquals(close, pick(listOf(longMix, close)))
    }

    @Test
    fun variantPenaltyIsStrong() {
        val clean = matchScore(
            "Alone", listOf("Alan Walker"), 161,
            "Alan Walker - Alone", "Alan Walker", 161, 1_000_000,
        )
        val remix = matchScore(
            "Alone", listOf("Alan Walker"), 161,
            "Alan Walker - Alone (Remix)", "Alan Walker", 161, 1_000_000,
        )
        assertTrue("clean $clean vs remix $remix", clean - remix >= 40.0)
    }
}

class AltSourcesGateTest {
    @org.junit.Test
    fun exactCatalogMatchAccepted() {
        org.junit.Assert.assertTrue(
            AltSources.accepts(
                "End of You", listOf("Poppy"), 192,
                "End of You", "Poppy, Amy Lee, Courtney LaPlante", 192,
            ),
        )
    }

    @org.junit.Test
    fun wrongDurationRejected() {
        org.junit.Assert.assertFalse(
            AltSources.accepts(
                "End of You", listOf("Poppy"), 192,
                "End of You", "Poppy", 320,
            ),
        )
    }

    @org.junit.Test
    fun unrelatedTitleRejected() {
        org.junit.Assert.assertFalse(
            AltSources.accepts(
                "Have Yourself a Merry Little Christmas",
                listOf("Michael Bublé"), 232,
                "Smiling Up At You", "The Curiously Strong Peppermints", 243,
            ),
        )
    }

    @Test
    fun sameTitleDifferentArtistRejected() {
        // The Poppy incident: exact title, exact duration, wrong
        // artist. Title alone must never pass.
        org.junit.Assert.assertFalse(
            AltSources.accepts(
                "Time Will Tell", listOf("Poppy"), 214,
                "Time Will Tell", "Bob Marley & The Wailers", 214,
            ),
        )
        val reason = matchRejectionReason(
            "Time Will Tell", listOf("Poppy"), 214,
            "Time Will Tell", "Bob Marley & The Wailers", 214,
        )
        assertTrue(reason!!.contains("artist mismatch"))
    }

    @Test
    fun sameTitleRightArtistAccepted() {
        org.junit.Assert.assertTrue(
            AltSources.accepts(
                "Time Will Tell", listOf("Poppy"), 214,
                "Time Will Tell", "Poppy", 214,
            ),
        )
    }

    @Test
    fun mariahExactMatchAccepted() {
        org.junit.Assert.assertTrue(
            AltSources.accepts(
                "All I Want for Christmas Is You",
                listOf("Mariah Carey"), 241,
                "All I Want for Christmas Is You", "Mariah Carey", 241,
            ),
        )
        org.junit.Assert.assertFalse(
            AltSources.accepts(
                "All I Want for Christmas Is You",
                listOf("Mariah Carey"), 241,
                "All I Want for Christmas Is You",
                "My Chemical Romance", 241,
            ),
        )
    }

    @Test
    fun bubleAccentFolds() {
        org.junit.Assert.assertTrue(
            AltSources.accepts(
                "Have Yourself a Merry Little Christmas",
                listOf("Michael Bublé"), 232,
                "Have Yourself a Merry Little Christmas",
                "Michael Buble", 232,
            ),
        )
    }

    @Test
    fun featuredArtistsAllowed() {
        // Catalog lead artist with featured credits on the source.
        org.junit.Assert.assertTrue(
            AltSources.accepts(
                "End of You", listOf("Poppy"), 192,
                "End of You", "Poppy, Amy Lee, Courtney LaPlante", 192,
            ),
        )
        // Catalog carries the feature, source credits the lead only.
        org.junit.Assert.assertTrue(
            AltSources.accepts(
                "End of You",
                listOf("Poppy feat. Amy Lee"), 192,
                "End of You", "Poppy", 192,
            ),
        )
        // YouTube shape: artist in the title, label as channel.
        org.junit.Assert.assertTrue(
            AltSources.accepts(
                "End of You", listOf("Poppy"), 192,
                "Poppy - End of You (Official Audio) ft. Amy Lee",
                "Sumerian Records", 192,
            ),
        )
    }

    @Test
    fun pickSkipsWrongArtistForRightOne() {
        data class Row(
            val title: String, val artist: String?,
            val durationSec: Int?, val url: String,
        )
        val marley = Row(
            "Time Will Tell", "Bob Marley & The Wailers", 214, "marley",
        )
        val poppy = Row("Time Will Tell", "Poppy", 215, "poppy")
        val rejected = mutableListOf<String>()
        val chosen = pickBestMatch(
            entries = listOf(marley, poppy),
            catalogTitle = "Time Will Tell",
            catalogArtists = listOf("Poppy"),
            targetSec = 214,
            url = { it.url },
            title = { it.title },
            channel = { it.artist },
            durationSec = { it.durationSec },
            viewCount = { null },
            log = { rejected += it },
        )
        assertEquals(poppy, chosen)
        assertTrue(rejected.any { it.contains("Bob Marley") })
        // Only the wrong artist on offer: no pick at all.
        assertNull(
            pickBestMatch(
                entries = listOf(marley),
                catalogTitle = "Time Will Tell",
                catalogArtists = listOf("Poppy"),
                targetSec = 214,
                url = { it.url },
                title = { it.title },
                channel = { it.artist },
                durationSec = { it.durationSec },
                viewCount = { null },
            ),
        )
    }
}

class SourceQueryAndPlaylistOrderTest {
    @Test
    fun titleFirstQueryVariantForPoppyTracks() {
        assertEquals(
            "new way out Poppy",
            sourceQueryVariants("Poppy new way out", "new way out", listOf("Poppy")).first(),
        )
        assertEquals(
            "All The Things She Said Poppy",
            sourceQueryVariants(
                "Poppy All The Things She Said",
                "All The Things She Said",
                listOf("Poppy"),
            ).first(),
        )
    }

    @Test
    fun poppyCoverAcceptedTatuRejected() {
        assertTrue(
            AltSources.accepts(
                "All The Things She Said", listOf("Poppy"), 221,
                "All The Things She Said", "Poppy", 221,
            ),
        )
        assertTrue(
            matchRejectionReason(
                "All The Things She Said", listOf("Poppy"), 221,
                "All The Things She Said", "t.A.T.u.", 214,
            )!!.contains("artist mismatch"),
        )
        assertTrue(
            AltSources.accepts(
                "new way out", listOf("Poppy"), 202,
                "new way out", "Poppy", 202,
            ),
        )
    }

    @Test
    fun removedPlaylistTrackDropsFromStaleCache() {
        val cached = listOf("a" to "One", "b" to "Two", "c" to "Three")
        assertEquals(
            listOf("a" to "One", "c" to "Three"),
            orderByIds(listOf("a", "c"), cached) { it.first },
        )
        assertEquals(
            listOf("c" to "Three", "a" to "One"),
            orderByIds(listOf("c", "a"), cached) { it.first },
        )
    }
}
