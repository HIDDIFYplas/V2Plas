// DEST: ui/settings/V2PlasTorActivity.kt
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
import androidx.compose.material3.TextButton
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
import com.v2ray.ang.core.V2PlasTor
import com.v2ray.ang.core.V2PlasTorCore
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar

class V2PlasTorActivity : BaseComponentActivity() {
    @Composable override fun ScreenContent() { TorScreen { finish() } }
}

@Composable
private fun TorCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun TorChoice(title: String, detail: String?, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Column {
            Text(title)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun TorScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var enabled by remember { mutableStateOf(V2PlasTor.enabled) }
    var mode by remember { mutableStateOf(V2PlasTor.mode) }
    var country by remember { mutableStateOf(V2PlasTor.country) }
    var bridge by remember { mutableStateOf(V2PlasTor.bridge) }
    var custom by remember { mutableStateOf(V2PlasTor.customBridges) }
    var pickingCountry by remember { mutableStateOf(false) }
    val log = remember { V2PlasTor.lastLog(context) }

    fun setEnabled(value: Boolean) {
        enabled = value
        V2PlasTor.enabled = value
    }

    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        AppTopBar(title = "تونل Tor", onBackClick = onBack)
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF2B2466), Color(0xFF111D49), Color(0xFF3B1F4F))))
                    .border(1.dp, Color(0xFFBFA2FF).copy(alpha = if (enabled) 0.9f else 0.2f), RoundedCornerShape(24.dp))
                    .clickable { setEnabled(!enabled) }
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (enabled) "تونل Tor روشن است" else "تونل Tor خاموش است",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) Color(0xFFE2D5FF) else Color.White,
                    )
                    Text(
                        when {
                            enabled && V2PlasAether.enabled -> "موتور Aether هم روشن است و اولویت دارد؛ برای استفاده از Tor آن را خاموش کنید."
                            enabled -> "اتصال بعدی همراه کانفیگ از Tor عبور می‌کند."
                            else -> "کانفیگ‌ها مثل حالت عادی کار می‌کنند."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFC9D3FF),
                    )
                }
                Switch(checked = enabled, onCheckedChange = { setEnabled(it) })
            }

            TorCard("ترتیب تونل") {
                TorChoice(
                    "کانفیگ ← Tor (پیشنهادی)",
                    "گوشی ← کانفیگ ← Tor ← اینترنت · سایت‌ها کشور Tor را می‌بینند",
                    mode == V2PlasTorCore.CONFIG_FIRST,
                ) { mode = V2PlasTorCore.CONFIG_FIRST; V2PlasTor.mode = mode }
                TorChoice(
                    "Tor ← کانفیگ",
                    "گوشی ← Tor ← کانفیگ ← اینترنت · سایت‌ها کشور کانفیگ را می‌بینند · فقط کانفیگ TCP · در شبکهٔ فیلترشده به پل نیاز دارد",
                    mode == V2PlasTorCore.TOR_FIRST,
                ) { mode = V2PlasTorCore.TOR_FIRST; V2PlasTor.mode = mode }
            }

            if (mode == V2PlasTorCore.TOR_FIRST) {
                TorCard("پل (فقط برای «Tor ← کانفیگ»)") {
                    listOf(
                        Triple(V2PlasTorCore.BRIDGE_AUTO, "خودکار (پیشنهادی)", "همهٔ پل‌های داخلی"),
                        Triple(V2PlasTorCore.BRIDGE_OBFS4, "obfs4", null),
                        Triple(V2PlasTorCore.BRIDGE_SNOWFLAKE, "Snowflake", "معمولاً کندتر وصل می‌شود"),
                        Triple(V2PlasTorCore.BRIDGE_CUSTOM, "پل شخصی", "از bridges.torproject.org یا ربات @GetBridgesBot"),
                        Triple(V2PlasTorCore.BRIDGE_NONE, "بدون پل", null),
                    ).forEach { (value, title, detail) ->
                        TorChoice(title, detail, bridge == value) { bridge = value; V2PlasTor.bridge = value }
                    }
                    if (bridge == V2PlasTorCore.BRIDGE_CUSTOM) {
                        OutlinedTextField(
                            value = custom,
                            onValueChange = { custom = it; V2PlasTor.customBridges = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("هر پل در یک خط") },
                            textStyle = TextStyle(fontSize = 11.sp, textDirection = TextDirection.Ltr),
                            minLines = 3,
                            maxLines = 8,
                        )
                        Text("پل‌های معتبر: ${V2PlasTorCore.parseBridges(custom).size}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            TorCard("کشور خروجی Tor") {
                val name = V2PlasTorCore.COUNTRIES.firstOrNull { it.first == country }?.second ?: country
                TextButton(onClick = { pickingCountry = !pickingCountry }) {
                    Text("$name  ${if (pickingCountry) "▲" else "▼"}")
                }
                if (pickingCountry) {
                    V2PlasTorCore.COUNTRIES.forEach { (code, title) ->
                        TorChoice(title, null, country == code) {
                            country = code
                            V2PlasTor.country = code
                            pickingCountry = false
                        }
                    }
                }
            }

            TorCard("گزارش آخرین اجرا") {
                if (log.isEmpty()) {
                    Text("هنوز اجرا نشده است.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(log, style = TextStyle(fontSize = 10.sp, textDirection = TextDirection.Ltr, color = MaterialTheme.colorScheme.onSurface))
                }
            }

            Text(
                "Tor به‌تنهایی وصل نمی‌شود و همیشه همراه کانفیگ انتخاب‌شده است. اتصال ممکن است تا سه دقیقه طول بکشد. " +
                    "Tor فقط TCP را عبور می‌دهد، پس در حالت «کانفیگ ← Tor» بعضی تماس‌ها و بازی‌ها کار نمی‌کنند. " +
                    "کانفیگ رایگان از Tor رد نمی‌شود. بعد از تغییر تنظیمات، قطع و دوباره وصل کنید.\n\n" +
                    "Tor از The Tor Project، بستهٔ اندروید از Guardian Project، پل‌ها با lyrebird از The Tor Project.",
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
