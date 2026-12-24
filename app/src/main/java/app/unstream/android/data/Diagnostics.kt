package app.unstream.android.data

import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One provider host probe result, shown verbatim in Settings. */
data class HostProbe(
    val label: String,
    val host: String,
    val ok: Boolean,
    val detail: String,
    val ms: Long,
)

/**
 * Connection diagnostics: one real HTTPS request per provider host plus
 * a system DNS lookup, so a search failure can be read exactly instead
 * of guessed. Every line is screenshot friendly and copyable.
 */
class ConnectionDiagnostics(private val http: HttpClient) {

    private data class Target(val label: String, val url: String)

    private val targets = listOf(
        Target("Deezer", "https://api.deezer.com/search/track?q=test&limit=1"),
        Target("Apple Music", "https://itunes.apple.com/search?term=test&media=music&limit=1"),
        Target("SoundCloud", "https://soundcloud.com/"),
        Target("Spotify", "https://open.spotify.com/embed/track/4uLU6hMCjMI75M1A2tKUQC"),
        Target("YouTube", "https://www.youtube.com/"),
        Target("Lyrics", "https://lrclib.net/api/search?track_name=test"),
    )

    suspend fun run(): List<HostProbe> = coroutineScope {
        targets.map { target -> async(Dispatchers.IO) { probe(target) } }
            .map { it.await() }
    }

    private suspend fun probe(target: Target): HostProbe {
        val host = target.url.substringAfter("://").substringBefore("/")
        val started = System.currentTimeMillis()
        val dns = withContext(Dispatchers.IO) {
            runCatching {
                withTimeoutOrNull(6_000) {
                    InetAddress.getAllByName(host).joinToString(", ") { it.hostAddress ?: "?" }
                } ?: "DNS timeout"
            }.getOrElse { "DNS failed: ${it.javaClass.simpleName}: ${it.message}" }
        }
        return try {
            val result = http.probe(target.url, timeoutSec = 10)
            val ms = System.currentTimeMillis() - started
            HostProbe(
                label = target.label, host = host,
                ok = result.code in 200..399,
                detail = "HTTP ${result.code}, DNS $dns",
                ms = ms,
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val ms = System.currentTimeMillis() - started
            val cause = generateSequence(e as Throwable) { it.cause }.last()
            HostProbe(
                label = target.label, host = host, ok = false,
                detail = "${cause.javaClass.simpleName}: ${cause.message}, DNS $dns",
                ms = ms,
            )
        }
    }
}
