// DEST: core/V2PlasRouter.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import android.content.Context
import com.tencent.mmkv.MMKV
import com.v2ray.ang.AppConfig
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Settings and app glue of "V2 Plas smart route".
 * The UI process searches for a route; the :daemon process applies the saved one.
 * Manual tunnel settings are never changed here.
 */
object V2PlasRouter {
    private const val MAX_HELPERS = 30
    private const val MAX_REPORT = 80
    private val store by lazy { MMKV.mmkvWithID("v2plas_router", MMKV.MULTI_PROCESS_MODE) }

    var enabled: Boolean
        get() = store.decodeBool("enabled", false)
        set(value) { store.encode("enabled", value) }
    var allowDirect: Boolean
        get() = store.decodeBool("direct", true)
        set(value) { store.encode("direct", value) }
    var allowFragment: Boolean
        get() = store.decodeBool("fragment", true)
        set(value) { store.encode("fragment", value) }
    var allowCleanIp: Boolean
        get() = store.decodeBool("clean_ip", true)
        set(value) { store.encode("clean_ip", value) }
    var allowHelper: Boolean
        get() = store.decodeBool("helper", true)
        set(value) { store.encode("helper", value) }
    var helpersFromSelectedFolder: Boolean
        get() = store.decodeBool("folder_only", false)
        set(value) { store.encode("folder_only", value) }
    var report: String
        get() = store.decodeString("report").orEmpty()
        private set(value) { store.encode("report", value) }

    private fun savedRoute(guid: String): V2PlasRouterCore.Route? =
        if (store.decodeString("route_guid") != guid) null
        else V2PlasRouterCore.Route.decode(store.decodeString("route").orEmpty())

    private fun save(guid: String, route: V2PlasRouterCore.Route) {
        store.encode("route_guid", guid)
        store.encode("route", route.encode())
    }

    /** Called when the saved route failed to pass traffic. */
    fun forget() {
        store.encode("route_guid", "")
    }

    private fun hasMask(guid: String) = !MmkvManager.decodeServerConfig(guid)?.finalMask.isNullOrBlank()

    private fun speedtestConfig(context: Context, guid: String): String? =
        CoreConfigManager.getV2rayConfig4Speedtest(context, guid).takeIf { it.status }?.content

    /** Rewrites the runtime config with the route found for this config; throws if it cannot. */
    fun apply(context: Context, guid: String, config: String): String {
        val route = savedRoute(guid) ?: return config
        val helperConfig = if (route.kind != V2PlasRouterCore.Kind.HELPER) null
        else speedtestConfig(context, route.helper)
            ?: throw V2PlasTunnelCore.TunnelException("کانفیگ کمکی دیگر در دسترس نیست. دوباره مسیریابی کنید.")
        return V2PlasRouterCore.compose(
            route, config, helperConfig, hasMask(guid), hasMask(route.helper), Utils::isPureIpAddress,
        )
    }

    fun describe(route: V2PlasRouterCore.Route): String {
        val suffix = if (route.fragment == 0) "" else " + Fragment ${route.fragment}"
        return when (route.kind) {
            V2PlasRouterCore.Kind.DIRECT -> "اتصال مستقیم"
            V2PlasRouterCore.Kind.FRAGMENT -> "Fragment ${route.fragment}"
            V2PlasRouterCore.Kind.CLEAN_IP -> "IP تمیز ${route.ip}$suffix"
            V2PlasRouterCore.Kind.HELPER ->
                "تونل از «${MmkvManager.decodeServerConfig(route.helper)?.remarks ?: "؟"}»$suffix"
        }
    }

    private fun helperCandidates(mainGuid: String, folderId: String): List<String> {
        val types = setOf(
            EConfigType.VLESS, EConfigType.VMESS, EConfigType.TROJAN, EConfigType.SHADOWSOCKS,
            EConfigType.SOCKS, EConfigType.HTTP, EConfigType.WIREGUARD, EConfigType.HYSTERIA2,
            EConfigType.HYSTERIA,
        )
        val folder = if (helpersFromSelectedFolder && folderId.isNotBlank()) {
            MmkvManager.decodeServerList(folderId)
        } else {
            MmkvManager.decodeAllServerList()
        }
        return folder.distinct().filter { guid ->
            guid != mainGuid && !com.v2ray.ang.ui.main.FreeConfigRepository.isFreeGuid(guid) &&
                MmkvManager.decodeServerConfig(guid)?.configType in types
        }.take(MAX_HELPERS)
    }

    class Outcome(val success: Boolean, val message: String)

    /** Finds a route that really passes traffic for [guid] and saves it. Cancellable between tests. */
    suspend fun find(context: Context, guid: String, folderId: String, onProgress: (String) -> Unit): Outcome {
        if (!(allowDirect || allowFragment || allowCleanIp || allowHelper)) {
            return Outcome(false, "هیچ مسیری روشن نیست. از تنظیمات مسیریاب حداقل یکی را روشن کنید.")
        }
        val main = MmkvManager.decodeServerConfig(guid) ?: return Outcome(false, "کانفیگ انتخاب‌شده پیدا نشد.")
        // Groups, chains and custom JSON are only tried as they are.
        val composite = main.configType == EConfigType.POLICYGROUP || main.configType == EConfigType.PROXYCHAIN ||
            main.configType == EConfigType.CUSTOM
        if (composite && !allowDirect) return Outcome(false, "این نوع کانفیگ فقط با اتصال مستقیم کار می‌کند.")

        return withContext(Dispatchers.IO) {
            CoreNativeManager.initCoreEnv(context)
            val base = speedtestConfig(context, guid)
                ?: return@withContext Outcome(false, "ساخت کانفیگ انتخاب‌شده ناموفق بود.")
            val url = SettingsManager.getDelayTestUrl()
            val helperConfigs = java.util.concurrent.ConcurrentHashMap<String, String>()
            val lines = mutableListOf<String>()

            fun delayOf(json: String): Long = try {
                CoreNativeManager.measureOutboundDelay(json, url)
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "V2PlasRouter: test failed: ${e.message}")
                -1L
            }

            fun helperConfig(helper: String): String? =
                helperConfigs[helper] ?: speedtestConfig(context, helper)?.also { helperConfigs[helper] = it }

            val probe = object : V2PlasRouterCore.Probe {
                override suspend fun delays(routes: List<V2PlasRouterCore.Route>): List<Long> = coroutineScope {
                    routes.map { route ->
                        // Configs are built one by one; only the network tests run in parallel.
                        val json = try {
                            val helper = if (route.kind == V2PlasRouterCore.Kind.HELPER) helperConfig(route.helper) else null
                            V2PlasRouterCore.compose(
                                route, base, helper, hasMask(guid), hasMask(route.helper), Utils::isPureIpAddress,
                            )
                        } catch (e: V2PlasTunnelCore.TunnelException) {
                            null
                        }
                        async { if (json == null) -1L else delayOf(json) }
                    }.awaitAll()
                }

                override suspend fun ipCandidates(): List<String> {
                    // A clean IP only fits TLS behind a CDN; check before spending time on lookups.
                    try {
                        V2PlasRouterCore.compose(
                            V2PlasRouterCore.Route(V2PlasRouterCore.Kind.CLEAN_IP, ip = "192.0.2.1"),
                            base, null, false, false, Utils::isPureIpAddress,
                        )
                    } catch (e: V2PlasTunnelCore.TunnelException) {
                        lines += "IP تمیز: ${e.message}"
                        return emptyList()
                    }
                    val manual = V2PlasTunnel.parseIps(V2PlasTunnel.activeIp + "\n" + V2PlasTunnel.ipText)
                    val found = V2PlasIpFinder.domainIps(guid)
                    return (manual + found).distinct().take(V2PlasTunnel.MAX_IPS)
                }

                override fun helpers(): List<String> = helperCandidates(guid, folderId).also {
                    if (it.isEmpty()) lines += "تونل: کانفیگ کمکی سازگاری پیدا نشد."
                }

                override suspend fun healthy(helpers: List<String>, fragment: Int): List<String> = coroutineScope {
                    helpers.map { helper ->
                        val config = helperConfig(helper)?.let {
                            if (fragment == 0) it else V2PlasRouterCore.fragment(it, V2PlasTunnelCore.PROXY_TAG, fragment)
                        }
                        async { helper to (if (config == null) -1L else delayOf(config)) }
                    }.awaitAll().filter { it.second >= 0 }.sortedBy { it.second }.map { it.first }
                }

                override fun tried(route: V2PlasRouterCore.Route, delay: Long) {
                    lines += describe(route) + if (delay >= 0) " · $delay ms ✓" else " · ناموفق"
                    report = lines.takeLast(MAX_REPORT).joinToString("\n")
                }

                override fun stage(message: String) = onProgress(message)
            }

            report = ""
            val options = V2PlasRouterCore.Options(
                direct = allowDirect,
                fragment = allowFragment && !composite,
                cleanIp = allowCleanIp && !composite,
                helper = allowHelper && !composite,
            )
            val found = V2PlasRouterCore.search(options, savedRoute(guid), probe)
            if (found == null) {
                forget()
                report = (lines + "نتیجه: مسیر سالمی پیدا نشد.").takeLast(MAX_REPORT).joinToString("\n")
                Outcome(false, "مسیر سالمی پیدا نشد. جزئیات در منوی مسیریاب هوشمند است.")
            } else {
                save(guid, found.route)
                val text = "مسیر انتخاب‌شده: ${describe(found.route)} · ${found.delay} ms"
                report = (lines + text).takeLast(MAX_REPORT).joinToString("\n")
                Outcome(true, text)
            }
        }
    }
}
