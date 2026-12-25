package app.unstream.android.recognition

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import app.unstream.android.data.HttpClient
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Records a short clip from the microphone, fingerprints it on device and
 * asks Shazam what is playing. Only the compact signature is uploaded.
 *
 * Capture runs at 44.1 kHz (48 kHz fallback), is resampled to 16 kHz and
 * turned into a DejaVu signature on a background dispatcher. The raw audio
 * is never written to disk or sent anywhere.
 */
class RecognitionService(
    context: Context,
    http: HttpClient,
) {
    private val appContext = context.applicationContext
    private val client = ShazamClient(http)
    private val prefs = appContext.getSharedPreferences("unstream_ui", Context.MODE_PRIVATE)

    private val _level = MutableStateFlow(0f)
    /** Smoothed microphone loudness 0..1 for the listening visualisation. */
    val level: StateFlow<Float> = _level.asStateFlow()

    /**
     * Captures [durationMs] of audio and returns the recognized match.
     * Throws [RecognitionException] for no-match, throttling or network
     * failure, [SecurityException] when the mic permission is missing, and
     * [IOException] when the microphone cannot be opened.
     */
    suspend fun recognize(
        durationMs: Long = RECORDING_DURATION_MS,
        onProgress: (elapsedMs: Long) -> Unit = {},
        onCaptured: () -> Unit = {},
    ): RecognitionMatch {
        val captured = capture(durationMs, onProgress)
        _level.value = 0f
        onCaptured()
        val signature = withContext(Dispatchers.Default) {
            val pcm16k = AudioPcm.resamplePcm16(
                captured.pcm, captured.sampleRate, AudioPcm.TARGET_SAMPLE_RATE,
            )
            ShazamSignatureGenerator.fromI16(pcm16k)
        }
        if (signature.peakCount < MIN_PEAKS) {
            throw RecognitionException.NoMatch(silent = true)
        }
        val match = client.recognize(signature)
        remember(match)
        return match
    }

    private data class Captured(val pcm: ByteArray, val sampleRate: Int)

    @SuppressLint("MissingPermission")
    private suspend fun capture(
        durationMs: Long,
        onProgress: (Long) -> Unit,
    ): Captured = withContext(Dispatchers.IO) {
        var sampleRate = 44_100
        var minBuffer = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            sampleRate = 48_000
            minBuffer = AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            )
        }
        if (minBuffer <= 0) throw IOException("Microphone is unavailable on this device")
        val bufferSize = maxOf(minBuffer * 2, 8192)
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Could not open the microphone", e)
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IOException("Microphone failed to initialize")
        }
        val out = ByteArrayOutputStream((durationMs * sampleRate / 1000L * 2).toInt().coerceAtLeast(4096))
        val buffer = ByteArray(bufferSize)
        val startedAt = SystemClock.elapsedRealtime()
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IOException("Microphone could not start recording")
            }
            while (true) {
                currentCoroutineContext().ensureActive()
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                if (elapsed >= durationMs) break
                val read = record.read(buffer, 0, buffer.size)
                if (read < 0) throw IOException("Microphone read failed ($read)")
                if (read == 0) continue
                out.write(buffer, 0, read)
                val level = AudioPcm.level(buffer, read)
                _level.value = _level.value * 0.55f + level * 0.45f
                onProgress(elapsed)
            }
        } finally {
            runCatching { record.stop() }
            record.release()
            _level.value = 0f
        }
        Captured(out.toByteArray(), sampleRate)
    }

    // Recognition history ----------------------------------------------------

    fun history(): List<RecognitionMatch> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let(::matchFromJson)
            }
        }.getOrDefault(emptyList())
    }

    private fun remember(match: RecognitionMatch) {
        val next = (listOf(match) + history().filter {
            it.title != match.title || it.artist != match.artist
        }).take(MAX_HISTORY)
        val array = JSONArray()
        next.forEach { array.put(matchToJson(it)) }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private fun matchToJson(m: RecognitionMatch): JSONObject = JSONObject()
        .put("title", m.title)
        .put("artist", m.artist)
        .put("album", m.album ?: JSONObject.NULL)
        .put("genre", m.genre ?: JSONObject.NULL)
        .put("releaseDate", m.releaseDate ?: JSONObject.NULL)
        .put("label", m.label ?: JSONObject.NULL)
        .put("artworkUrl", m.artworkUrl ?: JSONObject.NULL)
        .put("artworkHqUrl", m.artworkHqUrl ?: JSONObject.NULL)
        .put("shazamUrl", m.shazamUrl ?: JSONObject.NULL)
        .put("appleMusicUrl", m.appleMusicUrl ?: JSONObject.NULL)
        .put("spotifyUrl", m.spotifyUrl ?: JSONObject.NULL)
        .put("youtubeUrl", m.youtubeUrl ?: JSONObject.NULL)
        .put("isrc", m.isrc ?: JSONObject.NULL)
        .put("matchScore", m.matchScore ?: JSONObject.NULL)

    private fun matchFromJson(obj: JSONObject): RecognitionMatch? {
        val title = obj.optString("title").trim()
        val artist = obj.optString("artist").trim()
        if (title.isEmpty()) return null
        fun opt(key: String): String? =
            if (!obj.has(key) || obj.isNull(key)) null
            else obj.optString(key).trim().ifEmpty { null }
        return RecognitionMatch(
            title = title,
            artist = artist,
            album = opt("album"),
            genre = opt("genre"),
            releaseDate = opt("releaseDate"),
            label = opt("label"),
            artworkUrl = opt("artworkUrl"),
            artworkHqUrl = opt("artworkHqUrl"),
            shazamUrl = opt("shazamUrl"),
            appleMusicUrl = opt("appleMusicUrl"),
            spotifyUrl = opt("spotifyUrl"),
            youtubeUrl = opt("youtubeUrl"),
            isrc = opt("isrc"),
            matchScore = if (obj.has("matchScore") && !obj.isNull("matchScore")) obj.optInt("matchScore") else null,
        )
    }

    companion object {
        const val RECORDING_DURATION_MS = 12_000L
        private const val MIN_PEAKS = 8
        private const val MAX_HISTORY = 10
        private const val KEY_HISTORY = "recognition_history"
    }
}
