package com.tankrobot.brain

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/**
 * Tank Brain is the onboard compute node. The paired tablet is the operator console.
 * Heavy features execute here; operator workflows are exposed through RobotServer.
 */
class MainActivity : Activity() {
    private lateinit var connectionStatus: TextView
    private lateinit var nodeDetails: TextView
    private lateinit var modelDetails: TextView
    @Volatile private var modelImportRunning = false
    @Volatile private var modelImportMessage: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            updateNodeStatus()
            handler.postDelayed(this, 1200L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        RobotService.ensureStarted(this)
        buildNodeUi()
        requestRuntimePermissions()
        handler.post(refresh)
    }

    private fun buildNodeUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF080E16.toInt())
        }
        val scroll = ScrollView(this).apply { setFillViewport(true) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 22, 20, 28)
            setBackgroundColor(0xFF080E16.toInt())
        }
        scroll.addView(root)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        root.addView(text("TANK ROBOT  /  V1.03", 12, true, 0xFF20C5C2.toInt()))
        root.addView(text("TANK BRAIN", 32, true, 0xFFEAF2F8.toInt()))
        root.addView(text("ONBOARD COMPUTE NODE  •  REDMI NOTE 7 PRO", 12, true, 0xFF9CB0C2.toInt()))
        connectionStatus = text("Starting local services…", 16, true, 0xFFFFC266.toInt()).apply {
            setPadding(14, 14, 14, 14)
            setBackgroundColor(0xFF172536.toInt())
        }
        root.addView(connectionStatus, matchWrap())
        root.addView(section("OPERATOR CONSOLE"))
        root.addView(text(
            "Use the Micromax tablet as the main operator interface. Driving, AI controls, routes, diagnostics and mission workflow belong on the tablet. This Redmi runs the requested work locally and reports results over the private robot Wi-Fi link.",
            14, false, 0xFFEAF2F8.toInt()
        ))
        root.addView(section("CAMERA CAPTURE"))
        root.addView(text(
            "Start the rear-facing camera here once the phone is mounted. The camera stays in the foreground while the tablet receives the local MJPEG feed on port 8766.",
            13, false, 0xFF9CB0C2.toInt()
        ))
        root.addView(button("START CAMERA STREAM", 0xFF1769AA.toInt()) {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startActivity(Intent(this, CameraPreviewActivity::class.java))
            } else {
                requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_PERMISSIONS)
            }
        })
        root.addView(section("PHONE-SIDE STREAM COMPRESSION"))
        root.addView(text(
            "JPEG compression runs on this Redmi before frames are sent over Wi-Fi. Higher quality uses more bandwidth and encoding work; camera capture remains unchanged.",
            12, false, 0xFF9CB0C2.toInt()
        ))
        val streamSettings = text("", 12, true, 0xFF20C5C2.toInt())
        fun refreshStreamSettings() {
            val settings = CameraFrameStore.settings()
            streamSettings.text = "ACTIVE: " + settings.optString("profile").uppercase() +
                "  •  " + settings.optInt("width") + "×" + settings.optInt("height") +
                "  •  JPEG " + settings.optInt("jpegQuality")
        }
        root.addView(streamSettings)
        val compressionButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        compressionButtons.addView(button("ECONOMY", 0xFF344B60.toInt()) {
            RobotService.current?.setCameraStreamProfile("economy")
            refreshStreamSettings()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        compressionButtons.addView(button("BALANCED", 0xFF1769AA.toInt()) {
            RobotService.current?.setCameraStreamProfile("balanced")
            refreshStreamSettings()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        compressionButtons.addView(button("SHARP", 0xFF25845A.toInt()) {
            RobotService.current?.setCameraStreamProfile("sharp")
            refreshStreamSettings()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(compressionButtons)
        refreshStreamSettings()
        root.addView(section("COMPUTE STATUS"))
        nodeDetails = text("Checking Brain services…", 12, false, 0xFFEAF2F8.toInt()).apply {
            setPadding(14, 12, 14, 12)
            setBackgroundColor(0xFF111C29.toInt())
        }
        root.addView(nodeDetails, matchWrap())
        root.addView(section("MODEL INVENTORY"))
        modelDetails = text("Checking installed model files…", 12, false, 0xFFEAF2F8.toInt()).apply {
            setPadding(14, 12, 14, 12)
            setBackgroundColor(0xFF111C29.toInt())
        }
        root.addView(modelDetails, matchWrap())
        root.addView(button("IMPORT / INSTALL MODEL FILES", 0xFF1769AA.toInt()) { openModelPicker() })
        root.addView(text(
            "Choose one or more model files from Downloads or local storage. Accepted exact filenames: yolo26n.tflite, functiongemma-270m.litertlm, ggml-tiny.en.bin. Files are copied into Tank Brain's app model folder. You can also install from a PC with scripts/push-models.ps1.",
            12, false, 0xFF9CB0C2.toInt()
        ))
        root.addView(button("REFRESH NODE STATUS", 0xFF344B60.toInt()) { updateNodeStatus() })
        root.addView(text(
            "Model files are stored on this phone. The tablet can request model checks and start/stop supported runtimes remotely; download/export model files on the build PC and install them into the Brain model directory.",
            12, false, 0xFF9CB0C2.toInt()
        ))
        setContentView(page)
    }


    private fun openModelPicker() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        }
        try {
            startActivityForResult(picker, REQUEST_MODEL_IMPORT)
        } catch (e: Exception) {
            Toast.makeText(this, "Could not open file picker: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_MODEL_IMPORT || resultCode != RESULT_OK || data == null) return
        if (modelImportRunning) {
            Toast.makeText(this, "A model import is already running.", Toast.LENGTH_SHORT).show()
            return
        }
        val selected = mutableListOf<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) selected += clip.getItemAt(i).uri
        }
        data.data?.let { if (!selected.contains(it)) selected += it }
        if (selected.isEmpty()) {
            Toast.makeText(this, "No model files selected.", Toast.LENGTH_SHORT).show()
            return
        }
        val service = RobotService.current
        if (service == null) {
            Toast.makeText(this, "Tank Brain service is not ready. Try again.", Toast.LENGTH_LONG).show()
            return
        }

        // Model files can be hundreds of megabytes. Never copy them on the UI thread.
        modelImportRunning = true
        modelImportMessage = "Importing " + selected.size + " selected file(s)…"
        updateNodeStatus()
        Thread({
            val messages = mutableListOf<String>()
            var imported = 0
            selected.forEachIndexed { index, uri ->
                val displayName = queryDisplayName(uri)
                val targetName = when (displayName.lowercase(java.util.Locale.US)) {
                    "yolo26n.tflite" -> "yolo26n.tflite"
                    "functiongemma-270m.litertlm" -> "functiongemma-270m.litertlm"
                    "ggml-tiny.en.bin" -> "ggml-tiny.en.bin"
                    else -> null
                }
                if (targetName == null) {
                    messages += "Skipped $displayName (unsupported filename)"
                    return@forEachIndexed
                }

                handler.post {
                    modelImportMessage = "Importing " + (index + 1) + "/" + selected.size + ": " + targetName
                    updateNodeStatus()
                }

                val minimumBytes = if (targetName == "yolo26n.tflite") 1_000_000L else 10_000_000L
                val destination = File(service.models.modelDirectory, targetName)
                val temporary = File(service.models.modelDirectory, "$targetName.importing")
                val backup = File(service.models.modelDirectory, "$targetName.previous")
                try {
                    // Recover a prior install if the app was closed during a replacement.
                    if (!destination.exists() && backup.exists() && !backup.renameTo(destination)) {
                        throw IllegalStateException("Could not recover the previously installed model")
                    }
                    temporary.delete()
                    val input = contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Could not read selected file")
                    input.use { source ->
                        temporary.outputStream().buffered().use { output ->
                            source.copyTo(output, 1024 * 1024)
                            output.flush()
                        }
                    }
                    if (temporary.length() <= minimumBytes) {
                        throw IllegalStateException("File is too small (" + temporary.length() + " bytes); it may be incomplete")
                    }

                    if (backup.exists() && !backup.delete()) {
                        throw IllegalStateException("Could not clear an old recovery file")
                    }
                    if (destination.exists() && !destination.renameTo(backup)) {
                        throw IllegalStateException("Could not stage the existing model for replacement")
                    }
                    if (!temporary.renameTo(destination)) {
                        if (backup.exists()) backup.renameTo(destination)
                        throw IllegalStateException("Could not move the verified model file into place")
                    }
                    if (backup.exists()) backup.delete()
                    imported++
                    messages += "Installed $targetName (" + destination.length() + " bytes)"
                } catch (e: Exception) {
                    temporary.delete()
                    if (!destination.exists() && backup.exists()) backup.renameTo(destination)
                    messages += "Failed $targetName: " + (e.message ?: e.javaClass.simpleName)
                }
            }
            val result = messages.joinToString("\n").ifBlank { "No supported model files were selected." }.take(2500)
            handler.post {
                modelImportRunning = false
                modelImportMessage = result
                updateNodeStatus()
                Toast.makeText(this, "Installed " + imported + " of " + selected.size + " selected model file(s).", Toast.LENGTH_LONG).show()
            }
        }, "TankModelImport").start()
    }

    private fun queryDisplayName(uri: Uri): String {
        var name: String? = null
        if (uri.scheme == "content") {
            try {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) name = cursor.getString(index)
                    }
                }
            } catch (_: Exception) { }
        }
        return name ?: (uri.lastPathSegment?.substringAfterLast('/') ?: "unknown-model-file")
    }

    private fun requestRuntimePermissions() {
        val required = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) required += Manifest.permission.CAMERA
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) required += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            required += Manifest.permission.POST_NOTIFICATIONS
        }
        if (required.isNotEmpty()) requestPermissions(required.toTypedArray(), REQUEST_PERMISSIONS)
    }

    private fun updateNodeStatus() {
        val service = RobotService.current
        if (service == null) {
            connectionStatus.text = "BRAIN SERVICE STARTING"
            nodeDetails.text = "Waiting for the foreground service…"
            return
        }
        val esp = service.bridge.status()
        val imu = service.imu.snapshot()
        val paired = service.getClientState()
        connectionStatus.text = if (paired.startsWith("Controller paired")) "BRAIN ONLINE  •  TABLET PAIRED" else "BRAIN ONLINE  •  WAITING FOR TABLET"
        connectionStatus.setTextColor(if (paired.startsWith("Controller paired")) 0xFF66D6A5.toInt() else 0xFFFFC266.toInt())
        nodeDetails.text = buildString {
            appendLine("BRAIN IP: " + service.server.address())
            appendLine("PAIR CODE: " + service.server.pairingCode())
            appendLine("CONTROLLER: " + paired)
            appendLine("ESP32: " + (if (esp.optBoolean("connected")) "CONNECTED" else "NOT CONNECTED"))
            appendLine("E-STOP: " + (if (esp.optBoolean("estop")) "LATCHED" else "CLEAR"))
            appendLine("IMU: " + (if (imu.optBoolean("available")) "AVAILABLE" else "UNAVAILABLE"))
            appendLine("IMU MOUNT CALIBRATED: " + imu.optBoolean("calibrated"))
            appendLine("REAR FRAME AVAILABLE: " + CameraFrameStore.available("rear"))
            appendLine("FRONT FRAME AVAILABLE: " + CameraFrameStore.available("front"))
            appendLine("ROUTE RECORDING: " + service.routes.isRecording())
        }
        modelDetails.text = service.models.summary() +
            (modelImportMessage?.let { "\n\nMODEL INSTALL\n" + it } ?: "")
    }

    private fun section(value: String) = text(value, 13, true, 0xFF20C5C2.toInt()).apply {
        setPadding(0, 22, 0, 8)
    }

    private fun text(value: String, size: Int, bold: Boolean, color: Int) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
        setPadding(0, 5, 0, 5)
    }

    private fun button(label: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(0xFFFFFFFF.toInt())
        minHeight = 52
        backgroundTintList = android.content.res.ColorStateList.valueOf(color)
        setOnClickListener { action() }
        layoutParams = matchWrap()
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_PERMISSIONS = 71
        private const val REQUEST_MODEL_IMPORT = 72
    }
}
