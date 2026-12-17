#!/usr/bin/env python3
"""Validate v1.03 APK roles, native ABI contents and external model packaging."""
from pathlib import Path
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
APK_PATHS = {
    "brain": ROOT / "brain-app/build/outputs/apk/debug/brain-app-debug.apk",
    "controller": ROOT / "controller-app/build/outputs/apk/debug/controller-app-debug.apk",
    "backup": ROOT / "backup-controller/build/outputs/apk/debug/backup-controller-debug.apk",
}
errors = []

def inspect(name: str, path: Path):
    if not path.is_file():
        errors.append(f"Missing {name} APK: {path}")
        return
    try:
        with zipfile.ZipFile(path) as apk:
            files = set(apk.namelist())
            native = sorted(p for p in files if p.startswith("lib/") and p.endswith(".so"))
            abis = {p.split("/")[1] for p in native if len(p.split("/")) >= 3}
            if "classes.dex" not in files:
                errors.append(f"{name}: classes.dex is missing")
            if name == "brain":
                if abis != {"arm64-v8a"}:
                    errors.append(f"Brain: expected arm64-v8a only, found {sorted(abis)}")
                for required in (
                    "lib/arm64-v8a/libtank_whisper.so",
                    "lib/arm64-v8a/libwhisper.so",
                    "lib/arm64-v8a/libggml-cpu.so",
                ):
                    if required not in files:
                        errors.append(f"Brain: required native Whisper/CPU runtime missing: {required}")
                if not any(p == "lib/arm64-v8a/liblitertlm_jni.so" for p in files):
                    errors.append("Brain: LiteRT-LM JNI runtime is missing")
                model_suffixes = (".tflite", ".litertlm", "ggml-tiny.en.bin")
                bundled_models = [p for p in files if p.lower().endswith(model_suffixes)]
                if bundled_models:
                    errors.append(f"Brain: model weights must be installed separately, found {bundled_models}")
            else:
                if native:
                    errors.append(f"{name}: remote controller unexpectedly bundles native libraries: {native}")
            print(f"{name:10s} {path.stat().st_size:>12,} bytes  native ABIs={sorted(abis)}")
    except (OSError, zipfile.BadZipFile) as exc:
        errors.append(f"{name}: cannot read APK: {exc}")

for app, path in APK_PATHS.items():
    inspect(app, path)

if errors:
    for error in errors:
        print(f"ERROR: {error}", file=sys.stderr)
    sys.exit(1)

print("PASS: three APK roles verified; Brain is ARM64-only; Whisper and LiteRT-LM JNI are packaged; model weights remain external.")
