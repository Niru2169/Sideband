package com.sideband.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.sideband.app.audio.player.PlayerEngine
import com.sideband.app.data.db.SearchHistoryDao
import com.sideband.app.data.db.SearchHistoryEntity
import com.sideband.app.data.db.TrackDao
import com.sideband.app.data.download.DownloadExtractWorker
import com.sideband.app.domain.model.AudioStreamOption
import com.sideband.app.domain.model.SearchResult
import com.sideband.app.domain.model.SourceError
import com.sideband.app.domain.model.TrackInfo
import com.sideband.app.domain.repository.AudioSourceRepository
import com.sideband.app.domain.util.YouTubeUrlParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val results: List<SearchResult> = emptyList(),
    val error: SourceError? = null,
    val customMessage: String? = null,
    val qualitySheetTrack: TrackInfo? = null,
    val isFetchingTrackInfo: Boolean = false,
    val selectedStreamId: String? = null,
    val pendingOpenPlayer: Boolean = false,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val audioSource: AudioSourceRepository,
    private val searchHistoryDao: SearchHistoryDao,
    private val trackDao: TrackDao,
    private val playerEngine: PlayerEngine,
    private val workManager: WorkManager,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    val recentSearches: StateFlow<List<SearchHistoryEntity>> =
        searchHistoryDao.observeRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var activeWorkObserver: Job? = null

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query, customMessage = null) }
    }

    fun submitQuery(rawQuery: String = _state.value.query) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return

        if (YouTubeUrlParser.looksLikeUrl(trimmed)) {
            handleUrl(trimmed, previewImmediately = true)
            return
        }

        _state.update { it.copy(query = trimmed, isLoading = true, error = null, customMessage = null) }
        viewModelScope.launch {
            searchHistoryDao.upsert(SearchHistoryEntity(trimmed, System.currentTimeMillis()))
            runCatching { audioSource.search(trimmed) }
                .onSuccess { list ->
                    _state.update { it.copy(isLoading = false, results = list, error = null) }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            error = e as? SourceError ?: SourceError.ExtractionFailed(cause = e),
                        )
                    }
                }
        }
    }

    fun handleUrl(rawText: String, previewImmediately: Boolean) {
        val normalized = YouTubeUrlParser.normalize(rawText)
        if (normalized == null) {
            _state.update { it.copy(error = SourceError.InvalidUrl(), isLoading = false, isFetchingTrackInfo = false) }
            return
        }
        _state.update { it.copy(isFetchingTrackInfo = true, error = null, customMessage = null) }
        viewModelScope.launch {
            runCatching { audioSource.getTrackInfo(normalized) }
                .onSuccess { info ->
                    val defaultStream = pickBestDefaultStream(info.audioStreams)
                    if (previewImmediately && defaultStream != null) {
                        playerEngine.loadPreview(info, defaultStream.url)
                        _state.update {
                            it.copy(
                                isFetchingTrackInfo = false,
                                pendingOpenPlayer = true,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                isFetchingTrackInfo = false,
                                qualitySheetTrack = info,
                                selectedStreamId = defaultStream?.id,
                            )
                        }
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            isFetchingTrackInfo = false,
                            error = e as? SourceError ?: SourceError.ExtractionFailed(cause = e),
                        )
                    }
                }
        }
    }

    fun previewResult(result: SearchResult) {
        handleUrl(result.url, previewImmediately = true)
    }

    fun openQualityPicker(url: String) {
        handleUrl(url, previewImmediately = false)
    }

    fun openQualityPickerForCurrentPreview() {
        val track = playerEngine.state.value.track ?: return
        openQualityPicker(track.sourceUrl)
    }

    fun dismissQualitySheet() {
        _state.update { it.copy(qualitySheetTrack = null, selectedStreamId = null) }
    }

    fun selectStream(id: String) {
        _state.update { it.copy(selectedStreamId = id) }
    }

    fun startDownload(trackInfo: TrackInfo, stream: AudioStreamOption) {
        val workId = UUID.randomUUID()
        val request = OneTimeWorkRequestBuilder<DownloadExtractWorker>()
            .setId(workId)
            .setInputData(
                workDataOf(
                    DownloadExtractWorker.KEY_VIDEO_ID to trackInfo.videoId,
                    DownloadExtractWorker.KEY_TITLE to trackInfo.title,
                    DownloadExtractWorker.KEY_ARTIST to trackInfo.artist,
                    DownloadExtractWorker.KEY_DURATION_MS to trackInfo.durationMs,
                    DownloadExtractWorker.KEY_THUMBNAIL_URL to trackInfo.thumbnailUrl,
                    DownloadExtractWorker.KEY_SOURCE_URL to trackInfo.sourceUrl,
                    DownloadExtractWorker.KEY_STREAM_URL to stream.url,
                    DownloadExtractWorker.KEY_EXTENSION to stream.extension,
                    DownloadExtractWorker.KEY_CODEC to stream.codecLabel,
                    DownloadExtractWorker.KEY_BITRATE_KBPS to stream.bitrateKbps,
                    DownloadExtractWorker.KEY_ESTIMATED_BYTES to stream.estimatedBytes,
                ),
            )
            .build()

        workManager.enqueueUniqueWork(
            "download_${trackInfo.videoId}",
            ExistingWorkPolicy.REPLACE,
            request,
        )

        playerEngine.updateDownloadProgress(workId.toString(), 0, DownloadExtractWorker.STAGE_DOWNLOADING)
        _state.update { it.copy(qualitySheetTrack = null, selectedStreamId = null, pendingOpenPlayer = true) }

        activeWorkObserver?.cancel()
        activeWorkObserver = viewModelScope.launch {
            workManager.getWorkInfoByIdFlow(workId).collect { info ->
                if (info == null) return@collect
                when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> {
                        val pct = info.progress.getInt(DownloadExtractWorker.KEY_PROGRESS, 0)
                        val stage = info.progress.getString(DownloadExtractWorker.KEY_STAGE)
                            ?: DownloadExtractWorker.STAGE_DOWNLOADING
                        playerEngine.updateDownloadProgress(workId.toString(), pct, stage)
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        playerEngine.updateDownloadProgress(null, null, null)
                        val saved = trackDao.getById(trackInfo.videoId)
                        if (saved != null) {
                            playerEngine.loadLocalTrack(saved)
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val err = info.outputData.getString(DownloadExtractWorker.KEY_ERROR)
                            ?: "Download failed."
                        playerEngine.updateDownloadProgress(null, null, null)
                        _state.update { it.copy(customMessage = err) }
                    }
                    WorkInfo.State.CANCELLED -> {
                        playerEngine.updateDownloadProgress(null, null, null)
                    }
                    WorkInfo.State.BLOCKED -> Unit
                }
            }
        }
    }

    fun cancelActiveDownload() {
        val workIdStr = playerEngine.state.value.downloadWorkId ?: return
        runCatching {
            workManager.cancelWorkById(UUID.fromString(workIdStr))
        }
        playerEngine.updateDownloadProgress(null, null, null)
    }

    fun consumeOpenPlayerEvent() {
        _state.update { it.copy(pendingOpenPlayer = false) }
    }

    fun showMessage(message: String) {
        _state.update { it.copy(customMessage = message) }
    }

    fun clearError() {
        _state.update { it.copy(error = null, customMessage = null) }
    }

    fun deleteHistoryItem(query: String) {
        viewModelScope.launch { searchHistoryDao.delete(query) }
    }

    fun clearHistory() {
        viewModelScope.launch { searchHistoryDao.clear() }
    }

    private fun pickBestDefaultStream(streams: List<AudioStreamOption>): AudioStreamOption? {
        if (streams.isEmpty()) return null
        // Prefer ~128-160 kbps M4A/Opus for a snappy preview & solid default
        return streams.minByOrNull { kotlin.math.abs(it.bitrateKbps - 128) } ?: streams.last()
    }
}
