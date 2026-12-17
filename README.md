# TankRobot v1.02

A camera-first RC tank control system with a dedicated Android Brain, two legacy-compatible controller apps and an ESP32-S3 motor controller.

## v1.02 controller cockpit
- Camera-first field monitor with live MJPEG relay and full-screen feed launch.
- Responsive two-column workspace on wide displays and a vertical layout on phones/tablets in portrait.
- Persistent E-stop and disarm rail.
- Dedicated dual-track drive station with joystick, independent vertical sliders and ECO / CRUISE / HIGH output profiles.
- Telemetry and AI advisory panel for YOLO / FunctionGemma / supervised visual route guidance.
- AI remains advisory: it cannot arm tracks, clear E-stop or issue direct motor PWM.
- The primary and backup controllers share the same control logic and visual layout.

## Device roles
- **Redmi Note 7 Pro (Android 10 / API 29):** Tank Brain, local TCP service, camera relay, IMU, route records and optional AI runtimes.
- **Micromax CanvasTab P290 (Android 5.0.1 / API 21):** primary controller.
- **Moto G (2nd generation / Android 6 / API 23):** backup controller.
- **ESP32-S3:** existing motor-control firmware, watchdog, E-stop latch and PWM ceiling. v1.02 does not change firmware or pin mapping.

## Build requirements
- JDK 17 or newer.
- Android SDK Platform 36.
- Android SDK Build-Tools 36.0.0.
- Android SDK Platform-Tools for installation.
- Internet access on the first build so Gradle and Maven dependencies can be downloaded.

### Toolchain pinned by this project
- Android Gradle Plugin 9.1.0.
- Gradle 9.3.1.
- Kotlin Gradle Plugin 2.4.0.
- Java 17 bytecode.

The project uses AGP built-in Kotlin support and pins the Kotlin Gradle plugin through the root buildscript classpath. Do not add `org.jetbrains.kotlin.android` to the Brain module unless the toolchain is deliberately migrated.

## Build
Open PowerShell in this folder and run:

```powershell
.\build-apks.ps1 -Clean -RunTests
```

APKs are generated at:
- `brain-app\build\outputs\apk\debug\brain-app-debug.apk`
- `controller-app\build\outputs\apk\debug\controller-app-debug.apk`
- `backup-controller\build\outputs\apk\debug\backup-controller-debug.apk`

Install with ` .\install-apks.ps1 `.

## Network protocol
- Brain TCP pairing/control: port 8765.
- UDP discovery: port 39001.
- Local MJPEG camera relay: port 8766.
- ESP32 WebSocket: port 81.

The Brain and both controllers must be on the same `ESP32-Tank` network. The Brain must be connected to the ESP32 AP. Start camera capture on the Redmi before expecting live frames on a controller.

## Safety and limitations
- Start disarmed. E-stop and disarm remain outside the scrolling content.
- The ESP32 remains authoritative for motor safety; the Brain and controllers do not bypass its E-stop, watchdog, arm latch, command timeout or PWM ceiling.
- UI LEFT maps to physical RIGHT / Driver 1; UI RIGHT maps to physical LEFT / Driver 2.
- No wheel encoders are installed. Return-to-Home remains supervised visual guidance; no reliable metric odometry or autonomous route replay is claimed.
- Dual-camera operation depends on the Redmi camera HAL. Android 10 has no public concurrent-camera query.
- YOLO26n, FunctionGemma and Whisper require compatible model files/runtime support and must be verified on-device. They are not guaranteed to be ready merely because the app builds.
- The offline simulator does not test actual Wi-Fi, camera hardware, motor drivers or physical safety.
- The v1.02 Android controller UI has not yet been built or tested on physical devices. Run the clean build and unit tests before installing.

## Validation
Run ` .\build-apks.ps1 -Clean -RunTests ` on Windows with the requirements above. Use the offline simulator for initial control-mixer checks. Then verify pairing, camera relay, status freshness and disconnect behavior on the target devices before any supervised physical operation.


## v1.02 follow-up
- Tank Brain now has quick-jump navigation across status/safety, vision, AI, routes and system tools, plus a persistent reset-latch safety action.
- Both controller joysticks capture vertical touch gestures instead of scrolling the parent page; release/cancel returns controls to neutral.
