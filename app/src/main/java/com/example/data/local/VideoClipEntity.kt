package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import com.example.data.model.EventType

@Entity(tableName = "video_clips")
data class VideoClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val thumbnailPath: String? = null,
    val fileName: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val isProtected: Boolean = false,
    val eventType: String = EventType.LOOP.id,
    val peakGForce: Float = 0f,
    val cameraSource: String = CameraInputType.PHONE_BACK.id,
    val cameraRole: String = CameraRole.PRIMARY.id,
) {
    val parsedEventType: EventType
        get() = EventType.fromId(eventType)

    val parsedInputType: CameraInputType
        get() = CameraInputType.fromId(cameraSource)

    val parsedRole: CameraRole
        get() = CameraRole.fromId(cameraRole)
}
