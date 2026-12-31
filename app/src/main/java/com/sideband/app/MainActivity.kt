package com.sideband.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sideband.app.audio.player.PlaybackService
import com.sideband.app.data.settings.SettingsRepository
import com.sideband.app.domain.util.YouTubeUrlParser
import com.sideband.app.ui.components.MiniPlayerPill
import com.sideband.app.ui.components.ProcessingBannerPill
import com.sideband.app.ui.components.UpdateBannerPill
import com.sideband.app.ui.components.UpdateBottomSheet
import com.sideband.app.ui.library.LibraryScreen
import com.sideband.app.ui.library.LibraryViewModel
import com.sideband.app.ui.player.PlayerScreen
import com.sideband.app.ui.player.PlayerViewModel
import com.sideband.app.ui.search.SearchScreen
import com.sideband.app.ui.search.SearchViewModel
import com.sideband.app.ui.settings.SettingsScreen
import com.sideband.app.ui.settings.SettingsViewModel
import com.sideband.app.ui.theme.SidebandTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

private object Routes {
    const val SEARCH = "search"
    const val PLAYER = "player"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private var pendingSharedUrl by mutableStateOf<String?>(null)

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureSharedIntent(intent)

        runCatching {
            startService(Intent(this, PlaybackService::class.java))
        }

        setContent {
            val settingsVm: SettingsViewModel = hiltViewModel()
            val settings by settingsVm.settings.collectAsStateWithLifecycle()

            SidebandTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
            ) {
                SidebandRoot(
                    sharedUrl = pendingSharedUrl,
                    onConsumeSharedUrl = { pendingSharedUrl = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureSharedIntent(intent)
    }

    private fun captureSharedIntent(intent: Intent?) {
        if (intent == null) return
        val rawText = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return

        val normalized = YouTubeUrlParser.normalize(rawText)
        if (normalized != null) {
            pendingSharedUrl = normalized
        }
    }
}

@Composable
private fun SidebandRoot(
    sharedUrl: String?,
    onConsumeSharedUrl: () -> Unit,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val searchVm: SearchViewModel = hiltViewModel()
    val playerVm: PlayerViewModel = hiltViewModel()
    val libraryVm: LibraryViewModel = hiltViewModel()
    val settingsVm: SettingsViewModel = hiltViewModel()

    val searchState by searchVm.state.collectAsStateWithLifecycle()
    val recentSearches by searchVm.recentSearches.collectAsStateWithLifecycle()
    val playerState by playerVm.playerState.collectAsStateWithLifecycle()
    val peaks by playerVm.peaks.collectAsStateWithLifecycle()
    val markers by playerVm.markers.collectAsStateWithLifecycle()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val exportState by playerVm.exportState.collectAsStateWithLifecycle()
    val processingJobs by playerVm.processingJobs.collectAsStateWithLifecycle()
    val pianoOpen by playerVm.pianoOpen.collectAsStateWithLifecycle()
    val pianoOctave by playerVm.pianoOctave.collectAsStateWithLifecycle()
    val pianoVolume by playerVm.pianoVolume.collectAsStateWithLifecycle()
    val libraryState by libraryVm.state.collectAsStateWithLifecycle()
    val cacheBytes by settingsVm.cacheBytes.collectAsStateWithLifecycle()
    val updateState by settingsVm.updateState.collectAsStateWithLifecycle()

    var showUpdateSheet by remember { mutableStateOf(false) }
    var canInstall by remember { mutableStateOf(settingsVm.canInstallPackages()) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        canInstall = settingsVm.canInstallPackages()
    }

    LaunchedEffect(Unit) {
        settingsVm.checkForUpdatesOnLaunch()
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* download works either way; notification simply stays hidden if denied */ }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val openAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            ensureNotificationPermission()
            searchVm.importLocalAudio(context, uri)
        }
    }

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) {
            onConsumeSharedUrl()
            navigateTab(Routes.SEARCH)
            searchVm.handleUrl(sharedUrl, previewImmediately = true)
        }
    }

    LaunchedEffect(searchState.pendingOpenPlayer) {
        if (searchState.pendingOpenPlayer) {
            searchVm.consumeOpenPlayerEvent()
            navigateTab(Routes.PLAYER)
        }
    }

    val invalidClipboardMsg = stringResource(R.string.search_clipboard_invalid)

    Scaffold(
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                    visible = playerState.track != null && currentRoute != Routes.PLAYER,
                    enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                    exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(),
                ) {
                    val activeTrack = playerState.track
                    if (activeTrack != null) {
                        MiniPlayerPill(
                            track = activeTrack,
                            isPlaying = playerState.isPlaying,
                            positionMs = playerState.positionMs,
                            durationMs = playerState.durationMs,
                            isProcessing = processingJobs.isNotEmpty(),
                            onTogglePlayPause = playerVm::togglePlayPause,
                            onOpenPlayer = { navigateTab(Routes.PLAYER) },
                        )
                    }
                }

                ShortNavigationBar {
                    ShortNavigationBarItem(
                        selected = currentRoute == Routes.SEARCH,
                        onClick = { navigateTab(Routes.SEARCH) },
                        icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_search)) },
                    )
                    ShortNavigationBarItem(
                        selected = currentRoute == Routes.PLAYER,
                        onClick = { navigateTab(Routes.PLAYER) },
                        icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_player)) },
                    )
                    ShortNavigationBarItem(
                        selected = currentRoute == Routes.LIBRARY,
                        onClick = { navigateTab(Routes.LIBRARY) },
                        icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_library)) },
                    )
                    ShortNavigationBarItem(
                        selected = currentRoute == Routes.SETTINGS,
                        onClick = { navigateTab(Routes.SETTINGS) },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        label = { Text(stringResource(R.string.nav_settings)) },
                    )
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            AnimatedVisibility(
                visible = processingJobs.isNotEmpty(),
                enter = expandVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                exit = shrinkVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                ProcessingBannerPill(jobs = processingJobs)
            }

            UpdateBannerPill(
                state = updateState,
                onOpenSheet = {
                    canInstall = settingsVm.canInstallPackages()
                    showUpdateSheet = true
                },
                onDismiss = settingsVm::dismissUpdateBanner,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            NavHost(
                navController = navController,
                startDestination = Routes.SEARCH,
                modifier = Modifier.weight(1f),
            ) {
                composable(Routes.SEARCH) {
                    SearchScreen(
                        state = searchState,
                        recentSearches = recentSearches,
                        onQueryChange = searchVm::onQueryChange,
                        onSubmitQuery = searchVm::submitQuery,
                        onClearSuggestions = searchVm::clearSuggestions,
                        onPasteLink = { url -> searchVm.handleUrl(url, previewImmediately = true) },
                        onInvalidPaste = { searchVm.showMessage(invalidClipboardMsg) },
                        onOpenLocalAudio = { openAudioLauncher.launch(arrayOf("audio/*")) },
                        onPreviewResult = searchVm::previewResult,
                        onDownloadResult = { result -> searchVm.openQualityPicker(result.url) },
                        onDeleteHistory = searchVm::deleteHistoryItem,
                        onClearHistory = searchVm::clearHistory,
                        onSelectStream = searchVm::selectStream,
                        onConfirmDownload = { info, stream ->
                            ensureNotificationPermission()
                            searchVm.startDownload(info, stream)
                        },
                        onDismissQualitySheet = searchVm::dismissQualitySheet,
                        onClearError = searchVm::clearError,
                    )
                }

                composable(Routes.PLAYER) {
                    PlayerScreen(
                        state = playerState,
                        peaks = peaks,
                        markers = markers,
                        settings = settings,
                        exportState = exportState,
                        pianoOpen = pianoOpen,
                        pianoOctave = pianoOctave,
                        pianoVolume = pianoVolume,
                        pianoSynth = playerVm.pianoSynth,
                        onTogglePlayPause = playerVm::togglePlayPause,
                        onSeek = playerVm::seekTo,
                        onNudge = playerVm::nudgeBy,
                        onCycleResumeRewind = playerVm::cycleResumeRewind,
                        onCycleWaveformMode = playerVm::cycleWaveformMode,
                        onSelectVersion = playerVm::setMonitorVersion,
                        onSelectChannelMode = playerVm::setChannelMode,
                        onSetCustomBlend = playerVm::setCustomBlend,
                        onSetSpeed = playerVm::setSpeed,
                        onSetTranspose = playerVm::setTranspose,
                        onResetSpeedAndPitch = playerVm::resetSpeedAndPitch,
                        onSetLoopA = playerVm::setLoopA,
                        onSetLoopB = playerVm::setLoopB,
                        onToggleLoop = playerVm::toggleLoopEnabled,
                        onClearLoop = playerVm::clearLoop,
                        onSetLoopGap = playerVm::setLoopGap,
                        onSetLoopTarget = playerVm::setLoopTargetRepeats,
                        onAddMarker = playerVm::addMarker,
                        onUpdateMarker = playerVm::updateMarker,
                        onDeleteMarker = playerVm::deleteMarker,
                        onTogglePiano = playerVm::togglePiano,
                        onPianoOctaveChange = playerVm::setPianoOctave,
                        onPianoVolumeChange = playerVm::setPianoVolume,
                        onTogglePianoLabels = playerVm::togglePianoLabels,
                        onDownloadPreview = {
                            searchVm.openQualityPickerForCurrentPreview()
                            navigateTab(Routes.SEARCH)
                        },
                        onCancelDownload = searchVm::cancelActiveDownload,
                        onOpenSettings = { navigateTab(Routes.SETTINGS) },
                        onFolderPicked = playerVm::setExportFolderUri,
                        onExport = playerVm::exportTrack,
                        onClearExportMessage = playerVm::clearExportMessage,
                        onClearError = playerVm.playerEngine::clearError,
                    )
                }

                composable(Routes.LIBRARY) {
                    LibraryScreen(
                        state = libraryState,
                        onFilterChange = libraryVm::setFilter,
                        onOpenTrack = { track ->
                            libraryVm.openTrack(track)
                            navigateTab(Routes.PLAYER)
                        },
                        onDeleteTrack = libraryVm::deleteTrack,
                        onDeleteExport = libraryVm::deleteExport,
                        onImportAudio = { openAudioLauncher.launch(arrayOf("audio/*")) },
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        cacheBytes = cacheBytes,
                        folderLabel = settingsVm.folderLabel(settings.exportTreeUri),
                        onSetExportFormat = settingsVm::setExportFormat,
                        onSetMp3Kbps = settingsVm::setMp3Kbps,
                        onSetM4aKbps = settingsVm::setM4aKbps,
                        onSetExportTreeUri = settingsVm::setExportTreeUri,
                        onSetLongPressStepMs = settingsVm::setLongPressStepMs,
                        onSetResumeRewindMs = settingsVm::setResumeRewindMs,
                        onSetPianoA4Hz = settingsVm::setPianoA4Hz,
                        onSetPianoLabels = settingsVm::setPianoLabels,
                        onSetLiveSuggestions = settingsVm::setLiveSuggestions,
                        onClearSearchHistory = settingsVm::clearSearchHistory,
                        onSetThemeMode = settingsVm::setThemeMode,
                        onSetDynamicColor = settingsVm::setDynamicColor,
                        onSetAutoCheckUpdates = settingsVm::setAutoCheckUpdates,
                        updateState = updateState,
                        onCheckForUpdates = settingsVm::checkForUpdates,
                        onOpenUpdateSheet = {
                            canInstall = settingsVm.canInstallPackages()
                            showUpdateSheet = true
                        },
                        onClearCache = settingsVm::clearCache,
                    )
                }
            }
        }
    }

    if (showUpdateSheet) {
        UpdateBottomSheet(
            state = updateState,
            canInstallPackages = canInstall,
            onDownload = settingsVm::downloadUpdate,
            onCancelDownload = settingsVm::cancelUpdateDownload,
            onRequestInstallPermission = {
                runCatching { unknownSourcesLauncher.launch(settingsVm.unknownSourcesIntent()) }
            },
            onInstall = { apkFile ->
                if (settingsVm.canInstallPackages()) {
                    runCatching { context.startActivity(settingsVm.installIntent(apkFile)) }
                } else {
                    canInstall = false
                }
            },
            onDismiss = { showUpdateSheet = false },
        )
    }
}
