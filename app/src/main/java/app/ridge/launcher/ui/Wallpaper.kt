package app.ridge.launcher.ui

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One layer of a scene on the 1920 x 1080 grid: a filled path with a vertical gradient. [clip] layers
 * (shadow faces) only draw inside the layer before them. [role] "haze" thins out at night, "lights"
 * (windows) glow at night; other layers fade to their own [nightBrush] at night (moonlit blues).
 */
class SceneLayer(val path: Path, val brush: Brush, val alpha: Float, val clip: Boolean, val role: String?, val nightBrush: Brush? = null)

class Glint(val x: Float, val y: Float, val w: Float, val h: Float, val alpha: Float)

/**
 * A layered scene: sky, sun and halo, the back layers, then the clock, then the front layers that cover
 * the bottom of the digits. The art comes from tools/scenes.py (assets/scenes/<id>.json).
 */
class Scene(
    val id: String,
    val label: String,
    val sky: List<Color>,
    /** The sky at night (four stops, like [sky]); null darkens the day sky instead. */
    val nightSky: List<Color>?,
    val sun: Offset,
    val sunRadius: Float,
    val back: List<SceneLayer>,
    val front: List<SceneLayer>,
    val glints: List<Glint>,
)

object Scenes {
    private val ORDER = listOf("mountains", "dunes", "skyline", "sea")

    private val loaded = androidx.compose.runtime.mutableStateOf<List<Scene>>(emptyList())

    /** Read once from assets, off the main thread (HomeActivity starts [load]); empty until then. */
    val all: List<Scene> get() = loaded.value

    fun load(context: Context) {
        if (loaded.value.isNotEmpty()) return
        loaded.value = ORDER.mapNotNull { id ->
            runCatching {
                parse(JSONObject(context.assets.open("scenes/$id.json").bufferedReader().use { it.readText() }))
            }.getOrNull()
        }
    }

    fun byId(id: String): Scene? = all.firstOrNull { it.id == id } ?: all.firstOrNull()

    private fun color(v: Long) = Color(v.toInt())

    private fun layers(a: JSONArray): List<SceneLayer> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val y0 = o.getDouble("y0").toFloat()
        val y1 = o.getDouble("y1").toFloat()
        SceneLayer(
            path = svg(o.getString("d")),
            brush = Brush.verticalGradient(listOf(color(o.getLong("top")), color(o.getLong("bottom"))), startY = y0, endY = y1),
            alpha = o.optDouble("alpha", 1.0).toFloat(),
            clip = o.optBoolean("clip", false),
            role = o.optString("role").takeIf { it.isNotEmpty() },
            nightBrush = if (o.has("nightTop")) {
                Brush.verticalGradient(listOf(color(o.getLong("nightTop")), color(o.getLong("nightBottom"))), startY = y0, endY = y1)
            } else null,
        )
    }

    private fun parse(o: JSONObject): Scene {
        val sky = o.getJSONArray("sky")
        val sun = o.getJSONArray("sun")
        val glints = o.getJSONArray("glints")
        return Scene(
            id = o.getString("id"),
            label = o.getString("label"),
            sky = (0 until sky.length()).map { color(sky.getLong(it)) },
            nightSky = o.optJSONArray("nightSky")?.let { n -> (0 until n.length()).map { color(n.getLong(it)) } },
            sun = Offset(sun.getDouble(0).toFloat(), sun.getDouble(1).toFloat()),
            sunRadius = o.optDouble("sunR", 44.0).toFloat(),
            back = layers(o.getJSONArray("back")),
            front = layers(o.getJSONArray("front")),
            glints = (0 until glints.length()).map { i ->
                val g = glints.getJSONArray(i)
                Glint(g.getDouble(0).toFloat(), g.getDouble(1).toFloat(), g.getDouble(2).toFloat(), g.getDouble(3).toFloat(), g.getDouble(4).toFloat())
            },
        )
    }
}

/**
 * Solid wallpapers in Nothing's palette: Black, Graphite, Silver (the home screen turns to black ink on it)
 * and the household's accent colour.
 */
object Solids {
    class Solid(val id: String, val label: String, val color: Color?)

    const val PREFIX = "solid:"
    val all = listOf(
        Solid("${PREFIX}black", "Black", Color(0xFF000000)),
        Solid("${PREFIX}graphite", "Graphite", Color(0xFF2B2B2B)),
        Solid("${PREFIX}silver", "Silver", Color(0xFFD6D6D4)),
        Solid("${PREFIX}accent", "Accent", null),
    )

    /** Carbon and White were dropped; a saved choice of either moves to the nearest that's left. */
    private val RETIRED = mapOf("${PREFIX}carbon" to "${PREFIX}black", "${PREFIX}white" to "${PREFIX}silver")

    fun byId(id: String): Solid? = (RETIRED[id] ?: id).let { key -> all.firstOrNull { it.id == key } }

    /** The solid's colour; the Accent solid follows the accent chosen in Style. */
    fun colorOf(s: Solid, accent: Color): Color = s.color ?: accent

    /**
     * Light enough that the home screen should use black ink. Yellows (Amber, Lime) always count as light:
     * black reads better on them than white, even when they're fairly deep.
     */
    fun isLight(c: Color): Boolean {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(c.toArgb(), hsv)
        val yellow = hsv[0] in 35f..85f && hsv[1] > 0.4f && hsv[2] > 0.6f
        return yellow || c.luminance() > 0.4f
    }
}

/** Parses the SVG path subset the scenes use: absolute M, L, C, Q, T and Z. */
fun svg(d: String): Path {
    val tokens = Regex("[MLCQTZ]|-?\\d+(?:\\.\\d+)?").findAll(d).map { it.value }.toList()
    val path = Path()
    var i = 0
    var cmd = 'M'
    var cx = 0f; var cy = 0f            // current point
    var qx = 0f; var qy = 0f            // last quadratic control point
    var lastWasQuad = false
    fun num() = tokens[i++].toFloat()
    while (i < tokens.size) {
        val t = tokens[i]
        if (t[0].isLetter()) { cmd = t[0]; i++; if (cmd == 'Z') { path.close(); lastWasQuad = false; continue } }
        when (cmd) {
            'M' -> { cx = num(); cy = num(); path.moveTo(cx, cy); lastWasQuad = false; cmd = 'L' }
            'L' -> { cx = num(); cy = num(); path.lineTo(cx, cy); lastWasQuad = false }
            'C' -> {
                val x1 = num(); val y1 = num(); val x2 = num(); val y2 = num()
                cx = num(); cy = num(); path.cubicTo(x1, y1, x2, y2, cx, cy); lastWasQuad = false
            }
            'Q' -> { qx = num(); qy = num(); cx = num(); cy = num(); path.quadraticTo(qx, qy, cx, cy); lastWasQuad = true }
            'T' -> {
                val nx = if (lastWasQuad) 2 * cx - qx else cx
                val ny = if (lastWasQuad) 2 * cy - qy else cy
                qx = nx; qy = ny; cx = num(); cy = num(); path.quadraticTo(qx, qy, cx, cy); lastWasQuad = true
            }
            else -> i++
        }
    }
    return path
}

/** Night settles over the landscape as this cool near-black, at up to half strength. */
private val NightShade = Color(0xFF04060C)

private fun DrawScope.drawLayers(layers: List<SceneLayer>, night: Float) {
    var body: Path? = null
    for (l in layers) {
        val alpha = when {
            l.role == "haze" -> l.alpha * (1f - 0.7f * night)
            l.role == "lights" -> l.alpha * (0.25f + 0.75f * night)
            l.clip -> l.alpha * (1f - 0.4f * night)   // shadow faces soften in moonlight
            else -> l.alpha
        }
        val prev = body
        if (l.clip && prev != null) {
            clipPath(prev) { drawPath(l.path, l.brush, alpha = alpha) }
        } else {
            drawPath(l.path, l.brush, alpha = alpha)
        }
        if (!l.clip && l.role == null) {
            body = l.path
            if (night > 0f) {
                val nb = l.nightBrush
                if (nb != null) drawPath(l.path, nb, alpha = l.alpha * night)
                else drawPath(l.path, NightShade, alpha = 0.5f * night)
            }
        }
    }
}

private inline fun DrawScope.onGrid(block: DrawScope.() -> Unit) =
    scale(size.width / 1920f, size.height / 1080f, pivot = Offset.Zero, block = block)

/** A photo ready to show: the picture, its scenery mask (or null) and where its clock goes. */
class PhotoLook(val image: ImageBitmap, val mask: ImageBitmap?, val clockTop: Int, val clockSize: Int)

private val photoScrim = Brush.verticalGradient(
    0f to Color(0x99000000), .35f to Color(0x26000000), .6f to Color(0x26000000), 1f to Color(0xBF000000),
)

/** Draws [image] centre-cropped to fill the canvas, as ContentScale.Crop would. */
private fun DrawScope.drawCropped(image: ImageBitmap, blendMode: BlendMode = BlendMode.SrcOver) {
    val scale = max(size.width / image.width, size.height / image.height)
    val srcW = (size.width / scale).roundToInt().coerceAtMost(image.width)
    val srcH = (size.height / scale).roundToInt().coerceAtMost(image.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - srcW) / 2, (image.height - srcH) / 2),
        srcSize = IntSize(srcW, srcH),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        blendMode = blendMode,
    )
}

/**
 * A photo wallpaper. Layers: the photo with its scrim, then the clock, then (when the photo has a mask)
 * the photo's own scenery again on top, so peaks, trees and rooftops overlap the bottom of the digits.
 * The whole stack cross-fades when the photo changes. Rain, snow and mist fall in front of everything.
 */
@Composable
fun PhotoWallpaper(
    look: PhotoLook?,
    modifier: Modifier = Modifier,
    airFx: (DrawScope.() -> Unit)? = null,
    clock: @Composable (clockTop: Int, clockSize: Int) -> Unit = { _, _ -> },
) {
    Box(modifier.background(Ink.Bg)) {
        Crossfade(targetState = look, animationSpec = tween(1500), label = "photo") { l ->
            if (l == null) return@Crossfade
            Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCropped(l.image)
                    drawRect(photoScrim)
                }
                clock(l.clockTop, l.clockSize)
                val mask = l.mask
                if (mask != null) {
                    Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                        drawCropped(l.image)
                        // Keep only the scenery, then shade it exactly like the photo behind.
                        drawImage(mask, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), blendMode = BlendMode.DstIn)
                        drawRect(photoScrim, blendMode = BlendMode.SrcAtop)
                    }
                }
            }
        }
        if (airFx != null) Canvas(Modifier.fillMaxSize().graphicsLayer(), onDraw = airFx)
    }
}


/**
 * The full wallpaper with [clock] drawn between the back and front layers.
 * [sunColor] and [sunAlpha] follow the weather (dimmed in fog, hidden in rain, a white moon at night);
 * [night] (0 to 1) darkens the landscape, thins the haze and lights the windows; [skyFx] draws behind the
 * landscape and [airFx] in front of it.
 */
@Composable
fun Wallpaper(
    scene: Scene,
    modifier: Modifier = Modifier,
    sunColor: Color = Ink.Accent,
    sunAlpha: Float = 1f,
    night: Float = 0f,
    skyFx: (DrawScope.() -> Unit)? = null,
    airFx: (DrawScope.() -> Unit)? = null,
    clock: @Composable () -> Unit = {},
) {
    val sky = remember(scene) {
        Brush.verticalGradient(0f to scene.sky[0], .38f to scene.sky[1], .62f to scene.sky[2], 1f to scene.sky[3])
    }
    val nightSky = remember(scene) {
        scene.nightSky?.let { Brush.verticalGradient(0f to it[0], .38f to it[1], .62f to it[2], 1f to it[3]) }
    }
    Box(modifier.background(sky)) {
        if (nightSky != null && night > 0f) Canvas(Modifier.fillMaxSize()) { drawRect(nightSky, alpha = night) }
        if (skyFx != null) Canvas(Modifier.fillMaxSize().graphicsLayer(), onDraw = skyFx)
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            onGrid {
                // At night the sun becomes a smaller moon with a fainter glow.
                val r = scene.sunRadius * (1f - 0.28f * night)
                drawCircle(
                    Brush.radialGradient(listOf(sunColor.copy(alpha = 0.26f * (1f - 0.4f * night) * sunAlpha), Color.Transparent), scene.sun, r * 5),
                    radius = r * 5, center = scene.sun,
                )
                drawCircle(sunColor.copy(alpha = sunAlpha), radius = r, center = scene.sun)
                drawLayers(scene.back, night)
            }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { clock() }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            onGrid {
                drawLayers(scene.front, night)
                scene.glints.forEach {
                    drawRoundRect(sunColor.copy(alpha = it.alpha * sunAlpha), Offset(it.x, it.y), Size(it.w, it.h), CornerRadius(it.h / 2))
                }
            }
        }
        if (airFx != null) Canvas(Modifier.fillMaxSize().graphicsLayer(), onDraw = airFx)
    }
}

/** A solid wallpaper: the colour, a very soft vignette and the clock; rain and snow still fall over it. */
@Composable
fun SolidWallpaper(color: Color, modifier: Modifier = Modifier, airFx: (DrawScope.() -> Unit)? = null, clock: @Composable () -> Unit = {}) {
    Box(modifier.background(color)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(Color.Transparent, Color(0x29000000)), center, size.maxDimension * 0.75f))
        }
        clock()
        if (airFx != null) Canvas(Modifier.fillMaxSize().graphicsLayer(), onDraw = airFx)
    }
}
