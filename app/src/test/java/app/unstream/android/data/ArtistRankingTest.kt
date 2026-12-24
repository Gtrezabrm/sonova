package app.unstream.android.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Searching "alan walker" must surface the real artist, not empty
 * same-name accounts. Candidate shapes mirror provider data: Deezer
 * catalog artist with millions of fans and albums, Apple catalog
 * artist, SoundCloud verified account, and junk same-name accounts
 * with no followers, no tracks and no artwork.
 */
class ArtistRankingTest {

    private data class Candidate(
        val name: String,
        val followers: Long?,
        val albums: Int?,
        val tracks: Int?,
        val verified: Boolean,
        val artwork: Boolean,
        val source: String,
        val cross: Int,
    ) {
        fun score(query: String) = artistScore(
            query, name, followers, albums, tracks, verified, artwork,
            source, cross,
        )
    }

    private val realDeezer = Candidate(
        "Alan Walker", 28_000_000, 24, null, true, true, "deezer", 3,
    )
    private val realApple = Candidate(
        "Alan Walker", null, null, null, true, false, "apple", 3,
    )
    private val realSoundCloud = Candidate(
        "Alan Walker", 9_000_000, null, 180, true, true, "soundcloud", 3,
    )
    private val junkEmpty = Candidate(
        "Alan Walker", 3, 0, 0, false, false, "soundcloud", 3,
    )
    private val junkThin = Candidate(
        "Alan Walker", 40, 0, 1, false, true, "soundcloud", 3,
    )
    private val tribute = Candidate(
        "Alan Walker Tribute", 5000, 2, 30, false, true, "deezer", 1,
    )

    @Test
    fun realArtistRanksFirstAndJunkSinks() {
        val ranked = listOf(
            junkEmpty, tribute, junkThin, realApple, realSoundCloud,
            realDeezer,
        ).sortedByDescending { it.score("alan walker") }
        assertTrue(
            "real artist first, got ${ranked.first()}",
            ranked.first() == realDeezer || ranked.first() == realSoundCloud,
        )
        assertTrue(
            "junk empty last, got ${ranked.last()}",
            ranked.last() == junkEmpty,
        )
        assertTrue(realDeezer.score("alan walker") > junkEmpty.score("alan walker") + 150)
        assertTrue(realApple.score("alan walker") > junkThin.score("alan walker"))
    }

    @Test
    fun junkDetection() {
        assertTrue(isJunkArtist(3, 0, 0, false, false))
        assertTrue(isJunkArtist(null, null, null, false, false))
        assertFalse(isJunkArtist(28_000_000, 24, null, true, true))
        assertFalse(isJunkArtist(null, null, null, true, false))
        assertFalse(isJunkArtist(5000, 0, 0, false, false))
    }

    @Test
    fun crossProviderAgreementBoostsRealArtist() {
        val solo = realDeezer.copy(cross = 1).score("alan walker")
        val agreed = realDeezer.copy(cross = 3).score("alan walker")
        assertTrue(agreed > solo + 40)
    }

    @Test
    fun exactNameBeatsLongerName() {
        val exact = Candidate(
            "Poppy", 2_000_000, 12, null, true, true, "deezer", 2,
        ).score("poppy")
        val longer = Candidate(
            "Poppyseed", 2_000_000, 12, null, true, true, "deezer", 2,
        ).score("poppy")
        assertTrue(exact > longer)
    }
}
