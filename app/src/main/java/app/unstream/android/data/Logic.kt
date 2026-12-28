package app.unstream.android.data

import app.unstream.android.core.LrcLine
import java.text.Normalizer
import java.util.Locale

/**
 * Pure logic shared by providers, search merge, downloads and lyrics.
 * No Android imports here so every function is unit testable on the JVM.
 */

// ---------------------------------------------------------------------------
// Normalization (SPEC 4.3, 10.4). Upstream squash is ASCII only, which makes
// Persian titles collapse to empty and collide. This version keeps letters
// from every script and folds Arabic-script letter twins, so Persian names
// dedupe and rank the same way Latin names do.
// ---------------------------------------------------------------------------

fun squash(text: String): String {
    val folded = StringBuilder(text.length)
    for (ch in text) {
        when (ch) {
            // Arabic combining marks and tatweel: drop.
            in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED', '\u0640' -> Unit
            // Letter twins folded to the Persian forms.
            '\u064A', '\u0649' -> folded.append('\u06CC') // arabic yeh, alef maksura -> farsi yeh
            '\u0643' -> folded.append('\u06A9') // arabic kaf -> keheh
            '\u0622', '\u0623', '\u0625' -> folded.append('\u0627') // alef variants -> alef
            '\u0629' -> folded.append('\u0647') // teh marbuta -> heh
            // Zero width and bidi marks: delete, so compounds written with and
            // without ZWNJ compare equal.
            '\u200C', '\u200D', '\u200E', '\u200F' -> Unit
            in '\u0660'..'\u0669' -> folded.append('0' + (ch - '\u0660'))
            in '\u06F0'..'\u06F9' -> folded.append('0' + (ch - '\u06F0'))
            else -> folded.append(ch)
        }
    }
    // Strip Latin diacritics (e-acute -> e) via decomposition.
    val decomposed = Normalizer.normalize(folded.toString(), Normalizer.Form.NFD)
    val out = StringBuilder(decomposed.length)
    var lastWasSpace = true
    for (ch in decomposed.lowercase(Locale.ROOT)) {
        when {
            Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> Unit
            ch.isLetterOrDigit() -> {
                out.append(ch)
                lastWasSpace = false
            }
            else -> if (!lastWasSpace) {
                out.append(' ')
                lastWasSpace = true
            }
        }
    }
    return out.toString().trim()
}

private val BRACKETED_RE = Regex("""[\(\[][^)\]]*[\)\]]""")
private val LEAD_ARTIST_RE =
    Regex("""(?i)\s*(?:,|&|;|/|\u060C|\bfeat\.?\b|\bft\.?\b|\bx\b)\s*""")

/** Bare title for library matching (SPEC 9.4): bracketed segments removed. */
fun bareTitle(title: String): String {
    val stripped = title.replace(BRACKETED_RE, " ")
    val bare = squash(stripped)
    return bare.ifEmpty { squash(title) }
}

/** Lead artist for matching (SPEC 9.4): text before the first separator. */
fun leadArtist(artists: String): String {
    val cut = artists.split(LEAD_ARTIST_RE, limit = 2).firstOrNull().orEmpty()
    return squash(cut)
}

// ---------------------------------------------------------------------------
// Search dedupe and relevance (SPEC 4.3, 4.4)
// ---------------------------------------------------------------------------

fun dedupKey(kind: String, name: String, subtitle: String?): String {
    val artistPart = subtitle.orEmpty().substringBefore('\u00B7')
    return kind.lowercase(Locale.ROOT) + ":" +
        squash(name).replace(" ", "") + ":" +
        squash(artistPart).replace(" ", "")
}

fun sourceWeight(source: String): Double = when (source.lowercase(Locale.ROOT)) {
    "deezer" -> 1.0
    "itunes", "apple" -> 0.97
    "soundcloud" -> 0.9
    "youtube" -> 0.87
    else -> 0.85
}

/**
 * Gestalt pattern matching ratio, the same measure as Python difflib
 * SequenceMatcher.ratio(): 2 * matched / total length, where matched comes
 * from recursive longest contiguous matching blocks.
 */
fun sequenceRatio(a: String, b: String): Double {
    if (a.isEmpty() || b.isEmpty()) return if (a == b) 1.0 else 0.0
    val matches = countMatches(a, 0, a.length, b, 0, b.length)
    return 2.0 * matches / (a.length + b.length)
}

private fun countMatches(a: String, aLo: Int, aHi: Int, b: String, bLo: Int, bHi: Int): Int {
    // Longest contiguous matching block inside the ranges, found with a
    // rolling DP row: O(n*m) instead of rescanning every pair of starts.
    val bLen = bHi - bLo
    if (bLen <= 0 || aHi - aLo <= 0) return 0
    var prev = IntArray(bLen)
    var bestI = aLo
    var bestJ = bLo
    var bestSize = 0
    for (i in aLo until aHi) {
        val cur = IntArray(bLen)
        for (j in 0 until bLen) {
            if (a[i] == b[bLo + j]) {
                cur[j] = (if (j > 0) prev[j - 1] else 0) + 1
                if (cur[j] > bestSize) {
                    bestSize = cur[j]
                    bestI = i - bestSize + 1
                    bestJ = bLo + j - bestSize + 1
                }
            }
        }
        prev = cur
    }
    if (bestSize == 0) return 0
    var total = bestSize
    if (aLo < bestI && bLo < bestJ) total += countMatches(a, aLo, bestI, b, bLo, bestJ)
    if (bestI + bestSize < aHi && bestJ + bestSize < bHi) {
        total += countMatches(a, bestI + bestSize, aHi, b, bestJ + bestSize, bHi)
    }
    return total
}

private fun hasCommonTrigram(a: String, b: String): Boolean {
    if (a.length < 3 || b.length < 3) return false
    val grams = HashSet<String>(b.length)
    for (i in 0..b.length - 3) grams.add(b.substring(i, i + 3))
    for (i in 0..a.length - 3) {
        if (a.substring(i, i + 3) in grams) return true
    }
    return false
}

fun relevance(query: String, name: String, subtitle: String?, source: String): Double {
    val q = squash(query).take(120)
    val n = squash(name).take(120)
    val both = (n + " " + squash(subtitle.orEmpty())).trim().take(180)
    if (q.isEmpty()) return 0.0
    // Cheap prefilter: with no shared token and no shared trigram the
    // sequence match can only be noise, so skip the expensive scoring.
    val qTokens = q.split(' ').filter { it.isNotEmpty() }
    val plausible = q.length < 3 || qTokens.any { it in both } ||
        hasCommonTrigram(q, both)
    var score = if (plausible) {
        maxOf(sequenceRatio(q, n), sequenceRatio(q, both))
    } else {
        0.0
    }
    when {
        n == q -> score = 1.0
        n.startsWith(q) -> score = maxOf(score, 0.93)
        n.contains(q) -> score = maxOf(score, 0.86)
    }
    if (qTokens.isNotEmpty() && qTokens.all { both.contains(it) }) {
        score = maxOf(score, 0.8)
    }
    return score * sourceWeight(source)
}

/**
 * Dedupe keeping the first copy (provider order decides the winner), then a
 * stable relevance sort descending (SPEC 4.2 to 4.4).
 */
fun <T> dedupeAndRank(
    items: List<T>,
    query: String,
    kind: (T) -> String,
    name: (T) -> String,
    subtitle: (T) -> String?,
    source: (T) -> String,
): List<T> {
    val seen = HashSet<String>()
    val deduped = items.filter { seen.add(dedupKey(kind(it), name(it), subtitle(it))) }
    // Score each item once. A sort selector would recompute the recursive
    // sequence match on every comparison, which janks on the floor device.
    // sortedByDescending is stable, so ties keep provider order.
    return deduped
        .map { item -> item to relevance(query, name(item), subtitle(item), source(item)) }
        .sortedByDescending { it.second }
        .map { it.first }
}

// ---------------------------------------------------------------------------
// URL parsing (SPEC 2). Regexes search the raw pasted text, so a link inside
// surrounding words still parses.
// ---------------------------------------------------------------------------

sealed class ParsedUrl {
    data class Spotify(val kind: String, val id: String) : ParsedUrl()
    data class Deezer(val kind: String, val id: String) : ParsedUrl()
    /** kind is "album" or "song". trackId is the Apple ?i= single-song form. */
    data class Apple(val kind: String, val id: String, val trackId: String? = null) : ParsedUrl()
    data class SoundCloud(val url: String) : ParsedUrl()
    data class YouTube(val url: String) : ParsedUrl()
}

private val SPOTIFY_RE =
    Regex("""open\.spotify\.com/(?:intl-[a-z]{2}(?:-[A-Z]{2})?/)?(track|album|playlist)/([A-Za-z0-9]+)""")
private val DEEZER_RE = Regex("""deezer\.com/(?:[a-z]{2}/)?(track|album|playlist)/(\d+)""")
private val APPLE_RE = Regex("""music\.apple\.com/(?:[a-z]{2}/)?(album|song)/[^/\s]+/(?:id)?(\d+)""")
private val SOUNDCLOUD_RE =
    Regex("""(?:https?://)?(?:www\.|m\.|on\.)?soundcloud\.com/[^\s"'<>]+""")
private val YOUTUBE_RE =
    Regex("""(?:https?://)?(?:music\.|www\.|m\.)?(?:youtube\.com/(?:watch\?|playlist\?|shorts/|live/|embed/|v/)|youtu\.be/)[^\s"'<>]*""")

/** Routing order per SPEC 2.1: Deezer, Apple, SoundCloud, YouTube, Spotify. */
fun parseCatalogUrl(text: String): ParsedUrl? {
    DEEZER_RE.find(text)?.let { return ParsedUrl.Deezer(it.groupValues[1], it.groupValues[2]) }
    APPLE_RE.find(text)?.let { m ->
        val trackId = APPLE_TRACK_ID_RE.find(text)?.groupValues?.get(1)
        return ParsedUrl.Apple(m.groupValues[1], m.groupValues[2], trackId)
    }
    SOUNDCLOUD_RE.find(text)?.let { return ParsedUrl.SoundCloud(normalizeUrlToken(it.value)) }
    YOUTUBE_RE.find(text)?.let { return ParsedUrl.YouTube(canonicalYouTubeUrl(normalizeUrlToken(it.value))) }
    SPOTIFY_RE.find(text)?.let { return ParsedUrl.Spotify(it.groupValues[1], it.groupValues[2]) }
    return null
}

private fun normalizeUrlToken(token: String): String {
    val trimmed = token.trimEnd('.', ',', ')', ']', '}', '!', '?', ';', ':')
    return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
    else "https://$trimmed"
}

private val SUPPORTED_PATTERNS = listOf(
    Regex("""open\.spotify\.com/(intl-[a-zA-Z-]+/)?(track|album|playlist)/"""),
    Regex("""deezer\.com/([a-z]{2}/)?(track|album|playlist)/\d+"""),
    Regex("""music\.apple\.com/([a-z]{2}/)?(album|song)/"""),
    Regex("""(music\.|www\.|m\.)?(youtube\.com/(watch|playlist|shorts|live|embed|v)|youtu\.be/)"""),
    Regex("""(www\.|m\.|on\.)?soundcloud\.com/."""),
)

fun isSupportedCatalogUrl(text: String): Boolean =
    SUPPORTED_PATTERNS.any { it.containsMatchIn(text) }

// ---------------------------------------------------------------------------
// Download matching. Duration closeness is required, then title,
// channel and variant scoring decide, so a remix with the official
// duration no longer beats the official track.
// ---------------------------------------------------------------------------

const val MAX_DURATION_DRIFT_SEC = 20

fun <T> pickByDuration(
    entries: List<T>,
    targetSec: Int?,
    url: (T) -> String,
    durationSec: (T) -> Int?,
    exclude: Set<String> = emptySet(),
): T? {
    if (entries.isEmpty()) return null
    // Excluded means that URL already failed. Re-picking it just fails
    // again, so an all-excluded list returns null and the caller moves
    // to the next source.
    val usable = entries.filter { url(it) !in exclude }
    if (usable.isEmpty()) return null
    if (targetSec == null || targetSec <= 0) return usable.first()
    var best: T? = null
    var bestDrift = Int.MAX_VALUE
    for (entry in usable) {
        val d = durationSec(entry) ?: continue
        if (d <= 0) continue
        val drift = kotlin.math.abs(d - targetSec)
        if (drift <= MAX_DURATION_DRIFT_SEC && drift < bestDrift) {
            best = entry
            bestDrift = drift
        }
    }
    return best ?: usable.first()
}

/**
 * Artist gate. Title agreement alone is never enough when the
 * catalog artist is known: "Time Will Tell" by Poppy downloaded
 * Bob Marley's "Time Will Tell" because the old gate accepted an
 * exact title from any artist. A candidate now counts only when a
 * requested artist, lead or featured, appears in the candidate
 * artist or channel field, or in the candidate title itself (the
 * usual "Artist - Title (Official Audio)" upload shape). Names
 * compare through [squash], so accents and punctuation fold away:
 * Michael Bublé matches Michael Buble, and a featured credit such
 * as "Poppy, Amy Lee, Courtney LaPlante" matches a Poppy request.
 */
private val ARTIST_SPLIT_RE = Regex(
    """(?i)\s*(?:,|;|/|\u060C|&|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b)\s*""",
)

private val UNKNOWN_ARTISTS = setOf(
    "unknown", "unknown artist", "various artists", "va", "artist",
)

/** Requested artist names, whole and split into lead and featured. */
fun requestedArtists(catalogArtists: List<String>): List<String> {
    val names = LinkedHashSet<String>()
    for (raw in catalogArtists) {
        val whole = squash(raw)
        if (whole.isBlank() || whole in UNKNOWN_ARTISTS) continue
        names += whole
        for (part in raw.split(ARTIST_SPLIT_RE)) {
            val name = squash(part)
            if (name.isNotBlank() && name !in UNKNOWN_ARTISTS) names += name
        }
    }
    return names.toList()
}

private fun artistInField(artist: String, field: String, spaceless: Boolean): Boolean {
    if (artist.isBlank() || field.isBlank()) return false
    if (containsPhrase(field, artist)) return true
    // Channel handles squash names together: AlanWalkerVEVO cleans
    // to alanwalker, thatpoppy carries poppy. Only the artist field
    // gets the spaceless test, never the title, so a title word
    // that merely contains the name cannot pass.
    return spaceless &&
        field.replace(" ", "").contains(artist.replace(" ", ""))
}

/** True when no artist is requested, or one requested artist matches. */
fun artistMatches(
    catalogArtists: List<String>,
    candidateArtist: String?,
    candidateTitle: String,
): Boolean {
    val requested = requestedArtists(catalogArtists)
    if (requested.isEmpty()) return true
    val artistField = squash(cleanUploader(candidateArtist))
    val titleField = squash(candidateTitle)
    return requested.any { artist ->
        artistInField(artist, artistField, spaceless = true) ||
            artistInField(artist, titleField, spaceless = false)
    }
}

private fun titleAgrees(catalogTitle: String, candidateTitle: String): Boolean {
    val catalog = squash(stripTitleDecorations(catalogTitle))
    val candidate = squash(candidateTitle)
    if (catalog.isBlank() || candidate.isBlank()) return false
    if (candidate.contains(catalog) || catalog.contains(candidate)) return true
    val catalogWords = catalog.split(' ').filter { it.length > 2 }.toSet()
    if (catalogWords.isEmpty()) return false
    val candidateWords = candidate.split(' ').toSet()
    val shared = catalogWords.count { it in candidateWords }
    return shared.toDouble() / catalogWords.size >= 0.7
}

/**
 * Why a candidate is not the catalog track, or null when it is.
 * Every source (JioSaavn, SoundCloud, Audius, Piped, Invidious,
 * InnerTube, yt-dlp search) runs candidates through this gate, so
 * a same-title different-artist hit is rejected everywhere, and
 * the caller logs the reason instead of silently taking it.
 */
fun matchRejectionReason(
    catalogTitle: String,
    catalogArtists: List<String>,
    targetSec: Int?,
    candidateTitle: String,
    candidateArtist: String?,
    candidateDurationSec: Int?,
): String? {
    if (!artistMatches(catalogArtists, candidateArtist, candidateTitle)) {
        return "artist mismatch: want " +
            catalogArtists.joinToString(", ").ifBlank { "?" } +
            " got ${candidateArtist?.ifBlank { null } ?: "?"}"
    }
    if (!titleAgrees(catalogTitle, candidateTitle)) {
        return "title mismatch: want $catalogTitle got $candidateTitle"
    }
    if (targetSec != null && targetSec > 0 &&
        candidateDurationSec != null && candidateDurationSec > 0 &&
        kotlin.math.abs(candidateDurationSec - targetSec) > 25
    ) {
        return "duration drift ${candidateDurationSec - targetSec}s " +
            "(want ${targetSec}s got ${candidateDurationSec}s)"
    }
    // Never accept a teaser as the song. A 30 second clip is how Apple
    // Music and Deezer previews, SoundCloud policy snippets and
    // "full song snippet" uploads sound, and the user hears it as a
    // broken track. The check runs even when the catalog duration is
    // unknown, because the length is the whole problem there.
    if (candidateDurationSec != null && candidateDurationSec > 0) {
        val wanted = targetSec?.takeIf { it > 0 }
        if (isPreviewSizedLength(candidateDurationSec, wanted)) {
            return "preview-length candidate ${candidateDurationSec}s" +
                (wanted?.let { " (want ${wanted}s)" } ?: "")
        }
    }
    return null
}

/** Durations a real song is never this short: a preview or a snippet. */
const val MIN_FULL_TRACK_SEC = 55

/**
 * True when a candidate is a teaser rather than a song. Below
 * [MIN_FULL_TRACK_SEC] nothing is a real track, and a candidate that is
 * far shorter than the catalog duration (less than 60% of it, with at
 * least a 25 second gap) is a snippet even when it passes the 55 second
 * floor, such as a 60 second cut of a 4 minute song.
 */
fun isPreviewSizedLength(candidateSec: Int, targetSec: Int?): Boolean {
    if (candidateSec <= 0) return false
    if (candidateSec < MIN_FULL_TRACK_SEC) return true
    if (targetSec != null && targetSec > 0) {
        val ratio = candidateSec.toDouble() / targetSec.toDouble()
        if (ratio < 0.6 && targetSec - candidateSec >= 25) return true
    }
    return false
}

/**
 * A played or downloaded stream that is dramatically shorter than the
 * catalog duration is a preview or a truncated download, not the song.
 * Used after the fact (the player knows the real length only once the
 * data source opens) and before a file is accepted.
 */
fun isTruncatedAudio(actualSec: Int?, expectedSec: Int?): Boolean {
    val actual = actualSec?.takeIf { it > 0 } ?: return false
    val expected = expectedSec?.takeIf { it > 0 } ?: return false
    if (expected < MIN_FULL_TRACK_SEC) return false
    if (actual >= expected - 20) return false
    return actual < expected * 0.7
}

/**
 * Search phrasings for alternative catalogs, best first. JioSaavn is
 * order sensitive: "Poppy new way out" returns no Poppy rows, while
 * "new way out Poppy" returns the exact 202 second track. The same
 * held for Poppy's All The Things She Said cover, whose first phrasing
 * returned only t.A.T.u. rows and was correctly rejected by the gate.
 */
fun sourceQueryVariants(query: String, title: String, artists: List<String>): List<String> {
    val artistLine = artists.filter { it.isNotBlank() }.joinToString(" ")
    return listOf(
        listOf(title, artistLine).filter { it.isNotBlank() }.joinToString(" "),
        query,
        title,
        listOf(artistLine, title).filter { it.isNotBlank() }.joinToString(" "),
    ).map { it.trim() }.filter { it.isNotBlank() }.distinctBy { squash(it) }
}

/** Order cached rows by the current id list, dropping removed ids. */
fun <T> orderByIds(ids: List<String>, items: List<T>, id: (T) -> String): List<T> {
    val byId = items.associateBy(id)
    return ids.mapNotNull { byId[it] }
}

fun acceptsMatch(
    catalogTitle: String,
    catalogArtists: List<String>,
    targetSec: Int?,
    candidateTitle: String,
    candidateArtist: String?,
    candidateDurationSec: Int?,
): Boolean = matchRejectionReason(
    catalogTitle, catalogArtists, targetSec,
    candidateTitle, candidateArtist, candidateDurationSec,
) == null

/**
 * Variant words that mark a different recording than the catalog track.
 * Penalized only when the catalog title itself does not contain the
 * word, so a track genuinely called "Alone (Remix)" still matches its
 * remix, while "Alone" by Alan Walker no longer downloads a remix that
 * merely shares the official duration.
 */
private val VARIANT_PHRASES = listOf(
    "remix", "live", "cover", "nightcore", "sped up", "slowed",
    "reverb", "mashup", "bootleg", "karaoke", "instrumental",
    "8d audio", "bass boosted", "extended mix", "piano version",
    "acoustic version", "tribute", "in the style of",
)

private fun containsPhrase(squashed: String, phrase: String): Boolean =
    (" $squashed ").contains(" $phrase ")

/**
 * Score one search candidate against the catalog track. Duration
 * closeness is required, but it no longer decides alone: variant
 * titles are heavily penalized, official and Topic channels and exact
 * title matches are rewarded, view count breaks ties.
 */
fun matchScore(
    catalogTitle: String,
    catalogArtists: List<String>,
    targetSec: Int?,
    candidateTitle: String,
    candidateChannel: String?,
    candidateDurationSec: Int?,
    candidateViewCount: Long?,
): Double {
    val catalog = squash(catalogTitle)
    val title = squash(candidateTitle)
    val channel = squash(candidateChannel.orEmpty())
    val artists = catalogArtists.map { squash(it) }.filter { it.isNotBlank() }
    var score = 100.0

    if (targetSec != null && targetSec > 0) {
        val drift = candidateDurationSec?.takeIf { it > 0 }
            ?.let { kotlin.math.abs(it - targetSec) }
        score -= when {
            drift == null -> 25.0
            drift <= 2 -> 0.0
            drift <= MAX_DURATION_DRIFT_SEC -> drift * 1.2
            drift <= 45 -> 24.0 + (drift - MAX_DURATION_DRIFT_SEC) * 1.5
            else -> 80.0 + drift
        }
    }

    var variantPenalty = 0.0
    for (phrase in VARIANT_PHRASES) {
        if (containsPhrase(title, phrase) && !containsPhrase(catalog, phrase)) {
            variantPenalty += 45.0
        }
    }
    score -= minOf(variantPenalty, 90.0)

    // Official channel signals.
    when {
        channel.endsWith(" topic") || channel == "topic" -> score += 40.0
        artists.any { it.isNotBlank() && channel == it } -> score += 35.0
        artists.any { it.isNotBlank() && channel.contains(it) } -> score += 22.0
    }
    if (channel.contains("vevo")) score += 25.0
    if (title.contains("official audio") || title.contains("official video") ||
        title.contains("official music video")
    ) {
        score += 12.0
    }

    // Title and artist agreement.
    val bareTitle = artists.fold(title) { acc, artist ->
        acc.removePrefix("$artist ").trim()
    }
    when {
        bareTitle == catalog && catalog.isNotBlank() -> score += 30.0
        catalog.isNotBlank() && title.contains(catalog) -> score += 15.0
        catalog.isNotBlank() && catalog.split(' ').all { it in title } -> score += 6.0
    }
    if (artists.any { it.isNotBlank() && title.contains(it) }) score += 10.0

    // Artist agreement decides between same-title recordings. The
    // gate in pickBestMatch rejects a mismatch outright; the score
    // penalty keeps any ungated caller from ranking Bob Marley's
    // "Time Will Tell" above Poppy's on title and duration alone.
    if (requestedArtists(catalogArtists).isNotEmpty()) {
        if (artistMatches(catalogArtists, candidateChannel, candidateTitle)) {
            score += 35.0
        } else {
            score -= 200.0
        }
    }

    // Popularity tiebreaker, capped so a viral remix cannot outscore
    // the official upload on views alone.
    val views = candidateViewCount?.takeIf { it > 0 }
    if (views != null) {
        score += minOf(10.0, kotlin.math.log10(views.toDouble()))
    }
    return score
}

/**
 * Pick the best matching candidate by [matchScore] across every
 * result, not the first plausible one. Candidates that fail the
 * match gate (wrong artist, wrong title, duration far off) are
 * rejected and logged with the reason, so a same-title recording
 * by another artist can never win. Candidates far from the
 * catalog duration are excluded when any candidate is close, so
 * duration closeness stays required, not just preferred.
 */
fun <T> pickBestMatch(
    entries: List<T>,
    catalogTitle: String,
    catalogArtists: List<String>,
    targetSec: Int?,
    url: (T) -> String,
    title: (T) -> String,
    channel: (T) -> String?,
    durationSec: (T) -> Int?,
    viewCount: (T) -> Long?,
    exclude: Set<String> = emptySet(),
    log: ((String) -> Unit)? = null,
): T? {
    val usable = entries.filter { url(it) !in exclude }.filter { entry ->
        val reason = matchRejectionReason(
            catalogTitle = catalogTitle,
            catalogArtists = catalogArtists,
            targetSec = targetSec,
            candidateTitle = title(entry),
            candidateArtist = channel(entry),
            candidateDurationSec = durationSec(entry),
        )
        if (reason != null) {
            log?.invoke(
                "match rejected title=${title(entry)} " +
                    "artist=${channel(entry) ?: "?"} reason=$reason",
            )
        }
        reason == null
    }
    if (usable.isEmpty()) return null
    val pool = if (targetSec != null && targetSec > 0) {
        val close = usable.filter { entry ->
            val d = durationSec(entry)
            d != null && d > 0 &&
                kotlin.math.abs(d - targetSec) <= MAX_DURATION_DRIFT_SEC
        }
        val near = usable.filter { entry ->
            val d = durationSec(entry)
            d != null && d > 0 && kotlin.math.abs(d - targetSec) <= 45
        }
        when {
            close.isNotEmpty() -> close
            near.isNotEmpty() -> near
            else -> usable
        }
    } else {
        usable
    }
    return pool.maxByOrNull { entry ->
        matchScore(
            catalogTitle = catalogTitle,
            catalogArtists = catalogArtists,
            targetSec = targetSec,
            candidateTitle = title(entry),
            candidateChannel = channel(entry),
            candidateDurationSec = durationSec(entry),
            candidateViewCount = viewCount(entry),
        )
    }
}

// ---------------------------------------------------------------------------
// YouTube title and uploader cleaning (SPEC 3.5)
// ---------------------------------------------------------------------------

private val NOISE_SUFFIX_RE = Regex(
    """[\s\-\u2013\u2014|]*[\(\[|]?\s*(official\s+(music\s+)?(video|audio|visualizer|lyric\s+video)|lyrics?(\s+video)?|audio|visualizer|visualiser|videoclip|clip\s+officiel|hd|hq|4k|full\s+album)\s*[\)\]|]?\s*$""",
    RegexOption.IGNORE_CASE,
)

fun cleanYtTitle(raw: String): String {
    var title = raw.trim()
    repeat(3) {
        val cleaned = NOISE_SUFFIX_RE.replace(title, "").trim().trimEnd('-', '\u2013', '\u2014', '|', ' ')
        if (cleaned.isEmpty() || cleaned == title) return title.ifEmpty { raw.trim() }
        title = cleaned
    }
    return title.ifEmpty { raw.trim() }
}

fun cleanUploader(raw: String?): String {
    var name = raw.orEmpty().trim()
    if (name.endsWith(" - Topic", ignoreCase = true)) {
        name = name.dropLast(" - Topic".length).trim()
    }
    if (name.endsWith("VEVO", ignoreCase = true) && name.length > 4) {
        name = name.dropLast(4).trim()
    }
    return name
}

/** Returns artist to title, preferring an "Artist - Title" split (SPEC 3.5). */
fun splitArtistTitle(rawTitle: String, artistCandidate: String?): Pair<String, String> {
    val cleaned = cleanYtTitle(rawTitle)
    val idx = cleaned.indexOf(" - ")
    if (idx > 0) {
        val left = cleaned.substring(0, idx).trim()
        val right = cleaned.substring(idx + 3).trim()
        if (left.isNotEmpty() && right.isNotEmpty()) return left to right
    }
    // Empty sentinel, never a display word: the UI localizes blank artist
    // and title at render time.
    val artist = cleanUploader(artistCandidate)
    return artist to cleaned
}

// ---------------------------------------------------------------------------
// Lyrics helpers (SPEC 10.4, 10.6)
// ---------------------------------------------------------------------------

private val QUALIFIER =
    """(?:feat\.?|ft\.?|with|remaster(?:ed)?|live|acoustic|radio\s+edit|single\s+version|album\s+version|bonus\s+track|deluxe|explicit|mono|stereo)"""
private val DECORATION_PAREN_RE = Regex(
    """\s*[\(\[][^)\]]*\b$QUALIFIER\b[^)\]]*[\)\]]\s*$""", RegexOption.IGNORE_CASE,
)
private val DECORATION_DASH_RE = Regex(
    """\s+-\s+(?:\d{4}\s+)?$QUALIFIER\b.*$""", RegexOption.IGNORE_CASE,
)

fun stripTitleDecorations(title: String): String {
    var result = title.trim()
    repeat(3) {
        val next = DECORATION_DASH_RE.replace(DECORATION_PAREN_RE.replace(result, ""), "")
            .trim().trimEnd('-', '\u2013', '\u2014', ' ')
        if (next.isEmpty() || next == result) return result.ifEmpty { title.trim() }
        result = next
    }
    return result.ifEmpty { title.trim() }
}

fun primaryArtist(artist: String): String {
    var result = artist.trim()
    for (sep in listOf(",", " & ", " feat. ", " ft. ", " featuring ", " x ", " with ")) {
        val idx = result.indexOf(sep, ignoreCase = true)
        if (idx > 0) result = result.substring(0, idx).trim()
    }
    return result.ifEmpty { artist.trim() }
}

private fun hasArabicScript(s: String): Boolean = s.any {
    it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\u08A0'..'\u08FF'
}

private fun hasLatin(s: String): Boolean = s.any { it in 'a'..'z' || it in 'A'..'Z' }

private val ARABIC_SCRIPT_RE =
    Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]+")
private val WHITESPACE_RE = Regex("\\s+")
private val LRC_META_RE = Regex("^\\[[a-zA-Z]+:")
private val APPLE_TRACK_ID_RE = Regex("[?&]i=(\\d+)")

/** Latin half of a mixed-script string, or the string itself (SPEC 10.4). */
fun latinPart(s: String): String {
    if (!hasArabicScript(s) || !hasLatin(s)) return s.trim()
    val stripped = s.replace(
        ARABIC_SCRIPT_RE, " ",
    ).replace(WHITESPACE_RE, " ")
    return stripped.trim(' ', '-', '\u2013', '\u2014', ',')
}

/**
 * LRCLIB search variants as (artist, title) pairs, most likely first,
 * deduplicated, capped at 4 (SPEC 10.4). Title-only variant only when the
 * duration is known and the artist is Arabic-script with a Latin title.
 */
fun lyricsVariants(artist: String, title: String, durationKnown: Boolean): List<Pair<String, String>> {
    val cleanTitle = title.trim()
    if (cleanTitle.isEmpty()) return emptyList()
    val stripped = stripTitleDecorations(cleanTitle)
    val primary = primaryArtist(artist)
    val variants = mutableListOf<Pair<String, String>>()
    fun add(a: String, t: String) {
        val pair = a.trim() to t.trim()
        if (pair.second.isNotEmpty() && pair !in variants) variants.add(pair)
    }
    add(artist, cleanTitle)
    add(artist, stripped)
    add(primary, stripped)
    when {
        hasArabicScript(cleanTitle) && hasLatin(cleanTitle) ->
            add(latinPart(primary), latinPart(stripped))
        hasArabicScript(artist) && hasLatin(artist) ->
            add(latinPart(primary), stripped)
    }
    if (durationKnown && hasArabicScript(artist) && !hasArabicScript(stripped)) {
        add("", stripped)
    }
    return variants.take(4)
}

private val LRC_TIME_RE = Regex("""\[(\d+):(\d{1,2})(?::(\d{1,2}))?(?:[.:](\d{1,3}))?\]""")
private val LRC_OFFSET_RE = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)

fun parseLrc(text: String): List<LrcLine> {
    if (text.isBlank()) return emptyList()
    val offsetMs = LRC_OFFSET_RE.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val lines = mutableListOf<LrcLine>()
    for (rawLine in text.lineSequence()) {
        val stamps = LRC_TIME_RE.findAll(rawLine).toList()
        if (stamps.isEmpty()) continue
        val content = LRC_TIME_RE.replace(rawLine, "").trim()
        for (stamp in stamps) {
            val g = stamp.groupValues
            val hasHours = g[3].isNotEmpty()
            val hours = if (hasHours) g[1].toLong() else 0L
            val minutes = if (hasHours) g[2].toLong() else g[1].toLong()
            val seconds = if (hasHours) g[3].toLong() else g[2].toLong()
            val frac = g[4]
            val fracMs = when (frac.length) {
                0 -> 0L
                1 -> frac.toLong() * 100
                2 -> frac.toLong() * 10
                else -> frac.toLong()
            }
            val timeMs = ((hours * 60 + minutes) * 60 + seconds) * 1000 + fracMs - offsetMs
            lines.add(LrcLine(timeMs.coerceAtLeast(0L), content))
        }
    }
    return lines.sortedBy { it.timeMs }
}

fun stripLrcToPlain(text: String): String {
    val out = mutableListOf<String>()
    for (rawLine in text.lineSequence()) {
        if (rawLine.isBlank()) {
            out.add("")
            continue
        }
        val stripped = LRC_TIME_RE.replace(rawLine, "").trim()
        if (stripped.isEmpty()) continue
        if (LRC_META_RE.containsMatchIn(stripped)) continue
        out.add(stripped)
    }
    return out.joinToString("\n").trim()
}

fun lrcToText(lines: List<LrcLine>): String = lines.joinToString("\n") { line ->
    val totalSec = line.timeMs / 1000
    val centis = (line.timeMs % 1000) / 10
    "[%02d:%02d.%02d]%s".format(totalSec / 60, totalSec % 60, centis, line.text)
}

/** ID3 USLT language tag guess (SPEC 10.6): "fas" or "eng". */
fun lyricsLanguageTag(text: String): String {
    val letters = text.count { it.isLetter() }
    if (letters == 0) return "eng"
    val arabic = text.count {
        it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\u08A0'..'\u08FF'
    }
    return if (arabic.toDouble() / letters > 0.1) "fas" else "eng"
}

// ---------------------------------------------------------------------------
// Filenames (SPEC 7.4)
// ---------------------------------------------------------------------------

private val ILLEGAL_FILENAME_CHARS = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

fun sanitizeFilename(name: String, fallback: String = "track", maxLength: Int = 160): String {
    val replaced = buildString(name.length) {
        for (ch in name) {
            append(if (ch in ILLEGAL_FILENAME_CHARS || ch.code < 32) '_' else ch)
        }
    }
    var result = replaced.trim().trimStart('.').trim()
    while (result.endsWith('.')) result = result.dropLast(1).trimEnd()
    if (result.length > maxLength) {
        // Do not cut a surrogate pair in half: an unpaired high surrogate
        // in a display name or file name breaks MediaStore and SAF.
        var end = maxLength
        if (end > 0 && result[end - 1].isHighSurrogate()) end--
        result = result.substring(0, end).trimEnd().trimEnd('.')
    }
    return result.ifEmpty { fallback }
}

/** Duplicate stems get " (2)", " (3)" and so on, case-insensitive (SPEC 7.4). */
fun uniqueStems(stems: List<String>): List<String> {
    val used = HashSet<String>()
    return stems.map { stem ->
        var candidate = stem
        var n = 2
        while (!used.add(candidate.lowercase(Locale.ROOT))) {
            candidate = "$stem ($n)"
            n++
        }
        candidate
    }
}

fun mimeForExt(ext: String): String = when (ext.lowercase(Locale.ROOT).trimStart('.')) {
    "mp3" -> "audio/mpeg"
    "m4a", "mp4" -> "audio/mp4"
    "opus", "ogg", "oga" -> "audio/ogg"
    "webm" -> "audio/webm"
    "aac" -> "audio/aac"
    "wav" -> "audio/wav"
    "flac" -> "audio/flac"
    else -> "application/octet-stream"
}

// ---------------------------------------------------------------------------
// Error classification (SPEC 6.5, 8.4). Messages carry a "<kind>: " prefix so
// the UI can localize by kind and fall back to the English text.
// ---------------------------------------------------------------------------

private val BOT_CHECK_RE = Regex(
    """sign in to confirm you.{0,3}re not a bot|LOGIN_REQUIRED|the page needs to be reloaded""",
    RegexOption.IGNORE_CASE,
)

fun isBotCheck(message: String?): Boolean =
    message != null && BOT_CHECK_RE.containsMatchIn(message)

fun errorKind(message: String?): String {
    if (message.isNullOrBlank()) return "other"
    val m = message.lowercase(Locale.ROOT)
    return when {
        "not a bot" in m || "sign in to confirm" in m || "login_required" in m -> "bot_check"
        "certificate verify failed" in m || "certificate_verify_failed" in m -> "tls"
        "cookie" in m -> "cookies"
        listOf(
            "timed out", "timeout", "connection refused", "connection reset",
            "connection aborted", "network is unreachable", "no route to host",
            "getaddrinfo failed", "name or service not known",
            "nodename nor servname", "temporary failure in name resolution",
            "unable to download webpage", "unable to download api page",
            "remote end closed", "tunnel connection failed",
            "eof occurred in violation of protocol", "unexpected_eof",
            "could not reach", "proxyerror", "socks", "unable to resolve host",
        ).any { it in m } -> "network"
        "no space" in m || "storage" in m || "enospc" in m -> "storage"
        "ffmpeg" in m -> "encoding"
        "no results found" in m || "no audio file" in m || "no video formats" in m -> "not_found"
        else -> "other"
    }
}

// ---------------------------------------------------------------------------
// Artist disambiguation. Searching a famous name must surface the real
// artist, not empty same-name accounts. Signals: exact name, verified
// or catalog presence, followers (log scaled), albums, tracks,
// artwork, source trust, and cross-provider agreement (the same name
// appearing on Deezer, Apple and SoundCloud is almost certainly the
// real artist). Junk accounts with no followers, no albums, no tracks
// and no artwork sink, and are filtered when a strong artist exists.
// ---------------------------------------------------------------------------

fun artistScore(
    query: String,
    name: String,
    followers: Long?,
    albumCount: Int?,
    trackCount: Int?,
    verified: Boolean,
    hasArtwork: Boolean,
    source: String,
    crossProviderCount: Int,
): Double {
    val q = squash(query)
    val n = squash(name)
    var score = relevance(query, name, null, source) * 100.0
    when {
        n == q && q.isNotEmpty() -> score += 60.0
        n.startsWith(q) && q.isNotEmpty() -> score += 18.0
        q.isNotEmpty() && n.contains(q) -> score += 8.0
    }
    if (verified) score += 45.0
    val fans = followers ?: 0L
    if (fans > 0) score += kotlin.math.log10(fans.toDouble() + 1.0) * 16.0
    val albums = albumCount ?: 0
    if (albums > 0) score += minOf(albums, 40) * 1.2 + 12.0
    val tracks = trackCount ?: 0
    if (tracks > 0) score += minOf(tracks, 100) * 0.35 + 8.0
    if (hasArtwork) score += 10.0
    // Same name on several catalogs is the strongest real-artist tell.
    if (crossProviderCount > 1) score += (crossProviderCount - 1) * 28.0
    // Empty same-name account: no audience, no catalog, no face.
    val empty = fans == 0L && albums == 0 && tracks == 0 && !hasArtwork && !verified
    if (empty) score -= 90.0
    val thin = fans < 50 && albums == 0 && tracks <= 2 && !verified
    if (thin) score -= 35.0
    return score
}

fun isJunkArtist(
    followers: Long?,
    albumCount: Int?,
    trackCount: Int?,
    verified: Boolean,
    hasArtwork: Boolean,
): Boolean =
    !verified && (followers ?: 0L) < 50 && (albumCount ?: 0) == 0 &&
        (trackCount ?: 0) <= 2 && !hasArtwork

// ---------------------------------------------------------------------------
// YouTube link canonicalization and friendly errors. Shared links carry
// tracking params (si, feature, pp) that must never reach yt-dlp or the
// oEmbed lookup, and raw extractor errors (bot wall, cookie advice,
// GitHub wiki links) must never reach the user.
// ---------------------------------------------------------------------------

private val YT_ID_RE = Regex("[A-Za-z0-9_-]{6,20}")

/** Video id from watch, youtu.be, shorts, live, embed and music forms. */
fun youtubeVideoId(url: String): String? {
    val patterns = listOf(
        Regex("[?&]v=([A-Za-z0-9_-]{6,20})"),
        Regex("""youtu\.be/([A-Za-z0-9_-]{6,20})"""),
        Regex("""youtube\.com/(?:shorts|live|embed|v)/([A-Za-z0-9_-]{6,20})"""),
    )
    for (re in patterns) re.find(url)?.let { return it.groupValues[1] }
    return null
}

fun youtubePlaylistId(url: String): String? =
    Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)

/** Clean canonical link: tracking params dropped, playlist kept. */
fun canonicalYouTubeUrl(url: String): String {
    val video = youtubeVideoId(url)
    val list = youtubePlaylistId(url)
    return when {
        video != null && list != null ->
            "https://www.youtube.com/watch?v=$video&list=$list"
        video != null -> "https://www.youtube.com/watch?v=$video"
        list != null -> "https://www.youtube.com/playlist?list=$list"
        else -> url.substringBefore('?').substringBefore('&')
    }
}

fun isYouTubeBotWall(message: String?): Boolean {
    val m = message?.lowercase().orEmpty()
    return "sign in to confirm" in m || "not a bot" in m ||
        "login_required" in m || "--cookies" in m
}

/**
 * One friendly line for any link failure. Raw extractor output, cookie
 * advice and wiki URLs are stripped; the user only learns what to do.
 */
fun friendlyLinkError(message: String?): String {
    val m = message.orEmpty()
    return when {
        isYouTubeBotWall(m) || "youtube blocked that link" in m.lowercase() ->
            "YouTube blocked that link on this connection. " +
                "Sonova tried other sources and could not find the track. " +
                "Search the song name instead."
        "private" in m.lowercase() || "unavailable" in m.lowercase() ->
            "That video is private or unavailable."
        "age-restricted" in m.lowercase() || "age restricted" in m.lowercase() ||
            "confirm your age" in m.lowercase() ->
            "That video is age restricted and cannot be opened here."
        else ->
            "Could not open that link. Check it, or search the song name instead."
    }
}
