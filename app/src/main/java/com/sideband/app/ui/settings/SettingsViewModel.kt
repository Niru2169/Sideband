package com.sideband.app.ui.settings

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sideband.app.data.db.SearchHistoryDao
import com.sideband.app.data.export.ExportEngine
import com.sideband.app.data.settings.AppSettings
import com.sideband.app.data.settings.SettingsRepository
import com.sideband.app.data.update.AppUpdateManager
import com.sideband.app.data.update.UpdateUiState
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ThemeMode
import com.sideband.app.domain.update.UpdateInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val exportEngine: ExportEngine,
    private val searchHistoryDao: SearchHistoryDao,
    private val updateManager: AppUpdateManager,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val updateState: StateFlow<UpdateUiState> = updateManager.state

    private val _cacheBytes = MutableStateFlow(0L)
    val cacheBytes: StateFlow<Long> = _cacheBytes.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun folderLabel(treeUri: String?): String? = exportEngine.folderDisplayLabel(treeUri)

    fun setExportFormat(format: ExportFormat) {
        viewModelScope.launch { settingsRepository.setExportFormat(format) }
    }

    fun setMp3Kbps(kbps: Int) {
        viewModelScope.launch { settingsRepository.setMp3Kbps(kbps) }
    }

    fun setM4aKbps(kbps: Int) {
        viewModelScope.launch { settingsRepository.setM4aKbps(kbps) }
    }

    fun setExportTreeUri(uri: String) {
        viewModelScope.launch { settingsRepository.setExportTreeUri(uri) }
    }

    fun setLongPressStepMs(ms: Int) {
        viewModelScope.launch { settingsRepository.setLongPressStepMs(ms) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    }

    fun setPianoA4Hz(hz: Int) {
        viewModelScope.launch { settingsRepository.setPianoA4Hz(hz) }
    }

    fun setPianoLabels(show: Boolean) {
        viewModelScope.launch { settingsRepository.setPianoLabels(show) }
    }

    fun setLiveSuggestions(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setLiveSuggestions(enabled) }
    }

    fun setResumeRewindMs(ms: Int) {
        viewModelScope.launch { settingsRepository.setResumeRewindMs(ms) }
    }

    fun clearSearchHistory(onDone: () -> Unit) {
        viewModelScope.launch {
            searchHistoryDao.clear()
            onDone()
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoCheckUpdates(enabled) }
    }

    fun checkForUpdatesOnLaunch() = updateManager.checkForUpdates(manual = false)
    fun checkForUpdates() = updateManager.checkForUpdates(manual = true)
    fun downloadUpdate(info: UpdateInfo) = updateManager.downloadUpdate(info)
    fun cancelUpdateDownload() = updateManager.cancelDownload()
    fun dismissUpdateBanner() = updateManager.dismissBanner()
    fun canInstallPackages(): Boolean = updateManager.canRequestPackageInstalls()
    fun unknownSourcesIntent(): Intent = updateManager.createUnknownSourcesIntent()
    fun installIntent(apkFile: File): Intent = updateManager.createInstallIntent(apkFile)

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheBytes.value = folderSize(context.cacheDir)
        }
    }

    fun clearCache(onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            refreshCacheSize()
            onDone()
        }
    }

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) total += f.length() }
        return total
    }
}
