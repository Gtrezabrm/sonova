package app.unstream.android.recognition

import app.unstream.android.data.HttpClient
import app.unstream.android.data.ProviderException
import app.unstream.android.data.httpUrl
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** A song identified by the recognition service. */
data class RecognitionMatch(
    val title: String,
    val artist: String,
    val album: String? = null,
    val genre: String? = null,
    val releaseDate: String? = null,
    val label: String? = null,
    val artworkUrl: String? = null,
    val artworkHqUrl: String? = null,
    val shazamUrl: String? = null,
    val appleMusicUrl: String? = null,
    val spotifyUrl: String? = null,
    val youtubeUrl: String? = null,
    val isrc: String? = null,
    val lyrics: String? = null,
    val matchScore: Int? = null,
) {
    val query: String get() = "$artist $title".trim()
    val artwork: String? get() = artworkHqUrl?.takeIf { it.isNotBlank() } ?: artworkUrl
}

sealed class RecognitionException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The audio was understood as music but no catalog entry matched.
     *  [silent] is true when the clip was too quiet to contain music. */
    class NoMatch(val silent: Boolean = false, cause: Throwable? = null) :
        RecognitionException("no match", cause)
    /** Shazam throttled us; try again shortly. */
    class RateLimited : RecognitionException("rate limited")
    /** DNS, TLS, timeout or 5xx: recognition could not be reached. */
    class Unavailable(cause: Throwable? = null) : RecognitionException("recognition service unavailable", cause)
    /** Response arrived but could not be read. */
    class BadResponse(cause: Throwable? = null) : RecognitionException("unreadable recognition response", cause)
}

/**
 * Client for Shazam's Android discovery endpoint. Only takes a DejaVu
 * signature generated on device; audio never leaves the phone.
 *
 * Uses random Android Dalvik user agents like the official client, spaces
 * requests at least [MIN_REQUEST_INTERVAL_MS] apart, retries once on a
 * transient failure, and caches identical signatures for five minutes.
 * Requests fall back to DNS-over-HTTPS when the system resolver is blocked,
 * matching the catalog's network behaviour.
 */
class ShazamClient(private val http: HttpClient) {

    private val mutex = Mutex()
    private var lastRequestAtMs = 0L
    private val cache = LinkedHashMap<String, Pair<Long, RecognitionMatch>>()

    suspend fun recognize(signature: ShazamSignatureGenerator.Signature): RecognitionMatch {
        require(signature.peakCount > 0) { "signature has no peaks" }
        val cacheKey = signature.uri.hashCode().toString() + ":" + signature.bytes.size
        synchronized(cache) {
            cache[cacheKey]?.let { (at, match) ->
                if (System.currentTimeMillis() - at < CACHE_TTL_MS) return match
                cache.remove(cacheKey)
            }
        }
        var lastFailure: RecognitionException? = null
        for (attempt in 0 until MAX_ATTEMPTS) {
            if (attempt > 0) delay(RETRY_DELAY_MS * attempt)
            try {
                val match = mutex.withLock {
                    enforceRateLimit()
                    perform(signature)
                }
                synchronized(cache) {
                    cache[cacheKey] = System.currentTimeMillis() to match
                    while (cache.size > MAX_CACHE) cache.remove(cache.keys.first())
                }
                return match
            } catch (e: RecognitionException.NoMatch) {
                throw e
            } catch (e: RecognitionException) {
                lastFailure = e
                if (e is RecognitionException.RateLimited || e is RecognitionException.BadResponse) throw e
            }
        }
        throw lastFailure ?: RecognitionException.Unavailable()
    }

    private suspend fun enforceRateLimit() {
        val elapsed = System.currentTimeMillis() - lastRequestAtMs
        if (elapsed in 0 until MIN_REQUEST_INTERVAL_MS) delay(MIN_REQUEST_INTERVAL_MS - elapsed)
        lastRequestAtMs = System.currentTimeMillis()
    }

    private suspend fun perform(signature: ShazamSignatureGenerator.Signature): RecognitionMatch {
        val timestamp = System.currentTimeMillis() / 1000L
        val body = JSONObject()
            .put(
                "geolocation",
                JSONObject()
                    .put("altitude", Random.nextDouble(100.0, 500.0))
                    .put("latitude", Random.nextDouble(-90.0, 90.0))
                    .put("longitude", Random.nextDouble(-180.0, 180.0)),
            )
            .put(
                "signature",
                JSONObject()
                    .put("samplems", signature.sampleMs.coerceAtLeast(1L))
                    .put("timestamp", timestamp)
                    .put("uri", signature.uri),
            )
            .put("timestamp", timestamp)
            .put("timezone", TIMEZONES.random())
            .toString()
        val url = httpUrl(
            "https://amp.shazam.com/discovery/v5/en/US/android/-/tag/" +
                "${UUID.randomUUID().toString().uppercase()}/${UUID.randomUUID()}",
            mapOf(
                "sync" to "true",
                "webv3" to "true",
                "sampling" to "true",
                "connected" to "",
                "shazamapiversion" to "v3",
                "sharehub" to "true",
                "video" to "v3",
            ),
        )
        val result = try {
            http.postJson(
                url = url,
                body = body,
                headers = mapOf(
                    "User-Agent" to USER_AGENTS.random(),
                    "Content-Language" to "en_US",
                ),
                timeoutSec = 35,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: ProviderException) {
            throw RecognitionException.Unavailable(e)
        } catch (e: Exception) {
            throw RecognitionException.Unavailable(e)
        }
        when {
            result.code == 404 -> throw RecognitionException.NoMatch()
            result.code == 429 -> throw RecognitionException.RateLimited()
            result.code in 500..599 -> throw RecognitionException.Unavailable()
            !result.isSuccessful -> throw RecognitionException.Unavailable()
            else -> return parseShazamResponse(result.body)
                ?: throw RecognitionException.NoMatch()
        }
    }

    private companion object {
        const val MIN_REQUEST_INTERVAL_MS = 1200L
        const val RETRY_DELAY_MS = 1500L
        const val MAX_ATTEMPTS = 2
        const val CACHE_TTL_MS = 5 * 60 * 1000L
        const val MAX_CACHE = 24
        val TIMEZONES = listOf(
            "Europe/London", "Europe/Paris", "America/New_York",
            "America/Los_Angeles", "Asia/Tokyo", "Asia/Dubai",
        )
        val USER_AGENTS = listOf(
            "Dalvik/2.1.0 (Linux; U; Android 13; Pixel 7 Build/TQ3A.230805.001)",
            "Dalvik/2.1.0 (Linux; U; Android 12; SM-G991B Build/SP1A.210812.016)",
            "Dalvik/2.1.0 (Linux; U; Android 14; Pixel 8 Build/UQ1A.240205.004)",
            "Dalvik/2.1.0 (Linux; U; Android 11; M2007J3SY Build/RKQ1.200826.002)",
        )
    }
}

/**
 * Maps a Shazam discovery JSON response to [RecognitionMatch]. Pure and
 * directly unit-testable; tolerates missing hub sections and metadata.
 */
internal fun parseShazamResponse(body: String): RecognitionMatch? {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
    val track = root.optJSONObject("track") ?: return null
    val title = track.optString("title").trim()
    if (title.isEmpty()) return null
    val artist = track.optString("subtitle").trim()
    val sections = track.optJSONArray("sections")
    val metadata = LinkedHashMap<String, String>()
    var lyrics: String? = null
    var matchScore: Int? = null
    if (sections != null) {
        for (i in 0 until sections.length()) {
            val section = sections.optJSONObject(i) ?: continue
            when (section.optString("type")) {
                "SONG" -> section.optJSONArray("metadata")?.let { list ->
                    for (m in 0 until list.length()) {
                        val item = list.optJSONObject(m) ?: continue
                        val key = item.optString("title").trim()
                        val text = item.optString("text").trim()
                        if (key.isNotEmpty() && text.isNotEmpty()) metadata[key] = text
                    }
                }
                "LYRICS" -> section.optJSONArray("text")?.let { lines ->
                    val joined = (0 until lines.length())
                        .mapNotNull { lines.optString(it).takeIf(String::isNotBlank) }
                        .joinToString("\n")
                    if (joined.isNotBlank()) lyrics = joined
                }
                "MATCH" -> {
                    val score = section.optJSONObject("track")
                        ?.optJSONObject("match")
                        ?.optInt("offset")?.takeIf { it > 0 }
                    matchScore = score
                }
            }
        }
    }
    val hub = track.optJSONObject("hub")
    var appleMusicUrl: String? = null
    var youtubeUrl: String? = null
    var spotifyUrl: String? = null
    var shazamUrl: String? = null
    hub?.optJSONArray("options")?.let { options ->
        for (i in 0 until options.length()) {
            val option = options.optJSONObject(i) ?: continue
            val uri = firstActionUri(option.optJSONArray("actions"))
            val provider = option.optString("providername")
            val type = option.optString("type")
            when {
                provider.contains("apple", ignoreCase = true) && appleMusicUrl == null ->
                    appleMusicUrl = uri
                type.contains("video", ignoreCase = true) && youtubeUrl == null ->
                    youtubeUrl = uri
                type.contains("shazam", ignoreCase = true) && shazamUrl == null ->
                    shazamUrl = uri
            }
        }
    }
    hub?.optJSONArray("providers")?.let { providers ->
        for (i in 0 until providers.length()) {
            val provider = providers.optJSONObject(i) ?: continue
            val caption = provider.optString("caption")
            if (caption.contains("spotify", ignoreCase = true) && spotifyUrl == null) {
                spotifyUrl = firstActionUri(provider.optJSONArray("actions"))
            }
        }
    }
    val images = track.optJSONObject("images")
    val genres = track.optJSONObject("genres")
    val appleWebUrl = appleMusicUrl?.replace("itunes://", "https://music.apple.com/")
    return RecognitionMatch(
        title = title,
        artist = artist,
        album = metadata["Album"],
        genre = genres?.optString("primary")?.trim()?.takeIf { it.isNotEmpty() },
        releaseDate = metadata["Released"],
        label = metadata["Label"],
        artworkUrl = images?.optString("coverart")?.trim()?.takeIf { it.isNotEmpty() },
        artworkHqUrl = images?.optString("coverarthq")?.trim()?.takeIf { it.isNotEmpty() },
        shazamUrl = track.optString("url").trim().takeIf { it.startsWith("https://") }
            ?: shazamUrl?.takeIf { it.startsWith("https://") },
        appleMusicUrl = appleWebUrl?.takeIf { it.startsWith("https://") },
        spotifyUrl = spotifyUrl?.takeIf { it.startsWith("https://") || it.startsWith("spotify:") },
        youtubeUrl = youtubeUrl?.takeIf { it.startsWith("https://") },
        isrc = track.optString("isrc").trim().takeIf { it.isNotEmpty() },
        lyrics = lyrics,
        matchScore = matchScore,
    )
}

private fun firstActionUri(actions: JSONArray?): String? {
    if (actions == null) return null
    for (i in 0 until actions.length()) {
        val uri = actions.optJSONObject(i)?.optString("uri")?.trim()
        if (!uri.isNullOrEmpty()) return uri
    }
    return null
}
