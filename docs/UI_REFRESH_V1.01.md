# v1.01 UI refresh

- Dark Material theme is applied to all three Android apps.
- Main text uses high-contrast light foregrounds on a deep charcoal background.
- Micromax and Moto controller driving controls use vertical signed sliders; center is neutral, upper half is forward, lower half is reverse.
- Joystick mode remains available and mixes forward/reverse with steering for the two tracks.
- A live front/rear MJPEG panel is placed before the driving controls, with a refresh button and full-screen viewer.
- The Redmi camera preview activity is the camera producer. Keep it open to maintain the streams.
- ESP32 firmware is unchanged; it already drives both motors on each physical side from one side command.

The controller refresh loop sends drive updates while a finger is held and sends zero on release, cancel, activity pause or disconnect. The firmware's own command timeout and heartbeat watchdog remain independent safety layers.
