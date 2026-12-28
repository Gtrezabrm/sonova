package app.unstream.android.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.unstream.android.recognition.RecognitionMatch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * "What's playing?" — full screen music recognition. Captures a short
 * clip, fingerprints it on device and shows the identified song with
 * actions to play it, search for it or open it in Shazam, plus recent
 * results. Microphone permission is requested in context, with clear
 * handling for soft denial and "don't ask again".
 */
@Composable
fun RecognitionScreen(
    onClose: () -> Unit,
    onPlay: (RecognitionPlayback) -> Unit,
    onSearch: (String) -> Unit,
    onToast: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val vm: RecognitionViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val level by vm.level.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val searchRequest by vm.searchRequest.collectAsStateWithLifecycle()
    val playFailure by vm.playFailure.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var hasPermission by remember {
        mutableStateOf(micGranted(context))
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (granted) {
            vm.reset()
            vm.start()
        } else {
            val activity = context.findActivity()
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity, Manifest.permission.RECORD_AUDIO,
                )
            vm.permissionDenied(needsSettings = !canAskAgain)
        }
    }

    fun startListening() {
        if (micGranted(context)) {
            hasPermission = true
            vm.reset()
            vm.start()
        } else {
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Coming back from system settings: refresh permission state and wake
    // the screen from the "permission off" card once access is granted.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = micGranted(context)
                val was = hasPermission
                hasPermission = granted
                if (granted && !was && state is RecognitionUiState.MicDenied) {
                    vm.reset()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(playback) {
        val ready = playback ?: return@LaunchedEffect
        vm.consumePlayback()
        onPlay(ready)
    }
    LaunchedEffect(searchRequest) {
        val query = searchRequest ?: return@LaunchedEffect
        vm.consumeSearch()
        onSearch(query)
    }
    var lastPlayFailure by remember { mutableStateOf(0) }
    LaunchedEffect(playFailure) {
        if (playFailure > lastPlayFailure) onToast(s.recognizedTrackNotFound)
        lastPlayFailure = playFailure
    }

    Box(
        modifier = modifier.fillMaxSize()
            .background(headerBrush()),
    ) {
        ScreenHeaderBloom(0.8f)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 22.dp).padding(top = 10.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                RecognitionTopBar(
                    title = s.recognize,
                    subtitle = s.recognitionTitle,
                    onClose = {
                        vm.reset()
                        onClose()
                    },
                )

                Spacer(Modifier.height(18.dp))

                when (val current = state) {
                    is RecognitionUiState.Idle -> {
                        MicHero(
                            title = s.recognitionTitle,
                            hint = s.recognitionHint,
                        ) {
                            MicOrb(
                                listening = false,
                                analyzing = false,
                                level = 0f,
                                progress = 0f,
                                contentDescription = s.recognize,
                                onClick = { startListening() },
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        PrimaryActionButton(
                            label = s.recognize,
                            icon = Icons.Filled.Mic,
                            modifier = Modifier.fillMaxWidth(),
                        ) { startListening() }
                    }

                    is RecognitionUiState.Listening -> {
                        val fraction = (current.elapsedMs.toFloat() / current.totalMs.toFloat())
                            .coerceIn(0f, 1f)
                        val secondsLeft = ((current.totalMs - current.elapsedMs) / 1000L)
                            .coerceAtLeast(1L)
                        Spacer(Modifier.height(8.dp))
                        MicOrb(
                            listening = true,
                            analyzing = false,
                            level = level,
                            progress = fraction,
                            contentDescription = s.cancel,
                            onClick = { vm.reset() },
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            s.listening, style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            s.n("${secondsLeft}s"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            s.recognitionHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(16.dp))
                        TonalActionButton(
                            label = s.cancel,
                            icon = Icons.Filled.Close,
                            modifier = Modifier.fillMaxWidth(),
                        ) { vm.reset() }
                    }

                    is RecognitionUiState.Analyzing -> {
                        Spacer(Modifier.height(8.dp))
                        MicOrb(
                            listening = false,
                            analyzing = true,
                            level = 0f,
                            progress = 0f,
                            contentDescription = s.analyzing,
                            onClick = {},
                        )
                        Spacer(Modifier.height(18.dp))
                        Text(
                            s.analyzing, style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    is RecognitionUiState.Found -> {
                        FoundResult(
                            match = current.match,
                            onPlay = { vm.playMatch(current.match) },
                            onSearch = { onSearch(current.match.query) },
                            onAgain = { startListening() },
                        )
                    }

                    is RecognitionUiState.NoMatch -> {
                        OutcomeMessage(
                            icon = if (current.silent) Icons.Filled.GraphicEq else Icons.Filled.Search,
                            title = if (current.silent) s.recognizeNoMusic else s.recognizeNoMatch,
                            hint = if (current.silent) s.recognizeNoMusicHint else s.recognizeNoMatchHint,
                        )
                        Spacer(Modifier.height(18.dp))
                        PrimaryActionButton(
                            label = s.recognizeAgain,
                            icon = Icons.Filled.Refresh,
                            modifier = Modifier.fillMaxWidth(),
                        ) { startListening() }
                        Spacer(Modifier.height(10.dp))
                        TonalActionButton(
                            label = s.close,
                            icon = Icons.Filled.Close,
                            modifier = Modifier.fillMaxWidth(),
                        ) { onClose() }
                    }

                    is RecognitionUiState.Failed -> {
                        val (title, hint, icon) = when (current.kind) {
                            RecognitionUiState.Failed.FailureKind.RATE_LIMITED ->
                                Triple(s.recognizeRateLimited, s.recognizeRateLimitedHint, Icons.Filled.History)
                            RecognitionUiState.Failed.FailureKind.BAD_RESPONSE ->
                                Triple(s.recognizeBadResponse, s.recognizeBadResponseHint, Icons.Filled.GraphicEq)
                            RecognitionUiState.Failed.FailureKind.MICROPHONE ->
                                Triple(s.recognizeMicError, s.recognizeMicErrorHint, Icons.Filled.Mic)
                            RecognitionUiState.Failed.FailureKind.UNAVAILABLE ->
                                Triple(s.recognizeUnavailable, s.recognizeUnavailableHint, Icons.Filled.Search)
                        }
                        OutcomeMessage(icon = icon, title = title, hint = hint)
                        Spacer(Modifier.height(18.dp))
                        PrimaryActionButton(
                            label = s.recognizeAgain,
                            icon = Icons.Filled.Refresh,
                            modifier = Modifier.fillMaxWidth(),
                        ) { startListening() }
                        Spacer(Modifier.height(10.dp))
                        TonalActionButton(
                            label = s.searchRecognized,
                            icon = Icons.Filled.Search,
                            modifier = Modifier.fillMaxWidth(),
                        ) { onSearch("") }
                    }

                    is RecognitionUiState.MicDenied -> {
                        PermissionCard(
                            needsSettings = current.needsSettings,
                            onAllow = {
                                launcher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onOpenSettings = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                )
                                runCatching { context.startActivity(intent) }
                            },
                        )
                    }
                }

                if (history.isNotEmpty()) {
                    Spacer(Modifier.height(28.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.History, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            s.recognitionHistory, style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            s.clearHistory, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .clickable { vm.clearHistory() }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    history.forEach { match ->
                        HistoryRow(
                            match = match,
                            onPlay = { vm.playMatch(match) },
                            onSearch = { onSearch(match.query) },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

private fun micGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun RecognitionTopBar(
    title: String,
    subtitle: String,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val scheme = MaterialTheme.colorScheme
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
                Icons.Filled.Close, contentDescription = LocalStrings.current.close,
                tint = scheme.onSurface, modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Hero copy centred above the microphone orb. */
@Composable
private fun MicHero(
    title: String,
    hint: String,
    orb: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            title, style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            hint, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Spacer(Modifier.height(18.dp))
        orb()
    }
}

/**
 * The interactive microphone orb: a breathing gradient disc surrounded by
 * loudness-reactive bars and a breathing halo while listening, with a
 * circular elapsed-time ring and an analysing spinner ring.
 */
@Composable
private fun MicOrb(
    listening: Boolean,
    analyzing: Boolean,
    level: Float,
    progress: Float,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    // Animate only while recording or analyzing: an idle orb must not
    // drive a 60 fps transition.
    val pulse: Float
    val spin: Float
    if ((listening || analyzing) && !rememberReducedMotion()) {
        val transition = rememberInfiniteTransition(label = "micOrb")
        val animatedPulse by transition.animateFloat(
            initialValue = 0.86f, targetValue = 1.14f,
            animationSpec = infiniteRepeatable(
                tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse,
            ),
            label = "pulse",
        )
        val animatedSpin by transition.animateFloat(
            initialValue = 0f, targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
            label = "spin",
        )
        pulse = animatedPulse
        spin = animatedSpin
    } else {
        pulse = 1f
        spin = 0f
    }
    val loudness = if (listening) level.coerceIn(0f, 1f) else 0f
    Box(
        modifier = modifier.size(248.dp)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            }
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val c = center
            if (listening) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            scheme.tertiary.copy(alpha = 0.32f + 0.26f * loudness),
                            Color.Transparent,
                        ),
                        center = c, radius = radius,
                    ),
                    radius = radius, center = c,
                )
                drawCircle(
                    color = scheme.primary.copy(alpha = 0.30f),
                    radius = radius * 0.80f * pulse, center = c,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
                drawCircle(
                    color = scheme.tertiary.copy(alpha = 0.18f),
                    radius = radius * 0.92f * (0.7f + (pulse - 0.86f) * 2.2f), center = c,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            } else {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            scheme.primary.copy(alpha = if (analyzing) 0.30f else 0.22f),
                            Color.Transparent,
                        ),
                        center = c, radius = radius * 0.96f,
                    ),
                    radius = radius * 0.96f, center = c,
                )
                drawCircle(
                    color = scheme.primary.copy(alpha = 0.22f),
                    radius = radius * 0.80f * pulse, center = c,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
            // Core disc
            val core = radius * 0.60f * (1f + loudness * 0.08f)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(scheme.primary, scheme.tertiary),
                    start = Offset(c.x - core, c.y - core),
                    end = Offset(c.x + core, c.y + core),
                ),
                radius = core, center = c,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.22f),
                radius = core, center = c,
                style = Stroke(width = 2.dp.toPx()),
            )
            // Soft top-left highlight for a glassy sphere feel.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(c.x - core * 0.34f, c.y - core * 0.38f),
                    radius = core * 0.9f,
                ),
                radius = core * 0.9f,
                center = Offset(c.x - core * 0.34f, c.y - core * 0.38f),
            )
            if (listening) {
                // Loudness-reactive bars orbiting the disc.
                val bars = 40
                val spinRad = spin * PI.toFloat() / 180f
                for (i in 0 until bars) {
                    val angle = (i.toFloat() / bars) * 2f * PI.toFloat() - PI.toFloat() / 2f
                    val wave = 0.5f + 0.5f * sin(angle * 6f + spinRad * 3f)
                    val len = radius * (0.035f + 0.11f * loudness * wave)
                    val inner = radius * 0.70f
                    drawLine(
                        color = Color.White.copy(alpha = 0.45f + 0.45f * loudness),
                        start = Offset(
                            c.x + cos(angle) * inner, c.y + sin(angle) * inner,
                        ),
                        end = Offset(
                            c.x + cos(angle) * (inner + len),
                            c.y + sin(angle) * (inner + len),
                        ),
                        strokeWidth = 2.6.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        if (analyzing) {
            WavyRing(color = scheme.tertiary)
        } else if (listening) {
            WavyRing(color = scheme.primary, progress = { progress.coerceIn(0f, 1f) })
        }
        Icon(
            imageVector = if (analyzing) Icons.Filled.GraphicEq else Icons.Filled.Mic,
            contentDescription = null,
            tint = scheme.onPrimary,
            modifier = Modifier.size(60.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoundResult(
    match: RecognitionMatch,
    onPlay: () -> Unit,
    onSearch: () -> Unit,
    onAgain: () -> Unit,
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(30.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().shadow(12.dp, shape, clip = false),
        shape = shape,
        color = scheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(
            1.dp, scheme.primary.copy(alpha = 0.32f),
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                Artwork(
                    match.artwork, 150.dp, corner = 26.dp,
                )
                Box(
                    Modifier.align(Alignment.BottomEnd).size(38.dp).clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.GraphicEq, contentDescription = null,
                        tint = scheme.onPrimary, modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                match.title, style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                match.artist, style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(match.genre, match.album, match.releaseDate)
                .filter { it.isNotBlank() }
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    meta.forEach { label ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = scheme.surfaceContainerHigh.copy(alpha = 0.92f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp, scheme.outlineVariant.copy(alpha = 0.4f),
                            ),
                        ) {
                            Text(
                                label, style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            PrimaryActionButton(
                label = s.playRecognized,
                icon = Icons.Filled.PlayArrow,
                modifier = Modifier.fillMaxWidth(),
            ) { onPlay() }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TonalActionButton(
                    label = s.searchRecognized,
                    icon = Icons.Filled.Search,
                    modifier = Modifier.weight(1f),
                ) { onSearch() }
                val linked = match.shazamUrl ?: match.appleMusicUrl
                if (linked != null) {
                    TonalActionButton(
                        label = s.openInShazam,
                        icon = Icons.Filled.OpenInBrowser,
                        modifier = Modifier.weight(1f),
                    ) {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(linked))
                        runCatching { context.startActivity(intent) }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = onAgain,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(
                    Icons.Filled.Refresh, contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(s.recognizeAgain, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OutcomeMessage(
    icon: ImageVector,
    title: String,
    hint: String,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val bloom = MaterialShapes.Flower.toShape()
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(132.dp)
                    .graphicsLayer { rotationZ = 18f; alpha = 0.22f }
                    .background(
                        Brush.linearGradient(
                            listOf(scheme.primary, scheme.tertiary, scheme.secondary),
                        ),
                        bloom,
                    ),
            )
            Box(
                Modifier.size(88.dp).clip(RoundedCornerShape(30.dp))
                    .background(scheme.surfaceContainerHigh.copy(alpha = 0.92f))
                    .border(
                        1.dp, scheme.outlineVariant.copy(alpha = 0.45f),
                        RoundedCornerShape(30.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon, contentDescription = null,
                    tint = scheme.primary, modifier = Modifier.size(38.dp),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            title, style = MaterialTheme.typography.titleLargeEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            hint, style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

@Composable
private fun PermissionCard(
    needsSettings: Boolean,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp)
            .shadow(8.dp, shape, clip = false).clip(shape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.primary.copy(alpha = 0.3f), shape)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            scheme.primary.copy(alpha = 0.30f),
                            scheme.tertiary.copy(alpha = 0.24f),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Mic, contentDescription = null,
                tint = scheme.primary, modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            s.micPermissionTitle, style = MaterialTheme.typography.titleLargeEmphasized,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (needsSettings) s.micDeniedHint else s.micPermissionBody,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        if (needsSettings) {
            PrimaryActionButton(
                label = s.openSystemSettings,
                icon = Icons.Filled.Settings,
                modifier = Modifier.fillMaxWidth(),
            ) { onOpenSettings() }
        } else {
            PrimaryActionButton(
                label = s.allowMic,
                icon = Icons.Filled.Mic,
                modifier = Modifier.fillMaxWidth(),
            ) { onAllow() }
        }
    }
}

@Composable
private fun HistoryRow(
    match: RecognitionMatch,
    onPlay: () -> Unit,
    onSearch: () -> Unit,
) {
    val s = LocalStrings.current
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 24.dp, pressed = 17.dp)
    Row(
        Modifier.fillMaxWidth()
            .pressScale(interaction, 0.97f)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        scheme.surfaceContainerLow.copy(alpha = 0.94f),
                        scheme.surfaceContainerLow.copy(alpha = 0.76f),
                    ),
                ),
            )
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.42f), shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onPlay,
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(match.artwork, 48.dp, corner = 14.dp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                match.title, style = MaterialTheme.typography.titleSmallEmphasized,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                match.artist, style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(scheme.surfaceContainerHighest.copy(alpha = 0.85f))
                .semantics { role = Role.Button }
                .clickable(onClick = onSearch),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Search, contentDescription = s.search,
                tint = scheme.primary, modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Wavy circular ring for the mic orb's listening and analyzing states. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WavyRing(color: Color, progress: (() -> Float)? = null) {
    if (progress != null) {
        CircularWavyProgressIndicator(
            progress = progress,
            modifier = Modifier.size(248.dp),
            color = color,
            trackColor = Color.Transparent,
        )
    } else {
        CircularWavyProgressIndicator(
            modifier = Modifier.size(248.dp),
            color = color,
            trackColor = Color.Transparent,
        )
    }
}
