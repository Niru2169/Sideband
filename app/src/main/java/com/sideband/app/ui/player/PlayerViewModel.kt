package com.sideband.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sideband.app.audio.dsp.ChannelMode
import com.sideband.app.audio.dsp.LeftRightLockMode
import com.sideband.app.audio.dsp.MonitorVersion
import com.sideband.app.audio.piano.PianoSynth
import com.sideband.app.audio.player.PlayerEngine
import com.sideband.app.audio.player.PlayerUiState
import com.sideband.app.audio.wav.WavFile
import com.sideband.app.data.db.MarkerDao
import com.sideband.app.data.db.MarkerEntity
import com.sideband.app.data.export.ExportEngine
import com.sideband.app.data.export.ExportUiState
import com.sideband.app.data.settings.AppSettings
import com.sideband.app.data.settings.SettingsRepository
import com.sideband.app.data.status.ProcessingJob
import com.sideband.app.data.status.ProcessingStatus
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ExportVersion
import com.sideband.app.domain.model.WaveformDisplayMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    val playerEngine: PlayerEngine,
    private val markerDao: MarkerDao,
    private val exportEngine: ExportEngine,
    private val settingsRepository: SettingsRepository,
    processingStatus: ProcessingStatus,
) : ViewModel() {

    val playerState: StateFlow<PlayerUiState> = playerEngine.state

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val processingJobs: StateFlow<List<ProcessingJob>> = processingStatus.jobs

    val exportState: StateFlow<ExportUiState> = exportEngine.exportState

    private val _peaks = MutableStateFlow(FloatArray(0))
    val peaks: StateFlow<FloatArray> = _peaks.asStateFlow()

    private val _pianoOpen = MutableStateFlow(false)
    val pianoOpen: StateFlow<Boolean> = _pianoOpen.asStateFlow()

    private val _pianoOctave = MutableStateFlow(4)
    val pianoOctave: StateFlow<Int> = _pianoOctave.asStateFlow()

    private val _pianoVolume = MutableStateFlow(0.55f)
    val pianoVolume: StateFlow<Float> = _pianoVolume.asStateFlow()

    val pianoSynth = PianoSynth()

    val markers: StateFlow<List<MarkerEntity>> = playerEngine.state
        .map { it.track?.let { t -> if (!t.isPreview) t.videoId else null } }
        .distinctUntilChanged()
        .flatMapLatest { trackId ->
            if (trackId == null) flowOf(emptyList()) else markerDao.observeForTrack(trackId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            playerEngine.state
                .map { it.track?.peaksPath }
                .distinctUntilChanged()
                .collect { peaksPath ->
                    if (peaksPath.isNullOrBlank()) {
                        _peaks.value = FloatArray(0)
                    } else {
                        val loaded = withContext(Dispatchers.IO) {
                            runCatching { WavFile.readPeaks(File(peaksPath)) }.getOrDefault(FloatArray(0))
                        }
                        _peaks.value = loaded
                    }
                }
        }

        viewModelScope.launch {
            settingsRepository.settings.collect { s ->
                pianoSynth.a4Hz = s.pianoA4Hz.toDouble()
                playerEngine.resumeRewindMs = s.resumeRewindMs
            }
        }
    }

    fun togglePlayPause() = playerEngine.togglePlayPause()
    fun seekTo(ms: Long) = playerEngine.seekTo(ms)
    fun nudgeBy(deltaMs: Long) = playerEngine.nudgeBy(deltaMs)
    fun setMonitorVersion(version: MonitorVersion) = playerEngine.setMonitorVersion(version)
    fun setChannelMode(mode: ChannelMode) = playerEngine.setChannelMode(mode)
    fun setCustomBlend(l: Float, r: Float, d: Float, lockMode: LeftRightLockMode) =
        playerEngine.setCustomBlend(l, r, d, lockMode)
    fun setLrLockMode(lockMode: LeftRightLockMode) = playerEngine.setLrLockMode(lockMode)
    fun setSpeed(speed: Float) = playerEngine.setSpeed(speed)
    fun setTranspose(st: Int, cents: Int = playerState.value.transposeCents) =
        playerEngine.setTranspose(st, cents)
    fun resetSpeedAndPitch() = playerEngine.resetSpeedAndPitch()

    fun setLoopA(ms: Long = playerState.value.positionMs) = playerEngine.setLoopA(ms)
    fun setLoopB(ms: Long = playerState.value.positionMs) = playerEngine.setLoopB(ms)
    fun toggleLoopEnabled() = playerEngine.toggleLoopEnabled()
    fun clearLoop() = playerEngine.clearLoop()
    fun setLoopGap(gapMs: Long) = playerEngine.setLoopGap(gapMs)
    fun setLoopTargetRepeats(target: Int?) = playerEngine.setLoopTargetRepeats(target)

    fun cycleResumeRewind() {
        viewModelScope.launch {
            val current = settingsRepository.settings.first().resumeRewindMs
            val next = when (current) {
                0 -> 500
                500 -> 1000
                1000 -> 2000
                else -> 0
            }
            settingsRepository.setResumeRewindMs(next)
        }
    }

    fun cycleWaveformMode() {
        viewModelScope.launch {
            val current = settingsRepository.settings.first().waveformMode
            val next = when (current) {
                WaveformDisplayMode.FULL -> WaveformDisplayMode.COMPACT
                WaveformDisplayMode.COMPACT -> WaveformDisplayMode.PROGRESS_BAR
                WaveformDisplayMode.PROGRESS_BAR -> WaveformDisplayMode.FULL
            }
            settingsRepository.setWaveformMode(next)
        }
    }

    fun addMarker(label: String, positionMs: Long = playerState.value.positionMs) {
        val track = playerState.value.track ?: return
        if (track.isPreview) return
        val clean = label.trim().ifEmpty { "Marker" }
        viewModelScope.launch {
            markerDao.insert(
                MarkerEntity(
                    trackId = track.videoId,
                    positionMs = positionMs.coerceAtLeast(0L),
                    label = clean,
                ),
            )
        }
    }

    fun updateMarker(marker: MarkerEntity, newLabel: String) {
        val clean = newLabel.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch { markerDao.update(marker.copy(label = clean)) }
    }

    fun deleteMarker(id: Long) {
        viewModelScope.launch { markerDao.deleteById(id) }
    }

    // ---- Piano ----

    fun togglePiano() {
        val next = !_pianoOpen.value
        _pianoOpen.value = next
        if (next) {
            viewModelScope.launch {
                val s = settingsRepository.settings.first()
                pianoSynth.volume = _pianoVolume.value
                pianoSynth.a4Hz = s.pianoA4Hz.toDouble()
                pianoSynth.start()
            }
        } else {
            pianoSynth.stop()
        }
    }

    fun setPianoOctave(octave: Int) {
        _pianoOctave.value = octave.coerceIn(1, 7)
    }

    fun setPianoVolume(vol: Float) {
        val c = vol.coerceIn(0f, 1f)
        _pianoVolume.value = c
        pianoSynth.volume = c
    }

    fun togglePianoLabels() {
        viewModelScope.launch {
            val current = settingsRepository.settings.first().pianoLabels
            settingsRepository.setPianoLabels(!current)
        }
    }

    // ---- Export ----

    fun setExportFolderUri(uri: String) {
        viewModelScope.launch { settingsRepository.setExportTreeUri(uri) }
    }

    fun exportTrack(
        version: ExportVersion,
        format: ExportFormat,
        baseName: String,
        mp3Kbps: Int,
        m4aKbps: Int,
    ) {
        val st = playerState.value
        val track = st.track ?: return
        exportEngine.startExport(
            trackId = track.videoId,
            version = version,
            format = format,
            baseName = baseName,
            mp3Kbps = mp3Kbps,
            m4aKbps = m4aKbps,
            mixParams = st.mixParams,
            speed = st.speed,
            semitones = st.transposeSemitones,
            cents = st.transposeCents,
        )
    }

    fun clearExportMessage() {
        exportEngine.clearStatus()
    }

    override fun onCleared() {
        pianoSynth.stop()
        super.onCleared()
    }
}
