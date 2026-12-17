package com.tankrobot.brain

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.Camera
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Rear-camera-first preview for the Redmi Brain.
 * Opens only the rear-facing camera. Camera2 is preferred; Camera1 is a fallback
 * for vendor HALs that expose a camera but reject Camera2 repeating requests.
 */
class CameraPreviewActivity : Activity() {
    private lateinit var cameraManager: CameraManager
    private lateinit var preview: TextureView
    private lateinit var info: TextView
    private var rearCameraId: String? = null
    private var rearLegacyIndex = -1
    private var thread: HandlerThread? = null
    private var handler: Handler? = null

    private val lock = Any()
    private var camera2Device: CameraDevice? = null
    private var camera2Session: CameraCaptureSession? = null
    private var camera2Surface: Surface? = null
    private var legacyCamera: Camera? = null
    private var opening = false
    private var generation = 0
    private var fallbackGeneration = -1
    @Volatile private var resumed = false
    private val publishing = AtomicBoolean(false)
    private var lastFrameAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        thread = HandlerThread("TankRearCamera").also { it.start() }
        handler = Handler(thread!!.looper)
        buildUi()
        inspectRearCamera()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10, 10, 10, 10)
            setBackgroundColor(0xFF05090E.toInt())
        }
        info = TextView(this).apply {
            text = "Finding rear camera…"
            setTextColor(0xFFEAF2F8.toInt())
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 10, 10, 10)
        }
        root.addView(info, LinearLayout.LayoutParams(-1, -2))
        preview = TextureView(this)
        root.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(Button(this).apply {
            text = "RETRY REAR CAMERA"
            setOnClickListener { closeAll(); startRearPreview() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(Button(this).apply {
            text = "CLOSE"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(controls)
        setContentView(root)

        preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                startRearPreview()
            }
            override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                closeAll()
                return true
            }
            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastFrameAt < 180L || !publishing.compareAndSet(false, true)) return
                lastFrameAt = now
                val snapshot = try { preview.bitmap } catch (_: Exception) { null }
                if (snapshot == null) {
                    publishing.set(false)
                    return
                }
                handler?.post {
                    try {
                        CameraFrameStore.publish("rear", snapshot)
                    } catch (_: Exception) {
                    } finally {
                        if (!snapshot.isRecycled) snapshot.recycle()
                        publishing.set(false)
                    }
                } ?: run {
                    if (!snapshot.isRecycled) snapshot.recycle()
                    publishing.set(false)
                }
            }
        }
    }

    private fun inspectRearCamera() {
        val descriptions = mutableListOf<String>()
        try {
            cameraManager.cameraIdList.forEach { id ->
                val characteristics = cameraManager.getCameraCharacteristics(id)
                val facing = characteristics.get(CameraCharacteristics.LENS_FACING)
                val label = when (facing) {
                    CameraCharacteristics.LENS_FACING_BACK -> "BACK"
                    CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
                    else -> "UNKNOWN"
                }
                descriptions += "ID " + id + "=" + label
                if (facing == CameraCharacteristics.LENS_FACING_BACK && rearCameraId == null) rearCameraId = id
            }
        } catch (e: Exception) {
            info.text = "Camera enumeration failed: " + e.message
            return
        }

        try {
            for (index in 0 until Camera.getNumberOfCameras()) {
                val cameraInfo = Camera.CameraInfo()
                Camera.getCameraInfo(index, cameraInfo)
                if (cameraInfo.facing == Camera.CameraInfo.CAMERA_FACING_BACK && rearLegacyIndex < 0) {
                    rearLegacyIndex = index
                }
            }
        } catch (_: Exception) { }

        if (rearCameraId == null && rearLegacyIndex < 0) {
            info.text = "No rear-facing camera reported. Camera IDs: " + descriptions.joinToString()
            return
        }
        info.text = "REAR CAMERA ONLY • " + descriptions.joinToString()
        if (preview.isAvailable && resumed) startRearPreview()
    }

    private fun startRearPreview() {
        if (!resumed || !preview.isAvailable) return
        val id = rearCameraId
        if (id == null) {
            startLegacyRearPreview("Camera2 has no rear ID.")
            return
        }
        val attempt = synchronized(lock) {
            if (opening || camera2Device != null || legacyCamera != null) return
            opening = true
            val nextAttempt = ++generation
            fallbackGeneration = -1
            nextAttempt
        }
        try {
            val texture = preview.surfaceTexture
            if (texture == null) {
                synchronized(lock) { opening = false }
                return
            }
            texture.setDefaultBufferSize(640, 480)
            val surface = Surface(texture)
            synchronized(lock) { camera2Surface = surface }

            cameraManager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    val accepted = synchronized(lock) {
                        opening = false
                        if (!resumed || generation != attempt) false else {
                            camera2Device = camera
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
                        // No optional FPS/AE keys: keep the preview request minimal for older HALs.
                        camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                val acceptedSession = synchronized(lock) {
                                    if (!resumed || generation != attempt || camera2Device !== camera) false
                                    else {
                                        camera2Session = session
                                        true
                                    }
                                }
                                if (!acceptedSession) {
                                    session.close()
                                    return
                                }
                                try {
                                    session.setRepeatingRequest(request.build(), null, handler)
                                    runOnUiThread { info.text = "REAR CAMERA LIVE • Camera2 ID " + id + " • front camera disabled" }
                                } catch (e: Exception) {
                                    fallbackToLegacy(attempt, "Camera2 repeating request rejected: " + e.message)
                                }
                            }

                            override fun onConfigureFailed(session: CameraCaptureSession) {
                                session.close()
                                fallbackToLegacy(attempt, "Camera2 session configuration failed.")
                            }
                        }, handler)
                    } catch (e: Exception) {
                        fallbackToLegacy(attempt, "Camera2 preview setup failed: " + e.message)
                    }
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    fallbackToLegacy(attempt, "Camera2 disconnected.")
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    fallbackToLegacy(attempt, "Camera2 error " + error + ".")
                }
            }, handler)
        } catch (e: Exception) {
            fallbackToLegacy(attempt, "Could not open Camera2: " + e.message)
        }
    }

    private fun fallbackToLegacy(attempt: Int, reason: String) {
        val resources = synchronized(lock) {
            if (generation != attempt || !resumed || fallbackGeneration == attempt) return
            fallbackGeneration = attempt
            opening = true
            val result = Triple(camera2Session, camera2Device, camera2Surface)
            camera2Session = null
            camera2Device = null
            camera2Surface = null
            result
        }
        try { resources.first?.close() } catch (_: Exception) { }
        try { resources.second?.close() } catch (_: Exception) { }
        try { resources.third?.release() } catch (_: Exception) { }

        if (rearLegacyIndex < 0) {
            synchronized(lock) { if (generation == attempt) opening = false }
            runOnUiThread { info.text = reason + " No Camera1 rear fallback is available." }
            return
        }
        startLegacyRearPreview(reason, attempt)
    }

    @Suppress("DEPRECATION")
    private fun startLegacyRearPreview(reason: String, currentGeneration: Int? = null) {
        val attempt = currentGeneration ?: synchronized(lock) {
            if (!resumed || !preview.isAvailable || opening || legacyCamera != null) return
            opening = true
            ++generation
        }
        val index = rearLegacyIndex
        handler?.post {
            var camera: Camera? = null
            try {
                val texture = preview.surfaceTexture ?: throw IllegalStateException("Preview surface is unavailable")
                texture.setDefaultBufferSize(640, 480)
                val openedCamera = Camera.open(index)
                    ?: throw IllegalStateException("Camera1 could not open rear camera index " + index)
                camera = openedCamera
                val parameters = openedCamera.parameters
                val sizes = parameters.supportedPreviewSizes.orEmpty()
                val selected = sizes.minByOrNull { abs(it.width - 640) + abs(it.height - 480) }
                if (selected != null) parameters.setPreviewSize(selected.width, selected.height)
                parameters.previewFormat = ImageFormat.NV21
                openedCamera.parameters = parameters
                openedCamera.setPreviewTexture(texture)

                val accepted = synchronized(lock) {
                    if (!resumed || generation != attempt) false else {
                        legacyCamera = openedCamera
                        opening = false
                        true
                    }
                }
                if (!accepted) {
                    openedCamera.release()
                    return@post
                }
                openedCamera.startPreview()
                runOnUiThread { info.text = "REAR CAMERA LIVE • Camera1 compatibility fallback • " + reason }
            } catch (e: Exception) {
                try { camera?.setPreviewCallback(null) } catch (_: Exception) { }
                try { camera?.release() } catch (_: Exception) { }
                synchronized(lock) { if (generation == attempt) opening = false }
                runOnUiThread { info.text = reason + " Camera1 fallback failed: " + e.message }
            }
        } ?: run {
            synchronized(lock) { if (generation == attempt) opening = false }
            info.text = reason + " Camera thread is unavailable."
        }
    }

    private fun closeAll() {
        val resources = synchronized(lock) {
            ++generation
            opening = false
            val cameraResources = Triple(camera2Session, camera2Device, camera2Surface)
            camera2Session = null
            camera2Device = null
            camera2Surface = null
            val legacy = legacyCamera
            legacyCamera = null
            Pair(cameraResources, legacy)
        }
        try { resources.first.first?.close() } catch (_: Exception) { }
        try { resources.first.second?.close() } catch (_: Exception) { }
        try { resources.first.third?.release() } catch (_: Exception) { }
        try { resources.second?.setPreviewCallback(null) } catch (_: Exception) { }
        try { resources.second?.stopPreview() } catch (_: Exception) { }
        try { resources.second?.release() } catch (_: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (::preview.isInitialized && preview.isAvailable) startRearPreview()
    }

    override fun onPause() {
        resumed = false
        closeAll()
        super.onPause()
    }

    override fun onDestroy() {
        resumed = false
        closeAll()
        thread?.quitSafely()
        thread = null
        handler = null
        super.onDestroy()
    }
}
