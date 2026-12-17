package com.tankrobot.brain

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/** Last compressed preview frame per camera. Frames are downscaled before storage/relay. */
object CameraFrameStore {
    data class Frame(val jpeg: ByteArray, val timestampMs: Long)
    private val frames = ConcurrentHashMap<String, Frame>()

    fun publish(name: String, bitmap: Bitmap) {
        val target = Bitmap.createScaledBitmap(bitmap, 320, 240, true)
        val out = ByteArrayOutputStream(32 * 1024)
        try {
            target.compress(Bitmap.CompressFormat.JPEG, 52, out)
            frames[name] = Frame(out.toByteArray(), System.currentTimeMillis())
        } finally {
            if (target !== bitmap) target.recycle()
        }
    }

    fun snapshot(name: String): Frame? = frames[name]
    fun available(name: String): Boolean = frames.containsKey(name)
    fun clear() = frames.clear()
}
