package com.tankrobot.brain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/** Phone-side JPEG compression with a clean-frame store and separate YOLO stream overlay. */
object CameraFrameStore {
    data class Frame(val jpeg: ByteArray, val timestampMs: Long)
    private data class OverlayState(val detections: List<Yolo26LiteRtEngine.Detection>, val updatedAtMs: Long, val revision: Long)
    private data class CachedOverlay(val frameTimestampMs: Long, val overlayRevision: Long, val frame: Frame)

    private val frames = ConcurrentHashMap<String, Frame>()
    private val overlays = ConcurrentHashMap<String, OverlayState>()
    private val overlayCache = ConcurrentHashMap<String, CachedOverlay>()
    private val overlayRevision = AtomicLong(0L)
    private val publishedFrames = AtomicLong(0L)

    @Volatile private var targetWidth = 640
    @Volatile private var targetHeight = 480
    @Volatile private var jpegQuality = 72
    @Volatile private var lastFrameBytes = 0
    @Volatile private var smoothedFps = 0.0
    @Volatile private var lastPublishElapsed = 0L

    fun initialize(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences("camera_stream", Context.MODE_PRIVATE)
        applyProfile(prefs.getString("profile", "balanced") ?: "balanced")
    }

    fun setProfile(context: Context, profile: String): JSONObject {
        val safe = profile.lowercase().take(16)
        context.applicationContext.getSharedPreferences("camera_stream", Context.MODE_PRIVATE)
            .edit().putString("profile", safe).apply()
        applyProfile(safe)
        return settings()
    }

    @Synchronized private fun applyProfile(profile: String) {
        when (profile) {
            "economy" -> { targetWidth = 320; targetHeight = 240; jpegQuality = 48 }
            "sharp" -> { targetWidth = 640; targetHeight = 480; jpegQuality = 88 }
            else -> { targetWidth = 640; targetHeight = 480; jpegQuality = 72 }
        }
        overlayCache.clear()
    }

    fun settings(): JSONObject = JSONObject()
        .put("profile", when { targetWidth == 320 -> "economy"; jpegQuality >= 85 -> "sharp"; else -> "balanced" })
        .put("width", targetWidth).put("height", targetHeight).put("jpegQuality", jpegQuality)

    /** Downscale and JPEG-encode on the Redmi before the frame enters the network stream. */
    fun publish(name: String, bitmap: Bitmap) {
        val width = targetWidth
        val height = targetHeight
        val quality = jpegQuality
        val target = if (bitmap.width == width && bitmap.height == height) bitmap
            else Bitmap.createScaledBitmap(bitmap, width, height, true)
        val out = ByteArrayOutputStream(48 * 1024)
        try {
            target.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val bytes = out.toByteArray()
            frames[name] = Frame(bytes, System.currentTimeMillis())
            lastFrameBytes = bytes.size
            publishedFrames.incrementAndGet()
            val now = SystemClock.elapsedRealtime()
            val previous = lastPublishElapsed
            if (previous > 0L && now > previous) {
                val instantaneous = 1000.0 / (now - previous).toDouble()
                smoothedFps = if (smoothedFps <= 0.0) instantaneous else smoothedFps * 0.75 + instantaneous * 0.25
            }
            lastPublishElapsed = now
            overlayCache.remove(name)
        } finally {
            if (target !== bitmap) target.recycle()
        }
    }

    fun setDetections(name: String, detections: List<Yolo26LiteRtEngine.Detection>) {
        overlays[name] = OverlayState(detections.toList(), System.currentTimeMillis(), overlayRevision.incrementAndGet())
        overlayCache.remove(name)
    }

    /** Clean, compressed source frame for inference and route recording. */
    fun snapshot(name: String): Frame? = frames[name]

    fun status(): JSONObject {
        val now = SystemClock.elapsedRealtime()
        val liveFps = if (lastPublishElapsed > 0L && now - lastPublishElapsed <= 1200L) smoothedFps else 0.0
        val rear = frames["rear"]
        val rearAgeMs = rear?.let { (System.currentTimeMillis() - it.timestampMs).coerceAtLeast(0L) } ?: -1L
        val rearLive = rearAgeMs in 0L..1500L
        val front = frames["front"]
        val frontAgeMs = front?.let { (System.currentTimeMillis() - it.timestampMs).coerceAtLeast(0L) } ?: -1L
        val frontLive = frontAgeMs in 0L..1500L
        return settings()
            .put("fps", (liveFps * 10.0).toInt() / 10.0)
            .put("lastFrameBytes", lastFrameBytes)
            .put("estimatedKbps", (lastFrameBytes * liveFps * 8.0 / 1000.0).toInt())
            .put("framesPublished", publishedFrames.get())
            .put("rearAvailable", rear != null)
            .put("rearAgeMs", rearAgeMs)
            .put("rearLive", rearLive)
            .put("frontAvailable", front != null)
            .put("frontAgeMs", frontAgeMs)
            .put("frontLive", frontLive)
    }

    /** Cached MJPEG-only composition; stale boxes disappear when inference stops or goes stale. */
    fun snapshotForStream(name: String): Frame? {
        val source = frames[name] ?: return null
        val state = overlays[name] ?: return source
        if (state.detections.isEmpty() || System.currentTimeMillis() - state.updatedAtMs > 2200L) return source
        val cached = overlayCache[name]
        if (cached != null && cached.frameTimestampMs == source.timestampMs && cached.overlayRevision == state.revision) return cached.frame

        val decodeOptions = BitmapFactory.Options().apply { inMutable = true }
        val bitmap = BitmapFactory.decodeByteArray(source.jpeg, 0, source.jpeg.size, decodeOptions) ?: return source
        try {
            val canvas = Canvas(bitmap)
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(38, 230, 172); style = Paint.Style.STROKE
                strokeWidth = max(2f, bitmap.width / 160f)
            }
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = max(11f, bitmap.width / 25f)
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 5, 18, 25); style = Paint.Style.FILL }
            val padding = max(3f, bitmap.width / 100f)
            state.detections.take(30).forEach { detection ->
                val left = (detection.left * bitmap.width).coerceIn(0f, bitmap.width.toFloat())
                val top = (detection.top * bitmap.height).coerceIn(0f, bitmap.height.toFloat())
                val right = (detection.right * bitmap.width).coerceIn(0f, bitmap.width.toFloat())
                val bottom = (detection.bottom * bitmap.height).coerceIn(0f, bitmap.height.toFloat())
                if (right <= left || bottom <= top) return@forEach
                canvas.drawRect(RectF(left, top, right, bottom), boxPaint)
                val confidence = (detection.confidence * 100f).toInt().coerceIn(0, 100)
                val label = detection.label.take(28) + " " + confidence + "%"
                val textWidth = labelPaint.measureText(label)
                val badgeHeight = labelPaint.textSize + padding * 2f
                val badgeTop = max(0f, top - badgeHeight)
                val badgeRight = min(bitmap.width.toFloat(), left + textWidth + padding * 2f)
                canvas.drawRect(left, badgeTop, badgeRight, badgeTop + badgeHeight, badgePaint)
                canvas.drawText(label, left + padding, badgeTop + badgeHeight - padding, labelPaint)
            }
            val out = ByteArrayOutputStream(source.jpeg.size)
            bitmap.compress(Bitmap.CompressFormat.JPEG, (jpegQuality + 3).coerceIn(45, 92), out)
            val result = Frame(out.toByteArray(), source.timestampMs)
            overlayCache[name] = CachedOverlay(source.timestampMs, state.revision, result)
            return result
        } finally { bitmap.recycle() }
    }

    fun available(name: String): Boolean = frames.containsKey(name)
    fun clearDetections() { overlays.clear(); overlayCache.clear() }
    fun clear() {
        frames.clear(); clearDetections(); lastFrameBytes = 0; smoothedFps = 0.0; lastPublishElapsed = 0L
    }
}
