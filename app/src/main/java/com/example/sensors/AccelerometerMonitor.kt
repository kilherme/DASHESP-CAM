package com.example.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import com.example.data.model.EventType
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

data class AccelerometerReading(
    val currentG: Float = 0f,
    val peakSessionG: Float = 0f,
    val xG: Float = 0f,
    val yG: Float = 0f,
    val zG: Float = 0f,
    val waveform: List<Float> = List(WAVEFORM_POINTS) { 0f },
    val isAvailable: Boolean = true,
) {
    companion object {
        const val WAVEFORM_POINTS = 48
    }
}

data class SensorTriggerEvent(
    val eventType: EventType,
    val peakG: Float,
    val timestampMs: Long = System.currentTimeMillis(),
)

class AccelerometerMonitor(context: Context) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)

    private val linearSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val rawAccelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val activeSensor: Sensor? = linearSensor ?: rawAccelerometer
    private val usingLinearSensor: Boolean = linearSensor != null

    private val gravity = FloatArray(3)
    private val waveformBuffer = ArrayDeque<Float>(AccelerometerReading.WAVEFORM_POINTS).apply {
        repeat(AccelerometerReading.WAVEFORM_POINTS) { addLast(0f) }
    }

    private var isListening = false
    private var lastTriggerMs = 0L
    private var lastUiEmitMs = 0L
    private var sessionPeakG = 0f

    @Volatile
    var autoLockEnabled: Boolean = true

    @Volatile
    var impactThresholdG: Float = 2.4f

    @Volatile
    var brakeThresholdG: Float = 1.3f

    private val _reading = MutableStateFlow(
        AccelerometerReading(isAvailable = activeSensor != null)
    )
    val reading: StateFlow<AccelerometerReading> = _reading.asStateFlow()

    private val _triggers = MutableSharedFlow<SensorTriggerEvent>(extraBufferCapacity = 8)
    val triggers: SharedFlow<SensorTriggerEvent> = _triggers.asSharedFlow()

    val isAvailable: Boolean
        get() = activeSensor != null

    fun start() {
        if (isListening || activeSensor == null) return
        sensorManager.registerListener(this, activeSensor, SensorManager.SENSOR_DELAY_GAME)
        isListening = true
    }

    fun stop() {
        if (!isListening) return
        sensorManager.unregisterListener(this)
        isListening = false
    }

    fun resetPeak() {
        sessionPeakG = 0f
        _reading.value = _reading.value.copy(peakSessionG = 0f)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rawX: Float
        val rawY: Float
        val rawZ: Float

        if (usingLinearSensor) {
            rawX = event.values[0]
            rawY = event.values[1]
            rawZ = event.values[2]
        } else {
            val alpha = 0.8f
            gravity[0] = alpha * gravity[0] + (1f - alpha) * event.values[0]
            gravity[1] = alpha * gravity[1] + (1f - alpha) * event.values[1]
            gravity[2] = alpha * gravity[2] + (1f - alpha) * event.values[2]
            rawX = event.values[0] - gravity[0]
            rawY = event.values[1] - gravity[1]
            rawZ = event.values[2] - gravity[2]
        }

        val (xMs2, yMs2, zMs2) = remapAxesForDisplay(rawX, rawY, rawZ)
        val xG = xMs2 / GRAVITY_MS2
        val yG = yMs2 / GRAVITY_MS2
        val zG = zMs2 / GRAVITY_MS2
        val magnitudeG = sqrt(xG * xG + yG * yG + zG * zG)

        if (magnitudeG > sessionPeakG) {
            sessionPeakG = magnitudeG
        }

        val now = System.currentTimeMillis()
        if (autoLockEnabled && now - lastTriggerMs > TRIGGER_COOLDOWN_MS) {
            val lateralOrTotalImpact = magnitudeG >= impactThresholdG
            // Longitudinal/forward axis deceleration (Z when phone is mounted upright on windshield, Y when flat)
            val brakingMagnitude = maxOf(abs(zG), abs(yG))
            val isHardBrake = brakingMagnitude >= brakeThresholdG && magnitudeG < impactThresholdG

            if (lateralOrTotalImpact) {
                lastTriggerMs = now
                _triggers.tryEmit(
                    SensorTriggerEvent(
                        eventType = EventType.IMPACT,
                        peakG = magnitudeG,
                        timestampMs = now
                    )
                )
            } else if (isHardBrake && brakingMagnitude >= brakeThresholdG) {
                lastTriggerMs = now
                _triggers.tryEmit(
                    SensorTriggerEvent(
                        eventType = EventType.HARD_BRAKE,
                        peakG = magnitudeG,
                        timestampMs = now
                    )
                )
            }
        }

        // Throttle UI updates (~15 Hz) to keep Compose silky smooth while recording video
        if (now - lastUiEmitMs >= UI_EMIT_INTERVAL_MS) {
            lastUiEmitMs = now
            if (waveformBuffer.size >= AccelerometerReading.WAVEFORM_POINTS) {
                waveformBuffer.removeFirst()
            }
            waveformBuffer.addLast(magnitudeG)
            _reading.value = AccelerometerReading(
                currentG = magnitudeG,
                peakSessionG = sessionPeakG,
                xG = xG,
                yG = yG,
                zG = zG,
                waveform = waveformBuffer.toList(),
                isAvailable = true
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // No-op
    }

    private fun remapAxesForDisplay(x: Float, y: Float, z: Float): Triple<Float, Float, Float> {
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
            ?: Surface.ROTATION_0
        return when (rotation) {
            Surface.ROTATION_90 -> Triple(-y, x, z)
            Surface.ROTATION_180 -> Triple(-x, -y, z)
            Surface.ROTATION_270 -> Triple(y, -x, z)
            else -> Triple(x, y, z)
        }
    }

    companion object {
        private const val GRAVITY_MS2 = 9.80665f
        private const val UI_EMIT_INTERVAL_MS = 65L
        private const val TRIGGER_COOLDOWN_MS = 6000L
    }
}
