#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <algorithm>
#include "whisper.h"

static std::mutex g_mutex;
static whisper_context* g_ctx = nullptr;

extern "C" JNIEXPORT jboolean JNICALL Java_com_tankrobot_brain_WhisperNative_nativeAvailable(JNIEnv*, jclass) { return JNI_TRUE; }

extern "C" JNIEXPORT jlong JNICALL Java_com_tankrobot_brain_WhisperNative_nativeInit(JNIEnv* env, jclass, jstring path) {
    const char* chars = env->GetStringUTFChars(path, nullptr);
    if (!chars) return 0;
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ctx) whisper_free(g_ctx);
    g_ctx = whisper_init_from_file(chars);
    env->ReleaseStringUTFChars(path, chars);
    return reinterpret_cast<jlong>(g_ctx);
}

extern "C" JNIEXPORT jstring JNICALL Java_com_tankrobot_brain_WhisperNative_nativeTranscribe(JNIEnv* env, jclass, jlong handle, jfloatArray audio, jint threads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    auto* ctx = reinterpret_cast<whisper_context*>(handle);
    if (!ctx || ctx != g_ctx) return env->NewStringUTF("Whisper model is not initialized.");
    const jsize count = env->GetArrayLength(audio);
    if (count <= 0) return env->NewStringUTF("");
    jfloat* samples = env->GetFloatArrayElements(audio, nullptr);
    if (!samples) return env->NewStringUTF("Could not read audio samples.");
    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = std::clamp(static_cast<int>(threads), 1, 2);
    params.translate = false;
    params.no_context = true;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.single_segment = false;
    const int rc = whisper_full(ctx, params, samples, count);
    env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
    if (rc != 0) return env->NewStringUTF("Whisper inference failed.");
    std::string text;
    const int segments = whisper_full_n_segments(ctx);
    for (int i = 0; i < segments; ++i) {
        const char* part = whisper_full_get_segment_text(ctx, i);
        if (part) text += part;
    }
    return env->NewStringUTF(text.c_str());
}

extern "C" JNIEXPORT void JNICALL Java_com_tankrobot_brain_WhisperNative_nativeFree(JNIEnv*, jclass, jlong handle) {
    std::lock_guard<std::mutex> lock(g_mutex);
    auto* ctx = reinterpret_cast<whisper_context*>(handle);
    if (ctx && ctx == g_ctx) { whisper_free(g_ctx); g_ctx = nullptr; }
}
