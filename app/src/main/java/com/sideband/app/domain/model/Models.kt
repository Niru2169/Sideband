package com.sideband.app.domain.model

data class SearchResult(
    val videoId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val url: String,
)

data class AudioStreamOption(
    val id: String,
    val codecLabel: String,
    val extension: String,
    val mimeType: String,
    val bitrateKbps: Int,
    val estimatedBytes: Long,
    val url: String,
    val displayLabel: String,
)

data class TrackInfo(
    val videoId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val audioStreams: List<AudioStreamOption>,
)

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    WAV("wav", "audio/wav", "WAV"),
    MP3("mp3", "audio/mpeg", "MP3"),
    M4A("m4a", "audio/mp4", "M4A"),
}

enum class ExportVersion(val label: String) {
    LR_MONO("L−R Mono"),
    ORIGINAL("Original"),
    BOTH("Both"),
    AS_HEARD("As heard"),
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED_DARK,
    HIGH_CONTRAST,
}

enum class WaveformDisplayMode {
    FULL,
    COMPACT,
    PROGRESS_BAR,
}

sealed class SourceError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NoNetwork(cause: Throwable? = null) : SourceError("No internet connection", cause)
    class AgeRestricted(cause: Throwable? = null) : SourceError("Age-restricted video", cause)
    class GeoRestricted(cause: Throwable? = null) : SourceError("Region-locked video", cause)
    class Unavailable(cause: Throwable? = null) : SourceError("Video unavailable", cause)
    class ExtractionFailed(message: String = "YouTube blocked this request, try again or pick another quality", cause: Throwable? = null) :
        SourceError(message, cause)
    class InvalidUrl(cause: Throwable? = null) : SourceError("Invalid YouTube URL", cause)
}
