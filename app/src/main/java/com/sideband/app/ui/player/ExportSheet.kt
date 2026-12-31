package com.sideband.app.ui.player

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sideband.app.R
import com.sideband.app.audio.dsp.ChannelMixParams
import com.sideband.app.audio.dsp.ChannelMode
import com.sideband.app.audio.dsp.MonitorVersion
import com.sideband.app.data.export.ExportUiState
import com.sideband.app.data.settings.AppSettings
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ExportVersion
import com.sideband.app.domain.util.FileNames
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportSheet(
    trackId: String,
    artist: String,
    title: String,
    mixParams: ChannelMixParams,
    speed: Float,
    transposeSemitones: Int,
    transposeCents: Int,
    settings: AppSettings,
    exportState: ExportUiState,
    onFolderPicked: (String) -> Unit,
    onExport: (ExportVersion, ExportFormat, String, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var version by remember { mutableStateOf(ExportVersion.LR_MONO) }
    var format by remember { mutableStateOf(settings.exportFormat) }
    var mp3Kbps by remember { mutableIntStateOf(settings.mp3Kbps) }
    var m4aKbps by remember { mutableIntStateOf(settings.m4aKbps) }
    var fileName by remember(trackId) {
        mutableStateOf(FileNames.defaultBaseName(artist, title))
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
            onFolderPicked(uri.toString())
        }
    }

    val descriptionText = remember(version, mixParams, speed, transposeSemitones, transposeCents) {
        when (version) {
            ExportVersion.LR_MONO -> {
                "Exports a single mono file with pure 0.5 × (L − R) phase-cancelled audio (no speed, pitch, or blend effects)."
            }
            ExportVersion.ORIGINAL -> {
                "Exports the pure unmodified stereo original track (no phase cancellation, speed, pitch, or blend effects)."
            }
            ExportVersion.BOTH -> {
                "Exports two separate files — Original and L−R Mono — with pure audio (not layered together)."
            }
            ExportVersion.AS_HEARD -> {
                val activeEffects = mutableListOf<String>()
                when (mixParams.version) {
                    MonitorVersion.PHASE_CANCELLED -> activeEffects.add("Phase-Cancelled")
                    MonitorVersion.CUSTOM -> when (mixParams.mode) {
                        ChannelMode.LEFT_ONLY -> activeEffects.add("L Only")
                        ChannelMode.RIGHT_ONLY -> activeEffects.add("R Only")
                        ChannelMode.MONO_SUM -> activeEffects.add("Mono Sum")
                        ChannelMode.CUSTOM -> activeEffects.add(
                            "Custom Mix ${(mixParams.leftWeight * 100).toInt()}/${(mixParams.rightWeight * 100).toInt()}/${(mixParams.diffWeight * 100).toInt()}%",
                        )
                        ChannelMode.STEREO -> Unit
                    }
                    MonitorVersion.ORIGINAL -> Unit
                }
                if (abs(speed - 1.0f) >= 0.005f) activeEffects.add("${"%.2f".format(speed)}×")
                if (transposeSemitones != 0 || transposeCents != 0) {
                    val stTxt = "${if (transposeSemitones >= 0) "+" else ""}$transposeSemitones st"
                    val ctTxt = if (transposeCents != 0) " ${if (transposeCents > 0) "+" else ""}$transposeCents ct" else ""
                    activeEffects.add(stTxt + ctTxt)
                }
                if (activeEffects.isEmpty()) {
                    "No speed, pitch, or mix effects active — exports unmodified Original audio."
                } else {
                    "Bakes into one file: ${activeEffects.joinToString(" · ")}"
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(stringResource(R.string.export_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                text = descriptionText,
                style = MaterialTheme.typography.bodySmall,
                color = if (version == ExportVersion.AS_HEARD) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.export_version_label), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportVersion.entries.forEach { v ->
                    FilterChip(
                        selected = version == v,
                        onClick = { version = v },
                        label = { Text(v.label) },
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.export_format_label), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { f ->
                    FilterChip(
                        selected = format == f,
                        onClick = { format = f },
                        label = { Text(f.label) },
                    )
                }
            }

            if (format == ExportFormat.MP3) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(192, 320).forEach { k ->
                        FilterChip(
                            selected = mp3Kbps == k,
                            onClick = { mp3Kbps = k },
                            label = { Text("$k kbps") },
                        )
                    }
                }
            } else if (format == ExportFormat.M4A) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(192, 256).forEach { k ->
                        FilterChip(
                            selected = m4aKbps == k,
                            onClick = { m4aKbps = k },
                            label = { Text("$k kbps") },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.export_filename_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))
            if (settings.exportTreeUri == null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(R.string.export_folder_prompt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Spacer(Modifier.height(8.dp))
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
            } else {
                if (exportState.isExporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                }
                exportState.message?.let { msg ->
                    Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                }
                exportState.error?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                }
                Button(
                    onClick = { onExport(version, format, fileName, mp3Kbps, m4aKbps) },
                    enabled = !exportState.isExporting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (exportState.isExporting) stringResource(R.string.export_working)
                        else stringResource(R.string.export_save_button),
                    )
                }
            }
        }
    }
}
