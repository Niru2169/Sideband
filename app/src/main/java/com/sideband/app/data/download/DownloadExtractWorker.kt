package com.sideband.app.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.sideband.app.R
import com.sideband.app.audio.wav.WavFile
import com.sideband.app.data.db.TrackDao
import com.sideband.app.data.db.TrackEntity
import com.sideband.app.data.source.NewPipeDownloader
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

@HiltWorker
class DownloadExtractWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val okHttpClient: OkHttpClient,
    private val trackDao: TrackDao,
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_VIDEO_ID = "video_id"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_DURATION_MS = "duration_ms"
        const val KEY_THUMBNAIL_URL = "thumbnail_url"
        const val KEY_SOURCE_URL = "source_url"
        const val KEY_STREAM_URL = "stream_url"
        const val KEY_LOCAL_URI = "local_uri"
        const val KEY_EXTENSION = "extension"
        const val KEY_CODEC = "codec"
        const val KEY_BITRATE_KBPS = "bitrate_kbps"
        const val KEY_ESTIMATED_BYTES = "estimated_bytes"

        const val KEY_PROGRESS = "progress"
        const val KEY_STAGE = "stage"
        const val KEY_ERROR = "error"

        const val STAGE_DOWNLOADING = "downloading"
        const val STAGE_COPYING = "copying"
        const val STAGE_DECODING = "decoding"
        const val STAGE_ANALYZING = "analyzing"

        private const val TAG = "Sideband"
        private const val CHANNEL_ID = "sideband_downloads"
        private const val NOTIF_ID = 4201
        private const val CHUNK_BYTES = 10L * 1024L * 1024L // 10 MB ranged chunks avoid YouTube throttling
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val videoId = inputData.getString(KEY_VIDEO_ID) ?: return@withContext failure("Missing track ID")
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val artist = inputData.getString(KEY_ARTIST).orEmpty()
        val durationMs = inputData.getLong(KEY_DURATION_MS, 0L)
        val thumbnailUrl = inputData.getString(KEY_THUMBNAIL_URL)
        val sourceUrl = inputData.getString(KEY_SOURCE_URL).orEmpty()
        val streamUrl = inputData.getString(KEY_STREAM_URL)
        val localUri = inputData.getString(KEY_LOCAL_URI)
        if (streamUrl.isNullOrBlank() && localUri.isNullOrBlank()) {
            return@withContext failure("Missing audio source.")
        }

        val ext = inputData.getString(KEY_EXTENSION)?.ifBlank { "audio" } ?: "audio"
        val codec = inputData.getString(KEY_CODEC).orEmpty()
        val bitrateKbps = inputData.getInt(KEY_BITRATE_KBPS, 0)
        val estimatedBytes = inputData.getLong(KEY_ESTIMATED_BYTES, 0L)

        ensureNotificationChannel()
        setForeground(createForegroundInfo(title, 0, if (localUri != null) "Importing…" else null))

        val trackDir = File(applicationContext.filesDir, "tracks/$videoId")
        val sourceFile = File(trackDir, "source.$ext")
        val wavFile = File(trackDir, "original.wav")
        val peaksFile = File(trackDir, "peaks.bin")

        try {
            trackDir.mkdirs()

            // Free-space guard before downloading & decoding to uncompressed stereo PCM (assume 48 kHz worst case)
            val estWavBytes = if (durationMs > 0) {
                ((durationMs / 1000.0) * 48_000 * 2 * 2 * 1.2).toLong()
            } else {
                80L * 1024L * 1024L
            }
            val freeBytes = StatFs(applicationContext.filesDir.absolutePath).availableBytes
            if (freeBytes < estWavBytes + estimatedBytes) {
                return@withContext failure(applicationContext.getString(R.string.error_low_storage))
            }

            // Step 1: Copy local SAF document OR download remote YouTube stream
            if (!localUri.isNullOrBlank()) {
                setProgress(progressData(title, -1, STAGE_COPYING))
                setForeground(createForegroundInfo(title, -1, "Importing…"))
                copyLocalUri(Uri.parse(localUri), sourceFile)
            } else {
                setProgress(progressData(title, 0, STAGE_DOWNLOADING))
                downloadRobust(streamUrl!!, sourceFile, estimatedBytes) { pct ->
                    setProgressAsync(progressData(title, pct, STAGE_DOWNLOADING))
                    setForegroundAsync(createForegroundInfo(title, pct))
                }
            }

            if (isStopped) {
                sourceFile.delete()
                return@withContext Result.failure()
            }

            // Step 2: Decode to uncompressed 16-bit PCM WAV preserving sample rate & channels
            setProgress(progressData(title, 100, STAGE_DECODING))
            setForeground(createForegroundInfo(title, -1, applicationContext.getString(R.string.quality_decoding)))

            runCatching { FFprobeKit.getMediaInformation(sourceFile.absolutePath) }

            if (wavFile.exists()) wavFile.delete()
            val decodeArgs = arrayOf(
                "-y",
                "-i", sourceFile.absolutePath,
                "-vn",
                "-c:a", "pcm_s16le",
                wavFile.absolutePath,
            )
            val session = FFmpegKit.executeWithArguments(decodeArgs)
            if (!ReturnCode.isSuccess(session.returnCode) || !wavFile.exists() || wavFile.length() <= 44L) {
                Log.e(TAG, "FFmpeg decode failed (rc=${session.returnCode}): ${session.output?.takeLast(600)}")
                sourceFile.delete()
                wavFile.delete()
                return@withContext failure("Could not decode audio stream ($ext).")
            }

            // Step 3: Build waveform peaks & compute L-R RMS for mono detection
            setProgress(progressData(title, 100, STAGE_ANALYZING))
            setForeground(createForegroundInfo(title, -1, applicationContext.getString(R.string.quality_analyzing)))

            val analysis = WavFile.analyzeAndWritePeaks(wavFile, peaksFile)

            // Clean up compressed source file after successful decode
            sourceFile.delete()

            val entity = TrackEntity(
                videoId = videoId,
                title = title,
                artist = artist,
                durationMs = if (analysis.header.durationMs > 0) analysis.header.durationMs else durationMs,
                thumbnailUrl = thumbnailUrl,
                sourceUrl = sourceUrl,
                codec = codec,
                bitrateKbps = bitrateKbps,
                wavPath = wavFile.absolutePath,
                peaksPath = peaksFile.absolutePath,
                sampleRate = analysis.header.sampleRate,
                channels = analysis.header.channels,
                diffRmsDbfs = if (analysis.diffRmsDbfs.isFinite()) analysis.diffRmsDbfs else -120.0,
                isNearMono = analysis.isNearMono,
                sizeBytes = wavFile.length() + peaksFile.length(),
                createdAt = System.currentTimeMillis(),
            )
            trackDao.upsert(entity)

            Result.success(
                Data.Builder()
                    .putString(KEY_VIDEO_ID, videoId)
                    .build(),
            )
        } catch (ce: CancellationException) {
            sourceFile.delete()
            wavFile.delete()
            peaksFile.delete()
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Download/extract failed for $videoId ($ext): ${e.message}", e)
            sourceFile.delete()
            wavFile.delete()
            peaksFile.delete()
            val msg = if (e.message?.contains("403") == true) {
                applicationContext.getString(R.string.error_blocked)
            } else {
                e.localizedMessage ?: applicationContext.getString(R.string.error_generic)
            }
            failure(msg)
        }
    }

    private fun copyLocalUri(uri: Uri, dest: File) {
        if (dest.exists()) dest.delete()
        val input = applicationContext.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open selected audio file.")
        input.use { src ->
            FileOutputStream(dest).use { out ->
                src.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        if (dest.length() == 0L) {
            throw IllegalStateException("Selected audio file appears to be empty.")
        }
    }

    /**
     * Downloads using HTTP `Range` chunks first; if the first chunk is rejected with 403/416,
     * retries with YouTube's `&range=start-end` query parameter, and finally a plain GET.
     */
    private fun downloadRobust(
        url: String,
        dest: File,
        estimatedTotal: Long,
        onProgress: (Int) -> Unit,
    ) {
        try {
            downloadRanged(url, dest, estimatedTotal, useQueryRange = false, onProgress = onProgress)
            return
        } catch (e: HttpStatusException) {
            Log.e(TAG, "Header-range download failed (HTTP ${e.code}) for $url; trying query range")
            if (e.code != 403 && e.code != 416) throw e
        }

        try {
            downloadRanged(url, dest, estimatedTotal, useQueryRange = true, onProgress = onProgress)
            return
        } catch (e: HttpStatusException) {
            Log.e(TAG, "Query-range download failed (HTTP ${e.code}) for $url; trying plain GET")
            if (e.code != 403 && e.code != 416) throw e
        }

        downloadPlainGet(url, dest, estimatedTotal, onProgress)
    }

    private class HttpStatusException(val code: Int) : IllegalStateException("HTTP $code")

    private fun downloadRanged(
        url: String,
        dest: File,
        estimatedTotal: Long,
        useQueryRange: Boolean,
        onProgress: (Int) -> Unit,
    ) {
        if (dest.exists()) dest.delete()
        var downloaded = 0L
        var total = estimatedTotal
        var lastReported = -1
        val buffer = ByteArray(64 * 1024)

        FileOutputStream(dest).use { out ->
            while (!isStopped) {
                val end = downloaded + CHUNK_BYTES - 1L
                val reqUrl = if (useQueryRange) {
                    val sep = if (url.contains('?')) '&' else '?'
                    "${url}${sep}range=$downloaded-$end"
                } else {
                    url
                }
                val reqBuilder = Request.Builder()
                    .url(reqUrl)
                    .header("User-Agent", NewPipeDownloader.USER_AGENT)
                if (!useQueryRange) {
                    reqBuilder.header("Range", "bytes=$downloaded-$end")
                }

                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        if (resp.code == 416 && downloaded > 0L) return
                        throw HttpStatusException(resp.code)
                    }

                    val contentRange = resp.header("Content-Range")
                    if (contentRange != null && contentRange.contains('/')) {
                        contentRange.substringAfter('/').toLongOrNull()?.let { total = it }
                    } else if (resp.code == 200 && !useQueryRange) {
                        val len = resp.body?.contentLength() ?: -1L
                        if (len > 0) total = len
                    }

                    val body = resp.body ?: throw IllegalStateException("Empty response body")
                    var chunkRead = 0L
                    body.byteStream().use { input ->
                        while (!isStopped) {
                            val n = input.read(buffer)
                            if (n == -1) break
                            out.write(buffer, 0, n)
                            downloaded += n
                            chunkRead += n
                            if (total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }

                    if ((!useQueryRange && resp.code == 200) ||
                        (total > 0 && downloaded >= total) ||
                        (useQueryRange && chunkRead < CHUNK_BYTES) ||
                        chunkRead == 0L
                    ) {
                        return
                    }
                }
            }
        }
    }

    private fun downloadPlainGet(
        url: String,
        dest: File,
        estimatedTotal: Long,
        onProgress: (Int) -> Unit,
    ) {
        if (dest.exists()) dest.delete()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", NewPipeDownloader.USER_AGENT)
            .build()
        val buffer = ByteArray(64 * 1024)
        var downloaded = 0L
        var lastReported = -1

        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw HttpStatusException(resp.code)
            val body = resp.body ?: throw IllegalStateException("Empty response body")
            val total = body.contentLength().takeIf { it > 0 } ?: estimatedTotal
            FileOutputStream(dest).use { out ->
                body.byteStream().use { input ->
                    while (!isStopped) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        out.write(buffer, 0, n)
                        downloaded += n
                        if (total > 0) {
                            val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                            if (pct != lastReported) {
                                lastReported = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun progressData(title: String, progress: Int, stage: String): Data =
        Data.Builder()
            .putString(KEY_TITLE, title)
            .putInt(KEY_PROGRESS, progress)
            .putString(KEY_STAGE, stage)
            .build()

    private fun failure(message: String): Result =
        Result.failure(Data.Builder().putString(KEY_ERROR, message).build())

    private fun ensureNotificationChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            applicationContext.getString(R.string.quality_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        nm.createNotificationChannel(channel)
    }

    private fun createForegroundInfo(title: String, progress: Int, statusText: String? = null): ForegroundInfo {
        val text = statusText ?: if (progress >= 0) {
            applicationContext.getString(R.string.quality_downloading, progress)
        } else {
            applicationContext.getString(R.string.quality_decoding)
        }
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(applicationContext.getString(R.string.quality_notification_title, title.ifBlank { "track" }))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                if (progress >= 0) setProgress(100, progress, false) else setProgress(0, 0, true)
            }
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIF_ID, notif)
        }
    }
}
