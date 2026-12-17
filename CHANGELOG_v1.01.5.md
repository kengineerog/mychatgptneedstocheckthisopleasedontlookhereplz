# TankRobot v1.01.5 — engineering refresh

## Build/toolchain
- Replaced the mismatched AGP 9.5 / embedded Kotlin 2.2 compiler setup with AGP 9.1.1 + Gradle 9.3.1 and an explicit Kotlin Gradle plugin 2.4.0 classpath.
- The Kotlin version now matches the 2.4.0 metadata reported by LiteRT 2.3.0 and LiteRT-LM 0.18.0.
- Added a build option to run local unit tests.

## Controller improvements
- Added a standalone offline drive simulator. It has no RobotClient, no network socket, and cannot issue commands to the Brain or ESP32.
- Extracted joystick mixing and speed scaling into pure Java DriveMath.
- Added unit tests for neutral, forward, reverse, steering, clamping and speed scaling.
- Updated UI labels/version and improved Brain dashboard section hierarchy.
- Preserved the physical mapping: UI LEFT → physical RIGHT / Driver 1; UI RIGHT → physical LEFT / Driver 2.

## Brain improvements
- Refreshed dashboard typography, section hierarchy and status/output panels.
- Removed a duplicate document-picker category.
- Made camera-frame bitmap cleanup exception-safe.

## Preserved constraints
- No ESP32 firmware changes.
- No changes to motor pin mapping, PWM ceiling, watchdog, E-stop latch or controller timeout.
- AI remains advisory/allowlisted; no AI direct motor control.
- Return guidance remains supervised; no encoder-based odometry is claimed.
- Whisper native build remains optional.

## Validation status
- Source-level/XML/unit-test preparation is included.
- This environment has no Android SDK or Gradle distribution and cannot produce APKs. The complete Android build must be run on a machine with JDK 17+, Android SDK Platform 36 and Build Tools 36.0.0.
