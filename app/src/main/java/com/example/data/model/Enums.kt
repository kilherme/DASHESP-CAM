package com.example.data.model

enum class CameraRole(val id: String) {
    PRIMARY("primary"),
    REAR("rear");

    companion object {
        fun fromId(id: String?): CameraRole =
            entries.firstOrNull { it.id == id } ?: PRIMARY
    }
}

enum class CameraInputType(val id: String) {
    PHONE_BACK("phone_back"),
    PHONE_FRONT("phone_front"),
    ESP_CAM("esp_cam");

    val isPhoneCamera: Boolean
        get() = this == PHONE_BACK || this == PHONE_FRONT

    companion object {
        fun fromId(id: String?): CameraInputType = when (id) {
            "phone_back", "phone_rear" -> PHONE_BACK
            "phone_front" -> PHONE_FRONT
            "esp_cam" -> ESP_CAM
            else -> PHONE_BACK
        }
    }
}

enum class PreviewLayout(val id: String) {
    PRIMARY_ONLY("primary_only"),
    REAR_ONLY("rear_only");

    companion object {
        fun fromId(id: String?): PreviewLayout =
            entries.firstOrNull { it.id == id } ?: PRIMARY_ONLY
    }
}

enum class EventType(val id: String) {
    LOOP("loop"),
    IMPACT("impact"),
    HARD_BRAKE("hard_brake"),
    MANUAL("manual");

    val isCritical: Boolean
        get() = this != LOOP

    companion object {
        fun fromId(id: String?): EventType =
            entries.firstOrNull { it.id == id } ?: LOOP
    }
}

enum class GalleryFilter {
    ALL,
    CRITICAL,
    LOOP,
    PRIMARY,
    REAR
}

enum class SensitivityPreset(
    val impactThresholdG: Float,
    val brakeThresholdG: Float
) {
    HIGH(impactThresholdG = 1.6f, brakeThresholdG = 0.9f),
    MEDIUM(impactThresholdG = 2.4f, brakeThresholdG = 1.3f),
    LOW(impactThresholdG = 3.2f, brakeThresholdG = 1.8f)
}

enum class ThemeMode(val id: String) {
    DARK("dark"),
    SYSTEM("system"),
    LIGHT("light");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class EspCamConnectionState {
    OFFLINE,
    CONNECTING,
    CONNECTED,
    ERROR
}

enum class CaptureResolution(
    val id: String,
    val label: String,
    val maxWidth: Int,
    val maxHeight: Int,
    val bitRate: Int,
) {
    SD_480P("480p", "480p", 854, 480, 2_200_000),
    HD_720P("720p", "720p", 1280, 720, 4_000_000),
    FHD_1080P("1080p", "1080p", 1920, 1080, 6_500_000),
    UHD_4K("4k", "4K", 3840, 2160, 12_000_000);

    companion object {
        fun fromId(id: String?): CaptureResolution =
            entries.firstOrNull { it.id == id } ?: HD_720P
    }
}
