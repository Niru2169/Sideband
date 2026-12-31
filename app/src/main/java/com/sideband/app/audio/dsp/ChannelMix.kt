package com.sideband.app.audio.dsp

import kotlin.math.abs
import kotlin.math.tanh

/** Top-level 3-pill monitoring selector. */
enum class MonitorVersion {
    /** Pure unmodified stereo original (ignores custom channel mode & weights). */
    ORIGINAL,

    /** Pure `0.5 * (L - R)` dual-mono phase cancellation (ignores custom channel mode & weights). */
    PHASE_CANCELLED,

    /** Applies the user's selected [ChannelMode] and custom `L / R / (L - R)` blend weights. */
    CUSTOM,
}

/** Channel isolation and custom blend mode active when [MonitorVersion.CUSTOM] is selected. */
enum class ChannelMode {
    STEREO,
    LEFT_ONLY,
    RIGHT_ONLY,
    MONO_SUM,
    CUSTOM,
}

/** How the Left and Right blend sliders interact in the Custom Mix sheet. */
enum class LeftRightLockMode {
    INDEPENDENT,
    LINKED,
    MERGED,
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
    /** Slider lock behavior in the Custom Mix sheet. */
    val lrLockMode: LeftRightLockMode = LeftRightLockMode.INDEPENDENT,
) {
    /** Total custom weight expressed as a fraction (1.0 = 100%). */
    val customTotalWeight: Float get() = leftWeight + rightWeight + diffWeight

    /** Whether soft-clipping protection is engaged for custom blend sums above 100%. */
    val isSoftClipActive: Boolean
        get() = version == MonitorVersion.CUSTOM && mode == ChannelMode.CUSTOM && customTotalWeight > 1.001f
}

/**
 * Applies pure stereo passthrough, pure `L - R` cancellation, channel isolation,
 * or custom `L / R / (L - R)` blending to a single stereo frame.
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
     * Computes the paired slider value when scaling proportionally.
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
     * Computes the paired slider value in [LeftRightLockMode.LINKED], preserving the
     * relative difference/offset (`otherOld - changedOld`) between Left and Right.
     */
    fun linkedOffset(changedNew: Float, changedOld: Float, otherOld: Float): Float {
        val offset = otherOld - changedOld
        return (changedNew + offset).coerceIn(0f, 1f)
    }

    /**
     * Maps a single merged `Original (L + R)` slider value (`0f..1f`) to balanced `(left, right)`
     * weights so `100% Original` corresponds to unit-gain `0.5 * L + 0.5 * R`.
     */
    fun mergedWeights(originalPercent: Float): Pair<Float, Float> {
        val half = originalPercent.coerceIn(0f, 1f) * 0.5f
        return half to half
    }

    /**
     * Processes one stereo frame `(l, r)` and returns the output `(outL, outR)`.
     *
     * - [MonitorVersion.ORIGINAL] always returns unmodified stereo `(l, r)`.
     * - [MonitorVersion.PHASE_CANCELLED] always returns in-phase dual-mono `0.5 * (L - R)`.
     * - [MonitorVersion.CUSTOM] applies [ChannelMixParams.mode] and blend weights.
     */
    fun mixFrame(l: Float, r: Float, params: ChannelMixParams): Pair<Float, Float> {
        when (params.version) {
            MonitorVersion.ORIGINAL -> return l.coerceIn(-1f, 1f) to r.coerceIn(-1f, 1f)
            MonitorVersion.PHASE_CANCELLED -> {
                val d = PhaseCancel.diff(l, r)
                return d to d
            }
            MonitorVersion.CUSTOM -> Unit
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
        when (params.version) {
            MonitorVersion.ORIGINAL -> {
                out[0] = l.coerceIn(-1f, 1f)
                out[1] = r.coerceIn(-1f, 1f)
                return
            }
            MonitorVersion.PHASE_CANCELLED -> {
                val d = PhaseCancel.diff(l, r)
                out[0] = d
                out[1] = d
                return
            }
            MonitorVersion.CUSTOM -> Unit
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
