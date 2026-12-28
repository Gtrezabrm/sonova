package app.unstream.android.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.unstream.android.core.AppLanguage
import app.unstream.android.core.AppSettings
import app.unstream.android.core.CollectionInfo
import app.unstream.android.core.DownloadState
import app.unstream.android.core.Quality
import app.unstream.android.core.ThemeMode
import app.unstream.android.core.ThemePalette
import app.unstream.android.core.Track
import app.unstream.android.data.AppGraph
import app.unstream.android.player.PlayerGraph
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun AppRoot(
    sharedInput: String?,
    onSharedConsumed: () -> Unit,
    shortcut: String? = null,
    onShortcutConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val settingsStore = remember(context) { AppGraph.settings(context) }
    // Cached language and theme paint the first frame correctly while
    // DataStore loads, instead of flashing wrong language or theme defaults.
    val cache = remember(context) {
        context.getSharedPreferences("unstream_ui", Context.MODE_PRIVATE)
    }
    val initialSettings = remember(cache) {
        AppSettings(
            language = runCatching {
                AppLanguage.valueOf(cache.getString("cache_language", "EN") ?: "EN")
            }.getOrDefault(AppLanguage.EN),
            theme = runCatching {
                ThemeMode.valueOf(cache.getString("cache_theme", "SYSTEM") ?: "SYSTEM")
            }.getOrDefault(ThemeMode.SYSTEM),
            blueAccent = cache.getBoolean("cache_blue", false),
            palette = runCatching {
                ThemePalette.valueOf(cache.getString("cache_palette", "MIDNIGHT_GOLD") ?: "MIDNIGHT_GOLD")
            }.getOrDefault(ThemePalette.MIDNIGHT_GOLD),
        )
    }
    val settings by settingsStore.settings.collectAsStateWithLifecycle(
        initialValue = initialSettings,
    )
    LaunchedEffect(settings) {
        cache.edit()
            .putString("cache_language", settings.language.name)
            .putString("cache_theme", settings.theme.name)
            .putBoolean("cache_blue", settings.blueAccent)
            .putString("cache_palette", settings.palette.name)
            .apply()
    }
    val strings = stringsFor(settings.language)
    val direction = if (settings.language == AppLanguage.FA) LayoutDirection.Rtl else LayoutDirection.Ltr

    UnstreamTheme(mode = settings.theme, palette = settings.palette) {
        CompositionLocalProvider(
            LocalStrings provides strings,
            LocalLayoutDirection provides direction,
        ) {
            AppContent(
                settings = settings,
                sharedInput = sharedInput,
                onSharedConsumed = onSharedConsumed,
                shortcut = shortcut,
                onShortcutConsumed = onShortcutConsumed,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppContent(
    settings: AppSettings,
    sharedInput: String?,
    onSharedConsumed: () -> Unit,
    shortcut: String?,
    onShortcutConsumed: () -> Unit,
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val catalog = remember(context) { AppGraph.catalog(context) }
    val downloads = remember(context) { AppGraph.downloads(context) }
    val controller = remember(context) { PlayerGraph.controller(context) }

    val homeViewModel: HomeViewModel = viewModel()
    val playlistsViewModel: PlaylistsViewModel = viewModel()
    val downloadsViewModel: DownloadsViewModel = viewModel()
    // Library scan, settings and lyrics machinery wait for first visit,
    // so cold start does not pay for every tab.

    // Narrow flows only: position ticks and download progress must not
    // recompose the whole root. Mini player and player collect full state.
    val currentAndPlaying by remember(controller) {
        controller.state
            .map { it.current?.id to it.isPlaying }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null to false)
    val currentTrackId = currentAndPlaying.first
    val isPlaying = currentAndPlaying.second
    val activeDownloads by remember(downloadsViewModel) {
        downloadsViewModel.jobs
            .map { jobs ->
                jobs.count {
                    it.state != DownloadState.DONE && it.state != DownloadState.FAILED &&
                        it.state != DownloadState.CANCELLED &&
                        it.state != DownloadState.PAUSED
                }
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0)
    val playlists by playlistsViewModel.playlists.collectAsStateWithLifecycle()
    val opened by homeViewModel.opened.collectAsStateWithLifecycle()
    val homeState by homeViewModel.state.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var showRecognition by rememberSaveable { mutableStateOf(false) }
    var showRadio by rememberSaveable { mutableStateOf(false) }
    var recognitionSearch by remember { mutableStateOf<String?>(null) }
    val collectionStack = remember { mutableStateListOf<CollectionInfo>() }
    val collectionLoadingIds = remember { mutableStateListOf<String>() }
    val collectionFailedIds = remember { mutableStateListOf<String>() }

    var downloadTracks by remember { mutableStateOf<List<Track>?>(null) }
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var createPlaylistForTrack by remember { mutableStateOf<Track?>(null) }

    val snackbar = remember { SnackbarHostState() }
    fun toast(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }
    fun toastWithUndo(message: String, onUndo: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                message = message,
                actionLabel = s.undo,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) onUndo()
        }
    }

    // Announce finished downloads while the app is open.
    val doneJobIds by remember(downloadsViewModel) {
        downloadsViewModel.jobs
            .map { jobs ->
                jobs.filter { it.state == DownloadState.DONE }.map { it.id }.toSet()
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = emptySet())
    var seenDoneIds by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(doneJobIds) {
        val previous = seenDoneIds
        seenDoneIds = doneJobIds
        if (previous != null && doneJobIds.size > previous.size) {
            toast(s.downloadDone)
        }
    }

    // One shot playback errors, collected narrowly off the player flow.
    val playerError by remember(controller) {
        controller.state.map { it.errorMessage }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(playerError) {
        val error = playerError ?: return@LaunchedEffect
        toast(s.playbackErrorMessage(error))
    }

    fun loadCollection(info: CollectionInfo) {
        if (info.tracks.isNotEmpty()) return
        if (info.kind != CollectionInfo.Kind.ARTIST && info.sourceUrl.isNullOrBlank()) return
        val key = info.source.name + "|" + info.id + "|" + info.title
        if (key in collectionLoadingIds) return
        collectionLoadingIds.add(key)
        collectionFailedIds.remove(key)
        scope.launch {
            runCatching {
                if (info.kind == CollectionInfo.Kind.ARTIST) catalog.artistPage(info)
                else catalog.resolveUrl(info.sourceUrl.orEmpty())
            }.onSuccess { loaded ->
                collectionLoadingIds.remove(key)
                if (loaded == null) {
                    if (key !in collectionFailedIds) collectionFailedIds.add(key)
                } else {
                    val index = collectionStack.indexOfLast {
                        it.id == info.id && it.title == info.title
                    }
                    if (index >= 0) collectionStack[index] = loaded
                }
            }.onFailure {
                collectionLoadingIds.remove(key)
                if (key !in collectionFailedIds) collectionFailedIds.add(key)
            }
        }
    }

    fun collectionKey(info: CollectionInfo) =
        info.source.name + "|" + info.id + "|" + info.title

    fun openCollection(info: CollectionInfo) {
        collectionStack.add(info)
        loadCollection(info)
    }

    LaunchedEffect(opened) {
        val info = opened ?: return@LaunchedEffect
        tab = 0
        showPlayer = false
        collectionStack.clear()
        openCollection(info)
        homeViewModel.consumeOpened()
    }

    LaunchedEffect(sharedInput) {
        if (!sharedInput.isNullOrBlank()) {
            tab = 0
            showPlayer = false
            collectionStack.clear()
        }
    }

    // Launcher shortcuts (long-press the app icon): jump straight to
    // recognition, radio or the search field.
    LaunchedEffect(shortcut) {
        val action = shortcut ?: return@LaunchedEffect
        onShortcutConsumed()
        tab = 0
        collectionStack.clear()
        showPlayer = false
        when (action) {
            "recognize" -> {
                showRadio = false
                showRecognition = true
            }
            "radio" -> {
                showRecognition = false
                showRadio = true
            }
            "search" -> {
                showRecognition = false
                showRadio = false
                recognitionSearch = ""
            }
        }
    }

    val actions = remember(controller, s, settings.offlineMode) {
        UiActions(
            play = { tracks, index -> if (tracks.isNotEmpty()) controller.play(tracks, index) },
            download = { tracks ->
                if (settings.offlineMode) toast(s.offlineModeHint)
                else if (tracks.isNotEmpty()) downloadTracks = tracks
            },
            trackMenu = { track -> menuTrack = track },
            openCollection = { info -> openCollection(info) },
            toast = { message -> toast(message) },
            toastWithUndo = { message, onUndo -> toastWithUndo(message, onUndo) },
            radio = { track ->
                if (settings.offlineMode) {
                    toast(s.offlineModeHint)
                } else scope.launch {
                    val queue = runCatching { catalog.radio(track) }
                        .getOrDefault(listOf(track))
                    if (queue.isNotEmpty()) controller.play(queue, 0)
                }
            },
        )
    }

    BackHandler(
        enabled = showPlayer || showRecognition || showRadio ||
            collectionStack.isNotEmpty() || tab != 0 ||
            homeState is SearchUiState.Results || homeState is SearchUiState.Failed,
    ) {
        when {
            showPlayer -> showPlayer = false
            showRecognition -> showRecognition = false
            showRadio -> showRadio = false
            collectionStack.isNotEmpty() -> collectionStack.removeAt(collectionStack.lastIndex)
            tab != 0 -> tab = 0
            else -> homeViewModel.resetToIdle()
        }
    }

    val prefs = remember(context) { context.getSharedPreferences("unstream_ui", Context.MODE_PRIVATE) }
    var showOnboarding by rememberSaveable {
        mutableStateOf(!prefs.getBoolean("onboarding_done", false))
    }

    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val overlayVisible = showPlayer || showRecognition || showRadio
    val miniVisible = currentTrackId != null && !overlayVisible && !imeVisible

    val topCollection = collectionStack.lastOrNull()
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground,
    ) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // M3 adaptive navigation: compact windows keep the bottom bar,
        // medium/expanded windows move destinations to a start-side rail.
        val wideLayout = maxWidth >= 600.dp
        ExpressiveBackdrop(Modifier.statusBarsPadding())
        Row(Modifier.fillMaxSize().statusBarsPadding()) {
            if (wideLayout) {
                NavRail(
                    tab = tab,
                    activeDownloads = activeDownloads,
                    onSelect = { selected ->
                        tab = selected
                        collectionStack.clear()
                    },
                )
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        (
                            fadeIn(tween(240, delayMillis = 30)) +
                                slideInVertically(tween(320)) { it / 28 } +
                                scaleIn(tween(320), initialScale = 0.975f)
                            ) togetherWith (
                            fadeOut(tween(140)) +
                                slideOutVertically(tween(200)) { -it / 32 }
                            )
                    },
                    label = "tabs",
                ) { selectedTab ->
                    when (selectedTab) {
                        0 -> HomeScreen(
                            viewModel = homeViewModel, actions = actions,
                            currentTrackId = currentTrackId,
                            isPlaying = isPlaying,
                            sharedInput = sharedInput,
                            onSharedConsumed = onSharedConsumed,
                            onOpenRecognition = { showRecognition = true },
                            onOpenRadio = { showRadio = true },
                            recognitionSearch = recognitionSearch,
                            onRecognitionSearchConsumed = { recognitionSearch = null },
                        )
                        1 -> {
                            val libraryViewModel: LibraryViewModel = viewModel()
                            LibraryScreen(
                                viewModel = libraryViewModel, actions = actions,
                                currentTrackId = currentTrackId,
                                isPlaying = isPlaying,
                            )
                        }
                        2 -> PlaylistsScreen(
                            viewModel = playlistsViewModel, actions = actions,
                            currentTrackId = currentTrackId,
                            isPlaying = isPlaying,
                        )
                        3 -> DownloadsScreen(
                            viewModel = downloadsViewModel, actions = actions,
                        )
                        else -> {
                            val settingsViewModel: SettingsViewModel = viewModel()
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onToast = { toast(it) },
                                onReplayOnboarding = {
                                    prefs.edit().putBoolean("onboarding_done", false).apply()
                                    showOnboarding = true
                                },
                            )
                        }
                    }
                }
                AnimatedContent(
                    targetState = topCollection,
                    transitionSpec = {
                        val from = initialState
                        val to = targetState
                        val sameCollection = from != null && to != null &&
                            from.id == to.id && from.title == to.title
                        when {
                            sameCollection ->
                                EnterTransition.None togetherWith ExitTransition.None
                            to == null ->
                                fadeIn(tween(180)) togetherWith (
                                    fadeOut(tween(200)) +
                                        slideOutHorizontally(tween(260)) { it / 5 }
                                    )
                            else ->
                                (
                                    fadeIn(tween(240)) +
                                        slideInHorizontally(tween(340)) { it / 5 } +
                                        scaleIn(tween(340), initialScale = 0.97f)
                                    ) togetherWith fadeOut(tween(150))
                        }
                    },
                    label = "collection",
                ) { info ->
                    if (info != null) {
                        Surface(
                            Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            CollectionScreen(
                                info = info,
                                loading = collectionKey(info) in collectionLoadingIds,
                                loadFailed = collectionKey(info) in collectionFailedIds,
                                onRetryLoad = { loadCollection(info) },
                                onBack = { collectionStack.removeAt(collectionStack.lastIndex) },
                                actions = actions,
                                currentTrackId = currentTrackId,
                                isPlaying = isPlaying,
                            )
                        }
                    }
                }
            }

            if (miniVisible) {
                MiniPlayer(controller = controller, onOpen = { showPlayer = true })
                Spacer(Modifier.height(6.dp))
            }
            if (!imeVisible && !wideLayout) {
                BottomNav(
                    tab = tab,
                    activeDownloads = activeDownloads,
                    onSelect = { selected ->
                        tab = selected
                        collectionStack.clear()
                    },
                )
            }
            }
        }

        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                initialOffsetY = { it },
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
                targetOffsetY = { it },
            ) + fadeOut(tween(180)),
        ) {
            Surface(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                color = MaterialTheme.colorScheme.background,
            ) {
                val playerViewModel: PlayerViewModel = viewModel()
                val lyricsState by playerViewModel.lyrics.collectAsStateWithLifecycle()
                PlayerScreen(
                    controller = controller,
                    viewModel = playerViewModel,
                    lyricsState = lyricsState,
                    onClose = { showPlayer = false },
                    onDownload = { track -> downloadTracks = listOf(track) },
                    onToast = { toast(it) },
                )
            }
        }

        AnimatedVisibility(
            visible = showRecognition,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                initialOffsetY = { it },
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
                targetOffsetY = { it },
            ) + fadeOut(tween(180)),
        ) {
            Surface(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                color = MaterialTheme.colorScheme.background,
            ) {
                RecognitionScreen(
                    onClose = { showRecognition = false },
                    onPlay = { ready ->
                        showRecognition = false
                        tab = 0
                        collectionStack.clear()
                        if (ready.tracks.isNotEmpty()) {
                            controller.play(ready.tracks, 0)
                            showPlayer = true
                        }
                    },
                    onSearch = { query ->
                        showRecognition = false
                        tab = 0
                        collectionStack.clear()
                        recognitionSearch = query
                    },
                    onToast = { message -> toast(message) },
                )
            }
        }

        AnimatedVisibility(
            visible = showRadio,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                initialOffsetY = { it },
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = spring(dampingRatio = 1f, stiffness = 520f),
                targetOffsetY = { it },
            ) + fadeOut(tween(180)),
        ) {
            Surface(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                color = MaterialTheme.colorScheme.background,
            ) {
                RadioScreen(
                    actions = actions,
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    onClose = { showRadio = false },
                )
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    bottom = when {
                        imeVisible -> 16.dp
                        miniVisible -> 168.dp
                        else -> 96.dp
                    },
                    start = 16.dp, end = 16.dp,
                ),
        )
    }
    }

    var pendingDownload by remember { mutableStateOf<Pair<List<Track>, Quality>?>(null) }
    val downloadPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val pending = pendingDownload
        pendingDownload = null
        if (pending != null) {
            if (Build.VERSION.SDK_INT >= 29 || ContextCompat.checkSelfPermission(
                    context, Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                val (tracks, quality) = pending
                if (tracks.size == 1) downloads.enqueue(tracks.first(), quality)
                else downloads.enqueueAll(tracks, quality)
                if (tracks.any { !it.isLocal }) toast(s.queuedForDownload) else toast(s.alreadyOnDisk)
            } else {
                toast(s.permissionNeeded)
            }
        }
    }
    fun enqueueWithPermission(tracks: List<Track>, quality: Quality) {
        // Below API 29 saving to public Music needs the legacy write
        // permission, requested here in context, not only in onboarding.
        // Notification permission rides along so progress can show.
        // Only the legacy write permission can block a download. Library
        // read access and notifications are requested but never gate it.
        val writeBlocked = Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        val askNotifications = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (writeBlocked) {
            pendingDownload = tracks to quality
            downloadPermissionLauncher.launch(audioPermissionNames())
        } else {
            if (tracks.size == 1) downloads.enqueue(tracks.first(), quality)
            else downloads.enqueueAll(tracks, quality)
            if (tracks.any { !it.isLocal }) toast(s.queuedForDownload) else toast(s.alreadyOnDisk)
            if (askNotifications) {
                downloadPermissionLauncher.launch(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                )
            }
        }
    }

    downloadTracks?.let { tracks ->
        QualitySheet(
            tracks = tracks,
            defaultQuality = settings.quality,
            onDismiss = { downloadTracks = null },
            onPick = { quality ->
                downloadTracks = null
                enqueueWithPermission(tracks, quality)
            },
        )
    }

    menuTrack?.let { track ->
        TrackMenuSheet(
            track = track,
            onDismiss = { menuTrack = null },
            onDownload = { menuTrack = null; downloadTracks = listOf(track) },
            onAddToPlaylist = { menuTrack = null; addToPlaylistTrack = track },
            onPlayNext = {
                menuTrack = null
                controller.playNext(track)
                toast(s.playsNext)
            },
            onAddToQueue = {
                menuTrack = null
                controller.addToQueue(track)
                toast(s.addedToQueue)
            },
            onRadio = {
                menuTrack = null
                actions.radio(track)
            },
        )
    }

    addToPlaylistTrack?.let { track ->
        AddToPlaylistSheet(
            playlists = playlists,
            onDismiss = { addToPlaylistTrack = null },
            onPick = { playlist ->
                addToPlaylistTrack = null
                playlistsViewModel.add(playlist.id, track)
                toast(s.addedToPlaylist)
            },
            onCreateNew = {
                addToPlaylistTrack = null
                createPlaylistForTrack = track
            },
        )
    }

    createPlaylistForTrack?.let { track ->
        NameDialog(
            title = s.newPlaylist, initial = "", confirmLabel = s.create,
            existingNames = playlists.map { it.name },
            onDismiss = { createPlaylistForTrack = null },
            onConfirm = { name ->
                createPlaylistForTrack = null
                playlistsViewModel.create(name) { id -> playlistsViewModel.add(id, track) }
                toast(s.addedToPlaylist)
            },
        )
    }

    if (showOnboarding) {
        OnboardingSheet(onDone = {
            prefs.edit().putBoolean("onboarding_done", true).apply()
            showOnboarding = false
        })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BottomNav(tab: Int, activeDownloads: Int, onSelect: (Int) -> Unit) {
    val s = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val items = navEntries(s, activeDownloads)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
            .navigationBarsPadding().padding(bottom = 6.dp),
        shape = RoundedCornerShape(26.dp),
        color = scheme.surfaceContainerLow.copy(alpha = 0.96f),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEachIndexed { index, item ->
                val label = item.label
                val badge = item.badge
                val selected = tab == index
                val interaction = remember { MutableInteractionSource() }
                val shape = rememberPressShape(interaction, rest = 18.dp, pressed = 13.dp)
                val clear = scheme.surfaceContainerLow.copy(alpha = 0f)
                val fillStart by animateColorAsState(
                    targetValue = if (selected) scheme.primary else clear,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "navFillStart",
                )
                val fillEnd by animateColorAsState(
                    targetValue = if (selected) lerp(scheme.primary, scheme.tertiary, 0.5f) else clear,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "navFillEnd",
                )
                val contentColor by animateColorAsState(
                    targetValue = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "navContent",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "navIconScale",
                )
                Column(
                    modifier = Modifier.weight(1f)
                        .pressScale(interaction, 0.92f)
                        .shadow(if (selected) 4.dp else 0.dp, shape, clip = false)
                        .clip(shape)
                        .background(Brush.linearGradient(listOf(fillStart, fillEnd)))
                        .semantics { role = Role.Tab; this.selected = selected }
                        .clickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(index)
                        }
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        contentAlignment = Alignment.TopEnd,
                        modifier = Modifier.graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        },
                    ) {
                        Icon(
                            if (selected) item.selected else item.unselected,
                            contentDescription = label,
                            modifier = Modifier.size(19.dp),
                            tint = contentColor,
                        )
                        if (badge > 0) {
                            Box(
                                Modifier.offset(x = 7.dp, y = (-5).dp)
                                    .heightIn(min = 15.dp).widthIn(min = 15.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(scheme.tertiary)
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    s.n(if (badge > 99) "99+" else badge.toString()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onTertiary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(1.dp))
                    Text(
                        label,
                        style = if (selected) MaterialTheme.typography.labelSmallEmphasized
                        else MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = contentColor,
                    )
                }
            }
        }
    }
}

private data class NavEntry(
    val selected: ImageVector,
    val unselected: ImageVector,
    val label: String,
    val badge: Int,
)

private fun navEntries(s: Strings, activeDownloads: Int): List<NavEntry> = listOf(
    NavEntry(Icons.Filled.Home, Icons.Outlined.Home, s.home, 0),
    NavEntry(Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic, s.library, 0),
    NavEntry(
        Icons.AutoMirrored.Filled.QueueMusic, Icons.AutoMirrored.Outlined.QueueMusic,
        s.playlists, 0,
    ),
    NavEntry(Icons.Filled.Download, Icons.Outlined.Download, s.downloads, activeDownloads),
    NavEntry(Icons.Filled.Settings, Icons.Outlined.Settings, s.settings, 0),
)

/** Adaptive navigation rail for medium and wider windows. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NavRail(tab: Int, activeDownloads: Int, onSelect: (Int) -> Unit) {
    val s = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    NavigationRail(
        modifier = Modifier.fillMaxHeight().navigationBarsPadding(),
        containerColor = scheme.surfaceContainerLow.copy(alpha = 0.96f),
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        Spacer(Modifier.height(8.dp))
        navEntries(s, activeDownloads).forEachIndexed { index, item ->
            val selected = tab == index
            NavigationRailItem(
                selected = selected,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(index)
                },
                icon = {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Icon(
                            if (selected) item.selected else item.unselected,
                            contentDescription = item.label,
                            modifier = Modifier.size(22.dp),
                        )
                        if (item.badge > 0) {
                            Box(
                                Modifier.offset(x = 8.dp, y = (-4).dp)
                                    .heightIn(min = 15.dp).widthIn(min = 15.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(scheme.tertiary)
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    s.n(if (item.badge > 99) "99+" else item.badge.toString()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onTertiary, maxLines = 1,
                                )
                            }
                        }
                    }
                },
                label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

private fun audioPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
    Build.VERSION.SDK_INT < 29 -> arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun audioGranted(context: Context): Boolean {
    // Read access is what the library needs. Legacy write permission
    // gates downloads separately and must not hide local songs.
    val read = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, read) ==
        PackageManager.PERMISSION_GRANTED
}

@Composable
private fun OnboardingSheet(onDone: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    var notificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var audioGranted by remember { mutableStateOf(audioGranted(context)) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        result[Manifest.permission.POST_NOTIFICATIONS]?.let { notificationsGranted = it }
        if (audioPermissions().any { it in result }) {
            audioGranted = audioGranted(context)
        }
    }

    SheetScaffold(title = s.welcomeTitle, onDismiss = onDone) {
        Text(s.welcomeBody, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        OnboardingPoint(Icons.Filled.Search, s.welcomeSearch)
        OnboardingPoint(Icons.Filled.Download, s.welcomeDownload)
        OnboardingPoint(Icons.Filled.LibraryMusic, s.welcomeLibrary)
        Spacer(Modifier.height(14.dp))
        Text(
            s.welcomePermissions, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        if (Build.VERSION.SDK_INT >= 33) {
            PermissionRow(Icons.Filled.Notifications, s.allowNotifications, notificationsGranted) {
                launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
            Spacer(Modifier.height(8.dp))
        }
        PermissionRow(Icons.Filled.MusicNote, s.allowAudio, audioGranted) {
            launcher.launch(audioPermissions())
        }
        Spacer(Modifier.height(20.dp))
        PrimaryActionButton(s.start, Icons.Filled.Check, Modifier.fillMaxWidth()) { onDone() }
        Spacer(Modifier.height(4.dp))
        TextButton(
            onClick = onDone,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(s.later, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun OnboardingPoint(icon: ImageVector, label: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(13.dp))
        Text(
            label, style = MaterialTheme.typography.titleSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    label: String,
    granted: Boolean,
    onRequest: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(enabled = !granted, onClick = onRequest),
        shape = RoundedCornerShape(18.dp),
        color = if (granted) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (granted) Icons.Filled.Check else icon,
                contentDescription = null, tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                label, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
