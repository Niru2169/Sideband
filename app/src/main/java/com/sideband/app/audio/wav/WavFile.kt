package com.sideband.app.audio.wav

import com.sideband.app.audio.dsp.PhaseCancel
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

data class WavHeader(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val dataOffset: Long,
    val dataSize: Long,
) {
    val bytesPerFrame: Int get() = channels * (bitsPerSample / 8)
    val totalFrames: Long get() = if (bytesPerFrame > 0) dataSize / bytesPerFrame else 0L
    val durationMs: Long get() = if (sampleRate > 0) (totalFrames * 1000L) / sampleRate else 0L
}

data class WavAnalysis(
    val header: WavHeader,
    val diffRmsDbfs: Double,
    val isNearMono: Boolean,
    val peakFrameCount: Int,
)

/**
 * Streaming RIFF/WAVE reader & writer for 16-bit PCM files.
 * Keeps memory usage constant regardless of track length.
 */
object WavFile {

    const val FRAMES_PER_PEAK = 256

    fun readHeader(file: File): WavHeader {
        RandomAccessFile(file, "r").use { raf ->
            val headerBytes = ByteArray(12)
            raf.readFully(headerBytes)
            val riff = String(headerBytes, 0, 4, Charsets.US_ASCII)
            val wave = String(headerBytes, 8, 4, Charsets.US_ASCII)
            require(riff == "RIFF" && wave == "WAVE") { "Not a valid RIFF/WAVE file" }

            var sampleRate = 0
            var channels = 0
            var bitsPerSample = 0
            var dataOffset = -1L
            var dataSize = 0L

            val chunkHeader = ByteArray(8)
            while (raf.filePointer + 8 <= raf.length()) {
                raf.readFully(chunkHeader)
                val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

                when (id) {
                    "fmt " -> {
                        val fmt = ByteArray(minOf(size.toInt(), 40))
                        raf.readFully(fmt)
                        val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                        val audioFormat = bb.short.toInt() and 0xFFFF
                        require(audioFormat == 1 || audioFormat == 0xFFFE) {
                            "Unsupported WAV format code: $audioFormat"
                        }
                        channels = bb.short.toInt() and 0xFFFF
                        sampleRate = bb.int
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt() and 0xFFFF
                        val remaining = size - fmt.size
                        if (remaining > 0) raf.seek(raf.filePointer + remaining)
                    }
                    "data" -> {
                        dataOffset = raf.filePointer
                        dataSize = minOf(size, raf.length() - dataOffset)
                        break
                    }
                    else -> {
                        raf.seek(raf.filePointer + size)
                    }
                }
                if (size % 2L == 1L && raf.filePointer < raf.length()) {
                    raf.seek(raf.filePointer + 1)
                }
            }

            require(dataOffset >= 0 && sampleRate > 0 && channels > 0 && bitsPerSample == 16) {
                "Incomplete or unsupported 16-bit PCM WAV file"
            }

            return WavHeader(sampleRate, channels, bitsPerSample, dataOffset, dataSize)
        }
    }

    /**
     * Streams over [wavFile] in a single pass, writing min/max float amplitude pairs per
     * [FRAMES_PER_PEAK] frames to [peaksFile], and computing RMS of `0.5 * (L - R)`.
     */
    fun analyzeAndWritePeaks(wavFile: File, peaksFile: File): WavAnalysis {
        val header = readHeader(wavFile)
        peaksFile.parentFile?.mkdirs()

        var sumDiffSq = 0.0
        var totalFramesRead = 0L
        var peakCount = 0

        val framesPerBuffer = 4096
        val byteBuf = ByteArray(framesPerBuffer * header.bytesPerFrame)
        var bucketMin = 1f
        var bucketMax = -1f
        var bucketFrames = 0

        BufferedInputStream(FileInputStream(wavFile), 65536).use { rawIn ->
            var skipped = 0L
            while (skipped < header.dataOffset) {
                val n = rawIn.skip(header.dataOffset - skipped)
                if (n <= 0) break
                skipped += n
            }

            DataOutputStream(BufferedOutputStream(FileOutputStream(peaksFile), 32768)).use { out ->
                val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                var remainingBytes = header.dataSize

                while (remainingBytes > 0) {
                    val toRead = minOf(byteBuf.size.toLong(), remainingBytes).toInt()
                    val alignedToRead = toRead - (toRead % header.bytesPerFrame)
                    if (alignedToRead <= 0) break

                    var readTotal = 0
                    while (readTotal < alignedToRead) {
                        val n = rawIn.read(byteBuf, readTotal, alignedToRead - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    val validFrames = readTotal / header.bytesPerFrame
                    if (validFrames <= 0) break

                    bb.position(0)
                    for (f in 0 until validFrames) {
                        val lShort = bb.short
                        val l = lShort / 32768f
                        val r = if (header.channels >= 2) {
                            val rShort = bb.short
                            // skip extra channels if any (>2)
                            repeat(header.channels - 2) { bb.short }
                            rShort / 32768f
                        } else {
                            l
                        }

                        val displaySample = 0.5f * (l + r)
                        if (displaySample < bucketMin) bucketMin = displaySample
                        if (displaySample > bucketMax) bucketMax = displaySample

                        if (header.channels >= 2) {
                            val d = PhaseCancel.diff(l, r).toDouble()
                            sumDiffSq += d * d
                        }

                        totalFramesRead++
                        bucketFrames++
                        if (bucketFrames >= FRAMES_PER_PEAK) {
                            out.writeFloat(bucketMin)
                            out.writeFloat(bucketMax)
                            peakCount++
                            bucketMin = 1f
                            bucketMax = -1f
                            bucketFrames = 0
                        }
                    }

                    remainingBytes -= readTotal
                }

                if (bucketFrames > 0) {
                    out.writeFloat(bucketMin)
                    out.writeFloat(bucketMax)
                    peakCount++
                }
            }
        }

        val diffRmsDbfs = if (header.channels <= 1 || totalFramesRead == 0L) {
            Double.NEGATIVE_INFINITY
        } else {
            val rms = sqrt(sumDiffSq / totalFramesRead)
            if (rms <= 0.0) Double.NEGATIVE_INFINITY else 20.0 * log10(rms)
        }

        val isNearMono = PhaseCancel.isNearMono(header.channels, diffRmsDbfs)
        return WavAnalysis(header, diffRmsDbfs, isNearMono, peakCount)
    }

    /**
     * Reads cached min/max peak pairs from [peaksFile] into a flat float array `[min0, max0, ...]`.
     */
    fun readPeaks(peaksFile: File): FloatArray {
        if (!peaksFile.exists()) return FloatArray(0)
        val count = (peaksFile.length() / 4L).toInt()
        val out = FloatArray(count)
        DataInputStream(BufferedInputStream(FileInputStream(peaksFile), 32768)).use { input ->
            for (i in 0 until count) {
                out[i] = input.readFloat()
            }
        }
        return out
    }

    /**
     * Writes a pure single-channel mono 16-bit PCM WAV file containing `0.5 * (L - R)`
     * from [sourceWav], preserving the original sample rate with zero extra processing.
     */
    fun writePhaseCancelledMonoWav(sourceWav: File, destWav: File): WavHeader {
        val header = readHeader(sourceWav)
        destWav.parentFile?.mkdirs()

        val outFrames = header.totalFrames
        val outDataSize = outFrames * 2L // mono, 16-bit = 2 bytes per frame
        val riffSize = 36L + outDataSize

        BufferedInputStream(FileInputStream(sourceWav), 65536).use { rawIn ->
            var skipped = 0L
            while (skipped < header.dataOffset) {
                val n = rawIn.skip(header.dataOffset - skipped)
                if (n <= 0) break
                skipped += n
            }

            BufferedOutputStream(FileOutputStream(destWav), 65536).use { rawOut ->
                val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                hdr.put("RIFF".toByteArray(Charsets.US_ASCII))
                hdr.putInt(riffSize.toInt())
                hdr.put("WAVE".toByteArray(Charsets.US_ASCII))
                hdr.put("fmt ".toByteArray(Charsets.US_ASCII))
                hdr.putInt(16) // PCM fmt chunk size
                hdr.putShort(1) // PCM format
                hdr.putShort(1) // mono
                hdr.putInt(header.sampleRate)
                hdr.putInt(header.sampleRate * 2) // byte rate
                hdr.putShort(2) // block align
                hdr.putShort(16) // bits per sample
                hdr.put("data".toByteArray(Charsets.US_ASCII))
                hdr.putInt(outDataSize.toInt())
                rawOut.write(hdr.array())

                val framesPerChunk = 4096
                val inBuf = ByteArray(framesPerChunk * header.bytesPerFrame)
                val outBuf = ByteArray(framesPerChunk * 2)
                val inBB = ByteBuffer.wrap(inBuf).order(ByteOrder.LITTLE_ENDIAN)
                val outBB = ByteBuffer.wrap(outBuf).order(ByteOrder.LITTLE_ENDIAN)
                var remaining = header.dataSize

                while (remaining > 0) {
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
                    outBB.position(0)
                    for (f in 0 until frames) {
                        val l = inBB.short.toInt()
                        val r = if (header.channels >= 2) {
                            val rVal = inBB.short.toInt()
                            repeat(header.channels - 2) { inBB.short }
                            rVal
                        } else {
                            l
                        }
                        val diff = (0.5 * (l - r)).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        outBB.putShort(diff.toShort())
                    }
                    rawOut.write(outBuf, 0, frames * 2)
                    remaining -= readTotal
                }
            }
        }

        return header.copy(channels = 1, dataOffset = 44L, dataSize = outDataSize)
    }
}
