package app.ridge.launcher.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import app.ridge.launcher.data.Condition
import app.ridge.launcher.data.Sky
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Weather on the wallpaper, on the 1920 x 1080 grid. Values follow docs/DESIGN.md "Weather effects".
 * Rain, snow, mist and lightning draw in front of the wallpaper and the clock (the scenes and photos show
 * their own sky). Particles are allocated once per condition.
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

    private class Mist(var x: Float, val y: Float, val w: Float, val h: Float, val v: Float, val a: Float)

    private var mist = emptyList<Mist>()
    private var flash = 0f
    private var nextFlash = 0f
    private var reflash = 0f
    private var time = 0f

    /** True when the air layer has something that moves (rain, snow, mist, lightning). */
    val airMoves: Boolean get() = n > 0 || mist.isNotEmpty() || condition?.sky == Sky.Storm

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

    /** In front of the wallpaper and the clock, under the header and dock. */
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
}
