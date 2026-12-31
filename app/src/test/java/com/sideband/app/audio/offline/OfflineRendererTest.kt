package com.sideband.app.audio.offline

import com.sideband.app.audio.dsp.ChannelMixParams
import com.sideband.app.audio.dsp.MonitorVersion
import com.sideband.app.audio.wav.WavFile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OfflineRendererTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun phaseCancelledMixOnlyCancelsCenterSignalAndPatchesHeader() {
        val sampleRate = 48_000
        val frames = 256
        val src = tempDir.newFile("src.wav")
        val dst = File(tempDir.root, "dst.wav")

        // Write 16-bit stereo WAV with identical L = R values (center signal)
        val dataSize = frames * 4
        val bb = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(36 + dataSize)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(1)
        bb.putShort(2)
        bb.putInt(sampleRate)
        bb.putInt(sampleRate * 4)
        bb.putShort(4)
        bb.putShort(16)
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(dataSize)
        for (i in 0 until frames) {
            val s = ((i % 40) * 500 - 10_000).toShort()
            bb.putShort(s) // L
            bb.putShort(s) // R
        }
        src.writeBytes(bb.array())

        OfflineRenderer.render(
            sourceWav = src,
            destWav = dst,
            mix = ChannelMixParams(version = MonitorVersion.PHASE_CANCELLED),
            speed = 1.0f,
            pitchRatio = 1.0f,
        )

        val outHeader = WavFile.readHeader(dst)
        assertEquals(sampleRate, outHeader.sampleRate)
        assertEquals(2, outHeader.channels)
        assertEquals(dataSize.toLong(), outHeader.dataSize)
        assertEquals((44 + dataSize).toLong(), dst.length())

        val outBytes = dst.readBytes()
        val outData = ByteBuffer.wrap(outBytes, 44, dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames * 2) {
            assertEquals(0, outData.short.toInt())
        }
    }
}
