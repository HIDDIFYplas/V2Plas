// DEST: core/V2PlasAether.kt
package com.v2ray.ang.core

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.tencent.mmkv.MMKV
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Aether engine lifecycle inside the V2 Plas VPN process.
 * The official Aether C ABI is linked as a native library; no Aether executable or app is spawned.
 * Its local SOCKS endpoint either carries the selected V2 Plas profile or serves as the only outbound.
 */
object V2PlasAether {
    private val store by lazy { MMKV.mmkvWithID("v2plas_aether", MMKV.MULTI_PROCESS_MODE) }
    private val gson = Gson()

    var enabled: Boolean
        get() = store.decodeBool("enabled", false)
        set(value) { store.encode("enabled", value) }
    var mode: String
        get() = store.decodeString("mode") ?: V2PlasAetherCore.WITH_CONFIG
        set(value) { store.encode("mode", V2PlasAetherCore.normalizeMode(value)) }
    var torMode: String
        get() = store.decodeString("tor_mode") ?: V2PlasAetherCore.OFF
        set(value) { store.encode("tor_mode", V2PlasAetherCore.normalizeServiceMode(value)) }
    var torRelayMode: String
        get() = store.decodeString("tor_relay_mode") ?: "auto"
        set(value) { store.encode("tor_relay_mode", value.takeIf { it in listOf("auto", "only", "off") } ?: "auto") }
    var torRelayPorts: String
        get() = store.decodeString("tor_relay_ports") ?: "web"
        set(value) { store.encode("tor_relay_ports", value.takeIf { it in listOf("web", "any") } ?: "web") }
    var torBridgeMode: String
        get() = store.decodeString("tor_bridge_mode") ?: "auto"
        set(value) { store.encode("tor_bridge_mode", value.takeIf { it in listOf("auto", "none", "custom") } ?: "auto") }
    var torBridges: String
        get() = store.decodeString("tor_bridges").orEmpty()
        set(value) { store.encode("tor_bridges", value.take(16_384)) }
    var psiphonMode: String
        get() = store.decodeString("psiphon_mode") ?: V2PlasAetherCore.OFF
        set(value) { store.encode("psiphon_mode", V2PlasAetherCore.normalizeServiceMode(value)) }
    var psiphonShape: String
        get() = store.decodeString("psiphon_shape") ?: "auto"
        set(value) { store.encode("psiphon_shape", V2PlasAetherCore.normalizePsiphonMode(value)) }
    var psiphonRegion: String
        get() = store.decodeString("psiphon_region").orEmpty()
        set(value) { store.encode("psiphon_region", value.trim().uppercase().take(2)) }
    var psiphonServerEntries: String
        get() = store.decodeString("psiphon_server_entries").orEmpty()
        set(value) { store.encode("psiphon_server_entries", value.take(65_536)) }

    var protocol: String
        get() = store.decodeString("protocol") ?: V2PlasAetherCore.MASQUE
        set(value) { store.encode("protocol", V2PlasAetherCore.normalizeProtocol(value)) }
    var scan: String
        get() = store.decodeString("scan") ?: "balanced"
        set(value) { store.encode("scan", V2PlasAetherCore.normalizeScan(value)) }
    var noize: String
        get() = store.decodeString("noize") ?: "balanced"
        set(value) { store.encode("noize", V2PlasAetherCore.normalizeNoize(value)) }
    var ipMode: String
        get() = store.decodeString("ip_mode") ?: "v4"
        set(value) { store.encode("ip_mode", V2PlasAetherCore.normalizeIpMode(value)) }
    var quickReconnect: Boolean
        get() = store.decodeBool("quick_reconnect", true)
        set(value) { store.encode("quick_reconnect", value) }
    var echEnabled: Boolean
        get() = store.decodeBool("ech_enabled", false)
        set(value) { store.encode("ech_enabled", value) }
    var tlsVerify: Boolean
        get() = store.decodeBool("tls_verify", false)
        set(value) { store.encode("tls_verify", value) }
    var nat64Mode: String
        get() = store.decodeString("nat64_mode") ?: "auto"
        set(value) { store.encode("nat64_mode", V2PlasAetherCore.normalizeNat64(value)) }
    var fragment: Boolean
        get() = store.decodeBool("fragment", true)
        set(value) { store.encode("fragment", value) }
    var fragmentSize: String
        get() = store.decodeString("fragment_size") ?: "8-16"
        set(value) { store.encode("fragment_size", V2PlasAetherCore.normalizeRange(value, "8-16")) }
    var fragmentDelay: String
        get() = store.decodeString("fragment_delay") ?: "2-10"
        set(value) { store.encode("fragment_delay", V2PlasAetherCore.normalizeRange(value, "2-10")) }
    var routeBlock: String
        get() = store.decodeString("route_block").orEmpty()
        set(value) { store.encode("route_block", value.take(4096)) }
    var routeDirect: String
        get() = store.decodeString("route_direct").orEmpty()
        set(value) { store.encode("route_direct", value.take(4096)) }

    /** App-side lifecycle events; the upstream C ABI currently exposes job state, not log callbacks. */
    var lastLog: String
        get() = store.decodeString("events").orEmpty()
        private set(value) { store.encode("events", value) }

    @Volatile private var jobId: Long? = null
    @Volatile var port: Int = 0
        private set

    fun supported(context: Context): Boolean {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        return File(nativeDir, "libaether.so").isFile &&
            File(nativeDir, "libv2plas_aether_jni.so").isFile &&
            V2PlasAetherNative.available()
    }

    fun note(event: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        val events = lastLog.split('\n').filter { it.isNotEmpty() }
        lastLog = (events + "$time ${event.take(300)}").takeLast(16).joinToString("\n")
    }

    /** Starts Aether through its C library interface and returns the local SOCKS port. */
    @Synchronized
    fun start(context: Context): Int {
        stop()
        if (jobId != null) {
            throw V2PlasTunnelCore.TunnelException("اجرای قبلی موتور شبکه هنوز متوقف نشده است؛ برای جلوگیری از دو تونل هم‌زمان اتصال لغو شد.")
        }
        if (!supported(context)) {
            throw V2PlasTunnelCore.TunnelException("کتابخانهٔ موتور شبکه برای معماری این دستگاه در برنامه موجود نیست.")
        }
        return try {
            val home = File(context.filesDir, "aether").apply { mkdirs() }
            val config = File(home, "aether.toml").absolutePath
            val nativeDir = context.applicationInfo.nativeLibraryDir
            val selectedTorMode = V2PlasAetherCore.normalizeServiceMode(torMode)
            val selectedPsiphonMode = V2PlasAetherCore.normalizeServiceMode(psiphonMode)
            if (selectedPsiphonMode != V2PlasAetherCore.OFF &&
                !File(nativeDir, "libpsiphon.so").isFile
            ) {
                throw V2PlasTunnelCore.TunnelException("هستهٔ Psiphon در این نسخه از برنامه بسته‌بندی نشده است.")
            }
            if (selectedTorMode != V2PlasAetherCore.OFF && torBridgeMode != "none" &&
                !File(nativeDir, "liblyrebird.so").isFile
            ) {
                throw V2PlasTunnelCore.TunnelException("ابزار پل‌های Tor در این نسخه از برنامه موجود نیست.")
            }
            val torBridgeFile = File(home, "tor-bridges.txt")
            if (torBridges.isNotBlank()) torBridgeFile.writeText(torBridges, Charsets.UTF_8)
            else torBridgeFile.delete()
            val psiphonEntriesFile = File(home, "psiphon-server-entries.txt")
            if (psiphonServerEntries.isNotBlank()) psiphonEntriesFile.writeText(psiphonServerEntries, Charsets.UTF_8)
            else psiphonEntriesFile.delete()
            val free = ServerSocket(0).use { it.localPort }
            val selectedProtocol = protocol
            val selectedScan = scan
            val selectedNoize = noize
            val selectedIpMode = ipMode
            val selectedFragment = fragment
            val selectedQuickReconnect = quickReconnect
            val selectedEch = echEnabled
            val selectedTlsVerify = tlsVerify
            val selectedNat64 = nat64Mode
            val args = V2PlasAetherCore.arguments(
                protocol = selectedProtocol,
                scan = selectedScan,
                noize = selectedNoize,
                ipMode = selectedIpMode,
                fragment = selectedFragment,
                fragmentSize = fragmentSize,
                fragmentDelay = fragmentDelay,
                quickReconnect = selectedQuickReconnect,
                ech = selectedEch,
                tlsVerify = selectedTlsVerify,
                nat64 = selectedNat64,
                socksPort = free,
                configPath = config,
                routeBlock = routeBlock,
                routeDirect = routeDirect,
                mode = mode,
                torMode = selectedTorMode,
                torBridgeMode = torBridgeMode,
                torBridgeFilePath = torBridgeFile.takeIf { it.isFile }?.absolutePath.orEmpty(),
                torRelayMode = torRelayMode,
                torRelayPorts = torRelayPorts,
                psiphonMode = selectedPsiphonMode,
                psiphonShape = psiphonShape,
                psiphonRegion = psiphonRegion,
                psiphonServerEntriesPath = psiphonEntriesFile.takeIf { it.isFile }?.absolutePath.orEmpty(),
                nativeLibDir = nativeDir,
            )
            val response = parseReply(V2PlasAetherNative.nativeStart(gson.toJson(args)))
            val id = response.get("job")?.asLong
                ?: throw IllegalStateException("The native engine did not return a job handle.")
            jobId = id
            port = free
            note("library start: mode=$mode protocol=$selectedProtocol tor=$selectedTorMode psiphon=$selectedPsiphonMode scan=$selectedScan")
            free
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "V2PlasAether: native start failed", e)
            stop()
            throw V2PlasTunnelCore.TunnelException("موتور شبکهٔ داخلی اجرا نشد: ${e.message ?: "خطای ناشناخته"}")
        }
    }

    @Synchronized
    fun alive(): Boolean {
        val id = jobId ?: return false
        return try {
            val poll = parseReply(V2PlasAetherNative.nativePoll(id))
            val state = poll.get("state")?.asString
            if (state == "done") {
                val result = poll.getAsJsonObject("result")
                val error = result?.get("error")?.asString
                if (!error.isNullOrBlank()) note("engine stopped: $error")
                runCatching { V2PlasAetherNative.nativeFree(id) }
                jobId = null
                port = 0
                false
            } else state == "running"
        } catch (e: Exception) {
            note("native status error: ${e.message}")
            false
        }
    }

    /** Aether opens SOCKS only after its gateway and data-plane checks have completed. */
    fun listening(): Boolean {
        val currentPort = port
        if (currentPort !in 1..65535) return false
        return try {
            Socket().use { it.connect(InetSocketAddress("127.0.0.1", currentPort), 300) }
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun stop() {
        val id = jobId ?: return
        runCatching { V2PlasAetherNative.nativeCancel(id) }
        val deadline = System.currentTimeMillis() + 10_000L
        var done = false
        while (System.currentTimeMillis() < deadline) {
            val state = runCatching {
                parseReply(V2PlasAetherNative.nativePoll(id)).get("state")?.asString
            }.getOrNull()
            if (state == "done") {
                done = true
                break
            }
            try { Thread.sleep(100L) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
        }
        if (done) {
            runCatching { V2PlasAetherNative.nativeFree(id) }
            jobId = null
            port = 0
        } else {
            // Keep the handle: a subsequent start must fail closed rather than overlap tunnels.
            note("stop timeout: native engine job $id is still active; refusing a second engine")
        }
    }

    private fun parseReply(raw: String): com.google.gson.JsonObject {
        val response = JsonParser.parseString(raw).asJsonObject
        if (response.get("ok")?.asBoolean != true) {
            val message = response.get("error")?.asString ?: "پاسخ نامعتبر از موتور شبکه"
            throw IllegalStateException(message)
        }
        return response
    }
}
