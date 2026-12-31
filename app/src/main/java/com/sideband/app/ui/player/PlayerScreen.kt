package com.sideband.app.ui.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sideband.app.R
import com.sideband.app.audio.dsp.ChannelMix
import com.sideband.app.audio.dsp.ChannelMode
import com.sideband.app.audio.dsp.MonitorVersion
import com.sideband.app.audio.piano.PianoSynth
import com.sideband.app.audio.player.PlayerUiState
import com.sideband.app.data.db.MarkerEntity
import com.sideband.app.data.download.DownloadExtractWorker
import com.sideband.app.data.export.ExportUiState
import com.sideband.app.data.settings.AppSettings
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ExportVersion
import com.sideband.app.domain.util.TimeFormat
import com.sideband.app.ui.components.TrackThumbnail
import kotlin.math.roundToInt

private val SPEED_PRESETS = listOf(0.25f, 0.5f, 0.6f, 0.75f, 0.85f, 1.0f, 1.25f, 1.5f)
private val GAP_OPTIONS_MS = listOf(0L, 500L, 1000L, 2000L, 3000L)
private val TARGET_REPEAT_OPTIONS = listOf<Int?>(null, 2, 4, 8, 16)

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    peaks: FloatArray,
    markers: List<MarkerEntity>,
    settings: AppSettings,
    exportState: ExportUiState,
    pianoOpen: Boolean,
    pianoOctave: Int,
    pianoVolume: Float,
    pianoSynth: PianoSynth,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onNudge: (Long) -> Unit,
    onCycleResumeRewind: () -> Unit,
    onSelectVersion: (MonitorVersion) -> Unit,
    onSelectChannelMode: (ChannelMode) -> Unit,
    onSetCustomBlend: (Float, Float, Float) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetTranspose: (Int, Int) -> Unit,
    onResetSpeedAndPitch: () -> Unit,
    onSetLoopA: (Long) -> Unit,
    onSetLoopB: (Long) -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onSetLoopGap: (Long) -> Unit,
    onSetLoopTarget: (Int?) -> Unit,
    onAddMarker: (String, Long) -> Unit,
    onUpdateMarker: (MarkerEntity, String) -> Unit,
    onDeleteMarker: (Long) -> Unit,
    onTogglePiano: () -> Unit,
    onPianoOctaveChange: (Int) -> Unit,
    onPianoVolumeChange: (Float) -> Unit,
    onTogglePianoLabels: () -> Unit,
    onDownloadPreview: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenSettings: () -> Unit,
    onFolderPicked: (String) -> Unit,
    onExport: (ExportVersion, ExportFormat, String, Int, Int) -> Unit,
    onClearExportMessage: () -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.track
    var menuExpanded by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showCustomMixSheet by remember { mutableStateOf(false) }
    var showMarkersSheet by remember { mutableStateOf(false) }
    var showLoopSheet by remember { mutableStateOf(false) }

    if (track == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.player_empty_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.player_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val isLocalImportInProgress = track.isPreview && track.sourceUrl.startsWith("content://")

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))

        // Top row: track art + title + overflow menu
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackThumbnail(
                thumbnailUrl = track.thumbnailUrl,
                size = 56.dp,
                cornerRadius = 16.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.isPreview) {
                    Text(
                        text = if (isLocalImportInProgress) "Importing & preparing audio…"
                        else stringResource(R.string.player_preview_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    if (track.isPreview && !isLocalImportInProgress) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.player_menu_download)) },
                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDownloadPreview()
                            },
                        )
                    } else if (!track.isPreview) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.player_menu_export)) },
                            leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onClearExportMessage()
                                showExportSheet = true
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.player_menu_settings)) },
                        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpenSettings()
                        },
                    )
                }
            }
        }

        // Active download/import progress banner
        if (state.downloadProgress != null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val stageText = when (state.downloadStage) {
                            DownloadExtractWorker.STAGE_COPYING -> "Importing audio…"
                            DownloadExtractWorker.STAGE_DECODING -> stringResource(R.string.quality_decoding)
                            DownloadExtractWorker.STAGE_ANALYZING -> stringResource(R.string.quality_analyzing)
                            else -> stringResource(R.string.quality_downloading, state.downloadProgress.coerceAtLeast(0))
                        }
                        Text(stageText, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onCancelDownload) {
                            Text(stringResource(R.string.quality_cancel))
                        }
                    }
                    if (state.downloadStage == DownloadExtractWorker.STAGE_DOWNLOADING && state.downloadProgress >= 0) {
                        LinearProgressIndicator(
                            progress = { (state.downloadProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // Mono warning notice
        if (track.isNearMono) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.player_mono_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // Playback / download error notice
        if (state.error != null) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onClearError, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Waveform (or preview placeholder + plain slider scrubber)
        if (!track.isPreview && peaks.isNotEmpty()) {
            WaveformView(
                peaks = peaks,
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                loop = state.loop,
                markers = markers,
                onSeek = onSeek,
                onSetLoopA = onSetLoopA,
                onSetLoopB = onSetLoopB,
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (isLocalImportInProgress) "Waveform will appear once prepared…"
                        else stringResource(R.string.player_preview_waveform_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    val dur = state.durationMs.coerceAtLeast(1L).toFloat()
                    Slider(
                        value = (state.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                        onValueChange = { onSeek((it * dur).toLong()) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Precision timestamp readout (MM:SS.d)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = TimeFormat.mmssd(state.positionMs),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = TimeFormat.mmssd(state.durationMs),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(14.dp))

        // Expressive connected ToggleButton group (Original vs. Phase-Cancelled)
        val isOrig = state.mixParams.version == MonitorVersion.ORIGINAL
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            ToggleButton(
                checked = isOrig,
                onCheckedChange = { onSelectVersion(MonitorVersion.ORIGINAL) },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(R.string.player_original),
                    fontWeight = if (isOrig) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
            ToggleButton(
                checked = !isOrig,
                onCheckedChange = { onSelectVersion(MonitorVersion.PHASE_CANCELLED) },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(R.string.player_phase_cancelled),
                    fontWeight = if (!isOrig) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Expressive Cookie9Sided Play/Pause button (with expressive LoadingIndicator when buffering)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(74.dp),
                contentAlignment = Alignment.Center,
            ) {
                FilledIconButton(
                    onClick = onTogglePlayPause,
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    modifier = Modifier.size(74.dp),
                ) {
                    if (state.isBuffering) {
                        LoadingIndicator(
                            modifier = Modifier.size(34.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) stringResource(R.string.player_pause)
                            else stringResource(R.string.player_play),
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Floating multi-paged swipeable pill dock
        PlayerPillDock(
            state = state,
            longPressStepMs = settings.longPressStepMs,
            resumeRewindMs = settings.resumeRewindMs,
            isLocalImportInProgress = isLocalImportInProgress,
            onTogglePlayPause = onTogglePlayPause,
            onNudge = onNudge,
            onCycleResumeRewind = onCycleResumeRewind,
            onSetLoopA = { onSetLoopA(state.positionMs) },
            onSetLoopB = { onSetLoopB(state.positionMs) },
            onToggleLoop = onToggleLoop,
            onClearLoop = onClearLoop,
            onOpenLoopSheet = { showLoopSheet = true },
            onSetSpeed = onSetSpeed,
            onSetTranspose = onSetTranspose,
            onResetSpeedAndPitch = onResetSpeedAndPitch,
            onSelectChannelMode = onSelectChannelMode,
            onOpenCustomMix = { showCustomMixSheet = true },
            onOpenMarkers = { showMarkersSheet = true },
            onTogglePiano = onTogglePiano,
            onExportOrDownload = {
                if (track.isPreview) {
                    if (!isLocalImportInProgress) onDownloadPreview()
                } else {
                    onClearExportMessage()
                    showExportSheet = true
                }
            },
        )

        // Collapsible 1-octave reference piano keyboard
        if (pianoOpen) {
            Spacer(Modifier.height(12.dp))
            PianoKeyboardCard(
                synth = pianoSynth,
                octave = pianoOctave,
                showLabels = settings.pianoLabels,
                volume = pianoVolume,
                a4Hz = settings.pianoA4Hz,
                onOctaveChange = onPianoOctaveChange,
                onToggleLabels = onTogglePianoLabels,
                onVolumeChange = onPianoVolumeChange,
                onClose = onTogglePiano,
            )
        }

        Spacer(Modifier.height(20.dp))
    }

    if (showExportSheet) {
        ExportSheet(
            trackId = track.videoId,
            artist = track.artist,
            title = track.title,
            mixParams = state.mixParams,
            speed = state.speed,
            transposeSemitones = state.transposeSemitones,
            transposeCents = state.transposeCents,
            settings = settings,
            exportState = exportState,
            onFolderPicked = onFolderPicked,
            onExport = onExport,
            onDismiss = { showExportSheet = false },
        )
    }

    if (showCustomMixSheet) {
        CustomBlendSheet(
            state = state,
            onBlendChange = onSetCustomBlend,
            onDismiss = { showCustomMixSheet = false },
        )
    }

    if (showMarkersSheet) {
        MarkersSheet(
            isPreview = track.isPreview,
            positionMs = state.positionMs,
            markers = markers,
            onAdd = { label -> onAddMarker(label, state.positionMs) },
            onUpdate = onUpdateMarker,
            onDelete = onDeleteMarker,
            onJump = { ms ->
                onSeek(ms)
                showMarkersSheet = false
            },
            onDismiss = { showMarkersSheet = false },
        )
    }

    if (showLoopSheet) {
        LoopSettingsSheet(
            gapMs = state.loop.gapMs,
            targetRepeats = state.loop.targetRepeats,
            onSelectGap = onSetLoopGap,
            onSelectTarget = onSetLoopTarget,
            onDismiss = { showLoopSheet = false },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PlayerPillDock(
    state: PlayerUiState,
    longPressStepMs: Int,
    resumeRewindMs: Int,
    isLocalImportInProgress: Boolean,
    onTogglePlayPause: () -> Unit,
    onNudge: (Long) -> Unit,
    onCycleResumeRewind: () -> Unit,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onOpenLoopSheet: () -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetTranspose: (Int, Int) -> Unit,
    onResetSpeedAndPitch: () -> Unit,
    onSelectChannelMode: (ChannelMode) -> Unit,
    onOpenCustomMix: () -> Unit,
    onOpenMarkers: () -> Unit,
    onTogglePiano: () -> Unit,
    onExportOrDownload: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { 4 })

    Surface(
        shape = RoundedCornerShape(34.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val pageTitle = when (pagerState.currentPage) {
                0 -> stringResource(R.string.player_dock_transport)
                1 -> stringResource(R.string.player_dock_speed)
                2 -> stringResource(R.string.player_dock_mix)
                else -> stringResource(R.string.player_dock_tools)
            }
            Text(
                text = pageTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
            ) { page ->
                when (page) {
                    // Page 1: Transport & Loop
                    0 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NudgePill("-1s", { onNudge(-1000L) }, { onNudge(-longPressStepMs.toLong()) })
                            NudgePill("-100ms", { onNudge(-100L) }, { onNudge(-longPressStepMs.toLong()) })
                            FilledIconButton(
                                onClick = onTogglePlayPause,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                )
                            }
                            NudgePill("+100ms", { onNudge(100L) }, { onNudge(longPressStepMs.toLong()) })
                            NudgePill("+1s", { onNudge(1000L) }, { onNudge(longPressStepMs.toLong()) })
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AssistChip(
                                onClick = onSetLoopA,
                                label = {
                                    Text(
                                        state.loop.aMs?.let { "A ${TimeFormat.mmssd(it)}" }
                                            ?: stringResource(R.string.player_loop_set_a),
                                    )
                                },
                            )
                            AssistChip(
                                onClick = onSetLoopB,
                                label = {
                                    Text(
                                        state.loop.bMs?.let { "B ${TimeFormat.mmssd(it)}" }
                                            ?: stringResource(R.string.player_loop_set_b),
                                    )
                                },
                            )
                            FilterChip(
                                selected = state.loop.enabled,
                                onClick = onToggleLoop,
                                enabled = state.loop.isValid || state.loop.enabled,
                                leadingIcon = { Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = {
                                    Text(
                                        if (state.loop.enabled) stringResource(R.string.player_loop_on)
                                        else stringResource(R.string.player_loop_off),
                                    )
                                },
                            )
                            if (state.loop.aMs != null || state.loop.bMs != null) {
                                AssistChip(
                                    onClick = onClearLoop,
                                    label = { Text(stringResource(R.string.player_loop_clear)) },
                                )
                            }
                            AssistChip(
                                onClick = onOpenLoopSheet,
                                label = {
                                    val countTxt = if (state.loop.targetRepeats != null) {
                                        stringResource(R.string.player_loop_count_target, state.loop.repeatCount, state.loop.targetRepeats)
                                    } else {
                                        stringResource(R.string.player_loop_count, state.loop.repeatCount)
                                    }
                                    val gapSec = if (state.loop.gapMs == 0L) "0s" else "${state.loop.gapMs / 1000.0}s"
                                    Text("$countTxt · ${stringResource(R.string.player_loop_gap, gapSec)}")
                                },
                            )
                            FilterChip(
                                selected = resumeRewindMs > 0,
                                onClick = onCycleResumeRewind,
                                leadingIcon = {
                                    Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = {
                                    val txt = when (resumeRewindMs) {
                                        0 -> "↺ Off"
                                        500 -> "↺ 0.5s"
                                        1000 -> "↺ 1s"
                                        2000 -> "↺ 2s"
                                        else -> "↺ ${resumeRewindMs}ms"
                                    }
                                    Text(txt)
                                },
                            )
                        }
                    }

                    // Page 2: Speed & Pitch
                    1 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${stringResource(R.string.player_speed_label)}: ${"%.2f".format(state.speed)}×",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            TextButton(onClick = onResetSpeedAndPitch) {
                                Text(stringResource(R.string.player_speed_reset))
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            SPEED_PRESETS.forEach { preset ->
                                FilterChip(
                                    selected = kotlin.math.abs(state.speed - preset) < 0.01f,
                                    onClick = { onSetSpeed(preset) },
                                    label = { Text("${preset}×", style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                        Slider(
                            value = state.speed,
                            onValueChange = { v ->
                                val stepped = (v * 20f).roundToInt() / 20f
                                onSetSpeed(stepped)
                            },
                            valueRange = 0.25f..1.5f,
                        )
                        Text(
                            "${stringResource(R.string.player_pitch_label)}: ${if (state.transposeSemitones > 0) "+" else ""}${state.transposeSemitones} st · ${if (state.transposeCents > 0) "+" else ""}${state.transposeCents} ct",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Slider(
                            value = state.transposeSemitones.toFloat(),
                            onValueChange = { onSetTranspose(it.roundToInt(), state.transposeCents) },
                            valueRange = -12f..12f,
                            steps = 23,
                        )
                        Slider(
                            value = state.transposeCents.toFloat(),
                            onValueChange = { onSetTranspose(state.transposeSemitones, it.roundToInt()) },
                            valueRange = -50f..50f,
                        )
                    }

                    // Page 3: Channel Mix
                    2 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val activeMode = state.mixParams.mode
                            val isOrig = state.mixParams.version == MonitorVersion.ORIGINAL
                            listOf(
                                ChannelMode.STEREO to stringResource(R.string.player_mix_stereo),
                                ChannelMode.LEFT_ONLY to stringResource(R.string.player_mix_left),
                                ChannelMode.RIGHT_ONLY to stringResource(R.string.player_mix_right),
                                ChannelMode.MONO_SUM to stringResource(R.string.player_mix_mono_sum),
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = isOrig && activeMode == mode,
                                    onClick = { onSelectChannelMode(mode) },
                                    label = { Text(label) },
                                )
                            }
                        }
                        FilledTonalButton(onClick = onOpenCustomMix) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.player_mix_custom_button))
                        }
                        if (state.mixParams.version == MonitorVersion.PHASE_CANCELLED) {
                            Text(
                                "Switch to Original to hear channel mix changes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Page 4: Tools
                    else -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        OutlinedButton(onClick = onOpenMarkers) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Markers")
                        }
                        OutlinedButton(onClick = onTogglePiano) {
                            Icon(Icons.Rounded.Piano, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Piano")
                        }
                        OutlinedButton(
                            onClick = onExportOrDownload,
                            enabled = !isLocalImportInProgress,
                        ) {
                            Icon(
                                if (state.track?.isPreview == true) Icons.Rounded.Download else Icons.Rounded.Save,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.track?.isPreview == true) "Save" else "Export")
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { i ->
                    val active = pagerState.currentPage == i
                    Box(
                        modifier = Modifier
                            .size(width = if (active) 18.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                            ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NudgePill(
    label: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun CustomBlendSheet(
    state: PlayerUiState,
    onBlendChange: (Float, Float, Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var left by remember { mutableFloatStateOf(state.mixParams.leftWeight) }
    var right by remember { mutableFloatStateOf(state.mixParams.rightWeight) }
    var diff by remember { mutableFloatStateOf(state.mixParams.diffWeight) }
    var lockLR by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(stringResource(R.string.player_mix_custom_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.player_mix_custom_explain),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))

            Text(stringResource(R.string.player_mix_left_pct, (left * 100).roundToInt()))
            Slider(
                value = left,
                onValueChange = { newL ->
                    if (lockLR) {
                        right = ChannelMix.linkedBlend(newL, left, right)
                    }
                    left = newL
                    onBlendChange(left, right, diff)
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconToggleButton(
                    checked = lockLR,
                    onCheckedChange = { lockLR = it },
                ) {
                    Icon(
                        imageVector = if (lockLR) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (lockLR) "Unlock Left and Right" else "Lock Left and Right",
                    )
                }
                Text(
                    text = if (lockLR) "L & R linked" else "Link L & R",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (lockLR) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(stringResource(R.string.player_mix_right_pct, (right * 100).roundToInt()))
            Slider(
                value = right,
                onValueChange = { newR ->
                    if (lockLR) {
                        left = ChannelMix.linkedBlend(newR, right, left)
                    }
                    right = newR
                    onBlendChange(left, right, diff)
                },
            )

            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.player_mix_diff_pct, (diff * 100).roundToInt()))
            Slider(value = diff, onValueChange = { diff = it; onBlendChange(left, right, diff) })

            if (left + right + diff > 1.001f) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.player_mix_soft_clip_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}

@Composable
private fun MarkersSheet(
    isPreview: Boolean,
    positionMs: Long,
    markers: List<MarkerEntity>,
    onAdd: (String) -> Unit,
    onUpdate: (MarkerEntity, String) -> Unit,
    onDelete: (Long) -> Unit,
    onJump: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftLabel by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<MarkerEntity?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(stringResource(R.string.player_markers_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))

            if (isPreview) {
                Text(
                    stringResource(R.string.player_markers_download_first),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draftLabel,
                        onValueChange = { draftLabel = it },
                        placeholder = { Text(stringResource(R.string.player_markers_label_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val target = editing
                            if (target != null) {
                                onUpdate(target, draftLabel)
                                editing = null
                            } else {
                                onAdd(draftLabel)
                            }
                            draftLabel = ""
                        },
                    ) {
                        Text(if (editing != null) "Save" else stringResource(R.string.player_markers_add, TimeFormat.mmssd(positionMs)))
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (markers.isEmpty()) {
                    Text(
                        stringResource(R.string.player_markers_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(markers, key = { it.id }) { m ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJump(m.positionMs) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        TimeFormat.mmssd(m.positionMs),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        m.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = {
                                            editing = m
                                            draftLabel = m.label
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onDelete(m.id) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp))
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoopSettingsSheet(
    gapMs: Long,
    targetRepeats: Int?,
    onSelectGap: (Long) -> Unit,
    onSelectTarget: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(stringResource(R.string.player_loop_settings_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.player_loop_gap_label), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GAP_OPTIONS_MS.forEach { ms ->
                    val label = if (ms == 0L) "0s" else "${if (ms % 1000L == 0L) "${ms / 1000}" else "${ms / 1000.0}"}s"
                    FilterChip(
                        selected = gapMs == ms,
                        onClick = { onSelectGap(ms) },
                        label = { Text(label) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.player_loop_target_label), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TARGET_REPEAT_OPTIONS.forEach { t ->
                    FilterChip(
                        selected = targetRepeats == t,
                        onClick = { onSelectTarget(t) },
                        label = { Text(t?.toString() ?: stringResource(R.string.player_loop_infinite)) },
                    )
                }
            }
        }
    }
}
