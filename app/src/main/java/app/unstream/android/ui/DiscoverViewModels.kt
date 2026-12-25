package app.unstream.android.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.RadioSearchResults
import app.unstream.android.core.Track
import app.unstream.android.data.AppGraph
import app.unstream.android.data.RadioCountry
import app.unstream.android.data.RadioQuery
import app.unstream.android.data.RadioStation
import app.unstream.android.data.RadioTag
import app.unstream.android.recognition.RecognitionException
import app.unstream.android.recognition.RecognitionMatch
import app.unstream.android.recognition.RecognitionService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Music recognition ("What's playing?")
// ---------------------------------------------------------------------------

sealed interface RecognitionUiState {
    data object Idle : RecognitionUiState
    data class Listening(val elapsedMs: Long, val totalMs: Long) : RecognitionUiState
    data object Analyzing : RecognitionUiState
    data class Found(val match: RecognitionMatch) : RecognitionUiState
    data class NoMatch(val silent: Boolean) : RecognitionUiState
    data class Failed(val kind: FailureKind) : RecognitionUiState {
        enum class FailureKind { RATE_LIMITED, UNAVAILABLE, BAD_RESPONSE, MICROPHONE }
    }
    data class MicDenied(val needsSettings: Boolean) : RecognitionUiState
}

/** One shot request to play an identified song in the main player. */
data class RecognitionPlayback(val tracks: List<Track>, val match: RecognitionMatch)

class RecognitionViewModel(app: Application) : AndroidViewModel(app) {
    private val service: RecognitionService = AppGraph.recognition(app)
    private val catalog = AppGraph.catalog(app)

    /** Microphone loudness 0..1 while listening, for the waveform orb. */
    val level: StateFlow<Float> = service.level

    private val _state = MutableStateFlow<RecognitionUiState>(RecognitionUiState.Idle)
    val state: StateFlow<RecognitionUiState> = _state.asStateFlow()

    private val _history = MutableStateFlow(service.history())
    val history: StateFlow<List<RecognitionMatch>> = _history.asStateFlow()

    // Settings can clear recognition history while this ViewModel is alive.
    private val prefs = app.getSharedPreferences("unstream_ui", Context.MODE_PRIVATE)
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == "recognition_history") {
            _history.value = service.history()
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    override fun onCleared() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onCleared()
    }

    private val _playback = MutableStateFlow<RecognitionPlayback?>(null)
    val playback: StateFlow<RecognitionPlayback?> = _playback.asStateFlow()

    private val _playFailure = MutableStateFlow(0)
    /** Increments when the identified song could not be found to play. */
    val playFailure: StateFlow<Int> = _playFailure.asStateFlow()

    private val _searchRequest = MutableStateFlow<String?>(null)
    val searchRequest: StateFlow<String?> = _searchRequest.asStateFlow()

    private var listenJob: Job? = null
    private var playJob: Job? = null

    fun start() {
        if (listenJob?.isActive == true) return
        val total = RecognitionService.RECORDING_DURATION_MS
        _state.value = RecognitionUiState.Listening(0L, total)
        listenJob = viewModelScope.launch {
            try {
                val match = service.recognize(
                    durationMs = total,
                    onProgress = { elapsed ->
                        _state.value = RecognitionUiState.Listening(
                            elapsed.coerceIn(0L, total - 250L), total,
                        )
                    },
                    onCaptured = { _state.value = RecognitionUiState.Analyzing },
                )
                _state.value = RecognitionUiState.Found(match)
                _history.value = service.history()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                _state.value = RecognitionUiState.MicDenied(needsSettings = false)
            } catch (e: RecognitionException.NoMatch) {
                _state.value = if (e.silent) {
                    RecognitionUiState.NoMatch(silent = true)
                } else {
                    RecognitionUiState.NoMatch(silent = false)
                }
            } catch (e: RecognitionException.RateLimited) {
                _state.value = RecognitionUiState.Failed(RecognitionUiState.Failed.FailureKind.RATE_LIMITED)
            } catch (e: RecognitionException.BadResponse) {
                _state.value = RecognitionUiState.Failed(RecognitionUiState.Failed.FailureKind.BAD_RESPONSE)
            } catch (e: RecognitionException.Unavailable) {
                _state.value = RecognitionUiState.Failed(RecognitionUiState.Failed.FailureKind.UNAVAILABLE)
            } catch (e: java.io.IOException) {
                _state.value = RecognitionUiState.Failed(RecognitionUiState.Failed.FailureKind.MICROPHONE)
            } catch (e: Exception) {
                _state.value = RecognitionUiState.Failed(RecognitionUiState.Failed.FailureKind.UNAVAILABLE)
            }
        }
    }

    fun cancel() {
        listenJob?.cancel()
        listenJob = null
        if (_state.value is RecognitionUiState.Listening || _state.value is RecognitionUiState.Analyzing) {
            _state.value = RecognitionUiState.Idle
        }
    }

    fun reset() {
        cancel()
        _state.value = RecognitionUiState.Idle
    }

    fun permissionDenied(needsSettings: Boolean) {
        _state.value = RecognitionUiState.MicDenied(needsSettings)
    }

    fun clearHistory() {
        service.clearHistory()
        _history.value = emptyList()
    }

    /** Find a playable copy of the recognized song and hand it to the player. */
    fun playMatch(match: RecognitionMatch) {
        if (playJob?.isActive == true) return
        playJob = viewModelScope.launch {
            val results = try {
                catalog.search(match.query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val tracks = results?.tracks.orEmpty()
            if (tracks.isNotEmpty()) {
                _playback.value = RecognitionPlayback(tracks, match)
            } else {
                _playFailure.update { it + 1 }
            }
        }
    }

    fun consumePlayback() { _playback.value = null }

    /** Ask the home screen to run a text search for the recognized song. */
    fun searchFor(match: RecognitionMatch) {
        _searchRequest.value = match.query
    }

    fun consumeSearch() { _searchRequest.value = null }
}

// ---------------------------------------------------------------------------
// Radio: Spotify-style stations + live internet radio
// ---------------------------------------------------------------------------

enum class RadioTab { STATIONS, LIVE }

/** One shot request to start playing a station queue. */
data class RadioPlayback(val tracks: List<Track>, val key: String)

data class RadioHubUiState(
    val tab: RadioTab = RadioTab.STATIONS,
    val seedQuery: String = "",
    val seedResults: RadioSearchResults = RadioSearchResults(),
    val seedSearching: Boolean = false,
    val seedSearched: Boolean = false,
    val artists: List<CollectionInfo> = emptyList(),
    val artistsLoading: Boolean = true,
    /** Id of the station currently being fetched, for a spinner on its card. */
    val startingKey: String? = null,
    /** Key of the station handed to the player, for a playing indicator. */
    val playingKey: String? = null,
)

data class RadioUiState(
    val query: RadioQuery = RadioQuery(),
    val stations: List<RadioStation> = emptyList(),
    val tags: List<RadioTag> = emptyList(),
    val countries: List<RadioCountry> = emptyList(),
    val loading: Boolean = false,
    /** True once at least one request has finished (success or failure). */
    val loaded: Boolean = false,
    val error: Boolean = false,
)

class RadioViewModel(app: Application) : AndroidViewModel(app) {
    private val radio = AppGraph.radio
    private val catalog = AppGraph.catalog(app)

    private val _hub = MutableStateFlow(RadioHubUiState())
    val hub: StateFlow<RadioHubUiState> = _hub.asStateFlow()

    private val _state = MutableStateFlow(RadioUiState())
    val state: StateFlow<RadioUiState> = _state.asStateFlow()

    private val _playback = MutableStateFlow<RadioPlayback?>(null)
    val playback: StateFlow<RadioPlayback?> = _playback.asStateFlow()

    private val _startFailure = MutableStateFlow(0)
    /** Increments when a station could not be built or came back empty. */
    val startFailure: StateFlow<Int> = _startFailure.asStateFlow()

    private var searchJob: Job? = null
    private var metaJob: Job? = null
    private var seedJob: Job? = null
    private var startJob: Job? = null
    private var artistsJob: Job? = null
    private var liveStarted = false

    init {
        loadArtists()
    }

    // ---- Spotify-style stations -------------------------------------------

    private fun loadArtists() {
        if (artistsJob?.isActive == true) return
        _hub.update { it.copy(artistsLoading = true) }
        artistsJob = viewModelScope.launch {
            val artists = runCatching { catalog.radioArtists() }.getOrDefault(emptyList())
            _hub.update { it.copy(artists = artists, artistsLoading = false) }
        }
    }

    fun retryArtists() {
        if (_hub.value.artists.isEmpty()) loadArtists()
    }

    fun selectTab(tab: RadioTab) {
        if (_hub.value.tab == tab) return
        _hub.update { it.copy(tab = tab) }
        if (tab == RadioTab.LIVE) ensureLive()
    }

    fun setSeedQuery(text: String) {
        if (text == _hub.value.seedQuery) return
        _hub.update { it.copy(seedQuery = text) }
        seedJob?.cancel()
        val query = text.trim()
        if (query.isEmpty()) {
            _hub.update {
                it.copy(
                    seedResults = RadioSearchResults(),
                    seedSearching = false,
                    seedSearched = false,
                )
            }
            return
        }
        _hub.update { it.copy(seedSearching = true) }
        seedJob = viewModelScope.launch {
            delay(350L)
            try {
                val results = catalog.radioSearch(query)
                if (_hub.value.seedQuery.trim() != query) return@launch
                _hub.update {
                    it.copy(seedResults = results, seedSearching = false, seedSearched = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_hub.value.seedQuery.trim() != query) return@launch
                _hub.update {
                    it.copy(
                        seedResults = RadioSearchResults(),
                        seedSearching = false,
                        seedSearched = true,
                    )
                }
            }
        }
    }

    fun clearSeed() {
        seedJob?.cancel()
        _hub.update {
            it.copy(
                seedQuery = "",
                seedResults = RadioSearchResults(),
                seedSearching = false,
                seedSearched = false,
            )
        }
    }

    fun startTrackRadio(track: Track) =
        startStation("track:" + track.id) { catalog.radio(track) }

    fun startArtistRadio(artist: CollectionInfo) =
        startStation("artist:" + artist.id) { catalog.artistRadio(artist) }

    fun startGenreRadio(genreId: Int) =
        startStation("genre:$genreId") { catalog.genreRadio(genreId) }

    private fun startStation(key: String, fetch: suspend () -> List<Track>) {
        if (startJob?.isActive == true) return
        _hub.update { it.copy(startingKey = key) }
        startJob = viewModelScope.launch {
            try {
                val tracks = fetch()
                if (tracks.isNotEmpty()) {
                    _hub.update { it.copy(playingKey = key) }
                    _playback.value = RadioPlayback(tracks, key)
                } else {
                    _startFailure.update { it + 1 }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _startFailure.update { it + 1 }
            } finally {
                _hub.update { it.copy(startingKey = null) }
            }
        }
    }

    fun consumePlayback() { _playback.value = null }

    // ---- Live internet radio (Radio Browser) --------------------------------

    private fun ensureLive() {
        if (liveStarted) return
        liveStarted = true
        loadMeta()
        reload()
    }

    private fun loadMeta() {
        metaJob?.cancel()
        metaJob = viewModelScope.launch {
            val tags = runCatching { radio.topTags(16) }.getOrDefault(emptyList())
            val countries = runCatching { radio.topCountries(10) }.getOrDefault(emptyList())
            _state.update { it.copy(tags = tags, countries = countries) }
        }
    }

    fun setQueryText(text: String) {
        if (text == _state.value.query.text) return
        _state.update { it.copy(query = it.query.copy(text = text)) }
        scheduleReload(350L)
    }

    fun selectTag(tag: String?) {
        _state.update { it.copy(query = it.query.copy(tag = tag)) }
        reload()
    }

    fun selectCountry(code: String?) {
        _state.update { it.copy(query = it.query.copy(countryCode = code)) }
        reload()
    }

    fun clearFilters() {
        _state.update { it.copy(query = RadioQuery()) }
        reload()
    }

    fun retry() {
        if (_state.value.tags.isEmpty()) loadMeta()
        reload()
    }

    private fun scheduleReload(delayMs: Long) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(delayMs)
            fetchStations()
        }
    }

    private fun reload() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch { fetchStations() }
    }

    private suspend fun fetchStations() {
        val requested = _state.value.query
        _state.update { it.copy(loading = true, error = false) }
        try {
            val stations = radio.stations(requested)
            if (_state.value.query != requested) return
            _state.update {
                it.copy(stations = stations, loading = false, loaded = true, error = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (_state.value.query != requested) return
            _state.update { it.copy(loading = false, loaded = true, error = true) }
        }
    }
}
