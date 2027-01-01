// DEST: core/V2PlasAetherCore.kt
package com.v2ray.ang.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Aether's engine settings and the V2 Plas runtime-chain adapter. */
object V2PlasAetherCore {
    const val MASQUE = "masque"
    const val MASQUE_H2 = "masque-h2"
    const val WIREGUARD = "wg"
    const val GOOL = "gool"
    const val GOOL_H2 = "gool-h2"
    const val GOOL_CLASSIC = "gool-classic"
    const val MIM = "mim"
    const val MIM_H2 = "mim-h2"

    const val WITH_CONFIG = "with_config"
    const val ONLY_AETHER = "only_aether"
    const val OFF = "off"
    const val CHAIN = "chain"
    const val REVERSE = "reverse"
    const val ONLY = "only"

    val PROTOCOLS = listOf(MASQUE, MASQUE_H2, WIREGUARD, GOOL, GOOL_H2, GOOL_CLASSIC, MIM, MIM_H2)
    fun normalizeMode(value: String?): String = value?.trim()?.lowercase()?.takeIf { it == ONLY_AETHER } ?: WITH_CONFIG
    fun normalizeServiceMode(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in listOf(OFF, CHAIN, REVERSE, ONLY) } ?: OFF
    fun normalizePsiphonMode(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in listOf("auto", "cdn", "direct") } ?: "auto"
    val SCANS = listOf("turbo", "balanced", "thorough", "verified", "ironclad")
    val NOIZE_PROFILES = listOf("off", "light", "firewall", "balanced", "gfw", "aggressive")
    val IP_MODES = listOf("v4", "v6", "both")
    val NAT64_MODES = listOf("auto", "NL", "GB", "FI", "US", "off")

    fun normalizeProtocol(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in PROTOCOLS } ?: MASQUE
    fun normalizeScan(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in SCANS } ?: "balanced"
    fun normalizeNoize(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in NOIZE_PROFILES } ?: "balanced"
    fun normalizeIpMode(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in IP_MODES } ?: "v4"
    fun normalizeNat64(value: String?): String {
        val raw = value?.trim().orEmpty()
        return when (raw.lowercase()) {
            "auto" -> "auto"
            "off" -> "off"
            else -> raw.uppercase().takeIf { it in NAT64_MODES } ?: "auto"
        }
    }

    /** Accepts a single number or a bounded range, keeping user input safe for the CLI parser. */
    fun normalizeRange(value: String?, fallback: String): String {
        val raw = value?.trim().orEmpty()
        if (!raw.matches(Regex("[0-9]{1,4}(-[0-9]{1,4})?"))) return fallback
        val parts = raw.split('-').mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty() || parts.any { it !in 1..4096 }) return fallback
        if (parts.size == 2 && parts[0] > parts[1]) return fallback
        return raw
    }

    fun arguments(
        protocol: String,
        scan: String,
        noize: String,
        ipMode: String,
        fragment: Boolean,
        fragmentSize: String,
        fragmentDelay: String,
        quickReconnect: Boolean,
        ech: Boolean,
        tlsVerify: Boolean,
        nat64: String,
        socksPort: Int,
        configPath: String,
        routeBlock: String,
        routeDirect: String,
        mode: String = WITH_CONFIG,
        torMode: String = OFF,
        torBridgeMode: String = "auto",
        torBridgeFilePath: String = "",
        torRelayMode: String = "auto",
        torRelayPorts: String = "web",
        psiphonMode: String = OFF,
        psiphonShape: String = "auto",
        psiphonRegion: String = "",
        psiphonServerEntriesPath: String = "",
        nativeLibDir: String = "",
    ): List<String> {
        val selectedProtocol = normalizeProtocol(protocol)
        val args = mutableListOf("--bind", "127.0.0.1:$socksPort", "--config", configPath)
        if (nativeLibDir.isNotBlank()) args += listOf("--native-lib-dir", nativeLibDir, "--tor-pt-dir", nativeLibDir)
        when (selectedProtocol) {
            MASQUE -> args += listOf("--masque", "--h3")
            MASQUE_H2 -> args += listOf("--masque", "--h2")
            WIREGUARD -> args += "--wg"
            GOOL -> args += listOf("--gool", "--h3")
            GOOL_H2 -> args += listOf("--gool", "--h2")
            GOOL_CLASSIC -> args += "--gool-classic"
            MIM -> args += listOf("--mim", "--h3")
            MIM_H2 -> args += listOf("--mim", "--h2")
        }
        args += listOf("--scan", normalizeScan(scan), "--noize", normalizeNoize(noize), "--ip", normalizeIpMode(ipMode))
        if (quickReconnect) args += "--quick-reconnect" else args += "--no-quick-reconnect"
        if (ech && selectedProtocol != WIREGUARD && selectedProtocol != GOOL_CLASSIC) args += listOf("--ech", "auto")
        if (tlsVerify) args += "--tls-verify"
        if (selectedProtocol == GOOL || selectedProtocol == GOOL_H2) args += listOf("--nat64", normalizeNat64(nat64))
        if (selectedProtocol in listOf(MASQUE_H2, GOOL_H2, MIM_H2) && fragment) {
            args += listOf(
                "--fragment",
                "--fragment-size", normalizeRange(fragmentSize, "8-16"),
                "--fragment-delay", normalizeRange(fragmentDelay, "2-10"),
            )
        }
        val blocked = routeBlock.split(Regex("[,;\\s]+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val direct = routeDirect.split(Regex("[,;\\s]+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (blocked.isNotEmpty()) args += listOf("--route-block", blocked.joinToString(","))
        if (direct.isNotEmpty()) args += listOf("--route-direct", direct.joinToString(","))

        val tor = normalizeServiceMode(torMode)
        val psiphon = normalizeServiceMode(psiphonMode)
        if (tor == ONLY && psiphon != OFF || psiphon == ONLY && tor != OFF) {
            throw IllegalArgumentException("حالت مستقل Tor یا Psiphon را نمی‌توان هم‌زمان با سرویس دیگر فعال کرد.")
        }
        if (tor == REVERSE && psiphon == REVERSE) {
            throw IllegalArgumentException("Tor و Psiphon نمی‌توانند هم‌زمان حامل معکوس تونل باشند.")
        }
        when (tor) {
            CHAIN -> args += "--tor"
            REVERSE -> args += "--tor-reverse"
            ONLY -> args += "--tor-only"
        }
        if (tor != OFF) {
            val relayMode = torRelayMode.trim().lowercase().takeIf { it in listOf("auto", "only", "off") } ?: "auto"
            val relayPorts = torRelayPorts.trim().lowercase().takeIf { it in listOf("web", "any") } ?: "web"
            args += listOf("--tor-relays", relayMode, "--tor-relay-ports", relayPorts)
            when (torBridgeMode.trim().lowercase()) {
                "none" -> args += "--no-tor-bridges"
                "custom" -> {
                    if (torBridgeFilePath.isBlank()) throw IllegalArgumentException("فایل پل‌های سفارشی Tor خالی است.")
                    args += listOf("--tor-bridge-file", torBridgeFilePath)
                }
                else -> args += "--tor-bridges"
            }
        }
        when (psiphon) {
            CHAIN -> args += "--psiphon"
            REVERSE -> args += "--psiphon-reverse"
            ONLY -> args += "--psiphon-only"
        }
        if (psiphon != OFF) {
            args += listOf("--psiphon-mode", normalizePsiphonMode(psiphonShape))
            val region = psiphonRegion.trim().uppercase()
            if (region.isNotEmpty()) {
                require(region.matches(Regex("[A-Z]{2}"))) { "کد کشور Psiphon باید دو حرف انگلیسی باشد." }
                args += listOf("--psiphon-region", region)
            }
            if (psiphonServerEntriesPath.isNotBlank()) args += listOf("--psiphon-server-entries", psiphonServerEntriesPath)
        }
        return args
    }

    private fun socksOutbound(port: Int): JsonObject = JsonParser.parseString(
        """{"protocol":"socks","settings":{"address":"127.0.0.1","port":$port}}"""
    ).asJsonObject.apply { addProperty("tag", V2PlasTunnelCore.HOP_TAG) }

    /** Uses Aether as the only remote transport; the selected profile is not used as an exit. */
    fun buildOnly(config: String, port: Int): String {
        val root = try { JsonParser.parseString(config).asJsonObject } catch (_: Exception) {
            throw V2PlasTunnelCore.TunnelException("ساختار تنظیمات پایهٔ VPN قابل خواندن نیست.")
        }
        val outbounds = root.getAsJsonArray("outbounds")
            ?: throw V2PlasTunnelCore.TunnelException("کانفیگ خروجی ندارد.")
        val index = (0 until outbounds.size()).firstOrNull {
            outbounds[it].isJsonObject && outbounds[it].asJsonObject.get("tag")?.asString == V2PlasTunnelCore.PROXY_TAG
        } ?: (0 until outbounds.size()).firstOrNull {
            outbounds[it].isJsonObject && outbounds[it].asJsonObject.get("protocol")?.asString in
                setOf("vless", "vmess", "trojan", "socks", "http", "shadowsocks", "wireguard", "hysteria")
        } ?: throw V2PlasTunnelCore.TunnelException("خروجی پراکسی پایه برای حالت فقط Aether پیدا نشد.")
        val old = outbounds[index].asJsonObject
        val tag = old.get("tag")?.asString?.takeIf { it.isNotBlank() } ?: V2PlasTunnelCore.PROXY_TAG
        val socks = socksOutbound(port).apply { addProperty("tag", tag) }
        outbounds.set(index, socks)
        return root.toString()
    }

    /** Chains the selected V2 Plas profile through Aether's local SOCKS transport. */
    fun build(config: String, port: Int, mainHasCustomFinalMask: Boolean, isIp: (String) -> Boolean): String {
        val helper = JsonObject().apply {
            add("outbounds", com.google.gson.JsonArray().apply { add(socksOutbound(port)) })
        }
        return V2PlasTunnelCore.build(
            V2PlasTunnelCore.Request(
                mode = V2PlasTunnelCore.Mode.CHAIN,
                mainConfig = config,
                secondConfig = helper.toString(),
                mainHasCustomFinalMask = mainHasCustomFinalMask,
            ),
            isIp,
        )
    }
}
