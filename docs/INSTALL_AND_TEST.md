# Build, install and first checks — v1.02

## Install

1. Install JDK 17+, Android SDK Platform 36 and Android SDK Build-Tools 36.0.0.
2. Extract v1.02 into a clean folder; do not mix these files into the v1.01.6 release folder.
3. In PowerShell, enter the repository root.
4. Run `python .\scripts\verify-source.py`.
5. Run `.\build-apks.ps1 -Clean -RunTests`.
6. Install the Brain APK on the Redmi and the primary controller APK on the Micromax. Install the backup controller APK on the Moto if required.
7. Grant camera, microphone and notification permissions when requested on the Redmi.
8. Start the rear camera capture on the Redmi. Keep that activity in the foreground while you need the camera feed.
9. On the Micromax, discover Tank Brain or enter its IP, then pair with the six-digit code shown on the Redmi.
10. Verify the E-stop/disarm rail, camera feed, joystick dead-man release, and offline simulator before any supervised physical operation.

## Tablet-first operation

The Micromax is the main operator console. Driving, arming, camera viewing, AI requests, model checks, route tools, mount calibration, drivetrain trim, approved warning pulse and diagnostics are presented there. The Redmi is the compute node: it runs the requested jobs and reports results over TCP port 8765.

The camera viewer receives the rear MJPEG feed over port 8766. The Redmi must have camera permission and its rear-camera preview active. The code prefers the rear-facing Camera2 ID and falls back to Camera1 if Camera2 fails to submit the repeating preview request. If both APIs fail, the Redmi preview screen reports the error; that needs a device-specific fix rather than a tablet UI change.

## Model install

From Windows with USB debugging enabled and the Redmi authorized:

```powershell
.\scripts\setup-models.ps1
.\scripts\export-yolo26n.ps1
adb devices
.\scripts\push-models.ps1
```

See [models/README.md](../models/README.md) for the destination path, model caveats, optional Whisper native build and licensing.

## Source validation and build

```powershell
python .\scripts\verify-source.py
.\build-apks.ps1 -Clean -RunTests
```

The source verifier checks XML, toolchain pins, Brain action routing, tablet operation controls, rear-camera fallback markers, joystick gesture handling and primary/backup app parity. It is a structural audit, not a Kotlin/Java compiler.

## Firmware

v1.02 does not modify ESP32 firmware, GPIO pin mapping, PWM ceiling or safety logic. Do not reflash the ESP32 just for this Android update.

## Physical operation and safety

Physical operation requires responsible adult supervision and a suitable controlled environment. The offline simulator does not establish physical safety. Test pairing, camera relay, drive neutralization, disconnect behavior and the ESP32 E-stop with the tracks safely supported before supervised use. AI and route guidance remain advisory; no autonomous route replay is enabled.

## Build failures

Capture complete output:

```powershell
.\build-apks.ps1 -Clean -RunTests *> .\build-log.txt
```

Upload `build-log.txt` and include the first compiler error, not only the final Gradle summary.
