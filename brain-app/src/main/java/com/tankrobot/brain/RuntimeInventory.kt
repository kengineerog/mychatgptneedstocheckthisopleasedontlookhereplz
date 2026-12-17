package com.tankrobot.brain

/** Runtime capability truth table for v1.01.6. */
object RuntimeInventory {
    const val CAMERA2_PREVIEW = "Front/rear preview capture; concurrent pair is OEM Camera2 HAL dependent"
    const val CAMERA_RELAY = "LAN-only MJPEG relay on TCP 8766 while preview frames are being captured"
    const val IMU = "Rotation vector + gyroscope, saved mount reference and 4-second gyro-bias startup sample"
    const val ROUTE_LOGGING = "Timestamped IMU, command and visual perceptual-keyframe signatures"
    const val YOLO26N = "LiteRT CompiledModel GPU attempt with CPU fallback; expects 640x640 FP32 end-to-end export"
    const val FUNCTION_GEMMA = "LiteRT-LM GPU attempt with CPU fallback, manual tool-call execution and strict allowlist"
    const val WHISPER_TINY = "whisper.cpp JNI source; native backend enabled when native build option and source checkout are present"
    const val PHONON_TTS = "Uses Android TextToSpeech API; Phonon requires a separately installed and selected compatible TTS engine"
    const val VISUAL_RTH = "Perceptual route keyframe matching for human-guided return; no autonomous motor replay or metric odometry"
    const val HEADING_HOLD = "Controller-side IMU proportional heading correction; requires direction sign verification before use"
}
