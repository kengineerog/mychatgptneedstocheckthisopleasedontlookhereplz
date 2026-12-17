package com.tankrobot.brain

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RobotService : Service() {
    companion object {
        @Volatile var current: RobotService? = null
            private set
        private const val CHANNEL_ID = "tank_robot_service"
        private const val NOTIFICATION_ID = 4401
        fun ensureStarted(context: Context) {
            val intent = Intent(context, RobotService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
        }
    }

    lateinit var bridge: Esp32Bridge; private set
    lateinit var server: RobotServer; private set
    lateinit var imu: ImuMonitor; private set
    lateinit var routes: RouteRecorder; private set
    lateinit var models: ModelReadiness; private set
    lateinit var driveCalibration: DriveCalibration; private set
    lateinit var vision: VisionMonitor; private set
    lateinit var assistant: FunctionGemmaAssistant; private set
    lateinit var whisper: WhisperRecorder; private set
    lateinit var speech: SpeechOutput; private set
    lateinit var warnings: WarningManager; private set

    private var discovery: UdpDiscoveryServer? = null
    private var mjpegServer: MjpegServer? = null
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var clientState = "No controller paired"
    @Volatile private var visionState = JSONObject().put("running", false)
    private var lastFrontKeyframe = 0L
    private var lastRearKeyframe = 0L
    @Volatile private var lastSystemDiagnostics = JSONObject()

    override fun onCreate() {
        super.onCreate()
        current = this
        CameraFrameStore.initialize(this)
        routes = RouteRecorder(this)
        imu = ImuMonitor(this).also { it.start() }
        models = ModelReadiness(this)
        driveCalibration = DriveCalibration(this)
        bridge = Esp32Bridge { }
        vision = VisionMonitor(this) { visionState = JSONObject(it.toString()) }
        assistant = FunctionGemmaAssistant(this) { action, args -> executeAiAction(action, args) }
        whisper = WhisperRecorder(this)
        speech = SpeechOutput(this)
        warnings = WarningManager(this)
        mjpegServer = MjpegServer(8766).also { it.start() }
        val code = (100000 + SecureRandom().nextInt(900000)).toString()
        server = RobotServer(code, bridge, routes, driveCalibration,
            { action, args, reply -> handleControllerAction(action, args, reply) }
        ) { clientState = it }
        discovery = UdpDiscoveryServer(server)
        bridge.start()
        server.start()
        discovery?.start()
        scheduler.scheduleWithFixedDelay({
            try {
                val snapshot = imu.snapshot()
                server.expireIdleController()
                val espSnapshot = bridge.status()
                if (espSnapshot.optBoolean("armedRight") || espSnapshot.optBoolean("armedLeft")) acquireWakeLock() else releaseWakeLock()
                if (server.controllerName() != "None") bridge.send(JSONObject().put("type", "heartbeat"))
                routes.recordImu(snapshot)
                val front = CameraFrameStore.snapshot("front")
                val rear = CameraFrameStore.snapshot("rear")
                if (routes.isRecording()) {
                    if (front != null && front.timestampMs > lastFrontKeyframe + 900L) {
                        lastFrontKeyframe = front.timestampMs; routes.recordVisualKeyframe("front", front.jpeg, front.timestampMs)
                    }
                    if (rear != null && rear.timestampMs > lastRearKeyframe + 900L) {
                        lastRearKeyframe = rear.timestampMs; routes.recordVisualKeyframe("rear", rear.jpeg, rear.timestampMs)
                    }
                }
                lastSystemDiagnostics = SystemDiagnostics.snapshot(this)
                val extras = JSONObject().put("vision", visionState).put("diagnostics", lastSystemDiagnostics)
                    .put("models", models.report()).put("routeRecording", routes.isRecording())
                    .put("driveCalibration", driveCalibration.snapshot())
                    .put("cameraStream", CameraFrameStore.status())
                    .put("cameras", JSONObject().put("frontAvailable", front != null).put("rearAvailable", rear != null))
                server.broadcastStatus(snapshot, extras)
            } catch (_: Exception) { }
        }, 500, 500, TimeUnit.MILLISECONDS)
        // A short gyro settling period is recorded; it does not by itself establish the chassis-forward mount.
        scheduler.schedule({ imu.finishStartupCalibration() }, 4, TimeUnit.SECONDS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        return START_STICKY
    }

    fun armBoth(): Boolean {
        if (server.controllerName() == "None") return false
        val sent = bridge.send(JSONObject().put("type", "arm").put("physicalRight", true).put("physicalLeft", true))
        if (sent) acquireWakeLock()
        return sent
    }
    fun disarm() { bridge.send(JSONObject().put("type", "disarm")); releaseWakeLock() }
    fun emergencyStop() { bridge.send(JSONObject().put("type", "estop")); releaseWakeLock() }
    fun resetEmergencyStop() { bridge.send(JSONObject().put("type", "reset_estop")); releaseWakeLock() }
    fun calibrateMount(): Boolean = imu.calibrateMount()
    fun setCameraStreamProfile(profile: String): JSONObject = CameraFrameStore.setProfile(this, profile)
    fun startRoute(): String { lastFrontKeyframe = 0L; lastRearKeyframe = 0L; return routes.start().absolutePath }
    fun stopRoute(): String = routes.stop()?.absolutePath ?: "No active route"
    fun getClientState(): String = clientState
    fun startVision(): Boolean = vision.start()
    fun stopVision() = vision.stop()
    fun visualRouteSummary(): JSONObject {
        val route = routes.latestRoute()
        val rear = CameraFrameStore.snapshot("rear")
        val front = CameraFrameStore.snapshot("front")
        val frame = rear ?: front
        val camera = if (rear != null) "rear" else "front"
        if (route == null || frame == null) return JSONObject().put("ready", false)
            .put("reason", if (route == null) "No saved route" else "No active camera frame")
        val match = routes.routeVisualMatch(camera, frame.jpeg)
        return JSONObject().put("ready", false).put("motionAllowed", false).put("route", route.name)
            .put("camera", camera).put("visualMatchFound", match?.found ?: false)
            .put("visualMatchDistanceBits", match?.distanceBits ?: -1)
            .put("visualKeyframes", match?.totalKeyframes ?: 0)
            .put("message", "Visual landmark comparison only. Manual supervised return; no autonomous motor drive.")
    }
    fun visionStatus(): JSONObject = vision.status()
    fun diagnosticStatus(): JSONObject = JSONObject(lastSystemDiagnostics.toString())
    fun loadFunctionGemma(callback: (Boolean, String) -> Unit) = assistant.load(callback)
    fun askFunctionGemma(text: String, callback: (String) -> Unit) = assistant.ask(text, callback)

    fun transcribeVoice(callback: (String) -> Unit) = whisper.transcribe(8) { text ->
        when (VoiceCommandRouter.parse(text)) {
            VoiceCommandRouter.Intent.STOP -> emergencyStop()
            VoiceCommandRouter.Intent.PAUSE -> disarm()
            VoiceCommandRouter.Intent.RETURN_GUIDE -> { /* visual guide is advisory; no motor motion */ }
            else -> Unit
        }
        callback(text)
    }

    private fun executeAiAction(action: String, args: JSONObject): JSONObject = when (action) {
        "get_robot_status" -> JSONObject().put("ok", true).put("imu", imu.snapshot()).put("esp32", bridge.status())
            .put("controller", server.controllerName()).put("vision", vision.status()).put("driveCalibration", driveCalibration.snapshot())
        "draft_warning" -> JSONObject().put("ok", true).put("draft", args.optString("text").take(180)).put("requiresUserApproval", true)
        "request_return_home" -> JSONObject().put("ok", false).put("motionAllowed", false)
            .put("reason", "Return-to-Home is visual guidance only; autonomous motion has not been validated")
        "pause_autonomy" -> { disarm(); JSONObject().put("ok", true).put("message", "Drive disarmed") }
        else -> JSONObject().put("ok", false).put("reason", "Action is not allowlisted")
    }

    /**
     * Remote operator-console actions execute on the Brain. The tablet only sends intent;
     * camera inference, model loading, audio capture, route storage and sensor reads stay here.
     */
    private fun handleControllerAction(action: String, args: JSONObject, reply: (JSONObject) -> Unit) {
        try {
            when (action) {
                "camera_profile_set" -> {
                    val profile = args.optString("profile").trim().lowercase(java.util.Locale.US)
                    if (profile !in setOf("economy", "balanced", "sharp")) {
                        reply(JSONObject().put("ok", false)
                            .put("reason", "Unsupported camera profile. Use economy, balanced or sharp."))
                    } else {
                        val settings = setCameraStreamProfile(profile)
                        reply(JSONObject().put("ok", true).put("cameraStream", settings)
                            .put("message", "Camera stream profile set to ${profile.uppercase(java.util.Locale.US)}"))
                    }
                }
                "model_status" -> reply(JSONObject().put("ok", true)
                    .put("summary", models.summary()).put("inventory", models.report()))
                "vision_start" -> {
                    val started = vision.start()
                    reply(JSONObject().put("ok", started).put("status", vision.status()))
                }
                "vision_stop" -> {
                    vision.stop()
                    reply(JSONObject().put("ok", true).put("status", vision.status()))
                }
                "vision_status" -> reply(JSONObject().put("ok", true).put("status", vision.status()))
                "functiongemma_load" -> assistant.load { ok, message ->
                    reply(JSONObject().put("ok", ok).put("message", message).put("status", assistant.status()))
                }
                "functiongemma_ask" -> assistant.ask(args.optString("text")) { answer ->
                    reply(JSONObject().put("ok", true).put("answer", answer))
                }
                "whisper_transcribe" -> whisper.transcribe(8) { transcript ->
                    reply(JSONObject().put("ok", !transcript.startsWith("Whisper:"))
                        .put("transcript", transcript))
                }
                "tts_test" -> {
                    val phrase = args.optString("text", "Tank Brain speech test. Motors remain disarmed.")
                        .take(240).ifBlank { "Tank Brain speech test." }
                    speech.speak(phrase)
                    reply(JSONObject().put("ok", true).put("message", "Speech sent to the Brain's selected Android TTS engine"))
                }
                "drive_trim_set" -> {
                    val right = args.optDouble("physicalRightGain", 1.0).toFloat().coerceIn(0.80f, 1.20f)
                    val left = args.optDouble("physicalLeftGain", 1.0).toFloat().coerceIn(0.80f, 1.20f)
                    driveCalibration.setGains(right, left)
                    reply(JSONObject().put("ok", true).put("driveCalibration", driveCalibration.snapshot()))
                }
                "warning_show" -> {
                    val message = args.optString("text").trim().take(180)
                    if (message.isBlank()) {
                        reply(JSONObject().put("ok", false).put("reason", "Enter a warning message first"))
                    } else {
                        warnings.showApproved(message, true) { _, _ -> }
                        reply(JSONObject().put("ok", true).put("message", message)
                            .put("durationSeconds", 10).put("flashlightPulse", true))
                    }
                }
                "warning_stop" -> {
                    warnings.stop()
                    reply(JSONObject().put("ok", true).put("message", "Warning pulse stopped"))
                }
                "imu_status" -> reply(JSONObject().put("ok", true).put("imu", imu.snapshot()))
                "imu_calibrate_mount" -> {
                    val ok = imu.calibrateMount()
                    reply(JSONObject().put("ok", ok).put("imu", imu.snapshot()))
                }
                "route_start" -> reply(JSONObject().put("ok", true).put("file", startRoute()))
                "route_stop" -> reply(JSONObject().put("ok", true).put("file", stopRoute())
                    .put("recording", routes.isRecording()))
                "route_list" -> {
                    val files = org.json.JSONArray()
                    routes.listRoutes().forEach { file ->
                        files.put(JSONObject().put("name", file.name).put("bytes", file.length())
                            .put("modifiedMs", file.lastModified()))
                    }
                    reply(JSONObject().put("ok", true).put("recording", routes.isRecording()).put("routes", files))
                }
                "route_compare" -> reply(visualRouteSummary().put("ok", true))
                "system_diagnostics" -> reply(JSONObject().put("ok", true)
                    .put("diagnostics", diagnosticStatus()).put("models", models.report())
                    .put("imu", imu.snapshot()).put("esp32", bridge.status())
                    .put("driveCalibration", driveCalibration.snapshot())
                    .put("controller", server.controllerName()))
                else -> reply(JSONObject().put("ok", false).put("reason", "Unsupported Brain action: $action"))
            }
        } catch (e: Exception) {
            reply(JSONObject().put("ok", false).put("reason", e.message ?: e.javaClass.simpleName))
        }
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TankRobot::ArmedController").apply {
                setReferenceCounted(false); acquire()
            }
        } catch (_: Exception) { }
    }
    private fun releaseWakeLock() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) { }
        wakeLock = null
    }
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Tank robot connection", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Keeps the local robot connection and safety watchdog link available"
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }
    private fun buildNotification(): Notification {
        val open = Intent(this, MainActivity::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val pending = PendingIntent.getActivity(this, 0, open, flags)
        return if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Tank Brain v1.03 is running").setContentText("Local robot services active; ESP32 remains motor safety authority")
            .setSmallIcon(android.R.drawable.ic_menu_info_details).setContentIntent(pending).setOngoing(true).build()
        else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setContentTitle("Tank Brain v1.02 is running")
                .setContentText("Local robot services active").setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setContentIntent(pending).setOngoing(true).build()
        }
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        disarm(); scheduler.shutdownNow(); discovery?.stop(); server.stop(); bridge.stop(); imu.stop()
        vision.shutdown(); assistant.close(); whisper.close(); speech.close(); warnings.stop(); mjpegServer?.stop()
        CameraFrameStore.clear(); releaseWakeLock(); current = null; super.onDestroy()
    }
}
