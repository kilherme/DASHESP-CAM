package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.camera.PhoneBindRequest
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import com.example.data.model.EspCamConnectionState
import com.example.data.model.EventType
import com.example.data.model.PreviewLayout
import com.example.data.storage.StorageManager
import com.example.ui.DashcamUiState
import com.example.ui.components.GForceWaveformCanvas
import com.example.ui.components.HudPill
import com.example.ui.components.RecordingDot
import com.example.ui.theme.LocalDashcamAccents
import java.io.File
import java.util.Locale

@Composable
fun CameraScreen(
    uiState: DashcamUiState,
    onBindPhoneCameras: (LifecycleOwner, List<PhoneBindRequest>) -> Unit,
    onUnbindPhoneCameras: () -> Unit,
    onAudioPermissionChanged: (Boolean) -> Unit,
    onToggleRecording: () -> Unit,
    onLockCurrentClip: () -> Unit,
    onToggleAudio: (Boolean) -> Unit,
    onSetPreviewLayout: (PreviewLayout) -> Unit,
    onCycleSegmentDuration: () -> Unit,
    onCycleCaptureResolution: () -> Unit,
    onRetryEspCam: (CameraRole) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenLatestClip: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val accents = LocalDashcamAccents.current
    val settings = uiState.settings

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    LaunchedEffect(hasAudioPermission) { onAudioPermissionChanged(hasAudioPermission) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        onAudioPermissionChanged(hasAudioPermission)
    }

    // Create stable PreviewViews for phone camera slots when needed
    val primaryPreviewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val rearPreviewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val bindKey = listOf(
        hasCameraPermission,
        settings.mainCameraType,
        if (settings.rearCameraEnabled) settings.rearCameraType else null,
        settings.captureResolution,
    )

    DisposableEffect(bindKey, lifecycleOwner) {
        if (hasCameraPermission && settings.hasAnyPhoneCamera) {
            val requests = buildList {
                if (settings.mainCameraType.isPhoneCamera) {
                    add(
                        PhoneBindRequest(
                            role = CameraRole.PRIMARY,
                            inputType = settings.mainCameraType,
                            previewView = primaryPreviewView,
                            resolution = settings.captureResolution,
                        )
                    )
                }
                if (settings.rearCameraEnabled && settings.rearCameraType.isPhoneCamera) {
                    add(
                        PhoneBindRequest(
                            role = CameraRole.REAR,
                            inputType = settings.rearCameraType,
                            previewView = rearPreviewView,
                            resolution = settings.captureResolution,
                        )
                    )
                }
            }
            onBindPhoneCameras(lifecycleOwner, requests)
        } else {
            onUnbindPhoneCameras()
        }
        onDispose {
            onUnbindPhoneCameras()
        }
    }

    val showDual = settings.rearCameraEnabled
    val effectiveLayout = if (showDual) settings.previewLayout else PreviewLayout.PRIMARY_ONLY

    val fullRole = when (effectiveLayout) {
        PreviewLayout.REAR_ONLY -> CameraRole.REAR
        PreviewLayout.PRIMARY_ONLY -> CameraRole.PRIMARY
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF05080C))
    ) {
        // Full-screen camera feed
        androidx.compose.runtime.key(fullRole, effectiveLayout) {
            CameraFeedPane(
                role = fullRole,
                inputType = if (fullRole == CameraRole.PRIMARY) settings.mainCameraType else settings.rearCameraType,
                uiState = uiState,
                hasCameraPermission = hasCameraPermission,
                previewView = if (fullRole == CameraRole.PRIMARY) primaryPreviewView else rearPreviewView,
                isCompactPip = false,
                onRequestPermission = {
                    permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                },
                onRetryEspCam = { onRetryEspCam(fullRole) },
                onOpenSettings = onOpenSettings,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Subtle scrims for HUD contrast
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0xC205080C), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(225.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEC05080C))))
        )

        // Top HUD Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // REC & Timer Pill
                HudPill(
                    backgroundColor = if (uiState.isRecording && uiState.currentSegmentProtected) {
                        accents.amberContainer.copy(alpha = 0.92f)
                    } else {
                        accents.hudScrim
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecordingDot(
                            isRecording = uiState.isRecording,
                            isProtected = uiState.currentSegmentProtected
                        )
                        Text(
                            text = when {
                                uiState.isRecording && uiState.currentSegmentProtected -> stringResource(R.string.status_protected)
                                uiState.isRecording -> "${stringResource(R.string.status_rec)} (${uiState.recordingRoles.size})"
                                else -> stringResource(R.string.status_standby)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                uiState.isRecording && uiState.currentSegmentProtected -> accents.amber
                                uiState.isRecording -> accents.recRed
                                else -> Color.White.copy(alpha = 0.8f)
                            },
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = StorageManager.formatDuration(uiState.currentSegmentElapsedMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Live G-Force Pill
                HudPill {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val gValue = uiState.accelerometer.currentG
                        val isElevated = gValue >= settings.brakeThresholdG
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = if (isElevated) accents.amber else accents.cyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f G", gValue),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isElevated) accents.amber else Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Layout Switcher + Audio / Settings quick actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showDual) {
                    Surface(shape = RoundedCornerShape(999.dp), color = accents.hudScrim) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LayoutChip(
                                label = stringResource(R.string.layout_primary),
                                icon = if (settings.mainCameraType == CameraInputType.ESP_CAM) Icons.Rounded.Wifi else Icons.Rounded.Videocam,
                                selected = effectiveLayout == PreviewLayout.PRIMARY_ONLY,
                                onClick = { onSetPreviewLayout(PreviewLayout.PRIMARY_ONLY) },
                                modifier = Modifier.testTag("layout_primary_button")
                            )
                            LayoutChip(
                                label = stringResource(R.string.layout_rear),
                                icon = if (settings.rearCameraType == CameraInputType.ESP_CAM) Icons.Rounded.Wifi else Icons.Rounded.Videocam,
                                selected = effectiveLayout == PreviewLayout.REAR_ONLY,
                                onClick = { onSetPreviewLayout(PreviewLayout.REAR_ONLY) },
                                modifier = Modifier.testTag("layout_rear_button")
                            )
                        }
                    }
                } else {
                    HudPill {
                        Text(
                            text = cameraLabel(CameraRole.PRIMARY, settings.mainCameraType),
                            style = MaterialTheme.typography.labelSmall,
                            color = accents.cyan,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (settings.hasAnyPhoneCamera) {
                        Surface(shape = CircleShape, color = accents.hudScrim) {
                            IconButton(
                                onClick = {
                                    if (!settings.audioEnabled && !hasAudioPermission) {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                    }
                                    onToggleAudio(!settings.audioEnabled)
                                },
                                modifier = Modifier.testTag("audio_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (settings.audioEnabled && hasAudioPermission) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                    contentDescription = if (settings.audioEnabled) stringResource(R.string.audio_on_cd) else stringResource(R.string.audio_off_cd),
                                    tint = if (settings.audioEnabled && hasAudioPermission) accents.cyan else Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    Surface(shape = CircleShape, color = accents.hudScrim) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("camera_settings_shortcut")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.nav_settings),
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Concurrent / duplicate phone lens warning if applicable
            uiState.cameraWarning?.let { warning ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accents.amberContainer.copy(alpha = 0.92f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ReportProblem,
                            contentDescription = null,
                            tint = accents.amber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = warning,
                            style = MaterialTheme.typography.bodySmall,
                            color = accents.amber
                        )
                    }
                }
            }

            // Impact / Hard-brake / Manual Lock Event Banner
            AnimatedVisibility(
                visible = uiState.eventBanner != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                uiState.eventBanner?.let { banner ->
                    val isImpact = banner.eventType == EventType.IMPACT
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isImpact) accents.recRed else accents.amber,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isImpact) Icons.Rounded.ReportProblem else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (isImpact) Color.White else Color(0xFF1F1300),
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (banner.eventType) {
                                        EventType.IMPACT -> stringResource(R.string.event_impact_detected)
                                        EventType.HARD_BRAKE -> stringResource(R.string.event_hard_brake_detected)
                                        else -> stringResource(R.string.event_manual_lock)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isImpact) Color.White else Color(0xFF1F1300),
                                )
                                if (banner.peakG > 0.1f) {
                                    Text(
                                        text = stringResource(R.string.peak_g_label, banner.peakG),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isImpact) Color.White.copy(alpha = 0.88f) else Color(0xFF3A2402),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Control Deck
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = accents.hudScrim,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (uiState.isRecording) {
                                    stringResource(
                                        R.string.segment_label,
                                        StorageManager.formatDuration(uiState.currentSegmentElapsedMs),
                                        StorageManager.formatDuration(settings.segmentDurationMs)
                                    )
                                } else {
                                    activeSummaryLabel(settings.mainCameraType, settings.rearCameraEnabled, settings.rearCameraType)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accents.cyanContainer.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onCycleSegmentDuration)
                                    .testTag("cycle_segment_duration_button")
                            ) {
                                Text(
                                    text = com.example.data.preferences.DashcamSettings.formatSegmentOptionLabel(
                                        settings.segmentDurationSeconds
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accents.cyan,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accents.cyanContainer.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onCycleCaptureResolution)
                                    .testTag("cycle_resolution_button")
                            ) {
                                Text(
                                    text = settings.captureResolution.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accents.cyan,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                R.string.storage_summary_label,
                                StorageManager.formatBytes(uiState.storageStats.totalUsedBytes),
                                StorageManager.formatBytes(uiState.storageStats.limitBytes)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = accents.cyan,
                            maxLines = 1,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { if (uiState.isRecording) uiState.segmentProgress else 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = if (uiState.currentSegmentProtected) accents.amber else accents.recRed,
                        trackColor = Color.White.copy(alpha = 0.14f),
                    )
                    GForceWaveformCanvas(
                        waveform = uiState.accelerometer.waveform,
                        impactThresholdG = settings.impactThresholdG,
                        lineColor = if (uiState.currentSegmentProtected) accents.amber else accents.cyan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                    )
                }
            }

            // Shutter Controls Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val latestClip = uiState.latestClip
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accents.hudScrim,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                        .clickable {
                            if (latestClip != null) onOpenLatestClip(latestClip.id) else onOpenGallery()
                        }
                        .testTag("last_clip_button")
                ) {
                    val thumbFile = latestClip?.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                    if (thumbFile != null) {
                        AsyncImage(
                            model = thumbFile,
                            contentDescription = stringResource(R.string.last_clip_cd),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = stringResource(R.string.nav_gallery),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                val recRingColor = if (uiState.isRecording && uiState.currentSegmentProtected) accents.amber else accents.recRed
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(3.5.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(onClick = onToggleRecording)
                        .testTag("record_toggle_button")
                ) {
                    if (uiState.isRecording) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(recRingColor)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.action_stop_recording),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(accents.recRed)
                        )
                    }
                }

                val locked = uiState.currentSegmentProtected
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (locked) accents.amber else accents.hudScrim,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, if (locked) accents.amber else accents.amber.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onLockCurrentClip)
                        .testTag("lock_clip_button")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = if (locked) stringResource(R.string.action_clip_locked) else stringResource(R.string.action_lock_clip),
                            tint = if (locked) Color(0xFF1F1300) else accents.amber,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraFeedPane(
    role: CameraRole,
    inputType: CameraInputType,
    uiState: DashcamUiState,
    hasCameraPermission: Boolean,
    previewView: PreviewView,
    isCompactPip: Boolean,
    onRequestPermission: () -> Unit,
    onRetryEspCam: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    if (inputType.isPhoneCamera) {
        if (!hasCameraPermission) {
            if (isCompactPip) {
                Box(
                    modifier = modifier.background(Color(0xFF121821)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null, tint = Color.White.copy(alpha = 0.6f))
                }
            } else {
                Box(modifier = modifier, contentAlignment = Alignment.Center) {
                    CameraPermissionPlaceholder(
                        onRequestPermission = onRequestPermission,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
        } else {
            AndroidView(
                factory = {
                    (previewView.parent as? android.view.ViewGroup)?.removeView(previewView)
                    previewView
                },
                modifier = modifier
            )
        }
    } else {
        val esp = uiState.espCamFor(role)
        val frame = esp.latestFrame
        if (esp.connectionState == EspCamConnectionState.CONNECTED && frame != null) {
            Box(modifier = modifier.background(Color.Black)) {
                Image(
                    bitmap = frame.asImageBitmap(),
                    contentDescription = cameraLabel(role, inputType),
                    contentScale = if (isCompactPip) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                if (!isCompactPip) {
                    HudPill(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 122.dp, end = 16.dp)
                    ) {
                        Text(
                            text = "ESP ${esp.fps} FPS",
                            style = MaterialTheme.typography.labelSmall,
                            color = accents.emerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else if (isCompactPip) {
            Box(
                modifier = modifier.background(Color(0xFF121821)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(8.dp)
                ) {
                    if (esp.connectionState == EspCamConnectionState.CONNECTING) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = accents.cyan, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = accents.amber, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = "ESP-CAM",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val url = if (role == CameraRole.PRIMARY) uiState.settings.mainEspCamUrl else uiState.settings.rearEspCamUrl
            Box(
                modifier = modifier.background(Color(0xFF0B0F14)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 400.dp),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val previewPainter = if (LocalInspectionMode.current) {
                            painterResource(R.drawable.img_espcam_offline)
                        } else null

                        AsyncImage(
                            model = R.drawable.img_espcam_offline,
                            contentDescription = stringResource(R.string.espcam_offline_title),
                            placeholder = previewPainter,
                            error = previewPainter,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                        )

                        Text(
                            text = if (role == CameraRole.PRIMARY) "ESP32-CAM Principal offline" else "ESP32-CAM Traseira offline",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )

                        if (esp.connectionState == EspCamConnectionState.CONNECTING) {
                            CircularProgressIndicator(color = accents.cyan, strokeWidth = 3.dp, modifier = Modifier.size(26.dp))
                        } else {
                            Text(
                                text = esp.statusMessage ?: stringResource(R.string.espcam_offline_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }

                        Text(text = url, style = MaterialTheme.typography.labelSmall, color = accents.cyan)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onRetryEspCam,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("espcam_retry_${role.id}_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = accents.cyan, contentColor = Color(0xFF061016))
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_retry_connection), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("espcam_settings_button")
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.nav_settings), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accents.cyan else Color.Transparent,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color(0xFF061016) else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) Color(0xFF061016) else Color.White.copy(alpha = 0.85f),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CameraPermissionPlaceholder(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accents = LocalDashcamAccents.current
    Surface(
        modifier = modifier.widthIn(max = 380.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(accents.cyanContainer)
            ) {
                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = accents.cyan, modifier = Modifier.size(32.dp))
            }
            Text(
                text = stringResource(R.string.camera_permission_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.camera_permission_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("grant_camera_permission_button"),
                colors = ButtonDefaults.buttonColors(containerColor = accents.cyan, contentColor = Color(0xFF061016))
            ) {
                Text(stringResource(R.string.action_grant_camera), fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_open_settings))
            }
        }
    }
}

private fun cameraLabel(role: CameraRole, type: CameraInputType): String {
    val roleName = if (role == CameraRole.PRIMARY) "Principal" else "Traseira"
    val srcName = when (type) {
        CameraInputType.PHONE_BACK -> "Cel. Traseira"
        CameraInputType.PHONE_FRONT -> "Cel. Frontal"
        CameraInputType.ESP_CAM -> "ESP32-CAM"
    }
    return "$roleName • $srcName"
}

private fun activeSummaryLabel(
    mainType: CameraInputType,
    rearEnabled: Boolean,
    rearType: CameraInputType,
): String {
    val mainShort = when (mainType) {
        CameraInputType.PHONE_BACK -> "Cel. Tras."
        CameraInputType.PHONE_FRONT -> "Cel. Frt."
        CameraInputType.ESP_CAM -> "ESP"
    }
    if (!rearEnabled) return "Principal: $mainShort"
    val rearShort = when (rearType) {
        CameraInputType.PHONE_BACK -> "Cel. Tras."
        CameraInputType.PHONE_FRONT -> "Cel. Frt."
        CameraInputType.ESP_CAM -> "ESP"
    }
    return "P: $mainShort  •  T: $rearShort"
}
