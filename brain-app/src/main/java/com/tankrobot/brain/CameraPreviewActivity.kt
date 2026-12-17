package com.tankrobot.brain

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.util.Range

class CameraPreviewActivity : Activity() {
    private lateinit var cameraManager: CameraManager
    private lateinit var backView: TextureView
    private lateinit var frontView: TextureView
    private lateinit var info: TextView
    private var backId: String? = null
    private var frontId: String? = null
    private var allowedIds: Set<String>? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null

    private val cameraLock = Any()
    private val devices = mutableMapOf<String, CameraDevice>()
    private val sessions = mutableMapOf<String, CameraCaptureSession>()
    private val surfaces = mutableMapOf<String, Surface>()
    private val opening = mutableSetOf<String>()
    private val openGeneration = mutableMapOf<String, Int>()
    private val lastFrameAt = mutableMapOf<String, Long>()
    @Volatile private var resumed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        thread = HandlerThread("TankCameraPreview").also { it.start() }
        handler = Handler(thread!!.looper)
        buildUi()
        inspectAndStart()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10, 10, 10, 10)
            setBackgroundColor(Color.BLACK)
        }
        info = TextView(this).apply {
            text = "Checking camera support…"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 8, 8, 8)
        }
        root.addView(info, LinearLayout.LayoutParams(-1, -2))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        backView = TextureView(this)
        frontView = TextureView(this)
        row.addView(backView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        row.addView(frontView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        root.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun inspectAndStart() {
        try {
            for (id in cameraManager.cameraIdList) {
                val facing = cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK && backId == null) backId = id
                if (facing == CameraCharacteristics.LENS_FACING_FRONT && frontId == null) frontId = id
            }
            val back = backId
            val front = frontId
            if (back == null || front == null) {
                info.text = "A front/rear camera pair was not found. Back=${back ?: "missing"}, front=${front ?: "missing"}."
                return
            }
            if (Build.VERSION.SDK_INT >= 30) {
                val pairSupported = cameraManager.concurrentCameraIds.any { set -> set.contains(back) && set.contains(front) }
                if (!pairSupported) {
                    allowedIds = setOf(back)
                    info.text = "The camera HAL does not advertise simultaneous front + rear capture. Showing rear camera only; this is a device capability limit, not an app setting."
                } else {
                    allowedIds = setOf(back, front)
                    info.text = "Front + rear concurrent capture is advertised. Preview resolution is limited to 640×480 to reduce heat and load."
                }
            } else {
                // API 29 has no public concurrent-camera pair query. Attempt both; the HAL may reject the second.
                allowedIds = setOf(back, front)
                info.text = "Android 10 has no public concurrent-camera query. Attempting front + rear; the camera HAL may reject one stream."
            }
            attach(backView, back)
            attach(frontView, front)
        } catch (e: Exception) {
            info.text = "Camera inspection failed: ${e.message}"
        }
    }

    private fun attach(view: TextureView, cameraId: String) {
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                if (allowedIds?.contains(cameraId) == true) openCamera(cameraId, view)
                else view.setBackgroundColor(0xFF263238.toInt())
            }

            override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                closeCamera(cameraId)
                return true
            }

            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {
                val now = SystemClock.elapsedRealtime()
                val previous = synchronized(cameraLock) { lastFrameAt[cameraId] ?: 0L }
                if (now - previous < 125L) return
                synchronized(cameraLock) { lastFrameAt[cameraId] = now }

                val frameBitmap = view.bitmap ?: return
                val key = if (cameraId == backId) "rear" else "front"
                try {
                    CameraFrameStore.publish(key, frameBitmap)
                } catch (_: Exception) {
                    // A frame can become unavailable while the activity is being paused.
                } finally {
                    if (!frameBitmap.isRecycled) frameBitmap.recycle()
                }
            }
        }
        if (view.isAvailable && allowedIds?.contains(cameraId) == true) openCamera(cameraId, view)
    }

    private fun openCamera(cameraId: String, view: TextureView) {
        val attempt = synchronized(cameraLock) {
            if (!resumed || devices.containsKey(cameraId) || !opening.add(cameraId)) return
            val next = (openGeneration[cameraId] ?: 0) + 1
            openGeneration[cameraId] = next
            next
        }

        try {
            val texture = view.surfaceTexture
            if (texture == null) {
                closeCamera(cameraId)
                return
            }
            texture.setDefaultBufferSize(640, 480)
            val surface = Surface(texture)
            synchronized(cameraLock) {
                if (!resumed || openGeneration[cameraId] != attempt) {
                    opening.remove(cameraId)
                    surface.release()
                    return
                }
                surfaces[cameraId] = surface
            }

            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    val accepted = synchronized(cameraLock) {
                        opening.remove(cameraId)
                        if (!resumed || openGeneration[cameraId] != attempt) {
                            false
                        } else {
                            devices[cameraId] = camera
                            true
                        }
                    }
                    if (!accepted) {
                        camera.close()
                        return
                    }

                    try {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                        request.addTarget(surface)
                        request.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                        val ranges = cameraManager.getCameraCharacteristics(cameraId)
                            .get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                        val chosen = ranges?.filter { it.upper <= 30 }?.maxByOrNull { it.upper }
                        if (chosen != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosen)

                        camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                val acceptedSession = synchronized(cameraLock) {
                                    if (!resumed || openGeneration[cameraId] != attempt || devices[cameraId] !== camera) {
                                        false
                                    } else {
                                        sessions[cameraId] = session
                                        true
                                    }
                                }
                                if (!acceptedSession) {
                                    session.close()
                                    return
                                }
                                try {
                                    session.setRepeatingRequest(request.build(), null, handler)
                                } catch (e: Exception) {
                                    runOnUiThread { info.text = "Preview request failed for camera $cameraId: ${e.message}" }
                                    closeCamera(cameraId)
                                }
                            }

                            override fun onConfigureFailed(session: CameraCaptureSession) {
                                session.close()
                                closeCameraIfCurrent(cameraId, attempt)
                                runOnUiThread {
                                    info.text = "Camera $cameraId session configuration failed; simultaneous preview may not be supported."
                                }
                            }
                        }, handler)
                    } catch (e: Exception) {
                        closeCameraIfCurrent(cameraId, attempt)
                        runOnUiThread { info.text = "Could not start camera $cameraId: ${e.message}" }
                    }
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    closeCameraIfCurrent(cameraId, attempt)
                    runOnUiThread {
                        info.text = "Camera $cameraId disconnected. The device may not support both streams concurrently."
                    }
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    closeCameraIfCurrent(cameraId, attempt)
                    runOnUiThread { info.text = "Camera $cameraId failed (error $error). Concurrent capture may be unsupported." }
                }
            }, handler)
        } catch (e: Exception) {
            closeCameraIfCurrent(cameraId, attempt)
            info.text = "Could not open camera $cameraId: ${e.message}"
        }
    }

    private fun closeCameraIfCurrent(cameraId: String, attempt: Int) {
        val toClose = synchronized(cameraLock) {
            if (openGeneration[cameraId] != attempt) {
                null
            } else {
                openGeneration[cameraId] = attempt + 1
                opening.remove(cameraId)
                Triple(sessions.remove(cameraId), devices.remove(cameraId), surfaces.remove(cameraId))
            }
        } ?: return
        releaseCameraResources(toClose)
    }

    private fun closeCamera(cameraId: String) {
        val toClose = synchronized(cameraLock) {
            openGeneration[cameraId] = (openGeneration[cameraId] ?: 0) + 1
            opening.remove(cameraId)
            Triple(sessions.remove(cameraId), devices.remove(cameraId), surfaces.remove(cameraId))
        }
        releaseCameraResources(toClose)
    }

    private fun releaseCameraResources(resources: Triple<CameraCaptureSession?, CameraDevice?, Surface?>) {
        try { resources.first?.close() } catch (_: Exception) { }
        try { resources.second?.close() } catch (_: Exception) { }
        try { resources.third?.release() } catch (_: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        val back = backId
        if (::backView.isInitialized && backView.isAvailable && back != null && allowedIds?.contains(back) == true) {
            openCamera(back, backView)
        }
        val front = frontId
        if (::frontView.isInitialized && frontView.isAvailable && front != null && allowedIds?.contains(front) == true) {
            openCamera(front, frontView)
        }
    }

    override fun onPause() {
        resumed = false
        val ids = synchronized(cameraLock) { (devices.keys + opening + surfaces.keys).toSet() }
        ids.forEach { closeCamera(it) }
        super.onPause()
    }

    override fun onDestroy() {
        resumed = false
        val ids = synchronized(cameraLock) { (devices.keys + opening + surfaces.keys).toSet() }
        ids.forEach { closeCamera(it) }
        thread?.quitSafely()
        thread = null
        handler = null
        super.onDestroy()
    }
}
