# Feature status — v1.02

| Area | Status in source | Notes |
|---|---|---|
| Brain/controller pairing | Implemented | Single active controller owns drive authority. |
| ESP32 bridge | Implemented in source | Requires the existing ESP32 firmware and local Wi-Fi link. |
| E-stop/disarm UI | Improved | Persistent safety rail remains fixed above scrolling content. ESP32 remains authoritative. |
| Camera-first field cockpit | Implemented in source | Responsive two-column layout on wide displays and vertical layout on narrow displays. |
| Dual vertical sliders | Implemented in source | UI LEFT maps to physical RIGHT / Driver 1; UI RIGHT maps to physical LEFT / Driver 2. |
| Joystick | Implemented in source | Differential mixer is factored into pure Java DriveMath. |
| Speed profiles | Implemented in source | ECO 40%, CRUISE 65%, HIGH 80%; values remain output caps, not speed measurements. |
| Offline simulator | Added | No network client or motor-command path; demonstrates mixing and speed scaling. |
| DriveMath tests | Added | JUnit tests cover neutral, forward, reverse, steering, clamping and speed scaling. |
| Camera relay | Implemented in source | Camera2 concurrent capture depends on the Redmi HAL; actual frame rate must be measured on-device. |
| IMU | Implemented in source | Device sensor availability and calibration state are device-dependent. |
| Route recording | Implemented in source | Records IMU/controller data and available visual keyframes; no encoder odometry. |
| Return guidance | Advisory only | Supervised visual landmark guidance; no autonomous route replay. |
| YOLO26n | Runtime integration in source | Requires compatible model file and device runtime support; benchmark on Redmi. |
| FunctionGemma | Runtime integration in source | Requires compatible LiteRT-LM model file; GPU preferred with CPU fallback; allowlisted high-level actions only. |
| Whisper Tiny | Optional native integration | Requires whisper.cpp setup, NDK/CMake and model asset. |
| Speech output | Device-provider fallback | Actual engine depends on Android TTS installation. |
| Diagnostic export | Added | Shares a text report only when the user explicitly chooses a share target. |

A source feature is not considered device-verified until tested on the Redmi, Micromax and Moto. The v1.02 controller redesign still requires a clean Android build and physical-device UI verification.


## v1.02 UI follow-up
- Tank Brain mission-control navigation: implemented in source; the navigation buttons jump to safety/status, vision, AI, route and system sections.
- Persistent Brain E-stop, disarm and reset-latch controls: implemented in source; reset leaves tracks disarmed.
- Controller joystick gesture capture: implemented in both controller modules, including vertical-scroll interception prevention, multi-pointer handling and cancel-to-neutral.
- Build/device verification for these follow-up changes: pending a clean Windows build and touch testing on the Micromax and Moto.
