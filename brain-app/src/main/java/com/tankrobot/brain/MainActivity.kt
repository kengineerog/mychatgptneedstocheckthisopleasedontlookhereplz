package com.tankrobot.brain

import android.Manifest
import android.app.Activity
import android.content.Intent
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

/**
 * Tank Brain is the onboard compute node. The paired tablet is the operator console.
 * Heavy features execute here; operator workflows are exposed through RobotServer.
 */
class MainActivity : Activity() {
    private lateinit var connectionStatus: TextView
    private lateinit var nodeDetails: TextView
    private lateinit var modelDetails: TextView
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
            "Start the camera here once the phone is mounted vertically. Preview rotation follows the phone display; use REAR or FRONT controls to switch cameras. The selected camera stays in the foreground while the tablet receives the local MJPEG feed on port 8766.",
            13, false, 0xFF9CB0C2.toInt()
        ))
        root.addView(button("START CAMERA STREAM", 0xFF1769AA.toInt()) {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startActivity(Intent(this, CameraPreviewActivity::class.java))
            } else {
                requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_PERMISSIONS)
            }
        })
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
        root.addView(button("REFRESH NODE STATUS", 0xFF344B60.toInt()) { updateNodeStatus() })
        root.addView(text(
            "Model files are stored on this phone. The tablet can request model checks and start/stop supported runtimes remotely; download/export model files on the build PC and install them into the Brain model directory.",
            12, false, 0xFF9CB0C2.toInt()
        ))
        setContentView(page)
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
        modelDetails.text = service.models.summary()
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

    companion object { private const val REQUEST_PERMISSIONS = 71 }
}
