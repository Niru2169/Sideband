package com.sideband.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ThemeMode
import com.sideband.app.domain.model.WaveformDisplayMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sideband_settings")

data class AppSettings(
    val exportFormat: ExportFormat = ExportFormat.WAV,
    val mp3Kbps: Int = 320,
    val m4aKbps: Int = 256,
    val exportTreeUri: String? = null,
    val nudgeSmallMs: Int = 100,
    val longPressStepMs: Int = 250,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pianoA4Hz: Int = 440,
    val pianoLabels: Boolean = true,
    val liveSuggestions: Boolean = true,
    val resumeRewindMs: Int = 0,
    val autoCheckUpdates: Boolean = true,
    val waveformMode: WaveformDisplayMode = WaveformDisplayMode.FULL,
)

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val EXPORT_FORMAT = stringPreferencesKey("export_format")
        val MP3_KBPS = intPreferencesKey("mp3_kbps")
        val M4A_KBPS = intPreferencesKey("m4a_kbps")
        val EXPORT_TREE_URI = stringPreferencesKey("export_tree_uri")
        val NUDGE_SMALL_MS = intPreferencesKey("nudge_small_ms")
        val LONG_PRESS_STEP_MS = intPreferencesKey("long_press_step_ms")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val PIANO_A4_HZ = intPreferencesKey("piano_a4_hz")
        val PIANO_LABELS = booleanPreferencesKey("piano_labels")
        val LIVE_SUGGESTIONS = booleanPreferencesKey("live_suggestions")
        val RESUME_REWIND_MS = intPreferencesKey("resume_rewind_ms")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val WAVEFORM_MODE = stringPreferencesKey("waveform_mode")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val fmt = runCatching {
            ExportFormat.valueOf(prefs[Keys.EXPORT_FORMAT] ?: ExportFormat.WAV.name)
        }.getOrDefault(ExportFormat.WAV)

        val theme = runCatching {
            ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)

        val waveMode = runCatching {
            WaveformDisplayMode.valueOf(prefs[Keys.WAVEFORM_MODE] ?: WaveformDisplayMode.FULL.name)
        }.getOrDefault(WaveformDisplayMode.FULL)

        AppSettings(
            exportFormat = fmt,
            mp3Kbps = prefs[Keys.MP3_KBPS] ?: 320,
            m4aKbps = prefs[Keys.M4A_KBPS] ?: 256,
            exportTreeUri = prefs[Keys.EXPORT_TREE_URI],
            nudgeSmallMs = prefs[Keys.NUDGE_SMALL_MS] ?: 100,
            longPressStepMs = prefs[Keys.LONG_PRESS_STEP_MS] ?: 250,
            themeMode = theme,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            pianoA4Hz = (prefs[Keys.PIANO_A4_HZ] ?: 440).coerceIn(432, 445),
            pianoLabels = prefs[Keys.PIANO_LABELS] ?: true,
            liveSuggestions = prefs[Keys.LIVE_SUGGESTIONS] ?: true,
            resumeRewindMs = prefs[Keys.RESUME_REWIND_MS] ?: 0,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            waveformMode = waveMode,
        )
    }

    suspend fun setExportFormat(format: ExportFormat) {
        context.dataStore.edit { it[Keys.EXPORT_FORMAT] = format.name }
    }

    suspend fun setMp3Kbps(kbps: Int) {
        context.dataStore.edit { it[Keys.MP3_KBPS] = kbps }
    }

    suspend fun setM4aKbps(kbps: Int) {
        context.dataStore.edit { it[Keys.M4A_KBPS] = kbps }
    }

    suspend fun setExportTreeUri(uri: String?) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.EXPORT_TREE_URI) else it[Keys.EXPORT_TREE_URI] = uri
        }
    }

    suspend fun setLongPressStepMs(ms: Int) {
        context.dataStore.edit { it[Keys.LONG_PRESS_STEP_MS] = ms }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setPianoA4Hz(hz: Int) {
        context.dataStore.edit { it[Keys.PIANO_A4_HZ] = hz.coerceIn(432, 445) }
    }

    suspend fun setPianoLabels(show: Boolean) {
        context.dataStore.edit { it[Keys.PIANO_LABELS] = show }
    }

    suspend fun setLiveSuggestions(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_SUGGESTIONS] = enabled }
    }

    suspend fun setResumeRewindMs(ms: Int) {
        context.dataStore.edit { it[Keys.RESUME_REWIND_MS] = ms.coerceAtLeast(0) }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setWaveformMode(mode: WaveformDisplayMode) {
        context.dataStore.edit { it[Keys.WAVEFORM_MODE] = mode.name }
    }
}
