package app.unstream.android.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Nightlife
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.Track
import app.unstream.android.data.RadioStation

/**
 * Radio hub with two faces:
 *  - Stations: Spotify-style mixes built from any song, artist or genre.
 *    A station is a real queue of tracks, so every track has lyrics and
 *    full player controls.
 *  - Live radio: the community Radio Browser directory of live streams,
 *    with now-playing info and lyrics from each stream's ICY metadata.
 */
@Composable
fun RadioScreen(
    actions: UiActions,
    currentTrackId: String?,
    isPlaying: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val vm: RadioViewModel = viewModel()
    val hub by vm.hub.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val startFailure by vm.startFailure.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(playback) {
        val request = playback ?: return@LaunchedEffect
        if (request.tracks.isNotEmpty()) actions.play(request.tracks, 0)
        vm.consumePlayback()
    }
    LaunchedEffect(startFailure) {
        if (startFailure > 0) actions.toast(s.radioStartFailed)
    }

    Column(
        modifier = modifier.fillMaxSize().background(headerBrush()).statusBarsPadding(),
    ) {
        RadioHeader(
            subtitle = s.radioSubtitle,
            selectedTab = hub.tab,
            onSelectTab = { vm.selectTab(it) },
            onClose = onClose,
        )
        when (hub.tab) {
            RadioTab.STATIONS -> StationsTab(
                hub = hub,
                isPlaying = isPlaying,
                onSeedQuery = { vm.setSeedQuery(it) },
                onClearSeed = { vm.clearSeed() },
                onStartTrack = { vm.startTrackRadio(it) },
                onStartArtist = { vm.startArtistRadio(it) },
                onStartGenre = { vm.startGenreRadio(it) },
                onRetryArtists = { vm.retryArtists() },
            )

            RadioTab.LIVE -> LiveRadioTab(
                state = state,
                currentTrackId = currentTrackId,
                isPlaying = isPlaying,
                actions = actions,
                onQuery = { vm.setQueryText(it) },
                onClearFilters = { vm.clearFilters() },
                onSelectTag = { vm.selectTag(it) },
                onSelectCountry = { vm.selectCountry(it) },
                onRetry = { vm.retry() },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Header + tab switcher
// ---------------------------------------------------------------------------

@Composable
private fun RadioHeader(
    subtitle: String,
    selectedTab: RadioTab,
    onSelectTab: (RadioTab) -> Unit,
    onClose: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val closeInteraction = remember { MutableInteractionSource() }
            val closeShape = rememberPressShape(closeInteraction, rest = 22.dp, pressed = 15.dp)
            Box(
                Modifier.size(44.dp)
                    .pressScale(closeInteraction, 0.9f)
                    .clip(closeShape)
                    .background(scheme.surfaceContainerHigh.copy(alpha = 0.9f))
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), closeShape)
                    .semantics { role = Role.Button }
                    .clickable(
                        interactionSource = closeInteraction,
                        indication = LocalIndication.current,
                        onClick = onClose,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Close, contentDescription = s.close,
                    tint = scheme.onSurface, modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    s.radio, style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle, style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(15.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF0E8F7E), Color(0xFF2FC4B2)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Radio, contentDescription = null,
                    tint = Color.White, modifier = Modifier.size(23.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = scheme.surfaceContainerLow.copy(alpha = 0.92f),
            border = androidx.compose.foundation.BorderStroke(
                1.dp, scheme.outlineVariant.copy(alpha = 0.45f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(4.dp)) {
                RadioTabButton(
                    label = s.radioTabStations,
                    selected = selectedTab == RadioTab.STATIONS,
                    onClick = { onSelectTab(RadioTab.STATIONS) },
                    modifier = Modifier.weight(1f),
                )
                RadioTabButton(
                    label = s.radioTabLive,
                    selected = selectedTab == RadioTab.LIVE,
                    onClick = { onSelectTab(RadioTab.LIVE) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun RadioTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 21.dp, pressed = 14.dp)
    Box(
        modifier = modifier
            .height(42.dp)
            .pressScale(interaction, 0.96f)
            .clip(shape)
            .background(
                if (selected) {
                    Brush.horizontalGradient(listOf(scheme.primary, scheme.tertiary))
                } else {
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                },
            )
            .semantics { role = Role.Tab; this.selected = selected }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = if (selected) MaterialTheme.typography.labelLargeEmphasized
            else MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------------------
// Stations tab (Spotify-style mixes)
// ---------------------------------------------------------------------------

private data class GenreStation(
    val id: Int,
    val title: (Strings) -> String,
    val colors: List<Color>,
    val icon: ImageVector,
)

private val genreStations = listOf(
    GenreStation(132, { it.genrePop }, listOf(Color(0xFFE85D9E), Color(0xFF6D4AC8)), Icons.Filled.Mic),
    GenreStation(116, { it.genreHipHop }, listOf(Color(0xFFF2994A), Color(0xFFC2255C)), Icons.Filled.Nightlife),
    GenreStation(152, { it.genreRock }, listOf(Color(0xFFD64545), Color(0xFF2B1B4D)), Icons.Filled.Bolt),
    GenreStation(113, { it.genreDance }, listOf(Color(0xFF0E8F7E), Color(0xFF2FC4B2)), Icons.Filled.GraphicEq),
    GenreStation(165, { it.genreRnb }, listOf(Color(0xFF7B4BFF), Color(0xFFC86DD7)), Icons.Filled.Favorite),
    GenreStation(85, { it.genreIndie }, listOf(Color(0xFFF6A94A), Color(0xFFE0654A)), Icons.Filled.AutoAwesome),
    GenreStation(129, { it.genreJazz }, listOf(Color(0xFFB8860B), Color(0xFF5A3E1B)), Icons.Filled.Piano),
    GenreStation(106, { it.genreElectronic }, listOf(Color(0xFF00B4D8), Color(0xFF3A0CA3)), Icons.Filled.ElectricBolt),
    GenreStation(98, { it.genreClassical }, listOf(Color(0xFF8D7B5A), Color(0xFF3F3A4F)), Icons.Filled.Star),
    GenreStation(464, { it.genreMetal }, listOf(Color(0xFF4A5568), Color(0xFF14161F)), Icons.Filled.LocalFireDepartment),
    GenreStation(169, { it.genreSoul }, listOf(Color(0xFFF6A94A), Color(0xFFB5179E)), Icons.Filled.Album),
    GenreStation(144, { it.genreReggae }, listOf(Color(0xFF2E9E5B), Color(0xFFF2C94C)), Icons.Filled.SelfImprovement),
    GenreStation(197, { it.genreLatin }, listOf(Color(0xFFFF6B6B), Color(0xFFFF9F43)), Icons.Filled.Public),
    GenreStation(84, { it.genreCountry }, listOf(Color(0xFF8B5E3C), Color(0xFFC79A5B)), Icons.Filled.Landscape),
    GenreStation(153, { it.genreBlues }, listOf(Color(0xFF1E5AA8), Color(0xFF1B2A4A)), Icons.Filled.Headphones),
    GenreStation(466, { it.genreFolk }, listOf(Color(0xFF5B8C5A), Color(0xFF8A6F4E)), Icons.Filled.MusicNote),
)

@Composable
private fun StationsTab(
    hub: RadioHubUiState,
    isPlaying: Boolean,
    onSeedQuery: (String) -> Unit,
    onClearSeed: () -> Unit,
    onStartTrack: (Track) -> Unit,
    onStartArtist: (CollectionInfo) -> Unit,
    onStartGenre: (Int) -> Unit,
    onRetryArtists: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val query = hub.seedQuery.trim()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 30.dp),
    ) {
        item(key = "stationTop") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Text(
                    s.radioHubHint, style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                RadioSearchField(
                    value = hub.seedQuery,
                    placeholder = s.radioSeedHint,
                    onValueChange = onSeedQuery,
                    onClear = onClearSeed,
                    onSubmit = {},
                )
            }
        }

        if (query.isNotEmpty()) {
            val results = hub.seedResults
            when {
                hub.seedSearching && results.artists.isEmpty() && results.tracks.isEmpty() -> {
                    item(key = "seedLoading") {
                        Spacer(Modifier.height(10.dp))
                        SkeletonRows(count = 4)
                    }
                }

                hub.seedSearched && results.artists.isEmpty() && results.tracks.isEmpty() -> {
                    item(key = "seedEmpty") {
                        EmptyState(
                            icon = Icons.Filled.Search,
                            title = s.radioSeedEmpty,
                            hint = s.radioSeedEmptyHint,
                        )
                    }
                }

                else -> {
                    if (results.artists.isNotEmpty()) {
                        item(key = "seedArtistsHeader") {
                            SectionHeader(s.radioSeedArtists, count = results.artists.size)
                        }
                        items(results.artists, key = { "seedArtist-" + it.id }) { artist ->
                            val key = "artist:" + artist.id
                            SeedArtistRow(
                                artist = artist,
                                starting = hub.startingKey == key,
                                playing = hub.playingKey == key && isPlaying,
                                onClick = { onStartArtist(artist) },
                            )
                        }
                    }
                    if (results.tracks.isNotEmpty()) {
                        item(key = "seedTracksHeader") {
                            SectionHeader(s.radioSeedTracks, count = results.tracks.size)
                        }
                        items(results.tracks, key = { "seedTrack-" + it.id }) { track ->
                            val key = "track:" + track.id
                            SeedTrackRow(
                                track = track,
                                starting = hub.startingKey == key,
                                playing = hub.playingKey == key && isPlaying,
                                onClick = { onStartTrack(track) },
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "genreHeader") {
                SectionHeader(s.radioGenresTitle)
            }
            item(key = "genreGrid") {
                GenreGrid(
                    startingKey = hub.startingKey,
                    playingKey = hub.playingKey.takeIf { isPlaying },
                    onStart = onStartGenre,
                )
            }
            item(key = "artistsHeader") {
                SectionHeader(s.radioArtistsTitle)
            }
            item(key = "artistRow") {
                when {
                    hub.artistsLoading && hub.artists.isEmpty() -> ArtistRowSkeleton()
                    hub.artists.isEmpty() -> Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            s.radioStartFailed, style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                        )
                        Text(
                            s.retry, style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onRetryArtists)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }

                    else -> LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(hub.artists, key = { "stationArtist-" + it.id }) { artist ->
                            val key = "artist:" + artist.id
                            ArtistStationCard(
                                artist = artist,
                                starting = hub.startingKey == key,
                                playing = hub.playingKey == key && isPlaying,
                                onClick = { onStartArtist(artist) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreGrid(
    startingKey: String?,
    playingKey: String?,
    onStart: (Int) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        genreStations.chunked(2).forEach { pair ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { genre ->
                    GenreCard(
                        genre = genre,
                        starting = startingKey == "genre:${genre.id}",
                        playing = playingKey == "genre:${genre.id}",
                        onClick = { onStart(genre.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun GenreCard(
    genre: GenreStation,
    starting: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 26.dp, pressed = 18.dp)
    val title = genre.title(s)
    Box(
        modifier = modifier
            .height(88.dp)
            .pressScale(interaction, 0.95f)
            .shadow(4.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.linearGradient(genre.colors))
            .semantics { role = Role.Button; contentDescription = title }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        // Soft light bloom in the upper corner, like album art glass.
        Box(
            Modifier.size(96.dp).align(Alignment.TopEnd).clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                    ),
                ),
        )
        Icon(
            genre.icon, contentDescription = null,
            tint = Color.White.copy(alpha = 0.16f),
            modifier = Modifier.size(84.dp).align(Alignment.BottomEnd)
                .padding(end = 2.dp),
        )
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Text(
                title, style = MaterialTheme.typography.titleMediumEmphasized,
                fontWeight = FontWeight.Bold, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    starting -> MorphLoader(size = 18.dp, color = Color.White)
                    playing -> PlayingBars()
                    else -> Icon(
                        Icons.Filled.PlayArrow, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeedArtistRow(
    artist: CollectionInfo,
    starting: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 17.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            .pressScale(interaction, 0.98f)
            .clip(shape)
            .background(scheme.surfaceContainerLow.copy(alpha = 0.86f))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(artist.artworkUrl, 52.dp, corner = 26.dp, round = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                artist.title, style = MaterialTheme.typography.titleSmallEmphasized,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                s.radioArtistsTitle, style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        StationRowTrailing(starting = starting, playing = playing)
    }
}

@Composable
private fun SeedTrackRow(
    track: Track,
    starting: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 17.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            .pressScale(interaction, 0.98f)
            .clip(shape)
            .background(scheme.surfaceContainerLow.copy(alpha = 0.86f))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(track.artworkUrl, 52.dp, corner = 16.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, style = MaterialTheme.typography.titleSmallEmphasized,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                s.artistDisplay(track.artists), style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        StationRowTrailing(starting = starting, playing = playing)
    }
}

@Composable
private fun StationRowTrailing(starting: Boolean, playing: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(scheme.primaryContainer.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            starting -> MorphLoader(size = 20.dp, color = scheme.primary)
            playing -> PlayingBars()
            else -> Icon(
                Icons.Filled.PlayArrow, contentDescription = null,
                tint = scheme.primary, modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ArtistStationCard(
    artist: CollectionInfo,
    starting: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = CircleShape
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier.width(104.dp)
            .pressScale(interaction, 0.94f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(92.dp)) {
            Box(
                Modifier.size(92.dp).clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF6D4AC8), Color(0xFF0E8F7E)),
                        ),
                    ),
            )
            Artwork(
                artist.artworkUrl, 92.dp, modifier = Modifier.align(Alignment.Center),
                corner = 46.dp, round = true,
            )
            Box(
                Modifier.size(30.dp).align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(scheme.primary)
                    .border(2.dp, scheme.background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    starting -> MorphLoader(size = 16.dp, color = scheme.onPrimary)
                    playing -> PlayingBars()
                    else -> Icon(
                        Icons.Filled.PlayArrow, contentDescription = null,
                        tint = scheme.onPrimary, modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            artist.title, style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun ArtistRowSkeleton() {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(4) {
            Column(
                Modifier.width(96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(88.dp).clip(CircleShape)
                        .background(scheme.surfaceContainerHigh.copy(alpha = 0.7f)),
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.width(64.dp).height(10.dp).clip(RoundedCornerShape(6.dp))
                        .background(scheme.surfaceContainerHigh.copy(alpha = 0.7f)),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Live radio tab (Radio Browser directory)
// ---------------------------------------------------------------------------

@Composable
private fun LiveRadioTab(
    state: RadioUiState,
    currentTrackId: String?,
    isPlaying: Boolean,
    actions: UiActions,
    onQuery: (String) -> Unit,
    onClearFilters: () -> Unit,
    onSelectTag: (String?) -> Unit,
    onSelectCountry: (String?) -> Unit,
    onRetry: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 30.dp),
    ) {
        item(key = "radioTop") {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            ) {
                Text(
                    s.radioHint, style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                RadioSearchField(
                    value = state.query.text,
                    placeholder = s.radioSearchHint,
                    onValueChange = onQuery,
                    onClear = {
                        if (state.query.text.isNotEmpty()) onQuery("")
                        else onClearFilters()
                    },
                    onSubmit = { onQuery(state.query.text) },
                )
                if (state.query.tag != null || state.query.countryCode != null ||
                    state.query.text.isNotBlank()
                ) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            s.n(state.stations.size), style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            s.clearHistory, style = MaterialTheme.typography.labelMedium,
                            color = scheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .clickable { onClearFilters() }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        if (state.tags.isNotEmpty()) {
            item(key = "radioGenres") {
                Column(Modifier.padding(top = 8.dp)) {
                    Text(
                        s.radioAllGenres, style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "tagAll") {
                            RadioChip(label = s.radioAllGenres, selected = state.query.tag == null) {
                                onSelectTag(null)
                            }
                        }
                        items(state.tags, key = { "tag-" + it.name }) { tag ->
                            RadioChip(
                                label = tag.name,
                                selected = state.query.tag.equals(tag.name, ignoreCase = true),
                            ) { onSelectTag(tag.name) }
                        }
                    }
                }
            }
        }

        if (state.countries.isNotEmpty()) {
            item(key = "radioCountries") {
                Column(Modifier.padding(top = 6.dp)) {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Public, contentDescription = null,
                            tint = scheme.onSurfaceVariant, modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            s.radioAllCountries, style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "countryAll") {
                            RadioChip(
                                label = s.radioAllCountries,
                                selected = state.query.countryCode == null,
                            ) { onSelectCountry(null) }
                        }
                        items(state.countries, key = { "country-" + it.code }) { country ->
                            RadioChip(
                                label = country.name,
                                selected = state.query.countryCode.equals(country.code, ignoreCase = true),
                            ) { onSelectCountry(country.code) }
                        }
                    }
                }
            }
        }

        when {
            state.loading && state.stations.isEmpty() && !state.loaded -> {
                item(key = "radioLoading") {
                    Spacer(Modifier.height(10.dp))
                    SkeletonRows(count = 6)
                }
            }

            state.error && state.stations.isEmpty() -> {
                item(key = "radioError") {
                    ErrorState(
                        message = s.radioUnavailable,
                        hint = s.radioUnavailableHint,
                        onRetry = onRetry,
                    )
                }
            }

            state.stations.isEmpty() && state.loaded && !state.loading -> {
                item(key = "radioEmpty") {
                    EmptyState(
                        icon = Icons.Filled.Radio,
                        title = s.radioEmpty,
                        hint = s.radioEmptyHint,
                        actionLabel = s.tryAgain,
                        onAction = onRetry,
                    )
                }
            }

            else -> {
                if (state.error) {
                    item(key = "radioBanner") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = scheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    s.radioUnavailable,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.Filled.Refresh, contentDescription = s.retry,
                                    tint = scheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp).clip(CircleShape)
                                        .clickable { onRetry() },
                                )
                            }
                        }
                    }
                }
                item(key = "radioListHeader") {
                    SectionHeader(s.tuneIn, count = state.stations.size)
                }
                itemsIndexed(
                    state.stations,
                    key = { index, station -> "${station.id}-$index" },
                ) { index, station ->
                    val stationTrackId = station.toTrack().id
                    StationCard(
                        station = station,
                        isCurrent = stationTrackId == currentTrackId,
                        isPlaying = isPlaying,
                        onClick = {
                            val queue = state.stations.map { it.toTrack() }
                            actions.play(queue, index)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioSearchField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainerLow,
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, scheme.outlineVariant.copy(alpha = 0.6f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            if (value.isNotEmpty()) {
                val clearInteraction = remember { MutableInteractionSource() }
                val clearShape = rememberPressShape(clearInteraction, rest = 16.dp, pressed = 10.dp)
                Box(
                    Modifier.size(44.dp)
                        .pressScale(clearInteraction, 0.9f)
                        .clip(clearShape)
                        .background(scheme.surfaceContainerHighest)
                        .clickable(
                            interactionSource = clearInteraction,
                            indication = LocalIndication.current,
                            onClick = onClear,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close, contentDescription = s.close,
                        tint = scheme.primary, modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
            }
            val submitInteraction = remember { MutableInteractionSource() }
            val submitShape = rememberPressShape(submitInteraction, rest = 18.dp, pressed = 12.dp)
            Box(
                Modifier.size(48.dp)
                    .pressScale(submitInteraction, 0.9f)
                    .clip(submitShape)
                    .background(Brush.linearGradient(listOf(scheme.primary, scheme.secondary)))
                    .clickable(
                        interactionSource = submitInteraction,
                        indication = LocalIndication.current,
                        onClick = onSubmit,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Search, contentDescription = s.search,
                    tint = scheme.onPrimary, modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun RadioChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 16.dp)
    Surface(
        shape = shape,
        color = if (selected) scheme.primary else scheme.surfaceContainerHigh.copy(alpha = 0.92f),
        border = if (selected) null else androidx.compose.foundation.BorderStroke(
            1.dp, scheme.outlineVariant.copy(alpha = 0.4f),
        ),
        modifier = Modifier.heightIn(min = 44.dp)
            .pressScale(interaction, 0.94f)
            .clip(shape)
            .semantics { role = Role.Tab; this.selected = selected }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Text(
            label,
            style = if (selected) MaterialTheme.typography.labelLargeEmphasized
            else MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                .widthIn(max = 190.dp),
        )
    }
}

@Composable
private fun StationCard(
    station: RadioStation,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 26.dp, pressed = 19.dp)
    val fill = if (isCurrent) {
        Brush.horizontalGradient(
            listOf(
                scheme.primaryContainer,
                scheme.tertiaryContainer.copy(alpha = 0.9f),
            ),
        )
    } else {
        Brush.linearGradient(
            listOf(
                scheme.surfaceContainerLow.copy(alpha = 0.94f),
                scheme.surfaceContainerLow.copy(alpha = 0.78f),
            ),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
            .pressScale(interaction, 0.98f)
            .shadow(if (isCurrent) 8.dp else 1.dp, shape, clip = false)
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                if (isCurrent) scheme.primary.copy(alpha = 0.55f)
                else scheme.outlineVariant.copy(alpha = 0.42f),
                shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationAvatar(station)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    station.name, style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isCurrent) {
                    Spacer(Modifier.width(7.dp))
                    LiveBadge()
                }
            }
            val genre = station.genreLine
            if (genre.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    genre, style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = listOfNotNull(
                station.country,
                station.codec?.let { codec ->
                    station.bitrateKbps?.let { kbps ->
                        "\u2066$codec · ${kbps}k\u2069"
                    } ?: "\u2066$codec\u2069"
                } ?: station.bitrateKbps?.let { "\u2066${it}k\u2069" },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Public, contentDescription = null,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.85f),
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        meta, style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(42.dp).clip(CircleShape)
                .background(
                    if (isCurrent) scheme.primary.copy(alpha = 0.22f)
                    else scheme.primaryContainer.copy(alpha = 0.85f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (isCurrent && isPlaying) {
                PlayingBars()
            } else {
                Icon(
                    Icons.Filled.PlayArrow, contentDescription = null,
                    tint = scheme.primary, modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun StationAvatar(station: RadioStation) {
    val favicon = station.faviconUrl?.takeIf { it.startsWith("https://") }
    if (favicon != null) {
        Artwork(favicon, 54.dp, corner = 16.dp)
    } else {
        Box(
            Modifier.size(54.dp).clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF0E8F7E), Color(0xFF2FC4B2)),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Radio, contentDescription = null,
                tint = Color.White, modifier = Modifier.size(26.dp),
            )
        }
    }
}
