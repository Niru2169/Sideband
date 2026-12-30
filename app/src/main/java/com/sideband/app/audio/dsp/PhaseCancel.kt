package com.sideband.app.audio.dsp

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure mathematical Left-minus-Right (`L - R`) phase-cancellation DSP.
 *
 * Why mono `0.5 * (L - R)` instead of stereo `(L - R, R - L)`?
 * Mathematically, `R - L = -(L - R)` — the exact same signal inverted 180° in phase.
 * Played alone, both sound identical to human ears. Writing `L - R` on the left channel
 * and `R - L` on the right channel creates an out-of-phase pseudo-stereo track that sounds
 * hollow on headphones and cancels itself to silence on single-speaker mono playback.
 * Scaling by `0.5` prevents clipping when `L` and `R` hit opposite full-scale extremes
 * (`+1.0` and `-1.0`). When dual-channel playback compatibility is needed, the exact same
 * `diff` sample is written identically to both L and R channels (in-phase dual-mono).
 *
 * Zero EQ, compression, noise reduction, or ML post-processing is applied.
 */
object PhaseCancel {

    /** Threshold below which the difference signal is considered effectively mono. */
    const val DEFAULT_MONO_THRESHOLD_DBFS = -60.0

    /**
     * Computes `0.5 * (l - r)` clamped to `[-1.0, 1.0]`.
     */
    fun diff(l: Float, r: Float): Float {
        return (0.5f * (l - r)).coerceIn(-1f, 1f)
    }

    /**
     * Converts interleaved stereo float PCM (`[L0, R0, L1, R1, ...]`) to mono `0.5 * (L - R)`.
     */
    fun toMono(interleavedStereo: FloatArray): FloatArray {
        val frames = interleavedStereo.size / 2
        val out = FloatArray(frames)
        for (i in 0 until frames) {
            val l = interleavedStereo[i * 2]
            val r = interleavedStereo[i * 2 + 1]
            out[i] = diff(l, r)
        }
        return out
    }

    /**
     * Converts interleaved stereo 16-bit signed PCM (`[L0, R0, L1, R1, ...]`) to mono 16-bit PCM.
     * Uses integer/double math so opposite full-scale extremes (`-32768` and `32767`) never overflow.
     */
    fun toMono(interleavedStereo: ShortArray): ShortArray {
        val frames = interleavedStereo.size / 2
        val out = ShortArray(frames)
        for (i in 0 until frames) {
            val l = interleavedStereo[i * 2].toInt()
            val r = interleavedStereo[i * 2 + 1].toInt()
            // Exact half-difference, rounded away from zero? Use standard truncation after 0.5x float clamp.
            val d = (0.5 * (l - r)).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = d.toShort()
        }
        return out
    }

    /**
     * Computes RMS level in dBFS for normalized float samples in `[-1.0, 1.0]`.
     * Returns [Double.NEGATIVE_INFINITY] for empty or all-zero input.
     */
    fun rmsDbfs(samples: FloatArray): Double {
        if (samples.isEmpty()) return Double.NEGATIVE_INFINITY
        var sumSq = 0.0
        for (s in samples) {
            val d = s.toDouble()
            sumSq += d * d
        }
        val rms = sqrt(sumSq / samples.size)
        return if (rms <= 0.0) Double.NEGATIVE_INFINITY else 20.0 * log10(rms)
    }

    /**
     * Computes RMS level in dBFS for 16-bit signed PCM samples (full scale = 32768.0).
     */
    fun rmsDbfs(samples: ShortArray): Double {
        if (samples.isEmpty()) return Double.NEGATIVE_INFINITY
        var sumSq = 0.0
        for (s in samples) {
            val d = s.toDouble() / 32768.0
            sumSq += d * d
        }
        val rms = sqrt(sumSq / samples.size)
        return if (rms <= 0.0) Double.NEGATIVE_INFINITY else 20.0 * log10(rms)
    }

    /**
     * Returns `true` if the source has only 1 channel or the `L - R` difference RMS
     * falls strictly below [thresholdDb] (default `-60.0 dBFS`).
     */
    fun isNearMono(
        channels: Int,
        diffRmsDbfs: Double,
        thresholdDb: Double = DEFAULT_MONO_THRESHOLD_DBFS,
    ): Boolean {
        return channels <= 1 || diffRmsDbfs < thresholdDb
    }
}
