package com.tankrobot.brain

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/** Perceptual keyframe matcher for human-supervised visual route guidance; it is not SLAM or odometry. */
object VisualRouteGuide {
    data class Match(val found: Boolean, val camera: String, val timestampMs: Long, val distanceBits: Int, val totalKeyframes: Int)

    fun signature(jpeg: ByteArray): String? {
        val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
        val small = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
        val pixels = IntArray(72); small.getPixels(pixels, 0, 9, 0, 0, 9, 8)
        var bits = 0L; var idx = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            val a = pixels[y * 9 + x]; val b = pixels[y * 9 + x + 1]
            val la = (((a shr 16) and 255) * 299 + ((a shr 8) and 255) * 587 + (a and 255) * 114) / 1000
            val lb = (((b shr 16) and 255) * 299 + ((b shr 8) and 255) * 587 + (b and 255) * 114) / 1000
            if (la > lb) bits = bits or (1L shl idx)
            idx++
        }
        if (small !== bitmap) small.recycle(); bitmap.recycle()
        return java.lang.Long.toUnsignedString(bits, 16).padStart(16, '0')
    }

    fun recordKeyframe(routeFile: File?, camera: String, jpeg: ByteArray, timestampMs: Long): JSONObject? {
        val sig = signature(jpeg) ?: return null
        return JSONObject().put("kind", "visual_keyframe").put("camera", camera)
            .put("timestampMs", timestampMs).put("dhash64", sig)
    }

    fun findBest(route: File, camera: String, currentJpeg: ByteArray): Match {
        val current = signature(currentJpeg)?.let { parseUnsignedHex(it) } ?: return Match(false, camera, 0L, 64, 0)
        var best = 65; var bestTime = 0L; var count = 0
        try {
            route.forEachLine { line ->
                val o = try { JSONObject(line) } catch (_: Exception) { null } ?: return@forEachLine
                if (o.optString("kind") != "visual_keyframe" || o.optString("camera") != camera) return@forEachLine
                val candidate = parseUnsignedHex(o.optString("dhash64")) ?: return@forEachLine
                count++
                val distance = java.lang.Long.bitCount(current xor candidate)
                if (distance < best) { best = distance; bestTime = o.optLong("timestampMs") }
            }
        } catch (_: Exception) { }
        return Match(count > 0, camera, bestTime, if (best <= 64) best else 64, count)
    }

    private fun parseUnsignedHex(value: String): Long? = try { java.lang.Long.parseUnsignedLong(value, 16) } catch (_: Exception) { null }
}
