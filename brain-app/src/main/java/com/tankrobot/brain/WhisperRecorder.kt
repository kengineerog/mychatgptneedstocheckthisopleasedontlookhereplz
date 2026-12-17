package com.tankrobot.brain

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.content.Context
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/** Push-to-talk, bounded capture. Audio is processed locally and discarded after transcription. */
class WhisperRecorder(context: Context) {
    private val modelFile = File(context.getExternalFilesDir(null) ?: context.filesDir, "models/ggml-tiny.en.bin")
    private val executor = Executors.newSingleThreadExecutor()
    private val closed = AtomicBoolean(false)
    @Volatile private var nativeHandle = 0L

    fun transcribe(maxSeconds: Int = 8, callback: (String) -> Unit) {
        if (closed.get()) {
            callback("Whisper recorder is closed.")
            return
        }
        try {
            executor.execute {
                var recorder: AudioRecord? = null
                try {
                    check(!closed.get()) { "Whisper recorder is closing" }
                    check(WhisperNative.isAvailable()) { "Whisper native backend is not built. Run build-apks.ps1 -WithWhisper after running setup-whisper.ps1." }
                    check(modelFile.exists() && modelFile.length() > 10_000_000L) { "Install ggml-tiny.en.bin into the Tank Brain models folder." }
                    if (nativeHandle == 0L) nativeHandle = WhisperNative.nativeInit(modelFile.absolutePath)
                    check(nativeHandle != 0L) { "whisper.cpp could not load the model" }
                    val sampleRate = 16_000
                    val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    check(minBuffer > 0) { "AudioRecord is not available" }
                    recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sampleRate,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, sampleRate * 2))
                    check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone initialization failed" }
                    val capture = ShortArray(sampleRate * maxSeconds.coerceIn(1, 8))
                    recorder.startRecording()
                    var total = 0
                    while (total < capture.size && !closed.get()) {
                        val n = recorder.read(capture, total, minOf(2048, capture.size - total))
                        if (n > 0) total += n else if (n < 0) break
                    }
                    recorder.stop()
                    check(!closed.get()) { "Whisper recorder closed during capture" }
                    check(total > sampleRate / 2) { "No usable audio captured" }
                    val floats = FloatArray(total) { capture[it] / 32768f }
                    var energy = 0.0
                    for (v in floats) energy += v * v
                    val rms = sqrt(energy / floats.size).toFloat()
                    check(rms > 0.008f) { "No speech-level audio detected. Try again closer to the microphone." }
                    val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 2)
                    callback(WhisperNative.nativeTranscribe(nativeHandle, floats, threads).trim().ifBlank { "No speech recognized." })
                } catch (e: Exception) {
                    callback("Whisper: ${e.message}")
                } finally {
                    try { recorder?.stop() } catch (_: Exception) { }
                    try { recorder?.release() } catch (_: Exception) { }
                }
            }
        } catch (_: RejectedExecutionException) {
            callback("Whisper recorder is closed.")
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        // Queue native model destruction behind any in-flight transcription to avoid freeing
        // a whisper.cpp context while nativeTranscribe is still using it.
        executor.execute {
            try {
                if (nativeHandle != 0L) WhisperNative.nativeFree(nativeHandle)
            } catch (_: Exception) {
            } finally {
                nativeHandle = 0L
            }
        }
        executor.shutdown()
    }
}
