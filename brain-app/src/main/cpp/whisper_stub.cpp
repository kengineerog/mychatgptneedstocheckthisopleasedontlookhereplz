#include <jni.h>
extern "C" JNIEXPORT jboolean JNICALL Java_com_tankrobot_brain_WhisperNative_nativeAvailable(JNIEnv*, jclass) { return JNI_FALSE; }
extern "C" JNIEXPORT jlong JNICALL Java_com_tankrobot_brain_WhisperNative_nativeInit(JNIEnv*, jclass, jstring) { return 0; }
extern "C" JNIEXPORT jstring JNICALL Java_com_tankrobot_brain_WhisperNative_nativeTranscribe(JNIEnv* env, jclass, jlong, jfloatArray, jint) { return env->NewStringUTF("Whisper native backend not built."); }
extern "C" JNIEXPORT void JNICALL Java_com_tankrobot_brain_WhisperNative_nativeFree(JNIEnv*, jclass, jlong) {}
