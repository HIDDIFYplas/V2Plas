// DEST: ui/settings/V2PlasTunnelActivity.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.v2ray.ang.core.V2PlasIpFinder
import com.v2ray.ang.core.V2PlasRouter
import com.v2ray.ang.core.V2PlasTunnel
import com.v2ray.ang.core.V2PlasTunnelCore.Mode
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar
import com.v2ray.ang.ui.compose.SettingsSwitchItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class V2PlasTunnelActivity : BaseComponentActivity() {
    @Composable override fun ScreenContent() { TunnelScreen { finish() } }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun TunnelScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(V2PlasTunnel.enabled) }
    var mode by remember { mutableStateOf(V2PlasTunnel.mode) }
    var secondGuid by remember { mutableStateOf(V2PlasTunnel.secondGuid) }
    var ipInChain by remember { mutableStateOf(V2PlasTunnel.useIpInChain) }
    var ipText by remember { mutableStateOf(V2PlasTunnel.ipText) }
    var activeIp by remember { mutableStateOf(V2PlasTunnel.activeIp) }
    var results by remember { mutableStateOf(emptyList<Pair<String, Long>>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    val chain = mode != Mode.CLEAN_IP
    val usesIp = !chain || ipInChain
    val secondName = remember(secondGuid) {
        MmkvManager.decodeServerConfig(secondGuid)?.remarks ?: "انتخاب نشده"
    }

    fun selectIp(ip: String) {
        activeIp = ip
        V2PlasTunnel.activeIp = ip
    }

    fun testIps() {
        val guid = MmkvManager.getSelectServer()
        val ips = V2PlasTunnel.parseIps(ipText)
        if (guid == null) { message = "اول در صفحه اصلی یک کانفیگ انتخاب کنید."; return }
        if (ips.isEmpty()) { message = "هیچ IP معتبری وارد نشده است."; return }
        busy = true
        results = emptyList()
        scope.launch {
            try {
                for ((index, ip) in ips.withIndex()) {
                    message = "در حال تست ${index + 1} از ${ips.size}: $ip"
                    val result = withContext(Dispatchers.IO) { V2PlasTunnel.measure(context, guid, ip) }
                    results = results + (ip to result.delayMillis)
                    if (result.delayMillis < 0 && ips.size == 1) message = result.error.orEmpty()
                }
                val best = results.filter { it.second >= 0 }.minByOrNull { it.second }
                if (best != null) {
                    selectIp(best.first)
                    message = "بهترین IP انتخاب شد: ${best.first}"
                } else if (ips.size > 1) {
                    message = "هیچ IP جواب نداد. تنظیمات و سازگاری کانفیگ را بررسی کنید."
                }
            } finally {
                busy = false
            }
        }
    }

    fun findIps() {
        val guid = MmkvManager.getSelectServer()
        if (guid == null) { message = "اول در صفحه اصلی یک کانفیگ انتخاب کنید."; return }
        busy = true
        results = emptyList()
        message = "در حال پیدا کردن IPهای کانفیگ…"
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) { V2PlasIpFinder.find(context, guid) }
                if (found.error != null) { message = found.error; return@launch }
                val working = mutableListOf<Pair<String, Long>>()
                for ((index, ip) in found.candidates.withIndex()) {
                    message = "تست ${index + 1} از ${found.candidates.size} برای ${found.domain} · سالم: ${working.size}"
                    val delay = withContext(Dispatchers.IO) { V2PlasTunnel.measure(context, guid, ip) }.delayMillis
                    if (delay >= 0) {
                        working += ip to delay
                        results = working.sortedBy { it.second }
                    }
                }
                if (working.isEmpty()) {
                    message = "هیچ IP سالمی پیدا نشد؛ تنظیمات قبلی تغییر نکرد."
                    return@launch
                }
                val sorted = working.sortedBy { it.second }
                ipText = sorted.joinToString("\n") { it.first }
                V2PlasTunnel.ipText = ipText
                selectIp(sorted.first().first)
                message = "${sorted.size} IP سالم پیدا شد؛ بهترین انتخاب شد." +
                    if (sorted.all { it.first in found.own } && sorted.size == 1)
                        " فقط IP خود دامنه جواب داد؛ احتمالاً سرور مستقیم است و پشت CDN نیست." else ""
            } finally {
                busy = false
            }
        }
    }

    fun testRoute() {
        val guid = MmkvManager.getSelectServer()
        if (guid == null) { message = "اول در صفحه اصلی یک کانفیگ انتخاب کنید."; return }
        busy = true
        message = "در حال تست مسیر…"
        scope.launch {
            try {
                val ip = activeIp.ifEmpty { null }
                val result = withContext(Dispatchers.IO) { V2PlasTunnel.measure(context, guid, ip) }
                message = if (result.delayMillis >= 0) "مسیر کار می‌کند · ${result.delayMillis} ms"
                else "ناموفق: ${result.error.orEmpty()}"
            } finally {
                busy = false
            }
        }
    }

    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        AppTopBar(title = "تونل V2 Plas", onBackClick = onBack)
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            SettingsSwitchItem(
                title = "تونل V2 Plas",
                summary = if (enabled) "روشن: اتصال بعدی از مسیر زیر عبور می‌کند."
                else "خاموش: برنامه مثل حالت عادی وصل می‌شود.",
                checked = enabled,
                onCheckedChange = { enabled = it; V2PlasTunnel.enabled = it },
            )

            if (V2PlasRouter.enabled) {
                Section("توجه") {
                    Text("«مسیریاب هوشمند» روشن است؛ تا وقتی روشن باشد این تونل در اتصال استفاده نمی‌شود.")
                }
            }

            Section("حالت تونل") {
                listOf(
                    Triple(Mode.CLEAN_IP, "IP تمیز", "گوشی ← IP تمیز ← سرور کانفیگ ← اینترنت"),
                    Triple(Mode.CHAIN, "زنجیره", "گوشی ← کانفیگ دوم ← کانفیگ اصلی ← اینترنت"),
                    Triple(Mode.CHAIN_REVERSED, "زنجیره معکوس", "گوشی ← کانفیگ اصلی ← کانفیگ دوم ← اینترنت"),
                ).forEach { (value, title, path) ->
                    val select = { mode = value; V2PlasTunnel.mode = value; message = "" }
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = select),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == value, onClick = select, enabled = !busy)
                        Column {
                            Text(title)
                            Text(path, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (chain) {
                Section("کانفیگ دوم") {
                    Text(secondName)
                    OutlinedButton(onClick = { picking = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("انتخاب از لیست کانفیگ‌ها")
                    }
                    Text("کانفیگ اصلی همان کانفیگ انتخاب‌شده در صفحه اصلی است.", style = MaterialTheme.typography.bodySmall)
                }
                SettingsSwitchItem(
                    title = "IP تمیز روی تونل بیرونی",
                    summary = "آدرس کانفیگی که مستقیم وصل می‌شود با IP تمیز عوض می‌شود.",
                    checked = ipInChain,
                    onCheckedChange = { ipInChain = it; V2PlasTunnel.useIpInChain = it },
                )
            }

            if (usesIp) {
                Section("IP تمیز") {
                    OutlinedTextField(
                        value = ipText,
                        onValueChange = { ipText = it; V2PlasTunnel.ipText = it },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        minLines = 3,
                        textStyle = TextStyle(textDirection = TextDirection.Ltr, color = MaterialTheme.colorScheme.onSurface),
                        label = { Text("هر خط یک IP (حداکثر ${V2PlasTunnel.MAX_IPS})") },
                    )
                    OutlinedButton(onClick = { findIps() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("پیدا کردن خودکار IP")
                    }
                    Button(onClick = { testIps() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("تأیید و تست IPها")
                    }
                    Text(if (activeIp.isEmpty()) "IP فعال: انتخاب نشده" else "IP فعال: $activeIp")
                    results.forEach { (ip, time) ->
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !busy && time >= 0) { selectIp(ip) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = activeIp == ip, onClick = { selectIp(ip) }, enabled = !busy && time >= 0)
                            Text(if (time >= 0) "$ip · $time ms" else "$ip · ناموفق")
                        }
                    }
                    Text("IP باید متعلق به همان CDN کانفیگ باشد.", style = MaterialTheme.typography.bodySmall)
                }
            }

            Section("بررسی") {
                OutlinedButton(onClick = { testRoute() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "در حال تست…" else "تست کامل مسیر")
                }
                if (message.isNotEmpty()) Text(message)
                val status = V2PlasTunnel.lastStatus
                if (status.isNotEmpty()) Text("آخرین اتصال: $status", style = MaterialTheme.typography.bodySmall)
                Text("بعد از تغییر تنظیمات، اتصال را قطع و دوباره وصل کنید.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (picking) {
        val candidates = remember { V2PlasTunnel.secondCandidates() }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("کانفیگ دوم") },
            text = {
                if (candidates.isEmpty()) {
                    Text("کانفیگ سازگار دیگری وجود ندارد.")
                } else {
                    LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(candidates, key = { it.first }) { (guid, name) ->
                            Text(
                                name,
                                Modifier.fillMaxWidth().clickable {
                                    secondGuid = guid
                                    V2PlasTunnel.secondGuid = guid
                                    picking = false
                                }.padding(vertical = 12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("بستن") } },
        )
    }
}
