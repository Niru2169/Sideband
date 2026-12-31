package com.sideband.app.audio.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelMixTest {

    @Test
    fun originalAlwaysOutputsUnmodifiedStereoRegardlessOfCustomMode() {
        val params = ChannelMixParams(
            version = MonitorVersion.ORIGINAL,
            mode = ChannelMode.LEFT_ONLY,
            leftWeight = 0.0f,
            rightWeight = 0.0f,
            diffWeight = 1.0f,
        )
        val (outL, outR) = ChannelMix.mixFrame(0.8f, 0.2f, params)
        assertEquals(0.8f, outL, 1e-6f)
        assertEquals(0.2f, outR, 1e-6f)
    }

    @Test
    fun phaseCancelledOverridesChannelMode() {
        val params = ChannelMixParams(
            version = MonitorVersion.PHASE_CANCELLED,
            mode = ChannelMode.LEFT_ONLY,
        )
        val (outL, outR) = ChannelMix.mixFrame(0.8f, 0.2f, params)
        assertEquals(0.3f, outL, 1e-6f)
        assertEquals(0.3f, outR, 1e-6f)
    }

    @Test
    fun customVersionAppliesChannelModes() {
        assertEquals(0.8f to 0.2f, ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(version = MonitorVersion.CUSTOM, mode = ChannelMode.STEREO)))
        assertEquals(0.8f to 0.8f, ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(version = MonitorVersion.CUSTOM, mode = ChannelMode.LEFT_ONLY)))
        assertEquals(0.2f to 0.2f, ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(version = MonitorVersion.CUSTOM, mode = ChannelMode.RIGHT_ONLY)))
        val (mL, mR) = ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(version = MonitorVersion.CUSTOM, mode = ChannelMode.MONO_SUM))
        assertEquals(0.5f, mL, 1e-6f)
        assertEquals(0.5f, mR, 1e-6f)
    }

    @Test
    fun customBlendSoftClipsWhenOverHundredPercent() {
        val params = ChannelMixParams(
            version = MonitorVersion.CUSTOM,
            mode = ChannelMode.CUSTOM,
            leftWeight = 1.0f,
            rightWeight = 1.0f,
            diffWeight = 1.0f,
        )
        assertTrue(params.isSoftClipActive)
        val (outL, outR) = ChannelMix.mixFrame(1.0f, -1.0f, params)
        assertEquals(outL, outR, 1e-6f)
        assertTrue(outL in -1f..1f)

        val (posL, posR) = ChannelMix.mixFrame(1.0f, 1.0f, params)
        assertEquals(posL, posR, 1e-6f)
        assertTrue(posL in 0.8f..1.0f)
    }

    @Test
    fun linkedBlendScalesProportionallyWhenBothNonZero() {
        val nextOther = ChannelMix.linkedBlend(changedNew = 0.4f, changedOld = 0.8f, otherOld = 0.4f)
        assertEquals(0.2f, nextOther, 1e-6f)

        val clamped = ChannelMix.linkedBlend(changedNew = 1.0f, changedOld = 0.25f, otherOld = 0.5f)
        assertEquals(1.0f, clamped, 1e-6f)
    }

    @Test
    fun linkedBlendMirrorsEquallyWhenEitherStartsAtZero() {
        assertEquals(0.6f, ChannelMix.linkedBlend(changedNew = 0.6f, changedOld = 0.0f, otherOld = 0.3f), 1e-6f)
        assertEquals(0.6f, ChannelMix.linkedBlend(changedNew = 0.6f, changedOld = 0.5f, otherOld = 0.0f), 1e-6f)
    }

    @Test
    fun linkedOffsetPreservesDifferenceAndClamps() {
        // Positive offset: R is 0.2 above L
        assertEquals(0.7f, ChannelMix.linkedOffset(changedNew = 0.5f, changedOld = 0.3f, otherOld = 0.5f), 1e-6f)
        // Negative offset: R is 0.25 below L
        assertEquals(0.35f, ChannelMix.linkedOffset(changedNew = 0.6f, changedOld = 0.8f, otherOld = 0.55f), 1e-6f)
        // Clamping at 1.0 and 0.0
        assertEquals(1.0f, ChannelMix.linkedOffset(changedNew = 0.9f, changedOld = 0.5f, otherOld = 0.8f), 1e-6f)
        assertEquals(0.0f, ChannelMix.linkedOffset(changedNew = 0.1f, changedOld = 0.5f, otherOld = 0.2f), 1e-6f)
    }

    @Test
    fun mergedWeightsSplitEvenlyForUnitGain() {
        assertEquals(0.5f to 0.5f, ChannelMix.mergedWeights(1.0f))
        assertEquals(0.25f to 0.25f, ChannelMix.mergedWeights(0.5f))
        assertEquals(0.0f to 0.0f, ChannelMix.mergedWeights(-0.2f))
    }
}
