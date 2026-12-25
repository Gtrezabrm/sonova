package app.unstream.android

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import app.unstream.android.data.AppGraph
import app.unstream.android.data.CrashLog
import app.unstream.android.player.AudioEffects

class UnstreamApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        AppGraph.init(this)
        // Load saved equalizer and loudness choices before playback starts
        // so Settings can show and edit them even with nothing playing.
        AudioEffects.init(this)
        // Pre-warm yt-dlp after first frame so first play does not pay
        // the one-time Python unpack. Delayed so launch stays fast.
        android.os.Handler(mainLooper).postDelayed({
            runCatching { AppGraph.ytDlp.warmUp() }
        }, 1_500)
    }

    override fun newImageLoader(): ImageLoader {
        // yt-dlp and ExoPlayer share this phone. On low RAM devices the
        // image cache gets a hard cap instead of a heap percentage.
        val activityManager =
            getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRam = activityManager?.isLowRamDevice == true
        return ImageLoader.Builder(this)
            .memoryCache {
                val builder = MemoryCache.Builder(this)
                if (lowRam) builder.maxSizeBytes(24 * 1024 * 1024)
                else builder.maxSizePercent(0.15)
                builder.build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(
                        if (lowRam) 32L * 1024L * 1024L else 50L * 1024L * 1024L,
                    )
                    .build()
            }
            .crossfade(false)
            .respectCacheHeaders(false)
            .build()
    }
}
