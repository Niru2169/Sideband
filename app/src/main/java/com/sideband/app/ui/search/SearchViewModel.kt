package com.sideband.app.ui.search

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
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
import com.sideband.app.data.settings.SettingsRepository
import com.sideband.app.data.status.ProcessingStatus
import com.sideband.app.domain.model.AudioStreamOption
import com.sideband.app.domain.model.SearchResult
import com.sideband.app.domain.model.SourceError
import com.sideband.app.domain.model.TrackInfo
import com.sideband.app.domain.repository.AudioSourceRepository
import com.sideband.app.domain.util.YouTubeUrlParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val suggestions: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val results: List<SearchResult> = emptyList(),
    val error: SourceError? = null,
    val customMessage: String? = null,
    val qualitySheetTrack: TrackInfo? = null,
    val isFetchingTrackInfo: Boolean = false,
    val selectedStreamId: String? = null,
    val pendingOpenPlayer: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val audioSource: AudioSourceRepository,
    private val searchHistoryDao: SearchHistoryDao,
    private val trackDao: TrackDao,
    private val playerEngine: PlayerEngine,
    private val workManager: WorkManager,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private val queryInput = MutableStateFlow("")

    val recentSearches: StateFlow<List<SearchHistoryEntity>> =
        searchHistoryDao.observeRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var activeWorkObserver: Job? = null

    init {
        viewModelScope.launch {
            queryInput
                .debounce(250)
                .distinctUntilChanged()
                .mapLatest { q ->
                    val trimmed = q.trim()
                    val enabled = settingsRepository.settings.first().liveSuggestions
                    if (!enabled || trimmed.length < 2 || YouTubeUrlParser.looksLikeUrl(trimmed)) {
                        emptyList()
                    } else {
                        audioSource.suggestions(trimmed).take(8)
                    }
                }
                .collect { list ->
                    _state.update { it.copy(suggestions = list) }
                }
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query, customMessage = null) }
        queryInput.value = query
        if (query.trim().length < 2) {
            _state.update { it.copy(suggestions = emptyList()) }
        }
    }

    fun clearSuggestions() {
        _state.update { it.copy(suggestions = emptyList()) }
    }

    fun submitQuery(rawQuery: String = _state.value.query) {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return

        _state.update { it.copy(suggestions = emptyList()) }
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
        _state.update { it.copy(isFetchingTrackInfo = true, error = null, customMessage = null, suggestions = emptyList()) }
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
        if (track.sourceUrl.startsWith("content://")) return
        openQualityPicker(track.sourceUrl)
    }

    fun dismissQualitySheet() {
        _state.update { it.copy(qualitySheetTrack = null, selectedStreamId = null) }
    }

    fun selectStream(id: String) {
        _state.update { it.copy(selectedStreamId = id) }
    }

    fun startDownload(trackInfo: TrackInfo, stream: AudioStreamOption) {
        // Immediately show the chosen song's metadata & start streaming it ASAP while downloading
        if (playerEngine.state.value.track?.videoId != trackInfo.videoId) {
            playerEngine.loadPreview(trackInfo, stream.url)
        }

        val workId = UUID.randomUUID()
        val request = OneTimeWorkRequestBuilder<DownloadExtractWorker>()
            .setId(workId)
            .addTag(ProcessingStatus.WORK_TAG)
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
        observeWork(workId, trackInfo.videoId)
    }

    /**
     * Imports a local device audio file selected via Android's SAF document picker.
     * Immediately starts playing from the content URI while decoding to WAV + building peaks.
     */
    fun importLocalAudio(context: Context, uri: Uri) {
        viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) { readLocalMetadata(context, uri) }
            playerEngine.loadLocalPreview(
                id = meta.id,
                title = meta.title,
                artist = meta.artist,
                durationMs = meta.durationMs,
                contentUri = uri,
            )

            val workId = UUID.randomUUID()
            val request = OneTimeWorkRequestBuilder<DownloadExtractWorker>()
                .setId(workId)
                .addTag(ProcessingStatus.WORK_TAG)
                .setInputData(
                    workDataOf(
                        DownloadExtractWorker.KEY_VIDEO_ID to meta.id,
                        DownloadExtractWorker.KEY_TITLE to meta.title,
                        DownloadExtractWorker.KEY_ARTIST to meta.artist,
                        DownloadExtractWorker.KEY_DURATION_MS to meta.durationMs,
                        DownloadExtractWorker.KEY_SOURCE_URL to uri.toString(),
                        DownloadExtractWorker.KEY_LOCAL_URI to uri.toString(),
                        DownloadExtractWorker.KEY_EXTENSION to meta.extension,
                        DownloadExtractWorker.KEY_CODEC to meta.extension.uppercase(),
                        DownloadExtractWorker.KEY_BITRATE_KBPS to 0,
                        DownloadExtractWorker.KEY_ESTIMATED_BYTES to meta.sizeBytes,
                    ),
                )
                .build()

            workManager.enqueueUniqueWork(
                "import_${meta.id}",
                ExistingWorkPolicy.REPLACE,
                request,
            )

            playerEngine.updateDownloadProgress(workId.toString(), -1, DownloadExtractWorker.STAGE_COPYING)
            _state.update { it.copy(pendingOpenPlayer = true) }
            observeWork(workId, meta.id)
        }
    }

    private fun observeWork(workId: UUID, trackId: String) {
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
                        val saved = trackDao.getById(trackId)
                        if (saved != null) {
                            playerEngine.swapToLocal(saved)
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        val err = info.outputData.getString(DownloadExtractWorker.KEY_ERROR)
                            ?: "Download failed."
                        playerEngine.updateDownloadProgress(null, null, null)
                        playerEngine.reportError(err)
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

    private data class LocalAudioMeta(
        val id: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val sizeBytes: Long,
        val extension: String,
    )

    private fun readLocalMetadata(context: Context, uri: Uri): LocalAudioMeta {
        var displayName = "Imported audio"
        var sizeBytes = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    if (!c.isNull(1)) sizeBytes = c.getLong(1).coerceAtLeast(0L)
                }
            }
        }

        var metaTitle: String? = null
        var metaArtist: String? = null
        var durationMs = 0L
        val mmr = MediaMetadataRetriever()
        runCatching {
            mmr.setDataSource(context, uri)
            metaTitle = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            metaArtist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
        runCatching { mmr.release() }

        val ext = displayName.substringAfterLast('.', missingDelimiterValue = "audio")
            .lowercase()
            .takeIf { it.length in 2..5 } ?: "audio"
        val baseTitle = displayName.substringBeforeLast('.')
            .ifBlank { displayName }

        val digest = MessageDigest.getInstance("SHA-1")
            .digest("${uri}|$sizeBytes".toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(16)

        return LocalAudioMeta(
            id = "local_$digest",
            title = metaTitle?.takeIf { it.isNotBlank() } ?: baseTitle,
            artist = metaArtist?.takeIf { it.isNotBlank() } ?: "Local file",
            durationMs = durationMs.coerceAtLeast(0L),
            sizeBytes = sizeBytes,
            extension = ext,
        )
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
        return streams.minByOrNull { kotlin.math.abs(it.bitrateKbps - 128) } ?: streams.last()
    }
}
