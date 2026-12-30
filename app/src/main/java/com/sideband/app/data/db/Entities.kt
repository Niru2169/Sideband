package com.sideband.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val videoId: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val codec: String,
    val bitrateKbps: Int,
    val wavPath: String,
    val peaksPath: String,
    val sampleRate: Int,
    val channels: Int,
    val diffRmsDbfs: Double,
    val isNearMono: Boolean,
    val sizeBytes: Long,
    val createdAt: Long,
)

@Entity(
    tableName = "exports",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["videoId"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("trackId")],
)
data class ExportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: String,
    val uri: String,
    val displayName: String,
    /** "ORIGINAL" or "LR_MONO" */
    val version: String,
    /** "WAV", "MP3", or "M4A" */
    val format: String,
    val sizeBytes: Long,
    val createdAt: Long,
)

@Entity(
    tableName = "loops",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["videoId"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class LoopEntity(
    @PrimaryKey val trackId: String,
    val aMs: Long?,
    val bMs: Long?,
    val gapMs: Long,
    /** Null means infinite repeats. */
    val targetRepeats: Int?,
    val updatedAt: Long,
)

@Entity(
    tableName = "markers",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["videoId"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("trackId")],
)
data class MarkerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: String,
    val positionMs: Long,
    val label: String,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val ts: Long,
)
