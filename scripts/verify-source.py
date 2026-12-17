#!/usr/bin/env python3
"""Fast structural checks for TankRobot v1.01.5; not a substitute for Gradle build/tests."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ANDROID = "{http://schemas.android.com/apk/res/android}"
errors = []

for xml_path in ROOT.rglob("*.xml"):
    try:
        ET.parse(xml_path)
    except ET.ParseError as exc:
        errors.append(f"Invalid XML: {xml_path.relative_to(ROOT)}: {exc}")

for module, package in (("controller-app", "controller"), ("backup-controller", "backup")):
    base = ROOT / module
    try:
        manifest = ET.parse(base / "src/main/AndroidManifest.xml").getroot()
        activities = [a.attrib.get(ANDROID + "name") for a in manifest.findall(".//activity")]
        if ".DriveSimulatorActivity" not in activities:
            errors.append(f"{module}: simulator Activity is not declared in the manifest")
        simulator = (base / f"src/main/java/com/tankrobot/{package}/DriveSimulatorActivity.java").read_text()
        if "new RobotClient" in simulator or "java.net.Socket" in simulator or ".sendDrive(" in simulator:
            errors.append(f"{module}: simulator must not create a network client or send drive commands")
        if "DriveMath.mixJoystick" not in simulator:
            errors.append(f"{module}: simulator does not use tested drive mixing")
        drive_math = (base / f"src/main/java/com/tankrobot/{package}/DriveMath.java").read_text()
        for token in ("mixJoystick", "scale", "clamp"):
            if token not in drive_math:
                errors.append(f"{module}: DriveMath is missing {token}")
    except (OSError, ET.ParseError) as exc:
        errors.append(f"{module}: {exc}")

build = (ROOT / "build.gradle.kts").read_text()
wrapper = (ROOT / "gradle/wrapper/gradle-wrapper.properties").read_text()
if 'version "9.1.0"' not in build:
    errors.append("Root build does not pin AGP 9.1.0")
if "kotlin-gradle-plugin:2.4.0" not in build:
    errors.append("Root build does not pin Kotlin Gradle plugin 2.4.0")
if "gradle-9.3.1-bin.zip" not in wrapper:
    errors.append("Gradle wrapper does not pin Gradle 9.3.1")

if errors:
    print("SOURCE CHECK FAILED")
    for error in errors:
        print(" - " + error)
    sys.exit(1)

print(f"PASS: parsed {len(list(ROOT.rglob('*.xml')))} XML files")
print("PASS: both controller simulators are isolated from network/motor commands")
print("PASS: drive math helpers and version-pinned toolchain declarations are present")
print("NOTE: run .\\build-apks.ps1 -RunTests for the actual Android compile and JUnit tests")
