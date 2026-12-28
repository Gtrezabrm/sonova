package app.unstream.android.data

import android.content.Context
import java.net.URLEncoder
import java.util.TimeZone
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Direct InnerTube stream resolution, the architecture every fast
 * YouTube music client uses (InnerTune, OuterTune, Metrolist,
 * NewPipe, Musify): one HTTPS player request in process, parse
 * adaptiveFormats, hand the direct googlevideo URL to the player.
 * No subprocess, no Python, no JS challenge on the clients below.
 *
 * Client choice, measured Dec 2026: VISIONOS returns direct audio
 * URLs with no PO token and no n parameter, and deep range probes
 * pass. ANDROID_VR still answers but its formats can 403 after the
 * first minute since PO enforcement rolled out, so it is fallback
 * only. IOS answers OK but its audio formats are ciphered now.
 * TVHTML5 (tv_samsung), WEB (web_safari) and MWEB answer UNPLAYABLE
 * "page needs to be reloaded" without BotGuard attestation, so they
 * sit at the end of the chain as last resorts for networks where
 * they behave differently. music.youtube.com is left out: it answers
 * LOGIN_REQUIRED on exits where www.youtube.com still resolves, and
 * those false walls used to trip the breaker for the working host.
 *
 * Session coherence matters: visitorData, the VISITOR_INFO1_LIVE cookie
 * family and the Innertube API key are bootstrapped together from one
 * homepage fetch, cached together, sent together, and refreshed together
 * once when every client answers LOGIN_REQUIRED or an HTTP error. A
 * visitorData minted on a previous VPN exit is exactly the kind of
 * incoherence that gets fast, silent rejections, and YouTube issues some
 * visitors that always get the bot check (Dec 2026 measurements: a
 * refreshed visitor fixed them).
 *
 * LOGIN_REQUIRED is per video and per visitor, not a property of the
 * whole exit: the same network played one video through visionOS while
 * another asked for sign-in. Only HTTP 429 or Google's HTML
 * "automated queries" page pauses extraction, and only for a minute.
 *
 * Every attempt logs HTTP code, playability status, reason, format
 * counts and visitor length. The v1.0.13 build swallowed non-2xx
 * player responses as a silent null, so a device report showed
 * candidates, a correct pick, then nothing for 243ms. That class
 * of failure must be self-reporting from now on.
 *
 * Search uses the results page ytInitialData: the InnerTube search
 * endpoint returns empty renderers from distrusted networks, the
 * HTML page does not. The search response also refreshes the
 * session when it is empty, since it is proof of the current exit.
 */
object InnerTube {

    data class Candidate(
        val videoId: String,
        val title: String,
        val channel: String?,
        val durationSec: Int?,
        val viewCount: Long?,
    )

    data class Resolved(
        val url: String,
        val client: String,
        val videoId: String,
        val itag: Int,
        val bitrate: Int,
        val mimeType: String = "",
        val contentLength: Long = 0L,
        val userAgent: String = "",
    )

    private const val PREFS = "innertube"
    private const val KEY_VISITOR = "visitorData"
    private const val KEY_COOKIES = "cookies"
    private const val KEY_API_KEY = "apiKey"
    private const val KEY_SESSION_AT = "sessionAt"
    private const val SESSION_TTL_MS = 6L * 60L * 60L * 1000L
    private const val MAX_BODY = 4 * 1024 * 1024

    private data class Client(
        val label: String,
        val name: String,
        val version: String,
        val id: Int,
        val userAgent: String,
        val host: String,
        val fields: Map<String, Any> = emptyMap(),
    )

    private val visionOs = Client(
        label = "visionos",
        name = "VISIONOS",
        version = "1.02",
        id = 101,
        userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
        host = "www.youtube.com",
        fields = mapOf(
            "deviceMake" to "Apple",
            "deviceModel" to "RealityDevice17,1",
            "osName" to "visionOS",
            "osVersion" to "26.5.23O471",
        ),
    )
    // InterTune 0.12 ships two more visions of the same tokenless client:
    // the app's own user agent and a later version, tried after the Safari
    // identity when YouTube stops trusting one way of announcing it.
    private val visionOsApp = Client(
        label = "visionos-app",
        name = "VISIONOS",
        version = "1.02",
        id = 101,
        userAgent = "com.google.ios.youtube/1.02 (RealityDevice17,1; U; visionOS 2_3)",
        host = "www.youtube.com",
        fields = mapOf(
            "deviceMake" to "Apple",
            "deviceModel" to "RealityDevice17,1",
            "osName" to "visionOS",
            "osVersion" to "2.3.21O5565d",
        ),
    )
    private val visionOs104 = Client(
        label = "visionos-1.04",
        name = "VISIONOS",
        version = "1.04",
        id = 101,
        userAgent = "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; US)",
        host = "www.youtube.com",
        fields = mapOf(
            "deviceMake" to "Apple",
            "deviceModel" to "RealityDevice17,1",
            "osName" to "visionOS",
            "osVersion" to "26.6.0.23O770",
        ),
    )
    private val androidVr = Client(
        label = "android-vr",
        name = "ANDROID_VR",
        version = "1.65.10",
        id = 28,
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
            "(Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        host = "www.youtube.com",
        fields = mapOf(
            "deviceMake" to "Oculus",
            "deviceModel" to "Quest 3",
            "androidSdkVersion" to 32,
            "osName" to "Android",
            "osVersion" to "12L",
        ),
    )

    private val clients = listOf(
        visionOs,
        visionOsApp,
        visionOs104,
        androidVr,
        Client(
            label = "ios",
            name = "IOS",
            version = "21.26.4",
            id = 5,
            userAgent = "com.google.ios.youtube/21.26.4 " +
                "(iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            host = "www.youtube.com",
            fields = mapOf(
                "deviceMake" to "Apple",
                "deviceModel" to "iPhone16,2",
                "osName" to "iPhone",
                "osVersion" to "18.3.2.22D82",
            ),
        ),
    )

    /** One coherent anonymous session: visitor, cookies, API key. */
    private data class Session(
        val visitor: String?,
        val cookies: String?,
        val apiKey: String?,
        val atMs: Long,
    )

    @Volatile
    private var sessionCache: Session? = null

    /**
     * Extraction cooldown for real rate limiting only (HTTP 429 or
     * Google's HTML "automated queries" page). A LOGIN_REQUIRED answer
     * is per video/visitor and must never disable InnerTube for other
     * tracks; the old 30-minute bot-wall breaker did exactly that and
     * skipped playable tracks.
     */
    @Volatile
    private var cooldownUntilMs: Long = 0L

    fun isRateLimited(): Boolean =
        System.currentTimeMillis() < cooldownUntilMs

    private fun noteRateLimited() {
        cooldownUntilMs = System.currentTimeMillis() + 60_000L
    }

    /** Video id from a YouTube page URL, or null. */
    fun videoIdOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val patterns = listOf(
            Regex("""[?&]v=([\w-]{11})"""),
            Regex("""youtu\.be/([\w-]{11})"""),
            Regex("""/shorts/([\w-]{11})"""),
            Regex("""/embed/([\w-]{11})"""),
        )
        return patterns.firstNotNullOfOrNull { it.find(url)?.groupValues?.get(1) }
    }

    private fun storedSession(context: Context?): Session? {
        sessionCache?.let { return it }
        val prefs = context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?: return null
        val visitor = prefs.getString(KEY_VISITOR, null)
        val at = prefs.getLong(KEY_SESSION_AT, 0L)
        if (visitor.isNullOrBlank() || at <= 0L) return null
        return Session(
            visitor = visitor,
            cookies = prefs.getString(KEY_COOKIES, null),
            apiKey = prefs.getString(KEY_API_KEY, null),
            atMs = at,
        ).also { sessionCache = it }
    }

    private fun saveSession(context: Context?, session: Session) {
        sessionCache = session
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putString(KEY_VISITOR, session.visitor)
            ?.putString(KEY_COOKIES, session.cookies)
            ?.putString(KEY_API_KEY, session.apiKey)
            ?.putLong(KEY_SESSION_AT, session.atMs)
            ?.apply()
    }

    /**
     * Bootstrap or reuse the anonymous session. A fresh homepage
     * fetch captures visitorData, the API key and the Set-Cookie
     * family in one coherent set. Falls back to the stored session
     * when the fetch fails, and says so in the log either way.
     */
    private fun session(
        context: Context?,
        force: Boolean,
        log: (String) -> Unit,
    ): Session {
        val now = System.currentTimeMillis()
        val stored = storedSession(context)
        if (!force && stored != null && now - stored.atMs < SESSION_TTL_MS) {
            log(
                "innertube session cached visitorLen=${stored.visitor?.length ?: 0} " +
                    "cookies=${cookieCount(stored.cookies)} key=${stored.apiKey != null} " +
                    "ageMin=${(now - stored.atMs) / 60_000}",
            )
            return stored
        }
        for (host in listOf("www.youtube.com", "music.youtube.com")) {
            val started = System.currentTimeMillis()
            val response = rawGet(
                "https://$host/",
                mapOf(
                    "User-Agent" to BROWSER_UA,
                    "Accept-Language" to "en-US,en;q=0.9",
                    "Cookie" to "CONSENT=YES+1",
                ),
            )
            if (response == null) {
                log("innertube session bootstrap $host failed ms=${System.currentTimeMillis() - started}")
                continue
            }
            val (code, headers, html) = response
            val visitor = Regex(""""visitorData":"([^"]+)"""")
                .find(html)?.groupValues?.get(1)
            val apiKey = Regex(""""INNERTUBE_API_KEY":"([^"]+)"""")
                .find(html)?.groupValues?.get(1)
            val cookies = headers.filter { it.first.equals("Set-Cookie", true) }
                .map { it.second.substringBefore(';').trim() }
                .filter { it.contains('=') }
                .joinToString("; ")
                .ifBlank { null }
            log(
                "innertube session bootstrap $host http=$code " +
                    "ms=${System.currentTimeMillis() - started} bytes=${html.length} " +
                    "visitorLen=${visitor?.length ?: 0} cookies=${cookieCount(cookies)} " +
                    "key=${apiKey != null}",
            )
            if (!visitor.isNullOrBlank()) {
                return Session(visitor, cookies, apiKey, now)
                    .also { saveSession(context, it) }
            }
        }
        log("innertube session bootstrap failed, using stored=${stored != null}")
        return stored ?: Session(null, null, null, now)
    }

    private fun cookieCount(cookies: String?): Int =
        cookies?.split(';')?.count { it.contains('=') } ?: 0

    /** Search candidates from the results page, scored by caller. */
    fun search(
        query: String,
        limit: Int = 12,
        context: Context? = null,
        log: (String) -> Unit = {},
    ): List<Candidate> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val response = rawGet(
            "https://www.youtube.com/results?search_query=$encoded",
            mapOf(
                "User-Agent" to BROWSER_UA,
                "Accept-Language" to "en-US,en;q=0.9",
                "Cookie" to "CONSENT=YES+1",
            ),
        ) ?: return emptyList()
        val (code, headers, html) = response
        // The search page just proved the current network exit. When
        // no session exists yet, harvest one from this very response
        // so the player call that follows is coherent with it.
        if (storedSession(context) == null) {
            val visitor = Regex(""""visitorData":"([^"]+)"""")
                .find(html)?.groupValues?.get(1)
            if (!visitor.isNullOrBlank()) {
                val apiKey = Regex(""""INNERTUBE_API_KEY":"([^"]+)"""")
                    .find(html)?.groupValues?.get(1)
                val cookies = headers.filter { it.first.equals("Set-Cookie", true) }
                    .map { it.second.substringBefore(';').trim() }
                    .filter { it.contains('=') }
                    .joinToString("; ")
                    .ifBlank { null }
                saveSession(
                    context,
                    Session(visitor, cookies, apiKey, System.currentTimeMillis()),
                )
                log(
                    "innertube session harvested from search http=$code " +
                        "visitorLen=${visitor.length} cookies=${cookieCount(cookies)}",
                )
            }
        }
        val json = Regex("""var ytInitialData = (\{.*?\});</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1) ?: return emptyList()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Candidate>()
        val seen = mutableSetOf<String>()
        fun runsText(obj: JSONObject?): String {
            val runs = obj?.optJSONArray("runs") ?: return ""
            return buildString {
                for (i in 0 until runs.length()) {
                    append(runs.optJSONObject(i)?.optString("text").orEmpty())
                }
            }
        }
        fun walk(node: Any?) {
            if (out.size >= limit) return
            when (node) {
                is JSONObject -> {
                    val renderer = node.optJSONObject("videoRenderer")
                    if (renderer != null) {
                        val id = renderer.optString("videoId")
                        if (id.length == 11 && seen.add(id)) {
                            out += Candidate(
                                videoId = id,
                                title = runsText(renderer.optJSONObject("title")),
                                channel = runsText(renderer.optJSONObject("ownerText"))
                                    .ifBlank { null },
                                durationSec = parseLength(
                                    renderer.optJSONObject("lengthText")
                                        ?.optString("simpleText"),
                                ),
                                viewCount = parseViews(
                                    renderer.optJSONObject("viewCountText")
                                        ?.optString("simpleText"),
                                ),
                            )
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) walk(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(root)
        return out
    }

    private data class PlayerOutcome(
        val httpCode: Int,
        val status: String,
        val reason: String,
        val formats: Int,
        val audio: Int,
        val direct: Int,
        val resolved: Resolved?,
        val error: String?,
    )

    /**
     * Resolve a video id to a direct audio stream. Tries clients in
     * order across both hosts, refreshes the whole session once on
     * LOGIN_REQUIRED or HTTP rejection and retries the head of the
     * chain, and deep probes past the first megabyte so PO gated
     * URLs that die after a minute are rejected before playback
     * instead of failing mid-song.
     */
    fun resolveStream(
        context: Context?,
        videoId: String,
        log: (String) -> Unit,
        maxBitrateKbps: Int = 192,
        preferMp4: Boolean = false,
    ): Resolved? {
        if (isRateLimited()) {
            log("innertube skipped, rate-limit cooldown active")
            return null
        }
        var session = session(context, force = false, log = log)
        var lastResort: Resolved? = null
        var loginRequiredHits = 0
        for (round in 0..1) {
            // Round 1 tries every identity; the retry after a visitor
            // refresh only needs the tokenless visionOS identities.
            val chain = if (round == 0) clients else clients.take(3)
            var sawAuthReject = false
            for (client in chain) {
                val started = System.currentTimeMillis()
                val outcome = player(client, videoId, session, maxBitrateKbps, preferMp4)
                val ms = System.currentTimeMillis() - started
                if (outcome.error != null) {
                    log(
                        "innertube ${client.label}@${client.host} error=${outcome.error} " +
                            "ms=$ms visitorLen=${session.visitor?.length ?: 0}",
                    )
                    if (outcome.error.contains("rate-limited")) {
                        noteRateLimited()
                        log("innertube extraction cooldown 60s after rate-limit response")
                        return lastResort
                    }
                    continue
                }
                log(
                    "innertube ${client.label}@${client.host} http=${outcome.httpCode} " +
                        "ms=$ms status=${outcome.status} " +
                        "formats=${outcome.formats} audio=${outcome.audio} " +
                        "direct=${outcome.direct} visitorLen=${session.visitor?.length ?: 0} " +
                        "cookies=${cookieCount(session.cookies)}" +
                        if (outcome.reason.isNotBlank()) " reason=${outcome.reason}" else "",
                )
                if (outcome.status == "LOGIN_REQUIRED") {
                    // Per-video/per-visitor answer: try the remaining
                    // identities, then refresh the visitor once.
                    loginRequiredHits++
                    log("innertube ${client.label} asked for sign-in, trying another client")
                    continue
                }
                if (outcome.httpCode in listOf(400, 401, 403)) {
                    sawAuthReject = true
                }
                val resolved = outcome.resolved ?: continue
                val probe = deepProbe(resolved.url, client.userAgent)
                log(
                    "innertube ${client.label} deepProbe=$probe itag=${resolved.itag} " +
                        "bitrate=${resolved.bitrate} mime=${resolved.mimeType}",
                )
                if (probe in 200..299 || probe == 416) return resolved
                // A 403/404 past the probe offset means the URL dies after
                // the first megabyte (PO-token cold-start allowance): handing
                // it to the player produces a few seconds of audio, then a
                // 403 skip. Only an inconclusive probe (-1) keeps it as a
                // last resort; definitive rejections fall through to the
                // other sources (SoundCloud HLS etc.).
                if (probe == -1 && lastResort == null) lastResort = resolved
            }
            if (round == 0 && (sawAuthReject || (loginRequiredHits > 0 && lastResort == null))) {
                log("innertube refreshing session and visitor, retrying visionOS clients")
                session = session(context, force = true, log = log)
            } else {
                break
            }
        }
        if (lastResort != null) {
            log("innertube returning probe-rejected ${lastResort.client} URL as last resort")
        }
        return lastResort
    }

    private fun player(
        client: Client,
        videoId: String,
        session: Session,
        maxBitrateKbps: Int,
        preferMp4: Boolean = false,
    ): PlayerOutcome {
        val zone = TimeZone.getDefault()
        val clientJson = JSONObject()
            .put("clientName", client.name)
            .put("clientVersion", client.version)
            .put("hl", "en")
            .put("gl", "US")
            .put("userAgent", client.userAgent)
            .put("timeZone", zone.id)
            .put(
                "utcOffsetMinutes",
                zone.getOffset(System.currentTimeMillis()) / 60_000,
            )
        client.fields.forEach { (k, v) -> clientJson.put(k, v) }
        if (!session.visitor.isNullOrBlank()) {
            clientJson.put("visitorData", session.visitor)
        }
        val body = JSONObject()
            .put("context", JSONObject().put("client", clientJson))
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
            .put(
                "playbackContext",
                JSONObject().put(
                    "contentPlaybackContext",
                    JSONObject().put("html5Preference", "HTML5_PREF_WANTS"),
                ),
            )
        val headers = mutableMapOf(
            "User-Agent" to client.userAgent,
            "X-YouTube-Client-Name" to client.id.toString(),
            "X-YouTube-Client-Version" to client.version,
            "Origin" to "https://${client.host}",
            "Referer" to "https://${client.host}/",
            "Accept-Language" to "en-US,en;q=0.9",
        )
        if (!session.visitor.isNullOrBlank()) {
            headers["X-Goog-Visitor-Id"] = session.visitor
        }
        if (!session.cookies.isNullOrBlank()) {
            headers["Cookie"] = session.cookies + "; CONSENT=YES+1"
        }
        val keyPart = session.apiKey?.takeIf { it.isNotBlank() }
            ?.let { "&key=$it" } ?: ""
        val response = try {
            rawPost(
                "https://${client.host}/youtubei/v1/player?prettyPrint=false$keyPart",
                body.toString(),
                headers,
            )
        } catch (e: Throwable) {
            return PlayerOutcome(
                httpCode = -1, status = "?", reason = "", formats = 0,
                audio = 0, direct = 0, resolved = null,
                error = "${e.javaClass.simpleName}: ${e.message}".take(140),
            )
        }
        val (code, _, text) = response
        val trimmed = text.trimStart()
        if (code == 429 || (trimmed.startsWith("<") && code == 403) ||
            trimmed.contains("automated queries", ignoreCase = true)
        ) {
            return PlayerOutcome(
                httpCode = code, status = "?", reason = "", formats = 0,
                audio = 0, direct = 0, resolved = null,
                error = "rate-limited html http=$code",
            )
        }
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: return PlayerOutcome(
                httpCode = code, status = "?", reason = text.take(100),
                formats = 0, audio = 0, direct = 0, resolved = null,
                error = null,
            )
        val playability = root.optJSONObject("playabilityStatus")
        val status = playability?.optString("status").orEmpty().ifBlank {
            root.optJSONObject("error")?.optString("status").orEmpty()
                .ifBlank { "?" }
        }
        val reason = playability?.optString("reason").orEmpty()
            .ifBlank {
                root.optJSONObject("error")?.optString("message").orEmpty()
            }
            .replace('\n', ' ')
            .take(100)
        val formats = root.optJSONObject("streamingData")
            ?.optJSONArray("adaptiveFormats")
        var audio = 0
        var direct = 0
        var best: Resolved? = null
        var bestScore = -1
        val capBps = maxBitrateKbps * 1000
        if (formats != null) {
            for (i in 0 until formats.length()) {
                val format = formats.optJSONObject(i) ?: continue
                val mime = format.optString("mimeType")
                if (!mime.startsWith("audio")) continue
                audio++
                val url = format.optString("url")
                if (!isAllowedMediaUrl(url)) continue
                direct++
                val bitrate = format.optInt("bitrate", 0)
                // Prefer the highest bitrate at or under the cap:
                // past that is wasted data on a phone connection.
                var score = if (bitrate <= capBps) bitrate
                else capBps - (bitrate - capBps) / 4
                // Downloads prefer m4a: taggable, plays everywhere,
                // and MediaStore indexes it without argument.
                if (preferMp4 && mime.contains("mp4")) score += 24_000
                if (score > bestScore) {
                    bestScore = score
                    best = Resolved(
                        url = url,
                        client = client.label,
                        videoId = videoId,
                        itag = format.optInt("itag", 0),
                        bitrate = bitrate,
                        mimeType = mime.substringBefore(';').trim(),
                        contentLength = format.optString("contentLength")
                            .toLongOrNull() ?: 0L,
                        userAgent = client.userAgent,
                    )
                }
            }
        }
        return PlayerOutcome(
            httpCode = code,
            status = status,
            reason = reason,
            formats = formats?.length() ?: 0,
            audio = audio,
            direct = direct,
            resolved = best,
            error = null,
        )
    }

    /**
     * Stream URLs returned by the player must be HTTPS on YouTube's
     * googlevideo CDN. Anything else (an unexpected host, a redirect
     * target, a non-web scheme) is refused before it is probed or played.
     */
    private fun isAllowedMediaUrl(url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val host = runCatching { java.net.URI(url).host }
            .getOrNull()?.lowercase()?.trimEnd('.') ?: return false
        return host == "googlevideo.com" || host.endsWith(".googlevideo.com")
    }

    private fun deepProbe(url: String, userAgent: String): Int = try {
        // Range parameter, not header: header ranges at 1 MiB
        // boundaries 403 on VISIONOS URLs even when the stream is
        // healthy, which would reject good URLs here.
        val separator = if (url.contains('?')) "&" else "?"
        val request = Request.Builder()
            .url(url + separator + "range=3000000-3004095")
            .header("User-Agent", userAgent)
            .build()
        AppGraph.http.okHttp.newCall(request).execute().use { it.code }
    } catch (e: Throwable) {
        -1
    }

    /** Raw GET keeping status and headers. Null only on transport error. */
    private fun rawGet(
        url: String,
        headers: Map<String, String>,
    ): Triple<Int, List<Pair<String, String>>, String>? = try {
        val request = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        AppGraph.http.okHttp.newCall(request).execute().use { response ->
            Triple(
                response.code,
                response.headers.map { it.first to it.second },
                response.body?.let { readCapped(it.byteStream()) } ?: "",
            )
        }
    } catch (e: Throwable) {
        null
    }

    /** Raw POST keeping status. Throws on transport error so the
     *  caller logs the exact exception instead of a silent null. */
    private fun rawPost(
        url: String,
        json: String,
        headers: Map<String, String>,
    ): Triple<Int, List<Pair<String, String>>, String> {
        val request = Request.Builder().url(url)
            .post(json.toRequestBody("application/json".toMediaType()))
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        return AppGraph.http.okHttp.newCall(request).execute().use { response ->
            Triple(
                response.code,
                response.headers.map { it.first to it.second },
                response.body?.let { readCapped(it.byteStream()) } ?: "",
            )
        }
    }

    private fun readCapped(stream: java.io.InputStream): String {
        val buffer = ByteArray(64 * 1024)
        val out = java.io.ByteArrayOutputStream()
        while (out.size() < MAX_BODY) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, minOf(read, MAX_BODY - out.size()))
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    private fun parseLength(text: String?): Int? {
        if (text.isNullOrBlank()) return null
        val parts = text.trim().split(":").map { it.toIntOrNull() ?: return null }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    private fun parseViews(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return text.replace(Regex("[^0-9]"), "").toLongOrNull()
    }
}
