package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.VigiaCamApplication
import com.example.camera.CameraXRecorderController
import com.example.camera.EspCamStreamClient
import com.example.camera.Mp4FrameEncoder
import com.example.camera.PhoneBindRequest
import com.example.camera.fitWithinResolution
import com.example.data.local.VideoClipEntity
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import com.example.data.model.CaptureResolution
import com.example.data.model.EspCamConnectionState
import com.example.data.model.EventType
import com.example.data.model.GalleryFilter
import com.example.data.model.PreviewLayout
import com.example.data.model.SensitivityPreset
import com.example.data.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private class SlotRecordingSession(
    val role: CameraRole,
    var inputType: CameraInputType = CameraInputType.PHONE_BACK,
    var currentFile: File? = null,
    var startedAtMs: Long = 0L,
    var isProtected: Boolean = false,
    var eventType: EventType = EventType.LOOP,
    var peakG: Float = 0f,
    var mp4Encoder: Mp4FrameEncoder? = null,
    var lastEspBitmap: Bitmap? = null,
    val encoderLock: Any = Any(),
)

class DashcamViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VigiaCamApplication
    private val videoRepo = app.videoRepository
    private val settingsRepo = app.settingsRepository
    private val sensorMonitor = app.accelerometerMonitor
    private val storageManager = app.storageManager

    private val cameraXController = CameraXRecorderController(application)
    private val espCamClient = EspCamStreamClient()

    private val _uiState = MutableStateFlow(DashcamUiState())
    val uiState: StateFlow<DashcamUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var bannerJob: Job? = null
    private val espStreamJobs = mutableMapOf<CameraRole, Job?>()

    private val slots = mapOf(
        CameraRole.PRIMARY to SlotRecordingSession(CameraRole.PRIMARY),
        CameraRole.REAR to SlotRecordingSession(CameraRole.REAR),
    )

    @Volatile
    private var wantContinuousRecording: Boolean = false
    private var masterSegmentStartMs: Long = 0L
    private var isAudioPermissionGranted: Boolean = false
    private var hasAutoStartedOnce: Boolean = false
    private var lastSettingsKey: String = ""

    private val dateKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val displayDateFormat = SimpleDateFormat("d 'de' MMM yyyy", Locale.forLanguageTag("pt-BR"))

    init {
        viewModelScope.launch {
            videoRepo.pruneMissingFiles()
        }

        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { settings ->
                sensorMonitor.autoLockEnabled = settings.autoLockEnabled
                sensorMonitor.impactThresholdG = settings.impactThresholdG
                sensorMonitor.brakeThresholdG = settings.brakeThresholdG

                val prev = _uiState.value.settings
                _uiState.update { state ->
                    val stats = computeStorageStats(state.clips, settings.storageLimitBytes)
                    state.copy(settings = settings, storageStats = stats)
                }

                val newKey = "${settings.mainCameraType}|${settings.mainEspCamUrl}|${settings.rearCameraEnabled}|${settings.rearCameraType}|${settings.rearEspCamUrl}|${settings.captureResolution.id}"
                if (lastSettingsKey.isNotEmpty() && lastSettingsKey != newKey) {
                    if (wantContinuousRecording) {
                        stopRecording()
                    }
                    syncEspStreamsWithSettings(settings, prev)
                } else if (lastSettingsKey.isEmpty()) {
                    // Initial launch: connect any configured ESP-CAM streams automatically
                    if (settings.mainCameraType == CameraInputType.ESP_CAM) {
                        startEspCamStream(CameraRole.PRIMARY)
                    }
                    if (settings.rearCameraEnabled && settings.rearCameraType == CameraInputType.ESP_CAM) {
                        startEspCamStream(CameraRole.REAR)
                    }
                }
                lastSettingsKey = newKey
            }
        }

        viewModelScope.launch {
            videoRepo.allClips.collect { clips ->
                _uiState.update { state ->
                    val stats = computeStorageStats(clips, state.settings.storageLimitBytes)
                    val grouped = groupClips(clips, state.galleryFilter)
                    state.copy(
                        clips = clips,
                        storageStats = stats,
                        groupedClips = grouped,
                    )
                }
            }
        }

        viewModelScope.launch {
            sensorMonitor.reading.collect { reading ->
                _uiState.update { state ->
                    if (state.isRecording) {
                        slots.values.forEach { slot ->
                            if (reading.currentG > slot.peakG) slot.peakG = reading.currentG
                        }
                    }
                    val maxPeak = slots.values.maxOfOrNull { it.peakG } ?: 0f
                    state.copy(
                        accelerometer = reading,
                        currentSegmentPeakG = if (state.isRecording) maxPeak else 0f
                    )
                }
            }
        }

        viewModelScope.launch {
            sensorMonitor.triggers.collect { trigger ->
                handleSensorTrigger(trigger.eventType, trigger.peakG)
            }
        }

        sensorMonitor.start()
    }

    private fun syncEspStreamsWithSettings(
        settings: com.example.data.preferences.DashcamSettings,
        prev: com.example.data.preferences.DashcamSettings,
    ) {
        if (settings.mainCameraType == CameraInputType.ESP_CAM) {
            if (prev.mainCameraType != CameraInputType.ESP_CAM || prev.mainEspCamUrl != settings.mainEspCamUrl) {
                startEspCamStream(CameraRole.PRIMARY)
            }
        } else {
            stopEspCamStream(CameraRole.PRIMARY)
        }

        if (settings.rearCameraEnabled && settings.rearCameraType == CameraInputType.ESP_CAM) {
            if (!prev.rearCameraEnabled || prev.rearCameraType != CameraInputType.ESP_CAM || prev.rearEspCamUrl != settings.rearEspCamUrl) {
                startEspCamStream(CameraRole.REAR)
            }
        } else {
            stopEspCamStream(CameraRole.REAR)
        }
    }

    fun onAudioPermissionResult(granted: Boolean) {
        isAudioPermissionGranted = granted
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun setPreviewLayout(layout: PreviewLayout) {
        viewModelScope.launch { settingsRepo.setPreviewLayout(layout) }
    }

    fun bindPhoneCameras(lifecycleOwner: LifecycleOwner, requests: List<PhoneBindRequest>) {
        cameraXController.bind(
            lifecycleOwner = lifecycleOwner,
            requests = requests,
            onResult = { bound, warning ->
                _uiState.update {
                    it.copy(
                        boundPhoneRoles = bound,
                        cameraWarning = warning,
                        cameraError = null
                    )
                }
                if (!hasAutoStartedOnce && _uiState.value.settings.autoStartRecording && bound.isNotEmpty()) {
                    hasAutoStartedOnce = true
                    startRecording()
                }
            },
            onError = { message ->
                _uiState.update {
                    it.copy(
                        boundPhoneRoles = emptySet(),
                        cameraError = message
                    )
                }
            }
        )
    }

    fun unbindPhoneCameras() {
        val anyPhoneRecording = slots.values.any { it.inputType.isPhoneCamera && cameraXController.isRoleRecording(it.role) }
        if (anyPhoneRecording && wantContinuousRecording) {
            stopRecording()
        }
        cameraXController.unbind()
        _uiState.update { it.copy(boundPhoneRoles = emptySet()) }
    }

    fun toggleRecording() {
        if (wantContinuousRecording) stopRecording() else startRecording()
    }

    fun startRecording() {
        val settings = _uiState.value.settings
        val activeRoles = buildActiveRoles()
        if (activeRoles.isEmpty()) {
            showSnackbar("Nenhuma câmera pronta. Permita acesso à câmera ou conecte a ESP32-CAM.")
            return
        }

        // Ensure ESP-CAM streams are attempting to connect when starting
        if (settings.mainCameraType == CameraInputType.ESP_CAM &&
            _uiState.value.mainEspCam.connectionState != EspCamConnectionState.CONNECTED
        ) {
            startEspCamStream(CameraRole.PRIMARY)
        }
        if (settings.rearCameraEnabled &&
            settings.rearCameraType == CameraInputType.ESP_CAM &&
            _uiState.value.rearEspCam.connectionState != EspCamConnectionState.CONNECTED
        ) {
            startEspCamStream(CameraRole.REAR)
        }

        wantContinuousRecording = true
        masterSegmentStartMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                isRecording = true,
                currentSegmentElapsedMs = 0L,
                currentSegmentProtected = false,
                currentSegmentEventType = EventType.LOOP,
                currentSegmentPeakG = 0f,
                recordingRoles = activeRoles.keys,
            )
        }

        // Only attach microphone audio to the first phone camera so dual phone cameras don't contend for MIC
        var audioAssigned = false
        activeRoles.forEach { (role, inputType) ->
            val grantAudio = inputType.isPhoneCamera &&
                !audioAssigned &&
                settings.audioEnabled &&
                isAudioPermissionGranted
            if (grantAudio) audioAssigned = true
            beginNextSegment(role, inputType, recordAudio = grantAudio)
        }
        startSegmentTimer()
    }

    private fun buildActiveRoles(): Map<CameraRole, CameraInputType> {
        val settings = _uiState.value.settings
        val bound = _uiState.value.boundPhoneRoles
        val result = linkedMapOf<CameraRole, CameraInputType>()

        val mainType = settings.mainCameraType
        if (mainType == CameraInputType.ESP_CAM || CameraRole.PRIMARY in bound) {
            result[CameraRole.PRIMARY] = mainType
        }

        if (settings.rearCameraEnabled) {
            val rearType = settings.rearCameraType
            if (rearType == CameraInputType.ESP_CAM || CameraRole.REAR in bound) {
                result[CameraRole.REAR] = rearType
            }
        }
        return result
    }

    fun stopRecording() {
        wantContinuousRecording = false
        timerJob?.cancel()
        timerJob = null

        slots.values.forEach { slot ->
            if (slot.inputType.isPhoneCamera) {
                cameraXController.stopRecording(slot.role)
            } else {
                finalizeEspSegment(slot.role, restartNext = false)
            }
        }

        _uiState.update {
            it.copy(
                isRecording = false,
                currentSegmentElapsedMs = 0L,
                currentSegmentProtected = false,
                currentSegmentEventType = EventType.LOOP,
                recordingRoles = emptySet(),
            )
        }
    }

    private fun beginNextSegment(role: CameraRole, inputType: CameraInputType, recordAudio: Boolean) {
        if (!wantContinuousRecording) return
        val slot = slots[role] ?: return
        val startedAt = System.currentTimeMillis()
        val file = storageManager.createNewVideoFile(role, inputType, startedAt)

        slot.inputType = inputType
        slot.currentFile = file
        slot.startedAtMs = startedAt
        slot.isProtected = false
        slot.eventType = EventType.LOOP
        slot.peakG = 0f

        if (inputType.isPhoneCamera) {
            cameraXController.startSegmentRecording(
                role = role,
                outputFile = file,
                recordAudio = recordAudio,
                onFinalized = { finalizedFile, success, durationMs, err ->
                    val segStart = slot.startedAtMs
                    val segProtected = slot.isProtected
                    val segEvent = slot.eventType
                    val segPeakG = slot.peakG
                    val endedAt = System.currentTimeMillis()
                    val limitBytes = _uiState.value.settings.storageLimitBytes

                    if (success) {
                        viewModelScope.launch {
                            videoRepo.registerRecordedClip(
                                videoFile = finalizedFile,
                                startedAtMs = segStart,
                                endedAtMs = endedAt,
                                fallbackDurationMs = durationMs,
                                role = role,
                                inputType = inputType,
                                isProtected = segProtected,
                                eventType = segEvent,
                                peakGForce = segPeakG,
                                storageLimitBytes = limitBytes,
                            )
                            _uiState.update {
                                it.copy(segmentsRecordedThisSession = it.segmentsRecordedThisSession + 1)
                            }
                        }
                    } else if (err != null && wantContinuousRecording) {
                        val label = if (role == CameraRole.PRIMARY) "Principal" else "Traseira"
                        showSnackbar("Falha ao salvar ($label: $err)")
                    }

                    if (wantContinuousRecording) {
                        val currentConfiguredType = if (role == CameraRole.PRIMARY) {
                            _uiState.value.settings.mainCameraType
                        } else {
                            _uiState.value.settings.rearCameraType
                        }
                        if (currentConfiguredType == inputType && cameraXController.isRoleBound(role)) {
                            beginNextSegment(role, inputType, recordAudio = recordAudio)
                        }
                    }
                }
            )
        } else {
            synchronized(slot.encoderLock) {
                slot.mp4Encoder?.abort()
                slot.mp4Encoder = null
            }
        }
    }

    private fun startSegmentTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive && wantContinuousRecording) {
                val elapsed = (System.currentTimeMillis() - masterSegmentStartMs).coerceAtLeast(0L)
                _uiState.update { it.copy(currentSegmentElapsedMs = elapsed) }
                if (elapsed >= _uiState.value.settings.segmentDurationMs) {
                    masterSegmentStartMs = System.currentTimeMillis()
                    _uiState.update {
                        it.copy(
                            currentSegmentElapsedMs = 0L,
                            currentSegmentProtected = false,
                            currentSegmentEventType = EventType.LOOP,
                        )
                    }
                    val activeRoles = buildActiveRoles()
                    activeRoles.forEach { (role, inputType) ->
                        if (inputType.isPhoneCamera) {
                            cameraXController.stopRecording(role)
                        } else {
                            finalizeEspSegment(role, restartNext = true)
                        }
                    }
                    delay(400L)
                }
                delay(200L)
            }
        }
    }

    private fun finalizeEspSegment(role: CameraRole, restartNext: Boolean) {
        val slot = slots[role] ?: return
        val encoderToClose: Mp4FrameEncoder?
        synchronized(slot.encoderLock) {
            encoderToClose = slot.mp4Encoder
            slot.mp4Encoder = null
        }
        val file = slot.currentFile
        val segStart = slot.startedAtMs
        val segProtected = slot.isProtected
        val segEvent = slot.eventType
        val segPeakG = slot.peakG
        val endedAt = System.currentTimeMillis()
        val limitBytes = _uiState.value.settings.storageLimitBytes
        val thumbFallback = slot.lastEspBitmap

        if (encoderToClose != null && file != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val ok = encoderToClose.finish()
                if (ok) {
                    videoRepo.registerRecordedClip(
                        videoFile = file,
                        startedAtMs = segStart,
                        endedAtMs = endedAt,
                        fallbackDurationMs = (endedAt - segStart).coerceAtLeast(1000L),
                        role = role,
                        inputType = CameraInputType.ESP_CAM,
                        isProtected = segProtected,
                        eventType = segEvent,
                        peakGForce = segPeakG,
                        storageLimitBytes = limitBytes,
                        fallbackThumbnail = thumbFallback,
                    )
                    _uiState.update {
                        it.copy(segmentsRecordedThisSession = it.segmentsRecordedThisSession + 1)
                    }
                }
            }
        }

        if (restartNext && wantContinuousRecording) {
            val enabled = role == CameraRole.PRIMARY || _uiState.value.settings.rearCameraEnabled
            val type = if (role == CameraRole.PRIMARY) {
                _uiState.value.settings.mainCameraType
            } else {
                _uiState.value.settings.rearCameraType
            }
            if (enabled && type == CameraInputType.ESP_CAM) {
                beginNextSegment(role, CameraInputType.ESP_CAM, recordAudio = false)
            }
        }
    }

    fun lockCurrentSegmentManually() {
        if (!_uiState.value.isRecording) {
            showSnackbar("Inicie a gravação para proteger os vídeos.")
            return
        }
        val peak = maxOf(_uiState.value.currentSegmentPeakG, _uiState.value.accelerometer.currentG)
        slots.values.forEach { slot ->
            slot.isProtected = true
            if (slot.eventType == EventType.LOOP) slot.eventType = EventType.MANUAL
            if (peak > slot.peakG) slot.peakG = peak
        }
        triggerHapticFeedback(strong = false)
        showEventBanner(EventType.MANUAL, peak)
        _uiState.update {
            it.copy(
                currentSegmentProtected = true,
                currentSegmentEventType = if (it.currentSegmentEventType == EventType.LOOP) EventType.MANUAL else it.currentSegmentEventType,
                currentSegmentPeakG = peak,
            )
        }
    }

    private fun handleSensorTrigger(eventType: EventType, peakG: Float) {
        if (!_uiState.value.settings.autoLockEnabled || !_uiState.value.isRecording) return

        // Simultaneously protect BOTH active recording cameras on impact or hard braking
        slots.values.forEach { slot ->
            slot.isProtected = true
            if (eventType == EventType.IMPACT || slot.eventType == EventType.LOOP || slot.eventType == EventType.MANUAL) {
                slot.eventType = eventType
            }
            if (peakG > slot.peakG) slot.peakG = peakG
        }

        triggerHapticFeedback(strong = eventType == EventType.IMPACT)
        showEventBanner(eventType, peakG)
        _uiState.update {
            it.copy(
                currentSegmentProtected = true,
                currentSegmentEventType = if (eventType == EventType.IMPACT || it.currentSegmentEventType == EventType.LOOP || it.currentSegmentEventType == EventType.MANUAL) eventType else it.currentSegmentEventType,
                currentSegmentPeakG = maxOf(it.currentSegmentPeakG, peakG),
            )
        }
    }

    private fun showEventBanner(eventType: EventType, peakG: Float) {
        bannerJob?.cancel()
        _uiState.update { it.copy(eventBanner = EventBannerState(eventType, peakG)) }
        bannerJob = viewModelScope.launch {
            delay(4500L)
            _uiState.update { it.copy(eventBanner = null) }
        }
    }

    fun setCameraInputType(role: CameraRole, type: CameraInputType) {
        viewModelScope.launch {
            if (role == CameraRole.PRIMARY) {
                settingsRepo.setMainCameraType(type)
            } else {
                settingsRepo.setRearCameraType(type)
            }
        }
    }

    fun setRearCameraEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setRearCameraEnabled(enabled) }
    }

    fun startEspCamStream(role: CameraRole) {
        espStreamJobs[role]?.cancel()
        val url = if (role == CameraRole.PRIMARY) {
            _uiState.value.settings.mainEspCamUrl
        } else {
            _uiState.value.settings.rearEspCamUrl
        }

        espStreamJobs[role] = viewModelScope.launch {
            espCamClient.streamFrames(
                rawUrl = url,
                onStateChange = { connState, message ->
                    updateEspState(role) {
                        it.copy(
                            connectionState = connState,
                            statusMessage = message,
                            fps = if (connState == EspCamConnectionState.CONNECTED) it.fps else 0
                        )
                    }
                },
                onFpsUpdate = { fps ->
                    updateEspState(role) { it.copy(fps = fps) }
                },
                onFrame = { bitmap ->
                    slots[role]?.lastEspBitmap = bitmap
                    updateEspState(role) { it.copy(latestFrame = bitmap) }
                    if (wantContinuousRecording) {
                        val slot = slots[role]
                        if (slot != null && slot.inputType == CameraInputType.ESP_CAM) {
                            encodeEspFrame(role, bitmap)
                        }
                    }
                }
            )
        }
    }

    private fun updateEspState(role: CameraRole, transform: (EspCamRuntimeState) -> EspCamRuntimeState) {
        _uiState.update { state ->
            if (role == CameraRole.PRIMARY) {
                state.copy(mainEspCam = transform(state.mainEspCam))
            } else {
                state.copy(rearEspCam = transform(state.rearEspCam))
            }
        }
    }

    private fun encodeEspFrame(role: CameraRole, bitmap: Bitmap) {
        val slot = slots[role] ?: return
        val file = slot.currentFile ?: return
        val resolution = _uiState.value.settings.captureResolution
        synchronized(slot.encoderLock) {
            var encoder = slot.mp4Encoder
            if (encoder == null) {
                val (targetW, targetH) = fitWithinResolution(bitmap.width, bitmap.height, resolution)
                encoder = Mp4FrameEncoder(
                    outputFile = file,
                    rawWidth = targetW,
                    rawHeight = targetH,
                    fps = 12,
                    bitRate = resolution.bitRate.coerceAtMost(6_000_000),
                )
                if (encoder.start()) {
                    slot.mp4Encoder = encoder
                } else {
                    return
                }
            }
            encoder.encodeFrame(bitmap)
        }
    }

    fun stopEspCamStream(role: CameraRole) {
        espStreamJobs[role]?.cancel()
        espStreamJobs[role] = null
        slots[role]?.let { slot ->
            synchronized(slot.encoderLock) {
                slot.mp4Encoder?.abort()
                slot.mp4Encoder = null
            }
        }
        updateEspState(role) {
            it.copy(
                connectionState = EspCamConnectionState.OFFLINE,
                statusMessage = null,
                fps = 0,
            )
        }
    }

    fun saveEspCamUrl(role: CameraRole, url: String) {
        viewModelScope.launch {
            if (role == CameraRole.PRIMARY) {
                settingsRepo.setMainEspCamUrl(url)
            } else {
                settingsRepo.setRearEspCamUrl(url)
            }
            showSnackbar(app.getString(R.string.settings_espcam_saved))
        }
    }

    fun testEspCamConnection(role: CameraRole, url: String) {
        viewModelScope.launch {
            updateEspState(role) { it.copy(isTesting = true, lastTestMessage = null) }
            val result = espCamClient.testConnection(url)
            updateEspState(role) {
                it.copy(
                    isTesting = false,
                    lastTestSuccess = result.success,
                    lastTestMessage = result.message,
                )
            }
        }
    }

    fun setGalleryFilter(filter: GalleryFilter) {
        _uiState.update { state ->
            state.copy(
                galleryFilter = filter,
                groupedClips = groupClips(state.clips, filter)
            )
        }
    }

    fun openPlayer(clipId: Long) {
        _uiState.update { it.copy(activePlayerClipId = clipId) }
    }

    fun closePlayer() {
        _uiState.update { it.copy(activePlayerClipId = null) }
    }

    fun toggleClipProtection(clip: VideoClipEntity) {
        viewModelScope.launch {
            videoRepo.setClipProtected(clip, !clip.isProtected)
            showSnackbar(
                if (!clip.isProtected) "Vídeo protegido contra sobrescrita."
                else "Vídeo liberado para sobrescrita em loop."
            )
        }
    }

    fun deleteClip(clip: VideoClipEntity) {
        viewModelScope.launch {
            if (_uiState.value.activePlayerClipId == clip.id) closePlayer()
            videoRepo.deleteClip(clip)
            showSnackbar("Vídeo excluído.")
        }
    }

    fun deleteAllUnprotected() {
        viewModelScope.launch {
            val count = videoRepo.deleteAllUnprotectedClips()
            showSnackbar(app.getString(R.string.cleanup_done, count))
        }
    }

    fun shareClip(context: Context, clip: VideoClipEntity) {
        val intent = storageManager.buildShareIntent(clip.filePath)
        if (intent != null) {
            try {
                context.startActivity(intent)
            } catch (_: Exception) {
                showSnackbar(app.getString(R.string.share_error))
            }
        } else {
            showSnackbar(app.getString(R.string.file_missing))
        }
    }

    fun setSegmentDurationSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepo.setSegmentDurationSeconds(seconds) }
    }

    fun cycleSegmentDuration() {
        val options = com.example.data.preferences.DashcamSettings.SEGMENT_DURATION_OPTIONS_SECONDS
        val current = _uiState.value.settings.segmentDurationSeconds
        val idx = options.indexOf(current).takeIf { it >= 0 } ?: 1
        val next = options[(idx + 1) % options.size]
        setSegmentDurationSeconds(next)
        val label = com.example.data.preferences.DashcamSettings.formatSegmentOptionLabel(next)
        showSnackbar("Tempo de gravação alterado para $label.")
    }

    fun setCaptureResolution(resolution: CaptureResolution) {
        viewModelScope.launch { settingsRepo.setCaptureResolution(resolution) }
    }

    fun cycleCaptureResolution() {
        val options = CaptureResolution.entries
        val current = _uiState.value.settings.captureResolution
        val idx = options.indexOf(current).takeIf { it >= 0 } ?: 1
        val next = options[(idx + 1) % options.size]
        setCaptureResolution(next)
        showSnackbar("Resolução alterada para ${next.label}.")
    }

    fun setStorageLimitMb(limitMb: Int) {
        viewModelScope.launch {
            settingsRepo.setStorageLimitMb(limitMb)
            videoRepo.enforceStorageQuota(limitMb.toLong() * 1024L * 1024L)
        }
    }

    fun setAutoLockEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoLockEnabled(enabled) }
    }

    fun applySensitivityPreset(preset: SensitivityPreset) {
        viewModelScope.launch {
            settingsRepo.setThresholds(preset.impactThresholdG, preset.brakeThresholdG)
        }
    }

    fun setImpactThreshold(impactG: Float) {
        val derivedBrake = (impactG * 0.54f).coerceIn(0.6f, 2.8f)
        viewModelScope.launch { settingsRepo.setThresholds(impactG, derivedBrake) }
    }

    fun resetSensorPeak() {
        sensorMonitor.resetPeak()
    }

    fun setAudioEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAudioEnabled(enabled) }
    }

    fun setAutoStartRecording(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoStartRecording(enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun triggerHapticFeedback(strong: Boolean) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (strong) {
                    vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 70, 180), -1))
                } else {
                    vibrator.vibrate(VibrationEffect.createOneShot(90, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (strong) 250L else 90L)
            }
        } catch (_: Exception) {
        }
    }

    private fun computeStorageStats(clips: List<VideoClipEntity>, limitBytes: Long): StorageStats {
        val protectedClips = clips.filter { it.isProtected }
        val protectedBytes = protectedClips.sumOf { it.sizeBytes }
        val loopBytes = clips.filterNot { it.isProtected }.sumOf { it.sizeBytes }
        return StorageStats(
            totalUsedBytes = protectedBytes + loopBytes,
            protectedBytes = protectedBytes,
            loopBytes = loopBytes,
            limitBytes = limitBytes,
            deviceFreeBytes = storageManager.getDeviceFreeBytes(),
            totalClips = clips.size,
            criticalClips = protectedClips.size,
        )
    }

    private fun groupClips(clips: List<VideoClipEntity>, filter: GalleryFilter): List<DateClipGroup> {
        val filtered = when (filter) {
            GalleryFilter.ALL -> clips
            GalleryFilter.CRITICAL -> clips.filter { it.isProtected || it.parsedEventType.isCritical }
            GalleryFilter.LOOP -> clips.filter { !it.isProtected }
            GalleryFilter.PRIMARY -> clips.filter { it.parsedRole == CameraRole.PRIMARY }
            GalleryFilter.REAR -> clips.filter { it.parsedRole == CameraRole.REAR }
        }
        if (filtered.isEmpty()) return emptyList()

        val todayKey = dateKeyFormat.format(Date())
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayKey = dateKeyFormat.format(cal.time)

        return filtered
            .groupBy { dateKeyFormat.format(Date(it.startedAtMs)) }
            .entries
            .sortedByDescending { it.key }
            .map { (key, list) ->
                val sampleTime = list.first().startedAtMs
                val label = when (key) {
                    todayKey -> app.getString(R.string.date_today)
                    yesterdayKey -> app.getString(R.string.date_yesterday)
                    else -> displayDateFormat.format(Date(sampleTime))
                }
                DateClipGroup(
                    dateKey = key,
                    label = label,
                    timestampMs = sampleTime,
                    clips = list.sortedByDescending { it.startedAtMs },
                )
            }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        bannerJob?.cancel()
        stopEspCamStream(CameraRole.PRIMARY)
        stopEspCamStream(CameraRole.REAR)
        cameraXController.unbind()
        sensorMonitor.stop()
    }
}
