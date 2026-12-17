# Build, install and first checks — v1.02

1. Install JDK 17+, Android SDK Platform 36 and Android SDK Build-Tools 36.0.0.
2. Extract this ZIP into a new folder. Do not merge it with v1.01.
3. In PowerShell, enter the extracted `TankRobot_v1.02` folder.
4. Run `python .\\scripts\\verify-source.py`.
5. Run ` .\\build-apks.ps1 -Clean -RunTests `.
6. If the build succeeds, run ` .\\install-apks.ps1 ` and select the Redmi and Micromax device serials. Install the Moto backup app only if you want to test that device too.
7. Start Tank Brain on the Redmi. Pair the controller using the displayed six-digit code.
8. First use the **OFFLINE DRIVE SIMULATOR** to inspect the joystick mixer and speed scaling. It does not connect to the Brain or ESP32.
9. Check status updates, camera availability, disconnect handling and diagnostic export before considering any physical robot operation.

## Firmware

v1.02 does not modify the ESP32 firmware, GPIO pin mapping, PWM ceiling or safety logic. Do not reflash the ESP32 just for this Android source update.

## Physical operation

Any physical operation requires responsible adult supervision and a suitable controlled environment. The offline simulator does not establish physical safety. v1.02 introduces a redesigned camera-first controller cockpit; rebuild and test the UI on the Micromax and Moto before physical use. Stop if the actual device behavior does not match the app's status. Keep AI and route guidance advisory; this release does not enable autonomous route replay.

## Build failures

Capture the entire output with:

```powershell
.\\build-apks.ps1 -Clean -RunTests *> .\\build-log.txt
```

Upload `build-log.txt` if compilation fails. Include the first error, not only the final Gradle summary.
