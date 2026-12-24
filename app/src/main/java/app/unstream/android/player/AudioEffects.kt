package app.unstream.android.player

import android.content.Context
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class EqPreset(val label: String, val gains: List<Float>) {
    // Gains are fractions of the device band range, low to high.
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    BASS("Bass", listOf(0.85f, 0.55f, 0.1f, 0f, 0f)),
    VOCAL("Vocal", listOf(-0.2f, 0.1f, 0.7f, 0.55f, 0.1f)),
    TREBLE("Treble", listOf(0f, 0f, 0.1f, 0.55f, 0.85f)),
    DANCE("Dance", listOf(0.8f, 0.3f, -0.1f, 0.4f, 0.7f)),
    ACOUSTIC("Acoustic", listOf(0.4f, 0.2f, 0.3f, 0.45f, 0.3f)),
}

data class AudioEffectsState(
    val eqPreset: EqPreset = EqPreset.FLAT,
    val loudnessOn: Boolean = false,
)

/**
 * Equalizer and loudness balance through Android audio effects on the
 * player's audio session. The service registers its session here, the
 * player UI changes presets, choices persist across restarts. Effects
 * are cheap hardware DSP on the Redmi 9T class, no per-sample CPU.
 */
object AudioEffects {
    private const val TAG = "AudioEffects"

    private val _state = MutableStateFlow(AudioEffectsState())
    val state: StateFlow<AudioEffectsState> = _state.asStateFlow()

    private var equalizer: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val prefs = context.applicationContext
            .getSharedPreferences("audio_effects", Context.MODE_PRIVATE)
        _state.value = AudioEffectsState(
            eqPreset = runCatching {
                EqPreset.valueOf(prefs.getString("eq_preset", null) ?: "FLAT")
            }.getOrDefault(EqPreset.FLAT),
            loudnessOn = prefs.getBoolean("loudness_on", false),
        )
    }

    /** Called by PlaybackService once its player exists. */
    fun attachSession(audioSessionId: Int) {
        release()
        if (audioSessionId == 0) return
        runCatching {
            equalizer = Equalizer(0, audioSessionId)
        }.onFailure { Log.w(TAG, "Equalizer unavailable", it) }
        runCatching {
            loudness = LoudnessEnhancer(audioSessionId)
        }.onFailure { Log.w(TAG, "LoudnessEnhancer unavailable", it) }
        apply()
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { loudness?.release() }
        equalizer = null
        loudness = null
    }

    fun setPreset(preset: EqPreset) {
        _state.update { it.copy(eqPreset = preset) }
        persist()
        apply()
    }

    fun setLoudness(on: Boolean) {
        _state.update { it.copy(loudnessOn = on) }
        persist()
        apply()
    }

    private fun persist() {
        val context = appContext ?: return
        context.getSharedPreferences("audio_effects", Context.MODE_PRIVATE)
            .edit()
            .putString("eq_preset", _state.value.eqPreset.name)
            .putBoolean("loudness_on", _state.value.loudnessOn)
            .apply()
    }

    private fun apply() {
        val current = _state.value
        equalizer?.let { eq ->
            runCatching {
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val maxGain = range[1].toFloat()
                for (band in 0 until bands) {
                    // Map preset curve onto however many bands the
                    // device exposes by relative position.
                    val pos = if (bands == 1) 0f
                    else band.toFloat() / (bands - 1)
                    val index = (pos * (current.eqPreset.gains.size - 1))
                    val low = index.toInt().coerceIn(0, current.eqPreset.gains.lastIndex)
                    val high = (low + 1).coerceAtMost(current.eqPreset.gains.lastIndex)
                    val fraction = index - low
                    val gain = current.eqPreset.gains[low] * (1 - fraction) +
                        current.eqPreset.gains[high] * fraction
                    eq.setBandLevel(
                        band.toShort(),
                        (gain * maxGain).toInt()
                            .coerceIn(range[0].toInt(), range[1].toInt())
                            .toShort(),
                    )
                }
                eq.enabled = current.eqPreset != EqPreset.FLAT
            }.onFailure { Log.w(TAG, "Equalizer apply failed", it) }
        }
        loudness?.let { enhancer ->
            runCatching {
                // 300 mB gentle lift, balances quiet and loud masters
                // without clipping headroom away.
                enhancer.setTargetGain(if (current.loudnessOn) 300 else 0)
                enhancer.enabled = current.loudnessOn
            }.onFailure { Log.w(TAG, "Loudness apply failed", it) }
        }
    }
}
