# Feature status — v1.01.6

| Area | Status in source | Notes |
|---|---|---|
| Brain/controller pairing | Implemented | Single active controller owns drive authority.
| ESP32 bridge | Implemented in source | Requires the existing ESP32 firmware and local Wi-Fi link.
| E-stop/disarm UI | Improved | E-stop and disarm are now fixed above the scrollable content. ESP32 remains authoritative.
| Dual vertical sliders | Implemented in source | UI LEFT maps to physical RIGHT / Driver 1; UI RIGHT maps to physical LEFT / Driver 2.
| Joystick | Implemented in source | Differential mixer is factored into pure Java DriveMath.
| Offline simulator | Added | No network client or motor-command path; demonstrates mixing and speed scaling.
| DriveMath tests | Added | JUnit tests cover neutral, forward, reverse, steering, clamping and speed scaling.
| Camera relay | Implemented in source | Camera2 concurrent capture depends on the Redmi HAL; actual frame rate must be measured on-device.
| IMU | Implemented in source | Device sensor availability and calibration state are device-dependent.
| Route recording | Implemented in source | Records IMU/controller data and available visual keyframes; no encoder odometry.
| Return guidance | Advisory only | Supervised visual landmark guidance; no autonomous route replay.
| YOLO26n | Runtime integration in source | Requires compatible model file and device runtime support; benchmark on Redmi.
| FunctionGemma | Runtime integration in source | Requires compatible LiteRT-LM model file; GPU preferred with CPU fallback; allowlisted high-level actions only.
| Whisper Tiny | Optional native integration | Requires whisper.cpp setup, NDK/CMake and model asset.
| Speech output | Device-provider fallback | Actual engine depends on Android TTS installation.
| Diagnostic export | Added | Shares a text report only when the user explicitly chooses a share target.

A source feature is not considered device-verified until tested on the Redmi, Micromax and Moto.
