package app.ridge.launcher.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import app.ridge.launcher.data.DaySlot
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * The spots of a scene's picture that move a little, on the 1920 x 1080 grid (from tools/scene_prep.py):
 * the sun or moon, stars, glints on water and small warm lights.
 */
class SceneSpots(
    val slot: DaySlot,
    val sun: Offset?,
    val sunRadius: Float,
    val sunColor: Color,
    /** x, y, radius, phase, speed for each star. */
    val stars: FloatArray,
    /** x, y, half width, phase, speed for each glint. */
    val glints: FloatArray,
    /** x, y, phase for each light. */
    val lights: FloatArray,
) {
    companion object {
        fun parse(o: JSONObject, slot: DaySlot): SceneSpots {
            val sun = o.optJSONArray("sun")
            fun spread(a: JSONArray?, per: Int, extra: (Int) -> List<Float>): FloatArray {
                if (a == null) return FloatArray(0)
                val out = ArrayList<Float>()
                for (i in 0 until a.length()) {
                    val p = a.getJSONArray(i)
                    for (j in 0 until per) out += p.getDouble(j).toFloat()
                    out += extra(i)
                }
                return out.toFloatArray()
            }
            // Phases and speeds come from each spot's index, so the motion is the same on every start.
            fun phase(i: Int) = (i * 2.399f) % (2f * PI.toFloat())
            fun speed(i: Int) = .6f + ((i * 7919) % 100) / 100f
            return SceneSpots(
                slot = slot,
                sun = sun?.let { Offset(it.getDouble(0).toFloat(), it.getDouble(1).toFloat()) },
                sunRadius = sun?.getDouble(2)?.toFloat() ?: 0f,
                sunColor = sun?.let { Color(android.graphics.Color.parseColor(it.getString(3))) } ?: Color.White,
                stars = spread(o.optJSONArray("stars"), 3) { listOf(phase(it), speed(it)) },
                glints = spread(o.optJSONArray("glints"), 3) { listOf(phase(it + 11), speed(it + 5)) },
                lights = spread(o.optJSONArray("lights"), 2) { listOf(phase(it + 3)) },
            )
        }
    }
}

/**
 * Gentle movement over a scene's picture, drawn over the picture and the clock: [back] is the sky (the sun's
 * glow breathing, twinkling stars, now and then birds crossing behind the digits), [front] the land (glints on water, lamps
 * and windows glowing). [t] is in seconds.
 */
object SceneFx {
    private val Warm = Color(0xFFFFB46A)
    private val Bird = Color(0xFF26222E)

    private inline fun DrawScope.grid(block: DrawScope.() -> Unit) =
        scale(size.width / 1920f, size.height / 1080f, pivot = Offset.Zero, block = block)

    private fun DrawScope.glow(c: Offset, radius: Float, color: Color, alpha: Float) {
        if (alpha <= 0f) return
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), c, radius), radius, c)
    }

    /** The sky. [clockTop] and [clockSize] place the digits, which birds pass behind. */
    fun back(scope: DrawScope, s: SceneSpots, t: Float, clockTop: Int, clockSize: Int) = with(scope) {
        grid {
            val sun = s.sun
            if (sun != null) {
                val night = s.slot == DaySlot.Night
                val breathe = .5f + .5f * sin(t * .45f)
                glow(sun, s.sunRadius * (if (night) 4.2f else 3.4f), s.sunColor, (if (night) .07f else .10f) + .07f * breathe)
            }
            val st = s.stars
            var i = 0
            while (i < st.size) {
                val tw = sin(t * st[i + 4] * 1.3f + st[i + 3])
                val a = .12f + .6f * tw * tw * tw * tw
                drawCircle(Color.White.copy(alpha = a), st[i + 2] * .8f, Offset(st[i], st[i + 1]))
                i += 5
            }
            if (s.slot != DaySlot.Night) {
                val k = clockSize / 360f
                clipRect(430f * k + 960f * (1 - k), clockTop + 80f * k, 1500f * k + 960f * (1 - k), clockTop + 350f * k, ClipOp.Difference) { birds(t) }
            }
        }
    }

    /** A small flock crosses the sky about once every 80 seconds, right to left, flapping. */
    private fun DrawScope.birds(t: Float) {
        val period = 80f
        val cycle = floor(t / period)
        val k = t - cycle * period
        val speed = 75f
        val x0 = 2000f - k * speed
        if (x0 < -260f) return
        val seed = (cycle.toInt() * 1103515245 + 12345) ushr 8
        val y0 = 240f + (seed % 160)
        val count = 2 + seed % 3
        for (b in 0 until count) {
            val bx = x0 + b * 46f + (b % 2) * 14f
            val by = y0 + b * 16f - (b % 2) * 22f
            val flap = sin(t * 7f + b * 1.9f)
            val span = 11f
            val lift = 4f + 5f * flap
            drawLine(Bird.copy(alpha = .55f), Offset(bx - span, by - lift), Offset(bx, by), 2.2f, StrokeCap.Round)
            drawLine(Bird.copy(alpha = .55f), Offset(bx, by), Offset(bx + span, by - lift), 2.2f, StrokeCap.Round)
        }
    }

    fun front(scope: DrawScope, s: SceneSpots, t: Float) = with(scope) {
        grid {
            val gl = s.glints
            if (gl.isNotEmpty()) {
                val tone = lerp(s.sunColor, Color.White, .45f)
                val strength = if (s.slot == DaySlot.Night) .7f else .4f
                var i = 0
                while (i < gl.size) {
                    val w = sin(t * .8f * gl[i + 4] + gl[i + 3])
                    val a = max(0f, w) * max(0f, w) * strength
                    if (a > .01f) {
                        val half = gl[i + 2] * (.6f + .4f * w)
                        val x = gl[i] + 6f * sin(t * .25f + gl[i + 3])
                        drawRoundRect(
                            tone.copy(alpha = a), Offset(x - half, gl[i + 1] - 1.5f), Size(half * 2, 3f), CornerRadius(1.5f),
                            blendMode = BlendMode.Plus,
                        )
                    }
                    i += 5
                }
            }
            val li = s.lights
            var j = 0
            while (j < li.size) {
                val ph = li[j + 2]
                val flicker = .5f * sin(t * 2.1f + ph) + .3f * sin(t * 3.7f + ph * 1.7f) + .2f * sin(t * .6f + ph)
                glow(Offset(li[j], li[j + 1]), 46f, Warm, .2f + .08f * flicker)
                j += 3
            }
        }
    }
}
