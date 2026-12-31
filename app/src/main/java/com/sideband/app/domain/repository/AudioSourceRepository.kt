package com.sideband.app.domain.repository

import com.sideband.app.domain.model.SearchResult
import com.sideband.app.domain.model.TrackInfo

/**
 * Abstraction over online audio search and stream extraction.
 *
 * The default implementation uses NewPipeExtractor (pure JVM, zero Python runtime).
 * If YouTube player/SABR changes ever block direct extraction with 403 errors, this
 * interface allows swapping in `dev.ffmpegkit-maintained:yt-dlp-android` or
 * `yausername/youtubedl-android` without touching UI or playback code.
 */
interface AudioSourceRepository {
    suspend fun search(query: String): List<SearchResult>
    suspend fun suggestions(query: String): List<String>
    suspend fun getTrackInfo(url: String): TrackInfo
}
