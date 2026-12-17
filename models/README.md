# TankRobot v1.03 model installation

Model weights are not bundled in the source repository. They are large, separately licensed artifacts. The Redmi Note 7 Pro is the model host; the tablet requests checks and runtime actions remotely.

## Expected files on the Redmi

| Destination filename | Model | Runtime | Notes |
|---|---|---|---|
| `yolo26n.tflite` | YOLO26n | LiteRT | Export FP32, 640×640, end-to-end. Brain runs CPU-only to reserve Adreno 612 for camera/video. |
| `functiongemma-270m.litertlm` | FunctionGemma 270M | LiteRT-LM | Community-converted artifact, not an official Google LiteRT-LM release. CPU backend; check its model card/license. |
| `ggml-tiny.en.bin` | Whisper Tiny English | whisper.cpp | Requires JNI/native build; English-only. |

## Install models directly on the Redmi

Open **Tank Brain → IMPORT / INSTALL MODEL FILES**. Select one or more local files with these exact names. The app copies each file into its app model directory and refreshes the inventory. Unsupported names and undersized/incomplete files are skipped; an existing model is preserved if replacement fails.

The Micromax/Moto operator console has **BRAIN OPERATIONS → MODEL INSTALL / SETUP GUIDE** with these directions.

## Download, export and push from Windows

Run these commands from the repository root:

```powershell
.\scripts\setup-models.ps1
.\scripts\export-yolo26n.ps1
adb devices
.\scripts\push-models.ps1
```

1. `setup-models.ps1` downloads FunctionGemma and the pinned Whisper Tiny English weights into `models\downloaded\`.
2. `export-yolo26n.ps1` creates `.venv-yolo`, installs Ultralytics, downloads `yolo26n.pt` if needed, exports it to FP32 LiteRT/TFLite at 640×640 and copies the output into `models\downloaded\yolo26n.tflite`.
3. Enable USB debugging on the Redmi, connect it by USB, accept the RSA prompt, and ensure `adb devices` reports the device state as `device`.
4. Run `push-models.ps1`. It asks for the exact Redmi serial and copies available files to:

```text
/sdcard/Android/data/com.tankrobot.brain/files/models/
```

The script skips absent files, so run the YOLO export before pushing if you want all three models installed. It prints the Whisper SHA-256 and checks it against the pinned expected checksum.

## Use the models from the tablet

Pair the Micromax controller with Tank Brain, then open **BRAIN OPERATIONS**:

- **CHECK MODELS** reports file presence and whether the Whisper native library was built.
- **LOAD YOLO26n** starts the inference runtime on the Redmi.
- **LOAD FUNCTIONGEMMA ON BRAIN** initializes LiteRT-LM on the Redmi; ask prompts from the tablet after it reports ready.
- **BRAIN PUSH-TO-TALK** records on the Redmi microphone and transcribes locally. It requires microphone permission and the optional native build.
- **TEST BRAIN SPEAKER** sends TTS to the Redmi's selected Android text-to-speech engine.

A model file being present does not guarantee its export tensor layout, runtime backend or memory use will be compatible with this phone. YOLO and FunctionGemma use CPU inference so the Adreno 612 remains available for camera/video work. Check action results and diagnostics rather than assuming success.

## Build Whisper into the Brain APK (required for transcription)

Whisper model weights alone are insufficient. From the repository root, run the Whisper source setup and build the Brain APK with the native backend enabled:

```powershell
.\setup-whisper.ps1
.\build-apks.ps1 -Clean -RunTests -WithWhisper
```

The local setup script and GitHub Actions both pin whisper.cpp to commit `c331e9ca30b539cb5104150cabd654b6d6cd011c` for reproducible builds. The ordinary build path remains available without Whisper using the default build command, but transcription will not be available in that APK.

## Sources and licensing

- YOLO26n LiteRT export: https://docs.ultralytics.com/integrations/google-tflite/
- FunctionGemma 270M community LiteRT-LM conversion: https://huggingface.co/soniqo/FunctionGemma-270M-LiteRT-LM
- Whisper.cpp Android/native instructions: https://github.com/ggml-org/whisper.cpp/tree/master/examples
- Whisper Tiny English pinned model: https://huggingface.co/ggerganov/whisper.cpp/resolve/0b364b566045a405be7225ee1e415a073e04da77/ggml-tiny.en.bin

## YOLO camera overlay

When **LOAD YOLO26n** succeeds on the tablet, the Brain's rear MJPEG stream includes detection boxes, class names and confidence percentages. The overlay is rendered on a separate cached copy of each frame. The camera capture frame used by YOLO and route recording remains untouched. Stopping YOLO clears the overlay; detections also disappear automatically if they become stale.

## Phonon TTS

Phonon 31M is not downloaded by these scripts. Tank Brain uses Android `TextToSpeech` and the phone's selected default engine. Install a compatible provider from a trusted source and select it in Android Text-to-Speech settings; do not install APKs from untrusted mirrors.
