package app.unstream.android.download

import android.content.Context
import app.unstream.android.core.DownloadJob
import app.unstream.android.core.DownloadManager
import app.unstream.android.core.DownloadState
import app.unstream.android.core.Quality
import app.unstream.android.core.Source
import app.unstream.android.core.Track
import app.unstream.android.data.CatalogRepositoryImpl
import app.unstream.android.data.HttpClient
import app.unstream.android.data.LibraryRepositoryImpl
import app.unstream.android.data.ProviderException
import app.unstream.android.data.YtDlpEngine
import app.unstream.android.data.addSolverOptions
import app.unstream.android.data.errorKind
import app.unstream.android.data.isBotCheck
import app.unstream.android.data.pickBestMatch
import app.unstream.android.data.sanitizeFilename
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Download queue (SPEC 6, 8). Two tracks at a time: raising concurrency is
 * the fastest way to get bot-checked, and two yt-dlp plus ffmpeg processes
 * are already plenty for a Snapdragon 662.
 *
 * Attempt order per track: direct page when the track already lives on
 * YouTube or SoundCloud, then ytsearch8 twice excluding failed URLs, then
 * scsearch5 last. Matching is query text plus duration closeness within
 * 20 seconds, nothing else.
 *
 * Every enqueue and retry gets a fresh generation id. Cancel and retry
 * replace the current generation, so a stale worker from an earlier
 * attempt can no longer overwrite job state, delete the new attempt's
 * temp folder, or destroy the new attempt's yt-dlp process: state
 * updates, temp dir and process id are all scoped to the generation.
 */
class DownloadManagerImpl(
    context: Context,
    private val catalog: CatalogRepositoryImpl,
    private val library: LibraryRepositoryImpl,
    private val ytDlp: YtDlpEngine,
    private val http: HttpClient,
) : DownloadManager {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)
    private val saver = MediaStoreSaver(appContext)

    private val activeStates = setOf(
        DownloadState.QUEUED, DownloadState.SEARCHING, DownloadState.DOWNLOADING,
        DownloadState.CONVERTING, DownloadState.TAGGING,
    )

    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    override val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    /** Narrow flow for the bottom nav badge, so progress ticks do not
     *  recompose the root. Collect this instead of counting jobs. */
    val activeCount: StateFlow<Int> = _jobs
        .map { list -> list.count { it.state in activeStates } }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    /** yt-dlp version, updated after init and update. */
    val ytDlpVersionFlow: StateFlow<String?> get() = ytDlp.versionFlow

    private val workers = ConcurrentHashMap<String, Job>()
    /** Current generation per job id. A worker whose generation is not
     *  current is stale (cancelled or superseded by a retry). */
    private val generations = ConcurrentHashMap<String, Long>()
    private val nextGeneration = AtomicLong(0)
    /** Serializes enqueue, cancel, retry and clear so lifecycle changes
     *  cannot interleave with each other. */
    private val lifecycleLock = Any()
    private val stems = ConcurrentHashMap<String, String>()
    private val lastProgressAt = ConcurrentHashMap<String, Long>()

    init {
        restoreInterruptedJobs()
        scope.launch {
            // Temp folders from a killed process are dead weight. Skip
            // folders belonging to jobs that are already active: cleanup
            // runs asynchronously and a fast enqueue may have created its
            // folder before this coroutine is scheduled.
            runCatching {
                val active = _jobs.value
                    .filter { it.state in activeStates || it.state == DownloadState.PAUSED }
                    .mapTo(HashSet()) { it.id }
                File(appContext.cacheDir, "downloads").listFiles()?.forEach { dir ->
                    val owner = dir.name.substringBeforeLast('-')
                    if (owner !in active) dir.deleteRecursively()
                }
            }
        }
    }

    /**
     * Jobs that were active when the process died come back as failed
     * with an interrupted error, ready to retry. Nothing auto-resumes:
     * surprising network use after a reboot is worse than one tap.
     */
    private fun restoreInterruptedJobs() {
        val raw = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_JOBS, null) ?: return
        val restored = runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val track = trackFromJson(obj.optJSONObject("track") ?: return@mapNotNull null)
                    ?: return@mapNotNull null
                val wasPaused = obj.optString("state") == DownloadState.PAUSED.name
                DownloadJob(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    track = track,
                    quality = runCatching {
                        Quality.valueOf(obj.optString("quality"))
                    }.getOrDefault(Quality.K192),
                    state = if (wasPaused) DownloadState.PAUSED else DownloadState.FAILED,
                    error = if (wasPaused) null else "interrupted: download was interrupted",
                )
            }
        }.getOrDefault(emptyList())
        if (restored.isNotEmpty()) {
            _jobs.value = restored
            val taken = HashSet<String>()
            for (job in restored) {
                val base = sanitizeFilename(
                    listOf(job.track.artistLine, job.track.title)
                        .filter { it.isNotBlank() }.joinToString(" - "),
                )
                var stem = base
                var n = 2
                while (!taken.add(stem.lowercase())) {
                    stem = "$base ($n)"
                    n++
                }
                stems[job.id] = stem
            }
            // Consumed: interrupted jobs are failed now, paused ones stay
            // paused; persist the normalized set for the next launch.
            persistActiveJobs()
        }
    }

    /** Persist active and paused jobs, on structural changes, never per tick. */
    private fun persistActiveJobs() {
        val active = _jobs.value.filter {
            it.state in activeStates || it.state == DownloadState.PAUSED
        }
        val array = org.json.JSONArray()
        for (job in active) {
            array.put(
                org.json.JSONObject()
                    .put("id", job.id)
                    .put("quality", job.quality.name)
                    .put("state", job.state.name)
                    .put("track", trackToJson(job.track)),
            )
        }
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_JOBS, array.toString()).apply()
    }

    override fun enqueue(track: Track, quality: Quality) {
        synchronized(lifecycleLock) {
            val alreadyActive = _jobs.value.any {
                it.track.id == track.id && it.quality == quality &&
                    (it.state in activeStates || it.state == DownloadState.PAUSED)
            }
            if (alreadyActive) return
            val jobId = UUID.randomUUID().toString()
            stems[jobId] = uniqueStem(track)
            val job = DownloadJob(id = jobId, track = track, quality = quality)
            _jobs.update { it + job }
            launch(jobId, newGeneration(jobId))
            persistActiveJobs()
            DownloadService.start(appContext)
        }
    }

    /**
     * Batch enqueue: one jobs update, one stem set, one service start.
     * A 1000 track playlist must not do 1000 list copies and service
     * starts on the calling thread.
     */
    override fun enqueueAll(tracks: List<Track>, quality: Quality) {
        synchronized(lifecycleLock) {
            val activeKeys = _jobs.value
                .filter { it.state in activeStates || it.state == DownloadState.PAUSED }
                .mapTo(HashSet()) { it.track.id + "|" + it.quality.name }
            val takenStems = _jobs.value
                .filter { it.state in activeStates || it.state == DownloadState.PAUSED }
                .mapNotNullTo(HashSet()) { stems[it.id]?.lowercase() }
            val newJobs = mutableListOf<DownloadJob>()
            val seenInBatch = HashSet<String>()
            // Skip already downloaded: a local library track with the
            // same title and lead artist means the song is on disk.
            val onDisk = library.tracks.value
                .filter { it.isLocal }
                .mapTo(HashSet()) {
                    app.unstream.android.data.bareTitle(it.title) + "|" +
                        app.unstream.android.data.leadArtist(it.artistLine)
                }
            for (track in tracks) {
                if (track.isLocal) continue
                val diskKey = app.unstream.android.data.bareTitle(track.title) +
                    "|" + app.unstream.android.data.leadArtist(track.artistLine)
                if (diskKey in onDisk) continue
                val key = track.id + "|" + quality.name
                val nameKey = diskKey + "|" + quality.name
                if (key in activeKeys || !seenInBatch.add(key) ||
                    !seenInBatch.add(nameKey)
                ) continue
                val jobId = UUID.randomUUID().toString()
                val base = sanitizeFilename(
                    listOf(track.artistLine, track.title)
                        .filter { it.isNotBlank() }.joinToString(" - "),
                )
                var stem = base
                var n = 2
                while (!takenStems.add(stem.lowercase())) {
                    stem = "$base ($n)"
                    n++
                }
                stems[jobId] = stem
                newJobs.add(DownloadJob(id = jobId, track = track, quality = quality))
            }
            if (newJobs.isEmpty()) return
            _jobs.update { it + newJobs }
            newJobs.forEach { launch(it.id, newGeneration(it.id)) }
            persistActiveJobs()
            DownloadService.start(appContext)
        }
    }

    override fun cancel(jobId: String) {
        synchronized(lifecycleLock) {
            val job = _jobs.value.firstOrNull { it.id == jobId } ?: return
            if (job.state !in activeStates && job.state != DownloadState.PAUSED) return
            // Invalidate the generation first: from here the old worker is
            // stale and cannot write state, even if it is mid-save.
            val generation = generations.remove(jobId)
            if (generation != null) ytDlp.destroyProcess(processId(jobId, generation))
            workers[jobId]?.cancel()
            updateJob(jobId) {
                it.copy(state = DownloadState.CANCELLED, progress = 0f, etaSec = null)
            }
            persistActiveJobs()
            stopServiceIfIdle()
        }
    }

    override fun retry(jobId: String) {
        synchronized(lifecycleLock) {
            val job = _jobs.value.firstOrNull { it.id == jobId } ?: return
            if (job.state != DownloadState.FAILED && job.state != DownloadState.CANCELLED &&
                job.state != DownloadState.PAUSED
            ) return
            // Fresh generation: the previous worker, if it is still
            // winding down, is now stale and fully fenced off.
            val generation = newGeneration(jobId)
            updateJob(jobId) {
                it.copy(state = DownloadState.QUEUED, progress = 0f, etaSec = null, error = null)
            }
            launch(jobId, generation)
            persistActiveJobs()
            DownloadService.start(appContext)
        }
    }

    /** Pause every active job. Workers are cancelled and fenced by
     *  generation, jobs land in PAUSED ready to resume. Partial files
     *  are temp-scoped, resume restarts the track cleanly. */
    override fun pauseAll() {
        synchronized(lifecycleLock) {
            val active = _jobs.value.filter { it.state in activeStates }
            if (active.isEmpty()) return
            active.forEach { job ->
                val generation = generations.remove(job.id)
                if (generation != null) {
                    ytDlp.destroyProcess(processId(job.id, generation))
                }
                workers[job.id]?.cancel()
            }
            val ids = active.map { it.id }.toSet()
            _jobs.update { list ->
                list.map {
                    if (it.id in ids) {
                        it.copy(state = DownloadState.PAUSED, etaSec = null)
                    } else {
                        it
                    }
                }
            }
            persistActiveJobs()
            stopServiceIfIdle()
        }
    }

    override fun resumeAll() {
        synchronized(lifecycleLock) {
            val paused = _jobs.value.filter { it.state == DownloadState.PAUSED }
            if (paused.isEmpty()) return
            val ids = paused.map { it.id }.toSet()
            _jobs.update { list ->
                list.map {
                    if (it.id in ids) {
                        it.copy(state = DownloadState.QUEUED, error = null)
                    } else {
                        it
                    }
                }
            }
            paused.forEach { launch(it.id, newGeneration(it.id)) }
            persistActiveJobs()
            DownloadService.start(appContext)
        }
    }

    override fun cancelAll() {
        synchronized(lifecycleLock) {
            val active = _jobs.value.filter {
                it.state in activeStates || it.state == DownloadState.PAUSED
            }
            if (active.isEmpty()) return
            active.forEach { job ->
                val generation = generations.remove(job.id)
                if (generation != null) {
                    ytDlp.destroyProcess(processId(job.id, generation))
                }
                workers[job.id]?.cancel()
            }
            val ids = active.map { it.id }.toSet()
            _jobs.update { list ->
                list.map {
                    if (it.id in ids) {
                        it.copy(
                            state = DownloadState.CANCELLED,
                            progress = 0f, etaSec = null,
                        )
                    } else {
                        it
                    }
                }
            }
            persistActiveJobs()
            stopServiceIfIdle()
        }
    }

    override fun retryFailed() {
        val failed = _jobs.value.filter { it.state == DownloadState.FAILED }
        failed.forEach { retry(it.id) }
    }

    override fun clearFinished() {
        synchronized(lifecycleLock) {
            val keep = activeStates + DownloadState.PAUSED
            val finished = _jobs.value.filter { it.state !in keep }.map { it.id }
            _jobs.update { list -> list.filter { it.state in keep } }
            finished.forEach {
                workers.remove(it)
                generations.remove(it)
                stems.remove(it)
                lastProgressAt.remove(it)
            }
            persistActiveJobs()
        }
    }

    override suspend fun updateYtDlp(): String {
        check(_jobs.value.none { it.state in activeStates }) {
            "Downloads are running, update yt-dlp when they finish"
        }
        return ytDlp.update()
    }

    override fun ytDlpVersion(): String? = ytDlp.version()

    // -----------------------------------------------------------------------

    private fun newGeneration(jobId: String): Long {
        val generation = nextGeneration.incrementAndGet()
        generations[jobId] = generation
        return generation
    }

    private fun isCurrent(jobId: String, generation: Long): Boolean =
        generations[jobId] == generation

    /** yt-dlp process id scoped to one attempt generation. */
    private fun processId(jobId: String, generation: Long): String = "$jobId-$generation"

    private fun launch(jobId: String, generation: Long) {
        workers[jobId] = scope.launch { runJob(jobId, generation) }
    }

    private fun uniqueStem(track: Track): String {
        val raw = listOf(track.artistLine, track.title)
            .filter { it.isNotBlank() }.joinToString(" - ")
        val base = sanitizeFilename(raw)
        val taken = _jobs.value
            .filter { it.state in activeStates }
            .mapNotNull { stems[it.id]?.lowercase() }
            .toSet()
        var candidate = base
        var n = 2
        while (candidate.lowercase() in taken) {
            candidate = "$base ($n)"
            n++
        }
        return candidate
    }

    private fun updateJob(jobId: String, transform: (DownloadJob) -> DownloadJob) {
        _jobs.update { list -> list.map { if (it.id == jobId) transform(it) else it } }
    }

    /** State write from a worker: dropped when the worker is stale. The
     *  generation check and the write are one atomic jobs update, so a
     *  cancel or retry landing in between cannot be overwritten. */
    private fun updateJobIfCurrent(
        jobId: String,
        generation: Long,
        transform: (DownloadJob) -> DownloadJob,
    ) {
        _jobs.update { list ->
            if (!isCurrent(jobId, generation)) {
                list
            } else {
                list.map { if (it.id == jobId) transform(it) else it }
            }
        }
    }

    private fun stopServiceIfIdle() {
        if (_jobs.value.none { it.state in activeStates }) {
            DownloadService.stop(appContext)
        }
    }

    private suspend fun runJob(jobId: String, generation: Long) {
        val self = currentCoroutineContext()[Job]
        try {
            gate.withPermit {
                if (!isCurrent(jobId, generation)) return@withPermit
                val job = _jobs.value.firstOrNull { it.id == jobId } ?: return@withPermit
                val excluded = mutableSetOf<String>()
                var botCheckSeen = false
                var lastError: String? = null

                var attempt = 0
                while (attempt < MAX_ATTEMPTS) {
                    if (!isCurrent(jobId, generation)) return@withPermit
                    if (attempt > 0) {
                        updateJobIfCurrent(jobId, generation) {
                            it.copy(
                                state = DownloadState.SEARCHING,
                                progress = 0f, etaSec = null,
                            )
                        }
                        delay(2000L * attempt)
                        if (!isCurrent(jobId, generation)) return@withPermit
                    }
                    var chosenUrl: String? = null
                    try {
                        // Hard bound per attempt. Searching used to sit
                        // forever when every source missed and yt-dlp
                        // search crawled; now the job fails with an
                        // exact timeout and the retry button appears.
                        val saved = withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) {
                            downloadAttempt(job, generation, attempt, excluded) {
                                chosenUrl = it
                            }
                        } ?: run {
                            ytDlp.destroyProcess(processId(jobId, generation))
                            throw ProviderException(
                                "network: download search timed out after " +
                                    (ATTEMPT_TIMEOUT_MS / 1000) +
                                    "s, no source answered in time",
                            )
                        }
                        if (!isCurrent(jobId, generation)) return@withPermit
                        updateJobIfCurrent(jobId, generation) {
                            it.copy(
                                state = DownloadState.DONE,
                                progress = 1f, etaSec = null, error = null,
                                outputUri = saved.uri,
                            )
                        }
                        scope.launch { runCatching { library.refresh() } }
                        return@withPermit
                    } catch (e: CancellationException) {
                        // Cancel already wrote CANCELLED and invalidated the
                        // generation, so this only lands for a cancellation
                        // that did not come through cancel().
                        updateJobIfCurrent(jobId, generation) {
                            it.copy(state = DownloadState.CANCELLED)
                        }
                        return@withPermit
                    } catch (e: Exception) {
                        if (!isCurrent(jobId, generation)) return@withPermit
                        if (isBotCheck(e.message)) botCheckSeen = true
                        lastError = cleanError(e)
                        chosenUrl?.let { excluded.add(it) }
                    }
                    // A bot check means YouTube is done with us for now.
                    // More ytsearch attempts only deepen the block, so go
                    // straight to the final SoundCloud attempt.
                    attempt = if (botCheckSeen && attempt < MAX_ATTEMPTS - 1) {
                        MAX_ATTEMPTS - 1
                    } else {
                        attempt + 1
                    }
                }
                if (isCurrent(jobId, generation)) {
                    val message = when {
                        botCheckSeen -> errorMessage("bot_check")
                        lastError != null -> lastError
                        else -> errorMessage("other")
                    }
                    updateJobIfCurrent(jobId, generation) {
                        it.copy(
                            state = DownloadState.FAILED,
                            progress = 0f, etaSec = null, error = message,
                        )
                    }
                }
            }
        } catch (e: CancellationException) {
            updateJobIfCurrent(jobId, generation) {
                it.copy(state = DownloadState.CANCELLED)
            }
        } finally {
            persistActiveJobs()
            // Only this generation's temp folder, never a retry's.
            tempDir(jobId, generation).deleteRecursively()
            if (self != null) workers.remove(jobId, self)
            stopServiceIfIdle()
        }
    }

    /** Temp folder scoped to one attempt generation. */
    private fun tempDir(jobId: String, generation: Long): File =
        File(File(appContext.cacheDir, "downloads"), "$jobId-$generation")

    private suspend fun downloadAttempt(
        job: DownloadJob,
        generation: Long,
        attempt: Int,
        excluded: Set<String>,
        onChosen: (String) -> Unit,
    ): SavedFile {
        val track = job.track
        checkStorage(track, job.quality)
        fun requireCurrent() {
            if (!isCurrent(job.id, generation)) throw CancellationException("stale attempt")
        }
        updateJobIfCurrent(job.id, generation) {
            it.copy(state = DownloadState.SEARCHING, progress = 0f, etaSec = null)
        }
        // PRIMARY PATH: alternative source race, the same chain
        // playback uses. YouTube's player endpoint bot-walls this
        // network exit, so InnerTube and yt-dlp both fail there
        // and progress sat at 0 percent. JioSaavn, SoundCloud,
        // Audius, Piped and Invidious race in parallel and the
        // winner downloads over plain HTTP with real byte percent.
        if (attempt == 0) {
            val saved = altSourceAttempt(job, generation, onChosen)
            if (saved != null) return saved
            requireCurrent()
            updateJobIfCurrent(job.id, generation) {
                it.copy(state = DownloadState.SEARCHING, progress = 0f, etaSec = null)
            }
            // InnerTube still gets its one attempt: on a clean
            // exit it is the best catalog, and its circuit breaker
            // makes the walled case cost one fast rejection.
            val inner = innerTubeAttempt(job, generation, excluded, onChosen)
            if (inner != null) return inner
            requireCurrent()
            updateJobIfCurrent(job.id, generation) {
                it.copy(state = DownloadState.SEARCHING, progress = 0f, etaSec = null)
            }
        }
        val direct = track.sourceUrl?.trim()?.takeIf { url ->
            attempt == 0 && isTrustedPageUrl(url)
        }
        val url = direct ?: run {
            val prefix = if (attempt == MAX_ATTEMPTS - 1) "scsearch5" else "ytsearch8"
            val query = "${track.artistLine} - ${track.title}".trim()
            val entries = ytDlp.searchEntries(prefix, query)
            val pick = pickBestMatch(
                entries = entries,
                catalogTitle = track.title,
                catalogArtists = track.artists,
                targetSec = track.durationSec,
                url = { it.url },
                title = { it.title },
                channel = { it.uploader ?: it.artist },
                durationSec = { it.durationSec },
                viewCount = { it.viewCount },
                exclude = excluded,
                log = { line ->
                    android.util.Log.w("SonovaDownload", "ytsearch $line")
                },
            ) ?: throw ProviderException("not_found: no matching audio found")
            pick.url
        }
        onChosen(url)
        requireCurrent()

        val dir = tempDir(job.id, generation)
        if (attempt == 0) {
            dir.deleteRecursively()
            dir.mkdirs()
        } else {
            dir.mkdirs()
            // Keep partials so yt-dlp can resume, drop stale outputs.
            dir.listFiles()?.forEach { file ->
                val name = file.name
                if (!name.endsWith(".part") && !name.endsWith(".ytdl") &&
                    !name.endsWith(".temp")
                ) {
                    file.delete()
                }
            }
        }
        val stem = stems[job.id] ?: sanitizeFilename(
            listOf(track.artistLine, track.title)
                .filter { it.isNotBlank() }.joinToString(" - "),
        )

        val request = YoutubeDLRequest(url).apply {
            addSolverOptions()
            // Prefer m4a when the source offers it: taggable everywhere,
            // with bestaudio/best fallback when only webm/opus exists.
            addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
            addOption("-o", File(dir, "$stem.%(ext)s").absolutePath)
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--newline")
            addOption("--retries", "5")
            addOption("--fragment-retries", "5")
            addOption("--socket-timeout", "15")
            addOption("--extract-audio")
            if (job.quality == Quality.ORIGINAL) {
                // Keeps the source stream, remuxing containers (webm to opus,
                // mp4 to m4a) without re-encoding when the codec allows.
                addOption("--audio-format", "best")
            } else {
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "${job.quality.kbps}K")
            }
        }

        updateJobIfCurrent(job.id, generation) {
            it.copy(state = DownloadState.DOWNLOADING, progress = 0f, etaSec = null)
        }
        ytDlp.execute(request, processId(job.id, generation), needsFfmpeg = true) { progress, eta, line ->
            if (!isCurrent(job.id, generation)) return@execute
            val converting = line.contains("ExtractAudio") || line.contains("[ffmpeg]")
            val fraction = (progress / 100f).coerceIn(0f, 1f)
            val now = System.currentTimeMillis()
            val last = lastProgressAt[job.id] ?: 0L
            if (converting || now - last >= 400) {
                lastProgressAt[job.id] = now
                updateJobIfCurrent(job.id, generation) { current ->
                    if (current.state !in activeStates) {
                        current
                    } else {
                        current.copy(
                            state = if (converting) DownloadState.CONVERTING
                            else DownloadState.DOWNLOADING,
                            progress = if (converting) maxOf(current.progress, fraction)
                            else fraction,
                            etaSec = eta.takeIf { it > 0 },
                        )
                    }
                }
            }
        }
        requireCurrent()

        val output = findOutput(dir, stem, job.quality)
            ?: throw ProviderException("not_found: no audio file was produced")
        return finishDownload(job, generation, output, stem)
    }

    /** Tag, save to Music/Unstream and register. Shared by the
     *  InnerTube and yt-dlp paths so both land identically. */
    private suspend fun finishDownload(
        job: DownloadJob,
        generation: Long,
        output: File,
        stem: String,
    ): SavedFile {
        val track = job.track
        fun requireCurrent() {
            if (!isCurrent(job.id, generation)) throw CancellationException("stale attempt")
        }
        // Reject a teaser before it is tagged and shown as a downloaded
        // song. A 30 second file for a 3 minute track is a preview or a
        // truncated transfer: delete it and let the next source try.
        val actualSec = Tagging.durationSeconds(output)
        val expectedSec = track.durationSec
        if (actualSec != null && app.unstream.android.data.isTruncatedAudio(
                actualSec, expectedSec,
            )
        ) {
            android.util.Log.w(
                "SonovaDownload",
                "rejecting short file ${output.name}: ${actualSec}s of " +
                    "${expectedSec ?: "?"}s",
            )
            output.delete()
            throw ProviderException(
                "not_found: source served a ${actualSec}s clip, not the full track",
            )
        }
        if (actualSec == null && expectedSec == null) {
            // Unknown container and unknown catalog length: the byte size
            // is the only clue left. A full song is never a few hundred KB.
            val kbps = job.quality.kbps ?: 128
            val minimumBytes = 400_000L
            if (output.length() < minimumBytes && output.length() < kbps * 20L) {
                android.util.Log.w(
                    "SonovaDownload",
                    "rejecting tiny unknown-length file ${output.name}: " +
                        "${output.length()} bytes",
                )
                output.delete()
                throw ProviderException("not_found: download was too short to be a song")
            }
        }
        updateJobIfCurrent(job.id, generation) {
            it.copy(state = DownloadState.TAGGING, progress = 1f, etaSec = null)
        }
        val lyrics = library.loadLyrics(track) ?: withTimeoutOrNull(25_000) {
            try {
                catalog.lyrics(track)
            } catch (e: CancellationException) {
                // Timeout of the lyrics fetch is fine, a user cancel is not.
                if (!isCurrent(job.id, generation)) throw e
                null
            } catch (e: Exception) {
                null
            }
        }
        // Save fetched lyrics with the download so the player works offline.
        if (lyrics != null && track.isLocal) {
            runCatching { library.storeLyrics(track.id, lyrics) }
        }
        Tagging.tag(output, track, lyrics, http)
        // Last fence before anything becomes visible: a stale attempt
        // must not save a file or register metadata over a retry.
        requireCurrent()

        val saved = saver.save(output, stem, track)
        library.registerDownload(track, saved.uri, saved.path, saved.fileName, lyrics)
        if (!isCurrent(job.id, generation)) {
            // Cancelled during save: roll the file and the library row
            // back instead of leaving a song the job calls cancelled.
            saver.delete(saved)
            library.removeDownloadIfUri(track.id, saved.uri)
            throw CancellationException("cancelled during save")
        }
        return saved
    }

    /**
     * Alternative source download: race JioSaavn, SoundCloud,
     * Audius, Piped and Invidious, then HTTP download the winner
     * with real percent. SoundCloud native tracks enter with
     * their own permalink. Returns null when no source has the
     * track so InnerTube and yt-dlp still get their turn.
     */
    private suspend fun altSourceAttempt(
        job: DownloadJob,
        generation: Long,
        onChosen: (String) -> Unit,
    ): SavedFile? {
        val track = job.track
        fun log(line: String) {
            android.util.Log.w("SonovaDownload", line)
        }
        fun requireCurrent() {
            if (!isCurrent(job.id, generation)) {
                throw CancellationException("stale attempt")
            }
        }
        val query = listOf(track.artistLine, track.title)
            .filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null
        val immediate = mutableListOf<
            Pair<String, suspend () -> app.unstream.android.data.AltSources.Hit?>
            >()
        val native = track.sourceUrl?.trim()?.takeIf { url ->
            isTrustedPageUrl(url) &&
                runCatching { java.net.URI(url).host }.getOrNull()
                    ?.lowercase()?.let { it == "soundcloud.com" || it.endsWith(".soundcloud.com") } == true
        }
        if (native != null) {
            immediate += "soundcloud-native" to suspend {
                catalog.soundCloudNativeStream(native)?.let { url ->
                    app.unstream.android.data.AltSources.Hit(
                        "soundcloud-native", url, track.title,
                        track.artists.firstOrNull(), track.durationSec,
                        128, "audio/mpeg",
                    )
                }
            }
        } else {
            immediate += "soundcloud" to suspend {
                catalog.soundCloudDirectStream(
                    query, track.title, track.artists, track.durationSec,
                ) { line -> log(line) }?.let { url ->
                    app.unstream.android.data.AltSources.Hit(
                        "soundcloud", url, track.title,
                        track.artists.firstOrNull(), track.durationSec,
                        128, "audio/mpeg",
                    )
                }
            }
        }
        val hit = app.unstream.android.data.AltSources.race(
            http = http,
            query = query,
            title = track.title,
            artists = track.artists,
            durationSec = track.durationSec,
            maxKbps = job.quality.kbps ?: 320,
            log = { log(it) },
            immediate = immediate,
        ) ?: run {
            log("alt source download found nothing query=$query")
            return null
        }
        requireCurrent()
        onChosen(hit.url)
        val stem = stems[job.id] ?: sanitizeFilename(
            listOf(track.artistLine, track.title)
                .filter { it.isNotBlank() }.joinToString(" - "),
        )
        val dir = tempDir(job.id, generation).apply { mkdirs() }
        val ext = when {
            hit.mimeType.contains("mp4") -> "m4a"
            hit.mimeType.contains("mpeg") -> "mp3"
            hit.mimeType.contains("webm") -> "webm"
            hit.mimeType.contains("ogg") -> "opus"
            else -> "m4a"
        }
        val output = File(dir, "$stem.$ext")
        updateJobIfCurrent(job.id, generation) {
            it.copy(state = DownloadState.DOWNLOADING, progress = 0f, etaSec = null)
        }
        val ok = runCatching {
            httpDownloadUrl(
                job, generation, hit.url, 0L,
                app.unstream.android.data.BROWSER_UA,
                useRangeParam = false, output = output,
            )
        }.onFailure {
            if (it is CancellationException) throw it
            log("alt source download transfer error: ${it.message}")
        }.getOrDefault(false)
        requireCurrent()
        if (ok && output.exists() && output.length() > 0) {
            log(
                "alt source download done bytes=${output.length()} " +
                    "source=${hit.source} kbps=${hit.bitrateKbps ?: 0}",
            )
            return finishDownload(job, generation, output, stem)
        }
        output.delete()
        return null
    }

    /**
     * InnerTube download: scored search, player resolve, then a
     * chunked Range download of the direct URL with real progress.
     * Returns null when InnerTube cannot serve the track so the
     * yt-dlp path still gets its turn. Cancellation propagates.
     */
    private suspend fun innerTubeAttempt(
        job: DownloadJob,
        generation: Long,
        excluded: Set<String>,
        onChosen: (String) -> Unit,
    ): SavedFile? {
        val track = job.track
        fun log(line: String) {
            android.util.Log.w("SonovaDownload", line)
        }
        fun requireCurrent() {
            if (!isCurrent(job.id, generation)) {
                throw CancellationException("stale attempt")
            }
        }
        val directId = app.unstream.android.data.InnerTube
            .videoIdOf(track.sourceUrl)
        val candidates = if (directId != null) {
            listOf(
                app.unstream.android.data.InnerTube.Candidate(
                    directId, track.title, null, track.durationSec, null,
                ),
            )
        } else {
            val query = listOf(track.artistLine, track.title)
                .filter { it.isNotBlank() }.joinToString(" ")
            if (query.isBlank()) return null
            val found = runCatching {
                app.unstream.android.data.InnerTube.search(
                    query, context = appContext,
                ) { log(it) }
            }.onFailure { log("innertube download search error: ${it.message}") }
                .getOrDefault(emptyList())
            log("innertube download candidates=${found.size} query=$query")
            val pick = pickBestMatch(
                entries = found,
                catalogTitle = track.title,
                catalogArtists = track.artists,
                targetSec = track.durationSec,
                url = { it.videoId },
                title = { it.title },
                channel = { it.channel },
                durationSec = { it.durationSec },
                viewCount = { it.viewCount },
                exclude = excluded,
                log = { log("innertube download $it") },
            )
            log("innertube download pick=${pick?.title ?: "none"} id=${pick?.videoId ?: "-"}")
            // Runner-ups pass the same artist gate as the pick.
            val gated = found.filter { candidate ->
                app.unstream.android.data.acceptsMatch(
                    track.title, track.artists, track.durationSec,
                    candidate.title, candidate.channel,
                    candidate.durationSec,
                )
            }
            listOfNotNull(pick) + gated.filter { it != pick }.take(2)
        }
        val stem = stems[job.id] ?: sanitizeFilename(
            listOf(track.artistLine, track.title)
                .filter { it.isNotBlank() }.joinToString(" - "),
        )
        val dir = tempDir(job.id, generation).apply { mkdirs() }
        for ((index, candidate) in candidates.withIndex()) {
            requireCurrent()
            log(
                "innertube download candidate ${index + 1}/${candidates.size} " +
                    "id=${candidate.videoId}",
            )
            val resolved = runCatching {
                app.unstream.android.data.InnerTube.resolveStream(
                    appContext, candidate.videoId,
                    log = { log(it) },
                    maxBitrateKbps = job.quality.kbps ?: 256,
                    preferMp4 = true,
                )
            }.onFailure { log("innertube download resolve error: ${it.message}") }
                .getOrNull() ?: continue
            onChosen("https://www.youtube.com/watch?v=${candidate.videoId}")
            val ext = when {
                resolved.mimeType.contains("mp4") -> "m4a"
                resolved.mimeType.contains("webm") -> "webm"
                resolved.mimeType.contains("ogg") -> "opus"
                else -> "m4a"
            }
            val output = File(dir, "$stem.$ext")
            updateJobIfCurrent(job.id, generation) {
                it.copy(state = DownloadState.DOWNLOADING, progress = 0f, etaSec = null)
            }
            val ok = runCatching {
                httpDownload(job, generation, resolved, output)
            }.onFailure {
                if (it is CancellationException) throw it
                log("innertube download transfer error: ${it.message}")
            }.getOrDefault(false)
            requireCurrent()
            if (ok && output.exists() && output.length() > 0) {
                log(
                    "innertube download done bytes=${output.length()} " +
                        "client=${resolved.client} itag=${resolved.itag}",
                )
                return finishDownload(job, generation, output, stem)
            }
            output.delete()
        }
        log("innertube download found nothing, falling back to yt-dlp")
        return null
    }

    /**
     * Chunked Range download. googlevideo throttles and PO-gates
     * long single connections; 1 MiB range chunks keep progress
     * honest and each chunk is a fresh, cheap request. Progress
     * percent and ETA update from real bytes.
     */
    private fun httpDownload(
        job: DownloadJob,
        generation: Long,
        resolved: app.unstream.android.data.InnerTube.Resolved,
        output: File,
    ): Boolean = httpDownloadUrl(
        job, generation, resolved.url, resolved.contentLength,
        resolved.userAgent, useRangeParam = true, output = output,
    )

    private fun httpDownloadUrl(
        job: DownloadJob,
        generation: Long,
        streamUrl: String,
        contentLength: Long,
        userAgent: String,
        useRangeParam: Boolean,
        output: File,
    ): Boolean {
        if (!streamUrl.startsWith("https://") && !streamUrl.startsWith("http://")) {
            throw ProviderException("network: stream link is not a web address")
        }
        val chunkSize = 1024L * 1024L
        var total = contentLength
        var downloaded = 0L
        val startedAt = System.currentTimeMillis()
        output.outputStream().use { out ->
            while (total <= 0L || downloaded < total) {
                if (!isCurrent(job.id, generation)) {
                    throw CancellationException("stale attempt")
                }
                val end = if (total > 0L) {
                    minOf(downloaded + chunkSize - 1, total - 1)
                } else {
                    downloaded + chunkSize - 1
                }
                // Range as a query parameter, not a header: measured
                // Dec 2026, header ranges starting at exactly 1 MiB
                // answer 403 on VISIONOS URLs while range-parameter
                // chunks serve the whole file. NewPipe's downloader
                // uses the same trick for the same reason.
                // googlevideo needs the range parameter trick;
                // ordinary CDNs want a Range header and would
                // ignore or choke on the parameter.
                val chunkUrl = if (useRangeParam) {
                    val separator = if (streamUrl.contains('?')) "&" else "?"
                    streamUrl + separator + "range=$downloaded-$end"
                } else {
                    streamUrl
                }
                val requestBuilder = okhttp3.Request.Builder().url(chunkUrl)
                    .header(
                        "User-Agent",
                        userAgent.ifBlank { app.unstream.android.data.BROWSER_UA },
                    )
                if (!useRangeParam) {
                    requestBuilder.header("Range", "bytes=$downloaded-$end")
                }
                val request = requestBuilder.build()
                val call = http.okHttp.newCall(request)
                call.timeout().timeout(60, java.util.concurrent.TimeUnit.SECONDS)
                call.execute().use { response ->
                    if (response.code == 416 && downloaded > 0) {
                        total = downloaded
                        return@use
                    }
                    if (response.code !in 200..299) {
                        throw ProviderException(
                            "network: stream download HTTP ${response.code}",
                        )
                    }
                    if (total <= 0L) {
                        // Content-Range carries the real total on a
                        // 206. Body length on a 206 is only this
                        // chunk, so it counts as total only on 200.
                        total = response.header("Content-Range")
                            ?.substringAfterLast('/')?.toLongOrNull()
                            ?: if (response.code == 200) {
                                response.body?.contentLength()
                                    ?.takeIf { it > 0 } ?: 0L
                            } else {
                                0L
                            }
                    }
                    val body = response.body
                        ?: throw ProviderException("network: empty stream body")
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            if (!isCurrent(job.id, generation)) {
                                throw CancellationException("stale attempt")
                            }
                        }
                    }
                    // Range-parameter chunks answer 200 with just the
                    // chunk. A chunk larger than asked means the
                    // server ignored the range and sent everything.
                    if (response.code == 200 && downloaded > end + 1) {
                        total = downloaded
                    }
                }
                if (total > 0L) {
                    val fraction = (downloaded.toFloat() / total).coerceIn(0f, 1f)
                    val elapsedSec = (System.currentTimeMillis() - startedAt) / 1000.0
                    val eta = if (downloaded > 0 && elapsedSec > 0) {
                        ((total - downloaded) * elapsedSec / downloaded).toInt()
                    } else {
                        null
                    }
                    updateJobIfCurrent(job.id, generation) { current ->
                        if (current.state !in activeStates) current
                        else current.copy(
                            state = DownloadState.DOWNLOADING,
                            progress = fraction,
                            etaSec = eta?.takeIf { it > 0 }?.toLong(),
                        )
                    }
                }
                if (total > 0L && downloaded >= total) break
                // Unknown total: a short chunk means EOF, a full
                // chunk means keep going. Breaking after the first
                // chunk here would truncate every such download.
                if (total <= 0L && downloaded <= end) {
                    total = downloaded
                    break
                }
            }
        }
        return downloaded > 0 && (total <= 0L || downloaded >= total)
    }

    /**
     * Fail before searching when there is clearly not enough room: temp
     * file, conversion and the MediaStore copy all need space at once.
     */
    private fun checkStorage(track: Track, quality: Quality) {
        // API 26 to 28 saves into public Music and needs the legacy write
        // permission. Fail before the download, not after conversion.
        if (android.os.Build.VERSION.SDK_INT < 29 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            throw ProviderException(
                "storage: storage permission is needed to save downloads",
            )
        }
        val durationSec = track.durationSec ?: return
        val kbps = quality.kbps ?: 256
        val estimatedBytes = durationSec.toLong() * kbps * 1000L / 8L
        val needed = estimatedBytes * 3 + 32L * 1024L * 1024L
        val free = runCatching {
            android.os.StatFs(appContext.cacheDir.absolutePath).availableBytes
        }.getOrDefault(Long.MAX_VALUE)
        if (free < needed) {
            throw ProviderException("storage: not enough free space for this download")
        }
    }

    /**
     * Only YouTube and SoundCloud page URLs go straight to yt-dlp.
     * Checking the parsed host stops crafted strings such as
     * "--config-location youtube.com/" or an unrelated page with
     * "youtube.com" in its query from reaching the extractor.
     */
    private fun isTrustedPageUrl(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true) &&
            !url.startsWith("http://", ignoreCase = true)
        ) return false
        val host = runCatching { java.net.URI(url).host }
            .getOrNull()?.lowercase()?.trimEnd('.') ?: return false
        return host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "soundcloud.com" || host.endsWith(".soundcloud.com")
    }

    private fun findOutput(dir: File, stem: String, quality: Quality): File? {
        if (quality != Quality.ORIGINAL) {
            val mp3 = File(dir, "$stem.mp3")
            if (mp3.exists() && mp3.length() > 0) return mp3
        }
        val audioExts = setOf("mp3", "m4a", "opus", "ogg", "aac", "wav", "flac", "mp4", "webm")
        // Only this track's stem counts. Picking the largest audio file in
        // the folder can save a partial source container as the song.
        return dir.listFiles()
            ?.filter {
                it.isFile && it.nameWithoutExtension == stem &&
                    it.extension.lowercase() in audioExts && it.length() > 0
            }
            ?.maxByOrNull { it.length() }
    }

    /**
     * Job error shown by the UI: "<kind>: <short english detail>" and
     * nothing else. Raw provider lines (URLs, paths, extractor noise)
     * never reach the job, the UI localizes by kind.
     */
    private fun cleanError(e: Exception): String {
        val raw = e.message.orEmpty()
        val kind = if (raw.contains(": ") && raw.substringBefore(": ") in KNOWN_KINDS) {
            raw.substringBefore(": ")
        } else {
            errorKind(raw)
        }
        return errorMessage(kind)
    }

    private fun errorMessage(kind: String): String {
        val detail = when (kind) {
            "bot_check" -> "sign-in check blocked the download"
            "network" -> "network problem"
            "tls" -> "secure connection failed"
            "cookies" -> "cookies problem"
            "encoding" -> "audio conversion failed"
            "not_found" -> "no matching audio found"
            "preview_only" -> "the source only had a preview clip"
            "storage" -> "not enough free space"
            "interrupted" -> "download was interrupted"
            else -> "download failed"
        }
        return "$kind: $detail"
    }

    private fun trackToJson(track: Track): org.json.JSONObject =
        org.json.JSONObject()
            .put("id", track.id)
            .put("title", track.title)
            .put("artists", org.json.JSONArray(track.artists))
            .put("album", track.album ?: org.json.JSONObject.NULL)
            .put("durationSec", track.durationSec ?: org.json.JSONObject.NULL)
            .put("artworkUrl", track.artworkUrl ?: org.json.JSONObject.NULL)
            .put("source", track.source.name)
            .put("sourceUrl", track.sourceUrl ?: org.json.JSONObject.NULL)
            .put("releaseDate", track.releaseDate ?: org.json.JSONObject.NULL)
            .put("trackNumber", track.trackNumber ?: org.json.JSONObject.NULL)

    private fun trackFromJson(obj: org.json.JSONObject): Track? {
        val id = obj.optString("id").ifBlank { return null }
        val artistsArray = obj.optJSONArray("artists")
        val artists = if (artistsArray != null) {
            (0 until artistsArray.length()).map { artistsArray.optString(it) }
        } else {
            listOf("")
        }
        fun optNullableString(key: String): String? =
            if (obj.isNull(key)) null else obj.optString(key).ifBlank { null }
        return Track(
            id = id,
            title = obj.optString("title"),
            artists = artists.ifEmpty { listOf("") },
            album = optNullableString("album"),
            durationSec = if (obj.isNull("durationSec")) null
            else obj.optInt("durationSec").takeIf { it > 0 },
            artworkUrl = optNullableString("artworkUrl"),
            source = runCatching { Source.valueOf(obj.optString("source")) }
                .getOrDefault(Source.YOUTUBE),
            sourceUrl = optNullableString("sourceUrl"),
            releaseDate = optNullableString("releaseDate"),
            trackNumber = if (obj.isNull("trackNumber")) null
            else obj.optInt("trackNumber").takeIf { it > 0 },
        )
    }

    private companion object {
        const val MAX_ATTEMPTS = 4
        const val ATTEMPT_TIMEOUT_MS = 90_000L
        val KNOWN_KINDS = setOf(
            "bot_check", "tls", "cookies", "network", "encoding", "not_found",
            "storage", "interrupted", "preview_only", "other",
        )
        const val PREFS = "downloads"
        const val KEY_JOBS = "active_jobs"
    }
}
