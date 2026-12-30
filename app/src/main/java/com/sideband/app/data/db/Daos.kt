package com.sideband.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE videoId = :videoId")
    fun observeById(videoId: String): Flow<TrackEntity?>

    @Query("SELECT * FROM tracks WHERE videoId = :videoId")
    suspend fun getById(videoId: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: TrackEntity)

    @Query("DELETE FROM tracks WHERE videoId = :videoId")
    suspend fun deleteById(videoId: String)
}

@Dao
interface ExportDao {
    @Query("SELECT * FROM exports ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ExportEntity>>

    @Query("SELECT * FROM exports WHERE trackId = :trackId ORDER BY createdAt DESC")
    fun observeForTrack(trackId: String): Flow<List<ExportEntity>>

    @Insert
    suspend fun insert(export: ExportEntity): Long

    @Query("DELETE FROM exports WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface LoopDao {
    @Query("SELECT * FROM loops")
    fun observeAll(): Flow<List<LoopEntity>>

    @Query("SELECT * FROM loops WHERE trackId = :trackId")
    suspend fun getForTrack(trackId: String): LoopEntity?

    @Query("SELECT * FROM loops WHERE trackId = :trackId")
    fun observeForTrack(trackId: String): Flow<LoopEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(loop: LoopEntity)

    @Query("DELETE FROM loops WHERE trackId = :trackId")
    suspend fun deleteForTrack(trackId: String)
}

@Dao
interface MarkerDao {
    @Query("SELECT * FROM markers WHERE trackId = :trackId ORDER BY positionMs ASC")
    fun observeForTrack(trackId: String): Flow<List<MarkerEntity>>

    @Insert
    suspend fun insert(marker: MarkerEntity): Long

    @Update
    suspend fun update(marker: MarkerEntity)

    @Query("DELETE FROM markers WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY ts DESC LIMIT 12")
    fun observeRecent(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clear()
}
