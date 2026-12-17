package com.tankrobot.brain

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Samples latest preview frames, runs YOLO in one worker, publishes results. */
class VisionMonitor(context: Context, private val onResult: (JSONObject) -> Unit) {
    private val modelFile = File(context.getExternalFilesDir(null) ?: context.filesDir, "models/yolo26n.tflite")
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val active = AtomicBoolean(false)
    private val generation = AtomicLong(0)
    private val lifecycleLock = Any()
    @Volatile private var engine: Yolo26LiteRtEngine? = null
    @Volatile private var inferenceTask: ScheduledFuture<*>? = null
    @Volatile private var closed = false
    @Volatile private var latest = JSONObject().put("running", false).put("message", "YOLO disabled")
    private var lastFront = 0L
    private var lastRear = 0L

    fun start(): Boolean {
        if (!modelFile.exists() || modelFile.length() < 1_000_000L) {
            latest = JSONObject().put("running", false).put("message", "Install models/yolo26n.tflite first")
            onResult(latest)
            return false
        }

        synchronized(lifecycleLock) {
            if (closed) {
                latest = JSONObject().put("running", false).put("message", "YOLO service is closed")
                onResult(latest)
                return false
            }
            if (!active.compareAndSet(false, true)) return true
            CameraFrameStore.clearDetections()
            val runGeneration = generation.incrementAndGet()
            worker.execute { loadAndStart(runGeneration) }
        }
        return true
    }

    private fun loadAndStart(runGeneration: Long) {
        var runtime: Yolo26LiteRtEngine? = null
        try {
            val loadedRuntime = Yolo26LiteRtEngine(modelFile)
            runtime = loadedRuntime
            val backend = loadedRuntime.load()

            synchronized(lifecycleLock) {
                if (closed || !active.get() || generation.get() != runGeneration) {
                    try { loadedRuntime.close() } catch (_: Exception) { }
                    return
                }

                engine = loadedRuntime
                latest = JSONObject().put("running", true).put("message", "YOLO26n active").put("backend", backend)
                onResult(latest)
                inferenceTask = worker.scheduleWithFixedDelay({
                    if (!closed && active.get() && generation.get() == runGeneration) inferLatest(runGeneration)
                }, 0, 125, TimeUnit.MILLISECONDS)
            }
        } catch (e: Exception) {
            try { runtime?.close() } catch (_: Exception) { }
            synchronized(lifecycleLock) {
                if (!closed && generation.get() == runGeneration) {
                    active.set(false)
                    CameraFrameStore.clearDetections()
                    inferenceTask?.cancel(false)
                    inferenceTask = null
                    engine = null
                    latest = JSONObject().put("running", false).put("message", "YOLO failed to load: ${e.message}")
                    onResult(latest)
                }
            }
        }
    }

    private fun inferLatest(runGeneration: Long) {
        if (!active.get() || closed || generation.get() != runGeneration) return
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
            // Stop/restart may happen while native inference is running. Discard any
            // result from the old generation so it cannot repaint stale boxes.
            if (closed || !active.get() || generation.get() != runGeneration) return
            if (next.first == "front") lastFront = next.second else lastRear = next.second
            CameraFrameStore.setDetections(next.first, result.detections)
            latest = runtime.toJson(result, next.first).put("running", true).put("timestampMs", System.currentTimeMillis())
            onResult(latest)
        } catch (e: Exception) {
            latest = JSONObject().put("running", true).put("error", e.message ?: "inference error")
            onResult(latest)
        }
    }

    fun status(): JSONObject = JSONObject(latest.toString())

    fun stop() {
        synchronized(lifecycleLock) {
            if (closed) return
            active.set(false)
            CameraFrameStore.clearDetections()
            generation.incrementAndGet()
            inferenceTask?.cancel(false)
            inferenceTask = null
            worker.execute {
                try { engine?.close() } catch (_: Exception) { }
                engine = null
            }
            latest = JSONObject().put("running", false).put("message", "YOLO stopped")
            onResult(latest)
        }
    }

    /** Permanently releases the worker when the owning Android service is destroyed. */
    fun shutdown() {
        synchronized(lifecycleLock) {
            if (closed) return
            closed = true
            active.set(false)
            generation.incrementAndGet()
            inferenceTask?.cancel(false)
            inferenceTask = null
            worker.execute {
                try { engine?.close() } catch (_: Exception) { }
                engine = null
            }
            worker.shutdown()
        }
    }
}
