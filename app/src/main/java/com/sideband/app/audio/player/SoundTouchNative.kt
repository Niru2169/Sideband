package com.sideband.app.audio.player

/**
 * Thin JNI wrapper around the vendored SoundTouch (LGPL-2.1) C++ time-stretching library.
 */
object SoundTouchNative {
    val isLoaded: Boolean = try {
        System.loadLibrary("sideband_soundtouch")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun create(): Long
    external fun destroy(handle: Long)
    external fun configure(handle: Long, sampleRate: Int, channels: Int)
    external fun setTempo(handle: Long, tempo: Float)
    external fun setPitch(handle: Long, pitch: Float)
    external fun putSamples(handle: Long, samples: FloatArray, numFrames: Int)
    external fun receiveSamples(handle: Long, outSamples: FloatArray, maxFrames: Int): Int
    external fun flush(handle: Long)
    external fun clear(handle: Long)
    external fun numSamples(handle: Long): Int
}
