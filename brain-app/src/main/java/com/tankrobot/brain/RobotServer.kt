package com.tankrobot.brain

import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicInteger

/** One-controller TCP server. Newline-delimited JSON is used for easy API-21 client support. */
class RobotServer(
    private val pairingCode: String,
    private val bridge: Esp32Bridge,
    private val routeRecorder: RouteRecorder,
    private val driveCalibration: DriveCalibration,
    private val onBrainAction: (String, JSONObject, (JSONObject) -> Unit) -> Unit,
    private val onClientChanged: (String) -> Unit
) {
    companion object { const val PORT = 8765 }

    private data class Peer(val socket: Socket, val writer: BufferedWriter, val name: String) {
        @Synchronized fun send(json: JSONObject) {
            try { writer.write(json.toString()); writer.newLine(); writer.flush() } catch (_: Exception) { }
        }
    }

    private val peer = AtomicReference<Peer?>(null)
    private val failedPairAttempts = AtomicInteger(0)
    @Volatile private var pairingLockoutUntilMs = 0L
    private val workers: ExecutorService = Executors.newCachedThreadPool()
    @Volatile private var running = false
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var lastControllerPingMs = 0L

    fun start() {
        if (running) return
        running = true
        workers.execute {
            try {
                val server = ServerSocket(PORT)
                serverSocket = server
                while (running) {
                    val socket = server.accept()
                    socket.tcpNoDelay = true
                    workers.execute { handle(socket) }
                }
            } catch (e: Exception) {
                if (running) onClientChanged("Brain server error: ${e.message}")
            }
        }
    }

    private fun handle(socket: Socket) {
        var myPeer: Peer? = null
        try {
            // Unauthenticated sockets must finish the one-line pairing handshake quickly.
            socket.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val first = reader.readLine() ?: return
            val hello = JSONObject(first)
            val now = System.currentTimeMillis()
            if (now < pairingLockoutUntilMs) {
                writer.write(JSONObject().put("type", "pair_rejected").put("reason", "Pairing temporarily locked after repeated invalid codes").toString())
                writer.newLine(); writer.flush()
                return
            }
            if (hello.optString("type") != "pair" || hello.optString("code") != pairingCode) {
                if (failedPairAttempts.incrementAndGet() >= 8) {
                    pairingLockoutUntilMs = now + 60_000L
                    failedPairAttempts.set(0)
                }
                writer.write(JSONObject().put("type", "pair_rejected").put("reason", "Invalid pairing code or first message").toString())
                writer.newLine(); writer.flush()
                return
            }
            failedPairAttempts.set(0)
            socket.soTimeout = 0
            val name = hello.optString("name", "Controller").take(40)
            val candidate = Peer(socket, writer, name)
            if (!peer.compareAndSet(null, candidate)) {
                candidate.send(JSONObject().put("type", "busy").put("reason", "Another controller currently owns driving authority"))
                return
            }
            myPeer = candidate
            lastControllerPingMs = System.currentTimeMillis()
            candidate.send(JSONObject().put("type", "paired").put("robot", "ESP32-Tank").put("serverIp", localIpv4())
                .put("esp32Connected", bridge.isConnected()).put("message", "Paired. Motors remain disarmed until explicitly armed."))
            onClientChanged("Controller paired: $name (${socket.inetAddress.hostAddress})")

            while (running && !socket.isClosed) {
                val line = reader.readLine() ?: break
                if (line.length > 8192) continue
                val cmd = try { JSONObject(line) } catch (_: Exception) { continue }
                handleCommand(candidate, cmd)
            }
        } catch (_: Exception) {
        } finally {
            if (myPeer != null && peer.compareAndSet(myPeer, null)) {
                onClientChanged("Controller disconnected; ESP32 will stop on link/command timeout")
                try { bridge.send(JSONObject().put("type", "disarm")) } catch (_: Exception) { }
            }
            try { socket.close() } catch (_: Exception) { }
        }
    }

    private fun handleCommand(source: Peer, cmd: JSONObject) {
        lastControllerPingMs = System.currentTimeMillis()
        when (cmd.optString("type")) {
            "drive" -> {
                val requestedRight = cmd.optInt("physicalRight", 0).coerceIn(-100, 100)
                val requestedLeft = cmd.optInt("physicalLeft", 0).coerceIn(-100, 100)
                val calibrated = driveCalibration.apply(requestedRight, requestedLeft)
                val right = calibrated.first
                val left = calibrated.second
                // Controller values are normalized to +/-100. Map them to firmware PWM only after trim.
                val pwmRight = (right * 150 / 100).coerceIn(-150, 150)
                val pwmLeft = (left * 150 / 100).coerceIn(-150, 150)
                val ok = bridge.send(JSONObject().put("type", "drive").put("physicalRight", pwmRight).put("physicalLeft", pwmLeft))
                routeRecorder.recordDrive(pwmRight, pwmLeft)
                if (!ok) source.send(JSONObject().put("type", "warning").put("message", "ESP32 is not connected; drive command was not delivered"))
            }
            "arm" -> {
                val ok = bridge.send(JSONObject().put("type", "arm")
                    .put("physicalRight", cmd.optBoolean("physicalRight", true))
                    .put("physicalLeft", cmd.optBoolean("physicalLeft", true)))
                if (!ok) source.send(JSONObject().put("type", "warning").put("message", "ESP32 is offline; cannot arm"))
            }
            "disarm" -> bridge.send(JSONObject().put("type", "disarm"))
            "estop" -> {
                bridge.send(JSONObject().put("type", "estop"))
                source.send(JSONObject().put("type", "ack").put("message", "E-stop requested"))
            }
            "reset_estop" -> {
                bridge.send(JSONObject().put("type", "reset_estop"))
                source.send(JSONObject().put("type", "ack").put("message", "Reset requested; motors remain disarmed"))
            }
            "request_return_home" -> {
                val route = routeRecorder.latestRoute()
                val frame = CameraFrameStore.snapshot("rear") ?: CameraFrameStore.snapshot("front")
                val camera = if (CameraFrameStore.snapshot("rear") != null) "rear" else "front"
                val match = if (route != null && frame != null) routeRecorder.routeVisualMatch(camera, frame.jpeg) else null
                source.send(JSONObject().put("type", "rth_status")
                    .put("ready", false).put("motionAllowed", false)
                    .put("route", route?.name ?: "none")
                    .put("visualMatchFound", match?.found ?: false)
                    .put("visualMatchDistanceBits", match?.distanceBits ?: -1)
                    .put("visualKeyframes", match?.totalKeyframes ?: 0)
                    .put("message", "Guided return only: follow the camera feed and landmarks manually. No autonomous motor commands are enabled."))
            }
            "pause_autonomy" -> {
                bridge.send(JSONObject().put("type", "disarm"))
                source.send(JSONObject().put("type", "ack").put("message", "Pause requested; drive output disarmed"))
            }
            "set_mode" -> {
                val mode = cmd.optString("mode", "manual").take(20)
                source.send(JSONObject().put("type", "mode_status").put("mode", mode)
                    .put("motionAllowed", mode == "manual" || mode == "assisted"))
            }
            "brain_action" -> {
                val action = cmd.optString("action").take(48)
                val args = cmd.optJSONObject("args") ?: JSONObject()
                val requestId = cmd.optString("requestId").take(80)
                onBrainAction(action, args) { result ->
                    source.send(JSONObject().put("type", "brain_action_result")
                        .put("action", action).put("requestId", requestId).put("result", result))
                }
            }
            "ping" -> source.send(JSONObject().put("type", "pong"))
            else -> source.send(JSONObject().put("type", "warning").put("message", "Unknown command"))
        }
    }

    fun broadcastStatus(imu: JSONObject, extras: JSONObject = JSONObject()) {
        val p = peer.get() ?: return
        val status = JSONObject().put("type", "status")
            .put("brainIp", localIpv4())
            .put("cameraPort", 8766)
            .put("esp32", bridge.status())
            .put("imu", imu)
            .put("controllerConnected", true)
            .put("timestampMs", System.currentTimeMillis())
        val keys = extras.keys()
        while (keys.hasNext()) { val key = keys.next(); status.put(key, extras.opt(key)) }
        p.send(status)
    }

    fun controllerName(): String = peer.get()?.name ?: "None"

    /** Expire a silent tablet even if its TCP connection has not yet reported a disconnect. */
    fun expireIdleController() {
        val active = peer.get() ?: return
        if (System.currentTimeMillis() - lastControllerPingMs > 1500L) {
            try { active.socket.close() } catch (_: Exception) { }
        }
    }

    fun pairingCode(): String = pairingCode
    fun address(): String = localIpv4()

    fun stop() {
        running = false
        try { peer.getAndSet(null)?.socket?.close() } catch (_: Exception) { }
        try { serverSocket?.close() } catch (_: Exception) { }
        workers.shutdownNow()
    }

    private fun localIpv4(): String {
        try {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces()).sortedBy { intf ->
                when {
                    intf.name.startsWith("wlan", ignoreCase = true) -> 0
                    intf.name.contains("wifi", ignoreCase = true) -> 0
                    intf.name.startsWith("p2p", ignoreCase = true) -> 1
                    else -> 2
                }
            }
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (address in Collections.list(intf.inetAddresses)) {
                    if (address is Inet4Address && !address.isLoopbackAddress) return address.hostAddress ?: "unknown"
                }
            }
        } catch (_: Exception) { }
        return "unknown"
    }
}
