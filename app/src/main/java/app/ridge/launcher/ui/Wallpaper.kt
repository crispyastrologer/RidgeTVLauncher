package app.ridge.launcher.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
        // A time of day that plays a video (tools/scene_video.py) has none of Ridge's own movement.
        val video = o?.optString("video")?.takeIf { it.isNotEmpty() }
        val spots = if (video != null) null else o?.let { SceneSpots.parse(it, slot) }
        val mask = if (behind && o?.optBoolean("mask") == true) runCatching {
            context.assets.open("scenes/${scene.key(slot)}-mask.png").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }.getOrNull() else null
        val shade = o?.optDouble("shade", 0.0)?.toFloat() ?: 0f
        val train = if (behind && video != null) o?.optString("train")?.takeIf { it.isNotEmpty() }?.let { file ->
            runCatching { TrainFrames.load(context, file) }.getOrNull()
        } else null
        return if (mask == null) PhotoLook(image, null, 130, 360, sceneScrim, spots, shade, video)
        else PhotoLook(image, mask, o!!.optInt("clockTop", 130), o.optInt("clockSize", 360), sceneScrim, spots, shade, video, o.optInt("clockShift", 0), train)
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
    /** A scene's video (an asset path) that plays in place of [image], which is its first frame. */
    val video: String? = null,
    /** How far (screen pixels at 1920 wide, negative is left) the clock sits off centre, so it tucks behind scenery. */
    val clockShift: Int = 0,
    /** What moves in front of the clock in the video (City's train), frame by frame. */
    val train: TrainFrames? = null,
)

/**
 * Where something moving in a scene's video stands in front of the clock (City's train), traced frame by frame at
 * the video's own size by tools/scene_train.py, with a slightly feathered edge. [rects] holds, for each frame, where
 * its shape sits in [sheet] (x, y, width, height) and where it goes in the video (x, y), or null when nothing is
 * there. It plays at [fps] in step with the video, which is [videoW] by [videoH].
 */
class TrainFrames(val sheet: ImageBitmap, val fps: Int, val videoW: Int, val videoH: Int, val rects: Array<IntArray?>) {
    /**
     * Cuts the current frame's shape and the next one's out of the clock: the cut is drawn a frame after the
     * picture arrives, so the next shape keeps the train's nose from running ahead of it.
     */
    fun DrawScope.cut(positionMs: Long) {
        val i = ((positionMs * fps / 1000) % rects.size).toInt()
        cutFrame(i)
        cutFrame((i + 1) % rects.size)
    }

    private fun DrawScope.cutFrame(i: Int) {
        val r = rects[i] ?: return
        val sx = size.width / videoW
        val sy = size.height / videoH
        drawImage(
            sheet,
            srcOffset = IntOffset(r[0], r[1]),
            srcSize = IntSize(r[2], r[3]),
            dstOffset = IntOffset((r[4] * sx).roundToInt(), (r[5] * sy).roundToInt()),
            dstSize = IntSize((r[2] * sx).roundToInt(), (r[3] * sy).roundToInt()),
            blendMode = BlendMode.DstOut,
        )
    }

    companion object {
        /** Reads the trace's description from [file], an asset path, and the picture it names. */
        fun load(context: Context, file: String): TrainFrames {
            val o = JSONObject(context.assets.open(file).use { it.reader().readText() })
            // Only its alpha is used: a quarter of the memory of a colour picture.
            val alpha = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ALPHA_8 }
            val sheet = context.assets.open(o.getString("sheet")).use { BitmapFactory.decodeStream(it, null, alpha) }!!.asImageBitmap()
            val video = o.getJSONArray("video")
            val list = o.getJSONArray("rects")
            val rects = Array(list.length()) { i -> list.optJSONArray(i)?.let { r -> IntArray(6) { r.getInt(it) } } }
            return TrainFrames(sheet, o.optInt("fps", 24), video.getInt(0), video.getInt(1), rects)
        }
    }
}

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
 * and mist. [time] (seconds) drives the movement; null keeps it still. With [play], a scene's video plays
 * between the picture and its scrim, and its cut-out is cut out of the clock, so what moves in front of
 * the clock (a train on the bridge) stays live.
 */
@Composable
fun PhotoWallpaper(
    look: PhotoLook?,
    modifier: Modifier = Modifier,
    airFx: (DrawScope.() -> Unit)? = null,
    time: (() -> Float)? = null,
    play: Boolean = false,
    clock: @Composable (clockTop: Int, clockSize: Int) -> Unit = { _, _ -> },
) {
    Box(modifier.background(Ink.Bg)) {
        Crossfade(targetState = look, animationSpec = tween(1500), label = "photo") { l ->
            if (l == null) return@Crossfade
            Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                Canvas(Modifier.fillMaxSize()) { drawCropped(l.image) }
                val video = l.video
                // The video's place in its loop (ms), updated as each frame arrives, so the train's cut-out keeps step.
                val position = remember { mutableLongStateOf(0L) }
                if (play && video != null) SceneVideo(video) { position.longValue = it }
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(l.scrim)
                    drawShade(l)
                }
                val mask = l.mask
                if (mask != null && video != null) {
                    // A video's scenery moves (a train crosses the bridge), so rather than a still copy laid
                    // over the clock, the clock itself is cut away where the scenery stands and the video shows
                    // through.
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawImage(mask, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), blendMode = BlendMode.DstOut)
                                l.train?.run { cut(position.longValue) }
                            },
                    ) { ShiftedClock(l) { clock(l.clockTop, l.clockSize) } }
                } else ShiftedClock(l) { clock(l.clockTop, l.clockSize) }
                if (mask != null && video == null) {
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

/** The clock moved sideways by the picture's [PhotoLook.clockShift]. */
@Composable
private fun ShiftedClock(l: PhotoLook, clock: @Composable () -> Unit) {
    if (l.clockShift == 0) clock()
    else Box(Modifier.fillMaxSize().graphicsLayer { translationX = l.clockShift * size.width / 1920f }) { clock() }
}

/**
 * A scene's video, silent and looping, filling the screen. It shows only once its first frame is drawn (the
 * still underneath is that same frame), pauses whenever Ridge isn't on screen, and starts again with a fresh
 * player if the system takes its surface or the player fails.
 */
@Composable
private fun SceneVideo(asset: String, onFrame: (Long) -> Unit = {}) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val v = remember(asset) { VideoPlayback(context, asset, lifecycle) }
    DisposableEffect(lifecycle, v) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) v.pause()
            if (e == Lifecycle.Event.ON_START) v.resume()
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            v.close()
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            TextureView(ctx).apply {
                alpha = 0f
                isOpaque = false
                v.view = this
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = v.open(st)
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        v.release()
                        v.texture = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = onFrame(v.position())
                }
            }
        },
    )
}

/** One scene video's player. Start is only ever called once the player has prepared. */
private class VideoPlayback(val context: Context, val asset: String, val lifecycle: Lifecycle) {
    var view: TextureView? = null
    var texture: SurfaceTexture? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var closed = false
    private var failures = 0

    private val visible get() = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    fun open(st: SurfaceTexture) {
        release()
        texture = st
        if (closed) return
        runCatching {
            val p = MediaPlayer()
            player = p
            context.assets.openFd(asset).use { p.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            p.setSurface(Surface(st))
            p.isLooping = true
            p.setVolume(0f, 0f)
            p.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) { view?.alpha = 1f; failures = 0 }
                false
            }
            p.setOnPreparedListener {
                prepared = true
                if (visible) it.start()
            }
            p.setOnErrorListener { _, _, _ -> retry(); true }
            p.prepareAsync()
        }.onFailure { retry() }
    }

    /** Where the video is in its loop, in ms; 0 until it plays. */
    fun position(): Long = if (prepared) runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L) else 0L

    fun pause() {
        val p = player ?: return
        if (prepared) runCatching { if (p.isPlaying) p.pause() }
    }

    fun resume() {
        val p = player
        if (p == null) { texture?.let { open(it) }; return }
        if (prepared) runCatching { if (!p.isPlaying) p.start() }.onFailure { retry() }
    }

    /** Shows the still and tries a fresh player a little later, a few times at most. */
    private fun retry() {
        release()
        view?.alpha = 0f
        if (closed || ++failures > 5) return
        view?.postDelayed({ if (!closed && player == null) texture?.let { open(it) } }, 2000L * failures)
    }

    fun release() {
        player?.let { runCatching { it.release() } }
        player = null
        prepared = false
    }

    fun close() {
        closed = true
        release()
        view = null
        texture = null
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
