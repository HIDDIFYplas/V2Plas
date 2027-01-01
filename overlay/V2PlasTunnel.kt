// DEST: core/V2PlasTunnel.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.tencent.mmkv.MMKV
import com.v2ray.ang.AppConfig
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings and runtime glue of the V2 Plas tunnel.
 * Multi-process MMKV is required: the settings screen and the :daemon VPN process share it.
 */
object V2PlasTunnel {
    const val MAX_IPS = 20
    private const val AETHER_WAIT_MILLIS = 180_000L
    private const val TOR_WAIT_MILLIS = 180_000L
    private val store by lazy { MMKV.mmkvWithID("v2plas_tunnel", MMKV.MULTI_PROCESS_MODE) }

    var enabled: Boolean
        get() = store.decodeBool("enabled", false)
        set(value) { store.encode("enabled", value) }
    var mode: V2PlasTunnelCore.Mode
        get() = V2PlasTunnelCore.Mode.values().getOrElse(store.decodeInt("mode", 0)) { V2PlasTunnelCore.Mode.CLEAN_IP }
        set(value) { store.encode("mode", value.ordinal) }
    var secondGuid: String
        get() = store.decodeString("second_guid").orEmpty()
        set(value) { store.encode("second_guid", value) }
    var useIpInChain: Boolean
        get() = store.decodeBool("ip_in_chain", false)
        set(value) { store.encode("ip_in_chain", value) }
    var ipText: String
        get() = store.decodeString("ip_text").orEmpty()
        set(value) { store.encode("ip_text", value) }
    var activeIp: String
        get() = store.decodeString("active_ip").orEmpty()
        set(value) { store.encode("active_ip", value) }
    var lastStatus: String
        get() = store.decodeString("last_status").orEmpty()
        private set(value) { store.encode("last_status", value) }

    /** Bumped in the UI process when a start fails, so the connect button leaves its spinner. */
    var startFailures by mutableIntStateOf(0)

    /** True from core start until real traffic has passed through the tunnel. */
    @Volatile
    var verifying = false
        private set

    @Volatile
    private var appliedToThisRun = false
    @Volatile
    private var viaRouter = false
    @Volatile
    private var viaAether = false
    @Volatile
    private var viaTor = false
    @Volatile
    private var torContext: Context? = null
    private var verifyJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun parseIps(text: String): List<String> =
        text.split(Regex("[\\s,;،]+"))
            .map { it.trim().removePrefix("[").removeSuffix("]") }
            .filter { it.isNotEmpty() && Utils.isPureIpAddress(it) }
            .distinct()
            .take(MAX_IPS)

    /** Profiles that may act as the second config. */
    fun secondCandidates(): List<Pair<String, String>> {
        val allowed = setOf(
            EConfigType.VLESS, EConfigType.VMESS, EConfigType.TROJAN,
            EConfigType.SHADOWSOCKS, EConfigType.SOCKS, EConfigType.HTTP,
            EConfigType.WIREGUARD, EConfigType.HYSTERIA2, EConfigType.HYSTERIA,
        )
        val selected = MmkvManager.getSelectServer()
        return MmkvManager.decodeAllServerList().distinct().mapNotNull { guid ->
            val profile = MmkvManager.decodeServerConfig(guid) ?: return@mapNotNull null
            if (guid == selected || profile.configType !in allowed) null
            else guid to "${profile.remarks} · ${profile.configType.name}"
        }
    }

    /**
     * Called just before the core starts. When the tunnel is on and cannot be built this
     * throws, so the app never silently connects without it.
     */
    fun applyForConnect(context: Context, guid: String, config: String): String {
        appliedToThisRun = false
        viaRouter = false
        viaAether = false
        viaTor = false
        V2PlasAether.stop()
        V2PlasTor.stop(context)
        // Aether chain mode has priority over the smart router/manual tunnel, but keeps the selected profile.
        if (V2PlasAether.enabled) return applyAether(context, guid, config)
        // Tor, while on, takes over from the smart route and the manual tunnel.
        if (V2PlasTor.enabled) return applyTor(context, guid, config)
        // The smart route takes over while it is on; manual tunnel settings stay saved.
        if (V2PlasRouter.enabled) return applyRoute(context, guid, config)
        if (!enabled) return config
        return try {
            val result = compose(context, guid, config, activeIp.ifEmpty { null })
            appliedToThisRun = true
            lastStatus = "در حال بررسی مسیر تونل…"
            result
        } catch (e: V2PlasTunnelCore.TunnelException) {
            val message = "تونل V2 Plas: ${e.message}"
            lastStatus = message
            throw IllegalStateException(message)
        }
    }

    private fun applyAether(context: Context, guid: String, config: String): String {
        return try {
            val standalone = V2PlasAether.mode == V2PlasAetherCore.ONLY_AETHER
            val main = guid.takeIf { it.isNotBlank() }?.let { MmkvManager.decodeServerConfig(it) }
            if (!standalone && main == null) {
                throw V2PlasTunnelCore.TunnelException("برای حالت همراه کانفیگ، ابتدا یک کانفیگ انتخاب کنید.")
            }
            if (!standalone && main != null && (main.configType == EConfigType.POLICYGROUP ||
                main.configType == EConfigType.PROXYCHAIN || main.configType == EConfigType.CUSTOM)
            ) {
                throw V2PlasTunnelCore.TunnelException("این نوع کانفیگ در حالت همراه Aether پشتیبانی نمی‌شود.")
            }
            val port = V2PlasAether.start(context)
            val result = if (V2PlasAether.mode == V2PlasAetherCore.ONLY_AETHER) {
                V2PlasAetherCore.buildOnly(config, port)
            } else {
                V2PlasAetherCore.build(
                    config, port, main?.finalMask?.isNullOrBlank() == false, Utils::isPureIpAddress,
                )
            }
            viaAether = true
            appliedToThisRun = true
            V2PlasAether.note("engine linked in-process; mode=" + V2PlasAether.mode + " protocol=" + V2PlasAether.protocol)
            result
        } catch (e: V2PlasTunnelCore.TunnelException) {
            V2PlasAether.stop()
            throw IllegalStateException("Aether: " + e.message)
        }
    }

    private fun applyTor(context: Context, guid: String, config: String): String {
        if (com.v2ray.ang.ui.main.FreeConfigRepository.isFreeGuid(guid)) return config
        return try {
            val main = MmkvManager.decodeServerConfig(guid)
                ?: throw V2PlasTunnelCore.TunnelException("کانفیگ انتخاب‌شده پیدا نشد.")
            val torFirst = V2PlasTor.mode == V2PlasTorCore.TOR_FIRST
            if (main.configType == EConfigType.POLICYGROUP ||
                (torFirst && (main.configType == EConfigType.PROXYCHAIN || main.configType == EConfigType.CUSTOM))
            ) {
                throw V2PlasTunnelCore.TunnelException("این نوع کانفیگ (گروه، زنجیره یا سفارشی) در این حالت پشتیبانی نمی‌شود.")
            }
            val ports = V2PlasTor.start(context)
            val result = if (torFirst) {
                V2PlasTorCore.buildTorFirst(config, ports.tor, !main.finalMask.isNullOrBlank(), Utils::isPureIpAddress)
            } else {
                V2PlasTorCore.buildConfigFirst(config, ports.tor, ports.relay)
            }
            viaTor = true
            torContext = context.applicationContext
            appliedToThisRun = true
            result
        } catch (e: V2PlasTunnelCore.TunnelException) {
            V2PlasTor.stop(context)
            throw IllegalStateException("تونل Tor: ${e.message}")
        }
    }

    private fun applyRoute(context: Context, guid: String, config: String): String {
        if (com.v2ray.ang.ui.main.FreeConfigRepository.isFreeGuid(guid)) return config
        return try {
            val result = V2PlasRouter.apply(context, guid, config)
            viaRouter = true
            appliedToThisRun = true
            result
        } catch (e: V2PlasTunnelCore.TunnelException) {
            V2PlasRouter.forget()
            throw IllegalStateException("مسیریاب هوشمند V2 Plas: ${e.message}")
        }
    }

    private fun compose(context: Context, guid: String, config: String, ip: String?): String {
        val current = mode
        val main = MmkvManager.decodeServerConfig(guid)
            ?: throw V2PlasTunnelCore.TunnelException("کانفیگ اصلی پیدا نشد.")
        val chain = current != V2PlasTunnelCore.Mode.CLEAN_IP
        var secondConfig: String? = null
        var secondMask = false
        if (main.configType == EConfigType.POLICYGROUP || main.configType == EConfigType.PROXYCHAIN ||
            (chain && main.configType == EConfigType.CUSTOM)
        ) {
            throw V2PlasTunnelCore.TunnelException("این نوع کانفیگ اصلی (گروه، زنجیره یا سفارشی) در این حالت پشتیبانی نمی‌شود.")
        }
        if (chain) {
            val second = secondGuid
            if (second.isEmpty() || second == guid) {
                throw V2PlasTunnelCore.TunnelException("یک کانفیگ دوم، متفاوت با کانفیگ اصلی، انتخاب کنید.")
            }
            val profile = MmkvManager.decodeServerConfig(second)
                ?: throw V2PlasTunnelCore.TunnelException("کانفیگ دوم حذف شده است.")
            if (profile.configType == EConfigType.CUSTOM || profile.configType == EConfigType.POLICYGROUP ||
                profile.configType == EConfigType.PROXYCHAIN
            ) {
                throw V2PlasTunnelCore.TunnelException("کانفیگ دوم باید یک کانفیگ تکی باشد.")
            }
            val built = CoreConfigManager.getV2rayConfig4Speedtest(context, second)
            if (!built.status) throw V2PlasTunnelCore.TunnelException("ساخت کانفیگ دوم ناموفق بود.")
            secondConfig = built.content
            secondMask = !profile.finalMask.isNullOrBlank()
        }
        val usesIp = !chain || useIpInChain
        if (usesIp && ip == null) throw V2PlasTunnelCore.TunnelException("هنوز IP تمیزی انتخاب نشده است.")
        return V2PlasTunnelCore.build(
            V2PlasTunnelCore.Request(
                mode = current,
                mainConfig = config,
                secondConfig = secondConfig,
                cleanIp = if (usesIp) ip else null,
                mainHasCustomFinalMask = !main.finalMask.isNullOrBlank(),
                secondHasCustomFinalMask = secondMask,
            ),
            Utils::isPureIpAddress,
        )
    }

    /** The profile whose address the clean IP replaces (the hop that dials the internet). */
    fun ipTargetGuid(mainGuid: String): String =
        if (mode == V2PlasTunnelCore.Mode.CHAIN) secondGuid else mainGuid

    /** Why the current settings cannot take a clean IP, or null when they can. */
    fun ipProblem(context: Context, guid: String): String? = try {
        val base = CoreConfigManager.getV2rayConfig4Speedtest(context, guid)
        if (!base.status) "ساخت کانفیگ اصلی ناموفق بود."
        else {
            compose(context, guid, base.content, "192.0.2.1")
            null
        }
    } catch (e: V2PlasTunnelCore.TunnelException) {
        e.message
    }

    class Measurement(val delayMillis: Long, val error: String?)

    /** Real delay through the configured tunnel (optionally with another IP). Blocking. */
    fun measure(context: Context, guid: String, ip: String?): Measurement {
        return try {
            CoreNativeManager.initCoreEnv(context)
            val base = CoreConfigManager.getV2rayConfig4Speedtest(context, guid)
            if (!base.status) return Measurement(-1L, "ساخت کانفیگ اصلی ناموفق بود.")
            val json = compose(context, guid, base.content, ip)
            val time = CoreNativeManager.measureOutboundDelay(json, SettingsManager.getDelayTestUrl())
            Measurement(time, if (time < 0) "ترافیکی از مسیر عبور نکرد." else null)
        } catch (e: V2PlasTunnelCore.TunnelException) {
            Measurement(-1L, e.message)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "V2PlasTunnel: test failed", e)
            Measurement(-1L, "تست ناموفق بود.")
        }
    }

    /**
     * Reports "connected" only after traffic really passed through the running core.
     * With the tunnel off it succeeds immediately, exactly like the normal app.
     */
    fun confirmStart(probe: (String) -> Long, onSuccess: () -> Unit, onFailure: (String) -> Unit) {
        cancelVerification()
        if (!appliedToThisRun) {
            onSuccess()
            return
        }
        verifying = true
        if (viaAether) {
            verifyJob = scope.launch { confirmAether(probe, onSuccess, onFailure) }
            return
        }
        if (viaTor) {
            verifyJob = scope.launch { confirmTor(probe, onSuccess, onFailure) }
            return
        }
        verifyJob = scope.launch {
            delay(500L)
            var time = -1L
            // Primary URL, then the fallback; kept short so the UI is still in its connecting state.
            for (second in listOf(false, true)) {
                time = try {
                    probe(SettingsManager.getDelayTestUrl(second))
                } catch (e: Exception) {
                    LogUtil.w(AppConfig.TAG, "V2PlasTunnel: probe failed: ${e.message}")
                    -1L
                }
                ensureActive()
                if (time >= 0L) break
                delay(700L)
            }
            withContext(Dispatchers.Main) {
                verifying = false
                if (viaRouter) {
                    if (time >= 0L) {
                        onSuccess()
                    } else {
                        V2PlasRouter.forget()
                        onFailure("مسیریاب هوشمند V2 Plas: ترافیکی از مسیر عبور نکرد.")
                    }
                } else if (time >= 0L) {
                    lastStatus = "تونل وصل است · $time ms"
                    onSuccess()
                } else {
                    val message = "تونل V2 Plas برقرار نشد: ترافیکی از مسیر عبور نکرد."
                    lastStatus = message
                    onFailure(message)
                }
            }
        }
    }

    /** Finding a gateway can take minutes on a filtered network, so this waits much longer. */
    private suspend fun confirmAether(probe: (String) -> Long, onSuccess: () -> Unit, onFailure: (String) -> Unit) {
        val deadline = System.currentTimeMillis() + AETHER_WAIT_MILLIS
        var working = false
        var second = false
        while (!working && System.currentTimeMillis() < deadline && V2PlasAether.alive()) {
            delay(1500L)
            if (!V2PlasAether.listening()) continue
            working = try {
                probe(SettingsManager.getDelayTestUrl(second)) >= 0L
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "V2PlasTunnel: probe failed: ${e.message}")
                false
            }
            second = !second
        }
        val stopped = !V2PlasAether.alive()
        V2PlasAether.note("check ended: working=$working engineStopped=$stopped")
        withContext(Dispatchers.Main) {
            verifying = false
            if (working) {
                onSuccess()
            } else {
                onFailure(
                    if (stopped) "Aether متوقف شد. گزارش را در منوی Aether ببینید."
                    else "Aether وصل نشد: ترافیکی از مسیر عبور نکرد."
                )
            }
        }
    }

    /** Tor has to build its circuits first; success still means real traffic passed. */
    private suspend fun confirmTor(probe: (String) -> Long, onSuccess: () -> Unit, onFailure: (String) -> Unit) {
        val context = torContext ?: return
        val deadline = System.currentTimeMillis() + TOR_WAIT_MILLIS
        var working = false
        var second = false
        var progress = 0
        while (!working && System.currentTimeMillis() < deadline) {
            delay(1500L)
            progress = V2PlasTor.progress(context)
            if (progress < 100) continue
            working = try {
                probe(SettingsManager.getDelayTestUrl(second)) >= 0L
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "V2PlasTunnel: probe failed: ${e.message}")
                false
            }
            second = !second
        }
        withContext(Dispatchers.Main) {
            verifying = false
            if (working) {
                V2PlasTor.active = true
                onSuccess()
            } else {
                val hint = if (V2PlasTor.mode == V2PlasTorCore.TOR_FIRST) {
                    "حالت «کانفیگ ← Tor» را امتحان کنید."
                } else {
                    "کانفیگ دیگری یا کشور «خودکار» را امتحان کنید."
                }
                onFailure("تونل Tor برقرار نشد (آماده‌سازی $progress٪). $hint")
            }
        }
    }

    /** Called when the VPN core stops. */
    fun onCoreStop() {
        if (V2PlasAether.alive()) {
            val callers = Throwable().stackTrace.drop(1).take(4)
                .joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
            V2PlasAether.note("core stop: $callers")
        }
        cancelVerification()
        V2PlasAether.stop()
        V2PlasTor.stop()
    }

    fun cancelVerification() {
        verifyJob?.cancel()
        verifyJob = null
        verifying = false
    }
}
