package com.sideband.app.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.StatFs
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
        const val KEY_EXTENSION = "extension"
        const val KEY_CODEC = "codec"
        const val KEY_BITRATE_KBPS = "bitrate_kbps"
        const val KEY_ESTIMATED_BYTES = "estimated_bytes"

        const val KEY_PROGRESS = "progress"
        const val KEY_STAGE = "stage"
        const val KEY_ERROR = "error"

        const val STAGE_DOWNLOADING = "downloading"
        const val STAGE_DECODING = "decoding"
        const val STAGE_ANALYZING = "analyzing"

        private const val CHANNEL_ID = "sideband_downloads"
        private const val NOTIF_ID = 4201
        private const val CHUNK_BYTES = 10L * 1024L * 1024L // 10 MB ranged chunks avoid YouTube throttling
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val videoId = inputData.getString(KEY_VIDEO_ID) ?: return@withContext failure("Missing video ID")
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val artist = inputData.getString(KEY_ARTIST).orEmpty()
        val durationMs = inputData.getLong(KEY_DURATION_MS, 0L)
        val thumbnailUrl = inputData.getString(KEY_THUMBNAIL_URL)
        val sourceUrl = inputData.getString(KEY_SOURCE_URL).orEmpty()
        val streamUrl = inputData.getString(KEY_STREAM_URL) ?: return@withContext failure("Missing stream URL")
        val ext = inputData.getString(KEY_EXTENSION)?.ifBlank { "m4a" } ?: "m4a"
        val codec = inputData.getString(KEY_CODEC).orEmpty()
        val bitrateKbps = inputData.getInt(KEY_BITRATE_KBPS, 0)
        val estimatedBytes = inputData.getLong(KEY_ESTIMATED_BYTES, 0L)

        ensureNotificationChannel()
        setForeground(createForegroundInfo(title, 0))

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

            // Step 1: Ranged download
            downloadRanged(streamUrl, sourceFile, estimatedBytes) { pct ->
                setProgressAsync(
                    Data.Builder()
                        .putInt(KEY_PROGRESS, pct)
                        .putString(KEY_STAGE, STAGE_DOWNLOADING)
                        .build(),
                )
                setForegroundAsync(createForegroundInfo(title, pct))
            }

            if (isStopped) {
                sourceFile.delete()
                return@withContext Result.failure()
            }

            // Step 2: Probe metadata (optional sanity check) & decode to uncompressed 16-bit PCM WAV
            // keeping the original sample rate and channel count (no -ar or -ac flags).
            setProgress(
                Data.Builder()
                    .putInt(KEY_PROGRESS, 100)
                    .putString(KEY_STAGE, STAGE_DECODING)
                    .build(),
            )
            setForeground(createForegroundInfo(title, -1, applicationContext.getString(R.string.quality_decoding)))

            // Probe for logging/validation; FFmpeg decodes natively preserving sample rate & channels.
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
                sourceFile.delete()
                wavFile.delete()
                return@withContext failure("Could not decode audio stream.")
            }

            // Step 3: Streaming pass to build waveform peaks & compute L-R RMS for mono detection
            setProgress(
                Data.Builder()
                    .putInt(KEY_PROGRESS, 100)
                    .putString(KEY_STAGE, STAGE_ANALYZING)
                    .build(),
            )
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

    private fun downloadRanged(
        url: String,
        dest: File,
        estimatedTotal: Long,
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
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", NewPipeDownloader.USER_AGENT)
                    .header("Range", "bytes=$downloaded-$end")
                    .build()

                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        if (resp.code == 416 && downloaded > 0L) {
                            return
                        }
                        throw IllegalStateException("HTTP ${resp.code}")
                    }

                    val contentRange = resp.header("Content-Range")
                    if (contentRange != null && contentRange.contains('/')) {
                        contentRange.substringAfter('/').toLongOrNull()?.let { total = it }
                    } else if (resp.code == 200) {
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

                    // If server returned 200 (full file) or fewer bytes than requested, we are done.
                    if (resp.code == 200 || (total > 0 && downloaded >= total) || chunkRead == 0L) {
                        return
                    }
                }
            }
        }
    }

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
