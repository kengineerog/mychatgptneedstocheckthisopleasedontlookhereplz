package com.tankrobot.brain

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Main onboard dashboard. All motor safety remains enforced by the ESP32 firmware. */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var details: TextView
    private lateinit var output: TextView
    private lateinit var routeButton: Button
    private lateinit var chatInput: EditText
    private lateinit var warningInput: EditText
    private lateinit var modelButton: Button
    private var pendingModelName: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private var warningPulse = false
    private var warningFlashEnd = 0L
    private val refresh = object : Runnable {
        override fun run() { updateStatus(); handler.postDelayed(this, 1000L) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        RobotService.ensureStarted(this)
        buildUi()
        val required = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) required += Manifest.permission.CAMERA
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) required += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) required += Manifest.permission.POST_NOTIFICATIONS
        if (required.isNotEmpty()) requestPermissions(required.toTypedArray(), 71)
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF10151D.toInt())
        }
        val safetyBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(8, 6, 8, 6)
            setBackgroundColor(0xFF1A2634.toInt())
        }
        safetyBar.addView(button("E-STOP", 0xFFB3261E.toInt()) {
            RobotService.current?.emergencyStop(); show("E-stop sent. Check ESP32 status.")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        safetyBar.addView(button("DISARM BOTH", 0xFF455A64.toInt()) {
            RobotService.current?.disarm(); show("Disarm sent.")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        safetyBar.addView(button("RESET LATCH", 0xFF8A4B08.toInt()) {
            RobotService.current?.resetEmergencyStop()
            show("Reset requested. Tracks remain disarmed.")
        }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(safetyBar, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 16, 18, 24)
            setBackgroundColor(0xFF10151D.toInt())
        }
        scroll.addView(root)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(text("TANK BRAIN  /  v1.02", 26, true))
        root.addView(text("REDMI NOTE 7 PRO  •  ONBOARD ROBOT COMPUTER", 12, true).apply { setTextColor(0xFF8FA6BA.toInt()) })
        root.addView(text("LOCAL-FIRST MISSION CONTROL", 11, true).apply { setTextColor(0xFF22B8A5.toInt()); setPadding(0, 2, 0, 12) })
        status = text("Starting local robot services…", 16, true).apply { setPadding(0, 14, 0, 8) }
        root.addView(status)
        details = text("", 13, false)
        details.setPadding(14, 12, 14, 12)
        details.setBackgroundColor(0xFF1A2634.toInt())
        root.addView(details)
        output = text("Ready. Motors remain disarmed until explicitly armed from the paired controller.", 13, false).apply { setPadding(0, 12, 0, 12) }
        output.setPadding(14, 12, 14, 12)
        output.setBackgroundColor(0xFF17232F.toInt())
        root.addView(output)

        // Compact jump navigation keeps the Brain's long-running tools discoverable.
        val sectionAnchors = linkedMapOf<String, TextView>()
        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 8, 0, 8)
        }
        fun addNav(label: String, key: String) {
            val item = button(label, 0xFF24445A.toInt()) {
                val anchor = sectionAnchors[key]
                if (anchor != null) scroll.post { scroll.smoothScrollTo(0, anchor.top) }
            }.apply { textSize = 10f; minHeight = 42 }
            navigation.addView(item, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(2, 0, 2, 0)
            })
        }
        addNav("STATUS", "STATUS")
        addNav("VISION", "VISION")
        addNav("AI", "AI")
        addNav("ROUTES", "ROUTES")
        addNav("SYSTEM", "SYSTEM")
        root.addView(navigation, matchWrap())

        fun addSection(key: String, title: String) {
            val heading = section(title)
            if (!sectionAnchors.containsKey(key)) sectionAnchors[key] = heading
            root.addView(heading)
        }

        addSection("STATUS", "01  •  SAFETY & CONTROL AUTHORITY")
        root.addView(button("EMERGENCY STOP", 0xFFB3261E.toInt()) {
            RobotService.current?.emergencyStop(); show("E-stop sent. Check ESP32 status.")
        })
        root.addView(button("RESET E-STOP (remains disarmed)", 0xFF8A4B08.toInt()) {
            RobotService.current?.resetEmergencyStop(); show("Reset request sent. Motors must be armed separately.")
        })
        root.addView(button("DISARM BOTH TRACKS", 0xFF455A64.toInt()) { RobotService.current?.disarm(); show("Disarm sent.") })
        root.addView(text("The Brain never overrides the ESP32 E-stop, watchdog, arm latch, PWM ceiling or command timeout. AI tools cannot issue motor PWM.", 12, false))

        addSection("VISION", "02  •  CAMERAS & VISION")
        root.addView(button("OPEN FRONT + REAR CAMERA PREVIEW / STREAM") {
            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startActivity(Intent(this, CameraPreviewActivity::class.java))
            } else requestPermissions(arrayOf(Manifest.permission.CAMERA), 71)
        })
        root.addView(button("START YOLO26n OBJECT DETECTION") {
            val ok = RobotService.current?.startVision() == true
            show(if (ok) "YOLO loading. Check Vision status in a moment." else "YOLO not started. Check that yolo26n.tflite is installed.")
        })
        root.addView(button("STOP YOLO26n") { RobotService.current?.stopVision(); show("YOLO stop requested.") })
        root.addView(button("SHOW VISION RESULTS") { output.text = RobotService.current?.visionStatus()?.toString(2) ?: "Service starting" })
        root.addView(text("Camera preview frames are relayed to controllers on TCP port 8766 while this preview activity is open. Concurrent camera use depends on the Redmi's Camera2 HAL. Actual coverage must be measured; two cameras do not guarantee a continuous 270° view.", 12, false))

        addSection("SYSTEM", "03  •  SENSORS & CALIBRATION")
        root.addView(button("CAPTURE FIXED PHONE MOUNT REFERENCE") {
            val ok = RobotService.current?.calibrateMount() == true
            show(if (ok) "Phone mount orientation saved. Keep the mount fixed." else "IMU orientation is unavailable.")
        })
        root.addView(button("SHOW IMU + STARTUP GYRO CALIBRATION") {
            val svc = RobotService.current
            output.text = svc?.imu?.snapshot()?.toString(2) ?: "Service starting"
        })
        root.addView(text("Manual track trim — saved on the Redmi. Adjust only after controlled low-speed tests; no encoder feedback is fitted.", 12, false))
        val rightTrimLabel = text("Physical RIGHT / Driver 1 trim", 13, true); root.addView(rightTrimLabel)
        val rightTrim = SeekBar(this).apply { max = 40; progress = (((RobotService.current?.driveCalibration?.snapshot()?.optDouble("physicalRightGain", 1.0) ?: 1.0) - 0.8) * 100).toInt().coerceIn(0, 40) }
        root.addView(rightTrim, matchWrap())
        val leftTrimLabel = text("Physical LEFT / Driver 2 trim", 13, true); root.addView(leftTrimLabel)
        val leftTrim = SeekBar(this).apply { max = 40; progress = (((RobotService.current?.driveCalibration?.snapshot()?.optDouble("physicalLeftGain", 1.0) ?: 1.0) - 0.8) * 100).toInt().coerceIn(0, 40) }
        root.addView(leftTrim, matchWrap())
        val trimStatus = text("RIGHT: 100%  •  LEFT: 100%", 12, false); root.addView(trimStatus)
        fun refreshTrim() {
            val r = 80 + rightTrim.progress; val l = 80 + leftTrim.progress
            trimStatus.text = "PHYSICAL RIGHT: ${r}%  •  PHYSICAL LEFT: ${l}%"
        }
        rightTrim.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = refreshTrim()
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        leftTrim.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = refreshTrim()
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        refreshTrim()
        root.addView(button("SAVE LEFT / RIGHT DRIVETRAIN TRIM") {
            RobotService.current?.driveCalibration?.setGains((80 + rightTrim.progress) / 100f, (80 + leftTrim.progress) / 100f)
            show("Saved manual track trim. Values are multipliers only, not measured wheel speed.")
        })

        addSection("ROUTES", "04  •  ROUTES & RETURN GUIDANCE")
        routeButton = button("START ROUTE RECORDING") {
            val svc = RobotService.current ?: return@button
            if (svc.routes.isRecording()) {
                val file = svc.stopRoute(); routeButton.text = "START ROUTE RECORDING"; show("Route saved: $file")
            } else {
                val file = svc.startRoute(); routeButton.text = "STOP ROUTE RECORDING"; show("Recording IMU, controller commands and visual keyframes: $file")
            }
        }
        root.addView(routeButton)
        root.addView(button("LIST SAVED ROUTES") {
            val files = RobotService.current?.routes?.listRoutes().orEmpty()
            output.text = if (files.isEmpty()) "No saved routes yet." else files.joinToString("\n") { "${it.name} • ${it.length() / 1024} KB" }
        })
        root.addView(button("COMPARE CURRENT VIEW WITH LAST ROUTE") {
            output.text = RobotService.current?.visualRouteSummary()?.toString(2) ?: "Service starting"
        })
        root.addView(text("Return-to-Home is visual landmark guidance only in v1.02. Without track encoders or validated visual-inertial localization, route replay cannot estimate reliable distance or pose. This button never authorizes autonomous movement; the operator must supervise and drive manually.", 12, false))

        addSection("AI", "05  •  ON-DEVICE AI")
        modelButton = button("CHECK MODEL INSTALLATION") { output.text = RobotService.current?.models?.summary() ?: "Service starting" }
        root.addView(modelButton)
        root.addView(button("INSTALL / REPLACE YOLO26n MODEL FILE") { chooseModel("yolo26n.tflite") })
        root.addView(button("INSTALL / REPLACE FUNCTIONGEMMA 270M MODEL") { chooseModel("functiongemma-270m.litertlm") })
        root.addView(button("INSTALL / REPLACE WHISPER TINY MODEL") { chooseModel("ggml-tiny.en.bin") })
        root.addView(button("LOAD FUNCTIONGEMMA") {
            output.text = "Loading FunctionGemma (GPU preferred; CPU fallback if GPU initialization fails). First load may take a little while…"
            RobotService.current?.loadFunctionGemma { ok, message -> runOnUiThread { show((if (ok) "READY: " else "NOT READY: ") + message) } }
        })
        chatInput = EditText(this).apply { hint = "Ask Tank Brain a question…"; minLines = 2; setTextSize(14f) }
        root.addView(chatInput, matchWrap())
        root.addView(button("ASK FUNCTIONGEMMA") {
            val question = chatInput.text.toString()
            output.text = "FunctionGemma is thinking…"
            RobotService.current?.askFunctionGemma(question) { answer -> runOnUiThread { output.text = answer; RobotService.current?.speech?.speak(answer) } }
        })
        root.addView(text("FunctionGemma has an explicit allowlist for status, warning drafts, route guidance and pause requests. It cannot arm, reset E-stop, or command motors. The model file is a separately downloaded community LiteRT-LM export; verify its source and checksum before installing.", 12, false))

        addSection("AI", "06  •  SPEECH")
        root.addView(button("PUSH TO TALK — WHISPER TINY") {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 72)
            } else {
                output.text = "Listening for up to 8 seconds…"
                RobotService.current?.transcribeVoice { transcript -> runOnUiThread { output.text = "Heard: $transcript" } }
            }
        })
        root.addView(button("TEST SELECTED TEXT-TO-SPEECH ENGINE") { RobotService.current?.speech?.speak("Tank Brain speech test. Motors are disarmed.") })
        root.addView(button("OPEN ANDROID SETTINGS (TTS PROVIDER)") {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) { show("TTS settings are unavailable on this ROM.") }
        })
        root.addView(text("Whisper requires the optional whisper.cpp native build and its tiny model. Phonon is used through a separately installed compatible Android TTS engine; the app falls back to the phone's selected TTS provider.", 12, false))

        addSection("SYSTEM", "07  •  WARNINGS")
        warningInput = EditText(this).apply { hint = "Warning message (human-approved)"; minLines = 2; setTextSize(14f) }
        root.addView(warningInput, matchWrap())
        root.addView(button("AI DRAFT WARNING TEXT") {
            val prompt = "Draft a concise safety warning for a tracked robotics demonstration. Do not claim an obstacle or danger unless I supply it."
            RobotService.current?.askFunctionGemma(prompt) { answer -> runOnUiThread { warningInput.setText(answer.take(180)); show("Draft only. Review and approve it yourself before display.") } }
        })
        root.addView(button("APPROVE + DISPLAY WARNING (SLOW PULSE, MAX 10 S)", 0xFF9A5A00.toInt()) {
            val message = warningInput.text.toString().trim()
            if (message.isBlank()) show("Enter a warning first.") else AlertDialog.Builder(this)
                .setTitle("Approve warning")
                .setMessage("Display this message and optionally pulse the flashlight slowly?\n\n$message")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Approve") { _, _ ->
                    RobotService.current?.warnings?.showApproved(message, true) { msg, on -> runOnUiThread {
                        output.text = if (on) "WARNING ACTIVE: $msg" else "Warning ended."
                        setScreenWarning(on)
                    } }
                }.show()
        })
        root.addView(button("STOP WARNING / FLASHLIGHT") { RobotService.current?.warnings?.stop(); setScreenWarning(false) })

        addSection("SYSTEM", "08  •  DIAGNOSTICS & PAIRING")
        root.addView(button("CPU / GPU / RAM / BATTERY / THERMAL DIAGNOSTICS") {
            val svc = RobotService.current
            output.text = GpuDiagnostics.describe(this) + "\n\n" + (svc?.diagnosticStatus()?.toString(2) ?: "Service starting")
        })
        root.addView(button("MODEL + RUNTIME INVENTORY") { output.text = RobotService.current?.models?.summary() + "\n\n" + RuntimeInventory.YOLO26N + "\n" + RuntimeInventory.FUNCTION_GEMMA + "\n" + RuntimeInventory.WHISPER_TINY + "\n" + RuntimeInventory.PHONON_TTS + "\n" + RuntimeInventory.VISUAL_RTH })
        root.addView(button("REFRESH STATUS") { updateStatus() })
        root.addView(button("SHARE DIAGNOSTIC REPORT") {
            val svc = RobotService.current
            val report = buildString {
                appendLine("TankRobot v1.02 diagnostics")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("Brain address: ${svc?.server?.address() ?: "unavailable"}")
                appendLine("Controller: ${svc?.getClientState() ?: "service starting"}")
                appendLine("ESP32: ${svc?.bridge?.status()?.toString(0) ?: "unavailable"}")
                appendLine("IMU: ${svc?.imu?.snapshot()?.toString(0) ?: "unavailable"}")
                appendLine("Vision: ${svc?.visionStatus()?.toString(0) ?: "unavailable"}")
                appendLine("Models: ${svc?.models?.summary() ?: "unavailable"}")
                appendLine(GpuDiagnostics.describe(this@MainActivity))
            }
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "TankRobot diagnostics")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            startActivity(Intent.createChooser(share, "Share diagnostics"))
        })
        root.addView(text("Controller pairing code is shown in the status block above. Connect the Micromax or Moto to the same ESP32-Tank Wi-Fi network, then enter the Brain's IP and pairing code. Only one controller owns drive authority at a time.", 12, false))
        setContentView(page)
    }

    private fun chooseModel(fileName: String) {
        pendingModelName = fileName
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, 901)
    }

    @Deprecated("Legacy picker retained for API compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 901 || resultCode != RESULT_OK || data?.data == null) return
        val name = pendingModelName ?: return
        try {
            val models = RobotService.current?.models?.modelDirectory ?: throw IllegalStateException("Robot service is not ready")
            models.mkdirs()
            contentResolver.openInputStream(data.data!!).use { input ->
                requireNotNull(input) { "Could not open selected file" }
                File(models, name).outputStream().use { output -> input.copyTo(output) }
            }
            show("Installed $name in ${models.absolutePath}. Recheck model status.")
        } catch (e: Exception) { show("Model copy failed: ${e.message}") }
    }

    private fun setScreenWarning(on: Boolean) {
        val lp = window.attributes
        lp.screenBrightness = if (on) 1.0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
        if (on) {
            warningPulse = true
            warningFlashEnd = System.currentTimeMillis() + 10_000L
            handler.removeCallbacks(screenPulse)
            handler.post(screenPulse)
        } else handler.removeCallbacks(screenPulse)
    }
    private val screenPulse = object : Runnable {
        override fun run() {
            if (System.currentTimeMillis() >= warningFlashEnd) { setScreenWarning(false); return }
            warningPulse = !warningPulse
            val lp = window.attributes
            lp.screenBrightness = if (warningPulse) 1.0f else 0.25f
            window.attributes = lp
            handler.postDelayed(this, 1000L)
        }
    }

    private fun updateStatus() {
        val service = RobotService.current ?: return
        val esp = service.bridge.status()
        val imu = service.imu.snapshot()
        status.text = "Brain IP: ${service.server.address()}  •  Controller: ${service.getClientState()}"
        details.text = "PAIR CODE: ${service.server.pairingCode()}\nController TCP: ${service.server.address()}:${RobotServer.PORT}  •  Camera stream: ${service.server.address()}:8766\n" +
            "ESP32: ${if (esp.optBoolean("connected")) "CONNECTED" else "NOT CONNECTED"} (${esp.optString("message", "")})\n" +
            "IMU: ${if (imu.optBoolean("available")) "available" else "unavailable"}  •  mount calibrated: ${imu.optBoolean("calibrated")}  •  gyro bias calibrated: ${imu.optBoolean("startupBiasCalibrated")}\n" +
            "E-stop: ${esp.optBoolean("estop", false)}  •  right armed: ${esp.optBoolean("armedRight", false)}  •  left armed: ${esp.optBoolean("armedLeft", false)}\n" +
            "YOLO: ${service.visionStatus().optString("message")}  •  route recording: ${service.routes.isRecording()}"
        routeButton.text = if (service.routes.isRecording()) "STOP ROUTE RECORDING" else "START ROUTE RECORDING"
    }

    private fun section(value: String) = text(value, 14, true).apply {
        setTextColor(0xFF22B8A5.toInt())
        setPadding(0, 24, 0, 8)
    }
    private fun text(value: String, size: Int, bold: Boolean) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(0xFFE7EDF4.toInt())
        if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
        setPadding(0, 4, 0, 4)
    }
    private fun button(label: String, color: Int = 0xFF1769AA.toInt(), action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setTextColor(-1); minHeight = 48
        backgroundTintList = android.content.res.ColorStateList.valueOf(color)
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 5, 0, 5) }
    }
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun show(value: String) { output.text = value; Toast.makeText(this, value.take(180), Toast.LENGTH_LONG).show() }

    override fun onResume() { super.onResume(); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); RobotService.current?.warnings?.stop(); super.onDestroy() }
}
