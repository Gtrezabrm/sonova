package app.unstream.android.data

import android.content.Context

/**
 * Last play report, persisted so a streaming failure on a real phone
 * is self-reporting: Settings shows it with a copy button. Records
 * resolve steps, yt-dlp error tails, chosen format host, stream probe
 * status and the final outcome.
 */
object PlayLog {
    @Volatile
    var lastReport: String? = null
        private set

    fun record(context: Context?, report: String) {
        lastReport = report
        if (context == null) return
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, report.take(12_000)).commit()
        }
    }

    fun clear(context: Context) {
        lastReport = null
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY).apply()
        }
    }

    fun read(context: Context): String? {
        lastReport?.let { return it }
        return runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, null)
        }.getOrNull()?.also { lastReport = it }
    }

    private const val PREFS = "unstream_diag"
    private const val KEY = "last_play_report"
}
