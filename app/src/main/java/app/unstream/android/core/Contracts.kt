package app.unstream.android.core

import kotlinx.coroutines.flow.StateFlow

interface CatalogRepository {
    suspend fun search(query: String): SearchResults
    /** Progressive search: fast catalogs are delivered through
     *  [onPartial] as soon as they answer, the full merged set is the
     *  return value. Default falls back to plain search. */
    suspend fun search(query: String, onPartial: (SearchResults) -> Unit): SearchResults =
        search(query)
    suspend fun resolveUrl(url: String): CollectionInfo?
    suspend fun artistPage(artist: CollectionInfo): CollectionInfo?
    suspend fun lyrics(track: Track): Lyrics?
    /** Typed lyrics result: absent and unreachable stay apart so the UI
     *  only offers retry when a source actually failed to answer. */
    suspend fun lyricsOutcome(track: Track): LyricsOutcome =
        lyrics(track)?.let { LyricsOutcome.Found(it) } ?: LyricsOutcome.Absent
    fun isSupportedUrl(text: String): Boolean
    suspend fun chart(): SearchResults = SearchResults()
    /** Endless-mix style station: the seed track followed by similar songs. */
    suspend fun radio(seed: Track): List<Track> = emptyList()
    /** Station built around an artist, seeded by the artist's catalog. */
    suspend fun artistRadio(artist: CollectionInfo): List<Track> = emptyList()
    /** Curated station for a genre id (Deezer genre ids). */
    suspend fun genreRadio(genreId: Int): List<Track> = emptyList()
    /** Songs and artists matching a query, used to start a station. */
    suspend fun radioSearch(query: String): RadioSearchResults = RadioSearchResults()
    /** Popular artists offered as one-tap station seeds. */
    suspend fun radioArtists(): List<CollectionInfo> = emptyList()
}

interface DownloadManager {
    val jobs: StateFlow<List<DownloadJob>>
    fun enqueue(track: Track, quality: Quality)
    fun enqueueAll(tracks: List<Track>, quality: Quality)
    fun cancel(jobId: String)
    fun retry(jobId: String)
    fun pauseAll() {}
    fun resumeAll() {}
    fun cancelAll() {}
    fun retryFailed() {}
    fun clearFinished()
    suspend fun updateYtDlp(): String
    fun ytDlpVersion(): String?
}

data class Playlist(
    val id: Long = 0,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAt: Long = 0L,
)

/**
 * Whole device library scan progress. [foundCount] is songs accepted so
 * far in the running scan, or the total from the last finished one.
 * [lastScanAtMs] is when a scan last completed, 0 when none has yet.
 */
data class LibraryScanState(
    val isScanning: Boolean = false,
    val foundCount: Int = 0,
    val lastScanAtMs: Long = 0L,
)

interface LibraryRepository {
    val tracks: StateFlow<List<Track>>
    val playlists: StateFlow<List<Playlist>>
    /** Scan progress for the library header. Default keeps old fakes
     *  compiling, real implementations override it. */
    val scanState: StateFlow<LibraryScanState>
        get() = kotlinx.coroutines.flow.MutableStateFlow(LibraryScanState())
    /** True when the scan succeeded. False keeps every existing row. */
    suspend fun refresh(): Boolean
    suspend fun createPlaylist(name: String): Long
    suspend fun renamePlaylist(id: Long, name: String)
    suspend fun deletePlaylist(id: Long)
    /** False when the track was already in the playlist (nothing added). */
    suspend fun addToPlaylist(playlistId: Long, track: Track): Boolean
    suspend fun removeFromPlaylist(playlistId: Long, trackId: String)
    suspend fun reorderPlaylist(playlistId: Long, trackIds: List<String>)
    fun tracksFor(playlist: Playlist): List<Track>
}

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerState(
    val queue: List<Track> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** Buffered amount for the slider track. Updated on player events
     *  and in coarse steps while buffering, never per position tick. */
    val bufferedMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val speed: Float = 1f,
    val sleepTimerEndMs: Long? = null,
    /** Sleep timer waits for the current track to end before pausing. */
    val sleepFinishTrack: Boolean = false,
    /** Queue indices that failed to play in this queue session. */
    val failedIndices: Set<Int> = emptySet(),
    /** Index that plays next under shuffle and repeat, -1 when none. */
    val nextIndex: Int = -1,
    val canNext: Boolean = false,
    val canPrevious: Boolean = false,
    /** Media controller dropped and a reconnect is in flight. */
    val isReconnecting: Boolean = false,
    /** One shot playback error for the UI to show, kind prefixed like
     *  download errors ("network: ..."). Null when there is nothing new. */
    val errorMessage: String? = null,
    /** ICY now-playing title announced by a radio stream, when available. */
    val liveTitle: String? = null,
    /** ICY now-playing artist announced by a radio stream, when available. */
    val liveArtist: String? = null,
) {
    val current: Track? get() = queue.getOrNull(index)
}

interface PlayerController {
    val state: StateFlow<PlayerState>
    /** Fast changing position numbers. Default keeps old fakes compiling. */
    val progress: StateFlow<PlaybackProgress>
        get() = kotlinx.coroutines.flow.MutableStateFlow(PlaybackProgress())
    fun play(tracks: List<Track>, startIndex: Int = 0)
    fun toggle()
    fun next()
    fun previous()
    fun seekTo(ms: Long)
    fun setShuffle(on: Boolean)
    fun cycleRepeat()
    fun setSpeed(speed: Float)
    fun setSleepTimer(minutes: Int?)
    fun moveInQueue(from: Int, to: Int)
    fun removeFromQueue(index: Int)
    fun playNext(track: Track)
    fun addToQueue(track: Track)
    /** Stop playback and clear the queue. Default no-op so existing
     *  implementations keep compiling. */
    fun stop() {}
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** User picked color palette, persisted. Midnight Gold is the premium
 *  default: charcoal, champagne gold, ivory, a whisper of purple. */
enum class ThemePalette { MIDNIGHT_GOLD, ROYAL_PURPLE, OCEAN_SAPPHIRE, ROSE_QUARTZ, EMERALD, LIGHT_IVORY }
enum class AppLanguage { FA, EN }

data class AppSettings(
    val language: AppLanguage = AppLanguage.EN,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val quality: Quality = Quality.K192,
    val blueAccent: Boolean = false,
    val palette: ThemePalette = ThemePalette.MIDNIGHT_GOLD,
    val offlineMode: Boolean = false,
)

interface SettingsStore {
    val settings: StateFlow<AppSettings>
    suspend fun setLanguage(language: AppLanguage)
    suspend fun setTheme(theme: ThemeMode)
    suspend fun setQuality(quality: Quality)
    suspend fun setBlueAccent(on: Boolean)
    suspend fun setPalette(palette: ThemePalette) {}
    suspend fun setOfflineMode(on: Boolean) {}
}

/** Fast changing playback numbers, split from PlayerState so collecting
 *  the queue state does not recompose on every position tick. */
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** Buffered amount for the slider track. Updated on player events
     *  and in coarse steps while buffering, never per position tick. */
    val bufferedMs: Long = 0L,
)

sealed class LyricsOutcome {
    data class Found(val lyrics: Lyrics) : LyricsOutcome()
    object Absent : LyricsOutcome()
    object Unreachable : LyricsOutcome()
}
