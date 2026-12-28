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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.Playlist
import app.unstream.android.core.Track

@Composable
fun PlaylistsScreen(
    viewModel: PlaylistsViewModel,
    actions: UiActions,
    currentTrackId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val open = playlists.firstOrNull { it.id == openId }

    if (open != null) {
        PlaylistDetail(
            playlist = open, viewModel = viewModel, actions = actions,
            currentTrackId = currentTrackId, isPlaying = isPlaying,
            onBack = { openId = null }, modifier = modifier,
        )
    } else {
        PlaylistList(
            playlists = playlists, viewModel = viewModel, actions = actions,
            onOpen = { openId = it }, modifier = modifier,
        )
    }
}

@Composable
private fun PlaylistList(
    playlists: List<Playlist>,
    viewModel: PlaylistsViewModel,
    actions: UiActions,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    var creating by remember { mutableStateOf(false) }
    val libraryTracks by viewModel.libraryTracks.collectAsStateWithLifecycle()
    val explore by viewModel.explore.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.loadExplore() }

    LazyColumn(state = viewModel.listState, modifier = modifier.fillMaxSize().background(headerBrush()), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "header") {
            Box(Modifier.fillMaxWidth()) {
                ScreenHeaderBloom()
                Column(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 18.dp).padding(top = 16.dp, bottom = 10.dp),
                ) {
                    Text(s.playlists, style = MaterialTheme.typography.headlineLargeEmphasized)
                    Spacer(Modifier.height(10.dp))
                    PrimaryActionButton(s.newPlaylist, Icons.Filled.Add, Modifier.fillMaxWidth()) {
                        creating = true
                    }
                }
            }
        }
        item(key = "exploreHeader") {
            Column {
                SectionHeader(s.explorePlaylists)
                Text(
                    s.exploreSubtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 4.dp),
                )
            }
        }
        if (explore.loading && !explore.hasContent) {
            item(key = "exploreLoading") {
                ExploreStatus(loading = true, message = s.exploreLoading, onRetry = null)
            }
        } else if (explore.failed && !explore.hasContent) {
            item(key = "exploreFailed") {
                ExploreStatus(
                    loading = false, message = s.exploreLoadFailed,
                    onRetry = { viewModel.loadExplore(force = true) },
                )
            }
        }
        if (explore.official.isNotEmpty()) {
            item(key = "exploreOfficial") {
                ExploreRow(s.spotifyOfficial, explore.official, actions)
            }
        }
        if (explore.charts.isNotEmpty()) {
            item(key = "exploreCharts") {
                ExploreRow(s.spotifyCharts, explore.charts, actions)
            }
        }
        if (explore.deezer.isNotEmpty()) {
            item(key = "exploreDeezer") {
                ExploreRow(s.deezerTop, explore.deezer, actions)
            }
        }
        item(key = "yourHeader") {
            SectionHeader(
                s.yourPlaylists,
                count = playlists.size.takeIf { it > 0 },
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (playlists.isEmpty()) {
            item(key = "empty") {
                EmptyState(Icons.Filled.LibraryMusic, s.playlistsEmpty, s.playlistsEmptyHint)
            }
        } else {
            items(playlists, key = { it.id }) { playlist ->
                val tracks = remember(playlist, libraryTracks) { viewModel.tracksFor(playlist) }
                PlaylistRow(
                    playlist, tracks,
                    onPlay = { if (tracks.isNotEmpty()) actions.play(tracks, 0) },
                ) { onOpen(playlist.id) }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = s.newPlaylist, initial = "", confirmLabel = s.create,
            onDismiss = { creating = false },
            existingNames = playlists.map { it.name },
            onConfirm = { name ->
                creating = false
                viewModel.create(name) { id ->
                    actions.toast(s.playlistCreated)
                    onOpen(id)
                }
            },
        )
    }
}

@Composable
private fun ExploreRow(title: String, items: List<CollectionInfo>, actions: UiActions) {
    Column {
        Text(
            title, style = MaterialTheme.typography.titleMediumEmphasized,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 4.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.source.name + "|" + it.id }) { info ->
                CollectionCard(info) { actions.openCollection(info) }
            }
        }
    }
}

@Composable
private fun ExploreStatus(loading: Boolean, message: String, onRetry: (() -> Unit)?) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, scheme.outlineVariant.copy(alpha = 0.4f),
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                WavyCircularProgress(size = 26.dp)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                message, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    s.tryAgain, style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    tracks: List<Track>,
    onPlay: () -> Unit,
    onClick: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 26.dp, pressed = 19.dp)
    val playInteraction = remember { MutableInteractionSource() }
    val playShape = rememberPressShape(playInteraction, rest = 22.dp, pressed = 15.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .pressScale(interaction, 0.98f)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        shape = shape,
        color = scheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, scheme.outlineVariant.copy(alpha = 0.4f),
        ),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverMosaic(tracks.mapNotNull { it.artworkUrl }.distinct().take(4))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.name, style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    s.trackCount(tracks.size), style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Box(
                Modifier.size(46.dp)
                    .pressScale(playInteraction, 0.9f)
                    .shadow(if (tracks.isNotEmpty()) 4.dp else 0.dp, playShape, clip = false)
                    .clip(playShape)
                    .background(
                        if (tracks.isNotEmpty()) {
                            Brush.linearGradient(
                                listOf(scheme.primaryContainer, lerp(scheme.primaryContainer, scheme.secondaryContainer, 0.5f)),
                            )
                        } else {
                            Brush.linearGradient(listOf(scheme.surfaceContainerHighest, scheme.surfaceContainerHighest))
                        },
                    )
                    .clickable(
                        interactionSource = playInteraction,
                        indication = LocalIndication.current,
                        enabled = tracks.isNotEmpty(),
                        onClick = onPlay,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.PlayArrow, contentDescription = s.play,
                    tint = if (tracks.isNotEmpty()) scheme.primary
                    else scheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
            }
        }
    }
}

@Composable
private fun CoverMosaic(covers: List<String>) {
    Box(
        Modifier.size(68.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        when {
            covers.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.LibraryMusic, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            covers.size == 1 -> Artwork(covers[0], 68.dp, corner = 20.dp)
            else -> Column {
                Row {
                    Artwork(covers[0], 34.dp, corner = 0.dp)
                    Artwork(covers.getOrNull(1), 34.dp, corner = 0.dp)
                }
                Row {
                    Artwork(covers.getOrNull(2), 34.dp, corner = 0.dp)
                    Artwork(covers.getOrNull(3), 34.dp, corner = 0.dp)
                }
            }
        }
    }
}

@Composable
private fun PlaylistDetail(
    playlist: Playlist,
    viewModel: PlaylistsViewModel,
    actions: UiActions,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val libraryTracks by viewModel.libraryTracks.collectAsStateWithLifecycle()
    val tracks = remember(playlist, libraryTracks) { viewModel.tracksFor(playlist) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var menuIndex by remember { mutableStateOf<Int?>(null) }
    val allPlaylists by viewModel.playlists.collectAsStateWithLifecycle()

    BackHandler { onBack() }

    LazyColumn(state = viewModel.detailListState, modifier = modifier.fillMaxSize().background(headerBrush()), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "header") {
            Box(Modifier.fillMaxWidth()) {
                ScreenHeaderBloom(0.85f)
                Column(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 18.dp).padding(top = 8.dp, bottom = 12.dp),
                ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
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
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back) }
                    Spacer(Modifier.weight(1f))
                    HeaderIconButton(Icons.Filled.Edit, s.rename) { renaming = true }
                    Spacer(Modifier.width(8.dp))
                    HeaderIconButton(Icons.Filled.Delete, s.delete) { deleting = true }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoverMosaic(tracks.mapNotNull { it.artworkUrl }.distinct().take(4))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            playlist.name, style = MaterialTheme.typography.headlineMediumEmphasized,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            s.trackCount(tracks.size), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryActionButton(
                        s.playAll, Icons.Filled.PlayArrow, Modifier.weight(1f),
                        enabled = tracks.isNotEmpty(),
                    ) { actions.play(tracks, 0) }
                    TonalActionButton(
                        s.shuffle, Icons.Filled.Shuffle, Modifier.weight(1f),
                        enabled = tracks.isNotEmpty(),
                    ) { actions.play(tracks.shuffled(), 0) }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlaylistToolButton(Icons.Filled.Add, s.addFromLibrary, Modifier.weight(1f), enabled = true) {
                    picking = true
                }
                PlaylistToolButton(
                    Icons.Filled.Download, s.downloadPlaylist, Modifier.weight(1f),
                    enabled = tracks.any { !it.isLocal },
                ) { actions.download(tracks.filter { !it.isLocal }) }
                val exportContext = androidx.compose.ui.platform.LocalContext.current
                PlaylistToolButton(
                    Icons.Filled.Share, s.sharePlaylist, Modifier.weight(1f),
                    enabled = tracks.isNotEmpty(),
                ) {
                    // M3U export through the share sheet: plain text,
                    // works with every player and file manager.
                    val m3u = buildString {
                        appendLine("#EXTM3U")
                        appendLine("#PLAYLIST:" + playlist.name)
                        tracks.forEach { track ->
                            val seconds = track.durationSec ?: -1
                            appendLine(
                                "#EXTINF:" + seconds + "," +
                                    track.artistLine + " - " + track.title,
                            )
                            appendLine(
                                track.sourceUrl?.takeIf { it.startsWith("http") }
                                    ?: (track.artistLine + " - " + track.title),
                            )
                        }
                    }
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_SEND,
                    ).apply {
                        type = "audio/x-mpegurl"
                        putExtra(android.content.Intent.EXTRA_SUBJECT, playlist.name)
                        putExtra(android.content.Intent.EXTRA_TEXT, m3u)
                    }
                    runCatching {
                        exportContext.startActivity(
                            android.content.Intent.createChooser(intent, s.sharePlaylist),
                        )
                    }
                }
                }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "empty") {
                EmptyState(Icons.Filled.LibraryMusic, s.playlistEmpty, s.playlistEmptyHint)
            }
        } else {
            itemsIndexed(tracks, key = { index, track -> "$index-${track.id}" }) { index, track ->
                TrackRow(
                    track = track,
                    isCurrent = track.id == currentTrackId,
                    isPlaying = isPlaying,
                    showDownload = false,
                    showSourceBadge = false,
                    compact = true,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    trailing = {
                        Box {
                            SmallIconButton(Icons.Filled.MoreVert, s.more) { menuIndex = index }
                            DropdownMenu(
                                expanded = menuIndex == index,
                                onDismissRequest = { menuIndex = null },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(s.moveUp) },
                                    leadingIcon = { Icon(Icons.Filled.ArrowUpward, contentDescription = null) },
                                    enabled = index > 0,
                                    onClick = {
                                        menuIndex = null
                                        val ids = tracks.map { it.id }.toMutableList()
                                        val moved = ids.removeAt(index); ids.add(index - 1, moved)
                                        viewModel.reorder(playlist.id, ids)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.moveDown) },
                                    leadingIcon = { Icon(Icons.Filled.ArrowDownward, contentDescription = null) },
                                    enabled = index < tracks.lastIndex,
                                    onClick = {
                                        menuIndex = null
                                        val ids = tracks.map { it.id }.toMutableList()
                                        val moved = ids.removeAt(index); ids.add(index + 1, moved)
                                        viewModel.reorder(playlist.id, ids)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.removeFromPlaylist) },
                                    leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                                    onClick = {
                                        menuIndex = null
                                        viewModel.remove(playlist.id, track.id)
                                        actions.toastWithUndo(s.removedFromPlaylist) {
                                            viewModel.add(playlist.id, track)
                                        }
                                    },
                                )
                            }
                        }
                    },
                    onClick = { actions.play(tracks, index) },
                    onLongClick = { actions.trackMenu(track) },
                )
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = s.rename, initial = playlist.name, confirmLabel = s.save,
            existingNames = allPlaylists.filter { it.id != playlist.id }.map { it.name },
            onDismiss = { renaming = false },
            onConfirm = { name ->
                renaming = false
                viewModel.rename(playlist.id, name)
                actions.toast(s.playlistRenamed)
            },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(playlist.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = { Text(s.deletePlaylistConfirm) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    viewModel.delete(playlist.id)
                    actions.toast(s.playlistDeleted)
                    onBack()
                }) { Text(s.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) { Text(s.cancel) }
            },
            shape = RoundedCornerShape(24.dp),
        )
    }
    if (picking) {
        val inPlaylist = tracks.map { it.id }.toSet()
        val candidates = libraryTracks.filter { it.id !in inPlaylist }
        SheetScaffold(title = s.addFromLibrary, onDismiss = { picking = false }) {
            if (candidates.isEmpty()) {
                if (libraryTracks.isEmpty()) {
                    Text(s.libraryEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(s.libraryEmptyHint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(s.allInPlaylist, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(s.allInPlaylistHint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(candidates.distinctBy { it.id }, key = { "pick-" + it.id }) { track ->
                        TrackRow(
                            track = track, showDownload = false,
                            showSourceBadge = false, compact = true,
                            trailing = {
                                Box(
                                    Modifier.size(44.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Add, contentDescription = s.addToPlaylist,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                            onClick = {
                                viewModel.add(playlist.id, track)
                                actions.toast(s.addedToPlaylist)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 22.dp, pressed = 15.dp)
    Box(
        Modifier.size(44.dp)
            .pressScale(interaction, 0.9f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description) }
}

@Composable
private fun SmallIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 22.dp, pressed = 15.dp)
    Box(
        Modifier.size(44.dp)
            .pressScale(interaction, 0.9f)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = description, modifier = Modifier.size(20.dp),
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.outline,
        )
    }
}

/** Compact playlist action: icon over a two-line label, fits three across. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlaylistToolButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 20.dp, pressed = 14.dp)
    Column(
        modifier = modifier.heightIn(min = 58.dp)
            .pressScale(interaction, 0.95f)
            .clip(shape)
            .background(scheme.surfaceContainerHigh.copy(alpha = if (enabled) 0.94f else 0.5f))
            .border(
                1.dp,
                scheme.outlineVariant.copy(alpha = 0.5f),
                shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon, contentDescription = null, modifier = Modifier.size(19.dp),
            tint = if (enabled) scheme.primary else scheme.outline,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) scheme.onSurface else scheme.outline,
            textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    existingNames: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val s = LocalStrings.current
    var name by remember(initial) { mutableStateOf(initial) }
    val duplicate = name.trim().isNotEmpty() &&
        existingNames.any { it.equals(name.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                title, style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(200) },
                label = { Text(s.playlistName) }, singleLine = true,
                shape = RoundedCornerShape(16.dp),
                isError = duplicate,
                supportingText = when {
                    duplicate -> ({ Text(s.duplicateName) })
                    name.length > 40 -> ({ Text(s.n("${name.length}/200")) })
                    else -> null
                },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank() && !duplicate,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
        shape = RoundedCornerShape(32.dp),
    )
}
