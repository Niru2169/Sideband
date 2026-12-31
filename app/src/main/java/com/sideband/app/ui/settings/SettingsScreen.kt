package com.sideband.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sideband.app.BuildConfig
import com.sideband.app.R
import com.sideband.app.data.settings.AppSettings
import com.sideband.app.data.update.UpdateStatus
import com.sideband.app.data.update.UpdateUiState
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ThemeMode
import com.sideband.app.domain.util.FuzzySearch
import com.sideband.app.domain.util.TimeFormat
import com.sideband.app.ui.components.HintTooltip
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SettingsSectionId(val title: String, val keywords: List<String>) {
    SEARCH(
        title = "Search",
        keywords = listOf(
            "search", "live suggestions", "autocomplete", "youtube", "typing", "clear search history", "recent",
        ),
    ),
    PLAYER(
        title = "Player",
        keywords = listOf(
            "player", "nudge", "long press", "step", "ms", "rewind on resume", "pause",
            "piano", "a4", "reference pitch", "hz", "tuning", "key labels", "keyboard",
        ),
    ),
    LIBRARY_EXPORT(
        title = "Library & Export",
        keywords = listOf(
            "library", "export", "format", "wav", "mp3", "m4a", "quality", "kbps", "bitrate",
            "folder", "directory", "nomedia", "saf", "save",
        ),
    ),
    GENERAL(
        title = "General",
        keywords = listOf(
            "general", "theme", "appearance", "system", "light", "dark", "amoled", "black", "oled",
            "high contrast", "accessibility", "dynamic color", "wallpaper", "teal", "yellow",
            "cache", "storage", "clear cache", "about", "version", "updates", "github", "auto check",
        ),
    ),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    cacheBytes: Long,
    folderLabel: String?,
    onSetExportFormat: (ExportFormat) -> Unit,
    onSetMp3Kbps: (Int) -> Unit,
    onSetM4aKbps: (Int) -> Unit,
    onSetExportTreeUri: (String) -> Unit,
    onSetLongPressStepMs: (Int) -> Unit,
    onSetResumeRewindMs: (Int) -> Unit,
    onSetPianoA4Hz: (Int) -> Unit,
    onSetPianoLabels: (Boolean) -> Unit,
    onSetLiveSuggestions: (Boolean) -> Unit,
    onClearSearchHistory: (onDone: () -> Unit) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetAutoCheckUpdates: (Boolean) -> Unit,
    updateState: UpdateUiState,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateSheet: () -> Unit,
    onClearCache: (onDone: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clearedMsg = stringResource(R.string.settings_cache_cleared)

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var playerExpanded by rememberSaveable { mutableStateOf(false) }
    var libraryExpanded by rememberSaveable { mutableStateOf(false) }
    var generalExpanded by rememberSaveable { mutableStateOf(false) }

    val isSearching = searchQuery.isNotBlank()
    val matchedSections = remember(searchQuery) {
        if (searchQuery.isBlank()) {
            SettingsSectionId.entries
        } else {
            SettingsSectionId.entries
                .mapNotNull { sec ->
                    val s = FuzzySearch.score(
                        searchQuery,
                        sec.title,
                        *sec.keywords.toTypedArray(),
                    )
                    if (s > 0) sec to s else null
                }
                .sortedByDescending { it.second }
                .map { it.first }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            onSetExportTreeUri(uri.toString())
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search settings…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            HintTooltip(hint = "Clear search") {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                )
            }

            if (matchedSections.isEmpty()) {
                item {
                    Text(
                        text = "No matching settings",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                    )
                }
            }

            matchedSections.forEach { sectionId ->
                when (sectionId) {
                    SettingsSectionId.SEARCH -> item(key = "sec_search") {
                        val summary = if (settings.liveSuggestions) "Live suggestions on" else "Live suggestions off"
                        ExpandableSettingsSection(
                            icon = Icons.Rounded.Search,
                            title = "Search",
                            summary = summary,
                            expanded = isSearching || searchExpanded,
                            onToggle = { searchExpanded = !searchExpanded },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Live suggestions", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Show YouTube autocomplete suggestions while typing",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = settings.liveSuggestions,
                                    onCheckedChange = onSetLiveSuggestions,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    onClearSearchHistory {
                                        scope.launch { snackbar.showSnackbar("Search history cleared") }
                                    }
                                },
                            ) {
                                Text("Clear search history")
                            }
                        }
                    }

                    SettingsSectionId.PLAYER -> item(key = "sec_player") {
                        val rewindLabel = when (settings.resumeRewindMs) {
                            0 -> "rewind off"
                            500 -> "rewind 0.5s"
                            1000 -> "rewind 1s"
                            2000 -> "rewind 2s"
                            else -> "rewind ${settings.resumeRewindMs}ms"
                        }
                        ExpandableSettingsSection(
                            icon = Icons.Rounded.GraphicEq,
                            title = "Player",
                            summary = "Nudge ±${settings.longPressStepMs}ms · $rewindLabel · A=${settings.pianoA4Hz}Hz",
                            expanded = isSearching || playerExpanded,
                            onToggle = { playerExpanded = !playerExpanded },
                        ) {
                            Text(stringResource(R.string.settings_long_press_nudge), style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(50, 250).forEach { ms ->
                                    FilterChip(
                                        selected = settings.longPressStepMs == ms,
                                        onClick = { onSetLongPressStepMs(ms) },
                                        label = { Text("±$ms ms") },
                                    )
                                }
                            }
                            Text("Rewind on resume", style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    0 to "Off",
                                    500 to "0.5s",
                                    1000 to "1s",
                                    2000 to "2s",
                                ).forEach { (ms, label) ->
                                    FilterChip(
                                        selected = settings.resumeRewindMs == ms,
                                        onClick = { onSetResumeRewindMs(ms) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            Text(
                                "${stringResource(R.string.settings_piano_a4)}: ${settings.pianoA4Hz} Hz",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Slider(
                                value = settings.pianoA4Hz.toFloat(),
                                onValueChange = { onSetPianoA4Hz(it.roundToInt()) },
                                valueRange = 432f..445f,
                                steps = 12,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Show piano key labels", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = settings.pianoLabels,
                                    onCheckedChange = onSetPianoLabels,
                                )
                            }
                        }
                    }

                    SettingsSectionId.LIBRARY_EXPORT -> item(key = "sec_library") {
                        val folderShort = folderLabel ?: "No folder chosen"
                        ExpandableSettingsSection(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Library & Export",
                            summary = "${settings.exportFormat.label} · $folderShort",
                            expanded = isSearching || libraryExpanded,
                            onToggle = { libraryExpanded = !libraryExpanded },
                        ) {
                            Text(stringResource(R.string.settings_default_format), style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportFormat.entries.forEach { f ->
                                    FilterChip(
                                        selected = settings.exportFormat == f,
                                        onClick = { onSetExportFormat(f) },
                                        label = { Text(f.label) },
                                    )
                                }
                            }
                            Text(stringResource(R.string.settings_mp3_quality), style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(192, 320).forEach { k ->
                                    FilterChip(
                                        selected = settings.mp3Kbps == k,
                                        onClick = { onSetMp3Kbps(k) },
                                        label = { Text("$k kbps") },
                                    )
                                }
                            }
                            Text(stringResource(R.string.settings_m4a_quality), style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(192, 256).forEach { k ->
                                    FilterChip(
                                        selected = settings.m4aKbps == k,
                                        onClick = { onSetM4aKbps(k) },
                                        label = { Text("$k kbps") },
                                    )
                                }
                            }
                            Text(stringResource(R.string.settings_export_folder), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                folderLabel ?: "Not chosen yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = {
                                    val initial = runCatching {
                                        DocumentsContract.buildDocumentUri(
                                            "com.android.externalstorage.documents",
                                            "primary:Documents",
                                        )
                                    }.getOrNull()
                                    folderPicker.launch(initial)
                                },
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.export_choose_folder))
                            }
                        }
                    }

                    SettingsSectionId.GENERAL -> item(key = "sec_general") {
                        val themeLabel = when (settings.themeMode) {
                            ThemeMode.SYSTEM -> "System"
                            ThemeMode.LIGHT -> "Light"
                            ThemeMode.DARK -> "Dark"
                            ThemeMode.AMOLED_DARK -> "AMOLED Dark"
                            ThemeMode.HIGH_CONTRAST -> "High Contrast"
                        }
                        ExpandableSettingsSection(
                            icon = Icons.Rounded.Tune,
                            title = "General",
                            summary = "$themeLabel · Cache ${TimeFormat.bytes(cacheBytes)}",
                            expanded = isSearching || generalExpanded,
                            onToggle = { generalExpanded = !generalExpanded },
                        ) {
                            Text(stringResource(R.string.settings_theme_mode), style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                                    ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                                    ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                                    ThemeMode.AMOLED_DARK to "AMOLED Dark",
                                    ThemeMode.HIGH_CONTRAST to "High Contrast",
                                ).forEach { (mode, label) ->
                                    FilterChip(
                                        selected = settings.themeMode == mode,
                                        onClick = { onSetThemeMode(mode) },
                                        label = { Text(label) },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.settings_dynamic_color), style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (settings.themeMode == ThemeMode.HIGH_CONTRAST) {
                                            "Disabled in High Contrast for maximum readability"
                                        } else {
                                            stringResource(R.string.settings_dynamic_color_desc)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = settings.dynamicColor,
                                    onCheckedChange = onSetDynamicColor,
                                    enabled = settings.themeMode != ThemeMode.HIGH_CONTRAST,
                                )
                            }
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    stringResource(R.string.settings_cache_size, TimeFormat.bytes(cacheBytes)),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                OutlinedButton(
                                    onClick = {
                                        onClearCache {
                                            scope.launch { snackbar.showSnackbar(clearedMsg) }
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.settings_clear_cache))
                                }
                            }
                            HorizontalDivider()
                            Text(stringResource(R.string.settings_about_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Version ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(R.string.settings_about_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Check for updates automatically", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Notify when a newer version is released on GitHub",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = settings.autoCheckUpdates,
                                    onCheckedChange = onSetAutoCheckUpdates,
                                )
                            }
                            when (val us = updateState.status) {
                                is UpdateStatus.Checking -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        LoadingIndicator(modifier = Modifier.size(20.dp))
                                        Text("Checking for updates…", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                is UpdateStatus.Available -> {
                                    OutlinedButton(onClick = onOpenUpdateSheet) {
                                        Text("View update (${us.info.tagName})")
                                    }
                                }
                                is UpdateStatus.Downloading -> {
                                    OutlinedButton(onClick = onOpenUpdateSheet) {
                                        Text("Downloading update (${us.progressPercent}%)")
                                    }
                                }
                                is UpdateStatus.ReadyToInstall -> {
                                    OutlinedButton(onClick = onOpenUpdateSheet) {
                                        Text("Install update (${us.info.tagName})")
                                    }
                                }
                                else -> {
                                    OutlinedButton(onClick = onCheckForUpdates) {
                                        Text("Check for updates")
                                    }
                                    if (us is UpdateStatus.UpToDate) {
                                        Text(
                                            us.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    } else if (us is UpdateStatus.Error) {
                                        Text(
                                            us.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandableSettingsSection(
    icon: ImageVector,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spatial,
        label = "chevron",
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    modifier = Modifier.rotate(chevronAngle),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider()
                    Spacer(Modifier.height(2.dp))
                    content()
                }
            }
        }
    }
}
