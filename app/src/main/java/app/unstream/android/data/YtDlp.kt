package app.unstream.android.data

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** One flat yt-dlp entry: search row, playlist row or a single video. */
data class YtEntry(
    val id: String,
    val title: String,
    val url: String,
    val durationSec: Int?,
    val uploader: String?,
    val artist: String?,
    val thumbnail: String?,
    val thumbnails: List<Pair<Int, String>> = emptyList(),
    val uploadDate: String? = null,
    val viewCount: Long? = null,
) {
    /** Small artwork for lists, larger for collection headers. */
    fun artwork(preferSmall: Boolean): String? {
        if (thumbnails.isEmpty()) return thumbnail
        val sorted = thumbnails.sortedBy { it.first }
        return if (preferSmall) {
            (sorted.firstOrNull { it.first >= 300 } ?: sorted.last()).second
        } else {
            (sorted.lastOrNull { it.first <= 800 } ?: sorted.first()).second
        }
    }
}

data class YtCollection(
    val title: String,
    val owner: String?,
    val thumbnail: String?,
    val entries: List<YtEntry>,
    val isPlaylist: Boolean,
)

/**
 * Wrapper around youtubedl-android. This engine is the single owner of
 * yt-dlp initialization for search, downloads and stream resolving: every
 * caller goes through [ensureInit], never YoutubeDL.init directly.
 * Initialization is lazy and off the main thread (first use unpacks Python).
 * At most 3 yt-dlp processes run at once, which keeps a 4 GB phone
 * responsive while downloads (2) and one search can overlap. Audio is
 * downloaded in its source format (m4a/opus) without FFmpeg transcoding.
 */
class YtDlpEngine(context: Context) {
    private val appContext = context.applicationContext
    private val processGate = Semaphore(PROCESS_PERMITS)

    @Volatile
    private var initialized = false
    private val initMutex = Mutex()

    private val _initError = MutableStateFlow<String?>(null)

    /**
     * Last init failure message, null once init has succeeded (or before
     * the first attempt). A failed init is never marked initialized, so
     * the next [ensureInit] retries instead of failing forever.
     */
    val initError: StateFlow<String?> = _initError.asStateFlow()

    val isInitialized: Boolean get() = initialized

    private val _initProgress = MutableStateFlow("yt-dlp engine not started")
    /** Live init step for UI and the play report, never stuck silent. */
    val initProgress: StateFlow<String> = _initProgress.asStateFlow()

    @Volatile private var initStartedAtMs = 0L

    private val initSteps = StringBuilder()

    /**
     * Timestamped init trace, persisted after every substep. If
     * YoutubeDL.init itself hangs on a device, the last line names the
     * exact substep it died in instead of a generic "init starting".
     */
    @Synchronized
    private fun initStep(step: String) {
        val elapsed = if (initStartedAtMs == 0L) 0
            else System.currentTimeMillis() - initStartedAtMs
        initSteps.append("t+${elapsed}ms ").append(step).append('\n')
        _initProgress.value = step
        runCatching {
            appContext.getSharedPreferences("unstream_diag", Context.MODE_PRIVATE)
                .edit().putString("last_init_report", initSteps.toString().take(12_000))
                .apply()
        }
    }

    fun initReport(): String = synchronized(this) { initSteps.toString() }
    @Volatile private var initJob: Deferred<Unit>? = null
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Milliseconds since init started, 0 when idle or done. */
    fun initElapsedMs(): Long =
        if (initialized || initStartedAtMs == 0L) 0L
        else System.currentTimeMillis() - initStartedAtMs

    private val _version = MutableStateFlow<String?>(null)

    /** yt-dlp version, filled after init and after update. Settings
     *  collects this instead of reading once before init finishes. */
    val versionFlow: StateFlow<String?> = _version.asStateFlow()

    @Volatile private var warmUpStarted = false

    /** Warm up in the background so the first search is not the slow one.
     *  Single-flight: prewarm at launch plus first play must not queue
     *  two init waiters. */
    fun warmUp() {
        if (initialized || warmUpStarted) return
        warmUpStarted = true
        engineScope.launch {
            runCatching { ensureInit() }
                .onFailure { warmUpStarted = false }
        }
    }

    /**
     * The one init path. Concurrent callers serialize on [initMutex] and
     * all observe the same outcome: success sets [initialized] once,
     * failure records [initError] and rethrows so the caller can surface
     * it, and a later call retries.
     */
    suspend fun ensureInit(timeoutMs: Long = INIT_TIMEOUT_MS) {
        if (initialized) return
        val job = initMutex.withLock {
            if (initialized) return
            initJob?.takeIf { it.isActive } ?: engineScope.async {
                initStartedAtMs = System.currentTimeMillis()
                synchronized(this@YtDlpEngine) { initSteps.setLength(0) }
                try {
                    initStep("init start, checking bundled yt-dlp $BUNDLED_YTDLP_VERSION")
                    replaceStaleBundledBinary()
                    repairBrokenPythonCache()
                    initStep("stale binary check done")
                    val cached = listOf(appContext.noBackupFilesDir, appContext.filesDir)
                        .any { java.io.File(it, "youtubedl-android/packages/python").exists() }
                    initStep(
                        if (cached) "cached Python runtime found, calling YoutubeDL.init"
                        else "no cached runtime, YoutubeDL.init will unpack Python (one time)",
                    )
                    YoutubeDL.getInstance().init(appContext)
                    initStep("YoutubeDL.init returned")
                    initialized = true
                    _initError.value = null
                    _version.value = version()
                    initStep("yt-dlp ready, version=${_version.value}")
                } catch (e: Throwable) {
                    _initError.value = e.message ?: e.javaClass.simpleName
                    initStep(
                        "yt-dlp init failed: ${e.javaClass.simpleName}: ${_initError.value}",
                    )
                    throw e
                }
            }.also { initJob = it }
        }
        // Timeout only stops waiting. The shared job keeps unpacking in
        // the background and the next caller joins it, so a slow first
        // init never restarts or double-inits, and callers can fall
        // back to direct streams meanwhile.
        val done = withTimeoutOrNull(timeoutMs) { job.await(); true }
        if (done != true) {
            throw ProviderException(
                "network: yt-dlp init still running after ${timeoutMs / 1000}s " +
                    "(${_initProgress.value}, elapsed ${initElapsedMs() / 1000}s)",
            )
        }
    }

    /**
     * youtubedl-android only copies its bundled yt-dlp when the file is
     * missing, so an upgraded app kept running the year-old binary from
     * the first install forever, and the in-app updater needs GitHub,
     * which is not always reachable. The APK bundles a current zipapp
     * as res/raw/ytdlp (app resources win over library resources); when
     * the marker differs, delete the stale copy so init installs the
     * bundled one. A newer self-updated binary is kept.
     */
    private fun replaceStaleBundledBinary() {
        val prefs = appContext.getSharedPreferences("unstream_ytdlp", Context.MODE_PRIVATE)
        val marker = prefs.getString("bundled_marker", null)
        if (marker == BUNDLED_YTDLP_VERSION) return
        initStep("reading installed yt-dlp version before init")
        val current = runCatching {
            YoutubeDL.getInstance().version(appContext)
        }.getOrNull()
        initStep("installed version=${current ?: "none"}")
        if (current != null && current >= BUNDLED_YTDLP_VERSION) {
            prefs.edit().putString("bundled_marker", BUNDLED_YTDLP_VERSION).apply()
            return
        }
        // The library extracts under noBackupFilesDir, older builds used
        // filesDir. Check both, and only record the marker once every
        // stale copy is actually gone, otherwise a failed delete would
        // pin the old binary forever with no retry.
        val roots = listOf(appContext.noBackupFilesDir, appContext.filesDir)
        val allGone = roots.all { root ->
            val stale = java.io.File(root, "youtubedl-android/packages/yt-dlp/yt-dlp")
            !stale.exists() || runCatching { stale.delete() }.getOrDefault(false)
        }
        if (allGone) {
            prefs.edit().putString("bundled_marker", BUNDLED_YTDLP_VERSION).apply()
        }
    }

    /**
     * A first unpack killed mid-write (task swiped, low storage) leaves
     * a Python tree of zero-byte files that the library never repairs,
     * so every yt-dlp run fails to link. Detect and re-unpack once.
     */
    private fun repairBrokenPythonCache() {
        for (root in listOf(appContext.noBackupFilesDir, appContext.filesDir)) {
            val base = java.io.File(root, "youtubedl-android")
            val lib = java.io.File(base, "packages/python/usr/lib")
            if (lib.isDirectory && lib.listFiles()?.any { it.isFile && it.length() == 0L } == true) {
                initStep("broken python cache (zero-byte files), deleting to re-unpack")
                runCatching { java.io.File(base, "packages/python").deleteRecursively() }
            }
            val binary = java.io.File(base, "yt-dlp/yt-dlp")
            if (binary.exists() && binary.length() == 0L) {
                initStep("broken yt-dlp binary (zero bytes), deleting")
                runCatching { binary.delete() }
            }
        }
    }

    fun newProcessId(): String = "unstream-" + UUID.randomUUID().toString()

    fun destroyProcess(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    /**
     * Blocking execute on IO. Cancelling the calling coroutine destroys the
     * yt-dlp process, which is the only way to interrupt it.
     * Progress callback receives percent 0 to 100, ETA seconds, output line.
     */
    suspend fun execute(
        request: YoutubeDLRequest,
        processId: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        onProgress: (Float, Long, String) -> Unit = { _, _, _ -> },
    ): YoutubeDLResponse {
        ensureInit()
        // Permit wait counts against the timeout: zombie processes
        // holding every permit must fail this caller with an exact
        // error, never queue it forever behind a wedged engine.
        val response = withTimeoutOrNull(timeoutMs) {
            processGate.withPermit {
                withContext(Dispatchers.IO) {
                    val job = currentCoroutineContext()[Job]
                    val handle = job?.invokeOnCompletion { cause ->
                        if (cause != null) destroyProcess(processId)
                    }
                    try {
                        YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
                            onProgress(progress, eta, line)
                        }
                    } finally {
                        handle?.dispose()
                    }
                }
            }
        }
        return response ?: run {
            destroyProcess(processId)
            throw ProviderException(
                "network: yt-dlp timed out after ${timeoutMs / 1000}s " +
                    "(permits busy or process hung)",
            )
        }
    }

    /**
     * Blocking execute for the player loader thread. Still goes through
     * the shared process gate, so stream resolves count against the same
     * budget as downloads and search instead of bypassing it.
     */
    fun executeBlocking(
        request: YoutubeDLRequest,
        processId: String,
        timeoutMs: Long = EXECUTE_BLOCKING_TIMEOUT_MS,
    ): YoutubeDLResponse {
        ensureInitBlocking()
        return try {
            // Hard bound: this used to wait forever on the permit gate
            // or a hung process, which is exactly the infinite
            // buffering spinner with a stale report. On timeout the
            // process is destroyed so its permit frees.
            val response = runBlocking {
                withTimeoutOrNull(timeoutMs) {
                    processGate.withPermit {
                        withContext(Dispatchers.IO) {
                            YoutubeDL.getInstance().execute(request, processId, null)
                        }
                    }
                }
            }
            response ?: run {
                destroyProcess(processId)
                throw java.io.IOException(
                    "yt-dlp execute timed out after " +
                        "${timeoutMs / 1000}s (permits busy or process hung)",
                )
            }
        } catch (e: Throwable) {
            // Loader thread: any native Error becomes an IOException the
            // player can surface and skip past, never a crash.
            if (e is java.io.IOException) throw e
            throw java.io.IOException(
                "yt-dlp failed: ${e.javaClass.simpleName}: ${e.message}", e,
            )
        }
    }

    /** Blocking bridge to the one init path, for loader threads. */
    fun ensureInitBlocking(timeoutMs: Long = INIT_TIMEOUT_MS) {
        if (initialized) return
        try {
            runBlocking { ensureInit(timeoutMs) }
        } catch (e: Throwable) {
            throw java.io.IOException(
                "yt-dlp init failed: ${e.javaClass.simpleName}: ${e.message}", e,
            )
        }
    }

    private fun baseRequest(target: String): YoutubeDLRequest {
        val safe = target.trim()
        // A target starting with "-" would be parsed as a yt-dlp option.
        if (safe.isEmpty() || safe.startsWith("-")) {
            throw ProviderException("other: that link is not a valid input")
        }
        return YoutubeDLRequest(safe).apply {
            addSolverOptions()
            addOption("--no-warnings")
            addOption("--socket-timeout", "15")
            addOption("--retries", "2")
        }
    }

    /**
     * Flat search, for example prefix "ytsearch12" or "scsearch5".
     * Parses the JSON-lines output of --dump-json. Returns empty on any
     * failure when [failSoft] is set (aggregated search), else throws.
     */
    suspend fun searchEntries(
        prefix: String,
        query: String,
        failSoft: Boolean = false,
    ): List<YtEntry> {
        val request = baseRequest("$prefix:$query").apply {
            addOption("--flat-playlist")
            addOption("--dump-json")
            addOption("--no-playlist")
        }
        val response = try {
            execute(request, newProcessId(), timeoutMs = SEARCH_TIMEOUT_MS)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (failSoft) return emptyList()
            throw ProviderException("other: search failed: ${e.message?.lineSequence()?.lastOrNull()}", e)
        }
        return withContext(Dispatchers.Default) { parseJsonLines(response.out) }
    }

    /** Blocking flat search for the player loader thread. Reports the
     *  real failure to the caller's log instead of a silent empty list. */
    fun searchEntriesBlocking(
        prefix: String,
        query: String,
        onError: (String) -> Unit = {},
    ): List<YtEntry> =
        try {
            runBlocking { searchEntries(prefix, query, failSoft = false) }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            onError("${e.javaClass.simpleName}: ${e.message?.lineSequence()?.lastOrNull()?.take(160)}")
            emptyList()
        }

    /** Flat playlist or single video resolve via --dump-single-json. */
    suspend fun resolve(url: String): YtCollection {
        val target = url.trim()
        if (!target.startsWith("https://") && !target.startsWith("http://")) {
            throw ProviderException("other: that link is not a web address")
        }
        val request = baseRequest(target).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--skip-download")
        }
        val response = try {
            execute(request, newProcessId(), timeoutMs = RESOLVE_TIMEOUT_MS)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // Never surface raw extractor text (bot wall, cookie advice,
            // wiki links). Catalog catches this and falls back to oEmbed
            // plus other sources; if that also fails the user sees one
            // friendly line from friendlyLinkError.
            throw ProviderException("other: " + friendlyLinkError(e.message), e)
        }
        return withContext(Dispatchers.Default) { parseCollection(response.out) }
    }

    private fun parseCollection(out: String): YtCollection {
        val json = try {
            JSONObject(out.trim().lineSequence().last { it.isNotBlank() })
        } catch (e: Exception) {
            throw ProviderException("other: that page had no readable media on it", e)
        }
        val entriesJson = json.arr("entries")?.objects().orEmpty()
        if (json.s("_type") == "playlist" || entriesJson.isNotEmpty()) {
            val entries = entriesJson.take(MAX_COLLECTION_ENTRIES).mapNotNull { parseEntry(it) }
            if (entries.isEmpty()) {
                throw ProviderException("not_found: that playlist appears to be empty or private")
            }
            val name = stripCollectionSuffix(json.s("title").orEmpty())
            val owner = cleanUploader(json.s("uploader") ?: json.s("channel"))
                .ifEmpty { cleanUploader(entries.first().uploader) }
                .ifEmpty { name }
                .takeIf { it.isNotBlank() }
            return YtCollection(
                title = name,
                owner = owner,
                thumbnail = parseEntry(json)?.artwork(preferSmall = false)
                    ?: entries.first().artwork(preferSmall = false),
                entries = entries,
                isPlaylist = true,
            )
        }
        val single = parseEntry(json)
            ?: throw ProviderException("other: that page had no readable media on it")
        return YtCollection(
            title = single.title,
            owner = single.uploader,
            thumbnail = single.artwork(preferSmall = false),
            entries = listOf(single),
            isPlaylist = false,
        )
    }

    private val updateMutex = Mutex()
    suspend fun update(): String {
        // Concurrent updates each grabbing some permits deadlock each
        // other. Serialize updates, and fail fast instead of hanging.
        val locked = withTimeoutOrNull(5_000) { updateMutex.lock(); true }
        if (locked != true) throw ProviderException("other: yt-dlp update already running")
        try {
        ensureInit()
        // Take every process permit: updating the binary while a download
        // or stream resolve is running it corrupts that attempt. New work
        // queues behind the update instead.
        var acquired = 0
        try {
            val gotAll = withTimeoutOrNull(20_000) {
                repeat(PROCESS_PERMITS) { processGate.acquire(); acquired++ }
                true
            }
            if (gotAll != true) throw ProviderException("other: yt-dlp busy, try update again later")
        } catch (e: Throwable) {
            repeat(acquired) { processGate.release() }
            throw e
        }
        try {
            return withContext(Dispatchers.IO) {
                val status = YoutubeDL.getInstance()
                    .updateYoutubeDL(appContext, YoutubeDL.UpdateChannel.STABLE)
                val version = version()
                _version.value = version
                when {
                    version != null -> "yt-dlp $version (${(status?.name?.lowercase() ?: "updated")})"
                    else -> "yt-dlp ${(status?.name?.lowercase() ?: "updated")}"
                }
            }
        } finally {
            repeat(acquired) { processGate.release() }
        }
        } finally {
            updateMutex.unlock()
        }
    }

    /** Blocking self update for the loader thread, used once when the
     *  bundled extractor is too old for current YouTube formats. */
    fun updateBlocking(): String = runBlocking { update() }

    fun version(): String? {
        // The library only records a version after a self update, so a
        // fresh install reported unknown even though a known bundled
        // zipapp is in the APK. Fall back to the bundled version.
        if (!initialized) return BUNDLED_YTDLP_VERSION
        // Reflective on purpose: the version accessor name has moved between
        // youtubedl-android releases, and a missing one must not break build.
        return try {
            val method = YoutubeDL::class.java.getMethod("version", Context::class.java)
            (method.invoke(YoutubeDL.getInstance(), appContext) as? String)
                ?.takeIf { it.isNotBlank() } ?: BUNDLED_YTDLP_VERSION
        } catch (e: Throwable) {
            try {
                val method = YoutubeDL::class.java.getMethod("versionName", Context::class.java)
                method.invoke(YoutubeDL.getInstance(), appContext) as? String
            } catch (e2: Throwable) {
                BUNDLED_YTDLP_VERSION
            }
        }
    }

    private fun parseJsonLines(out: String): List<YtEntry> =
        out.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("{") }
            .mapNotNull { line ->
                try {
                    parseEntry(JSONObject(line))
                } catch (e: Exception) {
                    null
                }
            }
            .toList()

    private fun parseEntry(json: JSONObject): YtEntry? {
        val id = json.s("id") ?: return null
        val rawUrl = json.s("webpage_url") ?: json.s("url")
        val url = when {
            rawUrl == null -> "https://www.youtube.com/watch?v=$id"
            rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
            else -> "https://www.youtube.com/watch?v=$id"
        }
        val thumbs = json.arr("thumbnails")?.objects().orEmpty().mapNotNull { t ->
            val u = t.s("url") ?: return@mapNotNull null
            (t.i("width") ?: 0) to u
        }
        val duration = json.d("duration")?.toInt()?.takeIf { it > 0 }
        return YtEntry(
            id = id,
            title = json.s("title").orEmpty(),
            url = url,
            durationSec = duration,
            uploader = json.s("uploader") ?: json.s("channel"),
            artist = json.s("artist") ?: json.s("creator"),
            thumbnail = json.s("thumbnail"),
            thumbnails = thumbs,
            uploadDate = json.s("upload_date"),
            viewCount = json.l("view_count"),
        )
    }

    private companion object {
        const val PROCESS_PERMITS = 3
        const val DEFAULT_TIMEOUT_MS = 15L * 60L * 1000L
        const val INIT_TIMEOUT_MS = 90_000L
        const val SEARCH_TIMEOUT_MS = 60_000L
        const val EXECUTE_BLOCKING_TIMEOUT_MS = 90_000L
        const val RESOLVE_TIMEOUT_MS = 90_000L
        const val MAX_COLLECTION_ENTRIES = 1000
        const val BUNDLED_YTDLP_VERSION = "2026.12.12"
    }

    private fun stripCollectionSuffix(name: String): String {
        var result = name.trim()
        for (suffix in listOf(" (All)", " (Tracks)", " (Popular tracks)")) {
            if (result.endsWith(suffix)) result = result.dropLast(suffix.length).trim()
        }
        return result
    }
}

/**
 * YouTube format URLs sit behind a JS challenge. Without the solver
 * script and a JS runtime, yt-dlp reports missing formats and every
 * stream resolve fails, while flat search still works. The Android
 * bundle ships QuickJS (libqjs), so name it and allow fetching the
 * solver component, same as the desktop build.
 */
fun YoutubeDLRequest.addSolverOptions(): YoutubeDLRequest = apply {
    // Solver scripts ship inside the bundled yt-dlp zipapp
    // (yt_dlp_ejs), verified in the APK. Fetching ejs:github on
    // every extraction added a GitHub round trip on a slow VPN
    // for scripts already on device, so no remote component.
    // youtubedl-android passes --js-runtimes quickjs:<libqjs.so>;
    // a second pathless entry could shadow it.
}
