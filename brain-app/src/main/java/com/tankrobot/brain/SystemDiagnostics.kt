package com.tankrobot.brain

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import org.json.JSONObject

object SystemDiagnostics {
    fun snapshot(context: Context): JSONObject {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo(); am.getMemoryInfo(mem)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100.0 / scale else -1.0
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= 29) pm.currentThermalStatus else -1
        return JSONObject().put("sdk", Build.VERSION.SDK_INT).put("device", Build.DEVICE)
            .put("processors", Runtime.getRuntime().availableProcessors())
            .put("heapUsedMb", (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024))
            .put("heapMaxMb", Runtime.getRuntime().maxMemory() / (1024 * 1024))
            .put("systemAvailableRamMb", mem.availMem / (1024 * 1024))
            .put("systemLowMemory", mem.lowMemory).put("batteryPercent", pct)
            .put("batteryTemperatureC", (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1) / 10.0)
            .put("thermalStatus", thermal).put("powerSaveMode", pm.isPowerSaveMode)
    }
}
