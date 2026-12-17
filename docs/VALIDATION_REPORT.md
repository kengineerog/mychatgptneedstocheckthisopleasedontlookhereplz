# Validation report — TankRobot v1.01.5

## Checks completed in this authoring environment

- Parsed all 9 Android XML files successfully.
- Ran `scripts/verify-source.py`; it passed the XML, manifest, simulator-isolation and toolchain-declaration checks.
- Compiled both pure-Java `DriveMath` implementations with `javac`.
- Executed a standalone Java test harness covering neutral, forward, reverse, differential steering, clamping and speed scaling; all six checks passed.
- Compiled the controller `DriveSimulatorActivity` Java source against minimal Android API stubs to check Java syntax. This is not a substitute for compiling against the real Android SDK.
- Ran a Kotlin parser pass on the changed Brain `MainActivity.kt`; no Kotlin syntax diagnostics were reported. The compiler could not complete semantic compilation because Android/project dependencies are not installed in this environment.
- Confirmed the v1.01.5 ESP32 firmware file is byte-for-byte identical to the v1.01 firmware file.
- Confirmed the project pins AGP 9.1.0, Gradle 9.3.1 and Kotlin Gradle Plugin 2.4.0.

## Checks not completed

- A full Gradle Android build and JUnit task could not be run because this environment has no Android SDK or Gradle installation and cannot resolve the Android toolchain here.
- The Android APKs have not been installed on the Redmi, Micromax or Moto.
- Camera concurrency, Wi-Fi behavior, status freshness, battery/thermal behavior and Android 5/6 UI rendering require device testing.
- AI model loading, GPU delegation, Whisper native inference and TTS engine compatibility remain device/model-dependent and are not certified by a source build.
- ESP32 firmware compilation and physical robot behavior were not tested in this release pass.

## Result

This is a source release with targeted static and pure-Java tests. It is **not** an APK-compiled or hardware-verified release yet. Run `python .\\scripts\\verify-source.py`, then ` .\\build-apks.ps1 -Clean -RunTests ` on a Windows machine with JDK 17+, Android SDK Platform 36 and Build Tools 36.0.0. Save the complete Gradle output if any task fails.
