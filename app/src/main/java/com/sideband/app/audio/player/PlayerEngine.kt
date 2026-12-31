package com.sideband.app.audio.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlayerMessage
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.sideband.app.audio.dsp.ChannelMixParams
import com.sideband.app.audio.dsp.ChannelMode
import com.sideband.app.audio.dsp.LeftRightLockMode
import com.sideband.app.audio.dsp.MonitorVersion
import com.sideband.app.data.db.LoopDao
import com.sideband.app.data.db.LoopEntity
import com.sideband.app.data.db.TrackEntity
import com.sideband.app.data.source.NewPipeDownloader
import com.sideband.app.domain.model.TrackInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

data class LoadedTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val isPreview: Boolean,
    val isNearMono: Boolean = false,
    val wavPath: String? = null,
    val peaksPath: String? = null,
    val sampleRate: Int = 0,
    val channels: Int = 2,
    val diffRmsDbfs: Double = 0.0,
)

data class LoopState(
    val aMs: Long? = null,
    val bMs: Long? = null,
    val enabled: Boolean = false,
    val repeatCount: Int = 0,
    val targetRepeats: Int? = null,
    val gapMs: Long = 0L,
    val inGap: Boolean = false,
) {
    val isValid: Boolean get() = aMs != null && bMs != null && bMs > aMs + 50L
}

data class PlayerUiState(
    val track: LoadedTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val mixParams: ChannelMixParams = ChannelMixParams(),
    val speed: Float = 1.0f,
    val transposeSemitones: Int = 0,
    val transposeCents: Int = 0,
    val loop: LoopState = LoopState(),
    val error: String? = null,
    val downloadProgress: Int? = null,
    val downloadStage: String? = null,
    val downloadWorkId: String? = null,
)

/**
 * Singleton ExoPlayer controller with custom [ChannelMixAudioProcessor] inserted before
 * the time-stretcher so live A/B switching stays sample-accurate at any speed or pitch.
 */
@OptIn(UnstableApi::class)
@Singleton
class PlayerEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val loopDao: LoopDao,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val channelMixProcessor = ChannelMixAudioProcessor()
    val soundTouchProcessor = SoundTouchAudioProcessor()

    @Volatile
    var resumeRewindMs: Int = 0

    private val okHttpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
        .setUserAgent(NewPipeDownloader.USER_AGENT)
    private val dataSourceFactory = DefaultDataSource.Factory(context, okHttpDataSourceFactory)

    val player: ExoPlayer = buildPlayer()

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var positionJob: Job? = null
    private var gapJob: Job? = null
    private var persistLoopJob: Job? = null
    private var loopMessage: PlayerMessage? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) startPositionPolling() else stopPositionPolling()
                syncPosition()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
                    ?: _state.value.track?.durationMs ?: 0L
                _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
                syncPosition()
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        error = "Playback error: ${error.localizedMessage ?: "unable to play audio"}",
                    )
                }
            }
        })
    }

    private fun buildPlayer(): ExoPlayer {
        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink {
                val chain = if (SoundTouchNative.isLoaded) {
                    SidebandAudioProcessorChain(channelMixProcessor, soundTouchProcessor)
                } else {
                    DefaultAudioSink.DefaultAudioProcessorChain(channelMixProcessor)
                }
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessorChain(chain)
                    .build()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    fun loadPreview(trackInfo: TrackInfo, streamUrl: String) {
        cancelGapAndLoopMessage()
        val loaded = LoadedTrack(
            videoId = trackInfo.videoId,
            title = trackInfo.title,
            artist = trackInfo.artist,
            durationMs = trackInfo.durationMs,
            thumbnailUrl = trackInfo.thumbnailUrl,
            sourceUrl = trackInfo.sourceUrl,
            isPreview = true,
            isNearMono = false,
        )
        _state.update {
            it.copy(
                track = loaded,
                positionMs = 0L,
                durationMs = trackInfo.durationMs,
                loop = LoopState(),
                error = null,
            )
        }
        val item = MediaItem.Builder()
            .setMediaId(trackInfo.videoId)
            .setUri(streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(trackInfo.title)
                    .setArtist(trackInfo.artist)
                    .build(),
            )
            .build()
        player.setMediaItem(item)
        applyPlaybackParameters()
        player.prepare()
        player.playWhenReady = true
    }

    fun loadLocalPreview(
        id: String,
        title: String,
        artist: String,
        durationMs: Long,
        contentUri: android.net.Uri,
    ) {
        cancelGapAndLoopMessage()
        val loaded = LoadedTrack(
            videoId = id,
            title = title,
            artist = artist,
            durationMs = durationMs,
            thumbnailUrl = null,
            sourceUrl = contentUri.toString(),
            isPreview = true,
            isNearMono = false,
        )
        _state.update {
            it.copy(
                track = loaded,
                positionMs = 0L,
                durationMs = durationMs,
                loop = LoopState(),
                error = null,
            )
        }
        val item = MediaItem.Builder()
            .setMediaId(id)
            .setUri(contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .build(),
            )
            .build()
        player.setMediaItem(item)
        applyPlaybackParameters()
        player.prepare()
        player.playWhenReady = true
    }

    /**
     * Seamlessly swaps an already-playing preview/import track to its decoded local PCM WAV
     * while preserving the playhead position, play/pause state, channel mix, speed, and pitch.
     */
    fun swapToLocal(entity: TrackEntity) {
        val current = _state.value
        val sameTrack = current.track?.videoId == entity.videoId
        val resumePos = if (sameTrack) player.currentPosition.coerceAtLeast(0L) else 0L
        val wasPlaying = if (sameTrack) player.playWhenReady || player.isPlaying else true

        if (!sameTrack) {
            cancelGapAndLoopMessage()
        }

        val loaded = LoadedTrack(
            videoId = entity.videoId,
            title = entity.title,
            artist = entity.artist,
            durationMs = entity.durationMs,
            thumbnailUrl = entity.thumbnailUrl,
            sourceUrl = entity.sourceUrl,
            isPreview = false,
            isNearMono = entity.isNearMono,
            wavPath = entity.wavPath,
            peaksPath = entity.peaksPath,
            sampleRate = entity.sampleRate,
            channels = entity.channels,
            diffRmsDbfs = entity.diffRmsDbfs,
        )
        _state.update {
            it.copy(
                track = loaded,
                positionMs = resumePos,
                durationMs = entity.durationMs,
                loop = if (sameTrack) it.loop else LoopState(),
                error = null,
            )
        }
        val item = MediaItem.Builder()
            .setMediaId(entity.videoId)
            .setUri(android.net.Uri.fromFile(File(entity.wavPath)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(entity.title)
                    .setArtist(entity.artist)
                    .build(),
            )
            .build()
        player.setMediaItem(item, resumePos)
        applyPlaybackParameters()
        player.prepare()
        player.playWhenReady = wasPlaying

        if (sameTrack) {
            rebuildLoopMessage()
        } else {
            restoreSavedLoop(entity.videoId)
        }
    }

    private fun restoreSavedLoop(videoId: String) {
        scope.launch {
            val saved = loopDao.getForTrack(videoId)
            if (saved != null && _state.value.track?.videoId == videoId) {
                _state.update {
                    it.copy(
                        loop = LoopState(
                            aMs = saved.aMs,
                            bMs = saved.bMs,
                            enabled = false,
                            gapMs = saved.gapMs,
                            targetRepeats = saved.targetRepeats,
                        ),
                    )
                }
            }
        }
    }

    fun loadLocalTrack(entity: TrackEntity) {
        cancelGapAndLoopMessage()
        val loaded = LoadedTrack(
            videoId = entity.videoId,
            title = entity.title,
            artist = entity.artist,
            durationMs = entity.durationMs,
            thumbnailUrl = entity.thumbnailUrl,
            sourceUrl = entity.sourceUrl,
            isPreview = false,
            isNearMono = entity.isNearMono,
            wavPath = entity.wavPath,
            peaksPath = entity.peaksPath,
            sampleRate = entity.sampleRate,
            channels = entity.channels,
            diffRmsDbfs = entity.diffRmsDbfs,
        )
        _state.update {
            it.copy(
                track = loaded,
                positionMs = 0L,
                durationMs = entity.durationMs,
                loop = LoopState(),
                error = null,
            )
        }
        val item = MediaItem.Builder()
            .setMediaId(entity.videoId)
            .setUri(android.net.Uri.fromFile(File(entity.wavPath)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(entity.title)
                    .setArtist(entity.artist)
                    .build(),
            )
            .build()
        player.setMediaItem(item)
        applyPlaybackParameters()
        player.prepare()
        player.playWhenReady = true
        restoreSavedLoop(entity.videoId)
    }

    fun togglePlayPause() {
        if (gapJob?.isActive == true) {
            cancelGap()
            _state.update { it.copy(loop = it.loop.copy(inGap = false)) }
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            } else {
                val rewind = resumeRewindMs.toLong()
                val pos = player.currentPosition
                if (rewind > 0L && pos >= 50L) {
                    val loop = _state.value.loop
                    val floor = if (loop.enabled && loop.aMs != null) loop.aMs else 0L
                    val target = (pos - rewind).coerceAtLeast(floor)
                    player.seekTo(target)
                    _state.update { it.copy(positionMs = target) }
                }
            }
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _state.value.durationMs.coerceAtLeast(0L)
        val clamped = if (dur > 0) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        cancelGap()
        player.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped, loop = it.loop.copy(inGap = false)) }
    }

    fun nudgeBy(deltaMs: Long) {
        seekTo(player.currentPosition + deltaMs)
    }

    fun setMonitorVersion(version: MonitorVersion) {
        updateMixParams { current ->
            if (version == MonitorVersion.CUSTOM && current.mode == ChannelMode.STEREO) {
                current.copy(version = version, mode = ChannelMode.CUSTOM)
            } else {
                current.copy(version = version)
            }
        }
    }

    fun setChannelMode(mode: ChannelMode) {
        updateMixParams { it.copy(version = MonitorVersion.CUSTOM, mode = mode) }
    }

    fun setCustomBlend(
        left: Float,
        right: Float,
        diff: Float,
        lockMode: LeftRightLockMode = _state.value.mixParams.lrLockMode,
    ) {
        updateMixParams {
            it.copy(
                version = MonitorVersion.CUSTOM,
                mode = ChannelMode.CUSTOM,
                leftWeight = left.coerceIn(0f, 1f),
                rightWeight = right.coerceIn(0f, 1f),
                diffWeight = diff.coerceIn(0f, 1f),
                lrLockMode = lockMode,
            )
        }
    }

    fun setLrLockMode(lockMode: LeftRightLockMode) {
        updateMixParams { it.copy(lrLockMode = lockMode) }
    }

    private fun updateMixParams(transform: (ChannelMixParams) -> ChannelMixParams) {
        val next = transform(_state.value.mixParams)
        channelMixProcessor.setParams(next)
        _state.update { it.copy(mixParams = next) }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 1.5f)
        _state.update { it.copy(speed = clamped) }
        applyPlaybackParameters()
    }

    fun setTranspose(semitones: Int, cents: Int = _state.value.transposeCents) {
        _state.update {
            it.copy(
                transposeSemitones = semitones.coerceIn(-12, 12),
                transposeCents = cents.coerceIn(-50, 50),
            )
        }
        applyPlaybackParameters()
    }

    fun resetSpeedAndPitch() {
        _state.update { it.copy(speed = 1.0f, transposeSemitones = 0, transposeCents = 0) }
        applyPlaybackParameters()
    }

    private fun applyPlaybackParameters() {
        val s = _state.value
        val pitch = 2.0.pow((s.transposeSemitones / 12.0) + (s.transposeCents / 1200.0)).toFloat()
        val params = if (s.speed == 1.0f && s.transposeSemitones == 0 && s.transposeCents == 0) {
            PlaybackParameters.DEFAULT
        } else {
            PlaybackParameters(s.speed, pitch)
        }
        player.playbackParameters = params
    }

    // ---- A-B Looping ----

    fun setLoopA(ms: Long = player.currentPosition) {
        val dur = _state.value.durationMs
        val a = if (dur > 0) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        _state.update { st ->
            val currentB = st.loop.bMs
            val nextB = if (currentB != null && currentB <= a + 50L) null else currentB
            st.copy(loop = st.loop.copy(aMs = a, bMs = nextB, repeatCount = 0))
        }
        rebuildLoopMessage()
        persistLoopDebounced()
    }

    fun setLoopB(ms: Long = player.currentPosition) {
        val dur = _state.value.durationMs
        val b = if (dur > 0) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        _state.update { st ->
            val currentA = st.loop.aMs
            val nextA = if (currentA != null && b <= currentA + 50L) 0L else currentA
            val nextLoop = st.loop.copy(aMs = nextA ?: 0L, bMs = b, repeatCount = 0)
            st.copy(loop = nextLoop)
        }
        rebuildLoopMessage()
        persistLoopDebounced()
    }

    fun toggleLoopEnabled() {
        val loop = _state.value.loop
        if (!loop.isValid && !loop.enabled) return
        val nextEnabled = !loop.enabled
        _state.update {
            it.copy(loop = it.loop.copy(enabled = nextEnabled, repeatCount = 0, inGap = false))
        }
        cancelGap()
        rebuildLoopMessage()
    }

    fun clearLoop() {
        cancelGapAndLoopMessage()
        _state.update {
            it.copy(loop = LoopState(gapMs = it.loop.gapMs, targetRepeats = it.loop.targetRepeats))
        }
        persistLoopDebounced()
    }

    fun setLoopGap(gapMs: Long) {
        _state.update { it.copy(loop = it.loop.copy(gapMs = gapMs.coerceAtLeast(0L))) }
        persistLoopDebounced()
    }

    fun setLoopTargetRepeats(target: Int?) {
        val clean = target?.coerceIn(1, 999)
        _state.update { it.copy(loop = it.loop.copy(targetRepeats = clean, repeatCount = 0)) }
        persistLoopDebounced()
    }

    private fun rebuildLoopMessage() {
        loopMessage?.cancel()
        loopMessage = null

        val loop = _state.value.loop
        if (!loop.enabled || !loop.isValid) return
        val bMs = loop.bMs ?: return

        loopMessage = player.createMessage { _, _ ->
            handleLoopEnd()
        }
            .setLooper(Looper.getMainLooper())
            .setPosition(bMs)
            .setDeleteAfterDelivery(false)
            .send()
    }

    private fun handleLoopEnd() {
        val loop = _state.value.loop
        if (!loop.enabled || !loop.isValid) return
        val aMs = loop.aMs ?: return
        val nextCount = loop.repeatCount + 1

        if (loop.targetRepeats != null && nextCount >= loop.targetRepeats) {
            player.pause()
            _state.update {
                it.copy(loop = it.loop.copy(repeatCount = nextCount, enabled = false, inGap = false))
            }
            loopMessage?.cancel()
            loopMessage = null
            return
        }

        _state.update { it.copy(loop = it.loop.copy(repeatCount = nextCount)) }

        if (loop.gapMs > 0L) {
            player.pause()
            _state.update { it.copy(loop = it.loop.copy(inGap = true)) }
            gapJob?.cancel()
            gapJob = scope.launch {
                delay(loop.gapMs)
                _state.update { it.copy(loop = it.loop.copy(inGap = false)) }
                if (_state.value.loop.enabled) {
                    player.seekTo(aMs)
                    player.play()
                }
            }
        } else {
            player.seekTo(aMs)
        }
    }

    private fun cancelGap() {
        gapJob?.cancel()
        gapJob = null
    }

    private fun cancelGapAndLoopMessage() {
        cancelGap()
        loopMessage?.cancel()
        loopMessage = null
    }

    private fun persistLoopDebounced() {
        val track = _state.value.track ?: return
        if (track.isPreview) return
        val loop = _state.value.loop
        persistLoopJob?.cancel()
        persistLoopJob = scope.launch {
            delay(400)
            if (loop.aMs == null && loop.bMs == null && loop.gapMs == 0L && loop.targetRepeats == null) {
                loopDao.deleteForTrack(track.videoId)
            } else {
                loopDao.upsert(
                    LoopEntity(
                        trackId = track.videoId,
                        aMs = loop.aMs,
                        bMs = loop.bMs,
                        gapMs = loop.gapMs,
                        targetRepeats = loop.targetRepeats,
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    fun updateDownloadProgress(workId: String?, progress: Int?, stage: String?) {
        _state.update {
            it.copy(
                downloadWorkId = workId,
                downloadProgress = progress,
                downloadStage = stage,
            )
        }
    }

    fun reportError(message: String) {
        _state.update { it.copy(error = message) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    private fun startPositionPolling() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                syncPosition()
                delay(33L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun syncPosition() {
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
            ?: _state.value.durationMs
        _state.update { it.copy(positionMs = pos, durationMs = dur) }
    }

    fun release() {
        stopPositionPolling()
        cancelGapAndLoopMessage()
        mainHandler.post { player.release() }
    }
}
