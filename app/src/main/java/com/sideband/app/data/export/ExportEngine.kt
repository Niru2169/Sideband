package com.sideband.app.data.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.sideband.app.audio.dsp.ChannelMixParams
import com.sideband.app.audio.dsp.ChannelMode
import com.sideband.app.audio.dsp.MonitorVersion
import com.sideband.app.audio.offline.OfflineRenderer
import com.sideband.app.audio.wav.WavFile
import com.sideband.app.data.db.ExportDao
import com.sideband.app.data.db.ExportEntity
import com.sideband.app.data.db.TrackDao
import com.sideband.app.data.db.TrackEntity
import com.sideband.app.data.settings.SettingsRepository
import com.sideband.app.data.status.ProcessingStatus
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ExportVersion
import com.sideband.app.domain.util.FileNames
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

data class ExportUiState(
    val isExporting: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

/**
 * Exports pure Original, pure Phase-Cancelled (`0.5 * (L - R)` mono), Both, or "As heard"
 * (baking current channel mix, speed, and transpose settings) into the user-selected SAF folder
 * with a `.nomedia` file. Runs on an app-level scope so closing the bottom sheet never cancels it.
 */
@Singleton
class ExportEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exportDao: ExportDao,
    private val trackDao: TrackDao,
    private val settingsRepository: SettingsRepository,
    private val processingStatus: ProcessingStatus,
) {
    companion object {
        private const val TAG = "Sideband"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _exportState = MutableStateFlow(ExportUiState())
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    fun clearStatus() {
        _exportState.value = ExportUiState()
    }

    fun startExport(
        trackId: String,
        version: ExportVersion,
        format: ExportFormat,
        baseName: String,
        mp3Kbps: Int,
        m4aKbps: Int,
        mixParams: ChannelMixParams,
        speed: Float,
        semitones: Int,
        cents: Int,
    ) {
        if (_exportState.value.isExporting) return
        _exportState.value = ExportUiState(isExporting = true)

        scope.launch {
            val jobId = "export_${System.currentTimeMillis()}"
            val cleanBase = FileNames.sanitize(baseName)
            processingStatus.register(jobId, "Exporting · $cleanBase")
            try {
                val settings = settingsRepository.settings.first()
                val treeUriString = settings.exportTreeUri
                if (treeUriString.isNullOrBlank()) {
                    _exportState.value = ExportUiState(error = "Please choose an export folder first.")
                    return@launch
                }

                val track = trackDao.getById(trackId)
                if (track == null) {
                    _exportState.value = ExportUiState(error = "Download this track before exporting.")
                    return@launch
                }

                val savedNames = exportInternal(
                    track = track,
                    treeUriString = treeUriString,
                    version = version,
                    format = format,
                    baseName = cleanBase,
                    mp3Kbps = mp3Kbps,
                    m4aKbps = m4aKbps,
                    mixParams = mixParams,
                    speed = speed,
                    semitones = semitones,
                    cents = cents,
                )
                val summary = if (savedNames.size == 1) {
                    "Saved ${savedNames.first()}"
                } else {
                    "Saved ${savedNames.size} files to your Sideband folder"
                }
                _exportState.value = ExportUiState(message = summary)
            } catch (se: SecurityException) {
                Log.e(TAG, "SAF permission lost during export", se)
                runCatching { settingsRepository.setExportTreeUri(null) }
                _exportState.value = ExportUiState(error = "Please choose the export folder again.")
            } catch (e: Exception) {
                Log.e(TAG, "Export failed: ${e.message}", e)
                _exportState.value = ExportUiState(error = e.localizedMessage ?: "Export failed.")
            } finally {
                processingStatus.unregister(jobId)
            }
        }
    }

    private suspend fun exportInternal(
        track: TrackEntity,
        treeUriString: String,
        version: ExportVersion,
        format: ExportFormat,
        baseName: String,
        mp3Kbps: Int,
        m4aKbps: Int,
        mixParams: ChannelMixParams,
        speed: Float,
        semitones: Int,
        cents: Int,
    ): List<String> = withContext(Dispatchers.IO) {
        val treeUri = Uri.parse(treeUriString)
        ensureNoMediaFile(treeUri)

        val sourceWav = File(track.wavPath)
        require(sourceWav.exists()) { "Source audio file is missing. Please re-download this track." }

        val workDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val savedNames = mutableListOf<String>()
        val safMime = safMimeFor(format)

        if (version == ExportVersion.ORIGINAL || version == ExportVersion.BOTH) {
            val outName = FileNames.originalFileName(baseName, format.extension)
            val tempOut = File(workDir, "orig_${System.currentTimeMillis()}.${format.extension}")
            try {
                encodeFromWav(sourceWav, tempOut, format, mp3Kbps, m4aKbps)
                val saved = writeToSafTree(treeUri, outName, safMime, tempOut)
                exportDao.insert(
                    ExportEntity(
                        trackId = track.videoId,
                        uri = saved.toString(),
                        displayName = outName,
                        version = "ORIGINAL",
                        format = format.name,
                        sizeBytes = tempOut.length(),
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                savedNames.add(outName)
            } finally {
                tempOut.delete()
            }
        }

        if (version == ExportVersion.LR_MONO || version == ExportVersion.BOTH) {
            val outName = FileNames.lrMonoFileName(baseName, format.extension)
            val lrWav = File(workDir, "lr_mono_${System.currentTimeMillis()}.wav")
            val tempOut = File(workDir, "lr_out_${System.currentTimeMillis()}.${format.extension}")
            try {
                WavFile.writePhaseCancelledMonoWav(sourceWav, lrWav)
                val fileToCopy = if (format == ExportFormat.WAV) {
                    lrWav
                } else {
                    encodeFromWav(lrWav, tempOut, format, mp3Kbps, m4aKbps)
                    tempOut
                }
                val saved = writeToSafTree(treeUri, outName, safMime, fileToCopy)
                exportDao.insert(
                    ExportEntity(
                        trackId = track.videoId,
                        uri = saved.toString(),
                        displayName = outName,
                        version = "LR_MONO",
                        format = format.name,
                        sizeBytes = fileToCopy.length(),
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                savedNames.add(outName)
            } finally {
                lrWav.delete()
                tempOut.delete()
            }
        }

        if (version == ExportVersion.AS_HEARD) {
            val mixTag = when {
                mixParams.version == MonitorVersion.PHASE_CANCELLED -> "L-R"
                mixParams.version == MonitorVersion.CUSTOM && mixParams.mode == ChannelMode.LEFT_ONLY -> "L"
                mixParams.version == MonitorVersion.CUSTOM && mixParams.mode == ChannelMode.RIGHT_ONLY -> "R"
                mixParams.version == MonitorVersion.CUSTOM && mixParams.mode == ChannelMode.MONO_SUM -> "Mono"
                mixParams.version == MonitorVersion.CUSTOM && mixParams.mode == ChannelMode.CUSTOM -> "Mix"
                else -> null
            }
            val descriptor = FileNames.asHeardDescriptor(speed, semitones, cents, mixTag)
            val outName = FileNames.asHeardFileName(baseName, format.extension, descriptor)
            val renderedWav = File(workDir, "as_heard_${System.currentTimeMillis()}.wav")
            val tempOut = File(workDir, "as_heard_out_${System.currentTimeMillis()}.${format.extension}")
            try {
                val pitchRatio = 2.0.pow((semitones / 12.0) + (cents / 1200.0)).toFloat()
                OfflineRenderer.render(
                    sourceWav = sourceWav,
                    destWav = renderedWav,
                    mix = mixParams,
                    speed = speed,
                    pitchRatio = pitchRatio,
                )
                val fileToCopy = if (format == ExportFormat.WAV) {
                    renderedWav
                } else {
                    encodeFromWav(renderedWav, tempOut, format, mp3Kbps, m4aKbps)
                    tempOut
                }
                val saved = writeToSafTree(treeUri, outName, safMime, fileToCopy)
                exportDao.insert(
                    ExportEntity(
                        trackId = track.videoId,
                        uri = saved.toString(),
                        displayName = outName,
                        version = "AS_HEARD",
                        format = format.name,
                        sizeBytes = fileToCopy.length(),
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                savedNames.add(outName)
            } finally {
                renderedWav.delete()
                tempOut.delete()
            }
        }

        savedNames
    }

    private fun safMimeFor(format: ExportFormat): String = when (format) {
        ExportFormat.WAV -> "audio/x-wav"
        ExportFormat.MP3 -> "audio/mpeg"
        ExportFormat.M4A -> "audio/mp4"
    }

    private fun encodeFromWav(
        inputWav: File,
        outputFile: File,
        format: ExportFormat,
        mp3Kbps: Int,
        m4aKbps: Int,
    ) {
        val args = when (format) {
            ExportFormat.WAV -> arrayOf(
                "-y", "-i", inputWav.absolutePath, "-c:a", "pcm_s16le", outputFile.absolutePath,
            )
            ExportFormat.MP3 -> arrayOf(
                "-y", "-i", inputWav.absolutePath, "-c:a", "libmp3lame", "-b:a", "${mp3Kbps}k", outputFile.absolutePath,
            )
            ExportFormat.M4A -> arrayOf(
                "-y", "-i", inputWav.absolutePath, "-c:a", "aac", "-b:a", "${m4aKbps}k", outputFile.absolutePath,
            )
        }
        val session = FFmpegKit.executeWithArguments(args)
        if (!ReturnCode.isSuccess(session.returnCode) || !outputFile.exists() || outputFile.length() == 0L) {
            Log.e(TAG, "FFmpeg export failed (${format.label}): ${session.output?.takeLast(600)}")
            throw IllegalStateException("Export encoding failed (${format.label}).")
        }
    }

    private fun writeToSafTree(treeUri: Uri, fileName: String, mimeType: String, source: File): Uri {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            mimeType,
            fileName,
        ) ?: throw SecurityException("Could not create export file in selected folder.")

        // Ensure the provider didn't alter or double-append the file extension
        val actualName = queryDisplayName(createdUri)
        val finalUri = if (actualName != null && actualName != fileName) {
            runCatching {
                DocumentsContract.renameDocument(context.contentResolver, createdUri, fileName) ?: createdUri
            }.getOrDefault(createdUri)
        } else {
            createdUri
        }

        context.contentResolver.openOutputStream(finalUri, "w")?.use { out ->
            FileInputStream(source).use { input ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        } ?: throw IllegalStateException("Could not open export file for writing.")

        return finalUri
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /**
     * Best-effort placement of an empty `.nomedia` file inside the SAF export folder so
     * Android's MediaStore scanner ignores exported tracks.
     */
    fun ensureNoMediaFile(treeUri: Uri) {
        runCatching {
            val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return
            if (tree.findFile(".nomedia") != null) return
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                "application/octet-stream",
                ".nomedia",
            ) ?: return
            val actualName = queryDisplayName(created)
            if (actualName != null && actualName != ".nomedia") {
                runCatching {
                    DocumentsContract.renameDocument(context.contentResolver, created, ".nomedia")
                }
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to create .nomedia in export folder: ${e.message}")
        }
    }

    fun deleteSafDocument(uriString: String): Boolean = runCatching {
        DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(uriString))
    }.getOrDefault(false)

    fun folderDisplayLabel(treeUriString: String?): String? {
        if (treeUriString.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(treeUriString)
            val docId = DocumentsContract.getTreeDocumentId(uri)
            docId.substringAfter(':', docId)
        }.getOrNull()
    }
}
