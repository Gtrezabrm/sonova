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
import app.unstream.android.ui.EmbeddedArtFetcher

class UnstreamApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        AppGraph.init(this)
        // Load saved equalizer and loudness choices before playback starts
        // so Settings can show and edit them even with nothing playing.
        AudioEffects.init(this)
        // yt-dlp initializes on first use: unpacking Python at launch made
        // the app heavy when most plays resolve over HTTP/InnerTube.
    }

    override fun newImageLoader(): ImageLoader {
        // yt-dlp and ExoPlayer share this phone. On low RAM devices the
        // image cache gets a hard cap instead of a heap percentage.
        val activityManager =
            getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRam = activityManager?.isLowRamDevice == true
        return ImageLoader.Builder(this)
            .components { add(EmbeddedArtFetcher.Factory()) }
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
