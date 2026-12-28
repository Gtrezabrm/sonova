package app.unstream.android.data

import android.content.Context
import app.unstream.android.core.CatalogRepository
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.Lyrics
import app.unstream.android.core.LyricsOutcome
import app.unstream.android.core.RadioSearchResults
import app.unstream.android.core.ExplorePlaylists
import app.unstream.android.core.SearchResults
import app.unstream.android.core.Source
import app.unstream.android.core.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Search fan-out, merge and URL resolve (SPEC 2, 4). Providers run in
 * parallel with per-provider timeouts. Merge order is Deezer, iTunes,
 * SoundCloud, YouTube regardless of completion order, because dedupe keeps
 * the first copy and catalog metadata should beat user uploads.
 *
 * Every entry point runs provider parsing, merge and ranking on
 * Dispatchers.Default. Callers launch from the main thread, and JSON or
 * HTML parsing plus relevance scoring must never land there. Network waits
 * are suspending OkHttp calls, so Default threads are not blocked on IO.
 */
class CatalogRepositoryImpl(
    private val appContext: Context,
    private val http: HttpClient,
    private val ytDlp: YtDlpEngine,
) : CatalogRepository {

    private val deezer = DeezerProvider(http)
    private val itunes = ItunesProvider(http)
    private val soundCloud = SoundCloudProvider(appContext, http)
    private val spotify = SpotifyProvider(http)
    private val lyricsFetcher = LyricsFetcher(http)

    /**
     * Called with every found lyrics result so the app graph can store
     * it against the library row for offline use. Set by AppGraph; the
     * catalog itself has no library reference.
     */
    var onLyricsFound: ((Track, Lyrics) -> Unit)? = null

    /** Stored lyrics lookup, checked before any network fetch. */
    var storedLyrics: (suspend (Track) -> Lyrics?)? = null

    /** Short lived search cache: repeating a query should not refetch
     *  every provider. Only complete results are cached. */
    private val searchCache = LinkedHashMap<String, Pair<Long, SearchResults>>(16, 0.75f, true)

    /** Resolved link cache: pasting the same link again is instant. */
    private val resolveCache = LinkedHashMap<String, Pair<Long, CollectionInfo>>(16, 0.75f, true)

    /** Explore cards: embeds are heavy so reuse them for half an hour. */
    private val exploreLock = Any()
    private var exploreCache: Pair<Long, ExplorePlaylists>? = null

    private suspend fun spotifySummaries(ids: List<String>): List<CollectionInfo> =
        coroutineScope {
            ids.chunked(5).flatMap { chunk ->
                chunk.map { id ->
                    async {
                        try {
                            spotify.playlistSummary(id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }

    /**
     * Curated Spotify editorial playlists and charts plus Deezer top
     * playlists. Individual cards fail soft so one blocked request does
     * not empty a whole row; an all-empty result is not cached.
     */
    suspend fun explorePlaylists(force: Boolean = false): ExplorePlaylists {
        if (!force) {
            val cached = synchronized(exploreLock) { exploreCache }
            if (cached != null && System.currentTimeMillis() - cached.first < EXPLORE_CACHE_TTL_MS) {
                return cached.second
            }
        }
        return coroutineScope {
        val official = async { spotifySummaries(EXPLORE_SPOTIFY_OFFICIAL) }
        val charts = async { spotifySummaries(EXPLORE_SPOTIFY_CHARTS) }
        val deezerAsync = async {
            try {
                deezer.topPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                emptyList()
            }
        }
        val data = ExplorePlaylists(
            spotifyOfficial = official.await(),
            spotifyCharts = charts.await(),
            deezerTop = deezerAsync.await(),
        )
        if (!data.isEmpty) {
            synchronized(exploreLock) {
                exploreCache = System.currentTimeMillis() to data
            }
        }
        data
        }
    }

    override fun isSupportedUrl(text: String): Boolean = isSupportedCatalogUrl(text)

    /** SoundCloud direct stream, no yt-dlp, for slow engine starts. */
    suspend fun soundCloudDirectStream(
        query: String,
        title: String,
        artists: List<String>,
        durationSec: Int?,
        log: (String) -> Unit = {},
    ): String? = runCatching {
        soundCloud.directStreamUrl(query, title, artists, durationSec, log)
    }.getOrNull()

    /** SoundCloud native track: stream from its own permalink. */
    suspend fun soundCloudNativeStream(permalink: String): String? =
        runCatching { soundCloud.directStreamForUrl(permalink) }.getOrNull()

    override suspend fun search(query: String): SearchResults =
        search(query) {}

    override suspend fun search(
        query: String,
        onPartial: (SearchResults) -> Unit,
    ): SearchResults {
        val trimmed = query.trim().take(200)
        if (trimmed.isEmpty()) return SearchResults()
        synchronized(searchCache) {
            searchCache[trimmed.lowercase()]?.let { (atMs, cached) ->
                if (System.currentTimeMillis() - atMs < SEARCH_CACHE_TTL_MS) {
                    return cached
                }
            }
        }
        // No yt-dlp warm-up here: unpacking Python and ffmpeg on a
        // 4 GB phone competes with catalog requests. The YouTube
        // provider initializes it when it runs.

        // Isolated fan-out with per-provider timeouts. Apple gets the
        // tightest cap: on some connections it hangs with a closed
        // socket for ten seconds, and it must never hold Deezer
        // results hostage. Partial results emit as each provider
        // completes, fastest first.
        val results = runSearchProviders(
            query = trimmed,
            providers = listOf(
                SearchProviderSpec(Source.DEEZER, 9_000) { deezer.search(trimmed) },
                SearchProviderSpec(Source.APPLE, 6_000) { itunes.search(trimmed) },
                SearchProviderSpec(Source.SOUNDCLOUD, 12_000) {
                    try {
                        soundCloud.search(trimmed)
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        // api-v2 down or address refused: scsearch tracks only.
                        ytSearchItems("scsearch12", trimmed, Source.SOUNDCLOUD)
                            .ifEmpty { throw e }
                    }
                },
                SearchProviderSpec(Source.YOUTUBE, 14_000) {
                    ytSearchItems("ytsearch12", trimmed, Source.YOUTUBE)
                },
            ),
            onPartial = onPartial,
            onReport = { report -> SearchLog.record(appContext, report) },
        )
        if (results.failedSources.isEmpty() &&
            (results.tracks.isNotEmpty() || results.albums.isNotEmpty() ||
                results.artists.isNotEmpty() || results.playlists.isNotEmpty())
        ) {
            synchronized(searchCache) {
                searchCache[trimmed.lowercase()] =
                    System.currentTimeMillis() to results
                while (searchCache.size > 16) {
                    searchCache.remove(searchCache.keys.first())
                }
            }
        }
        return results
    }

    private suspend fun ytSearchItems(
        prefix: String,
        query: String,
        source: Source,
    ): List<SearchItem> {
        val entries = ytDlp.searchEntries(prefix, query, failSoft = true)
        return entries
            .filter { (it.durationSec ?: 0) <= 1500 } // over 25 min is not a song
            .map { entry ->
                val track = entryToTrack(entry, source, preferSmallArtwork = true)
                SearchItem("track", track.title, track.artistLine, source, track = track)
            }
    }

    private fun entryToTrack(
        entry: YtEntry,
        source: Source,
        albumName: String? = null,
        position: Int? = null,
        preferSmallArtwork: Boolean = false,
        fallbackArtist: String? = null,
    ): Track {
        val (artist, title) = splitArtistTitle(
            entry.title,
            entry.artist ?: entry.uploader ?: fallbackArtist,
        )
        val prefix = if (source == Source.SOUNDCLOUD) "soundcloud" else "youtube"
        return Track(
            id = "$prefix:track:${entry.id}",
            title = title,
            artists = listOf(artist),
            album = albumName,
            durationSec = entry.durationSec,
            artworkUrl = entry.artwork(preferSmallArtwork),
            source = source,
            sourceUrl = entry.url,
            releaseDate = entry.uploadDate?.take(4)?.takeIf { y -> y.all { it.isDigit() } },
            trackNumber = position,
        )
    }

    /**
     * Null when the text is not a supported catalog link. Provider failures
     * throw ProviderException with a "<kind>: <english>" message.
     */
    override suspend fun resolveUrl(url: String): CollectionInfo? =
        withContext(Dispatchers.Default) {
            val trimmed = url.trim()
            synchronized(resolveCache) {
                resolveCache[trimmed]?.let { (atMs, cached) ->
                    if (System.currentTimeMillis() - atMs < RESOLVE_CACHE_TTL_MS) {
                        return@withContext cached
                    }
                }
            }
            val parsed = parseCatalogUrl(trimmed) ?: return@withContext null
            val resolved = when (parsed) {
                is ParsedUrl.Deezer -> deezer.resolve(parsed.kind, parsed.id)
                is ParsedUrl.Apple -> itunes.resolve(parsed.kind, parsed.id, parsed.trackId)
                is ParsedUrl.SoundCloud -> try {
                    soundCloud.resolve(parsed.url)
                } catch (e: ProviderException) {
                    ytResolve(parsed.url, Source.SOUNDCLOUD)
                }
                is ParsedUrl.YouTube -> resolveYouTubeFast(parsed.url)
                is ParsedUrl.Spotify -> spotify.resolve(parsed.kind, parsed.id)
            }
            if (resolved != null) {
                synchronized(resolveCache) {
                    resolveCache[trimmed] = System.currentTimeMillis() to resolved
                    while (resolveCache.size > 24) {
                        resolveCache.remove(resolveCache.keys.first())
                    }
                }
            }
            resolved
        }

    /**
     * Single video links never wait on yt-dlp. The old path ran the
     * extractor first (Python start plus a bot wall timeout), then a
     * full four provider search to enrich, which is why a pasted
     * YouTube link took so long to find the song. Now oEmbed and its
     * noembed mirror race in parallel with a 4 second cap, catalog
     * enrichment is Deezer plus iTunes only with a 2.5 second cap,
     * and the track stands on its own if enrichment is slow: play
     * and download race the stream sources by title and artist.
     * Playlists still need the extractor, capped at 45 seconds.
     */
    private suspend fun resolveYouTubeFast(url: String): CollectionInfo {
        val videoId = youtubeVideoId(url)
        val playlistId = youtubePlaylistId(url)
        if (videoId == null || playlistId != null) {
            return withTimeoutOrNull(45_000) { ytResolve(url, Source.YOUTUBE) }
                ?: throw ProviderException("timeout: YouTube playlist took too long")
        }
        youtubeOEmbedFallback(url)?.let { return it }
        // Both metadata mirrors failed: extractor as last resort, capped.
        return withTimeoutOrNull(20_000) { ytResolve(url, Source.YOUTUBE) }
            ?: throw ProviderException(
                "other: YouTube blocked that link on this connection",
            )
    }

    /**
     * Metadata-only resolve for a single YouTube video when yt-dlp is
     * bot-walled. oEmbed first, noembed mirror second. A catalog search
     * for the title enriches duration and artwork when a confident
     * title match exists; otherwise the oEmbed track stands alone and
     * the stream race does the source hunting at play time.
     */
    private suspend fun youtubeOEmbedFallback(url: String): CollectionInfo? {
        val videoId = youtubeVideoId(url) ?: return null
        val canonical = "https://www.youtube.com/watch?v=$videoId"
        val encoded = java.net.URLEncoder.encode(canonical, "UTF-8")
        // oEmbed and noembed race: first title wins, loser cancelled.
        val meta = coroutineScope {
            val jobs = listOf(
                "https://www.youtube.com/oembed?url=$encoded&format=json",
                "https://noembed.com/embed?url=$encoded",
            ).map { endpoint ->
                async {
                    try {
                        val r = http.get(endpoint, timeoutSec = 4)
                        if (!r.isSuccessful) null
                        else org.json.JSONObject(r.body)
                            .takeIf { !it.s("title").isNullOrBlank() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        null
                    }
                }
            }
            var winner: org.json.JSONObject? = null
            val pending = jobs.toMutableList()
            while (winner == null && pending.isNotEmpty()) {
                val done = select {
                    pending.forEach { job -> job.onAwait { job to it } }
                }
                pending.remove(done.first)
                winner = done.second
            }
            jobs.forEach { it.cancel() }
            winner
        } ?: return null
        val rawTitle = meta.s("title") ?: return null
        val author = meta.s("author_name")
        val thumb = meta.s("thumbnail_url")
        val (artist, cleanTitle) = splitArtistTitle(rawTitle, author)
        // Light enrichment only: Deezer and iTunes in parallel, hard
        // 2.5 second cap, no SoundCloud or yt-dlp search in the way.
        val enriched = withTimeoutOrNull(2_500) {
            coroutineScope {
                val query = "$artist $cleanTitle"
                val deezerJob = async {
                    runCatching { deezer.search(query) }.getOrDefault(emptyList())
                }
                val itunesJob = async {
                    runCatching { itunes.search(query) }.getOrDefault(emptyList())
                }
                (deezerJob.await() + itunesJob.await())
                    .mapNotNull { it.track }
                    .firstOrNull { candidate ->
                        squash(candidate.title) == squash(cleanTitle) &&
                            (artist.isBlank() || candidate.artists.any {
                                squash(it) == squash(artist)
                            } || squash(candidate.artistLine).contains(squash(artist)))
                    }
            }
        }
        val track = Track(
            id = "youtube:track:$videoId",
            title = enriched?.title ?: cleanTitle,
            artists = enriched?.artists?.takeIf { it.isNotEmpty() }
                ?: listOf(artist.ifBlank { cleanUploader(author) }),
            album = enriched?.album,
            durationSec = enriched?.durationSec,
            artworkUrl = enriched?.artworkUrl ?: thumb
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            source = Source.YOUTUBE,
            sourceUrl = canonical,
            releaseDate = enriched?.releaseDate,
            previewUrl = enriched?.previewUrl,
        )
        return CollectionInfo(
            id = track.id,
            title = track.title,
            subtitle = track.artistLine,
            artworkUrl = track.artworkUrl,
            source = Source.YOUTUBE,
            sourceUrl = canonical,
            tracks = listOf(track),
            kind = CollectionInfo.Kind.ALBUM,
        )
    }

    private suspend fun ytResolve(url: String, source: Source): CollectionInfo {
        val collection = ytDlp.resolve(url)
        val owner = collection.owner
        val tracks = collection.entries.mapIndexed { idx, entry ->
            val track = entryToTrack(
                entry, source,
                albumName = if (collection.isPlaylist) collection.title else null,
                position = idx + 1,
                fallbackArtist = owner,
            )
            if (track.artists.all { it.isBlank() } && !owner.isNullOrBlank()) {
                track.copy(artists = listOf(owner))
            } else {
                track
            }
        }
        val prefix = if (source == Source.SOUNDCLOUD) "soundcloud" else "youtube"
        return CollectionInfo(
            id = if (collection.isPlaylist) "$prefix:playlist:${url.hashCode()}"
            else tracks.first().id,
            title = if (collection.isPlaylist) collection.title else tracks.first().title,
            subtitle = owner ?: tracks.first().artistLine,
            artworkUrl = collection.thumbnail ?: tracks.first().artworkUrl,
            source = source,
            sourceUrl = url,
            tracks = tracks,
            kind = if (collection.isPlaylist) CollectionInfo.Kind.PLAYLIST
            else CollectionInfo.Kind.ALBUM,
        )
    }

    override suspend fun artistPage(artist: CollectionInfo): CollectionInfo? =
        withContext(Dispatchers.Default) { artistPageOnDefault(artist) }

    private suspend fun artistPageOnDefault(artist: CollectionInfo): CollectionInfo? {
        // Only Deezer artists have an artist page (SPEC 5.1). SoundCloud
        // artists resolve as a playlist of their tracks through their URL.
        if (artist.source == Source.APPLE) {
            val id = artist.id.substringAfterLast(':')
                .takeIf { it.all { c -> c.isDigit() } } ?: return null
            return itunes.artistPage(id)
        }
        if (artist.source == Source.DEEZER) {
            val id = artist.id.substringAfterLast(':').takeIf { it.all { c -> c.isDigit() } }
                ?: artist.sourceUrl?.let { Regex("""/artist/(\d+)""").find(it)?.groupValues?.get(1) }
                ?: return null
            return deezer.artistPage(id)
        }
        val url = artist.sourceUrl ?: return null
        return resolveUrl(url)
    }

    override suspend fun chart(): SearchResults =
        withContext(Dispatchers.Default) {
            val items = runCatching { deezer.chart() }.getOrDefault(emptyList())
            SearchResults(
                tracks = items.filter { it.kind == "track" }.mapNotNull { it.track },
                albums = items.filter { it.kind == "album" }.mapNotNull { it.collection },
                artists = items.filter { it.kind == "artist" }.mapNotNull { it.collection },
            )
        }

    override suspend fun radio(seed: Track): List<Track> =
        withContext(Dispatchers.Default) {
            // Spotify-style station: the seed song leads, then songs from
            // the seed artist's Deezer radio (same artist plus similar ones).
            val deezerTrackId = seed.id.takeIf { it.startsWith("deezer:track:") }
                ?.removePrefix("deezer:track:")?.takeIf { it.isNotBlank() }
            val fromRadio = if (deezerTrackId != null) {
                deezer.trackArtistRadio(deezerTrackId)
            } else {
                deezer.artistRadioByName(
                    seed.artists.firstOrNull { it.isNotBlank() } ?: seed.title,
                )
            }
            if (fromRadio.isNotEmpty()) {
                return@withContext (listOf(seed) + fromRadio)
                    .distinctBy { it.id }.take(50)
            }
            // Fallback: a search-built mix around the seed artist.
            val query = seed.artists.firstOrNull { it.isNotBlank() }
                ?: seed.title
            val found = runCatching { search(query) }.getOrNull()
            val pool = found?.tracks.orEmpty()
                .filter { it.id != seed.id }
                .shuffled()
            (listOf(seed) + pool).distinctBy { it.id }.take(40)
        }

    override suspend fun artistRadio(artist: CollectionInfo): List<Track> =
        withContext(Dispatchers.Default) {
            val deezerId = artist.id.takeIf { it.startsWith("deezer:artist:") }
                ?.removePrefix("deezer:artist:")?.takeIf { it.isNotBlank() }
            val id = deezerId ?: deezer.searchArtistId(artist.title) ?: return@withContext emptyList()
            deezer.artistRadio(id, 50)
        }

    override suspend fun genreRadio(genreId: Int): List<Track> =
        withContext(Dispatchers.Default) { deezer.genreRadio(genreId) }

    override suspend fun radioSearch(query: String): RadioSearchResults =
        withContext(Dispatchers.Default) { deezer.radioSearch(query) }

    override suspend fun radioArtists(): List<CollectionInfo> =
        withContext(Dispatchers.Default) { deezer.chartArtists() }

    override suspend fun lyrics(track: Track): Lyrics? {
        storedLyrics?.invoke(track)?.let { return it }
        val found = withContext(Dispatchers.Default) { lyricsFetcher.lyrics(track) }
        if (found != null) onLyricsFound?.invoke(track, found)
        return found
    }

    override suspend fun lyricsOutcome(track: Track): LyricsOutcome {
        storedLyrics?.invoke(track)?.let { return LyricsOutcome.Found(it) }
        val outcome = withContext(Dispatchers.Default) { lyricsFetcher.outcome(track) }
        if (outcome is LyricsOutcome.Found) {
            onLyricsFound?.invoke(track, outcome.lyrics)
        }
        return outcome
    }

    private companion object {
        const val SEARCH_CACHE_TTL_MS = 5L * 60L * 1000L
        const val RESOLVE_CACHE_TTL_MS = 10L * 60L * 1000L
        const val EXPLORE_CACHE_TTL_MS = 30L * 60L * 1000L

        // Public Spotify playlist ids checked against their embed pages.
        val EXPLORE_SPOTIFY_OFFICIAL = listOf(
            "37i9dQZF1DXcBWIGoYBM5M", // Today's Top Hits
            "37i9dQZF1DX0XUsuxWHRQd", // RapCaviar
            "37i9dQZF1DX1lVhptIYRda", // Hot Country
            "37i9dQZF1DWXRqgorJj26U", // Rock Classics
            "37i9dQZF1DX5Ejj0EkURtP", // All Out 2010s
            "37i9dQZF1DX4WYpdgoIcn6", // Chill Hits
            "37i9dQZF1DWUa8ZRTfalHk", // Pop Rising
            "37i9dQZF1DX76Wlfdnj7AP", // Beast Mode
            "37i9dQZF1DX4JAvHpjipBk", // New Music Friday
            "37i9dQZF1DX10zKzsJ2jva", // Viva Latino
        )
        val EXPLORE_SPOTIFY_CHARTS = listOf(
            "37i9dQZEVXbMDoHDwVN2tF", // Top 50 Global
            "37i9dQZEVXbLp5XoPON0wI", // Top 50 USA
            "37i9dQZEVXbLnolsZ8PSNw", // Top 50 UK
            "37i9dQZEVXbMXbN3EUUhlg", // Top 50 Brazil
            "37i9dQZEVXbJiZcmkrIHGU", // Top 50 Germany
        )
    }
}
