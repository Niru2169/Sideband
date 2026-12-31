package com.sideband.app.domain.util

/**
 * Sanitizes export filenames and formats Sideband's standard export naming patterns.
 */
object FileNames {
    private val ILLEGAL_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F]""")
    private val MULTI_SPACE = Regex("""\s+""")
    private const val MAX_BASE_LENGTH = 120

    fun sanitize(raw: String, fallback: String = "Sideband Track"): String {
        val cleaned = raw
            .replace(ILLEGAL_CHARS, " ")
            .replace(MULTI_SPACE, " ")
            .trim(' ', '.')
        if (cleaned.isEmpty()) return fallback
        return if (cleaned.length > MAX_BASE_LENGTH) {
            cleaned.substring(0, MAX_BASE_LENGTH).trim(' ', '.')
        } else {
            cleaned
        }
    }

    fun defaultBaseName(artist: String, title: String): String {
        val cleanArtist = artist.trim()
        val cleanTitle = title.trim()
        val combined = when {
            cleanArtist.isEmpty() -> cleanTitle
            cleanTitle.isEmpty() -> cleanArtist
            else -> "$cleanArtist - $cleanTitle"
        }
        return sanitize(combined)
    }

    fun originalFileName(baseName: String, extension: String): String {
        val ext = extension.trimStart('.').lowercase()
        return "${sanitize(baseName)} [Original].$ext"
    }

    fun lrMonoFileName(baseName: String, extension: String): String {
        val ext = extension.trimStart('.').lowercase()
        return "${sanitize(baseName)} [L-R Mono].$ext"
    }

    /**
     * Builds a short descriptor summarizing non-neutral mix/speed/pitch settings for an
     * "As heard" export filename (e.g. `0.75x +2st`, or empty if everything is neutral).
     */
    fun asHeardDescriptor(speed: Float, semitones: Int, cents: Int, mixLabel: String? = null): String {
        val parts = mutableListOf<String>()
        if (!mixLabel.isNullOrBlank()) parts.add(mixLabel)
        if (kotlin.math.abs(speed - 1.0f) >= 0.005f) {
            val formatted = if (speed * 100f % 10f == 0f) {
                String.format(java.util.Locale.US, "%.1fx", speed)
            } else {
                String.format(java.util.Locale.US, "%.2fx", speed)
            }
            parts.add(formatted)
        }
        if (semitones != 0) {
            parts.add("${if (semitones > 0) "+" else ""}${semitones}st")
        }
        if (cents != 0) {
            parts.add("${if (cents > 0) "+" else ""}${cents}ct")
        }
        return parts.joinToString(" ")
    }

    fun asHeardFileName(baseName: String, extension: String, descriptor: String): String {
        val ext = extension.trimStart('.').lowercase()
        val tag = if (descriptor.isBlank()) "As heard" else "As heard ${sanitize(descriptor)}"
        return "${sanitize(baseName)} [$tag].$ext"
    }
}
