package app.ridge.launcher.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.ridge.launcher.data.DaySlot
import app.ridge.launcher.data.Photos
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A drawn scene: one place in four pictures, at dawn, day, sunset and night. The pictures, their cut-outs
 * and where the clock goes come from tools/scene_prep.py (assets/scenes).
 */
class Scene(val id: String, val label: String) {
    fun key(slot: DaySlot) = "$id-${slot.name.lowercase()}"
    fun asset(slot: DaySlot) = "scenes/${key(slot)}.jpg"
}

object Scenes {
    val all = listOf(Scene("outpost", "Outpost"), Scene("observatory", "Observatory"), Scene("coast", "Coast"), Scene("city", "City"))

    /** The scene with this id; any other wallpaper value that isn't a photo or a solid falls back to the first. */
    fun byId(id: String): Scene? = all.firstOrNull { it.id == id } ?: all.firstOrNull()

    @Volatile private var info: JSONObject? = null

    private fun info(context: Context, key: String): JSONObject? = (info ?: runCatching {
        JSONObject(context.assets.open("scenes/scenes.json").bufferedReader().use { it.readText() })
    }.getOrNull()?.also { info = it })?.optJSONObject(key)

    /**
     * The scene's picture for [slot], ready to show, with the spots that move. With [behind], scenery that
     * has a cut-out covers the clock. Call off the main thread.
     */
    fun look(context: Context, scene: Scene, slot: DaySlot, behind: Boolean, maxWidth: Int = 1920): PhotoLook? {
        val image = Photos.load(context, scene.asset(slot), maxWidth) ?: return null
        val o = info(context, scene.key(slot))
        val spots = o?.let { SceneSpots.parse(it, slot) }
        val mask = if (behind && o?.optBoolean("mask") == true) runCatching {
            context.assets.open("scenes/${scene.key(slot)}-mask.png").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }.getOrNull() else null
        val shade = o?.optDouble("shade", 0.0)?.toFloat() ?: 0f
        return if (mask == null) PhotoLook(image, null, 130, 360, sceneScrim, spots, shade)
        else PhotoLook(image, mask, o!!.optInt("clockTop", 130), o.optInt("clockSize", 360), sceneScrim, spots, shade)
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

/**
 * A picture ready to show (a photo or a scene): the image, its scenery mask (or null), where its clock goes
 * and the shade over it that keeps the clock, status line and dock readable.
 */
class PhotoLook(
    val image: ImageBitmap,
    val mask: ImageBitmap?,
    val clockTop: Int,
    val clockSize: Int,
    val scrim: Brush = photoScrim,
    /** A scene's spots that move gently (see [SceneFx]); photos have none. */
    val spots: SceneSpots? = null,
    /** How much (0 to 0.5) a bright sky is deepened down to the clock, so white digits read. */
    val shade: Float = 0f,
)

private val photoScrim = Brush.verticalGradient(
    0f to Color(0x99000000), .35f to Color(0x26000000), .6f to Color(0x26000000), 1f to Color(0xBF000000),
)

/** Lighter than a photo's: the scenes are calm and already darker at the bottom. */
private val sceneScrim = Brush.verticalGradient(
    0f to Color(0x73000000), .35f to Color(0x1A000000), .6f to Color(0x14000000), 1f to Color(0x99000000),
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
 * Deepens a bright sky evenly across the width, down to just below the clock's digits, so white digits read.
 * [PhotoLook.shade] is its strength at the top and through the digits.
 */
private fun DrawScope.drawShade(l: PhotoLook, blendMode: BlendMode = BlendMode.SrcOver) {
    if (l.shade <= 0f) return
    val k = l.clockSize / 360f
    val u = size.height / 1080f
    val middle = (l.clockTop + (92 + 124) * k) * u
    val end = (l.clockTop + (92 + 248) * k + 180) * u
    drawRect(
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = l.shade),
            middle / size.height to Color.Black.copy(alpha = l.shade * .8f),
            end / size.height to Color.Transparent,
        ),
        blendMode = blendMode,
    )
}

/**
 * A photo or scene wallpaper. Layers: the picture with its scrim, then the clock, then (when the picture has
 * a mask) its own scenery again on top, so peaks, trees and rooftops overlap the bottom of the digits. The
 * whole stack cross-fades when the picture changes. A scene's gentle movement goes on top, then rain, snow
 * and mist. [time] (seconds) drives the movement; null keeps it still.
 */
@Composable
fun PhotoWallpaper(
    look: PhotoLook?,
    modifier: Modifier = Modifier,
    airFx: (DrawScope.() -> Unit)? = null,
    time: (() -> Float)? = null,
    clock: @Composable (clockTop: Int, clockSize: Int) -> Unit = { _, _ -> },
) {
    Box(modifier.background(Ink.Bg)) {
        Crossfade(targetState = look, animationSpec = tween(1500), label = "photo") { l ->
            if (l == null) return@Crossfade
            Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCropped(l.image)
                    drawRect(l.scrim)
                    drawShade(l)
                }
                clock(l.clockTop, l.clockSize)
                val mask = l.mask
                if (mask != null) {
                    Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                        drawCropped(l.image)
                        // Keep only the scenery, then shade it exactly like the photo behind.
                        drawImage(mask, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), blendMode = BlendMode.DstIn)
                        drawRect(l.scrim, blendMode = BlendMode.SrcAtop)
                        drawShade(l, BlendMode.SrcAtop)
                    }
                }

            }
        }
        // A scene's movement sits over the whole stack in a layer of its own, so each frame redraws only these
        // few small shapes, never the picture and its cut-out. Stars over the digits barely show; birds pass behind them.
        val spots = look?.spots
        if (spots != null) Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val t = time?.invoke() ?: 0f
            SceneFx.back(this, spots, t, look.clockTop, look.clockSize)
            SceneFx.front(this, spots, t)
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
