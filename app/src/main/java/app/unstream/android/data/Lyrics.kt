package app.unstream.android.data

import app.unstream.android.core.Lyrics
import app.unstream.android.core.LyricsOutcome
import app.unstream.android.core.Track
import okhttp3.HttpUrl
import org.json.JSONArray
import org.json.JSONObject

/**
 * LRCLIB first (plain plus synced), lyrics.ovh last (plain only, unverifiable,
 * so length is the only quality signal). SPEC 10.1 and 10.3.
 *
 * Cache keeps the three states apart: found is kept for the process life,
 * absent (every source answered, none has it) for 7 days, unreachable (a
 * source failed to answer) for 15 minutes, so a bad afternoon is never cached
 * as a week of no lyrics. A per-source circuit breaker skips a source after
 * 3 consecutive failures for 15 minutes, which stops album downloads paying
 * a full timeout per track on a blocked source.
 */
class LyricsFetcher(private val http: HttpClient) {

    private sealed class Outcome {
        data class Found(val lyrics: Lyrics) : Outcome()
        object Absent : Outcome()
        object Unreachable : Outcome()
    }

    private data class CacheEntry(val outcome: Outcome, val atMs: Long)

    // Access ordered and capped: found lyrics used to be kept for the whole
    // process life with no bound.
    private val cache = LinkedHashMap<String, CacheEntry>(32, 0.75f, true)
    private val failures = HashMap<String, Int>()
    private val skipUntilMs = HashMap<String, Long>()

    suspend fun lyrics(track: Track): Lyrics? =
        (outcome(track) as? LyricsOutcome.Found)?.lyrics

    /** Typed result so absent and unreachable never collapse into one. */
    suspend fun outcome(track: Track): LyricsOutcome {
        val artist = track.artistLine
        // Duration disambiguates live/radio edits of the same song, and the
        // source keeps a radio station's placeholder title out of the cache.
        val duration = track.durationSec?.takeIf { it > 0 }?.let { "|$it" }.orEmpty()
        val key = squash("${track.source.name}:$artist - ${track.title}$duration")
        synchronized(cache) {
            cache[key]?.let { entry ->
                val age = System.currentTimeMillis() - entry.atMs
                val fresh = when (entry.outcome) {
                    is Outcome.Found -> true
                    Outcome.Absent -> age < 7L * 24 * 3600 * 1000
                    Outcome.Unreachable -> age < 15L * 60 * 1000
                }
                if (fresh) {
                    return entry.outcome.toPublic()
                }
            }
        }

        var degraded = false
        val sources: List<Pair<String, suspend () -> Lyrics?>> = listOf(
            "lrclib" to { lrclib(track) },
            "lyrics-ovh" to { lyricsOvh(track) },
        )
        for ((name, fetch) in sources) {
            if (isSkipped(name)) {
                degraded = true
                continue
            }
            try {
                val found = fetch()
                recordSuccess(name)
                if (found != null) {
                    putCache(key, Outcome.Found(found))
                    return LyricsOutcome.Found(found)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                recordFailure(name)
                degraded = true
            }
        }
        val outcome = if (degraded) Outcome.Unreachable else Outcome.Absent
        putCache(key, outcome)
        return outcome.toPublic()
    }

    private fun Outcome.toPublic(): LyricsOutcome = when (this) {
        is Outcome.Found -> LyricsOutcome.Found(lyrics)
        Outcome.Absent -> LyricsOutcome.Absent
        Outcome.Unreachable -> LyricsOutcome.Unreachable
    }

    private fun putCache(key: String, outcome: Outcome) {
        synchronized(cache) {
            cache[key] = CacheEntry(outcome, System.currentTimeMillis())
            while (cache.size > MAX_CACHE_ENTRIES) {
                cache.remove(cache.keys.first())
            }
        }
    }

    private companion object {
        const val MAX_CACHE_ENTRIES = 64
    }

    private fun isSkipped(source: String): Boolean = synchronized(cache) {
        (skipUntilMs[source] ?: 0L) > System.currentTimeMillis()
    }

    private fun recordSuccess(source: String) = synchronized(cache) {
        failures[source] = 0
        skipUntilMs.remove(source)
    }

    private fun recordFailure(source: String) = synchronized(cache) {
        val count = (failures[source] ?: 0) + 1
        failures[source] = count
        if (count >= 3) {
            skipUntilMs[source] = System.currentTimeMillis() + 15L * 60 * 1000
            failures[source] = 0
        }
    }

    private val lrclibHeaders = mapOf(
        "User-Agent" to "Unstream/1.0 (Android)",
        "Accept" to "application/json",
    )

    private fun toLyrics(plain: String?, syncedText: String?): Lyrics? {
        val synced = syncedText?.let { parseLrc(it) }.orEmpty()
        val plainText = plain?.trim()?.ifEmpty { null }
            ?: syncedText?.let { stripLrcToPlain(it) }?.ifEmpty { null }
        if (plainText == null && synced.isEmpty()) return null
        return Lyrics(plain = plainText, synced = synced)
    }

    private suspend fun lrclib(track: Track): Lyrics? {
        val artist = track.artistLine
        val duration = track.durationSec
        // Exact lookup only when duration is known, /get rejects it missing.
        if (duration != null && duration > 0) {
            val params = mutableMapOf(
                "artist_name" to artist,
                "track_name" to track.title,
                "duration" to duration.toString(),
            )
            track.album?.takeIf { it.isNotBlank() }?.let { params["album_name"] = it }
            val result = http.get(
                httpUrl("https://lrclib.net/api/get", params), lrclibHeaders, timeoutSec = 5,
            )
            when {
                result.isSuccessful -> {
                    val json = JSONObject(result.body)
                    toLyrics(json.s("plainLyrics"), json.s("syncedLyrics"))?.let { return it }
                }
                result.code == 404 -> Unit // real miss, fall through to search
                else -> throw ProviderException("other: LRCLIB returned HTTP ${result.code}")
            }
        }
        // Fuzzy search over query variants, best hit per variant.
        for ((variantArtist, variantTitle) in
            lyricsVariants(artist, track.title, durationKnown = duration != null)) {
            val params = mutableMapOf("track_name" to variantTitle)
            if (variantArtist.isNotBlank()) params["artist_name"] = variantArtist
            val result = http.get(
                httpUrl("https://lrclib.net/api/search", params), lrclibHeaders, timeoutSec = 5,
            )
            if (!result.isSuccessful) {
                throw ProviderException("other: LRCLIB returned HTTP ${result.code}")
            }
            val items = try {
                JSONArray(result.body).objects()
            } catch (e: Exception) {
                emptyList()
            }
            pickBest(items, variantArtist, variantTitle, duration)?.let { return it }
        }
        return null
    }

    private fun pickBest(
        items: List<JSONObject>,
        variantArtist: String,
        variantTitle: String,
        durationSec: Int?,
    ): Lyrics? {
        var best: Lyrics? = null
        var bestScore: Pair<Int, Int>? = null
        for (item in items) {
            val lyrics = toLyrics(item.s("plainLyrics"), item.s("syncedLyrics")) ?: continue
            val exact = squash(item.s("name").orEmpty()) == squash(variantTitle) &&
                (variantArtist.isBlank() ||
                    squash(item.s("artistName").orEmpty()) == squash(variantArtist))
            val itemDuration = item.d("duration")?.toInt()
            val drift = if (durationSec != null && itemDuration != null) {
                kotlin.math.abs(itemDuration - durationSec)
            } else {
                0
            }
            if (durationSec != null && itemDuration != null) {
                if (exact && drift > 90) continue
                if (!exact && drift > 60) continue
            }
            val score = (if (exact) 0 else 1) to drift
            if (bestScore == null ||
                score.first < bestScore.first ||
                (score.first == bestScore.first && score.second < bestScore.second)
            ) {
                best = lyrics
                bestScore = score
            }
        }
        return best
    }

    private suspend fun lyricsOvh(track: Track): Lyrics? {
        val candidates = listOf(primaryArtist(track.artistLine), track.artistLine)
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        for (artist in candidates) {
            val url = HttpUrl.Builder()
                .scheme("https").host("api.lyrics.ovh")
                .addPathSegment("v1").addPathSegment(artist).addPathSegment(track.title)
                .build()
            val result = http.get(
                url,
                mapOf("User-Agent" to "Unstream/1.0 (Android)", "Accept" to "application/json"),
                timeoutSec = 5,
            )
            when {
                result.isSuccessful -> {
                    val text = try {
                        JSONObject(result.body).s("lyrics")
                    } catch (e: Exception) {
                        null
                    }
                    // Short answers are near-always junk (SPEC 10.3).
                    if (text != null && text.trim().length >= 120) {
                        return Lyrics(plain = text.trim(), synced = emptyList())
                    }
                }
                result.code == 404 -> Unit
                else -> throw ProviderException("other: lyrics.ovh returned HTTP ${result.code}")
            }
        }
        return null
    }
}
