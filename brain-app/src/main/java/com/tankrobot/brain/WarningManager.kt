package com.tankrobot.brain

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

/** Approved warning display and a slow flashlight pulse (1 s on / 1 s off, 10 s max). */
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
            if (!active || System.currentTimeMillis() >= deadline) { stop(); return }
            phase = !phase
            setTorch(phase)
            listener?.invoke(message, phase)
            handler.postDelayed(this, 1000L)
        }
    }

    fun showApproved(text: String, useFlashlight: Boolean, onUpdate: (String, Boolean) -> Unit) {
        stop()
        message = text.trim().take(180).ifBlank { "Robot warning" }
        listener = onUpdate
        active = true
        deadline = System.currentTimeMillis() + 10_000L
        listener?.invoke(message, true)
        if (useFlashlight) {
            try {
                val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                torchId = cm.cameraIdList.firstOrNull { id ->
                    cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            } catch (_: Exception) { torchId = null }
            handler.post(pulse)
        }
    }

    private fun setTorch(on: Boolean) {
        try { torchId?.let { (context.getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(it, on) } } catch (_: Exception) { }
    }

    fun stop() {
        active = false
        handler.removeCallbacks(pulse)
        setTorch(false)
        torchId = null
        listener?.invoke(message, false)
    }
}
