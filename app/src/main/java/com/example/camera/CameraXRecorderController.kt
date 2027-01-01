package com.example.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.CamcorderProfile
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.DynamicRange
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import com.example.data.model.CaptureResolution
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

data class PhoneBindRequest(
    val role: CameraRole,
    val inputType: CameraInputType,
    val previewView: PreviewView,
    val resolution: CaptureResolution = CaptureResolution.HD_720P,
)

private class FallbackFrameRecorder(
    val role: CameraRole,
    val outputFile: File,
    val resolution: CaptureResolution,
    val onFinalized: (file: File, success: Boolean, durationMs: Long, errorMessage: String?) -> Unit,
) {
    private val lock = Any()
    private val startTimeMs = System.currentTimeMillis()
    private var encoder: Mp4FrameEncoder? = null
    private var stopped = false

    fun onBitmapFrame(bitmap: Bitmap) {
        synchronized(lock) {
            if (stopped) return
            var active = encoder
            if (active == null) {
                val (targetW, targetH) = fitWithinResolution(bitmap.width, bitmap.height, resolution)
                active = Mp4FrameEncoder(
                    outputFile = outputFile,
                    rawWidth = targetW,
                    rawHeight = targetH,
                    fps = 15,
                    bitRate = resolution.bitRate.coerceAtMost(8_000_000),
                )
                if (!active.start()) {
                    return
                }
                encoder = active
            }
            active.encodeFrame(bitmap)
        }
    }

    fun finishAsync(executor: Executor, mainExecutor: Executor) {
        val encoderToFinish: Mp4FrameEncoder?
        val durationMs: Long
        synchronized(lock) {
            if (stopped) return
            stopped = true
            encoderToFinish = encoder
            encoder = null
            durationMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        }
        executor.execute {
            val ok = try {
                encoderToFinish?.finish() == true
            } catch (e: Exception) {
                Log.w("CameraXRecorder", "Fallback MP4 finish failed for $role", e)
                false
            }
            val err = if (!ok && encoderToFinish != null) "Falha ao codificar vídeo" else null
            mainExecutor.execute {
                onFinalized(outputFile, ok, durationMs, err)
            }
        }
    }
}

class CameraXRecorderController(private val context: Context) {

    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)
    private val frameExecutor = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private val videoCaptures = mutableMapOf<CameraRole, VideoCapture<Recorder>>()
    private val activeRecordings = mutableMapOf<CameraRole, Recording>()
    private val fallbackAnalyzers = mutableMapOf<CameraRole, ImageAnalysis>()
    private val fallbackResolutions = mutableMapOf<CameraRole, CaptureResolution>()
    private val activeFallbackRecorders = java.util.concurrent.ConcurrentHashMap<CameraRole, FallbackFrameRecorder>()
    private val boundRoles = mutableSetOf<CameraRole>()

    fun isRoleBound(role: CameraRole): Boolean = role in boundRoles

    fun isRoleRecording(role: CameraRole): Boolean =
        activeRecordings[role] != null || activeFallbackRecorders[role] != null

    fun bind(
        lifecycleOwner: LifecycleOwner,
        requests: List<PhoneBindRequest>,
        onResult: (bound: Set<CameraRole>, warningMessage: String?) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (requests.isEmpty()) {
            unbind()
            onResult(emptySet(), null)
            return
        }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                stopAllRecordings()
                provider.unbindAll()
                videoCaptures.clear()
                fallbackAnalyzers.clear()
                fallbackResolutions.clear()
                boundRoles.clear()

                val uniqueDistinctRequests = requests.distinctBy { it.role }

                if (uniqueDistinctRequests.size == 2 &&
                    uniqueDistinctRequests[0].inputType != uniqueDistinctRequests[1].inputType
                ) {
                    val concurrentPair = findConcurrentPair(provider)
                    if (concurrentPair != null) {
                        val (firstReq, secondReq) = uniqueDistinctRequests
                        val configList = listOfNotNull(
                            buildSingleConfig(lifecycleOwner, firstReq, provider, concurrentPair),
                            buildSingleConfig(lifecycleOwner, secondReq, provider, concurrentPair),
                        )
                        if (configList.size == 2) {
                            provider.bindToLifecycle(configList)
                            boundRoles.add(firstReq.role)
                            boundRoles.add(secondReq.role)
                            onResult(boundRoles.toSet(), null)
                            return@addListener
                        }
                    }

                    // Fallback: hardware does not support simultaneous dual phone lenses
                    val primaryReq = uniqueDistinctRequests.firstOrNull { it.role == CameraRole.PRIMARY }
                        ?: uniqueDistinctRequests.first()
                    bindSingle(lifecycleOwner, provider, primaryReq)
                    onResult(
                        boundRoles.toSet(),
                        "Este aparelho suporta apenas 1 câmera do celular por vez. Use uma ESP32-CAM na segunda câmera."
                    )
                    return@addListener
                }

                // Single phone camera (or duplicate lens fallback to primary)
                val target = uniqueDistinctRequests.firstOrNull { it.role == CameraRole.PRIMARY }
                    ?: uniqueDistinctRequests.first()
                bindSingle(lifecycleOwner, provider, target)
                val warning = if (uniqueDistinctRequests.size == 2) {
                    "Ambas usam a mesma lente do celular. Apenas a Principal ficará ativa."
                } else null
                onResult(boundRoles.toSet(), warning)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind CameraX", e)
                boundRoles.clear()
                videoCaptures.clear()
                fallbackAnalyzers.clear()
                fallbackResolutions.clear()
                onError(e.localizedMessage ?: "Erro ao iniciar câmera do celular")
            }
        }, mainExecutor)
    }

    private fun findConcurrentPair(
        provider: ProcessCameraProvider
    ): List<CameraSelector>? {
        return try {
            provider.availableConcurrentCameraInfos.firstOrNull { infoList ->
                infoList.size >= 2
            }?.let { infoList ->
                listOf(infoList[0].cameraSelector, infoList[1].cameraSelector)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildSingleConfig(
        lifecycleOwner: LifecycleOwner,
        request: PhoneBindRequest,
        provider: ProcessCameraProvider,
        concurrentSelectors: List<CameraSelector>,
    ): ConcurrentCamera.SingleCameraConfig? {
        val preferredFacing = if (request.inputType == CameraInputType.PHONE_FRONT) {
            CameraSelector.LENS_FACING_FRONT
        } else {
            CameraSelector.LENS_FACING_BACK
        }
        val selector = concurrentSelectors.firstOrNull { candidate ->
            try {
                val infos = candidate.filter(provider.availableCameraInfos)
                infos.firstOrNull()?.lensFacing == preferredFacing
            } catch (_: Exception) {
                false
            }
        } ?: return null

        val cameraInfo = resolveCameraInfo(provider, selector)
        val preview = Preview.Builder()
            .build()
            .also { it.surfaceProvider = request.previewView.surfaceProvider }

        val groupBuilder = UseCaseGroup.Builder().addUseCase(preview)
        val videoCapture = createVideoCaptureIfSupported(cameraInfo, request.resolution)
        if (videoCapture != null) {
            videoCaptures[request.role] = videoCapture
            groupBuilder.addUseCase(videoCapture)
        } else {
            val analysis = createFallbackImageAnalysis(request.role)
            fallbackAnalyzers[request.role] = analysis
            fallbackResolutions[request.role] = request.resolution
            groupBuilder.addUseCase(analysis)
        }

        return ConcurrentCamera.SingleCameraConfig(selector, groupBuilder.build(), lifecycleOwner)
    }

    private fun bindSingle(
        lifecycleOwner: LifecycleOwner,
        provider: ProcessCameraProvider,
        request: PhoneBindRequest,
    ) {
        val preferred = if (request.inputType == CameraInputType.PHONE_FRONT) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        val selector = if (provider.hasCamera(preferred)) {
            preferred
        } else if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
            CameraSelector.DEFAULT_BACK_CAMERA
        } else {
            CameraSelector.DEFAULT_FRONT_CAMERA
        }

        val cameraInfo = resolveCameraInfo(provider, selector)
        val preview = Preview.Builder()
            .build()
            .also { it.surfaceProvider = request.previewView.surfaceProvider }

        val videoCapture = createVideoCaptureIfSupported(cameraInfo, request.resolution)
        if (videoCapture != null) {
            try {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, videoCapture)
                videoCaptures[request.role] = videoCapture
                boundRoles.add(request.role)
                return
            } catch (e: Exception) {
                Log.w(TAG, "VideoCapture bind failed, falling back to ImageAnalysis MP4 encoder", e)
                provider.unbindAll()
            }
        }

        val fallbackPreview = Preview.Builder()
            .build()
            .also { it.surfaceProvider = request.previewView.surfaceProvider }
        val analysis = createFallbackImageAnalysis(request.role)
        provider.bindToLifecycle(lifecycleOwner, selector, fallbackPreview, analysis)
        fallbackAnalyzers[request.role] = analysis
        fallbackResolutions[request.role] = request.resolution
        boundRoles.add(request.role)
    }

    private fun resolveCameraInfo(
        provider: ProcessCameraProvider,
        selector: CameraSelector,
    ): CameraInfo? {
        return try {
            selector.filter(provider.availableCameraInfos).firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Checks CamcorderProfile / EncoderProfiles directly via Camera2 interop before creating
     * a CameraX Recorder. Prevents repeated "E/CapabilitiesByQuality: No supported EncoderProfiles"
     * errors on emulators and camera HALs that lack vendor EncoderProfiles.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun hasAnySupportedVideoProfile(cameraInfo: CameraInfo?): Boolean {
        if (cameraInfo == null) return false
        val cameraIdStr = try {
            Camera2CameraInfo.from(cameraInfo).cameraId
        } catch (_: Exception) {
            return false
        }
        val profileQualities = listOf(
            CamcorderProfile.QUALITY_720P,
            CamcorderProfile.QUALITY_1080P,
            CamcorderProfile.QUALITY_480P,
            CamcorderProfile.QUALITY_LOW,
            CamcorderProfile.QUALITY_HIGH,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return profileQualities.any { quality ->
                try {
                    val profiles = CamcorderProfile.getAll(cameraIdStr, quality)
                    profiles?.videoProfiles?.any { it != null } == true
                } catch (_: Exception) {
                    false
                }
            }
        }
        val numericId = cameraIdStr.toIntOrNull() ?: return false
        return profileQualities.any { quality ->
            try {
                @Suppress("DEPRECATION")
                CamcorderProfile.hasProfile(numericId, quality)
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun createVideoCaptureIfSupported(
        cameraInfo: CameraInfo?,
        resolution: CaptureResolution,
    ): VideoCapture<Recorder>? {
        if (!hasAnySupportedVideoProfile(cameraInfo)) {
            Log.i(TAG, "No EncoderProfiles exposed by camera; using ImageAnalysis MP4 fallback")
            return null
        }
        val info = cameraInfo ?: return null
        return try {
            val supportedQualities = Recorder.getVideoCapabilities(info)
                .getSupportedQualities(DynamicRange.SDR)
            if (supportedQualities.isEmpty()) {
                return null
            }
            val (targetQuality, desiredOrder) = when (resolution) {
                CaptureResolution.SD_480P -> Quality.SD to listOf(Quality.SD, Quality.HD, Quality.LOWEST, Quality.FHD, Quality.UHD)
                CaptureResolution.HD_720P -> Quality.HD to listOf(Quality.HD, Quality.SD, Quality.FHD, Quality.LOWEST, Quality.UHD)
                CaptureResolution.FHD_1080P -> Quality.FHD to listOf(Quality.FHD, Quality.HD, Quality.UHD, Quality.SD, Quality.LOWEST)
                CaptureResolution.UHD_4K -> Quality.UHD to listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD, Quality.LOWEST)
            }
            val chosen = desiredOrder.filter { it in supportedQualities }
                .ifEmpty { supportedQualities }

            val qualitySelector = QualitySelector.fromOrderedList(
                chosen,
                FallbackStrategy.lowerQualityOrHigherThan(targetQuality)
            )
            val recorder = Recorder.Builder()
                .setQualitySelector(qualitySelector)
                .build()
            VideoCapture.withOutput(recorder)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to create VideoCapture; falling back to ImageAnalysis MP4 encoder", e)
            null
        }
    }

    private fun createFallbackImageAnalysis(role: CameraRole): ImageAnalysis {
        return ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(frameExecutor) { imageProxy ->
                    try {
                        val recorder = activeFallbackRecorders[role]
                        if (recorder != null) {
                            val rawBitmap = imageProxy.toBitmap()
                            val rotation = imageProxy.imageInfo.rotationDegrees
                            val bitmap = if (rotation != 0) {
                                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                                Bitmap.createBitmap(
                                    rawBitmap,
                                    0,
                                    0,
                                    rawBitmap.width,
                                    rawBitmap.height,
                                    matrix,
                                    true
                                ).also { rawBitmap.recycle() }
                            } else {
                                rawBitmap
                            }
                            recorder.onBitmapFrame(bitmap)
                            bitmap.recycle()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Fallback frame capture error for $role", e)
                    } finally {
                        imageProxy.close()
                    }
                }
            }
    }

    fun unbind() {
        stopAllRecordings()
        fallbackAnalyzers.values.forEach { it.clearAnalyzer() }
        fallbackAnalyzers.clear()
        fallbackResolutions.clear()
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        boundRoles.clear()
        videoCaptures.clear()
    }

    @SuppressLint("MissingPermission")
    fun startSegmentRecording(
        role: CameraRole,
        outputFile: File,
        recordAudio: Boolean,
        onFinalized: (file: File, success: Boolean, durationMs: Long, errorMessage: String?) -> Unit,
    ): Boolean {
        if (role !in boundRoles) return false

        val capture = videoCaptures[role]
        if (capture != null) {
            val outputOptions = FileOutputOptions.Builder(outputFile).build()
            var pending = capture.output.prepareRecording(context, outputOptions)
            if (recordAudio) {
                try {
                    pending = pending.withAudioEnabled()
                } catch (_: SecurityException) {
                    // Gracefully proceed video-only if audio permission is missing
                }
            }

            activeRecordings[role] = pending.start(mainExecutor) { event ->
                when (event) {
                    is VideoRecordEvent.Finalize -> {
                        val durationMs = event.recordingStats.recordedDurationNanos / 1_000_000L
                        val success = !event.hasError() && outputFile.exists() && outputFile.length() > 0L
                        val err = if (event.hasError()) "Código ${event.error}" else null
                        activeRecordings.remove(role)
                        onFinalized(outputFile, success, durationMs, err)
                    }

                    else -> Unit
                }
            }
            return true
        }

        if (role in fallbackAnalyzers) {
            activeFallbackRecorders[role] = FallbackFrameRecorder(
                role = role,
                outputFile = outputFile,
                resolution = fallbackResolutions[role] ?: CaptureResolution.HD_720P,
                onFinalized = onFinalized
            )
            return true
        }

        return false
    }

    fun stopRecording(role: CameraRole) {
        activeRecordings.remove(role)?.let { recording ->
            try {
                recording.stop()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping CameraX recording for $role", e)
            }
        }
        activeFallbackRecorders.remove(role)?.finishAsync(frameExecutor, mainExecutor)
    }

    fun stopAllRecordings() {
        val videoRoles = activeRecordings.keys.toList()
        videoRoles.forEach { stopRecording(it) }
        val fallbackRoles = activeFallbackRecorders.keys.toList()
        fallbackRoles.forEach { stopRecording(it) }
    }

    companion object {
        private const val TAG = "CameraXRecorder"
    }
}

internal fun fitWithinResolution(
    sourceWidth: Int,
    sourceHeight: Int,
    resolution: CaptureResolution,
): Pair<Int, Int> {
    val safeW = sourceWidth.coerceAtLeast(320)
    val safeH = sourceHeight.coerceAtLeast(240)
    val isPortrait = safeH > safeW
    val maxW = if (isPortrait) minOf(resolution.maxWidth, resolution.maxHeight) else maxOf(resolution.maxWidth, resolution.maxHeight)
    val maxH = if (isPortrait) maxOf(resolution.maxWidth, resolution.maxHeight) else minOf(resolution.maxWidth, resolution.maxHeight)
    val scale = minOf(1f, maxW.toFloat() / safeW.toFloat(), maxH.toFloat() / safeH.toFloat())
    val outW = (safeW * scale).toInt().coerceAtLeast(320)
    val outH = (safeH * scale).toInt().coerceAtLeast(240)
    return outW to outH
}
