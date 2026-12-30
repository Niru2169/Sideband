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
}
