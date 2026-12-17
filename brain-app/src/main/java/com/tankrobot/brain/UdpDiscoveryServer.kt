package com.tankrobot.brain

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/** Responds to controller broadcasts. Manual IP entry remains available as a fallback. */
class UdpDiscoveryServer(private val robotServer: RobotServer) {
    @Volatile private var running = false
    private val executor = Executors.newSingleThreadExecutor()
    private var socket: DatagramSocket? = null

    fun start() {
        if (running) return
        running = true
        executor.execute {
            try {
                val ds = DatagramSocket(null)
                ds.reuseAddress = true
                ds.bind(InetSocketAddress("0.0.0.0", 39001))
                socket = ds
                val buffer = ByteArray(512)
                while (running) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    ds.receive(packet)
                    val message = String(packet.data, packet.offset, packet.length, Charsets.UTF_8).trim()
                    if (message == "TANK_DISCOVER_V1") {
                        val reply = "TANK_BRAIN_V1|${robotServer.address()}|${RobotServer.PORT}|ESP32-Tank"
                            .toByteArray(Charsets.UTF_8)
                        ds.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                    }
                }
            } catch (_: Exception) { }
        }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: Exception) { }
        executor.shutdownNow()
    }
}
