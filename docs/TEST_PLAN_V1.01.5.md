# v1.01.5 test plan

## 1. Static checks
Run `python .\scripts\verify-source.py`. This parses project XML and checks the simulator's source isolation and pinned toolchain declarations.

## 2. Build and unit tests
Run ` .\build-apks.ps1 -Clean -RunTests `. Save the entire output to `build-log.txt` if it fails. Confirm that all three debug APKs are generated.

## 3. Offline UI test
Open the controller app and select **OPEN OFFLINE DRIVE SIMULATOR**. Verify the center state is zero, the joystick updates both displayed track outputs, speed profiles scale the display, and the center button returns the displayed values to zero. The simulator contains no network client or drive command method.

## 4. Non-motion connectivity checks
With the robot left stationary and motor power isolated, verify that the Redmi Brain starts, discovery/pairing works, status updates appear, the controller can disconnect, and the camera viewer reports live/stale/no-frame states appropriately. Check the diagnostic report contents before sharing.

## 5. Physical device checks
Any physical operation of the robot must be planned and supervised by a responsible adult, with the robot kept away from people, pets, stairs, roads and fragile objects. Do not rely on the simulator as proof of physical safety. Keep initial tests to stationary status, disarm and E-stop verification; stop if behavior differs from the displayed state.

## 6. AI validation
Test each optional model separately. Record model checksum, runtime version, CPU/GPU delegate, load result, memory use, temperature and sustained FPS. A successful APK build does not prove a model runs correctly.
