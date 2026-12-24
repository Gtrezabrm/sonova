package app.unstream.android.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.Playlist
import app.unstream.android.core.Quality
import app.unstream.android.core.Source
import app.unstream.android.core.Track
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import app.unstream.android.R
import coil.compose.AsyncImage
import coil.request.ImageRequest

/** Cross-screen actions owned by the root: sheets, snackbar, playback. */
@Stable
class UiActions(
    val play: (List<Track>, Int) -> Unit,
    val download: (List<Track>) -> Unit,
    val trackMenu: (Track) -> Unit,
    val openCollection: (CollectionInfo) -> Unit,
    val toast: (String) -> Unit,
    val toastWithUndo: (String, () -> Unit) -> Unit = { message, _ -> toast(message) },
    val radio: (Track) -> Unit = {},
)

/** Premium waveform planet logo, same artwork as launcher and splash. */
@Composable
fun SonovaLogo(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.28f)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = "Sonova",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

/** Downsampled artwork. size() caps decode to roughly the shown box. */
@Composable
fun Artwork(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    round: Boolean = false,
) {
    val context = LocalContext.current
    val rawPx = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(48)
    // Two decode buckets so rows, cards and headers share cache entries.
    val px = when {
        rawPx <= 140 -> 144
        rawPx <= 260 -> 288
        else -> 640
    }
    val shape = if (round) CircleShape else RoundedCornerShape(corner)
    // Deterministic artwork-toned placeholder: every track gets its own
    // deep gradient from its identity, so lists have color presence even
    // before covers load or when a file has no cover at all.
    val seed = (url ?: "unstream").hashCode()
    val palette = listOf(
        Color(0xFF2E4A08) to Color(0xFF7FB069),
        Color(0xFF1D3557) to Color(0xFF5B9CFF),
        Color(0xFF4A1942) to Color(0xFFC86DD7),
        Color(0xFF5C2E0E) to Color(0xFFF2A65A),
        Color(0xFF0B3D3A) to Color(0xFF3EC6B8),
        Color(0xFF3D0B2E) to Color(0xFFE85D9E),
    )
    val (deep, bright) = palette[((seed % palette.size) + palette.size) % palette.size]
    Box(
        modifier = modifier.size(size).clip(shape)
            .background(Brush.linearGradient(listOf(deep, bright))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.MusicNote, contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(size * 0.42f),
        )
        if (!url.isNullOrBlank()) {
            val request = remember(url, px) {
                ImageRequest.Builder(context).data(url).size(px).crossfade(false).build()
            }
            AsyncImage(
                model = request, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

fun sourceColor(source: Source): Color = when (source) {
    Source.SPOTIFY -> Color(0xFF1DB954)
    Source.DEEZER -> Color(0xFFA238FF)
    Source.APPLE -> Color(0xFFFA2D48)
    Source.SOUNDCLOUD -> Color(0xFFFF5500)
    Source.YOUTUBE -> Color(0xFFFF0033)
    Source.LOCAL -> Color(0xFF8D9682)
}

@Composable
fun SourceBadge(source: Source, modifier: Modifier = Modifier) {
    val s = LocalStrings.current
    val dot = sourceColor(source)
    Surface(
        modifier = modifier, shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(5.dp))
            Text(
                s.sourceLabel(source), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PlayingBars(modifier: Modifier = Modifier, animated: Boolean = true) {
    val color = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "playingBars")
    Row(modifier, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(7, 13, 9).forEachIndexed { index, base ->
            val fraction by transition.animateFloat(
                initialValue = 0.45f, targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(420 + index * 130), RepeatMode.Reverse,
                ),
                label = "bar$index",
            )
            val height = if (animated) (base * fraction).dp else base.dp
            Box(Modifier.width(3.dp).height(height).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    showDownload: Boolean = true,
    showSourceBadge: Boolean = true,
    compact: Boolean = false,
    selected: Boolean? = null,
    selectionMode: Boolean = false,
    onSelectChange: ((Boolean) -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
) {
    val s = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val container = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.surfaceContainerLow
    val artworkSize = if (compact) 46.dp else 58.dp
    val artworkCorner = if (compact) 12.dp else 14.dp
    Surface(
        modifier = modifier.fillMaxWidth()
            .padding(horizontal = if (compact) 0.dp else 16.dp, vertical = 3.dp),
        shape = RoundedCornerShape(22.dp), color = container,
        shadowElevation = if (isCurrent) 3.dp else 1.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Row(
            modifier = Modifier
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick?.let {
                        { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() }
                    },
                )
                .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected != null && onSelectChange != null) {
                Checkbox(checked = selected, onCheckedChange = onSelectChange)
            }
            Box(contentAlignment = Alignment.Center) {
                Artwork(track.artworkUrl, artworkSize, corner = artworkCorner)
                if (isCurrent && isPlaying) {
                    Box(
                        Modifier.size(artworkSize).clip(RoundedCornerShape(artworkCorner))
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) { PlayingBars() }
                }
            }
            Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    s.artistDisplay(track.artists),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showSourceBadge && !selectionMode && !track.isLocal) {
                        SourceBadge(track.source)
                        Spacer(Modifier.width(8.dp))
                    }
                    if (track.durationSec != null && track.durationSec > 0) {
                        Text(
                            s.dur(track.durationSec), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (track.isLocal) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            s.onDisk, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (trailing != null) {
                trailing()
            } else if (!selectionMode) {
                if (showDownload && onDownload != null && !track.isLocal) {
                    Surface(
                        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.size(44.dp)
                            .semantics { role = Role.Button }
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDownload()
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.Download, contentDescription = s.download,
                                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                } else if (showDownload && track.isLocal) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Check, contentDescription = s.alreadyOnDisk,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (onLongClick != null) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
                            .semantics { role = Role.Button }
                            .clickable(onClick = onLongClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.MoreVert, contentDescription = s.more,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionCard(
    info: CollectionInfo,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.width(152.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(Modifier.padding(12.dp)) {
            Artwork(info.artworkUrl, 124.dp, corner = 18.dp, round = round)
            Spacer(Modifier.height(10.dp))
            Text(
                info.title, style = MaterialTheme.typography.titleSmall,
                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            val s = LocalStrings.current
            Text(
                s.subtitleDisplay(info.subtitle, info.kind, info.source),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 1, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            SourceBadge(info.source)
        }
    }
}

/** Full width row for category lists: artists, albums, playlists. */
@Composable
fun CollectionRow(
    info: CollectionInfo,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val s = LocalStrings.current
    Surface(
        modifier = modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .heightIn(min = 72.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                info.artworkUrl, 54.dp, corner = 14.dp,
                round = info.kind == CollectionInfo.Kind.ARTIST,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        info.title, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (info.verified) {
                        Spacer(Modifier.width(5.dp))
                        Icon(
                            Icons.Filled.Check, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                val subtitle = s.subtitleDisplay(info.subtitle, info.kind, info.source)
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            SourceBadge(info.source)
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, count: Int? = null) {
    val s = LocalStrings.current
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(4.dp).height(18.dp).clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(9.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                s.n(count), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(112.dp).clip(RoundedCornerShape(38.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            )
            SonovaLogo(92.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            title, style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            hint, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAction, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun ErrorState(message: String, hint: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val s = LocalStrings.current
    EmptyState(Icons.Filled.CloudOff, message, hint, modifier, s.tryAgain, onRetry)
}

/** Static skeleton: one shared alpha pulse, only while loading. */
@Composable
fun SkeletonRows(count: Int = 6, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "skeletonAlpha",
    )
    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha },
            ) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(54.dp).clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Box(
                            Modifier.width(150.dp).height(13.dp).clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        )
                        Spacer(Modifier.height(8.dp))
                        Box(
                            Modifier.width(95.dp).height(11.dp).clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PrimaryActionButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier.heightIn(min = 52.dp).clickable(enabled = enabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
        },
        shape = RoundedCornerShape(18.dp),
        color = if (enabled) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon, contentDescription = null, modifier = Modifier.size(21.dp),
                tint = if (enabled) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TonalActionButton(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.heightIn(min = 52.dp).clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (enabled) MaterialTheme.colorScheme.surfaceContainerHigh
        else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon, contentDescription = null, modifier = Modifier.size(20.dp),
                tint = if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetScaffold(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding().imePadding()
                .padding(horizontal = 20.dp).padding(bottom = 20.dp),
        ) {
            Text(
                title, style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
fun SheetRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    selected: Boolean = false,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .heightIn(min = 52.dp)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick),
        shape = if (selected) RoundedCornerShape(16.dp) else RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon, contentDescription = null, modifier = Modifier.size(21.dp),
                tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    label, style = MaterialTheme.typography.titleSmall,
                    color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Icon(
                    Icons.Filled.Check, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun QualitySheet(
    tracks: List<Track>,
    defaultQuality: Quality,
    onDismiss: () -> Unit,
    onPick: (Quality) -> Unit,
) {
    val s = LocalStrings.current
    val totalSec = remember(tracks) { tracks.sumOf { it.durationSec ?: 0 } }
    val onDisk = remember(tracks) { tracks.count { it.isLocal } }
    SheetScaffold(title = s.pickQuality, onDismiss = onDismiss) {
        if (tracks.size > 1) {
            Text(s.trackCount(tracks.size), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
        }
        if (onDisk > 0) {
            Text(
                if (onDisk == tracks.size) s.alreadyOnDisk
                else "${s.trackCount(onDisk)} · ${s.alreadyOnDisk}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
        }
        Quality.entries.forEach { quality ->
            val isDefault = quality == defaultQuality
            Surface(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onPick(quality) },
                shape = RoundedCornerShape(20.dp),
                color = if (isDefault) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.qualityLabel(quality), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            listOfNotNull(
                                s.qualityHint(quality),
                                s.sizeEstimate(totalSec, quality),
                            ).joinToString(" "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (isDefault) {
                            Text(
                                s.defaultMark, style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (isDefault) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun TrackMenuSheet(
    track: Track,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onRadio: () -> Unit = {},
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    SheetScaffold(title = track.title, onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artworkUrl, 56.dp, corner = 16.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    s.artistDisplay(track.artists),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    track.album?.takeIf { it.isNotBlank() },
                    track.releaseDate?.take(4)?.takeIf { it.length == 4 },
                    track.durationSec?.takeIf { it > 0 }?.let { s.dur(it) },
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        meta, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                SourceBadge(track.source)
            }
        }
        Spacer(Modifier.height(14.dp))
        if (track.isLocal) {
            SheetRow(Icons.Filled.Check, s.alreadyOnDisk) { onDismiss() }
        } else {
            SheetRow(Icons.Filled.Download, s.download) { onDownload() }
        }
        val statsStore = remember(context) {
            app.unstream.android.data.AppGraph.stats(context)
        }
        val stats by statsStore.stats.collectAsStateWithLifecycle()
        val isFavorite = stats[track.id]?.favorite == true
        SheetRow(
            if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            if (isFavorite) s.removeFavorite else s.addFavorite,
        ) {
            statsStore.toggleFavorite(track)
            onDismiss()
        }
        SheetRow(Icons.Filled.PlaylistAdd, s.addToPlaylist) { onAddToPlaylist() }
        SheetRow(Icons.Filled.PlayArrow, s.playNext) { onPlayNext() }
        SheetRow(Icons.Filled.QueueMusic, s.addToQueue) { onAddToQueue() }
        SheetRow(Icons.Filled.PlayArrow, s.startRadio) { onRadio() }
        SheetRow(Icons.Filled.Share, s.share) {
            val text = track.sourceUrl?.takeIf { it.isNotBlank() }
                ?: "${s.artistDisplay(track.artists)} - ${track.title}"
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT, text)
            }
            runCatching {
                context.startActivity(
                    android.content.Intent.createChooser(intent, s.share),
                )
            }
            onDismiss()
        }
    }
}

@Composable
fun AddToPlaylistSheet(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onPick: (Playlist) -> Unit,
    onCreateNew: () -> Unit,
) {
    val s = LocalStrings.current
    SheetScaffold(title = s.addToPlaylist, onDismiss = onDismiss) {
        SheetRow(Icons.Filled.Add, s.newPlaylist) { onCreateNew() }
        if (playlists.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(s.playlistsEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 380.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    SheetRow(
                        Icons.Filled.LibraryMusic, playlist.name,
                        subtitle = s.trackCount(playlist.trackIds.size),
                    ) { onPick(playlist) }
                }
            }
        }
    }
}

/** Soft accent wash for headers. Static gradient, no blur. */
@Composable
fun headerBrush(): Brush {
    val primary = MaterialTheme.colorScheme.primary
    val background = MaterialTheme.colorScheme.background
    val secondary = MaterialTheme.colorScheme.secondary
    // Dark headers get a calmer wash so the lime never turns neon
    // behind titles; light headers keep the richer tint.
    val dark = background.luminance() < 0.5f
    return remember(primary, secondary, background) {
        Brush.linearGradient(
            listOf(
                primary.copy(alpha = if (dark) 0.18f else 0.34f),
                secondary.copy(alpha = if (dark) 0.08f else 0.16f),
                background,
            ),
        )
    }
}
