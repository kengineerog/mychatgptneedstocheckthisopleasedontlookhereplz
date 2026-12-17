package com.tankrobot.brain

import android.content.Context
import org.json.JSONObject
import kotlin.math.roundToInt

/** Persistent manual left/right trim; this is not encoder-based calibration. */
class DriveCalibration(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("drivetrain_calibration", Context.MODE_PRIVATE)
    @Volatile private var physicalRightGain = prefs.getFloat("physicalRightGain", 1.0f).coerceIn(0.80f, 1.20f)
    @Volatile private var physicalLeftGain = prefs.getFloat("physicalLeftGain", 1.0f).coerceIn(0.80f, 1.20f)

    @Synchronized fun setGains(right: Float, left: Float) {
        physicalRightGain = right.coerceIn(0.80f, 1.20f)
        physicalLeftGain = left.coerceIn(0.80f, 1.20f)
        prefs.edit().putFloat("physicalRightGain", physicalRightGain)
            .putFloat("physicalLeftGain", physicalLeftGain).apply()
    }

    fun apply(physicalRight: Int, physicalLeft: Int): Pair<Int, Int> {
        val right = (physicalRight * physicalRightGain).roundToInt().coerceIn(-120, 120)
        val left = (physicalLeft * physicalLeftGain).roundToInt().coerceIn(-120, 120)
        return Pair(right, left)
    }

    fun snapshot() = JSONObject()
        .put("physicalRightGain", physicalRightGain.toDouble())
        .put("physicalLeftGain", physicalLeftGain.toDouble())
        .put("encoderBased", false)
        .put("note", "Manual trim only; no encoder feedback installed")
}
