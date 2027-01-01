// DEST: ui/settings/V2PlasRouterActivity.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.v2ray.ang.core.V2PlasRouter
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar

class V2PlasRouterActivity : BaseComponentActivity() {
    @Composable override fun ScreenContent() { RouterScreen { finish() } }
}

@Composable
private fun RouterCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun PathRow(badge: String, title: String, path: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(accent.copy(alpha = if (checked) 0.22f else 0.07f))
                .border(1.dp, accent.copy(alpha = if (checked) 0.8f else 0.2f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Text(badge, color = accent, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RouterScreen(onBack: () -> Unit) {
    var enabled by remember { mutableStateOf(V2PlasRouter.enabled) }
    var direct by remember { mutableStateOf(V2PlasRouter.allowDirect) }
    var fragment by remember { mutableStateOf(V2PlasRouter.allowFragment) }
    var cleanIp by remember { mutableStateOf(V2PlasRouter.allowCleanIp) }
    var helper by remember { mutableStateOf(V2PlasRouter.allowHelper) }
    var folderOnly by remember { mutableStateOf(V2PlasRouter.helpersFromSelectedFolder) }
    val report = remember { V2PlasRouter.report }

    fun setEnabled(value: Boolean) {
        enabled = value
        V2PlasRouter.enabled = value
    }

    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        AppTopBar(title = "مسیریاب هوشمند V2 Plas", onBackClick = onBack)
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            // Header in the same blue/violet family as the home power button.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF263D78), Color(0xFF111D49), Color(0xFF0B3B39))))
                    .border(1.dp, Color(0xFF34E3A8).copy(alpha = if (enabled) 0.8f else 0.2f), RoundedCornerShape(24.dp))
                    .clickable { setEnabled(!enabled) }
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (enabled) "مسیریاب روشن است" else "مسیریاب خاموش است",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) Color(0xFF34E3A8) else Color.White,
                    )
                    Text(
                        if (enabled) "دکمهٔ اتصال صفحهٔ اصلی خودش مسیر باز را پیدا می‌کند."
                        else "برنامه و دکمهٔ اتصال مثل حالت عادی کار می‌کنند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFC9D3FF),
                    )
                }
                Switch(checked = enabled, onCheckedChange = { setEnabled(it) })
            }

            RouterCard("مسیرهای مجاز (به همین ترتیب)") {
                PathRow("۱", "اتصال مستقیم", "گوشی ← سرور", direct) { direct = it; V2PlasRouter.allowDirect = it }
                PathRow("۲", "Fragment", "تکه‌تکه کردن شروع اتصال TLS", fragment) {
                    fragment = it; V2PlasRouter.allowFragment = it
                }
                PathRow("۳", "IP تمیز", "گوشی ← IP تمیز CDN ← سرور", cleanIp) {
                    cleanIp = it; V2PlasRouter.allowCleanIp = it
                }
                PathRow("۴", "تونل از کانفیگ سالم", "گوشی ← کانفیگ سالم ← کانفیگ شما", helper) {
                    helper = it; V2PlasRouter.allowHelper = it
                }
            }

            if (helper) {
                RouterCard("کانفیگ‌های کمکی از کجا؟") {
                    listOf(false to "همهٔ پوشه‌ها", true to "فقط پوشهٔ انتخاب‌شده در صفحهٔ سرورها").forEach { (value, title) ->
                        val select = { folderOnly = value; V2PlasRouter.helpersFromSelectedFolder = value }
                        Row(Modifier.fillMaxWidth().clickable(onClick = select), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = folderOnly == value, onClick = select)
                            Text(title)
                        }
                    }
                }
            }

            RouterCard("گزارش آخرین مسیریابی") {
                if (report.isEmpty()) {
                    Text("هنوز مسیریابی انجام نشده است.", style = MaterialTheme.typography.bodySmall)
                } else {
                    report.lines().forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (line.endsWith("✓")) Color(0xFF00C98D) else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Text(
                "تا وقتی مسیریاب روشن است، «تونل V2 Plas» دستی و «انتخاب خودکار» کنار می‌مانند و تنظیماتشان پاک نمی‌شود. " +
                    "در اینترنت ضعیف پیدا کردن مسیر ممکن است چند دقیقه طول بکشد؛ با زدن دوبارهٔ دکمه لغو می‌شود.",
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
