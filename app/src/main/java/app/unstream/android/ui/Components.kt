package app.unstream.android.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.unstream.android.R
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.Playlist
import app.unstream.android.core.Quality
import app.unstream.android.core.Source
import app.unstream.android.core.Track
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

/** Premium waveform orb logo, same artwork as launcher and splash. */
@Composable
fun SonovaLogo(size: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        modifier = modifier.size(size)
            .shadow(size * 0.10f, shape, clip = false)
            .clip(shape),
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

/** Downsampled artwork with a deterministic gradient placeholder. */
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
        Color(0xFF2B2358) to Color(0xFF8B7BFF),
    )
    val (deep, bright) = palette[((seed % palette.size) + palette.size) % palette.size]
    Box(
        modifier = modifier.size(size).clip(shape)
            .background(Brush.linearGradient(listOf(deep, bright))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.MusicNote, contentDescription = null,
            tint = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(size * 0.42f),
        )
        if (!url.isNullOrBlank()) {
            val request = remember(url, px) {
                ImageRequest.Builder(context).data(url).size(px).crossfade(true).build()
            }
            AsyncImage(
                model = request, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            )
        }
        // Glass gloss: a soft highlight on top and a deeper bottom edge so
        // covers read as physical tiles instead of flat stickers.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.14f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.18f),
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().border(
                1.dp, Color.White.copy(alpha = 0.10f), shape,
            ),
        )
    }
}

fun sourceColor(source: Source): Color = when (source) {
    Source.SPOTIFY -> Color(0xFF1DB954)
    Source.DEEZER -> Color(0xFFA238FF)
    Source.APPLE -> Color(0xFFFA2D48)
    Source.SOUNDCLOUD -> Color(0xFFFF5500)
    Source.YOUTUBE -> Color(0xFFFF0033)
    Source.LOCAL -> Color(0xFF8D9682)
    Source.RADIO -> Color(0xFF00B8A9)
}

@Composable
fun SourceBadge(source: Source, modifier: Modifier = Modifier) {
    val s = LocalStrings.current
    val dot = sourceColor(source)
    Surface(
        modifier = modifier, shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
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
    Row(modifier, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.5.dp)) {
        listOf(7, 14, 10, 16).forEachIndexed { index, base ->
            val fraction by transition.animateFloat(
                initialValue = 0.4f, targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(420 + (index % 3) * 130), RepeatMode.Reverse,
                ),
                label = "bar$index",
            )
            val height = if (animated) (base * fraction).dp else base.dp
            Box(
                Modifier.width(3.dp).height(height).clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
    }
}

/** Pulsing red LIVE pill for radio playback. */
@Composable
fun LiveBadge(modifier: Modifier = Modifier, label: String = LocalStrings.current.live) {
    val transition = rememberInfiniteTransition(label = "livePulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "liveDot",
    )
    Surface(
        modifier = modifier, shape = RoundedCornerShape(50),
        color = Color(0xFFFF3B4E).copy(alpha = 0.16f),
        border = BorderStroke(1.dp, Color(0xFFFF3B4E).copy(alpha = 0.45f)),
    ) {
        Row(
            Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(7.dp).clip(CircleShape)
                    .background(Color(0xFFFF3B4E).copy(alpha = alpha)),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label, style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFF5C6B), fontWeight = FontWeight.Bold, maxLines = 1,
            )
        }
    }
}

/** Vibrant gradient shortcut card used on the home hero. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiscoverActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    colors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 17.dp)
    val haptics = LocalHapticFeedback.current
    val blob = MaterialShapes.Flower.toShape()
    Box(
        modifier = modifier
            .pressScale(interaction, 0.96f)
            .shadow(6.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(12.dp),
    ) {
        // Organic MaterialShapes bloom tucked into the corner.
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 18.dp, y = (-18).dp).size(96.dp)
                .graphicsLayer { rotationZ = 18f; alpha = 0.24f }
                .background(Brush.radialGradient(listOf(Color.White, Color.Transparent)), blob),
        )
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(13.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                title, style = MaterialTheme.typography.titleSmall,
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle, style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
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
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(
        interaction,
        rest = if (compact) 20.dp else 24.dp,
        pressed = if (compact) 14.dp else 17.dp,
    )
    val fill = if (isCurrent) {
        Brush.horizontalGradient(
            listOf(
                scheme.primaryContainer,
                lerp(scheme.primaryContainer, scheme.secondaryContainer, 0.55f),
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
    val artworkSize = if (compact) 42.dp else 50.dp
    val artworkCorner = if (compact) 12.dp else 14.dp
    Box(
        modifier = modifier.fillMaxWidth()
            .padding(horizontal = if (compact) 0.dp else 14.dp, vertical = 2.dp)
            .pressScale(interaction, 0.98f)
            .shadow(if (isCurrent) 8.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                if (isCurrent) scheme.primary.copy(alpha = 0.55f)
                else scheme.outlineVariant.copy(alpha = 0.42f),
                shape,
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick?.let {
                    { haptics.performHapticFeedback(HapticFeedbackType.LongPress); it() }
                },
            )
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected != null && onSelectChange != null) {
                Checkbox(checked = selected, onCheckedChange = onSelectChange)
            }
            Box(contentAlignment = Alignment.Center) {
                Artwork(track.artworkUrl, artworkSize, corner = artworkCorner)
                if (isCurrent && isPlaying) {
                    Box(
                        Modifier.size(artworkSize).clip(RoundedCornerShape(artworkCorner))
                            .background(Color.Black.copy(alpha = 0.52f)),
                        contentAlignment = Alignment.Center,
                    ) { PlayingBars() }
                }
            }
            Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) scheme.onPrimaryContainer else scheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isCurrent && track.isRadio) {
                            listOfNotNull(track.album, s.artistDisplay(track.artists))
                                .firstOrNull { it.isNotBlank() } ?: ""
                        } else {
                            s.artistDisplay(track.artists)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (track.isLocal) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            s.onDisk, style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (track.durationSec != null && track.durationSec > 0) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            s.dur(track.durationSec), style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (showSourceBadge && !selectionMode && !track.isLocal) {
                        Spacer(Modifier.width(6.dp))
                        SourceBadge(track.source)
                    }
                }
            }
            if (trailing != null) {
                trailing()
            } else if (!selectionMode) {
                if (showDownload && onDownload != null && !track.isLocal && !track.isRadio) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape)
                            .background(scheme.surfaceContainerHighest.copy(alpha = 0.85f))
                            .semantics { role = Role.Button }
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDownload()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Download, contentDescription = s.download,
                            tint = scheme.primary, modifier = Modifier.size(19.dp),
                        )
                    }
                } else if (showDownload && track.isLocal) {
                    Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Check, contentDescription = s.alreadyOnDisk,
                            tint = scheme.primary, modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (onLongClick != null) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .semantics { role = Role.Button }
                            .clickable(onClick = onLongClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.MoreVert, contentDescription = s.more,
                            tint = scheme.onSurfaceVariant,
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
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 17.dp)
    Box(
        modifier = modifier.width(140.dp)
            .pressScale(interaction, 0.96f)
            .shadow(3.dp, shape, clip = false)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(scheme.surfaceContainerHigh, scheme.surfaceContainerLow),
                ),
            )
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.42f), shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(9.dp),
    ) {
        Column {
            Artwork(info.artworkUrl, 122.dp, corner = 18.dp, round = round)
            Spacer(Modifier.height(6.dp))
            Text(
                info.title, style = MaterialTheme.typography.titleSmall,
                minLines = 1, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val s = LocalStrings.current
            val subtitle = s.subtitleDisplay(info.subtitle, info.kind, info.source)
            if (subtitle.isNotBlank() && !subtitle.equals(s.sourceLabel(info.source), ignoreCase = true)) {
                Spacer(Modifier.height(1.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    minLines = 1, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(5.dp))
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
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 17.dp)
    Box(
        modifier = modifier.fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp)
            .heightIn(min = 64.dp)
            .pressScale(interaction, 0.98f)
            .shadow(2.dp, shape, clip = false)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        scheme.surfaceContainerLow.copy(alpha = 0.95f),
                        scheme.surfaceContainerLow.copy(alpha = 0.8f),
                    ),
                ),
            )
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.42f), shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                info.artworkUrl, 50.dp, corner = 14.dp,
                round = info.kind == CollectionInfo.Kind.ARTIST,
            )
            Spacer(Modifier.width(13.dp))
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
                            tint = scheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                val subtitle = s.subtitleDisplay(info.subtitle, info.kind, info.source)
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle, style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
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
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(5.dp).height(20.dp).clip(RoundedCornerShape(3.dp))
                .background(
                    Brush.verticalGradient(listOf(scheme.primary, scheme.tertiary)),
                ),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            title, style = MaterialTheme.typography.titleLargeEmphasized,
            color = scheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = scheme.surfaceContainerHigh.copy(alpha = 0.85f),
            ) {
                Text(
                    s.n(count), style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "emptyState")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(38000, easing = LinearEasing)),
        label = "emptySpin",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.94f, targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(3200), RepeatMode.Reverse),
        label = "emptyBreathe",
    )
    val bloom = MaterialShapes.Flower.toShape()
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(120.dp)
                    .graphicsLayer {
                        rotationZ = spin
                        scaleX = breathe
                        scaleY = breathe
                        alpha = 0.26f
                    }
                    .background(
                        Brush.linearGradient(
                            listOf(scheme.primary, scheme.tertiary, scheme.secondary),
                        ),
                        bloom,
                    ),
            )
            Box(
                Modifier.size(94.dp).clip(RoundedCornerShape(32.dp))
                    .background(scheme.surfaceContainerHigh.copy(alpha = 0.72f))
                    .border(
                        1.dp, scheme.primary.copy(alpha = 0.25f), RoundedCornerShape(32.dp),
                    ),
            )
            SonovaLogo(80.dp)
            Box(
                Modifier.align(Alignment.BottomEnd).offsetInBox(0.dp, 0.dp).size(36.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            title, style = MaterialTheme.typography.titleLargeEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            hint, style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAction,
                shapes = ButtonDefaults.shapes(
                    shape = RoundedCornerShape(24.dp),
                    pressedShape = RoundedCornerShape(14.dp),
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    actionLabel, style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Tiny layout helper so the badge sits at the orb's bottom corner. */
private fun Modifier.offsetInBox(x: Dp, y: Dp): Modifier = this.offset(x = x, y = y)

@Composable
fun ErrorState(message: String, hint: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val s = LocalStrings.current
    EmptyState(Icons.Filled.CloudOff, message, hint, modifier, s.tryAgain, onRetry)
}

/** Static skeleton: one shared alpha pulse, only while loading. */
@Composable
fun SkeletonRows(count: Int = 6, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.4f, targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "skeletonAlpha",
    )
    Column(modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) {
            Box(
                Modifier.fillMaxWidth().height(78.dp).clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                scheme.surfaceContainerLow,
                                scheme.surfaceContainerHigh,
                                scheme.surfaceContainerLow,
                            ),
                        ),
                    )
                    .graphicsLayer { this.alpha = alpha }
                    .padding(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(54.dp).clip(RoundedCornerShape(16.dp))
                            .background(scheme.surfaceContainerHighest),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Box(
                            Modifier.width(150.dp).height(13.dp).clip(RoundedCornerShape(6.dp))
                                .background(scheme.surfaceContainerHighest),
                        )
                        Spacer(Modifier.height(9.dp))
                        Box(
                            Modifier.width(95.dp).height(11.dp).clip(RoundedCornerShape(6.dp))
                                .background(scheme.surfaceContainerHighest),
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
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 16.dp)
    Box(
        modifier = modifier.heightIn(min = 48.dp)
            .pressScale(interaction, 0.96f)
            .shadow(if (enabled) 6.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(
                if (enabled) {
                    Brush.linearGradient(
                        listOf(scheme.primary, lerp(scheme.primary, scheme.secondary, 0.45f)),
                    )
                } else {
                    Brush.linearGradient(
                        listOf(scheme.surfaceContainerHighest, scheme.surfaceContainerHighest),
                    )
                },
            )
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.16f else 0f), shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon, contentDescription = null, modifier = Modifier.size(21.dp),
                tint = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(9.dp))
            Text(
                label, style = MaterialTheme.typography.labelLargeEmphasized,
                fontWeight = FontWeight.Bold,
                color = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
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
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 16.dp)
    Box(
        modifier = modifier.heightIn(min = 48.dp)
            .pressScale(interaction, 0.96f)
            .shadow(if (enabled) 2.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.94f))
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
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                icon, contentDescription = null, modifier = Modifier.size(20.dp),
                tint = if (enabled) scheme.primary
                else scheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label, style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (enabled) scheme.onSurface
                else scheme.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetScaffold(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
    ) {
        Column(
            Modifier.heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding().imePadding()
                .padding(horizontal = 20.dp).padding(bottom = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.width(5.dp).height(22.dp).clip(RoundedCornerShape(3.dp))
                        .background(Brush.verticalGradient(listOf(scheme.primary, scheme.tertiary))),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    title, style = MaterialTheme.typography.titleLargeEmphasized,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(16.dp))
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
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 22.dp, pressed = 15.dp)
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .heightIn(min = 48.dp)
            .pressScale(interaction, 0.98f)
            .shadow(if (selected) 3.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(
                if (selected) scheme.primaryContainer.copy(alpha = 0.92f)
                else scheme.surfaceContainerHigh.copy(alpha = 0.9f),
            )
            .border(
                1.dp,
                if (selected) scheme.primary.copy(alpha = 0.5f)
                else scheme.outlineVariant.copy(alpha = 0.35f),
                shape,
            )
            .semantics { role = Role.Button }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(
                    if (danger) scheme.errorContainer
                    else if (selected) scheme.primary.copy(alpha = 0.22f)
                    else scheme.primaryContainer.copy(alpha = 0.7f),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon, contentDescription = null, modifier = Modifier.size(19.dp),
                    tint = if (danger) scheme.error else scheme.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    label, style = MaterialTheme.typography.titleSmall,
                    color = if (danger) scheme.error else scheme.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle, style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(scheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check, contentDescription = null,
                        tint = scheme.onPrimary, modifier = Modifier.size(15.dp),
                    )
                }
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
    val scheme = MaterialTheme.colorScheme
    val totalSec = remember(tracks) { tracks.sumOf { it.durationSec ?: 0 } }
    val onDisk = remember(tracks) { tracks.count { it.isLocal } }
    SheetScaffold(title = s.pickQuality, onDismiss = onDismiss) {
        if (tracks.size > 1) {
            Text(s.trackCount(tracks.size), color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
        }
        if (onDisk > 0) {
            Text(
                if (onDisk == tracks.size) s.alreadyOnDisk
                else "${s.trackCount(onDisk)} · ${s.alreadyOnDisk}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.primary,
            )
            Spacer(Modifier.height(10.dp))
        }
        Quality.entries.forEach { quality ->
            val isDefault = quality == defaultQuality
            val shape = RoundedCornerShape(22.dp)
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    .shadow(if (isDefault) 4.dp else 0.dp, shape, clip = false)
                    .clip(shape)
                    .background(
                        if (isDefault) scheme.primaryContainer.copy(alpha = 0.9f)
                        else scheme.surfaceContainerHigh.copy(alpha = 0.9f),
                    )
                    .border(
                        1.dp,
                        if (isDefault) scheme.primary.copy(alpha = 0.45f)
                        else scheme.outlineVariant.copy(alpha = 0.35f),
                        shape,
                    )
                    .clickable { onPick(quality) }
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.qualityLabel(quality), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            listOfNotNull(
                                s.qualityHint(quality),
                                s.sizeEstimate(totalSec, quality),
                            ).joinToString(" "),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        if (isDefault) {
                            Text(
                                s.defaultMark, style = MaterialTheme.typography.labelMedium,
                                color = scheme.primary,
                            )
                        }
                    }
                    if (isDefault) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = scheme.primary)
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
    val scheme = MaterialTheme.colorScheme
    SheetScaffold(title = track.title, onDismiss = onDismiss) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(scheme.surfaceContainerHigh.copy(alpha = 0.85f))
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(track.artworkUrl, 62.dp, corner = 18.dp)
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
                            color = scheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    SourceBadge(track.source)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (track.isLocal) {
            SheetRow(Icons.Filled.Check, s.alreadyOnDisk) { onDismiss() }
        } else if (!track.isRadio) {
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
        if (!track.isRadio) {
            SheetRow(Icons.Filled.PlaylistAdd, s.addToPlaylist) { onAddToPlaylist() }
            SheetRow(Icons.Filled.PlayArrow, s.playNext) { onPlayNext() }
            SheetRow(Icons.Filled.QueueMusic, s.addToQueue) { onAddToQueue() }
            SheetRow(Icons.Filled.PlayArrow, s.startRadio) { onRadio() }
        }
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
    val scheme = MaterialTheme.colorScheme
    val primary = scheme.primary
    val secondary = scheme.secondary
    val tertiary = scheme.tertiary
    val background = scheme.background
    val dark = background.luminance() < 0.5f
    return remember(primary, secondary, tertiary, background) {
        // Starts at the plain background so the bar above headers and
        // scrolled content meet the wash without a seam.
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to background,
                0.07f to lerp(background, primary, if (dark) 0.26f else 0.20f),
                0.45f to lerp(background, tertiary, if (dark) 0.10f else 0.08f),
                0.85f to lerp(background, secondary, if (dark) 0.06f else 0.06f),
                1.0f to background,
            ),
            startY = 0f,
            endY = 1280f,
        )
    }
}
