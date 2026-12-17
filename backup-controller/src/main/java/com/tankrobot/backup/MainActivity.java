package com.tankrobot.backup;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;

/**
 * TankRobot v1.02 field cockpit.
 * API 21 compatible. AI is advisory only; motor safety remains on the Brain/ESP32.
 */
public class MainActivity extends Activity implements RobotClient.Listener {
    protected String displayTitle() { return "TANK BACKUP CONTROLLER"; }
    protected String deviceDescription() { return "Moto G 2nd generation • Android 6.0"; }
    protected String clientName() { return "Moto G 2nd generation backup"; }

    private static final int BG = 0xFF080E16;
    private static final int PANEL = 0xFF111C29;
    private static final int PANEL_ALT = 0xFF172536;
    private static final int LINE = 0xFF26394C;
    private static final int TEXT = 0xFFEAF2F8;
    private static final int MUTED = 0xFF9CB0C2;
    private static final int CYAN = 0xFF20C5C2;
    private static final int BLUE = 0xFF2479B9;
    private static final int GREEN = 0xFF25845A;
    private static final int AMBER = 0xFFC18435;
    private static final int RED = 0xFFB73535;

    private RobotClient client;
    private EditText ipInput, codeInput;
    private TextView status, telemetry, leftLabel, rightLabel, speedLabel, aiSummary, cameraCaption;
    private MiniCompassView headingCompass;
    private VerticalSeekBar leftSlider, rightSlider;
    private JoystickPad joystick;
    private WebView liveCameras;
    private LinearLayout root;
    private TextView brainConsoleOutput;
    private EditText brainPromptInput;
    private SeekBar brainRightTrim, brainLeftTrim;
    private TextView brainRightTrimLabel, brainLeftTrimLabel;

    /** Parent scroll container never intercepts while the joystick owns a pointer. */
    private static final class JoystickScrollView extends ScrollView {
        private JoystickPad activeJoystick;
        JoystickScrollView(android.content.Context context) { super(context); setFillViewport(true); }
        void setJoystick(JoystickPad value) { activeJoystick = value; }
        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (activeJoystick != null && activeJoystick.isGestureActive()) return false;
            return super.onInterceptTouchEvent(event);
        }
    }
    private int uiLeft, uiRight;
    private boolean driveTouchActive, joystickMode, headingHold;
    private int speedPercent = 70;
    private double latestYaw, headingTarget;
    private long lastStatusAtMs;
    private boolean imuAvailable, imuBiasReady, detailedTelemetry = true;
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
                status.setText(age > 2200L ? "LINK  •  TELEMETRY STALE / " + age + " ms" : "LINK  •  TELEMETRY LIVE");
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
        boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(BG);

        // Persistent safety rail: never buried inside the scrolling cockpit.
        LinearLayout safety = new LinearLayout(this);
        safety.setOrientation(LinearLayout.HORIZONTAL);
        safety.setGravity(Gravity.CENTER_VERTICAL);
        safety.setPadding(dp(10), dp(5), dp(10), dp(5));
        safety.setBackgroundColor(0xFF101923);
        Button estop = button("■  E-STOP", RED, v -> {
            releaseAndStopOnly();
            if (client != null) client.send("estop");
            toast("Emergency stop command sent");
        });
        estop.setTextSize(15);
        safety.addView(estop, new LinearLayout.LayoutParams(0, dp(52), 1.25f));
        Button disarm = button("DISARM", 0xFF35485B, v -> releaseAndDisarm());
        safety.addView(disarm, weighted(1f, dp(52)));
        Button resetLatch = button("RESET LATCH", AMBER, v -> {
            if (client != null) client.send("reset_estop");
            toast("E-stop reset requested; tracks remain disarmed");
        });
        safety.addView(resetLatch, weighted(1f, dp(52)));
        page.addView(safety, matchWrap());

        JoystickScrollView scroll = new JoystickScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(wide ? 16 : 11), dp(12), dp(wide ? 16 : 11), dp(22));
        root.setBackgroundColor(BG);
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout masthead = new LinearLayout(this);
        masthead.setOrientation(LinearLayout.HORIZONTAL);
        masthead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView eyebrow = text("TANK SYSTEMS  /  REMOTE OPERATIONS", 10, true, CYAN);
        brand.addView(eyebrow);
        brand.addView(text("FIELD COCKPIT", 25, true, TEXT));
        brand.addView(text(displayTitle() + "  •  v1.02", 11, false, MUTED));
        masthead.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView modeTag = text("MANUAL FIRST\nAI ADVISORY", 10, true, CYAN);
        modeTag.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        masthead.addView(modeTag, new LinearLayout.LayoutParams(-2, -2));
        root.addView(masthead, matchWrap());

        status = text("●  NOT CONNECTED  /  MOTORS DISARMED", 12, true, AMBER);
        status.setPadding(dp(12), dp(10), dp(12), dp(10));
        status.setBackground(roundRect(PANEL_ALT, LINE, 10));
        LinearLayout.LayoutParams statusLp = matchWrap();
        statusLp.topMargin = dp(12);
        root.addView(status, statusLp);

        LinearLayout workspace = new LinearLayout(this);
        workspace.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout primary = new LinearLayout(this);
        primary.setOrientation(LinearLayout.VERTICAL);
        LinearLayout secondary = new LinearLayout(this);
        secondary.setOrientation(LinearLayout.VERTICAL);
        if (wide) {
            workspace.addView(primary, new LinearLayout.LayoutParams(0, -2, 1.45f));
            LinearLayout.LayoutParams secondaryLp = new LinearLayout.LayoutParams(0, -2, 1f);
            secondaryLp.leftMargin = dp(12);
            workspace.addView(secondary, secondaryLp);
        } else {
            workspace.addView(primary, matchWrap());
            workspace.addView(secondary, matchWrap());
        }
        LinearLayout.LayoutParams workLp = matchWrap();
        workLp.topMargin = dp(12);
        root.addView(workspace, workLp);

        // Camera-first mission view.
        LinearLayout cameraCard = card();
        cameraCard.addView(sectionHeader("REAR CAMERA", "BRAIN / MJPEG RELAY"));
        liveCameras = new WebView(this);
        WebSettings settings = liveCameras.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkImage(false);
        liveCameras.setBackgroundColor(0xFF03070B);
        liveCameras.setVerticalScrollBarEnabled(false);
        liveCameras.setHorizontalScrollBarEnabled(false);
        liveCameras.loadUrl(cameraUrl());
        cameraCard.addView(liveCameras, new LinearLayout.LayoutParams(-1, dp(wide ? 330 : 230)));
        cameraCaption = text("CAMERA RELAY  •  WAITING FOR BRAIN", 10, true, MUTED);
        cameraCard.addView(cameraCaption);
        headingCompass = new MiniCompassView(this);
        cameraCard.addView(headingCompass, new LinearLayout.LayoutParams(-1, dp(66)));
        LinearLayout cameraActions = horizontal();
        cameraActions.addView(button("↻  REFRESH", 0xFF344B60, v -> {
            if (liveCameras != null) liveCameras.reload();
        }), weighted(1f, dp(44)));
        cameraActions.addView(button("EXPAND VIEW", BLUE, v -> openCameraViewer()), weighted(1f, dp(44)));
        cameraCard.addView(cameraActions);
        cameraCard.addView(text("PHONE-SIDE STREAM PROFILE", 9, true, MUTED));
        LinearLayout cameraProfiles = horizontal();
        cameraProfiles.addView(button("ECO\n320×240", 0xFF344B60, v -> requestCameraProfile("economy")), weighted(1f, dp(48)));
        cameraProfiles.addView(button("BALANCED\n640×480", BLUE, v -> requestCameraProfile("balanced")), weighted(1f, dp(48)));
        cameraProfiles.addView(button("SHARP\n640×480", 0xFF77511F, v -> requestCameraProfile("sharp")), weighted(1f, dp(48)));
        cameraCard.addView(cameraProfiles);
        primary.addView(cameraCard, matchWrap());

        // Connection is compact, but still available from the cockpit.
        LinearLayout linkCard = card();
        linkCard.addView(sectionHeader("BRAIN LINK", "DISCOVERY / PAIRING"));
        ipInput = new EditText(this);
        ipInput.setSingleLine(true);
        ipInput.setText(brainIp);
        ipInput.setHint("Tank Brain IP address");
        styleInput(ipInput);
        linkCard.addView(ipInput, matchWrap());
        codeInput = new EditText(this);
        codeInput.setSingleLine(true);
        codeInput.setInputType(2);
        codeInput.setHint("6-digit pairing code");
        styleInput(codeInput);
        linkCard.addView(codeInput, matchWrap());
        LinearLayout linkActions = horizontal();
        linkActions.addView(button("DISCOVER", 0xFF344B60, v -> client.discover()), weighted(1f, dp(44)));
        linkActions.addView(button("PAIR / CONNECT", BLUE, v -> connectBrain()), weighted(1.2f, dp(44)));
        linkCard.addView(linkActions);
        linkCard.addView(button("DISCONNECT + DISARM", 0xFF35485B, v -> releaseAndDisarm()));
        primary.addView(linkCard, withTop(matchWrap(), 10));

        // Drive station.
        LinearLayout driveCard = card();
        driveCard.addView(sectionHeader("DRIVE STATION", "DUAL TRACK CONTROL"));
        speedLabel = text("CRUISE  /  70% OUTPUT CAP", 12, true, CYAN);
        driveCard.addView(speedLabel);
        LinearLayout profiles = horizontal();
        profiles.addView(button("ECO\n40%", 0xFF344B60, v -> setSpeed(40)), weighted(1f, dp(54)));
        profiles.addView(button("CRUISE\n70%", BLUE, v -> setSpeed(70)), weighted(1f, dp(54)));
        profiles.addView(button("HIGH\n100%", 0xFF77511F, v -> setSpeed(100)), weighted(1f, dp(54)));
        driveCard.addView(profiles);
        LinearLayout driveModes = horizontal();
        driveModes.addView(button("JOYSTICK", CYAN, v -> showJoystick(true)), weighted(1f, dp(44)));
        driveModes.addView(button("DUAL SLIDERS", 0xFF344B60, v -> showJoystick(false)), weighted(1f, dp(44)));
        driveCard.addView(driveModes);
        joystick = new JoystickPad(this, (x, y, active) -> {
            if (!joystickMode) return;
            driveTouchActive = active;
            if (active) {
                // UI LEFT = physical RIGHT / Driver 1; UI RIGHT = physical LEFT / Driver 2.
                int[] mixed = DriveMath.mixJoystick(x, y);
                uiLeft = mixed[0];
                uiRight = mixed[1];
                startDriveHeartbeat();
            } else stopDriveHeartbeatAndZero();
        });
        joystick.setVisibility(View.GONE);
        scroll.setJoystick(joystick);
        driveCard.addView(joystick, new LinearLayout.LayoutParams(-1, dp(245)));

        LinearLayout sticks = new LinearLayout(this);
        sticks.setOrientation(LinearLayout.HORIZONTAL);
        sticks.setGravity(Gravity.CENTER);
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setGravity(Gravity.CENTER);
        LinearLayout rightCol = new LinearLayout(this);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setGravity(Gravity.CENTER);
        leftLabel = text("LEFT UI → RIGHT / D1: 0", 10, true, TEXT);
        leftCol.addView(leftLabel);
        leftSlider = addDriveSlider(true);
        leftCol.addView(leftSlider, new LinearLayout.LayoutParams(dp(90), dp(220)));
        rightLabel = text("RIGHT UI → LEFT / D2: 0", 10, true, TEXT);
        rightCol.addView(rightLabel);
        rightSlider = addDriveSlider(false);
        rightCol.addView(rightSlider, new LinearLayout.LayoutParams(dp(90), dp(220)));
        sticks.addView(leftCol, new LinearLayout.LayoutParams(0, -2, 1f));
        sticks.addView(rightCol, new LinearLayout.LayoutParams(0, -2, 1f));
        driveCard.addView(sticks);
        driveCard.addView(button("HEADING HOLD  •  EXPERIMENTAL", 0xFF554477, v -> toggleHeadingHold()));
        driveCard.addView(text("Uses calibrated IMU yaw for a small steering trim. Disabled by default; test correction direction carefully.", 10, false, MUTED));
        LinearLayout armActions = new LinearLayout(this);
        armActions.setOrientation(LinearLayout.VERTICAL);
        armActions.addView(button("ARM BOTH TRACKS", GREEN, v -> client.sendArm(true, true)));
        LinearLayout individual = horizontal();
        individual.addView(button("ARM RIGHT / D1", 0xFF286B50, v -> client.sendArm(true, false)), weighted(1f, dp(46)));
        individual.addView(button("ARM LEFT / D2", 0xFF286B50, v -> client.sendArm(false, true)), weighted(1f, dp(46)));
        armActions.addView(individual);
        armActions.addView(button("DISARM BOTH", 0xFF35485B, v -> releaseAndDisarm()));
        driveCard.addView(armActions);
        secondary.addView(driveCard, matchWrap());

        // AI + robot state is visible but never has authority over drive commands.
        LinearLayout aiCard = card();
        aiCard.addView(sectionHeader("AI COPILOT", "PERCEPTION / GUIDANCE"));
        TextView advisory = text("ADVISORY ONLY", 11, true, CYAN);
        aiCard.addView(advisory);
        aiSummary = text("YOLO: waiting for Brain status\nFunctionGemma: available on Brain when configured\nRoute guide: supervised visual guidance only", 12, false, TEXT);
        aiSummary.setPadding(dp(10), dp(10), dp(10), dp(10));
        aiSummary.setBackground(roundRect(0xFF0D1722, LINE, 8));
        aiCard.addView(aiSummary);
        aiCard.addView(button("MANUAL MODE", BLUE, v -> {
            client.sendMode("manual");
            toast("Manual mode selected");
        }));
        aiCard.addView(button("ASSISTED MODE  •  VISION ADVISORY", 0xFF554477, v -> {
            client.sendMode("assisted");
            toast("Assisted mode selected; AI cannot command motors");
        }));
        aiCard.addView(button("RETURN-TO-HOME VISUAL GUIDE", AMBER, v -> client.send("request_return_home")));
        aiCard.addView(button("MANUAL TAKEOVER / PAUSE ASSISTANCE", 0xFF35485B, v -> {
            client.sendMode("manual");
            client.send("pause_autonomy");
            releaseAndStopOnly();
        }));
        aiCard.addView(text("AI cannot arm tracks, clear E-stop, or issue direct motor PWM. Return-to-home is a visual guide, not autonomous driving.", 10, false, MUTED));
        secondary.addView(aiCard, withTop(matchWrap(), 10));

        LinearLayout telemetryCard = card();
        telemetryCard.addView(sectionHeader("VEHICLE TELEMETRY", "LIVE STATUS"));
        telemetry = text("Awaiting paired Brain status…", 11, false, TEXT);
        telemetry.setPadding(dp(10), dp(10), dp(10), dp(10));
        telemetry.setBackground(roundRect(0xFF0D1722, LINE, 8));
        telemetryCard.addView(telemetry);
        telemetryCard.addView(button("TOGGLE TELEMETRY DETAIL", 0xFF344B60, v -> {
            detailedTelemetry = !detailedTelemetry;
            client.send("ping");
        }));
        telemetryCard.addView(button("REQUEST STATUS UPDATE", 0xFF344B60, v -> client.send("ping")));
        telemetryCard.addView(button("OPEN OFFLINE DRIVE SIMULATOR", 0xFF245B75, v ->
                startActivity(new Intent(this, DriveSimulatorActivity.class))));
        telemetryCard.addView(text(deviceDescription(), 10, false, MUTED));
        secondary.addView(telemetryCard, withTop(matchWrap(), 10));

        // Operator features live on the tablet; execution stays on the Redmi Brain.
        LinearLayout brainOps = card();
        brainOps.addView(sectionHeader("BRAIN OPERATIONS", "REMOTE COMPUTE"));
        brainOps.addView(text("The tablet is the operator console. AI inference, model loading, microphone capture, speech, IMU sampling and route storage execute on the Redmi Brain.", 10, false, MUTED));
        brainOps.addView(button("MODEL INSTALL / SETUP GUIDE", BLUE, v -> showModelInstallGuide()));
        LinearLayout modelActions = horizontal();
        modelActions.addView(button("CHECK MODELS", 0xFF344B60, v -> requestBrain("model_status", null)), weighted(1f, dp(46)));
        modelActions.addView(button("LOAD YOLO26n", BLUE, v -> requestBrain("vision_start", null)), weighted(1f, dp(46)));
        modelActions.addView(button("STOP YOLO", 0xFF35485B, v -> requestBrain("vision_stop", null)), weighted(1f, dp(46)));
        brainOps.addView(modelActions);
        brainOps.addView(button("LOAD FUNCTIONGEMMA ON BRAIN", 0xFF554477, v -> requestBrain("functiongemma_load", null)));
        brainPromptInput = new EditText(this);
        brainPromptInput.setMinLines(2);
        brainPromptInput.setHint("Ask FunctionGemma running on the Redmi…");
        styleInput(brainPromptInput);
        brainOps.addView(brainPromptInput, matchWrap());
        brainOps.addView(button("ASK FUNCTIONGEMMA", 0xFF554477, v ->
                requestBrain("functiongemma_ask", brainPromptInput.getText().toString())));
        LinearLayout speechActions = horizontal();
        speechActions.addView(button("BRAIN PUSH-TO-TALK", 0xFF344B60, v -> requestBrain("whisper_transcribe", null)), weighted(1f, dp(46)));
        speechActions.addView(button("TEST BRAIN SPEAKER", 0xFF344B60, v -> requestBrain("tts_test", "Tank Brain speech test. Motors remain disarmed.")), weighted(1f, dp(46)));
        brainOps.addView(speechActions);
        LinearLayout routeActions = horizontal();
        routeActions.addView(button("START ROUTE LOG", 0xFF286B50, v -> requestBrain("route_start", null)), weighted(1f, dp(46)));
        routeActions.addView(button("STOP ROUTE LOG", 0xFF35485B, v -> requestBrain("route_stop", null)), weighted(1f, dp(46)));
        routeActions.addView(button("LIST ROUTES", 0xFF344B60, v -> requestBrain("route_list", null)), weighted(1f, dp(46)));
        brainOps.addView(routeActions);
        LinearLayout sensorActions = horizontal();
        sensorActions.addView(button("IMU STATUS", 0xFF344B60, v -> requestBrain("imu_status", null)), weighted(1f, dp(46)));
        sensorActions.addView(button("CALIBRATE MOUNT", 0xFF77511F, v -> requestBrain("imu_calibrate_mount", null)), weighted(1f, dp(46)));
        sensorActions.addView(button("COMPARE ROUTE", 0xFF344B60, v -> requestBrain("route_compare", null)), weighted(1f, dp(46)));
        brainOps.addView(sensorActions);

        brainOps.addView(text("DRIVETRAIN TRIM  •  MANUAL ONLY / NO ENCODERS", 11, true, CYAN));
        brainRightTrimLabel = text("PHYSICAL RIGHT / D1: 100%", 10, true, TEXT);
        brainOps.addView(brainRightTrimLabel);
        brainRightTrim = new SeekBar(this);
        brainRightTrim.setMax(40);
        brainRightTrim.setProgress(20);
        brainOps.addView(brainRightTrim, matchWrap());
        brainRightTrim.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                brainRightTrimLabel.setText("PHYSICAL RIGHT / D1: " + (80 + progress) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        brainLeftTrimLabel = text("PHYSICAL LEFT / D2: 100%", 10, true, TEXT);
        brainOps.addView(brainLeftTrimLabel);
        brainLeftTrim = new SeekBar(this);
        brainLeftTrim.setMax(40);
        brainLeftTrim.setProgress(20);
        brainOps.addView(brainLeftTrim, matchWrap());
        brainLeftTrim.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                brainLeftTrimLabel.setText("PHYSICAL LEFT / D2: " + (80 + progress) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        brainOps.addView(button("SAVE TRACK TRIM ON BRAIN", 0xFF77511F, v -> {
            if (client == null || !client.isPaired()) { toast("Pair with Tank Brain first."); return; }
            client.sendBrainTrim((80 + brainRightTrim.getProgress()) / 100f,
                    (80 + brainLeftTrim.getProgress()) / 100f);
            brainConsoleOutput.setText("Saving drivetrain trim on the Redmi Brain…");
        }));
        brainOps.addView(text("Trim range is 80–120%. This is a manual output multiplier, not measured wheel speed or encoder calibration.", 10, false, MUTED));

        EditText warningInput = new EditText(this);
        warningInput.setSingleLine(false);
        warningInput.setMinLines(2);
        warningInput.setHint("Human-approved warning text…");
        styleInput(warningInput);
        brainOps.addView(warningInput, matchWrap());
        brainOps.addView(button("APPROVE + PULSE BRAIN FLASHLIGHT (10 S)", 0xFF9A5A00, v ->
                new AlertDialog.Builder(this)
                        .setTitle("Approve warning pulse")
                        .setMessage("Send this warning to the Redmi and pulse its flashlight for up to 10 seconds?\n\n" + warningInput.getText().toString().trim())
                        .setNegativeButton("CANCEL", null)
                        .setPositiveButton("APPROVE", (dialog, which) ->
                                requestBrain("warning_show", warningInput.getText().toString()))
                        .show()));
        brainOps.addView(button("STOP BRAIN WARNING / FLASHLIGHT", 0xFF35485B, v ->
                requestBrain("warning_stop", null)));
        brainOps.addView(button("FULL BRAIN DIAGNOSTICS", 0xFF344B60, v -> requestBrain("system_diagnostics", null)));
        brainConsoleOutput = text("Brain action results will appear here. Pair with Tank Brain to enable remote operations.", 10, false, MUTED);
        brainConsoleOutput.setPadding(dp(10), dp(10), dp(10), dp(10));
        brainConsoleOutput.setBackground(roundRect(0xFF0D1722, LINE, 8));
        brainOps.addView(brainConsoleOutput);
        secondary.addView(brainOps, withTop(matchWrap(), 10));

        setContentView(page);
        setSpeed(speedPercent);
    }


    private void showModelInstallGuide() {
        new AlertDialog.Builder(this)
                .setTitle("Install models on Tank Brain")
                .setMessage("ON THE REDMI NOTE 7 PRO\nOpen Tank Brain and tap IMPORT / INSTALL MODEL FILES. Select one or more files from Downloads or local storage. Keep these exact filenames:\n• yolo26n.tflite\n• functiongemma-270m.litertlm\n• ggml-tiny.en.bin\n\nFROM YOUR WINDOWS BUILD PC\nRun scripts/setup-models.ps1 and scripts/export-yolo26n.ps1, connect the Redmi with USB debugging, then run scripts/push-models.ps1.\n\nWhisper additionally needs setup-whisper.ps1 and a build made with -WithWhisper. Model files are stored on the Redmi; this tablet only controls their runtimes.")
                .setPositiveButton("GOT IT", null)
                .show();
    }

    private void requestBrain(String action, String argument) {
        if (client == null || !client.isPaired()) {
            toast("Pair the tablet with Tank Brain first.");
            return;
        }
        if (brainConsoleOutput != null) brainConsoleOutput.setText("Sending " + action + " to the Redmi Brain…");
        client.sendBrainAction(action, argument);
    }

    private String cameraUrl() { return "http://" + brainIp + ":8766/"; }
    private void connectBrain() {
        String ip = ipInput.getText().toString().trim();
        String code = codeInput.getText().toString().trim();
        if (ip.length() == 0 || code.length() != 6) {
            toast("Enter the Brain IP and six-digit pairing code");
            return;
        }
        brainIp = ip;
        if (liveCameras != null) liveCameras.loadUrl(cameraUrl());
        client.connect(ip, 8765, code);
        status.setText("LINK  •  CONNECTING TO TANK BRAIN…");
    }
    private void openCameraViewer() {
        Intent intent = new Intent(this, CameraViewerActivity.class);
        intent.putExtra("brainIp", brainIp);
        startActivity(intent);
    }
    private void styleInput(EditText input) {
        input.setTextColor(TEXT);
        input.setHintTextColor(MUTED);
        input.setTextSize(14);
        input.setPadding(dp(10), dp(5), dp(10), dp(5));
        input.setBackground(roundRect(0xFF0B141E, LINE, 7));
    }
    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(10), dp(12), dp(12));
        box.setBackground(roundRect(PANEL, LINE, 12));
        return box;
    }
    private LinearLayout sectionHeader(String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = text(title, 15, true, TEXT);
        row.addView(heading, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(text(subtitle, 9, true, CYAN));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        return row;
    }
    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }
    private LinearLayout.LayoutParams weighted(float weight, int height) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, height, weight);
        p.setMargins(dp(3), dp(3), dp(3), dp(3));
        return p;
    }
    private LinearLayout.LayoutParams withTop(LinearLayout.LayoutParams p, int margin) {
        p.topMargin = dp(margin);
        return p;
    }
    private android.graphics.drawable.GradientDrawable roundRect(int color, int stroke, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke);
        return d;
    }
    private int dp(float value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private VerticalSeekBar addDriveSlider(final boolean uiIsLeft) {
        VerticalSeekBar bar = new VerticalSeekBar(this);
        bar.setMax(200);
        bar.setProgress(100);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(CYAN));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(TEXT));
        bar.setTouchStateListener(active -> {
            if (joystickMode) return;
            if (active) {
                driveTouchActive = true;
                startDriveHeartbeat();
            } else stopDriveHeartbeatAndZero();
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress - 100;
                if (uiIsLeft) {
                    uiLeft = value;
                    leftLabel.setText("LEFT UI → RIGHT / D1: " + value);
                } else {
                    uiRight = value;
                    rightLabel.setText("RIGHT UI → LEFT / D2: " + value);
                }
                if (fromUser && !joystickMode) {
                    driveTouchActive = true;
                    startDriveHeartbeat();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                if (!joystickMode) {
                    driveTouchActive = true;
                    startDriveHeartbeat();
                }
            }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (!joystickMode) stopDriveHeartbeatAndZero();
            }
        });
        return bar;
    }

    private void showJoystick(boolean show) {
        joystickMode = show;
        joystick.setVisibility(show ? View.VISIBLE : View.GONE);
        leftSlider.setEnabled(!show);
        rightSlider.setEnabled(!show);
        stopDriveHeartbeatAndZero();
    }
    private void setSpeed(int percent) {
        speedPercent = percent;
        String mode = percent == 40 ? "ECO" : percent == 70 ? "CRUISE" : "HIGH";
        speedLabel.setText(mode + "  /  " + percent + "% OUTPUT CAP");
    }
    private void toggleHeadingHold() {
        if (!client.isPaired()) {
            toast("Pair with the Brain first");
            return;
        }
        if (!imuAvailable || !imuBiasReady) {
            toast("Heading hold needs an available IMU and completed startup gyro calibration.");
            return;
        }
        headingHold = !headingHold;
        headingTarget = latestYaw;
        toast(headingHold ? "Heading hold ON at " + Math.round(headingTarget) + "°; verify direction carefully" : "Heading hold OFF");
    }
    private void sendCurrentDrive() {
        int left = uiLeft;
        int right = uiRight;
        if (headingHold && Math.abs(left + right) > 8) {
            double error = wrap(latestYaw - headingTarget);
            int correction = (int)Math.max(-8, Math.min(8, error * 0.22));
            left -= correction;
            right += correction;
        }
        int[] scaled = DriveMath.scale(left, right, speedPercent);
        client.sendDrive(scaled[0], scaled[1]);
    }
    private void startDriveHeartbeat() {
        driveHandler.removeCallbacks(driveHeartbeat);
        sendCurrentDrive();
        driveHandler.postDelayed(driveHeartbeat, 220);
    }
    private void stopDriveHeartbeatAndZero() {
        driveTouchActive = false;
        driveHandler.removeCallbacks(driveHeartbeat);
        uiLeft = 0;
        uiRight = 0;
        if (leftSlider != null) leftSlider.setProgress(100);
        if (rightSlider != null) rightSlider.setProgress(100);
        if (leftLabel != null) leftLabel.setText("LEFT UI → RIGHT / D1: 0");
        if (rightLabel != null) rightLabel.setText("RIGHT UI → LEFT / D2: 0");
        if (client != null) client.sendDrive(0, 0);
    }
    private void releaseAndStopOnly() { stopDriveHeartbeatAndZero(); }
    private void releaseAndDisarm() {
        releaseAndStopOnly();
        if (client != null) client.send("disarm");
    }
    private double wrap(double angle) {
        while (angle > 180) angle -= 360;
        while (angle < -180) angle += 360;
        return angle;
    }
    private TextView text(String value, int size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }
    private Button button(String label, int color, View.OnClickListener action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(42));
        b.setPadding(dp(7), dp(5), dp(7), dp(5));
        b.setBackground(roundRect(color, color, 8));
        b.setOnClickListener(action);
        LinearLayout.LayoutParams p = matchWrap();
        p.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(p);
        return b;
    }
    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    private void requestCameraProfile(String profile) {
        if (client == null || !client.isPaired()) {
            toast("Pair with Tank Brain before changing camera quality.");
            return;
        }
        client.sendCameraProfile(profile);
        toast("Requested camera profile: " + profile.toUpperCase(java.util.Locale.US));
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override public void onState(String message) {
        runOnUiThread(() -> status.setText("LINK  •  " + message.toUpperCase(java.util.Locale.US)));
    }
    @Override public void onJson(JSONObject value) {
        runOnUiThread(() -> {
            String type = value.optString("type");
            if ("status".equals(type)) {
                lastStatusAtMs = android.os.SystemClock.elapsedRealtime();
                brainIp = value.optString("brainIp", brainIp);
                if (ipInput != null && !ipInput.hasFocus()) ipInput.setText(brainIp);
                JSONObject esp = value.optJSONObject("esp32");
                JSONObject imu = value.optJSONObject("imu");
                JSONObject vision = value.optJSONObject("vision");
                latestYaw = imu != null ? imu.optDouble("yawDeg", latestYaw) : latestYaw;
                imuAvailable = imu != null && imu.optBoolean("available");
                imuBiasReady = imu != null && imu.optBoolean("startupBiasCalibrated");
                if (headingCompass != null) {
                    headingCompass.setHeading(latestYaw, imuAvailable, imu != null && imu.optBoolean("calibrated"));
                }
                boolean espConnected = esp != null && esp.optBoolean("connected");
                boolean estopActive = esp != null && esp.optBoolean("estop");
                boolean rightArmed = esp != null && esp.optBoolean("armedRight");
                boolean leftArmed = esp != null && esp.optBoolean("armedLeft");
                status.setText((espConnected ? "●  ESP32 ONLINE" : "●  ESP32 OFFLINE") +
                        (estopActive ? "  /  E-STOP LATCHED" : (rightArmed || leftArmed ? "  /  TRACKS ARMED" : "  /  DISARMED")));
                status.setTextColor(estopActive ? 0xFFFF7777 : (espConnected ? 0xFF66D6A5 : AMBER));
                JSONObject cameraStream = value.optJSONObject("cameraStream");
                JSONObject diagnostics = value.optJSONObject("diagnostics");
                StringBuilder telemetryText = new StringBuilder()
                        .append("BRAIN  ").append(brainIp)
                        .append("\nESP32  ").append(espConnected ? "CONNECTED" : "OFFLINE")
                        .append("\nE-STOP  ").append(estopActive ? "LATCHED" : "CLEAR")
                        .append("\nPWM OUTPUT  R ").append(esp != null ? esp.optInt("physicalRight") : 0)
                        .append(" / L ").append(esp != null ? esp.optInt("physicalLeft") : 0)
                        .append("  (MAX ").append(esp != null ? esp.optInt("maxPwm", 150) : 150).append(")")
                        .append("\nPHYSICAL RIGHT / D1  ").append(rightArmed ? "ARMED" : "DISARMED")
                        .append("\nPHYSICAL LEFT / D2  ").append(leftArmed ? "ARMED" : "DISARMED")
                        .append("\nIMU YAW  ").append(String.format(java.util.Locale.US, "%.1f°", latestYaw))
                        .append("  •  gyro ready ").append(imuBiasReady)
                        .append("\nIMU MOUNT  ").append(imu != null && imu.optBoolean("calibrated") ? "CALIBRATED" : "NOT CALIBRATED");
                if (cameraStream != null) {
                    telemetryText.append("\nCAMERA  ").append(cameraStream.optInt("width")).append("×").append(cameraStream.optInt("height"))
                            .append("  JPEG ").append(cameraStream.optInt("jpegQuality"))
                            .append("  ").append(cameraStream.optDouble("fps", 0)).append(" FPS")
                            .append("  ").append(cameraStream.optInt("lastFrameBytes") / 1024).append(" KB/frame")
                            .append("  •  ").append(cameraStream.optInt("estimatedKbps")).append(" kbps")
                            .append("  •  frames ").append(cameraStream.optLong("framesPublished"))
                            .append("  •  ").append(cameraStream.optBoolean("rearLive") ? "STREAM LIVE" : "STREAM STALE")
                            .append("  •  frame age ").append(cameraStream.optLong("rearAgeMs", -1)).append(" ms")
                            .append("\nCAMERA PROFILE  ").append(cameraStream.optString("profile", "unknown").toUpperCase(java.util.Locale.US));
                }
                if (detailedTelemetry && diagnostics != null) {
                    telemetryText.append("\n\nBRAIN DIAGNOSTICS")
                            .append("\nBATTERY  ").append(String.format(java.util.Locale.US, "%.0f%%", diagnostics.optDouble("batteryPercent", -1)))
                            .append("  •  ").append(String.format(java.util.Locale.US, "%.1f°C", diagnostics.optDouble("batteryTemperatureC", -1)))
                            .append("\nAVAILABLE RAM  ").append(diagnostics.optLong("systemAvailableRamMb", -1)).append(" MB")
                            .append("\nAPP HEAP  ").append(diagnostics.optLong("heapUsedMb", -1)).append(" / ").append(diagnostics.optLong("heapMaxMb", -1)).append(" MB")
                            .append("\nCPU CORES  ").append(diagnostics.optInt("processors", -1))
                            .append("  •  THERMAL STATUS ").append(diagnostics.optInt("thermalStatus", -1))
                            .append("\nPOWER SAVE  ").append(diagnostics.optBoolean("powerSaveMode"));
                }
                telemetry.setText(telemetryText.toString());
                long cameraAgeMs = cameraStream != null ? cameraStream.optLong("rearAgeMs", -1L) : -1L;
                String cameraHealth = cameraStream == null
                        ? (espConnected ? "WAITING FOR FRAMES" : "BRAIN OFFLINE")
                        : cameraStream.optBoolean("rearLive") ? "STREAM LIVE"
                        : cameraAgeMs >= 0L ? String.format(java.util.Locale.US, "STREAM STALE / %.1fs", cameraAgeMs / 1000.0)
                        : "NO CAMERA FRAMES";
                cameraCaption.setText(cameraStream == null
                        ? "CAMERA RELAY  •  " + (espConnected ? "BRAIN LINK ONLINE  •  " + cameraUrl() : "WAITING FOR BRAIN / ESP32") +
                          "  •  " + cameraHealth
                        : "CAMERA  •  " + cameraStream.optString("profile").toUpperCase(java.util.Locale.US) +
                        "  •  " + cameraStream.optInt("width") + "×" + cameraStream.optInt("height") +
                        "  •  JPEG " + cameraStream.optInt("jpegQuality") +
                        "  •  " + cameraStream.optDouble("fps", 0) + " FPS" +
                        "  •  " + cameraHealth +
                        "  •  " + (espConnected ? "BRAIN LINK ONLINE" : "BRAIN LINK OFFLINE"));
                JSONObject calibration = value.optJSONObject("driveCalibration");
                if (calibration != null && brainRightTrim != null && brainLeftTrim != null) {
                    int right = (int)Math.round(calibration.optDouble("physicalRightGain", 1.0) * 100.0) - 80;
                    int left = (int)Math.round(calibration.optDouble("physicalLeftGain", 1.0) * 100.0) - 80;
                    if (!brainRightTrim.isPressed()) brainRightTrim.setProgress(Math.max(0, Math.min(40, right)));
                    if (!brainLeftTrim.isPressed()) brainLeftTrim.setProgress(Math.max(0, Math.min(40, left)));
                }
                JSONObject models = value.optJSONObject("models");
                String modelSummary = models == null ? "Model inventory not reported yet" :
                        "YOLO26n: " + models.optBoolean("yolo26nPresent") +
                        "  •  FunctionGemma: " + models.optBoolean("functionGemmaPresent") +
                        "  •  Whisper: " + models.optBoolean("whisperTinyPresent") +
                        "  •  Whisper native: " + models.optBoolean("whisperNativeBuilt");
                String visionMessage = vision != null ? vision.optString("message", "No vision status") : "Vision not active";
                aiSummary.setText("BRAIN COMPUTE / MODELS\n" + modelSummary +
                        "\n\nYOLO / VISION\n" + visionMessage +
                        "\n\nFUNCTIONGEMMA\nRemote model hosted and executed on Tank Brain." +
                        "\n\nROUTE GUIDANCE\nSupervised visual guide only. No autonomous motor movement.");

            } else if ("brain_action_result".equals(type)) {
                String action = value.optString("action", "Brain action");
                JSONObject result = value.optJSONObject("result");
                String pretty = result != null ? result.toString() : value.toString();
                if (brainConsoleOutput != null) brainConsoleOutput.setText(action.toUpperCase(java.util.Locale.US) + "\n" + pretty);
                toast(action.replace('_', ' ') + (result != null && result.optBoolean("ok", false) ? " completed" : " returned"));
            } else if ("busy".equals(type)) {
                toast(value.optString("reason", "Another controller is connected"));
            } else if ("warning".equals(type)) {
                toast(value.optString("message", "Robot warning"));
            } else if ("pair_rejected".equals(type)) {
                toast(value.optString("reason", "Pairing rejected"));
            } else if ("rth_status".equals(type)) {
                new AlertDialog.Builder(this)
                        .setTitle("Return-to-Home visual guide")
                        .setMessage(value.optString("message", "Guided return only") +
                                "\n\nVisual match: " + value.optBoolean("visualMatchFound") +
                                "\nKeyframes: " + value.optInt("visualKeyframes") +
                                "\nDistance bits: " + value.optInt("visualMatchDistanceBits") +
                                "\n\nNo autonomous motor movement is enabled.")
                        .setPositiveButton("OK", null).show();
            }
        });
    }
    @Override public void onDiscovered(String ip, int port, String name) {
        runOnUiThread(() -> {
            ipInput.setText(ip);
            brainIp = ip;
            if (liveCameras != null) liveCameras.loadUrl(cameraUrl());
            toast("Found " + name + " at " + ip + ":" + port);
        });
    }
    @Override protected void onResume() {
        super.onResume();
        driveHandler.removeCallbacks(statusFreshness);
        driveHandler.post(statusFreshness);
    }
    @Override protected void onPause() {
        // Touch release, app switching and screen interruption are dead-man events.
        driveHandler.removeCallbacks(statusFreshness);
        releaseAndDisarm();
        super.onPause();
    }
    @Override protected void onDestroy() {
        driveHandler.removeCallbacksAndMessages(null);
        releaseAndDisarm();
        if (client != null) client.shutdown();
        if (liveCameras != null) liveCameras.destroy();
        super.onDestroy();
    }
}
