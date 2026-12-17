# TankRobot v1.01 changes

- Added dark high-contrast theme to Brain, Micromax Controller and Moto G Backup Controller.
- Replaced horizontal track SeekBars with vertical signed track controls.
- Kept joystick mode and differential track mixing; updated its dark visual treatment.
- Added front/rear MJPEG live-view panel above driving controls in both controller apps.
- Kept full-screen dual-camera viewer and added a live-feed refresh control.
- Updated MJPEG page styling/layout for older Android WebView compatibility.
- Increased camera-frame publication target from 4 FPS to approximately 8 FPS per camera; actual rate is hardware/network dependent.
- Kept ESP32 firmware unchanged: its existing side command drives both motors on each side and retains watchdog/E-stop logic.
- Added Moto G backup controller to the release build and installation flow.
