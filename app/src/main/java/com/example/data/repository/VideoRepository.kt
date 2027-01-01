package com.example.data.repository

import android.graphics.Bitmap
import com.example.data.local.VideoClipDao
import com.example.data.local.VideoClipEntity
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import com.example.data.model.EventType
import com.example.data.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class VideoRepository(
    private val dao: VideoClipDao,
    val storageManager: StorageManager
) {
    val allClips: Flow<List<VideoClipEntity>> = dao.observeAllClips()

    suspend fun pruneMissingFiles() = withContext(Dispatchers.IO) {
        val clips = dao.getAllClipsOnce()
        for (clip in clips) {
            if (!File(clip.filePath).exists()) {
                dao.deleteClipById(clip.id)
            }
        }
    }

    suspend fun registerRecordedClip(
        videoFile: File,
        startedAtMs: Long,
        endedAtMs: Long,
        fallbackDurationMs: Long,
        role: CameraRole,
        inputType: CameraInputType,
        isProtected: Boolean,
        eventType: EventType,
        peakGForce: Float,
        storageLimitBytes: Long,
        fallbackThumbnail: Bitmap? = null,
    ): VideoClipEntity? = withContext(Dispatchers.IO) {
        if (!videoFile.exists() || videoFile.length() == 0L) return@withContext null

        val extractedDuration = storageManager.extractVideoDurationMs(videoFile)
        val durationMs = if (extractedDuration > 0L) extractedDuration else fallbackDurationMs.coerceAtLeast(1000L)
        val thumbPath = storageManager.generateThumbnail(videoFile, fallbackThumbnail)

        val entity = VideoClipEntity(
            filePath = videoFile.absolutePath,
            thumbnailPath = thumbPath,
            fileName = videoFile.name,
            startedAtMs = startedAtMs,
            endedAtMs = endedAtMs,
            durationMs = durationMs,
            sizeBytes = videoFile.length(),
            isProtected = isProtected,
            eventType = if (isProtected && eventType == EventType.LOOP) EventType.MANUAL.id else eventType.id,
            peakGForce = peakGForce,
            cameraSource = inputType.id,
            cameraRole = role.id,
        )
        val id = dao.insertClip(entity)

        // Automatically overwrite oldest unprotected files if storage quota or disk floor is reached
        enforceStorageQuota(storageLimitBytes)

        entity.copy(id = id)
    }

    suspend fun enforceStorageQuota(storageLimitBytes: Long): Int = withContext(Dispatchers.IO) {
        var deletedCount = 0
        val all = dao.getAllClipsOnce()
        var totalUsed = all.sumOf { it.sizeBytes }
        val unprotectedOldest = dao.getUnprotectedOldestFirst()

        for (clip in unprotectedOldest) {
            val deviceFree = storageManager.getDeviceFreeBytes()
            val overQuota = totalUsed > storageLimitBytes
            val lowDisk = deviceFree in 1 until StorageManager.MIN_DEVICE_FREE_BYTES
            if (!overQuota && !lowDisk) break

            storageManager.deleteFiles(clip.filePath, clip.thumbnailPath)
            dao.deleteClipById(clip.id)
            totalUsed -= clip.sizeBytes
            deletedCount++
        }
        deletedCount
    }

    suspend fun setClipProtected(clip: VideoClipEntity, protect: Boolean) = withContext(Dispatchers.IO) {
        val newEventType = when {
            protect && clip.parsedEventType == EventType.LOOP -> EventType.MANUAL.id
            !protect -> EventType.LOOP.id
            else -> clip.eventType
        }
        dao.updateProtection(
            id = clip.id,
            isProtected = protect,
            eventType = newEventType,
            peakGForce = clip.peakGForce
        )
    }

    suspend fun deleteClip(clip: VideoClipEntity) = withContext(Dispatchers.IO) {
        storageManager.deleteFiles(clip.filePath, clip.thumbnailPath)
        dao.deleteClipById(clip.id)
    }

    suspend fun deleteAllUnprotectedClips(): Int = withContext(Dispatchers.IO) {
        val unprotected = dao.getUnprotectedOldestFirst()
        for (clip in unprotected) {
            storageManager.deleteFiles(clip.filePath, clip.thumbnailPath)
        }
        dao.deleteAllUnprotected()
        unprotected.size
    }

    suspend fun getClipById(id: Long): VideoClipEntity? = withContext(Dispatchers.IO) {
        dao.getClipById(id)
    }
}
