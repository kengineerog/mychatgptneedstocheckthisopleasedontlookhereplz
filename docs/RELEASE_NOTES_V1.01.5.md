# v1.01.5 release notes

This is a separate source release and does not overwrite v1.01. It is a build-system and usability pass, not a claim that every optional AI engine is production-ready.

### Build
Run `./build-apks.ps1 -RunTests` from PowerShell. For a clean rebuild use `./build-apks.ps1 -Clean -RunTests`. The first run downloads Gradle 9.3.1 and Maven dependencies.

### Offline simulator
Open the controller app and select **OPEN OFFLINE DRIVE SIMULATOR**. It is isolated from the network client and displays the drive-mixer output only.

### Device roles
- Redmi Note 7 Pro: Brain, cameras, sensors and optional model runtimes.
- Micromax CanvasTab P290: primary controller.
- Moto G (2nd generation): backup controller.

### Safety
Start disarmed. Verify pairing and camera status before any physical test. Use adult supervision and keep the robot stationary during initial UI/protocol checks. The simulator is the preferred way to validate mixing without moving hardware.
