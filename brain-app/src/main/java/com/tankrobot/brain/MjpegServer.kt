package com.tankrobot.brain

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** LAN-only MJPEG relay for the controller apps. No WAN binding or internet upload. */
class MjpegServer(private val port: Int = 8766) {
    private val running = AtomicBoolean(false)
    private val workers = Executors.newCachedThreadPool()
    @Volatile private var server: ServerSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        workers.execute {
            try {
                val ss = ServerSocket(port)
                server = ss
                while (running.get()) {
                    val socket = ss.accept()
                    socket.tcpNoDelay = true
                    workers.execute { serve(socket) }
                }
            } catch (_: Exception) { }
        }
    }

    private fun serve(socket: Socket) {
        try {
            socket.soTimeout = 4000
            val input = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))
            val first = input.readLine() ?: return
            while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break }
            val path = first.split(' ').getOrNull(1) ?: "/"
            val output = socket.getOutputStream()
            if (path == "/" || path == "/index.html") {
                // Rear-only default: the Redmi is configured to open its back camera first.
                val html = """<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'><title>Tank camera</title><style>*{box-sizing:border-box}html,body{margin:0;min-height:100%;background:#080e16;color:#eaf2f8;font:14px Arial,sans-serif}header{padding:12px 14px;background:#111c29;border-bottom:1px solid #26394c}header strong{color:#20c5c2;letter-spacing:1.2px}header small{display:block;color:#9cb0c2;margin-top:4px}main{padding:8px}img{display:block;width:100%;height:calc(100vh - 94px);min-height:240px;object-fit:contain;background:#03070b;border:1px solid #344253}</style></head><body><header><strong>TANK ROBOT / CAMERA</strong><small>Live feed relayed locally from the Redmi Brain</small><nav><button onclick="feed.src='/rear.mjpg'">REAR</button><button onclick="feed.src='/front.mjpg'">FRONT</button></nav></header><main><img id='feed' src='/rear.mjpg' alt='Selected camera stream'></main></body></html>""".toByteArray(StandardCharsets.UTF_8)
                output.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                output.write(html); output.flush()
                return
            }
            val camera = when (path.substringBefore('?')) { "/front.mjpg" -> "front"; "/rear.mjpg" -> "rear"; else -> null }
            if (camera == null) {
                output.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)); output.flush(); return
            }
            output.write("HTTP/1.1 200 OK\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)); output.flush()
            var lastTimestamp = 0L
            while (running.get() && !socket.isClosed) {
                val frame = CameraFrameStore.snapshot(camera)
                if (frame != null && frame.timestampMs != lastTimestamp) {
                    val header = "--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.jpeg.size}\r\nX-Timestamp: ${frame.timestampMs}\r\n\r\n"
                    output.write(header.toByteArray(StandardCharsets.US_ASCII))
                    output.write(frame.jpeg)
                    output.write("\r\n".toByteArray(StandardCharsets.US_ASCII))
                    output.flush()
                    lastTimestamp = frame.timestampMs
                }
                Thread.sleep(80)
            }
        } catch (_: Exception) {
        } finally { try { socket.close() } catch (_: Exception) { } }
    }

    fun stop() {
        running.set(false)
        try { server?.close() } catch (_: Exception) { }
        server = null
        workers.shutdownNow()
    }
}
