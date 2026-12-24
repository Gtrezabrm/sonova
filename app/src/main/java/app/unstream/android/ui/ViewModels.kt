package app.unstream.android.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.unstream.android.core.AppLanguage
import app.unstream.android.core.AppSettings
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.DownloadJob
import app.unstream.android.core.Lyrics
import app.unstream.android.core.Playlist
import app.unstream.android.core.Quality
import app.unstream.android.core.SearchResults
import app.unstream.android.core.ThemeMode
import app.unstream.android.core.ThemePalette
import app.unstream.android.core.Track
import app.unstream.android.data.AppGraph
import app.unstream.android.data.ConnectionDiagnostics
import app.unstream.android.data.HostProbe
import app.unstream.android.data.CrashLog
import app.unstream.android.data.SearchLog
import app.unstream.android.data.friendlyLinkError
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface SearchUiState {
    data object Idle : SearchUiState
    data class Loading(val openingLink: Boolean) : SearchUiState
    data class Results(val query: String, val results: SearchResults) : SearchUiState
    data class Failed(val input: String, val unsupportedLink: Boolean = false, val detail: String? = null) : SearchUiState
}

private val urlPattern = Regex("https?://\\S+")

/** First URL inside shared or pasted text, trimmed of trailing punctuation. */
fun extractUrl(text: String): String? =
    urlPattern.find(text)?.value?.trimEnd('.', ',', ')', ']', '»', '"', '\'')

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    val listState = LazyListState()
    private val catalog = AppGraph.catalog(app)
    private val prefs = app.getSharedPreferences("unstream_ui", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private val _recent = MutableStateFlow(loadRecent())
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    /** Set when a pasted or shared link resolves; the root opens it and clears. */
    private val _opened = MutableStateFlow<CollectionInfo?>(null)
    val opened: StateFlow<CollectionInfo?> = _opened.asStateFlow()

    private var job: Job? = null

    private val _chart = MutableStateFlow<SearchResults?>(null)
    val chart: StateFlow<SearchResults?> = _chart.asStateFlow()

    init {
        // Smart home: trending chart loads once, failures stay silent
        // and the home screen simply shows no chart sections.
        viewModelScope.launch {
            runCatching { catalog.chart() }
                .onSuccess { if (it.tracks.isNotEmpty()) _chart.value = it }
        }
    }

    fun isLink(text: String): Boolean = runCatching { catalog.isSupportedUrl(text.trim()) }.getOrDefault(false)

    fun submit(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        // Shared text often wraps the link in a sentence. Pull the URL out
        // instead of searching for the whole message.
        val url = extractUrl(trimmed)
        val input = url ?: trimmed
        if (url != null && !isLink(url)) {
            _state.value = SearchUiState.Failed(url, unsupportedLink = true)
            return
        }
        rememberRecent(input)
        job?.cancel()
        val link = isLink(input)
        _state.value = SearchUiState.Loading(openingLink = link)
        job = viewModelScope.launch {
            runCatching {
                if (link) {
                    val collection = catalog.resolveUrl(input)
                    if (collection == null) {
                        _state.value = SearchUiState.Failed(input, unsupportedLink = true)
                    } else {
                        _opened.value = collection
                        _state.value = SearchUiState.Idle
                    }
                } else {
                    val results = catalog.search(input) { partial ->
                        // Fast catalogs first, full merge replaces this.
                        _state.value = SearchUiState.Results(input, dedupe(partial))
                    }
                    _state.value = SearchUiState.Results(input, dedupe(results))
                }
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                val current = _state.value
                if (current is SearchUiState.Results &&
                    (current.results.tracks.isNotEmpty() ||
                        current.results.albums.isNotEmpty() ||
                        current.results.artists.isNotEmpty() ||
                        current.results.playlists.isNotEmpty())
                ) {
                    // Partial results already on screen are never replaced
                    // by a failure screen. Keep them, stop the spinner
                    // banner, and let the partial banner name the rest.
                    _state.value = current.copy(
                        results = current.results.copy(isPartial = false),
                    )
                } else {
                    _state.value = SearchUiState.Failed(
                        input,
                        // Friendly line only: raw extractor text, cookie
                        // advice and wiki links never reach the screen.
                        detail = friendlyLinkError(it.message),
                    )
                }
            }
        }
    }

    fun cancelSearch() {
        job?.cancel()
        job = null
        if (_state.value is SearchUiState.Loading) _state.value = SearchUiState.Idle
    }

    fun resetToIdle() {
        job?.cancel()
        job = null
        _state.value = SearchUiState.Idle
    }

    /** Blank or repeated provider ids must never reach lazy list keys. */
    private fun dedupe(results: SearchResults): SearchResults {
        fun trackKey(track: Track) =
            track.source.name + "|" + track.id.ifBlank { track.title + "|" + track.artistLine }
        fun collectionKey(info: CollectionInfo) =
            info.source.name + "|" + info.id.ifBlank { info.title }
        return results.copy(
            tracks = results.tracks.distinctBy(::trackKey),
            albums = results.albums.distinctBy(::collectionKey),
            artists = results.artists.distinctBy(::collectionKey),
            playlists = results.playlists.distinctBy(::collectionKey),
        )
    }

    fun consumeOpened() { _opened.value = null }

    fun clearRecent() {
        _recent.value = emptyList()
        prefs.edit().remove(KEY_RECENT).apply()
    }

    fun restoreRecent(entries: List<String>) {
        _recent.value = entries
        saveRecent(entries)
    }

    private fun rememberRecent(input: String) {
        val next = (listOf(input) + _recent.value.filter { it != input }).take(6)
        _recent.value = next
        saveRecent(next)
    }

    private fun saveRecent(entries: List<String>) {
        val array = org.json.JSONArray()
        entries.forEach { array.put(it) }
        prefs.edit().putString(KEY_RECENT, array.toString()).apply()
    }

    private fun loadRecent(): List<String> {
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        // Older builds joined with newlines, which broke multiline input.
        if (!raw.startsWith("[")) return raw.split("\n").filter { it.isNotBlank() }
        return runCatching {
            val array = org.json.JSONArray(raw)
            List(array.length()) { array.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private companion object { const val KEY_RECENT = "recent_searches" }
}

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    val listState = LazyListState()
    private val library = AppGraph.library(app)
    val tracks: StateFlow<List<Track>> = library.tracks

    /** Whole device scan progress, found count included, for the header. */
    val scanState: StateFlow<app.unstream.android.core.LibraryScanState> =
        library.scanState

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _refreshFailed = MutableStateFlow(false)
    val refreshFailed: StateFlow<Boolean> = _refreshFailed.asStateFlow()

    init { refreshIfStale() }

    /** Rescan on library open only when the last completed scan is
     *  older than five minutes. A scan already running (the repository
     *  scans once at startup) counts as fresh. */
    fun refreshIfStale() {
        val scan = scanState.value
        if (_refreshing.value || scan.isScanning) return
        val ageMs = System.currentTimeMillis() - scan.lastScanAtMs
        if (scan.lastScanAtMs > 0 && ageMs < STALE_SCAN_MS) return
        refresh()
    }

    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            // refresh() reports a failed scan as false, not an exception.
            _refreshFailed.value =
                runCatching { library.refresh() }.getOrDefault(false).not()
            _refreshing.value = false
        }
    }

    private companion object {
        const val STALE_SCAN_MS = 5 * 60 * 1000L
    }
}

class PlaylistsViewModel(app: Application) : AndroidViewModel(app) {
    val listState = LazyListState()
    val detailListState = LazyListState()
    private val library = AppGraph.library(app)
    val playlists: StateFlow<List<Playlist>> = library.playlists
    val libraryTracks: StateFlow<List<Track>> = library.tracks

    fun tracksFor(playlist: Playlist): List<Track> =
        runCatching { library.tracksFor(playlist) }.getOrDefault(emptyList())

    fun create(name: String, then: (Long) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch { runCatching { library.createPlaylist(name.trim()) }.onSuccess(then) }
    }

    fun rename(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { runCatching { library.renamePlaylist(id, name.trim()) } }
    }

    fun delete(id: Long) {
        viewModelScope.launch { runCatching { library.deletePlaylist(id) } }
    }

    fun add(playlistId: Long, track: Track) {
        viewModelScope.launch { runCatching { library.addToPlaylist(playlistId, track) } }
    }

    fun remove(playlistId: Long, trackId: String) {
        viewModelScope.launch { runCatching { library.removeFromPlaylist(playlistId, trackId) } }
    }

    fun reorder(playlistId: Long, trackIds: List<String>) {
        viewModelScope.launch { runCatching { library.reorderPlaylist(playlistId, trackIds) } }
    }
}

class DownloadsViewModel(app: Application) : AndroidViewModel(app) {
    val listState = LazyListState()
    private val downloads = AppGraph.downloads(app)
    val jobs: StateFlow<List<DownloadJob>> = downloads.jobs

    fun cancel(jobId: String) = downloads.cancel(jobId)
    fun retry(jobId: String) = downloads.retry(jobId)
    fun clearFinished() = downloads.clearFinished()
    fun pauseAll() = downloads.pauseAll()
    fun resumeAll() = downloads.resumeAll()
    fun cancelAll() = downloads.cancelAll()
    fun retryFailed() = downloads.retryFailed()
}

sealed interface YtDlpUpdateState {
    data object Idle : YtDlpUpdateState
    data object Running : YtDlpUpdateState
    data class Done(val version: String) : YtDlpUpdateState
    data class Failed(val detail: String) : YtDlpUpdateState
    data object Blocked : YtDlpUpdateState
}

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AppGraph.settings(app)
    private val diagnostics = ConnectionDiagnostics(AppGraph.http)

    private val _probes = MutableStateFlow<List<HostProbe>?>(null)
    val probes: StateFlow<List<HostProbe>?> = _probes.asStateFlow()

    private val _probing = MutableStateFlow(false)
    val probing: StateFlow<Boolean> = _probing.asStateFlow()

    /** Last search report with per-provider outcomes and stacks. */
    fun lastSearchReport(): String? =
        SearchLog.read(getApplication<Application>())

    /** Last play report with resolve steps and yt-dlp error tails. */
    fun lastPlayReport(): String? =
        app.unstream.android.data.PlayLog.read(getApplication<Application>())

    private val _crashReport = MutableStateFlow(
        CrashLog.read(app),
    )
    val crashReport: StateFlow<String?> = _crashReport.asStateFlow()

    fun clearCrashReport() {
        CrashLog.clear(getApplication<Application>())
        _crashReport.value = null
    }

    fun runConnectionTest() {
        if (_probing.value) return
        _probing.value = true
        viewModelScope.launch {
            _probes.value = try {
                diagnostics.run()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyList()
            }
            _probing.value = false
        }
    }
    private val downloads = AppGraph.downloads(app)
    val settings: StateFlow<AppSettings> = store.settings

    private val _ytDlpVersion = MutableStateFlow(runCatching { downloads.ytDlpVersion() }.getOrNull())
    val ytDlpVersion: StateFlow<String?> = _ytDlpVersion.asStateFlow()

    private val _updateState = MutableStateFlow<YtDlpUpdateState>(YtDlpUpdateState.Idle)
    val updateState: StateFlow<YtDlpUpdateState> = _updateState.asStateFlow()

    init {
        // The version reads null until yt-dlp finishes warming up. Keep
        // asking for a while instead of showing unknown forever.
        viewModelScope.launch {
            repeat(12) {
                if (!_ytDlpVersion.value.isNullOrBlank()) return@launch
                refreshVersion()
                delay(2_500)
            }
        }
    }

    fun refreshVersion() {
        runCatching { downloads.ytDlpVersion() }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { _ytDlpVersion.value = it }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { runCatching { store.setLanguage(language) } }
    }

    fun setTheme(theme: ThemeMode) {
        viewModelScope.launch { runCatching { store.setTheme(theme) } }
    }

    fun setQuality(quality: Quality) {
        viewModelScope.launch { runCatching { store.setQuality(quality) } }
    }

    fun setOfflineMode(on: Boolean) {
        viewModelScope.launch { store.setOfflineMode(on) }
    }

    fun setPalette(palette: ThemePalette) {
        viewModelScope.launch { runCatching { store.setPalette(palette) } }
    }

    fun setBlueAccent(on: Boolean) {
        viewModelScope.launch { runCatching { store.setBlueAccent(on) } }
    }

    fun updateYtDlp() {
        if (_updateState.value == YtDlpUpdateState.Running) return
        val busy = downloads.jobs.value.any {
            it.state != app.unstream.android.core.DownloadState.DONE &&
                it.state != app.unstream.android.core.DownloadState.FAILED &&
                it.state != app.unstream.android.core.DownloadState.CANCELLED
        }
        if (busy) {
            _updateState.value = YtDlpUpdateState.Blocked
            return
        }
        _updateState.value = YtDlpUpdateState.Running
        viewModelScope.launch {
            runCatching { downloads.updateYtDlp() }
                .onSuccess { version ->
                    _ytDlpVersion.value = version
                    _updateState.value = YtDlpUpdateState.Done(version)
                }
                .onFailure { _updateState.value = YtDlpUpdateState.Failed(it.message?.take(180) ?: it.javaClass.simpleName) }
        }
    }
}

sealed interface LyricsUiState {
    data object Idle : LyricsUiState
    data object Loading : LyricsUiState
    data class Loaded(val lyrics: Lyrics) : LyricsUiState
    data object Absent : LyricsUiState
    data object Failed : LyricsUiState
}

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val catalog = AppGraph.catalog(app)

    private val _lyrics = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val lyrics: StateFlow<LyricsUiState> = _lyrics.asStateFlow()

    private var loadedForId: String? = null
    private var job: Job? = null

    fun loadLyrics(track: Track, force: Boolean = false) {
        val key = track.id + "|" + track.title
        if (!force && key == loadedForId && _lyrics.value !is LyricsUiState.Failed) return
        loadedForId = key
        job?.cancel()
        _lyrics.value = LyricsUiState.Loading
        job = viewModelScope.launch {
            runCatching { catalog.lyrics(track) }
                .onSuccess { result ->
                    _lyrics.value = when {
                        result == null -> LyricsUiState.Absent
                        result.synced.isEmpty() && result.plain.isNullOrBlank() -> LyricsUiState.Absent
                        else -> LyricsUiState.Loaded(result)
                    }
                }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    _lyrics.value = LyricsUiState.Failed
                }
        }
    }
}
