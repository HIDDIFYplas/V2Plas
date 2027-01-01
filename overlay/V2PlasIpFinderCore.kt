// DEST: core/V2PlasIpFinderCore.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import com.google.gson.JsonParser

/** Pure helpers of the automatic IP finder (unit testable). */
object V2PlasIpFinderCore {
    private val ipv4 = Regex("^(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}$")
    private val neighbourOffsets = intArrayOf(1, 65, 129, 193, 10, 100, 200)

    /** Rejects private and reserved ranges, which is what a poisoned DNS answer usually is. */
    fun isPublicIpv4(ip: String): Boolean {
        if (!ipv4.matches(ip)) return false
        val (a, b) = ip.split('.').map { it.toInt() }
        return !(a == 0 || a == 10 || a == 127 || a >= 224 || (a == 100 && b in 64..127) ||
            (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168))
    }

    /** A records of a DNS-over-HTTPS JSON answer. */
    fun parseDohAnswer(body: String?): List<String> = try {
        JsonParser.parseString(body).asJsonObject.getAsJsonArray("Answer")
            ?.map { it.asJsonObject }
            ?.filter { it.get("type")?.asInt == 1 }
            ?.mapNotNull { it.get("data")?.asString }
            ?.filter(::isPublicIpv4)
            .orEmpty()
    } catch (e: Exception) {
        emptyList()
    }

    /** The domain's own addresses first, then neighbours from the same /24 ranges. */
    fun candidates(resolved: List<String>, limit: Int): List<String> {
        val own = resolved.filter(::isPublicIpv4).distinct()
        val prefixes = own.map { it.substringBeforeLast('.') }.distinct()
        val neighbours = neighbourOffsets.flatMap { last -> prefixes.map { "$it.$last" } }
        return (own + neighbours).distinct().take(limit)
    }
}
