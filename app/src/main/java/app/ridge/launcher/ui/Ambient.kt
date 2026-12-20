package app.ridge.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.ridge.launcher.data.LauncherSettings
import app.ridge.launcher.data.Photos
import app.ridge.launcher.data.WeatherReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Ridge's screensaver: the home screen's wallpaper with its clock, date and weather, and nothing to press.
 * A scene keeps its gentle movement (unless Scene movement is off). The clock and the top line drift a few pixels every minute, so nothing sits
 * in exactly the same place for hours on a screen that can keep an image.
 */
@Composable
fun AmbientScreen(settings: LauncherSettings, weather: WeatherReading?) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val unit = min(maxWidth.value / 1920f, maxHeight.value / 1080f)
        CompositionLocalProvider(LocalUnit provides unit) {
            val context = LocalContext.current
            val now = rememberNow()
            val photo = rememberCurrentPhoto(settings, weather, null, now)
            val solid = Solids.byId(settings.wallpaper)
            val scene = if (photo == null && solid == null) Scenes.byId(settings.wallpaper) else null
            val slot = daySlot(settings, weather, null, now)
            val stillOnly = rememberAnimationsOff()
            var sceneTime by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(scene != null, stillOnly, settings.sceneMotion) {
                if (scene == null || stillOnly || !settings.sceneMotion) return@LaunchedEffect
                val start = withFrameNanos { it }
                while (true) {
                    withFrameNanos { sceneTime = (it - start) / 1e9f }
                    delay(40)
                }
            }
            // A slow loop of small steps, one a minute: up to 16 px across and 10 px up or down.
            val minute = now.hour * 60 + now.minute
            val drift = Modifier.offset((16 * sin(minute * .21)).px, (10 * cos(minute * .13)).px)
            val clock: @Composable (Int, Int) -> Unit = { top, size ->
                Box(drift) {
                    BigClock(formatTime(now, settings.clock24), shadow = true, top = top, size = size, font = settings.clockFont, opacity = settings.clockOpacity, scale = settings.clockSize)
                }
            }
            val behind = settings.clockBehind
            when {
                photo != null -> {
                    val look by produceState<PhotoLook?>(null, photo.asset, behind) {
                        value = withContext(Dispatchers.IO) {
                            Photos.load(context, photo.asset, 1920)?.let { img ->
                                if (!behind) PhotoLook(img, null, 130, 360)
                                else Photos.placement(context, photo).let { p -> PhotoLook(img, Photos.loadMask(context, photo), p.clockTop, p.clockSize) }
                            }
                        }
                    }
                    PhotoWallpaper(look = look, modifier = Modifier.fillMaxSize(), clock = clock)
                }
                scene != null -> {
                    val look by produceState<PhotoLook?>(null, scene.id, slot, behind) {
                        value = withContext(Dispatchers.IO) { Scenes.look(context, scene, slot, behind) }
                    }
                    PhotoWallpaper(look = look, modifier = Modifier.fillMaxSize(), time = { sceneTime }, play = !stillOnly && settings.sceneMotion, clock = clock)
                }
                else -> {
                    // Black ink on light colours, as on the home screen.
                    val color = solid?.let { Solids.colorOf(it, Color(settings.accent)) } ?: Color.Black
                    SideEffect {
                        Ink.lightState.value = Solids.isLight(color)
                        Ink.accentState.value = if (solid != null && solid.color == null) Color(0xFF111111) else Color(settings.accent)
                    }
                    SolidWallpaper(color, Modifier.fillMaxSize()) { clock(130, 360) }
                }
            }
            if (solid == null) SideEffect { Ink.lightState.value = false; Ink.accentState.value = Color(settings.accent) }
            Box(Modifier.fillMaxSize().padding(top = 72.px)) {
                CompositionLocalProvider(LocalTextLift provides if (Ink.lightState.value) null else TextLift) {
                    WeatherCentred(
                        date = now.format(DateTimeFormatter.ofPattern("EEE d MMM")),
                        place = settings.place?.name?.takeIf { settings.weatherActive },
                        w = weather?.takeIf { settings.weatherActive },
                        fahrenheit = settings.fahrenheit,
                        modifier = Modifier.align(Alignment.TopCenter).then(drift),
                    )
                }
            }
        }
    }
}
