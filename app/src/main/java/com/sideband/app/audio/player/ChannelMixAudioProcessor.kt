package com.sideband.app.audio.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.sideband.app.audio.dsp.ChannelMix
import com.sideband.app.audio.dsp.ChannelMixParams
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real-time Media3 [BaseAudioProcessor] applying pure `L - R` phase cancellation,
 * channel isolation (`L` / `R` / `Mono Sum`), or custom `L / R / (L - R)` blend.
 *
 * Placed in the ExoPlayer audio sink chain *before* the time-stretcher/pitch-shifter,
 * so switching between `Original` and `Phase-Cancelled` is instantaneous and sample-accurate
 * even at slow speeds or transposed pitches — zero drift and zero audio dropout.
 *
 * Supports 16-bit signed PCM and 32-bit float PCM with 1 or 2 channels.
 * Mono inputs are passed through unchanged (the UI displays a mono-track notice).
 */
@UnstableApi
class ChannelMixAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var params: ChannelMixParams = ChannelMixParams()

    private val frameOut = FloatArray(2)

    fun setParams(newParams: ChannelMixParams) {
        params = newParams
    }

    fun getParams(): ChannelMixParams = params

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encodingOk = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val channelsOk = inputAudioFormat.channelCount == 1 || inputAudioFormat.channelCount == 2
        if (!encodingOk || !channelsOk) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val current = params
        val format = inputAudioFormat

        // Fast-path passthrough when mono input or unmodified stereo.
        val isIdentity = format.channelCount == 1 ||
            (current.version == com.sideband.app.audio.dsp.MonitorVersion.ORIGINAL &&
                current.mode == com.sideband.app.audio.dsp.ChannelMode.STEREO)

        if (isIdentity) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

        when (format.encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frameCount = remaining / 4 // 2 channels * 2 bytes
                for (i in 0 until frameCount) {
                    val l = inputBuffer.short / 32768f
                    val r = inputBuffer.short / 32768f
                    ChannelMix.mixFrameInto(l, r, current, frameOut)
                    val outL = (frameOut[0] * 32767f).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    val outR = (frameOut[1] * 32767f).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    outputBuffer.putShort(outL)
                    outputBuffer.putShort(outR)
                }
            }
            C.ENCODING_PCM_FLOAT -> {
                val frameCount = remaining / 8 // 2 channels * 4 bytes
                for (i in 0 until frameCount) {
                    val l = inputBuffer.float
                    val r = inputBuffer.float
                    ChannelMix.mixFrameInto(l, r, current, frameOut)
                    outputBuffer.putFloat(frameOut[0])
                    outputBuffer.putFloat(frameOut[1])
                }
            }
        }

        // Preserve any trailing unaligned bytes (should not occur for well-formed PCM buffers).
        if (inputBuffer.hasRemaining()) {
            outputBuffer.put(inputBuffer)
        }
        outputBuffer.flip()
    }
}
