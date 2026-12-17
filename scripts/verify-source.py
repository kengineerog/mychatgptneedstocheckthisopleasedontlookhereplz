#!/usr/bin/env python3
"""Structural source checks for TankRobot v1.03; not a substitute for Gradle tests."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ANDROID = "{http://schemas.android.com/apk/res/android}"
errors = []

def read(relative: str) -> str:
    try:
        return (ROOT / relative).read_text(encoding="utf-8")
    except OSError as exc:
        errors.append(f"Missing/unreadable {relative}: {exc}")
        return ""

# Phone-side JPEG compression and camera throughput telemetry.
camera_store = read("brain-app/src/main/java/com/tankrobot/brain/CameraFrameStore.kt")
for token in ('"economy" -> { targetWidth = 320; targetHeight = 240; jpegQuality = 48 }',
              '"sharp" -> { targetWidth = 640; targetHeight = 480; jpegQuality = 88 }',
              'target.compress(Bitmap.CompressFormat.JPEG, quality, out)',
              '.put("lastFrameBytes", lastFrameBytes)', '.put("estimatedKbps",', '.put("fps",'):
    if token not in camera_store:
        errors.append(f"Phone-side camera compression/telemetry missing: {token}")
phone_ui = read("brain-app/src/main/java/com/tankrobot/brain/MainActivity.kt")
for token in ('setCameraStreamProfile("economy")', 'setCameraStreamProfile("balanced")', 'setCameraStreamProfile("sharp")'):
    if token not in phone_ui:
        errors.append(f"Redmi camera compression controls missing {token}")
service_camera = read("brain-app/src/main/java/com/tankrobot/brain/RobotService.kt")
if 'put("cameraStream", CameraFrameStore.status())' not in service_camera:
    errors.append("Camera compression/throughput telemetry is not sent to the tablet")
for relative in ("controller-app/src/main/java/com/tankrobot/controller/MainActivity.java",
                 "backup-controller/src/main/java/com/tankrobot/backup/MainActivity.java"):
    content = read(relative)
    for token in ("TOGGLE TELEMETRY DETAIL", "BATTERY", "AVAILABLE RAM", "THERMAL STATUS", "CAMERA PROFILE"):
        if token not in content:
            errors.append(f"{relative}: detailed telemetry missing {token}")
# Parse every Android manifest/resource XML file.
xml_files = list(ROOT.rglob("*.xml"))
for xml_path in xml_files:
    try:
        ET.parse(xml_path)
    except ET.ParseError as exc:
        errors.append(f"Invalid XML: {xml_path.relative_to(ROOT)}: {exc}")

# Keep the Micromax and Moto operator interfaces functionally identical.
primary_main = read("controller-app/src/main/java/com/tankrobot/controller/MainActivity.java")
backup_main = read("backup-controller/src/main/java/com/tankrobot/backup/MainActivity.java")
primary_main_normalized = primary_main.replace("package com.tankrobot.controller;", "package PACKAGE;")
backup_main_normalized = backup_main.replace("package com.tankrobot.backup;", "package PACKAGE;")
backup_main_normalized = (backup_main_normalized
    .replace("TANK BACKUP CONTROLLER", "TANK CONTROLLER")
    .replace("Moto G 2nd generation • Android 6.0", "Micromax CanvasTab P290 • Android 5.0.1")
    .replace("Moto G 2nd generation backup", "Micromax CanvasTab P290"))
if primary_main_normalized != backup_main_normalized:
    errors.append("Primary and backup controller MainActivity files are not in parity")

for name in ("RobotClient.java", "JoystickPad.java"):
    primary = read(f"controller-app/src/main/java/com/tankrobot/controller/{name}")
    backup = read(f"backup-controller/src/main/java/com/tankrobot/backup/{name}")
    primary = primary.replace("package com.tankrobot.controller;", "package PACKAGE;")
    backup = backup.replace("package com.tankrobot.backup;", "package PACKAGE;")
    if name == "JoystickPad.java":
        primary = primary.replace("API-21-compatible", "API-compatible")
        backup = backup.replace("API-23-compatible", "API-compatible")
    if primary != backup:
        errors.append(f"Primary and backup {name} files are not in parity")

# Both controller manifests must retain isolated simulator activities.
for module, package in (("controller-app", "controller"), ("backup-controller", "backup")):
    base = ROOT / module
    try:
        manifest = ET.parse(base / "src/main/AndroidManifest.xml").getroot()
        activities = [a.attrib.get(ANDROID + "name") for a in manifest.findall(".//activity")]
        if ".DriveSimulatorActivity" not in activities:
            errors.append(f"{module}: simulator Activity is not declared in the manifest")
        simulator = (base / f"src/main/java/com/tankrobot/{package}/DriveSimulatorActivity.java").read_text()
        if "new RobotClient" in simulator or "java.net.Socket" in simulator or ".sendDrive(" in simulator:
            errors.append(f"{module}: simulator must not create a network client or send drive commands")
        if "DriveMath.mixJoystick" not in simulator:
            errors.append(f"{module}: simulator does not use tested drive mixing")
        drive_math = (base / f"src/main/java/com/tankrobot/{package}/DriveMath.java").read_text()
        for token in ("mixJoystick", "scale", "clamp"):
            if token not in drive_math:
                errors.append(f"{module}: DriveMath is missing {token}")
    except (OSError, ET.ParseError) as exc:
        errors.append(f"{module}: {exc}")

# Every v1.03 Android module advertises the same release identity.
for module in ("brain-app", "controller-app", "backup-controller"):
    gradle = read(f"{module}/build.gradle.kts")
    if 'versionName = "1.03"' not in gradle:
        errors.append(f"{module}: versionName is not 1.03")

# The Redmi Note 7 Pro is the dedicated 64-bit Brain target. Keep AI inference off the Adreno GPU.
workflow = read(".github/workflows/android-build.yml")
brain_gradle = read("brain-app/build.gradle.kts")
yolo_engine = read("brain-app/src/main/java/com/tankrobot/brain/Yolo26LiteRtEngine.kt")
function_gemma = read("brain-app/src/main/java/com/tankrobot/brain/FunctionGemmaAssistant.kt")
model_readiness = read("brain-app/src/main/java/com/tankrobot/brain/ModelReadiness.kt")
yolo_export = read("scripts/export_yolo26n.py")
if 'abiFilters += "arm64-v8a"' not in brain_gradle:
    errors.append("Brain APK is not restricted to the Redmi's arm64-v8a ABI")
if "litert-gpu" in brain_gradle:
    errors.append("Brain still packages the standalone LiteRT GPU dependency")
if "Accelerator.CPU" not in yolo_engine or "Accelerator.GPU" in yolo_engine:
    errors.append("YOLO must use the CPU backend to keep Adreno available for camera/video")
if "Backend.CPU()" not in function_gemma or "Backend.GPU()" in function_gemma:
    errors.append("FunctionGemma must use the CPU backend to keep Adreno available for camera/video")
if "Adreno 612 reserved for camera/video" not in model_readiness:
    errors.append("Brain model diagnostics do not report the CPU-only accelerator policy")
if "attempt LiteRT GPU" in yolo_export or "try LiteRT GPU" in yolo_export:
    errors.append("YOLO export instructions still claim GPU inference is enabled")
if "Adreno 612 available for camera/video" not in yolo_export:
    errors.append("YOLO export instructions do not report the CPU-only accelerator policy")
if not (ROOT / "scripts/verify-apk-packaging.py").is_file():
    errors.append("APK role/ABI packaging verifier is missing")
if "verify-apk-packaging.py" not in workflow:
    errors.append("CI does not run APK role/ABI packaging verification")

# Normalized tablet drive values are converted to bounded physical PWM on the Brain.
robot_server = read("brain-app/src/main/java/com/tankrobot/brain/RobotServer.kt")
for token in ("val pwmRight = (right * 150 / 100).coerceIn(-150, 150)",
              "val pwmLeft = (left * 150 / 100).coerceIn(-150, 150)",
              "put(\"physicalRight\", pwmRight)", "put(\"physicalLeft\", pwmLeft)"):
    if token not in robot_server:
        errors.append(f"Brain drive scaling missing bounded 150 PWM mapping: {token}")
# Tablet -> Brain remote action protocol is wired end-to-end.
server = read("brain-app/src/main/java/com/tankrobot/brain/RobotServer.kt")
service = read("brain-app/src/main/java/com/tankrobot/brain/RobotService.kt")
controller = primary_main
client = read("controller-app/src/main/java/com/tankrobot/controller/RobotClient.java")
required_actions = (
    "model_status", "camera_profile_set", "vision_start", "vision_stop", "functiongemma_load",
    "functiongemma_ask", "whisper_transcribe", "tts_test", "route_start",
    "route_stop", "route_list", "route_compare", "imu_status",
    "imu_calibrate_mount", "drive_trim_set", "warning_show", "warning_stop",
    "system_diagnostics",
)
if '"brain_action"' not in server or '"brain_action_result"' not in server:
    errors.append("RobotServer is missing the Brain action request/result protocol")
if "sendBrainAction" not in client or "sendBrainTrim" not in client:
    errors.append("Controller RobotClient is missing remote Brain action/trim senders")
for action in required_actions:
    if f'"{action}"' not in service:
        errors.append(f"RobotService does not handle {action}")
    if action == "drive_trim_set":
        if "sendBrainTrim" not in controller or '"drive_trim_set"' not in client:
            errors.append("Tablet drivetrain trim sender is not wired to drive_trim_set")
    elif action == "camera_profile_set":
        if "sendCameraProfile" not in client or "requestCameraProfile" not in controller:
            errors.append("Tablet camera profile controls are not wired to camera_profile_set")
    elif f'"{action}"' not in controller:
        errors.append(f"Tablet operator UI does not expose {action}")

# Joystick drag must be protected from the enclosing ScrollView, including cancel/release.
primary_math = read("controller-app/src/main/java/com/tankrobot/controller/DriveMath.java")
backup_math = read("backup-controller/src/main/java/com/tankrobot/backup/DriveMath.java")
if primary_math.replace("package com.tankrobot.controller;", "package PACKAGE;") != backup_math.replace("package com.tankrobot.backup;", "package PACKAGE;"):
    errors.append("Primary and backup DriveMath implementations are not in parity")
for expected in ("int leftUi = clamp(y - x);", "int rightUi = clamp(y + x);"):
    if expected not in primary_math or expected not in backup_math:
        errors.append("Joystick steering polarity does not map joystick RIGHT to physical-right-slower / physical-left-faster")

for module, package in (("controller-app", "controller"), ("backup-controller", "backup")):
    unit_test = read(f"{module}/src/test/java/com/tankrobot/{package}/DriveMathTest.java")
    for token in ("joystickRightTurnsTowardPhysicalRight", "joystickLeftTurnsTowardPhysicalLeft",
                  "new int[]{-100,100}", "new int[]{100,-100}"):
        if token not in unit_test:
            errors.append(f"{module}: missing joystick left/right polarity regression test")
    joystick = read(f"{module}/src/main/java/com/tankrobot/{package}/JoystickPad.java")
    activity = read(f"{module}/src/main/java/com/tankrobot/{package}/MainActivity.java")
    for token in ("isGestureActive", "requestAncestorInterception", "ACTION_CANCEL", "onDetachedFromWindow"):
        if token not in joystick:
            errors.append(f"{module}: JoystickPad is missing {token}")
    if "JoystickScrollView" not in activity or "scroll.setJoystick(joystick)" not in activity:
        errors.append(f"{module}: joystick-aware parent ScrollView is not connected")

# Rear-camera frame freshness is exposed and rendered as LIVE/STALE, independent of Wi-Fi link state.
camera_store = read("brain-app/src/main/java/com/tankrobot/brain/CameraFrameStore.kt")
for token in ('put("rearAgeMs", rearAgeMs)', 'put("rearLive", rearLive)', 'rearAgeMs in 0L..1500L'):
    if token not in camera_store:
        errors.append(f"Rear camera freshness telemetry is missing {token}")
for relative in ("controller-app/src/main/java/com/tankrobot/controller/MainActivity.java",
                 "backup-controller/src/main/java/com/tankrobot/backup/MainActivity.java"):
    content = read(relative)
    for token in ("requestCameraProfile(\"economy\")", "requestCameraProfile(\"balanced\")",
                  "requestCameraProfile(\"sharp\")", 'cameraStream.optLong("rearAgeMs", -1L)',
                  'cameraStream.optBoolean("rearLive")', "STREAM STALE"):
        if token not in content:
            errors.append(f"{relative}: remote camera profile/stream health UI missing {token}")
if '"camera_profile_set"' not in service or "setCameraStreamProfile(profile)" not in service:
    errors.append("Brain does not apply validated remote camera profile changes")

# Existing rear-camera selection and compatibility fallback must remain explicit.
camera = read("brain-app/src/main/java/com/tankrobot/brain/CameraPreviewActivity.kt")
relay = read("brain-app/src/main/java/com/tankrobot/brain/MjpegServer.kt")
for token in ("LENS_FACING_BACK", "CAMERA_FACING_BACK", "fallbackToLegacy", "Camera1 compatibility fallback"):
    if token not in camera:
        errors.append(f"Rear-camera implementation is missing {token}")
if "frontView" in camera:
    errors.append("Camera preview unexpectedly declares a second simultaneous TextureView")
if "/rear.mjpg" not in relay or "FRONT CAMERA</h3><img src='/front.mjpg'" in relay:
    errors.append("MJPEG landing page is missing its rear-first stream or exposes an invalid front embed")

# YOLO boxes are composed only for the MJPEG presentation copy; raw frames remain clean for inference/routes.
frame_store = read("brain-app/src/main/java/com/tankrobot/brain/CameraFrameStore.kt")
vision_monitor = read("brain-app/src/main/java/com/tankrobot/brain/VisionMonitor.kt")
for token in ("setDetections", "snapshotForStream", "BitmapFactory.decodeByteArray", "Canvas(bitmap)", "drawRect", "updatedAtMs"):
    if token not in frame_store:
        errors.append(f"Camera overlay layer is missing {token}")
if "CameraFrameStore.setDetections(next.first, result.detections)" not in vision_monitor:
    errors.append("YOLO inference results are not connected to the camera overlay layer")
if "inferLatest(runGeneration)" not in vision_monitor or "generation.get() != runGeneration" not in vision_monitor:
    errors.append("YOLO stale inference results are not rejected after stop/restart")
if "CameraFrameStore.snapshotForStream(camera)" not in relay:
    errors.append("MJPEG relay is not serving the YOLO overlay composition")
if "CameraFrameStore.snapshot(" not in vision_monitor:
    errors.append("YOLO inference no longer consumes clean raw camera frames")

# The Redmi has an in-app multi-file model installer that writes the files consumed by ModelReadiness.
brain_ui = read("brain-app/src/main/java/com/tankrobot/brain/MainActivity.kt")
for token in ("ONBOARD COMPUTE NODE", "START CAMERA STREAM", "IMPORT / INSTALL MODEL FILES",
              "Intent.ACTION_OPEN_DOCUMENT", "Intent.EXTRA_ALLOW_MULTIPLE",
              "yolo26n.tflite", "functiongemma-270m.litertlm", "ggml-tiny.en.bin",
              "REQUEST_MODEL_IMPORT", "modelDirectory"):
    if token not in brain_ui:
        errors.append(f"Tank Brain model/camera UI is missing {token}")

# The tablet makes model installation discoverable and documents both install paths.
if "MODEL INSTALL / SETUP GUIDE" not in controller or "scripts/push-models.ps1" not in controller:
    errors.append("Tablet Brain Operations is missing the model installation guide")

# Native Whisper must be present and CI must compile it.
for relative in ("setup-whisper.ps1", "brain-app/src/main/cpp/CMakeLists.txt",
                 "brain-app/src/main/cpp/whisper_jni.cpp", "brain-app/src/main/cpp/whisper_stub.cpp"):
    if not (ROOT / relative).is_file():
        errors.append(f"Missing Whisper native build file: {relative}")
whisper_setup = read("setup-whisper.ps1")
if "c331e9ca30b539cb5104150cabd654b6d6cd011c" not in whisper_setup:
    errors.append("Local Whisper setup does not use the same pinned source commit as CI")
workflow = read(".github/workflows/android-build.yml")
for token in ("ndk;27.2.12479018", "cmake;3.22.1", "ggml-org/whisper.cpp",
              "c331e9ca30b539cb5104150cabd654b6d6cd011c", "-PwithWhisperNative=true",
              "tankrobot-v1.03-debug-apks-with-whisper"):
    if token not in workflow:
        errors.append(f"CI workflow is missing native Whisper validation step: {token}")

# The model download/export/push workflow must be documented and available.
for relative in ("scripts/setup-models.ps1", "scripts/export-yolo26n.ps1", "scripts/push-models.ps1"):
    if not (ROOT / relative).is_file():
        errors.append(f"Missing model workflow script: {relative}")
model_doc = read("models/README.md")
for token in ("yolo26n.tflite", "functiongemma-270m.litertlm", "ggml-tiny.en.bin", "push-models.ps1"):
    if token not in model_doc:
        errors.append(f"Model guide is missing {token}")

# Mini compass is shown beneath the camera on both API-21/API-23 controller variants.
compass = read("controller-app/src/main/java/com/tankrobot/controller/MiniCompassView.java")
backup_compass = read("backup-controller/src/main/java/com/tankrobot/backup/MiniCompassView.java")
compass_normalized = compass.replace("package com.tankrobot.controller;", "package PACKAGE;")
backup_compass_normalized = backup_compass.replace("package com.tankrobot.backup;", "package PACKAGE;")
if compass_normalized != backup_compass_normalized:
    errors.append("Primary and backup mini compass implementations are not in parity")
for relative in ("controller-app/src/main/java/com/tankrobot/controller/MainActivity.java",
                 "backup-controller/src/main/java/com/tankrobot/backup/MainActivity.java"):
    content = read(relative)
    if "headingCompass = new MiniCompassView(this)" not in content or "headingCompass.setHeading(latestYaw, imuAvailable" not in content:
        errors.append(f"{relative}: mini compass is not mounted below the camera or linked to IMU telemetry")
    if content.count("cameraCaption.setText(") != 1:
        errors.append(f"{relative}: camera stream telemetry caption is overwritten or missing")
    if "if (detailedTelemetry && diagnostics != null)" not in content:
        errors.append(f"{relative}: detailed telemetry toggle is not wired to diagnostics rendering")
    if 'cameraStream.optInt("estimatedKbps")' not in content:
        errors.append(f"{relative}: camera bitrate telemetry is missing from the operator display")

# Warning display must take priority over camera capture and release the camera before torch pulses.
warning = read("brain-app/src/main/java/com/tankrobot/brain/WarningManager.kt")
warning_ui = read("brain-app/src/main/java/com/tankrobot/brain/WarningDisplayActivity.kt")
brain_manifest = ET.parse(ROOT / "brain-app/src/main/AndroidManifest.xml").getroot()
brain_activities = [a.attrib.get(ANDROID + "name") for a in brain_manifest.findall(".//activity")]
if ".WarningDisplayActivity" not in brain_activities:
    errors.append("WarningDisplayActivity is missing from the Brain manifest")
for token in ("WarningDisplayActivity.show(context, message)", "handler.postDelayed(pulse, 550L)", "deadline = System.currentTimeMillis() + 10_000L"):
    if token not in warning:
        errors.append(f"WarningManager is missing camera-release/torch timing behavior: {token}")
for token in ("FLAG_KEEP_SCREEN_ON", "startSlowScreenPulse", "duration = 1900L"):
    if token not in warning_ui:
        errors.append(f"Full-screen warning display is missing {token}")
if "WarningDisplayActivity.dismiss()" not in warning:
    errors.append("WarningManager does not dismiss the full-screen warning Activity on stop")
camera_activity = read("brain-app/src/main/java/com/tankrobot/brain/CameraPreviewActivity.kt")
if "override fun onPause()" not in camera_activity or "closeAll()" not in camera_activity:
    errors.append("Camera preview does not release the camera when the warning screen takes over")
# Toolchain pins.
build = read("build.gradle.kts")
wrapper = read("gradle/wrapper/gradle-wrapper.properties")
if 'version "9.1.0"' not in build:
    errors.append("Root build does not pin AGP 9.1.0")
if "kotlin-gradle-plugin:2.4.0" not in build:
    errors.append("Root build does not pin Kotlin Gradle plugin 2.4.0")
if "gradle-9.3.1-bin.zip" not in wrapper:
    errors.append("Gradle wrapper does not pin Gradle 9.3.1")

if errors:
    print("SOURCE CHECK FAILED")
    for error in errors:
        print(" - " + error)
    sys.exit(1)

print(f"PASS: parsed {len(xml_files)} XML files")
print("PASS: primary/backup controller UI, client, joystick and drive-mixer source parity")
print("PASS: tablet-to-Brain action protocol and all declared action handlers")
print("PASS: joystick scroll interception, cancel and detach neutralization")
print("PASS: existing raw rear-camera capture and Camera2/Camera1 fallback left unchanged")
print("PASS: YOLO bounding-box overlay is rendered only on the cached MJPEG copy")
print("PASS: primary/backup mini compass uses Brain IMU heading under camera")
print("PASS: warning screen takes camera priority, releases camera, and pulses torch/display for <=10 s")
print("PASS: Redmi multi-file model installer, tablet setup guide and PC ADB model workflow")
print("PASS: Whisper JNI/CMake source and CI native-build configuration")
print("PASS: v1.03 module versions and pinned Gradle/Kotlin toolchain")
print("NOTE: this is a structural audit, not a Kotlin/Java compile.")
print("NOTE: run .\\build-apks.ps1 -Clean -RunTests for the Android build and JUnit suite.")
