package app.unstream.android.ui

import androidx.compose.runtime.mutableStateOf

import androidx.compose.runtime.setValue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.unstream.android.core.DownloadJob
import app.unstream.android.core.DownloadState

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    actions: UiActions? = null,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val (active, finished) = remember(jobs) {
        jobs.partition {
            it.state != DownloadState.DONE && it.state != DownloadState.FAILED &&
                it.state != DownloadState.CANCELLED
        }
    }
    val pausedCount = jobs.count { it.state == DownloadState.PAUSED }
    val failedCount = jobs.count { it.state == DownloadState.FAILED }
    val doneCount = jobs.count { it.state == DownloadState.DONE }
    // Overall counts active work only: old finished or failed jobs must
    // not pin the bar below 100 percent forever.
    val overall = if (active.isEmpty()) 1f else {
        active.sumOf { it.progress.coerceIn(0f, 1f).toDouble() }
            .toFloat() / active.size
    }

    LazyColumn(state = viewModel.listState, modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item(key = "header") {
            Column(
                Modifier.fillMaxWidth().background(headerBrush())
                    .padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 16.dp),
            ) {
                Text(s.downloads, style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${s.n(active.size)} ${s.active} · ${s.n(finished.size)} ${s.finished}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (jobs.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        s.overallProgress + " · " + s.percentText((overall * 100).toInt()) +
                            " · " + s.n(doneCount) + "/" + s.n(jobs.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { overall.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        if (active.size > pausedCount) {
                            TonalActionButton(
                                s.pauseAll, Icons.Filled.Pause, Modifier.weight(1f),
                            ) { viewModel.pauseAll() }
                        }
                        if (pausedCount > 0) {
                            TonalActionButton(
                                s.resumeAll, Icons.Filled.PlayArrow, Modifier.weight(1f),
                            ) { viewModel.resumeAll() }
                        }
                        if (active.isNotEmpty()) {
                            TonalActionButton(
                                s.cancelAll, Icons.Filled.Close, Modifier.weight(1f),
                            ) { viewModel.cancelAll() }
                        }
                    }
                    if (failedCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        TonalActionButton(
                            s.retryFailed + " (" + s.n(failedCount) + ")",
                            Icons.Filled.Refresh, Modifier.fillMaxWidth(),
                        ) { viewModel.retryFailed() }
                    }
                }
                if (finished.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    TonalActionButton(s.clearFinished, Icons.Filled.Close) { viewModel.clearFinished() }
                }
            }
        }

        if (jobs.isEmpty()) {
            item(key = "empty") {
                EmptyState(Icons.Filled.Download, s.downloadsEmpty, s.downloadsEmptyHint)
            }
        }
        if (active.isNotEmpty()) {
            item(key = "activeHeader") { SectionHeader(s.active, count = active.size) }
            items(active, key = { it.id }) { job ->
                JobRow(
                    job,
                    onCancel = { viewModel.cancel(job.id) },
                    onRetry = if (job.state == DownloadState.PAUSED) {
                        { viewModel.retry(job.id) }
                    } else null,
                )
            }
        }
        if (finished.isNotEmpty()) {
            item(key = "finishedHeader") { SectionHeader(s.finished, count = finished.size) }
            items(finished, key = { it.id }) { job ->
                JobRow(
                    job, onCancel = null,
                    onRetry = if (job.state == DownloadState.FAILED ||
                        job.state == DownloadState.CANCELLED
                    ) ({ viewModel.retry(job.id) }) else null,
                    onPlay = if (job.state == DownloadState.DONE && actions != null) {
                        { actions.play(listOf(job.track), 0) }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun JobRow(
    job: DownloadJob,
    onCancel: (() -> Unit)?,
    onRetry: (() -> Unit)?,
    onPlay: (() -> Unit)? = null,
) {
    val s = LocalStrings.current
    val percent = (job.progress.coerceIn(0f, 1f) * 100).toInt()
    val stateColor = when (job.state) {
        DownloadState.DONE -> MaterialTheme.colorScheme.primary
        DownloadState.FAILED -> MaterialTheme.colorScheme.error
        DownloadState.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    var showRawError by remember(job.id) { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .then(if (onPlay != null) Modifier.clickable(onClick = onPlay) else Modifier),
        shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(job.track.artworkUrl, 52.dp, corner = 14.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        job.track.title, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        s.artistDisplay(job.track.artists),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                when (job.state) {
                    DownloadState.DONE -> Icon(
                        Icons.Filled.CheckCircle, contentDescription = s.stateDone,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    DownloadState.FAILED -> Icon(
                        Icons.Filled.ErrorOutline, contentDescription = s.stateFailed,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    else -> Unit
                }
                if (onCancel != null) {
                    Spacer(Modifier.width(6.dp))
                    JobIconButton(Icons.Filled.Close, s.cancel, onCancel)
                }
                if (onRetry != null) {
                    Spacer(Modifier.width(6.dp))
                    JobIconButton(Icons.Filled.Refresh, s.retry, onRetry)
                }
            }
            Spacer(Modifier.height(11.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    s.stateLabel(job.state), style = MaterialTheme.typography.labelMedium,
                    color = stateColor, fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Text(
                        s.qualityLabel(job.quality), style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (job.state == DownloadState.DOWNLOADING || job.state == DownloadState.CONVERTING) {
                    Text(
                        s.percentText(percent),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val eta = job.etaSec
                if (eta != null && eta > 0 && job.state == DownloadState.DOWNLOADING) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        s.etaText(eta),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (job.state != DownloadState.DONE && job.state != DownloadState.FAILED &&
                job.state != DownloadState.CANCELLED && job.state != DownloadState.PAUSED
            ) {
                Spacer(Modifier.height(9.dp))
                if (job.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { job.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                    )
                }
            }
            val error = job.error
            if (job.state == DownloadState.FAILED && !error.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    s.downloadErrorMessage(error), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = if (showRawError) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row {
                    Text(
                        if (showRawError) s.hideDetails else s.showDetails,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp))
                            .clickable { showRawError = !showRawError }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                    if (showRawError) {
                        Text(
                            s.copyDetails, style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    clipboard.setText(
                                        androidx.compose.ui.text.AnnotatedString(error),
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                        )
                    }
                }
                if (showRawError) {
                    Text(
                        error, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun JobIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(19.dp))
    }
}
