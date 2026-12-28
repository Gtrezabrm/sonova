package app.unstream.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {

    // URL parsing -----------------------------------------------------------

    @Test
    fun spotifyUrls() {
        assertEquals(
            ParsedUrl.Spotify("track", "4uLU6hMCjMI75M1A2tKUQC"),
            parseCatalogUrl("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=abc"),
        )
        assertEquals(
            ParsedUrl.Spotify("playlist", "37i9dQZF1DXcBWIGoYBM5M"),
            parseCatalogUrl("open.spotify.com/intl-de/playlist/37i9dQZF1DXcBWIGoYBM5M"),
        )
        assertEquals(
            ParsedUrl.Spotify("album", "1ATL5GLyefJaxhQzSPVrLX"),
            parseCatalogUrl("check this https://open.spotify.com/intl-pt-BR/album/1ATL5GLyefJaxhQzSPVrLX please"),
        )
        assertNull(parseCatalogUrl("spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        assertNull(parseCatalogUrl("https://open.spotify.com/artist/123"))
    }

    @Test
    fun deezerUrls() {
        assertEquals(
            ParsedUrl.Deezer("track", "3135556"),
            parseCatalogUrl("https://www.deezer.com/us/track/3135556"),
        )
        assertEquals(
            ParsedUrl.Deezer("album", "302127"),
            parseCatalogUrl("deezer.com/album/302127"),
        )
        assertNull(parseCatalogUrl("https://deezer.page.link/abc"))
    }

    @Test
    fun appleUrls() {
        assertEquals(
            ParsedUrl.Apple("album", "1440935467", null),
            parseCatalogUrl("https://music.apple.com/us/album/abbey-road/1440935467"),
        )
        assertEquals(
            ParsedUrl.Apple("album", "1440935467", "1440935468"),
            parseCatalogUrl("https://music.apple.com/album/abbey-road/1440935467?i=1440935468"),
        )
        assertEquals(
            ParsedUrl.Apple("song", "123456", null),
            parseCatalogUrl("https://music.apple.com/gb/song/come-together/id123456"),
        )
    }

    @Test
    fun youtubeAndSoundCloudUrls() {
        assertEquals(
            ParsedUrl.YouTube("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
            parseCatalogUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
        )
        assertEquals(
            ParsedUrl.YouTube("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
            parseCatalogUrl("youtu.be/dQw4w9WgXcQ"),
        )
        assertEquals(
            ParsedUrl.YouTube("https://www.youtube.com/playlist?list=PL123"),
            parseCatalogUrl("https://music.youtube.com/playlist?list=PL123"),
        )
        assertEquals(
            ParsedUrl.SoundCloud("https://soundcloud.com/artist/track-name"),
            parseCatalogUrl("https://soundcloud.com/artist/track-name"),
        )
        assertEquals(
            ParsedUrl.SoundCloud("https://on.soundcloud.com/AbC123"),
            parseCatalogUrl("on.soundcloud.com/AbC123"),
        )
        assertNull(parseCatalogUrl("just a song name"))
        assertNull(parseCatalogUrl("https://example.com/track/1"))
    }

    @Test
    fun youtubeShareParamsStripped() {
        // The exact friend-test shape: youtu.be id plus si tracking.
        assertEquals(
            ParsedUrl.YouTube("https://www.youtube.com/watch?v=4fb_XY31hfw"),
            parseCatalogUrl("https://youtu.be/4fb_XY31hfw?si=rXaQ7TituNKr4zTr"),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=4fb_XY31hfw",
            canonicalYouTubeUrl(
                "https://www.youtube.com/watch?v=4fb_XY31hfw&si=abc&feature=share",
            ),
        )
        assertEquals("4fb_XY31hfw", youtubeVideoId("youtu.be/4fb_XY31hfw?si=x"))
        assertEquals(
            "https://www.youtube.com/watch?v=abc123XYZ_-&list=PL9",
            canonicalYouTubeUrl("https://music.youtube.com/watch?v=abc123XYZ_-&list=PL9&si=z"),
        )
    }

    @Test
    fun botWallErrorIsFriendly() {
        val raw = "ERROR: [youtube] 4fb_XY31hfw: Sign in to confirm you're " +
            "not a bot. Use --cookies-from-browser. See " +
            "https://github.com/yt-dlp/yt-dlp/wiki/FAQ"
        val friendly = friendlyLinkError(raw)
        assertTrue(isYouTubeBotWall(raw))
        assertFalse(friendly.contains("cookies"))
        assertFalse(friendly.contains("github"))
        assertFalse(friendly.contains("ERROR"))
        assertTrue(friendly.contains("other sources"))
    }

    @Test
    fun supportedUrlDetection() {
        assertTrue(isSupportedCatalogUrl("https://open.spotify.com/track/abc"))
        assertTrue(isSupportedCatalogUrl("https://soundcloud.com/a/b"))
        assertFalse(isSupportedCatalogUrl("soundcloud.com/"))
        assertFalse(isSupportedCatalogUrl("Bohemian Rhapsody Queen"))
    }

    // Squash, dedupe, relevance ---------------------------------------------

    @Test
    fun squashLatin() {
        assertEquals("bohemian rhapsody", squash("Bohemian Rhapsody!"))
        assertEquals("cafe del mar", squash("Café del Mar"))
        assertEquals("ac dc", squash("AC/DC"))
        assertEquals("", squash("!!!"))
    }

    @Test
    fun squashPersianFoldsLetterTwins() {
        // Arabic yeh and kaf fold to the Persian forms.
        assertEquals(squash("علی کریمی"), squash("علي كريمي"))
        // Alef madda folds to alef.
        assertEquals(squash("اهنگ"), squash("آهنگ"))
        // ZWNJ is deleted, so both spellings compare equal.
        assertEquals(squash("میخواهم"), squash("می‌خواهم"))
        // Persian digits fold to ASCII.
        assertEquals("track 123", squash("track ۱۲۳"))
        // Persian titles do not collapse to empty.
        assertTrue(squash("دلبر").isNotEmpty())
    }

    @Test
    fun dedupKeyShape() {
        assertEquals(
            "track:bohemianrhapsody:queen",
            dedupKey("track", "Bohemian Rhapsody", "Queen"),
        )
        assertEquals(
            "album:anightattheopera:queen",
            dedupKey("album", "A Night at the Opera", "Queen \u00B7 1975"),
        )
        // Persian duplicates dedupe instead of colliding on empty strings.
        assertEquals(
            dedupKey("track", "آهنگ دل", "خواننده"),
            dedupKey("track", "اهنگ دل", "خواننده"),
        )
        assertFalse(
            dedupKey("track", "دلبر", "خواننده") ==
                dedupKey("track", "مهربان", "خواننده"),
        )
    }

    private data class Item(
        val kind: String,
        val name: String,
        val subtitle: String?,
        val source: String,
    )

    @Test
    fun mergeDedupesFirstCopyWinsAndRanks() {
        val items = listOf(
            Item("track", "Bohemian Rhapsody", "Queen", "deezer"),
            Item("track", "Bohemian Rhapsody", "Queen", "itunes"),
            Item("track", "Bohemian Rhapsody (Live)", "Queen", "youtube"),
            Item("album", "Bohemian Rhapsody", "Queen \u00B7 1975", "deezer"),
            Item("track", "Another One Bites the Dust", "Queen", "deezer"),
        )
        val ranked = dedupeAndRank(
            items, "bohemian rhapsody",
            kind = { it.kind }, name = { it.name },
            subtitle = { it.subtitle }, source = { it.source },
        )
        // iTunes duplicate dropped, album with same name survives (kind in key).
        assertEquals(4, ranked.size)
        assertEquals("deezer", ranked.first { it.kind == "track" }.source)
        // Exact name match ranks first.
        assertEquals("Bohemian Rhapsody", ranked.first().name)
        // Unrelated track ranks last.
        assertEquals("Another One Bites the Dust", ranked.last().name)
    }

    @Test
    fun relevanceFloorsAndSourceWeights() {
        val exactDeezer = relevance("hello", "Hello", "Adele", "deezer")
        val exactYoutube = relevance("hello", "Hello", "Adele", "youtube")
        assertEquals(1.0, exactDeezer, 0.0001)
        assertEquals(0.87, exactYoutube, 0.0001)
        val prefix = relevance("hell", "Hello", "Adele", "deezer")
        assertTrue(prefix >= 0.93)
        val substring = relevance("ello", "Hello", "Adele", "deezer")
        assertTrue(substring >= 0.86)
        val tokens = relevance("adele hello", "Hello", "Adele", "deezer")
        assertTrue(tokens >= 0.8)
    }

    @Test
    fun sequenceRatioBasics() {
        assertEquals(1.0, sequenceRatio("abc", "abc"), 0.0001)
        assertEquals(0.0, sequenceRatio("abc", "xyz"), 0.0001)
        assertEquals(0.0, sequenceRatio("", "abc"), 0.0001)
        assertEquals(1.0, sequenceRatio("", ""), 0.0001)
        val near = sequenceRatio("bohemian rhapsody", "bohemian rhapsody live")
        assertTrue(near > 0.8)
    }

    // Duration matching -------------------------------------------------------

    private data class Candidate(val url: String, val duration: Int?)

    @Test
    fun pickByDurationClosestWithinTolerance() {
        val entries = listOf(
            Candidate("a", 300),
            Candidate("b", 214),
            Candidate("c", 210),
            Candidate("d", null),
        )
        val pick = pickByDuration(entries, 212, { it.url }, { it.duration })
        assertEquals("b", pick?.url) // drift 2 beats drift 2 tie by order, a is out
    }

    @Test
    fun pickByDurationFallbacks() {
        val entries = listOf(Candidate("a", 600), Candidate("b", 900))
        // Nothing within 20 seconds: top result wins.
        assertEquals("a", pickByDuration(entries, 200, { it.url }, { it.duration })?.url)
        // Unknown target: top result.
        assertEquals("a", pickByDuration(entries, null, { it.url }, { it.duration })?.url)
        assertEquals("a", pickByDuration(entries, 0, { it.url }, { it.duration })?.url)
        // Exclusion is a preference: excluded closest is skipped.
        val withClose = listOf(Candidate("a", 200), Candidate("b", 205))
        assertEquals(
            "b",
            pickByDuration(withClose, 200, { it.url }, { it.duration }, setOf("a"))?.url,
        )
        // Excluding everything returns null: a failed URL is never
        // re-picked, the caller moves to the next source.
        assertNull(
            pickByDuration(withClose, 200, { it.url }, { it.duration }, setOf("a", "b")),
        )
        assertNull(pickByDuration(emptyList<Candidate>(), 200, { it.url }, { it.duration }))
    }

    // LRC ---------------------------------------------------------------------

    @Test
    fun parseLrcLines() {
        val lrc = """
            [ar:Artist]
            [00:12.50]First line
            [01:03.123]Second line
            [00:05]Early line
            plain line without stamp
            [02:00.00][02:30.00]Repeated line
        """.trimIndent()
        val lines = parseLrc(lrc)
        assertEquals(5, lines.size)
        assertEquals(5000L, lines[0].timeMs)
        assertEquals("Early line", lines[0].text)
        assertEquals(12500L, lines[1].timeMs)
        assertEquals(63123L, lines[2].timeMs)
        assertEquals("Repeated line", lines[3].text)
        assertEquals(150000L, lines[4].timeMs)
    }

    @Test
    fun parseLrcEdgeCases() {
        assertTrue(parseLrc("").isEmpty())
        assertTrue(parseLrc("no stamps here").isEmpty())
        val hours = parseLrc("[01:02:03.5]Hour form")
        assertEquals(3723500L, hours.first().timeMs)
        val plain = stripLrcToPlain("[ar:X]\n[00:01.00]Hello\n\n[00:02.00]World")
        assertEquals("Hello\n\nWorld", plain)
        val roundTrip = parseLrc(lrcToText(parseLrc("[00:12.50]Hi")))
        assertEquals(12500L, roundTrip.first().timeMs)
        assertEquals("Hi", roundTrip.first().text)
    }

    // Filenames -----------------------------------------------------------------

    @Test
    fun sanitizeFilenameRules() {
        assertEquals("AC_DC - Back In Black", sanitizeFilename("AC/DC - Back In Black"))
        assertEquals("a_b_c_d_e_f_g_h_i_j", sanitizeFilename("""a\b/c:d*e?f"g<h>i|j"""))
        assertEquals("track", sanitizeFilename("..."))
        assertEquals("track", sanitizeFilename("   "))
        assertEquals("Still D.R.E", sanitizeFilename("Still D.R.E."))
        assertEquals("نام آهنگ", sanitizeFilename("نام آهنگ"))
        val long = sanitizeFilename("x".repeat(300))
        assertTrue(long.length <= 160)
        // Never cut a surrogate pair in half when truncating.
        val emoji = sanitizeFilename("a".repeat(159) + "\uD83D\uDE00")
        assertEquals("a".repeat(159), emoji)
        assertFalse(sanitizeFilename("\uD83D\uDE00".repeat(100)).last().isHighSurrogate())
    }

    @Test
    fun uniqueStemsSuffixes() {
        assertEquals(
            listOf("Song", "Song (2)", "song (3)", "Other"),
            uniqueStems(listOf("Song", "Song", "song", "Other")),
        )
    }

    // Title cleaning and lyrics variants -----------------------------------------

    @Test
    fun cleanYtTitles() {
        assertEquals(
            "Queen - Bohemian Rhapsody",
            cleanYtTitle("Queen - Bohemian Rhapsody (Official Video)"),
        )
        assertEquals("Song", cleanYtTitle("Song [Official Music Video] [HD]"))
        assertEquals("Song", cleanYtTitle("Song (Lyrics)"))
        assertEquals("Live at Wembley", cleanYtTitle("Live at Wembley"))
        assertEquals("Queen", cleanUploader("Queen - Topic"))
        assertEquals("Queen", cleanUploader("QueenVEVO"))
        val (artist, title) = splitArtistTitle("Adele - Hello (Official Video)", "AdeleVEVO")
        assertEquals("Adele", artist)
        assertEquals("Hello", title)
        val (artist2, title2) = splitArtistTitle("Hello", "Adele - Topic")
        assertEquals("Adele", artist2)
        assertEquals("Hello", title2)
    }

    @Test
    fun lyricsVariantBuilding() {
        assertEquals("Levitating", stripTitleDecorations("Levitating (feat. DaBaby)"))
        assertEquals("Song", stripTitleDecorations("Song - Remastered 2011"))
        assertEquals("Song", stripTitleDecorations("Song - 2013 Remaster"))
        assertEquals("Adele", primaryArtist("Adele feat. Someone"))
        assertEquals("Adele", primaryArtist("Adele, Someone"))
        val variants = lyricsVariants("Adele", "Hello (Live)", durationKnown = true)
        assertEquals("Adele" to "Hello (Live)", variants.first())
        assertTrue(variants.contains("Adele" to "Hello"))
        assertTrue(variants.size <= 4)
        // Persian artist, Latin title, known duration: title-only variant last.
        val persian = lyricsVariants("خواننده", "Delbar", durationKnown = true)
        assertTrue(persian.contains("" to "Delbar"))
        val noDuration = lyricsVariants("خواننده", "Delbar", durationKnown = false)
        assertFalse(noDuration.contains("" to "Delbar"))
    }

    @Test
    fun relevancePrefilterKeepsTypoMatches() {
        // No shared token, but shared trigrams keep the typo plausible.
        val typo = relevance("bohemain rhapsody", "Bohemian Rhapsody", "Queen", "deezer")
        assertTrue(typo > 0.5)
        // Nothing in common at all scores zero without sequence matching.
        assertEquals(0.0, relevance("zzzz qqqq", "Bohemian Rhapsody", "Queen", "deezer"), 0.0001)
    }

    @Test
    fun artistLineDisplayJoin() {
        val track = app.unstream.android.core.Track(
            id = "x", title = "Song", artists = listOf("A", "B"),
            source = app.unstream.android.core.Source.LOCAL,
        )
        assertEquals("A, B", track.artistLine)
        assertEquals("A\u060C B", track.artistLineFor(persian = true))
        assertEquals("A, B", track.artistLineFor(persian = false))
    }

    @Test
    fun errorClassification() {
        assertEquals("bot_check", errorKind("Sign in to confirm you're not a bot"))
        assertEquals("network", errorKind("Unable to download webpage: timed out"))
        assertEquals("not_found", errorKind("No results found"))
        assertEquals("encoding", errorKind("ffmpeg conversion failed"))
        assertEquals("storage", errorKind("No space left on device"))
        assertEquals("other", errorKind("something odd"))
        assertTrue(isBotCheck("ERROR: LOGIN_REQUIRED"))
        assertFalse(isBotCheck("network down"))
    }
    // Preview / teaser detection ------------------------------------------------

    @Test
    fun previewLengthsAreRejectedAsSongs() {
        // A 30 second preview is never a full track, with or without a
        // known catalog duration.
        assertTrue(isPreviewSizedLength(30, null))
        assertTrue(isPreviewSizedLength(30, 200))
        assertTrue(isPreviewSizedLength(29, 181))
        // A 60 second cut of a 4 minute song is still a snippet.
        assertTrue(isPreviewSizedLength(60, 240))
        // Real songs pass.
        assertFalse(isPreviewSizedLength(200, 200))
        assertFalse(isPreviewSizedLength(181, 179))
        // Short-form real audio is not judged without a target length.
        assertFalse(isPreviewSizedLength(90, null))
    }

    @Test
    fun matchGateRejectsTeasers() {
        val rejected = matchRejectionReason(
            catalogTitle = "Time Will Tell",
            catalogArtists = listOf("Poppy"),
            targetSec = null,
            candidateTitle = "Time Will Tell",
            candidateArtist = "Poppy",
            candidateDurationSec = 30,
        )
        assertTrue(rejected != null && rejected.contains("preview"))
        val ok = matchRejectionReason(
            catalogTitle = "Time Will Tell",
            catalogArtists = listOf("Poppy"),
            targetSec = 200,
            candidateTitle = "Time Will Tell",
            candidateArtist = "Poppy",
            candidateDurationSec = 201,
        )
        assertNull(ok)
    }

    @Test
    fun truncatedAudioComparesRealLength() {
        // 30s of a 3 minute song, 60s of a 4 minute song: truncated.
        assertTrue(isTruncatedAudio(30, 180))
        assertTrue(isTruncatedAudio(60, 240))
        // A genuinely short catalog item is not a truncation.
        assertFalse(isTruncatedAudio(40, 45))
        // Normal files near their length pass.
        assertFalse(isTruncatedAudio(178, 181))
        // Unknown values never trigger a false rejection.
        assertFalse(isTruncatedAudio(null, 200))
        assertFalse(isTruncatedAudio(200, null))
    }

}
