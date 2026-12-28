package app.unstream.android.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.unstream.android.core.CollectionInfo

@Composable
fun CollectionScreen(
    info: CollectionInfo,
    loading: Boolean,
    loadFailed: Boolean,
    onRetryLoad: () -> Unit,
    onBack: () -> Unit,
    actions: UiActions,
    currentTrackId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    var selected by remember(info.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var selectionMode by remember(info.id) { mutableStateOf(false) }
    val tracks = info.tracks
    val totalSec = remember(tracks) { tracks.sumOf { it.durationSec ?: 0 } }
    val kindLabel = when (info.kind) {
        CollectionInfo.Kind.ALBUM -> s.albumKind
        CollectionInfo.Kind.PLAYLIST -> s.playlistKind
        CollectionInfo.Kind.ARTIST -> s.artistKind
    }
    val kindIcon = when (info.kind) {
        CollectionInfo.Kind.ALBUM -> Icons.Filled.Album
        CollectionInfo.Kind.PLAYLIST -> Icons.Filled.LibraryMusic
        CollectionInfo.Kind.ARTIST -> Icons.Filled.Person
    }

    LazyColumn(modifier = modifier.fillMaxSize().background(headerBrush()), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "header") {
            Box(Modifier.fillMaxWidth()) {
                ScreenHeaderBloom(0.9f)
                Column(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 18.dp).padding(top = 8.dp, bottom = 12.dp),
                ) {
                val backInteraction = remember { MutableInteractionSource() }
                val backShape = rememberPressShape(backInteraction, rest = 22.dp, pressed = 15.dp)
                Box(
                    Modifier.size(44.dp)
                        .pressScale(backInteraction, 0.9f)
                        .clip(backShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(
                            interactionSource = backInteraction,
                            indication = LocalIndication.current,
                            onClick = onBack,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    // AutoMirrored: flips in RTL, which is what a back arrow must do.
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(
                        info.artworkUrl, 118.dp, corner = 28.dp,
                        round = info.kind == CollectionInfo.Kind.ARTIST,
                    )
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                kindIcon, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                kindLabel, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            SourceBadge(info.source)
                            if (info.verified) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Filled.Check, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            info.title, style = MaterialTheme.typography.headlineMediumEmphasized,
                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                        val subtitleText = s.subtitleDisplay(info.subtitle, info.kind, info.source)
                        if (subtitleText.isNotBlank()) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                subtitleText, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (tracks.isNotEmpty()) {
                            Spacer(Modifier.height(7.dp))
                            Text(
                                s.trackCount(tracks.size) +
                                    if (totalSec > 0) " · " + s.totalDuration(totalSec) else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (tracks.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryActionButton(s.playAll, Icons.Filled.PlayArrow, Modifier.weight(1f)) {
                            actions.play(tracks, 0)
                        }
                        TonalActionButton(s.shuffle, Icons.Filled.Shuffle, Modifier.weight(1f)) {
                            actions.play(tracks.shuffled(), 0)
                        }
                    }
                    if (info.kind == CollectionInfo.Kind.ARTIST) {
                        Spacer(Modifier.height(10.dp))
                        PrimaryActionButton(
                            s.downloadTopTracks + " (" + s.n(tracks.count { !it.isLocal }) + ")",
                            Icons.Filled.Download, Modifier.fillMaxWidth(),
                        ) {
                            actions.download(tracks.filter { !it.isLocal })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    // Full width rows: half width labels clip at 360dp.
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TonalActionButton(
                            if (!selectionMode || selected.isEmpty()) s.downloadAll
                            else "${s.downloadSelected} (${s.n(selected.size)})",
                            Icons.Filled.Download, Modifier.weight(1f),
                            enabled = !selectionMode || selected.isNotEmpty(),
                        ) {
                            val chosen = if (!selectionMode) tracks
                            else tracks.filterIndexed { index, _ -> index in selected }
                            actions.download(chosen.filter { !it.isLocal })
                        }
                        TonalActionButton(
                            if (selectionMode) s.done else s.select,
                            Icons.Filled.Check, Modifier.weight(0.55f),
                        ) {
                            selectionMode = !selectionMode
                            if (!selectionMode) selected = emptySet()
                        }
                    }
                    if (selectionMode) {
                        Spacer(Modifier.height(10.dp))
                        TonalActionButton(
                            if (selected.size == tracks.size) s.clearSelection else s.selectAll,
                            Icons.Filled.LibraryMusic, Modifier.fillMaxWidth(),
                        ) {
                            selected = if (selected.size == tracks.size) emptySet()
                            else tracks.indices.toSet()
                        }
                    }
                }
                }
            }
        }

        if (!loading && !loadFailed && info.kind == CollectionInfo.Kind.ARTIST &&
            tracks.isNotEmpty()
        ) {
            item(key = "topTracksHeader") {
                SectionHeader(s.topTracks, count = tracks.size)
            }
        }

        when {
            loading -> item(key = "loading") {
                Text(
                    s.opening, style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
                SkeletonRows(count = 7)
            }
            loadFailed -> item(key = "failed") {
                ErrorState(s.somethingWrong, s.offlineHint, onRetryLoad)
            }
            tracks.isEmpty() -> item(key = "empty") {
                EmptyState(Icons.Filled.Album, s.nothingFound, s.nothingFoundHint)
            }
            else -> itemsIndexed(tracks, key = { index, track -> "$index-${track.source}-${track.id}" }) { index, track ->
                TrackRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    selected = if (selectionMode) index in selected else null,
                    selectionMode = selectionMode,
                    onSelectChange = { checked ->
                        selected = if (checked) selected + index else selected - index
                    },
                    onClick = {
                        if (selectionMode) {
                            selected = if (index in selected) selected - index
                            else selected + index
                        } else actions.play(tracks, index)
                    },
                    onLongClick = { actions.trackMenu(track) },
                    onDownload = { actions.download(listOf(track)) },
                )
            }
        }

        if (!loading && !loadFailed && info.albums.isNotEmpty()) {
            item(key = "discographyHeader") {
                SectionHeader(s.albums, count = info.albums.size)
            }
            item(key = "discographyRow") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(info.albums.distinctBy { it.source.toString() + it.id }, key = { it.source.toString() + "-" + it.id }) { album ->
                        CollectionCard(album) { actions.openCollection(album) }
                    }
                }
            }
        }
        if (!loading && !loadFailed && info.relatedArtists.isNotEmpty()) {
            item(key = "similarHeader") {
                SectionHeader(s.similarArtists, count = info.relatedArtists.size)
            }
            item(key = "similarRow") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(info.relatedArtists.distinctBy { it.source.toString() + it.id }, key = { it.source.toString() + "-" + it.id }) { artist ->
                        CollectionCard(artist, round = true) { actions.openCollection(artist) }
                    }
                }
            }
        }
        if (!loading && !loadFailed && info.playlists.isNotEmpty()) {
            item(key = "artistPlaylistsHeader") {
                SectionHeader(s.playlists, count = info.playlists.size)
            }
            item(key = "artistPlaylistsRow") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(info.playlists.distinctBy { it.source.toString() + it.id }, key = { it.source.toString() + "-" + it.id }) { playlist ->
                        CollectionCard(playlist) { actions.openCollection(playlist) }
                    }
                }
            }
        }
    }
}
