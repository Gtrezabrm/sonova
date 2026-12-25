package app.unstream.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.unstream.android.core.Source

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    actions: UiActions,
    currentTrackId: String?,
    isPlaying: Boolean,
    sharedInput: String?,
    onSharedConsumed: () -> Unit,
    onOpenRecognition: () -> Unit = {},
    onOpenRadio: () -> Unit = {},
    recognitionSearch: String? = null,
    onRecognitionSearchConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val chart by viewModel.chart.collectAsStateWithLifecycle()
    val homeContext = androidx.compose.ui.platform.LocalContext.current
    val homeStats = androidx.compose.runtime.remember(homeContext) {
        app.unstream.android.data.AppGraph.stats(homeContext)
    }
    val statsMap by homeStats.stats.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var sourceFilter by rememberSaveable { mutableStateOf<Source?>(null) }
    var category by rememberSaveable { mutableStateOf(SearchCategory.ALL) }
    val clipboard = LocalClipboardManager.current
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun submitSearch(input: String) {
        category = SearchCategory.ALL
        viewModel.submit(input)
    }

    LaunchedEffect(sharedInput) {
        val input = sharedInput?.trim().orEmpty()
        if (input.isNotEmpty()) {
            query = input
            submitSearch(input)
            onSharedConsumed()
        }
    }

    // A recognized song moves here: prefill and search it, or with an
    // empty query just open the keyboard so the user can type a name.
    LaunchedEffect(recognitionSearch) {
        val input = recognitionSearch ?: return@LaunchedEffect
        onRecognitionSearchConsumed()
        if (input.isBlank()) {
            runCatching { searchFocus.requestFocus() }
            keyboard?.show()
        } else {
            query = input
            submitSearch(input)
        }
    }

    val showHero = state is SearchUiState.Idle || state is SearchUiState.Failed

    LazyColumn(state = viewModel.listState, modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "hero") {
            Column(
                Modifier.fillMaxWidth().background(headerBrush())
                    .padding(horizontal = 20.dp).padding(top = 26.dp, bottom = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SonovaLogo(48.dp)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.appName, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "LOOMDEV by Mehdi Rajabi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showHero) {
                    // Full hero on first run, compact once there is history.
                    val firstRun = recent.isEmpty()
                    Spacer(Modifier.height(if (firstRun) 20.dp else 14.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        ),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(6.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                s.heroKicker,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        s.heroTitle,
                        style = if (firstRun) MaterialTheme.typography.displayMedium
                        else MaterialTheme.typography.headlineLarge,
                    )
                    if (firstRun) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            s.heroBlurb, style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                SearchField(
                    value = query,
                    onValueChange = { query = it },
                    isLink = viewModel.isLink(query),
                    onSubmit = { submitSearch(query) },
                    onPaste = {
                        val pasted = clipboard.getText()?.text?.trim().orEmpty()
                        if (pasted.isNotEmpty()) {
                            query = pasted
                            if (viewModel.isLink(pasted)) {
                                actions.toast(s.linkDetected)
                                submitSearch(pasted)
                            }
                        }
                    },
                    onClear = { query = ""; viewModel.resetToIdle() },
                    focusRequester = searchFocus,
                )
                if (showHero) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DiscoverActionCard(
                            icon = Icons.Filled.Mic,
                            title = s.recognize,
                            subtitle = s.recognizeSubtitle,
                            colors = listOf(Color(0xFF6D4AC8), Color(0xFFE85D9E)),
                            onClick = onOpenRecognition,
                            modifier = Modifier.weight(1f),
                        )
                        DiscoverActionCard(
                            icon = Icons.Filled.Radio,
                            title = s.radio,
                            subtitle = s.radioSubtitle,
                            colors = listOf(Color(0xFF0B7A6E), Color(0xFF2FC4B2)),
                            onClick = onOpenRadio,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(Source.SPOTIFY, Source.YOUTUBE, Source.SOUNDCLOUD, Source.DEEZER, Source.APPLE)
                            .forEach { source ->
                                ServiceChip(source, selected = sourceFilter == source) {
                                    sourceFilter = if (sourceFilter == source) null else source
                                }
                            }
                    }
                }
            }
        }

        when (val current = state) {
            is SearchUiState.Idle -> {
                if (recent.isNotEmpty()) {
                    item(key = "recent") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.History, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                s.recentSearches, style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                s.clearRecent, style = MaterialTheme.typography.labelMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        val saved = recent
                                        viewModel.clearRecent()
                                        actions.toastWithUndo(s.clearRecent) {
                                            viewModel.restoreRecent(saved)
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(recent, key = { it }) { entry ->
                                RecentChip(entry, viewModel.isLink(entry)) {
                                    query = entry
                                    submitSearch(entry)
                                }
                            }
                        }
                    }
                }

                // Smart home sections. Daily mix is built from local
                // taste, deterministic per day so it feels curated,
                // not random on every open.
                val taste = (homeStats.mostPlayed + homeStats.recentlyPlayed +
                    homeStats.favorites).distinctBy { it.id }
                if (taste.size >= 4) {
                    val daySeed = java.time.LocalDate.now().toEpochDay()
                    val mix = taste.shuffled(kotlin.random.Random(daySeed)).take(20)
                    item(key = "dailyMixHeader") {
                        SectionHeader(s.dailyMix, count = mix.size)
                    }
                    item(key = "dailyMixPlay") {
                        PrimaryActionButton(
                            s.playAll, Icons.Filled.PlayArrow,
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) { actions.play(mix, 0) }
                    }
                    itemsIndexed(
                        mix.take(6),
                        key = { index, track -> "mix-$index-" + track.id },
                    ) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying,
                            onClick = { actions.play(mix, index) },
                            onLongClick = { actions.trackMenu(track) },
                            onDownload = { actions.download(listOf(track)) },
                        )
                    }
                }
                val chartResults = chart
                if (chartResults != null && chartResults.tracks.isNotEmpty()) {
                    item(key = "trendingHeader") {
                        SectionHeader(s.trendingNow, count = chartResults.tracks.size)
                    }
                    itemsIndexed(
                        chartResults.tracks.take(10),
                        key = { index, track -> "trend-$index-" + track.id },
                    ) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isPlaying = isPlaying,
                            onClick = { actions.play(chartResults.tracks, index) },
                            onLongClick = { actions.trackMenu(track) },
                            onDownload = { actions.download(listOf(track)) },
                        )
                    }
                    if (chartResults.albums.isNotEmpty()) {
                        item(key = "newReleasesHeader") {
                            SectionHeader(s.newReleases, count = chartResults.albums.size)
                        }
                        item(key = "newReleasesRow") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(
                                    chartResults.albums,
                                    key = { index, it -> "nr-$index-" + it.id },
                                ) { _, album ->
                                    CollectionCard(album) { actions.openCollection(album) }
                                }
                            }
                        }
                    }
                    if (chartResults.artists.isNotEmpty()) {
                        item(key = "chartArtistsHeader") {
                            SectionHeader(s.artists, count = chartResults.artists.size)
                        }
                        item(key = "chartArtistsRow") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(
                                    chartResults.artists,
                                    key = { index, it -> "ca-$index-" + it.id },
                                ) { _, artist ->
                                    CollectionCard(artist, round = true) {
                                        actions.openCollection(artist)
                                    }
                                }
                            }
                        }
                    }
                }

            }

            is SearchUiState.Loading -> {
                item(key = "loading") {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Stage text with elapsed seconds: a link
                        // resolve shows what it is doing instead of
                        // one frozen line.
                        var elapsedSec by remember(current) { mutableIntStateOf(0) }
                        LaunchedEffect(current) {
                            while (true) {
                                kotlinx.coroutines.delay(1000)
                                elapsedSec += 1
                            }
                        }
                        val stageText = when {
                            !current.openingLink -> s.searching
                            elapsedSec < 2 -> s.opening
                            elapsedSec < 5 -> "Finding the song… " + s.n(elapsedSec) + "s"
                            else -> "Trying other sources… " + s.n(elapsedSec) + "s"
                        }
                        Text(
                            stageText,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            s.cancelSearch, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.cancelSearch() }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    Spacer(Modifier.height(12.dp))
                    SkeletonRows(count = 6)
                }
            }

            is SearchUiState.Failed -> {
                item(key = "failed") {
                    if (current.unsupportedLink) {
                        EmptyState(
                            Icons.Filled.Link, s.somethingWrong, s.unsupportedLink,
                            actionLabel = s.tryAgain,
                            onAction = { viewModel.resetToIdle() },
                        )
                    } else {
                        Column {
                            if (!current.detail.isNullOrBlank()) {
                                // Exact per-provider errors first, so they
                                // are visible without scrolling past the
                                // mini player.
                                Text(
                                    current.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(horizontal = 28.dp, vertical = 8.dp),
                                )
                            }
                            ErrorState(
                                message = s.somethingWrong, hint = s.offlineHint,
                                onRetry = { viewModel.submit(current.input) },
                            )
                        }
                    }
                }
            }

            is SearchUiState.Results -> {
                val all = current.results
                val results = if (sourceFilter == null) all else all.copy(
                    tracks = all.tracks.filter { it.source == sourceFilter },
                    albums = all.albums.filter { it.source == sourceFilter },
                    artists = all.artists.filter { it.source == sourceFilter },
                    playlists = all.playlists.filter { it.source == sourceFilter },
                )
                val total = results.tracks.size + results.albums.size +
                    results.artists.size + results.playlists.size
                if (total == 0) {
                    item(key = "empty") {
                        EmptyState(
                            Icons.Filled.Search,
                            "${s.nothingFound}: ${current.query}",
                            s.nothingFoundHint,
                            actionLabel = if (sourceFilter != null) s.sourceFilterAll else null,
                            onAction = if (sourceFilter != null) ({ sourceFilter = null }) else null,
                        )
                    }
                } else {
                    item(key = "resultsTitle") {
                        Text(
                            "${s.resultsFor} ${current.query}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    item(key = "categoryTabs") {
                        CategoryTabs(
                            selected = category,
                            counts = mapOf(
                                SearchCategory.ALL to total,
                                SearchCategory.SONGS to results.tracks.size,
                                SearchCategory.ARTISTS to results.artists.size,
                                SearchCategory.ALBUMS to results.albums.size,
                                SearchCategory.PLAYLISTS to results.playlists.size,
                            ),
                            onSelect = { category = it },
                        )
                        // Source filter stays reachable in results, not
                        // only in the hero, so it can always be cleared.
                        Row(
                            Modifier.fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CategoryChip(
                                s.sourceFilterAll, null, sourceFilter == null,
                            ) { sourceFilter = null }
                            listOf(
                                Source.SPOTIFY, Source.YOUTUBE, Source.SOUNDCLOUD,
                                Source.DEEZER, Source.APPLE,
                            ).forEach { source ->
                                ServiceChip(source, selected = sourceFilter == source) {
                                    sourceFilter =
                                        if (sourceFilter == source) null else source
                                }
                            }
                        }
                    }
                    if (all.isPartial || all.failedSources.isNotEmpty()) {
                        item(key = "partialBanner") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    when {
                                        all.isPartial -> s.stillSearching
                                        else -> s.partialResults + " " +
                                            all.failedSources.joinToString(", ") {
                                                s.sourceLabel(it)
                                            }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                    // Top result: the real artist, pinned. Only when
                    // the top artist is verified or has a real audience,
                    // so junk same-name accounts never get the crown.
                    val topArtist = results.artists.firstOrNull()
                    if (topArtist != null &&
                        (category == SearchCategory.ALL ||
                            category == SearchCategory.ARTISTS) &&
                        (topArtist.verified || (topArtist.followers ?: 0L) >= 10_000)
                    ) {
                        item(key = "topArtist") {
                            TopArtistCard(
                                artist = topArtist,
                                topTrack = results.tracks.firstOrNull { track ->
                                    track.artists.any {
                                        it.equals(topArtist.title, ignoreCase = true)
                                    }
                                },
                                onOpen = { actions.openCollection(topArtist) },
                                onPlayTop = { track ->
                                    actions.play(listOf(track), 0)
                                },
                            )
                        }
                    }
                    if (results.tracks.isNotEmpty() &&
                        (category == SearchCategory.ALL || category == SearchCategory.SONGS)
                    ) {
                        item(key = "tracksHeader") { SectionHeader(s.tracks, count = results.tracks.size) }
                        itemsIndexed(
                            if (category == SearchCategory.ALL) {
                                results.tracks.take(10)
                            } else {
                                results.tracks
                            },
                            key = { index, track -> "t-$index-" + track.source + "-" + track.id },
                        ) { index, track ->
                            TrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                isPlaying = isPlaying,
                                onClick = { actions.play(results.tracks, index) },
                                onLongClick = { actions.trackMenu(track) },
                                onDownload = { actions.download(listOf(track)) },
                            )
                        }
                    }
                    if (results.artists.isNotEmpty() &&
                        (category == SearchCategory.ALL)
                    ) {
                        item(key = "artistsHeader") { SectionHeader(s.artists, count = results.artists.size) }
                        item(key = "artistsRow") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(results.artists, key = { index, it -> "ar-$index-" + it.source + "-" + it.id }) { _, artist ->
                                    CollectionCard(artist, round = true) { actions.openCollection(artist) }
                                }
                            }
                        }
                    }
                    if (results.albums.isNotEmpty() &&
                        (category == SearchCategory.ALL)
                    ) {
                        item(key = "albumsHeader") { SectionHeader(s.albums, count = results.albums.size) }
                        item(key = "albumsRow") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(results.albums, key = { index, it -> "al-$index-" + it.source + "-" + it.id }) { _, album ->
                                    CollectionCard(album) { actions.openCollection(album) }
                                }
                            }
                        }
                    }
                    if (results.playlists.isNotEmpty() &&
                        (category == SearchCategory.ALL)
                    ) {
                        item(key = "playlistsHeader") { SectionHeader(s.playlists, count = results.playlists.size) }
                        item(key = "playlistsRow") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                itemsIndexed(results.playlists, key = { index, it -> "pl-$index-" + it.source + "-" + it.id }) { _, playlist ->
                                    CollectionCard(playlist) { actions.openCollection(playlist) }
                                }
                            }
                        }
                    }
                    // Full category lists: every artist, album and
                    // playlist as a tappable row, not only the preview.
                    if (category == SearchCategory.ARTISTS) {
                        if (results.artists.isEmpty()) {
                            item(key = "artistsEmpty") {
                                EmptyState(
                                    Icons.Filled.Search, s.nothingFound,
                                    if (all.isPartial) s.stillSearching
                                    else s.nothingFoundHint,
                                )
                            }
                        } else {
                            itemsIndexed(
                                results.artists,
                                key = { index, it -> "ar-full-$index-" + it.source + "-" + it.id },
                            ) { _, artist ->
                                CollectionRow(artist) { actions.openCollection(artist) }
                            }
                        }
                    }
                    if (category == SearchCategory.ALBUMS) {
                        if (results.albums.isEmpty()) {
                            item(key = "albumsEmpty") {
                                EmptyState(
                                    Icons.Filled.Search, s.nothingFound,
                                    if (all.isPartial) s.stillSearching
                                    else s.nothingFoundHint,
                                )
                            }
                        } else {
                            itemsIndexed(
                                results.albums,
                                key = { index, it -> "al-full-$index-" + it.source + "-" + it.id },
                            ) { _, album ->
                                CollectionRow(album) { actions.openCollection(album) }
                            }
                        }
                    }
                    if (category == SearchCategory.PLAYLISTS) {
                        if (results.playlists.isEmpty()) {
                            item(key = "playlistsEmpty") {
                                EmptyState(
                                    Icons.Filled.Search, s.nothingFound,
                                    if (all.isPartial) s.stillSearching
                                    else s.nothingFoundHint,
                                )
                            }
                        } else {
                            itemsIndexed(
                                results.playlists,
                                key = { index, it -> "pl-full-$index-" + it.source + "-" + it.id },
                            ) { _, playlist ->
                                CollectionRow(playlist) { actions.openCollection(playlist) }
                            }
                        }
                    }
                    if (category == SearchCategory.SONGS && results.tracks.isEmpty()) {
                        item(key = "songsEmpty") {
                            EmptyState(
                                Icons.Filled.Search, s.nothingFound,
                                if (all.isPartial) s.stillSearching
                                else s.nothingFoundHint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceChip(source: Source, selected: Boolean, onClick: () -> Unit) {
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.heightIn(min = 44.dp)
            .semantics { role = Role.Button; this.selected = selected }
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(sourceColor(source)))
            Spacer(Modifier.width(7.dp))
            Text(s.sourceLabel(source), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RecentChip(entry: String, isLink: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.heightIn(min = 44.dp).clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (isLink) Icons.Filled.Link else Icons.Filled.Search,
                contentDescription = null, modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(7.dp))
            Text(
                if (isLink) linkLabel(entry) else entry,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp),
            )
        }
    }
}

private fun linkLabel(url: String): String {
    val host = url.substringAfter("://", url).removePrefix("www.")
        .substringBefore("/").substringBefore("?")
    return when {
        "spotify" in host -> "Spotify"
        "youtube" in host || "youtu.be" in host -> "YouTube"
        "soundcloud" in host -> "SoundCloud"
        "deezer" in host -> "Deezer"
        "apple" in host -> "Apple Music"
        else -> host.take(32)
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    isLink: Boolean,
    onSubmit: () -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (isLink || value.trimStart().startsWith("http")) LayoutDirection.Ltr
                    else LocalLayoutDirection.current,
            ) {
            TextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f).then(
                    if (focusRequester != null) Modifier.focusRequester(focusRequester)
                    else Modifier,
                ),
                placeholder = {
                    Text(s.searchHint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                singleLine = true,
                maxLines = 1,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            }
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable(onClick = if (value.isEmpty()) onPaste else onClear),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (value.isEmpty()) Icons.Filled.ContentPaste else Icons.Filled.Close,
                    contentDescription = if (value.isEmpty()) s.paste else s.close,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(17.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onSubmit),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isLink) Icons.Filled.Link else Icons.Filled.Search,
                    contentDescription = if (isLink) s.openLink else s.search,
                    tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}


enum class SearchCategory { ALL, SONGS, ARTISTS, ALBUMS, PLAYLISTS }

@Composable
private fun CategoryTabs(
    selected: SearchCategory,
    counts: Map<SearchCategory, Int>,
    onSelect: (SearchCategory) -> Unit,
) {
    val s = LocalStrings.current
    val labels = listOf(
        SearchCategory.ALL to s.categoryAll,
        SearchCategory.SONGS to s.categorySongs,
        SearchCategory.ARTISTS to s.artists,
        SearchCategory.ALBUMS to s.albums,
        SearchCategory.PLAYLISTS to s.playlists,
    )
    Row(
        Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEach { (cat, label) ->
            CategoryChip(label, counts[cat], selected == cat) { onSelect(cat) }
        }
    }
}

@Composable
private fun CategoryChip(
    label: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.heightIn(min = 44.dp)
            .semantics { role = Role.Tab; this.selected = selected }
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (count != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    s.n(count), style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}


@Composable
private fun TopArtistCard(
    artist: app.unstream.android.core.CollectionInfo,
    topTrack: app.unstream.android.core.Track?,
    onOpen: () -> Unit,
    onPlayTop: (app.unstream.android.core.Track) -> Unit,
) {
    val s = LocalStrings.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable(onClick = onOpen),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(artist.artworkUrl, 76.dp, corner = 38.dp, round = true)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        artist.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (artist.verified) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.size(20.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "\u2713",
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                val subtitle = s.subtitleDisplay(
                    artist.subtitle, artist.kind, artist.source,
                )
                Text(
                    listOf(s.artistKind, subtitle)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (topTrack != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        s.topTracks + ": " + topTrack.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (topTrack != null) {
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(52.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable { onPlayTop(topTrack) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "\u25B6",
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}
