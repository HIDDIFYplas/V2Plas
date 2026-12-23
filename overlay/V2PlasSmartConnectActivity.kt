// DEST: ui/settings/V2PlasSmartConnectActivity.kt
package com.v2ray.ang.ui.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.core.V2PlasSmartConnectStore
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar
import com.v2ray.ang.ui.compose.PreferenceGroupHeader
import com.v2ray.ang.ui.compose.SettingsMenuItem
import com.v2ray.ang.ui.compose.SettingsSwitchItem
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class V2PlasSmartConnectActivity : BaseComponentActivity() {
    @Composable override fun ScreenContent() { SmartConnectScreen { finish() } }
}

internal object SmartConnectPrefs {
    const val MASTER = "master_enabled"
    const val NETWORK = "network_monitor_enabled"
    const val DNS = "dns_audit_enabled"
    const val IPV6 = "ipv6_audit_enabled"
    const val FRAGMENT = "fragment_audit_enabled"
    const val HTTP_PROXY = "http_proxy_audit_enabled"
    fun get(c: Context, key: String, default: Boolean) = V2PlasSmartConnectStore.preferences(c).getBoolean(key, default)
    fun set(c: Context, key: String, value: Boolean) {
        V2PlasSmartConnectStore.preferences(c).edit().putBoolean(key, value).apply()
        if (key == MASTER || key == DNS) V2PlasSmartConnectStore.notifyDnsSettingsChanged(c)
    }
    fun lastFragmentGuardResult(c: Context): String {
        val prefs = V2PlasSmartConnectStore.preferences(c)
        val at = prefs.getLong("last_fragment_guard_at", 0L)
        if (at <= 0L) return "هنوز مسیر زنجیره‌ای برای محافظت Fragment اجرا نشده است."
        val time = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date(at))
        val checked = prefs.getInt("last_fragment_guard_checked_hops", 0)
        val removed = prefs.getInt("last_fragment_guard_removed_masks", 0)
        val reason = prefs.getString("last_fragment_guard_reason", "—") ?: "—"
        return "$time · hopهای بررسی‌شده: $checked · ماسک‌های خودکار حذف‌شده: $removed · $reason"
    }
    fun lastFragmentAdaptation(c: Context): String =
        com.v2ray.ang.core.V2PlasSmartConnectEngine.lastFragmentAdaptation(c)
    fun lastDnsOptimization(c: Context): String =
        com.v2ray.ang.core.V2PlasSmartConnectEngine.lastDnsOptimization(c)
    fun lastHttpProxyDecision(c: Context): String {
        val prefs = V2PlasSmartConnectStore.preferences(c)
        val at = prefs.getLong("last_http_proxy_decision_at", 0L)
        if (at <= 0L) return "هنوز تصمیم اجرایی HTTP Proxy ثبت نشده است."
        val time = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date(at))
        val requested = prefs.getBoolean("last_http_proxy_requested", false)
        val effective = prefs.getBoolean("last_http_proxy_effective", false)
        val port = prefs.getInt("last_http_proxy_port", 0)
        val reason = prefs.getString("last_http_proxy_reason", "—") ?: "—"
        return "$time · درخواست: ${if (requested) "روشن" else "خاموش"} · تنظیم‌شده برای VPN: ${if (effective) "روشن" else "خاموش"} · درگاه: $port · $reason"
    }
    fun lastRuntimeDecision(c: Context): String {
        val prefs = V2PlasSmartConnectStore.preferences(c)
        val at = prefs.getLong("last_runtime_decision_at", 0L)
        if (at <= 0L) return "هنوز تصمیم اجرایی ثبت نشده است؛ پس از اتصال VPN دوباره این بخش را بررسی کنید."
        val time = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date(at))
        val stage = prefs.getString("last_runtime_decision_stage", "—") ?: "—"
        val requested = prefs.getBoolean("last_runtime_decision_requested", false)
        val effective = prefs.getBoolean("last_runtime_decision_effective", false)
        val reason = prefs.getString("last_runtime_decision_reason", "—") ?: "—"
        return "آخرین اجرای واقعی: " + time + " · مرحله: " + stage +
            " · درخواست کاربر: " + (if (requested) "روشن" else "خاموش") +
            " · نتیجه اعمال‌شده: " + (if (effective) "روشن" else "خاموش") +
            " · علت: " + reason
    }
}

private data class SmartNetworkSnapshot(
    val connected: Boolean = false,
    val validated: Boolean = false,
    val metered: Boolean = false,
    val transport: String = "—",
    val dns: List<String> = emptyList(),
    val ipv4: Boolean = false,
    val ipv6: Boolean = false,
    val downKbps: Int? = null,
    val upKbps: Int? = null,
) {
    companion object {
        val EMPTY = SmartNetworkSnapshot()
        fun read(cm: ConnectivityManager): SmartNetworkSnapshot {
            val network = cm.activeNetwork ?: return EMPTY
            val caps = cm.getNetworkCapabilities(network)
            val links: LinkProperties? = cm.getLinkProperties(network)
            val kind = when {
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "شبکهٔ همراه"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true -> "VPN"
                else -> "شبکهٔ دیگر"
            }
            return SmartNetworkSnapshot(
                connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
                validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                metered = caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                transport = kind,
                dns = links?.dnsServers.orEmpty().mapNotNull { it.hostAddress },
                ipv4 = links?.linkAddresses.orEmpty().any { it.address is Inet4Address },
                ipv6 = links?.linkAddresses.orEmpty().any { it.address is Inet6Address },
                downKbps = caps?.linkDownstreamBandwidthKbps?.takeIf { it > 0 },
                upKbps = caps?.linkUpstreamBandwidthKbps?.takeIf { it > 0 },
            )
        }
    }
}

private data class SmartSelectedProfileAudit(
    val name: String,
    val type: String,
    val security: String,
    val network: String,
    val hasCustomFinalMask: Boolean,
    val guidance: String,
) {
    companion object {
        fun read(): SmartSelectedProfileAudit? {
            val guid = MmkvManager.getSelectServer() ?: return null
            val profile = MmkvManager.decodeServerConfig(guid) ?: return null
            val security = profile.security.orEmpty().trim()
            val isTlsOrReality = security.equals(AppConfig.TLS, ignoreCase = true) ||
                security.equals(AppConfig.REALITY, ignoreCase = true)
            val type = profile.configType.name
            val isComposite = type == "POLICYGROUP" || type == "PROXYCHAIN"
            val hasCustomFinalMask = !profile.finalMask.isNullOrBlank()
            val guidance = when {
                isComposite -> "این کانفیگ چندبخشی است؛ امکان Fragment باید برای تک‌تک گره‌های زنجیره/گروه بررسی شود."
                hasCustomFinalMask -> "کانفیگ Final Mask سفارشی دارد؛ هسته Fragment خودکار را به این پروفایل اضافه نمی‌کند."
                !isTlsOrReality -> "امنیت این کانفیگ TLS یا REALITY نیست؛ منطق فعلی هسته Fragment را روی آن اعمال نمی‌کند."
                else -> "نوع امنیت و Final Mask اولیه مناسب‌اند؛ هسته هنگام ساخت outbound وجود dialerProxy را هم کنترل می‌کند."
            }
            return SmartSelectedProfileAudit(
                name = profile.remarks.ifBlank { "کانفیگ انتخاب‌شده" },
                type = type,
                security = security.ifBlank { "بدون TLS/REALITY" },
                network = profile.network.orEmpty().ifBlank { "پیش‌فرض" },
                hasCustomFinalMask = hasCustomFinalMask,
                guidance = guidance,
            )
        }
    }
}

private data class SmartProfileAudit(
    val fragment: Boolean,
    val ipv6: Boolean,
    val preferIpv6: Boolean,
    val localDns: Boolean,
    val httpProxy: Boolean,
    val vpnDns: String,
    val remoteDns: String,
    val domesticDns: String,
    val fragmentPackets: String,
    val fragmentLength: String,
    val fragmentInterval: String,
    val fragmentMaxSplit: String,
) {
    companion object {
        fun read() = SmartProfileAudit(
            MmkvManager.decodeSettingsBool(AppConfig.PREF_FRAGMENT_ENABLED),
            MmkvManager.decodeSettingsBool(AppConfig.PREF_IPV6_ENABLED),
            MmkvManager.decodeSettingsBool(AppConfig.PREF_PREFER_IPV6),
            MmkvManager.decodeSettingsBool(AppConfig.PREF_LOCAL_DNS_ENABLED),
            MmkvManager.decodeSettingsBool(AppConfig.PREF_APPEND_HTTP_PROXY),
            MmkvManager.decodeSettingsString(AppConfig.PREF_VPN_DNS).orEmpty().ifBlank { "پیش‌فرض برنامه" },
            MmkvManager.decodeSettingsString(AppConfig.PREF_REMOTE_DNS).orEmpty().ifBlank { "پیش‌فرض برنامه" },
            MmkvManager.decodeSettingsString(AppConfig.PREF_DOMESTIC_DNS).orEmpty().ifBlank { "پیش‌فرض برنامه" },
            MmkvManager.decodeSettingsString(AppConfig.PREF_FRAGMENT_PACKETS).orEmpty().ifBlank { "tlshello" },
            MmkvManager.decodeSettingsString(AppConfig.PREF_FRAGMENT_LENGTH).orEmpty().ifBlank { "50-100" },
            MmkvManager.decodeSettingsString(AppConfig.PREF_FRAGMENT_INTERVAL).orEmpty().ifBlank { "10-20" },
            MmkvManager.decodeSettingsString(AppConfig.PREF_FRAGMENT_MAXSPLIT).orEmpty().ifBlank { "10" },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartConnectScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val probeScope = rememberCoroutineScope()
    var dnsProbeRunning by remember { mutableStateOf(false) }
    var dnsProbeResult by remember { mutableStateOf("برای سنجش DNS شبکه، آزمایش را اجرا کنید.") }
    var dnsOptimizationRunning by remember { mutableStateOf(false) }
    var dnsOptimizationResult by remember { mutableStateOf(SmartConnectPrefs.lastDnsOptimization(context)) }
    var master by remember { mutableStateOf(SmartConnectPrefs.get(context, SmartConnectPrefs.MASTER, false)) }
    var network by remember { mutableStateOf(SmartConnectPrefs.get(context, SmartConnectPrefs.NETWORK, true)) }
    var dns by remember { mutableStateOf(SmartConnectPrefs.get(context, SmartConnectPrefs.DNS, true)) }
    var ipv6 by remember { mutableStateOf(SmartConnectPrefs.get(context, SmartConnectPrefs.IPV6, true)) }
    var fragment by remember { mutableStateOf(SmartConnectPrefs.get(context, SmartConnectPrefs.FRAGMENT, false)) }
    var httpProxy by remember { mutableStateOf(SmartConnectPrefs.get(context, SmartConnectPrefs.HTTP_PROXY, false)) }
    var snapshot by remember(master) {
        mutableStateOf(if (master) SmartNetworkSnapshot.read(context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager) else SmartNetworkSnapshot.EMPTY)
    }
    var transitions by remember { mutableIntStateOf(0) }
    var revision by remember { mutableIntStateOf(0) }
    val profile = remember(revision, master) { if (master) SmartProfileAudit.read() else null }
    val selectedProfile = remember(revision, master) { if (master) SmartSelectedProfileAudit.read() else null }
    var fragmentGuardResult by remember { mutableStateOf(SmartConnectPrefs.lastFragmentGuardResult(context)) }
    var fragmentAdaptationResult by remember { mutableStateOf(SmartConnectPrefs.lastFragmentAdaptation(context)) }
    var httpProxyDecision by remember { mutableStateOf(SmartConnectPrefs.lastHttpProxyDecision(context)) }
    var runtimeDecision by remember { mutableStateOf(SmartConnectPrefs.lastRuntimeDecision(context)) }

    LaunchedEffect(context, master, dns, ipv6, fragment, httpProxy) {
        while (master) {
            delay(1_500L)
            if (dns) dnsOptimizationResult = SmartConnectPrefs.lastDnsOptimization(context)
            if (fragment) {
                fragmentGuardResult = SmartConnectPrefs.lastFragmentGuardResult(context)
                fragmentAdaptationResult = SmartConnectPrefs.lastFragmentAdaptation(context)
            }
            if (httpProxy) httpProxyDecision = SmartConnectPrefs.lastHttpProxyDecision(context)
            if (ipv6) runtimeDecision = SmartConnectPrefs.lastRuntimeDecision(context)
        }
    }

    DisposableEffect(context, master, network, dns, ipv6) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        var registered: ConnectivityManager.NetworkCallback? = null
        if (master && (network || dns || ipv6) && cm != null) {
            val main = Handler(Looper.getMainLooper())
            fun refresh() { main.post { snapshot = SmartNetworkSnapshot.read(cm) } }
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: Network) { main.post { transitions++ }; refresh() }
                override fun onLost(n: Network) { main.post { transitions++ }; refresh() }
                override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) = refresh()
                override fun onLinkPropertiesChanged(n: Network, links: LinkProperties) = refresh()
            }
            try {
                cm.registerDefaultNetworkCallback(cb)
                registered = cb
                refresh()
            } catch (_: RuntimeException) { registered = null }
        }
        onDispose {
            try { registered?.let { cm?.unregisterNetworkCallback(it) } } catch (_: Exception) { }
        }
    }

    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        AppTopBar(title = "هوشمندسازی اتصال", onBackClick = onBack)
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            PreferenceGroupHeader(title = "موتور اصلی")
            SettingsSwitchItem(
                title = "V2 Plas Smart Connect",
                summary = "موتور اختیاری تحلیل شبکه؛ در حالت پیش‌فرض خاموش است.",
                checked = master,
                onCheckedChange = { master = it; SmartConnectPrefs.set(context, SmartConnectPrefs.MASTER, it) },
            )
            SettingsSwitchItem(
                title = "پایش زندهٔ شبکه در داشبورد", summary = "نمایش وضعیت شبکه در زمان باز بودن این صفحه؛ بازیابی handover هستهٔ اتصال در Android 9 به بعد جداگانه و مستقل فعال است.",
                checked = network, enabled = master,
                onCheckedChange = { network = it; SmartConnectPrefs.set(context, SmartConnectPrefs.NETWORK, it) },
            )
            SettingsSwitchItem(
                title = "تحلیل و بهینه‌سازی خودکار DNS", summary = "پس از راه‌اندازی تونل و جابه‌جایی شبکه، resolverهای قابل‌آزمایش را در پس‌زمینه می‌سنجد؛ نتیجه فقط برای همان شبکه و تا ۶ ساعت استفاده می‌شود و تنظیمات دائمی تغییر نمی‌کنند.",
                checked = dns, enabled = master,
                onCheckedChange = { dns = it; SmartConnectPrefs.set(context, SmartConnectPrefs.DNS, it) },
            )
            SettingsSwitchItem(
                title = "ارزیابی سازگاری IPv6", summary = "برای اتصال بعدی، در صورت نبود IPv6 عمومی روی شبکهٔ معتبر مسیر IPv6 را موقتاً غیرفعال می‌کند؛ مقدار ذخیره‌شده تغییر نمی‌کند و اتصال جاری بدون راه‌اندازی مجدد تغییر مسیر نمی‌دهد.",
                checked = ipv6, enabled = master,
                onCheckedChange = { ipv6 = it; SmartConnectPrefs.set(context, SmartConnectPrefs.IPV6, it) },
            )
            SettingsSwitchItem(
                title = "سازگاری و تنظیم تطبیقی Fragment", summary = "Fragment خودکار را فقط برای TLS/REALITY سازگار می‌کند، سقف تقسیم را با توجه به برآورد شبکه محدود می‌کند و آن را از hopهای میانی زنجیره حذف می‌کند؛ Final Mask سفارشی و تنظیمات ذخیره‌شده دست‌نخورده می‌مانند.",
                checked = fragment, enabled = master,
                onCheckedChange = { fragment = it; SmartConnectPrefs.set(context, SmartConnectPrefs.FRAGMENT, it) },
            )
            SettingsSwitchItem(
                title = "اعتبارسنجی HTTP Proxy", summary = "هنگام ساخت رابط VPN، درگاه ذخیره‌شده را بررسی می‌کند؛ Android 10 به بعد فقط پراکسی را پیشنهاد می‌دهد و پذیرش آن از سوی همهٔ برنامه‌ها تضمین نمی‌شود.",
                checked = httpProxy, enabled = master,
                onCheckedChange = { httpProxy = it; SmartConnectPrefs.set(context, SmartConnectPrefs.HTTP_PROXY, it) },
            )

            PreferenceGroupHeader(title = "وضعیت شبکه")
            if (!master) {
                InfoLine("موتور خاموش است؛ هیچ پایش یا تغییری در تنظیمات اتصال انجام نمی‌شود.")
            } else if (network || dns || ipv6) {
                InfoLine("شبکهٔ پیش‌فرض اندروید (ممکن است رابط VPN باشد): ${snapshot.transport}")
                InfoLine("وضعیت اینترنت: ${when { !snapshot.connected -> "اینترنت شناسایی نشد"; snapshot.validated -> "توسط Android تأیید شده"; else -> "اتصال هنوز تأیید نشده" }}")
                if (network) {
                    InfoLine("تغییرات شبکه در این صفحه: $transitions")
                    InfoLine("محدودیت مصرف: ${if (snapshot.metered) "دارای محدودیت از دید Android" else "بدون محدودیت گزارش‌شده"}")
                    InfoLine("برآورد پایین‌دست: ${formatBandwidth(snapshot.downKbps)}")
                    InfoLine("برآورد بالادست: ${formatBandwidth(snapshot.upKbps)}")
                }
                if (dns) InfoLine("DNS گزارش‌شده برای شبکهٔ پیش‌فرض (ممکن است DNS تونل باشد): ${snapshot.dns.joinToString().ifBlank { "گزارش نشده" }}")
                if (ipv6) {
                    InfoLine("IPv4 روی پیوند فعال: ${yesNo(snapshot.ipv4)}")
                    InfoLine("IPv6 روی پیوند فعال: ${yesNo(snapshot.ipv6)}")
                }
            } else InfoLine("پایش شبکه و بررسی DNS/آدرس‌ها خاموش هستند.")

            if (master) SettingsMenuItem(
                title = "به‌روزرسانی بررسی‌ها", subtitle = "خواندن دوبارهٔ وضعیت شبکه و تنظیمات ذخیره‌شده",
                onClick = {
                    snapshot = SmartNetworkSnapshot.read(context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager)
                    revision++
                },
            )
            if (master && (dns || ipv6 || fragment || httpProxy)) {
                val audit = requireNotNull(profile)
                PreferenceGroupHeader(title = "ممیزی تنظیمات فعلی برنامه")
                if (fragment) {
                    PreferenceGroupHeader(title = "سازگاری Fragment با کانفیگ انتخاب‌شده")
                    if (selectedProfile == null) {
                        InfoLine("کانفیگ انتخاب‌شده برای ممیزی در دسترس نیست؛ ابتدا یک کانفیگ شخصی انتخاب کنید.")
                    } else {
                        InfoLine("کانفیگ: ${selectedProfile.name}")
                        InfoLine("نوع: ${selectedProfile.type} · امنیت: ${selectedProfile.security} · شبکه: ${selectedProfile.network}")
                        InfoLine(selectedProfile.guidance)
                    }
                    InfoLine("Fragment ذخیره‌شده: ${yesNo(audit.fragment)}")
                    InfoLine("Fragment packets: ${audit.fragmentPackets} · length: ${audit.fragmentLength} · interval: ${audit.fragmentInterval} · max split: ${audit.fragmentMaxSplit}")
                    InfoLine("Fragment فقط برای TLS/REALITY و مسیرهای سازگار قابل اعمال است. در حالت فعال بودن این محافظ، Fragment خودکار از hopهای میانی دارای dialerProxy حذف می‌شود؛ Final Mask سفارشی تغییر نمی‌کند.")
                    InfoLine("آخرین اجرای واقعی محافظ زنجیره: $fragmentGuardResult")
                    InfoLine("آخرین تنظیم تطبیقی Fragment: $fragmentAdaptationResult")
                }
                if (ipv6) {
                    InfoLine("IPv6 برنامه: ${yesNo(audit.ipv6)}")
                    InfoLine("اولویت IPv6: ${yesNo(audit.preferIpv6)}")
                }
                if (dns) {
                    InfoLine("DNS محلی: ${yesNo(audit.localDns)}")
                    InfoLine("VPN DNS: ${audit.vpnDns}")
                    InfoLine("Remote DNS: ${audit.remoteDns}")
                    InfoLine("Domestic / Direct DNS: ${audit.domesticDns}")
                }
                if (httpProxy) {
                    InfoLine("HTTP Proxy ذخیره‌شده: ${yesNo(audit.httpProxy)}")
                    InfoLine(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Android 10 به بعد: درگاه loopback بررسی می‌شود؛ setHttpProxy فقط توصیه‌ای است و ممکن است بعضی برنامه‌ها آن را نپذیرند." else "این نسخهٔ Android از setHttpProxy در VPN پشتیبانی نمی‌کند؛ تنظیم ذخیره‌شده حفظ می‌شود.")
                    InfoLine("آخرین تصمیم اجرایی: $httpProxyDecision")
                }
                if (ipv6) {
                    val effective = com.v2ray.ang.core.V2PlasSmartConnectEngine.effectiveIpv6Enabled(context, audit.ipv6)
                    InfoLine("IPv6 برای اتصال بعدی: ${if (effective) "قابل استفاده یا نیازمند حفظ تنظیم فعلی" else "به دلیل نبود IPv6 عمومی روی شبکهٔ معتبر، موقتاً غیرفعال می‌شود"}")
                    InfoLine(runtimeDecision)
                    InfoLine("این گزارش فقط وقتی ثبت می‌شود که کد واقعی ساخت VPN یا تنظیم DNS خروجی، تصمیم موتور را اجرا کند؛ پیش‌نمایش این صفحه گزارش اجرایی را تغییر نمی‌دهد.")
                }
            }
            if (master && dns) {
                PreferenceGroupHeader(title = "آزمایش پاسخ DNS شبکه")
                SettingsMenuItem(
                    title = if (dnsProbeRunning) "در حال آزمایش DNS..." else "اجرای آزمایش DNS",
                    subtitle = "resolver شبکهٔ فیزیکی با cache bypass سنجیده می‌شود (Android 10+)؛ این آزمون، Remote/Domestic DNS داخلی Xray را جداگانه اندازه نمی‌گیرد.",
                    onClick = {
                        if (!dnsProbeRunning) {
                            dnsProbeRunning = true
                            probeScope.launch {
                                try {
                                    dnsProbeResult = withContext(Dispatchers.IO) { com.v2ray.ang.core.V2PlasSmartConnectDnsProbe.run(context) }
                                } catch (_: Exception) {
                                    dnsProbeResult = "آزمایش DNS کامل نشد؛ وضعیت شبکه را بررسی کنید."
                                } finally {
                                    dnsProbeRunning = false
                                }
                            }
                        }
                    },
                )
                InfoLine(dnsProbeResult)
                SettingsMenuItem(
                    title = if (dnsOptimizationRunning) "در حال آزمایش Remote/Domestic DNS..." else "بهینه‌سازی DNSهای Xray",
                    subtitle = "Remote DoH از مسیر SOCKS/Xray و Domestic از شبکهٔ فیزیکی سنجیده می‌شود؛ اگر مسیر واقعی در دسترس نباشد، ترتیب DNS تغییر نمی‌کند.",
                    onClick = {
                        if (!dnsOptimizationRunning) {
                            dnsOptimizationRunning = true
                            probeScope.launch {
                                try {
                                    val remote = SettingsManager.getRemoteDnsServers()
                                    val domestic = SettingsManager.getDomesticDnsServers()
                                    val result = withContext(Dispatchers.IO) {
                                        com.v2ray.ang.core.V2PlasSmartConnectDnsProbe.optimize(context, remote, domestic)
                                    }
                                    val stored = result.success && com.v2ray.ang.core.V2PlasSmartConnectEngine.saveDnsOptimization(
                                        context, remote, domestic, result.remoteServers, result.domesticServers,
                                        result.networkFingerprint, result.summary
                                    )
                                    dnsOptimizationResult = if (stored) {
                                        result.summary + " نتیجه برای همین شبکه ذخیره شد؛ همهٔ سرورهای اصلی به‌عنوان fallback حفظ شدند."
                                    } else {
                                        result.summary + " نتیجه ذخیره نشد؛ ترتیب فعلی DNSها حفظ شد."
                                    }
                                } catch (_: Exception) {
                                    dnsOptimizationResult = "بهینه‌سازی DNS کامل نشد؛ تنظیمات ذخیره‌شده تغییری نکرد."
                                } finally {
                                    dnsOptimizationRunning = false
                                }
                            }
                        }
                    },
                )
                InfoLine(dnsOptimizationResult)
                InfoLine("بهینه‌سازی خودکار پس از بالا آمدن هسته و پس از handover شبکه اجرا می‌شود؛ اگر نتیجهٔ معتبرِ همان شبکه تا ۶ ساعت موجود باشد، آزمایش تکرار نمی‌شود. نتیجه در پیکربندی بعدی Xray مصرف می‌شود. با خاموش‌کردن موتور، تغییر فهرست DNS یا تغییر شبکه، ترتیب اصلی کاربر مبنا قرار می‌گیرد.")
            }
            PreferenceGroupHeader(title = "پایداری و بازیابی اتصال")
            InfoLine(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    "هستهٔ پایه از Android 9 به بعد جابه‌جایی شبکهٔ بالادستی را رصد می‌کند و پس از handover، Core را در همان سرویس دوباره بارگذاری می‌کند؛ رابط VPN خاموش نمی‌شود."
                } else {
                    "در Android 8/8.1، مانیتور handover موجود در هستهٔ پایه فعال نیست؛ این صفحه فقط هنگام باز بودن خود وضعیت شبکه را پایش می‌کند."
                }
            )
            InfoLine("بازیابی handover در هستهٔ پایه مستقل از Smart Connect است و با خاموش‌کردن موتور حذف نمی‌شود.")
            InfoLine("تغییرات Smart Connect فقط در پیکربندی موقت اتصال جاری اعمال می‌شوند؛ مقدارهای پایدار MMKV بازنویسی نمی‌شوند. با ساخت پیکربندی بعدی، تنظیمات اصلی کاربر دوباره مبنا قرار می‌گیرند؛ بنابراین بازیابی با snapshot قدیمی و خطر بازنویسی تغییرات جدید کاربر انجام نمی‌شود.")
            PreferenceGroupHeader(title = "مدیریت ترافیک برنامه‌ها")
            InfoLine("تنظیم Per-app VPN فقط مشخص می‌کند کدام برنامه‌ها از تونل عبور کنند؛ API عمومی VpnService اولویت واقعی پهنای‌باند یا تضمین سرعت برای هر برنامه ارائه نمی‌دهد. این نسخه ترافیک برنامه‌ها را محدود یا دست‌کاری نمی‌کند.")
            PreferenceGroupHeader(title = "محدودیت‌ها و ایمنی")
            InfoLine("Smart Connect تنظیمات دائمی کاربر را تغییر نمی‌دهد. DNSهای Remote و Domestic با مسیرهای جداگانه اندازه‌گیری می‌شوند و در صورت موفقیت فقط برای همان شبکه و حداکثر تا ۶ ساعت به‌صورت موقت مرتب می‌شوند؛ Remote DNS فقط از مسیر SOCKS/Xray و Domestic DNS فقط از مسیر مستقیم سنجیده می‌شود و اگر مسیر درست قابل‌آزمایش نباشد، ترتیب اصلی حفظ می‌شود. محافظ Fragment فقط ماسک‌های خودکار را با برآورد شبکه تطبیق می‌دهد؛ HTTP Proxy فقط با درگاه معتبر و ورودی محلی فعال به Android معرفی می‌شود و پذیرش همهٔ برنامه‌ها تضمین نمی‌شود.")
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun InfoLine(value: String) {
    Text(value, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).animateContentSize(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun yesNo(value: Boolean) = if (value) "فعال" else "غیرفعال"
private fun formatBandwidth(kbps: Int?): String = when {
    kbps == null || kbps <= 0 -> "نامشخص"
    kbps >= 1000 -> String.format(java.util.Locale.US, "%.1f Mbps (برآورد Android)", kbps / 1000.0)
    else -> "$kbps Kbps (برآورد Android)"
}
