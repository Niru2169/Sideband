package com.sideband.app.audio.player

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.util.UnstableApi

/**
 * Custom Media3 [AudioProcessorChain] placing [ChannelMixAudioProcessor] directly before
 * [SoundTouchAudioProcessor] so pure `L - R` cancellation runs ahead of pitch-preserved
 * time-stretching and transposition.
 */
@UnstableApi
class SidebandAudioProcessorChain(
    channelMixProcessor: ChannelMixAudioProcessor,
    private val soundTouchProcessor: SoundTouchAudioProcessor,
) : AudioProcessorChain {

    private val processors: Array<AudioProcessor> = arrayOf(channelMixProcessor, soundTouchProcessor)

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        val speed = soundTouchProcessor.setSpeed(playbackParameters.speed)
        val pitch = soundTouchProcessor.setPitch(playbackParameters.pitch)
        return PlaybackParameters(speed, pitch)
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long =
        soundTouchProcessor.getMediaDuration(playoutDuration)

    override fun getSkippedOutputFrameCount(): Long = 0L
}
