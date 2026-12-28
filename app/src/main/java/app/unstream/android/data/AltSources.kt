package app.unstream.android.data

import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Alternative full-stream sources for networks where YouTube's player
 * endpoint bot-walls the exit IP. Measured on device Dec 2026: search
 * pages answer, every InnerTube client returns LOGIN_REQUIRED
 * "Sign in to confirm you're not a bot", yt-dlp gets the same wall.
 * Retrying YouTube harder does not help; other catalogs do.
 *
 * Sources, ordered by measured reliability and speed:
 *  - JioSaavn (unofficial API wrappers): exact catalog matches for
 *    Western tracks, 320 kbps m4a on saavncdn, range requests answer
 *    206. Search plus stream in one call, under two seconds.
 *  - Audius: open API, no key, direct stream endpoint. Catalog is
 *    independent artists, so mainstream tracks often miss, but a hit
 *    is a clean full stream.
 *  - Piped and Invidious instances: YouTube through someone else's
 *    exit, so the bot wall applies to their IP, not the user's.
 *    Instance health churns constantly; these are opportunistic race
 *    entrants with short timeouts, never the plan.
 *
 * Everything races in parallel and the first verified hit wins.
 * A hit must pass the match gate (title agreement and duration
 * closeness when known) so a fast wrong remix cannot beat a slower
 * correct track. Every source logs one timestamped line through the
 * caller's log so the play report shows the whole race.
 */
object AltSources {

    data class Hit(
        val source: String,
        val url: String,
        val title: String,
        val artist: String?,
        val durationSec: Int?,
        val bitrateKbps: Int?,
        val mimeType: String,
    )

    // Strong HTTP sources answer in 1-4s. Anything slower falls through
    // to yt-dlp rather than delaying playback on a dead mirror.
    private const val RACE_TIMEOUT_MS = 5_000L
    private const val STAGGER_MS = 1_500L

    private fun isWebUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("http://", ignoreCase = true)
        ) return false
        return runCatching { java.net.URI(trimmed).host }.getOrNull()?.isNotBlank() == true
    }

    /**
     * Race all sources plus caller supplied entrants (SoundCloud,
     * InnerTube) and return the first hit. Entrants in [immediate]
     * start at once; the built-in long shots start after a short
     * stagger so they only spend network when the strong sources
     * have not already won. Losers are cancelled.
     */
    suspend fun race(
        http: HttpClient,
        query: String,
        title: String,
        artists: List<String>,
        durationSec: Int?,
        maxKbps: Int,
        log: (String) -> Unit,
        immediate: List<Pair<String, suspend () -> Hit?>> = emptyList(),
    ): Hit? {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val entrants = mutableListOf<Deferred<Hit?>>()
            fun enter(
                name: String,
                staggerMs: Long,
                block: suspend () -> Hit?,
            ) {
                entrants += scope.async {
                    if (staggerMs > 0) delay(staggerMs)
                    val started = System.currentTimeMillis()
                    log("race $name: start")
                    val hit = try {
                        block()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        log(
                            "race $name: error ${e.javaClass.simpleName} " +
                                "${e.message?.take(100)} ms=${System.currentTimeMillis() - started}",
                        )
                        null
                    }
                    if (hit != null) {
                        log(
                            "race $name: HIT title=${hit.title} " +
                                "artist=${hit.artist ?: "?"} kbps=${hit.bitrateKbps ?: 0} " +
                                "ms=${System.currentTimeMillis() - started}",
                        )
                    } else {
                        log("race $name: nothing ms=${System.currentTimeMillis() - started}")
                    }
                    hit
                }
            }
            enter("jiosaavn", 0) {
                jioSaavn(http, query, title, artists, durationSec, maxKbps, log)
            }
            immediate.forEach { (name, block) -> enter(name, 0, block) }
            enter("audius", STAGGER_MS) {
                audius(http, query, title, artists, durationSec, log)
            }

            val pending = entrants.toMutableList()
            return withTimeoutOrNull(RACE_TIMEOUT_MS) {
                while (pending.isNotEmpty()) {
                    val done = select<Deferred<Hit?>> {
                        pending.forEach { deferred ->
                            deferred.onAwait { deferred }
                        }
                    }
                    pending.remove(done)
                    val hit = done.await()
                    if (hit != null) {
                        if (isWebUrl(hit.url)) return@withTimeoutOrNull hit
                        log("race ${hit.source}: refused non-web url")
                    }
                }
                null
            }
        } finally {
            scope.cancel()
        }
    }

    /**
     * Match gate, shared by every source through [acceptsMatch]:
     * artist must match the requested artist (featured credits
     * allowed), title must agree, duration must be close. Title
     * alone never passes when the artist is known, which is how
     * Poppy's "Time Will Tell" once downloaded Bob Marley's.
     */
    fun accepts(
        catalogTitle: String,
        catalogArtists: List<String>,
        targetSec: Int?,
        candidateTitle: String,
        candidateArtist: String?,
        candidateDurationSec: Int?,
    ): Boolean = acceptsMatch(
        catalogTitle, catalogArtists, targetSec,
        candidateTitle, candidateArtist, candidateDurationSec,
    )

    // -----------------------------------------------------------------
    // JioSaavn unofficial wrappers. The primary answered exact
    // catalog matches at 320 kbps m4a in under two seconds; the
    // second is a slower mirror kept as failover. saavn.dev was
    // unreachable when measured, so it is not listed.
    // -----------------------------------------------------------------

    private val jioBases = listOf(
        "https://jiosaavn-api-beta.vercel.app",
        "https://jiosaavn-api-privatecvc2.vercel.app",
    )

    private suspend fun jioSaavn(
        http: HttpClient,
        query: String,
        title: String,
        artists: List<String>,
        durationSec: Int?,
        maxKbps: Int,
        log: (String) -> Unit,
    ): Hit? {
        // Query order decides whether JioSaavn returns the artist at
        // all. Try title first, then the caller's phrasing, then title
        // alone, stopping at the first gated pick. The two mirrors
        // serve the same catalog; once one answers a variant, an
        // empty or gated result moves to the next variant instead of
        // asking the other mirror the same question.
        for (variant in sourceQueryVariants(query, title, artists)) {
            val encoded = URLEncoder.encode(variant, "UTF-8")
            for (base in jioBases) {
                val result = try {
                    http.get("$base/search/songs?query=$encoded", timeoutSec = 10)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    log("jiosaavn $base error=${e.javaClass.simpleName}: ${e.message?.take(100)}")
                    continue
                }
                if (!result.isSuccessful) {
                    log("jiosaavn $base http=${result.code}")
                    continue
                }
                val rows = runCatching {
                    JSONObject(result.body).obj("data")?.arr("results")
                        ?.objects().orEmpty()
                }.getOrDefault(emptyList())
                log("jiosaavn results=${rows.size} via ${base.substringAfter("://")} query=$variant")
                val pick = pickBestMatch(
                    entries = rows,
                    catalogTitle = title,
                    catalogArtists = artists,
                    targetSec = durationSec,
                    url = { it.s("id").orEmpty() },
                    title = { decodeHtml(it.s("name").orEmpty()) },
                    channel = { jioArtist(it) },
                    durationSec = { it.s("duration")?.toIntOrNull() },
                    viewCount = { it.s("playCount")?.toLongOrNull() },
                    log = { log("jiosaavn $it") },
                ) ?: break
                val pickTitle = decodeHtml(pick.s("name").orEmpty())
                val pickArtist = jioArtist(pick)
                val pickDuration = pick.s("duration")?.toIntOrNull()
                if (!accepts(title, artists, durationSec, pickTitle, pickArtist, pickDuration)) {
                    log("jiosaavn pick rejected by match gate: $pickTitle / $pickArtist reason=" +
                        matchRejectionReason(title, artists, durationSec, pickTitle, pickArtist, pickDuration))
                    break
                }
                val urls = pick.arr("downloadUrl")?.objects().orEmpty()
                    .mapNotNull { row ->
                        val link = row.s("link") ?: row.s("url") ?: return@mapNotNull null
                        val kbps = row.s("quality")?.filter { it.isDigit() }
                            ?.toIntOrNull() ?: 0
                        kbps to link
                    }
                    .filter { isWebUrl(it.second) }
                    .sortedBy { it.first }
                if (urls.isEmpty()) break
                val chosen = urls.lastOrNull { it.first <= maxKbps } ?: urls.first()
                return Hit(
                    source = "jiosaavn",
                    url = chosen.second,
                    title = pickTitle,
                    artist = pickArtist,
                    durationSec = pickDuration,
                    bitrateKbps = chosen.first.takeIf { it > 0 },
                    mimeType = "audio/mp4",
                )
            }
        }
        return null
    }

    private fun jioArtist(row: JSONObject): String? {
        val primary = row.obj("artists")?.arr("primary")?.objects()
            ?.mapNotNull { it.s("name") }?.joinToString(", ")
        return primary?.ifBlank { null }
            ?: row.s("primaryArtists")?.ifBlank { null }
    }

    private fun decodeHtml(text: String): String = text
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&amp;", "&")

    // -----------------------------------------------------------------
    // Audius open API. Search is keyless; the stream endpoint
    // redirects to the content node. Catalog skews independent, so
    // mainstream misses are expected and cheap.
    // -----------------------------------------------------------------

    private suspend fun audius(
        http: HttpClient,
        query: String,
        title: String,
        artists: List<String>,
        durationSec: Int?,
        log: (String) -> Unit,
    ): Hit? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val result = try {
            http.get(
                "https://discoveryprovider.audius.co/v1/tracks/search" +
                    "?query=$encoded&app_name=Sonova",
                timeoutSec = 10,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            log("audius error=${e.javaClass.simpleName}: ${e.message?.take(100)}")
            return null
        }
        if (!result.isSuccessful) {
            log("audius http=${result.code}")
            return null
        }
        val rows = runCatching {
            JSONObject(result.body).arr("data")?.objects().orEmpty()
        }.getOrDefault(emptyList())
        log("audius results=${rows.size}")
        val pick = pickBestMatch(
            entries = rows,
            catalogTitle = title,
            catalogArtists = artists,
            targetSec = durationSec,
            url = { it.s("id").orEmpty() },
            title = { it.s("title").orEmpty() },
            channel = { it.obj("user")?.s("name") },
            durationSec = { it.i("duration") },
            viewCount = { it.l("play_count") },
            log = { log("audius $it") },
        ) ?: return null
        val pickTitle = pick.s("title").orEmpty()
        val pickArtist = pick.obj("user")?.s("name")
        val pickDuration = pick.i("duration")
        val id = pick.s("id") ?: return null
        if (!accepts(title, artists, durationSec, pickTitle, pickArtist, pickDuration)) {
            log("audius pick rejected by match gate: $pickTitle / $pickArtist reason=" +
                matchRejectionReason(title, artists, durationSec, pickTitle, pickArtist, pickDuration))
            return null
        }
        return Hit(
            source = "audius",
            url = "https://discoveryprovider.audius.co/v1/tracks/$id/stream?app_name=Sonova",
            title = pickTitle,
            artist = pickArtist,
            durationSec = pickDuration,
            bitrateKbps = 320,
            mimeType = "audio/mpeg",
        )
    }

}
