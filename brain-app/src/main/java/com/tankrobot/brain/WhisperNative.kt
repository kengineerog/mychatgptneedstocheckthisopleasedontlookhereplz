package com.tankrobot.brain

/** Optional native whisper.cpp JNI bridge. The normal APK builds a safe stub unless -PwithWhisperNative=true. */
object WhisperNative {
    private val loaded: Boolean = try { System.loadLibrary("tank_whisper"); true } catch (_: Throwable) { false }
    external fun nativeAvailable(): Boolean
    external fun nativeInit(modelPath: String): Long
    external fun nativeTranscribe(handle: Long, samples16k: FloatArray, threads: Int): String
    external fun nativeFree(handle: Long)
    fun isAvailable(): Boolean = loaded && try { nativeAvailable() } catch (_: Throwable) { false }
}
