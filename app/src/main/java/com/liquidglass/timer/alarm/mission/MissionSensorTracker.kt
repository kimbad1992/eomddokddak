package com.liquidglass.timer.alarm.mission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlin.math.sqrt

/**
 * Dual-mode step detector for the "일어나서 걷기" wake-up mission.
 * Uses hardware TYPE_STEP_DETECTOR when available & permitted, and falls back
 * seamlessly to a filtered 3-axis accelerometer gait detector.
 */
class StepMissionTracker(
    context: Context,
    private val onStepDetected: () -> Unit
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(SensorManager::class.java)
    private var activeSensor: Sensor? = null
    private var usingHardwareStepSensor = false

    // Filtered accelerometer gait state
    private var smoothedGravity = SensorManager.GRAVITY_EARTH
    private var lastStepRealtimeMs = 0L
    private var armedForPeak = true

    fun start(): Boolean {
        stop()
        val sm = sensorManager ?: return false

        val hasActivityPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED

        val stepDetector = if (hasActivityPermission) {
            sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        } else {
            null
        }

        if (stepDetector != null) {
            usingHardwareStepSensor = true
            activeSensor = stepDetector
            if (sm.registerListener(this, stepDetector, SensorManager.SENSOR_DELAY_UI)) {
                return true
            }
            // Hardware step sensor registration failed — fall back to accelerometer
            sm.unregisterListener(this)
            activeSensor = null
        }

        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        usingHardwareStepSensor = false
        activeSensor = accel
        smoothedGravity = SensorManager.GRAVITY_EARTH
        lastStepRealtimeMs = 0L
        armedForPeak = true
        return sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        activeSensor = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (usingHardwareStepSensor) {
            if (event.sensor.type == Sensor.TYPE_STEP_DETECTOR) {
                onStepDetected()
            }
            return
        }

        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = sqrt(x * x + y * y + z * z)
        smoothedGravity = 0.88f * smoothedGravity + 0.12f * magnitude
        val delta = magnitude - smoothedGravity

        val now = SystemClock.elapsedRealtime()
        if (armedForPeak && delta > STEP_PEAK_THRESHOLD && (now - lastStepRealtimeMs) >= MIN_STEP_GAP_MS) {
            armedForPeak = false
            lastStepRealtimeMs = now
            onStepDetected()
        } else if (!armedForPeak && delta < STEP_RESET_THRESHOLD) {
            armedForPeak = true
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val STEP_PEAK_THRESHOLD = 2.15f
        private const val STEP_RESET_THRESHOLD = 0.55f
        private const val MIN_STEP_GAP_MS = 340L
    }
}

/**
 * Accelerometer shake detector for the "흔들기" wake-up mission.
 */
class ShakeMissionTracker(
    context: Context,
    private val onShakeDetected: () -> Unit
) : SensorEventListener {

    private val sensorManager = context.applicationContext.getSystemService(SensorManager::class.java)
    private var lastShakeRealtimeMs = 0L

    fun start(): Boolean {
        stop()
        val sm = sensorManager ?: return false
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        lastShakeRealtimeMs = 0L
        return sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = sqrt(x * x + y * y + z * z)
        val netAccel = kotlin.math.abs(magnitude - SensorManager.GRAVITY_EARTH)

        val now = SystemClock.elapsedRealtime()
        if (netAccel >= SHAKE_THRESHOLD && (now - lastShakeRealtimeMs) >= MIN_SHAKE_GAP_MS) {
            lastShakeRealtimeMs = now
            onShakeDetected()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val SHAKE_THRESHOLD = 11.5f
        private const val MIN_SHAKE_GAP_MS = 210L
    }
}
