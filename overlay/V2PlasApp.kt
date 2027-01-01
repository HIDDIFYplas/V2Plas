// DEST: ui/main/V2PlasApp.kt
package com.v2ray.ang.ui.main

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.TrafficStats
import android.os.Process
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.v2ray.ang.core.V2PlasTunnel
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.core.V2PlasAether
import com.v2ray.ang.core.V2PlasTor
import com.v2ray.ang.core.V2PlasRouter
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.dto.RealPingEvent
import com.v2ray.ang.service.RealPingWorkerService
import com.v2ray.ang.ui.compose.LocalV2PlasTvFocusIndication
import com.v2ray.ang.ui.transfer.TransferActivity
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// ---------------------------------------------------------------------------
// V2 Plas main UI: Home (power button, timer, traffic) + bottom navigation.
// The server list, import, routing and settings screens are the original ones.
// ---------------------------------------------------------------------------

private val BgTop = Color(0xFF070B1F)
private val BgBottom = Color(0xFF0B1238)
private val Accent = Color(0xFF4C8DFF)
private val Violet = Color(0xFF8B5CF6)
private val VioletSoft = Color(0xFFB794FF)
private val Cyan = Color(0xFF3DD6E8)
private val TextMain = Color(0xFFE6E9FF)
private val TextDim = Color(0xFF9FB0FF)
private val NavIdle = Color(0xFF7F8CC8)
private val Green = Color(0xFF00C98D)
private val RouteColor = Color(0xFF34E3A8)

/** Ring colors of the power button while a special connection mode is on. */
private class RingLook(val main: Color, val light: Color, val deep: Color, val pieces: Boolean = false)
private val TorRing = RingLook(Color(0xFFBFA2FF), Color(0xFFE2D5FF), Color(0xFF9D7BF5))
/** Look only: Aether is on, in any of its modes. */
private val AetherRing = RingLook(Color(0xFFFF4752), Color(0xFFFF7B83), Color(0xFFD42B39))
private val AetherRingConnected = RingLook(Color(0xFFFF4752), Color(0xFFFF7B83), Color(0xFFD42B39), pieces = true)

private const val STAR_ANIMATION_PREF = "v2plas_animated_stars"
private const val SMART_SELECT_AUTO_MODE_PREF = "v2plas_smart_select_auto_mode_v1"

private val menuDestinations = listOf(
    MainDestination.Routing,
    MainDestination.Subscriptions,
    MainDestination.PerAppProxy,
    MainDestination.UserAssets,
    MainDestination.Logcat,
    MainDestination.BackupRestore,
    MainDestination.About,
)

/** Live numbers for the Home screen. All values come from Android's own traffic counters. */
private class LiveStats {
    var connectedSince by mutableStateOf(0L)
    var tick by mutableStateOf(0L)
    var rxSession by mutableStateOf(0L)
    var txSession by mutableStateOf(0L)
    var rxSpeed by mutableStateOf(0L)
    var txSpeed by mutableStateOf(0L)
    val histDown = mutableStateListOf<Float>()
    val histUp = mutableStateListOf<Float>()
    var baseRx = 0L
    var baseTx = 0L
    var isFreeSession by mutableStateOf(false)
    var freeRemainingMs by mutableStateOf(0L)
    var freeUsedBytes by mutableStateOf(0L)
    var freeLimitBytes by mutableStateOf(0L)
    var quotaMessage by mutableStateOf<String?>(null)

    fun reset() {
        connectedSince = 0L
        tick = 0L
        rxSession = 0L
        txSession = 0L
        rxSpeed = 0L
        txSpeed = 0L
        histDown.clear()
        histUp.clear()
        isFreeSession = false
        freeRemainingMs = 0L
        freeUsedBytes = 0L
        freeLimitBytes = 0L
        quotaMessage = null
    }
}

private fun Context.findLifecycleOwner(): LifecycleOwner? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is LifecycleOwner) return c
        c = c.baseContext
    }
    return null
}

/** Persistent per-connection quota bookkeeping for the isolated free profile. */
internal object FreeQuotaSessionStore {
    private const val ACTIVE = "v2plas_free_session_active_v1"
    private const val START_ELAPSED = "v2plas_free_session_start_elapsed_v1"
    private const val BASE_RX = "v2plas_free_session_base_rx_v1"
    private const val BASE_TX = "v2plas_free_session_base_tx_v1"

    data class Session(val startElapsed: Long, val baseRx: Long, val baseTx: Long, val invalid: Boolean)

    @Synchronized
    fun prepareNewConnection() {
        // Called only after the ad and the additional 10-second delay have completed.
        MmkvManager.encodeSettings(ACTIVE, false)
    }

    @Synchronized
    fun finish() {
        MmkvManager.encodeSettings(ACTIVE, false)
    }

    @Synchronized
    fun startOrResume(uid: Int): Session {
        val now = SystemClock.elapsedRealtime()
        val active = MmkvManager.decodeSettingsBool(ACTIVE, false)
        // Store Long values as decimal strings to use the MMKV string API consistently.
        val savedStart = MmkvManager.decodeSettingsString(START_ELAPSED)?.toLongOrNull() ?: 0L
        val savedRx = MmkvManager.decodeSettingsString(BASE_RX)?.toLongOrNull() ?: -1L
        val savedTx = MmkvManager.decodeSettingsString(BASE_TX)?.toLongOrNull() ?: -1L
        if (active && savedStart > 0L) {
            // elapsedRealtime resets on reboot. A rebooted session is expired rather than renewed.
            if (now < savedStart || savedRx < 0L || savedTx < 0L) {
                return Session(now, -1L, -1L, true)
            }
            return Session(savedStart, savedRx, savedTx, false)
        }
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        MmkvManager.encodeSettings(ACTIVE, true)
        MmkvManager.encodeSettings(START_ELAPSED, now.toString())
        MmkvManager.encodeSettings(BASE_RX, rx.toString())
        MmkvManager.encodeSettings(BASE_TX, tx.toString())
        return Session(now, rx, tx, rx < 0L || tx < 0L)
    }
}

/** Samples continuously while the root UI is composed, including while another tab is visible. */
@Composable
private fun TrackLiveStats(
    isRunning: Boolean,
    isFreeSession: Boolean,
    limits: FreeConfigSettings,
    stats: LiveStats,
    onFreeLimitReached: (String) -> Unit,
) {
    val latestLimitCallback by rememberUpdatedState(onFreeLimitReached)
    LaunchedEffect(
        isRunning,
        isFreeSession,
        if (isFreeSession) limits.timeLimitMillis else 0L,
        if (isFreeSession) limits.volumeLimitBytes else 0L,
    ) {
        if (!isRunning) {
            stats.reset()
            return@LaunchedEffect
        }
        val uid = Process.myUid()
        val session = if (isFreeSession) {
            FreeQuotaSessionStore.startOrResume(uid)
        } else {
            FreeQuotaSessionStore.Session(
                startElapsed = SystemClock.elapsedRealtime(),
                baseRx = TrafficStats.getUidRxBytes(uid),
                baseTx = TrafficStats.getUidTxBytes(uid),
                invalid = false,
            )
        }
        stats.baseRx = session.baseRx
        stats.baseTx = session.baseTx
        stats.connectedSince = session.startElapsed
        stats.tick = session.startElapsed
        stats.isFreeSession = isFreeSession
        stats.freeLimitBytes = limits.volumeLimitBytes
        stats.freeUsedBytes = 0L
        stats.freeRemainingMs = if (limits.timeLimitMillis > 0L) limits.timeLimitMillis else 0L

        if (isFreeSession && session.invalid && limits.volumeLimitBytes > 0L) {
            val message = "آمار ترافیک در دسترس نیست؛ اتصال رایگان برای جلوگیری از عبور از سقف مصرف قطع شد."
            stats.quotaMessage = message
            latestLimitCallback(message)
            return@LaunchedEffect
        }

        var lastRx = TrafficStats.getUidRxBytes(uid)
        var lastTx = TrafficStats.getUidTxBytes(uid)
        var lastT = SystemClock.elapsedRealtime()
        var limitTriggered = false
        while (true) {
            delay(if (isFreeSession) 500L else 1000L)
            val now = SystemClock.elapsedRealtime()
            val rx = TrafficStats.getUidRxBytes(uid)
            val tx = TrafficStats.getUidTxBytes(uid)
            val dt = (now - lastT).coerceAtLeast(1L) / 1000f
            if (rx >= 0L && lastRx >= 0L) {
                stats.rxSpeed = ((rx - lastRx) / dt).toLong().coerceAtLeast(0L)
                stats.rxSession = (rx - stats.baseRx).coerceAtLeast(0L)
            }
            if (tx >= 0L && lastTx >= 0L) {
                stats.txSpeed = ((tx - lastTx) / dt).toLong().coerceAtLeast(0L)
                stats.txSession = (tx - stats.baseTx).coerceAtLeast(0L)
            }
            lastRx = rx
            lastTx = tx
            lastT = now
            stats.tick = now
            stats.histDown.add(stats.rxSpeed.toFloat())
            if (stats.histDown.size > 40) stats.histDown.removeAt(0)
            stats.histUp.add(stats.txSpeed.toFloat())
            if (stats.histUp.size > 40) stats.histUp.removeAt(0)

            if (isFreeSession && !limitTriggered) {
                val elapsed = (now - session.startElapsed).coerceAtLeast(0L)
                stats.freeRemainingMs = if (limits.timeLimitMillis > 0L) {
                    (limits.timeLimitMillis - elapsed).coerceAtLeast(0L)
                } else 0L
                stats.freeUsedBytes = if (stats.rxSession > Long.MAX_VALUE - stats.txSession) {
                    Long.MAX_VALUE
                } else stats.rxSession + stats.txSession

                val timeReached = limits.timeLimitMillis > 0L && elapsed >= limits.timeLimitMillis
                val countersInvalid = limits.volumeLimitBytes > 0L &&
                    (rx < 0L || tx < 0L || lastRx < 0L || lastTx < 0L ||
                        rx < stats.baseRx || tx < stats.baseTx)
                val volumeReached = limits.volumeLimitBytes > 0L &&
                    stats.freeUsedBytes >= limits.volumeLimitBytes
                if (timeReached || countersInvalid || volumeReached) {
                    limitTriggered = true
                    val message = when {
                        timeReached -> "سهمیه زمانی کانفیگ رایگان تمام شد."
                        countersInvalid -> "شمارنده مصرف در دسترس نیست؛ اتصال رایگان قطع شد."
                        else -> "سهمیه حجم کانفیگ رایگان تمام شد."
                    }
                    stats.quotaMessage = message
                    latestLimitCallback(message)
                    break
                }
            }
        }
    }
}

private suspend fun loadAdImage(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
    if (url.isBlank()) return@withContext null
    var connection: HttpURLConnection? = null
    try {
        val parsed = URL(url)
        if (!parsed.protocol.equals("https", ignoreCase = true)) return@withContext null
        connection = (parsed.openConnection() as HttpURLConnection).apply {
            connectTimeout = 7_000
            readTimeout = 7_000
            instanceFollowRedirects = false
        }
        if (connection.responseCode !in 200..299) return@withContext null
        val type = connection.contentType.orEmpty()
        if (!type.startsWith("image/", ignoreCase = true)) return@withContext null
        val declared = connection.contentLengthLong
        if (declared > 4L * 1024L * 1024L) return@withContext null
        val bytes = connection.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > 4 * 1024 * 1024) return@withContext null
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    } finally {
        connection?.disconnect()
    }
}

private fun formatBytes(b: Long): String {
    val v = b.toDouble()
    return when {
        b < 1024L -> "$b B"
        b < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", v / 1024.0)
        b < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", v / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", v / (1024.0 * 1024.0 * 1024.0))
    }
}

private fun pingTint(delayMs: Long): Color = when {
    delayMs < 0L -> Color(0xFFFF4D5E)
    delayMs < 80L -> Color(0xFF35F59A)
    delayMs < 200L -> Color(0xFF9BE7A3)
    delayMs < 300L -> Color(0xFFFFD84D)
    delayMs < 500L -> Color(0xFFFF9B45)
    else -> Color(0xFFFF4D5E)
}

private fun formatDuration(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
}

private fun isIpLiteral(value: String): Boolean {
    val host = value.trim().removePrefix("[").removeSuffix("]")
    val ipv4 = Regex("""^(?:[0-9]{1,3}\.){3}[0-9]{1,3}$""")
    if (ipv4.matches(host)) {
        return host.split('.').all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
    }
    // A colon is required before asking the platform parser, so hostnames are never DNS-resolved.
    if (!host.contains(':') || !host.matches(Regex("^[0-9a-fA-F:.%]+$"))) return false
    return try {
        java.net.InetAddress.getByName(host) is java.net.Inet6Address
    } catch (_: Exception) {
        false
    }
}

private data class ExitLocation(val ip: String, val country: String, val countryCode: String?, val city: String?)

/** A single lightweight HTTPS lookup while connected; failures never affect the VPN service. */
private suspend fun fetchExitLocation(): ExitLocation? = withContext(Dispatchers.IO) {
    val connection = (URL("https://ipwho.is/").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 3500
        readTimeout = 3500
        useCaches = false
        setRequestProperty("Accept", "application/json")
        setRequestProperty("User-Agent", "V2Plas-Android")
    }
    try {
        if (connection.responseCode !in 200..299) return@withContext null
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        if (!json.optBoolean("success", false)) return@withContext null
        val ip = json.optString("ip").takeIf { it.isNotBlank() && it != "null" } ?: return@withContext null
        ExitLocation(
            ip = ip,
            country = json.optString("country").takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
            countryCode = json.optString("country_code").takeIf { it.isNotBlank() && it != "null" },
            city = json.optString("city").takeIf { it.isNotBlank() && it != "null" }
        )
    } finally {
        connection.disconnect()
    }
}

// ---------------------------------------------------------------------------
// Root: Home / Servers + bottom navigation
// ---------------------------------------------------------------------------

@Composable
fun V2PlasApp(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var splashVisible by rememberSaveable { mutableStateOf(true) }
    var showHotspotProxyShare by rememberSaveable { mutableStateOf(false) }
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val stats = remember { LiveStats() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var feedRevision by remember { mutableIntStateOf(0) }

    // One persisted rate-limit gate shared by app launch and the free-list screen.
    // Keep feed refresh on the app's normal direct HTTPS path, as in the working release.
    LaunchedEffect(Unit) {
        FreeConfigRepository.refreshIfDue()
        feedRevision++
    }
    var starsEnabled by remember { mutableStateOf(MmkvManager.decodeSettingsBool(STAR_ANIMATION_PREF, true)) }
    val freeSettings = remember(feedRevision) { FreeConfigRepository.readCurrentSettings() }
    val isFreeSelected = remember(uiState.selectedGuid) { FreeConfigRepository.isFreeGuid(uiState.selectedGuid) }

    var connectFlowActive by remember { mutableStateOf(false) }
    var autoSelectMode by rememberSaveable { mutableStateOf(MmkvManager.decodeSettingsBool(SMART_SELECT_AUTO_MODE_PREF, false)) }
    var autoSelecting by remember { mutableStateOf(false) }
    var autoSelectProgress by remember { mutableStateOf<String?>(null) }
    var autoSelectNotice by remember { mutableStateOf<String?>(null) }
    var autoSelectJob by remember { mutableStateOf<Job?>(null) }
    // V2 Plas smart route: while on, the power button searches for a working route.
    var routerMode by remember { mutableStateOf(V2PlasRouter.enabled && !V2PlasAether.enabled && !V2PlasTor.enabled) }
    var routeJob by remember { mutableStateOf<Job?>(null) }
    var routeProgress by remember { mutableStateOf<String?>(null) }
    var routeNotice by remember { mutableStateOf<String?>(null) }
    val routeContext = LocalContext.current.applicationContext
    // Aether engine: connecting can take minutes, so a second tap has to cancel it.
    var aetherMode by remember { mutableStateOf(V2PlasAether.enabled) }
    var aetherPending by remember { mutableStateOf(false) }
    // Tor tunnel: it shares the long "pending" state with Aether. Aether has priority.
    var torMode by remember { mutableStateOf(V2PlasTor.enabled && !V2PlasAether.enabled) }
    LaunchedEffect(uiState.isRunning, V2PlasTunnel.startFailures) { aetherPending = false }
    val routeLifecycle = LocalLifecycleOwner.current
    DisposableEffect(routeLifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                aetherMode = V2PlasAether.enabled
                torMode = V2PlasTor.enabled && !aetherMode
                routerMode = V2PlasRouter.enabled && !aetherMode && !torMode
                if (!routerMode && routeJob != null) {
                    routeJob?.cancel()
                    routeJob = null
                    routeProgress = null
                    V2PlasTunnel.startFailures++
                }
            }
        }
        routeLifecycle.lifecycle.addObserver(observer)
        onDispose { routeLifecycle.lifecycle.removeObserver(observer) }
    }
    var speedTestRunning by remember { mutableStateOf(false) }
    var speedTestProgress by remember { mutableStateOf<String?>(null) }
    var speedTestNotice by remember { mutableStateOf<String?>(null) }
    var activeAd by remember { mutableStateOf<FreeConfigAd?>(null) }
    var adSecondsRemaining by remember { mutableIntStateOf(0) }
    var connectDelaySeconds by remember { mutableIntStateOf(0) }
    var showingConnectDelay by remember { mutableStateOf(false) }
    var freeStopRequested by remember { mutableStateOf(false) }
    var connectFlowError by remember { mutableStateOf<String?>(null) }
    var quotaMessage by remember { mutableStateOf<String?>(null) }

    val handleUiAction: (MainAction) -> Unit = { action ->
        if (action == MainAction.ToggleService && !isFreeSelected && (aetherMode || torMode) && !autoSelecting) {
            if (uiState.isRunning) {
                onAction(action)
            } else if (aetherPending) {
                aetherPending = false
                LauncherManager.stopService(routeContext)
                V2PlasTunnel.startFailures++
            } else {
                aetherPending = true
                onAction(action)
            }
        } else if (action == MainAction.ToggleService && !isFreeSelected && routerMode && !autoSelecting) {
            val running = routeJob
            if (running != null) {
                running.cancel()
                routeJob = null
                routeProgress = null
                V2PlasTunnel.startFailures++
            } else if (uiState.isRunning) {
                onAction(action)
            } else if (!speedTestRunning) {
                val guid = uiState.selectedGuid
                if (guid.isNullOrBlank()) {
                    onAction(action)
                } else {
                    routeNotice = null
                    routeProgress = "در حال آماده‌سازی مسیریابی…"
                    routeJob = scope.launch {
                        try {
                            val outcome = V2PlasRouter.find(routeContext, guid, uiState.selectedGroupId) { routeProgress = it }
                            val state = mainViewModel.uiState.value
                            if (outcome.success && !state.isRunning && state.selectedGuid == guid) {
                                onAction(MainAction.ToggleService)
                            } else {
                                if (!outcome.success) routeNotice = outcome.message
                                V2PlasTunnel.startFailures++
                            }
                            routeJob = null
                            routeProgress = null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            routeNotice = "مسیریابی ناموفق بود: ${error.message ?: "خطای ناشناخته"}"
                            V2PlasTunnel.startFailures++
                            routeJob = null
                            routeProgress = null
                        }
                    }
                }
            }
        } else if (action == MainAction.ToggleService && !isFreeSelected && autoSelectMode) {
            if (autoSelecting) {
                V2PlasSmartSelect.requestUserStop()
                val switchInProgress = V2PlasSmartSelect.isSwitchInProgress()
                // This ping batch belongs to Smart Select; stopping the mode must release it
                // instead of leaving a background worker active after the user disconnects.
                mainViewModel.cancelAllPing()
                autoSelectJob?.cancel()
                autoSelectJob = null
                autoSelecting = false
                autoSelectProgress = null
                // If no switch transaction is running, disconnect the already-active tunnel
                // through the original handler. During a transaction, switchTo finishes the
                // safe stop/restore sequence itself so two stop commands cannot race.
                if (uiState.isRunning && !switchInProgress) onAction(action)
            } else if (uiState.isRunning) {
                onAction(action)
            } else if (!speedTestRunning) {
                autoSelecting = true
                autoSelectNotice = null
                autoSelectJob = scope.launch {
                    try {
                        V2PlasSmartSelect.run(
                            viewModel = mainViewModel,
                            onServiceToggle = { onAction(MainAction.ToggleService) },
                            onMessage = { autoSelectNotice = it },
                            onProgress = { autoSelectProgress = it },
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        autoSelectNotice = "انتخاب خودکار ناموفق بود؛ اتصال قبلی حفظ شد. ${error.message ?: ""}"
                    } finally {
                        autoSelecting = false
                        autoSelectJob = null
                        autoSelectProgress = null
                    }
                }
            }
        } else if (action == MainAction.ToggleService && !uiState.isRunning && isFreeSelected) {
            if (!connectFlowActive) {
                connectFlowActive = true
                connectFlowError = null
                quotaMessage = null
                scope.launch {
                    try {
                        // Connection attempts are cache-only. Network synchronization
                        // is rate-limited (15 min / 5 min after failure) when the free list opens.
                        val payload = FreeConfigRepository.cachedResult()
                        val settings = payload.settings
                        if (!payload.enabled || !settings.freeEnabled) {
                            connectFlowError = "سرویس کانفیگ رایگان از پنل غیرفعال شده است."
                            return@launch
                        }
                        if (settings.adsEnabled) {
                            val ad = payload.ads.firstOrNull {
                                it.placement == "free_entry" || it.placement == "free_configs"
                            }
                            if (ad == null) {
                                connectFlowError = "تبلیغ فعالی برای اتصال رایگان در پنل ثبت نشده است؛ اتصال انجام نشد."
                                return@launch
                            }
                            activeAd = ad
                            for (second in 10 downTo 1) {
                                adSecondsRemaining = second
                                delay(1_000L)
                            }
                            activeAd = null
                            showingConnectDelay = true
                            for (second in 10 downTo 1) {
                                connectDelaySeconds = second
                                delay(1_000L)
                            }
                            showingConnectDelay = false
                        }
                        FreeQuotaSessionStore.prepareNewConnection()
                        freeStopRequested = false
                        onAction(action)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        connectFlowError = "آماده‌سازی اتصال رایگان ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
                    } finally {
                        connectFlowActive = false
                        activeAd = null
                        showingConnectDelay = false
                    }
                }
            }
        } else {
            if (action == MainAction.ToggleService && uiState.isRunning && isFreeSelected) {
                freeStopRequested = true
                FreeQuotaSessionStore.finish()
            }
            onAction(action)
        }
    }

    val changeAutoSelectMode: (Boolean) -> Unit = { enabled ->
        if (routerMode || aetherMode || torMode) {
            // The smart route owns the button; the saved manual/auto choice stays untouched.
        } else if (isFreeSelected && enabled) {
            autoSelectNotice = "انتخاب خودکار برای کانفیگ رایگان در دسترس نیست."
        } else if (autoSelectMode != enabled) {
            autoSelectMode = enabled
            MmkvManager.encodeSettings(SMART_SELECT_AUTO_MODE_PREF, enabled)
            if (!enabled) {
                autoSelectJob?.cancel()
                autoSelectJob = null
                autoSelecting = false
                autoSelectProgress = null
            }
        }
    }

    val onSpeedTestClick: () -> Unit = {
        if (speedTestRunning) {
            speedTestNotice = "تست ترکیبی در حال اجراست."
        } else {
            val initialState = mainViewModel.uiState.value
            val testedGuid = initialState.selectedGuid
            if (!initialState.isRunning || isFreeSelected || testedGuid.isNullOrBlank()) {
                speedTestNotice = "برای تست پینگ، دانلود و آپلود ابتدا به یک کانفیگ شخصی متصل شو."
            } else {
                speedTestRunning = true
                speedTestNotice = null
                scope.launch {
                    try {
                        // The combined button tests only the currently selected/connected profile.
                        // It must not run the folder-wide ping operation.
                        val previousStatus = mainViewModel.uiState.value.status
                        onAction(MainAction.TestCurrentServer)
                        val pingStatus = withTimeoutOrNull(30_000L) {
                            mainViewModel.uiState.first { it.status !== previousStatus }
                            mainViewModel.uiState.first { it.status is MainStatus.ConnectionTest }.status as MainStatus.ConnectionTest
                        } ?: throw java.io.IOException("مهلت تست پینگ کانفیگ متصل تمام شد")
                        val pingMs = pingStatus.result.delayMillis

                        // Never switch or restart the VPN. Abort if the connected profile changed.
                        val current = mainViewModel.uiState.value
                        if (!current.isRunning || current.selectedGuid != testedGuid || isFreeSelected) {
                            throw java.io.IOException("اتصال فعلی تغییر کرده یا دیگر فعال نیست؛ تست سرعت اجرا نشد")
                        }

                        val (download, upload, elapsedMs) = V2PlasSpeedTester.measure { stage ->
                            speedTestProgress = stage
                        }
                        val afterMeasure = mainViewModel.uiState.value
                        if (!afterMeasure.isRunning || afterMeasure.selectedGuid != testedGuid || isFreeSelected) {
                            throw java.io.IOException("اتصال هنگام تست سرعت تغییر کرد؛ نتیجه ذخیره نشد")
                        }
                        V2PlasSpeedTestStore.put(
                            testedGuid,
                            V2PlasSpeedResult(download, upload, SystemClock.elapsedRealtime(), elapsedMs),
                        )
                        val pingLabel = if (pingMs > 0L) "$pingMs ms" else "ناموفق"
                        speedTestNotice = "پینگ: $pingLabel  |  دانلود: ${formatV2PlasMbps(download)}  |  آپلود: ${formatV2PlasMbps(upload)}\\nمدت تست سرعت: ${elapsedMs / 1000.0} ثانیه؛ فقط کانفیگ متصل فعلی اندازه‌گیری شد."
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        speedTestNotice = "تست ترکیبی کامل نشد: ${error.message ?: "خطای شبکه"}"
                    } finally {
                        speedTestRunning = false
                        speedTestProgress = null
                    }
                }
            }
        }
    }

    val freeLimitCallback: (String) -> Unit = { message ->
        if (uiState.isRunning && !freeStopRequested) {
            freeStopRequested = true
            quotaMessage = message
            FreeQuotaSessionStore.finish()
            // Call the original action once; the stop guard prevents a race with
            // a manual disconnect arriving in the same sampling interval.
            onAction(MainAction.ToggleService)
        }
    }
    TrackLiveStats(uiState.isRunning, isFreeSelected, freeSettings, stats, freeLimitCallback)

    DisposableEffect(context) {
        val owner = context.findLifecycleOwner()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                starsEnabled = MmkvManager.decodeSettingsBool(STAR_ANIMATION_PREF, true)
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        delay(900L)
        splashVisible = false
    }

    BackHandler(enabled = tab != 0) { tab = 0 }
    BackHandler(enabled = connectFlowActive) { /* The full-screen ad/wait period is not dismissible. */ }

    if (splashVisible) {
        V2PlasSplashScreen()
    } else {
        Column(modifier = Modifier.fillMaxSize().background(BgTop)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .consumeWindowInsets(WindowInsets.navigationBars)
            ) {
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val direction = if (targetState >= initialState) 1 else -1
                        (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(
                                initialOffsetX = { width -> direction * width / 22 },
                                animationSpec = tween(270, easing = FastOutSlowInEasing),
                            )) togetherWith
                            (fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(
                                    targetOffsetX = { width -> -direction * width / 30 },
                                    animationSpec = tween(210, easing = FastOutSlowInEasing),
                                ))
                    },
                    label = "mainTabTransition",
                ) { visibleTab ->
                    when (visibleTab) {
                    0 -> HomeScreen(
                        mainViewModel = mainViewModel,
                        uiState = uiState,
                        stats = stats,
                        starsEnabled = starsEnabled,
                        isFreeSelected = isFreeSelected,
                        freeSettings = freeSettings,
                        connectFlowActive = connectFlowActive,
                        autoSelectMode = autoSelectMode,
                        autoSelecting = autoSelecting,
                        autoSelectProgress = autoSelectProgress,
                        routerMode = routerMode && !isFreeSelected,
                        aetherMode = aetherMode && !isFreeSelected,
                        aetherPending = aetherPending,
                        torMode = torMode && !isFreeSelected,
                        routeSearching = routeJob != null,
                        routeProgress = routeProgress,
                        speedTestRunning = speedTestRunning,
                        speedTestProgress = speedTestProgress,
                        onAutoSelectModeChanged = changeAutoSelectMode,
                        quotaMessage = quotaMessage,
                        onDismissQuotaMessage = { quotaMessage = null },
                        onAction = handleUiAction,
                        onNavigate = onNavigate,
                        onTransfer = { context.startActivity(Intent(context, TransferActivity::class.java)) },
                        onHotspotShare = { showHotspotProxyShare = true },
                        onOpenServers = { tab = 1 },
                        onOpenFreeConfigs = { tab = 2 },
                    )
                    1 -> MainScreen(
                        mainViewModel = mainViewModel,
                        onAction = onAction,
                        onNavigate = onNavigate,
                        onSpeedTest = onSpeedTestClick,
                    )
                    else -> FreeConfigsPreviewScreen(
                        isRunning = uiState.isRunning,
                        onSelectConfig = { _, guid ->
                            mainViewModel.updateSelectedGuid(guid)
                            quotaMessage = null
                            tab = 0
                        },
                    )
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                V2PlasBottomNav(
                    selected = tab,
                    onHome = { tab = 0 },
                    onServers = {
                        if (uiState.isRunning && isFreeSelected) {
                            quotaMessage = "برای جلوگیری از تغییر ناخواستهٔ اتصال رایگان، ابتدا VPN را قطع کنید."
                        } else {
                            tab = 1
                        }
                    },
                    onFreeConfigs = { tab = 2 },
                    onSettings = { onNavigate(MainDestination.Settings) },
                )
            }
        }
    }

    if (showHotspotProxyShare) {
        HotspotProxyShareDialog(
            isVpnConnected = uiState.isRunning,
            onDismiss = { showHotspotProxyShare = false },
        )
    }
    routeNotice?.let { message ->
        V2PlasFeatureNoticeDialog(title = "مسیریاب هوشمند V2 Plas", message = message, onDismiss = { routeNotice = null })
    }
    autoSelectNotice?.let { message ->
        V2PlasFeatureNoticeDialog(title = "انتخاب خودکار", message = message, onDismiss = { autoSelectNotice = null })
    }
    speedTestNotice?.let { message ->
        V2PlasFeatureNoticeDialog(title = "تست سرعت و کیفیت اتصال", message = message, onDismiss = { speedTestNotice = null })
    }
    activeAd?.let { ad ->
        FreeAdDialog(ad = ad, secondsRemaining = adSecondsRemaining)
    }
    if (showingConnectDelay) {
        FreeConnectDelayDialog(secondsRemaining = connectDelaySeconds)
    }
    connectFlowError?.let { message ->
        FreeConnectErrorDialog(message = message, onDismiss = { connectFlowError = null })
    }
}

@Composable
private fun V2PlasFeatureNoticeDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = TextMain, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = TextDim) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("باشه", color = Accent)
            }
        },
        containerColor = Color(0xFF111D42),
    )
}

@Composable
private fun FreeAdDialog(ad: FreeConfigAd, secondsRemaining: Int) {
    val uriHandler = LocalUriHandler.current
    val image by produceState<ImageBitmap?>(initialValue = null, key1 = ad.imageUrl) {
        value = loadAdImage(ad.imageUrl)
    }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFF080D25), Color(0xFF101A42))))
                    .padding(horizontal = 24.dp, vertical = 30.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("تبلیغ", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                Text(ad.title, color = TextMain, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                if (image != null) {
                    Spacer(Modifier.height(20.dp))
                    Image(
                        bitmap = image!!,
                        contentDescription = ad.title,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(18.dp)),
                    )
                }
                if (ad.body.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text(ad.body, color = TextDim, fontSize = 15.sp, lineHeight = 23.sp, textAlign = TextAlign.Center)
                }
                if (ad.targetUrl.isNotBlank()) {
                    Spacer(Modifier.height(18.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Accent.copy(alpha = 0.22f))
                            .border(1.dp, Accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .clickable {
                                try { uriHandler.openUri(ad.targetUrl) } catch (_: Exception) { }
                            }
                            .padding(horizontal = 22.dp, vertical = 12.dp),
                    ) {
                        Text("مشاهده تبلیغ", color = TextMain, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(28.dp))
                Text("تبلیغ در حال نمایش است؛ امکان بستن آن وجود ندارد.", color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text("پایان نمایش خودکار تا $secondsRemaining ثانیه", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FreeConnectDelayDialog(secondsRemaining: Int) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color(0xF5090F2B)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("آماده‌سازی اتصال رایگان", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                AnimatedContent(
                    targetState = secondsRemaining,
                    transitionSpec = {
                        (fadeIn(tween(150, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(180, easing = FastOutSlowInEasing), initialOffsetY = { it / 5 })) togetherWith
                            (fadeOut(tween(120, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(150, easing = FastOutSlowInEasing), targetOffsetY = { -it / 5 }))
                    },
                    label = "freeConnectCountdown",
                ) { value ->
                    Text("$value", color = Cyan, fontSize = 52.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text("پس از پایان شمارش معکوس، VPN متصل می‌شود.", color = TextDim, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun FreeConnectErrorDialog(message: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("اتصال رایگان انجام نشد", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                Text(message, color = TextDim, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Accent.copy(alpha = 0.24f))
                        .clickable(onClick = onDismiss).padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("متوجه شدم", color = TextMain, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun FreeConfigsPreviewScreen(
    isRunning: Boolean,
    onSelectConfig: (FreeConfigItem, String) -> Unit,
) {
    var configs by remember { mutableStateOf(FreeConfigRepository.loadCached()) }
    var serviceEnabled by remember { mutableStateOf(FreeConfigRepository.readCurrentSettings().freeEnabled) }
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("فهرست ذخیره‌شده در حال بارگذاری است...") }
    var refreshKey by remember { mutableIntStateOf(0) }
    var selectingConfigId by remember { mutableStateOf<Long?>(null) }
    var pingResults by remember { mutableStateOf<Map<Long, Long>>(emptyMap()) }
    var pingTesting by remember { mutableStateOf(false) }
    var pingCompleted by remember { mutableIntStateOf(0) }
    var pingWorker by remember { mutableStateOf<RealPingWorkerService?>(null) }
    val selectionScope = rememberCoroutineScope()
    val pingScope = rememberCoroutineScope()
    val context = LocalContext.current
    val latestPingWorker by rememberUpdatedState(pingWorker)

    DisposableEffect(Unit) {
        onDispose {
            latestPingWorker?.cancel()
            // A cancelled screen may leave only temporary ping profiles; clean them
            // independently of the Compose scope which is being disposed.
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                FreeConfigRepository.clearPingBatch()
            }
        }
    }

    fun startFreeConfigPing() {
        if (pingTesting || configs.isEmpty()) return
        pingTesting = true
        pingCompleted = 0
        pingResults = emptyMap()
        pingScope.launch {
            try {
                val itemToGuid = FreeConfigRepository.preparePingBatch(configs)
                if (itemToGuid.isEmpty()) {
                    status = "امکان آماده‌سازی کانفیگ‌ها برای تست پینگ وجود نداشت."
                    pingTesting = false
                    withContext(Dispatchers.IO) { FreeConfigRepository.clearPingBatch() }
                    return@launch
                }
                val guidToItem = itemToGuid.entries.associate { it.value to it.key }
                val measuredResults = java.util.concurrent.ConcurrentHashMap<Long, Long>()
                val completedCount = java.util.concurrent.atomic.AtomicInteger(0)
                val worker = RealPingWorkerService(
                    context = context,
                    guids = itemToGuid.values.toList(),
                    onlyTcp = false,
                    onEvent = { event ->
                        when (event) {
                            is RealPingEvent.Result -> {
                                guidToItem[event.guid]?.let { measuredResults[it] = event.delayMillis }
                            }
                            is RealPingEvent.Progress -> {
                                val completed = completedCount.incrementAndGet().coerceAtMost(itemToGuid.size)
                                pingScope.launch { pingCompleted = completed }
                            }
                            is RealPingEvent.Finish -> {
                                // All worker callbacks have completed before Finish is emitted.
                                val finalResults = measuredResults.toMap()
                                pingScope.launch {
                                    pingResults = finalResults
                                    pingCompleted = itemToGuid.size
                                    val sorted = configs.sortedWith(
                                        compareBy<FreeConfigItem> { finalResults[it.id]?.takeIf { value -> value > 0L } ?: Long.MAX_VALUE }
                                    )
                                    configs = sorted
                                    pingTesting = false
                                    pingWorker = null
                                    withContext(Dispatchers.IO) { FreeConfigRepository.clearPingBatch() }
                                }
                            }
                        }
                    },
                )
                pingWorker = worker
                worker.start()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                status = "تست پینگ انجام نشد؛ فهرست فعلی حفظ شده است."
                pingTesting = false
                withContext(Dispatchers.IO) { FreeConfigRepository.clearPingBatch() }
            }
        }
    }

    LaunchedEffect(refreshKey) {
        loading = true
        // Entry and manual refresh both ask the repository, which rate-limits the
        // manifest check (5 s minimum between manual checks).
        val result = FreeConfigRepository.refreshIfDue(manual = refreshKey > 0)
        serviceEnabled = result.enabled
        configs = result.configs
        status = when {
            !result.enabled -> "سرویس کانفیگ رایگان فعلاً از پنل غیرفعال است."
            result.error == "static_feed_url_not_configured" -> "فهرست ذخیره‌شده نمایش داده می‌شود؛ نشانی CDN هنوز در تنظیمات ساخت ثبت نشده است."
            result.error == "refresh_not_due" && result.configs.isNotEmpty() -> "آخرین فهرست معتبر نمایش داده شد؛ برای بررسی دوباره چند ثانیه دیگر تلاش کنید."
            result.error == "refresh_not_due" -> "هنوز فهرستی دریافت نشده؛ برای بررسی دوباره چند ثانیه دیگر تلاش کنید."
            result.error != null && result.configs.isNotEmpty() -> "دریافت نسخهٔ جدید انجام نشد؛ آخرین فهرست معتبر حفظ شده است. (${result.error})"
            result.error != null -> "بررسی فهرست انجام نشد و هنوز دادهٔ ذخیره‌شده‌ای وجود ندارد. (${result.error})"
            result.configs.isEmpty() -> "هنوز کانفیگی در پنل مدیریت ثبت نشده است."
            result.fromCache -> "آخرین فهرست ذخیره‌شده نمایش داده شد."
            else -> "فهرست جدید با موفقیت دریافت شد. برای انتخاب، یکی از موارد را لمس کنید."
        }
        loading = false
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(modifier = Modifier.fillMaxSize()) {
            SpaceBackground(modifier = Modifier.fillMaxSize(), animated = true)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "کانفیگ رایگان",
                    color = TextMain,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "برای انتخاب کانفیگ، روی نام آن بزنید",
                    color = TextDim,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(18.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("وضعیت سرویس", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = if (isRunning) "برای تغییر کانفیگ، ابتدا اتصال فعلی را قطع کنید." else status,
                                color = TextDim,
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                            )
                        }
                        Text(
                            text = if (loading) "..." else if (serviceEnabled) "فعال" else "غیرفعال",
                            color = if (serviceEnabled) Green else TextDim,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(Accent.copy(alpha = 0.18f))
                            .border(1.dp, Accent.copy(alpha = 0.42f), RoundedCornerShape(13.dp))
                            .clickable(enabled = !loading && !pingTesting) { refreshKey++ }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (loading) "در حال بارگذاری..." else "بارگذاری مجدد فهرست",
                            color = TextMain,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                if (configs.isNotEmpty() && serviceEnabled) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(13.dp))
                                .background(Accent.copy(alpha = 0.18f))
                                .border(1.dp, Accent.copy(alpha = 0.42f), RoundedCornerShape(13.dp))
                                .clickable(enabled = !pingTesting && !loading) { startFreeConfigPing() }
                                .padding(vertical = 13.dp, horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = if (pingTesting) "در حال تست پینگ $pingCompleted از ${configs.size}" else "تست پینگ کانفیگ‌ها",
                                color = TextMain,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "کانفیگ‌های موجود (${configs.size})",
                            color = TextMain,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        configs.forEachIndexed { index, item ->
                            if (index > 0) Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0x222C5798))
                                    .border(1.dp, Color(0x335B9BFF), RoundedCornerShape(12.dp))
                                    .clickable(enabled = !loading && !isRunning && selectingConfigId == null) {
                                        selectingConfigId = item.id
                                        status = "در حال آماده‌سازی کانفیگ..."
                                        selectionScope.launch {
                                            try {
                                                val guid = FreeConfigRepository.selectConfig(item)
                                                if (guid.isNullOrBlank()) {
                                                    status = "این کانفیگ قابل‌خواندن نیست؛ قالب آن را در پنل بررسی کنید."
                                                } else {
                                                    onSelectConfig(item, guid)
                                                }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (e: Exception) {
                                                status = "انتخاب کانفیگ ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
                                            } finally {
                                                selectingConfigId = null
                                            }
                                        }
                                    }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = if (isRunning) "ابتدا اتصال را قطع کنید" else "لمس برای انتخاب و رفتن به صفحه اصلی",
                                        color = TextDim,
                                        fontSize = 10.sp,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    val measured = pingResults[item.id]
                                    val bestPing = pingResults.values.filter { it > 0L }.minOrNull()
                                    if (pingTesting || measured != null) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (measured != null && measured > 0L && measured == bestPing) {
                                                Text("★", color = Color(0xFFFFD76A), fontSize = 13.sp)
                                                Spacer(modifier = Modifier.width(3.dp))
                                            }
                                            Text(
                                                text = measured?.takeIf { it > 0L }?.let { "$it ms" } ?: "—",
                                                color = TextDim,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(5.dp))
                                    }
                                    Text(
                                    text = when {
                                        isRunning -> "قفل"
                                        selectingConfigId == item.id -> "در حال انتخاب..."
                                        else -> "انتخاب"
                                    },
                                    color = Cyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                } else if (!loading && serviceEnabled) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "در حال حاضر کانفیگی برای نمایش وجود ندارد.",
                            color = TextDim,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "کانفیگ رایگان در فهرست کانفیگ‌های شخصی نمایش داده نمی‌شود و محدودیت‌های آن روی کانفیگ‌های شخصی اثر ندارد.",
                    color = TextDim.copy(alpha = 0.82f),
                    fontSize = 11.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun V2PlasSplashScreen() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SpaceBackground(modifier = Modifier.fillMaxSize(), animated = false)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.ic_v2plas_foreground),
                contentDescription = "V2 Plas",
                modifier = Modifier.size(132.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "V2 Plas",
                color = TextMain,
                fontSize = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = "Freedom in Your Pocket",
                color = TextDim,
                fontSize = 13.sp,
                letterSpacing = 1.1.sp
            )
            Spacer(modifier = Modifier.height(22.dp))
            Box(Modifier.width(76.dp).height(3.dp).clip(CircleShape).background(
                Brush.horizontalGradient(listOf(Accent, Violet, Cyan))
            ))
        }
    }
}

// ---------------------------------------------------------------------------
// Home screen
// ---------------------------------------------------------------------------

@Composable
private fun HomeScreen(
    mainViewModel: MainViewModel,
    uiState: MainUiState,
    stats: LiveStats,
    starsEnabled: Boolean,
    isFreeSelected: Boolean,
    freeSettings: FreeConfigSettings,
    connectFlowActive: Boolean,
    autoSelectMode: Boolean,
    autoSelecting: Boolean,
    autoSelectProgress: String?,
    routerMode: Boolean,
    aetherMode: Boolean,
    aetherPending: Boolean,
    torMode: Boolean,
    routeSearching: Boolean,
    routeProgress: String?,
    speedTestRunning: Boolean,
    speedTestProgress: String?,
    onAutoSelectModeChanged: (Boolean) -> Unit,
    quotaMessage: String?,
    onDismissQuotaMessage: () -> Unit,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
    onTransfer: () -> Unit,
    onHotspotShare: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenFreeConfigs: () -> Unit,
) {
    val isRunning = uiState.isRunning
    val guid = uiState.selectedGuid
    val profile = remember(guid, uiState.status) {
        guid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val ping = remember(guid, uiState.status) {
        guid?.let { MmkvManager.decodeServerAffiliationInfo(it)?.testDelayMillis }
    }
    var lastCountry by remember(guid) { mutableStateOf<String?>(null) }
    var lastPing by remember(guid) { mutableStateOf(ping?.takeIf { it > 0L }) }
    var pingTesting by remember(guid) { mutableStateOf(false) }
    var originalIpVisible by remember(guid) { mutableStateOf(false) }
    var isConnecting by rememberSaveable { mutableStateOf(false) }
    var exitIp by remember(guid) { mutableStateOf<String?>(null) }
    var exitCountry by remember(guid) { mutableStateOf<String?>(null) }
    var exitCountryCode by remember(guid) { mutableStateOf<String?>(null) }
    var exitCity by remember(guid) { mutableStateOf<String?>(null) }
    var exitLookupLoading by remember(guid) { mutableStateOf(false) }

    LaunchedEffect(uiState.status) {
        val st = uiState.status
        if (st is MainStatus.ConnectionTest) {
            if (st.result.delayMillis >= 0L) lastCountry = st.result.country
            lastPing = st.result.delayMillis.takeIf { it != 0L }
            pingTesting = false
        }
    }
    LaunchedEffect(isRunning) {
        if (isRunning) isConnecting = false
    }
    val seenStartFailures = remember { com.v2ray.ang.core.V2PlasTunnel.startFailures }
    LaunchedEffect(com.v2ray.ang.core.V2PlasTunnel.startFailures) {
        if (com.v2ray.ang.core.V2PlasTunnel.startFailures != seenStartFailures) isConnecting = false
    }
    // Aether can search for minutes: its pending state drives the indicator, not the short
    // timeout below, otherwise the button looks idle and the next tap cancels the search.
    val longMode = aetherMode || torMode
    LaunchedEffect(longMode, aetherPending) {
        if (longMode) isConnecting = aetherPending
    }
    val torContext = LocalContext.current.applicationContext
    var torProgress by remember { mutableIntStateOf(0) }
    LaunchedEffect(torMode, isConnecting) {
        torProgress = 0
        while (torMode && isConnecting) {
            torProgress = V2PlasTor.progress(torContext)
            delay(1_000L)
        }
    }
    LaunchedEffect(isConnecting, connectFlowActive, longMode) {
        // Do not consume the connection-indicator timeout while the ad and 10-second
        // pre-connect delay are still running.
        if (isConnecting && !connectFlowActive && !longMode) {
            delay(30_000L)
            isConnecting = false
        }
    }
    LaunchedEffect(isRunning, guid, isFreeSelected) {
        // Do not perform an external IP/location lookup for the free profile:
        // its connection card intentionally contains no technical exit details.
        if (!isRunning || isFreeSelected) {
            exitIp = null
            exitCountry = null
            exitCountryCode = null
            exitCity = null
            exitLookupLoading = false
        } else {
            exitLookupLoading = true
            val info = try {
                fetchExitLocation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (isRunning && !isFreeSelected) {
                exitIp = info?.ip
                exitCountry = info?.country
                exitCountryCode = info?.countryCode
                exitCity = info?.city
            }
            exitLookupLoading = false
        }
    }
    val statusText = remember(uiState.status) { mainViewModel.formatStatus(uiState.status) }
    // Connection-test success details stay out of the home screen; the result is shown in the ping row.
    val showCaption = !isRunning && uiState.status !is MainStatus.Disconnected && uiState.status !is MainStatus.Connected

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(guid) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.pressed }) originalIpVisible = false
                        }
                    }
                }
        ) {
            SpaceBackground(modifier = Modifier.fillMaxSize(), animated = starsEnabled)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HomeHeader(
                    onNavigate = onNavigate,
                    onTransfer = onTransfer,
                    onHotspotShare = onHotspotShare,
                )
                Spacer(modifier = Modifier.height(10.dp))

                ServerCard(
                    name = if (isFreeSelected) {
                        FreeConfigRepository.selectedDisplayName(guid) ?: "کانفیگ رایگان"
                    } else profile?.let { it.remarks.ifBlank { "کانفیگ انتخاب‌شده" } },
                    // Free profiles deliberately expose no endpoint/protocol/network details.
                    detail = if (isFreeSelected) null else profile?.let {
                        listOfNotNull(
                            it.configType.name,
                            it.network?.takeIf { n -> n.isNotBlank() },
                            it.security?.takeIf { s -> s.isNotBlank() },
                        ).joinToString(" / ")
                    },
                    country = if (isFreeSelected) null else lastCountry ?: profile?.remarks ?: profile?.server,
                    ping = if (isFreeSelected) null else lastPing ?: ping,
                    originalIp = if (isFreeSelected) null else profile?.server?.takeIf { isIpLiteral(it) },
                    originalIpVisible = originalIpVisible,
                    onRevealOriginalIp = { originalIpVisible = true },
                    onClick = if (isFreeSelected) onOpenFreeConfigs else onOpenServers,
                )

                Spacer(modifier = Modifier.height(18.dp))
                PowerButton(
                    isRunning = isRunning,
                    isConnecting = isConnecting || connectFlowActive || autoSelecting || routeSearching,
                    autoMode = autoSelectMode && !routerMode && !longMode,
                    routerMode = routerMode,
                    look = when {
                        torMode -> TorRing
                        aetherMode -> if (isRunning) AetherRingConnected else AetherRing
                        else -> null
                    },
                    onModeChange = onAutoSelectModeChanged,
                ) {
                    if (!isRunning && guid != null) isConnecting = true
                    else if (isRunning) isConnecting = false
                    onAction(MainAction.ToggleService)
                }
                Spacer(modifier = Modifier.height(6.dp))

                val view = LocalView.current
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                torMode -> TorRing.main.copy(alpha = 0.14f)
                                connectFlowActive || isConnecting -> Color(0x222CC9E8)
                                isRunning -> Color(0x2212C99A)
                                else -> Color(0x223D5A9B)
                            }
                        )
                        .border(
                            1.dp,
                            when {
                                torMode -> TorRing.main.copy(alpha = 0.55f)
                                connectFlowActive || isConnecting -> Cyan.copy(alpha = 0.48f)
                                isRunning -> Green.copy(alpha = 0.42f)
                                else -> Accent.copy(alpha = 0.28f)
                            },
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = isRunning && !pingTesting) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            pingTesting = true
                            onAction(MainAction.TestCurrentServer)
                        }
                        .widthIn(min = if ((autoSelectMode && !longMode) || routerMode) 148.dp else 0.dp)
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (routerMode) "مسیریاب هوشمند" else if (autoSelectMode && !longMode) "انتخاب خودکار" else when {
                            connectFlowActive -> "آماده‌سازی اتصال"
                            isConnecting -> "درحال اتصال"
                            isRunning && torMode && V2PlasTor.active -> "تونل انجام شد"
                            isRunning -> "متصل"
                            else -> "قطع"
                        },
                        color = when {
                            routerMode -> RouteColor
                            torMode -> TorRing.main
                            autoSelectMode && !longMode -> Color(0xFFFFD15A)
                            connectFlowActive || isConnecting -> Cyan
                            isRunning -> TextMain
                            else -> TextDim
                        },
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (connectFlowActive || isConnecting) {
                        Spacer(Modifier.width(9.dp))
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = if (torMode) TorRing.main else Cyan,
                            strokeWidth = 2.dp,
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                if (aetherMode && !isRunning) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        if (isConnecting) "Aether در حال پیدا کردن مسیر است (تا ۳ دقیقه) · لمس دوباره = لغو"
                        else "موتور Aether روشن است",
                        color = VioletSoft, fontSize = 11.sp, textAlign = TextAlign.Center,
                    )
                }
                if (torMode && !isRunning) {
                    Spacer(Modifier.height(5.dp))
                    Text(
                        if (isConnecting) "Tor در حال آماده‌سازی: $torProgress٪ (تا ۳ دقیقه) · لمس دوباره = لغو"
                        else "تونل Tor روشن است",
                        color = TorRing.main, fontSize = 11.sp, textAlign = TextAlign.Center,
                    )
                }
                if (!routerMode && !longMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (autoSelectMode) 0.34f else 1f)))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White.copy(alpha = if (autoSelectMode) 1f else 0.34f)))
                    }
                }
                if (routeSearching && !routeProgress.isNullOrBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text(routeProgress, color = RouteColor, fontSize = 11.sp, textAlign = TextAlign.Center)
                }
                if (autoSelecting && !autoSelectProgress.isNullOrBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text(autoSelectProgress, color = Color(0xFFFFD15A), fontSize = 11.sp, textAlign = TextAlign.Center)
                }
                if (speedTestRunning && !speedTestProgress.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(speedTestProgress, color = Cyan, fontSize = 11.sp, textAlign = TextAlign.Center)
                }

                if (isRunning && stats.connectedSince > 0L) {
                    if (!isFreeSelected || !stats.isFreeSession) {
                        ConnectionTimer(stats.tick - stats.connectedSince)
                    } else if (freeSettings.timeLimitMillis <= 0L) {
                        Text("بدون محدودیت زمانی", color = TextDim, fontSize = 18.sp)
                    }
                    if (isFreeSelected && stats.isFreeSession && freeSettings.timeLimitMillis > 0L) {
                        ConnectionTimer(stats.freeRemainingMs)
                        Text("زمان باقی‌مانده", color = TextDim, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(5.dp))
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text("سهمیه کانفیگ رایگان", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "مصرف مجموع دانلود و آپلود: ${formatBytes(stats.freeUsedBytes)}",
                                color = TextDim,
                                fontSize = 13.sp,
                            )
                            Text(
                                text = if (freeSettings.volumeLimitBytes > 0L) {
                                    "از ${formatBytes(freeSettings.volumeLimitBytes)}"
                                } else "سقف حجم: بدون محدودیت",
                                color = TextDim,
                                fontSize = 12.sp,
                            )
                            if (freeSettings.timeLimitMillis > 0L) {
                                Text(
                                    text = "زمان مجاز: ${freeSettings.timeLimitHours} ساعت",
                                    color = TextDim,
                                    fontSize = 12.sp,
                                )
                            } else {
                                Text("سقف زمان: بدون محدودیت", color = TextDim, fontSize = 12.sp)
                            }
                        }
                    } else {
                        val currentPing = lastPing ?: ping
                        val pingColor = currentPing?.let { pingTint(it) } ?: TextDim
                        val pingGlowStyle = androidx.compose.ui.text.TextStyle(
                            shadow = androidx.compose.ui.graphics.Shadow(
                                color = pingColor.copy(alpha = 0.34f),
                                blurRadius = 7f,
                            )
                        )
                        val tapScale by animateFloatAsState(
                            targetValue = if (pingTesting) 0.98f else 1f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                            label = "pingRowSpring",
                        )
                        Row(
                            modifier = Modifier
                                .graphicsLayer { scaleX = tapScale; scaleY = tapScale }
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !pingTesting) {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    pingTesting = true
                                    onAction(MainAction.TestCurrentServer)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (pingTesting) {
                                Text("درحال آزمایش", color = Cyan, fontSize = 12.sp, maxLines = 1, softWrap = false)
                                Spacer(Modifier.width(8.dp))
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp), color = Cyan, strokeWidth = 1.8.dp
                                )
                            } else {
                                val label = if (currentPing != null && currentPing < 0L) "پینگ ناموفق؛ برای تست مجدد لمس کنید" else "برای تست مجدد لمس کنید"
                                Text(label, color = pingColor, fontSize = 12.sp, maxLines = 1, softWrap = false, style = pingGlowStyle)
                                if (currentPing != null && currentPing > 0L) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "$currentPing ms",
                                        color = pingColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        style = pingGlowStyle,
                                    )
                                }
                            }
                        }
                    }
                } else if (!isRunning) {
                    Text(
                        text = if (guid == null) "ابتدا از بخش سرورها یک کانفیگ اضافه کنید" else if (isConnecting) "درخواست اتصال ارسال شد" else "برای اتصال دکمه را بزنید",
                        color = TextDim,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                if (showCaption && !isConnecting && !connectFlowActive && !isRunning) {
                    Text(
                        text = statusText,
                        color = TextDim,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (isRunning && !isFreeSelected) {
                    Spacer(modifier = Modifier.height(8.dp))
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (exitIp?.contains(':') == true) "IP خروجی · IPv6" else "IP خروجی · IPv4",
                                    color = TextDim,
                                    fontSize = 11.sp,
                                )
                                Text(
                                    text = exitIp ?: if (exitLookupLoading) "در حال دریافت..." else "در دسترس نیست",
                                    color = TextMain,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("موقعیت خروجی", color = TextDim, fontSize = 11.sp)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    V2PlasFlag(exitCountryCode, Modifier.size(22.dp))
                                    Text(
                                        text = listOfNotNull(exitCity, exitCountry).joinToString("، ").ifBlank {
                                            if (exitLookupLoading) "در حال بررسی..." else "نامشخص"
                                        },
                                        color = TextMain,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                quotaMessage?.let { message ->
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = message,
                                color = TextMain,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "بستن",
                                color = Cyan,
                                fontSize = 11.sp,
                                modifier = Modifier.clickable { onDismissQuotaMessage() }.padding(6.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TrafficCard(
                        modifier = Modifier.weight(1f),
                        up = false,
                        label = "دانلود",
                        total = formatBytes(stats.rxSession),
                        speed = formatBytes(stats.rxSpeed) + "/s",
                        isConnected = isRunning,
                        bytesPerSecond = stats.rxSpeed,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    TrafficCard(
                        modifier = Modifier.weight(1f),
                        up = true,
                        label = "آپلود",
                        total = formatBytes(stats.txSession),
                        speed = formatBytes(stats.txSpeed) + "/s",
                        isConnected = isRunning,
                        bytesPerSecond = stats.txSpeed,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    SpeedWave(
                        down = stats.histDown,
                        up = stats.histUp,
                        active = isRunning,
                        modifier = Modifier.fillMaxWidth().height(80.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ConnectionTimer(elapsedMs: Long) {
    val totalSeconds = (elapsedMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        AnimatedTimerUnit(hours.toString().padStart(2, '0'), 36.dp)
        Text(":", color = TextDim, fontSize = 18.sp)
        AnimatedTimerUnit(minutes.toString().padStart(2, '0'), 27.dp)
        Text(":", color = TextDim, fontSize = 18.sp)
        AnimatedTimerUnit(seconds.toString().padStart(2, '0'), 27.dp)
    }
}

@Composable
private fun AnimatedTimerUnit(value: String, slotWidth: androidx.compose.ui.unit.Dp) {
    Box(modifier = Modifier.width(slotWidth), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (slideInVertically(
                    animationSpec = tween(210, easing = FastOutSlowInEasing),
                    initialOffsetY = { it / 4 },
                ) + fadeIn(tween(190, easing = FastOutSlowInEasing))) togetherWith
                    (slideOutVertically(
                        targetOffsetY = { -it / 4 },
                        animationSpec = tween(160, easing = FastOutSlowInEasing),
                    ) + fadeOut(tween(145, easing = FastOutSlowInEasing)))
            },
            label = "timerDigitRoll",
        ) { current ->
            Text(
                text = current,
                color = TextDim,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HomeHeader(
    onNavigate: (MainDestination) -> Unit,
    onTransfer: () -> Unit,
    onHotspotShare: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val smartConnectInteraction = remember { MutableInteractionSource() }
    val smartConnectPressed by smartConnectInteraction.collectIsPressedAsState()
    val smartConnectScale by animateFloatAsState(
        targetValue = if (smartConnectPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "homeSmartConnectButtonScale",
    )
    val transferInteraction = remember { MutableInteractionSource() }
    val transferPressed by transferInteraction.collectIsPressedAsState()
    val transferScale by animateFloatAsState(
        targetValue = if (transferPressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "homeTransferButtonScale",
    )
    val hotspotInteraction = remember { MutableInteractionSource() }
    val hotspotPressed by hotspotInteraction.collectIsPressedAsState()
    val hotspotScale by animateFloatAsState(
        targetValue = if (hotspotPressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "homeHotspotShareButtonScale",
    )
    val menuInteraction = remember { MutableInteractionSource() }
    val menuPressed by menuInteraction.collectIsPressedAsState()
    val menuScale by animateFloatAsState(
        targetValue = if (menuPressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "homeMenuButtonScale",
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF203D86), Color(0xFF301E69))))
                .border(1.dp, Color(0x775B9BFF), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_v2plas_foreground),
                contentDescription = null,
                modifier = Modifier.size(42.dp),
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = "V2 Plas",
                color = TextMain,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.2.sp,
            )
            Text(
                text = "اتصال امن و پایدار",
                color = TextDim.copy(alpha = 0.82f),
                fontSize = 10.sp,
                letterSpacing = 0.2.sp,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        // The orange-marked slot from the approved home-screen layout is the
        // Smart Connect shortcut. It opens settings; it never toggles the engine.
        Box(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer { scaleX = smartConnectScale; scaleY = smartConnectScale }
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(Color(0x66416FC1), Color(0x664A2D91))))
                .border(1.dp, Brush.linearGradient(listOf(Color(0xAA9CCBFF), Color(0x668B5CF6))), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = smartConnectInteraction,
                    indication = LocalV2PlasTvFocusIndication.current,
                ) {
                    context.startActivity(Intent(context, com.v2ray.ang.ui.settings.V2PlasSmartConnectActivity::class.java))
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(25.dp)) {
                // Custom vector lightning glyph, proportioned for the existing 44dp button.
                val w = size.width
                val h = size.height
                val bolt = Path().apply {
                    moveTo(w * 0.61f, h * 0.06f)
                    lineTo(w * 0.25f, h * 0.53f)
                    quadraticTo(w * 0.23f, h * 0.57f, w * 0.29f, h * 0.57f)
                    lineTo(w * 0.46f, h * 0.57f)
                    lineTo(w * 0.38f, h * 0.94f)
                    quadraticTo(w * 0.37f, h * 0.99f, w * 0.42f, h * 0.95f)
                    lineTo(w * 0.77f, h * 0.43f)
                    quadraticTo(w * 0.80f, h * 0.38f, w * 0.73f, h * 0.38f)
                    lineTo(w * 0.56f, h * 0.38f)
                    lineTo(w * 0.66f, h * 0.10f)
                    quadraticTo(w * 0.68f, h * 0.04f, w * 0.61f, h * 0.06f)
                    close()
                }
                drawPath(
                    path = bolt,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFFFFFFFF), Color(0xFFBDEBFF), Color(0xFF78A9FF)),
                        start = Offset(w * 0.28f, h * 0.08f),
                        end = Offset(w * 0.76f, h * 0.94f),
                    ),
                )
                // Thin highlight adds depth without a bitmap or blur layer.
                drawLine(
                    color = Color.White.copy(alpha = 0.62f),
                    start = Offset(w * 0.57f, h * 0.18f),
                    end = Offset(w * 0.43f, h * 0.43f),
                    strokeWidth = 1.1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer { scaleX = transferScale; scaleY = transferScale }
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(Color(0x55316BB0), Color(0x55432B83))))
                .border(1.dp, Color(0x775B9BFF), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = transferInteraction,
                    indication = LocalV2PlasTvFocusIndication.current,
                    onClick = onTransfer,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(23.dp)) {
                val sw = 1.8.dp.toPx()
                val w = size.width
                val h = size.height
                drawRoundRect(
                    Color.White,
                    Offset(w * .06f, h * .12f),
                    Size(w * .88f, h * .62f),
                    CornerRadius(3.dp.toPx()),
                    style = Stroke(sw),
                )
                drawLine(Color.White, Offset(w * .50f, h * .74f), Offset(w * .50f, h * .88f), sw, StrokeCap.Round)
                drawLine(Color.White, Offset(w * .34f, h * .89f), Offset(w * .66f, h * .89f), sw, StrokeCap.Round)
                val cell = w * .18f
                listOf(
                    Offset(w * .22f, h * .24f),
                    Offset(w * .58f, h * .24f),
                    Offset(w * .22f, h * .52f),
                ).forEach { point ->
                    drawRoundRect(Color.White, point, Size(cell, cell), CornerRadius(1.5.dp.toPx()), style = Stroke(sw * .8f))
                    drawRect(Color.White, Offset(point.x + cell * .30f, point.y + cell * .30f), Size(cell * .40f, cell * .40f))
                }
                drawRect(Color.White, Offset(w * .60f, h * .54f), Size(w * .08f, h * .08f))
                drawRect(Color.White, Offset(w * .74f, h * .54f), Size(w * .07f, h * .07f))
                drawRect(Color.White, Offset(w * .60f, h * .65f), Size(w * .07f, h * .07f))
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .graphicsLayer { scaleX = hotspotScale; scaleY = hotspotScale }
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(Color(0x66416FC1), Color(0x664A2D91))))
                .border(1.dp, Brush.linearGradient(listOf(Color(0xAA9CCBFF), Color(0x668B5CF6))), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = hotspotInteraction,
                    indication = LocalV2PlasTvFocusIndication.current,
                    onClick = onHotspotShare,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Canvas(modifier = Modifier.size(width = 24.dp, height = 20.dp)) {
                    val stroke = 1.9.dp.toPx()
                    val w = size.width
                    val h = size.height
                    // Compact, balanced Wi-Fi mark: broad shallow arcs, not tall/elongated ovals.
                    val outerArc = Path().apply {
                        moveTo(w * .08f, h * .36f)
                        cubicTo(w * .30f, h * .02f, w * .70f, h * .02f, w * .92f, h * .36f)
                    }
                    val middleArc = Path().apply {
                        moveTo(w * .25f, h * .57f)
                        cubicTo(w * .39f, h * .36f, w * .61f, h * .36f, w * .75f, h * .57f)
                    }
                    val innerArc = Path().apply {
                        moveTo(w * .41f, h * .76f)
                        cubicTo(w * .46f, h * .68f, w * .54f, h * .68f, w * .59f, h * .76f)
                    }
                    val arcStyle = Stroke(width = stroke, cap = StrokeCap.Round)
                    drawPath(outerArc, Color.White, style = arcStyle)
                    drawPath(middleArc, Color.White, style = arcStyle)
                    drawPath(innerArc, Color.White, style = arcStyle)
                    drawCircle(Color.White, radius = w * .065f, center = Offset(w * .50f, h * .91f))
                }
                Text(
                    text = "VPN",
                    color = Color.White,
                    fontSize = 7.sp,
                    lineHeight = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.45.sp,
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer { scaleX = menuScale; scaleY = menuScale }
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(Color(0x442A4E9B), Color(0x443F286F))))
                    .border(1.dp, Color(0x445B9BFF), RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = menuInteraction,
                        indication = LocalV2PlasTvFocusIndication.current,
                    ) { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(24.dp)) {
                    val sw = 2.5.dp.toPx()
                    for (i in 0..2) {
                        val y = size.height * (0.25f + 0.25f * i)
                        drawLine(
                            color = TextMain,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = sw,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                menuDestinations.forEach { dest ->
                    DropdownMenuItem(
                        text = { Text(stringResource(dest.labelRes)) },
                        onClick = {
                            menuOpen = false
                            onNavigate(dest)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerCard(
    name: String?,
    detail: String?,
    country: String?,
    ping: Long?,
    originalIp: String?,
    originalIpVisible: Boolean,
    onRevealOriginalIp: () -> Unit,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cardScale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "homeServerStripSpring",
    )
    val reveal by animateFloatAsState(
        targetValue = if (originalIpVisible) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "endpointIpReveal",
    )
    GlassCard(
        modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = cardScale; scaleY = cardScale },
        onClick = onClick,
        interactionSource = interactionSource,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                V2PlasFlag(countryCodeFromText(country), Modifier.size(42.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name?.takeIf { it.isNotBlank() } ?: "سروری انتخاب نشده",
                        color = TextMain,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = listOfNotNull(
                            country?.takeIf { countryCodeFromText(it) != null },
                            detail?.takeIf { it.isNotBlank() },
                        ).joinToString(" / ").ifBlank {
                            if (name.isNullOrBlank()) "برای انتخاب سرور بزنید" else "سرور انتخاب‌شده"
                        },
                        color = TextDim,
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (ping != null && ping != 0L) {
                    val topPingColor by animateColorAsState(
                        targetValue = pingTint(ping),
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                        label = "topPingRangeColor",
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(topPingColor.copy(alpha = 0.12f))
                            .border(1.dp, topPingColor.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        AnimatedContent(
                            targetState = ping,
                            transitionSpec = {
                                (slideInVertically(
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
                                    initialOffsetY = { it / 4 },
                                ) + fadeIn(tween(150))) togetherWith
                                    (slideOutVertically(targetOffsetY = { -it / 4 }, animationSpec = tween(120)) + fadeOut(tween(100)))
                            },
                            label = "topPingValueSpring",
                        ) { currentPing ->
                            Text(
                                text = if (currentPing > 0) "$currentPing ms" else "خطا",
                                color = topPingColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(7.dp))
                }
                Text(text = "›", color = TextDim, fontSize = 22.sp)
            }
            if (!originalIp.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(7.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onRevealOriginalIp)
                        .padding(start = 2.dp, end = 4.dp, top = 3.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = originalIp,
                        color = TextDim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .blur((12f * (1f - reveal)).dp)
                            .graphicsLayer { alpha = 0.025f + 0.975f * reveal },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrafficCard(
    modifier: Modifier,
    up: Boolean,
    label: String,
    total: String,
    speed: String,
    isConnected: Boolean,
    bytesPerSecond: Long,
) {
    val color = if (up) VioletSoft else Cyan
    val transferActive = isConnected && bytesPerSecond > 0L
    GlassCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (up) Color(0x332D1D70) else Color(0x33204486))
                    .border(1.dp, color.copy(alpha = 0.34f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                ArrowGlyph(up = up, color = color, active = transferActive)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = total,
                    color = TextMain,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(Color(0x223D5B9C))
                .padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            Text(text = speed, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------

@Composable
private fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    var cardModifier: Modifier = modifier
        .shadow(elevation = 16.dp, shape = shape, clip = false)
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = listOf(
                    Color(0xD9284778),
                    Color(0xC8172852),
                    Color(0xD00A1533),
                ),
                start = Offset.Zero,
                end = Offset(850f, 720f),
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color(0xAA9CCBFF),
                    Color(0x665B83D8),
                    Color(0x668B5CF6),
                    Color(0x553DD6E8),
                )
            ),
            shape = shape,
        )
    if (onClick != null) {
        cardModifier = if (interactionSource != null) {
            cardModifier.clickable(interactionSource = interactionSource, indication = LocalV2PlasTvFocusIndication.current) { onClick() }
        } else {
            cardModifier.clickable { onClick() }
        }
    }
    Box(modifier = cardModifier) {
        // Subtle specular reflection gives the glass surface depth without assets.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x25FFFFFF), Color(0x08FFFFFF), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(0.7.dp, Color(0x18FFFFFF), shape)
        )
        Column(
            modifier = Modifier
                .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
                .padding(14.dp),
            content = content,
        )
    }
}

@Composable
private fun SpaceBackground(modifier: Modifier = Modifier, animated: Boolean = true) {
    val stars = remember {
        val r = Random(7)
        List(72) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) }
    }
    val phase = if (animated) {
        val transition = rememberInfiniteTransition(label = "star-twinkle")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "star-luminosity-phase"
        )
        value
    } else 0f
    Canvas(modifier = modifier) {
        drawRect(brush = Brush.verticalGradient(listOf(Color(0xFF060A1B), Color(0xFF0B1238), Color(0xFF0A102D))))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x443B75D8), Color(0x1A3B75D8), Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.24f),
                radius = size.width * 0.72f,
            ),
            radius = size.width * 0.72f,
            center = Offset(size.width * 0.12f, size.height * 0.24f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x333D2388), Color(0x183D2388), Color.Transparent),
                center = Offset(size.width * 0.90f, size.height * 0.38f),
                radius = size.width * 0.64f,
            ),
            radius = size.width * 0.64f,
            center = Offset(size.width * 0.90f, size.height * 0.38f),
        )
        val glowCenter = Offset(size.width * 0.52f, size.height * 0.96f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Violet.copy(alpha = 0.28f), Color.Transparent),
                center = glowCenter,
                radius = size.width * 0.92f,
            ),
            radius = size.width * 0.92f,
            center = glowCenter,
        )
        // A restrained horizon glow gives the background depth without heavy assets.
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, Color(0x665B7FFF), Color(0x443DD6E8), Color.Transparent)
            ),
            start = Offset(0f, size.height * 0.70f),
            end = Offset(size.width, size.height * 0.70f),
            strokeWidth = 1.1.dp.toPx(),
        )
        // Layered low-poly mountain silhouettes; drawn in Canvas to avoid bitmap assets.
        fun mountain(points: List<Offset>, color: Color) {
            val path = Path().apply {
                moveTo(points.first().x * size.width, points.first().y * size.height)
                points.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(path, color)
        }
        mountain(listOf(Offset(0f, .82f), Offset(.16f, .69f), Offset(.28f, .79f), Offset(.43f, .64f), Offset(.60f, .80f), Offset(.78f, .68f), Offset(1f, .82f)), Color(0xFF101B4B))
        mountain(listOf(Offset(0f, .88f), Offset(.13f, .77f), Offset(.29f, .84f), Offset(.49f, .72f), Offset(.67f, .87f), Offset(.83f, .75f), Offset(1f, .88f)), Color(0xFF11143F))
        mountain(listOf(Offset(0f, .94f), Offset(.19f, .84f), Offset(.34f, .91f), Offset(.52f, .82f), Offset(.71f, .92f), Offset(.89f, .83f), Offset(1f, .94f)), Color(0xFF17143F))
        stars.forEachIndexed { index, (x, y, s) ->
            val rate = 0.55f + (index % 7) * 0.12f
            val offset = index * 1.618f
            val twinkle = if (animated) {
                0.50f + 0.50f * (0.5f + 0.5f * kotlin.math.sin((phase * 6.28318f * rate + offset).toDouble()).toFloat())
            } else 1f
            drawCircle(
                color = Color.White.copy(alpha = (0.10f + 0.34f * s) * twinkle),
                radius = (0.58f + 1.08f * s) * density,
                center = Offset(x * size.width, y * size.height),
            )
        }
    }
}

@Composable
private fun PowerButton(
    isRunning: Boolean,
    isConnecting: Boolean,
    autoMode: Boolean,
    onModeChange: (Boolean) -> Unit,
    routerMode: Boolean = false,
    look: RingLook? = null,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val isTelevision = LocalV2PlasTvFocusIndication.current != null
    val swipeThresholdPx = with(LocalDensity.current) { 42.dp.toPx() }
    var horizontalDrag by remember { mutableFloatStateOf(0f) }
    val glowModeColor by animateColorAsState(
        targetValue = look?.main ?: if (routerMode) RouteColor else if (autoMode) Color(0xFFFFD15A) else Accent,
        animationSpec = tween(460, easing = FastOutSlowInEasing),
        label = "smartSelectGlowColor",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.90f
            isConnecting -> 0.975f
            isRunning -> 1.015f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "powerButtonScale",
    )
    Box(
        modifier = Modifier
            .size(210.dp)
            .pointerInput(autoMode, routerMode, swipeThresholdPx) {
                if (routerMode) return@pointerInput
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dragAmount -> horizontalDrag += dragAmount },
                    onDragEnd = {
                        if (horizontalDrag <= -swipeThresholdPx) onModeChange(true)
                        else if (horizontalDrag >= swipeThresholdPx) onModeChange(false)
                        horizontalDrag = 0f
                    },
                    onDragCancel = { horizontalDrag = 0f },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val modeGlow = glowModeColor
            val glow = when {
                look != null -> look.main.copy(alpha = if (isRunning || isConnecting) 0.50f else 0.30f)
                isConnecting -> (if (routerMode) RouteColor else if (autoMode) Color(0xFFFFD15A) else Cyan).copy(alpha = 0.52f)
                isRunning -> modeGlow.copy(alpha = 0.45f)
                autoMode || routerMode -> modeGlow.copy(alpha = 0.30f)
                else -> Color(0xFF2A3160).copy(alpha = 0.25f)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow, Color.Transparent),
                    center = center,
                    radius = r,
                ),
                radius = r,
                center = center,
            )
            drawCircle(
                color = look?.main?.copy(alpha = 0.30f) ?: if (routerMode) RouteColor.copy(alpha = 0.30f) else (if (autoMode) Color(0xFFFFD15A) else Color(0x337FAEFF)).copy(alpha = if (autoMode) 0.30f else 1f),
                radius = r * 0.805f,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                brush = Brush.sweepGradient(if (look != null) listOf(look.main, look.deep, look.main, look.light, look.main) else if (routerMode) listOf(RouteColor, Cyan, Color(0xFFA7F9DC), RouteColor) else if (autoMode) listOf(Color(0xFFFFD15A), Color(0xFFFFB52E), Color(0xFFFFE69B), Color(0xFFFFD15A)) else listOf(Accent, Violet, Cyan, Accent), center),
                radius = r * 0.78f,
                center = center,
                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        if (isRunning || isConnecting) {
            RunningRing(connecting = isConnecting, look = look)
        }
        if (look?.pieces == true && isRunning && !isConnecting) {
            RingPieces()
        }
        Box(
            modifier = Modifier
                .size(132.dp)
                .graphicsLayer {
                    scaleX = buttonScale
                    scaleY = buttonScale
                }
                .shadow(20.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF263D78), Color(0xFF111D49), Color(0xFF090F2B))
                    )
                )
                .border(1.dp, look?.main?.copy(alpha = 0.55f) ?: Color(0x779CCBFF), CircleShape)
                .onPreviewKeyEvent { event ->
                    // Left/right have a special meaning only on the Android TV power control.
                    // Other controls retain Compose's native D-pad focus navigation.
                    if (!isTelevision || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> { onModeChange(true); true }
                        Key.DirectionRight -> { onModeChange(false); true }
                        else -> false
                    }
                }
                .clickable(interactionSource = interactionSource, indication = LocalV2PlasTvFocusIndication.current) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize(0.88f)
                    .border(1.dp, Color(0x22FFFFFF), CircleShape)
            )
            PowerGlyph(
                color = when {
                    look != null && (isConnecting || isRunning) -> look.main
                    isConnecting -> Cyan
                    isRunning -> Accent
                    else -> NavIdle
                },
                connected = isRunning,
            )
        }
    }
}

@Composable
private fun RunningRing(connecting: Boolean, look: RingLook? = null) {
    val transition = rememberInfiniteTransition(label = "ring")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (connecting) 1700 else 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "angle",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.975f,
        targetValue = if (connecting) 1.03f else 1.015f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (connecting) 1000 else 2500,
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    Canvas(modifier = Modifier.size(210.dp)) {
        val r = size.minDimension / 2f * 0.78f * pulse
        rotate(degrees = angle) {
            drawCircle(
                brush = Brush.sweepGradient(
                    if (look != null) listOf(look.main, look.deep, look.light, look.main) else listOf(Accent, Violet, Cyan, Accent),
                    center = center,
                ),
                radius = r,
                center = center,
                style = Stroke(width = if (connecting) 7.dp.toPx() else 5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

/** White pieces turning with the ring: Aether is connected. */
@Composable
private fun RingPieces() {
    val transition = rememberInfiniteTransition(label = "pieces")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "piecesAngle",
    )
    Canvas(modifier = Modifier.size(210.dp)) {
        val r = size.minDimension / 2f * 0.78f
        val topLeft = Offset(center.x - r, center.y - r)
        val arcSize = Size(r * 2f, r * 2f)
        rotate(degrees = angle) {
            // Uneven lengths so the pieces read as broken, not as a dashed line.
            val sweeps = floatArrayOf(22f, 9f, 15f, 6f, 27f, 11f, 18f, 8f)
            var start = 0f
            sweeps.forEachIndexed { index, sweep ->
                drawArc(
                    color = Color.White.copy(alpha = if (index % 2 == 0) 0.95f else 0.75f),
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = (if (index % 3 == 0) 5.dp else 3.dp).toPx()),
                )
                start += sweep + 30.5f
            }
        }
    }
}

@Composable
private fun PowerGlyph(color: Color, connected: Boolean) {
    val morph by animateFloatAsState(
        targetValue = if (connected) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "powerToCheckMorph",
    )
    Canvas(modifier = Modifier.size(56.dp)) {
        val stroke = 5.dp.toPx()
        val r = size.minDimension * 0.34f
        val shift = 3.dp.toPx()
        val powerAlpha = (1f - morph).coerceIn(0f, 1f)
        drawArc(
            color = color.copy(alpha = powerAlpha),
            startAngle = -50f,
            sweepAngle = 280f,
            useCenter = false,
            topLeft = Offset(center.x - r, center.y - r + shift),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawLine(
            color = color.copy(alpha = powerAlpha),
            start = Offset(center.x, center.y - r - 2.dp.toPx()),
            end = Offset(center.x, center.y - 2.dp.toPx()),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        if (morph > 0f) {
            val start = Offset(size.width * 0.22f, size.height * 0.53f)
            val middle = Offset(size.width * 0.43f, size.height * 0.72f)
            val end = Offset(size.width * 0.80f, size.height * 0.32f)
            val firstProgress = (morph * 1.65f).coerceIn(0f, 1f)
            val secondProgress = ((morph - 0.38f) / 0.62f).coerceIn(0f, 1f)
            drawLine(color, start, Offset(start.x + (middle.x - start.x) * firstProgress, start.y + (middle.y - start.y) * firstProgress), strokeWidth = stroke, cap = StrokeCap.Round)
            if (secondProgress > 0f) {
                drawLine(color, middle, Offset(middle.x + (end.x - middle.x) * secondProgress, middle.y + (end.y - middle.y) * secondProgress), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun ArrowGlyph(up: Boolean, color: Color, active: Boolean) {
    if (active) {
        MovingTransferArrow(up = up, color = color)
    } else {
        StaticTransferArrow(up = up, color = color)
    }
}

@Composable
private fun StaticTransferArrow(up: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(28.dp)) {
        val cx = size.width / 2f
        val sw = 2.6.dp.toPx()
        val direction = if (up) -1f else 1f
        val baseY = if (up) size.height * 0.12f else size.height * 0.88f
        val tipY = if (up) size.height * 0.32f else size.height * 0.68f
        val shoulderY = tipY - direction * size.height * 0.12f
        val shaftStartY = if (up) size.height * 0.78f else size.height * 0.22f
        drawLine(color.copy(alpha = 0.75f), Offset(cx - size.width * 0.25f, baseY), Offset(cx + size.width * 0.25f, baseY), sw, StrokeCap.Round)
        drawLine(color, Offset(cx, shaftStartY), Offset(cx, shoulderY), sw, StrokeCap.Round)
        drawLine(color, Offset(cx - size.width * 0.20f, shoulderY), Offset(cx, tipY), sw, StrokeCap.Round)
        drawLine(color, Offset(cx + size.width * 0.20f, shoulderY), Offset(cx, tipY), sw, StrokeCap.Round)
    }
}

@Composable
private fun MovingTransferArrow(up: Boolean, color: Color) {
    val transition = rememberInfiniteTransition(label = if (up) "uploadArrowActive" else "downloadArrowActive")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 840, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "transferArrowProgress",
    )
    Canvas(modifier = Modifier.size(28.dp)) {
        val cx = size.width / 2f
        val sw = 2.6.dp.toPx()
        val direction = if (up) -1f else 1f
        val baseY = if (up) size.height * 0.12f else size.height * 0.88f
        val farTip = if (up) size.height * 0.43f else size.height * 0.57f
        val nearTip = if (up) size.height * 0.29f else size.height * 0.71f
        val tipY = farTip + (nearTip - farTip) * progress
        val shoulderY = tipY - direction * size.height * 0.12f
        val shaftStartY = if (up) size.height * 0.78f else size.height * 0.22f
        drawLine(color.copy(alpha = 0.80f), Offset(cx - size.width * 0.25f, baseY), Offset(cx + size.width * 0.25f, baseY), sw, StrokeCap.Round)
        drawLine(color, Offset(cx, shaftStartY), Offset(cx, shoulderY), sw, StrokeCap.Round)
        drawLine(color, Offset(cx - size.width * 0.20f, shoulderY), Offset(cx, tipY), sw, StrokeCap.Round)
        drawLine(color, Offset(cx + size.width * 0.20f, shoulderY), Offset(cx, tipY), sw, StrokeCap.Round)
    }
}

@Composable
private fun SpeedWave(
    down: List<Float>,
    up: List<Float>,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val maxV = maxOf(1f, down.maxOrNull() ?: 0f, up.maxOrNull() ?: 0f)

        fun buildPath(data: List<Float>): Path {
            val p = Path()
            val n = data.size
            if (n < 2) {
                p.moveTo(0f, h * 0.5f)
                p.lineTo(w, h * 0.5f)
                return p
            }
            val step = w / (n - 1)
            fun yOf(v: Float): Float = h * 0.85f - (v / maxV) * h * 0.7f
            p.moveTo(0f, yOf(data[0]))
            for (i in 1 until n) {
                val x0 = (i - 1) * step
                val x1 = i * step
                val cx = (x0 + x1) / 2f
                p.cubicTo(cx, yOf(data[i - 1]), cx, yOf(data[i]), x1, yOf(data[i]))
            }
            return p
        }

        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        val alpha = if (active) 1f else 0.35f
        drawPath(
            path = buildPath(up),
            brush = Brush.horizontalGradient(
                listOf(Violet.copy(alpha = 0.3f * alpha), VioletSoft.copy(alpha = alpha))
            ),
            style = stroke,
        )
        drawPath(
            path = buildPath(down),
            brush = Brush.horizontalGradient(
                listOf(Accent.copy(alpha = 0.3f * alpha), Cyan.copy(alpha = alpha))
            ),
            style = stroke,
        )
    }
}

// ---------------------------------------------------------------------------
// Bottom navigation
// ---------------------------------------------------------------------------

@Composable
private fun V2PlasBottomNav(
    selected: Int,
    onHome: () -> Unit,
    onServers: () -> Unit,
    onFreeConfigs: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A1030), Color(0xFF070B1F))))
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x335B9BFF))
        )
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            NavItem(
                modifier = Modifier.weight(1f),
                label = "خانه",
                selected = selected == 0,
                onClick = onHome,
            ) { color ->
                Canvas(modifier = Modifier.size(26.dp)) {
                    val w = size.width
                    val h = size.height
                    val p = Path()
                    p.moveTo(w * 0.5f, h * 0.12f)
                    p.lineTo(w * 0.92f, h * 0.5f)
                    p.lineTo(w * 0.8f, h * 0.5f)
                    p.lineTo(w * 0.8f, h * 0.88f)
                    p.lineTo(w * 0.6f, h * 0.88f)
                    p.lineTo(w * 0.6f, h * 0.62f)
                    p.lineTo(w * 0.4f, h * 0.62f)
                    p.lineTo(w * 0.4f, h * 0.88f)
                    p.lineTo(w * 0.2f, h * 0.88f)
                    p.lineTo(w * 0.2f, h * 0.5f)
                    p.lineTo(w * 0.08f, h * 0.5f)
                    p.close()
                    drawPath(path = p, color = color)
                }
            }
            NavItem(
                modifier = Modifier.weight(1f),
                label = "سرورها",
                selected = selected == 1,
                onClick = onServers,
            ) { color ->
                Canvas(modifier = Modifier.size(26.dp)) {
                    val w = size.width
                    val h = size.height
                    for (i in 0..2) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(w * 0.1f, h * (0.12f + 0.3f * i)),
                            size = Size(w * 0.8f, h * 0.2f),
                            cornerRadius = CornerRadius(6f, 6f),
                        )
                    }
                }
            }
            NavItem(
                modifier = Modifier.weight(1f),
                label = "کانفیگ رایگان",
                selected = selected == 2,
                onClick = onFreeConfigs,
            ) { color ->
                Canvas(modifier = Modifier.size(26.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = 2.dp.toPx()
                    for (i in 0..2) {
                        val y = h * (0.16f + 0.29f * i)
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(w * 0.12f, y),
                            size = Size(w * 0.76f, h * 0.19f),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(width = stroke),
                        )
                        drawCircle(
                            color = color,
                            radius = 1.2.dp.toPx(),
                            center = Offset(w * 0.24f, y + h * 0.095f),
                        )
                    }
                }
            }
            NavItem(
                modifier = Modifier.weight(1f),
                label = "تنظیمات",
                selected = false,
                onClick = onSettings,
            ) { color ->
                Icon(
                    painter = painterResource(R.drawable.ic_settings_24dp),
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun NavItem(
    modifier: Modifier,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    val color by animateColorAsState(
        targetValue = if (selected) Color(0xFF75B5FF) else NavIdle,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "navItemColor",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val iconScale by animateFloatAsState(
        targetValue = when { pressed -> 0.95f; selected -> 1.08f; else -> 1f },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "navItemScale",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(360, easing = FastOutSlowInEasing),
        label = "navGlowAlpha",
    )
    Column(
        modifier = modifier
            .clickable(interactionSource = interactionSource, indication = LocalV2PlasTvFocusIndication.current, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
                .then(
                    if (selected) Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(Color(0x334FA1FF), Color(0x332C4FA6), Color(0x222C2A69))))
                        .border(1.dp, Color(0x335EACFF).copy(alpha = glowAlpha), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                    else Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                ),
            contentAlignment = Alignment.Center,
        ) {
            icon(color)
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
