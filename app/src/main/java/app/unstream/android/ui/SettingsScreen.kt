package app.unstream.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.foundation.border
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.unstream.android.BuildConfig
import app.unstream.android.core.AppLanguage
import app.unstream.android.core.Quality
import app.unstream.android.core.ThemeMode
import app.unstream.android.core.ThemePalette

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onToast: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    androidx.compose.runtime.LaunchedEffect(Unit) { viewModel.refreshVersion() }
    val s = LocalStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ytDlpVersion by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val probes by viewModel.probes.collectAsStateWithLifecycle()
    val probing by viewModel.probing.collectAsStateWithLifecycle()
    val crashReport by viewModel.crashReport.collectAsStateWithLifecycle()

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "header") {
            Column(
                Modifier.fillMaxWidth().background(headerBrush())
                    .padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 16.dp),
            ) {
                Text(s.settings, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(4.dp))
                Text(s.settingsHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item(key = "group-groupPlayback") { GroupHeader(Icons.Filled.PlayArrow, s.groupPlayback) }

        item(key = "offline") {
            SettingsCard {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(s.theme, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Midnight Gold is the house theme. Pick any palette, it applies everywhere and stays saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    val palettes = listOf(
                        ThemePalette.MIDNIGHT_GOLD to "Midnight Gold",
                        ThemePalette.ROYAL_PURPLE to "Royal Purple",
                        ThemePalette.OCEAN_SAPPHIRE to "Ocean Sapphire",
                        ThemePalette.ROSE_QUARTZ to "Rose Quartz",
                        ThemePalette.EMERALD to "Emerald",
                        ThemePalette.LIGHT_IVORY to "Light Ivory",
                    )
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

        item(key = "group-language") { GroupHeader(Icons.Filled.Language, s.language) }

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

        item(key = "group-about") { GroupHeader(Icons.Filled.Info, s.about) }

        item(key = "about") {
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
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
                        androidx.compose.ui.text.AnnotatedString(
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
                    "License",
                    "MIT. Based on Unstream by Amirali Beigi, unofficial Android build.",
                )
            }
        }
        item(key = "group-groupDiagnostics") { GroupHeader(Icons.Filled.BugReport, s.groupDiagnostics, s.diagnosticsHint) }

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
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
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
                            s.copyReport, Icons.Filled.Check, Modifier.fillMaxWidth(),
                        ) {
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(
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

        val playReport = viewModel.lastPlayReport()
        run {
            item(key = "playReport") {
                SectionHeader(s.lastPlayReport)
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            playReport ?: s.noReportYet,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 6,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        TonalActionButton(
                            s.copyReport, Icons.Filled.Check, Modifier.fillMaxWidth(),
                        ) {
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(playReport ?: s.noReportYet),
                            )
                            onToast(s.copied)
                        }
                    }
                }
            }
        }

        val searchReport = viewModel.lastSearchReport()
        run {
            item(key = "searchReport") {
                SectionHeader(s.lastSearchReport)
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            searchReport ?: s.noReportYet,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 6,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        TonalActionButton(
                            s.copyReport, Icons.Filled.Check, Modifier.fillMaxWidth(),
                        ) {
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(searchReport ?: s.noReportYet),
                            )
                            onToast(s.copied)
                        }
                    }
                }
            }
        }

        val crash = crashReport
        run {
            item(key = "crashReport") {
                SectionHeader(s.lastCrashReport)
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            crash ?: s.noReportYet,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 6,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        TonalActionButton(
                            s.copyReport, Icons.Filled.Check, Modifier.fillMaxWidth(),
                        ) {
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(crash ?: s.noReportYet),
                            )
                            onToast(s.copied)
                        }
                        Spacer(Modifier.height(8.dp))
                        TonalActionButton(
                            s.clearReport, Icons.Filled.Refresh, Modifier.fillMaxWidth(),
                        ) { viewModel.clearCrashReport() }
                    }
                }
            }
        }

    }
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
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable { onClick() }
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
                label, style = MaterialTheme.typography.titleSmall,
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
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                else androidx.compose.ui.graphics.Color.Transparent,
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
private fun Segment(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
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
    }
}
