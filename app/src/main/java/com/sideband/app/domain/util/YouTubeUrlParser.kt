package com.sideband.app.domain.util

import java.net.URI

/**
 * Validates and normalizes YouTube and YouTube Music links, stripping tracking parameters.
 */
object YouTubeUrlParser {

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val URL_IN_TEXT_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    private val ALLOWED_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
    )

    /**
     * Extracts a canonical 11-character YouTube video ID from a URL or text containing a URL.
     * Returns `null` if no valid YouTube link is found.
     */
    fun extractVideoId(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val candidate = URL_IN_TEXT_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']')
            ?: if (trimmed.contains("youtube.com") || trimmed.contains("youtu.be")) {
                "https://$trimmed"
            } else {
                return null
            }

        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in ALLOWED_HOSTS) return null

        val path = uri.path.orEmpty()
        val id = when {
            host == "youtu.be" -> path.trim('/').substringBefore('/')
            path.startsWith("/shorts/") -> path.removePrefix("/shorts/").substringBefore('/')
            path.startsWith("/embed/") -> path.removePrefix("/embed/").substringBefore('/')
            path.startsWith("/live/") -> path.removePrefix("/live/").substringBefore('/')
            path == "/watch" || path == "/watch/" -> parseQueryParam(uri.rawQuery, "v")
            else -> null
        }

        return id?.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    /**
     * Returns a clean canonical YouTube watch URL (`https://www.youtube.com/watch?v=ID`)
     * with all tracking parameters stripped, or `null` if invalid.
     */
    fun normalize(input: String): String? {
        val id = extractVideoId(input) ?: return null
        return "https://www.youtube.com/watch?v=$id"
    }

    /** Returns `true` if [input] looks like a URL (even if unsupported) rather than a search query. */
    fun looksLikeUrl(input: String): Boolean {
        val t = input.trim()
        return t.startsWith("http://", ignoreCase = true) ||
            t.startsWith("https://", ignoreCase = true) ||
            t.contains("youtu.be/", ignoreCase = true) ||
            t.contains("youtube.com/", ignoreCase = true)
    }

    private fun parseQueryParam(rawQuery: String?, name: String): String? {
        if (rawQuery.isNullOrEmpty()) return null
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(0, idx)
            if (key == name) {
                return pair.substring(idx + 1)
            }
        }
        return null
    }
}
