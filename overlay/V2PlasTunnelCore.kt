// DEST: core/V2PlasTunnelCore.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Pure config transformation for "V2 Plas tunnel" (no Android APIs, so it is unit testable).
 * It only edits the runtime JSON; saved profiles are never touched.
 */
object V2PlasTunnelCore {
    const val PROXY_TAG = "proxy"
    const val HOP_TAG = "v2plas-hop"

    enum class Mode { CLEAN_IP, CHAIN, CHAIN_REVERSED }

    class TunnelException(message: String) : Exception(message)

    class Request(
        val mode: Mode,
        val mainConfig: String,
        val secondConfig: String? = null,
        /** Edge IP for the hop that dials the internet directly; null keeps the real address. */
        val cleanIp: String? = null,
        val mainHasCustomFinalMask: Boolean = false,
        val secondHasCustomFinalMask: Boolean = false,
    )

    private val ipProtocols = setOf("vless", "vmess", "trojan")
    private val chainProtocols =
        setOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard", "hysteria")
    /** Protocols whose own transport is UDP (Hysteria2 is built as "hysteria"). */
    private val udpProtocols = setOf("wireguard", "hysteria")
    private const val VISION = "xtls-rprx-vision"
    private val cdnTransports = setOf("ws", "httpupgrade", "xhttp", "splithttp", "grpc", "h2", "http")
    private val udpTransports = setOf("kcp", "mkcp", "quic", "hysteria")

    fun build(request: Request, isIp: (String) -> Boolean): String {
        val root = parse(request.mainConfig)
        val outbounds = root.getAsJsonArray("outbounds") ?: fail("کانفیگ خروجی ندارد.")
        val index = proxyIndex(root)
        val main = outbounds[index].asJsonObject

        if (request.mode == Mode.CLEAN_IP) {
            val ip = request.cleanIp ?: fail("هنوز IP تمیزی انتخاب نشده است.")
            applyIp(main, ip, isIp)
            return root.toString()
        }

        val secondRoot = parse(request.secondConfig ?: fail("کانفیگ دوم انتخاب نشده است."))
        val second = secondRoot.getAsJsonArray("outbounds")!![proxyIndex(secondRoot)].asJsonObject
        checkChainable(main, "کانفیگ اصلی")
        checkChainable(second, "کانفیگ دوم")
        // The second config's DNS hosts are not carried over, so it must not depend on them.
        stripResolver(second)

        val reversed = request.mode == Mode.CHAIN_REVERSED
        val outer = if (reversed) main else second
        val inner = if (reversed) second else main
        val innerName = if (reversed) "کانفیگ دوم" else "کانفیگ اصلی"

        val udpInner = inner.text("protocol") in udpProtocols
        if (udpInner) checkCarriesUdp(outer) else checkInner(inner, innerName)
        request.cleanIp?.let { applyIp(outer, it, isIp) }

        // The exit keeps the "proxy" tag so routing and DNS rules keep pointing at it.
        inner.addProperty("tag", PROXY_TAG)
        outer.addProperty("tag", HOP_TAG)
        val sockopt = inner.childOrCreate("streamSettings").childOrCreate("sockopt")
        sockopt.addProperty("dialerProxy", HOP_TAG)
        stripResolver(inner)
        val innerHasCustomMask = if (reversed) request.secondHasCustomFinalMask else request.mainHasCustomFinalMask
        // Automatic fragment/noise belongs to the hop that reaches the network, not to the inner one.
        // For WireGuard and Hysteria the mask is part of the protocol (obfuscation), so it stays.
        if (!innerHasCustomMask && !udpInner) inner.child("streamSettings")?.remove("finalmask")

        outbounds.set(index, inner)
        outbounds.add(outer)
        return root.toString()
    }

    private fun parse(config: String): JsonObject = try {
        JsonParser.parseString(config).asJsonObject
    } catch (e: Exception) {
        fail("ساختار کانفیگ قابل خواندن نیست.")
    }

    private fun proxyIndex(root: JsonObject): Int {
        val outbounds = root.getAsJsonArray("outbounds") ?: fail("کانفیگ خروجی ندارد.")
        val objects = outbounds.map { it.asJsonObject }
        var index = objects.indexOfFirst { it.text("tag") == PROXY_TAG }
        if (index < 0) index = objects.indexOfFirst { it.text("protocol") in chainProtocols }
        if (index < 0) fail("خروجی پراکسی پیدا نشد.")
        return index
    }

    private fun isChained(outbound: JsonObject): Boolean =
        outbound.has("proxySettings") ||
            outbound.child("streamSettings")?.child("sockopt")?.text("dialerProxy").orEmpty().isNotEmpty()

    private fun checkChainable(outbound: JsonObject, name: String) {
        if (outbound.text("protocol") !in chainProtocols) {
            fail("$name در زنجیره پشتیبانی نمی‌شود.")
        }
        if (isChained(outbound)) fail("$name خودش زنجیره‌ای است.")
    }

    /** The outer hop has to relay UDP for a WireGuard or Hysteria inner tunnel. */
    private fun checkCarriesUdp(outer: JsonObject) {
        if (outer.text("protocol") == "http") fail("پروکسی HTTP نمی‌تواند UDP وایرگارد یا هیستریا را عبور دهد.")
        // Plain Vision refuses UDP/443, which Hysteria and many WireGuard endpoints use.
        // The "-udp443" variant is a client-only switch; the server keeps the same flow.
        val settings = outer.child("settings") ?: return
        val user = if (settings.has("flow")) settings else
            settings.getAsJsonArray("vnext")?.get(0)?.asJsonObject?.getAsJsonArray("users")?.get(0)?.asJsonObject
        if (user?.text("flow") == VISION) user.addProperty("flow", "$VISION-udp443")
    }

    private fun checkInner(outbound: JsonObject, name: String) {
        val stream = outbound.child("streamSettings") ?: return
        val alpn = stream.child("tlsSettings")?.get("alpn")?.takeIf { it.isJsonArray }?.asJsonArray
        val quicOnly = alpn != null && alpn.size() == 1 && alpn[0].asString == "h3"
        if (stream.text("network") in udpTransports || quicOnly) {
            fail("$name روی UDP است و نمی‌تواند تونل داخلی باشد.")
        }
    }

    private fun stripResolver(outbound: JsonObject) {
        outbound.child("streamSettings")?.child("sockopt")?.let {
            it.remove("domainStrategy")
            it.remove("happyEyeballs")
        }
    }

    /** Dials [ip] while SNI and Host keep naming the original server. */
    private fun applyIp(outbound: JsonObject, ip: String, isIp: (String) -> Boolean) {
        if (outbound.text("protocol") !in ipProtocols) fail("IP تمیز فقط برای VLESS، VMess و Trojan است.")
        if (isChained(outbound)) fail("IP تمیز روی کانفیگ زنجیره‌ای اعمال نمی‌شود.")
        val stream = outbound.child("streamSettings") ?: fail("کانفیگ TLS ندارد.")
        if (stream.text("security") != "tls") fail("IP تمیز فقط برای کانفیگ TLS است (REALITY نه).")
        val network = stream.text("network")
        if (network !in cdnTransports) fail("IP تمیز فقط برای WS، XHTTP، gRPC و HTTPUpgrade است.")

        // Flat form (built by the app) or vnext/servers form (custom JSON).
        val settings = outbound.child("settings") ?: fail("آدرس سرور پیدا نشد.")
        val target = if (settings.has("address")) settings else
            (settings.getAsJsonArray("vnext") ?: settings.getAsJsonArray("servers"))
                ?.takeIf { it.size() == 1 }?.get(0)?.asJsonObject ?: fail("آدرس سرور پیدا نشد.")
        val original = target.text("address")
        if (original.isEmpty()) fail("آدرس سرور پیدا نشد.")
        val domain = original.takeIf { !isIp(it) && it.contains('.') }

        val tls = stream.childOrCreate("tlsSettings")
        val serverName = tls.text("serverName").ifEmpty { domain.orEmpty() }
        if (serverName.isEmpty()) fail("کانفیگ SNI یا دامنه ندارد.")
        tls.addProperty("serverName", serverName)
        val host = domain ?: serverName

        when (network) {
            "ws", "httpupgrade", "xhttp", "splithttp" -> {
                val transport = stream.childOrCreate("${network}Settings")
                val headerHost = transport.child("headers")?.text("Host").orEmpty()
                if (transport.text("host").isEmpty() && headerHost.isEmpty()) transport.addProperty("host", host)
            }
            "grpc" -> {
                val grpc = stream.childOrCreate("grpcSettings")
                if (grpc.text("authority").isEmpty()) grpc.addProperty("authority", host)
            }
        }
        target.addProperty("address", ip)
        stripResolver(outbound)
    }

    private fun fail(message: String): Nothing = throw TunnelException(message)

    private fun JsonObject.child(name: String): JsonObject? =
        get(name)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.childOrCreate(name: String): JsonObject =
        child(name) ?: JsonObject().also { add(name, it) }

    private fun JsonObject.text(name: String): String =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
}
