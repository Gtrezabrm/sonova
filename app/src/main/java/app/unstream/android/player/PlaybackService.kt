package app.unstream.android.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.IOException

/**
 * Foreground playback service. Owns the ExoPlayer and the media session so
 * playback, the notification, lock screen controls, and Bluetooth buttons
 * keep working while the UI is gone.
 *
 * Stream resolution lives in the data source: media items for non-local
 * tracks carry an unstream:// URI, and the resolving data source swaps it
 * for a direct stream URL from StreamResolver when the player opens it.
 * That makes every entry point work the same way, including auto-advance
 * and notification skips, with the cache making repeats instant.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        StreamResolver.init(this)
        // No yt-dlp pre-init here: unpacking Python at service creation
        // taxes every app start. First play intent warms it instead.
        createPlaybackChannel()

        val exoPlayer = buildPlayer()
        // Audio effects are optional polish: a vendor DSP failure must
        // never take playback down with it.
        runCatching {
            AudioEffects.init(this)
            AudioEffects.attachSession(exoPlayer.audioSessionId)
        }
        val player = MusicPlayer(exoPlayer)

        val sessionActivity = packageManager.getLaunchIntentForPackage(packageName)
            ?.apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            ?.let { intent ->
                PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }

        val builder = MediaSession.Builder(this, player)
        if (sessionActivity != null) builder.setSessionActivity(sessionActivity)
        session = builder.build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setNotificationId(NOTIFICATION_ID)
                .build()
        )
    }

    /**
     * Only our own app, trusted system controllers and known car or
     * Bluetooth packages may control playback. The service is exported
     * for the system, not for every app on the phone.
     */
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val pkg = controllerInfo.packageName
        val allowed = pkg == packageName || controllerInfo.isTrusted ||
            pkg in TRUSTED_PACKAGES
        return if (allowed) session else null
    }

    private fun createPlaybackChannel() {
        if (android.os.Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val persian = getSharedPreferences("settings_mirror", Context.MODE_PRIVATE)
            .getString("language", "EN") != "EN"
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                if (persian) "پخش" else "Playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) },
        )
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { AudioEffects.release() }
        session?.run {
            runCatching { player.release() }
            runCatching { release() }
        }
        session = null
        super.onDestroy()
    }

    private fun buildPlayer(): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Modest buffers for weak hardware and shaky networks: enough to
        // ride out a dropout, small enough to start fast and stay light
        // on memory.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            )
            .setBackBuffer(BACK_BUFFER_MS, false)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(this)
            .setDataSourceFactory(resolvingDataSourceFactory())

        return ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            // Streaming is the primary path, so hold the network wake lock;
            // it also covers local files.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .build()
    }

    private fun resolvingDataSourceFactory(): DataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(BROWSER_UA)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)
        val upstream = DefaultDataSource.Factory(this, httpFactory)
        return ResolvingDataSource.Factory(upstream) { dataSpec ->
            val uri = dataSpec.uri
            if (uri.scheme != StreamResolver.SCHEME) {
                dataSpec
            } else {
                val trackId = uri.lastPathSegment ?: "unknown"
                val input = uri.getQueryParameter("u")
                val resolved = try {
                    StreamResolver.resolveBlocking(
                    trackId = trackId,
                    input = input,
                    catalogTitle = uri.getQueryParameter("t"),
                    catalogArtists = uri.getQueryParameter("ar")
                        ?.split("\n")?.filter { it.isNotBlank() }.orEmpty(),
                        catalogDurationSec = uri.getQueryParameter("d")
                            ?.toIntOrNull()?.takeIf { it > 0 },
                        previewUrl = uri.getQueryParameter("p")
                            ?.takeIf { it.isNotBlank() },
                    )
                } catch (e: Throwable) {
                    // Any resolve failure, native Error included, is a
                    // load error the player reports and skips past.
                    if (e is IOException) throw e
                    throw IOException(
                        "Stream resolve failed: ${e.javaClass.simpleName}: ${e.message}", e,
                    )
                }
                if (resolved.isBlank()) {
                    throw IOException("Empty stream URL for track $trackId")
                }
                dataSpec.withUri(Uri.parse(resolved))
            }
        }
    }

    private companion object {
        // googlevideo rejects unknown agents on some formats, so stream
        // requests carry a normal Android browser identity.
        const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        const val CHANNEL_ID = "unstream_playback"
        const val NOTIFICATION_ID = 1001
        const val MIN_BUFFER_MS = 15_000
        const val MAX_BUFFER_MS = 50_000
        const val BUFFER_FOR_PLAYBACK_MS = 1_500
        const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 3_000
        const val BACK_BUFFER_MS = 15_000
        const val SEEK_INCREMENT_MS = 10_000L
        val TRUSTED_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.projection.gearhead",
            "com.google.android.apps.automotive.templates.host",
        )
    }
}

/**
 * Player wrapper that gives the session music-app skip semantics no matter
 * which controller sends the command:
 *
 * - Previous restarts the track when more than 3 seconds in, otherwise it
 *   goes to the previous track.
 * - Next and previous move between tracks even in repeat-one mode, where
 *   ExoPlayer would otherwise trap the listener on the current track.
 *   Repeat-one still governs auto-advance when a track ends on its own.
 */
private class MusicPlayer(player: ExoPlayer) : ForwardingPlayer(player) {

    override fun seekToNextMediaItem() {
        if (mediaItemCount == 0) return
        val next = currentTimeline.getNextWindowIndex(
            currentMediaItemIndex,
            Player.REPEAT_MODE_OFF,
            shuffleModeEnabled,
        )
        when {
            next != C.INDEX_UNSET -> seekTo(next, 0L)
            repeatMode != Player.REPEAT_MODE_OFF -> seekTo(0, 0L)
            else -> Unit // Last track with repeat off: nothing after it.
        }
    }

    override fun seekToPreviousMediaItem() {
        if (mediaItemCount == 0) return
        if (currentPosition > PREVIOUS_RESTART_THRESHOLD_MS) {
            seekTo(0L)
            return
        }
        val previous = currentTimeline.getPreviousWindowIndex(
            currentMediaItemIndex,
            Player.REPEAT_MODE_OFF,
            shuffleModeEnabled,
        )
        if (previous != C.INDEX_UNSET) seekTo(previous, 0L) else seekTo(0L)
    }

    override fun seekToNext() = seekToNextMediaItem()

    override fun seekToPrevious() = seekToPreviousMediaItem()

    private companion object {
        const val PREVIOUS_RESTART_THRESHOLD_MS = 3_000L
    }
}
