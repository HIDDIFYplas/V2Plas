// DEST: core/V2PlasRouterCore.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Pure part of "V2 Plas smart route": route description, config rewrite and search order.
 * Chain and clean IP rewrites are delegated to [V2PlasTunnelCore] unchanged.
 */
object V2PlasRouterCore {
    enum class Kind { DIRECT, FRAGMENT, CLEAN_IP, HELPER }

    /** [fragment] 0 = none, otherwise a preset. It applies to the hop that reaches the network. */
    data class Route(val kind: Kind, val fragment: Int = 0, val ip: String = "", val helper: String = "") {
        fun encode(): String = listOf(kind.name, fragment.toString(), ip, helper).joinToString("|")

        companion object {
            fun decode(text: String): Route? {
                val parts = text.split('|')
                if (parts.size != 4) return null
                val kind = Kind.values().firstOrNull { it.name == parts[0] } ?: return null
                return Route(kind, parts[1].toIntOrNull() ?: 0, parts[2], parts[3])
            }
        }
    }

    val FRAGMENT_PRESETS = listOf(1, 2)
    private const val HELPER_BATCH = 5
    private const val IP_BATCH = 4
    private const val FRAGMENT_IPS = 4
    private val notFragmentable = setOf("kcp", "mkcp", "quic", "hysteria")

    fun compose(
        route: Route,
        mainConfig: String,
        helperConfig: String?,
        mainHasCustomFinalMask: Boolean,
        helperHasCustomFinalMask: Boolean,
        isIp: (String) -> Boolean,
    ): String {
        val config = when (route.kind) {
            Kind.DIRECT, Kind.FRAGMENT -> mainConfig
            Kind.CLEAN_IP -> V2PlasTunnelCore.build(
                V2PlasTunnelCore.Request(V2PlasTunnelCore.Mode.CLEAN_IP, mainConfig, cleanIp = route.ip), isIp,
            )
            Kind.HELPER -> V2PlasTunnelCore.build(
                V2PlasTunnelCore.Request(
                    mode = V2PlasTunnelCore.Mode.CHAIN,
                    mainConfig = mainConfig,
                    secondConfig = helperConfig,
                    mainHasCustomFinalMask = mainHasCustomFinalMask,
                    secondHasCustomFinalMask = helperHasCustomFinalMask,
                ),
                isIp,
            )
        }
        if (route.fragment == 0) return config
        val tag = if (route.kind == Kind.HELPER) V2PlasTunnelCore.HOP_TAG else V2PlasTunnelCore.PROXY_TAG
        return fragment(config, tag, route.fragment)
            ?: throw V2PlasTunnelCore.TunnelException("Fragment روی این کانفیگ قابل استفاده نیست.")
    }

    /** Adds a TCP fragment mask to the outbound [tag]; null when it cannot apply. */
    fun fragment(config: String, tag: String, preset: Int): String? {
        val root = try {
            JsonParser.parseString(config).asJsonObject
        } catch (e: Exception) {
            return null
        }
        val outbound = root.getAsJsonArray("outbounds")?.map { it.asJsonObject }
            ?.firstOrNull { it.text("tag") == tag } ?: return null
        if (outbound.text("protocol") in setOf("wireguard", "hysteria")) return null
        val stream = outbound.child("streamSettings") ?: return null
        val security = stream.text("security")
        if (security != "tls" && security != "reality") return null
        if (stream.text("network") in notFragmentable) return null
        if (stream.child("sockopt")?.text("dialerProxy").orEmpty().isNotEmpty()) return null

        val mask = stream.child("finalmask") ?: JsonObject().also { stream.add("finalmask", it) }
        val current = mask.get("tcp")?.takeIf { it.isJsonArray }?.asJsonArray
        // Never drop a mask that the server expects (custom obfuscation).
        if (current != null && current.any { it.asJsonObject.text("type") != "fragment" }) return null

        val settings = JsonObject().apply {
            if (preset == 1) {
                addProperty("packets", if (security == "reality") "1-3" else "tlshello")
                addProperty("length", "50-100")
                addProperty("delay", "10-20")
                addProperty("maxSplit", "10")
            } else {
                addProperty("packets", "1-3")
                addProperty("length", "10-20")
                addProperty("delay", "10-20")
            }
        }
        mask.add("tcp", JsonArray().apply {
            add(JsonObject().apply {
                addProperty("type", "fragment")
                add("settings", settings)
            })
        })
        return root.toString()
    }

    class Options(val direct: Boolean, val fragment: Boolean, val cleanIp: Boolean, val helper: Boolean)

    /** What the search needs from the app. [delays] tests routes in parallel; -1 means failed. */
    interface Probe {
        suspend fun delays(routes: List<Route>): List<Long>
        suspend fun ipCandidates(): List<String>
        fun helpers(): List<String>
        /** Which helpers reach the internet on their own, with the fragment preset each one needed. */
        suspend fun healthy(helpers: List<String>, fragment: Int): List<String>
        fun tried(route: Route, delay: Long)
        fun stage(message: String)
    }

    class Found(val route: Route, val delay: Long)

    /** Cheapest routes first; stops at the first stage that really passes traffic. */
    suspend fun search(options: Options, previous: Route?, probe: Probe): Found? {
        val done = mutableSetOf<Route>()

        suspend fun best(routes: List<Route>): Found? {
            val fresh = routes.filter(done::add)
            if (fresh.isEmpty()) return null
            currentCoroutineContext().ensureActive()
            val delays = probe.delays(fresh)
            currentCoroutineContext().ensureActive()
            fresh.forEachIndexed { index, route -> probe.tried(route, delays[index]) }
            return fresh.indices.filter { delays[it] >= 0 }.minByOrNull { delays[it] }
                ?.let { Found(fresh[it], delays[it]) }
        }

        fun allowed(route: Route): Boolean = when (route.kind) {
            Kind.DIRECT -> options.direct
            Kind.FRAGMENT -> options.fragment
            Kind.CLEAN_IP -> options.cleanIp && (route.fragment == 0 || options.fragment)
            Kind.HELPER -> options.helper && (route.fragment == 0 || options.fragment)
        }

        if (previous != null && allowed(previous)) {
            probe.stage("امتحان مسیر موفق قبلی…")
            best(listOf(previous))?.let { return it }
        }
        if (options.direct) {
            probe.stage("امتحان اتصال مستقیم…")
            best(listOf(Route(Kind.DIRECT)))?.let { return it }
        }
        if (options.fragment) {
            probe.stage("امتحان Fragment…")
            for (preset in FRAGMENT_PRESETS) best(listOf(Route(Kind.FRAGMENT, preset)))?.let { return it }
        }
        if (options.cleanIp) {
            probe.stage("پیدا کردن IP تمیز…")
            val ips = probe.ipCandidates()
            val total = ips.size
            var count = 0
            for (batch in ips.chunked(IP_BATCH)) {
                count += batch.size
                probe.stage("تست IP تمیز · $count از $total")
                best(batch.map { Route(Kind.CLEAN_IP, ip = it) })?.let { return it }
            }
            if (options.fragment && ips.isNotEmpty()) {
                probe.stage("تست IP تمیز همراه Fragment…")
                best(ips.take(FRAGMENT_IPS).map { Route(Kind.CLEAN_IP, 1, ip = it) })?.let { return it }
            }
        }
        if (options.helper) {
            val helpers = probe.helpers()
            val presets = if (options.fragment) listOf(0, 1) else listOf(0)
            var remaining = helpers
            for (preset in presets) {
                var count = 0
                val total = remaining.size
                val unhealthy = mutableListOf<String>()
                for (batch in remaining.chunked(HELPER_BATCH)) {
                    count += batch.size
                    probe.stage(
                        (if (preset == 0) "بررسی کانفیگ‌های کمکی" else "کانفیگ‌های کمکی با Fragment") +
                            " · $count از $total"
                    )
                    currentCoroutineContext().ensureActive()
                    val healthy = probe.healthy(batch, preset)
                    unhealthy += batch - healthy.toSet()
                    if (healthy.isEmpty()) continue
                    probe.stage("تونل کردن از مسیر کانفیگ سالم…")
                    best(healthy.map { Route(Kind.HELPER, preset, helper = it) })?.let { return it }
                }
                remaining = unhealthy
            }
        }
        return null
    }

    private fun JsonObject.child(name: String): JsonObject? =
        get(name)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.text(name: String): String =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
}
