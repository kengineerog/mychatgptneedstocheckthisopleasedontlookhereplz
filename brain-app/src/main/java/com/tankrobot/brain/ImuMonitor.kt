package com.tankrobot.brain

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** Phone orientation relative to a user-recorded chassis-forward mounting reference. */
class ImuMonitor(context: Context) : SensorEventListener {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotation = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyro = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val prefs = appContext.getSharedPreferences("imu_mount", Context.MODE_PRIVATE)
    private val started = AtomicBoolean(false)

    @Volatile private var rawYaw = 0f
    @Volatile private var rawPitch = 0f
    @Volatile private var rawRoll = 0f
    @Volatile private var yawOffset = prefs.getFloat("yaw", 0f)
    @Volatile private var pitchOffset = prefs.getFloat("pitch", 0f)
    @Volatile private var rollOffset = prefs.getFloat("roll", 0f)
    @Volatile private var hasOrientation = false
    @Volatile private var gyroX = 0f
    @Volatile private var gyroY = 0f
    @Volatile private var gyroZ = 0f
    @Volatile private var gyroSamples = 0
    @Volatile private var startupCalibrated = false
    @Volatile private var collectingStartup = false
    private var startupCount = 0
    private var startupSumX = 0.0
    private var startupSumY = 0.0
    private var startupSumZ = 0.0
    @Volatile private var gyroBiasX = prefs.getFloat("gyroBiasX", 0f)
    @Volatile private var gyroBiasY = prefs.getFloat("gyroBiasY", 0f)
    @Volatile private var gyroBiasZ = prefs.getFloat("gyroBiasZ", 0f)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        rotation?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        gyro?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        beginStartupCalibration()
    }

    @Synchronized fun beginStartupCalibration() {
        startupCount = 0; startupSumX = 0.0; startupSumY = 0.0; startupSumZ = 0.0
        collectingStartup = true; startupCalibrated = false
    }

    @Synchronized fun finishStartupCalibration(): Boolean {
        collectingStartup = false
        if (startupCount < 20) return false
        gyroBiasX = (startupSumX / startupCount).toFloat()
        gyroBiasY = (startupSumY / startupCount).toFloat()
        gyroBiasZ = (startupSumZ / startupCount).toFloat()
        prefs.edit().putFloat("gyroBiasX", gyroBiasX).putFloat("gyroBiasY", gyroBiasY)
            .putFloat("gyroBiasZ", gyroBiasZ).apply()
        startupCalibrated = true
        return true
    }

    fun stop() {
        if (started.compareAndSet(true, false)) manager.unregisterListener(this)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                val matrix = FloatArray(9)
                val angles = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                SensorManager.getOrientation(matrix, angles)
                rawYaw = Math.toDegrees(angles[0].toDouble()).toFloat()
                rawPitch = Math.toDegrees(angles[1].toDouble()).toFloat()
                rawRoll = Math.toDegrees(angles[2].toDouble()).toFloat()
                hasOrientation = true
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (event.values.size >= 3) {
                    gyroX = event.values[0] - gyroBiasX
                    gyroY = event.values[1] - gyroBiasY
                    gyroZ = event.values[2] - gyroBiasZ
                    gyroSamples++
                    if (collectingStartup) {
                        startupSumX += event.values[0]; startupSumY += event.values[1]; startupSumZ += event.values[2]
                        startupCount++
                    }
                }
            }
        }
    }

    /** Capture the current mounted phone orientation as the chassis reference. */
    @Synchronized fun calibrateMount(): Boolean {
        if (!hasOrientation) return false
        yawOffset = rawYaw
        pitchOffset = rawPitch
        rollOffset = rawRoll
        prefs.edit()
            .putFloat("yaw", yawOffset)
            .putFloat("pitch", pitchOffset)
            .putFloat("roll", rollOffset)
            .putBoolean("calibrated", true)
            .apply()
        return true
    }

    fun isCalibrated(): Boolean = prefs.getBoolean("calibrated", false)

    fun snapshot(): JSONObject {
        val y = wrapDegrees(rawYaw - yawOffset)
        return JSONObject()
            .put("available", rotation != null && hasOrientation)
            .put("calibrated", isCalibrated())
            .put("yawDeg", round2(y))
            .put("pitchDeltaDeg", round2(rawPitch - pitchOffset))
            .put("rollDeltaDeg", round2(rawRoll - rollOffset))
            .put("gyroAvailable", gyro != null)
            .put("gyroXRadS", round2(gyroX))
            .put("gyroYRadS", round2(gyroY))
            .put("gyroZRadS", round2(gyroZ))
            .put("gyroSamples", gyroSamples)
            .put("startupBiasCalibrated", startupCalibrated)
            .put("gyroBiasXRadS", round2(gyroBiasX))
            .put("gyroBiasYRadS", round2(gyroBiasY))
            .put("gyroBiasZRadS", round2(gyroBiasZ))
    }

    private fun round2(value: Float): Double = (value * 100f).roundToInt() / 100.0
    private fun wrapDegrees(value: Float): Float {
        var v = value
        while (v > 180f) v -= 360f
        while (v < -180f) v += 360f
        return v
    }
}
