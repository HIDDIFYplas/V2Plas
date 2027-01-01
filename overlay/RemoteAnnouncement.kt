// DEST: ui/compose/RemoteAnnouncement.kt
package com.v2ray.ang.ui.compose

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.main.V2PlasFeedEndpoint
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.HttpURLConnection
import com.google.gson.Gson
import java.io.ByteArrayOutputStream

/** Fixed links of the V2 Plas project. */
object V2PlasLinks {
    const val TELEGRAM_ID = "@V2_plas"
    const val TELEGRAM_URL = "https://t.me/V2_plas"
    const val SOURCE_URL = "https://github.com/HIDDIFYplas/V2Plas"
}

/**
 * Message shown when the app opens. It is read from announcement.json in the
 * static Cloudflare Pages feed, so it can be changed without an app update.
 */
data class Announcement(
    val enabled: Boolean = false,
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val buttonText: String = "",
    val buttonUrl: String = "",
    val autoCloseSeconds: Int = 0,
    val showOnce: Boolean = false,
    /** Minimum number of hours between displays; 0 preserves display-on-open behavior. */
    val intervalHours: Int = 0,
    /** Optional HTTPS image URL. Blank means text-only announcement. */
    val imageUrl: String = "",
    /** Positive versionCode marks this announcement as an app update notice. */
    val versionName: String = "",
    val versionCode: Int = 0,
)

object AnnouncementRepository {
    const val PREF_LAST_SEEN_ID = "pref_v2plas_last_announcement_id"
    const val PREF_LAST_SHOWN_AT = "pref_v2plas_announcement_last_shown_at"
    private const val PREF_LAST_FETCH_ATTEMPT = "pref_v2plas_announcement_last_fetch_attempt_v2"
    private const val PREF_LAST_FETCH_SUCCESS = "pref_v2plas_announcement_last_fetch_success_v1"
    private const val PREF_CACHED_JSON = "pref_v2plas_announcement_cache_v2"
    private const val PREF_ETAG_PREFIX = "pref_v2plas_announcement_etag_v2_"
    private const val FETCH_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val MAX_ANNOUNCEMENT_BYTES = 64 * 1024
    private val gson = Gson()


    /**
     * Return the locally cached announcement unless the twelve-hour refresh
     * window has elapsed. A failed check is also throttled, so repeated app
     * launches while offline do not repeatedly hit the static Pages endpoint.
     */
    suspend fun fetch(): Announcement? = withContext(Dispatchers.IO) {
        val cachedJson = MmkvManager.decodeSettingsString(PREF_CACHED_JSON).orEmpty()
        val cached = try {
            cachedJson.takeIf { it.isNotBlank() }?.let { gson.fromJson(it, Announcement::class.java) }
        } catch (_: Exception) { null }

        val now = System.currentTimeMillis()
        val baseUrl = V2PlasFeedEndpoint.BASE_URL.trim().trimEnd('/')
        if (baseUrl.isBlank()) return@withContext cached
        val lastAttempt = MmkvManager.decodeSettingsString(PREF_LAST_FETCH_ATTEMPT)?.toLongOrNull() ?: 0L
        if (lastAttempt > 0L && now - lastAttempt < FETCH_INTERVAL_MS) return@withContext cached

        // Store before I/O to prevent duplicate launch requests during failures.
        MmkvManager.encodeSettings(PREF_LAST_FETCH_ATTEMPT, now.toString())
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$baseUrl/announcement.json").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (cached != null) {
                    MmkvManager.decodeSettingsString(PREF_ETAG_PREFIX + "0")?.takeIf { it.isNotBlank() }?.let {
                        setRequestProperty("If-None-Match", it)
                    }
                }
            }
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_NOT_MODIFIED) {
                connection.getHeaderField("ETag")?.takeIf { it.isNotBlank() }?.let {
                    MmkvManager.encodeSettings(PREF_ETAG_PREFIX + "0", it)
                }
                MmkvManager.encodeSettings(PREF_LAST_FETCH_SUCCESS, now.toString())
                return@withContext cached
            }
            if (status != HttpURLConnection.HTTP_OK) throw IllegalStateException("announcement_http_$status")
            val declared = connection.getHeaderFieldLong("Content-Length", -1L)
            if (declared > MAX_ANNOUNCEMENT_BYTES) throw IllegalStateException("announcement_too_large")
            val bytes = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_ANNOUNCEMENT_BYTES) throw IllegalStateException("announcement_too_large")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val parsed = gson.fromJson(String(bytes, Charsets.UTF_8), Announcement::class.java)
                ?: throw IllegalStateException("announcement_json_invalid")
            connection.getHeaderField("ETag")?.takeIf { it.isNotBlank() }?.let {
                MmkvManager.encodeSettings(PREF_ETAG_PREFIX + "0", it)
            }
            MmkvManager.encodeSettings(PREF_CACHED_JSON, gson.toJson(parsed))
            MmkvManager.encodeSettings(PREF_LAST_FETCH_SUCCESS, now.toString())
            return@withContext parsed
        } catch (_: Exception) {
            // Keep the last valid announcement; the 12-hour attempt gate avoids
            // retry storms and this is only one static Pages request per window.
        } finally {
            connection?.disconnect()
        }
        cached
    }
}


private const val PREF_NEVER_SHOW_CHANNEL_INVITE = "pref_v2plas_never_show_channel_invite"

private fun isSafeUpdateLink(url: String): Boolean = runCatching {
    val parsed = URL(url.trim())
    parsed.protocol.equals("https", true) && (parsed.host.equals("github.com", true) || parsed.host.endsWith(".githubusercontent.com", true))
}.getOrDefault(false)

@Composable
private fun ChannelInviteDialog(onClose: (Boolean) -> Unit, onJoin: (Boolean) -> Unit) {
    var neverShow by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { onClose(neverShow) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth().clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xB31B2A6B), Color(0xD90A1028))))
                .border(1.dp, Brush.linearGradient(listOf(Color(0x995B9BFF), Color(0x4D9B7BFF))), shape)
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("همراه اخبار V2 Plas باشید!", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text("برای اطلاع از تازه‌ترین اخبار، انتشار نسخه‌های جدید، تغییرات و قابلیت‌های برنامه، به کانال رسمی V2 Plas بپیوندید.", color = Color(0xFFD6DCFF), textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF3D6BFF), Color(0xFF8B5CF6))))
                    .clickable { onJoin(neverShow) },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painter = painterResource(R.drawable.ic_telegram_24dp), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("عضویت در کانال V2 Plas", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { neverShow = !neverShow }.padding(vertical = 4.dp)) {
                Checkbox(checked = neverShow, onCheckedChange = { neverShow = it })
                Text("دیگر نمایش نده", color = Color(0xFFD6DCFF))
            }
            TextButton(onClick = { onClose(neverShow) }) { Text("بستن", color = Color(0xFF9FB0FF)) }
        }
    }
}

private fun isSafeLink(url: String): Boolean {
    val u = url.trim().lowercase()
    return u.startsWith("https://") || u.startsWith("http://") || u.startsWith("tg://")
}

/** Put this once inside the main screen. It shows the glass message dialog when there is one. */
@Composable
fun RemoteAnnouncementHost() {
    val context = LocalContext.current
    var showInvite by remember { mutableStateOf(false) }
    var announcement by remember { mutableStateOf<Announcement?>(null) }

    LaunchedEffect(Unit) {
        showInvite = MmkvManager.decodeSettingsString(PREF_NEVER_SHOW_CHANNEL_INVITE) != "true"

        val fetched = AnnouncementRepository.fetch()
        if (fetched != null && fetched.enabled &&
            (fetched.title.isNotBlank() || fetched.message.isNotBlank())
        ) {
            // Update notices and ordinary messages share announcement.json,
            // its cache, and the same dialog. A positive versionCode marks
            // an update notice; only a strictly newer app version is shown.
            val isVersionNotice = fetched.versionCode > 0
            var allowed = if (isVersionNotice) {
                fetched.versionCode > BuildConfig.VERSION_CODE &&
                    fetched.versionName.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+")) &&
                    isSafeUpdateLink(fetched.buttonUrl)
            } else {
                true
            }

            if (allowed && !isVersionNotice && fetched.showOnce && fetched.id.isNotBlank()) {
                allowed = MmkvManager.decodeSettingsString(AnnouncementRepository.PREF_LAST_SEEN_ID) != fetched.id
            }
            val intervalHours = fetched.intervalHours.coerceIn(0, 24 * 365)
            if (allowed && !isVersionNotice && intervalHours > 0) {
                val lastShownAt = MmkvManager.decodeSettingsString(AnnouncementRepository.PREF_LAST_SHOWN_AT)?.toLongOrNull() ?: 0L
                val intervalMillis = intervalHours.toLong() * 60L * 60L * 1000L
                if (lastShownAt > 0L && System.currentTimeMillis() - lastShownAt < intervalMillis) allowed = false
            }
            if (allowed) {
                if (!isVersionNotice && fetched.showOnce && fetched.id.isNotBlank()) {
                    MmkvManager.encodeSettings(AnnouncementRepository.PREF_LAST_SEEN_ID, fetched.id)
                }
                MmkvManager.encodeSettings(AnnouncementRepository.PREF_LAST_SHOWN_AT, System.currentTimeMillis().toString())
                announcement = fetched
            }
        }
    }

    when {
        // A genuine update notice takes priority over the channel invitation,
        // matching the previous update-dialog behavior.
        announcement?.versionCode?.let { it > BuildConfig.VERSION_CODE } == true -> {
            val current = announcement!!
            AnnouncementDialog(
                announcement = current,
                onDismiss = { announcement = null },
                onOpenLink = { url ->
                    Utils.openUri(context, url)
                    announcement = null
                },
            )
        }
        showInvite -> ChannelInviteDialog(
            onClose = { neverShow ->
                if (neverShow) MmkvManager.encodeSettings(PREF_NEVER_SHOW_CHANNEL_INVITE, "true")
                showInvite = false
            },
            onJoin = { neverShow ->
                if (neverShow) MmkvManager.encodeSettings(PREF_NEVER_SHOW_CHANNEL_INVITE, "true")
                Utils.openUri(context, "https://t.me/V2_plas")
                showInvite = false
            },
        )
        announcement != null -> {
            val current = announcement!!
            AnnouncementDialog(
                announcement = current,
                onDismiss = { announcement = null },
                onOpenLink = { url ->
                    Utils.openUri(context, url)
                    announcement = null
                },
            )
        }
    }
}

@Composable
private fun AnnouncementImage(imageUrl: String) {
    val imageBitmap = produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, imageUrl) {
        value = if (imageUrl.startsWith("https://", ignoreCase = true)) {
            withContext(Dispatchers.IO) {
                try {
                    val connection = URL(imageUrl).openConnection()
                    connection.connectTimeout = 5000
                    connection.readTimeout = 7000
                    connection.getInputStream().use { stream ->
                        // Avoid downloading unbounded image payloads.
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var totalBytes = 0
                        var count: Int
                        var tooLarge = false
                        while (stream.read(buffer).also { count = it } != -1) {
                            totalBytes += count
                            if (totalBytes > 4 * 1024 * 1024) {
                                tooLarge = true
                                break
                            }
                            output.write(buffer, 0, count)
                        }
                        if (tooLarge) null
                        else {
                            val bytes = output.toByteArray()
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                    }
                } catch (_: Exception) {
                    null
                }
            }
        } else null
    }
    imageBitmap.value?.let { bitmap ->
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(16.dp))
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun AnnouncementDialog(
    announcement: Announcement,
    onDismiss: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val total = announcement.autoCloseSeconds.coerceIn(0, 120)
    var remaining by remember(announcement) { mutableStateOf(total) }

    LaunchedEffect(announcement) {
        if (total > 0) {
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
            }
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Real background blur on Android 12+ (older versions just get the translucent glass card).
        val view = LocalView.current
        SideEffect {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    val window = (view.parent as? DialogWindowProvider)?.window
                    if (window != null) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        val params = window.attributes
                        params.blurBehindRadius = 40
                        window.attributes = params
                    }
                } catch (e: Throwable) {
                    // blur is optional
                }
            }
        }

        val shape = RoundedCornerShape(28.dp)
        val buttonUrl = announcement.buttonUrl.trim()
        val showButton = buttonUrl.isNotEmpty() && isSafeLink(buttonUrl)
        val buttonText = announcement.buttonText.ifBlank { "عضویت در کانال تلگرام" }

        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xB31B2A6B), Color(0xD90A1028))
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(Color(0x995B9BFF), Color(0x4D9B7BFF), Color(0x333DD6E8))
                    ),
                    shape
                )
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (announcement.title.isNotBlank()) {
                Text(
                    text = announcement.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
            if (announcement.imageUrl.isNotBlank()) {
                AnnouncementImage(announcement.imageUrl.trim())
            }
            if (announcement.message.isNotBlank()) {
                Text(
                    text = announcement.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color(0xFFD6DCFF),
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(20.dp))
            }

            if (showButton) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(25.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF3D6BFF), Color(0xFF8B5CF6))
                            )
                        )
                        .clickable { onOpenLink(buttonUrl) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_telegram_24dp),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = buttonText,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Text(
                text = "بستن",
                color = Color(0xFF9FB0FF),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onDismiss() }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            )

            if (total > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                val fraction = (remaining.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x33FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(Color(0xFF5B9BFF))
                    )
                }
            }
        }
    }
}
