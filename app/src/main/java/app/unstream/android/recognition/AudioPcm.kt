package app.unstream.android.recognition

import kotlin.math.sqrt

/** PCM helpers shared by microphone capture and the recognition pipeline. */
object AudioPcm {
    const val TARGET_SAMPLE_RATE = 16_000

    /**
     * Linear-interpolation resampler for mono 16-bit little-endian PCM.
     * Microphones typically record at 44.1 or 48 kHz; Shazam signatures are
     * generated from 16 kHz audio, so captured audio passes through here.
     */
    fun resamplePcm16(input: ByteArray, inputRate: Int, outputRate: Int): ByteArray {
        if (inputRate == outputRate || input.size < 4) return input
        val inputSamples = input.size / 2
        val ratio = outputRate.toDouble() / inputRate.toDouble()
        val outputSamples = (inputSamples * ratio).toInt().coerceAtLeast(1)
        val out = ByteArray(outputSamples * 2)
        for (index in 0 until outputSamples) {
            val source = index / ratio
            val base = source.toInt().coerceIn(0, inputSamples - 1)
            val next = (base + 1).coerceAtMost(inputSamples - 1)
            val fraction = source - base
            val a = sampleAt(input, base)
            val b = sampleAt(input, next)
            val value = (a * (1.0 - fraction) + b * fraction).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            val offset = index * 2
            out[offset] = (value and 0xff).toByte()
            out[offset + 1] = ((value shr 8) and 0xff).toByte()
        }
        return out
    }

    private fun sampleAt(pcm: ByteArray, index: Int): Int {
        val offset = index * 2
        if (offset + 1 >= pcm.size) return 0
        return ((pcm[offset].toInt() and 0xff) or (pcm[offset + 1].toInt() shl 8)).toShort().toInt()
    }

    /** Perceived loudness of a PCM chunk, 0..1, for the listening animation. */
    fun level(pcm: ByteArray, length: Int = pcm.size): Float {
        val samples = length.coerceAtMost(pcm.size) / 2
        if (samples <= 0) return 0f
        var sum = 0.0
        for (i in 0 until samples) {
            val sample = ((pcm[2 * i].toInt() and 0xff) or (pcm[2 * i + 1].toInt() shl 8)).toShort()
            sum += sample.toDouble() * sample
        }
        val rms = sqrt(sum / samples) / Short.MAX_VALUE
        // Square-root once more so ordinary room levels still move the meter.
        return sqrt(rms).toFloat().coerceIn(0f, 1f)
    }

    /** Converts little-endian PCM to the short array the fingerprint needs. */
    fun toShorts(pcm: ByteArray): ShortArray {
        val count = pcm.size / 2
        return ShortArray(count) { index ->
            val offset = index * 2
            ((pcm[offset].toInt() and 0xff) or (pcm[offset + 1].toInt() shl 8)).toShort()
        }
    }
}
