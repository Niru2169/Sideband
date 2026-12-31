package com.sideband.app.data.source

import com.sideband.app.domain.model.AudioStreamOption
import com.sideband.app.domain.model.SearchResult
import com.sideband.app.domain.model.SourceError
import com.sideband.app.domain.model.TrackInfo
import com.sideband.app.domain.repository.AudioSourceRepository
import com.sideband.app.domain.util.TimeFormat
import com.sideband.app.domain.util.YouTubeUrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default [AudioSourceRepository] powered by NewPipeExtractor.
 *
 * Compatible with dropping in `dev.ffmpegkit-maintained:yt-dlp-android` or
 * `yausername/youtubedl-android` behind the same interface if YouTube 403/SABR
 * enforcement blocks direct extraction.
 */
@Singleton
class NewPipeAudioSourceRepository @Inject constructor(
    private val okHttpClient: OkHttpClient,
) : AudioSourceRepository {

    private val initialized = AtomicBoolean(false)

    private fun ensureInitialized() {
        if (initialized.compareAndSet(false, true)) {
            NewPipe.init(NewPipeDownloader(okHttpClient), Localization("en", "US"))
        }
    }

    override suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        ensureInitialized()
        try {
            val extractor = ServiceList.YouTube.getSearchExtractor(clean)
            extractor.fetchPage()
            extractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { item ->
                    val id = YouTubeUrlParser.extractVideoId(item.url) ?: return@mapNotNull null
                    val thumb = item.thumbnails.maxByOrNull { it.width }?.url
                    SearchResult(
                        videoId = id,
                        title = item.name.orEmpty(),
                        artist = item.uploaderName.orEmpty(),
                        durationMs = (item.duration.coerceAtLeast(0L)) * 1000L,
                        thumbnailUrl = thumb,
                        url = YouTubeUrlParser.normalize(item.url) ?: item.url,
                    )
                }
        } catch (e: Exception) {
            throw mapError(e)
        }
    }

    override suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        ensureInitialized()
        runCatching {
            ServiceList.YouTube.suggestionExtractor.suggestionList(clean)
        }.getOrDefault(emptyList())
    }

    override suspend fun getTrackInfo(url: String): TrackInfo = withContext(Dispatchers.IO) {
        val normalized = YouTubeUrlParser.normalize(url) ?: throw SourceError.InvalidUrl()
        val videoId = YouTubeUrlParser.extractVideoId(normalized) ?: throw SourceError.InvalidUrl()
        ensureInitialized()
        try {
            val info = StreamInfo.getInfo(ServiceList.YouTube, normalized)
            val durationMs = info.duration.coerceAtLeast(0L) * 1000L
            val allStreams = info.audioStreams
                .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotBlank() }
                .sortedBy { it.averageBitrate }
                .map { stream -> stream.toOption(durationMs) }

            // Drop redundant WebM/Opus options whenever an M4A option already matches or exceeds quality
            val m4aBitrates = allStreams
                .filter { !it.isWebm }
                .map { it.bitrateKbps }
            val streams = allStreams.filterNot { opt ->
                opt.isWebm && m4aBitrates.any { m4aKbps -> m4aKbps >= opt.bitrateKbps - 16 }
            }

            val thumb = info.thumbnails.maxByOrNull { it.width }?.url
            TrackInfo(
                videoId = videoId,
                title = info.name.orEmpty(),
                artist = info.uploaderName.orEmpty(),
                durationMs = durationMs,
                thumbnailUrl = thumb,
                sourceUrl = normalized,
                audioStreams = streams,
            )
        } catch (e: Exception) {
            throw mapError(e)
        }
    }

    private fun AudioStream.toOption(durationMs: Long): AudioStreamOption {
        val fmt = format
        val mime = fmt?.mimeType ?: "audio/mp4"
        val ext = fmt?.suffix ?: if (mime.contains("webm", ignoreCase = true)) "webm" else "m4a"
        val codecLabel = when {
            mime.contains("webm", ignoreCase = true) || codec?.contains("opus", true) == true -> "WebM (Opus)"
            mime.contains("mp4", ignoreCase = true) || mime.contains("m4a", true) -> "M4A (AAC)"
            else -> fmt?.name?.uppercase() ?: ext.uppercase()
        }
        val kbps = when {
            averageBitrate > 0 -> averageBitrate
            bitrate > 0 -> bitrate / 1000
            else -> 0
        }
        val estimatedBytes = when {
            itagItem != null && itagItem!!.contentLength > 0 -> itagItem!!.contentLength
            kbps > 0 && durationMs > 0 -> (kbps.toLong() * 1000L / 8L) * (durationMs / 1000L)
            else -> 0L
        }
        val sizeText = TimeFormat.bytes(estimatedBytes)
        val bitrateText = if (kbps > 0) "~$kbps kbps" else "Audio"
        val isWebm = ext.equals("webm", ignoreCase = true) ||
            codecLabel.contains("WebM", ignoreCase = true)
        val label = if (isWebm) {
            "WebM (Opus) → WAV · $bitrateText · $sizeText"
        } else {
            "$bitrateText · $codecLabel · $sizeText"
        }
        val optionId = "${itag}_${ext}_$kbps"

        return AudioStreamOption(
            id = optionId,
            codecLabel = codecLabel,
            extension = ext,
            mimeType = mime,
            bitrateKbps = kbps,
            estimatedBytes = estimatedBytes,
            url = content,
            displayLabel = label,
        )
    }

    private val AudioStreamOption.isWebm: Boolean
        get() = extension.equals("webm", ignoreCase = true) ||
            codecLabel.contains("WebM", ignoreCase = true)

    private fun mapError(e: Exception): SourceError {
        if (e is SourceError) return e
        return when (e) {
            is AgeRestrictedContentException -> SourceError.AgeRestricted(e)
            is GeographicRestrictionException -> SourceError.GeoRestricted(e)
            is ContentNotAvailableException -> SourceError.Unavailable(e)
            is UnknownHostException -> SourceError.NoNetwork(e)
            is IOException -> {
                val msg = e.message.orEmpty()
                if (msg.contains("403") || msg.contains("forbidden", ignoreCase = true)) {
                    SourceError.ExtractionFailed(cause = e)
                } else {
                    SourceError.NoNetwork(e)
                }
            }
            is ParsingException -> {
                SourceError.ExtractionFailed(cause = e)
            }
            else -> SourceError.ExtractionFailed(cause = e)
        }
    }
}
