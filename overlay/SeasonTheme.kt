// DEST: ui/main/SeasonTheme.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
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
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.cbrt
import kotlin.math.PI
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Spacer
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
        // The snow is painted once per size into a bitmap, then only copied on each frame.
        .drawWithCache {
            val corner = if (small) 18.dp.toPx() else 42.dp.toPx()
            val snowDepth = if (small) 10.dp.toPx() else 15.dp.toPx()
            val snow = if (theme == SeasonTheme.NOWRUZ || size.width < 8f || size.height < 8f) null
            else renderSnow(this, size.width, size.height, radius.toPx(), snowDepth, snowSeed, small)
            onDrawWithContent {
                drawContent()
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
                    if (snow != null) {
                        drawImage(snow.base.image, topLeft = Offset(snow.base.left, snow.base.top))
                        drawImage(snow.image, topLeft = Offset(-snow.pad, -snow.pad))
                    }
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
}

private fun DrawScope.sprite(image: ImageBitmap, x: Float, y: Float, width: Float, height: Float) {
    drawImage(
        image = image,
        dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()),
    )
}

private class SnowLayer(val image: ImageBitmap, val pad: Float, val base: SnowBase)

/** Snow settled around the foot of a control; [top] is its offset from the control's top. */
private class SnowBase(val image: ImageBitmap, val left: Float, val top: Float)

/** Banks at both bottom corners joined by a thin line, mostly outside the control. */
private fun renderSnowBase(density: Density, width: Float, height: Float, r: Float, depth: Float, seed: Int): SnowBase {
    val random = Random(seed + 1)
    val out = depth * 0.55f
    val heavyLeft = random.nextBoolean()
    val reach = minOf(width * 0.3f, depth * 6f)

    val lumps = ArrayList<SnowBump>()
    for (left in listOf(true, false)) {
        val size = if (left == heavyLeft) 1f else 0.7f
        repeat(5) {
            val offset = reach * it / 5f + random.nextFloat() * depth * 0.5f - out * 0.4f
            lumps += SnowBump(
                if (left) offset else width - offset,
                depth * (0.8f + random.nextFloat() * 0.6f),
                depth * (0.56f - it * 0.085f + random.nextFloat() * 0.1f) * size,
            )
        }
    }

    fun edge(x: Float): Float {
        val inside = minOf(x, width - x).coerceIn(0f, r)
        val d = r - inside
        return height - minOf(r - sqrt((r * r - d * d).coerceAtLeast(0f)), r * 0.34f, depth * 0.75f)
    }
    fun taper(x: Float): Float {
        val t = ((minOf(x, width - x) + out) / (depth * 0.9f)).coerceIn(0f, 1f)
        return sqrt(t * (2f - t))
    }
    fun top(x: Float) = edge(x) - (depth * 0.03f + lumps.merged(x)) * taper(x)
    fun bottom(x: Float) = edge(x) + (depth * 0.08f + lumps.merged(x) * 0.6f) * taper(x)

    val steps = ((width + out * 2f) / 2f).toInt().coerceIn(24, 420)
    fun xAt(i: Int) = -out + (width + out * 2f) * i / steps
    val body = Path().apply {
        moveTo(xAt(0), top(xAt(0)))
        for (i in 1..steps) lineTo(xAt(i), top(xAt(i)))
        for (i in steps downTo 0) lineTo(xAt(i), bottom(xAt(i)))
        close()
    }

    val pad = depth
    val startY = height - depth * 1.8f
    val bitmapWidth = ceil(width + pad * 2f).toInt()
    val bitmapHeight = ceil(depth * 3.2f).toInt()
    val image = ImageBitmap(bitmapWidth, bitmapHeight)
    CanvasDrawScope().draw(
        density,
        LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(image),
        Size(bitmapWidth.toFloat(), bitmapHeight.toFloat()),
    ) {
        translate(pad, -startY) {
            translate(0f, depth * 0.18f) { drawPath(body, Color(0x40142850)) }
            drawPath(
                body,
                Brush.verticalGradient(
                    listOf(Color(0xFFFFFFFF), Color(0xFFEAF3FF), Color(0xFFBFD6F6)),
                    startY = height - depth,
                    endY = height + depth * 0.5f,
                ),
            )
            clipPath(body) {
                repeat((width / (depth * 0.3f)).toInt().coerceIn(10, 120)) {
                    val x = random.nextFloat() * width
                    val y = top(x) + random.nextFloat() * (bottom(x) - top(x))
                    drawCircle(Color(0x4A6F98D8), (0.3f + random.nextFloat() * 0.5f).dp.toPx(), Offset(x, y))
                }
            }
            // Loose flakes just outside the control.
            repeat(8) {
                val left = it % 2 == 0
                val away = random.nextFloat() * depth * 0.8f
                val x = if (left) -away else width + away
                val y = height - random.nextFloat() * depth * 1.2f
                drawCircle(Color(0xCCFFFFFF), (0.6f + random.nextFloat() * 1.1f).dp.toPx(), Offset(x, y))
            }
        }
    }
    return SnowBase(image, -pad, startY)
}

/** One rounded bump of snow: a mound above the edge or a soft drip below it. */
private class SnowBump(val center: Float, val half: Float, val height: Float) {
    fun at(x: Float): Float {
        val u = (x - center) / half
        return if (u <= -1f || u >= 1f) 0f else height * sqrt(1f - u * u)
    }
}

/** Blends neighbouring bumps into one surface without sharp valleys. */
private fun List<SnowBump>.merged(x: Float): Float {
    var sum = 0f
    for (bump in this) {
        val v = bump.at(x)
        sum += v * v * v
    }
    return cbrt(sum)
}

private fun renderSnow(
    density: Density,
    width: Float,
    height: Float,
    radius: Float,
    depth: Float,
    seed: Int,
    small: Boolean,
): SnowLayer {
    val random = Random(seed)
    val pad = depth * 1.8f
    // How much taller the snow piles above the control than the first version did.
    val rise = if (small) 1.4f else 1.65f
    val r = minOf(radius, width * 0.42f, height * 0.5f).coerceAtLeast(1f)
    val overhang = depth * 0.55f

    val mounds = ArrayList<SnowBump>()
    val count = (width / (depth * 1.4f)).toInt().coerceIn(3, 26)
    for (i in 0 until count) {
        mounds += SnowBump(
            (i + random.nextFloat()) / count * width,
            depth * (0.75f + random.nextFloat() * 0.95f),
            depth * (0.10f + random.nextFloat() * 0.34f) * rise,
        )
    }
    // Wind piles snow higher on one corner of every control.
    val heavyLeft = random.nextBoolean()
    mounds += SnowBump(if (heavyLeft) depth * 1.2f else width - depth * 1.2f, depth * 2.4f, depth * 0.66f * rise)
    mounds += SnowBump(if (heavyLeft) width - depth * 0.9f else depth * 0.9f, depth * 1.7f, depth * 0.36f * rise)

    val drips = ArrayList<SnowBump>()
    val dripCount = (width / (depth * 1.7f)).toInt().coerceIn(3, 20)
    for (i in 0 until dripCount) {
        drips += SnowBump(
            (i + 0.15f + random.nextFloat() * 0.7f) / dripCount * width,
            depth * (0.45f + random.nextFloat() * 0.75f),
            depth * (0.14f + random.nextFloat() * 0.42f),
        )
    }

    /** Height of the button outline at x, so the snow bends around rounded corners. */
    fun edge(x: Float): Float {
        val inside = minOf(x, width - x).coerceIn(0f, r)
        val d = r - inside
        return minOf(r - sqrt((r * r - d * d).coerceAtLeast(0f)), r * 0.34f, depth * 0.75f)
    }
    fun taper(x: Float): Float {
        val t = ((minOf(x, width - x) + overhang) / (depth * 1.1f)).coerceIn(0f, 1f)
        return sqrt(t * (2f - t))
    }
    fun top(x: Float) = edge(x) - (depth * 0.34f + mounds.merged(x)) * taper(x)
    fun bottom(x: Float) = edge(x) + (depth * 0.17f + drips.merged(x)) * taper(x)

    val steps = ((width + overhang * 2f) / 2f).toInt().coerceIn(24, 420)
    fun xAt(i: Int) = -overhang + (width + overhang * 2f) * i / steps
    val topLine = Path().apply {
        moveTo(xAt(0), top(xAt(0)))
        for (i in 1..steps) lineTo(xAt(i), top(xAt(i)))
    }
    val bottomLine = Path().apply {
        moveTo(xAt(0), bottom(xAt(0)))
        for (i in 1..steps) lineTo(xAt(i), bottom(xAt(i)))
    }
    val body = Path().apply {
        moveTo(xAt(0), top(xAt(0)))
        for (i in 1..steps) lineTo(xAt(i), top(xAt(i)))
        for (i in steps downTo 0) lineTo(xAt(i), bottom(xAt(i)))
        close()
    }

    val bitmapWidth = ceil(width + pad * 2f).toInt()
    val bitmapHeight = ceil(pad + depth * 3.2f).toInt()
    val image = ImageBitmap(bitmapWidth, bitmapHeight)
    CanvasDrawScope().draw(
        density,
        LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(image),
        Size(bitmapWidth.toFloat(), bitmapHeight.toFloat()),
    ) {
        translate(pad, pad) {
            // Soft two-step shadow: the snow sits on the button.
            translate(0f, depth * 0.30f) { drawPath(body, Color(0x26142850)) }
            translate(0f, depth * 0.15f) { drawPath(body, Color(0x59203A66)) }

            // Icicles hang only near the corners, away from text and icons.
            if (!small) {
                for (drip in drips) {
                    if (minOf(drip.center, width - drip.center) > depth * 3.2f) continue
                    val y = bottom(drip.center) - depth * 0.12f
                    val length = depth * (0.45f + random.nextFloat() * 0.55f)
                    val half = depth * 0.11f
                    val icicle = Path().apply {
                        moveTo(drip.center - half, y)
                        quadraticTo(drip.center - half * 0.35f, y + length * 0.55f, drip.center, y + length)
                        quadraticTo(drip.center + half * 0.35f, y + length * 0.55f, drip.center + half, y)
                        close()
                    }
                    drawPath(
                        icicle,
                        Brush.verticalGradient(listOf(Color(0xFFF2F9FF), Color(0x9992BEF2)), startY = y, endY = y + length),
                    )
                }
            }

            drawPath(
                body,
                Brush.verticalGradient(
                    listOf(Color(0xFFFFFFFF), Color(0xFFF3F8FF), Color(0xFFD3E3FA)),
                    startY = -depth * 1.4f,
                    endY = depth * 0.8f,
                ),
            )
            clipPath(body) {
                // Volume: a blue hollow beside each mound and light on its crown.
                for (mound in mounds) {
                    val crown = top(mound.center)
                    val shade = Offset(mound.center + mound.half * 0.7f, crown + mound.height + depth * 0.1f)
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0x558AAEE6), Color.Transparent), shade, mound.half * 0.75f),
                        mound.half * 0.75f,
                        shade,
                    )
                    val light = Offset(mound.center - mound.half * 0.15f, crown + mound.height * 0.4f)
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White, Color.Transparent), light, mound.half * 0.7f),
                        mound.half * 0.7f,
                        light,
                    )
                }
                drawPath(bottomLine, Color(0x667FA6E0), style = Stroke(depth * 0.24f))
                // Powder grain.
                repeat((width / (depth * 0.14f)).toInt().coerceIn(20, 260)) {
                    val x = random.nextFloat() * width
                    val upper = top(x)
                    val y = upper + random.nextFloat() * (bottom(x) - upper)
                    drawCircle(
                        if (random.nextBoolean()) Color.White else Color(0x4A6F98D8),
                        (0.3f + random.nextFloat() * 0.5f).dp.toPx(),
                        Offset(x, y),
                    )
                }
            }
            drawPath(topLine, Color.White, style = Stroke(0.8.dp.toPx()))

            // A few ice glints.
            repeat(if (small) 2 else 5) {
                val x = depth + random.nextFloat() * (width - depth * 2f).coerceAtLeast(1f)
                val y = top(x) + depth * (0.08f + random.nextFloat() * 0.2f)
                val arm = (1.4f + random.nextFloat() * 1.6f).dp.toPx()
                val glint = Color(0xF2FFFFFF)
                drawLine(glint, Offset(x - arm, y), Offset(x + arm, y), 0.7.dp.toPx())
                drawLine(glint, Offset(x, y - arm), Offset(x, y + arm), 0.7.dp.toPx())
                drawCircle(Color.White, arm * 0.28f, Offset(x, y))
            }
        }
    }
    return SnowLayer(image, pad, renderSnowBase(density, width, height, r, depth, seed))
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
    }
    if (theme == SeasonTheme.SNOW) {
        Spacer(
            modifier.drawWithCache {
                val ring = size.minDimension / 2f * 0.80f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val random = Random(23)
                val lumps = List(9) {
                    SnowBump((it + random.nextFloat()) / 9f, 0.07f + random.nextFloat() * 0.09f, 0.03f + random.nextFloat() * 0.07f)
                }
                val drips = List(5) {
                    SnowBump((it + 0.2f + random.nextFloat() * 0.6f) / 5f, 0.04f + random.nextFloat() * 0.05f, 0.03f + random.nextFloat() * 0.08f)
                }
                val steps = 90
                fun point(t: Float, offset: Float): Offset {
                    val angle = (212f + 116f * t) * (PI.toFloat() / 180f)
                    val distance = ring * (1f + offset)
                    return Offset(cx + cos(angle) * distance, cy + sin(angle) * distance)
                }
                fun outline(outer: Boolean, i: Int): Offset {
                    val t = i / steps.toFloat()
                    val fade = sqrt(sin(PI.toFloat() * t).coerceAtLeast(0f))
                    val offset = if (outer) (0.035f + lumps.merged(t)) * fade else -(0.035f + drips.merged(t)) * fade
                    return point(t, offset)
                }
                val path = Path().apply {
                    val start = outline(true, 0)
                    moveTo(start.x, start.y)
                    for (i in 1..steps) outline(true, i).let { lineTo(it.x, it.y) }
                    for (i in steps downTo 0) outline(false, i).let { lineTo(it.x, it.y) }
                    close()
                }
                val snow = Brush.verticalGradient(
                    listOf(Color.White, Color(0xFFF1F7FF), Color(0xFFBDD3F6)),
                    startY = cy - ring * 1.15f,
                    endY = cy - ring * 0.45f,
                )
                onDrawBehind {
                    translate(0f, ring * 0.035f) { drawPath(path, Color(0x66203A66)) }
                    drawPath(path, snow)
                    drawPath(path, Color.White.copy(alpha = 0.7f), style = Stroke(0.8.dp.toPx()))
                }
            }
        )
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
