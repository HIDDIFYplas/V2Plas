// DEST: cpp/V2PlasAetherJni.cpp
#include <jni.h>
#include <cstdint>

extern "C" {
char* aether_version();
char* aether_core_start(const char* arguments);
char* aether_job_poll(std::uint64_t id);
char* aether_job_cancel(std::uint64_t id);
char* aether_job_free(std::uint64_t id);
void aether_string_free(char* value);
}

static jstring take_result(JNIEnv* env, char* value) {
    const char* text = value ? value : "{\"ok\":false,\"error\":\"Aether returned no response\"}";
    jstring result = env->NewStringUTF(text);
    if (value) aether_string_free(value);
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_v2ray_ang_core_V2PlasAetherNative_nativeVersion(JNIEnv* env, jobject) {
    return take_result(env, aether_version());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_v2ray_ang_core_V2PlasAetherNative_nativeStart(JNIEnv* env, jobject, jstring arguments) {
    const char* input = arguments ? env->GetStringUTFChars(arguments, nullptr) : nullptr;
    char* response = aether_core_start(input ? input : "[]");
    if (input) env->ReleaseStringUTFChars(arguments, input);
    return take_result(env, response);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_v2ray_ang_core_V2PlasAetherNative_nativePoll(JNIEnv* env, jobject, jlong job_id) {
    return take_result(env, aether_job_poll(static_cast<std::uint64_t>(job_id)));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_v2ray_ang_core_V2PlasAetherNative_nativeCancel(JNIEnv* env, jobject, jlong job_id) {
    return take_result(env, aether_job_cancel(static_cast<std::uint64_t>(job_id)));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_v2ray_ang_core_V2PlasAetherNative_nativeFree(JNIEnv* env, jobject, jlong job_id) {
    return take_result(env, aether_job_free(static_cast<std::uint64_t>(job_id)));
}
