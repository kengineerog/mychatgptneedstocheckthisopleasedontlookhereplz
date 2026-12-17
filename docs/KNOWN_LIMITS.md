# Known engineering limits

1. The Redmi is officially an Android 10-class device on its stock final update. A custom ROM can change this; the app's minimum is API 29 and it is compiled against API 36.
2. The Redmi's Adreno 612 does not guarantee that a given LiteRT model/delegate will execute on the GPU. Runtime support and performance must be measured on the phone.
3. Camera2 support for simultaneous front/rear capture is hardware/HAL-dependent. The app queries advertised concurrent pairs on Android 11+ and attempts both streams on Android 10, but the OEM camera HAL can reject the second stream.
4. A dual-camera preview is not a 270-degree panoramic sensor. Actual angular coverage depends on lens FOV, orientation, occlusion and mounting. Two opposite-facing cameras may still leave substantial side blind spots.
5. IMU heading drifts. Route command history without encoders or visual localization does not produce reliable distance or position.
6. YOLO class detections do not by themselves give obstacle distance or a globally consistent map.
7. The current E-stop is a software command to a latched firmware state. This sketch does not define a physical hardwired emergency-stop input because no spare pin or switch wiring was supplied.
8. The firmware motor inversion constants are false by default. If motors on a track are mirrored, calibrate their individual direction constants before normal driving.
9. The software PWM cap is 120/255 in firmware; it is a conservative software limit, not a physical safety interlock.
10. The AP password in source is a starter value and must be changed before normal operation.
11. The tablet-to-brain TCP protocol is protected by the Wi-Fi password and a rate-limited six-digit pairing code, but is not TLS-encrypted. The Redmi-to-ESP32 WebSocket additionally checks a shared token, but is also not encrypted. Use only on the robot's private Wi-Fi network.
