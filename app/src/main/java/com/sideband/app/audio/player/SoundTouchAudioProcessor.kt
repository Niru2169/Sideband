package com.sideband.app.audio.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Real-time Media3 [AudioProcessor] backed by SoundTouch (LGPL-2.1) for crisp,
 * pitch-preserved time-stretching (`0.25x`–`1.5x`) and independent transposition.
 *
 * Completely bypassed (`isActive() == false`) with zero CPU/DSP overhead when
 * speed is `1.0x` and pitch ratio is `1.0`.
 */
@UnstableApi
class SoundTouchAudioProcessor : AudioProcessor {

    private var pendingFormat = AudioFormat.NOT_SET
    private var inputFormat = AudioFormat.NOT_SET
    private var outputFormat = AudioFormat.NOT_SET

    private var handle: Long = 0L
    private var speed: Float = 1.0f
    private var pitch: Float = 1.0f
    private var pendingSpeed: Float = 1.0f
    private var pendingPitch: Float = 1.0f
    private var pendingParamsDirty: Boolean = false

    private var inputEnded: Boolean = false
    private var buffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    private var inFloat = FloatArray(0)
    private var outFloat = FloatArray(0)

    private var inputBytes: Long = 0L
    private var outputBytes: Long = 0L

    fun setSpeed(speed: Float): Float {
        val clamped = speed.coerceIn(0.25f, 1.5f)
        if (pendingSpeed != clamped) {
            pendingSpeed = clamped
            pendingParamsDirty = true
        }
        return clamped
    }

    fun setPitch(pitch: Float): Float {
        val clamped = pitch.coerceIn(0.25f, 4.0f)
        if (pendingPitch != clamped) {
            pendingPitch = clamped
            pendingParamsDirty = true
        }
        return clamped
    }

    fun getMediaDuration(playoutDuration: Long): Long {
        if (!isActive()) return playoutDuration
        return if (outputBytes > 1024L && inputBytes > 0L) {
            androidx.media3.common.util.Util.scaleLargeTimestamp(
                playoutDuration,
                inputBytes,
                outputBytes,
            )
        } else {
            (playoutDuration.toDouble() * speed).toLong()
        }
    }

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        val encOk = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val chOk = inputAudioFormat.channelCount == 1 || inputAudioFormat.channelCount == 2
        if (!encOk || !chOk) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        pendingFormat = inputAudioFormat
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return SoundTouchNative.isLoaded &&
            pendingFormat != AudioFormat.NOT_SET &&
            (abs(pendingSpeed - 1.0f) >= 0.001f || abs(pendingPitch - 1.0f) >= 0.001f)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        ensureNative()
        val h = handle
        if (h == 0L) return

        val bytesPerSample = if (inputFormat.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val channels = inputFormat.channelCount
        val bytesPerFrame = bytesPerSample * channels
        val remaining = inputBuffer.remaining()
        val frames = remaining / bytesPerFrame
        if (frames <= 0) return

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val neededFloats = frames * channels
        if (inFloat.size < neededFloats) inFloat = FloatArray(neededFloats)

        if (inputFormat.encoding == C.ENCODING_PCM_16BIT) {
            for (i in 0 until neededFloats) {
                inFloat[i] = inputBuffer.short / 32768f
            }
        } else {
            for (i in 0 until neededFloats) {
                inFloat[i] = inputBuffer.float
            }
        }

        inputBytes += (frames * bytesPerFrame).toLong()
        SoundTouchNative.putSamples(h, inFloat, frames)
        drainNativeToOutput(h, bytesPerSample, bytesPerFrame, channels)
    }

    override fun queueEndOfStream() {
        val h = handle
        if (h != 0L) {
            SoundTouchNative.flush(h)
            val bytesPerSample = if (inputFormat.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
            val channels = inputFormat.channelCount
            val bytesPerFrame = bytesPerSample * channels
            if (bytesPerFrame > 0) {
                drainNativeToOutput(h, bytesPerSample, bytesPerFrame, channels)
            }
        }
        inputEnded = true
    }

    private fun drainNativeToOutput(
        h: Long,
        bytesPerSample: Int,
        bytesPerFrame: Int,
        channels: Int,
    ) {
        val avail = SoundTouchNative.numSamples(h)
        if (avail <= 0) return

        val neededFloats = avail * channels
        if (outFloat.size < neededFloats) outFloat = FloatArray(neededFloats)
        val got = SoundTouchNative.receiveSamples(h, outFloat, avail)
        if (got <= 0) return

        val outBytes = got * bytesPerFrame
        if (buffer.capacity() < outBytes) {
            buffer = ByteBuffer.allocateDirect(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        } else {
            buffer.clear()
            buffer.order(ByteOrder.LITTLE_ENDIAN)
        }

        val totalSamples = got * channels
        if (bytesPerSample == 2) {
            for (i in 0 until totalSamples) {
                val s = (outFloat[i] * 32767f).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                buffer.putShort(s)
            }
        } else {
            for (i in 0 until totalSamples) {
                buffer.putFloat(outFloat[i].coerceIn(-1f, 1f))
            }
        }
        buffer.flip()
        outputBuffer = buffer
        outputBytes += outBytes.toLong()
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean {
        return inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER &&
            (handle == 0L || SoundTouchNative.numSamples(handle) == 0)
    }

    override fun flush() {
        flushInternal()
    }

    private fun flushInternal() {
        if (isActive()) {
            inputFormat = pendingFormat
            outputFormat = pendingFormat
            speed = pendingSpeed
            pitch = pendingPitch
            pendingParamsDirty = false
            if (SoundTouchNative.isLoaded) {
                if (handle == 0L) handle = SoundTouchNative.create()
                SoundTouchNative.configure(handle, inputFormat.sampleRate, inputFormat.channelCount)
                SoundTouchNative.setTempo(handle, speed)
                SoundTouchNative.setPitch(handle, pitch)
                SoundTouchNative.clear(handle)
            }
        } else if (handle != 0L) {
            SoundTouchNative.clear(handle)
        }
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputBytes = 0L
        outputBytes = 0L
        inputEnded = false
    }

    private fun ensureNative() {
        if (!SoundTouchNative.isLoaded) return
        if (handle == 0L) {
            handle = SoundTouchNative.create()
            SoundTouchNative.configure(handle, inputFormat.sampleRate, inputFormat.channelCount)
            SoundTouchNative.setTempo(handle, speed)
            SoundTouchNative.setPitch(handle, pitch)
        } else if (pendingParamsDirty) {
            speed = pendingSpeed
            pitch = pendingPitch
            pendingParamsDirty = false
            SoundTouchNative.setTempo(handle, speed)
            SoundTouchNative.setPitch(handle, pitch)
        }
    }

    override fun reset() {
        pendingFormat = AudioFormat.NOT_SET
        inputFormat = AudioFormat.NOT_SET
        outputFormat = AudioFormat.NOT_SET
        pendingSpeed = 1.0f
        pendingPitch = 1.0f
        speed = 1.0f
        pitch = 1.0f
        pendingParamsDirty = false
        buffer = AudioProcessor.EMPTY_BUFFER
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputBytes = 0L
        outputBytes = 0L
        inputEnded = false
        if (handle != 0L) {
            SoundTouchNative.destroy(handle)
            handle = 0L
        }
    }
}
