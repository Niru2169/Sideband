package com.sideband.app.ui.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sideband.app.R
import com.sideband.app.data.db.ExportEntity
import com.sideband.app.data.db.TrackEntity
import com.sideband.app.domain.util.TimeFormat
import com.sideband.app.ui.components.HintTooltip
import com.sideband.app.ui.components.TrackThumbnail

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onFilterChange: (LibraryFilter) -> Unit,
    onOpenTrack: (TrackEntity) -> Unit,
    onDeleteTrack: (TrackEntity) -> Unit,
    onDeleteExport: (ExportEntity) -> Unit,
    onImportAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var trackToDelete by remember { mutableStateOf<TrackEntity?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.library_title), style = MaterialTheme.typography.headlineSmall)
            HintTooltip(hint = "Import local audio file") {
                IconButton(onClick = onImportAudio) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = "Import audio file")
                }
            }
        }

        Text(
            text = state.exportFolderLabel?.let { stringResource(R.string.library_folder_label, it) }
                ?: stringResource(R.string.library_folder_unset),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                LibraryFilter.ALL to stringResource(R.string.library_filter_all),
                LibraryFilter.DOWNLOADED to stringResource(R.string.library_filter_downloaded),
                LibraryFilter.ORIGINAL to stringResource(R.string.library_filter_original),
                LibraryFilter.LR_MONO to stringResource(R.string.library_filter_lr),
            ).forEach { (f, label) ->
                FilterChip(
                    selected = state.filter == f,
                    onClick = { onFilterChange(f) },
                    label = { Text(label) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (state.items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.library_empty_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.library_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(state.items, key = { it.track.videoId }) { item ->
                    OutlinedCard(
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTrack(item.track) },
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TrackThumbnail(
                                    thumbnailUrl = item.track.thumbnailUrl,
                                    size = 56.dp,
                                    cornerRadius = 12.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.track.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${item.track.artist} · ${TimeFormat.mmss(item.track.durationMs)} · ${TimeFormat.bytes(item.track.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${item.track.sampleRate / 1000.0} kHz · ${if (item.track.channels == 1) "Mono" else "Stereo"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        if (item.hasSavedLoop) {
                                            Icon(
                                                Icons.Rounded.Repeat,
                                                contentDescription = stringResource(R.string.library_loop_saved),
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.secondary,
                                            )
                                            Text(
                                                stringResource(R.string.library_loop_saved),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary,
                                            )
                                        }
                                    }
                                }
                                HintTooltip(hint = "Delete downloaded track") {
                                    IconButton(onClick = { trackToDelete = item.track }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.library_delete))
                                    }
                                }
                            }

                            if (item.exports.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item.exports.forEach { exp ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                val vBadge = when (exp.version) {
                                                    "LR_MONO" -> "L−R"
                                                    "AS_HEARD" -> "As heard"
                                                    else -> "Orig"
                                                }
                                                SuggestionChip(
                                                    onClick = {},
                                                    label = { Text("$vBadge · ${exp.format}", style = MaterialTheme.typography.labelSmall) },
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        exp.displayName,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        TimeFormat.bytes(exp.sizeBytes),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                HintTooltip(hint = "Share exported file") {
                                                    IconButton(
                                                        onClick = {
                                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                                type = when (exp.format) {
                                                                    "MP3" -> "audio/mpeg"
                                                                    "M4A" -> "audio/mp4"
                                                                    else -> "audio/x-wav"
                                                                }
                                                                putExtra(Intent.EXTRA_STREAM, Uri.parse(exp.uri))
                                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            }
                                                            context.startActivity(Intent.createChooser(send, exp.displayName))
                                                        },
                                                        modifier = Modifier.size(32.dp),
                                                    ) {
                                                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.library_share), modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                HintTooltip(hint = "Delete exported file") {
                                                    IconButton(
                                                        onClick = { onDeleteExport(exp) },
                                                        modifier = Modifier.size(32.dp),
                                                    ) {
                                                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.library_delete), modifier = Modifier.size(18.dp))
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
            }
        }
    }

    trackToDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { trackToDelete = null },
            title = { Text(stringResource(R.string.library_delete_confirm_title)) },
            text = { Text(stringResource(R.string.library_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTrack(t)
                        trackToDelete = null
                    },
                ) {
                    Text(stringResource(R.string.library_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { trackToDelete = null }) {
                    Text(stringResource(R.string.library_cancel))
                }
            },
        )
    }
}
