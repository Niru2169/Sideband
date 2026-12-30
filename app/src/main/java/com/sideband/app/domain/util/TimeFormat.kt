package com.sideband.app.domain.util

import java.util.Locale

object TimeFormat {
    /** Formats milliseconds as `MM:SS.d` (tenth-second precision). */
    fun mmssd(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalTenths = safe / 100L
        val tenths = (totalTenths % 10L).toInt()
        val totalSeconds = totalTenths / 10L
        val seconds = (totalSeconds % 60L).toInt()
        val minutes = totalSeconds / 60L
        return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
    }

    /** Formats milliseconds as `MM:SS` (whole seconds) for search results and library cards. */
    fun mmss(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val seconds = (totalSeconds % 60L).toInt()
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /** Formats a byte count into a human-friendly size string (e.g. `3.4 MB`). */
    fun bytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }
}
