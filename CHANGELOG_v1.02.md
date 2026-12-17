# TankRobot v1.02 — camera-first RC field cockpit

## Controller redesign
- Replaced the long, single-column controller screen with a camera-first operations cockpit.
- Added a responsive two-column layout on wide displays and a vertical layout on narrow displays.
- Added a persistent E-stop / DISARM safety rail outside the scrolling workspace.
- Grouped live camera relay, Brain discovery/pairing, dual-track controls, speed profiles, telemetry and AI advisory into distinct panels.
- Added a compact camera refresh / full-screen action row.
- Kept the primary Micromax controller and Moto backup controller in visual and behavioral parity.

## Preserved control and safety behavior
- Retained existing RobotClient pairing, discovery and message protocol.
- Retained the 220 ms drive heartbeat, zero-on-release behavior, app-pause disarm and disconnect failsafe assumptions.
- Retained the existing DriveMath mixing and speed scaling.
- Preserved mapping: UI LEFT → physical RIGHT / Driver 1; UI RIGHT → physical LEFT / Driver 2.
- Preserved manual / assisted mode, supervised return-to-home guidance and manual takeover.
- AI remains advisory and cannot arm, clear E-stop or issue direct motor PWM.
- No ESP32 firmware, GPIO mapping, PWM cap, watchdog or E-stop firmware changes.

## Version metadata
- All three APK modules now use versionName `1.02` and versionCode `107`.
- Build and installer banners identify v1.02.

## Validation status
- Source and GitHub consistency review performed.
- A full Android build and unit-test run for v1.02 has not yet been performed. Run ` .\\build-apks.ps1 -Clean -RunTests ` on the Windows build machine.
- Verify camera relay, landscape/portrait rendering, touch controls, app-pause disarm and actual device behavior before operating the robot.


## v1.02 follow-up cockpit pass
- Added fixed-touch joystick gesture capture to both controller apps so vertical steering drags are not intercepted by the parent scrolling page.
- Added active-pointer tracking, pointer handoff, cancellation-to-neutral and detach cleanup.
- Updated Tank Brain branding and diagnostic report version to v1.02.
- Added quick-jump navigation for status/safety, vision, AI, route and system tools.
- Added a persistent Brain safety-rail reset-latch action; reset never arms the tracks.
