package com.tankrobot.brain

import android.content.Context
import android.provider.Settings
import org.json.JSONObject
import java.io.File

/** Model inventory checks files AND distinguishes packages from active runtime support. */
class ModelReadiness(context: Context) {
    val modelDirectory: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "models").apply { mkdirs() }
    private val brainContext = context.applicationContext
    val yoloFile get() = File(modelDirectory, "yolo26n.tflite")
    val functionGemmaFile get() = File(modelDirectory, "functiongemma-270m.litertlm")
    val whisperFile get() = File(modelDirectory, "ggml-tiny.en.bin")

    fun report(): JSONObject {
        val defaultTts = try { Settings.Secure.getString(brainContext.contentResolver, "tts_default_synth") } catch (_: Exception) { null }
        val whisperNative = WhisperNative.isAvailable()
        return JSONObject()
            .put("directory", modelDirectory.absolutePath)
            .put("yolo26nPresent", yoloFile.exists() && yoloFile.length() > 1_000_000L)
            .put("functionGemmaPresent", functionGemmaFile.exists() && functionGemmaFile.length() > 10_000_000L)
            .put("whisperTinyPresent", whisperFile.exists() && whisperFile.length() > 10_000_000L)
            .put("whisperNativeBuilt", whisperNative)
            .put("acceleratorPolicy", "CPU inference; Adreno 612 reserved for camera/video")
            .put("phononTtsDefaultEngine", defaultTts ?: "unknown")
            .put("phononTts", "Uses Android's selected system TTS engine; install/select a Phonon-compatible engine separately")
            .put("visualGuidance", "Perceptual visual keyframe matching is advisory only; not metric localization or SLAM")
    }

    fun summary(): String {
        val r = report()
        return "Models folder: ${r.optString("directory")}\n" +
            "YOLO26n LiteRT file: ${r.optBoolean("yolo26nPresent")} (CPU inference; Adreno reserved for camera/video)\n" +
            "FunctionGemma LiteRT-LM file: ${r.optBoolean("functionGemmaPresent")} (CPU backend)\n" +
            "Whisper Tiny file: ${r.optBoolean("whisperTinyPresent")}\n" +
            "Whisper native backend: ${r.optBoolean("whisperNativeBuilt")}\n" +
            "Selected Android TTS engine: ${r.optString("phononTtsDefaultEngine")}\n" +
            "Phonon: ${r.optString("phononTts")}\n" +
            "Visual route guidance: ${r.optString("visualGuidance")}"
    }
}
