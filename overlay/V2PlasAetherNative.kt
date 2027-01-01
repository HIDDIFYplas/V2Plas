// DEST: core/V2PlasAetherNative.kt
package com.v2ray.ang.core

import com.google.gson.JsonParser

/** JNI bridge to Aether's official C ABI; the engine is linked into this app, not spawned. */
internal object V2PlasAetherNative {
    private val loaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("v2plas_aether_jni")
            true
        }.getOrDefault(false)
    }

    private external fun nativeVersion(): String
    external fun nativeStart(argumentsJson: String): String
    external fun nativePoll(jobId: Long): String
    external fun nativeCancel(jobId: Long): String
    external fun nativeFree(jobId: Long): String

    fun available(): Boolean {
        if (!loaded) return false
        return runCatching {
            val response = JsonParser.parseString(nativeVersion()).asJsonObject
            response.get("ok")?.asBoolean == true &&
                response.get("version")?.asString == "2.5.0"
        }.getOrDefault(false)
    }
}
