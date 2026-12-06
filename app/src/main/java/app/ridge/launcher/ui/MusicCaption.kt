package app.ridge.launcher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import app.ridge.launcher.data.HistoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

/**
 * "Continue · Disappears · John Maus" under the clock: the last song played, for a few hours after it stops
 * (YouTube Music on Google TV stops when you leave it, so there's never anything live to show).
 * [style] is "plain" (an accent dot), "artwork" (the cover in a circle) or "dots" (the cover as a dot matrix).
 * OK opens the app to carry on.
 */
@Composable
fun MusicCaption(item: HistoryItem, style: String, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // Keyed on the time too: anonymous music rewrites the same cover file as songs change.
    val art by produceState<Bitmap?>(null, item.artPath, item.updatedAt) {
        value = item.artPath?.let { path -> withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() } }
    }
    val shape = RoundedCornerShape(percent = 50)
    val showArt = style != "plain" && art != null
    Row(
        modifier
            .clip(shape)
            .background(Ink.PillGroup)
            .border(if (focused) 4.px else 1.px, if (focused) Ink.Accent else Ink.LineSoft, shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(start = if (showArt) 10.px else 28.px, end = 28.px, top = 10.px, bottom = 10.px),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.px),
    ) {
        val a = art
        when {
            style == "artwork" && a != null -> {
                val image = remember(a) { a.asImageBitmap() }
                Image(image, null, Modifier.size(44.px).clip(CircleShape).alpha(0.85f), contentScale = ContentScale.Crop)
            }
            style == "dots" && a != null -> DotArt(a, Modifier.size(44.px).alpha(0.9f))
            else -> Box(Modifier.size(12.px).clip(CircleShape).background(Ink.Accent))
        }
        val text = listOfNotNull("Continue", item.title, item.subtitle?.takeIf { it.isNotBlank() }).joinToString(" · ")
        Mono(text, 18, Modifier.widthIn(max = 1100.px), color = if (focused) Ink.Paper else Ink.Grey, tracking = 2.5, ellipsis = true)
    }
}

/** The cover as a 9 x 9 dot matrix inside a circle, each dot the colour of its patch of the cover. */
@Composable
private fun DotArt(art: Bitmap, modifier: Modifier) {
    val n = 9
    val colours = remember(art) {
        // Centre square of the cover, averaged down to n x n.
        val side = minOf(art.width, art.height)
        val square = Bitmap.createBitmap(art, (art.width - side) / 2, (art.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, n, n, true)
        IntArray(n * n) { small.getPixel(it % n, it / n) }
    }
    Canvas(modifier) {
        val cell = size.minDimension / n
        val mid = (n - 1) / 2f
        for (y in 0 until n) for (x in 0 until n) {
            if (hypot(x - mid, y - mid) > n / 2f + 0.1f) continue
            drawCircle(Color(colours[y * n + x]), radius = cell * 0.42f, center = Offset((x + 0.5f) * cell, (y + 0.5f) * cell))
        }
    }
}

/**
 * Long press on OK (the remote's centre button or Enter): [action] runs once when Android flags the press
 * as long, and the release that follows doesn't also click.
 */
fun Modifier.onLongOk(action: () -> Unit): Modifier = composed {
    var fired by remember { mutableStateOf(false) }
    onPreviewKeyEvent { e ->
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        if (!ok) return@onPreviewKeyEvent false
        when (e.type) {
            KeyEventType.KeyDown -> {
                // A hold that opened something taking focus never sees its release here: a fresh press starts over.
                if (e.nativeKeyEvent.repeatCount == 0) fired = false
                if (!fired && e.nativeKeyEvent.isLongPress) { fired = true; action() }
                fired || e.nativeKeyEvent.repeatCount > 0
            }
            KeyEventType.KeyUp -> if (fired) { fired = false; true } else false
            else -> false
        }
    }
}
