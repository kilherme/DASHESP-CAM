package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.CameraInputType
import com.example.data.model.CaptureResolution
import com.example.data.model.PreviewLayout
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vigiaCamDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vigiacam_settings"
)

data class DashcamSettings(
    val mainCameraType: CameraInputType = CameraInputType.PHONE_BACK,
    val mainEspCamUrl: String = DEFAULT_MAIN_ESPCAM_URL,
    val rearCameraEnabled: Boolean = true,
    val rearCameraType: CameraInputType = CameraInputType.ESP_CAM,
    val rearEspCamUrl: String = DEFAULT_REAR_ESPCAM_URL,
    val previewLayout: PreviewLayout = PreviewLayout.PRIMARY_ONLY,
    val segmentDurationSeconds: Int = DEFAULT_SEGMENT_DURATION_SECONDS,
    val captureResolution: CaptureResolution = CaptureResolution.HD_720P,
    val storageLimitMb: Int = 2048,
    val autoLockEnabled: Boolean = true,
    val impactThresholdG: Float = 2.4f,
    val brakeThresholdG: Float = 1.3f,
    val audioEnabled: Boolean = false,
    val autoStartRecording: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
) {
    val storageLimitBytes: Long
        get() = storageLimitMb.toLong() * 1024L * 1024L

    val segmentDurationMs: Long
        get() = segmentDurationSeconds.toLong() * 1000L

    val hasAnyPhoneCamera: Boolean
        get() = mainCameraType.isPhoneCamera || (rearCameraEnabled && rearCameraType.isPhoneCamera)

    companion object {
        const val DEFAULT_MAIN_ESPCAM_URL = "http://192.168.4.1:81/stream"
        const val DEFAULT_REAR_ESPCAM_URL = "http://192.168.4.2:81/stream"
        const val DEFAULT_SEGMENT_DURATION_SECONDS = 60
        val SEGMENT_DURATION_OPTIONS_SECONDS = listOf(30, 60, 120, 300)
        val STORAGE_OPTIONS_MB = listOf(512, 1024, 2048, 4096, 8192)

        fun formatSegmentOptionLabel(seconds: Int): String = when (seconds) {
            30 -> "30s"
            60 -> "1m"
            120 -> "2m"
            300 -> "5m"
            else -> "${seconds}s"
        }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MAIN_CAMERA_TYPE = stringPreferencesKey("main_camera_type")
        val MAIN_ESPCAM_URL = stringPreferencesKey("main_espcam_url")
        val REAR_CAMERA_ENABLED = booleanPreferencesKey("rear_camera_enabled")
        val REAR_CAMERA_TYPE = stringPreferencesKey("rear_camera_type")
        val REAR_ESPCAM_URL = stringPreferencesKey("espcam_url") // preserves previously saved ESP-CAM URL
        val PREVIEW_LAYOUT = stringPreferencesKey("preview_layout")
        val SEGMENT_DURATION_SECONDS = intPreferencesKey("segment_duration_seconds")
        val CAPTURE_RESOLUTION = stringPreferencesKey("capture_resolution")
        val STORAGE_LIMIT_MB = intPreferencesKey("storage_limit_mb")
        val AUTO_LOCK_ENABLED = booleanPreferencesKey("auto_lock_enabled")
        val IMPACT_THRESHOLD_G = floatPreferencesKey("impact_threshold_g")
        val BRAKE_THRESHOLD_G = floatPreferencesKey("brake_threshold_g")
        val AUDIO_ENABLED = booleanPreferencesKey("audio_enabled")
        val AUTO_START = booleanPreferencesKey("auto_start")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val settingsFlow: Flow<DashcamSettings> = context.vigiaCamDataStore.data.map { prefs ->
        val rawDuration = prefs[Keys.SEGMENT_DURATION_SECONDS] ?: DashcamSettings.DEFAULT_SEGMENT_DURATION_SECONDS
        val validDuration = if (rawDuration in DashcamSettings.SEGMENT_DURATION_OPTIONS_SECONDS) {
            rawDuration
        } else {
            DashcamSettings.DEFAULT_SEGMENT_DURATION_SECONDS
        }
        val mainType = CameraInputType.fromId(prefs[Keys.MAIN_CAMERA_TYPE] ?: CameraInputType.PHONE_BACK.id)
            .let { if (it == CameraInputType.PHONE_FRONT) CameraInputType.PHONE_BACK else it }
        val rearType = CameraInputType.fromId(prefs[Keys.REAR_CAMERA_TYPE] ?: CameraInputType.ESP_CAM.id)
            .let { if (it == CameraInputType.PHONE_BACK) CameraInputType.ESP_CAM else it }
        DashcamSettings(
            mainCameraType = mainType,
            mainEspCamUrl = prefs[Keys.MAIN_ESPCAM_URL]?.takeIf { it.isNotBlank() }
                ?: DashcamSettings.DEFAULT_MAIN_ESPCAM_URL,
            rearCameraEnabled = prefs[Keys.REAR_CAMERA_ENABLED] ?: true,
            rearCameraType = rearType,
            rearEspCamUrl = prefs[Keys.REAR_ESPCAM_URL]?.takeIf { it.isNotBlank() }
                ?: DashcamSettings.DEFAULT_REAR_ESPCAM_URL,
            previewLayout = PreviewLayout.fromId(prefs[Keys.PREVIEW_LAYOUT]),
            segmentDurationSeconds = validDuration,
            captureResolution = CaptureResolution.fromId(prefs[Keys.CAPTURE_RESOLUTION]),
            storageLimitMb = prefs[Keys.STORAGE_LIMIT_MB] ?: 2048,
            autoLockEnabled = prefs[Keys.AUTO_LOCK_ENABLED] ?: true,
            impactThresholdG = prefs[Keys.IMPACT_THRESHOLD_G] ?: 2.4f,
            brakeThresholdG = prefs[Keys.BRAKE_THRESHOLD_G] ?: 1.3f,
            audioEnabled = prefs[Keys.AUDIO_ENABLED] ?: false,
            autoStartRecording = prefs[Keys.AUTO_START] ?: false,
            themeMode = ThemeMode.fromId(prefs[Keys.THEME_MODE]),
        )
    }

    suspend fun setMainCameraType(type: CameraInputType) {
        val valid = if (type == CameraInputType.PHONE_FRONT) CameraInputType.PHONE_BACK else type
        context.vigiaCamDataStore.edit { it[Keys.MAIN_CAMERA_TYPE] = valid.id }
    }

    suspend fun setMainEspCamUrl(url: String) {
        context.vigiaCamDataStore.edit { it[Keys.MAIN_ESPCAM_URL] = url.trim() }
    }

    suspend fun setRearCameraEnabled(enabled: Boolean) {
        context.vigiaCamDataStore.edit { it[Keys.REAR_CAMERA_ENABLED] = enabled }
    }

    suspend fun setRearCameraType(type: CameraInputType) {
        val valid = if (type == CameraInputType.PHONE_BACK) CameraInputType.ESP_CAM else type
        context.vigiaCamDataStore.edit { it[Keys.REAR_CAMERA_TYPE] = valid.id }
    }

    suspend fun setRearEspCamUrl(url: String) {
        context.vigiaCamDataStore.edit { it[Keys.REAR_ESPCAM_URL] = url.trim() }
    }

    suspend fun setPreviewLayout(layout: PreviewLayout) {
        context.vigiaCamDataStore.edit { it[Keys.PREVIEW_LAYOUT] = layout.id }
    }

    suspend fun setSegmentDurationSeconds(seconds: Int) {
        val valid = if (seconds in DashcamSettings.SEGMENT_DURATION_OPTIONS_SECONDS) {
            seconds
        } else {
            DashcamSettings.DEFAULT_SEGMENT_DURATION_SECONDS
        }
        context.vigiaCamDataStore.edit { it[Keys.SEGMENT_DURATION_SECONDS] = valid }
    }

    suspend fun setCaptureResolution(resolution: CaptureResolution) {
        context.vigiaCamDataStore.edit { it[Keys.CAPTURE_RESOLUTION] = resolution.id }
    }

    suspend fun setStorageLimitMb(limitMb: Int) {
        context.vigiaCamDataStore.edit { it[Keys.STORAGE_LIMIT_MB] = limitMb }
    }

    suspend fun setAutoLockEnabled(enabled: Boolean) {
        context.vigiaCamDataStore.edit { it[Keys.AUTO_LOCK_ENABLED] = enabled }
    }

    suspend fun setThresholds(impactG: Float, brakeG: Float) {
        context.vigiaCamDataStore.edit {
            it[Keys.IMPACT_THRESHOLD_G] = impactG.coerceIn(1.2f, 5.0f)
            it[Keys.BRAKE_THRESHOLD_G] = brakeG.coerceIn(0.6f, 3.0f)
        }
    }

    suspend fun setAudioEnabled(enabled: Boolean) {
        context.vigiaCamDataStore.edit { it[Keys.AUDIO_ENABLED] = enabled }
    }

    suspend fun setAutoStartRecording(enabled: Boolean) {
        context.vigiaCamDataStore.edit { it[Keys.AUTO_START] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vigiaCamDataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }
}
