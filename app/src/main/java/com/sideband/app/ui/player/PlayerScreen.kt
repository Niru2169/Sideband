package com.sideband.app.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sideband.app.R
import com.sideband.app.audio.dsp.ChannelMix
import com.sideband.app.audio.dsp.ChannelMode
import com.sideband.app.audio.dsp.LeftRightLockMode
import com.sideband.app.audio.dsp.MonitorVersion
import com.sideband.app.audio.piano.PianoSynth
import com.sideband.app.audio.player.PlayerUiState
import com.sideband.app.data.db.MarkerEntity
import com.sideband.app.data.download.DownloadExtractWorker
import com.sideband.app.data.export.ExportUiState
import com.sideband.app.data.settings.AppSettings
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ExportVersion
import com.sideband.app.domain.model.WaveformDisplayMode
import com.sideband.app.domain.util.TimeFormat
import com.sideband.app.ui.components.HintTooltip
import com.sideband.app.ui.components.SquigglyProgressBar
import com.sideband.app.ui.components.TrackThumbnail
import kotlinx.coroutines.launch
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
    onCycleWaveformMode: () -> Unit,
    onSelectVersion: (MonitorVersion) -> Unit,
    onSelectChannelMode: (ChannelMode) -> Unit,
    onSetCustomBlend: (Float, Float, Float, LeftRightLockMode) -> Unit,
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
    val hasPeaks = !track.isPreview && peaks.isNotEmpty()
    val dur = state.durationMs.coerceAtLeast(1L)
    val playFrac = (state.positionMs.toFloat() / dur).coerceIn(0f, 1f)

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
                HintTooltip(hint = "Download, export, or settings") {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                    }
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
                    HintTooltip(hint = "Dismiss error") {
                        IconButton(onClick = onClearError, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 3-level waveform display (Full / Compact / Squiggly progress bar)
        if (hasPeaks) {
            when (settings.waveformMode) {
                WaveformDisplayMode.FULL, WaveformDisplayMode.COMPACT -> {
                    val targetHeight by animateDpAsState(
                        targetValue = if (settings.waveformMode == WaveformDisplayMode.FULL) 148.dp else 72.dp,
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        label = "waveformHeight",
                    )
                    WaveformView(
                        peaks = peaks,
                        positionMs = state.positionMs,
                        durationMs = state.durationMs,
                        loop = state.loop,
                        markers = markers,
                        onSeek = onSeek,
                        onSetLoopA = onSetLoopA,
                        onSetLoopB = onSetLoopB,
                        height = targetHeight,
                    )
                }
                WaveformDisplayMode.PROGRESS_BAR -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SquigglyProgressBar(
                            progress = playFrac,
                            isPlaying = state.isPlaying,
                            loopStartFrac = state.loop.aMs?.let { (it.toFloat() / dur).coerceIn(0f, 1f) },
                            loopEndFrac = state.loop.bMs?.let { (it.toFloat() / dur).coerceIn(0f, 1f) },
                            onSeekFraction = { frac -> onSeek((frac * dur).toLong()) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (isLocalImportInProgress) "Waveform will appear once prepared…"
                        else stringResource(R.string.player_preview_waveform_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    SquigglyProgressBar(
                        progress = playFrac,
                        isPlaying = state.isPlaying,
                        onSeekFraction = { frac -> onSeek((frac * dur).toLong()) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Timestamp readout + 3-level waveform view toggle
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = TimeFormat.mmssd(state.positionMs),
                style = MaterialTheme.typography.labelLarge,
            )
            if (hasPeaks) {
                val (modeIcon, modeLabel) = when (settings.waveformMode) {
                    WaveformDisplayMode.FULL -> Icons.Rounded.GraphicEq to "Full"
                    WaveformDisplayMode.COMPACT -> Icons.Rounded.ViewAgenda to "Compact"
                    WaveformDisplayMode.PROGRESS_BAR -> Icons.Rounded.LinearScale to "Bar"
                }
                HintTooltip(hint = "Switch waveform view (Full / Compact / Bar)") {
                    AssistChip(
                        onClick = onCycleWaveformMode,
                        leadingIcon = {
                            Icon(modeIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(modeLabel, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
            Text(
                text = TimeFormat.mmssd(state.durationMs),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(12.dp))

        // 3-pill mode selector: Original | Phase-Cancelled | Custom Mix
        val activeVersion = state.mixParams.version
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            HintTooltip(hint = "Unmodified stereo original", modifier = Modifier.weight(1f)) {
                ToggleButton(
                    checked = activeVersion == MonitorVersion.ORIGINAL,
                    onCheckedChange = { onSelectVersion(MonitorVersion.ORIGINAL) },
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.player_original),
                        fontWeight = if (activeVersion == MonitorVersion.ORIGINAL) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HintTooltip(hint = "Pure L−R phase cancellation", modifier = Modifier.weight(1.25f)) {
                ToggleButton(
                    checked = activeVersion == MonitorVersion.PHASE_CANCELLED,
                    onCheckedChange = { onSelectVersion(MonitorVersion.PHASE_CANCELLED) },
                    shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.player_phase_cancelled),
                        fontWeight = if (activeVersion == MonitorVersion.PHASE_CANCELLED) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HintTooltip(hint = "Use your custom channel mix & blend", modifier = Modifier.weight(1f)) {
                ToggleButton(
                    checked = activeVersion == MonitorVersion.CUSTOM,
                    onCheckedChange = { onSelectVersion(MonitorVersion.CUSTOM) },
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Custom Mix",
                        fontWeight = if (activeVersion == MonitorVersion.CUSTOM) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Animated Play/Pause button: Cookie9Sided shape rotates & pulses gently while playing; icon stays upright & morphs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedPlayPauseButton(
                isPlaying = state.isPlaying,
                isBuffering = state.isBuffering,
                onClick = onTogglePlayPause,
            )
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

@Composable
private fun AnimatedPlayPauseButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    onClick: () -> Unit,
) {
    val infinite = rememberInfiniteTransition(label = "playBtnAnim")
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cookieSpin",
    )
    val pulse by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.055f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cookiePulse",
    )
    val activeScale by animateFloatAsState(
        targetValue = if (isPlaying) pulse else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "activeScale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPlaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
        animationSpec = tween(durationMillis = 280),
        label = "playBg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (isPlaying) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onPrimary,
        animationSpec = tween(durationMillis = 280),
        label = "playFg",
    )

    HintTooltip(hint = if (isPlaying) "Pause playback" else "Start playback") {
        Box(
            modifier = Modifier
                .size(78.dp)
                .graphicsLayer {
                    scaleX = activeScale
                    scaleY = activeScale
                },
            contentAlignment = Alignment.Center,
        ) {
            // Rotating scalloped background shape
            Surface(
                shape = MaterialShapes.Cookie9Sided.toShape(),
                color = bgColor,
                onClick = onClick,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = if (isPlaying) spinAngle else 0f
                    },
            ) {}

            // Upright morphing icon centered above the rotating shape
            if (isBuffering) {
                LoadingIndicator(
                    modifier = Modifier.size(34.dp),
                    color = fgColor,
                )
            } else {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.7f) + fadeIn()) togetherWith
                            (scaleOut(targetScale = 0.7f) + fadeOut())
                    },
                    label = "playPauseMorph",
                ) { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) stringResource(R.string.player_pause)
                        else stringResource(R.string.player_play),
                        tint = fgColor,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
        }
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
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val dockTabs = remember {
        listOf(
            "Transport" to "Transport & Loop",
            "Speed" to "Speed & Pitch",
            "Mix" to "Channel Mix",
            "Tools" to "Markers, Piano & Export",
        )
    }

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
            // Direct-jump pill tabs showing each carousel card title
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dockTabs.forEachIndexed { idx, (label, hint) ->
                    val selected = pagerState.currentPage == idx
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        animationSpec = tween(durationMillis = 200),
                        label = "dockTabBg",
                    )
                    val pillFg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(durationMillis = 200),
                        label = "dockTabFg",
                    )
                    HintTooltip(hint = hint) {
                        Surface(
                            shape = CircleShape,
                            color = pillBg,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                },
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = pillFg,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            HorizontalPager(
                state = pagerState,
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
            ) { page ->
                when (page) {
                    // Page 1: Transport & Loop
                    0 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NudgePill("-1s", { onNudge(-1000L) }, { onNudge(-longPressStepMs.toLong()) })
                            NudgePill("-100ms", { onNudge(-100L) }, { onNudge(-longPressStepMs.toLong()) })
                            HintTooltip(hint = if (state.isPlaying) "Pause" else "Play") {
                                FilledIconButton(
                                    onClick = onTogglePlayPause,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                    )
                                }
                            }
                            NudgePill("+100ms", { onNudge(100L) }, { onNudge(longPressStepMs.toLong()) })
                            NudgePill("+1s", { onNudge(1000L) }, { onNudge(longPressStepMs.toLong()) })
                        }
                        Text(
                            text = "Hold nudges for ±${longPressStepMs}ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            HintTooltip(hint = "Set loop start marker at playhead") {
                                AssistChip(
                                    onClick = onSetLoopA,
                                    label = {
                                        Text(
                                            state.loop.aMs?.let { "A ${TimeFormat.mmssd(it)}" }
                                                ?: stringResource(R.string.player_loop_set_a),
                                        )
                                    },
                                )
                            }
                            HintTooltip(hint = "Set loop end marker at playhead") {
                                AssistChip(
                                    onClick = onSetLoopB,
                                    label = {
                                        Text(
                                            state.loop.bMs?.let { "B ${TimeFormat.mmssd(it)}" }
                                                ?: stringResource(R.string.player_loop_set_b),
                                        )
                                    },
                                )
                            }
                            HintTooltip(hint = "Toggle A–B section loop") {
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
                            }
                            if (state.loop.aMs != null || state.loop.bMs != null) {
                                HintTooltip(hint = "Clear A and B loop markers") {
                                    AssistChip(
                                        onClick = onClearLoop,
                                        label = { Text(stringResource(R.string.player_loop_clear)) },
                                    )
                                }
                            }
                            HintTooltip(hint = "Configure loop repeat count and pause gap") {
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
                            }
                            HintTooltip(hint = "Rewind slightly whenever playback resumes") {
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

                    // Page 3: Channel Mix (redundant "Switch to Original" note removed)
                    2 -> Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val activeMode = state.mixParams.mode
                            val isCustom = state.mixParams.version == MonitorVersion.CUSTOM
                            listOf(
                                ChannelMode.STEREO to stringResource(R.string.player_mix_stereo),
                                ChannelMode.LEFT_ONLY to stringResource(R.string.player_mix_left),
                                ChannelMode.RIGHT_ONLY to stringResource(R.string.player_mix_right),
                                ChannelMode.MONO_SUM to stringResource(R.string.player_mix_mono_sum),
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = isCustom && activeMode == mode,
                                    onClick = { onSelectChannelMode(mode) },
                                    label = { Text(label) },
                                )
                            }
                        }
                        HintTooltip(hint = "Adjust Left, Right, and L−R blend sliders") {
                            FilledTonalButton(onClick = onOpenCustomMix) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.player_mix_custom_button))
                            }
                        }
                    }

                    // Page 4: Tools
                    else -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        HintTooltip(hint = "Add and jump to timestamped notes") {
                            OutlinedButton(onClick = onOpenMarkers) {
                                Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Markers")
                            }
                        }
                        HintTooltip(hint = "Show collapsible 1-octave reference piano") {
                            OutlinedButton(onClick = onTogglePiano) {
                                Icon(Icons.Rounded.Piano, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Piano")
                            }
                        }
                        HintTooltip(hint = if (state.track?.isPreview == true) "Download track to analyze offline" else "Export audio to your Sideband folder") {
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
            }

            Spacer(Modifier.height(10.dp))
            var isScrubbingDots by remember { mutableStateOf(false) }
            var lastScrubbedPage by remember { mutableIntStateOf(pagerState.currentPage) }
            val scrubberScale by animateFloatAsState(
                targetValue = if (isScrubbingDots) 1.12f else 1f,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "dotScrubberScale",
            )
            val scrubberBg by animateColorAsState(
                targetValue = if (isScrubbingDots) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                animationSpec = tween(durationMillis = 180),
                label = "dotScrubberBg",
            )

            Surface(
                shape = CircleShape,
                color = scrubberBg,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = scrubberScale
                        scaleY = scrubberScale
                    }
                    .pointerInput(pagerState) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { offset ->
                                isScrubbingDots = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                val w = size.width.coerceAtLeast(1)
                                val target = ((offset.x / w) * 4).toInt().coerceIn(0, 3)
                                lastScrubbedPage = target
                                scope.launch { pagerState.animateScrollToPage(target) }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val w = size.width.coerceAtLeast(1)
                                val target = ((change.position.x / w) * 4).toInt().coerceIn(0, 3)
                                if (target != lastScrubbedPage) {
                                    lastScrubbedPage = target
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch { pagerState.animateScrollToPage(target) }
                                }
                            },
                            onDragEnd = { isScrubbingDots = false },
                            onDragCancel = { isScrubbingDots = false },
                        )
                    }
                    .pointerInput(pagerState) {
                        detectTapGestures { offset ->
                            val w = size.width.coerceAtLeast(1)
                            val target = ((offset.x / w) * 4).toInt().coerceIn(0, 3)
                            scope.launch { pagerState.animateScrollToPage(target) }
                        }
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(4) { i ->
                        val active = pagerState.currentPage == i
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 18.dp else 6.dp,
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            label = "dockDotWidth",
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                            animationSpec = tween(durationMillis = 220),
                            label = "dockDotColor",
                        )
                        Box(
                            modifier = Modifier
                                .size(width = dotWidth, height = 6.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                    }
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
    onBlendChange: (Float, Float, Float, LeftRightLockMode) -> Unit,
    onDismiss: () -> Unit,
) {
    var left by remember { mutableFloatStateOf(state.mixParams.leftWeight) }
    var right by remember { mutableFloatStateOf(state.mixParams.rightWeight) }
    var diff by remember { mutableFloatStateOf(state.mixParams.diffWeight) }
    var lockMode by remember { mutableStateOf(state.mixParams.lrLockMode) }
    var mergedOriginal by remember { mutableFloatStateOf((state.mixParams.leftWeight + state.mixParams.rightWeight).coerceIn(0f, 1f)) }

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

            // 3-state L/R lock selector: Independent | Linked | Merged
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                HintTooltip(hint = "Move Left and Right independently", modifier = Modifier.weight(1f)) {
                    ToggleButton(
                        checked = lockMode == LeftRightLockMode.INDEPENDENT,
                        onCheckedChange = {
                            if (lockMode == LeftRightLockMode.MERGED) {
                                val (l, r) = ChannelMix.mergedWeights(mergedOriginal)
                                left = l
                                right = r
                            }
                            lockMode = LeftRightLockMode.INDEPENDENT
                            onBlendChange(left, right, diff, lockMode)
                        },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Independent", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HintTooltip(hint = "Move Left and Right together preserving their offset", modifier = Modifier.weight(1f)) {
                    ToggleButton(
                        checked = lockMode == LeftRightLockMode.LINKED,
                        onCheckedChange = {
                            if (lockMode == LeftRightLockMode.MERGED) {
                                val (l, r) = ChannelMix.mergedWeights(mergedOriginal)
                                left = l
                                right = r
                            }
                            lockMode = LeftRightLockMode.LINKED
                            onBlendChange(left, right, diff, lockMode)
                        },
                        shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Linked", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HintTooltip(hint = "Combine Left and Right into one Original slider", modifier = Modifier.weight(1f)) {
                    ToggleButton(
                        checked = lockMode == LeftRightLockMode.MERGED,
                        onCheckedChange = {
                            mergedOriginal = (left + right).coerceIn(0f, 1f)
                            val (l, r) = ChannelMix.mergedWeights(mergedOriginal)
                            left = l
                            right = r
                            lockMode = LeftRightLockMode.MERGED
                            onBlendChange(left, right, diff, lockMode)
                        },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Merged", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (lockMode == LeftRightLockMode.MERGED) {
                Text("Original (L + R): ${(mergedOriginal * 100).roundToInt()}%")
                Slider(
                    value = mergedOriginal,
                    onValueChange = { orig ->
                        mergedOriginal = orig
                        val (l, r) = ChannelMix.mergedWeights(orig)
                        left = l
                        right = r
                        onBlendChange(left, right, diff, lockMode)
                    },
                )
            } else {
                Text(stringResource(R.string.player_mix_left_pct, (left * 100).roundToInt()))
                Slider(
                    value = left,
                    onValueChange = { newL ->
                        if (lockMode == LeftRightLockMode.LINKED) {
                            right = ChannelMix.linkedOffset(newL, left, right)
                        }
                        left = newL
                        onBlendChange(left, right, diff, lockMode)
                    },
                )

                Text(stringResource(R.string.player_mix_right_pct, (right * 100).roundToInt()))
                Slider(
                    value = right,
                    onValueChange = { newR ->
                        if (lockMode == LeftRightLockMode.LINKED) {
                            left = ChannelMix.linkedOffset(newR, right, left)
                        }
                        right = newR
                        onBlendChange(left, right, diff, lockMode)
                    },
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.player_mix_diff_pct, (diff * 100).roundToInt()))
            Slider(value = diff, onValueChange = { diff = it; onBlendChange(left, right, diff, lockMode) })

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
                                    HintTooltip(hint = "Edit marker label") {
                                        IconButton(
                                            onClick = {
                                                editing = m
                                                draftLabel = m.label
                                            },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    HintTooltip(hint = "Delete marker") {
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
