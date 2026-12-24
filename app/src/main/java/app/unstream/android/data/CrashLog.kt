package app.unstream.android.data

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Last crash report, persisted synchronously in the uncaught exception
 * handler so a crash on a real phone is self-reporting: Settings shows
 * it under diagnostics with a copy button. The handler always chains
 * to the previous handler afterwards, the process still dies as the
 * system expects, nothing is swallowed silently.
 */
object CrashLog {
    private const val PREFS = "unstream_diag"
    private const val KEY = "last_crash_report"

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { record(appContext, thread, error) }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                // No previous handler: kill the process like the
                // default runtime handler would.
                android.os.Process.killProcess(android.os.Process.myPid())
                System.exit(10)
            }
        }
    }

    fun record(context: Context, thread: Thread, error: Throwable) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            .format(Date())
        val report = buildString {
            append("Crash at ").append(stamp)
            append(" on thread ").append(thread.name).append('\n')
            append("Device: ").append(Build.MANUFACTURER).append(' ')
                .append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n")
            append(stackSummary(error, maxFrames = 24))
        }
        // commit(), not apply(): the process is about to die.
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, report.take(16_000)).commit()
        }
    }

    fun read(context: Context): String? = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
    }.getOrNull()

    fun clear(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY).apply()
        }
    }
}
