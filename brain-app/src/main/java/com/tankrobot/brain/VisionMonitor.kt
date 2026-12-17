package com.tankrobot.brain

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Samples latest preview frames, runs YOLO in one worker, publishes results. */
class VisionMonitor(context: Context, private val onResult: (JSONObject) -> Unit) {
    private val modelFile = File(context.getExternalFilesDir(null) ?: context.filesDir, "models/yolo26n.tflite")
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val active = AtomicBoolean(false)
    @Volatile private var engine: Yolo26LiteRtEngine? = null
    @Volatile private var latest = JSONObject().put("running", false).put("message", "YOLO disabled")
    private var lastFront = 0L
    private var lastRear = 0L

    fun start(): Boolean {
        if (!modelFile.exists() || modelFile.length() < 1_000_000L) {
            latest = JSONObject().put("running", false).put("message", "Install models/yolo26n.tflite first")
            onResult(latest); return false
        }
        if (!active.compareAndSet(false, true)) return true
        worker.execute {
            try {
                val runtime = Yolo26LiteRtEngine(modelFile)
                val backend = runtime.load()
                engine = runtime
                latest = JSONObject().put("running", true).put("message", "YOLO26n active").put("backend", backend)
                onResult(latest)
                worker.scheduleWithFixedDelay({ inferLatest() }, 0, 125, TimeUnit.MILLISECONDS)
            } catch (e: Exception) {
                active.set(false)
                latest = JSONObject().put("running", false).put("message", "YOLO failed to load: ${e.message}")
                onResult(latest)
            }
        }
        return true
    }

    private fun inferLatest() {
        if (!active.get()) return
        val runtime = engine ?: return
        val candidates = listOfNotNull(
            CameraFrameStore.snapshot("rear")?.let { Triple("rear", it.timestampMs, it.jpeg) },
            CameraFrameStore.snapshot("front")?.let { Triple("front", it.timestampMs, it.jpeg) }
        ).sortedBy { it.second }
        val next = candidates.firstOrNull { (name, timestamp, _) ->
            if (name == "front") timestamp > lastFront else timestamp > lastRear
        } ?: return
        try {
            val result = runtime.inferJpeg(next.third)
            if (next.first == "front") lastFront = next.second else lastRear = next.second
            latest = runtime.toJson(result, next.first).put("running", true).put("timestampMs", System.currentTimeMillis())
            onResult(latest)
        } catch (e: Exception) {
            latest = JSONObject().put("running", true).put("error", e.message ?: "inference error")
            onResult(latest)
        }
    }

    fun status(): JSONObject = JSONObject(latest.toString())
    fun stop() {
        active.set(false)
        worker.execute { try { engine?.close() } catch (_: Exception) { }; engine = null }
    }
}
