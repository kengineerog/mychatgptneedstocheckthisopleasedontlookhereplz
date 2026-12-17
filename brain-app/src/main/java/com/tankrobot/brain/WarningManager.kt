package com.tankrobot.brain

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

/** Approved full-screen warning plus a slow flashlight pulse (1 s on / 1 s off, 10 s max). */
class WarningManager(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var active = false
    private var torchId: String? = null
    private var phase = false
    private var deadline = 0L
    private var message = ""
    private var listener: ((String, Boolean) -> Unit)? = null

    private val pulse = object : Runnable {
        override fun run() {
            if (!active || System.currentTimeMillis() >= deadline) {
                stop()
                return
            }
            phase = !phase
            val hasTorch = torchId != null
            val torchWorked = if (hasTorch) setTorch(phase) else false
            WarningDisplayActivity.setTorchStatus(hasTorch, phase && torchWorked)
            listener?.invoke(message, phase)
            handler.postDelayed(this, 1000L)
        }
    }

    fun showApproved(text: String, useFlashlight: Boolean, onUpdate: (String, Boolean) -> Unit) {
        // Replace an earlier warning without dismissing/recreating the warning Activity.
        active = false
        handler.removeCallbacks(pulse)
        setTorch(false)
        torchId = null

        message = text.trim().take(180).ifBlank { "Robot warning" }
        listener = onUpdate
        active = true
        phase = false
        deadline = System.currentTimeMillis() + 10_000L

        // Bringing this Activity forward pauses CameraPreviewActivity. Its onPause()
        // closes Camera2/Camera1, releasing the camera resource before torch access.
        WarningDisplayActivity.show(context, message)

        if (useFlashlight) {
            try {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                torchId = cm.cameraIdList.firstOrNull { id ->
                    cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            } catch (_: Exception) {
                torchId = null
            }
        }

        WarningDisplayActivity.setTorchStatus(torchId != null, false)
        listener?.invoke(message, true)
        // Allow the camera Activity to pause and release its camera before torch mode starts.
        handler.postDelayed(pulse, 550L)
    }

    private fun setTorch(on: Boolean): Boolean {
        val id = torchId ?: return false
        return try {
            (context.getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(id, on)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun stop() {
        active = false
        handler.removeCallbacks(pulse)
        setTorch(false)
        torchId = null
        WarningDisplayActivity.dismiss()
        listener?.invoke(message, false)
    }
}
