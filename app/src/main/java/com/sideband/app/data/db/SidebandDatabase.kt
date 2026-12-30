package com.sideband.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        ExportEntity::class,
        LoopEntity::class,
        MarkerEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class SidebandDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun exportDao(): ExportDao
    abstract fun loopDao(): LoopDao
    abstract fun markerDao(): MarkerDao
    abstract fun searchHistoryDao(): SearchHistoryDao
}
