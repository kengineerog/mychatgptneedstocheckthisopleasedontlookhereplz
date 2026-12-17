package com.tankrobot.backup;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Toast;
import org.json.JSONObject;

/** API-21-compatible touch controller. The ESP32 remains responsible for motor safety. */
public class MainActivity extends Activity implements RobotClient.Listener {
    protected String displayTitle() { return "TANK BACKUP CONTROLLER"; }
    protected String deviceDescription() { return "Moto G 2nd generation • Android 6.0"; }
    protected String clientName() { return "Moto G 2nd generation backup"; }

    private RobotClient client;
    private EditText ipInput, codeInput;
    private TextView status, telemetry, leftLabel, rightLabel, speedLabel;
    private VerticalSeekBar leftSlider, rightSlider;
    private JoystickPad joystick;
    private WebView liveCameras;
    private LinearLayout root;
    private int uiLeft, uiRight;
    private boolean driveTouchActive, joystickMode, headingHold;
    private int speedPercent = 65;
    private double latestYaw, headingTarget;
    private long lastStatusAtMs;
    private boolean imuAvailable, imuBiasReady;
    private String brainIp = "10.10.10.10";
    private final Handler driveHandler = new Handler(Looper.getMainLooper());
    private final Runnable driveHeartbeat = new Runnable() {
        @Override public void run() {
            if (driveTouchActive && client != null && client.isPaired()) {
                sendCurrentDrive();
                driveHandler.postDelayed(this, 220);
            }
        }
    };
    private final Runnable statusFreshness = new Runnable() {
        @Override public void run() {
            if (client != null && client.isPaired() && lastStatusAtMs > 0L) {
                long age = android.os.SystemClock.elapsedRealtime() - lastStatusAtMs;
                status.setText(age > 2200L ? "PAIRED  •  TELEMETRY STALE (" + age + " ms)" : "PAIRED  •  TELEMETRY LIVE");
            }
            driveHandler.postDelayed(this, 1000L);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        client = new RobotClient(this, clientName());
        buildUi();
    }

    private void buildUi() {
        // Keep the two most important safety actions outside the scrolling content.
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF10151D);
        LinearLayout safetyBar = new LinearLayout(this);
        safetyBar.setOrientation(LinearLayout.HORIZONTAL);
        safetyBar.setPadding(8, 6, 8, 6);
        safetyBar.setBackgroundColor(0xFF1A2634);
        safetyBar.addView(button("E-STOP", 0xFFB3261E, v -> {
            releaseAndStopOnly(); if (client != null) client.send("estop");
        }), new LinearLayout.LayoutParams(0, -2, 1f));
        safetyBar.addView(button("DISARM", 0xFF455A64, v -> releaseAndDisarm()),
                new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(safetyBar, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(18, 12, 18, 18); root.setBackgroundColor(0xFF10151D);
        scroll.addView(root);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(text(displayTitle() + "  v1.01.5", 25, true));
        root.addView(text(deviceDescription(), 13, false));
        status = text("NOT CONNECTED  •  MOTORS SHOULD REMAIN DISARMED", 15, true); root.addView(status);

        root.addView(section("Pairing"));
        ipInput = new EditText(this); ipInput.setSingleLine(true); ipInput.setText("10.10.10.10"); ipInput.setHint("Brain IP address"); root.addView(ipInput, matchWrap());
        codeInput = new EditText(this); codeInput.setSingleLine(true); codeInput.setInputType(2); codeInput.setHint("6-digit pairing code from Tank Brain"); root.addView(codeInput, matchWrap());
        root.addView(button("DISCOVER BRAIN", 0xFF1769AA, v -> client.discover()));
        root.addView(button("PAIR / CONNECT", 0xFF1769AA, v -> {
            String ip = ipInput.getText().toString().trim();
            String code = codeInput.getText().toString().trim();
            if (ip.isEmpty() || code.length() != 6) { toast("Enter the Brain IP and six-digit pairing code"); return; }
            client.connect(ip, 8765, code); status.setText("Connecting to Tank Brain…");
        }));
        root.addView(button("DISCONNECT", 0xFF455A64, v -> releaseAndDisarm()));

        root.addView(section("LIVE VIEW  •  FRONT + REAR"));
        liveCameras = new WebView(this);
        WebSettings liveSettings = liveCameras.getSettings(); liveSettings.setJavaScriptEnabled(false); liveSettings.setLoadsImagesAutomatically(true);
        liveCameras.setBackgroundColor(0xFF080B10);
        liveCameras.loadUrl("http://" + brainIp + ":8766/");
        root.addView(liveCameras, new LinearLayout.LayoutParams(-1, 230));
        root.addView(button("REFRESH LIVE CAMERAS", 0xFF536B7A, v -> liveCameras.reload()));
        root.addView(text("Start camera capture in Tank Brain on the Redmi. Streams are local-only MJPEG; camera concurrency depends on the Redmi camera HAL.", 11, false));

        root.addView(section("Tools"));
        root.addView(button("OPEN OFFLINE DRIVE SIMULATOR  •  NO MOTOR OUTPUT", 0xFF245B75, v -> {
            startActivity(new Intent(this, DriveSimulatorActivity.class));
        }));
        root.addView(text("Try the joystick mixer, track mapping and speed profiles without connecting to the Brain or sending any drive commands.", 11, false));

        root.addView(section("Driving"));
        speedLabel = text("Speed profile: CRUISE · 65%", 14, true); root.addView(speedLabel);
        LinearLayout profiles = new LinearLayout(this); profiles.setOrientation(LinearLayout.HORIZONTAL);
        profiles.addView(button("ECO 40%", 0xFF536B7A, v -> setSpeed(40)), new LinearLayout.LayoutParams(0, -2, 1f));
        profiles.addView(button("CRUISE 65%", 0xFF1769AA, v -> setSpeed(65)), new LinearLayout.LayoutParams(0, -2, 1f));
        profiles.addView(button("HIGH 80%", 0xFF8A5A19, v -> setSpeed(80)), new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(profiles);
        root.addView(button("USE JOYSTICK", 0xFF1769AA, v -> showJoystick(true)));
        root.addView(button("USE DUAL SLIDERS", 0xFF536B7A, v -> showJoystick(false)));
        joystick = new JoystickPad(this, (x, y, active) -> {
            if (!joystickMode) return;
            driveTouchActive = active;
            if (active) {
                // UI left track = physical RIGHT (Driver 1); UI right track = physical LEFT (Driver 2).
                int[] mixed = DriveMath.mixJoystick(x, y); uiLeft = mixed[0]; uiRight = mixed[1];
                startDriveHeartbeat();
            } else stopDriveHeartbeatAndZero();
        });
        joystick.setVisibility(View.GONE);
        root.addView(joystick, new LinearLayout.LayoutParams(-1, 280));

        LinearLayout stickPanel = new LinearLayout(this); stickPanel.setOrientation(LinearLayout.HORIZONTAL);
        stickPanel.setGravity(android.view.Gravity.CENTER);
        LinearLayout leftColumn = new LinearLayout(this); leftColumn.setOrientation(LinearLayout.VERTICAL); leftColumn.setGravity(android.view.Gravity.CENTER);
        LinearLayout rightColumn = new LinearLayout(this); rightColumn.setOrientation(LinearLayout.VERTICAL); rightColumn.setGravity(android.view.Gravity.CENTER);
        leftLabel = text("LEFT UI → RIGHT TRACK / D1: 0", 12, true); leftColumn.addView(leftLabel);
        leftSlider = addDriveSlider(true); leftColumn.addView(leftSlider, new LinearLayout.LayoutParams(100, 260));
        rightLabel = text("RIGHT UI → LEFT TRACK / D2: 0", 12, true); rightColumn.addView(rightLabel);
        rightSlider = addDriveSlider(false); rightColumn.addView(rightSlider, new LinearLayout.LayoutParams(100, 260));
        stickPanel.addView(leftColumn, new LinearLayout.LayoutParams(0, -2, 1f));
        stickPanel.addView(rightColumn, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(stickPanel);

        root.addView(button("HEADING HOLD (EXPERIMENTAL / OFF BY DEFAULT)", 0xFF65558C, v -> toggleHeadingHold()));
        root.addView(text("Heading hold captures current IMU yaw and applies a small proportional trim while driving. Verify its correction direction at low speed before relying on it.", 11, false));
        root.addView(button("ARM PHYSICAL RIGHT TRACK / DRIVER 1", 0xFF2E7D32, v -> client.sendArm(true, false)));
        root.addView(button("ARM PHYSICAL LEFT TRACK / DRIVER 2", 0xFF2E7D32, v -> client.sendArm(false, true)));
        root.addView(button("ARM BOTH TRACKS", 0xFF216B36, v -> client.sendArm(true, true)));
        root.addView(button("DISARM BOTH TRACKS", 0xFF455A64, v -> releaseAndDisarm()));

        root.addView(section("Operating modes"));
        root.addView(button("MANUAL MODE", 0xFF1769AA, v -> { client.sendMode("manual"); toast("Manual mode selected"); }));
        root.addView(button("ASSISTED MODE (HEADING HOLD + VISION ADVISORY)", 0xFF65558C, v -> { client.sendMode("assisted"); toast("Assisted mode selected; no AI motor control"); }));
        root.addView(button("RETURN-TO-HOME GUIDE (NO AUTONOMOUS DRIVE)", 0xFF8A5A19, v -> client.send("request_return_home")));
        root.addView(button("MANUAL TAKEOVER / PAUSE ASSISTANCE", 0xFF455A64, v -> { client.sendMode("manual"); client.send("pause_autonomy"); releaseAndStopOnly(); }));

        root.addView(section("Cameras and telemetry"));
        root.addView(button("OPEN FULL-SCREEN FRONT + REAR FEEDS", 0xFF1769AA, v -> {
            Intent intent = new Intent(this, CameraViewerActivity.class); intent.putExtra("brainIp", brainIp); startActivity(intent);
        }));
        telemetry = text("Awaiting paired status…", 13, false); root.addView(telemetry);
        root.addView(button("REFRESH STATUS", 0xFF536B7A, v -> client.send("ping")));

        root.addView(section("Emergency stop"));
        root.addView(button("E-STOP", 0xFFB3261E, v -> {
            releaseAndStopOnly(); client.send("estop"); toast("E-stop sent to Tank Brain / ESP32");
        }));
        root.addView(button("RESET E-STOP (MOTORS STAY DISARMED)", 0xFF8A4B08, v -> client.send("reset_estop")));
        root.addView(text("Only one controller can pair for drive authority. A controller disconnect causes the Brain/ESP32 failsafe to stop and disarm. E-stop is available independently of AI and navigation.", 11, false));
        setContentView(page);
    }

    private VerticalSeekBar addDriveSlider(final boolean uiIsLeft) {
        VerticalSeekBar bar = new VerticalSeekBar(this);
        bar.setMax(200); bar.setProgress(100);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF22B8A5));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFEAF2F7));
        bar.setTouchStateListener(active -> {
            if (joystickMode) return;
            if (active) { driveTouchActive = true; startDriveHeartbeat(); }
            else stopDriveHeartbeatAndZero();
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress - 100;
                if (uiIsLeft) { uiLeft = value; leftLabel.setText("LEFT UI → RIGHT TRACK / D1: " + value); }
                else { uiRight = value; rightLabel.setText("RIGHT UI → LEFT TRACK / D2: " + value); }
                if (fromUser && !joystickMode) { driveTouchActive = true; startDriveHeartbeat(); }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { if (!joystickMode) { driveTouchActive = true; startDriveHeartbeat(); } }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { if (!joystickMode) stopDriveHeartbeatAndZero(); }
        });
        return bar;
    }

    private void showJoystick(boolean show) {
        joystickMode = show; joystick.setVisibility(show ? View.VISIBLE : View.GONE);
        leftSlider.setEnabled(!show); rightSlider.setEnabled(!show);
        stopDriveHeartbeatAndZero();
    }
    private void setSpeed(int percent) { speedPercent = percent; speedLabel.setText("Speed profile: " + (percent == 40 ? "ECO" : percent == 65 ? "CRUISE" : "HIGH") + " · " + percent + "%"); }
    private void toggleHeadingHold() {
        if (!client.isPaired()) { toast("Pair with the Brain first"); return; }
        if (!imuAvailable || !imuBiasReady) { toast("Heading hold needs an available IMU and completed startup gyro calibration."); return; }
        headingHold = !headingHold;
        headingTarget = latestYaw;
        toast(headingHold ? "Heading hold ON at " + Math.round(headingTarget) + "°; verify direction carefully" : "Heading hold OFF");
    }
    private void sendCurrentDrive() {
        int left = uiLeft, right = uiRight;
        if (headingHold && Math.abs(left + right) > 8) {
            double error = wrap(latestYaw - headingTarget);
            int correction = (int)Math.max(-8, Math.min(8, error * 0.22));
            left -= correction; right += correction;
        }
        int[] scaled = DriveMath.scale(left, right, speedPercent);
        client.sendDrive(scaled[0], scaled[1]);
    }
    private void startDriveHeartbeat() {
        driveHandler.removeCallbacks(driveHeartbeat); sendCurrentDrive(); driveHandler.postDelayed(driveHeartbeat, 220);
    }
    private void stopDriveHeartbeatAndZero() {
        driveTouchActive = false; driveHandler.removeCallbacks(driveHeartbeat); uiLeft = 0; uiRight = 0;
        if (leftSlider != null) leftSlider.setProgress(100); if (rightSlider != null) rightSlider.setProgress(100);
        if (leftLabel != null) leftLabel.setText("UI LEFT → physical RIGHT / Driver 1: 0");
        if (rightLabel != null) rightLabel.setText("UI RIGHT → physical LEFT / Driver 2: 0");
        if (client != null) client.sendDrive(0, 0);
    }
    private void releaseAndStopOnly() { stopDriveHeartbeatAndZero(); }
    private void releaseAndDisarm() { releaseAndStopOnly(); if (client != null) client.send("disarm"); }
    private void resetSliders() { if (leftSlider != null) leftSlider.setProgress(100); if (rightSlider != null) rightSlider.setProgress(100); }
    private int clamp(int v) { return Math.max(-100, Math.min(100, v)); }
    private double wrap(double a) { while (a > 180) a -= 360; while (a < -180) a += 360; return a; }
    private TextView section(String s) { return text(s, 18, true); }
    private TextView text(String s, int size, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(0xFFE7EDF4);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); t.setPadding(0, 7, 0, 6); return t;
    }
    private Button button(String label, int color, View.OnClickListener action) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color)); b.setOnClickListener(action);
        LinearLayout.LayoutParams p = matchWrap(); p.setMargins(0, 4, 0, 4); b.setLayoutParams(p); return b;
    }
    private LinearLayout.LayoutParams matchWrap() { return new LinearLayout.LayoutParams(-1, -2); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override public void onState(String message) { runOnUiThread(() -> status.setText(message)); }
    @Override public void onJson(JSONObject value) {
        runOnUiThread(() -> {
            String type = value.optString("type");
            if ("status".equals(type)) {
                lastStatusAtMs = android.os.SystemClock.elapsedRealtime();
                brainIp = value.optString("brainIp", brainIp); ipInput.setText(brainIp);
                JSONObject esp = value.optJSONObject("esp32"), imu = value.optJSONObject("imu"), vision = value.optJSONObject("vision");
                latestYaw = imu != null ? imu.optDouble("yawDeg", latestYaw) : latestYaw;
                imuAvailable = imu != null && imu.optBoolean("available");
                imuBiasReady = imu != null && imu.optBoolean("startupBiasCalibrated");
                telemetry.setText("Brain: " + brainIp + "  •  ESP32: " + (esp != null && esp.optBoolean("connected") ? "CONNECTED" : "OFFLINE") +
                        "\nE-stop: " + (esp != null && esp.optBoolean("estop")) + "  •  Right armed: " + (esp != null && esp.optBoolean("armedRight")) +
                        "  •  Left armed: " + (esp != null && esp.optBoolean("armedLeft")) +
                        "\nIMU yaw: " + String.format(java.util.Locale.US, "%.1f°", latestYaw) + "  •  mount calibrated: " + (imu != null && imu.optBoolean("calibrated")) +
                        "\nYOLO: " + (vision != null ? vision.optString("message", "not active") : "not active") +
                        "\nStatus age: just updated" + "\nCamera relay: http://" + brainIp + ":8766/" );
            } else if ("busy".equals(type)) toast(value.optString("reason", "Another controller is connected"));
            else if ("warning".equals(type)) toast(value.optString("message", "Robot warning"));
            else if ("pair_rejected".equals(type)) toast(value.optString("reason", "Pairing rejected"));
            else if ("rth_status".equals(type)) new AlertDialog.Builder(this).setTitle("Return-to-Home visual guide")
                    .setMessage(value.optString("message", "Guided return only") + "\n\nVisual match: " + value.optBoolean("visualMatchFound") +
                            "\nKeyframes: " + value.optInt("visualKeyframes") + "\nDistance bits: " + value.optInt("visualMatchDistanceBits") +
                            "\n\nNo autonomous motor movement is enabled.").setPositiveButton("OK", null).show();
        });
    }
    @Override public void onDiscovered(String ip, int port, String name) {
        runOnUiThread(() -> { ipInput.setText(ip); brainIp = ip; toast("Found " + name + " at " + ip + ":" + port); });
    }
    @Override protected void onResume() { super.onResume(); driveHandler.removeCallbacks(statusFreshness); driveHandler.post(statusFreshness); }
    @Override protected void onPause() {
        // Touch release, app switching and screen interruption are dead-man events.
        driveHandler.removeCallbacks(statusFreshness); releaseAndDisarm(); super.onPause();
    }
    @Override protected void onDestroy() { driveHandler.removeCallbacksAndMessages(null); releaseAndDisarm(); if (client != null) client.shutdown(); if (liveCameras != null) liveCameras.destroy(); super.onDestroy(); }
}
