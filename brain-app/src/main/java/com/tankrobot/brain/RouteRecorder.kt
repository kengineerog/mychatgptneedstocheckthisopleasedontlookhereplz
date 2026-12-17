package com.tankrobot.brain

import android.content.Context
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Stores observations and operator commands for later analysis. It is NOT odometry. */
class RouteRecorder(context: Context) {
    private val routesDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "routes")
    @Volatile private var writer: BufferedWriter? = null
    @Volatile private var activeFile: File? = null
    @Volatile private var lastDrive = JSONObject()

    @Synchronized fun start(name: String = "route"): File {
        stop()
        routesDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safe = name.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "route" }
        val file = File(routesDir, "${safe}_${stamp}.jsonl")
        writer = BufferedWriter(FileWriter(file, true))
        activeFile = file
        append(JSONObject().put("kind", "route_start").put("timestampMs", System.currentTimeMillis())
            .put("note", "IMU and command log only; no wheel-distance measurement"))
        return file
    }

    @Synchronized fun stop(): File? {
        val old = activeFile
        try { writer?.flush(); writer?.close() } catch (_: Exception) { }
        writer = null
        activeFile = null
        return old
    }

    @Synchronized fun recordDrive(physicalRight: Int, physicalLeft: Int) {
        lastDrive = JSONObject().put("physicalRight", physicalRight).put("physicalLeft", physicalLeft)
        if (writer != null) append(JSONObject().put("kind", "drive_command")
            .put("timestampMs", System.currentTimeMillis()).put("drive", lastDrive))
    }

    @Synchronized fun recordImu(imu: JSONObject) {
        if (writer != null) append(JSONObject().put("kind", "imu_sample")
            .put("timestampMs", System.currentTimeMillis()).put("imu", imu).put("lastDrive", lastDrive))
    }

    @Synchronized fun recordVisualKeyframe(camera: String, jpeg: ByteArray, timestampMs: Long) {
        if (writer == null) return
        val row = VisualRouteGuide.recordKeyframe(activeFile, camera, jpeg, timestampMs) ?: return
        row.put("lastDrive", JSONObject(lastDrive.toString()))
        append(row)
    }

    fun latestRoute(): File? = listRoutes().firstOrNull()

    fun routeVisualMatch(camera: String, jpeg: ByteArray): VisualRouteGuide.Match? {
        val file = latestRoute() ?: return null
        return VisualRouteGuide.findBest(file, camera, jpeg)
    }

    @Synchronized private fun append(value: JSONObject) {
        try { writer?.apply { write(value.toString()); newLine(); flush() } } catch (_: Exception) { }
    }

    fun isRecording(): Boolean = writer != null
    fun listRoutes(): List<File> = routesDir.listFiles { f -> f.isFile && f.extension == "jsonl" }
        ?.sortedByDescending { it.lastModified() } ?: emptyList()
}
