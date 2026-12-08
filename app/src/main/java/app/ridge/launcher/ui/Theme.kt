@file:OptIn(ExperimentalTextApi::class)

package app.ridge.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ridge.launcher.R

/** Design tokens from docs/DESIGN.md. */
object Ink {
    /**
     * True on a light wallpaper (Silver, White, a light accent): the home screen switches to black ink,
     * as Nothing OS's light theme does. Settings and All apps stay dark (RidgeApp turns this off for them).
     */
    val lightState = mutableStateOf(false)
    private val light: Boolean get() = lightState.value

    val Bg: Color get() = if (light) Color(0xFFF4F4F2) else Color(0xFF0A0A0A)
    val Paper: Color get() = if (light) Color(0xFF111111) else Color(0xFFF2F2F0)
    val Grey: Color get() = if (light) Color(0xFF4A4A47) else Color(0xFFB9B7B1)
    val Muted: Color get() = if (light) Color(0xFF6E6E6A) else Color(0xFF8A8A87)
    /** The household's accent (Settings, Style). Reading it in composition or drawing follows changes live. */
    val accentState = mutableStateOf(Color(0xFFFF3B1F))
    val Accent: Color get() = accentState.value
    val Glass: Color get() = if (light) Color(0x99FFFFFF) else Color(0xB8141415)        // rgba(20,20,21,.72)
    /** Behind Glyph, Dot and Colour icons. */
    val IconGlass: Color get() = if (light) Color(0xB3FFFFFF) else Color(0xE6151516)
    val Line: Color get() = if (light) Color(0x38000000) else Color(0x38FFFFFF)         // rgba(255,255,255,.22)
    val LineSoft: Color get() = if (light) Color(0x1F000000) else Color(0x1FFFFFFF)     // rgba(255,255,255,.12)
    val PillGroup: Color get() = if (light) Color(0x8CFFFFFF) else Color(0x8C0A0A0A)    // rgba(10,10,10,.55)
    val PillLine: Color get() = if (light) Color(0x2E000000) else Color(0x2EFFFFFF)     // rgba(255,255,255,.18)
    val Dots: Color get() = if (light) Color(0x14000000) else Color(0x12FFFFFF)
}

val Doto = FontFamily(
    Font(R.font.doto, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(900))),
)
val SpaceMono = FontFamily(
    Font(R.font.space_mono_regular, FontWeight.Normal),
    Font(R.font.space_mono_bold, FontWeight.Bold),
)
val Inter = FontFamily(
    Font(R.font.inter, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.inter, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.inter, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.inter, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.inter, FontWeight.ExtraLight, variationSettings = FontVariation.Settings(FontVariation.weight(200))),
)

// The clock's other faces, all variable fonts from Google Fonts (SIL Open Font License).
val BigShoulders = FontFamily(
    Font(R.font.big_shoulders, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)
val Jost = FontFamily(
    Font(R.font.jost, FontWeight.ExtraLight, variationSettings = FontVariation.Settings(FontVariation.weight(200))),
)
val Orbitron = FontFamily(
    Font(R.font.orbitron, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
)

/**
 * Clock typefaces (Settings, Style). [scale] sizes each so its digits are about as tall as Doto's
 * (the photo cut-outs are placed for that height); [dy] nudges it down, in design px at size 360.
 */
class ClockFace(
    val id: String,
    val label: String,
    val family: FontFamily,
    val weight: FontWeight,
    val scale: Float,
    val spacing: Float,
    val dy: Float,
    /** Size of the sample in Settings, for faces too wide for its tile. */
    val tile: Float = 1f,
)

val CLOCK_FACES = listOf(
    ClockFace("dot", "Dot matrix", Doto, FontWeight.Black, 1f, -5f, 0f),
    // The ids are the ones saved in settings (they were Inter Bold, Inter Thin and Space Mono), so a saved
    // choice carries over. Scale and dy were measured on the TV: digits about as tall as Doto's (Big Shoulders a touch
    // taller, it is narrow), tops level with Doto's.
    ClockFace("sans", "Tall", BigShoulders, FontWeight.Bold, 1f, 0f, 27f),
    ClockFace("thin", "Thin", Jost, FontWeight.ExtraLight, 1f, 0f, -38f),
    ClockFace("mono", "Wide", Orbitron, FontWeight.Medium, 1f, 0f, -12f, tile = .8f),
)

fun clockFace(id: String): ClockFace = CLOCK_FACES.firstOrNull { it.id == id } ?: CLOCK_FACES.first()

/**
 * The design is drawn on a 1920 x 1080 grid. [LocalUnit] is how many dp one design pixel is on this screen,
 * so `112.px` is the mockup's 112 px whatever the TV's resolution.
 */
val LocalUnit = staticCompositionLocalOf { 0.5f }

val Number.px: Dp
    @Composable @ReadOnlyComposable get() = (toFloat() * LocalUnit.current).dp

/** Text size in design pixels; ignores the system font scale so the layout stays exact. */
val Number.tx: TextUnit
    @Composable @ReadOnlyComposable get() = (toFloat() * LocalUnit.current / LocalDensity.current.fontScale).sp

/**
 * Small text over a photo: a soft dark shadow so light ink still reads on bright sky or snow. The home
 * header turns it on for its lines; it's never used with dark ink (light wallpapers).
 */
val LocalTextLift = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.ui.graphics.Shadow?> { null }

/** The lift for small home-screen text: tight and fairly dark, so it reads as contrast, not as a halo. */
val TextLift = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 1.5f), blurRadius = 10f)

@Composable
fun Mono(
    text: String,
    size: Number,
    modifier: Modifier = Modifier,
    color: Color = Ink.Paper,
    tracking: Number = 2,
    bold: Boolean = false,
    ellipsis: Boolean = false,
) {
    BasicText(
        text = text.uppercase(),
        modifier = modifier,
        maxLines = 1,
        overflow = if (ellipsis) TextOverflow.Ellipsis else TextOverflow.Clip,
        style = TextStyle(
            fontFamily = SpaceMono,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = size.tx,
            letterSpacing = tracking.tx,
            color = color,
            shadow = LocalTextLift.current,
        ),
    )
}

@Composable
fun Sans(
    text: String,
    size: Number,
    modifier: Modifier = Modifier,
    color: Color = Ink.Paper,
    weight: FontWeight = FontWeight.SemiBold,
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = Inter, fontWeight = weight, fontSize = size.tx, color = color),
    )
}

/** The faint dot grid over everything: 1.2 px dots every 22 px at 7% white. */
@Composable
fun DotGrid(modifier: Modifier = Modifier) {
    val unit = LocalUnit.current
    val density = LocalDensity.current
    Canvas(modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val step = with(density) { (22 * unit).dp.toPx() }
        val dot = with(density) { (2.4f * unit).dp.toPx() }
        val points = ArrayList<Offset>()
        var y = step / 2
        while (y < size.height) {
            var x = step / 2
            while (x < size.width) { points.add(Offset(x, y)); x += step }
            y += step
        }
        drawPoints(points, PointMode.Points, Ink.Dots, strokeWidth = dot, cap = StrokeCap.Round)
    }
}

/**
 * A pill control used across Settings. Red ring = focus; off-white fill = chosen.
 */
@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    on: Boolean = false,
    warn: Boolean = false,
    height: Number = 56,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(percent = 50)
    val fill = when { warn -> Ink.Accent; on -> Ink.Paper; else -> Color.Transparent }
    val fg = if (warn || on) Ink.Bg else Ink.Paper
    Box(
        modifier
            .height(height.px)
            .clip(shape)
            .background(fill)
            .border(
                width = if (focused) 4.px else 1.px,
                color = when { focused -> Ink.Accent; warn || on -> Color.Transparent; else -> Ink.Line },
                shape = shape,
            )
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 26.px),
        contentAlignment = Alignment.Center,
    ) {
        Mono(text, 18, color = fg)
    }
}

/** Debug builds: logs which element took focus (adb logcat -s RidgeFocus). */
fun focusLog(what: String) {
    if (app.ridge.launcher.BuildConfig.DEBUG) android.util.Log.d("RidgeFocus", what)
}
