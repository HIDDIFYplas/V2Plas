// DEST: ui/main/SeasonTheme.kt
package com.v2ray.ang.ui.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import org.json.JSONObject
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 0 = original, 1 = snow, 2 = Christmas, 3 = Nowruz. All themes ship inside the APK. */
internal object SeasonTheme {
    const val ORIGINAL = 0
    const val SNOW = 1
    const val CHRISTMAS = 2
    const val NOWRUZ = 3

    // Read from the same Cloudflare Pages base URL used by announcement.json.
    // The JSON is public-feed configuration, so changing theme_id needs no APK rebuild.
    private const val THEME_CONFIG_PATH = "/seasonal-theme.json"
    private const val BUILD_DEFAULT_THEME = __V2PLAS_DEFAULT_THEME__
    private const val PREF = "v2plas_season_theme_v1"

    var current by mutableIntStateOf(
        (MmkvManager.decodeSettingsString(PREF)?.toIntOrNull() ?: BUILD_DEFAULT_THEME).coerceIn(ORIGINAL, NOWRUZ)
    )
        private set

    /** Reads the live theme number from the shared static feed. On failure, keeps the last theme. */
    suspend fun refresh(connected: Boolean) {
        val baseUrl = V2PlasFeedEndpoint.BASE_URL.trim().trimEnd('/')
        if (!baseUrl.startsWith("https://")) return
        val themeUrl = baseUrl + THEME_CONFIG_PATH
        val value = withContext(Dispatchers.IO) {
            download(themeUrl, Proxy.NO_PROXY) ?: if (connected &&
                SettingsManager.getSocksUsername() == null && SettingsManager.getSocksPassword() == null
            ) {
                download(
                    themeUrl,
                    Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", SettingsManager.getSocksPort()))
                )
            } else null
        } ?: return
        if (value != current) {
            MmkvManager.encodeSettings(PREF, value.toString())
            current = value
        }
    }

    private fun download(themeUrl: String, proxy: Proxy): Int? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(themeUrl).openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Pragma", "no-cache")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                null
            } else {
                val payload = connection.inputStream
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText().take(512) }
                parseTheme(payload)
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseTheme(payload: String): Int? {
        val content = payload.trim()
        if (content.isEmpty()) return null
        val value = if (content.startsWith("{")) {
            val config = JSONObject(content)
            if (config.optInt("schema", -1) != 1) return null
            if (!config.optBoolean("enabled", true)) ORIGINAL else config.optInt("theme_id", -1)
        } else {
            content.toIntOrNull() ?: return null
        }
        return value.takeIf { it in ORIGINAL..NOWRUZ }
    }
}

/** Spring press for buttons that had none. Observes touches only, never consumes them. */
@Composable
internal fun Modifier.seasonPress(): Modifier {
    if (SeasonTheme.current == SeasonTheme.ORIGINAL) return this
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    return this
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val down = scope.launch {
                    scale.animateTo(0.96f, spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMedium))
                }
                waitForUpOrCancellation()
                scope.launch {
                    down.join()
                    scale.animateTo(1f, spring(0.90f, Spring.StiffnessMedium))
                }
            }
        }
}

/** Snow, holly, blossoms and gold rim drawn on top of a button. Does not affect layout or touch. */
@Composable
internal fun Modifier.seasonDecor(radius: Dp, small: Boolean = false, accent: Boolean = false): Modifier {
    val theme = SeasonTheme.current
    if (theme == SeasonTheme.ORIGINAL) return this
    val sprite: ImageBitmap? = when (theme) {
        SeasonTheme.CHRISTMAS -> ImageBitmap.imageResource(R.drawable.v2plas_holly)
        SeasonTheme.NOWRUZ -> ImageBitmap.imageResource(R.drawable.v2plas_blossom)
        else -> null
    }
    // A stable seed gives each control its own natural snow drift without flicker on recomposition.
    val snowSeed = remember(theme, small, accent) { Random.nextInt() }
    return this
        // Let seasonal snow overhang the control bounds instead of being clipped to its
        // rounded rectangle. The hit target and measured layout remain unchanged.
        .graphicsLayer { clip = false }
        .drawWithContent {
        drawContent()
        val corner = if (small) 18.dp.toPx() else 42.dp.toPx()
        if (theme == SeasonTheme.NOWRUZ) {
            drawRoundRect(
                brush = Brush.linearGradient(listOf(Color(0xCCFFE29A), Color(0x55D9A441), Color(0xCCF5C56B))),
                cornerRadius = CornerRadius(radius.toPx()),
                style = Stroke(1.2.dp.toPx()),
            )
            if (sprite != null && (!small || accent)) {
                if (small) {
                    val h = corner * 0.92f
                    val w = corner * 0.92f
                    sprite(sprite, size.width - w * 0.88f, size.height - h * 0.82f, w, h)
                } else {
                    val h = corner * 1.2f
                    sprite(sprite, size.width - corner * 0.8f, size.height - h * 0.75f, corner, h)
                    scale(-1f, -1f, Offset(corner * 0.3f, h * 0.25f)) {
                        sprite(sprite, -corner * 0.2f, -h * 0.25f, corner, h)
                    }
                }
            }
        } else {
            val snowDepth = if (small) 10.dp.toPx() else 15.dp.toPx()
            snowCap(radius.toPx(), snowDepth, snowSeed)
            // Loose snow piles sit partly outside both upper corners. These are drawn
            // beyond the button/card edge, not inside its content area.
            snowCornerOverhang(snowDepth, snowSeed)
            if (sprite != null && (!small || accent)) {
                val spriteSize = if (small) corner * 0.92f else corner
                sprite(
                    sprite,
                    size.width - spriteSize * 0.90f,
                    size.height - spriteSize * 0.82f,
                    spriteSize,
                    spriteSize * 0.9f,
                )
            }
        }
    }
}

private fun DrawScope.sprite(image: ImageBitmap, x: Float, y: Float, width: Float, height: Float) {
    drawImage(
        image = image,
        dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()),
    )
}

private fun DrawScope.snowCornerOverhang(depth: Float, seed: Int) {
    val r = Random(seed xor 0x31A7)
    val leftWidth = depth * (1.55f + r.nextFloat() * 0.65f)
    val rightWidth = depth * (1.25f + r.nextFloat() * 0.75f)
    val leftDrop = depth * (0.72f + r.nextFloat() * 0.48f)
    val rightDrop = depth * (0.58f + r.nextFloat() * 0.62f)

    fun drift(left: Boolean, width: Float, drop: Float): Path = Path().apply {
        if (left) {
            moveTo(-width * 0.42f, -depth * 0.34f)
            cubicTo(-width * 0.12f, -depth * 0.72f, width * 0.18f, -depth * 0.28f, width * 0.46f, -depth * 0.10f)
            cubicTo(width * 0.72f, depth * 0.02f, width * 0.76f, drop * 0.62f, width * 0.48f, drop)
            cubicTo(width * 0.24f, drop * 0.72f, width * 0.18f, depth * 0.22f, -width * 0.10f, depth * 0.18f)
            close()
        } else {
            moveTo(size.width + width * 0.42f, -depth * 0.30f)
            cubicTo(size.width + width * 0.12f, -depth * 0.68f, size.width - width * 0.18f, -depth * 0.24f, size.width - width * 0.46f, -depth * 0.08f)
            cubicTo(size.width - width * 0.72f, depth * 0.04f, size.width - width * 0.76f, drop * 0.58f, size.width - width * 0.48f, drop)
            cubicTo(size.width - width * 0.24f, drop * 0.70f, size.width - width * 0.18f, depth * 0.20f, size.width + width * 0.10f, depth * 0.16f)
            close()
        }
    }

    val shadow = Color(0x553D5680)
    val snow = Brush.verticalGradient(
        listOf(Color.White, Color(0xFFF4F8FF), Color(0xFFBFD6FF)),
        startY = -depth,
        endY = depth * 1.55f,
    )
    drawPath(drift(true, leftWidth, leftDrop), shadow, alpha = 0.72f)
    drawPath(drift(false, rightWidth, rightDrop), shadow, alpha = 0.72f)
    drawPath(drift(true, leftWidth, leftDrop), snow)
    drawPath(drift(false, rightWidth, rightDrop), snow)
}

private fun DrawScope.snowCap(radius: Float, depth: Float, seed: Int) {
    // Use one seeded profile per control: the snowfall remains intentionally irregular,
    // but does not jump around whenever Compose redraws the button.
    val r = minOf(radius, size.width * 0.42f, size.height * 0.42f).coerceAtLeast(1f)
    // Extend the snow across the full top edge so it reaches both rounded corners.
    val left = 0f
    val right = size.width
    val span = size.width.coerceAtLeast(1f)
    val segments = (size.width / (depth * 2.2f)).toInt().coerceIn(8, 22)
    val random = Random(seed)
    val favorsLeft = random.nextBoolean()

    val upper = ArrayList<Offset>(segments + 1)
    val lower = ArrayList<Offset>(segments + 1)
    for (index in 0..segments) {
        val t = index.toFloat() / segments
        // Keep substantial coverage at the ends instead of fading snow away before the corners.
        val edgeCoverage = 0.58f + 0.42f * minOf(1f, t * 3.5f, (1f - t) * 3.5f).coerceAtLeast(0f)
        val sideBias = if (favorsLeft) 1f - t else t
        val localVariation = random.nextFloat()
        val crest = edgeCoverage * (0.10f + localVariation * 0.24f + sideBias * 0.34f)
        val thickness = edgeCoverage * (0.28f + random.nextFloat() * 0.24f + sideBias * 0.48f)
        val x = left + span * t
        upper += Offset(x, -depth * crest)
        lower += Offset(x, depth * thickness)
    }

    fun snowShape(offsetY: Float): Path = Path().apply {
        moveTo(left, r * 0.52f)
        cubicTo(
            left + span * 0.035f, -depth * 0.10f + offsetY,
            upper[1].x - span * 0.02f, upper[1].y + offsetY,
            upper[1].x, upper[1].y + offsetY,
        )
        for (index in 1 until segments) {
            val a = upper[index]
            val b = upper[index + 1]
            quadraticTo(
                (a.x + b.x) / 2f,
                (a.y + b.y) / 2f - depth * 0.035f + offsetY,
                b.x,
                b.y + offsetY,
            )
        }
        cubicTo(
            right - span * 0.035f, upper.last().y + offsetY,
            right - span * 0.02f, depth * 0.18f + offsetY,
            right, r * 0.52f + offsetY,
        )
        lineTo(lower.last().x, lower.last().y + offsetY)
        for (index in segments downTo 1) {
            val a = lower[index]
            val b = lower[index - 1]
            quadraticTo(
                (a.x + b.x) / 2f,
                maxOf(a.y, b.y) + depth * 0.10f + offsetY,
                b.x,
                b.y + offsetY,
            )
        }
        quadraticTo(left + span * 0.035f, depth * 0.24f + offsetY, left, r * 0.52f + offsetY)
        close()
    }

    val ridge = Path().apply {
        moveTo(upper.first().x, upper.first().y)
        for (index in 1..segments) {
            val a = upper[index - 1]
            val b = upper[index]
            quadraticTo(
                (a.x + b.x) / 2f,
                minOf(a.y, b.y) - depth * 0.035f,
                b.x,
                b.y,
            )
        }
    }

    // A soft blue-gray contact shadow makes the snow look settled rather than stamped on.
    drawPath(snowShape(depth * 0.12f), Color(0x553D5680))
    drawPath(
        snowShape(0f),
        Brush.verticalGradient(
            listOf(Color(0xFFFFFFFF), Color(0xFFF4F8FF), Color(0xFFBFD6FF)),
            startY = -depth,
            endY = depth * 1.45f,
        ),
    )
    drawPath(
        ridge,
        Color.White.copy(alpha = 0.88f),
        style = Stroke(width = 0.75.dp.toPx()),
    )

    // A few fine ice glints are subtly denser on the heavier side of the drift.
    val flecks = Random(seed xor 0x5A17)
    repeat(8) {
        val t = 0.12f + flecks.nextFloat() * 0.76f
        val sideBias = if (favorsLeft) 1f - t else t
        val x = left + span * t
        val y = depth * (0.035f + flecks.nextFloat() * 0.11f + sideBias * 0.07f)
        val radiusPx = (0.28f + flecks.nextFloat() * 0.42f).dp.toPx()
        drawCircle(
            color = Color.White.copy(alpha = 0.55f + flecks.nextFloat() * 0.30f),
            radius = radiusPx,
            center = Offset(x, y),
        )
    }
}

/** Santa hat / holly / blossom around the power ring. */
@Composable
internal fun SeasonPowerDecor(modifier: Modifier) {
    val theme = SeasonTheme.current
    if (theme == SeasonTheme.ORIGINAL) return
    val hat = if (theme == SeasonTheme.CHRISTMAS) ImageBitmap.imageResource(R.drawable.v2plas_hat) else null
    val corner = when (theme) {
        SeasonTheme.CHRISTMAS -> ImageBitmap.imageResource(R.drawable.v2plas_holly)
        SeasonTheme.NOWRUZ -> ImageBitmap.imageResource(R.drawable.v2plas_blossom)
        else -> null
    }
    Canvas(modifier) {
        val ring = size.minDimension / 2f * 0.80f
        val c = center
        if (hat != null) sprite(hat, c.x - ring * 1.22f, c.y - ring * 1.14f, ring * 1.32f, ring)
        if (corner != null) {
            if (theme == SeasonTheme.NOWRUZ) {
                sprite(corner, c.x + ring * 0.36f, c.y + ring * 0.24f, ring * 0.63f, ring * 0.76f)
            } else {
                sprite(corner, c.x + ring * 0.44f, c.y + ring * 0.34f, ring * 0.60f, ring * 0.54f)
            }
        }
        if (theme == SeasonTheme.SNOW) {
            // A crescent of snow resting on the top of the ring.
            val top = c.y - ring
            val path = Path().apply {
                moveTo(c.x - ring * 0.70f, top + ring * 0.29f)
                cubicTo(c.x - ring * 0.45f, top - ring * 0.13f, c.x + ring * 0.45f, top - ring * 0.13f, c.x + ring * 0.70f, top + ring * 0.29f)
                cubicTo(c.x + ring * 0.35f, top + ring * 0.02f, c.x + ring * 0.12f, top + ring * 0.17f, c.x, top + ring * 0.08f)
                cubicTo(c.x - ring * 0.18f, top + ring * 0.19f, c.x - ring * 0.40f, top + ring * 0.02f, c.x - ring * 0.70f, top + ring * 0.29f)
                close()
            }
            drawPath(path, Color(0xFFF2F7FF))
        }
    }
}

/** Falling snow or petals. Animation state is read only while drawing, so nothing recomposes. */
@Composable
internal fun SeasonParticles(modifier: Modifier, animated: Boolean) {
    val petals = SeasonTheme.current == SeasonTheme.NOWRUZ
    val items = remember(petals) {
        val r = Random(11)
        List(if (petals) 26 else 70) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat()) }
    }
    val seconds = remember { mutableFloatStateOf(0f) }
    if (animated) {
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    seconds.floatValue += (now - last) / 1_000_000_000f
                    last = now
                }
            }
        }
    }
    Canvas(modifier) {
        val t = seconds.floatValue
        items.forEachIndexed { i, (x, y, s) ->
            val py = ((y + t * (0.025f + 0.045f * s)) % 1f) * (size.height + 24.dp.toPx()) - 12.dp.toPx()
            val px = x * size.width + sin(t * (0.5f + s) + i) * 14.dp.toPx()
            if (petals) {
                val w = (5f + 6f * s).dp.toPx()
                rotate(degrees = t * (20f + 40f * s) + i * 47f, pivot = Offset(px, py)) {
                    drawOval(
                        color = Color(0xFFFF9EC4).copy(alpha = 0.45f + 0.4f * s),
                        topLeft = Offset(px - w / 2f, py - w / 4f),
                        size = Size(w, w / 2f),
                    )
                }
            } else {
                drawCircle(
                    color = Color.White.copy(alpha = 0.3f + 0.6f * s),
                    radius = (0.9f + 2.1f * s).dp.toPx(),
                    center = Offset(px, py),
                )
            }
        }
    }
}
