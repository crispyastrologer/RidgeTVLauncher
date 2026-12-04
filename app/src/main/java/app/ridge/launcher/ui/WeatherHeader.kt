package app.ridge.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.ridge.launcher.data.WeatherReading
import app.ridge.launcher.data.Wmo
import kotlin.math.roundToInt

/*
 * The weather under the header's first line, as short lines that stay clear of the clock (the big clock
 * can start as far left as x 420 on the 1920 grid, so nothing here runs past about x 400):
 *   11° LIGHT DRIZZLE
 *   9° ───●─── 11°        today's low to high, the dot at now
 *   ≡ GOOD   ☼ 0   ◊ 98%  air quality, today's peak UV, humidity
 * Temperature scale, signs and pixel icons are adapted from alexandre-farah's Ridge 1.2.0.
 */
@Composable
fun WeatherLines(w: WeatherReading, fahrenheit: Boolean) {
    fun d(c: Double) = (if (fahrenheit) c * 9 / 5 + 32 else c).roundToInt()
    Column(verticalArrangement = Arrangement.spacedBy(10.px)) {
        val sky = Wmo.describe(w.code)
        Mono(if (sky.isNotEmpty()) "${d(w.temperature)}° $sky" else "${d(w.temperature)}°", 20, color = Ink.Paper)
        TemperatureScale(w, ::d)
        val signs = listOfNotNull(
            w.airWord?.let { PixelIcons.Air to it },
            w.uv?.let { PixelIcons.Sun to "${it.roundToInt()}" },
            w.humidity?.let { PixelIcons.Drop to "$it%" },
        )
        if (signs.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.px), verticalAlignment = Alignment.CenterVertically) {
                signs.forEach { (icon, value) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.px), verticalAlignment = Alignment.CenterVertically) {
                        PixelIcon(icon, Ink.Paper.copy(alpha = .8f))
                        Mono(value, 18, color = Ink.Paper.copy(alpha = .9f))
                    }
                }
            }
        }
    }
}

/** Today's low to high in whole degrees, one mark per degree, the dot at the temperature now. */
@Composable
private fun TemperatureScale(w: WeatherReading, d: (Double) -> Int) {
    val low = d(w.low)
    val steps = (d(w.high) - low).coerceAtLeast(1)
    val now = (d(w.temperature) - low).coerceIn(0, steps)
    val paper = Ink.Paper
    val track = paper.copy(alpha = .38f)
    val lift = LocalTextLift.current != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        Mono("$low°", 18, color = paper.copy(alpha = .8f))
        Spacer(Modifier.width(14.px))
        Canvas(Modifier.width(176.px).height(22.px).semantics { contentDescription = "Now ${d(w.temperature)}°" }) {
            val dot = size.height * .36f
            val line = size.height * .09f
            val mark = size.height * .135f
            val y = size.height / 2
            fun at(i: Int) = dot + (size.width - 2 * dot) * i / steps
            val x = at(now)
            if (lift) {   // a soft dark line under the scale, like the text's shadow
                val shade = Color.Black.copy(alpha = .35f)
                drawLine(shade, Offset(at(0), y + 1.5f), Offset(at(steps), y + 1.5f), line * 3)
                drawCircle(shade, dot * 1.5f, Offset(x, y + 1.5f))
            }
            drawLine(track, Offset(at(0), y), Offset(at(steps), y), line)
            drawLine(paper.copy(alpha = .85f), Offset(at(0), y), Offset(x, y), line)
            for (i in 0..steps) drawLine(if (i <= now) paper.copy(alpha = .85f) else track, Offset(at(i), y - mark), Offset(at(i), y + mark), line)
            drawCircle(paper.copy(alpha = .18f), size.height / 2, Offset(x, y))
            drawCircle(paper, dot, Offset(x, y))
        }
        Spacer(Modifier.width(14.px))
        Mono("${d(w.high)}°", 18, color = paper.copy(alpha = .8f))
    }
}

/** A small icon drawn from rows of '#' (ink), on whole screen pixels so every square is equally sharp. */
@Composable
fun PixelIcon(rows: List<String>, ink: Color, cell: Int = 2, modifier: Modifier = Modifier) {
    val lift = LocalTextLift.current != null
    Canvas(modifier.size((rows[0].length * cell).px, (rows.size * cell).px)) {
        val c = (size.width / rows[0].length).toInt().coerceAtLeast(1).toFloat()
        if (lift) rows.forEachIndexed { y, row ->   // the shadow: the same squares, dark, one square lower
            row.forEachIndexed { x, ch -> if (ch == '#') drawRect(Color.Black.copy(alpha = .4f), Offset(x * c, y * c + c * .75f), Size(c, c)) }
        }
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch -> if (ch == '#') drawRect(ink, Offset(x * c, y * c), Size(c, c)) }
        }
    }
}

object PixelIcons {
    val Play = listOf(
        "...........",
        "..#........",
        "..###......",
        "..####.....",
        "..######...",
        "..########.",
        "..######...",
        "..####.....",
        "..###......",
        "..#........",
        "...........",
    )
    val Pause = listOf(
        "...........",
        "..##...##..",
        "..##...##..",
        "..##...##..",
        "..##...##..",
        "..##...##..",
        "..##...##..",
        "..##...##..",
        "..##...##..",
        "..##...##..",
        "...........",
    )
    val Next = listOf(
        "...........",
        ".#......##.",
        ".##.....##.",
        ".###....##.",
        ".#####..##.",
        ".######.##.",
        ".#####..##.",
        ".###....##.",
        ".##.....##.",
        ".#......##.",
        "...........",
    )
    val Previous = listOf(
        "...........",
        ".##......#.",
        ".##.....##.",
        ".##....###.",
        ".##..#####.",
        ".##.######.",
        ".##..#####.",
        ".##....###.",
        ".##.....##.",
        ".##......#.",
        "...........",
    )
    val Air = listOf(
        "...........",
        "...........",
        "########...",
        "...........",
        "...........",
        "...########",
        "...........",
        "...........",
        ".######....",
        "...........",
        "...........",
    )
    val Sun = listOf(
        ".....#.....",
        ".#...#...#.",
        "..#.....#..",
        "....###....",
        "...#...#...",
        "##.#...#.##",
        "...#...#...",
        "....###....",
        "..#.....#..",
        ".#...#...#.",
        ".....#.....",
    )
    val Drop = listOf(
        ".....#.....",
        "....#.#....",
        "....#.#....",
        "...#...#...",
        "...#...#...",
        "..#.....#..",
        "..#.....#..",
        "..#.....#..",
        "...#....#..",
        "...#...#...",
        "....###....",
    )
}
