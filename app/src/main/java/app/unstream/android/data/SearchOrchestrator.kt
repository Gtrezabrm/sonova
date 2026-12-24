package app.unstream.android.data

import app.unstream.android.core.SearchResults
import app.unstream.android.core.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One search provider with its own hard timeout. */
class SearchProviderSpec(
    val source: Source,
    val timeoutMs: Long,
    val search: suspend () -> List<SearchItem>,
)

/**
 * Isolated search fan-out. Every provider runs under a supervisor with
 * its own timeout, so a hanging or failing provider can never cancel,
 * delay, or erase another provider's results. Partial results are
 * emitted as each provider completes, fastest first, instead of
 * waiting for a fixed pair: on a real phone Deezer answered in under
 * a second while Apple hung for ten, and the old pair-await held the
 * Deezer results hostage until Apple failed, then slower providers
 * held them again.
 *
 * Throws ProviderException with exact per-provider errors only when
 * zero items arrived and at least one provider failed. Zero items with
 * every provider answering empty is a true no-match and returns empty.
 */
suspend fun runSearchProviders(
    query: String,
    providers: List<SearchProviderSpec>,
    onPartial: (SearchResults) -> Unit = {},
    onReport: (String) -> Unit = {},
): SearchResults = supervisorScope {
    // Channel fan-in, deliberately not select/onAwait: every provider
    // outcome is delivered exactly once, fastest first, and no
    // completed outcome can be dropped by bookkeeping. A provider
    // that throws anything, including Errors, arrives as a failure
    // value, never as a cancellation of its siblings.
    val startedAt = System.currentTimeMillis()
    val channel = Channel<Triple<SearchProviderSpec, Result<List<SearchItem>>, Long>>(
        Channel.UNLIMITED,
    )
    providers.forEach { spec ->
        launch(Dispatchers.Default) {
            val t0 = System.currentTimeMillis()
            val outcome = runIsolated(spec)
            channel.trySend(Triple(spec, outcome, System.currentTimeMillis() - t0))
        }
    }
    val completed = LinkedHashMap<Source, Result<List<SearchItem>>>()
    val reportLines = mutableListOf<String>()
    repeat(providers.size) {
        val (spec, outcome, ms) = channel.receive()
        completed[spec.source] = outcome
        reportLines += outcome.fold(
            onSuccess = { "${spec.source.name} OK ${it.size} items ${ms}ms" },
            onFailure = {
                "${spec.source.name} FAIL ${ms}ms\n" + stackSummary(it)
            },
        )
        if (completed.size < providers.size &&
            completed.values.any { it.getOrDefault(emptyList()).isNotEmpty() }
        ) {
            val partial = mergeSearchOutcomes(
                providers = providers,
                completed = completed,
                query = query,
                isPartial = true,
            )
            if (partial.tracks.isNotEmpty() || partial.albums.isNotEmpty() ||
                partial.artists.isNotEmpty() || partial.playlists.isNotEmpty()
            ) {
                runCatching { onPartial(partial) }
            }
        }
    }
    channel.close()
    val totalMs = System.currentTimeMillis() - startedAt
    runCatching {
        onReport(
            "Search \"$query\" total ${totalMs}ms\n" +
                reportLines.joinToString("\n"),
        )
    }

    val totalItems = completed.values.sumOf { it.getOrDefault(emptyList()).size }
    val failures = completed.filterValues { it.isFailure }
    if (totalItems == 0) {
        if (failures.isNotEmpty()) {
            val detail = providers.mapNotNull { spec ->
                failures[spec.source]?.exceptionOrNull()?.let { error ->
                    "${spec.source.name.lowercase()}: ${describeSearchError(error)}"
                }
            }.joinToString("; ")
            throw ProviderException("network: search failed: $detail")
        }
        return@supervisorScope SearchResults()
    }
    mergeSearchOutcomes(providers, completed, query, isPartial = false)
}

private suspend fun runIsolated(
    spec: SearchProviderSpec,
): Result<List<SearchItem>> = try {
    val items = withTimeoutOrNull(spec.timeoutMs) { spec.search() }
        ?: throw ProviderException(
            "network: ${spec.source.name.lowercase()} timed out after ${spec.timeoutMs / 1000}s",
        )
    Result.success(items)
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    // Errors included: UnsatisfiedLinkError or NoClassDefFoundError
    // from the yt-dlp bundle must fail one provider, not the search.
    Result.failure(e)
}

fun describeSearchError(error: Throwable): String {
    val cause = generateSequence(error) { it.cause }.last()
    val message = cause.message?.lineSequence()?.firstOrNull()?.take(160)
    return if (message.isNullOrBlank()) cause.javaClass.simpleName
    else "${cause.javaClass.simpleName}: $message"
}

/**
 * Merge completed provider outcomes in provider order, because dedupe
 * keeps the first copy and catalog metadata should beat user uploads.
 * Providers still running are simply absent from a partial merge.
 */
suspend fun mergeSearchOutcomes(
    providers: List<SearchProviderSpec>,
    completed: Map<Source, Result<List<SearchItem>>>,
    query: String,
    isPartial: Boolean,
): SearchResults = withContext(Dispatchers.Default) {
    val ordered = providers.mapNotNull { spec ->
        completed[spec.source]?.let { spec.source to it }
    }
    val failedSources = ordered.mapNotNull { (source, outcome) ->
        if (outcome.isFailure) source else null
    }
    val providerErrors = ordered.mapNotNull { (source, outcome) ->
        outcome.exceptionOrNull()?.let { source to describeSearchError(it) }
    }.toMap()
    // Drop rows with a blank provider id and exact id repeats: they
    // crash lazy lists with duplicate keys and can never resolve to
    // anything playable.
    val seenIds = HashSet<String>()
    val merged = ordered.flatMap { it.second.getOrDefault(emptyList()) }
        .filter { item ->
            val id = item.track?.id ?: item.collection?.id ?: return@filter false
            val rawId = id.substringAfterLast(':')
            rawId.isNotBlank() && seenIds.add(item.kind + ":" + id)
        }
    val ranked = dedupeAndRank(
        items = merged,
        query = query,
        kind = { it.kind },
        name = { it.name },
        subtitle = { it.subtitle },
        source = { it.sourceKey },
    )
    // Artist disambiguation: cross-provider agreement first, then
    // score every artist and sink or drop empty same-name accounts
    // when a real artist is present.
    val rawArtists = ranked.filter { it.kind == "artist" }
        .mapNotNull { it.collection }
    val nameSources = rawArtists.groupBy { squash(it.title) }
        .mapValues { (_, list) -> list.map { it.source }.distinct().size }
    val scoredArtists = rawArtists.map { artist ->
        artist to artistScore(
            query = query,
            name = artist.title,
            followers = artist.followers,
            albumCount = artist.albumCount,
            trackCount = artist.trackCount,
            verified = artist.verified,
            hasArtwork = !artist.artworkUrl.isNullOrBlank(),
            source = artist.source.name.lowercase(),
            crossProviderCount = nameSources[squash(artist.title)] ?: 1,
        )
    }.sortedByDescending { it.second }
    val hasStrongArtist = scoredArtists.any { it.second >= 120.0 }
    val artists = scoredArtists
        .filter { (artist, _) ->
            !hasStrongArtist || !isJunkArtist(
                artist.followers, artist.albumCount, artist.trackCount,
                artist.verified, !artist.artworkUrl.isNullOrBlank(),
            )
        }
        .map { it.first }
    SearchResults(
        tracks = ranked.filter { it.kind == "track" }.mapNotNull { it.track },
        albums = ranked.filter { it.kind == "album" }.mapNotNull { it.collection },
        artists = artists,
        playlists = ranked.filter { it.kind == "playlist" }.mapNotNull { it.collection },
        failedSources = failedSources,
        providerErrors = providerErrors,
        isPartial = isPartial,
    )
}
