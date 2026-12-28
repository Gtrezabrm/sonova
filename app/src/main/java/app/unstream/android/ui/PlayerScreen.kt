package app.unstream.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.unstream.android.core.PlayerController
import app.unstream.android.core.PlayerState
import app.unstream.android.core.RepeatMode
import app.unstream.android.core.Track
import app.unstream.android.data.AppGraph
import app.unstream.android.player.AudioEffects
import app.unstream.android.player.EqPreset
import app.unstream.android.player.PlayerGraph
import app.unstream.android.player.StreamResolver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Collects player state here so position ticks never recompose the root. */
@Composable
fun MiniPlayer(
    controller: PlayerController,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val progress by controller.progress.collectAsStateWithLifecycle()
    MiniPlayerContent(
        state = state, progress = progress, onOpen = onOpen,
        onToggle = { controller.toggle() }, onNext = { controller.next() },
        onPrevious = { controller.previous() },
        onDismiss = { controller.stop() },
        modifier = modifier,
    )
}

@Composable
private fun MiniPlayerContent(
    state: PlayerState,
    progress: app.unstream.android.core.PlaybackProgress,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val track = state.current ?: return
    val isRadio = track.isRadio
    val liveTitle = if (isRadio) state.liveTitle?.takeIf { it.isNotBlank() } else null
    val liveArtist = if (isRadio) state.liveArtist?.takeIf { it.isNotBlank() } else null
    val displayTitle = liveTitle ?: track.title
    val displaySubtitle = if (isRadio && liveTitle != null) {
        listOfNotNull(liveArtist, track.title).joinToString(" · ")
    } else {
        s.artistDisplay(track.artists)
    }
    val liveDuration = progress.durationMs.takeIf { it > 0 } ?: state.durationMs
    val fraction = if (liveDuration > 0) {
        (progress.positionMs.toFloat() / liveDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .pointerInput(Unit) {
                var dragged = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragged = 0f },
                    onHorizontalDrag = { _, amount -> dragged += amount },
                    onDragEnd = {
                        // Swipe the mini player away to stop and clear.
                        if (kotlin.math.abs(dragged) > 140f) {
                            haptics.performHapticFeedback(
                                HapticFeedbackType.LongPress,
                            )
                            onDismiss()
                        }
                    },
                )
            }
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column {
            Row(
                Modifier.padding(start = 6.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Artwork(track.artworkUrl, 44.dp, corner = 12.dp)
                    if (state.isBuffering) {
                        Box(
                            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            WavyCircularProgress(size = 24.dp)
                        }
                    }
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            displayTitle, style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isRadio) {
                            Spacer(Modifier.width(6.dp))
                            LiveBadge()
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        displaySubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                // Media controls stay LTR in Persian mode so skip points forward.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (androidx.compose.ui.platform.LocalConfiguration.current
                                .screenWidthDp >= 390
                        ) {
                            PlayerIconButton(Icons.Filled.SkipPrevious, s.previous, size = 38) {
                                onPrevious()
                            }
                        }
                        PlayerIconButton(
                            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (state.isPlaying) s.pause else s.play,
                            filled = true, size = 40,
                        ) { onToggle() }
                        PlayerIconButton(Icons.Filled.SkipNext, s.next, size = 38) { onNext() }
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                if (isRadio) {
                    RadioLiveStrip()
                } else {
                    WavyLinearProgress(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }
        }
    }
}

/** Collects player state here so position ticks stay inside the player. */
@Composable
fun PlayerScreen(
    controller: PlayerController,
    viewModel: PlayerViewModel,
    lyricsState: LyricsUiState,
    onClose: () -> Unit,
    onDownload: (Track) -> Unit,
    onToast: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val progress by controller.progress.collectAsStateWithLifecycle()
    PlayerScreenContent(state, progress, controller, viewModel, lyricsState, onClose, onDownload, onToast, modifier)
}

@Composable
private fun PlayerScreenContent(
    state: PlayerState,
    progress: app.unstream.android.core.PlaybackProgress,
    controller: PlayerController,
    viewModel: PlayerViewModel,
    lyricsState: LyricsUiState,
    onClose: () -> Unit,
    onDownload: (Track) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val track = state.current
    val isRadio = track?.isRadio == true
    val liveTitle = if (isRadio) state.liveTitle?.takeIf { it.isNotBlank() } else null
    val liveArtist = if (isRadio) state.liveArtist?.takeIf { it.isNotBlank() } else null
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showEq by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    var sleepChoice by remember { mutableIntStateOf(0) }
    var dismissedError by remember { mutableStateOf<String?>(null) }
    var seekFlash by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val latestState by rememberUpdatedState(state)
    LaunchedEffect(seekFlash) {
        if (seekFlash != null) { delay(650); seekFlash = null }
    }
    // Sleep countdown ticks once a minute, not with the position ticker.
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.sleepTimerEndMs) {
        while (state.sleepTimerEndMs != null) {
            nowMs = System.currentTimeMillis()
            delay(20_000)
        }
    }

    LaunchedEffect(track?.id, track?.isRadio, liveTitle, liveArtist, showLyrics) {
        if (!showLyrics || track == null) return@LaunchedEffect
        // Radio lyrics need the song currently on air; wait for the
        // station's ICY announcement before asking the lyrics services.
        if (track.isRadio && liveTitle == null) return@LaunchedEffect
        viewModel.loadLyrics(track, liveArtist = liveArtist, liveTitle = liveTitle)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(headerBrush())) {
    PlayerBackdrop(Modifier.fillMaxSize())
    val paneHeight = (maxHeight * 0.40f).coerceIn(200.dp, 380.dp)
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp).padding(top = 10.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                PlayerIconButton(Icons.Filled.KeyboardArrowDown, s.close, size = 46) { onClose() }
            }
            Text(
                s.nowPlaying, style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (track != null) SourceBadge(track.source)
            }
        }

        if (track == null) {
            Spacer(Modifier.height(80.dp))
            EmptyState(Icons.Filled.QueueMusic, s.queueEmpty, s.libraryEmptyHint)
            return@Column
        }

        Spacer(Modifier.height(14.dp))
        if (showLyrics) {
            LyricsPane(
                state = lyricsState,
                positionMs = progress.positionMs,
                onRetry = {
                    viewModel.loadLyrics(
                        track, force = true,
                        liveArtist = liveArtist, liveTitle = liveTitle,
                    )
                },
                onSeek = { controller.seekTo(it) },
                isRadio = track.isRadio,
                waitingForSong = track.isRadio && liveTitle == null,
                modifier = Modifier.height(paneHeight).fillMaxWidth(),
            )
        } else {
            val scale by animateFloatAsState(
                targetValue = if (state.isPlaying) 1f else 0.93f,
                animationSpec = tween(320), label = "artworkScale",
            )
            val glowTransition = rememberInfiniteTransition(label = "artGlow")
            val glowPulse by glowTransition.animateFloat(
                initialValue = 0.9f, targetValue = 1.12f,
                animationSpec = infiniteRepeatable(
                    tween(4200, easing = FastOutSlowInEasing), AnimRepeatMode.Reverse,
                ),
                label = "artGlowPulse",
            )
            Box(
                Modifier.height(paneHeight).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(paneHeight * 0.88f)
                        .graphicsLayer {
                            scaleX = glowPulse
                            scaleY = glowPulse
                            alpha = if (state.isPlaying) 0.36f else 0.2f
                        }
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f),
                                    Color.Transparent,
                                ),
                            ),
                            CircleShape,
                        ),
                )
                Surface(
                    shape = RoundedCornerShape(36.dp),
                    shadowElevation = 18.dp,
                    modifier = Modifier.height(paneHeight).aspectRatio(1f).scale(scale)
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { offset ->
                                // Double tap sides seek, like every good player.
                                val forward = offset.x > size.width / 2
                                val delta = if (forward) 10_000L else -10_000L
                                controller.seekTo(
                                    (progress.positionMs + delta)
                                        .coerceIn(0L, latestState.durationMs.coerceAtLeast(0L)),
                                )
                                seekFlash = if (forward) "+10" else "-10"
                            })
                        }
                        .pointerInput(Unit) {
                            var dragged = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dragged = 0f },
                                onHorizontalDrag = { _, amount -> dragged += amount },
                                onDragEnd = {
                                    when {
                                        dragged < -70f -> controller.next()
                                        dragged > 70f -> controller.previous()
                                    }
                                },
                            )
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Artwork(track.artworkUrl, paneHeight, corner = 36.dp, modifier = Modifier.fillMaxSize())
                        if (state.isBuffering) {
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(36.dp))
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    WavyCircularProgress(size = 44.dp)
                                    Spacer(Modifier.height(12.dp))
                                    val resolveProgress by StreamResolver.progress
                                        .collectAsStateWithLifecycle()
                                    Text(
                                        resolveProgress.ifBlank { s.buffering },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        seekFlash?.let { flash ->
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                            ) {
                                Text(
                                    flash, style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        if (track.isRadio) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveBadge()
                Spacer(Modifier.width(8.dp))
                Text(
                    track.title, style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(
            when {
                !track.isRadio -> track.title
                liveTitle != null -> liveTitle
                else -> track.title
            },
            style = MaterialTheme.typography.headlineMediumEmphasized,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    !track.isRadio -> s.artistDisplay(track.artists)
                    liveTitle != null -> liveArtist ?: s.radioPlaying
                    else -> s.radioWaitingInfo
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!track.isRadio) {
                Spacer(Modifier.width(10.dp))
                Text(
                    if (track.isLocal) s.onDisk else s.online,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        val albumLine = listOfNotNull(
            track.album?.takeIf { it.isNotBlank() },
            track.releaseDate?.take(4)?.takeIf { it.length == 4 },
        ).joinToString(" · ")
        if (albumLine.isNotEmpty() && (!track.isRadio || liveTitle == null)) {
            Spacer(Modifier.height(3.dp))
            Text(
                albumLine, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }

        val error = state.errorMessage
        if (!error.isNullOrBlank() && error != dismissedError) {
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        s.playbackErrorMessage(error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            s.retry, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    dismissedError = error
                                    if (state.queue.isNotEmpty() && state.index >= 0) {
                                        controller.play(state.queue, state.index)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                        if (state.index < state.queue.lastIndex) {
                            Text(
                                s.next, style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        dismissedError = error
                                        controller.next()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                        Text(
                            s.close, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable { dismissedError = error }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        // Slider, times and transport are one media unit and stay LTR even
        // in Persian mode, so previous and next point the way they move.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column {
        if (track.isRadio) {
            // Live radio cannot be seeked: show a live strip and state
            // instead of a dead slider with meaningless timestamps.
            Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                RadioLiveStrip()
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    LiveBadge()
                    Spacer(Modifier.width(9.dp))
                    Text(
                        if (state.isBuffering) s.buffering else s.radioPlaying,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.isBuffering) {
                        WavyCircularProgress(size = 20.dp)
                    } else {
                        PlayingBars()
                    }
                }
            }
        } else {
        val duration = (progress.durationMs.takeIf { it > 0 } ?: state.durationMs).coerceAtLeast(0L)
        val position = scrubbing?.let { (it * duration).toLong() } ?: progress.positionMs
        Slider(
            value = if (duration > 0) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f,
            onValueChange = { scrubbing = it },
            onValueChangeFinished = {
                scrubbing?.let { controller.seekTo((it * duration).toLong()) }
                scrubbing = null
            },
            enabled = duration > 0,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(s.ms(position), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.weight(1f))
            if (state.isBuffering) {
                WavyCircularProgress(size = 18.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    s.buffering, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                s.ms(duration), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            PlayerIconButton(
                Icons.Filled.Shuffle, s.shuffle, size = 46,
                active = state.shuffle,
            ) {
                controller.setShuffle(!state.shuffle)
                onToast(if (state.shuffle) s.shuffleOff else s.shuffleOn)
            }
            PlayerIconButton(
                Icons.Filled.SkipPrevious, s.previous, size = 54,
                enabled = state.index > 0 || progress.positionMs > 3_000 || state.repeat != RepeatMode.OFF,
            ) { controller.previous() }
            PlayerIconButton(
                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (state.isPlaying) s.pause else s.play,
                filled = true, size = 72,
            ) { controller.toggle() }
            PlayerIconButton(
                Icons.Filled.SkipNext, s.next, size = 54,
                enabled = state.index < state.queue.lastIndex || state.repeat != RepeatMode.OFF,
            ) { controller.next() }
            PlayerIconButton(
                if (state.repeat == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                when (state.repeat) {
                    RepeatMode.OFF -> s.repeatOff
                    RepeatMode.ALL -> s.repeatAll
                    RepeatMode.ONE -> s.repeatOne
                },
                size = 46, active = state.repeat != RepeatMode.OFF,
            ) {
                controller.cycleRepeat()
                onToast(
                    when (state.repeat) {
                        RepeatMode.OFF -> s.repeatAll
                        RepeatMode.ALL -> s.repeatOne
                        RepeatMode.ONE -> s.repeatOff
                    },
                )
            }
        }
        }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerTool(Icons.Filled.Subtitles, s.lyrics, active = showLyrics) { showLyrics = !showLyrics }
            PlayerTool(Icons.Filled.QueueMusic, s.queue) { showQueue = true }
            PlayerTool(Icons.Filled.Speed, "\u2066${trimSpeed(state.speed)}x\u2069") { showSpeed = true }
            val sleepLeft = state.sleepTimerEndMs?.let {
                ((it - nowMs) / 60_000L).coerceAtLeast(0L)
            }
            PlayerTool(
                Icons.Filled.Bedtime,
                when {
                    sleepLeft != null -> "${s.n(sleepLeft)} ${s.sleepMinutesLeft}"
                    sleepChoice == -1 -> s.sleepEndOfTrack
                    else -> s.sleepTimer
                },
                active = state.sleepTimerEndMs != null || sleepChoice == -1,
            ) { showSleep = true }
            when {
                track.isLocal -> PlayerTool(Icons.Filled.Download, s.alreadyOnDisk, active = true) {
                    onToast(s.alreadyOnDisk)
                }
                track.isRadio -> PlayerTool(Icons.Filled.Radio, s.radioPlaying, active = true) {
                    onToast(s.radioPlaying)
                }
                else -> PlayerTool(Icons.Filled.Download, s.download) { onDownload(track) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statsStore = remember(context) { AppGraph.stats(context) }
            val stats by statsStore.stats.collectAsStateWithLifecycle()
            val isFavorite = stats[track.id]?.favorite == true
            PlayerTool(
                if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                if (isFavorite) s.removeFavorite else s.addFavorite,
                active = isFavorite,
            ) {
                val nowFavorite = statsStore.toggleFavorite(track)
                onToast(if (nowFavorite) s.addFavorite else s.removeFavorite)
            }
            val effects by AudioEffects.state.collectAsStateWithLifecycle()
            PlayerTool(
                Icons.Filled.Equalizer, s.equalizer,
                active = effects.eqPreset != EqPreset.FLAT || effects.loudnessOn,
            ) { showEq = true }
            PlayerTool(Icons.Filled.Share, s.share) {
                val text = track.sourceUrl?.takeIf { it.isNotBlank() }
                    ?: "${s.artistDisplay(track.artists)} - ${track.title}"
                val intent = android.content.Intent(
                    android.content.Intent.ACTION_SEND,
                ).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                runCatching {
                    context.startActivity(
                        android.content.Intent.createChooser(intent, s.share),
                    )
                }
            }
        }
    }
    }
    }

    if (showQueue) {
        QueueSheet(
            state = state, controller = controller, onDismiss = { showQueue = false },
        )
    }
    if (showSpeed) {
        SheetScaffold(title = s.speed, onDismiss = { showSpeed = false }) {
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                SheetRow(
                    Icons.Filled.Speed, "\u2066${trimSpeed(speed)}x\u2069",
                    selected = kotlin.math.abs(state.speed - speed) < 0.01f,
                ) {
                    controller.setSpeed(speed)
                    showSpeed = false
                }
            }
        }
    }
    if (showEq) {
        val effects by AudioEffects.state.collectAsStateWithLifecycle()
        SheetScaffold(title = s.equalizer, onDismiss = { showEq = false }) {
            EqPreset.entries.forEach { preset ->
                SheetRow(
                    Icons.Filled.Equalizer, preset.label,
                    selected = effects.eqPreset == preset,
                ) { AudioEffects.setPreset(preset) }
            }
            SheetRow(
                Icons.Filled.Equalizer, s.loudness,
                selected = effects.loudnessOn,
            ) { AudioEffects.setLoudness(!effects.loudnessOn) }
        }
    }
    if (showSleep) {
        SheetScaffold(title = s.sleepTimer, onDismiss = { showSleep = false }) {
            SheetRow(
                Icons.Filled.Bedtime, s.sleepOff,
                selected = state.sleepTimerEndMs == null && sleepChoice == 0,
            ) {
                sleepChoice = 0
                controller.setSleepTimer(null)
                showSleep = false
            }
            SheetRow(
                Icons.Filled.Bedtime, s.sleepEndOfTrack,
                selected = sleepChoice == -1,
            ) {
                // Remaining time of this track, then let it finish.
                val remaining = ((state.durationMs - state.positionMs) / 60_000L)
                    .toInt().coerceAtLeast(1)
                sleepChoice = -1
                PlayerGraph.setSleepTimer(context, remaining, finishCurrentTrack = true)
                showSleep = false
            }
            listOf(15, 30, 45, 60).forEach { minutes ->
                SheetRow(
                    Icons.Filled.Bedtime,
                    if (s.fa) "${s.n(minutes)} دقیقه" else "$minutes min",
                    selected = sleepChoice == minutes && state.sleepTimerEndMs != null,
                ) {
                    sleepChoice = minutes
                    controller.setSleepTimer(minutes)
                    showSleep = false
                }
            }
        }
    }
}

private fun trimSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    description: String,
    size: Int,
    filled: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    // Expressive press: the circle squeezes into a soft squircle and dips.
    val shape = rememberPressShape(
        interaction,
        rest = (size * 0.5f).dp,
        pressed = (size * 0.34f).dp,
    )
    val fill = when {
        filled -> Brush.linearGradient(
            listOf(scheme.primary, lerp(scheme.primary, scheme.secondary, 0.6f)),
        )
        active -> Brush.linearGradient(
            listOf(scheme.primaryContainer, scheme.primaryContainer),
        )
        else -> Brush.linearGradient(
            listOf(scheme.surfaceContainerHigh, scheme.surfaceContainerHigh),
        )
    }
    Box(
        Modifier.size(size.dp)
            .pressScale(interaction, if (filled) 0.93f else 0.9f)
            .shadow(if (filled && enabled) 8.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                when {
                    filled -> Color.White.copy(alpha = 0.22f)
                    active -> scheme.primary.copy(alpha = 0.4f)
                    else -> scheme.outlineVariant.copy(alpha = 0.45f)
                },
                shape,
            )
            .semantics {
                role = Role.Button
                selected = active
            }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (
                    fadeIn(tween(160)) +
                        scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.55f)
                    ) togetherWith (
                    fadeOut(tween(90)) +
                        scaleOut(tween(140), targetScale = 0.55f)
                    )
            },
            label = "playerButtonIcon",
        ) { currentIcon ->
            Icon(
                currentIcon, contentDescription = description,
                modifier = Modifier.size((size * 0.46f).dp),
                tint = when {
                    !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.35f)
                    filled -> scheme.onPrimary
                    active -> scheme.primary
                    else -> scheme.onSurface
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerTool(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Column(
        Modifier.widthIn(min = 54.dp, max = 104.dp).heightIn(min = 48.dp)
            .pressScale(interaction, 0.92f)
            .clip(RoundedCornerShape(22.dp))
            .semantics { role = Role.Button; selected = active }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.width(46.dp).height(30.dp)
                .clip(RoundedCornerShape(50))
                .background(if (active) scheme.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, contentDescription = label, modifier = Modifier.size(21.dp),
                tint = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (active) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

/** Slow drifting MaterialShapes glow behind the full player. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerBackdrop(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val base = if (dark) 0.12f else 0.06f
    val transition = rememberInfiniteTransition(label = "playerBackdrop")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(52000, easing = LinearEasing)),
        label = "playerSpin",
    )
    val spinBack by transition.animateFloat(
        initialValue = 360f, targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(68000, easing = LinearEasing)),
        label = "playerSpinBack",
    )
    val burst = MaterialShapes.SoftBurst.toShape()
    val flower = MaterialShapes.Flower.toShape()
    Box(modifier.clipToBounds()) {
        Box(
            Modifier.align(Alignment.TopStart).offset(x = (-110).dp, y = 40.dp).size(300.dp)
                .graphicsLayer { rotationZ = spin; alpha = base }
                .background(
                    Brush.linearGradient(listOf(scheme.tertiary, scheme.primary)),
                    burst,
                ),
        )
        Box(
            Modifier.align(Alignment.BottomEnd).offset(x = 110.dp, y = (-60).dp).size(320.dp)
                .graphicsLayer { rotationZ = spinBack; alpha = base * 0.85f }
                .background(
                    Brush.linearGradient(listOf(scheme.primary, scheme.secondary)),
                    flower,
                ),
        )
    }
}

@Composable
private fun QueueSheet(state: PlayerState, controller: PlayerController, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    var menuIndex by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    SheetScaffold(title = s.queue, onDismiss = onDismiss) {
        // Shuffle every local song, reachable from the player too.
        val libraryTracks = remember(context) {
            AppGraph.library(context).tracks.value
        }
        if (libraryTracks.isNotEmpty()) {
            PrimaryActionButton(
                s.shuffleAll + " · " + s.trackCount(libraryTracks.size),
                Icons.Filled.Shuffle,
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                scope.launch {
                    val shuffled = kotlinx.coroutines.withContext(
                        kotlinx.coroutines.Dispatchers.Default,
                    ) { libraryTracks.shuffled() }
                    controller.play(shuffled, 0)
                    onDismiss()
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (state.queue.isEmpty()) {
            Text(s.queueEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SheetScaffold
        }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = (state.index + 1).coerceAtLeast(0),
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.heightIn(max = 440.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            if (state.index in state.queue.indices) {
                item(key = "nowHeader") {
                    Text(
                        s.nowPlaying, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
            }
            itemsIndexed(state.queue, key = { index, track -> "$index-${track.id}" }) { index, track ->
                Column {
                if (index == state.index + 1) {
                    Text(
                        s.upNext, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        if (value != SwipeToDismissBoxValue.Settled &&
                            index != state.index
                        ) {
                            controller.removeFromQueue(index)
                            true
                        } else {
                            false
                        }
                    },
                )
                SwipeToDismissBox(
                    state = dismissState,
                    enableDismissFromStartToEnd = index != state.index,
                    enableDismissFromEndToStart = index != state.index,
                    backgroundContent = {
                        // Only paint the destructive backdrop while actually swiping;
                        // otherwise it bleeds through the translucent track row.
                        if (dismissState.dismissDirection != SwipeToDismissBoxValue.Settled) {
                            Box(
                                Modifier.fillMaxSize().padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.errorContainer)
                                    .padding(horizontal = 18.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = s.removeFromQueue,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    },
                ) {
                TrackRow(
                    track = track,
                    isCurrent = index == state.index,
                    isPlaying = state.isPlaying,
                    showDownload = false,
                    showSourceBadge = false,
                    compact = true,
                    trailing = {
                        Box {
                            QueueIconButton(Icons.Filled.MoreVert, s.more, true) {
                                menuIndex = index
                            }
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
                                        controller.moveInQueue(index, index - 1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.moveDown) },
                                    leadingIcon = { Icon(Icons.Filled.ArrowDownward, contentDescription = null) },
                                    enabled = index < state.queue.lastIndex,
                                    onClick = {
                                        menuIndex = null
                                        controller.moveInQueue(index, index + 1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.removeFromQueue) },
                                    leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                                    onClick = {
                                        menuIndex = null
                                        controller.removeFromQueue(index)
                                    },
                                )
                            }
                        }
                    },
                    onClick = {
                        if (index == state.index) controller.toggle()
                        else controller.play(state.queue, index)
                    },
                )
                }
                }
            }
        }
    }
}

@Composable
private fun QueueIconButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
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
private fun LyricsPane(
    state: LyricsUiState,
    positionMs: Long,
    onRetry: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isRadio: Boolean = false,
    waitingForSong: Boolean = false,
) {
    val s = LocalStrings.current
    Surface(
        modifier = modifier, shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        when {
            waitingForSong && (state is LyricsUiState.Idle || state is LyricsUiState.Loading) ->
                EmptyState(
                    Icons.Filled.Radio, s.stationNow, s.radioWaitingInfo,
                )
            else -> when (state) {
            is LyricsUiState.Idle, is LyricsUiState.Loading -> Box(
                Modifier.fillMaxSize(), contentAlignment = Alignment.Center,
            ) { WavyCircularProgress(size = 42.dp) }

            is LyricsUiState.Absent -> EmptyState(
                Icons.Filled.Subtitles,
                if (isRadio) s.lyricsNone else s.lyricsNone,
                if (isRadio) s.lyricsRadioHint else s.lyricsNoneHint,
            )

            is LyricsUiState.Failed -> ErrorState(s.lyricsFailed, s.lyricsFailedHint, onRetry)

            is LyricsUiState.Loaded -> {
                val synced = state.lyrics.synced
                if (synced.isNotEmpty()) {
                    val activeIndex = remember(synced, positionMs) {
                        var low = 0
                        var high = synced.lastIndex
                        var result = -1
                        while (low <= high) {
                            val mid = (low + high) / 2
                            if (synced[mid].timeMs <= positionMs) {
                                result = mid
                                low = mid + 1
                            } else high = mid - 1
                        }
                        result
                    }
                    val listState = rememberLazyListState()
                    var followPausedUntil by remember { mutableLongStateOf(0L) }
                    LaunchedEffect(listState.isScrollInProgress) {
                        if (listState.isScrollInProgress) {
                            followPausedUntil = System.currentTimeMillis() + 10_000
                        }
                    }
                    LaunchedEffect(activeIndex, followPausedUntil) {
                        if (activeIndex >= 0 &&
                            System.currentTimeMillis() > followPausedUntil
                        ) {
                            listState.animateScrollToItem(
                                (activeIndex - 2).coerceAtLeast(0),
                            )
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(synced, key = { index, line -> "$index-${line.timeMs}" }) { index, line ->
                            Text(
                                line.text.ifBlank { "♪" },
                                style = if (index == activeIndex) MaterialTheme.typography.titleLargeEmphasized
                                else MaterialTheme.typography.titleMedium,
                                fontWeight = if (index == activeIndex) FontWeight.Bold else FontWeight.Normal,
                                color = if (index == activeIndex) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = if (isRtlText(line.text)) TextAlign.Right
                                else TextAlign.Left,
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSeek(line.timeMs) }
                                    .padding(vertical = 2.dp),
                            )
                        }
                    }
                    if (System.currentTimeMillis() <= followPausedUntil && activeIndex >= 0) {
                        Box(
                            Modifier.fillMaxSize().padding(14.dp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable {
                                    followPausedUntil = 0L
                                },
                            ) {
                                Text(
                                    s.backToCurrentLine,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 26.dp),
                    ) {
                        item(key = "plain") {
                            val plain = state.lyrics.plain.orEmpty()
                            Text(
                                plain,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = if (isRtlText(plain)) TextAlign.Right
                                else TextAlign.Left,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

/** Animated gradient hairline shown instead of a seek bar for live radio. */
@Composable
private fun RadioLiveStrip(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "radioLiveStrip")
    val pulsing by transition.animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(1100, easing = LinearEasing),
            androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "radioLivePulse",
    )
    Box(
        modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        scheme.primary.copy(alpha = pulsing),
                        scheme.tertiary.copy(alpha = pulsing),
                        scheme.primary.copy(alpha = pulsing),
                    ),
                ),
            ),
    )
}

/** True when the first strong character is in a right to left script. */
private fun isRtlText(text: String): Boolean {
    for (c in text) {
        when {
            c in '\u0590'..'\u08FF' || c in '\uFB1D'..'\uFDFD' ||
                c in '\uFE70'..'\uFEFC' -> return true
            c.isLetter() -> return false
        }
    }
    return false
}
