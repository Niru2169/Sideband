package com.sideband.app.audio.offline

import com.sideband.app.audio.dsp.ChannelMix
import com.sideband.app.audio.dsp.ChannelMixParams
import com.sideband.app.audio.player.SoundTouchNative
import com.sideband.app.audio.wav.WavFile
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Offline streaming audio renderer that bakes [ChannelMixParams] and optional SoundTouch
 * time-stretching / transposition into a 16-bit stereo PCM WAV file.
 *
 * Uses its own isolated SoundTouch native handle so playback is never disturbed.
 */
object OfflineRenderer {

    private const val CHUNK_FRAMES = 4096

    fun render(
        sourceWav: File,
        destWav: File,
        mix: ChannelMixParams,
        speed: Float = 1.0f,
        pitchRatio: Float = 1.0f,
    ) {
        val header = WavFile.readHeader(sourceWav)
        destWav.parentFile?.mkdirs()

        val needsTimePitch = abs(speed - 1.0f) >= 0.001f || abs(pitchRatio - 1.0f) >= 0.001f
        if (needsTimePitch && !SoundTouchNative.isLoaded) {
            throw IllegalStateException("Speed/pitch export unavailable on this device.")
        }

        val stHandle = if (needsTimePitch) {
            SoundTouchNative.create().also { h ->
                SoundTouchNative.configure(h, header.sampleRate, 2)
                SoundTouchNative.setTempo(h, speed.coerceIn(0.25f, 1.5f))
                SoundTouchNative.setPitch(h, pitchRatio.coerceIn(0.25f, 4.0f))
            }
        } else {
            0L
        }

        val outChannels = 2
        val outBytesPerFrame = outChannels * 2 // 16-bit stereo
        var totalOutFrames = 0L

        val inBuf = ByteArray(CHUNK_FRAMES * header.bytesPerFrame)
        val inBB = ByteBuffer.wrap(inBuf).order(ByteOrder.LITTLE_ENDIAN)
        val mixedFloat = FloatArray(CHUNK_FRAMES * outChannels)
        val frameOut = FloatArray(2)

        var recvFloat = FloatArray(CHUNK_FRAMES * outChannels)
        var outBuf = ByteArray(CHUNK_FRAMES * outBytesPerFrame)
        var outBB = ByteBuffer.wrap(outBuf).order(ByteOrder.LITTLE_ENDIAN)

        fun writeFloats(outStream: BufferedOutputStream, floats: FloatArray, frames: Int) {
            val neededBytes = frames * outBytesPerFrame
            if (outBuf.size < neededBytes) {
                outBuf = ByteArray(neededBytes)
                outBB = ByteBuffer.wrap(outBuf).order(ByteOrder.LITTLE_ENDIAN)
            }
            outBB.position(0)
            val totalSamples = frames * outChannels
            for (i in 0 until totalSamples) {
                val s = (floats[i].coerceIn(-1f, 1f) * 32767f).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                outBB.putShort(s)
            }
            outStream.write(outBuf, 0, neededBytes)
            totalOutFrames += frames
        }

        fun drainSoundTouch(outStream: BufferedOutputStream) {
            while (true) {
                val avail = SoundTouchNative.numSamples(stHandle)
                if (avail <= 0) break
                val req = minOf(avail, CHUNK_FRAMES * 2)
                if (recvFloat.size < req * outChannels) {
                    recvFloat = FloatArray(req * outChannels)
                }
                val got = SoundTouchNative.receiveSamples(stHandle, recvFloat, req)
                if (got <= 0) break
                writeFloats(outStream, recvFloat, got)
            }
        }

        try {
            BufferedInputStream(FileInputStream(sourceWav), 65536).use { rawIn ->
                var skipped = 0L
                while (skipped < header.dataOffset) {
                    val n = rawIn.skip(header.dataOffset - skipped)
                    if (n <= 0) break
                    skipped += n
                }

                BufferedOutputStream(FileOutputStream(destWav), 65536).use { rawOut ->
                    // Placeholder 44-byte WAV header; patched with actual sizes after rendering
                    rawOut.write(buildWavHeader(header.sampleRate, outChannels, 0L))

                    var remaining = header.dataSize
                    while (remaining > 0L) {
                        val toRead = minOf(inBuf.size.toLong(), remaining).toInt()
                        val aligned = toRead - (toRead % header.bytesPerFrame)
                        if (aligned <= 0) break

                        var readTotal = 0
                        while (readTotal < aligned) {
                            val n = rawIn.read(inBuf, readTotal, aligned - readTotal)
                            if (n <= 0) break
                            readTotal += n
                        }
                        val frames = readTotal / header.bytesPerFrame
                        if (frames <= 0) break

                        inBB.position(0)
                        for (f in 0 until frames) {
                            val l = inBB.short / 32768f
                            val r = if (header.channels >= 2) {
                                val rShort = inBB.short
                                repeat(header.channels - 2) { inBB.short }
                                rShort / 32768f
                            } else {
                                l
                            }
                            ChannelMix.mixFrameInto(l, r, mix, frameOut)
                            mixedFloat[f * 2] = frameOut[0]
                            mixedFloat[f * 2 + 1] = frameOut[1]
                        }

                        if (stHandle != 0L) {
                            SoundTouchNative.putSamples(stHandle, mixedFloat, frames)
                            drainSoundTouch(rawOut)
                        } else {
                            writeFloats(rawOut, mixedFloat, frames)
                        }
                        remaining -= readTotal
                    }

                    if (stHandle != 0L) {
                        SoundTouchNative.flush(stHandle)
                        drainSoundTouch(rawOut)
                    }
                }
            }

            // Patch RIFF and data chunk sizes with final output byte count
            val finalDataSize = totalOutFrames * outBytesPerFrame
            RandomAccessFile(destWav, "rw").use { raf ->
                raf.seek(0)
                raf.write(buildWavHeader(header.sampleRate, outChannels, finalDataSize))
            }
        } finally {
            if (stHandle != 0L) {
                SoundTouchNative.destroy(stHandle)
            }
        }
    }

    private fun buildWavHeader(sampleRate: Int, channels: Int, dataSize: Long): ByteArray {
        val byteRate = sampleRate * channels * 2
        val blockAlign = channels * 2
        val riffSize = 36L + dataSize
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(riffSize.toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize.toInt())
        }.array()
    }
}
