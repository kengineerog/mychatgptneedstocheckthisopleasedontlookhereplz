from pathlib import Path
import shutil
import sys

ROOT = Path(__file__).resolve().parents[1]
MODELS = ROOT / "models" / "downloaded"
MODELS.mkdir(parents=True, exist_ok=True)
try:
    from ultralytics import YOLO
except Exception as exc:
    print(f"Could not import Ultralytics: {exc}", file=sys.stderr)
    raise SystemExit(2)

print("Exporting YOLO26n to LiteRT/TFLite at 640x640. This can take several minutes.")
model = YOLO("yolo26n.pt")
result = model.export(format="litert", imgsz=640, nms=False, half=False)
source = Path(str(result))
if source.is_dir():
    candidates = list(source.rglob("*.tflite"))
    if not candidates:
        raise RuntimeError(f"No .tflite file found in export output: {source}")
    source = candidates[0]
if not source.exists() or source.suffix.lower() != ".tflite":
    raise RuntimeError(f"Export did not produce a .tflite file: {source}")
target = MODELS / "yolo26n.tflite"
shutil.copy2(source, target)
print(f"Saved: {target} ({target.stat().st_size / (1024 * 1024):.1f} MiB)")
print("The Brain runs YOLO26n on CPU to keep the Adreno 612 available for camera/video.")
