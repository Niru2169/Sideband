package com.sideband.app.audio.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelMixTest {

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
    fun stereoLeftRightAndMonoSumWork() {
        assertEquals(0.8f to 0.2f, ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(mode = ChannelMode.STEREO)))
        assertEquals(0.8f to 0.8f, ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(mode = ChannelMode.LEFT_ONLY)))
        assertEquals(0.2f to 0.2f, ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(mode = ChannelMode.RIGHT_ONLY)))
        val (mL, mR) = ChannelMix.mixFrame(0.8f, 0.2f, ChannelMixParams(mode = ChannelMode.MONO_SUM))
        assertEquals(0.5f, mL, 1e-6f)
        assertEquals(0.5f, mR, 1e-6f)
    }

    @Test
    fun customBlendSoftClipsWhenOverHundredPercent() {
        val params = ChannelMixParams(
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
}
