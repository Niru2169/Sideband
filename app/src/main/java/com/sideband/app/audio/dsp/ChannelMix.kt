package com.sideband.app.audio.dsp

import kotlin.math.abs
import kotlin.math.tanh

/** Top-level A/B monitoring toggle. */
enum class MonitorVersion {
    ORIGINAL,
    PHASE_CANCELLED,
}

/** Channel isolation and custom blend mode when [MonitorVersion.ORIGINAL] is active. */
enum class ChannelMode {
    STEREO,
    LEFT_ONLY,
    RIGHT_ONLY,
    MONO_SUM,
    CUSTOM,
}

/**
 * Immutable snapshot of real-time mix parameters read lock-free by the audio processor.
 */
data class ChannelMixParams(
    val version: MonitorVersion = MonitorVersion.ORIGINAL,
    val mode: ChannelMode = ChannelMode.STEREO,
    /** Blend percentage for Left channel (`0f..1f`). Used in [ChannelMode.CUSTOM]. */
    val leftWeight: Float = 0.5f,
    /** Blend percentage for Right channel (`0f..1f`). Used in [ChannelMode.CUSTOM]. */
    val rightWeight: Float = 0.5f,
    /** Blend percentage for `0.5 * (L - R)` (`0f..1f`). Used in [ChannelMode.CUSTOM]. */
    val diffWeight: Float = 0f,
) {
    /** Total custom weight expressed as a fraction (1.0 = 100%). */
    val customTotalWeight: Float get() = leftWeight + rightWeight + diffWeight

    /** Whether soft-clipping protection is engaged for custom blend sums above 100%. */
    val isSoftClipActive: Boolean get() = mode == ChannelMode.CUSTOM && customTotalWeight > 1.001f
}

/**
 * Applies channel routing, pure `L - R` cancellation, or custom `L / R / (L - R)` blending
 * to a single stereo frame.
 */
object ChannelMix {

    /**
     * Soft limiter for [ChannelMode.CUSTOM] when slider weights total more than 100%.
     * Linearly passes small values near 0, smoothly compresses peaks using `tanh` so output
     * remains strictly inside `[-1.0, 1.0]` without harsh digital clipping.
     */
    fun softClip(x: Float): Float {
        if (abs(x) <= 0.8f) return x
        return tanh(x.toDouble()).toFloat().coerceIn(-1f, 1f)
    }

    /**
     * Computes the paired slider value when the Left and Right blend sliders are locked together.
     *
     * When both previous values are non-zero (`> 0.001f`), scales proportionally so the L/R
     * balance ratio is preserved. Otherwise mirrors [changedNew] equally.
     */
    fun linkedBlend(changedNew: Float, changedOld: Float, otherOld: Float): Float {
        val target = changedNew.coerceIn(0f, 1f)
        return if (changedOld > 0.001f && otherOld > 0.001f) {
            (otherOld * target / changedOld).coerceIn(0f, 1f)
        } else {
            target
        }
    }

    /**
     * Processes one stereo frame `(l, r)` and returns the output `(outL, outR)`.
     *
     * Note: [MonitorVersion.PHASE_CANCELLED] overrides [ChannelMode] and writes
     * the exact same `0.5 * (L - R)` mono sample to both L and R channels (in-phase dual-mono).
     */
    fun mixFrame(l: Float, r: Float, params: ChannelMixParams): Pair<Float, Float> {
        if (params.version == MonitorVersion.PHASE_CANCELLED) {
            val d = PhaseCancel.diff(l, r)
            return d to d
        }

        return when (params.mode) {
            ChannelMode.STEREO -> l.coerceIn(-1f, 1f) to r.coerceIn(-1f, 1f)
            ChannelMode.LEFT_ONLY -> {
                val v = l.coerceIn(-1f, 1f)
                v to v
            }
            ChannelMode.RIGHT_ONLY -> {
                val v = r.coerceIn(-1f, 1f)
                v to v
            }
            ChannelMode.MONO_SUM -> {
                val m = (0.5f * (l + r)).coerceIn(-1f, 1f)
                m to m
            }
            ChannelMode.CUSTOM -> {
                val d = PhaseCancel.diff(l, r)
                val raw = params.leftWeight * l + params.rightWeight * r + params.diffWeight * d
                val out = if (params.customTotalWeight > 1.001f) {
                    softClip(raw)
                } else {
                    raw.coerceIn(-1f, 1f)
                }
                out to out
            }
        }
    }

    /** Same as [mixFrame] with an allocation-free output array `[outL, outR]`. */
    fun mixFrameInto(l: Float, r: Float, params: ChannelMixParams, out: FloatArray) {
        if (params.version == MonitorVersion.PHASE_CANCELLED) {
            val d = PhaseCancel.diff(l, r)
            out[0] = d
            out[1] = d
            return
        }
        when (params.mode) {
            ChannelMode.STEREO -> {
                out[0] = l.coerceIn(-1f, 1f)
                out[1] = r.coerceIn(-1f, 1f)
            }
            ChannelMode.LEFT_ONLY -> {
                val v = l.coerceIn(-1f, 1f)
                out[0] = v
                out[1] = v
            }
            ChannelMode.RIGHT_ONLY -> {
                val v = r.coerceIn(-1f, 1f)
                out[0] = v
                out[1] = v
            }
            ChannelMode.MONO_SUM -> {
                val m = (0.5f * (l + r)).coerceIn(-1f, 1f)
                out[0] = m
                out[1] = m
            }
            ChannelMode.CUSTOM -> {
                val d = PhaseCancel.diff(l, r)
                val raw = params.leftWeight * l + params.rightWeight * r + params.diffWeight * d
                val v = if (params.customTotalWeight > 1.001f) {
                    softClip(raw)
                } else {
                    raw.coerceIn(-1f, 1f)
                }
                out[0] = v
                out[1] = v
            }
        }
    }
}
