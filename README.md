# TankRobot v1.03

A tracked RC robot system with a tablet-first operator console, a Redmi onboard compute node, two legacy-compatible Android controller apps and an ESP32-S3 motor controller.

## Device roles

- **Micromax CanvasTab P290 (Android 5.0.1 / API 21):** primary operator console. This is where the operator drives, views the camera, manages AI, controls routes, calibrates the robot, approves warnings and views diagnostics.
- **Moto G (2nd generation / Android 6 / API 23):** backup operator console. It shares the same control and remote-feature UI as the Micromax.
- **Redmi Note 7 Pro (Android 10 / API 29):** Tank Brain compute node. It hosts the local network services and executes camera capture/relay, YOLO inference, FunctionGemma, Whisper, TTS, IMU sampling, drivetrain calibration, warning-light pulse and route storage. Its UI includes node status, rear camera capture, and local model import.
- **ESP32-S3:** motor-control firmware, watchdog and E-stop latch remain authoritative. v1.03 maps normalized controller output to a 0–150 PWM range (raised from 0–120); the Brain scales after trim and the ESP32 enforces the final 150/255 hard ceiling. Pin mapping and E-stop behavior are unchanged.

**Firmware update required for the faster output:** upload `firmware/TankFirmware/TankFirmware.ino` to the ESP32-S3. Installing the Android APKs alone does not change the firmware's PWM ceiling; until the new sketch is flashed, the old 120/255 cap remains active.

The tablet sends high-level Brain actions over the existing newline-delimited TCP connection. Model execution, sensor reads and route-file operations remain on the Redmi. Motor safety remains on the ESP32; AI actions cannot arm tracks, clear E-stop or issue motor PWM.

## v1.03 tablet operator console

- Camera-first workspace with a large rear-camera MJPEG feed, full-screen viewer, and a compact IMU chassis-heading compass immediately below the feed.
- Persistent E-stop, disarm and reset-latch rail.
- Dual-track joystick and independent sliders, ECO 40% / CRUISE 70% / HIGH 100% output profiles, individual/both-track arming and manual/assisted mode selection.
- Live Brain/ESP32/IMU/model status, camera FPS/size/JPEG telemetry, and compact/detailed battery/RAM/thermal telemetry views.
- Remote model inventory, YOLO start/stop with detection boxes over the live camera feed, FunctionGemma load/chat, Brain microphone push-to-talk, and Brain TTS test.
- Remote route start/stop/list/visual comparison.
- Remote IMU status and phone-mount calibration.
- Remote physical-left/right drivetrain trim (80–120% manual multipliers; not encoder-based speed calibration).
- Human-confirmed warning text and a maximum 10-second slow flashlight pulse on the Redmi.
- Remote system diagnostics.
- Primary and backup controller source is kept in parity, except package and device identity strings.

## Build requirements

- JDK 17 or newer.
- Android SDK Platform 36.
- Android SDK Build-Tools 36.0.0.
- Android SDK Platform-Tools for installation/model transfer.
- Internet access on the first build so Gradle and Maven dependencies can be downloaded.

### Toolchain pinned by this project

- Android Gradle Plugin 9.1.0.
- Gradle 9.3.1.
- Kotlin Gradle Plugin 2.4.0.
- Java 17 bytecode.

The project uses AGP built-in Kotlin support and pins the Kotlin Gradle plugin through the root buildscript classpath. Do not add `org.jetbrains.kotlin.android` to the Brain module unless the toolchain is deliberately migrated.

## Build and install

Open PowerShell in the repository root:

```powershell
.\setup-whisper.ps1
.\build-apks.ps1 -Clean -RunTests -WithWhisper
.\install-apks.ps1
```

APKs are generated at:

- `brain-app\build\outputs\apk\debug\brain-app-debug.apk`
- `controller-app\build\outputs\apk\debug\controller-app-debug.apk`
- `backup-controller\build\outputs\apk\debug\backup-controller-debug.apk`

Install Brain on the Redmi, the primary controller on the Micromax and the backup controller on the Moto.

## APK sizes and device targeting

The v1.03 artifact contains three separate APKs:
- `brain-app-debug.apk` is the Redmi Brain. It includes the Android service, LiteRT/LiteRT-LM runtimes and native Whisper backend; it is built for `arm64-v8a` because the Redmi Note 7 Pro is the dedicated Brain target.
- `controller-app-debug.apk` and `backup-controller-debug.apk` are lightweight tablet remote-control clients. They do not bundle AI runtimes or model weights, so a size around 1 MB is expected.
- Model weights (`yolo26n.tflite`, `functiongemma-270m.litertlm` and `ggml-tiny.en.bin`) are installed separately on the Redmi. They are deliberately not packed into the APK.

YOLO26n and FunctionGemma run on the Brain CPU. The Adreno 612 is left available for camera preview and video processing.

## Download and install the AI models

From the repository root, on the Windows build PC:

```powershell
.\scripts\setup-models.ps1
.\scripts\export-yolo26n.ps1
adb devices
.\scripts\push-models.ps1
```

- `setup-models.ps1` downloads the community-converted FunctionGemma LiteRT-LM file and the pinned Whisper Tiny English model.
- `export-yolo26n.ps1` creates a local Python virtual environment, installs Ultralytics, downloads `yolo26n.pt` as needed, exports FP32 640×640 LiteRT/TFLite and writes `models\downloaded\yolo26n.tflite`.
- `push-models.ps1` asks for the Redmi ADB serial and transfers the available model files to `/sdcard/Android/data/com.tankrobot.brain/files/models/`.

Enable USB debugging on the Redmi and authorize the PC first. In `adb devices`, the Redmi must show `device`, not `unauthorized`. Full model details, caveats and optional Whisper native build are in [models/README.md](models/README.md).

On the Redmi, open Tank Brain and tap **IMPORT / INSTALL MODEL FILES** to select the exact model files from local storage. Alternatively, use the Windows download/export/ADB workflow above. The Micromax/Moto also has **BRAIN OPERATIONS → MODEL INSTALL / SETUP GUIDE**. Use **LOAD YOLO26n** or **LOAD FUNCTIONGEMMA ON BRAIN** only after the corresponding model file is present. Whisper requires the native build: run `setup-whisper.ps1`, install NDK 27.2.12479018 and CMake 3.22.1, then build with `-WithWhisper`; TTS uses the Android engine selected on the Redmi.

## Camera setup

The Redmi's compute-node screen has **START CAMERA STREAM**. Grant the camera permission and open that screen once the phone is mounted. The app opens the rear-facing camera using the existing Camera2-first path with Camera1 compatibility fallback. The camera acquisition path is unchanged in v1.03; the MJPEG presentation output now adds YOLO annotations when inference is active. Keep the rear-camera capture screen in the foreground while the feed is needed; Android camera availability is controlled by the phone OS and vendor HAL.

The Micromax/Moto displays the rear feed from the Brain's local MJPEG server on port 8766. The camera card now has remote Economy (320×240/JPEG 48), Balanced (640×480/JPEG 72) and Sharp (640×480/JPEG 88) controls; the Redmi's own screen offers the same presets. Profile changes are sent to the Brain and applied before the next frame is compressed. The tablet independently reports LIVE, STALE and NO CAMERA FRAMES using the rear frame's age, rather than treating an online Wi-Fi link as proof that video is advancing. Compression is applied on the phone before transmission; camera capture/preview acquisition remains unchanged. A mini compass directly beneath it shows chassis-relative yaw from the Redmi IMU; 0° is the saved forward mounting reference, not an absolute magnetic-north bearing. Use CALIBRATE MOUNT after the phone is fixed in its final position. The existing rear-camera capture path is preserved. When YOLO26 is running, detected-object boxes, labels and confidence are drawn on a cached presentation copy sent through MJPEG; raw camera frames remain unchanged. When an approved warning is shown on the Brain, a full-screen slow amber pulse takes over, pausing the camera Activity so it releases the camera before the flashlight pulse begins. The display and torch warning end automatically within 10 seconds; the camera resumes afterward.

## Network protocol

- Brain TCP pairing/control: port 8765.
- UDP discovery: port 39001.
- Local MJPEG camera relay: port 8766.
- ESP32 WebSocket: port 81.

The Brain and controller must be on the same `ESP32-Tank` network. The Brain must be connected to the ESP32 AP. The controller pairs with the Brain using the six-digit code shown on the Redmi compute-node screen.

## Safety and limitations

- Start disarmed. E-stop, disarm and reset-latch remain outside the scrolling content.
- The ESP32 remains authoritative for motor safety; the Brain and controllers do not bypass its E-stop, watchdog, arm latch, command timeout or PWM ceiling.
- UI LEFT maps to physical RIGHT / Driver 1; UI RIGHT maps to physical LEFT / Driver 2.
- No wheel encoders are installed. Return-to-Home remains supervised visual guidance; no reliable metric odometry or autonomous route replay is claimed.
- Camera2/Camera1 camera behavior and stream reliability must be verified on the actual Redmi.
- YOLO26n, FunctionGemma and Whisper require compatible model files/runtime support and must be verified on-device. An APK build does not prove model compatibility or inference performance.
- Whisper Tiny is English-only in the configured model. It requires the whisper.cpp native build.
- Phonon TTS is not bundled; Tank Brain uses the Redmi's selected Android TTS provider.
- The offline simulator does not test actual Wi-Fi, camera hardware, motor drivers or physical safety.

## Validation

Run:

```powershell
python .\scripts\verify-source.py
.\build-apks.ps1 -Clean -RunTests
```

Then verify pairing, rear-camera relay, action responses, model loading, status freshness and disconnect behavior on the target devices. The repository source audit is not a substitute for a Windows Android build or physical-device test.
