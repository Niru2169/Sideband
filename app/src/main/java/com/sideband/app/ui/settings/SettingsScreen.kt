package com.sideband.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sideband.app.R
import com.sideband.app.data.settings.AppSettings
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ThemeMode
import com.sideband.app.domain.util.TimeFormat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    cacheBytes: Long,
    folderLabel: String?,
    onBack: () -> Unit,
    onSetExportFormat: (ExportFormat) -> Unit,
    onSetMp3Kbps: (Int) -> Unit,
    onSetM4aKbps: (Int) -> Unit,
    onSetExportTreeUri: (String) -> Unit,
    onSetLongPressStepMs: (Int) -> Unit,
    onSetPianoA4Hz: (Int) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onClearCache: (onDone: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clearedMsg = stringResource(R.string.settings_cache_cleared)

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
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Export section
            SectionHeader(stringResource(R.string.settings_section_export))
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
                Text("  " + stringResource(R.string.export_choose_folder))
            }

            HorizontalDivider()

            // Player & Piano
            SectionHeader(stringResource(R.string.settings_section_player))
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

            HorizontalDivider()

            // Appearance
            SectionHeader(stringResource(R.string.settings_section_appearance))
            Text(stringResource(R.string.settings_theme_mode), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                    ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                    ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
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
                        stringResource(R.string.settings_dynamic_color_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.dynamicColor,
                    onCheckedChange = onSetDynamicColor,
                )
            }

            HorizontalDivider()

            // Storage
            SectionHeader(stringResource(R.string.settings_section_storage))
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

            // About
            SectionHeader(stringResource(R.string.settings_section_about))
            Text(stringResource(R.string.settings_about_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.settings_about_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}
