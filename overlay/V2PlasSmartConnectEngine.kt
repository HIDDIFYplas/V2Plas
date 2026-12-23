// DEST: core/V2PlasSmartConnectEngine.kt
package com.v2ray.ang.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.LinkProperties
import android.net.Network
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.util.JsonUtil
import java.net.Inet6Address

/**
 * Runtime-only compatibility guard for the user's IPv6 choice.
 *
 * The engine never writes to the app's MMKV settings. If the user has enabled
 * IPv6 and Smart Connect's IPv6 subfeature is enabled, IPv6 is kept only when
 * Android reports a validated, non-VPN underlying network with a global IPv6
 * address. If Android cannot provide a reliable answer, the user's setting is
 * preserved (fail open) rather than risking a false negative.
 */
internal object V2PlasSmartConnectEngine {
    private const val MASTER = "master_enabled"
    private const val DNS_AUDIT = "dns_audit_enabled"
    private const val IPV6_AUDIT = "ipv6_audit_enabled"
    private const val FRAGMENT_AUDIT = "fragment_audit_enabled"
    private const val HTTP_PROXY_AUDIT = "http_proxy_audit_enabled"

    fun effectiveIpv6Enabled(
        context: Context,
        userRequested: Boolean,
        recordExecution: Boolean = false,
        stage: String = "VPN interface",
    ): Boolean {
        val preferences = V2PlasSmartConnectStore.preferences(context)
        if (!userRequested) {
            if (recordExecution) recordDecision(
                context, stage, requested = false, effective = false,
                reason = "IPv6 is disabled in the user's saved settings",
            )
            return false
        }

        if (!preferences.getBoolean(MASTER, false) ||
            !preferences.getBoolean(IPV6_AUDIT, true)
        ) {
            if (recordExecution) recordDecision(
                context, stage, requested = true, effective = true,
                reason = "Smart Connect or its IPv6 subfeature is off; the saved choice is preserved",
            )
            return true
        }

        val upstreamIpv6 = hasValidatedUnderlyingIpv6(context)
        val effective = when (upstreamIpv6) {
            true -> true
            false -> false
            null -> true
        }
        if (recordExecution) {
            val reason = when (upstreamIpv6) {
                true -> "A validated physical network has a global IPv6 address"
                false -> "Validated physical network has no global IPv6; IPv6 is disabled for this connection"
                null -> "Upstream IPv6 could not be verified; saved choice is preserved (fail-open)"
            }
            recordDecision(context, stage, requested = true, effective = effective, reason = reason)
        }
        return effective
    }

    fun effectivePreferIpv6(
        context: Context,
        userRequested: Boolean,
        recordExecution: Boolean = false,
    ): Boolean {
        if (!userRequested) {
            if (recordExecution) recordDecision(
                context, "Outbound DNS", requested = false, effective = false,
                reason = "IPv6 preference is disabled in the user's saved settings",
            )
            return false
        }
        val configuredIpv6 = com.v2ray.ang.handler.MmkvManager.decodeSettingsBool(
            com.v2ray.ang.AppConfig.PREF_IPV6_ENABLED,
            false,
        )
        if (!configuredIpv6) {
            if (recordExecution) recordDecision(
                context, "Outbound DNS", requested = true, effective = false,
                reason = "IPv6 preference is enabled, but IPv6 itself is disabled in the user's saved settings",
            )
            return false
        }
        return effectiveIpv6Enabled(
            context, true, recordExecution, "Outbound DNS",
        )
    }

    /**
     * Only guard auto-generated Fragment on intermediate proxy-chain hops.
     * No stored user preference is rewritten by this runtime decision.
     */
    fun shouldGuardFragmentInProxyChain(context: Context): Boolean {
        val preferences = V2PlasSmartConnectStore.preferences(context)
        return preferences.getBoolean(MASTER, false) &&
            preferences.getBoolean(FRAGMENT_AUDIT, false) &&
            com.v2ray.ang.handler.MmkvManager.decodeSettingsBool(
                com.v2ray.ang.AppConfig.PREF_FRAGMENT_ENABLED, false
            ) == true
    }

    fun recordFragmentChainGuard(context: Context, checkedHops: Int, removedMasks: Int) {
        if (checkedHops <= 0) return
        try {
            val reason = if (removedMasks > 0) {
                "Auto-generated Fragment masks were removed from $removedMasks incompatible intermediate hop(s); custom Final Mask was preserved."
            } else {
                "Checked $checkedHops intermediate hop(s); no removable auto-generated Fragment masks were found."
            }
            V2PlasSmartConnectStore.preferences(context).edit()
                .putLong("last_fragment_guard_at", System.currentTimeMillis())
                .putInt("last_fragment_guard_checked_hops", checkedHops)
                .putInt("last_fragment_guard_removed_masks", removedMasks)
                .putString("last_fragment_guard_reason", reason)
                .apply()
        } catch (_: RuntimeException) {
            // Best-effort telemetry must never affect config generation.
        }
    }

    /**
     * Validate Android's advisory VPN HTTP-proxy endpoint without changing the
     * user's saved preference. Android does not guarantee that apps honor it.
     */
    fun effectiveHttpProxyEnabled(
        context: Context,
        userRequested: Boolean,
        port: Int,
        recordExecution: Boolean = false,
    ): Boolean {
        val preferences = V2PlasSmartConnectStore.preferences(context)
        val localProxyForced =
            (com.v2ray.ang.handler.SettingsManager.isVpnMode() &&
                com.v2ray.ang.handler.SettingsManager.isUsingHevTun()) ||
                com.v2ray.ang.handler.SettingsManager.isRootMode() ||
                com.v2ray.ang.handler.MmkvManager.decodeSettingsBool(AppConfig.PREF_ROOT_LAN_SHARING)
        val localProxyEnabled = localProxyForced ||
            com.v2ray.ang.handler.MmkvManager.decodeSettingsBool(AppConfig.PREF_ENABLE_LOCAL_PROXY, true)
        val validPort = port in 1..65535
        val effective = userRequested && validPort && localProxyEnabled
        if (recordExecution) {
            val smartCheck = preferences.getBoolean(MASTER, false) &&
                preferences.getBoolean(HTTP_PROXY_AUDIT, false)
            val reason = when {
                !userRequested -> "HTTP proxy is disabled in the user's saved settings."
                !validPort -> "HTTP proxy was not attached because its configured port is outside 1..65535."
                !localProxyEnabled -> "HTTP proxy was not advertised because the local HTTP/SOCKS inbound is disabled."
                smartCheck -> "The saved request, local inbound and port were validated; Android's HTTP proxy remains advisory."
                else -> "Smart Connect HTTP proxy validation is off; the valid saved request and local inbound are preserved."
            }
            try {
                preferences.edit()
                    .putLong("last_http_proxy_decision_at", System.currentTimeMillis())
                    .putBoolean("last_http_proxy_requested", userRequested)
                    .putBoolean("last_http_proxy_effective", effective)
                    .putInt("last_http_proxy_port", port)
                    .putString("last_http_proxy_reason", reason)
                    .apply()
            } catch (_: RuntimeException) {
                // Best-effort telemetry only.
            }
        }
        return effective
    }


    private const val DNS_OPTIMIZATION_TTL_MS = 6L * 60L * 60L * 1000L

    /**
     * A stable identity for the validated physical network. The VPN transport is
     * deliberately excluded, so DNS ordering is never reused across another
     * upstream interface or resolver set.
     */
    fun currentPhysicalNetwork(context: Context): Network? =
        findValidatedPhysicalNetwork(context)?.first

    fun currentPhysicalNetworkFingerprint(context: Context): String? {
        val snapshot = findValidatedPhysicalNetwork(context) ?: return null
        val caps = snapshot.second
        val links = snapshot.third
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
        val dns = links.dnsServers.mapNotNull { it.hostAddress }.sorted().joinToString(",")
        val iface = links.interfaceName.orEmpty()
        return listOf(transport, iface, dns).joinToString("|")
    }

    /**
     * Store only a permutation of the exact user-configured DNS list. MMKV
     * preferences remain untouched; the override is temporary and network-scoped.
     */
    fun saveDnsOptimization(
        context: Context,
        originalRemote: List<String>,
        originalDomestic: List<String>,
        optimizedRemote: List<String>,
        optimizedDomestic: List<String>,
        testedNetworkFingerprint: String,
        summary: String,
    ): Boolean {
        val app = context.applicationContext
        if (!isDnsOptimizationEnabled(app)) return false
        val currentFingerprint = currentPhysicalNetworkFingerprint(app) ?: return false
        if (currentFingerprint != testedNetworkFingerprint) return false
        if (!isPermutation(originalRemote, optimizedRemote) ||
            !isPermutation(originalDomestic, optimizedDomestic)
        ) return false

        val now = System.currentTimeMillis()
        return try {
            V2PlasSmartConnectStore.preferences(app).edit()
                .putString("dns_remote_source", originalRemote.joinToString("\n"))
                .putString("dns_domestic_source", originalDomestic.joinToString("\n"))
                .putString("dns_remote_order", optimizedRemote.joinToString("\n"))
                .putString("dns_domestic_order", optimizedDomestic.joinToString("\n"))
                .putString("dns_network_fingerprint", testedNetworkFingerprint)
                .putString("dns_last_summary", summary)
                .putLong("dns_optimized_at", now)
                .putLong("dns_last_attempt_at", now)
                .putBoolean("dns_last_attempt_success", true)
                .putString("dns_last_attempt_summary", summary)
                .apply()
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    fun isDnsOptimizationEnabled(context: Context): Boolean {
        val prefs = V2PlasSmartConnectStore.preferences(context)
        return prefs.getBoolean(MASTER, false) && prefs.getBoolean(DNS_AUDIT, true)
    }

    fun needsDnsOptimization(
        context: Context,
        remoteServers: List<String>,
        domesticServers: List<String>,
    ): Boolean {
        if (!isDnsOptimizationEnabled(context)) return false
        if (remoteServers.isEmpty() && domesticServers.isEmpty()) return false
        val fingerprint = currentPhysicalNetworkFingerprint(context) ?: return false
        val prefs = V2PlasSmartConnectStore.preferences(context)
        val optimizedAt = prefs.getLong("dns_optimized_at", 0L)
        if (optimizedAt <= 0L ||
            System.currentTimeMillis() - optimizedAt > DNS_OPTIMIZATION_TTL_MS ||
            prefs.getString("dns_network_fingerprint", null) != fingerprint
        ) return true

        fun scopeIsCurrent(scope: String, servers: List<String>): Boolean {
            if (servers.isEmpty()) return true
            val source = prefs.getString("dns_" + scope + "_source", null) ?: return false
            if (source != servers.joinToString("\n")) return false
            val ordered = prefs.getString("dns_" + scope + "_order", null)
                ?.split('\n')?.filter { it.isNotBlank() } ?: return false
            return isPermutation(servers, ordered)
        }
        return !scopeIsCurrent("remote", remoteServers) ||
            !scopeIsCurrent("domestic", domesticServers)
    }

    fun recordDnsOptimizationAttempt(context: Context, success: Boolean, summary: String) {
        try {
            V2PlasSmartConnectStore.preferences(context).edit()
                .putLong("dns_last_attempt_at", System.currentTimeMillis())
                .putBoolean("dns_last_attempt_success", success)
                .putString("dns_last_attempt_summary", summary)
                .apply()
        } catch (_: RuntimeException) {
            // Diagnostics must never affect connection startup.
        }
    }

    /**
     * Reorder only the exact DNS servers that the user configured. The original
     * order is used whenever Smart Connect is off, the network changed, the
     * preference list changed, or the optimization result expired.
     */
    fun effectiveDnsServers(
        context: Context,
        scope: String,
        userServers: List<String>,
    ): List<String> {
        if (scope != "remote" && scope != "domestic") return userServers
        val prefs = V2PlasSmartConnectStore.preferences(context)
        if (!prefs.getBoolean(MASTER, false) || !prefs.getBoolean(DNS_AUDIT, true)) {
            return userServers
        }
        val optimizedAt = prefs.getLong("dns_optimized_at", 0L)
        if (optimizedAt <= 0L || System.currentTimeMillis() - optimizedAt > DNS_OPTIMIZATION_TTL_MS) {
            return userServers
        }
        val fingerprint = currentPhysicalNetworkFingerprint(context) ?: return userServers
        if (prefs.getString("dns_network_fingerprint", null) != fingerprint) return userServers

        val source = prefs.getString("dns_" + scope + "_source", null) ?: return userServers
        if (source != userServers.joinToString("\n")) return userServers
        val ordered = prefs.getString("dns_" + scope + "_order", null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            ?: return userServers
        return if (isPermutation(userServers, ordered)) ordered else userServers
    }

    fun lastDnsOptimization(context: Context): String {
        val prefs = V2PlasSmartConnectStore.preferences(context)
        val savedAt = prefs.getLong("dns_optimized_at", 0L)
        val attemptAt = prefs.getLong("dns_last_attempt_at", 0L)
        val displayAt = maxOf(savedAt, attemptAt)
        if (displayAt <= 0L) return "هنوز بهینه‌سازی خودکار یا دستی DNS اجرا نشده است."
        val time = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date(displayAt))
        if (attemptAt > savedAt) {
            val result = prefs.getString("dns_last_attempt_summary", "نتیجهٔ آزمایش ثبت شد.") ?: "نتیجهٔ آزمایش ثبت شد."
            return time + " · " + result
        }
        return time + " · " + (prefs.getString("dns_last_summary", "نتیجه ثبت شد.") ?: "نتیجه ثبت شد.")
    }

    private fun isPermutation(original: List<String>, candidate: List<String>): Boolean {
        return original.groupingBy { it }.eachCount() == candidate.groupingBy { it }.eachCount()
    }

    private fun findValidatedPhysicalNetwork(
        context: Context,
    ): Triple<Network, NetworkCapabilities, LinkProperties>? {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        return try {
            val candidates = manager.allNetworks.mapNotNull { network ->
                val caps = manager.getNetworkCapabilities(network) ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                ) return@mapNotNull null
                val links = manager.getLinkProperties(network) ?: return@mapNotNull null
                val priority = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 0
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 1
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 2
                    else -> 3
                }
                Triple(network, caps, links) to priority
            }
            val trackedUpstream = CoreServiceManager.currentSmartConnectUnderlyingNetwork()
            val active = manager.activeNetwork
            val activeIsVpn = active?.let { network ->
                manager.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            } == true
            val selectedByTracked = candidates.firstOrNull { it.first.first == trackedUpstream }?.first
            val selectedByActive = if (!activeIsVpn) {
                candidates.firstOrNull { it.first.first == active }?.first
            } else {
                null
            }
            when {
                trackedUpstream != null -> selectedByTracked
                selectedByActive != null -> selectedByActive
                else -> candidates.singleOrNull()?.first
            }
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    /**
     * Conservatively adapts auto-generated Fragment parameters for the final
     * eligible TLS/REALITY outbound. It never edits a custom Final Mask or the
     * user's persistent settings. Android bandwidth values are estimates, so this
     * bounds excessive splitting rather than promising higher throughput.
     */
    fun adaptAutomaticFragment(
        context: Context,
        outbound: V2rayConfig.OutboundBean,
        sourceHasCustomFinalMask: Boolean,
    ) {
        val app = context.applicationContext
        val prefs = V2PlasSmartConnectStore.preferences(app)
        if (!prefs.getBoolean(MASTER, false) ||
            !prefs.getBoolean(FRAGMENT_AUDIT, false) ||
            com.v2ray.ang.handler.MmkvManager.decodeSettingsBool(AppConfig.PREF_FRAGMENT_ENABLED, false) != true
        ) return
        if (sourceHasCustomFinalMask) {
            recordFragmentAdaptation(app, false, "Custom Final Mask was preserved without modification.")
            return
        }

        val stream = outbound.streamSettings ?: run {
            recordFragmentAdaptation(app, false, "Outbound has no stream settings; Fragment adaptation was skipped.")
            return
        }
        if (stream.security != AppConfig.TLS && stream.security != AppConfig.REALITY) {
            recordFragmentAdaptation(app, false, "Only TLS/REALITY outbounds are eligible; saved Fragment settings were preserved.")
            return
        }
        val currentFinalMask = stream.finalmask ?: run {
            recordFragmentAdaptation(app, false, "No generated Final Mask exists on this outbound; saved Fragment settings were preserved.")
            return
        }
        val root = JsonUtil.parseString(JsonUtil.toJson(currentFinalMask))
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: run {
            recordFragmentAdaptation(app, false, "Final Mask could not be parsed safely; no change was made.")
            return
        }
        val tcpMasks = root.get("tcp")?.takeIf { it.isJsonArray }?.asJsonArray ?: run {
            recordFragmentAdaptation(app, false, "No TCP Final Mask array exists; no change was made.")
            return
        }
        val fragment = tcpMasks.firstOrNull { item ->
            item.isJsonObject &&
                item.asJsonObject.get("type")?.takeIf { it.isJsonPrimitive }?.asString == "fragment"
        }?.asJsonObject ?: run {
            recordFragmentAdaptation(app, false, "No auto-generated TCP Fragment mask exists on this outbound.")
            return
        }
        val settings = fragment.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject ?: run {
            recordFragmentAdaptation(app, false, "Fragment settings are malformed; the original config was preserved.")
            return
        }

        val network = findValidatedPhysicalNetwork(app)
        if (network == null) {
            recordFragmentAdaptation(app, false, "No validated physical network was available; the saved Fragment parameters were preserved.")
            return
        }
        val caps = network.second
        val links = network.third
        val downstream = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 }
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val splitCap = when {
            cellular && downstream != null && downstream < 2_000 -> 3
            cellular || metered -> 5
            downstream != null && downstream < 5_000 -> 6
            else -> 10
        }

        var changed = false
        val oldSplit = settings.get("maxSplit")?.takeIf { it.isJsonPrimitive }?.asString
        parseIntRange(oldSplit)?.let { range ->
            val oldMax = if (range.second == 0) splitCap else range.second
            val newMax = minOf(oldMax, splitCap)
            if (range.second == 0 || range.second > newMax) {
                val value = when {
                    range.first == range.second && range.second != 0 -> newMax.toString()
                    range.first > newMax -> newMax.toString()
                    range.first == 0 -> newMax.toString()
                    else -> range.first.toString() + "-" + newMax.toString()
                }
                settings.addProperty("maxSplit", value)
                changed = true
            }
        }

        val mtu = links.mtu
        val lengthCap = if (mtu in 576..9000) (mtu - 120).coerceIn(256, 1460) else null
        if (lengthCap != null) {
            val oldLength = settings.get("length")?.takeIf { it.isJsonPrimitive }?.asString
            parseIntRange(oldLength)?.let { range ->
                if (range.second > lengthCap) {
                    val value = if (range.first >= lengthCap || range.first == range.second) {
                        lengthCap.toString()
                    } else {
                        range.first.toString() + "-" + lengthCap.toString()
                    }
                    settings.addProperty("length", value)
                    changed = true
                }
            }
        }

        if (changed) stream.finalmask = root
        val reason = if (changed) {
            "Auto Fragment was bounded for " +
                (if (cellular) "cellular" else if (metered) "metered" else "unmetered") +
                " network conditions (estimated downstream: " +
                (downstream?.toString() ?: "unknown") + " Kbps, MTU: " +
                (if (mtu > 0) mtu.toString() else "unknown") + "). Stored settings were not changed."
        } else {
            "The validated network did not require a safer Fragment cap; saved parameters were preserved."
        }
        recordFragmentAdaptation(app, changed, reason)
    }

    private fun parseIntRange(value: String?): Pair<Int, Int>? {
        val text = value?.trim().orEmpty()
        if (!Regex("^[0-9]{1,5}(-[0-9]{1,5})?$").matches(text)) return null
        val parts = text.split("-", limit = 2)
        val first = parts[0].toIntOrNull() ?: return null
        val second = if (parts.size == 2) parts[1].toIntOrNull() ?: return null else first
        if (first < 0 || second < first) return null
        return first to second
    }

    private fun recordFragmentAdaptation(context: Context, applied: Boolean, reason: String) {
        try {
            V2PlasSmartConnectStore.preferences(context).edit()
                .putLong("last_fragment_adaptation_at", System.currentTimeMillis())
                .putBoolean("last_fragment_adaptation_applied", applied)
                .putString("last_fragment_adaptation_reason", reason)
                .apply()
        } catch (_: RuntimeException) {
            // Diagnostics must never block configuration generation.
        }
    }

    fun lastFragmentAdaptation(context: Context): String {
        val prefs = V2PlasSmartConnectStore.preferences(context)
        val at = prefs.getLong("last_fragment_adaptation_at", 0L)
        if (at <= 0L) return "تنظیم تطبیقی Fragment هنوز در مسیر ساخت کانفیگ اجرا نشده است."
        val time = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date(at))
        val reason = prefs.getString("last_fragment_adaptation_reason", "—") ?: "—"
        return time + " · " + reason
    }

    private fun recordDecision(
        context: Context,
        stage: String,
        requested: Boolean,
        effective: Boolean,
        reason: String,
    ) {
        try {
            V2PlasSmartConnectStore.preferences(context)
                .edit()
                .putLong("last_runtime_decision_at", System.currentTimeMillis())
                .putString("last_runtime_decision_stage", stage)
                .putBoolean("last_runtime_decision_requested", requested)
                .putBoolean("last_runtime_decision_effective", effective)
                .putString("last_runtime_decision_reason", reason)
                .apply()
        } catch (_: RuntimeException) {
            // Telemetry is best-effort and must never block VPN startup.
        }
    }

    private fun hasValidatedUnderlyingIpv6(context: Context): Boolean? {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        // Never infer IPv6 support from a secondary physical network that is not
        // carrying this tunnel. If the true upstream is unknown, fail open.
        val upstream = currentPhysicalNetwork(context) ?: return null
        return try {
            val capabilities = manager.getNetworkCapabilities(upstream) ?: return null
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) return null
            val properties = manager.getLinkProperties(upstream) ?: return null
            properties.linkAddresses.any { link ->
                val address = link.address as? Inet6Address ?: return@any false
                val firstByte = address.address.firstOrNull()?.toInt()?.and(0xFF) ?: return@any false
                // Global unicast IPv6 addresses are allocated from 2000::/3.
                (firstByte and 0xE0) == 0x20 &&
                    !address.isLoopbackAddress &&
                    !address.isLinkLocalAddress
            }
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }
}
