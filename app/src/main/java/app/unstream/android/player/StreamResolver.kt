package app.unstream.android.player

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import app.unstream.android.core.Track
import app.unstream.android.data.AppGraph
import app.unstream.android.data.PlayLog
import app.unstream.android.data.addSolverOptions
import app.unstream.android.data.pickBestMatch
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Turns a track that only has a page URL (YouTube, SoundCloud, or no URL at
 * all for catalog tracks) into a direct audio stream URL that ExoPlayer can
 * open, using yt-dlp through youtubedl-android.
 *
 * Resolved URLs are cached per track id. Signed stream URLs expire, so cache
 * entries carry an expiry taken from the URL itself when present and capped
 * at three hours otherwise.
 *
 * All resolves run one at a time behind a lock. yt-dlp is a Python process
 * and the floor device is a Redmi 9T, so parallel resolves would only fight
 * over CPU and memory. A watchdog kills a resolve that runs past the timeout
 * so a hung extractor cannot wedge playback forever.
 */
object StreamResolver {

    /** URI scheme used for media items that still need resolving. */
    const val SCHEME = "unstream"

    private const val TAG = "StreamResolver"
    private const val TIMEOUT_MS = 150_000L
    private const val INIT_RACE_MS = 10_000L
    private const val MAX_CACHE_ENTRIES = 64
    private const val MAX_CACHE_AGE_MS = 3L * 60L * 60L * 1000L
    private const val EXPIRY_SAFETY_MS = 5L * 60L * 1000L

    private data class Entry(val input: String, val url: String, val expiresAtMs: Long)

    private val cache = LinkedHashMap<String, Entry>(16, 0.75f, true)

    /** Live resolve status for the player buffering label. */
    val progress = kotlinx.coroutines.flow.MutableStateFlow("")

    private val resolveLock = Any()
    private val warming = mutableSetOf<String>()

    @Volatile
    private var appContext: Context? = null

    /** Process id of the warm resolve currently holding the lock, if any.
     *  A user initiated resolve kills it instead of waiting behind it. */
    @Volatile
    private var activeWarmProcessId: String? = null

    /**
     * Kept for existing callers. yt-dlp init itself is owned by
     * [app.unstream.android.data.YtDlpEngine] through AppGraph, so this
     * only makes sure AppGraph has a context.
     */
    fun init(context: Context) {
        appContext = context.applicationContext
        AppGraph.init(context)
    }

    /**
     * Starts yt-dlp initialization in the background through the shared
     * engine. First init unpacks the bundled Python runtime and can take
     * a while, so the service calls this at startup instead of paying for
     * it on the first play press.
     */
    fun preInit() {
        AppGraph.ytDlp.warmUp()
    }

    /**
     * Blocking bridge to the shared engine init, for the loader thread.
     * Init failure is not swallowed or marked done here: the engine keeps
     * the failure state and the next resolve retries init.
     */
    private fun ensureInitialized() {
        AppGraph.ytDlp.ensureInitBlocking()
    }

    /**
     * What to hand yt-dlp for this track: its page URL when it has one,
     * otherwise a YouTube search for the artist and title, which is how
     * catalog tracks from Spotify, Deezer, or Apple become playable.
     */
    fun inputFor(track: Track): String? {
        // Only YouTube and SoundCloud page URLs are yt-dlp inputs.
        // Catalog pages (Deezer, Apple, Spotify) are not audio pages:
        // handing one to yt-dlp fails every resolve, so those tracks
        // go through scored YouTube search like downloads do.
        track.sourceUrl?.takeIf { isYtDlpPage(it) }?.let { return it }
        // Eight candidates, scored: first hit alone is how a remix
        // with the official duration wins playback.
        return track.query.takeIf { it.isNotBlank() }?.let { "ytsearch8:$it" }
    }

    /** Host of a trimmed http(s) URL, or null for anything malformed. */
    private fun webHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true) &&
            !trimmed.startsWith("http://", ignoreCase = true)
        ) return null
        return runCatching { java.net.URI(trimmed).host }
            .getOrNull()?.lowercase()?.trimEnd('.')
    }

    /** True for page URLs yt-dlp can extract audio from directly. */
    fun isYtDlpPage(url: String?): Boolean {
        val trimmed = url?.trim() ?: return false
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val host = webHost(trimmed) ?: return false
        return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "soundcloud.com" || host.endsWith(".soundcloud.com")
    }

    /** First stream URL line from yt-dlp -g output, if any. */
    fun extractStreamUrl(out: String?): String? = out
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }

    /** Short specific yt-dlp failure line for the toast and report. */
    fun cleanYtError(raw: String?): String {
        val lines = raw.orEmpty().lineSequence().map { it.trim() }
            .filter { it.isNotBlank() }.toList()
        val pick = lines.lastOrNull { it.contains("ERROR", ignoreCase = true) }
            ?: lines.lastOrNull()
            ?: "stream resolve failed"
        val cleaned = pick.removePrefix("ERROR:").trim()
        // Bot-wall and cookie advice never reach the user.
        return if (app.unstream.android.data.isYouTubeBotWall(cleaned) ||
            cleaned.contains("cookies", ignoreCase = true)
        ) {
            "YouTube blocked that track on this connection"
        } else {
            cleaned.take(180)
        }
    }

    /** True when ExoPlayer cannot open this track without resolving first. */
    fun needsResolve(track: Track): Boolean {
        if (!track.localUri.isNullOrBlank()) return false
        if (!track.localPath.isNullOrBlank()) return false
        // Live radio plays its stream URL directly; yt-dlp has nothing to do.
        if (track.source == app.unstream.android.core.Source.RADIO &&
            track.sourceUrl?.startsWith("http") == true
        ) return false
        return !isDirectPlayable(track.sourceUrl)
    }

    /** True for URLs that already point at an audio stream or file. */
    fun isDirectPlayable(url: String?): Boolean {
        val trimmed = url?.trim() ?: return false
        val lower = trimmed.lowercase()
        if (lower.startsWith("content://") || lower.startsWith("file://")) return true
        val host = webHost(trimmed) ?: return false
        if (host == "googlevideo.com" || host.endsWith(".googlevideo.com") ||
            host == "sndcdn.com" || host.endsWith(".sndcdn.com")
        ) return true
        val path = (runCatching { java.net.URI(trimmed).path }.getOrNull() ?: "")
            .lowercase()
        return path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".aac") ||
            path.endsWith(".opus") || path.endsWith(".ogg") || path.endsWith(".flac") ||
            path.endsWith(".wav") || path.endsWith(".webm")
    }

    fun cachedUrl(trackId: String, input: String): String? = synchronized(cache) {
        val entry = cache[trackId] ?: return null
        if (entry.input != input || System.currentTimeMillis() >= entry.expiresAtMs) {
            cache.remove(trackId)
            null
        } else {
            entry.url
        }
    }

    fun invalidate(trackId: String) {
        synchronized(cache) { cache.remove(trackId) }
    }

    /**
     * Track ids whose last resolve produced a teaser. Warm prefetch skips
     * them (the same wrong pick would come back and never be played), while
     * a real play still resolves fresh in case a good source appears.
     */
    private val previewRejected = java.util.Collections.synchronizedSet(HashSet<String>())

    fun markPreviewRejected(trackId: String) {
        previewRejected += trackId
    }

    fun hasPreviewRejected(trackId: String): Boolean = trackId in previewRejected

    /**
     * Resolves synchronously. Called from the player's loader thread through
     * the resolving data source, where blocking is expected and shows up as
     * buffering. Throws IOException on failure so the player surfaces an
     * error and the controller can skip to the next track.
     */
    fun resolveBlocking(
        trackId: String,
        input: String?,
        warm: Boolean = false,
        catalogTitle: String? = null,
        catalogArtists: List<String> = emptyList(),
        catalogDurationSec: Int? = null,
        previewUrl: String? = null,
    ): String {
        if (input.isNullOrBlank()) {
            throw IOException("No source to resolve for track $trackId")
        }
        cachedUrl(trackId, input)?.let { return it }
        if (!warm) {
            // The track the user tapped wins over a background warm.
            activeWarmProcessId?.let { AppGraph.ytDlp.destroyProcess(it) }
        }
        synchronized(resolveLock) {
            cachedUrl(trackId, input)?.let { return it }
            // Live step log, persisted after every step with elapsed
            // time. The old report only wrote at the end, so any hang
            // left a stale "init starting" line and no evidence.
            val resolveStart = System.currentTimeMillis()
            val steps = StringBuilder()
            // Race entrants log from IO threads in parallel; the
            // step log must stay coherent under them.
            fun logLive(line: String) {
                synchronized(steps) {
                    val elapsed = System.currentTimeMillis() - resolveStart
                    steps.append("t+${elapsed}ms ").append(line).append('\n')
                    if (!warm) {
                        progress.value = line
                        // Background prefetch must not overwrite the report
                        // of the track the user actually played.
                        PlayLog.record(appContext, steps.toString().trim())
                    }
                    Log.w(TAG, line)
                }
            }
            val header = "track=$trackId title=${catalogTitle ?: "?"} input=$input"
            logLive(header)
            logLive(
                "yt-dlp initialized=${AppGraph.ytDlp.isInitialized} " +
                    "progress=${AppGraph.ytDlp.initProgress.value}",
            )
            val query = listOf(
                catalogArtists.joinToString(" "), catalogTitle ?: "",
            ).joinToString(" ").trim()

            // SOURCE RACE: every full-stream source in parallel,
            // first verified hit wins. InnerTube tries tokenless
            // visionOS identities; JioSaavn and SoundCloud carry the
            // play when YouTube refuses a video; Audius is the
            // staggered long shot. A SoundCloud native track enters
            // with its own permalink, no search gamble. Piped and
            // Invidious were removed: no public instance answered
            // searches in Dec 2026 and dead hosts cost 15s per miss.
            if (query.isNotBlank() && appContext != null) {
                val context = appContext!!
                val soundCloudNative = input.takeIf { url ->
                    isYtDlpPage(url) && webHost(url)?.let {
                        it == "soundcloud.com" || it.endsWith(".soundcloud.com")
                    } == true
                }
                val immediate = mutableListOf<
                    Pair<String, suspend () -> app.unstream.android.data.AltSources.Hit?>
                    >()
                if (soundCloudNative != null) {
                    immediate += "soundcloud-native" to suspend {
                        val url = AppGraph.catalog(context)
                            .soundCloudNativeStream(soundCloudNative)
                        url?.let {
                            app.unstream.android.data.AltSources.Hit(
                                source = "soundcloud-native",
                                url = it,
                                title = catalogTitle ?: query,
                                artist = catalogArtists.firstOrNull(),
                                durationSec = catalogDurationSec,
                                bitrateKbps = 128,
                                mimeType = "audio/mpeg",
                            )
                        }
                    }
                } else {
                    immediate += "soundcloud" to suspend {
                        val url = AppGraph.catalog(context)
                            .soundCloudDirectStream(
                                query, catalogTitle ?: query,
                                catalogArtists, catalogDurationSec,
                            ) { line -> logLive(line) }
                        url?.let {
                            app.unstream.android.data.AltSources.Hit(
                                source = "soundcloud",
                                url = it,
                                title = catalogTitle ?: query,
                                artist = catalogArtists.firstOrNull(),
                                durationSec = catalogDurationSec,
                                bitrateKbps = 128,
                                mimeType = "audio/mpeg",
                            )
                        }
                    }
                }
                immediate += "innertube" to suspend {
                    innerTubeHit(
                        input, query, catalogTitle, catalogArtists,
                        catalogDurationSec,
                    ) { line -> logLive(line) }
                }
                logLive(
                    "source race start: jiosaavn, " +
                        immediate.joinToString(", ") { it.first } +
                        ", audius (staggered)",
                )
                // Do NOT runBlocking here. This runs on ExoPlayer's
                // loader thread, which the player interrupts when it
                // cancels a previous load; the stale interrupt flag
                // makes runBlocking throw InterruptedException
                // (null message) instantly and cancel the race before
                // any entrant logs. That is exactly the t+2ms
                // "source race error: null" seen on device. Wait on a
                // latch instead, clearing and ignoring interrupts.
                Thread.interrupted()
                val hit = runCatching {
                    val latch = java.util.concurrent.CountDownLatch(1)
                    val result = java.util.concurrent.atomic.AtomicReference<
                        app.unstream.android.data.AltSources.Hit?>()
                    val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
                    val raceJob = CoroutineScope(
                        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO,
                    ).launch {
                        try {
                            result.set(
                                app.unstream.android.data.AltSources.race(
                                    http = AppGraph.http,
                                    query = query,
                                    title = catalogTitle ?: query,
                                    artists = catalogArtists,
                                    durationSec = catalogDurationSec,
                                    maxKbps = 320,
                                    log = { line -> logLive(line) },
                                    immediate = immediate,
                                ),
                            )
                        } catch (e: Throwable) {
                            failure.set(e)
                        } finally {
                            latch.countDown()
                        }
                    }
                    val deadline = System.currentTimeMillis() + 30_000L
                    while (true) {
                        try {
                            val remaining = deadline - System.currentTimeMillis()
                            if (remaining <= 0 || latch.await(
                                    remaining,
                                    java.util.concurrent.TimeUnit.MILLISECONDS,
                                )
                            ) break
                        } catch (_: InterruptedException) {
                            // Stale player interrupt: clear and keep waiting.
                            Thread.interrupted()
                            logLive("source race: ignored loader interrupt")
                        }
                    }
                    if (latch.count > 0L) {
                        raceJob.cancel()
                        logLive("source race: latch timeout, giving up")
                    }
                    failure.get()?.let { throw it }
                    result.get()
                }.onFailure {
                    logLive(
                        "source race error: ${it.javaClass.name}: ${it.message}\n" +
                            it.stackTraceToString().lineSequence().take(8)
                                .joinToString("\n"),
                    )
                }.getOrNull()
                if (hit != null) {
                    synchronized(cache) {
                        cache[trackId] = Entry(input, hit.url, expiryFor(hit.url))
                        while (cache.size > MAX_CACHE_ENTRIES) {
                            cache.remove(cache.keys.first())
                        }
                    }
                    progress.value = ""
                    logLive(
                        "RESULT ok ${hit.source} kbps=${hit.bitrateKbps ?: 0} " +
                            "host=${hostOf(hit.url)} " +
                            "totalMs=${System.currentTimeMillis() - resolveStart}",
                    )
                    return hit.url
                }
                logLive("source race found nothing, falling through")
            }

            // Prefetch only uses the fast HTTP sources above. Spawning
            // yt-dlp for a track the user has not picked yet burned
            // battery, held a process permit during real playback and
            // overwrote the play report with unrelated diagnostics.
            if (warm) {
                progress.value = ""
                throw IOException("warm resolve: source race found nothing")
            }

            // yt-dlp path. Bounded wait with live updates; a labeled
            // preview beats infinite buffering when init is slow.
            if (!AppGraph.ytDlp.isInitialized) {
                AppGraph.ytDlp.warmUp()
                val waitStart = System.currentTimeMillis()
                val waitLimit = 45_000L
                while (!AppGraph.ytDlp.isInitialized &&
                    System.currentTimeMillis() - waitStart < waitLimit
                ) {
                    Thread.sleep(1_000)
                    logLive(
                        "waiting yt-dlp init " +
                            "${(System.currentTimeMillis() - waitStart) / 1000}s: " +
                            AppGraph.ytDlp.initProgress.value,
                    )
                }
            }
            try {
                ensureInitialized()
                logLive("yt-dlp init ready: ${AppGraph.ytDlp.initProgress.value}")
            } catch (e: Throwable) {
                logLive(
                    "RESULT fail yt-dlp init: " +
                        "${e.javaClass.simpleName}: ${e.message}",
                )
                logLive("init trace:\n" + AppGraph.ytDlp.initReport().trim())
                throw IOException(
                    "other: yt-dlp init failed | ${cleanYtError(e.message)}", e,
                )
            }
            val processId = "unstream-stream-$trackId-${System.nanoTime()}"
            if (warm) activeWarmProcessId = processId
            val watchdog = Thread({
                try {
                    // Loop, not once: the attempt chain can start new
                    // yt-dlp processes after the first kill.
                    while (true) {
                        Thread.sleep(TIMEOUT_MS)
                        Log.w(TAG, "Resolve timed out for $trackId, killing yt-dlp process")
                        runCatching { AppGraph.ytDlp.destroyProcess(processId) }
                    }
                } catch (_: InterruptedException) {
                    // Resolve finished in time.
                }
            }, "unstream-resolve-watchdog").apply { isDaemon = true }
            watchdog.start()
            val startedAt = resolveStart
            fun logStep(line: String) = logLive(line)
            try {
                logStep(
                    "track=$trackId title=${catalogTitle ?: "?"} " +
                        "artists=${catalogArtists.joinToString(",")} input=$input",
                )
                logStep("yt-dlp version=${AppGraph.ytDlp.version() ?: "unknown"}")
                val searchQuery = if (input.startsWith("ytsearch")) {
                    input.substringAfter(':', "")
                } else {
                    listOf(catalogArtists.joinToString(" "), catalogTitle ?: "")
                        .joinToString(" ").trim()
                }
                var lastError: String? = null

                fun attempt(label: String, target: String, extra: List<Pair<String, String>>): String? {
                    val attemptStart = System.currentTimeMillis()
                    val safeTarget = target.trim()
                    if (safeTarget.startsWith("-") ||
                        (!safeTarget.startsWith("https://") && !safeTarget.startsWith("http://"))
                    ) {
                        lastError = "stream target was not a web link"
                        logStep("$label: skipped, input is not an http(s) link")
                        return null
                    }
                    return try {
                        val request = YoutubeDLRequest(safeTarget).apply {
                            addSolverOptions()
                            // Any audio format: m4a-only selection fails
                            // when YouTube serves only SABR or opus.
                            addOption("-f", "bestaudio/best")
                            addOption("-g")
                            addOption("--no-playlist")
                            addOption("--no-warnings")
                            addOption("--socket-timeout", "20")
                            extra.forEach { (k, v) -> addOption(k, v) }
                        }
                        // Live progress while extraction runs: on a
                        // Redmi 9T over VPN this legitimately takes
                        // tens of seconds, and a silent spinner reads
                        // as a hang.
                        val ticker = Thread({
                            try {
                                while (true) {
                                    Thread.sleep(5_000)
                                    logStep(
                                        "$label: extracting " +
                                            "${(System.currentTimeMillis() - attemptStart) / 1000}s",
                                    )
                                }
                            } catch (_: InterruptedException) {
                            }
                        }, "unstream-extract-ticker").apply { isDaemon = true }
                        ticker.start()
                        val response = try {
                            AppGraph.ytDlp.executeBlocking(request, processId, 90_000L)
                        } finally {
                            ticker.interrupt()
                        }
                        val url = extractStreamUrl(response.out)
                        if (url == null) {
                            lastError = "yt-dlp returned no stream URL"
                            logStep("$label: no URL, stderr tail=" +
                                cleanYtError(response.err))
                            null
                        } else {
                            val probe = probeStream(url)
                            logStep(
                                "$label: OK host=${hostOf(url)} probe=$probe " +
                                    "ms=${System.currentTimeMillis() - attemptStart}",
                            )
                            if (probe == 403 || probe == 404 || probe == 410) {
                                lastError = "stream URL rejected, HTTP $probe"
                                null
                            } else {
                                url
                            }
                        }
                    } catch (e: Throwable) {
                        lastError = cleanYtError(e.message)
                        logStep(
                            "$label: FAIL ms=${System.currentTimeMillis() - attemptStart} " +
                                "error=$lastError",
                        )
                        null
                    }
                }

                var effectiveInput: String? = null
                var inputComputed = false
                fun computeEffectiveInput(): String? {
                    if (inputComputed) return effectiveInput
                    inputComputed = true
                    // Search inputs resolve through scored matching first,
                    // so playback gets the official track, not a remix.
                    effectiveInput = if (input.startsWith("ytsearch")) {
                        val entries = AppGraph.ytDlp
                            .searchEntriesBlocking("ytsearch8", searchQuery) { err ->
                                logStep("ytsearch8 error=$err")
                            }
                        logStep("ytsearch8 entries=${entries.size}")
                        val pick = pickBestMatch(
                            entries = entries,
                            catalogTitle = catalogTitle ?: searchQuery,
                            catalogArtists = catalogArtists,
                            targetSec = catalogDurationSec,
                            url = { it.url },
                            title = { it.title },
                            channel = { it.uploader ?: it.artist },
                            durationSec = { it.durationSec },
                            viewCount = { it.viewCount },
                            log = { logStep("ytsearch $it") },
                        )
                        logStep("pick=${pick?.title ?: "none"} url=${pick?.url ?: "-"}")
                        // No gated pick means no YouTube attempt: handing
                        // yt-dlp the raw ytsearch input would take its
                        // first result, wrong artist and all.
                        pick?.url
                    } else {
                        input
                    }
                    return effectiveInput
                }

                var resolved: String? = null
                var soundCloudTried = false
                fun trySoundCloudFallback() {
                    if (soundCloudTried || query.isBlank() ||
                        input.contains("soundcloud.com", ignoreCase = true)
                    ) return
                    soundCloudTried = true
                    val entries = AppGraph.ytDlp
                        .searchEntriesBlocking("scsearch5", query) { err ->
                            logStep("scsearch5 error=$err")
                        }
                    logStep("scsearch5 entries=${entries.size}")
                    val pick = pickBestMatch(
                        entries = entries,
                        catalogTitle = catalogTitle ?: searchQuery,
                        catalogArtists = catalogArtists,
                        targetSec = catalogDurationSec,
                        url = { it.url },
                        title = { it.title },
                        channel = { it.uploader ?: it.artist },
                        durationSec = { it.durationSec },
                        viewCount = { it.viewCount },
                        log = { logStep("scsearch $it") },
                    )
                    if (pick != null) {
                        logStep("soundcloud pick=${pick.title} url=${pick.url}")
                        resolved = attempt("soundcloud", pick.url, emptyList())
                    }
                }

                // SoundCloud search is one quick yt-dlp run and still
                // works when YouTube's player refuses this connection.
                // For a SoundCloud link there is no search, the URL is
                // already the track.
                val isSoundCloudLink = input.contains("soundcloud.com", ignoreCase = true)
                if (!isSoundCloudLink) {
                    logStep("trying SoundCloud search via yt-dlp")
                    trySoundCloudFallback()
                }

                if (resolved == null) {
                    val target = computeEffectiveInput()
                    // yt-dlp's own default ladder is (tv_samsung, visionos):
                    // tv_samsung bootstraps the visitor and visionOS returns
                    // direct audio that plays in full without a PO token.
                    // Forcing android_vr,web here was the broken path
                    // ("YouTube blocked that track on this connection").
                    // visionOS is repeated explicitly and android_vr,web is
                    // kept only as the last resort for old extractor
                    // behaviour.
                    val attempts = if (isSoundCloudLink) {
                        listOf("soundcloud-link" to emptyList())
                    } else {
                        listOf(
                            "youtube-default" to emptyList(),
                            "youtube-visionos" to listOf(
                                "--extractor-args" to "youtube:player_client=tv_samsung,visionos",
                            ),
                            "youtube-vr-web" to listOf(
                                "--extractor-args" to "youtube:player_client=android_vr,web",
                            ),
                        )
                    }
                    for ((label, extra) in attempts) {
                        if (target == null) {
                            logStep("youtube skipped, no candidate passed the match gate")
                            break
                        }
                        resolved = attempt(label, target, extra)
                        // InterruptedException is never a final answer:
                        // the process was destroyed or the loader thread
                        // interrupted, not a real extraction failure.
                        if (resolved == null &&
                            lastError?.contains("Interrupted", ignoreCase = true) == true
                        ) {
                            logStep("$label: interrupted, retrying once with full bound")
                            Thread.sleep(500)
                            resolved = attempt("$label-retry", target, extra)
                        }
                        if (resolved != null) break
                        // The bundled extractor ages fast. One self update
                        // per process, then retry, beats failing every track
                        // until the user finds the Settings button.
                        if (label == "youtube-default" && !updateAttempted &&
                            lastError?.contains("Interrupted", ignoreCase = true) != true
                        ) {
                            updateAttempted = true
                            logStep("updating yt-dlp once, bundled version may be stale")
                            runCatching { AppGraph.ytDlp.updateBlocking() }
                                .onSuccess { logStep("yt-dlp updated: $it") }
                                .onFailure { logStep("yt-dlp update failed: ${cleanYtError(it.message)}") }
                            resolved = attempt("youtube-after-update", target, emptyList())
                            if (resolved != null) break
                        }
                    }
                }

                val finalUrl = resolved
                if (finalUrl != null) {
                    synchronized(cache) {
                        cache[trackId] = Entry(input, finalUrl, expiryFor(finalUrl))
                        while (cache.size > MAX_CACHE_ENTRIES) {
                            cache.remove(cache.keys.first())
                        }
                    }
                    progress.value = ""
                    logStep("RESULT ok totalMs=${System.currentTimeMillis() - startedAt}")
                    if (!warm) PlayLog.record(appContext, steps.toString().trim())
                    return finalUrl
                }

                // Preview fallback last, clearly logged and never
                // cached as the full track, so the next play retries
                // full resolve. Something playing beats silence when
                // every full source is walled on this network.
                if (!previewUrl.isNullOrBlank() && !warm) {
                    logStep("RESULT preview fallback (30s preview), full resolve failed: $lastError")
                    PlayLog.record(appContext, steps.toString().trim())
                    return previewUrl
                }
                logStep("RESULT fail totalMs=${System.currentTimeMillis() - startedAt}")
                if (!warm) PlayLog.record(appContext, steps.toString().trim())
                throw IOException("other: stream resolve failed | ${lastError ?: "unknown"}")
            } finally {
                watchdog.interrupt()
                if (activeWarmProcessId == processId) activeWarmProcessId = null
            }
        }
    }

    /**
     * InnerTube as one race entrant: search, scored pick, player
     * attempt. Tokenless visionOS identities go first; a per-video
     * LOGIN_REQUIRED only falls through to the next identity and the
     * alternative sources instead of disabling InnerTube globally.
     * Blocking calls run on the race IO dispatcher.
     */
    private fun innerTubeHit(
        input: String,
        query: String,
        catalogTitle: String?,
        catalogArtists: List<String>,
        catalogDurationSec: Int?,
        log: (String) -> Unit,
    ): app.unstream.android.data.AltSources.Hit? {
        val innerTube = app.unstream.android.data.InnerTube
        if (innerTube.isRateLimited()) {
            log("innertube skipped, rate-limit cooldown active")
            return null
        }
        val directVideoId = innerTube.videoIdOf(input)
        val candidates = when {
            directVideoId != null -> listOf(
                app.unstream.android.data.InnerTube.Candidate(
                    directVideoId, catalogTitle ?: query, null,
                    catalogDurationSec, null,
                ),
            )
            query.isNotBlank() -> {
                log("innertube search: $query")
                runCatching {
                    innerTube.search(query, context = appContext) { log(it) }
                }.onFailure {
                    log("innertube search error: ${it.message}")
                }.getOrDefault(emptyList())
            }
            else -> emptyList()
        }
        log("innertube candidates=${candidates.size}")
        val ranked = if (directVideoId != null) {
            candidates
        } else {
            val pick = pickBestMatch(
                entries = candidates,
                catalogTitle = catalogTitle ?: query,
                catalogArtists = catalogArtists,
                targetSec = catalogDurationSec,
                url = { it.videoId },
                title = { it.title },
                channel = { it.channel },
                durationSec = { it.durationSec },
                viewCount = { it.viewCount },
                log = { log("innertube $it") },
            )
            log("innertube pick=${pick?.title ?: "none"} id=${pick?.videoId ?: "-"}")
            // Runner-ups pass the same gate as the pick. An ungated
            // runner-up is how a wrong-artist stream still plays
            // when the right candidate fails to resolve.
            val gated = candidates.filter { candidate ->
                app.unstream.android.data.acceptsMatch(
                    catalogTitle ?: query, catalogArtists,
                    catalogDurationSec, candidate.title,
                    candidate.channel, candidate.durationSec,
                )
            }
            listOfNotNull(pick) + gated.filter { it != pick }.take(2)
        }
        for ((index, candidate) in ranked.withIndex()) {
            if (innerTube.isRateLimited()) break
            log(
                "innertube candidate ${index + 1}/${ranked.size} " +
                    "id=${candidate.videoId} title=${candidate.title}",
            )
            val resolved = runCatching {
                innerTube.resolveStream(
                    appContext, candidate.videoId, log = { log(it) },
                )
            }.onFailure {
                log("innertube resolve error: ${it.message}")
            }.getOrNull() ?: continue
            return app.unstream.android.data.AltSources.Hit(
                source = "innertube-${resolved.client}",
                url = resolved.url,
                title = candidate.title,
                artist = candidate.channel,
                durationSec = candidate.durationSec,
                bitrateKbps = resolved.bitrate / 1000,
                mimeType = resolved.mimeType,
            )
        }
        return null
    }

    /** Suspending variant for callers off the loader thread. */
    suspend fun resolve(track: Track): String? = withContext(Dispatchers.IO) {
        runCatching {
            resolveBlocking(
                trackId = track.id,
                input = inputFor(track),
                catalogTitle = track.title,
                catalogArtists = track.artists,
                catalogDurationSec = track.durationSec,
                previewUrl = track.previewUrl,
            )
        }
            .onFailure { Log.w(TAG, "Resolve failed for ${track.id}", it) }
            .getOrNull()
    }

    /**
     * Resolves a track in the background so a later skip or auto-advance
     * starts instantly. Duplicate warm calls for the same track collapse
     * into one, and failures are only logged: the real attempt happens when
     * the track actually plays.
     */
    fun warm(track: Track?, scope: CoroutineScope) {
        if (track == null || !needsResolve(track)) return
        if (hasPreviewRejected(track.id)) return
        if (isMetered()) return
        val input = inputFor(track) ?: return
        if (cachedUrl(track.id, input) != null) return
        synchronized(warming) {
            if (!warming.add(track.id)) return
        }
        scope.launch(Dispatchers.IO) {
            try {
                runCatching {
                    resolveBlocking(
                        trackId = track.id,
                        input = input,
                        warm = true,
                        catalogTitle = track.title,
                        catalogArtists = track.artists,
                        catalogDurationSec = track.durationSec,
                        previewUrl = track.previewUrl,
                    )
                }
                    .onFailure { Log.w(TAG, "Warm resolve failed for ${track.id}: ${it.message}") }
            } finally {
                synchronized(warming) { warming.remove(track.id) }
            }
        }
    }

    @Volatile
    private var updateAttempted = false

    private fun hostOf(url: String): String =
        runCatching { URL(url).host }.getOrDefault("?")

    /**
     * Range probe of the stream URL with a browser identity. Returns
     * the HTTP status, or -1 when the probe itself could not run, in
     * which case the player still gets its chance.
     */
    private fun probeStream(url: String): Int = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        )
        connection.setRequestProperty("Range", "bytes=0-1023")
        val code = connection.responseCode
        runCatching { connection.inputStream.close() }
        connection.disconnect()
        code
    } catch (e: Throwable) {
        -1
    }

    private fun isMetered(): Boolean {
        val context = appContext ?: return true
        val manager = context.getSystemService(ConnectivityManager::class.java)
            ?: return true
        val network = manager.activeNetwork ?: return true
        val caps = manager.getNetworkCapabilities(network) ?: return true
        // Prefetch only on a validated unmetered connection. A missing or
        // unknown network must not trigger background resolves.
        return !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private val expireRe = Regex("[?&]expire=(\\d+)")

    private fun expiryFor(url: String): Long {
        val now = System.currentTimeMillis()
        val cap = now + MAX_CACHE_AGE_MS
        val expireSec = expireRe.find(url)?.groupValues?.getOrNull(1)
            ?.toLongOrNull() ?: return cap
        val fromUrl = expireSec * 1000L - EXPIRY_SAFETY_MS
        // An already expired URL is never cached as if it were fresh.
        return if (fromUrl > now) minOf(cap, fromUrl) else now
    }
}
