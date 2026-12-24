package app.unstream.android.data

import android.content.Context
import app.unstream.android.download.DownloadManagerImpl
import kotlinx.coroutines.launch

/**
 * Simple manual DI. Call AppGraph.init(context) once from Application or
 * MainActivity before touching the singletons. Concrete types are exposed so
 * UI and player code can reach the extra methods (cached lyrics, yt-dlp
 * engine) while still programming against the core interfaces.
 */
object AppGraph {
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) {
            synchronized(this) {
                if (appContext == null) appContext = context.applicationContext
            }
        }
    }

    private fun ctx(): Context = appContext
        ?: error("AppGraph.init(context) must be called before use")

    val http: HttpClient by lazy { HttpClient() }

    val ytDlp: YtDlpEngine by lazy { YtDlpEngine(ctx()) }

    private val catalogImpl: CatalogRepositoryImpl by lazy {
        CatalogRepositoryImpl(ctx(), http, ytDlp).apply {
            // Fetched lyrics are stored against the library row so the
            // player works offline. storeLyrics no-ops when the track
            // has no library row yet.
            storedLyrics = { track -> libraryImpl.loadLyrics(track) }
            onLyricsFound = { track, lyrics ->
                if (track.isLocal) {
                    kotlinx.coroutines.CoroutineScope(
                        kotlinx.coroutines.SupervisorJob() +
                            kotlinx.coroutines.Dispatchers.IO,
                    ).launch { runCatching { libraryImpl.storeLyrics(track.id, lyrics) } }
                }
            }
        }
    }
    private val settingsImpl: SettingsStoreImpl by lazy { SettingsStoreImpl(ctx()) }
    private val libraryImpl: LibraryRepositoryImpl by lazy { LibraryRepositoryImpl(ctx()) }
    private val statsImpl: TrackStats by lazy { TrackStats(ctx()) }
    private val downloadsImpl: DownloadManagerImpl by lazy {
        DownloadManagerImpl(ctx(), catalogImpl, libraryImpl, ytDlp, http)
    }

    fun catalog(context: Context): CatalogRepositoryImpl { init(context); return catalogImpl }
    fun settings(context: Context): SettingsStoreImpl { init(context); return settingsImpl }
    fun library(context: Context): LibraryRepositoryImpl { init(context); return libraryImpl }
    fun downloads(context: Context): DownloadManagerImpl { init(context); return downloadsImpl }
    fun stats(context: Context): TrackStats { init(context); return statsImpl }
}
