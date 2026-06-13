/**
 * gguf_inference.cpp - Stub version (llama.cpp not available)
 * 
 * When llama.cpp source is not available, this stub provides
 * minimal JNI interfaces so the app can compile and fall back
 * to cloud LLM inference.
 */

#include <android/log.h>
#include <jni.h>
#include <string>

#define LOG_TAG "AGI-GGUF-STUB"
#define LOGi(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGw(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGe(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

extern "C" {

JNIEXPORT jint JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_initNative(
        JNIEnv *env, jobject thiz) {
    LOGw("GgufLlmEngine: llama.cpp not available, using cloud fallback");
    return -1;
}

JNIEXPORT jint JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_loadModelNative(
        JNIEnv *env, jobject thiz, jstring modelPath) {
    LOGw("GgufLlmEngine: model loading disabled (no llama.cpp)");
    return -1;
}

JNIEXPORT jstring JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_generateTokenNative(
        JNIEnv *env, jobject thiz, jstring prompt) {
    return env->NewStringUTF("[Local GGUF not available. Using cloud model.]");
}

JNIEXPORT void JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_processSystemPromptNative(
        JNIEnv *env, jobject thiz, jstring prompt) {
    // no-op
}

JNIEXPORT void JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_resetStatesNative(
        JNIEnv *env, jobject thiz, jboolean clearKv) {
    // no-op
}

JNIEXPORT void JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_releaseNative(
        JNIEnv *env, jobject thiz) {
    // no-op
}

JNIEXPORT jint JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_getContextSizeNative(
        JNIEnv *env, jobject thiz) {
    return 0;
}

JNIEXPORT jstring JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_getModelInfoNative(
        JNIEnv *env, jobject thiz) {
    return env->NewStringUTF("GGUF engine not available (llama.cpp source missing)");
}

JNIEXPORT jintArray JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_tokenizeNative(
        JNIEnv *env, jobject thiz, jstring text) {
    // Return empty array
    return env->NewIntArray(0);
}

JNIEXPORT jstring JNICALL
Java_ai_frankenai_nativeapp_llm_local_GgufLlmEngine_detokenizeNative(
        JNIEnv *env, jobject thiz, jintArray tokens) {
    return env->NewStringUTF("");
}

} // extern "C"
