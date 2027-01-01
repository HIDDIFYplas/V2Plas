// DEST: ui/settings/V2PlasAetherActivity.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.core.V2PlasAether
import com.v2ray.ang.core.V2PlasAetherCore
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar

class V2PlasAetherActivity : BaseComponentActivity() {
    @Composable override fun ScreenContent() { AetherScreen { finish() } }
}

@Composable
private fun AetherCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun Choice(title: String, detail: String, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleRow(title: String, detail: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun AetherScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val supported = remember { V2PlasAether.supported(context) }
    var enabled by remember { mutableStateOf(V2PlasAether.enabled) }
    var protocol by remember { mutableStateOf(V2PlasAether.protocol) }
    var scan by remember { mutableStateOf(V2PlasAether.scan) }
    var noize by remember { mutableStateOf(V2PlasAether.noize) }
    var ipMode by remember { mutableStateOf(V2PlasAether.ipMode) }
    var quickReconnect by remember { mutableStateOf(V2PlasAether.quickReconnect) }
    var echEnabled by remember { mutableStateOf(V2PlasAether.echEnabled) }
    var tlsVerify by remember { mutableStateOf(V2PlasAether.tlsVerify) }
    var nat64Mode by remember { mutableStateOf(V2PlasAether.nat64Mode) }
    var fragment by remember { mutableStateOf(V2PlasAether.fragment) }
    var fragmentSize by remember { mutableStateOf(V2PlasAether.fragmentSize) }
    var fragmentDelay by remember { mutableStateOf(V2PlasAether.fragmentDelay) }
    var routeBlock by remember { mutableStateOf(V2PlasAether.routeBlock) }
    var routeDirect by remember { mutableStateOf(V2PlasAether.routeDirect) }
    var mode by remember { mutableStateOf(V2PlasAether.mode) }
    var torMode by remember { mutableStateOf(V2PlasAether.torMode) }
    var torBridgeMode by remember { mutableStateOf(V2PlasAether.torBridgeMode) }
    var torRelayMode by remember { mutableStateOf(V2PlasAether.torRelayMode) }
    var torRelayPorts by remember { mutableStateOf(V2PlasAether.torRelayPorts) }
    var torBridges by remember { mutableStateOf(V2PlasAether.torBridges) }
    var psiphonMode by remember { mutableStateOf(V2PlasAether.psiphonMode) }
    var psiphonShape by remember { mutableStateOf(V2PlasAether.psiphonShape) }
    var psiphonRegion by remember { mutableStateOf(V2PlasAether.psiphonRegion) }
    var psiphonServerEntries by remember { mutableStateOf(V2PlasAether.psiphonServerEntries) }
    val log = remember { V2PlasAether.lastLog }

    fun setEnabled(value: Boolean) {
        if (!supported && value) return
        enabled = value
        V2PlasAether.enabled = value
    }

    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        AppTopBar(title = "تونل Aether", onBackClick = onBack)
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF4A1826), Color(0xFF111D49), Color(0xFF551A22))))
                    .border(1.dp, Color(0xFFFF5A66).copy(alpha = if (enabled) 0.9f else 0.2f), RoundedCornerShape(24.dp))
                    .clickable { setEnabled(!enabled) }
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (enabled) "موتور شبکه فعال است" else "موتور شبکه غیرفعال است",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) Color(0xFFFFB9BE) else Color.White,
                    )
                    Text(
                        when {
                            !supported -> "کتابخانهٔ موتور شبکه برای این معماری در بستهٔ برنامه موجود نیست."
                            enabled && mode == V2PlasAetherCore.ONLY_AETHER -> "Aether در اتصال بعدی به‌تنهایی مسیر خروجی اینترنت خواهد بود."
                            enabled -> "Aether در اتصال بعدی همراه کانفیگ انتخاب‌شده اجرا می‌شود."
                            else -> "با خاموش‌بودن این موتور، اتصال عادی V2 Plas بدون تغییر اجرا می‌شود."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFC9D3FF),
                    )
                }
                Switch(checked = enabled, onCheckedChange = { setEnabled(it) }, enabled = supported)
            }

            AetherCard("حالت اتصال Aether") {
                Choice("همراه کانفیگ", "گوشی → تونل Aether → کانفیگ انتخاب‌شدهٔ V2 Plas → اینترنت", mode == V2PlasAetherCore.WITH_CONFIG) {
                    mode = V2PlasAetherCore.WITH_CONFIG
                    V2PlasAether.mode = mode
                }
                Choice("فقط Aether", "گوشی → تونل Aether → اینترنت؛ خروجی کانفیگ V2 Plas در این حالت استفاده نمی‌شود.", mode == V2PlasAetherCore.ONLY_AETHER) {
                    mode = V2PlasAetherCore.ONLY_AETHER
                    V2PlasAether.mode = mode
                }
            }

            AetherCard("معماری اتصال") {
                Text(
                    if (mode == V2PlasAetherCore.ONLY_AETHER)
                        "گوشی → Aether → اینترنت"
                    else
                        "گوشی → تونل Aether → کانفیگ انتخاب‌شدهٔ V2 Plas → اینترنت",
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (mode == V2PlasAetherCore.ONLY_AETHER)
                        "در این حالت اتصال خروجی فقط از SOCKS محلی Aether عبور می‌کند و سرور انتخاب‌شدهٔ V2 Plas به‌عنوان پراکسی خروجی استفاده نمی‌شود."
                    else
                        "Aether به‌صورت کتابخانهٔ بومی اجرا می‌شود و ارتباط شبکه‌ای کانفیگ انتخاب‌شده را حمل می‌کند. اتصال همچنان با دکمهٔ عادی V2 Plas مدیریت می‌شود.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AetherCard("Tor داخلی Aether") {
                listOf(
                    Triple(V2PlasAetherCore.OFF, "خاموش", "بدون لایهٔ Tor"),
                    Triple(V2PlasAetherCore.CHAIN, "Tor داخل تونل Aether", "Aether → تونل اصلی → Tor → اینترنت"),
                    Triple(V2PlasAetherCore.REVERSE, "تونل Aether از مسیر Tor", "Aether از اتصال Tor برای رسیدن به دروازه استفاده می‌کند؛ فقط پروتکل‌های TCP-compatible"),
                    Triple(V2PlasAetherCore.ONLY, "فقط Tor", "بدون تونل اصلی Aether؛ پراکسی خروجی Tor"),
                ).forEach { (value, title, detail) ->
                    Choice(title, detail, torMode == value) {
                        torMode = value
                        V2PlasAether.torMode = value
                    }
                }
                if (torMode != V2PlasAetherCore.OFF) {
                    Text("پل‌های Tor", style = MaterialTheme.typography.titleSmall)
                    listOf(
                        Triple("auto", "خودکار", "دریافت و انتخاب خودکار پل‌ها"),
                        Triple("none", "بدون پل", "اتصال مستقیم Tor"),
                        Triple("custom", "پل‌های سفارشی", "هر خط یک Bridge معتبر"),
                    ).forEach { (value, title, detail) ->
                        Choice(title, detail, torBridgeMode == value) {
                            torBridgeMode = value
                            V2PlasAether.torBridgeMode = value
                        }
                    }
                    Text("منابع سرورهای خروجی Tor", style = MaterialTheme.typography.titleSmall)
                    listOf(
                        Triple("auto", "خودکار", "ترکیب منابع در دسترس Tor"),
                        Triple("only", "فقط رله‌های عمومی", "استفاده از فهرست رله‌های عمومی"),
                        Triple("off", "خاموش", "فقط پل‌ها؛ بدون اسکن رله‌های عمومی"),
                    ).forEach { (value, title, detail) ->
                        Choice(title, detail, torRelayMode == value) {
                            torRelayMode = value
                            V2PlasAether.torRelayMode = value
                        }
                    }
                    Text("پورت‌های قابل بررسی", style = MaterialTheme.typography.titleSmall)
                    listOf(
                        Triple("web", "پورت‌های وب", "۸۰ و ۴۴۳"),
                        Triple("any", "همهٔ پورت‌های مجاز", "دامنهٔ گسترده‌تر پورت‌ها"),
                    ).forEach { (value, title, detail) ->
                        Choice(title, detail, torRelayPorts == value) {
                            torRelayPorts = value
                            V2PlasAether.torRelayPorts = value
                        }
                    }
                    if (torBridgeMode == "custom") {
                        OutlinedTextField(
                            value = torBridges,
                            onValueChange = { torBridges = it; V2PlasAether.torBridges = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("آدرس پل‌های Tor") },
                            placeholder = { Text("هر پل در یک خط") },
                            minLines = 3,
                            maxLines = 8,
                            textStyle = TextStyle(fontSize = 11.sp, textDirection = TextDirection.Ltr),
                        )
                    }
                }
            }

            AetherCard("Psiphon داخلی Aether") {
                listOf(
                    Triple(V2PlasAetherCore.OFF, "خاموش", "بدون Psiphon"),
                    Triple(V2PlasAetherCore.CHAIN, "Psiphon داخل تونل Aether", "Aether → تونل اصلی → Psiphon → اینترنت"),
                    Triple(V2PlasAetherCore.REVERSE, "تونل Aether از مسیر Psiphon", "دروازهٔ Aether از مسیر Psiphon پیدا می‌شود؛ حامل TCP"),
                    Triple(V2PlasAetherCore.ONLY, "فقط Psiphon", "بدون تونل اصلی Aether؛ پراکسی خروجی Psiphon"),
                ).forEach { (value, title, detail) ->
                    Choice(title, detail, psiphonMode == value) {
                        psiphonMode = value
                        V2PlasAether.psiphonMode = value
                    }
                }
                if (psiphonMode != V2PlasAetherCore.OFF) {
                    listOf(
                        Triple("auto", "خودکار", "انتخاب خودکار روش اتصال"),
                        Triple("cdn", "CDN", "اتصال fronted از طریق CDN"),
                        Triple("direct", "مستقیم", "بدون CDN fronting"),
                    ).forEach { (value, title, detail) ->
                        Choice(title, detail, psiphonShape == value) {
                            psiphonShape = value
                            V2PlasAether.psiphonShape = value
                        }
                    }
                    OutlinedTextField(
                        value = psiphonRegion,
                        onValueChange = { psiphonRegion = it.filter(Char::isLetter).uppercase().take(2); V2PlasAether.psiphonRegion = psiphonRegion },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("کشور خروجی (کد دوحرفی، اختیاری؛ مثل DE)") },
                        singleLine = true,
                        textStyle = TextStyle(textDirection = TextDirection.Ltr),
                    )
                    OutlinedTextField(
                        value = psiphonServerEntries,
                        onValueChange = { psiphonServerEntries = it; V2PlasAether.psiphonServerEntries = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("فهرست سرورهای Psiphon (اختیاری)") },
                        placeholder = { Text("Server entries؛ هر ورودی در یک خط") },
                        minLines = 3,
                        maxLines = 8,
                        textStyle = TextStyle(fontSize = 10.sp, textDirection = TextDirection.Ltr),
                    )
                    Text("Psiphon برای اجرا به کتابخانهٔ بومی همراه برنامه نیاز دارد؛ اگر فایل آن موجود نباشد اتصال به‌صورت امن متوقف می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            AetherCard("پروتکل تونل") {
                listOf(
                    Triple(V2PlasAetherCore.MASQUE, "MASQUE · HTTP/3", "حامل QUIC؛ حالت پیش‌فرض"),
                    Triple(V2PlasAetherCore.MASQUE_H2, "MASQUE · HTTP/2", "حامل TCP؛ دارای تنظیم Fragment"),
                    Triple(V2PlasAetherCore.WIREGUARD, "WireGuard", "تونل مبتنی بر UDP"),
                    Triple(V2PlasAetherCore.GOOL, "Gool · HTTP/3", "WireGuard درون MASQUE/QUIC"),
                    Triple(V2PlasAetherCore.GOOL_H2, "Gool · HTTP/2", "WireGuard درون MASQUE/TCP"),
                    Triple(V2PlasAetherCore.GOOL_CLASSIC, "Gool Classic", "WireGuard درون WireGuard"),
                    Triple(V2PlasAetherCore.MIM, "MASQUE-in-MASQUE · HTTP/3", "دو لایه MASQUE/QUIC"),
                    Triple(V2PlasAetherCore.MIM_H2, "MASQUE-in-MASQUE · HTTP/2", "دو لایه MASQUE/TCP"),
                ).forEach { (value, title, detail) ->
                    Choice(title, detail, protocol == value) {
                        protocol = value
                        V2PlasAether.protocol = value
                    }
                }
                if (protocol in listOf(V2PlasAetherCore.MASQUE_H2, V2PlasAetherCore.GOOL_H2, V2PlasAetherCore.MIM_H2)) {
                    ToggleRow("Fragment در شروع TLS", "فقط برای MASQUE روی HTTP/2 اعمال می‌شود.", fragment) {
                        fragment = it
                        V2PlasAether.fragment = it
                    }
                    OutlinedTextField(
                        value = fragmentSize,
                        onValueChange = { fragmentSize = it; V2PlasAether.fragmentSize = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("اندازهٔ قطعه · مثال 8-16") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = fragmentDelay,
                        onValueChange = { fragmentDelay = it; V2PlasAether.fragmentDelay = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("تأخیر قطعه · مثال 2-10 ms") },
                        singleLine = true,
                    )
                }
            }

            AetherCard("کشف و انتخاب مسیر") {
                listOf(
                    Triple("turbo", "Turbo", "توقف پس از اولین مسیر پاسخ‌گو"),
                    Triple("balanced", "Balanced", "جمع‌آوری چند گزینه و انتخاب سریع‌تر"),
                    Triple("thorough", "Thorough", "بررسی گسترده‌تر مسیرها"),
                    Triple("verified", "Verified", "اتکا به مسیرهای تأییدشده"),
                    Triple("ironclad", "Ironclad", "اعتبارسنجی تونل و ترافیک واقعی"),
                ).forEach { (value, title, detail) ->
                    Choice(title, detail, scan == value) { scan = value; V2PlasAether.scan = value }
                }
                ToggleRow("اتصال مجدد سریع", "استفاده از آخرین درگاه سالم پیش از اسکن مجدد.", quickReconnect) {
                    quickReconnect = it
                    V2PlasAether.quickReconnect = it
                }
            }

            if (protocol == V2PlasAetherCore.GOOL || protocol == V2PlasAetherCore.GOOL_H2) {
                AetherCard("خروج NAT64 برای Gool") {
                    listOf(
                        Triple("auto", "خودکار", "انتخاب خودکار NAT64 سالم در کشورهای پشتیبانی‌شده"),
                        Triple("NL", "هلند", "فقط NAT64های هلند"),
                        Triple("GB", "بریتانیا", "فقط NAT64های بریتانیا"),
                        Triple("FI", "فنلاند", "فقط NAT64های فنلاند"),
                        Triple("US", "آمریکا", "فقط NAT64های آمریکا"),
                        Triple("off", "خاموش", "اتصال مستقیم Gool به همتای WireGuard"),
                    ).forEach { (value, title, detail) ->
                        Choice(title, detail, nat64Mode == value) {
                            nat64Mode = value
                            V2PlasAether.nat64Mode = value
                        }
                    }
                }
            }

            AetherCard("پروفایل مبهم‌سازی") {
                listOf(
                    Triple("off", "خاموش", "بدون لایهٔ اضافی"),
                    Triple("light", "سبک", "سربار کمتر"),
                    Triple("firewall", "Firewall", "پروفایل پیش‌فرض سخت‌گیرانه"),
                    Triple("balanced", "متعادل", "تعادل میان سازگاری و سربار"),
                    Triple("gfw", "GFW", "پروفایل مخصوص شبکه‌های محدود"),
                    Triple("aggressive", "تهاجمی", "مبهم‌سازی بیشتر با سربار احتمالی"),
                ).forEach { (value, title, detail) ->
                    Choice(title, detail, noize == value) { noize = value; V2PlasAether.noize = value }
                }
            }

            AetherCard("امنیت TLS") {
                ToggleRow("Encrypted Client Hello (ECH)", "در تونل‌های MASQUE، در صورت دسترسی به پیکربندی ECH نام سرور در ClientHello رمز می‌شود.", echEnabled) {
                    echEnabled = it
                    V2PlasAether.echEnabled = it
                }
                ToggleRow("اعتبارسنجی TLS", "اعتبار گواهی دروازهٔ MASQUE نیز بررسی شود؛ ممکن است با بعضی دروازه‌ها سازگار نباشد.", tlsVerify) {
                    tlsVerify = it
                    V2PlasAether.tlsVerify = it
                }
            }

            AetherCard("خانوادهٔ IP") {
                listOf(
                    Triple("v4", "IPv4", "فقط IPv4"),
                    Triple("v6", "IPv6", "فقط IPv6"),
                    Triple("both", "دوگانه", "IPv4 و IPv6"),
                ).forEach { (value, title, detail) ->
                    Choice(title, detail, ipMode == value) { ipMode = value; V2PlasAether.ipMode = value }
                }
            }

            AetherCard("قواعد مسیریابی") {
                Text("مقدارها را با ویرگول جدا کنید؛ دامنه، IP یا پورت. مقصدهای بخش مسدودسازی رد می‌شوند؛ مقصدهای بخش مستقیم از تونل داخلی عبور نمی‌کنند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = routeBlock,
                    onValueChange = { routeBlock = it; V2PlasAether.routeBlock = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("مسدودکردن مقصدها") },
                    placeholder = { Text("example.com, 203.0.113.10") },
                )
                OutlinedTextField(
                    value = routeDirect,
                    onValueChange = { routeDirect = it; V2PlasAether.routeDirect = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("خروج مستقیم مقصدها از تونل داخلی") },
                    placeholder = { Text("example.org, 198.51.100.20") },
                )
            }

            AetherCard("گزارش آخرین اجرا") {
                if (log.isEmpty()) {
                    Text("هنوز اجرایی ثبت نشده است.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(log, style = TextStyle(fontSize = 10.sp, textDirection = TextDirection.Ltr, color = MaterialTheme.colorScheme.onSurface))
                }
            }

            Text(
                "تنظیمات جدید در اتصال بعدی اعمال می‌شوند. موتور شبکه از طریق رابط بومی و درون‌فرایندی اجرا می‌شود؛ هیچ فرایند اجرایی یا رابط کاربری جداگانه‌ای ساخته نمی‌شود. اتصال همچنان زیر کنترل سرویس VPN خود V2 Plas است. جزئیات منشأ و مجوز جزء در فایل THIRD_PARTY_NOTICES.md آمده است.",
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
