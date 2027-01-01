// DEST: core/V2PlasTorCore.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Pure part of the Tor tunnel: torrc text and runtime config changes. No Android APIs. */
object V2PlasTorCore {
    /** phone → config → Tor → internet (sites see the Tor country). */
    const val CONFIG_FIRST = "config_first"
    /** phone → Tor → config → internet (sites see the config's country). */
    const val TOR_FIRST = "tor_first"

    /** Bridge choices of the Tor → config mode. */
    const val BRIDGE_AUTO = "auto"
    const val BRIDGE_OBFS4 = "obfs4"
    const val BRIDGE_SNOWFLAKE = "snowflake"
    const val BRIDGE_CUSTOM = "custom"
    const val BRIDGE_NONE = "none"

    /** Public default bridges of the Tor Project, the ones Tor Browser ships with. */
    val BUILT_IN_BRIDGES = listOf(
        "snowflake 192.0.2.3:80 2B280B23E1107BB62ABFC40DDCC8824814F80A72 fingerprint=2B280B23E1107BB62ABFC40DDCC8824814F80A72 url=https://1098762253.rsc.cdn77.org/ fronts=app.datapacket.com,www.datapacket.com ice=stun:stun.epygi.com:3478,stun:stun.uls.co.za:3478,stun:stun.voipgate.com:3478,stun:stun.mixvoip.com:3478,stun:stun.telnyx.com:3478,stun:stun.hot-chilli.net:3478,stun:stun.fitauto.ru:3478,stun:stun.m-online.net:3478 utls-imitate=hellorandomizedalpn",
        "snowflake 192.0.2.4:80 8838024498816A039FCBBAB14E6F40A0843051FA fingerprint=8838024498816A039FCBBAB14E6F40A0843051FA url=https://1098762253.rsc.cdn77.org/ fronts=app.datapacket.com,www.datapacket.com ice=stun:stun.epygi.com:3478,stun:stun.uls.co.za:3478,stun:stun.voipgate.com:3478,stun:stun.mixvoip.com:3478,stun:stun.telnyx.com:3478,stun:stun.hot-chilli.net:3478,stun:stun.fitauto.ru:3478,stun:stun.m-online.net:3478 utls-imitate=hellorandomizedalpn",
        "obfs4 146.57.248.225:22 10A6CD36A537FCE513A322361547444B393989F0 cert=K1gDtDAIcUfeLqbstggjIw2rtgIKqdIhUlHp82XRqNSq/mtAjp1BIC9vHKJ2FAEpGssTPw iat-mode=0",
        "obfs4 209.148.46.65:443 74FAD13168806246602538555B5521A0383A1875 cert=ssH+9rP8dG2NLDN2XuFw63hIO/9MNNinLmxQDpVa+7kTOa9/m+tGWT1SmSYpQ9uTBGa6Hw iat-mode=0",
        "obfs4 45.145.95.6:27015 C5B7CD6946FF10C5B3E89691A7D3F2C122D2117C cert=TD7PbUO0/0k6xYHMPW3vJxICfkMZNdkRrb63Zhl5j9dW3iRGiCx0A7mPhe5T2EDzQ35+Zw iat-mode=0",
        "obfs4 212.83.43.74:443 39562501228A4D5E27FCA4C0C81A01EE23AE3EE4 cert=PBwr+S8JTVZo6MPdHnkTwXJPILWADLqfMGoVvhZClMq/Urndyd42BwX9YFJHZnBB3H0XCw iat-mode=1",
        "obfs4 51.222.13.177:80 5EDAC3B810E12B01F6FD8050D2FD3E277B289A08 cert=2uplIpLQ0q9+0qMFrK5pkaYRDOe460LL9WHBvatgkuRr/SL31wBOEupaMMJ6koRE6Ld0ew iat-mode=0",
        "obfs4 37.218.245.14:38224 D9A82D2F9C2F65A18407B1D2B764F130847F8B5D cert=bjRaMrr1BRiAW8IE9U5z27fQaYgOhX1UCmOpg2pFpoMvo6ZgQMzLsaTzzQNTlm7hNcb+Sg iat-mode=0",
        "obfs4 212.83.43.95:443 BFE712113A72899AD685764B211FACD30FF52C31 cert=ayq0XzCwhpdysn5o0EyDUbmSOx3X/oTEbzDMvczHOdBJKlvIdHHLJGkZARtT4dcBFArPPg iat-mode=1",
        "meek_lite 192.0.2.20:80 url=https://1603026938.rsc.cdn77.org front=www.phpmyadmin.net utls=HelloRandomizedALPN",
    )

    private val bridgeLine =
        Regex("(obfs4|snowflake|meek_lite|webtunnel) \\S+:\\d{1,5}( [0-9A-Fa-f]{40})?( [a-z0-9-]+=[\\x21-\\x7E]+)*")

    /** The usable lines of pasted text; anything else is dropped so it cannot add torrc options. */
    fun parseBridges(text: String): List<String> =
        text.lines().map { it.trim().removePrefix("Bridge ").trim() }.filter { '=' in it && bridgeLine.matches(it) }.distinct()

    fun bridges(choice: String, custom: String): List<String> = when (choice) {
        BRIDGE_OBFS4 -> BUILT_IN_BRIDGES.filter { it.startsWith("obfs4 ") }
        BRIDGE_SNOWFLAKE -> BUILT_IN_BRIDGES.filter { it.startsWith("snowflake ") }
        BRIDGE_CUSTOM -> parseBridges(custom)
        BRIDGE_NONE -> emptyList()
        else -> BUILT_IN_BRIDGES
    }

    private const val RELAY_IN = "v2plas-tor-relay"
    private const val CONFIG_OUT = "v2plas-config"

    /** Exit countries with enough Tor exit relays to be usable; "" lets Tor choose. */
    val COUNTRIES = listOf(
        "" to "خودکار (پیشنهادی)",
        "de" to "🇩🇪 آلمان",
        "nl" to "🇳🇱 هلند",
        "us" to "🇺🇸 آمریکا",
        "fr" to "🇫🇷 فرانسه",
        "gb" to "🇬🇧 انگلیس",
        "se" to "🇸🇪 سوئد",
        "ch" to "🇨🇭 سوئیس",
        "at" to "🇦🇹 اتریش",
        "pl" to "🇵🇱 لهستان",
        "fi" to "🇫🇮 فنلاند",
        "ca" to "🇨🇦 کانادا",
        "no" to "🇳🇴 نروژ",
        "dk" to "🇩🇰 دانمارک",
        "es" to "🇪🇸 اسپانیا",
        "it" to "🇮🇹 ایتالیا",
        "ro" to "🇷🇴 رومانی",
        "cz" to "🇨🇿 چک",
        "lu" to "🇱🇺 لوکزامبورگ",
        "be" to "🇧🇪 بلژیک",
        "bg" to "🇧🇬 بلغارستان",
        "md" to "🇲🇩 مولداوی",
        "ua" to "🇺🇦 اوکراین",
        "lv" to "🇱🇻 لتونی",
        "lt" to "🇱🇹 لیتوانی",
        "is" to "🇮🇸 ایسلند (ممکن است کند باشد)",
        "ee" to "🇪🇪 استونی (ممکن است کند باشد)",
        "hu" to "🇭🇺 مجارستان (ممکن است کند باشد)",
        "sk" to "🇸🇰 اسلواکی (ممکن است کند باشد)",
        "si" to "🇸🇮 اسلوونی (ممکن است کند باشد)",
        "hr" to "🇭🇷 کرواسی (ممکن است کند باشد)",
        "rs" to "🇷🇸 صربستان (ممکن است کند باشد)",
        "gr" to "🇬🇷 یونان (ممکن است کند باشد)",
        "pt" to "🇵🇹 پرتغال (ممکن است کند باشد)",
        "ie" to "🇮🇪 ایرلند (ممکن است کند باشد)",
        "sg" to "🇸🇬 سنگاپور (ممکن است کند باشد)",
        "jp" to "🇯🇵 ژاپن (ممکن است کند باشد)",
        "hk" to "🇭🇰 هنگ‌کنگ (ممکن است کند باشد)",
        "au" to "🇦🇺 استرالیا (ممکن است کند باشد)",
        "br" to "🇧🇷 برزیل (ممکن است کند باشد)",
        "in" to "🇮🇳 هند (ممکن است کند باشد)",
        "za" to "🇿🇦 آفریقای جنوبی (ممکن است کند باشد)",
    )

    fun torrc(
        port: Int,
        relayPort: Int?,
        country: String,
        geoip: String,
        geoip6: String,
        log: String,
        bridges: List<String> = emptyList(),
        transport: String = "",
    ): String =
        buildString {
            if (bridges.isNotEmpty()) {
                appendLine("UseBridges 1")
                appendLine("ClientTransportPlugin obfs4,meek_lite,snowflake,webtunnel exec $transport")
                bridges.forEach { appendLine("Bridge $it") }
            }
            appendLine("SocksPort 127.0.0.1:$port")
            appendLine("HTTPTunnelPort 0")
            appendLine("AvoidDiskWrites 1")
            appendLine("Log notice file $log")
            appendLine("GeoIPFile $geoip")
            appendLine("GeoIPv6File $geoip6")
            if (relayPort != null) appendLine("Socks5Proxy 127.0.0.1:$relayPort")
            if (COUNTRIES.any { it.first == country && country.isNotEmpty() }) {
                appendLine("ExitNodes {$country}")
                appendLine("StrictNodes 1")
            }
        }

    private val bootstrapLine = Regex("Bootstrapped (\\d{1,3})%")

    /** Last bootstrap percentage Tor wrote to its log. */
    fun progress(log: String): Int = bootstrapLine.findAll(log).lastOrNull()?.groupValues?.get(1)?.toInt() ?: 0

    private fun socks(port: Int): JsonObject = JsonParser.parseString(
        """{"tag":"proxy","protocol":"socks","settings":{"address":"127.0.0.1","port":$port}}"""
    ).asJsonObject

    private fun parse(config: String): JsonObject = try {
        JsonParser.parseString(config).asJsonObject
    } catch (e: Exception) {
        fail("ساختار کانفیگ قابل خواندن نیست.")
    }

    private fun proxyIndex(outbounds: JsonArray): Int =
        (0 until outbounds.size()).firstOrNull {
            outbounds[it].asJsonObject.get("tag")?.asString == V2PlasTunnelCore.PROXY_TAG
        } ?: fail("خروجی پراکسی پیدا نشد.")

    /**
     * phone → config → Tor → internet. User traffic goes to Tor's local port, and Tor reaches
     * the network through a private local inbound that leads to the config.
     */
    fun buildConfigFirst(config: String, torPort: Int, relayPort: Int): String {
        val root = parse(config)
        val outbounds = root.getAsJsonArray("outbounds") ?: fail("کانفیگ خروجی ندارد.")
        val index = proxyIndex(outbounds)
        val main = outbounds[index].asJsonObject
        main.addProperty("tag", CONFIG_OUT)
        // "proxy" keeps its place (it is the default route) but now means Tor.
        outbounds.set(index, socks(torPort))
        outbounds.add(main)
        if (outbounds.none { it.asJsonObject.get("tag")?.asString == "block" }) {
            outbounds.add(JsonParser.parseString("""{"tag":"block","protocol":"blackhole"}"""))
        }

        val inbounds = root.getAsJsonArray("inbounds") ?: JsonArray().also { root.add("inbounds", it) }
        inbounds.add(
            JsonParser.parseString(
                """{"tag":"$RELAY_IN","listen":"127.0.0.1","port":$relayPort,"protocol":"socks",""" +
                    """"settings":{"auth":"noauth","udp":false}}"""
            )
        )

        val routing = root.getAsJsonObject("routing") ?: JsonObject().also { root.add("routing", it) }
        val rules = JsonArray()
        rules.add(JsonParser.parseString("""{"type":"field","inboundTag":["$RELAY_IN"],"outboundTag":"$CONFIG_OUT"}"""))
        // Tor carries TCP only: refusing QUIC makes apps fall back to TCP at once.
        rules.add(JsonParser.parseString("""{"type":"field","network":"udp","port":"443","outboundTag":"block"}"""))
        routing.getAsJsonArray("rules")?.forEach { rules.add(it) }
        routing.add("rules", rules)
        dnsOverTcp(root)
        return root.toString()
    }

    /** Plain UDP DNS cannot pass through Tor, so IP-only DNS servers are asked over TCP. */
    private fun dnsOverTcp(root: JsonObject) {
        val servers = root.getAsJsonObject("dns")?.getAsJsonArray("servers") ?: return
        val ipv4 = Regex("(\\d{1,3}\\.){3}\\d{1,3}")
        for (i in 0 until servers.size()) {
            val server = servers[i]
            if (server.isJsonPrimitive) {
                if (ipv4.matches(server.asString)) servers.set(i, com.google.gson.JsonPrimitive("tcp://${server.asString}"))
            } else if (server.isJsonObject) {
                val address = server.asJsonObject.get("address")?.asString ?: continue
                if (ipv4.matches(address)) server.asJsonObject.addProperty("address", "tcp://$address")
            }
        }
    }

    /** phone → Tor → config → internet. The config dials through Tor, so it has to be TCP based. */
    fun buildTorFirst(config: String, torPort: Int, mainHasCustomFinalMask: Boolean, isIp: (String) -> Boolean): String {
        val outbounds = parse(config).getAsJsonArray("outbounds") ?: fail("کانفیگ خروجی ندارد.")
        val protocol = outbounds[proxyIndex(outbounds)].asJsonObject.get("protocol")?.asString
        if (protocol == "wireguard" || protocol == "hysteria") {
            fail("وایرگارد و هیستریا روی UDP هستند و از داخل Tor رد نمی‌شوند؛ حالت «کانفیگ ← Tor» را انتخاب کنید.")
        }
        val helper = JsonObject().apply { add("outbounds", JsonArray().apply { add(socks(torPort)) }) }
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

    private fun fail(message: String): Nothing = throw V2PlasTunnelCore.TunnelException(message)
}
