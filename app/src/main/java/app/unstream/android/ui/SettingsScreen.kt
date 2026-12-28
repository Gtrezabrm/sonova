package app.unstream.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.unstream.android.BuildConfig
import app.unstream.android.core.AppLanguage
import app.unstream.android.core.Quality
import app.unstream.android.core.ThemeMode
import app.unstream.android.core.ThemePalette
import app.unstream.android.player.AudioEffects
import app.unstream.android.player.EqPreset
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onToast: (String) -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val s = LocalStrings.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val probes by viewModel.probes.collectAsStateWithLifecycle()
    val probing by viewModel.probing.collectAsStateWithLifecycle()
    val crashReport by viewModel.crashReport.collectAsStateWithLifecycle()
    val playReport by viewModel.playReport.collectAsStateWithLifecycle()
    val searchReport by viewModel.searchReport.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val effects by AudioEffects.state.collectAsStateWithLifecycle()
    var showLicenses by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshVersion()
        viewModel.refreshReports()
        viewModel.refreshStorage()
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize().background(headerBrush()),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "header") {
                Box(Modifier.fillMaxWidth()) {
                    ScreenHeaderBloom()
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 18.dp).padding(top = 16.dp, bottom = 12.dp),
                    ) {
                        Text(
                            s.settings, style = MaterialTheme.typography.headlineLargeEmphasized,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            s.settingsHint, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Quick jump chips. Indices match the item order below; keep
            // them in sync when adding or removing sections.
            item(key = "quick-nav") {
                val sections = listOf(
                    Triple(Icons.Filled.Palette, s.groupAppearance, 2),
                    Triple(Icons.Filled.PlayArrow, s.groupPlayback, 5),
                    Triple(Icons.Filled.Language, s.language, 10),
                    Triple(Icons.Filled.Storage, s.groupStorage, 12),
                    Triple(Icons.Filled.Download, s.groupDownloads, 15),
                    Triple(Icons.Filled.Info, s.about, 18),
                    Triple(Icons.Filled.BugReport, s.groupDiagnostics, 20),
                )
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sections.forEach { (icon, label, index) ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            ),
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
                                scope.launch { listState.animateScrollToItem(index) }
                            },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    icon, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    label, style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // ---------------------------------------------------------------
            // Appearance
            // ---------------------------------------------------------------
            item(key = "group-appearance") {
                GroupHeader(Icons.Filled.Palette, s.groupAppearance, s.settingsAppearanceHint)
            }

            item(key = "theme-mode") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(s.theme, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            s.themeHint, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                ThemeMode.SYSTEM to s.themeSystem,
                                ThemeMode.LIGHT to s.themeLight,
                                ThemeMode.DARK to s.themeDark,
                            ).forEach { (mode, label) ->
                                Segment(
                                    label = label,
                                    selected = settings.theme == mode,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (settings.theme != mode) viewModel.setTheme(mode)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "palette") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(s.palette, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            s.paletteHint, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        val palettes = ThemePalette.entries.map { it to s.paletteLabel(it) }
                        palettes.chunked(2).forEach { rowPalettes ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowPalettes.forEach { (palette, label) ->
                                    PaletteCard(
                                        label = label,
                                        palette = palette,
                                        selected = settings.palette == palette,
                                        modifier = Modifier.weight(1f),
                                    ) { viewModel.setPalette(palette) }
                                }
                                if (rowPalettes.size == 1) Spacer(Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }

            // ---------------------------------------------------------------
            // Playback
            // ---------------------------------------------------------------
            item(key = "group-playback") {
                GroupHeader(Icons.Filled.PlayArrow, s.groupPlayback, s.qualitySettingHint)
            }

            item(key = "quality") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(s.quality, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            s.qualitySettingHint, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Quality.entries.forEach { quality ->
                            ChoiceRow(
                                label = s.qualityLabel(quality),
                                hint = s.qualityHint(quality),
                                selected = settings.quality == quality,
                            ) {
                                if (settings.quality != quality) viewModel.setQuality(quality)
                            }
                        }
                    }
                }
            }

            item(key = "equalizer") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(38.dp).clip(RoundedCornerShape(13.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Equalizer, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.equalizer, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    s.soundHint, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        EqPreset.entries.chunked(3).forEach { rowPresets ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowPresets.forEach { preset ->
                                    EqChip(
                                        label = s.eqLabel(preset),
                                        selected = effects.eqPreset == preset,
                                        modifier = Modifier.weight(1f),
                                    ) { AudioEffects.setPreset(preset) }
                                }
                                repeat(3 - rowPresets.size) { Spacer(Modifier.weight(1f)) }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }

            item(key = "loudness") {
                SettingsCard {
                    SwitchRow(
                        icon = Icons.Filled.VolumeUp,
                        title = s.loudness,
                        hint = s.loudnessHint,
                        checked = effects.loudnessOn,
                        onCheckedChange = { AudioEffects.setLoudness(it) },
                    )
                }
            }

            item(key = "offline") {
                SettingsCard {
                    SwitchRow(
                        icon = Icons.Filled.CloudOff,
                        title = s.offlineMode,
                        hint = s.offlineModeHint,
                        checked = settings.offlineMode,
                        onCheckedChange = { viewModel.setOfflineMode(it) },
                    )
                }
            }

            // ---------------------------------------------------------------
            // Language
            // ---------------------------------------------------------------
            item(key = "group-language") {
                GroupHeader(Icons.Filled.Language, s.language, s.languageHint)
            }

            item(key = "language") {
                SettingsCard {
                    ChoiceRow("فارسی", selected = settings.language == AppLanguage.FA) {
                        if (settings.language != AppLanguage.FA) {
                            viewModel.setLanguage(AppLanguage.FA)
                        }
                    }
                    ChoiceRow("English", selected = settings.language == AppLanguage.EN) {
                        if (settings.language != AppLanguage.EN) {
                            viewModel.setLanguage(AppLanguage.EN)
                        }
                    }
                }
            }

            // ---------------------------------------------------------------
            // Storage & data
            // ---------------------------------------------------------------
            item(key = "group-storage") {
                GroupHeader(Icons.Filled.Storage, s.groupStorage, s.groupStorageHint)
            }

            item(key = "storage") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(s.appStorage, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(10.dp))
                        val stats = storage
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatTile(
                                label = s.cache,
                                value = stats?.let { formatBytes(it.cacheBytes, s) } ?: s.calculating,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                label = s.appData,
                                value = stats?.let { formatBytes(it.dataBytes, s) } ?: s.calculating,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                label = s.downloadedTracks,
                                value = stats?.let { s.n(it.downloadedTracks) } ?: s.calculating,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        TonalActionButton(
                            s.clearCache, Icons.Filled.CleaningServices, Modifier.fillMaxWidth(),
                        ) {
                            viewModel.clearCache { freed ->
                                onToast(
                                    if (freed > 0) "${s.cacheCleared} · ${formatBytes(freed, s)}"
                                    else s.cacheCleared,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            s.clearCacheHint, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "history-data") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(s.historyAndData, style = MaterialTheme.typography.titleSmall)
                    }
                    ActionRow(
                        Icons.Filled.Search, s.clearSearchHistory, s.clearSearchHistoryHint,
                    ) {
                        viewModel.clearSearchHistory()
                        onToast(s.searchHistoryCleared)
                    }
                    ActionRow(
                        Icons.Filled.Mic, s.clearRecognitionHistory, s.clearRecognitionHistoryHint,
                    ) {
                        viewModel.clearRecognitionHistory()
                        onToast(s.recognitionHistoryCleared)
                    }
                    ActionRow(
                        Icons.Filled.History, s.clearListeningHistory, s.clearListeningHistoryHint,
                    ) {
                        viewModel.clearListeningHistory()
                        onToast(s.listeningHistoryCleared)
                    }
                    ActionRow(
                        Icons.Filled.RestartAlt, s.replayOnboarding, s.replayOnboardingHint,
                    ) { onReplayOnboarding() }
                }
            }

            // ---------------------------------------------------------------
            // Downloads
            // ---------------------------------------------------------------
            item(key = "group-downloads") {
                GroupHeader(Icons.Filled.Download, s.groupDownloads, s.groupDownloadsHint)
            }

            item(key = "ytdlp") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.ytDlp, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    s.ytDlpHint, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    ytDlpVersion?.let { s.versionText(it) } ?: s.ytDlpUnknown,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                        when (val state = updateState) {
                            is YtDlpUpdateState.Running -> {
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    WavyCircularProgress(size = 24.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(s.updating, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is YtDlpUpdateState.Done -> {
                                Spacer(Modifier.height(12.dp))
                                StatusLine(
                                    Icons.Filled.Check,
                                    "${s.updated} · ${s.versionText(state.version)}",
                                    MaterialTheme.colorScheme.primary,
                                )
                            }
                            is YtDlpUpdateState.Failed -> {
                                Spacer(Modifier.height(12.dp))
                                StatusLine(
                                    Icons.Filled.ErrorOutline,
                                    "${s.updateFailed} (${state.detail})",
                                    MaterialTheme.colorScheme.error,
                                )
                            }
                            is YtDlpUpdateState.Blocked -> {
                                Spacer(Modifier.height(12.dp))
                                StatusLine(
                                    Icons.Filled.Info, s.updateBlocked,
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            else -> Unit
                        }
                        if (updateState != YtDlpUpdateState.Running) {
                            Spacer(Modifier.height(12.dp))
                            TonalActionButton(
                                s.updateYtDlp, Icons.Filled.SystemUpdate, Modifier.fillMaxWidth(),
                            ) { viewModel.updateYtDlp() }
                        }
                    }
                }
            }

            item(key = "download-folder") {
                SettingsCard {
                    InfoRow(Icons.Filled.Folder, s.downloadFolder, s.downloadFolderHint)
                }
            }

            // ---------------------------------------------------------------
            // About
            // ---------------------------------------------------------------
            item(key = "group-about") {
                GroupHeader(Icons.Filled.Info, s.about, s.groupAboutHint)
            }

            item(key = "about") {
                SettingsCard {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SonovaLogo(72.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(s.appName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "LOOMDEV by Mehdi Rajabi",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    InfoRow(
                        Icons.Filled.Info,
                        "${s.appName} · ${s.version} ${s.versionText(BuildConfig.VERSION_NAME)}",
                        s.aboutBody,
                    ) {
                        clipboard.setText(
                            AnnotatedString(
                                "Sonova ${BuildConfig.VERSION_NAME} by Mehdi Rajabi, " +
                                    "LOOMDEV by Mehdi Rajabi, yt-dlp " +
                                    (ytDlpVersion ?: "unknown"),
                            ),
                        )
                        onToast(s.copied)
                    }
                    InfoRow(
                        Icons.Filled.LibraryMusic,
                        "Mehdi Rajabi",
                        "LOOMDEV by Mehdi Rajabi",
                    )
                    InfoRow(
                        Icons.Filled.Info,
                        "GitHub",
                        "github.com/sudoRmMyLife/sonova",
                    ) {
                        runCatching {
                            uriHandler.openUri("https://github.com/sudoRmMyLife/sonova")
                        }
                    }
                    InfoRow(
                        Icons.Filled.Info,
                        s.licenses,
                        "MIT · Apache 2.0 · GPL 3.0 · LGPL 3.0",
                    ) { showLicenses = true }
                    InfoRow(
                        Icons.Filled.Share,
                        s.share,
                        "github.com/sudoRmMyLife/sonova",
                    ) {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                android.content.Intent.EXTRA_TEXT,
                                "Sonova — https://github.com/sudoRmMyLife/sonova",
                            )
                        }
                        runCatching {
                            context.startActivity(
                                android.content.Intent.createChooser(intent, s.share),
                            )
                        }
                    }
                }
            }

            // ---------------------------------------------------------------
            // Diagnostics
            // ---------------------------------------------------------------
            item(key = "group-diagnostics") {
                GroupHeader(Icons.Filled.BugReport, s.groupDiagnostics, s.diagnosticsHint)
            }

            item(key = "connection") {
                SectionHeader(s.connectionTest)
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            s.connectionTestHint, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (probing) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WavyCircularProgress(size = 24.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(s.testingConnection, style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            TonalActionButton(
                                s.runConnectionTest, Icons.Filled.Refresh, Modifier.fillMaxWidth(),
                            ) { viewModel.runConnectionTest() }
                        }
                        val results = probes
                        if (!results.isNullOrEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            results.forEach { probe ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Box(
                                        Modifier.padding(top = 5.dp).size(9.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (probe.ok) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.error,
                                            ),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            probe.label + " · " + s.n(probe.ms) + " ms",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            probe.host + " " + probe.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            TonalActionButton(
                                s.copyReport, Icons.Filled.ContentCopy, Modifier.fillMaxWidth(),
                            ) {
                                clipboard.setText(
                                    AnnotatedString(
                                        results.joinToString("\n") { probe ->
                                            (if (probe.ok) "OK " else "FAIL ") +
                                                probe.label + " " + probe.host + " " +
                                                probe.ms + "ms " + probe.detail
                                        },
                                    ),
                                )
                                onToast(s.copied)
                            }
                        }
                    }
                }
            }

            item(key = "diagnostics-actions") {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        TonalActionButton(
                            s.copyAllDiagnostics, Icons.Filled.ContentCopy, Modifier.fillMaxWidth(),
                        ) {
                            val all = buildString {
                                appendLine(
                                    "Sonova ${BuildConfig.VERSION_NAME} · yt-dlp " +
                                        (ytDlpVersion ?: "unknown"),
                                )
                                appendLine()
                                appendLine("== Connection test ==")
                                appendLine(
                                    probes?.joinToString("\n") { probe ->
                                        (if (probe.ok) "OK " else "FAIL ") +
                                            probe.label + " " + probe.host + " " +
                                            probe.ms + "ms " + probe.detail
                                    } ?: "(not run)",
                                )
                                appendLine()
                                appendLine("== Last play report ==")
                                appendLine(playReport ?: "(none)")
                                appendLine()
                                appendLine("== Last search report ==")
                                appendLine(searchReport ?: "(none)")
                                appendLine()
                                appendLine("== Last crash report ==")
                                appendLine(crashReport ?: "(none)")
                            }
                            clipboard.setText(AnnotatedString(all))
                            onToast(s.copied)
                        }
                        Spacer(Modifier.height(8.dp))
                        TonalActionButton(
                            s.clearLogs, Icons.Filled.DeleteSweep, Modifier.fillMaxWidth(),
                        ) {
                            viewModel.clearLogs()
                            onToast(s.logsCleared)
                        }
                    }
                }
            }

            item(key = "playReport") {
                ReportCard(
                    title = s.lastPlayReport,
                    report = playReport,
                    emptyText = s.noReportYet,
                    copyLabel = s.copyReport,
                    onCopy = { text ->
                        clipboard.setText(AnnotatedString(text))
                        onToast(s.copied)
                    },
                )
            }

            item(key = "searchReport") {
                ReportCard(
                    title = s.lastSearchReport,
                    report = searchReport,
                    emptyText = s.noReportYet,
                    copyLabel = s.copyReport,
                    onCopy = { text ->
                        clipboard.setText(AnnotatedString(text))
                        onToast(s.copied)
                    },
                )
            }

            item(key = "crashReport") {
                ReportCard(
                    title = s.lastCrashReport,
                    report = crashReport,
                    emptyText = s.noReportYet,
                    copyLabel = s.copyReport,
                    onCopy = { text ->
                        clipboard.setText(AnnotatedString(text))
                        onToast(s.copied)
                    },
                    clearLabel = s.clearReport,
                    onClear = { viewModel.clearCrashReport() },
                )
            }
        }
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text(s.licenses) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(s.licensesBody, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicenses = false }) { Text(s.close) }
            },
            shape = RoundedCornerShape(32.dp),
        )
    }
}

@Composable
private fun GroupHeader(icon: ImageVector, title: String, hint: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (hint != null) {
                Text(
                    hint, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PaletteCard(
    label: String,
    palette: ThemePalette,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val swatches = paletteSwatches(palette)
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberPressShape(interaction, rest = 20.dp, pressed = 14.dp)
    Column(
        modifier
            .pressScale(interaction, 0.95f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
            ) { onClick() }
            .semantics { this.selected = selected; role = Role.RadioButton }
            .padding(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            swatches.forEach { color ->
                Box(
                    Modifier.size(22.dp).clip(RoundedCornerShape(8.dp))
                        .background(color)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = if (selected) MaterialTheme.typography.titleSmallEmphasized
                else MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f), maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selected) {
                Icon(
                    Icons.Filled.Check, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                RoundedCornerShape(28.dp),
            ),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(vertical = 6.dp)) { content() }
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    hint: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else Color.Transparent,
            )
            .semantics { role = Role.RadioButton; this.selected = selected }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (hint != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    hint, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Check, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun Segment(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.heightIn(min = 44.dp)
            .semantics { role = Role.RadioButton; this.selected = selected }
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EqChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.heightIn(min = 44.dp)
            .semantics { role = Role.RadioButton; this.selected = selected }
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        border = if (selected) null else BorderStroke(
            1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Text(
            label, style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 11.dp),
            textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                hint, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    hint: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                hint, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 12.dp),
    ) {
        Text(
            value, style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatusLine(icon: ImageVector, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            icon, contentDescription = null, tint = tint,
            modifier = Modifier.padding(top = 1.dp).size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReportCard(
    title: String,
    report: String?,
    emptyText: String,
    copyLabel: String,
    onCopy: (String) -> Unit,
    clearLabel: String? = null,
    onClear: (() -> Unit)? = null,
) {
    SectionHeader(title)
    SettingsCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                report ?: emptyText,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            TonalActionButton(copyLabel, Icons.Filled.ContentCopy, Modifier.fillMaxWidth()) {
                onCopy(report ?: emptyText)
            }
            if (clearLabel != null && onClear != null) {
                Spacer(Modifier.height(8.dp))
                TonalActionButton(clearLabel, Icons.Filled.Refresh, Modifier.fillMaxWidth()) {
                    onClear()
                }
            }
        }
    }
}

@Composable
private fun InfoRow(
    icon: ImageVector, title: String, body: String, onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                body, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp).size(20.dp),
            )
        }
    }
}

private fun formatBytes(bytes: Long, s: Strings): String {
    val kb = 1024.0
    return when {
        bytes < kb -> if (s.fa) "${s.n(bytes)} بایت" else "${s.n(bytes)} B"
        bytes < kb * kb -> {
            val value = s.n("%.0f".format(bytes / kb))
            if (s.fa) "$value کیلوبایت" else "$value KB"
        }
        bytes < kb * kb * kb -> {
            val value = s.n("%.1f".format(bytes / (kb * kb)))
            if (s.fa) "$value مگابایت" else "$value MB"
        }
        else -> {
            val value = s.n("%.2f".format(bytes / (kb * kb * kb)))
            if (s.fa) "$value گیگابایت" else "$value GB"
        }
    }
}
