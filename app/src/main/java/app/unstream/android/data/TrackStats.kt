package app.unstream.android.data

import android.content.Context
import app.unstream.android.core.Source
import app.unstream.android.core.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One track's listening stats plus a metadata snapshot. */
data class TrackStat(
    val track: Track,
    val favorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAtMs: Long = 0L,
    val resumeMs: Long = 0L,
)

/**
 * Favorites, recently played, most played and long-track resume
 * positions. Stored as one bounded JSON document in preferences:
 * at most 500 entries, written with apply() off the main thread path,
 * no schema migration risk for the library database.
 */
class TrackStats(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("track_stats", Context.MODE_PRIVATE)

    private val _stats = MutableStateFlow(load())
    val stats: StateFlow<Map<String, TrackStat>> = _stats.asStateFlow()

    val favorites: List<Track>
        get() = _stats.value.values.filter { it.favorite }
            .sortedByDescending { it.lastPlayedAtMs }.map { it.track }

    val recentlyPlayed: List<Track>
        get() = _stats.value.values.filter { it.lastPlayedAtMs > 0 }
            .sortedByDescending { it.lastPlayedAtMs }.take(30).map { it.track }

    val mostPlayed: List<Track>
        get() = _stats.value.values.filter { it.playCount > 0 }
            .sortedWith(
                compareByDescending<TrackStat> { it.playCount }
                    .thenByDescending { it.lastPlayedAtMs },
            ).take(30).map { it.track }

    fun isFavorite(trackId: String): Boolean =
        _stats.value[trackId]?.favorite == true

    @Synchronized
    fun toggleFavorite(track: Track): Boolean {
        val current = _stats.value[track.id]
        val next = (current ?: TrackStat(track)).copy(
            track = track,
            favorite = !(current?.favorite ?: false),
        )
        update(next)
        return next.favorite
    }

    @Synchronized
    fun recordPlay(track: Track) {
        val current = _stats.value[track.id]
        // Same track restarting within seconds is a seek or replay
        // glitch, not a new listen.
        val now = System.currentTimeMillis()
        if (current != null && now - current.lastPlayedAtMs < 10_000) return
        update(
            (current ?: TrackStat(track)).copy(
                track = track,
                playCount = (current?.playCount ?: 0) + 1,
                lastPlayedAtMs = now,
            ),
        )
    }

    fun resumeMs(track: Track): Long {
        val stat = _stats.value[track.id] ?: return 0L
        val durationMs = (track.durationSec ?: 0) * 1000L
        // Only long tracks resume, and never into the last half minute.
        if (durationMs < LONG_TRACK_MS) return 0L
        return stat.resumeMs.takeIf { it > 30_000 && it < durationMs - 30_000 }
            ?: 0L
    }

    /**
     * Forgets play counts, recently played order and resume points while
     * keeping favorites. Used by Settings > Clear listening history.
     */
    @Synchronized
    fun clearHistory() {
        val next = _stats.value.values
            .filter { it.favorite }
            .associate { stat ->
                stat.track.id to stat.copy(
                    playCount = 0,
                    lastPlayedAtMs = 0L,
                    resumeMs = 0L,
                )
            }
        _stats.value = next
        persist(next)
    }

    @Synchronized
    fun saveResume(track: Track, positionMs: Long) {
        val durationMs = (track.durationSec ?: 0) * 1000L
        if (durationMs < LONG_TRACK_MS) return
        val current = _stats.value[track.id] ?: TrackStat(track)
        val value = if (positionMs > 30_000 && positionMs < durationMs - 30_000) {
            positionMs
        } else {
            0L
        }
        if (current.resumeMs == value) return
        update(current.copy(track = track, resumeMs = value))
    }

    private fun update(stat: TrackStat) {
        val next = _stats.value.toMutableMap()
        next[stat.track.id] = stat
        // Bound the store: favorites always stay, oldest plain stats go.
        if (next.size > MAX_ENTRIES) {
            val removable = next.values.filter { !it.favorite }
                .sortedBy { it.lastPlayedAtMs }
            var excess = next.size - MAX_ENTRIES
            for (entry in removable) {
                if (excess <= 0) break
                next.remove(entry.track.id)
                excess--
            }
        }
        _stats.value = next
        persist(next)
    }

    private fun persist(map: Map<String, TrackStat>) {
        val array = JSONArray()
        for (stat in map.values) {
            val t = stat.track
            array.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artists", JSONArray(t.artists))
                    .put("album", t.album ?: JSONObject.NULL)
                    .put("durationSec", t.durationSec ?: JSONObject.NULL)
                    .put("artworkUrl", t.artworkUrl ?: JSONObject.NULL)
                    .put("source", t.source.name)
                    .put("sourceUrl", t.sourceUrl ?: JSONObject.NULL)
                    .put("localUri", t.localUri ?: JSONObject.NULL)
                    .put("localPath", t.localPath ?: JSONObject.NULL)
                    .put("favorite", stat.favorite)
                    .put("playCount", stat.playCount)
                    .put("lastPlayedAtMs", stat.lastPlayedAtMs)
                    .put("resumeMs", stat.resumeMs),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private fun load(): Map<String, TrackStat> = runCatching {
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        val array = JSONArray(raw)
        buildMap {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                val artists = o.optJSONArray("artists")?.let { arr ->
                    List(arr.length()) { arr.optString(it) }
                }?.filter { it.isNotBlank() } ?: listOf("")
                val track = Track(
                    id = id,
                    title = o.optString("title"),
                    artists = artists.ifEmpty { listOf("") },
                    album = o.optString("album").takeIf { it.isNotBlank() && it != "null" },
                    durationSec = o.optInt("durationSec", -1).takeIf { it > 0 },
                    artworkUrl = o.optString("artworkUrl")
                        .takeIf { it.isNotBlank() && it != "null" },
                    source = runCatching {
                        Source.valueOf(o.optString("source"))
                    }.getOrDefault(Source.LOCAL),
                    sourceUrl = o.optString("sourceUrl")
                        .takeIf { it.isNotBlank() && it != "null" },
                    localUri = o.optString("localUri")
                        .takeIf { it.isNotBlank() && it != "null" },
                    localPath = o.optString("localPath")
                        .takeIf { it.isNotBlank() && it != "null" },
                )
                put(
                    id,
                    TrackStat(
                        track = track,
                        favorite = o.optBoolean("favorite"),
                        playCount = o.optInt("playCount"),
                        lastPlayedAtMs = o.optLong("lastPlayedAtMs"),
                        resumeMs = o.optLong("resumeMs"),
                    ),
                )
            }
        }
    }.getOrDefault(emptyMap())

    private companion object {
        const val KEY = "stats_json"
        const val MAX_ENTRIES = 500
        const val LONG_TRACK_MS = 10 * 60 * 1000L
    }
}
