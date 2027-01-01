package com.example.ui

import android.graphics.Bitmap
import com.example.data.local.VideoClipEntity
import com.example.data.model.CameraRole
import com.example.data.model.EspCamConnectionState
import com.example.data.model.EventType
import com.example.data.model.GalleryFilter
import com.example.data.preferences.DashcamSettings
import com.example.sensors.AccelerometerReading

enum class AppTab {
    CAMERA,
    GALLERY,
    SETTINGS
}

data class DateClipGroup(
    val dateKey: String,
    val label: String,
    val timestampMs: Long,
    val clips: List<VideoClipEntity>,
)

data class StorageStats(
    val totalUsedBytes: Long = 0L,
    val protectedBytes: Long = 0L,
    val loopBytes: Long = 0L,
    val limitBytes: Long = 2048L * 1024L * 1024L,
    val deviceFreeBytes: Long = 0L,
    val totalClips: Int = 0,
    val criticalClips: Int = 0,
) {
    val usageFraction: Float
        get() = if (limitBytes <= 0L) 0f else (totalUsedBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f)

    val protectedFraction: Float
        get() = if (limitBytes <= 0L) 0f else (protectedBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f)

    val isProtectedNearLimit: Boolean
        get() = limitBytes > 0L && protectedBytes >= (limitBytes * 0.85f).toLong()
}

data class EventBannerState(
    val eventType: EventType,
    val peakG: Float,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class EspCamRuntimeState(
    val connectionState: EspCamConnectionState = EspCamConnectionState.OFFLINE,
    val statusMessage: String? = null,
    val fps: Int = 0,
    val latestFrame: Bitmap? = null,
    val isTesting: Boolean = false,
    val lastTestSuccess: Boolean? = null,
    val lastTestMessage: String? = null,
)

data class DashcamUiState(
    val currentTab: AppTab = AppTab.CAMERA,
    val settings: DashcamSettings = DashcamSettings(),
    val boundPhoneRoles: Set<CameraRole> = emptySet(),
    val cameraWarning: String? = null,
    val cameraError: String? = null,
    val isRecording: Boolean = false,
    val currentSegmentElapsedMs: Long = 0L,
    val currentSegmentProtected: Boolean = false,
    val currentSegmentEventType: EventType = EventType.LOOP,
    val currentSegmentPeakG: Float = 0f,
    val recordingRoles: Set<CameraRole> = emptySet(),
    val segmentsRecordedThisSession: Int = 0,
    val eventBanner: EventBannerState? = null,
    val accelerometer: AccelerometerReading = AccelerometerReading(),
    val mainEspCam: EspCamRuntimeState = EspCamRuntimeState(),
    val rearEspCam: EspCamRuntimeState = EspCamRuntimeState(),
    val clips: List<VideoClipEntity> = emptyList(),
    val galleryFilter: GalleryFilter = GalleryFilter.ALL,
    val groupedClips: List<DateClipGroup> = emptyList(),
    val storageStats: StorageStats = StorageStats(),
    val activePlayerClipId: Long? = null,
    val snackbarMessage: String? = null,
) {
    val activePlayerClip: VideoClipEntity?
        get() = activePlayerClipId?.let { id -> clips.firstOrNull { it.id == id } }

    val latestClip: VideoClipEntity?
        get() = clips.firstOrNull()

    val segmentProgress: Float
        get() = (currentSegmentElapsedMs.toFloat() / settings.segmentDurationMs.coerceAtLeast(1000L).toFloat()).coerceIn(0f, 1f)

    fun espCamFor(role: CameraRole): EspCamRuntimeState =
        if (role == CameraRole.PRIMARY) mainEspCam else rearEspCam
}
