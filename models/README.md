# TankRobot v1.01 model files

Model weights are deliberately not bundled inside the source ZIP. They are large, separately licensed artifacts. Download only the model files you intend to use and inspect each model card/license before redistribution.

## Expected local filenames

| Destination filename | Model | Runtime | Notes |
|---|---|---|---|
| `yolo26n.tflite` | YOLO26n | LiteRT | Export FP32, 640x640 end-to-end. Brain tries GPU, then CPU. |
| `functiongemma-270m.litertlm` | FunctionGemma 270M | LiteRT-LM | Community converted export; CPU backend. Not an official Google release. |
| `ggml-tiny.en.bin` | Whisper Tiny English | whisper.cpp | Requires optional JNI native build. |

Run from the repository root:

```powershell
.\scripts\setup-models.ps1
.\scripts\export-yolo26n.ps1
```

Then connect the Redmi with USB debugging enabled and run:

```powershell
.\scripts\push-models.ps1
```

The destination is `/sdcard/Android/data/com.tankrobot.brain/files/models/`.

## Sources

- YOLO26n LiteRT export: https://docs.ultralytics.com/integrations/google-tflite/
- FunctionGemma 270M LiteRT-LM community conversion: https://huggingface.co/soniqo/FunctionGemma-270M-LiteRT-LM
- Whisper.cpp Android and model instructions: https://github.com/ggml-org/whisper.cpp/tree/master/examples
- Whisper tiny.en pinned model: https://huggingface.co/ggerganov/whisper.cpp/resolve/0b364b566045a405be7225ee1e415a073e04da77/ggml-tiny.en.bin

## Phonon TTS

Tank Brain calls Android `TextToSpeech`. To use Phonon 31M, install an Android TTS provider that packages the Phonon model and select it under Android Text-to-Speech settings. The app uses the phone's selected default engine; it does not embed or silently install third-party model weights.

Do not install an engine APK from an untrusted mirror. Check its package source, minimum Android version, signatures and license before use.
