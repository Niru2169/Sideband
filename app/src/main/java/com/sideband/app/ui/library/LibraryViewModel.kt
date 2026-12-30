package com.sideband.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sideband.app.audio.player.PlayerEngine
import com.sideband.app.data.db.ExportDao
import com.sideband.app.data.db.ExportEntity
import com.sideband.app.data.db.LoopDao
import com.sideband.app.data.db.TrackDao
import com.sideband.app.data.db.TrackEntity
import com.sideband.app.data.export.ExportEngine
import com.sideband.app.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class LibraryFilter {
    ALL,
    DOWNLOADED,
    ORIGINAL,
    LR_MONO,
}

data class LibraryTrackItem(
    val track: TrackEntity,
    val exports: List<ExportEntity>,
    val hasSavedLoop: Boolean,
)

data class LibraryUiState(
    val filter: LibraryFilter = LibraryFilter.ALL,
    val items: List<LibraryTrackItem> = emptyList(),
    val exportFolderLabel: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val trackDao: TrackDao,
    private val exportDao: ExportDao,
    private val loopDao: LoopDao,
    private val exportEngine: ExportEngine,
    private val settingsRepository: SettingsRepository,
    private val playerEngine: PlayerEngine,
) : ViewModel() {

    private val filter = MutableStateFlow(LibraryFilter.ALL)

    val state: StateFlow<LibraryUiState> = combine(
        filter,
        trackDao.observeAll(),
        exportDao.observeAll(),
        loopDao.observeAll(),
        settingsRepository.settings,
    ) { f, tracks, exports, loops, settings ->
        val exportsByTrack = exports.groupBy { it.trackId }
        val loopTrackIds = loops.filter { it.aMs != null && it.bMs != null }.map { it.trackId }.toSet()

        val allItems = tracks.map { t ->
            LibraryTrackItem(
                track = t,
                exports = exportsByTrack[t.videoId].orEmpty(),
                hasSavedLoop = t.videoId in loopTrackIds,
            )
        }

        val filtered = when (f) {
            LibraryFilter.ALL, LibraryFilter.DOWNLOADED -> allItems
            LibraryFilter.ORIGINAL -> allItems.filter { item ->
                item.exports.any { it.version == "ORIGINAL" }
            }
            LibraryFilter.LR_MONO -> allItems.filter { item ->
                item.exports.any { it.version == "LR_MONO" }
            }
        }

        LibraryUiState(
            filter = f,
            items = filtered,
            exportFolderLabel = exportEngine.folderDisplayLabel(settings.exportTreeUri),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun setFilter(next: LibraryFilter) {
        filter.value = next
    }

    fun openTrack(track: TrackEntity) {
        playerEngine.loadLocalTrack(track)
    }

    fun deleteTrack(track: TrackEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            File(track.wavPath).parentFile?.deleteRecursively()
            trackDao.deleteById(track.videoId)
        }
    }

    fun deleteExport(export: ExportEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            exportEngine.deleteSafDocument(export.uri)
            exportDao.deleteById(export.id)
        }
    }
}
