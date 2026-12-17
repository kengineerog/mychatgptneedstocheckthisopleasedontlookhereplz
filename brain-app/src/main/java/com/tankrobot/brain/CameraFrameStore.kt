package com.tankrobot.brain

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/**
 * Stores clean camera frames and separately composes YOLO annotations for the MJPEG
 * output. The camera capture/preview path never receives or stores drawn-on pixels.
 */
object CameraFrameStore {
    data class Frame(val jpeg: ByteArray, val timestampMs: Long)

    private data class OverlayState(
        val detections: List<Yolo26LiteRtEngine.Detection>,
        val updatedAtMs: Long,
        val revision: Long
    )
    private data class CachedOverlay(
        val frameTimestampMs: Long,
        val overlayRevision: Long,
        val frame: Frame
    )

    private val frames = ConcurrentHashMap<String, Frame>()
    private val overlays = ConcurrentHashMap<String, OverlayState>()
    private val overlayCache = ConcurrentHashMap<String, CachedOverlay>()
    private val overlayRevision = AtomicLong(0L)

    fun publish(name: String, bitmap: Bitmap) {
        val target = Bitmap.createScaledBitmap(bitmap, 320, 240, true)
        val out = ByteArrayOutputStream(32 * 1024)
        try {
            target.compress(Bitmap.CompressFormat.JPEG, 52, out)
            frames[name] = Frame(out.toByteArray(), System.currentTimeMillis())
            overlayCache.remove(name)
        } finally {
            if (target !== bitmap) target.recycle()
        }
    }

    /** Store the latest inference result for this camera; boxes use normalized 0..1 coordinates. */
    fun setDetections(name: String, detections: List<Yolo26LiteRtEngine.Detection>) {
        overlays[name] = OverlayState(detections.toList(), System.currentTimeMillis(), overlayRevision.incrementAndGet())
        overlayCache.remove(name)
    }

    /** The raw, unmodified camera frame, used by inference and route recording. */
    fun snapshot(name: String): Frame? = frames[name]

    /**
     * A cached MJPEG-only composition. Stale boxes automatically disappear if inference
     * stops or the camera stream is no longer receiving detections.
     */
    fun snapshotForStream(name: String): Frame? {
        val source = frames[name] ?: return null
        val state = overlays[name] ?: return source
        if (state.detections.isEmpty() || System.currentTimeMillis() - state.updatedAtMs > 2200L) {
            return source
        }
        val cached = overlayCache[name]
        if (cached != null && cached.frameTimestampMs == source.timestampMs &&
            cached.overlayRevision == state.revision) return cached.frame

        val decodeOptions = BitmapFactory.Options().apply { inMutable = true }
        val bitmap = BitmapFactory.decodeByteArray(source.jpeg, 0, source.jpeg.size, decodeOptions) ?: return source
        try {
            val canvas = Canvas(bitmap)
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(38, 230, 172)
                style = Paint.Style.STROKE
                strokeWidth = max(2f, bitmap.width / 160f)
            }
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = max(11f, bitmap.width / 25f)
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(220, 5, 18, 25)
                style = Paint.Style.FILL
            }
            val padding = max(3f, bitmap.width / 100f)

            state.detections.take(30).forEach { detection ->
                val left = (detection.left * bitmap.width).coerceIn(0f, bitmap.width.toFloat())
                val top = (detection.top * bitmap.height).coerceIn(0f, bitmap.height.toFloat())
                val right = (detection.right * bitmap.width).coerceIn(0f, bitmap.width.toFloat())
                val bottom = (detection.bottom * bitmap.height).coerceIn(0f, bitmap.height.toFloat())
                if (right <= left || bottom <= top) return@forEach

                val bounds = RectF(left, top, right, bottom)
                canvas.drawRect(bounds, boxPaint)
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
            bitmap.compress(Bitmap.CompressFormat.JPEG, 78, out)
            val result = Frame(out.toByteArray(), source.timestampMs)
            overlayCache[name] = CachedOverlay(source.timestampMs, state.revision, result)
            return result
        } finally {
            bitmap.recycle()
        }
    }

    fun available(name: String): Boolean = frames.containsKey(name)

    fun clearDetections() {
        overlays.clear()
        overlayCache.clear()
    }

    fun clear() {
        frames.clear()
        clearDetections()
    }
}
