package com.tankrobot.controller;

import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Android 5-compatible controller connection (newline-delimited JSON over TCP). */
public final class RobotClient {
    public interface Listener {
        void onState(String message);
        void onJson(JSONObject value);
        void onDiscovered(String ip, int port, String name);
    }

    private final Listener listener;
    private final String clientName;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile Socket socket;
    private volatile BufferedWriter writer;
    private volatile boolean paired;
    private volatile boolean closed;
    private volatile ScheduledExecutorService pingScheduler;

    public RobotClient(Listener listener, String clientName) { this.listener = listener; this.clientName = clientName; }

    public void discover() {
        io.execute(() -> {
            DatagramSocket ds = null;
            try {
                ds = new DatagramSocket();
                ds.setBroadcast(true);
                ds.setSoTimeout(1800);
                byte[] payload = "TANK_DISCOVER_V1".getBytes(StandardCharsets.UTF_8);
                DatagramPacket request = new DatagramPacket(payload, payload.length,
                        InetAddress.getByName("255.255.255.255"), 39001);
                ds.send(request);
                byte[] buffer = new byte[512];
                DatagramPacket reply = new DatagramPacket(buffer, buffer.length);
                ds.receive(reply);
                String[] parts = new String(reply.getData(), reply.getOffset(), reply.getLength(), StandardCharsets.UTF_8).split("\\|");
                if (parts.length >= 4 && "TANK_BRAIN_V1".equals(parts[0])) {
                    listener.onDiscovered(parts[1], Integer.parseInt(parts[2]), parts[3]);
                    listener.onState("Found Tank Brain at " + parts[1]);
                } else {
                    listener.onState("Received an unknown discovery response");
                }
            } catch (Exception e) {
                listener.onState("Discovery did not find the Redmi. Enter its IP manually. (" + e.getMessage() + ")");
            } finally {
                if (ds != null) ds.close();
            }
        });
    }

    public void connect(String ip, int port, String pairingCode) {
        disconnectInternal(false);
        closed = false;
        io.execute(() -> {
            try {
                Socket s = new Socket();
                s.connect(new InetSocketAddress(ip, port), 3500);
                s.setTcpNoDelay(true);
                socket = s;
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                writer = out;
                JSONObject hello = new JSONObject();
                hello.put("type", "pair");
                hello.put("code", pairingCode);
                hello.put("name", clientName);
                writeLine(hello);
                String first = in.readLine();
                if (first == null) throw new IllegalStateException("Brain closed the connection before pairing");
                JSONObject response = new JSONObject(first);
                if (!"paired".equals(response.optString("type"))) {
                    listener.onJson(response);
                    throw new IllegalStateException(response.optString("reason", response.optString("type", "Pairing rejected")));
                }
                paired = true;
                pingScheduler = Executors.newSingleThreadScheduledExecutor();
                pingScheduler.scheduleAtFixedRate(() -> send("ping"), 300, 400, TimeUnit.MILLISECONDS);
                listener.onJson(response);
                listener.onState("PAIRED to " + response.optString("robot", "robot"));
                String line;
                while (!closed && (line = in.readLine()) != null) {
                    try { listener.onJson(new JSONObject(line)); } catch (Exception ignored) { }
                }
            } catch (Exception e) {
                listener.onState("Connection ended: " + e.getMessage());
            } finally {
                paired = false;
                stopPinger();
                closeSocket();
                listener.onState("Disconnected. ESP32 failsafe should leave motors disarmed.");
            }
        });
    }

    public synchronized void sendArm(boolean physicalRight, boolean physicalLeft) {
        if (!paired) return;
        try {
            JSONObject value = new JSONObject();
            value.put("type", "arm");
            value.put("physicalRight", physicalRight);
            value.put("physicalLeft", physicalLeft);
            writeLine(value);
        } catch (Exception ignored) { }
    }

    public synchronized void sendDrive(int uiLeft, int uiRight) {
        if (!paired) return;
        try {
            JSONObject value = new JSONObject();
            value.put("type", "drive");
            // Preserved historical mapping: tablet LEFT slider drives physical RIGHT track.
            value.put("physicalRight", clamp(uiLeft, -100, 100));
            value.put("physicalLeft", clamp(uiRight, -100, 100));
            writeLine(value);
        } catch (Exception ignored) { }
    }

    /** Sends a request for work to be executed by the onboard Brain, never by this tablet. */
    public synchronized void sendBrainAction(String action, String text) {
        if (!paired) return;
        try {
            JSONObject args = new JSONObject();
            if (text != null && !text.trim().isEmpty()) args.put("text", text.trim().substring(0, Math.min(1500, text.trim().length())));
            JSONObject request = new JSONObject();
            request.put("type", "brain_action");
            request.put("action", action);
            request.put("args", args);
            request.put("requestId", action + "-" + System.currentTimeMillis());
            writeLine(request);
        } catch (Exception ignored) { }
    }

    /** Changes the Redmi's phone-side JPEG stream profile from the operator console. */
    public synchronized void sendCameraProfile(String profile) {
        if (!paired) return;
        String safe = profile == null ? "" : profile.trim().toLowerCase(java.util.Locale.US);
        if (!"economy".equals(safe) && !"balanced".equals(safe) && !"sharp".equals(safe)) return;
        try {
            JSONObject args = new JSONObject();
            args.put("profile", safe);
            JSONObject request = new JSONObject();
            request.put("type", "brain_action");
            request.put("action", "camera_profile_set");
            request.put("args", args);
            request.put("requestId", "camera-profile-" + safe + "-" + System.currentTimeMillis());
            writeLine(request);
        } catch (Exception ignored) { }
    }

    public synchronized void sendBrainTrim(float physicalRightGain, float physicalLeftGain) {
        if (!paired) return;
        try {
            JSONObject args = new JSONObject();
            args.put("physicalRightGain", Math.max(0.80f, Math.min(1.20f, physicalRightGain)));
            args.put("physicalLeftGain", Math.max(0.80f, Math.min(1.20f, physicalLeftGain)));
            JSONObject request = new JSONObject();
            request.put("type", "brain_action");
            request.put("action", "drive_trim_set");
            request.put("args", args);
            request.put("requestId", "drive-trim-" + System.currentTimeMillis());
            writeLine(request);
        } catch (Exception ignored) { }
    }

    public synchronized void sendMode(String mode) {
        if (!paired) return;
        try { writeLine(new JSONObject().put("type", "set_mode").put("mode", mode)); } catch (Exception ignored) { }
    }

    public synchronized void send(String type) {
        if (!paired) return;
        try { writeLine(new JSONObject().put("type", type)); } catch (Exception ignored) { }
    }

    private synchronized void writeLine(JSONObject value) throws Exception {
        BufferedWriter out = writer;
        if (out == null) return;
        out.write(value.toString());
        out.newLine();
        out.flush();
    }

    public boolean isPaired() { return paired; }

    public void disconnect() {
        closed = true;
        stopPinger();
        if (paired) send("disarm");
        paired = false;
        closeSocket();
    }

    private void disconnectInternal(boolean sendDisarm) {
        closed = true;
        stopPinger();
        if (sendDisarm && paired) send("disarm");
        paired = false;
        closeSocket();
    }

    private void stopPinger() {
        ScheduledExecutorService p = pingScheduler;
        pingScheduler = null;
        if (p != null) p.shutdownNow();
    }

    private synchronized void closeSocket() {
        try { if (socket != null) socket.close(); } catch (Exception ignored) { }
        socket = null;
        writer = null;
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    public void shutdown() {
        disconnect();
        io.shutdownNow();
    }
}
