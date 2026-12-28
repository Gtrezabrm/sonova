package app.unstream.android.data

import android.content.Context
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.RadioSearchResults
import app.unstream.android.core.Source
import app.unstream.android.core.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/** One merged-search row before grouping. Exactly one of track/collection. */
data class SearchItem(
    val kind: String, // track, album, artist, playlist
    val name: String,
    val subtitle: String?,
    val source: Source,
    val track: Track? = null,
    val collection: CollectionInfo? = null,
) {
    val sourceKey: String
        get() = when (source) {
            Source.DEEZER -> "deezer"
            Source.APPLE -> "itunes"
            Source.SOUNDCLOUD -> "soundcloud"
            Source.YOUTUBE -> "youtube"
            Source.RADIO -> "radio"
            else -> "other"
        }
}

/**
 * runCatching that never swallows cancellation. A cancelled search must
 * stop, not quietly turn into an empty secondary result.
 */
private suspend fun <T> catching(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    // Errors too: a native link failure in one endpoint must read as
    // that endpoint failing, never as the whole search dying.
    Result.failure(e)
}

private fun joinSubtitle(vararg parts: String?): String? =
    parts.filter { !it.isNullOrBlank() }.joinToString(" \u00B7 ").ifEmpty { null }

// ---------------------------------------------------------------------------
// Deezer (SPEC 3.2). Keyless. Search quotas 30/20/12/12, first page only
// because the app contract has no paging.
// ---------------------------------------------------------------------------

class DeezerProvider(private val http: HttpClient) {
    private suspend fun get(path: String, params: Map<String, String> = emptyMap()): JSONObject {
        val json = http.getJson(
            httpUrl("https://api.deezer.com$path", params), "Deezer", timeoutSec = 7,
        )
        json.obj("error")?.let { err ->
            throw ProviderException("other: Deezer API error: ${err.s("message") ?: "unknown"}")
        }
        return json
    }

    suspend fun search(query: String): List<SearchItem> = coroutineScope {
        // Every kind is isolated: one endpoint failing (quota, socket)
        // must not kill the whole provider when the others answered.
        // Tracks are awaited first, secondary kinds get a short grace
        // period so a slow album endpoint cannot hold tracks hostage.
        val tracks = async { catching { searchKind("/search/track", query, 30) } }
        val albums = async { catching { searchKind("/search/album", query, 20) } }
        val artists = async { catching { searchKind("/search/artist", query, 12) } }
        val playlists = async { catching { searchKind("/search/playlist", query, 12) } }
        val trackResult = tracks.await()
        val secondary = withTimeoutOrNull(3_000) {
            listOf(albums.await(), artists.await(), playlists.await())
        } ?: listOf(albums, artists, playlists).map {
            // Cancel stragglers, or coroutineScope waits for them anyway
            // and the grace period means nothing.
            if (it.isCompleted) it.await()
            else { it.cancel(); Result.success(emptyList()) }
        }
        val all = listOf(trackResult) + secondary
        val items = all.flatMap { it.getOrDefault(emptyList()) }
        if (items.isEmpty()) {
            all.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        }
        items
    }

    private suspend fun searchKind(path: String, query: String, limit: Int): List<SearchItem> {
        val data = get(path, mapOf("q" to query, "limit" to limit.toString()))
            .arr("data")?.objects().orEmpty()
        return when (path) {
            "/search/track" -> data.map { trackItem(it) }
            "/search/album" -> data.map { albumItem(it) }
            "/search/artist" -> data.map { artistItem(it) }
            else -> data.map { playlistItem(it) }
        }
    }

    private fun trackItem(json: JSONObject): SearchItem {
        val track = mapTrack(json, cover = json.obj("album")?.s("cover_medium"))
        return SearchItem("track", track.title, track.artistLine, Source.DEEZER, track = track)
    }

    private fun albumItem(json: JSONObject, forceArtist: String? = null): SearchItem {
        val id = json.l("id")?.toString() ?: json.s("id") ?: ""
        val artist = forceArtist ?: json.obj("artist")?.s("name")
        // Neutral subtitle parts only (owner, year, count). No English
        // words: the UI localizes labels and digits at render time.
        val subtitle = joinSubtitle(artist, json.yearOf("release_date"))
        val collection = CollectionInfo(
            id = "deezer:album:$id",
            title = json.s("title") ?: "",
            subtitle = subtitle,
            artworkUrl = json.s("cover_medium") ?: json.s("cover_big"),
            source = Source.DEEZER,
            sourceUrl = json.s("link") ?: "https://www.deezer.com/album/$id",
            kind = CollectionInfo.Kind.ALBUM,
        )
        return SearchItem("album", collection.title, subtitle, Source.DEEZER, collection = collection)
    }

    private fun artistItem(json: JSONObject): SearchItem {
        val id = json.l("id")?.toString() ?: json.s("id") ?: ""
        val nbAlbum = json.i("nb_album") ?: 0
        val nbFan = json.l("nb_fan") ?: 0L
        val subtitle = when {
            nbFan > 0 -> "fans:$nbFan"
            nbAlbum > 0 -> nbAlbum.toString()
            else -> null
        }
        val collection = CollectionInfo(
            id = "deezer:artist:$id",
            title = json.s("name") ?: "",
            subtitle = subtitle,
            artworkUrl = json.s("picture_medium") ?: json.s("picture_big"),
            source = Source.DEEZER,
            sourceUrl = json.s("link") ?: "https://www.deezer.com/artist/$id",
            kind = CollectionInfo.Kind.ARTIST,
            followers = nbFan.takeIf { it > 0 },
            albumCount = nbAlbum.takeIf { it > 0 },
            // A Deezer artist with fans and albums is a catalog artist,
            // not a same-name empty account.
            verified = nbFan >= 10_000 && nbAlbum > 0,
        )
        return SearchItem("artist", collection.title, subtitle, Source.DEEZER, collection = collection)
    }

    private fun playlistItem(json: JSONObject): SearchItem {
        val id = json.l("id")?.toString() ?: json.s("id") ?: ""
        val owner = json.obj("user")?.s("name")
        val nbTracks = json.i("nb_tracks")
        val subtitle = joinSubtitle(owner, nbTracks?.toString())
        val collection = CollectionInfo(
            id = "deezer:playlist:$id",
            title = json.s("title") ?: "",
            subtitle = subtitle,
            artworkUrl = json.s("picture_medium") ?: json.s("picture_big"),
            source = Source.DEEZER,
            sourceUrl = json.s("link") ?: "https://www.deezer.com/playlist/$id",
            kind = CollectionInfo.Kind.PLAYLIST,
        )
        return SearchItem("playlist", collection.title, subtitle, Source.DEEZER, collection = collection)
    }

    private fun mapTrack(
        json: JSONObject,
        albumName: String? = null,
        cover: String? = null,
        fallbackYear: String? = null,
        position: Int? = null,
    ): Track {
        val id = json.l("id")?.toString() ?: json.s("id") ?: ""
        val artist = json.obj("artist")?.s("name")
        return Track(
            id = "deezer:track:$id",
            title = json.s("title") ?: "",
            artists = listOf(artist ?: ""),
            album = json.obj("album")?.s("title") ?: albumName,
            durationSec = json.i("duration")?.takeIf { it > 0 },
            artworkUrl = cover ?: json.obj("album")?.s("cover_big"),
            source = Source.DEEZER,
            // No sourceUrl: the Deezer page is not a downloadable audio page,
            // downloads must go through YouTube search matching.
            sourceUrl = null,
            previewUrl = json.s("preview"),
            releaseDate = json.yearOf("release_date") ?: fallbackYear,
            trackNumber = json.i("track_position")?.takeIf { it > 0 } ?: position,
        )
    }

    suspend fun resolve(kind: String, id: String): CollectionInfo = when (kind) {
        "track" -> {
            val track = mapTrack(get("/track/$id"))
            CollectionInfo(
                id = track.id, title = track.title, subtitle = track.artistLine,
                artworkUrl = track.artworkUrl, source = Source.DEEZER,
                sourceUrl = "https://www.deezer.com/track/$id",
                tracks = listOf(track), kind = CollectionInfo.Kind.ALBUM,
            )
        }
        "album" -> {
            val json = get("/album/$id")
            val cover = json.s("cover_big") ?: json.s("cover_medium")
            val year = json.yearOf("release_date")
            val title = json.s("title") ?: ""
            val rows = json.obj("tracks")?.arr("data")?.objects().orEmpty()
            val tracks = rows.mapIndexed { idx, row ->
                mapTrack(row, albumName = title, cover = cover, fallbackYear = year, position = idx + 1)
            }
            CollectionInfo(
                id = "deezer:album:$id", title = title,
                subtitle = json.obj("artist")?.s("name"),
                artworkUrl = cover, source = Source.DEEZER,
                sourceUrl = "https://www.deezer.com/album/$id",
                tracks = tracks, kind = CollectionInfo.Kind.ALBUM,
            )
        }
        else -> { // playlist, following next pages
            val json = get("/playlist/$id")
            val cover = json.s("picture_big") ?: json.s("picture_medium")
            val title = json.s("title") ?: ""
            val rows = mutableListOf<JSONObject>()
            var page: JSONObject? = json.obj("tracks")
            var guard = 0
            val seenNext = HashSet<String>()
            while (page != null && guard < 10 && rows.size < 1000) {
                rows += page.arr("data")?.objects().orEmpty()
                val next = page.s("next") ?: break
                if (!seenNext.add(next)) break
                page = try {
                    val nextJson = http.getJson(httpUrl(next), "Deezer")
                    if (nextJson.obj("error") != null) null else nextJson
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                guard++
            }
            val tracks = rows.mapIndexed { idx, row ->
                mapTrack(row, cover = row.obj("album")?.s("cover_big") ?: cover, position = idx + 1)
            }
            CollectionInfo(
                id = "deezer:playlist:$id", title = title,
                subtitle = json.obj("creator")?.s("name"),
                artworkUrl = cover, source = Source.DEEZER,
                sourceUrl = "https://www.deezer.com/playlist/$id",
                tracks = tracks, kind = CollectionInfo.Kind.PLAYLIST,
            )
        }
    }

    /** Deezer top playlists as card metadata only; tracks load on open. */
    suspend fun topPlaylists(limit: Int = 24): List<CollectionInfo> =
        get("/chart/0/playlists", mapOf("limit" to limit.coerceIn(1, 50).toString()))
            .arr("data")?.objects().orEmpty()
            .mapNotNull { row ->
                val id = row.l("id") ?: return@mapNotNull null
                CollectionInfo(
                    id = "deezer:playlist:$id",
                    title = row.s("title") ?: return@mapNotNull null,
                    subtitle = row.obj("user")?.s("name"),
                    artworkUrl = row.s("picture_big") ?: row.s("picture_medium"),
                    source = Source.DEEZER,
                    sourceUrl = "https://www.deezer.com/playlist/$id",
                    kind = CollectionInfo.Kind.PLAYLIST,
                    trackCount = row.i("nb_tracks")?.takeIf { it > 0 },
                )
            }

    /** Global chart: trending tracks, albums and artists. */
    suspend fun chart(): List<SearchItem> = coroutineScope {
        val tracks = async {
            catching {
                get("/chart/0/tracks", mapOf("limit" to "25"))
                    .arr("data")?.objects().orEmpty().map { trackItem(it) }
            }.getOrDefault(emptyList())
        }
        val albums = async {
            catching {
                get("/chart/0/albums", mapOf("limit" to "15"))
                    .arr("data")?.objects().orEmpty().map { albumItem(it) }
            }.getOrDefault(emptyList())
        }
        val artists = async {
            catching {
                get("/chart/0/artists", mapOf("limit" to "12"))
                    .arr("data")?.objects().orEmpty().map { artistItem(it) }
            }.getOrDefault(emptyList())
        }
        tracks.await() + albums.await() + artists.await()
    }

    /** Artist radio tracks from Deezer: similar artists, endless-mix length. */
    suspend fun artistRadio(artistId: String, limit: Int = 50): List<Track> =
        catching {
            get("/artist/$artistId/radio", mapOf("limit" to limit.coerceIn(1, 60).toString()))
                .arr("data")?.objects().orEmpty()
                .mapIndexed { idx, row -> mapTrack(row, position = idx + 1) }
        }.getOrDefault(emptyList())

    suspend fun searchArtistId(name: String): String? {
        val q = name.trim()
        if (q.isEmpty()) return null
        return catching {
            get("/search/artist", mapOf("q" to q, "limit" to "1"))
                .arr("data")?.objects()?.firstOrNull()?.l("id")?.toString()
        }.getOrNull()
    }

    suspend fun trackArtistId(trackId: String): String? =
        catching { get("/track/$trackId").obj("artist")?.l("id")?.toString() }.getOrNull()

    suspend fun trackArtistRadio(trackId: String): List<Track> {
        val artistId = trackArtistId(trackId) ?: return emptyList()
        return artistRadio(artistId)
    }

    suspend fun artistRadioByName(name: String): List<Track> {
        val artistId = searchArtistId(name) ?: return emptyList()
        return artistRadio(artistId)
    }

    /** Songs and artists to seed a radio station, straight from Deezer search. */
    suspend fun radioSearch(query: String): RadioSearchResults = coroutineScope {
        val q = query.trim()
        if (q.isEmpty()) return@coroutineScope RadioSearchResults()
        val artists = async {
            catching {
                get("/search/artist", mapOf("q" to q, "limit" to "8"))
                    .arr("data")?.objects().orEmpty()
                    .mapNotNull { artistItem(it).collection }
                    .filter { it.title.isNotBlank() }
            }.getOrDefault(emptyList())
        }
        val tracks = async {
            catching {
                get("/search/track", mapOf("q" to q, "limit" to "24"))
                    .arr("data")?.objects().orEmpty()
                    .mapNotNull { trackItem(it).track }
                    .filter { it.title.isNotBlank() }
            }.getOrDefault(emptyList())
        }
        RadioSearchResults(artists = artists.await(), tracks = tracks.await())
    }

    suspend fun chartArtists(limit: Int = 16): List<CollectionInfo> =
        catching {
            get("/chart/0/artists", mapOf("limit" to limit.coerceIn(1, 30).toString()))
                .arr("data")?.objects().orEmpty()
                .mapNotNull { artistItem(it).collection }
        }.getOrDefault(emptyList())

    /** Tracks for a curated genre radio station, with a chart fallback. */
    suspend fun genreRadio(genreId: Int): List<Track> {
        val radioId = GENRE_RADIO_IDS[genreId]
        if (radioId != null) {
            val tracks = catching {
                get("/radio/$radioId/tracks", mapOf("limit" to "50"))
                    .arr("data")?.objects().orEmpty()
                    .mapIndexed { idx, row -> mapTrack(row, position = idx + 1) }
            }.getOrDefault(emptyList())
            if (tracks.isNotEmpty()) return tracks
        }
        return catching {
            get("/chart/$genreId/tracks", mapOf("limit" to "40"))
                .arr("data")?.objects().orEmpty()
                .mapIndexed { idx, row -> mapTrack(row, position = idx + 1) }
        }.getOrDefault(emptyList())
    }

    private companion object {
        /** Deezer radio mix ids selected for each curated genre station. */
        val GENRE_RADIO_IDS = mapOf(
            132 to 31061, // Pop
            116 to 30991, // Hip-Hop
            152 to 30931, // Rock
            113 to 30951, // Dance
            165 to 30881, // R&B
            85 to 30781,  // Indie / Alternative
            129 to 31031, // Jazz
            106 to 30621, // Electronic
            98 to 30661,  // Classical
            464 to 30901, // Metal
            169 to 30861, // Soul & Funk
            144 to 31091, // Reggae
            197 to 30941, // Latin
            84 to 36801,  // Country
            153 to 30921, // Blues
            466 to 42262, // Folk
        )
    }

    /** Profile, top tracks and discography in parallel. Albums are
     *  best effort: a discography failure never kills the artist page. */
    suspend fun artistPage(artistId: String): CollectionInfo = coroutineScope {
        val profile = async { get("/artist/$artistId") }
        val top = async { get("/artist/$artistId/top", mapOf("limit" to "25")) }
        val albums = async {
            catching {
                get("/artist/$artistId/albums", mapOf("limit" to "50"))
                    .arr("data")?.objects().orEmpty()
            }.getOrDefault(emptyList())
        }
        val related = async {
            catching {
                get("/artist/$artistId/related", mapOf("limit" to "12"))
                    .arr("data")?.objects().orEmpty()
            }.getOrDefault(emptyList())
        }
        val p = profile.await()
        val rows = top.await().arr("data")?.objects().orEmpty()
        val name = p.s("name") ?: ""
        val fans = p.l("nb_fan") ?: 0L
        CollectionInfo(
            id = "deezer:artist:$artistId",
            title = name,
            subtitle = if (fans > 0) "fans:$fans" else null,
            artworkUrl = p.s("picture_big") ?: p.s("picture_medium"),
            source = Source.DEEZER,
            sourceUrl = "https://www.deezer.com/artist/$artistId",
            tracks = rows.mapIndexed { idx, row -> mapTrack(row, position = idx + 1) },
            kind = CollectionInfo.Kind.ARTIST,
            albums = albums.await().mapNotNull { row ->
                catching { albumItem(row, forceArtist = name).collection }.getOrNull()
            },
            followers = fans.takeIf { it > 0 },
            albumCount = p.i("nb_album")?.takeIf { it > 0 },
            verified = fans >= 10_000,
            relatedArtists = related.await().mapNotNull { row ->
                catching { artistItem(row).collection }.getOrNull()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// iTunes / Apple Music (SPEC 3.3). Songs and albums only.
// ---------------------------------------------------------------------------

class ItunesProvider(private val http: HttpClient) {
    private fun artwork(json: JSONObject, size: Int): String? {
        val raw = json.s("artworkUrl100") ?: json.s("artworkUrl60") ?: return null
        return raw.replace("100x100", "${size}x$size").replace("60x60", "${size}x$size")
    }

    private suspend fun searchEntity(query: String, entity: String): List<JSONObject> {
        val json = http.getJson(
            httpUrl(
                "https://itunes.apple.com/search",
                mapOf("term" to query, "media" to "music", "entity" to entity, "limit" to "25"),
            ),
            "iTunes",
            timeoutSec = 5,
        )
        return json.arr("results")?.objects().orEmpty()
    }

    suspend fun search(query: String): List<SearchItem> = coroutineScope {
        // Songs isolated from albums, same rule as Deezer: one entity
        // failing must not kill the provider.
        val songs = async { catching { searchEntity(query, "song") } }
        val albums = async { catching { searchEntity(query, "album") } }
        val artists = async { catching { searchEntity(query, "musicArtist") } }
        val songResult = songs.await()
        val albumResult = withTimeoutOrNull(2_500) { albums.await() }
            ?: if (albums.isCompleted) albums.await()
            else { albums.cancel(); Result.success(emptyList()) }
        val artistResult = withTimeoutOrNull(1_500) { artists.await() }
            ?: if (artists.isCompleted) artists.await()
            else { artists.cancel(); Result.success(emptyList()) }
        if (songResult.isFailure && albumResult.getOrDefault(emptyList()).isEmpty()) {
            throw songResult.exceptionOrNull()!!
        }
        val songItems = songResult.getOrDefault(emptyList())
            .filter { it.s("trackViewUrl") != null }
            .map { json ->
                val track = mapTrack(json, artworkSize = 200)
                SearchItem("track", track.title, track.artistLine, Source.APPLE, track = track)
            }
        val albumItems = albumResult.getOrDefault(emptyList())
            .filter { it.s("collectionViewUrl") != null }
            .map { json ->
                val id = json.l("collectionId")?.toString() ?: ""
                val subtitle = joinSubtitle(json.s("artistName"), json.yearOf("releaseDate"))
                val collection = CollectionInfo(
                    id = "apple:album:$id",
                    title = json.s("collectionName") ?: "",
                    subtitle = subtitle,
                    artworkUrl = artwork(json, 200),
                    source = Source.APPLE,
                    sourceUrl = json.s("collectionViewUrl"),
                    kind = CollectionInfo.Kind.ALBUM,
                )
                SearchItem("album", collection.title, subtitle, Source.APPLE, collection = collection)
            }
        val artistItems = artistResult.getOrDefault(emptyList())
            .filter { it.l("artistId") != null }
            .map { json ->
                val id = json.l("artistId")?.toString() ?: ""
                val genre = json.s("primaryGenreName")
                val collection = CollectionInfo(
                    id = "apple:artist:$id",
                    title = json.s("artistName") ?: "",
                    subtitle = genre,
                    artworkUrl = null,
                    source = Source.APPLE,
                    sourceUrl = json.s("artistViewUrl"),
                    kind = CollectionInfo.Kind.ARTIST,
                    // Apple catalog presence is itself an official
                    // signal for disambiguation.
                    verified = true,
                )
                SearchItem("artist", collection.title, genre, Source.APPLE, collection = collection)
            }
        songItems + albumItems + artistItems
    }

    /** Apple artist page: albums from lookup, tracks from top songs. */
    suspend fun artistPage(artistId: String): CollectionInfo = coroutineScope {
        val albumsCall = async {
            catching {
                http.getJson(
                    httpUrl(
                        "https://itunes.apple.com/lookup",
                        mapOf("id" to artistId, "entity" to "album", "limit" to "50"),
                    ),
                    "iTunes",
                ).arr("results")?.objects().orEmpty()
            }.getOrDefault(emptyList())
        }
        val songsCall = async {
            catching {
                http.getJson(
                    httpUrl(
                        "https://itunes.apple.com/lookup",
                        mapOf("id" to artistId, "entity" to "song", "limit" to "25"),
                    ),
                    "iTunes",
                ).arr("results")?.objects().orEmpty()
            }.getOrDefault(emptyList())
        }
        val albumRows = albumsCall.await()
            .filter { it.s("collectionType") != null }
        val songRows = songsCall.await()
            .filter { it.s("wrapperType") == "track" }
        val artistRow = (albumRows + songRows).firstOrNull()
        val name = artistRow?.s("artistName") ?: ""
        val albums = albumRows.map { json ->
            val id = json.l("collectionId")?.toString() ?: ""
            CollectionInfo(
                id = "apple:album:$id",
                title = json.s("collectionName") ?: "",
                subtitle = joinSubtitle(name, json.yearOf("releaseDate")),
                artworkUrl = artwork(json, 400),
                source = Source.APPLE,
                sourceUrl = json.s("collectionViewUrl"),
                kind = CollectionInfo.Kind.ALBUM,
            )
        }
        CollectionInfo(
            id = "apple:artist:$artistId",
            title = name,
            subtitle = artistRow?.s("primaryGenreName"),
            artworkUrl = albums.firstOrNull()?.artworkUrl,
            source = Source.APPLE,
            sourceUrl = artistRow?.s("artistViewUrl"),
            tracks = songRows.map { mapTrack(it) },
            kind = CollectionInfo.Kind.ARTIST,
            albums = albums,
            albumCount = albums.size.takeIf { it > 0 },
            verified = true,
        )
    }

    private fun mapTrack(json: JSONObject, artworkSize: Int = 600): Track {
        val id = json.l("trackId")?.toString() ?: json.l("collectionId")?.toString() ?: ""
        return Track(
            id = "apple:track:$id",
            title = json.s("trackName") ?: "",
            artists = listOf(json.s("artistName") ?: ""),
            album = json.s("collectionName"),
            durationSec = json.l("trackTimeMillis")?.let { (it / 1000).toInt() }?.takeIf { it > 0 },
            artworkUrl = artwork(json, artworkSize),
            source = Source.APPLE,
            sourceUrl = null, // Apple page is not downloadable audio, see Deezer note.
            previewUrl = json.s("previewUrl"),
            releaseDate = json.yearOf("releaseDate"),
            trackNumber = json.i("trackNumber")?.takeIf { it > 0 },
        )
    }

    suspend fun resolve(kind: String, id: String, trackId: String?): CollectionInfo {
        if (kind == "song" || trackId != null) {
            val lookupId = trackId ?: id
            val json = http.getJson(
                httpUrl("https://itunes.apple.com/lookup", mapOf("id" to lookupId)), "iTunes",
            )
            val item = json.arr("results")?.objects().orEmpty()
                .firstOrNull { it.l("trackId") != null }
                ?: throw ProviderException("not_found: iTunes does not know that song")
            val track = mapTrack(item)
            return CollectionInfo(
                id = track.id, title = track.title, subtitle = track.artistLine,
                artworkUrl = track.artworkUrl, source = Source.APPLE,
                sourceUrl = item.s("trackViewUrl"),
                tracks = listOf(track), kind = CollectionInfo.Kind.ALBUM,
            )
        }
        val json = http.getJson(
            httpUrl(
                "https://itunes.apple.com/lookup",
                mapOf("id" to id, "entity" to "song", "limit" to "200"),
            ),
            "iTunes",
        )
        val results = json.arr("results")?.objects().orEmpty()
        val album = results.firstOrNull { it.s("collectionType") != null }
        val trackRows = results.filter { it.s("wrapperType") == "track" }
        if (trackRows.isEmpty()) {
            throw ProviderException("not_found: iTunes listed no tracks for that album")
        }
        val tracks = trackRows.map { mapTrack(it) }
        return CollectionInfo(
            id = "apple:album:$id",
            title = album?.s("collectionName") ?: tracks.first().album ?: "",
            subtitle = album?.s("artistName") ?: tracks.first().artistLine,
            artworkUrl = album?.let { artwork(it, 600) } ?: tracks.first().artworkUrl,
            source = Source.APPLE,
            sourceUrl = album?.s("collectionViewUrl"),
            tracks = tracks, kind = CollectionInfo.Kind.ALBUM,
        )
    }
}

// ---------------------------------------------------------------------------
// SoundCloud api-v2 with scraped client_id (SPEC 3.4). The id is cached in
// preferences with its scrape time. A 401/403 only triggers a re-scrape when
// the cached id is at least 300 seconds old, otherwise the address itself is
// being refused and re-scraping would just cost ten bundle downloads.
// ---------------------------------------------------------------------------

class SoundCloudProvider(context: Context, private val http: HttpClient) {
    private val prefs = context.applicationContext
        .getSharedPreferences("soundcloud", Context.MODE_PRIVATE)

    @Volatile
    private var cachedId: String? = prefs.getString(KEY_ID, null)

    @Volatile
    private var cachedAtMs: Long = prefs.getLong(KEY_AT, 0L)

    private suspend fun scrapeClientId(): String =
        withTimeoutOrNull(SCRAPE_DEADLINE_MS) { scrapeClientIdInner() }
            ?: throw ProviderException("network: SoundCloud client id scrape timed out")

    private suspend fun scrapeClientIdInner(): String {
        val home = try {
            http.get("https://soundcloud.com/", mapOf("User-Agent" to BROWSER_UA))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ProviderException("network: could not reach SoundCloud: ${e.message}", e)
        }
        if (!home.isSuccessful) {
            throw ProviderException("other: SoundCloud returned HTTP ${home.code}")
        }
        val bundles = Regex("""<script[^>]+src="(https://a-v2\.sndcdn\.com/assets/[^"]+\.js)"""")
            .findAll(home.body).map { it.groupValues[1] }.toList()
        val idRe = Regex("""client_id\s*:\s*"([a-zA-Z0-9]{32})"""")
        for (bundle in bundles.asReversed().take(MAX_BUNDLES)) {
            val js = try {
                http.get(bundle, mapOf("User-Agent" to BROWSER_UA))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            if (!js.isSuccessful) continue
            val match = idRe.find(js.body) ?: continue
            val id = match.groupValues[1]
            cachedId = id
            cachedAtMs = System.currentTimeMillis()
            prefs.edit().putString(KEY_ID, id).putLong(KEY_AT, cachedAtMs).apply()
            return id
        }
        throw ProviderException("other: could not extract a SoundCloud client id")
    }

    private suspend fun clientId(forceRefresh: Boolean = false): String {
        if (!forceRefresh) cachedId?.let { return it }
        return scrapeClientId()
    }

    private suspend fun apiGet(pathOrUrl: String, params: Map<String, String> = emptyMap()): JSONObject {
        var attempt = 0
        while (true) {
            val id = clientId(forceRefresh = attempt > 0)
            val base = if (pathOrUrl.startsWith("http")) pathOrUrl
            else "https://api-v2.soundcloud.com$pathOrUrl"
            val url = httpUrl(base, params + ("client_id" to id))
            val result = try {
                http.get(url, mapOf("User-Agent" to BROWSER_UA, "Accept" to "application/json"))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                throw ProviderException("network: could not reach SoundCloud: ${e.message}", e)
            }
            when {
                result.isSuccessful -> return try {
                    JSONObject(result.body)
                } catch (e: Exception) {
                    throw ProviderException("other: SoundCloud returned an unreadable response", e)
                }
                (result.code == 401 || result.code == 403) && attempt == 0 &&
                    System.currentTimeMillis() - cachedAtMs >= 300_000L -> attempt++
                else -> throw ProviderException("other: SoundCloud API returned HTTP ${result.code}")
            }
        }
    }

    private fun artwork(json: JSONObject, size: Int = 300): String? {
        val raw = json.s("artwork_url") ?: json.obj("user")?.s("avatar_url") ?: return null
        return raw.replace("-large.", "-t${size}x$size.")
    }

    private fun avatar(json: JSONObject): String? =
        json.s("avatar_url")?.replace("-large.", "-t300x300.")

    /** Null for SNIP/BLOCK (Go-only DRM) and stub rows (SPEC 3.4). */
    private fun mapTrack(
        json: JSONObject,
        albumName: String? = null,
        position: Int? = null,
        artworkSize: Int = 300,
    ): Track? {
        val policy = json.s("policy")
        if (policy == "SNIP" || policy == "BLOCK") return null
        val permalink = json.s("permalink_url") ?: return null
        if (json.s("title") == null) return null
        val id = json.l("id")?.toString() ?: json.s("id") ?: ""
        return Track(
            id = "soundcloud:track:$id",
            title = json.s("title") ?: "",
            artists = listOf(json.obj("user")?.s("username") ?: ""),
            album = albumName,
            durationSec = json.l("duration")?.let { (it / 1000).toInt() }?.takeIf { it > 0 },
            artworkUrl = artwork(json, artworkSize),
            source = Source.SOUNDCLOUD,
            sourceUrl = permalink,
            releaseDate = json.yearOf("created_at"),
            trackNumber = position,
        )
    }

    suspend fun search(query: String): List<SearchItem> = coroutineScope {
        suspend fun collection(path: String, limit: Int): List<JSONObject> =
            apiGet(path, mapOf("q" to query, "limit" to limit.toString(), "offset" to "0"))
                .arr("collection")?.objects().orEmpty()

        val tracks = async { catching { collection("/search/tracks", 30) } }
        val users = async { catching { collection("/search/users", 10) } }
        val albums = async { catching { collection("/search/albums", 10) } }
        val playlists = async {
            catching { collection("/search/playlists_without_albums", 10) }
        }

        val trackResult = tracks.await()
        val secondary = withTimeoutOrNull(4_000) {
            listOf(users.await(), albums.await(), playlists.await())
        } ?: listOf(users, albums, playlists).map {
            if (it.isCompleted) it.await()
            else { it.cancel(); Result.success(emptyList()) }
        }
        if (trackResult.isFailure &&
            secondary.all { it.getOrDefault(emptyList()).isEmpty() }
        ) {
            throw trackResult.exceptionOrNull()!!
        }
        val trackItems = trackResult.getOrDefault(emptyList()).mapNotNull { json ->
            val track = mapTrack(json) ?: return@mapNotNull null
            SearchItem("track", track.title, track.artistLine, Source.SOUNDCLOUD, track = track)
        }
        val artistItems = secondary[0].getOrDefault(emptyList()).mapNotNull { json ->
            val permalink = json.s("permalink_url") ?: return@mapNotNull null
            val followers = json.l("followers_count") ?: 0L
            val subtitle = if (followers > 0) followers.toString() else null
            val collectionInfo = CollectionInfo(
                id = "soundcloud:artist:${json.l("id") ?: ""}",
                title = json.s("username") ?: "",
                subtitle = subtitle,
                artworkUrl = avatar(json),
                source = Source.SOUNDCLOUD,
                sourceUrl = permalink,
                kind = CollectionInfo.Kind.ARTIST,
                followers = followers.takeIf { it > 0 },
                trackCount = json.i("track_count")?.takeIf { it > 0 },
                verified = json.optBoolean("verified", false),
            )
            SearchItem("artist", collectionInfo.title, subtitle, Source.SOUNDCLOUD, collection = collectionInfo)
        }
        fun setItems(rows: List<JSONObject>, kind: String): List<SearchItem> =
            rows.mapNotNull { json ->
                val permalink = json.s("permalink_url") ?: return@mapNotNull null
                val count = json.i("track_count")
                val subtitle = joinSubtitle(
                    json.obj("user")?.s("username"),
                    count?.toString(),
                )
                val collectionInfo = CollectionInfo(
                    id = "soundcloud:$kind:${json.l("id") ?: ""}",
                    title = json.s("title") ?: "",
                    subtitle = subtitle,
                    artworkUrl = artwork(json),
                    source = Source.SOUNDCLOUD,
                    sourceUrl = permalink,
                    kind = if (kind == "album") CollectionInfo.Kind.ALBUM
                    else CollectionInfo.Kind.PLAYLIST,
                )
                SearchItem(kind, collectionInfo.title, subtitle, Source.SOUNDCLOUD, collection = collectionInfo)
            }
        trackItems + artistItems +
            setItems(secondary[1].getOrDefault(emptyList()), "album") +
            setItems(secondary[2].getOrDefault(emptyList()), "playlist")
    }

    /**
     * Direct progressive stream via api-v2 transcodings, no yt-dlp.
     * Used while the yt-dlp engine is still unpacking so music starts
     * instead of buffering. Returns null when nothing matches.
     */
    suspend fun directStreamUrl(
        query: String,
        catalogTitle: String,
        catalogArtists: List<String>,
        durationSec: Int?,
        log: (String) -> Unit = {},
    ): String? {
        // Query variants: one phrasing missing the track on
        // SoundCloud does not mean it is not there. Merge and
        // dedupe by id, scoring still decides the pick.
        val artistText = catalogArtists.joinToString(" ")
        val variants = listOf(
            query,
            "$catalogTitle $artistText",
            catalogTitle,
            "$artistText $catalogTitle official audio",
        ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val seen = mutableSetOf<Long>()
        val rows = variants.flatMap { variant ->
            try {
                apiGet(
                    "/search/tracks",
                    mapOf("q" to variant, "limit" to "20", "offset" to "0"),
                ).arr("collection")?.objects().orEmpty()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                log("soundcloud search error=${e.javaClass.simpleName}: ${e.message?.take(100)}")
                emptyList()
            }
        }.filter { row ->
            val id = row.l("id")
            (id == null || seen.add(id)) &&
                row.s("policy") != "SNIP" && row.s("policy") != "BLOCK"
        }
        val pick = pickBestMatch(
            entries = rows,
            catalogTitle = catalogTitle,
            catalogArtists = catalogArtists,
            targetSec = durationSec,
            url = { it.s("permalink_url").orEmpty() },
            title = { it.s("title").orEmpty() },
            channel = { it.obj("user")?.s("username") },
            durationSec = { it.l("duration")?.let { d -> (d / 1000).toInt() } },
            viewCount = { it.l("playback_count") },
            log = { log("soundcloud $it") },
        ) ?: return null
        val transcodings = pick.obj("media")?.arr("transcodings")?.objects().orEmpty()
        val chosen = pickTranscoding(transcodings.map {
            Triple(
                it.s("url").orEmpty(),
                it.obj("format")?.s("protocol").orEmpty(),
                it.obj("format")?.s("mime_type").orEmpty(),
            )
        }) ?: return null
        return apiGet(chosen).s("url")?.takeIf { it.startsWith("http") }
    }

    /**
     * Direct progressive stream for a track that already lives on
     * SoundCloud, resolved from its permalink with no search and no
     * matching gamble. A SoundCloud native track must play from
     * SoundCloud first; sending it to YouTube search first is how a
     * playable track died on a bot wall it never needed to meet.
     */
    suspend fun directStreamForUrl(permalink: String): String? {
        val json = apiGet("/resolve", mapOf("url" to permalink))
        if (json.s("kind") != "track") return null
        if (json.s("policy") == "SNIP" || json.s("policy") == "BLOCK") {
            return null
        }
        val transcodings = json.obj("media")?.arr("transcodings")
            ?.objects().orEmpty()
        val chosen = pickTranscoding(transcodings.map {
            Triple(
                it.s("url").orEmpty(),
                it.obj("format")?.s("protocol").orEmpty(),
                it.obj("format")?.s("mime_type").orEmpty(),
            )
        }) ?: return null
        return apiGet(chosen).s("url")?.takeIf { it.startsWith("http") }
    }

    /** Hydrate playlist stub rows in batches of 50 ids (SPEC 3.4). */
    private suspend fun hydrate(rows: List<JSONObject>): List<JSONObject> {
        val stubIds = rows.filter { it.s("title") == null && it.s("permalink_url") == null }
            .mapNotNull { it.l("id") }
        if (stubIds.isEmpty()) return rows
        val byId = HashMap<Long, JSONObject>()
        // /tracks answers a bare JSON array, so this bypasses apiGet.
        run {
            for (chunk in stubIds.chunked(50)) {
                val id = clientId()
                val url = httpUrl(
                    "https://api-v2.soundcloud.com/tracks",
                    mapOf("ids" to chunk.joinToString(","), "client_id" to id),
                )
                val result = try {
                    http.get(url, mapOf("User-Agent" to BROWSER_UA))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    continue
                }
                if (!result.isSuccessful) continue
                val array = try {
                    org.json.JSONArray(result.body)
                } catch (e: Exception) {
                    continue
                }
                array.objects().forEach { item -> item.l("id")?.let { byId[it] = item } }
            }
        }
        return rows.map { row -> row.l("id")?.let { byId[it] } ?: row }
    }

    suspend fun resolve(url: String): CollectionInfo {
        val json = apiGet("/resolve", mapOf("url" to url))
        return when (json.s("kind")) {
            "track" -> {
                val track = mapTrack(json, artworkSize = 500)
                    ?: throw ProviderException("not_found: that SoundCloud track can not be downloaded")
                CollectionInfo(
                    id = track.id, title = track.title, subtitle = track.artistLine,
                    artworkUrl = track.artworkUrl, source = Source.SOUNDCLOUD,
                    sourceUrl = track.sourceUrl, tracks = listOf(track),
                    kind = CollectionInfo.Kind.ALBUM,
                )
            }
            "playlist" -> {
                val name = json.s("title") ?: ""
                val rows = hydrate(json.arr("tracks")?.objects().orEmpty())
                val tracks = rows.mapIndexedNotNull { idx, row ->
                    mapTrack(row, albumName = name, position = idx + 1, artworkSize = 500)
                }
                if (tracks.isEmpty()) {
                    throw ProviderException("not_found: that playlist appears to be empty or private")
                }
                val isAlbum = json.optBoolean("is_album", false)
                CollectionInfo(
                    id = "soundcloud:${if (isAlbum) "album" else "playlist"}:${json.l("id") ?: ""}",
                    title = name,
                    subtitle = json.obj("user")?.s("username"),
                    artworkUrl = artwork(json, 500) ?: tracks.first().artworkUrl,
                    source = Source.SOUNDCLOUD,
                    sourceUrl = json.s("permalink_url") ?: url,
                    tracks = tracks,
                    kind = if (isAlbum) CollectionInfo.Kind.ALBUM else CollectionInfo.Kind.PLAYLIST,
                )
            }
            "user" -> {
                val name = json.s("username") ?: ""
                val userId = json.l("id") ?: throw ProviderException(
                    "other: unsupported SoundCloud page (user)",
                )
                val rows = paginate("/users/$userId/tracks")
                val tracks = rows.mapIndexedNotNull { idx, row ->
                    mapTrack(row, albumName = name, position = idx + 1, artworkSize = 500)
                }
                if (tracks.isEmpty()) {
                    throw ProviderException("not_found: that artist has no public tracks")
                }
                CollectionInfo(
                    id = "soundcloud:artist:$userId",
                    title = name, subtitle = name,
                    artworkUrl = avatar(json) ?: tracks.first().artworkUrl,
                    source = Source.SOUNDCLOUD,
                    sourceUrl = json.s("permalink_url") ?: url,
                    tracks = tracks, kind = CollectionInfo.Kind.PLAYLIST,
                )
            }
            else -> throw ProviderException(
                "other: unsupported SoundCloud page (${json.s("kind") ?: "unknown"})",
            )
        }
    }

    private suspend fun paginate(path: String, cap: Int = 1000): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        var next: String? = null
        var first = true
        val seenPages = HashSet<String>()
        while ((first || next != null) && out.size < cap) {
            if (!first && !seenPages.add(next!!)) break
            val page = if (first) {
                apiGet(path, mapOf("limit" to "200", "linked_partitioning" to "1"))
            } else {
                apiGet(next!!)
            }
            first = false
            val collection = page.arr("collection")?.objects().orEmpty()
            if (collection.isEmpty()) break
            out += collection
            next = page.s("next_href")
        }
        return out.take(cap)
    }

    private companion object {
        const val KEY_ID = "client_id"
        const val KEY_AT = "client_id_at"
        const val SCRAPE_DEADLINE_MS = 30_000L
        const val MAX_BUNDLES = 8
    }
}

// ---------------------------------------------------------------------------
// Spotify embed page plus pathfinder paging (SPEC 3.1). Resolve only, no
// search. Pathfinder failure is always silent: worst case a playlist stays
// at the 100 rows the embed rendered.
// ---------------------------------------------------------------------------

class SpotifyProvider(private val http: HttpClient) {
    private suspend fun embedEntity(kind: String, id: String, timeoutSec: Long = 15): JSONObject {
        val result = try {
            http.get(
                "https://open.spotify.com/embed/$kind/$id",
                mapOf("User-Agent" to BROWSER_UA),
                timeoutSec = timeoutSec,
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw ProviderException("network: could not reach Spotify: ${e.message}", e)
        }
        when {
            result.code == 404 -> throw ProviderException(
                "not_found: Spotify says that $kind does not exist (or it is private)",
            )
            !result.isSuccessful -> throw ProviderException(
                "other: Spotify embed page returned HTTP ${result.code}",
            )
        }
        val match = Regex(
            """<script id="__NEXT_DATA__" type="application/json"[^>]*>(.+?)</script>""",
            RegexOption.DOT_MATCHES_ALL,
        ).find(result.body)
            ?: throw ProviderException("other: Spotify embed layout changed, no data found")
        return try {
            JSONObject(match.groupValues[1])
                .obj("props")?.obj("pageProps")?.obj("state")?.obj("data")?.obj("entity")
        } catch (e: Exception) {
            null
        } ?: throw ProviderException("other: Spotify embed layout changed, no entity found")
    }

    /**
     * Card metadata from the public embed page, without expanding the
     * track list or pathfinder pages. Used by Explore playlists.
     */
    suspend fun playlistSummary(id: String): CollectionInfo {
        val entity = embedEntity("playlist", id, timeoutSec = 8)
        val name = entity.s("name") ?: entity.s("title") ?: ""
        if (name.isBlank()) {
            throw ProviderException("other: Spotify embed listed no playlist name")
        }
        return CollectionInfo(
            id = "spotify:playlist:$id",
            title = name,
            subtitle = entity.s("subtitle"),
            artworkUrl = coverFrom(entity),
            source = Source.SPOTIFY,
            sourceUrl = "https://open.spotify.com/playlist/$id",
            kind = CollectionInfo.Kind.PLAYLIST,
            trackCount = entity.arr("trackList")?.length()?.takeIf { it > 0 },
        )
    }

    suspend fun resolve(kind: String, id: String): CollectionInfo {
        val entity = embedEntity(kind, id)

        val name = entity.s("name") ?: entity.s("title") ?: ""
        val cover = coverFrom(entity)
        val year = entity.obj("releaseDate")?.yearOf("isoString")
        val pageUrl = "https://open.spotify.com/$kind/$id"

        if (kind == "track") {
            val artists = entity.arr("artists")?.objects().orEmpty()
                .mapNotNull { it.s("name") }.ifEmpty { listOf("") }
            val track = Track(
                id = "spotify:track:$id",
                title = name,
                artists = artists,
                album = entity.obj("albumOfTrack")?.s("name"),
                durationSec = entity.l("duration")?.let { (it / 1000).toInt() }?.takeIf { it > 0 },
                artworkUrl = cover,
                source = Source.SPOTIFY,
                sourceUrl = null, // Spotify page is not downloadable audio.
                releaseDate = year,
                trackNumber = 1,
            )
            return CollectionInfo(
                id = track.id, title = name, subtitle = track.artistLine,
                artworkUrl = cover, source = Source.SPOTIFY, sourceUrl = pageUrl,
                tracks = listOf(track), kind = CollectionInfo.Kind.ALBUM,
            )
        }

        val rows = entity.arr("trackList")?.objects().orEmpty()
        if (rows.isEmpty()) {
            throw ProviderException("not_found: the $kind embed page listed no tracks")
        }
        val owner = entity.s("subtitle")
        val tracks = rows.mapIndexed { idx, row ->
            val rowId = row.s("uri")?.substringAfterLast(':')?.ifEmpty { null } ?: "pos${idx + 1}"
            val artists = row.s("subtitle")?.split(',')?.map { it.trim() }
                ?.filter { it.isNotEmpty() }.orEmpty()
            Track(
                id = "spotify:track:$rowId",
                title = row.s("title") ?: "",
                artists = artists.ifEmpty {
                    if (kind == "album" && owner != null) listOf(owner) else listOf("")
                },
                album = if (kind == "album") name else null,
                durationSec = row.l("duration")?.let { (it / 1000).toInt() }?.takeIf { it > 0 },
                artworkUrl = cover,
                source = Source.SPOTIFY,
                sourceUrl = null,
                releaseDate = if (kind == "album") year else null,
                trackNumber = idx + 1,
            )
        }.toMutableList()

        if (kind == "playlist" && tracks.size >= 100) {
            try {
                extendPlaylist(id, tracks)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Silent by design: the embed rows already rendered.
            }
        }

        return CollectionInfo(
            id = "spotify:$kind:$id",
            title = name,
            subtitle = owner,
            artworkUrl = cover,
            source = Source.SPOTIFY,
            sourceUrl = pageUrl,
            tracks = tracks,
            kind = if (kind == "album") CollectionInfo.Kind.ALBUM
            else CollectionInfo.Kind.PLAYLIST,
        )
    }

    private fun coverFrom(entity: JSONObject): String? {
        val sources = entity.obj("coverArt")?.arr("sources")?.objects().orEmpty()
        pickCover(sources, "width")?.let { return it }
        val images = entity.obj("visualIdentity")?.arr("image")?.objects().orEmpty()
        return pickCover(images, "maxWidth")
    }

    /** Largest cover up to 640px, else the smallest available. */
    private fun pickCover(sources: List<JSONObject>, widthKey: String): String? {
        val withUrl = sources.mapNotNull { s -> s.s("url")?.let { (s.i(widthKey) ?: 0) to it } }
        if (withUrl.isEmpty()) return null
        val sorted = withUrl.sortedBy { it.first }
        return (sorted.lastOrNull { it.first <= 640 } ?: sorted.first()).second
    }

    private suspend fun anonymousToken(): String? {
        for (url in listOf(
            "https://open.spotify.com/embed/api/token",
            "https://open.spotify.com/get_access_token?reason=transport&productType=web_player",
        )) {
            val result = try {
                http.get(url, mapOf("User-Agent" to BROWSER_UA, "Accept" to "application/json"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            if (!result.isSuccessful) continue
            val token = try {
                JSONObject(result.body).s("accessToken")
            } catch (e: Exception) {
                null
            }
            if (token != null) return token
        }
        return null
    }

    private suspend fun extendPlaylist(playlistId: String, tracks: MutableList<Track>) {
        val token = anonymousToken() ?: return
        var offset = tracks.size
        while (tracks.size < MAX_PLAYLIST_TRACKS) {
            val variables = JSONObject()
                .put("uri", "spotify:playlist:$playlistId")
                .put("offset", offset)
                .put("limit", 100)
                .put("enableWatchFeedEntrypoint", false)
                .put("includeEpisodeContentRatingsV2", false)
                .toString()
            val extensions = JSONObject()
                .put(
                    "persistedQuery",
                    JSONObject().put("version", 1).put("sha256Hash", PATHFINDER_HASH),
                )
                .toString()
            val url = httpUrl(
                "https://api-partner.spotify.com/pathfinder/v1/query",
                mapOf(
                    "operationName" to "fetchPlaylistContents",
                    "variables" to variables,
                    "extensions" to extensions,
                ),
            )
            val result = http.get(
                url,
                mapOf(
                    "User-Agent" to BROWSER_UA,
                    "Authorization" to "Bearer $token",
                    "Accept" to "application/json",
                ),
            )
            if (!result.isSuccessful) return
            val json = try {
                JSONObject(result.body)
            } catch (e: Exception) {
                return
            }
            if (json.arr("errors") != null) return // stale persisted-query hash
            val content = json.obj("data")?.obj("playlistV2")?.obj("content") ?: return
            val items = content.arr("items")?.objects().orEmpty()
            if (items.isEmpty()) return
            var added = 0
            for (item in items) {
                val wrapper = item.obj("itemV2") ?: continue
                if (wrapper.s("__typename") != "TrackResponseWrapper") continue
                val data = wrapper.obj("data") ?: continue
                val position = tracks.size + 1
                val rowId = data.s("uri")?.substringAfterLast(':')?.ifEmpty { null }
                    ?: "pos$position"
                val artists = data.obj("artists")?.arr("items")?.objects().orEmpty()
                    .mapNotNull { it.obj("profile")?.s("name") }
                    .ifEmpty { listOf("") }
                val album = data.obj("albumOfTrack")
                val coverSources = album?.obj("coverArt")?.arr("sources")?.objects().orEmpty()
                tracks.add(
                    Track(
                        id = "spotify:track:$rowId",
                        title = data.s("name") ?: "",
                        artists = artists,
                        album = album?.s("name"),
                        durationSec = data.obj("trackDuration")?.l("totalMilliseconds")
                            ?.let { (it / 1000).toInt() }?.takeIf { it > 0 },
                        artworkUrl = pickCover(coverSources, "width"),
                        source = Source.SPOTIFY,
                        sourceUrl = null,
                        releaseDate = album?.obj("date")?.yearOf("isoString"),
                        trackNumber = position,
                    ),
                )
                added++
            }
            val total = content.i("totalCount") ?: 0
            offset += items.size
            if (added == 0 || offset >= total) return
        }
    }

    private companion object {
        // Persisted query id from the Spotify web player bundle. Rotates on
        // bundle releases; a stale hash fails silently and the playlist
        // stays at the embed rows.
        const val MAX_PLAYLIST_TRACKS = 1000
        const val PATHFINDER_HASH =
            "86dde7b9d9356e2369414647cf6950cfed96e778e129cfdfc99aea6c1613b3b0"
    }
}

/** Progressive MP3 first: ExoPlayer opens it directly. Plain HLS is
 *  playable through media3-exoplayer-hls. cbc/ctr-encrypted HLS is
 *  SoundCloud's DRM tier; those URLs fail in the player, so skip them.
 *  Pure for unit tests. */
fun pickTranscoding(
    options: List<Triple<String, String, String>>,
): String? {
    val usable = options.filter {
        it.first.startsWith("http") &&
            !it.second.contains("encrypted") &&
            !it.second.contains("cbc") && !it.second.contains("ctr")
    }
    return (usable.firstOrNull { it.second == "progressive" }
        ?: usable.firstOrNull { it.third.contains("mpeg") }
        ?: usable.firstOrNull { it.second == "hls" })?.first
}
