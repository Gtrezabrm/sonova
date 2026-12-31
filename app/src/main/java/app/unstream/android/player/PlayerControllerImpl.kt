package app.unstream.android.player

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.unstream.android.data.EmbeddedArt
import app.unstream.android.core.PlaybackProgress
import app.unstream.android.core.PlayerController
import app.unstream.android.core.Source
import app.unstream.android.core.PlayerState
import app.unstream.android.core.RepeatMode
import app.unstream.android.core.Track
import app.unstream.android.data.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * PlayerController backed by a MediaController connected to PlaybackService.
 *
 * The queue list here is the source of truth for the UI. Structural changes
 * update it immediately and are mirrored to the player timeline with the
 * matching move, remove, or add operation, so the current track and its
 * position are never disturbed by queue edits.
 *
 * Commands issued before the controller finishes connecting are queued and
 * replayed in order once it connects, so a fast tap on play right after
 * launch still works. State is updated optimistically for those commands
 * and then confirmed by player events.
 *
 * Position updates run on a 500ms ticker only while playing, and state is
 * only emitted when a value actually changes.
 */
class PlayerControllerImpl(context: Context) : PlayerController {

    private val appContext = context.applicationContext
    private val stats by lazy { AppGraph.stats(appContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())

    /**
     * Position, duration and buffered amount on their own flow. The
     * 500ms ticker updates only this, never PlayerState, so collecting
     * queue state does not recompose the app twice a second. Slider,
     * time labels, mini player progress and lyrics collect this.
     */
    override val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private var controller: MediaController? = null
    private var connecting = false
    private var everConnected = false
    private val pending = ArrayDeque<(MediaController) -> Unit>()

    private var consecutiveErrors = 0

    // Track id to the HLS URL already tried as a direct MediaItem, so the
    // container retry happens at most once per resolved URL.
    private val hlsRetried = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, String>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) =
                size > 32
        },
    )

    /** Ids whose resolved stream turned out to be a teaser, so the
     *  controller never silently retries the same 30 second clip. */
    private val previewRejected = HashSet<String>()
    private var tickerJob: Job? = null
    private var sleepJob: Job? = null
    private var sleepAfterTrack = false
    private var radioMetaJob: Job? = null
    private var radioMetaTrackId: String? = null

    // Player events can briefly report the old timeline right after a
    // structural command. Within this window the local queue and index win.
    private var lastStructuralAtMs = 0L

    init {
        StreamResolver.init(appContext)
        restorePersistedQueue()
        connect()
    }

    // Connection ------------------------------------------------------------

    private fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(
            appContext,
            ComponentName(appContext, PlaybackService::class.java),
        )
        val future = MediaController.Builder(appContext, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(disconnected: MediaController) {
                    scope.launch {
                        if (controller === disconnected) {
                            controller = null
                            connecting = false
                            _state.update {
                                it.copy(isReconnecting = true, isBuffering = false)
                            }
                            scheduleReconnect()
                        }
                    }
                }
            })
            .buildAsync()
        future.addListener({
            connecting = false
            val connected = try {
                future.get()
            } catch (e: Throwable) {
                Log.w(TAG, "Could not connect to PlaybackService", e)
                null
            }
            if (connected != null) {
                controller = connected
                reconnectAttempt = 0
                _state.update { it.copy(isReconnecting = false) }
                connected.addListener(playerListener)
                restoreQueueIfNeeded(connected)
                drainPending(connected)
                everConnected = true
                syncFromPlayer(connected)
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    /**
     * After a reconnect to a fresh service (for example the user swiped the
     * app away while paused, which stops the service but not the process),
     * push the remembered queue back so toggle and skips keep working.
     */
    private fun restoreQueueIfNeeded(connected: MediaController) {
        val current = _state.value
        if (current.queue.isEmpty() || connected.mediaItemCount > 0) return
        val index = current.index.coerceIn(0, current.queue.lastIndex)
        connected.shuffleModeEnabled = current.shuffle
        connected.repeatMode = when (current.repeat) {
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        }
        connected.playbackParameters =
            androidx.media3.common.PlaybackParameters(current.speed, 1f)
        connected.setMediaItems(
            current.queue.map { it.toMediaItem() },
            index,
            current.positionMs,
        )
        // Restored after process death stays paused without preparing:
        // preparing would resolve streams and hit the network for a queue
        // the user has not asked to play. toggle() prepares on demand.
        if (everConnected && current.isPlaying) {
            connected.prepare()
            connected.play()
        } else {
            connected.pause()
        }
    }

    private var reconnectAttempt = 0
    private var reconnectJob: Job? = null

    private fun scheduleReconnect() {
        if (reconnectJob?.isActive == true) return
        reconnectJob = scope.launch {
            // Backoff up to about 30 seconds, then give up quietly: the
            // next user command triggers a fresh connect attempt.
            while (controller == null && reconnectAttempt < 6) {
                delay(1000L shl reconnectAttempt)
                reconnectAttempt++
                connect()
                delay(500)
            }
            if (controller == null) {
                _state.update { it.copy(isReconnecting = false) }
            }
        }
    }

    private fun runOrQueue(command: (MediaController) -> Unit) {
        val connected = controller
        if (connected != null) {
            // A player command must never crash the UI thread.
            try {
                command(connected)
            } catch (e: Throwable) {
                Log.w(TAG, "Player command failed", e)
                _state.update {
                    it.copy(isBuffering = false, errorMessage = "other: playback failed")
                }
            }
        } else {
            // Cap pending commands: a dead service must not collect an
            // unbounded replay log.
            while (pending.size >= MAX_PENDING_COMMANDS) pending.removeFirst()
            pending.addLast(command)
            reconnectAttempt = 0
            connect()
        }
    }

    private fun drainPending(connected: MediaController) {
        while (pending.isNotEmpty()) {
            val command = pending.removeFirst()
            runCatching { command(connected) }
                .onFailure { Log.w(TAG, "Queued player command failed", it) }
        }
    }

    // Player events ---------------------------------------------------------

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            try {
                syncFromPlayer(player)
            } catch (e: Throwable) {
                Log.w(TAG, "Player sync failed", e)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (sleepAfterTrack &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                sleepAfterTrack = false
                _state.update {
                    it.copy(sleepFinishTrack = false, isPlaying = false)
                }
                controller?.let { connected ->
                    connected.pause()
                    connected.seekTo(0L)
                }
            }
            _state.value.current?.let { stats.recordPlay(it) }
            // Warm the track after the new current one so the next skip or
            // auto-advance does not wait on yt-dlp.
            warmNext()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState != Player.STATE_READY) return
            // Real length is known only now. If the stream is a teaser
            // (30 second preview, snippet, truncated file) it must not
            // pass as the song: flag the row, surface the reason and skip.
            consecutiveErrors = 0
            _state.update {
                it.copy(
                    failedIndices = it.failedIndices - it.index,
                    errorMessage = null,
                )
            }
            warmNext()
        }

        override fun onPlayerError(error: PlaybackException) {
            try {
                handleError(error)
            } catch (e: Throwable) {
                Log.w(TAG, "Error handling failed", e)
                _state.update {
                    it.copy(isPlaying = false, isBuffering = false)
                }
            }
        }
    }

    private fun syncFromPlayer(player: Player) {
        val current = _state.value
        var queue = current.queue
        if (queue.isEmpty() && player.mediaItemCount > 0) {
            // Reconnected to a service that was already playing: rebuild the
            // queue from the timeline metadata.
            queue = (0 until player.mediaItemCount).mapNotNull {
                player.getMediaItemAt(it).toTrackOrNull()
            }
        }

        val withinStructuralWindow =
            System.currentTimeMillis() - lastStructuralAtMs < STRUCTURAL_GUARD_MS
        val playerIndex = if (player.mediaItemCount > 0) player.currentMediaItemIndex else -1
        val index = when {
            queue.isEmpty() -> -1
            withinStructuralWindow &&
                queue.getOrNull(current.index)?.id != player.currentMediaItem?.mediaId ->
                current.index.coerceIn(0, queue.lastIndex)
            playerIndex >= 0 -> playerIndex.coerceIn(0, queue.lastIndex)
            else -> current.index.coerceIn(0, queue.lastIndex)
        }

        val isBuffering = player.playbackState == Player.STATE_BUFFERING
        val isPlaying = player.isPlaying || (player.playWhenReady && isBuffering)
        val durationMs = when {
            player.duration > 0 -> player.duration
            else -> (queue.getOrNull(index)?.durationSec ?: 0) * 1000L
        }

        val repeat = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
            else -> RepeatMode.OFF
        }
        val nextIndex = if (player.mediaItemCount > 0) {
            player.nextMediaItemIndex
        } else {
            -1
        }
        val position = player.currentPosition.coerceAtLeast(0L)
        _progress.value = PlaybackProgress(
            positionMs = position,
            durationMs = durationMs,
            bufferedMs = player.bufferedPosition.coerceAtLeast(0L),
        )
        val currentTrack = queue.getOrNull(index)
        val isRadio = currentTrack?.source == Source.RADIO
        val sameTrack = current.current?.id == currentTrack?.id
        val liveTitle = if (isRadio && sameTrack) current.liveTitle else null
        val liveArtist = if (isRadio && sameTrack) current.liveArtist else null
        val next = current.copy(
            queue = queue,
            index = index,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            // Position lives in the progress flow while playing. State
            // keeps the last settled position for restore and previous.
            positionMs = if (isPlaying) current.positionMs else position,
            durationMs = durationMs,
            bufferedMs = player.bufferedPosition.coerceAtLeast(0L),
            shuffle = player.shuffleModeEnabled,
            repeat = repeat,
            speed = player.playbackParameters.speed,
            nextIndex = nextIndex,
            canNext = nextIndex >= 0 || repeat != RepeatMode.OFF,
            canPrevious = index > 0 || position > PREVIOUS_RESTART_THRESHOLD_MS,
            liveTitle = liveTitle,
            liveArtist = liveArtist,
        )
        if (next != current) _state.value = next
        updateTicker(isPlaying)
        updateRadioMetadata()
    }

    /**
     * While a radio station plays, follow its ICY now-playing announcements
     * so the player, notification-adjacent UI and lyrics lookup know which
     * song is actually on air. Reconnects quietly if the stream drops.
     */
    private fun updateRadioMetadata() {
        val state = _state.value
        val track = state.current
        val streamUrl = track?.sourceUrl
        val shouldPoll = track?.source == Source.RADIO && !streamUrl.isNullOrBlank() &&
            state.isPlaying
        if (!shouldPoll) {
            radioMetaJob?.cancel()
            radioMetaJob = null
            radioMetaTrackId = null
            return
        }
        if (radioMetaJob?.isActive == true && radioMetaTrackId == track.id) return
        radioMetaJob?.cancel()
        radioMetaTrackId = track.id
        val stationId = track.id
        radioMetaJob = scope.launch {
            var failures = 0
            while (isActive) {
                val started = System.currentTimeMillis()
                try {
                    AppGraph.icy.stream(streamUrl).collect { raw ->
                        failures = 0
                        val parsed = app.unstream.android.data.splitIcyTitle(raw)
                        if (parsed != null && _state.value.current?.id == stationId) {
                            _state.update {
                                if (it.current?.id != stationId) it
                                else it.copy(liveTitle = parsed.title, liveArtist = parsed.artist)
                            }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
                if (!isActive) break
                // A healthy stream runs for minutes; ending quickly means
                // it dropped or lacks ICY metadata. Back off to avoid
                // hammering the station server.
                if (System.currentTimeMillis() - started < 5_000L) failures++
                delay((2_000L * (failures + 1).coerceAtMost(5)))
            }
        }
    }

    private fun updateTicker(playing: Boolean) {
        if (playing) {
            if (tickerJob?.isActive == true) return
            tickerJob = scope.launch {
                var ticks = 0
                while (isActive) {
                    delay(POSITION_TICK_MS)
                    val connected = controller ?: break
                    val position = connected.currentPosition.coerceAtLeast(0L)
                    val duration = if (connected.duration > 0) {
                        connected.duration
                    } else {
                        _state.value.durationMs
                    }
                    val progress = PlaybackProgress(
                        positionMs = position,
                        durationMs = duration,
                        bufferedMs = connected.bufferedPosition.coerceAtLeast(0L),
                    )
                    if (_progress.value != progress) _progress.value = progress
                    // Coarse buffered updates for the slider track: state
                    // emits at most every couple of seconds of buffering,
                    // not on every position tick.
                    val buffered = progress.bufferedMs
                    val stateBuffered = _state.value.bufferedMs
                    if (kotlin.math.abs(buffered - stateBuffered) >= 2000L ||
                        (buffered >= duration && stateBuffered < duration && duration > 0)
                    ) {
                        _state.update { it.copy(bufferedMs = buffered) }
                    }
                    ticks++
                    if (ticks % PERSIST_EVERY_TICKS == 0) {
                        _state.update { it.copy(positionMs = position) }
                        _state.value.current?.takeIf { !it.isRadio }?.let {
                            stats.saveResume(it, position)
                        }
                        persistQueue()
                    }
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun handleError(error: PlaybackException) {
        Log.w(TAG, "Playback error: ${error.errorCodeName}", error)
        val connected = controller ?: return
        val current = _state.value
        val failedTrack = current.current
        // SoundCloud serves some full tracks only as HLS (.m3u8). Resolved
        // lazily behind unstream://, ExoPlayer opened it as progressive and
        // reported an unsupported container. Rebuild this one item with
        // the resolved URL so the factory picks HlsMediaSource, and retry
        // once without surfacing an error or skipping the track.
        if (failedTrack != null &&
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        ) {
            val input = StreamResolver.inputFor(failedTrack)
            val resolved = if (!input.isNullOrBlank()) {
                StreamResolver.cachedUrl(failedTrack.id, input)
            } else null
            if (!resolved.isNullOrBlank() && isHlsUrl(resolved) &&
                hlsRetried.put(failedTrack.id, resolved) != resolved
            ) {
                val failedIndex = current.index
                lastStructuralAtMs = System.currentTimeMillis()
                val item = failedTrack.toMediaItem(resolved)
                connected.replaceMediaItem(failedIndex, item)
                connected.seekTo(failedIndex, current.positionMs.coerceAtLeast(0L))
                connected.prepare()
                if (!connected.playWhenReady) connected.play()
                _state.update { it.copy(isBuffering = true, errorMessage = null) }
                return
            }
        }
        // A cached stream URL may have expired or been rejected. Drop it so
        // the next attempt resolves fresh.
        failedTrack?.let { StreamResolver.invalidate(it.id) }
        consecutiveErrors++
        val failedIndex = current.index
        val message = errorMessageFor(error, current.current)

        val atLast = current.index >= current.queue.lastIndex
        // Stop after three consecutive failures instead of burning
        // through the whole queue in silence.
        val canSkip = current.queue.size > 1 &&
            consecutiveErrors < MAX_CONSECUTIVE_ERRORS &&
            !(atLast && current.repeat == RepeatMode.OFF && !current.shuffle)

        if (!canSkip) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = message,
                    failedIndices = it.failedIndices + failedIndex,
                )
            }
            connected.pause()
            persistQueue()
            return
        }

        // Skip the broken track and keep going, following the real
        // timeline order so shuffle stays honest. The error still
        // surfaces once, with the failed row marked.
        val timelineNext = connected.nextMediaItemIndex
        val target = when {
            timelineNext >= 0 && timelineNext != current.index -> timelineNext
            current.index + 1 < current.queue.size -> current.index + 1
            else -> 0
        }
        val wasPlayWhenReady = connected.playWhenReady
        lastStructuralAtMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                index = target,
                positionMs = 0L,
                isBuffering = true,
                errorMessage = message,
                failedIndices = it.failedIndices + failedIndex,
            )
        }
        connected.seekTo(target, 0L)
        connected.prepare()
        if (wasPlayWhenReady) connected.play()
    }

    /**
     * Detects a stream whose real duration betrays it as a preview and
     * reacts like a failed track: mark it, explain, skip on. Returns
     * true when it acted, so the caller does not clear the error.
     */
    private fun rejectIfPreview(): Boolean {
        val connected = controller ?: return false
        val current = _state.value
        val track = current.current ?: return false
        if (track.source == Source.RADIO) return false
        val actualMs = connected.duration
        if (actualMs <= 0) return false
        val actualSec = (actualMs / 1000L).toInt()
        val preview = app.unstream.android.data.isTruncatedAudio(
            actualSec, track.durationSec,
        ) || (track.durationSec == null &&
            track.source != Source.LOCAL &&
            actualSec < app.unstream.android.data.MIN_FULL_TRACK_SEC)
        if (!preview) return false
        // This URL is a teaser: never hand it out again, and never treat
        // a background resolve of this id as "warm and ready".
        StreamResolver.invalidate(track.id)
        StreamResolver.markPreviewRejected(track.id)
        previewRejected += track.id
        Log.w(
            TAG,
            "Preview stream rejected for ${track.id}: ${actualSec}s " +
                "of ${track.durationSec ?: "?"}s",
        )
        val atLast = current.index >= current.queue.lastIndex
        val canSkip = current.queue.size > 1 &&
            consecutiveErrors < MAX_CONSECUTIVE_ERRORS &&
            !(atLast && current.repeat == RepeatMode.OFF && !current.shuffle)
        if (!canSkip) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "preview_only: ${track.title}",
                    failedIndices = it.failedIndices + current.index,
                )
            }
            connected.pause()
            persistQueue()
            return true
        }
        consecutiveErrors++
        val target = if (current.index + 1 < current.queue.size) {
            current.index + 1
        } else {
            0
        }
        val wasPlaying = connected.playWhenReady
        lastStructuralAtMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                index = target,
                positionMs = 0L,
                isBuffering = true,
                errorMessage = "preview_only: ${track.title}",
                failedIndices = it.failedIndices + current.index,
            )
        }
        connected.seekTo(target, 0L)
        connected.prepare()
        if (wasPlaying) connected.play()
        return true
    }

    private fun warmNext() {
        val current = _state.value
        val nextIndex = controller?.nextMediaItemIndex ?: current.nextIndex
        val target = if (nextIndex >= 0) {
            current.queue.getOrNull(nextIndex)
        } else {
            current.queue.getOrNull(current.index + 1)
        }
        StreamResolver.warm(target, scope)
    }

    /** Kind prefixed message the UI localizes, with the track title. */
    private fun isHlsUrl(url: String): Boolean =
        runCatching { java.net.URI(url).path }.getOrNull()
            ?.contains(".m3u8", ignoreCase = true) == true ||
            url.contains(".m3u8", ignoreCase = true)

    private fun errorMessageFor(error: PlaybackException, track: Track?): String {
        val causes = generateSequence<Throwable>(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
        val kind = when {
            app.unstream.android.data.isBotCheck(causes) -> "bot_check"
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "network"
            error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                "not_found"
            else -> app.unstream.android.data.errorKind(causes)
        }
        val title = track?.title?.takeIf { it.isNotBlank() }
        val detail = generateSequence<Throwable>(error) { it.cause }
            .mapNotNull { it.message }
            .firstOrNull { it.startsWith("other:") }
            ?.removePrefix("other:")?.trim()?.take(140)
        val base = if (title != null) "$kind: $title" else "$kind: playback failed"
        return if (detail.isNullOrBlank()) base else "$base | $detail"
    }

    // PlayerController ------------------------------------------------------

    override fun play(tracks: List<Track>, startIndex: Int) {
        try {
            playInternal(tracks, startIndex)
        } catch (e: Throwable) {
            // Bad metadata, a dead session, a native Error: surface a
            // playback error, never crash on a play tap.
            Log.w(TAG, "Play failed", e)
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "other: " +
                        (tracks.getOrNull(startIndex)?.title?.takeIf { t -> t.isNotBlank() }
                            ?: "playback failed"),
                )
            }
        }
    }

    private fun playInternal(tracks: List<Track>, startIndex: Int) {
        if (tracks.isEmpty()) {
            lastStructuralAtMs = System.currentTimeMillis()
            _state.update {
                it.copy(
                    queue = emptyList(),
                    index = -1,
                    isPlaying = false,
                    isBuffering = false,
                    positionMs = 0L,
                    durationMs = 0L,
                )
            }
            persistQueue()
            runOrQueue { connected ->
                connected.stop()
                connected.clearMediaItems()
            }
            return
        }
        // Sanitize: blank ids or titles from a provider must not reach
        // the session. The tapped track keeps its position.
        val clean = tracks.map { track ->
            track.copy(
                id = track.id.ifBlank { "track-${track.title.hashCode()}" },
                title = track.title.ifBlank { "Unknown" },
                artists = track.artists.filter { it.isNotBlank() }
                    .ifEmpty { listOf("") },
                artworkUrl = track.artworkUrl?.takeIf {
                    it.startsWith("http://") || it.startsWith("https://") ||
                        it.startsWith("${EmbeddedArt.SCHEME}:")
                },
                sourceUrl = track.sourceUrl?.takeIf { it.isNotBlank() },
            )
        }
        // Cap the queue: media items for a 10000 track playlist risk
        // binder limits and help nobody. The start track always stays.
        val from = if (clean.size > MAX_QUEUE_SIZE) {
            (startIndex - MAX_QUEUE_SIZE / 2)
                .coerceIn(0, clean.size - MAX_QUEUE_SIZE)
        } else {
            0
        }
        val capped = clean.subList(from, minOf(clean.size, from + MAX_QUEUE_SIZE))
        val start = (startIndex - from).coerceIn(0, capped.lastIndex)
        // Long tracks resume where they left off. Live radio starts fresh.
        val startPositionMs = if (capped[start].isRadio) 0L else stats.resumeMs(capped[start])
        stats.recordPlay(capped[start])
        lastStructuralAtMs = System.currentTimeMillis()
        consecutiveErrors = 0
        if (StreamResolver.needsResolve(capped[start])) StreamResolver.preInit()
        _state.update {
            it.copy(
                queue = capped,
                index = start,
                isPlaying = true,
                isBuffering = StreamResolver.needsResolve(capped[start]),
                positionMs = startPositionMs,
                bufferedMs = 0L,
                durationMs = (capped[start].durationSec ?: 0) * 1000L,
                errorMessage = null,
                failedIndices = emptySet(),
                liveTitle = null,
                liveArtist = null,
            )
        }
        updateRadioMetadata()
        _progress.value = PlaybackProgress(
            positionMs = startPositionMs,
            durationMs = (capped[start].durationSec ?: 0) * 1000L,
        )
        persistQueue()
        val items = capped.map { it.toMediaItem() }
        runOrQueue { connected ->
            connected.setMediaItems(items, start, startPositionMs)
            connected.prepare()
            connected.play()
        }
        updateTicker(true)
    }

    override fun toggle() {
        if (_state.value.queue.isEmpty()) return
        _state.update {
            it.copy(
                isPlaying = !it.isPlaying,
                positionMs = _progress.value.positionMs,
                errorMessage = null,
            )
        }
        persistQueue()
        runOrQueue { connected ->
            val playing = connected.isPlaying ||
                (connected.playWhenReady &&
                    connected.playbackState == Player.STATE_BUFFERING)
            if (playing) {
                connected.pause()
            } else {
                when (connected.playbackState) {
                    Player.STATE_ENDED -> {
                        val restartIndex =
                            if (connected.mediaItemCount > 1 &&
                                connected.currentMediaItemIndex >= connected.mediaItemCount - 1
                            ) {
                                0
                            } else {
                                connected.currentMediaItemIndex.coerceAtLeast(0)
                            }
                        connected.seekTo(restartIndex, 0L)
                        connected.prepare()
                    }
                    Player.STATE_IDLE -> connected.prepare()
                }
                connected.play()
            }
        }
    }

    override fun next() {
        if (_state.value.queue.isEmpty()) return
        runOrQueue { connected ->
            connected.seekToNextMediaItem()
            if (connected.playbackState == Player.STATE_IDLE && connected.playWhenReady) {
                connected.prepare()
            }
        }
    }

    override fun previous() {
        if (_state.value.queue.isEmpty()) return
        if (_progress.value.positionMs > PREVIOUS_RESTART_THRESHOLD_MS) {
            _state.update { it.copy(positionMs = 0L) }
            _progress.value = _progress.value.copy(positionMs = 0L)
            runOrQueue { it.seekTo(0L) }
        } else {
            runOrQueue { it.seekToPreviousMediaItem() }
        }
    }

    override fun seekTo(ms: Long) {
        val duration = _progress.value.durationMs
        val target = ms.coerceAtLeast(0L)
            .let { if (duration > 0) it.coerceAtMost(duration) else it }
        _state.update { it.copy(positionMs = target) }
        _progress.value = _progress.value.copy(positionMs = target)
        runOrQueue { it.seekTo(target) }
    }

    override fun setShuffle(on: Boolean) {
        _state.update { it.copy(shuffle = on) }
        persistQueue()
        runOrQueue { it.shuffleModeEnabled = on }
    }

    override fun cycleRepeat() {
        val next = when (_state.value.repeat) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _state.update { it.copy(repeat = next) }
        persistQueue()
        runOrQueue { connected ->
            connected.repeatMode = when (next) {
                RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            }
        }
    }

    override fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        _state.update { it.copy(speed = clamped) }
        persistQueue()
        runOrQueue {
            it.playbackParameters =
                androidx.media3.common.PlaybackParameters(clamped, 1f)
        }
    }

    override fun setSleepTimer(minutes: Int?) {
        setSleepTimer(minutes, finishCurrentTrack = false)
    }

    /**
     * Sleep timer. With finishCurrentTrack the timer lets the current track
     * play to its end and pauses on the transition instead of cutting the
     * music mid-song.
     */
    fun setSleepTimer(minutes: Int?, finishCurrentTrack: Boolean) {
        sleepJob?.cancel()
        sleepJob = null
        sleepAfterTrack = false
        runOrQueue { it.volume = 1f }
        // "End of track" arms a flag right away. Waiting on a timer here
        // was racy: the track could finish first and the next one played on.
        if (finishCurrentTrack) {
            val active = _state.value.queue.isNotEmpty() && _state.value.isPlaying
            sleepAfterTrack = active
            _state.update {
                it.copy(
                    sleepTimerEndMs = if (active) System.currentTimeMillis() else null,
                    sleepFinishTrack = active,
                )
            }
            return
        }
        if (minutes == null || minutes <= 0) {
            _state.update {
                it.copy(sleepTimerEndMs = null, sleepFinishTrack = false)
            }
            return
        }
        val endMs = System.currentTimeMillis() + minutes * 60_000L
        _state.update {
            it.copy(sleepTimerEndMs = endMs, sleepFinishTrack = false)
        }
        sleepJob = scope.launch {
            // Fade the last ten seconds instead of cutting mid-song.
            val totalMs = minutes * 60_000L
            if (totalMs > 15_000) {
                delay(totalMs - 10_000)
                val steps = 20
                for (step in 1..steps) {
                    if (!_state.value.isPlaying) break
                    val volume = 1f - step.toFloat() / steps
                    runOrQueue { it.volume = volume }
                    delay(500)
                }
                if (_state.value.isPlaying) {
                    delay(10_000)
                }
            } else {
                delay(totalMs)
            }
            sleepAfterTrack = false
            _state.update {
                it.copy(
                    sleepTimerEndMs = null,
                    sleepFinishTrack = false,
                    isPlaying = false,
                )
            }
            runOrQueue {
                it.pause()
                it.volume = 1f
            }
        }
    }

    override fun moveInQueue(from: Int, to: Int) {
        val current = _state.value
        if (from !in current.queue.indices || to !in current.queue.indices || from == to) return
        val newQueue = current.queue.toMutableList().apply {
            add(to, removeAt(from))
        }
        val newIndex = when {
            current.index == from -> to
            from < current.index && to >= current.index -> current.index - 1
            from > current.index && to <= current.index -> current.index + 1
            else -> current.index
        }
        lastStructuralAtMs = System.currentTimeMillis()
        _state.update { it.copy(queue = newQueue, index = newIndex) }
        persistQueue()
        runOrQueue { connected ->
            if (from in 0 until connected.mediaItemCount &&
                to in 0 until connected.mediaItemCount
            ) {
                connected.moveMediaItem(from, to)
            }
        }
    }

    override fun removeFromQueue(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val newQueue = current.queue.toMutableList().apply { removeAt(index) }
        val removedCurrent = index == current.index
        val newIndex = when {
            newQueue.isEmpty() -> -1
            index < current.index -> current.index - 1
            removedCurrent -> minOf(current.index, newQueue.lastIndex)
            else -> current.index
        }
        lastStructuralAtMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                queue = newQueue,
                index = newIndex,
                positionMs = if (removedCurrent) 0L else it.positionMs,
                isPlaying = if (newQueue.isEmpty()) false else it.isPlaying,
                isBuffering = if (newQueue.isEmpty()) false else it.isBuffering,
                durationMs = if (newQueue.isEmpty()) {
                    0L
                } else if (removedCurrent) {
                    (newQueue.getOrNull(newIndex)?.durationSec ?: 0) * 1000L
                } else {
                    it.durationMs
                },
            )
        }
        persistQueue()
        val wasPlaying = current.isPlaying
        runOrQueue { connected ->
            if (index in 0 until connected.mediaItemCount) {
                connected.removeMediaItem(index)
                if (removedCurrent && newQueue.isNotEmpty() && wasPlaying) {
                    connected.prepare()
                    connected.play()
                }
            }
        }
    }

    override fun playNext(track: Track) {
        val current = _state.value
        if (current.queue.isEmpty()) {
            play(listOf(track))
            return
        }
        if (current.queue.size >= MAX_QUEUE_SIZE) return
        val insertAt = (current.index + 1).coerceIn(0, current.queue.size)
        val newQueue = current.queue.toMutableList().apply { add(insertAt, track) }
        lastStructuralAtMs = System.currentTimeMillis()
        _state.update { it.copy(queue = newQueue) }
        persistQueue()
        val item = track.toMediaItem()
        runOrQueue { connected ->
            connected.addMediaItem(
                insertAt.coerceAtMost(connected.mediaItemCount),
                item,
            )
        }
        StreamResolver.warm(track, scope)
    }

    override fun addToQueue(track: Track) {
        val current = _state.value
        if (current.queue.isEmpty()) {
            lastStructuralAtMs = System.currentTimeMillis()
            _state.update {
                it.copy(
                    queue = listOf(track),
                    index = 0,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = (track.durationSec ?: 0) * 1000L,
                )
            }
            val item = track.toMediaItem()
            runOrQueue { connected -> connected.setMediaItem(item) }
            return
        }
        if (current.queue.size >= MAX_QUEUE_SIZE) return
        lastStructuralAtMs = System.currentTimeMillis()
        _state.update { it.copy(queue = it.queue + track) }
        persistQueue()
        val item = track.toMediaItem()
        runOrQueue { connected -> connected.addMediaItem(item) }
    }

    /** Stop playback, clear the queue and forget the persisted queue. */
    override fun stop() {
        lastStructuralAtMs = System.currentTimeMillis()
        sleepJob?.cancel()
        sleepJob = null
        sleepAfterTrack = false
        radioMetaJob?.cancel()
        radioMetaJob = null
        radioMetaTrackId = null
        consecutiveErrors = 0
        _state.update {
            it.copy(
                queue = emptyList(),
                index = -1,
                isPlaying = false,
                isBuffering = false,
                positionMs = 0L,
                durationMs = 0L,
                bufferedMs = 0L,
                errorMessage = null,
                failedIndices = emptySet(),
                nextIndex = -1,
                canNext = false,
                canPrevious = false,
                sleepTimerEndMs = null,
                sleepFinishTrack = false,
                liveTitle = null,
                liveArtist = null,
            )
        }
        _progress.value = PlaybackProgress()
        persistQueue()
        runOrQueue { connected ->
            connected.stop()
            connected.clearMediaItems()
        }
    }

    // Persistence -----------------------------------------------------------
    // Queue, index, position and modes survive process death. Restored
    // paused: the mini player shows where listening left off, nothing
    // starts playing on its own.

    private val persistLock = Any()

    private fun persistQueue() {
        scope.launch(Dispatchers.IO) {
            // Snapshot inside the lock so writes land in state order,
            // never an older queue overwriting a newer one.
            synchronized(persistLock) {
            val snapshot = _state.value
            runCatching {
                val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (snapshot.queue.isEmpty()) {
                    prefs.edit().remove(KEY_QUEUE).apply()
                    return@launch
                }
                val array = org.json.JSONArray()
                for (track in snapshot.queue) array.put(trackToJson(track))
                val obj = org.json.JSONObject()
                    .put("tracks", array)
                    .put("index", snapshot.index)
                    .put("positionMs", snapshot.positionMs)
                    .put("shuffle", snapshot.shuffle)
                    .put("repeat", snapshot.repeat.name)
                    .put("speed", snapshot.speed.toDouble())
                prefs.edit().putString(KEY_QUEUE, obj.toString()).apply()
            }
            }
        }
    }

    private fun restorePersistedQueue() {
        val raw = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_QUEUE, null) ?: return
        val restored = runCatching {
            val obj = org.json.JSONObject(raw)
            val array = obj.optJSONArray("tracks") ?: return@runCatching null
            val tracks = (0 until array.length()).mapNotNull { i ->
                array.optJSONObject(i)?.let { trackFromJson(it) }
            }
            if (tracks.isEmpty()) return@runCatching null
            val index = obj.optInt("index", 0).coerceIn(0, tracks.lastIndex)
            PlayerState(
                queue = tracks,
                index = index,
                isPlaying = false,
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                durationMs = (tracks[index].durationSec ?: 0) * 1000L,
                shuffle = obj.optBoolean("shuffle", false),
                repeat = runCatching {
                    RepeatMode.valueOf(obj.optString("repeat"))
                }.getOrDefault(RepeatMode.OFF),
                speed = obj.optDouble("speed", 1.0).toFloat()
                    .coerceIn(MIN_SPEED, MAX_SPEED),
                canNext = index < tracks.lastIndex,
                canPrevious = index > 0,
                nextIndex = if (index < tracks.lastIndex) index + 1 else -1,
            )
        }.getOrNull() ?: return
        _state.value = restored
        _progress.value = PlaybackProgress(
            positionMs = restored.positionMs,
            durationMs = restored.durationMs,
        )
    }

    // previewUrl is intentionally omitted: it is an expiring signed URL.
    private fun trackToJson(track: Track): org.json.JSONObject =
        org.json.JSONObject()
            .put("id", track.id)
            .put("title", track.title)
            .put("artists", org.json.JSONArray(track.artists))
            .put("album", track.album ?: org.json.JSONObject.NULL)
            .put("durationSec", track.durationSec ?: org.json.JSONObject.NULL)
            .put("artworkUrl", track.artworkUrl ?: org.json.JSONObject.NULL)
            .put("source", track.source.name)
            .put("sourceUrl", track.sourceUrl ?: org.json.JSONObject.NULL)
            .put("releaseDate", track.releaseDate ?: org.json.JSONObject.NULL)
            .put("trackNumber", track.trackNumber ?: org.json.JSONObject.NULL)
            .put("localUri", track.localUri ?: org.json.JSONObject.NULL)
            .put("localPath", track.localPath ?: org.json.JSONObject.NULL)
            .put("addedAt", track.addedAt)

    private fun trackFromJson(obj: org.json.JSONObject): Track? {
        val id = obj.optString("id").ifBlank { return null }
        val artistsArray = obj.optJSONArray("artists")
        val artists = if (artistsArray != null) {
            (0 until artistsArray.length()).map { artistsArray.optString(it) }
        } else {
            listOf("")
        }
        fun optNullableString(key: String): String? =
            if (obj.isNull(key)) null else obj.optString(key).ifBlank { null }
        return Track(
            id = id,
            title = obj.optString("title"),
            artists = artists.ifEmpty { listOf("") },
            album = optNullableString("album"),
            durationSec = if (obj.isNull("durationSec")) null
            else obj.optInt("durationSec").takeIf { it > 0 },
            artworkUrl = optNullableString("artworkUrl"),
            source = runCatching { Source.valueOf(obj.optString("source")) }
                .getOrDefault(Source.LOCAL),
            sourceUrl = optNullableString("sourceUrl"),
            // Preview URLs are signed and expire, so they are never
            // written to the queue state and must not be restored from
            // an older or hand-edited state either. Resolution will fetch
            // a fresh full stream or fall back again.
            previewUrl = null,
            releaseDate = optNullableString("releaseDate"),
            trackNumber = if (obj.isNull("trackNumber")) null
            else obj.optInt("trackNumber").takeIf { it > 0 },
            localUri = optNullableString("localUri"),
            localPath = optNullableString("localPath"),
            addedAt = obj.optLong("addedAt", 0L),
        )
    }

    private companion object {
        const val TAG = "PlayerController"
        const val POSITION_TICK_MS = 500L
        const val STRUCTURAL_GUARD_MS = 1_200L
        const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 2f
        const val MAX_QUEUE_SIZE = 1000
        const val MAX_PENDING_COMMANDS = 32
        const val MAX_CONSECUTIVE_ERRORS = 3
        const val PERSIST_EVERY_TICKS = 20
        const val PREFS = "player"
        const val KEY_QUEUE = "queue_state"
    }
}
