# TankRobot v1.03

## Drivetrain output
- Raised the ESP32 hard PWM ceiling from 120/255 to 150/255 (+25% available top output). The Brain now maps normalized tablet values (±100) into the 0–150 PWM range after trim; the ESP32 remains the final clamp.
- Updated the tablet profiles to 40% ECO, 70% CRUISE and 100% HIGH; default profile is 70%.
- Test the HIGH profile only with the robot on a clear, level surface and a supervised operator ready to stop it. Motor supply voltage and driver temperature still matter.

## Controller steering
- Corrected joystick horizontal steering polarity in both tablet apps. Pushing right now commands the physical left track faster and physical right track slower; pushing left does the opposite.
- Added regression tests for both steering directions and forward-plus-steering output.
- Slider channel mapping and ESP32 firmware are unchanged.

## YOLO camera overlay
- Added a cached presentation overlay on the Brain's MJPEG output with detection boxes, class labels and confidence percentages.
- Overlay is only drawn onto a decoded copy used for streaming. Raw camera frames remain unchanged for YOLO input and route keyframe recording.
- Overlay clears when YOLO stops, has no detections, or its results become stale.
- The working v1.02 camera capture and relay implementation is preserved.

## Model installation
- Restored a multi-file local importer in Tank Brain for `yolo26n.tflite`, `functiongemma-270m.litertlm` and `ggml-tiny.en.bin`.
- Added a model-install guide to BRAIN OPERATIONS on both controller apps.
- Large model files are copied on a worker thread; failed replacement attempts preserve the previous installed model.
- Existing Windows download/export/ADB push scripts remain available.

## Camera stream quality and telemetry
- Replaced fixed 320×240/JPEG 52 phone-side compression with persisted Redmi presets: Economy 320×240/JPEG 48, Balanced 640×480/JPEG 72, Sharp 640×480/JPEG 88.
- Compression/downscaling happens on the Redmi before MJPEG transmission; camera capture/preview acquisition code remains unchanged.
- Added camera output resolution, JPEG quality, measured publish FPS, last-frame bytes and published-frame count to live status.
- Added tablet compact/detailed telemetry toggle for battery percentage/temperature, available RAM, app heap, CPU cores, thermal status, power-save mode and camera stream stats.

## Remote camera controls and stream health
- Added Economy/Balanced/Sharp phone-side JPEG profile controls directly to the tablet camera card; the tablet sends a validated profile request to Tank Brain and the selected profile appears in the next status telemetry.
- Added rear/front frame-age and live-state telemetry. The tablet distinguishes LIVE, STALE and NO CAMERA FRAMES rather than treating an active Wi-Fi connection as proof of fresh video.
- The rear-camera acquisition and preview pipeline remain unchanged.

## Heading compass
- Added a compact, 16-tick mini compass directly under the tablet's rear camera feed.
- Uses the existing Redmi rotation-vector IMU yaw relative to the saved chassis-forward mount reference; it is not an absolute magnetic-north compass.
- Requires mount calibration for meaningful chassis-relative heading.

## Warning display
- Approved Brain warnings now launch a full-screen slow amber pulse on the Redmi screen.
- Opening the warning display pauses CameraPreviewActivity, which releases Camera2/Camera1 before the 1-second-on / 1-second-off torch pulse starts.
- Screen and torch warning stop automatically within 10 seconds or when the operator sends STOP.
- If the phone has no usable flash/torch, the screen warning still appears and reports torch unavailability.

## Whisper
- Local and CI native builds now use pinned whisper.cpp commit `c331e9ca30b539cb5104150cabd654b6d6cd011c`.
- GitHub Actions installs Android NDK 27.2.12479018 and CMake 3.22.1, compiles the JNI backend, runs unit tests and uploads all three debug APKs.
- On-device transcription still requires the `ggml-tiny.en.bin` weights and physical Redmi testing.

## Compatibility / scope
- All three apps use versionName 1.03 and versionCode 108.
- Existing working camera capture path, motor pin mapping, E-stop behavior and tablet-to-Brain protocol are unchanged. ESP32 firmware only changes its maximum PWM clamp from 120/255 to 150/255; watchdog and E-stop logic remain unchanged.
- CI compilation does not replace physical tests of YOLO overlay alignment, compass direction/mount calibration, torch ownership, Whisper inference or motor direction.