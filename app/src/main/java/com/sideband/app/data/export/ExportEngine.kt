package com.sideband.app.data.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.sideband.app.audio.wav.WavFile
import com.sideband.app.data.db.ExportDao
import com.sideband.app.data.db.ExportEntity
import com.sideband.app.data.db.TrackEntity
import com.sideband.app.domain.model.ExportFormat
import com.sideband.app.domain.model.ExportVersion
import com.sideband.app.domain.util.FileNames
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ExportResult(
    val exportedFiles: List<ExportEntity>,
)

/**
 * Exports pure, unmodified Original and/or Phase-Cancelled (`0.5 * (L - R)` mono) audio files
 * into the user-selected Storage Access Framework directory (never MediaStore / public Music/),
 * placing a `.nomedia` file inside the folder so music players stay uncluttered.
 */
@Singleton
class ExportEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exportDao: ExportDao,
) {
    suspend fun export(
        track: TrackEntity,
        treeUriString: String,
        version: ExportVersion,
        format: ExportFormat,
        baseName: String,
        mp3Kbps: Int,
        m4aKbps: Int,
    ): ExportResult = withContext(Dispatchers.IO) {
        val treeUri = Uri.parse(treeUriString)
        ensureNoMediaFile(treeUri)

        val sourceWav = File(track.wavPath)
        require(sourceWav.exists()) { "Source audio file is missing. Please re-download this track." }

        val workDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val results = mutableListOf<ExportEntity>()
        val cleanBase = FileNames.sanitize(baseName)

        try {
            if (version == ExportVersion.ORIGINAL || version == ExportVersion.BOTH) {
                val outName = FileNames.originalFileName(cleanBase, format.extension)
                val tempOut = File(workDir, "orig_${System.currentTimeMillis()}.${format.extension}")
                try {
                    encodeFromWav(sourceWav, tempOut, format, mp3Kbps, m4aKbps)
                    val saved = writeToSafTree(treeUri, outName, format.mimeType, tempOut)
                    val entity = ExportEntity(
                        trackId = track.videoId,
                        uri = saved.toString(),
                        displayName = outName,
                        version = "ORIGINAL",
                        format = format.name,
                        sizeBytes = tempOut.length(),
                        createdAt = System.currentTimeMillis(),
                    )
                    val id = exportDao.insert(entity)
                    results.add(entity.copy(id = id))
                } finally {
                    tempOut.delete()
                }
            }

            if (version == ExportVersion.LR_MONO || version == ExportVersion.BOTH) {
                val outName = FileNames.lrMonoFileName(cleanBase, format.extension)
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
                    val saved = writeToSafTree(treeUri, outName, format.mimeType, fileToCopy)
                    val entity = ExportEntity(
                        trackId = track.videoId,
                        uri = saved.toString(),
                        displayName = outName,
                        version = "LR_MONO",
                        format = format.name,
                        sizeBytes = fileToCopy.length(),
                        createdAt = System.currentTimeMillis(),
                    )
                    val id = exportDao.insert(entity)
                    results.add(entity.copy(id = id))
                } finally {
                    lrWav.delete()
                    tempOut.delete()
                }
            }

            ExportResult(results)
        } catch (e: Exception) {
            throw e
        }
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
        ) ?: throw IllegalStateException("Could not create export file in selected folder.")

        context.contentResolver.openOutputStream(createdUri, "w")?.use { out ->
            FileInputStream(source).use { input ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        } ?: throw IllegalStateException("Could not open export file for writing.")

        return createdUri
    }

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
            // Some DocumentsProviders append an extension or rename dotfiles; attempt rename back.
            val doc = DocumentFile.fromSingleUri(context, created)
            if (doc != null && doc.name != ".nomedia") {
                runCatching {
                    DocumentsContract.renameDocument(context.contentResolver, created, ".nomedia")
                }
            }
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
