package com.sideband.app.data.status

import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.sideband.app.data.download.DownloadExtractWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class ProcessingJob(
    val id: String,
    val label: String,
    val progress: Int? = null,
)

/**
 * Tracks all active background processing jobs (WorkManager downloads/decodes/waveform builds
 * and app-level audio exports) so the UI can show a single calm, non-intrusive indicator.
 */
@Singleton
class ProcessingStatus @Inject constructor(
    workManager: WorkManager,
) {
    companion object {
        const val WORK_TAG = "sideband_processing"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manualJobs = MutableStateFlow<Map<String, ProcessingJob>>(emptyMap())

    val jobs: StateFlow<List<ProcessingJob>> = combine(
        workManager.getWorkInfosByTagFlow(WORK_TAG),
        manualJobs,
    ) { infos, manual ->
        val workJobs = infos
            .filter { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
            .map { info ->
                val stage = info.progress.getString(DownloadExtractWorker.KEY_STAGE)
                val title = info.progress.getString(DownloadExtractWorker.KEY_TITLE).orEmpty()
                val pct = info.progress.getInt(DownloadExtractWorker.KEY_PROGRESS, -1).takeIf { it >= 0 }
                val suffix = if (title.isNotBlank()) " · $title" else ""
                val label = when (stage) {
                    DownloadExtractWorker.STAGE_ANALYZING -> "Building waveform$suffix"
                    DownloadExtractWorker.STAGE_DECODING -> "Preparing audio$suffix"
                    DownloadExtractWorker.STAGE_COPYING -> "Importing$suffix"
                    DownloadExtractWorker.STAGE_DOWNLOADING -> {
                        if (pct != null) "Downloading $pct%$suffix" else "Downloading$suffix"
                    }
                    else -> "Working$suffix"
                }
                ProcessingJob(
                    id = "work_${info.id}",
                    label = label,
                    progress = if (stage == DownloadExtractWorker.STAGE_DOWNLOADING) pct else null,
                )
            }
        manual.values.toList() + workJobs
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun register(id: String, label: String, progress: Int? = null) {
        manualJobs.update { it + (id to ProcessingJob(id, label, progress)) }
    }

    fun update(id: String, label: String, progress: Int? = null) {
        manualJobs.update { it + (id to ProcessingJob(id, label, progress)) }
    }

    fun unregister(id: String) {
        manualJobs.update { it - id }
    }
}
