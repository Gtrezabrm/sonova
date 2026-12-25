package app.unstream.android.data

import app.unstream.android.core.Source
import app.unstream.android.core.Track
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject

/**
 * A live internet radio station from the community Radio Browser directory.
 * [streamUrl] is always a direct HTTP(S) audio URL, never a playlist file.
 */
data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val faviconUrl: String? = null,
    val tags: List<String> = emptyList(),
    val country: String? = null,
    val countryCode: String? = null,
    val language: String? = null,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val homepage: String? = null,
    val votes: Int = 0,
) {
    /** Genre label shown under the station name: first two tags. */
    val genreLine: String get() = tags.take(2).joinToString(" · ")

    /**
     * Radio stations are played straight from their stream URL, so they map
     * onto the existing Track queue and player. Duration is unknown on live
     * streams and lyrics are resolved from the ICY now-playing title.
     */
    fun toTrack(): Track = Track(
        id = "radio:$id",
        title = name,
        artists = listOf(country ?: language ?: "Radio"),
        album = genreLine.takeIf { it.isNotBlank() },
        durationSec = null,
        artworkUrl = faviconUrl?.takeIf { it.startsWith("https://") },
        source = Source.RADIO,
        sourceUrl = streamUrl,
    )
}

data class RadioTag(val name: String, val stationCount: Int)
data class RadioCountry(val name: String, val code: String, val stationCount: Int)

data class RadioQuery(
    val text: String = "",
    val tag: String? = null,
    val countryCode: String? = null,
)

/**
 * Client for the Radio Browser community API (https://www.radio-browser.info).
 * Free, keyless and volunteer run. Several mirrors are tried in order so one
 * down host never blanks the radio screen.
 */
class RadioBrowserClient(private val http: HttpClient) {

    private suspend fun getArray(path: String, params: Map<String, String> = emptyMap()): JSONArray {
        var lastError: Exception? = null
        for (base in MIRRORS) {
            val url = httpUrl("https://$base$path", params)
            try {
                val result = http.get(url, apiHeaders, timeoutSec = 8)
                if (!result.isSuccessful) {
                    lastError = ProviderException("other: Radio Browser returned HTTP ${result.code}")
                    continue
                }
                val parsed = runCatching { JSONArray(result.body) }.getOrNull()
                if (parsed != null) return parsed
                lastError = ProviderException("other: Radio Browser returned unreadable data")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw ProviderException("network: could not reach Radio Browser", lastError)
    }

    /** Stations matching [query], most popular first, broken streams hidden. */
    suspend fun stations(query: RadioQuery, limit: Int = 60): List<RadioStation> {
        val params = mutableMapOf(
            "hidebroken" to "true",
            "order" to "clickcount",
            "reverse" to "true",
            "limit" to limit.coerceIn(1, 200).toString(),
        )
        query.text.trim().takeIf { it.isNotEmpty() }?.let { params["name"] = it }
        query.tag?.takeIf { it.isNotBlank() }?.let { params["tagName"] = it }
        query.countryCode?.takeIf { it.isNotBlank() }?.let { params["countrycode"] = it.uppercase() }
        val result = withContextIo { getArray("/json/stations/search", params) }
        return parseStations(result).take(limit)
    }

    suspend fun topStations(limit: Int = 60): List<RadioStation> =
        stations(RadioQuery(), limit)

    suspend fun topTags(limit: Int = 18): List<RadioTag> {
        val array = withContextIo {
            getArray(
                "/json/tags",
                mapOf(
                    "order" to "stationcount",
                    "reverse" to "true",
                    "hidebroken" to "true",
                    "limit" to limit.toString(),
                ),
            )
        }
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val name = obj.optString("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            RadioTag(name, obj.optInt("stationcount", 0))
        }
    }

    suspend fun topCountries(limit: Int = 12): List<RadioCountry> {
        val array = withContextIo {
            getArray(
                "/json/countries",
                mapOf("order" to "stationcount", "reverse" to "true", "hidebroken" to "true"),
            )
        }
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val code = obj.optString("iso_3166_1").trim().uppercase()
            val name = obj.optString("name").trim()
            if (code.length != 2 || name.isEmpty()) return@mapNotNull null
            RadioCountry(name, code, obj.optInt("stationcount", 0))
        }.take(limit)
    }

    private suspend fun <T> withContextIo(block: suspend () -> T): T =
        kotlinx.coroutines.withContext(Dispatchers.IO) { block() }

    private companion object {
        val MIRRORS = listOf(
            "de1.api.radio-browser.info",
            "nl1.api.radio-browser.info",
            "at1.api.radio-browser.info",
            "fi1.api.radio-browser.info",
        )
        val apiHeaders = mapOf(
            "User-Agent" to "Sonova/1.0 (Android)",
            "Accept" to "application/json",
        )
    }
}

/** Filter and map a Radio Browser station array. Pure, unit-testable. */
internal fun parseStations(array: JSONArray): List<RadioStation> {
    val out = ArrayList<RadioStation>(array.length())
    val seenUrls = HashSet<String>()
    for (index in 0 until array.length()) {
        val obj = array.optJSONObject(index) ?: continue
        parseStation(obj)?.let { station ->
            if (seenUrls.add(station.streamUrl)) out.add(station)
        }
    }
    return out
}

internal fun parseStation(obj: JSONObject): RadioStation? {
    val name = obj.optString("name").trim().replace(Regex("\\s+"), " ")
        .ifEmpty { return null }
    val streamUrl = obj.optString("url_resolved").trim()
        .ifEmpty { obj.optString("url").trim() }
    if (!isDirectStreamUrl(streamUrl)) return null
    // The directory's own health check marks dead streams; hidebroken on
    // the request usually filters them, this catches cached stale rows.
    if (obj.has("lastcheckok") && obj.optInt("lastcheckok", 1) == 0) return null
    if (obj.optInt("hls", 0) == 1) return null
    val tags = obj.optString("tags").split(',').map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= 24 }.distinct().take(6)
    val bitrate = obj.optInt("bitrate", 0).takeIf { it in 1..2000 }
    val favicon = obj.optString("favicon").trim()
        .takeIf { it.startsWith("https://") || it.startsWith("http://") }
    return RadioStation(
        id = obj.optString("stationuuid").trim().ifEmpty { streamUrl.hashCode().toString() },
        name = name,
        streamUrl = streamUrl,
        faviconUrl = favicon,
        tags = tags,
        country = obj.optString("country").trim().takeIf { it.isNotEmpty() },
        countryCode = obj.optString("countrycode").trim().uppercase().takeIf { it.length == 2 },
        language = obj.optString("language").trim().takeIf { it.isNotEmpty() },
        codec = obj.optString("codec").trim().uppercase().takeIf { it.isNotEmpty() },
        bitrateKbps = bitrate,
        homepage = obj.optString("homepage").trim().takeIf { it.startsWith("https://") },
        votes = obj.optInt("votes", 0),
    )
}

/** True for direct audio streams; playlist files and non-HTTP entries are skipped. */
internal fun isDirectStreamUrl(raw: String?): Boolean {
    if (raw.isNullOrBlank()) return false
    val lower = raw.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
    val path = lower.substringBefore('?').substringBefore('#')
    if (path.endsWith(".m3u") || path.endsWith(".m3u8") || path.endsWith(".pls") ||
        path.endsWith(".xspf") || path.endsWith(".asx")
    ) return false
    return true
}

// ---------------------------------------------------------------------------
// ICY now-playing metadata
// ---------------------------------------------------------------------------

/** Artist/title parsed from an ICY StreamTitle. At least one is non-null. */
data class IcyTrack(val artist: String?, val title: String?)

private val STREAM_TITLE_REGEX =
    Regex("StreamTitle\\s*=\\s*'(.*?)'\\s*;?", RegexOption.DOT_MATCHES_ALL)

/** Extracts the StreamTitle value from an ICY metadata block. */
internal fun parseStreamTitle(metadata: String): String? {
    if (metadata.isBlank()) return null
    val match = STREAM_TITLE_REGEX.find(metadata) ?: return null
    return match.groupValues[1]
        .replace('\u0000', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifEmpty { null }
}

/**
 * Splits a raw "Artist - Title" StreamTitle into its parts. Stations use
 * different dashes, so hyphen, en dash, em dash, pipe and colon are tried
 * in that order; without a separator the whole string is the title.
 */
internal fun splitIcyTitle(raw: String?): IcyTrack? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return null
    for (sep in listOf(" - ", " – ", " — ", " | ", " ~ ")) {
        val at = clean.indexOf(sep)
        if (at > 0 && at + sep.length < clean.length) {
            val artist = clean.substring(0, at).trim().ifEmpty { null }
            val title = clean.substring(at + sep.length).trim().ifEmpty { null }
            if (title != null) return IcyTrack(artist, title)
        }
    }
    return IcyTrack(artist = null, title = clean)
}

/**
 * Reads ICY metadata blocks from an internet radio stream. Each emitted
 * value is a raw StreamTitle string ("Artist - Title") as the station
 * announces it. The flow ends when the stream closes and cancels the
 * underlying HTTP call when the collector goes away.
 */
class IcyMetadataReader(private val http: HttpClient) {

    fun stream(streamUrl: String): Flow<String> = flow {
        val parsed = streamUrl.toHttpUrlOrNull() ?: return@flow
        val client = http.okHttp.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(parsed)
            .header("Icy-MetaData", "1")
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "*/*")
            .build()
        val call = client.newCall(request)
        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val handle = job?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                emitFromResponse(response)
            }
        } catch (e: IOException) {
            // Stream closed or call cancelled: collector decides whether to retry.
        } catch (e: IllegalStateException) {
            // Malformed stream; treat as closed.
        } finally {
            handle?.dispose()
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun kotlinx.coroutines.flow.FlowCollector<String>.emitFromResponse(
        response: Response,
    ) {
        if (!response.isSuccessful) return
        val metaint = response.header("icy-metaint")?.toIntOrNull() ?: return
        if (metaint !in 512..1_048_576) return
        val source = response.body?.source() ?: return
        val discard = Buffer()
        val meta = Buffer()
        while (currentCoroutineContext().isActive) {
            var remaining = metaint.toLong()
            while (remaining > 0) {
                val read = source.read(discard, minOf(remaining, 16_384L))
                if (read == -1L) return
                discard.clear()
                remaining -= read
            }
            if (!source.request(1)) return
            val lengthByte = source.readByte().toInt() and 0xff
            val bytes = lengthByte * 16
            if (bytes == 0) continue
            source.readFully(meta, bytes.toLong())
            val text = meta.readString(Charsets.ISO_8859_1)
            meta.clear()
            parseStreamTitle(text)?.let { emit(it) }
        }
    }
}
