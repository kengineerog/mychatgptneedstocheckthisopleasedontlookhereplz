# TankRobot v1.03

## Camera reliability
- Removed the forced landscape orientation from the Brain camera activity.
- Added sensor/display-orientation correction for Camera2 and Camera1 preview paths.
- Rear camera remains the first choice; if it cannot be opened, the Brain tries the front camera sequentially.
- Added manual REAR / FRONT switching on the Redmi camera screen.
- Camera frames are published to the matching rear/front MJPEG stream; the controller's local camera page can switch streams.
- Front and rear cameras are not opened concurrently.

## Whisper
- Kept whisper.cpp native integration as an explicit build option.
- Build with `.\setup-whisper.ps1` followed by `.\build-apks.ps1 -Clean -RunTests -WithWhisper`.
- Requires Android NDK 27.2.12479018, CMake 3.22.1, Git, and the Tiny English model file on the Redmi.

## Compatibility and validation
- All three APKs use versionName 1.03 and incremented version codes.
- Controller protocol, ESP32 firmware, motor pin mapping, E-stop behavior and joystick control are unchanged.
- Camera rotation and fallback require physical verification on the Redmi Note 7 Pro.
- Whisper native compilation and on-device transcription require local build and device testing; they are not claimed as tested by source changes alone.
