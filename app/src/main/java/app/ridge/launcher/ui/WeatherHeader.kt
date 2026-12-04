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
 *   9° ■■■■■■□□□□□□ 11°   today's low to high in small squares, the accent square at now
 *   ≡ GOOD   ☼ 0   ◊ 98%  air quality, today's peak UV, humidity
 * Temperature scale, signs and pixel icons are adapted from alexandre-farah's Ridge 1.2.0.
 */
@Composable
fun WeatherLines(w: WeatherReading, fahrenheit: Boolean) {
    fun d(c: Double) = (if (fahrenheit) c * 9 / 5 + 32 else c).roundToInt()
    // Quiet and even: the reading in full white, then two lines of details in one size and one soft white.
    val soft = Ink.Paper.copy(alpha = .78f)
    Column(verticalArrangement = Arrangement.spacedBy(9.px)) {
        val sky = Wmo.describe(w.code)
        Mono(if (sky.isNotEmpty()) "${d(w.temperature)}° $sky" else "${d(w.temperature)}°", 20, color = Ink.Paper)
        TemperatureDots(w, ::d, soft)
        val signs = listOfNotNull(
            w.airWord?.let { PixelIcons.Air to it },
            w.uv?.let { PixelIcons.Sun to "${it.roundToInt()}" },
            w.humidity?.let { PixelIcons.Drop to "$it%" },
        )
        if (signs.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.px), verticalAlignment = Alignment.CenterVertically) {
                signs.forEach { (icon, value) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.px), verticalAlignment = Alignment.CenterVertically) {
                        PixelIcon(icon, soft)
                        Mono(value, 17, color = soft)
                    }
                }
            }
        }
    }
}

/**
 * Today's low to high as a row of small squares, in the launcher's dot style (the clock's pixels, the music
 * card's blocks): lit up to the temperature now, the square for now in the accent colour, the rest faint.
 */
@Composable
private fun TemperatureDots(w: WeatherReading, d: (Double) -> Int, soft: Color) {
    val low = d(w.low)
    val high = d(w.high)
    val span = (high - low).coerceAtLeast(1)
    val count = 18
    val now = ((d(w.temperature) - low).toFloat() / span).coerceIn(0f, 1f)
    val at = kotlin.math.round(now * (count - 1)).toInt()
    val accent = Ink.Accent
    val faint = Ink.Paper.copy(alpha = .22f)
    val lift = LocalTextLift.current != null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.px)) {
        Mono("$low°", 17, color = soft)
        Canvas(Modifier.width((count * 9 - 3).px).height(6.px).semantics { contentDescription = "Now ${d(w.temperature)}°, today $low° to $high°" }) {
            val cell = size.height
            val pitch = (size.width - cell) / (count - 1)
            for (i in 0 until count) {
                val x = i * pitch
                if (lift) drawRect(Color.Black.copy(alpha = .35f), Offset(x, cell * .3f), Size(cell, cell))
                drawRect(
                    when { i == at -> accent; i < at -> soft; else -> faint },
                    Offset(x, 0f), Size(cell, cell),
                )
            }
        }
        Mono("$high°", 17, color = soft)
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
    val Close = listOf(
        ".........",
        ".##...##.",
        "..##.##..",
        "...###...",
        "....#....",
        "...###...",
        "..##.##..",
        ".##...##.",
        ".........",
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
