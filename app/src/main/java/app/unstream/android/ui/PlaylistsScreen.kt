package app.unstream.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

    LazyColumn(state = viewModel.listState, modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item(key = "header") {
            Column(
                Modifier.fillMaxWidth().background(headerBrush())
                    .padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 16.dp),
            ) {
                Text(s.playlists, style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(14.dp))
                PrimaryActionButton(s.newPlaylist, Icons.Filled.Add, Modifier.fillMaxWidth()) {
                    creating = true
                }
            }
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
private fun PlaylistRow(
    playlist: Playlist,
    tracks: List<Track>,
    onPlay: () -> Unit,
    onClick: () -> Unit,
) {
    val s = LocalStrings.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverMosaic(tracks.mapNotNull { it.artworkUrl }.distinct().take(4))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.name, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    s.trackCount(tracks.size), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(enabled = tracks.isNotEmpty(), onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.PlayArrow, contentDescription = s.play,
                    tint = if (tracks.isNotEmpty()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
            }
        }
    }
}

@Composable
private fun CoverMosaic(covers: List<String>) {
    Box(
        Modifier.size(64.dp).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        when {
            covers.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.LibraryMusic, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            covers.size == 1 -> Artwork(covers[0], 64.dp, corner = 18.dp)
            else -> Column {
                Row {
                    Artwork(covers[0], 32.dp, corner = 0.dp)
                    Artwork(covers.getOrNull(1), 32.dp, corner = 0.dp)
                }
                Row {
                    Artwork(covers.getOrNull(2), 32.dp, corner = 0.dp)
                    Artwork(covers.getOrNull(3), 32.dp, corner = 0.dp)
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

    LazyColumn(state = viewModel.detailListState, modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item(key = "header") {
            Column(
                Modifier.fillMaxWidth().background(headerBrush())
                    .padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back) }
                    Spacer(Modifier.weight(1f))
                    HeaderIconButton(Icons.Filled.Edit, s.rename) { renaming = true }
                    Spacer(Modifier.width(8.dp))
                    HeaderIconButton(Icons.Filled.Delete, s.delete) { deleting = true }
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoverMosaic(tracks.mapNotNull { it.artworkUrl }.distinct().take(4))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            playlist.name, style = MaterialTheme.typography.headlineMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            s.trackCount(tracks.size), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryActionButton(
                        s.playAll, Icons.Filled.PlayArrow, Modifier.weight(1f),
                        enabled = tracks.isNotEmpty(),
                    ) { actions.play(tracks, 0) }
                    TonalActionButton(
                        s.shuffle, Icons.Filled.Shuffle, Modifier.weight(1f),
                        enabled = tracks.isNotEmpty(),
                    ) { actions.play(tracks.shuffled(), 0) }
                }
                Spacer(Modifier.height(10.dp))
                // Full width rows: half width labels clip at 360dp.
                TonalActionButton(s.addFromLibrary, Icons.Filled.Add, Modifier.fillMaxWidth()) {
                    picking = true
                }
                Spacer(Modifier.height(10.dp))
                TonalActionButton(
                    s.downloadPlaylist, Icons.Filled.Download, Modifier.fillMaxWidth(),
                    enabled = tracks.any { !it.isLocal },
                ) { actions.download(tracks.filter { !it.isLocal }) }
                Spacer(Modifier.height(10.dp))
                val exportContext = androidx.compose.ui.platform.LocalContext.current
                TonalActionButton(
                    s.sharePlaylist, Icons.Filled.Share, Modifier.fillMaxWidth(),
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
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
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
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = description, modifier = Modifier.size(20.dp),
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.outline,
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
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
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
        shape = RoundedCornerShape(24.dp),
    )
}
