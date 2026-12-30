package com.sideband.app.audio.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class PhaseCancelTest {

    @Test
    fun identicalCenterSignalCancelsToZero() {
        val stereo = floatArrayOf(0.5f, 0.5f, -0.8f, -0.8f, 1.0f, 1.0f, 0.0f, 0.0f)
        val mono = PhaseCancel.toMono(stereo)
        assertEquals(4, mono.size)
        for (sample in mono) {
            assertEquals(0.0f, sample, 1e-6f)
        }
    }

    @Test
    fun identicalCenterSignalCancelsToZeroShort() {
        val stereo = shortArrayOf(12000, 12000, -32768, -32768, 32767, 32767)
        val mono = PhaseCancel.toMono(stereo)
        assertEquals(3, mono.size)
        for (sample in mono) {
            assertEquals(0, sample.toInt())
        }
    }

    @Test
    fun hardPannedLeftAndRightPreserveHalfAmplitude() {
        val lOnly = PhaseCancel.diff(0.8f, 0.0f)
        val rOnly = PhaseCancel.diff(0.0f, 0.8f)
        assertEquals(0.4f, lOnly, 1e-6f)
        assertEquals(-0.4f, rOnly, 1e-6f)
    }

    @Test
    fun oppositeFullScaleExtremesDoNotClip() {
        val pos = PhaseCancel.diff(1.0f, -1.0f)
        val neg = PhaseCancel.diff(-1.0f, 1.0f)
        assertEquals(1.0f, pos, 1e-6f)
        assertEquals(-1.0f, neg, 1e-6f)

        val shortStereo = shortArrayOf(32767, -32768, -32768, 32767)
        val shortMono = PhaseCancel.toMono(shortStereo)
        assertTrue(shortMono[0] in Short.MIN_VALUE..Short.MAX_VALUE)
        assertTrue(shortMono[1] in Short.MIN_VALUE..Short.MAX_VALUE)
    }

    @Test
    fun monoDetectionTriggersAccuratelyAtThreshold() {
        assertTrue(PhaseCancel.isNearMono(channels = 1, diffRmsDbfs = -10.0))
        assertTrue(PhaseCancel.isNearMono(channels = 2, diffRmsDbfs = -60.1))
        assertTrue(PhaseCancel.isNearMono(channels = 2, diffRmsDbfs = Double.NEGATIVE_INFINITY))
        assertFalse(PhaseCancel.isNearMono(channels = 2, diffRmsDbfs = -59.9))
        assertFalse(PhaseCancel.isNearMono(channels = 2, diffRmsDbfs = -12.0))
    }

    @Test
    fun rmsDbfsMatchesKnownAmplitude() {
        val ampBelow = 10.0.pow(-65.0 / 20.0).toFloat()
        val ampAbove = 10.0.pow(-55.0 / 20.0).toFloat()
        assertTrue(PhaseCancel.isNearMono(2, PhaseCancel.rmsDbfs(floatArrayOf(ampBelow, -ampBelow))))
        assertFalse(PhaseCancel.isNearMono(2, PhaseCancel.rmsDbfs(floatArrayOf(ampAbove, -ampAbove))))
    }
}
