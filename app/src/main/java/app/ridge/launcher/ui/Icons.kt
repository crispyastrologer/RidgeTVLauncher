package app.ridge.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import app.ridge.launcher.data.LaunchableApp
import kotlin.math.min
import kotlin.math.sqrt

/** "original", "glyph", "dot", "tint" (Colour) or "disc" (On colour); Settings, Style. */
val LocalIconStyle = staticCompositionLocalOf { "original" }

/**
 * An app's icon in the household's chosen style, filling its (already round) container.
 * [onLight] is true when the container behind is off-white (focused), so the logo turns dark.
 */
@Composable
fun AppIcon(app: LaunchableApp, modifier: Modifier = Modifier, onLight: Boolean = false) {
    val ink = if (onLight) Ink.Bg else Ink.Paper
    when (LocalIconStyle.current) {
        "glyph" -> Glyph(app, ink, modifier)
        // The logo in the app's own colour, lifted so dark brands still read on the dark disc.
        "tint" -> Glyph(app, if (onLight) brandOnLight(app) else brandOnDark(app), modifier)
        // A white logo on a soft disc of the app's colour; the focus ring shows focus, so it stays coloured.
        "disc" -> app.tile?.let { Image(it, app.label, modifier, contentScale = ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.High) }
            ?: Box(modifier.background(brandDisc(app))) { Glyph(app, Color.White, Modifier.fillMaxSize()) }
        "dot" -> DotIcon(app.dots, ink, modifier)
        else -> Image(app.round, app.label, modifier, contentScale = ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
    }
}

@Composable
private fun Glyph(app: LaunchableApp, color: Color, modifier: Modifier) {
    Box(modifier) {
        Image(
            app.glyph, app.label, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            colorFilter = ColorFilter.tint(color),
        )
    }
}

/**
 * The brand colour with its saturation and brightness held in a band, so every app's colour looks as
 * bright as the next: Disney's dark teal and ITVX's lime both come out clear, at the same weight.
 */
private fun brandHsv(app: LaunchableApp, sat: ClosedFloatingPointRange<Float>, value: ClosedFloatingPointRange<Float>): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(app.brand, hsv)
    if (hsv[1] < 0.2f) return Color.hsv(0f, 0f, value.endInclusive) // black and white logos stay neutral
    return Color.hsv(hsv[0], hsv[1].coerceIn(sat), hsv[2].coerceIn(value))
}

private fun brandOnDark(app: LaunchableApp) = brandHsv(app, 0.5f..0.85f, 0.95f..1f)

private fun brandOnLight(app: LaunchableApp) = brandHsv(app, 0.6f..1f, 0.45f..0.7f)

private fun brandDisc(app: LaunchableApp) = brandHsv(app, 0.6f..0.9f, 0.62f..0.78f).copy(alpha = 0.92f)

/** The logo as dots: each cell's dot grows with how much of the logo covers it (Nothing's dot-matrix look). */
@Composable
private fun DotIcon(dots: FloatArray, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val n = LaunchableApp.DOTS
        val cell = min(size.width, size.height) / n
        val maxR = cell * 0.46f
        for (y in 0 until n) for (x in 0 until n) {
            val v = dots[y * n + x]
            if (v < 0.22f) continue
            drawCircle(
                color = color,
                radius = maxR * sqrt(v.coerceAtMost(1f)).coerceAtLeast(0.45f),
                center = Offset((x + 0.5f) * cell, (y + 0.5f) * cell),
            )
        }
    }
}

/** Glyph, Dot and Colour icons sit on dark glass (On colour paints its own disc); Original keeps the app's own colours. */
@Composable
fun iconBackground(focused: Boolean): Color = when {
    LocalIconStyle.current == "original" -> if (focused) Ink.Paper else Ink.Glass
    focused -> Ink.Paper
    else -> Ink.IconGlass
}
