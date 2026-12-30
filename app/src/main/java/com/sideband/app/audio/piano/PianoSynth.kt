package com.sideband.app.audio.piano

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * Low-latency, zero-sample-pack polyphonic reference tone synthesizer for the
 * mini 1-octave ear-transcription keyboard.
 *
 * Uses a warm sine (70%) + triangle (30%) blend with a gentle ADSR envelope.
 * Runs on its own [AudioTrack] without requesting audio focus so it mixes seamlessly
 * alongside track playback.
 */
class PianoSynth {
    private val sampleRate = 48_000
    private val maxVoices = 10

    @Volatile var a4Hz: Double = 440.0
    @Volatile var volume: Float = 0.5f

    private class Voice(
        val midi: Int,
        var phase: Double = 0.0,
        var env: Float = 0f,
        var releasing: Boolean = false,
        var active: Boolean = true,
    )

    private val lock = Any()
    private val voices = ArrayList<Voice>(maxVoices)

    @Volatile private var running = false
    private var renderThread: Thread? = null

    fun start() {
        if (running) return
        running = true
        renderThread = Thread({ renderLoop() }, "SidebandPianoSynth").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running = false
        synchronized(lock) { voices.clear() }
        renderThread?.join(300)
        renderThread = null
    }

    fun noteOn(midi: Int) {
        synchronized(lock) {
            val existing = voices.find { it.midi == midi && !it.releasing }
            if (existing != null) {
                existing.env = 0.05f
                return
            }
            if (voices.size >= maxVoices) {
                voices.removeAt(0)
            }
            voices.add(Voice(midi = midi))
        }
    }

    fun noteOff(midi: Int) {
        synchronized(lock) {
            for (v in voices) {
                if (v.midi == midi) {
                    v.releasing = true
                }
            }
        }
    }

    fun allNotesOff() {
        synchronized(lock) {
            for (v in voices) v.releasing = true
        }
    }

    private fun renderLoop() {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
        ).coerceAtLeast(256 * 4)

        val bufSize = minBuf.coerceAtLeast(512 * 4)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(bufSize)
                .build()
        }.getOrNull() ?: return

        val chunkFrames = 256
        val buf = FloatArray(chunkFrames)
        val attackStep = 1f / (0.008f * sampleRate)
        val releaseStep = 1f / (0.14f * sampleRate)

        try {
            track.play()
            while (running) {
                val vol = volume
                val baseA4 = a4Hz
                for (i in 0 until chunkFrames) {
                    var sum = 0.0
                    synchronized(lock) {
                        var idx = 0
                        while (idx < voices.size) {
                            val v = voices[idx]
                            val freq = baseA4 * Math.pow(2.0, (v.midi - 69) / 12.0)
                            val inc = freq / sampleRate
                            v.phase += inc
                            if (v.phase >= 1.0) v.phase -= 1.0

                            // 0.7 sine + 0.3 triangle
                            val sine = sin(2.0 * PI * v.phase)
                            val tri = 4.0 * kotlin.math.abs(v.phase - 0.5) - 1.0
                            val wave = 0.7 * sine + 0.3 * tri

                            if (v.releasing) {
                                v.env -= releaseStep
                                if (v.env <= 0f) {
                                    voices.removeAt(idx)
                                    continue
                                }
                            } else {
                                v.env = (v.env + attackStep).coerceAtMost(1f)
                            }
                            sum += wave * v.env * 0.28
                            idx++
                        }
                    }
                    buf[i] = (sum * vol).toFloat().coerceIn(-0.98f, 0.98f)
                }
                track.write(buf, 0, chunkFrames, AudioTrack.WRITE_BLOCKING)
            }
        } catch (_: Throwable) {
            // AudioTrack may throw if released while backgrounded
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }
}
