package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import com.example.data.model.CaptureResolution
import com.example.data.model.SensitivityPreset
import com.example.data.model.ThemeMode
import com.example.data.preferences.DashcamSettings
import com.example.data.storage.StorageManager
import com.example.ui.DashcamUiState
import com.example.ui.EspCamRuntimeState
import com.example.ui.components.GForceWaveformCanvas
import com.example.ui.components.StorageUsageBar
import com.example.ui.theme.LocalDashcamAccents
import java.util.Locale
import kotlin.math.abs

@Composable
fun SettingsScreen(
    uiState: DashcamUiState,
    onSetCameraType: (CameraRole, CameraInputType) -> Unit,
    onSetRearCameraEnabled: (Boolean) -> Unit,
    onSaveEspCamUrl: (CameraRole, String) -> Unit,
    onTestEspCamConnection: (CameraRole, String) -> Unit,
    onSetAutoLock: (Boolean) -> Unit,
    onSelectSensitivity: (SensitivityPreset) -> Unit,
    onSetImpactThreshold: (Float) -> Unit,
    onResetSensorPeak: () -> Unit,
    onSetStorageLimitMb: (Int) -> Unit,
    onSetSegmentDuration: (Int) -> Unit,
    onSetCaptureResolution: (CaptureResolution) -> Unit,
    onCleanupUnprotected: () -> Unit,
    onSetAudioEnabled: (Boolean) -> Unit,
    onSetAutoStart: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    val settings = uiState.settings

    var mainUrlInput by remember(settings.mainEspCamUrl) { mutableStateOf(settings.mainEspCamUrl) }
    var rearUrlInput by remember(settings.rearEspCamUrl) { mutableStateOf(settings.rearEspCamUrl) }
    var guideExpanded by remember { mutableStateOf(false) }
    var showCleanupConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            // 1. Dual Camera Source Configuration (BOTH Main and Rear can be Phone or ESP32-CAM!)
            SettingsSectionCard(
                title = stringResource(R.string.settings_section_espcam),
                icon = Icons.Rounded.Videocam,
                iconTint = accents.cyan,
            ) {
                // PRIMARY CAMERA: Phone Back Camera (default) or ESP32-CAM
                CameraSlotConfigurator(
                    title = stringResource(R.string.settings_main_cam_title),
                    role = CameraRole.PRIMARY,
                    allowedOptions = listOf(CameraInputType.PHONE_BACK, CameraInputType.ESP_CAM),
                    selectedType = settings.mainCameraType,
                    urlInput = mainUrlInput,
                    espState = uiState.mainEspCam,
                    onUrlChanged = { mainUrlInput = it },
                    onTypeSelected = { onSetCameraType(CameraRole.PRIMARY, it) },
                    onTest = { onTestEspCamConnection(CameraRole.PRIMARY, mainUrlInput) },
                    onSave = { onSaveEspCamUrl(CameraRole.PRIMARY, mainUrlInput) },
                )

                HorizontalDivider(color = accents.subtleDivider)

                // REAR CAMERA: ESP32-CAM (default) or Phone Front Camera
                SwitchRow(
                    title = stringResource(R.string.settings_rear_enable_title),
                    subtitle = stringResource(R.string.settings_rear_enable_desc),
                    checked = settings.rearCameraEnabled,
                    onCheckedChange = onSetRearCameraEnabled,
                    testTag = "rear_camera_enable_switch"
                )

                AnimatedVisibility(visible = settings.rearCameraEnabled) {
                    CameraSlotConfigurator(
                        title = stringResource(R.string.settings_rear_cam_title),
                        role = CameraRole.REAR,
                        allowedOptions = listOf(CameraInputType.ESP_CAM, CameraInputType.PHONE_FRONT),
                        selectedType = settings.rearCameraType,
                        urlInput = rearUrlInput,
                        espState = uiState.rearEspCam,
                        onUrlChanged = { rearUrlInput = it },
                        onTypeSelected = { onSetCameraType(CameraRole.REAR, it) },
                        onTest = { onTestEspCamConnection(CameraRole.REAR, rearUrlInput) },
                        onSave = { onSaveEspCamUrl(CameraRole.REAR, rearUrlInput) },
                    )
                }

                HorizontalDivider(color = accents.subtleDivider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable { guideExpanded = !guideExpanded }
                        .testTag("espcam_guide_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_espcam_guide_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = accents.cyan,
                    )
                    Icon(
                        imageVector = if (guideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = accents.cyan,
                    )
                }

                AnimatedVisibility(visible = guideExpanded) {
                    Text(
                        text = stringResource(R.string.settings_espcam_guide_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 2. Accelerometer Impact & Hard-Brake Sensor
            SettingsSectionCard(
                title = stringResource(R.string.settings_section_sensor),
                icon = Icons.Rounded.Sensors,
                iconTint = accents.amber,
            ) {
                if (!uiState.accelerometer.isAvailable) {
                    Text(
                        text = stringResource(R.string.sensor_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = accents.amber,
                    )
                }

                SwitchRow(
                    title = stringResource(R.string.settings_auto_lock_title),
                    subtitle = stringResource(R.string.settings_auto_lock_desc),
                    checked = settings.autoLockEnabled,
                    onCheckedChange = onSetAutoLock,
                    testTag = "auto_lock_switch"
                )

                HorizontalDivider(color = accents.subtleDivider)

                Text(
                    text = stringResource(R.string.settings_sensitivity_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SensitivityPreset.entries.forEach { preset ->
                        val label = when (preset) {
                            SensitivityPreset.HIGH -> stringResource(R.string.sensitivity_high)
                            SensitivityPreset.MEDIUM -> stringResource(R.string.sensitivity_medium)
                            SensitivityPreset.LOW -> stringResource(R.string.sensitivity_low)
                        }
                        val isSelected = abs(settings.impactThresholdG - preset.impactThresholdG) < 0.12f
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectSensitivity(preset) },
                            label = { Text(label) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sensitivity_${preset.name.lowercase()}_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accents.amberContainer,
                                selectedLabelColor = accents.amber,
                            )
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_threshold_value, settings.impactThresholdG),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_brake_threshold_value, settings.brakeThresholdG),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Slider(
                        value = settings.impactThresholdG,
                        onValueChange = onSetImpactThreshold,
                        valueRange = 1.4f..4.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = accents.amber,
                            activeTrackColor = accents.amber,
                        )
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.settings_live_sensor_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.2f G  (pico %.2f G)",
                                        uiState.accelerometer.currentG,
                                        uiState.accelerometer.peakSessionG
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = accents.cyan,
                                )
                            }
                            TextButton(
                                onClick = onResetSensorPeak,
                                modifier = Modifier.testTag("reset_peak_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.settings_reset_peak))
                            }
                        }
                        GForceWaveformCanvas(
                            waveform = uiState.accelerometer.waveform,
                            impactThresholdG = settings.impactThresholdG,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = String.format(Locale.US, "X: %+.2fG", uiState.accelerometer.xG),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(Locale.US, "Y: %+.2fG", uiState.accelerometer.yG),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(Locale.US, "Z: %+.2fG", uiState.accelerometer.zG),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. Loop Storage & Automatic Overwrite
            SettingsSectionCard(
                title = stringResource(R.string.settings_section_storage),
                icon = Icons.Rounded.SdStorage,
                iconTint = accents.emerald,
            ) {
                StorageUsageBar(stats = uiState.storageStats)

                Text(
                    text = stringResource(
                        R.string.settings_storage_free_device,
                        StorageManager.formatBytes(uiState.storageStats.deviceFreeBytes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = stringResource(R.string.settings_storage_limit_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DashcamSettings.STORAGE_OPTIONS_MB.forEach { limitMb ->
                        val label = if (limitMb >= 1024) "${limitMb / 1024}G" else "${limitMb}M"
                        FilterChip(
                            selected = settings.storageLimitMb == limitMb,
                            onClick = { onSetStorageLimitMb(limitMb) },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("storage_limit_${limitMb}_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accents.cyanContainer,
                                selectedLabelColor = accents.cyan,
                            )
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.settings_overwrite_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = { showCleanupConfirm = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cleanup_unprotected_button")
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.cleanup_dialog_action))
                }
            }

            // 4. Recording & Theme preferences
            SettingsSectionCard(
                title = stringResource(R.string.settings_section_recording),
                icon = Icons.Rounded.CheckCircle,
                iconTint = accents.cyan,
            ) {
                Text(
                    text = stringResource(R.string.settings_segment_duration_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_segment_duration_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DashcamSettings.SEGMENT_DURATION_OPTIONS_SECONDS.forEach { seconds ->
                        val label = DashcamSettings.formatSegmentOptionLabel(seconds)
                        FilterChip(
                            selected = settings.segmentDurationSeconds == seconds,
                            onClick = { onSetSegmentDuration(seconds) },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("segment_duration_${seconds}s_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accents.cyanContainer,
                                selectedLabelColor = accents.cyan,
                            )
                        )
                    }
                }
                HorizontalDivider(color = accents.subtleDivider)
                Text(
                    text = stringResource(R.string.settings_resolution_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_resolution_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CaptureResolution.entries.forEach { res ->
                        FilterChip(
                            selected = settings.captureResolution == res,
                            onClick = { onSetCaptureResolution(res) },
                            label = {
                                Text(
                                    text = res.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("capture_resolution_${res.id}_chip"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accents.cyanContainer,
                                selectedLabelColor = accents.cyan,
                            )
                        )
                    }
                }
                HorizontalDivider(color = accents.subtleDivider)
                SwitchRow(
                    title = stringResource(R.string.settings_audio_title),
                    subtitle = stringResource(R.string.settings_audio_desc),
                    checked = settings.audioEnabled,
                    onCheckedChange = onSetAudioEnabled,
                    testTag = "settings_audio_switch"
                )
                HorizontalDivider(color = accents.subtleDivider)
                SwitchRow(
                    title = stringResource(R.string.settings_auto_start_title),
                    subtitle = stringResource(R.string.settings_auto_start_desc),
                    checked = settings.autoStartRecording,
                    onCheckedChange = onSetAutoStart,
                    testTag = "settings_autostart_switch"
                )
                HorizontalDivider(color = accents.subtleDivider)
                Text(
                    text = stringResource(R.string.settings_section_appearance),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val label = when (mode) {
                            ThemeMode.DARK -> stringResource(R.string.theme_dark)
                            ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                            ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                        }
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(label) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("theme_${mode.id}_chip")
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.settings_version_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 24.dp)
            )
        }
    }

    if (showCleanupConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanupConfirm = false },
            title = { Text(stringResource(R.string.cleanup_dialog_action)) },
            text = { Text("Todos os vídeos contínuos (não protegidos) serão excluídos. Eventos críticos e travados permanecerão intactos.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCleanupConfirm = false
                        onCleanupUnprotected()
                    }
                ) {
                    Text(stringResource(R.string.action_confirm_delete), color = accents.recRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCleanupConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun CameraSlotConfigurator(
    title: String,
    role: CameraRole,
    allowedOptions: List<CameraInputType>,
    selectedType: CameraInputType,
    urlInput: String,
    espState: EspCamRuntimeState,
    onUrlChanged: (String) -> Unit,
    onTypeSelected: (CameraInputType) -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
) {
    val accents = LocalDashcamAccents.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            allowedOptions.forEach { type ->
                val label = when (type) {
                    CameraInputType.PHONE_BACK -> stringResource(R.string.input_phone_back)
                    CameraInputType.PHONE_FRONT -> stringResource(R.string.input_phone_front)
                    CameraInputType.ESP_CAM -> stringResource(R.string.input_esp_cam)
                }
                val isSelected = selectedType == type
                FilterChip(
                    selected = isSelected,
                    onClick = { onTypeSelected(type) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (type == CameraInputType.ESP_CAM) Icons.Rounded.Wifi else Icons.Rounded.Videocam,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("${role.id}_type_${type.id}_chip"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accents.cyanContainer,
                        selectedLabelColor = accents.cyan,
                        selectedLeadingIconColor = accents.cyan,
                    )
                )
            }
        }

        AnimatedVisibility(visible = selectedType == CameraInputType.ESP_CAM) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = onUrlChanged,
                    label = { Text(stringResource(R.string.settings_espcam_url_label)) },
                    placeholder = {
                        Text(
                            if (role == CameraRole.PRIMARY) DashcamSettings.DEFAULT_MAIN_ESPCAM_URL
                            else DashcamSettings.DEFAULT_REAR_ESPCAM_URL
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${role.id}_espcam_url_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onTest,
                        enabled = !espState.isTesting,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("${role.id}_espcam_test_button")
                    ) {
                        if (espState.isTesting) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Text(stringResource(R.string.settings_espcam_test), maxLines = 1)
                        }
                    }
                    Button(
                        onClick = onSave,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("${role.id}_espcam_save_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = accents.cyan, contentColor = Color(0xFF061016))
                    ) {
                        Text(stringResource(R.string.settings_espcam_save), fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                espState.lastTestMessage?.let { testMsg ->
                    val ok = espState.lastTestSuccess == true
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (ok) accents.emerald else accents.recRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = testMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) accents.emerald else accents.recRed,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            }
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(testTag))
    }
}
