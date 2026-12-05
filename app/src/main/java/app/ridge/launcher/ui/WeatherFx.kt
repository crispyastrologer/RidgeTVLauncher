package app.ridge.launcher.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import app.ridge.launcher.data.Condition
import app.ridge.launcher.data.Sky
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Weather on the wallpaper, on the 1920 x 1080 grid. Values follow docs/DESIGN.md "Weather effects".
 * Sky effects (tint, glow, rays, clouds, stars) draw behind the landscape; air effects (rain, snow,
 * mist, lightning) draw in front of it and the clock. Particles are allocated once per condition.
 */
class WeatherFx {
    var condition: Condition? = null
        private set

    private val rnd = Random(7)
    private fun r(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)

    // Rain and snow, as parallel arrays so a frame allocates nothing.
    private var n = 0
    private var px = FloatArray(0); private var py = FloatArray(0); private var len = FloatArray(0)
    private var vy = FloatArray(0); private var alpha = FloatArray(0); private var sway = FloatArray(0); private var phase = FloatArray(0)

    private class Cloud(var x: Float, val y: Float, val w: Float, val h: Float, val v: Float)
    private class Star(val x: Float, val y: Float, val r: Float, val ph: Float, val s: Float)
    private class Mist(var x: Float, val y: Float, val w: Float, val h: Float, val v: Float, val a: Float)

    private var clouds = emptyList<Cloud>()
    private var stars = emptyList<Star>()
    private var mist = emptyList<Mist>()
    private var flash = 0f
    private var nextFlash = 0f
    private var reflash = 0f
    private var time = 0f
    private val ray = Path()

    /** True when the air layer has something that moves (rain, snow, mist, lightning). */
    val airMoves: Boolean get() = n > 0 || mist.isNotEmpty() || condition?.sky == Sky.Storm

    /** True when the sky layer has something that moves (clouds, stars, sun glow and rays). */
    val skyMoves: Boolean get() = clouds.isNotEmpty() || stars.isNotEmpty() ||
        (condition?.let { !it.night && (it.sky == Sky.Clear || it.sky == Sky.PartlyCloudy) } ?: false)

    fun reset(c: Condition) {
        condition = c
        val counts = when (c.sky) {
            Sky.Drizzle -> intArrayOf(60, 90, 130)
            Sky.Rain -> intArrayOf(110, 200, 300)
            Sky.Storm -> intArrayOf(260, 300, 340)
            Sky.Snow -> intArrayOf(80, 150, 240)
            else -> intArrayOf(0, 0, 0)
        }
        n = counts[c.level.coerceIn(0, 2)]
        px = FloatArray(n); py = FloatArray(n); len = FloatArray(n); vy = FloatArray(n)
        alpha = FloatArray(n); sway = FloatArray(n); phase = FloatArray(n)
        for (i in 0 until n) spawn(i, anywhere = true)

        val cloudCount = when (c.sky) {
            Sky.PartlyCloudy -> 4; Sky.Overcast -> 9; Sky.Fog -> 3; Sky.Drizzle -> 6; Sky.Rain -> 7; Sky.Storm -> 8; Sky.Snow -> 6
            else -> 0
        }
        clouds = List(cloudCount) { Cloud(r(-600f, 1920f), r(40f, 360f), r(420f, 780f), r(70f, 130f), r(5f, 14f)) }
        stars = if (c.night && (c.sky == Sky.Clear || c.sky == Sky.PartlyCloudy)) {
            List(150) { Star(r(0f, 1920f), r(0f, 520f), r(.6f, 1.8f), r(0f, 6.28f), r(.5f, 1.6f)) }
        } else emptyList()
        mist = if (c.sky == Sky.Fog) {
            List(8) { i -> Mist(r(0f, 1920f), 330f + i * 85f, r(900f, 1600f), r(80f, 150f), r(8f, 18f) * if (i % 2 == 1) 1 else -1, r(.09f, .17f)) }
        } else emptyList()
        nextFlash = time + 1.5f
    }

    private fun spawn(i: Int, anywhere: Boolean) {
        val sky = condition?.sky ?: return
        py[i] = if (anywhere) r(-100f, 1080f) else r(-140f, -20f)
        when (sky) {
            Sky.Snow -> { px[i] = r(-100f, 2020f); len[i] = r(1.5f, 4.5f); vy[i] = r(40f, 110f); sway[i] = r(12f, 40f); phase[i] = r(0f, 6.28f); alpha[i] = r(.45f, .9f) }
            Sky.Drizzle -> { px[i] = r(-200f, 2020f); len[i] = r(10f, 20f); vy[i] = r(520f, 720f); alpha[i] = r(.14f, .28f) }
            else -> { px[i] = r(-300f, 2020f); len[i] = r(24f, if (sky == Sky.Storm) 64f else 46f); vy[i] = r(1200f, if (sky == Sky.Storm) 2100f else 1650f); alpha[i] = r(.16f, .42f) }
        }
    }

    private val wind get() = if (condition?.sky == Sky.Storm) .22f else .12f

    /** Advance by [dt] seconds. */
    fun step(dt: Float) {
        val c = condition ?: return
        time += dt
        when (c.sky) {
            Sky.Snow -> for (i in 0 until n) {
                py[i] += vy[i] * dt
                px[i] += sin(time * .9f + phase[i]) * sway[i] * dt
                if (py[i] - len[i] > 1080f) spawn(i, anywhere = false)
            }
            Sky.Drizzle, Sky.Rain, Sky.Storm -> for (i in 0 until n) {
                py[i] += vy[i] * dt
                px[i] += vy[i] * wind * dt
                if (py[i] - len[i] > 1080f) spawn(i, anywhere = false)
            }
            else -> Unit
        }
        clouds.forEach { it.x += it.v * dt; if (it.x > 2120f) it.x = -it.w - 200f }
        mist.forEach {
            it.x += it.v * dt
            if (it.x > 1920f + it.w / 2) it.x = -it.w / 2
            if (it.x < -it.w / 2) it.x = 1920f + it.w / 2
        }
        if (c.sky == Sky.Storm) {
            if (time > nextFlash) { flash = 1f; nextFlash = time + r(6f, 13f); reflash = if (rnd.nextFloat() < .6f) time + .18f else 0f }
            if (reflash > 0f && time > reflash) { flash = .7f; reflash = 0f }
            flash = max(0f, flash - dt * 4f)
        }
    }

    private fun DrawScope.grid(block: DrawScope.() -> Unit) =
        scale(size.width / 1920f, size.height / 1080f, pivot = Offset.Zero, block = block)

    private fun DrawScope.puff(x: Float, y: Float, radius: Float, color: Color, a: Float) {
        drawCircle(
            brush = Brush.radialGradient(listOf(color.copy(alpha = a), color.copy(alpha = 0f)), center = Offset(x, y), radius = radius),
            radius = radius, center = Offset(x, y),
        )
    }

    /** Behind the landscape. [sun] is the scene's sun position, or null for a scene without one. */
    fun drawSky(scope: DrawScope, sun: Offset?) = with(scope) {
        val c = condition ?: return@with
        grid {
            // Night darkening comes from each scene's own night sky (Wallpaper), not a grey wash here.
            tint(c.sky)?.let { drawRect(it) }
            stars.forEach { s ->
                val a = (.3f + .35f * sin(time * s.s + s.ph)).coerceIn(0f, 1f)
                drawCircle(Ink.Paper.copy(alpha = a), s.r, Offset(s.x, s.y))
            }
            if (sun != null && c.night) puff(sun.x, sun.y, 240f, Ink.Paper, .08f)
            if (sun != null && !c.night && (c.sky == Sky.Clear || c.sky == Sky.PartlyCloudy)) {
                val k = if (c.sky == Sky.Clear) 1f else .55f
                val pulse = .85f + .15f * sin(time * .8f)
                puff(sun.x, sun.y, 560f, Color(0xFFFF7850), .32f * k * pulse)
                puff(sun.x, sun.y, 220f, Color(0xFFFFAA82), .28f * k * pulse)
                translate(sun.x, sun.y) {
                    rotate(degrees = (time * .025f * 180f / PI.toFloat()), pivot = Offset.Zero) {
                        for (i in 0 until 12) {
                            val ang = i / 12f * 2f * PI.toFloat()
                            val rayLen = 950f + 140f * sin(time * .5f + i * 1.7f)
                            val half = .045f + .02f * sin(time * .4f + i)
                            val a = max(0f, (.05f + .035f * sin(time * .6f + i * 2.1f)) * k)
                            ray.reset()
                            ray.moveTo(0f, 0f)
                            ray.lineTo(cos(ang - half) * rayLen, sin(ang - half) * rayLen)
                            ray.lineTo(cos(ang + half) * rayLen, sin(ang + half) * rayLen)
                            ray.close()
                            drawPath(
                                ray,
                                Brush.radialGradient(listOf(Color(0xFFFFCDAF).copy(alpha = a), Color(0x00FFCDAF)), Offset.Zero, rayLen),
                                blendMode = BlendMode.Plus,
                            )
                        }
                    }
                }
            }
            val dark = c.sky == Sky.Rain || c.sky == Sky.Storm
            val cloud = if (dark) Color(0xFF787A7E) else Color(0xFFE1DFDA)
            val a = when { c.sky == Sky.PartlyCloudy -> .13f; dark -> .22f; else -> .18f }
            clouds.forEach { cl ->
                puff(cl.x, cl.y, cl.h * 1.5f, cloud, a)
                puff(cl.x + cl.w * .3f, cl.y - cl.h * .35f, cl.h * 1.9f, cloud, a)
                puff(cl.x + cl.w * .62f, cl.y - cl.h * .1f, cl.h * 1.6f, cloud, a)
                puff(cl.x + cl.w * .9f, cl.y + cl.h * .1f, cl.h * 1.2f, cloud, a)
            }
        }
    }

    /** In front of the landscape and the clock, under the header and dock. */
    fun drawAir(scope: DrawScope) = with(scope) {
        val c = condition ?: return@with
        grid {
            when (c.sky) {
                Sky.Drizzle, Sky.Rain, Sky.Storm -> {
                    val w = wind
                    val stroke = if (c.sky == Sky.Drizzle) 1.2f else 1.8f
                    for (i in 0 until n) {
                        drawLine(
                            color = Color(0xFFD2D6DA).copy(alpha = alpha[i]),
                            start = Offset(px[i], py[i]),
                            end = Offset(px[i] - len[i] * w, py[i] - len[i]),
                            strokeWidth = stroke, cap = StrokeCap.Round,
                        )
                    }
                }
                Sky.Snow -> for (i in 0 until n) drawCircle(Ink.Paper.copy(alpha = alpha[i]), len[i], Offset(px[i], py[i]))
                else -> Unit
            }
            mist.forEach { m ->
                translate(m.x, m.y) {
                    scale(m.w / m.h / 2f, 1f, pivot = Offset.Zero) { puff(0f, 0f, m.h, Color(0xFFCDCDCA), m.a) }
                }
            }
            if (flash > 0f) drawRect(Color(0xFFE8ECF4).copy(alpha = .2f * flash), size = Size(1920f, 1080f))
        }
    }

    private fun tint(sky: Sky): Color? = when (sky) {
        Sky.Overcast -> Color(18, 20, 23).copy(alpha = .35f)
        Sky.Fog -> Color(150, 150, 148).copy(alpha = .10f)
        Sky.Drizzle -> Color(18, 20, 23).copy(alpha = .30f)
        Sky.Rain -> Color(14, 16, 19).copy(alpha = .42f)
        Sky.Storm -> Color(6, 7, 10).copy(alpha = .55f)
        Sky.Snow -> Color(205, 210, 215).copy(alpha = .07f)
        else -> null
    }

    companion object {
        /** How the scene's red sun looks in this weather: colour and opacity. */
        fun sunLook(c: Condition?): Pair<Color, Float> = when {
            c == null -> Ink.Accent to 1f
            c.night -> Ink.Paper to when (c.sky) {
                Sky.Clear, Sky.PartlyCloudy -> 1f
                Sky.Fog, Sky.Drizzle, Sky.Snow -> .35f
                else -> 0f
            }
            c.sky == Sky.Fog || c.sky == Sky.Drizzle || c.sky == Sky.Snow -> Ink.Accent to .35f
            c.sky == Sky.Overcast || c.sky == Sky.Rain || c.sky == Sky.Storm -> Ink.Accent to 0f
            else -> Ink.Accent to 1f
        }
    }
}
