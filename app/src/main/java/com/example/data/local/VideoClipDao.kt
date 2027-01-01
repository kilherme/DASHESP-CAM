package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoClipDao {
    @Query("SELECT * FROM video_clips ORDER BY startedAtMs DESC")
    fun observeAllClips(): Flow<List<VideoClipEntity>>

    @Query("SELECT * FROM video_clips ORDER BY startedAtMs DESC")
    suspend fun getAllClipsOnce(): List<VideoClipEntity>

    @Query("SELECT * FROM video_clips WHERE isProtected = 0 ORDER BY startedAtMs ASC")
    suspend fun getUnprotectedOldestFirst(): List<VideoClipEntity>

    @Query("SELECT * FROM video_clips WHERE id = :id LIMIT 1")
    suspend fun getClipById(id: Long): VideoClipEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClip(clip: VideoClipEntity): Long

    @Query("UPDATE video_clips SET isProtected = :isProtected, eventType = :eventType, peakGForce = :peakGForce WHERE id = :id")
    suspend fun updateProtection(
        id: Long,
        isProtected: Boolean,
        eventType: String,
        peakGForce: Float
    )

    @Query("UPDATE video_clips SET thumbnailPath = :thumbnailPath WHERE id = :id")
    suspend fun updateThumbnail(id: Long, thumbnailPath: String)

    @Query("DELETE FROM video_clips WHERE id = :id")
    suspend fun deleteClipById(id: Long)

    @Query("DELETE FROM video_clips WHERE isProtected = 0")
    suspend fun deleteAllUnprotected()
}
