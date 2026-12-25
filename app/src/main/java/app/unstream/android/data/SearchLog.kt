package app.unstream.android.data

import android.content.Context

/**
 * Last search report, persisted so a failure on a real phone is
 * self-reporting: Settings shows it under Connection test with a
 * copy button. In-memory copy for the same session, preferences
 * copy survives process death.
 */
object SearchLog {
    @Volatile
    var lastReport: String? = null
        private set

    fun record(context: Context, report: String) {
        lastReport = report
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, report.take(12_000)).apply()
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
    private const val KEY = "last_search_report"
}

/** Compact stack trace: exception chain plus top frames. */
fun stackSummary(error: Throwable, maxFrames: Int = 8): String {
    val out = StringBuilder()
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth < 4) {
        if (depth > 0) out.append("Caused by: ")
        out.append(current.javaClass.name)
        current.message?.let { out.append(": ").append(it.take(300)) }
        out.append('\n')
        current.stackTrace.take(maxFrames).forEach { frame ->
            out.append("  at ").append(frame.className)
                .append('.').append(frame.methodName)
                .append(':').append(frame.lineNumber).append('\n')
        }
        current = current.cause
        depth++
    }
    return out.toString().trimEnd()
}
