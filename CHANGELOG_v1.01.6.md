# TankRobot v1.01.6 — Kotlin / Android compile fixes

## Brain app fixes
- Updated LiteRT-LM 0.18.0 response handling to use the supported `Message.toString()` representation instead of the unavailable `.text` property.
- Passed the LiteRT-LM tool-call argument map directly to `JSONObject`.
- Replaced the unavailable `Settings.ACTION_TTS_SETTINGS` action with the supported Android Settings screen; the user can open the installed TTS provider settings from there.
- Read the selected system TTS engine from Android's secure settings instead of calling a nonexistent static `TextToSpeech.getDefaultEngine(context)`.
- Added the missing `android.graphics.Bitmap` import for visual route image scaling.

## Preserved constraints
- No ESP32 firmware, pin mapping, motor-control, E-stop, watchdog, or PWM changes.
- AI remains allowlisted and cannot issue direct motor commands.
- Return-to-Home remains visual guidance only and operator-supervised.

## Release consistency cleanup
- Set all three APK modules to versionName `1.01.6` and versionCode `106`.
- Updated the PowerShell build banner and README to identify v1.01.6 consistently.
- Corrected the Brain UI to describe FunctionGemma's GPU-first initialization and CPU fallback accurately.
- Removed a duplicate `minHeight` assignment from the Brain button helper.

## Final source audit corrections
- Fixed the YOLO monitor lifecycle so stop/restart cancels its scheduled inference loop, stale model loads cannot reactivate it, and service destruction shuts down its worker.
- Reopened available camera previews when the preview Activity resumes, invalidated stale asynchronous camera-open callbacks, and recycled each temporary TextureView bitmap after JPEG publication.
- Queued Whisper native-model destruction behind any active transcription to prevent freeing its native context while inference is using it.
- Updated controller screen labels, runtime inventory and the source-verification script to v1.01.6 / GPU-first FunctionGemma wording.
- Updated the foreground-service notification and APK installer completion message to v1.01.6.
- Corrected the model inventory text: FunctionGemma attempts GPU first and falls back to CPU.
- Updated the current install/test guide and feature-status document to v1.01.6; explicitly historical v1.01.5 validation/test-plan documents remain labeled as historical records.

## Validation
- These changes address the five Kotlin compiler errors reported during the v1.01.5 build.
- APK build and unit tests have **not** been run in this environment. Run `.\build-apks.ps1 -Clean -RunTests` locally to validate against the installed Android SDK and toolchain.
