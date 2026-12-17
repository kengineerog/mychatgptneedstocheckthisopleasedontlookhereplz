# TankRobot v1.01.5

A separate development copy based on v1.01. The original v1.01 project remains untouched.

## Device roles
- **Redmi Note 7 Pro (Android 10 / API 29):** Tank Brain, local TCP service, camera relay, IMU, route records and optional AI runtimes.
- **Micromax CanvasTab P290 (Android 5.0.1 / API 21):** primary controller.
- **Moto G (2nd generation / Android 6 / API 23):** backup controller.
- **ESP32-S3:** existing motor-control firmware, watchdog, E-stop latch and PWM ceiling. v1.01.5 does not change firmware or pin mapping.

## Build requirements
- JDK 17 or newer.
- Android SDK Platform 36.
- Android SDK Build-Tools 36.0.0.
- Android SDK Platform-Tools for installation.
- Internet access on the first build so Gradle and Maven dependencies can be downloaded.

### Toolchain pinned by this copy
- Android Gradle Plugin 9.1.0.
- Gradle 9.3.1.
- Kotlin Gradle Plugin 2.4.0 (matches the Kotlin metadata reported by LiteRT 2.3.0 and LiteRT-LM 0.18.0).
- Java 17 bytecode.

The project uses AGP built-in Kotlin support and pins the Kotlin Gradle plugin through the root buildscript classpath. Do not add `org.jetbrains.kotlin.android` to the Brain module unless the toolchain is deliberately migrated.

## Build
Open PowerShell in this folder and run:

```powershell
.\build-apks.ps1 -RunTests
```

For a clean build:

```powershell
.\build-apks.ps1 -Clean -RunTests
```

For the optional native Whisper build, first run ` .\setup-whisper.ps1 ` and then ` .\build-apks.ps1 -WithWhisper -RunTests `. Whisper is not required for the Brain's core service or controllers.

APKs are generated at:
- `brain-app\build\outputs\apk\debug\brain-app-debug.apk`
- `controller-app\build\outputs\apk\debug\controller-app-debug.apk`
- `backup-controller\build\outputs\apk\debug\backup-controller-debug.apk`

Install with ` .\install-apks.ps1 `.

## Offline drive simulator
Open either controller and select **OPEN OFFLINE DRIVE SIMULATOR**. The simulator is a separate Activity with no `RobotClient`, no socket, and no ESP32/Brain communication. It demonstrates the joystick differential mixer, left/right mapping and speed scaling. It is intended for UI/math checks only.

## Network protocol
- Brain TCP pairing/control: port 8765.
- UDP discovery: port 39001.
- Local MJPEG camera relay: port 8766.
- ESP32 WebSocket: port 81.

The Brain and both controllers must be on the same `ESP32-Tank` network. The Brain must be connected to the ESP32 AP. Start camera capture on the Redmi before expecting live frames on a controller.

## Safety and limitations
- Start disarmed. E-stop and disarm controls are separated from the scrolling content.
- The ESP32 remains authoritative for motor safety; the Brain and controllers do not bypass its E-stop, watchdog, arm latch, command timeout or PWM ceiling.
- UI LEFT maps to physical RIGHT / Driver 1; UI RIGHT maps to physical LEFT / Driver 2.
- No wheel encoders are installed. Return-to-Home remains supervised visual guidance; no reliable metric odometry or autonomous route replay is claimed.
- Dual-camera operation depends on the Redmi camera HAL. Android 10 has no public concurrent-camera query.
- YOLO26n, FunctionGemma and Whisper require compatible model files/runtime support and must be verified on-device. They are not guaranteed to be ready merely because the app builds.
- The offline simulator does not test actual Wi-Fi, camera hardware, motor drivers or physical safety.

## Validation
Run ` .\build-apks.ps1 -RunTests ` on a Windows machine with the requirements above. The repository includes pure Java DriveMath unit tests for neutral, forward, reverse, steering, clamping and speed scaling. This authoring environment does not contain Android SDK/Gradle, so APK compilation and device validation are not claimed here.
