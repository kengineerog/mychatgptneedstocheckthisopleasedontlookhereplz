# Feature status — v1.03

| Area | Status in source | Notes |
|---|---|---|
| Brain/controller pairing | Implemented | One controller owns drive authority at a time. |
| Tablet-first operator console | Implemented in source | Micromax primary; Moto backup. Redmi is the compute node. |
| ESP32 bridge | Implemented in source | Requires the existing ESP32 firmware and local Wi-Fi link. |
| E-stop/disarm UI | Implemented | Persistent rail; ESP32 remains authoritative. |
| Camera viewer | Implemented in source | Tablet displays the Brain's local rear MJPEG stream; YOLO26 boxes, labels and confidence are overlaid when inference is running. Compact chassis-relative IMU compass sits below the feed. Economy/Balanced/Sharp JPEG profiles can be changed remotely from the tablet or Redmi. Rear-frame age telemetry explicitly distinguishes LIVE, STALE and NO CAMERA FRAMES. |
| Camera capture | Existing working v1.02 path preserved | Rear-camera capture path and source frames are unchanged; the MJPEG presentation copy can include YOLO annotations. |
| Dual vertical sliders | Implemented | UI LEFT maps to physical RIGHT / Driver 1; UI RIGHT maps to physical LEFT / Driver 2. |
| Joystick | Implemented | Tested differential mixer; parent ScrollView explicitly refuses interception during live joystick gestures. Multi-pointer and cancel-to-neutral paths included. |
| Speed profiles | Implemented | ECO 40%, CRUISE 70%, HIGH 100%; normalized tablet output mapped to PWM 0–150/255 by Brain; ESP32 hard ceiling 150/255 (raised from 120/255); these are output caps, not speed measurements. |
| Offline simulator | Added | No network client or motor-command path; demonstrates mixing and speed scaling. |
| Brain remote action protocol | Implemented in source | Tablet requests compute actions over the paired Brain TCP connection; result is returned as JSON. |
| Model inventory | Implemented in source | Reports file presence and optional native Whisper availability. |
| YOLO26n | CPU runtime integration and stream overlay in source | Tablet starts/stops inference on Brain; detections are drawn on a cached MJPEG presentation copy while inference/route source frames remain clean. CPU-only to reserve Adreno 612 for camera/video; requires compatible LiteRT file and on-device benchmark. |
| FunctionGemma | CPU runtime integration in source | Tablet loads/queries Brain-hosted LiteRT-LM on CPU; Adreno 612 is reserved for camera/video. Community-converted model compatibility and inference performance still require on-device validation. |
| APK packaging | Implemented in source | Brain APK targets arm64-v8a for the Redmi Note 7 Pro; both tablet controller APKs omit AI runtimes/model weights. CI verifies APK contents and native ABI packaging. |
| Whisper Tiny | Native integration build option | Tablet triggers Brain microphone capture; requires whisper.cpp native library and English model. |
| TTS | Implemented in source | Tablet can request speech from the Brain's selected Android TTS provider. |
| Routes | Implemented in source | Tablet starts/stops/lists route logs and requests visual comparison; no odometry. |
| IMU | Implemented in source | Tablet can request status, capture phone mount reference, and view the live chassis-relative heading indicator below the camera. Sensor availability varies. |
| Drivetrain trim | Implemented in source | Tablet controls persistent 80–120% manual multipliers; no encoder feedback. |
| Warning pulse | Implemented in source | Human confirmation on tablet; full-screen slow amber warning pulse takes priority, pauses/releases camera, and pulses the camera torch where available. Maximum 10 seconds. |
| Return guidance | Advisory only | Visual landmark matching; no autonomous route replay. |
| Diagnostics | Implemented in source | Tablet can request Brain/ESP32/IMU/model inventory and system diagnostics; live telemetry includes battery, battery temperature, RAM, app heap, CPU core count, thermal status, power-save state and camera FPS/bytes. Compact/detailed display toggle. |

## Verification status

The GitHub source was audited for protocol action symmetry, primary/backup controller parity, unique imports, camera rear selection and branch preservation. This is not a successful Android build or a physical-device test. Run the clean build/unit tests on Windows, then verify the actual Redmi, Micromax and Moto behavior.
