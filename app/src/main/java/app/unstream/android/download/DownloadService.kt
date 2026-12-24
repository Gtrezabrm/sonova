package app.unstream.android.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import app.unstream.android.R
import app.unstream.android.core.DownloadState
import app.unstream.android.data.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service (dataSync) that keeps downloads alive with the screen
 * off and shows aggregate progress. Started by DownloadManagerImpl when
 * the first job becomes active, stops itself when nothing is active and
 * posts one completion summary for the batch.
 *
 * Text follows the saved app language, read from the settings mirror so
 * the service never flashes the wrong language. A partial wake lock and a
 * wifi lock are held only while jobs are active, because aggressive OEM
 * builds stall screen-off downloads without them.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observeJob: Job? = null
    private var lastText: String? = null
    private var lastPercent: Int = -1
    private var lastPostedAtMs: Long = 0L
    private var latestStartId: Int = 0
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    /** Job ids seen active in this batch, with their final states. */
    private val batchStates = HashMap<String, DownloadState>()

    private val persian: Boolean
        get() = getSharedPreferences("settings_mirror", Context.MODE_PRIVATE)
            .getString("language", "FA") != "EN"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        AppGraph.init(applicationContext)
        createChannel()
        if (observeJob == null) {
            // Only the first start posts the initial notification. Later
            // enqueues must not reset progress back to indeterminate.
            startForegroundCompat(
                buildNotification(downloadingText(), 0, indeterminate = true),
            )
            acquireLocks()
            observeJob = scope.launch { observeJobs() }
        }
        return START_NOT_STICKY
    }

    private suspend fun observeJobs() {
        AppGraph.downloads(applicationContext).jobs.collect { jobs ->
            val active = jobs.filter { it.state in ACTIVE_STATES }
            for (job in jobs) {
                if (job.state in ACTIVE_STATES || job.id in batchStates) {
                    batchStates[job.id] = job.state
                }
            }
            if (active.isEmpty()) {
                postBatchSummary()
                releaseLocks()
                stopForeground(STOP_FOREGROUND_REMOVE)
                // Start id aware: a newer start request keeps the service.
                stopSelf(latestStartId)
                return@collect
            }
            val settled = jobs.count { it.state !in ACTIVE_STATES }
            val fraction: Double = if (jobs.isEmpty()) 0.0 else {
                (settled + active.sumOf { it.progress.toDouble() }) / jobs.size
            }
            val percent = (fraction * 100.0).toInt().coerceIn(0, 100)
            val current = active.firstOrNull { it.state != DownloadState.QUEUED }
                ?: active.first()
            val artist = current.track.artistLine
            val text = if (artist.isBlank()) {
                current.track.title
            } else {
                "${current.track.title} - $artist"
            }
            val now = System.currentTimeMillis()
            val changed = text != lastText || percent != lastPercent
            if (changed && now - lastPostedAtMs >= MIN_POST_INTERVAL_MS) {
                lastText = text
                lastPercent = percent
                lastPostedAtMs = now
                val manager = getSystemService(NotificationManager::class.java)
                manager?.notify(
                    NOTIFICATION_ID,
                    buildNotification(text, percent, indeterminate = false),
                )
            }
        }
    }

    /** One summary when a batch finishes, so completion is never silent. */
    private fun postBatchSummary() {
        val done = batchStates.values.count { it == DownloadState.DONE }
        val failed = batchStates.values.count { it == DownloadState.FAILED }
        batchStates.clear()
        if (done == 0 && failed == 0) return
        val text = when {
            persian && failed == 0 ->
                if (done == 1) "دانلود تموم شد"
                else "${faDigits(done)} تا آهنگ دانلود شد"
            persian -> "${faDigits(done)} تا دانلود شد، ${faDigits(failed)} تا نشد"
            failed == 0 ->
                if (done == 1) "Download finished" else "$done tracks downloaded"
            else -> "$done downloaded, $failed failed"
        }
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(
            SUMMARY_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_unstream)
                .setContentTitle(appName())
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(launchPendingIntent())
                .build(),
        )
    }

    /**
     * Android 15 dataSync timeout: stop cleanly. Active jobs are already
     * persisted by the manager and come back as interrupted, ready to
     * retry, instead of vanishing with the service.
     */
    override fun onTimeout(startId: Int) {
        releaseLocks()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        onTimeout(startId)
    }

    override fun onDestroy() {
        releaseLocks()
        observeJob = null
        lastText = null
        lastPercent = -1
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            val power = getSystemService(PowerManager::class.java)
            wakeLock = power?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "unstream:downloads",
            )?.apply {
                setReferenceCounted(false)
                acquire(MAX_LOCK_MS)
            }
        }
        if (wifiLock == null) {
            val wifi = applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION")
            wifiLock = wifi?.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF, "unstream:downloads",
            )?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun faDigits(value: Int): String =
        value.toString().map { ch ->
            if (ch.isDigit()) ('\u06F0' + (ch - '0')) else ch
        }.joinToString("")

    private fun appName(): String = if (persian) "سونووا" else "Sonova"

    private fun downloadingText(): String =
        if (persian) "داره دانلود میشه" else "Downloading"

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val name = if (persian) "دانلودها" else "Downloads"
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) {
            if (existing.name?.toString() != name) {
                existing.name = name
                manager.createNotificationChannel(existing)
            }
            return
        }
        val channel = NotificationChannel(
            CHANNEL_ID, name, NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = if (persian) "پیشرفت دانلود" else "Download progress"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun launchPendingIntent(): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        return launchIntent?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }

    private fun buildNotification(
        text: String,
        percent: Int,
        indeterminate: Boolean,
    ): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_unstream)
            .setContentTitle(appName())
            .setContentText(text)
            .setProgress(100, percent, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(launchPendingIntent())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 2001
        private const val SUMMARY_NOTIFICATION_ID = 2002
        private const val MIN_POST_INTERVAL_MS = 1000L
        private const val MAX_LOCK_MS = 6L * 60L * 60L * 1000L
        private val ACTIVE_STATES = setOf(
            DownloadState.QUEUED, DownloadState.SEARCHING,
            DownloadState.DOWNLOADING, DownloadState.CONVERTING,
            DownloadState.TAGGING,
        )

        fun start(context: Context) {
            val intent = Intent(context, DownloadService::class.java)
            try {
                androidx.core.content.ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Background start refused. Downloads still run in-process,
                // they just lose the foreground protection.
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, DownloadService::class.java))
            }
        }
    }
}
