package com.tankrobot.brain

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Redmi -> ESP32 WebSocket bridge. The ESP32 remains the final motor safety authority. */
class Esp32Bridge(private val onStatus: (JSONObject) -> Unit) {
    companion object {
        // Must exactly match BRAIN_TOKEN in firmware/TankFirmware/TankFirmware.ino.
        private const val ESP32_BRAIN_TOKEN = "7f3a91c2d8e64b0f9a5c31e7d2b84610"
    }
    private val client = OkHttpClient.Builder().pingInterval(5, TimeUnit.SECONDS).build()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val connecting = AtomicBoolean(false)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var connected = false
    @Volatile private var latest = JSONObject().put("connected", false)
    @Volatile private var running = false

    fun start() {
        if (running) return
        running = true
        scheduler.scheduleWithFixedDelay({
            if (running && !connected && connecting.compareAndSet(false, true)) connectNow()
        }, 0, 3, TimeUnit.SECONDS)
    }

    private fun connectNow() {
        val request = Request.Builder().url("ws://10.10.10.10:81/").build()
        try {
            socket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    connecting.set(false)
                    connected = true
                    webSocket.send(JSONObject().put("type", "hello").put("client", "TankBrain")
                        .put("token", ESP32_BRAIN_TOKEN).toString())
                    update(JSONObject().put("connected", true).put("message", "ESP32 WebSocket connected"))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        val parsed = JSONObject(text)
                        if (parsed.optString("type") == "status") {
                            parsed.put("connected", true)
                            update(parsed)
                        }
                    } catch (_: Exception) { }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    connected = false
                    connecting.set(false)
                    update(JSONObject().put("connected", false).put("message", "ESP32 link closed"))
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    connected = false
                    connecting.set(false)
                    update(JSONObject().put("connected", false).put("message", "ESP32 offline: ${t.message ?: "connection failed"}"))
                }
            })
        } catch (e: Exception) {
            connecting.set(false)
            connected = false
            update(JSONObject().put("connected", false).put("message", "ESP32 connection error: ${e.message}"))
        }
    }

    fun send(message: JSONObject): Boolean {
        if (!connected) return false
        return try { socket?.send(message.toString()) ?: false } catch (_: Exception) { false }
    }

    private fun update(value: JSONObject) {
        latest = value
        onStatus(value)
    }

    fun status(): JSONObject = JSONObject(latest.toString())
    fun isConnected(): Boolean = connected

    fun stop() {
        running = false
        try { send(JSONObject().put("type", "disarm")) } catch (_: Exception) { }
        socket?.close(1000, "TankBrain stopping")
        socket = null
        connected = false
        scheduler.shutdownNow()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }
}
