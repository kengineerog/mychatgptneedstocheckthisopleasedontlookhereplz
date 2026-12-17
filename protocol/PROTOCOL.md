# TankRobot LAN protocol v1

## Network topology

- ESP32 SoftAP: `ESP32-Tank`, `10.10.10.10/24`
- ESP32 WebSocket: `ws://10.10.10.10:81/`
- Redmi server: TCP `8765`, UDP discovery `39001`
- Micromax controller: TCP client of Redmi

## Discovery

Controller sends UDP broadcast payload `TANK_DISCOVER_V1` to port `39001`.

Brain replies to the sender with:

`TANK_BRAIN_V1|<brain-ip>|8765|ESP32-Tank`

## Pairing

First TCP line must be JSON:

```json
{"type":"pair","code":"123456","name":"Micromax CanvasTab P290"}
```

Brain replies with `{"type":"paired",...}` or `pair_rejected` / `busy`. Only one controller can own driving authority at a time.

## Controller commands

Each command is one JSON object per line, terminated by newline.

```json
{"type":"arm"}
{"type":"drive","physicalRight":25,"physicalLeft":25}
{"type":"disarm"}
{"type":"estop"}
{"type":"reset_estop"}
{"type":"ping"}
```

The tablet LEFT slider maps to `physicalRight`; the tablet RIGHT slider maps to `physicalLeft`, preserving the user's established UI-to-hardware mapping. Brain clamps values to ±120; firmware independently clamps to ±120.

## Brain -> ESP32 WebSocket commands

The first message must be a token-bearing hello. The token must match `BRAIN_TOKEN` in firmware and `ESP32_BRAIN_TOKEN` in the Redmi app. Other messages are ignored until the connection is authenticated. Only one authenticated Redmi brain connection is accepted at a time.

```json
{"type":"hello","client":"TankBrain","token":"<shared-brain-token>"}
{"type":"heartbeat"}
{"type":"arm","physicalRight":true,"physicalLeft":true}
{"type":"drive","physicalRight":25,"physicalLeft":25}
{"type":"disarm"}
{"type":"estop"}
{"type":"reset_estop"}
```

## Safety behavior

- Firmware boots disarmed.
- E-stop latches until `reset_estop`; reset leaves both tracks disarmed.
- `drive` is ignored for a side that is not armed or while E-stop is latched.
- Firmware independently clamps output PWM.
- Loss of the authenticated Redmi WebSocket client causes immediate disarm. Unauthenticated clients cannot arm or drive the robot.
- While armed, loss of the brain heartbeat for 1200 ms causes stop and disarm.
- Nonzero PWM expires after 800 ms without a fresh drive command (tablet sends these only while a slider is actively held).
- Brain sends periodic heartbeat only while a controller is paired.
- Tablet sends a ping every 400 ms; brain expires the controller session after 1500 ms without a ping.
- Loss of the tablet TCP connection or leaving the controller screen causes brain/tablet to disarm the ESP32.
