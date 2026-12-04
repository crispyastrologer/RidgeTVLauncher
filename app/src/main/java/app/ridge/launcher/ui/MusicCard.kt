package app.ridge.launcher.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.ridge.launcher.media.Track
import kotlinx.coroutines.delay
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.mutableStateOf

/**
 * The live music card under the clock (adapted from alexandre-farah's Ridge 1.2.0): what Spotify or another
 * music app is playing or has paused, with its cover, the song, a progress bar in small blocks and previous /
 * play-pause / next. Up from the dock reaches play-pause; Left and Right move between the three buttons.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun MusicCard(
    track: Track,
    playRequester: FocusRequester,
    up: FocusRequester,
    down: FocusRequester,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val shape = RoundedCornerShape(28.px)
    // The close button shows only while the card has focus; it keeps its place so nothing moves.
    var active by remember { mutableStateOf(false) }
    val closeAlpha by androidx.compose.animation.core.animateFloatAsState(if (active) 1f else 0f, label = "close")
    Row(
        Modifier
            .onFocusChanged { active = it.hasFocus }
            // Back while the card has focus closes it.
            .onPreviewKeyEvent { e ->
                if (e.key != androidx.compose.ui.input.key.Key.Back) false
                else { if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) onClose(); true }
            }
            .width(920.px)
            .clip(shape)
            // A little lighter than Ridge's usual glass, so the wallpaper shows through; the text still reads.
            .background(if (Ink.lightState.value) Ink.Glass else Color(0x8C1C1C1E))
            .border(1.px, Ink.LineSoft, shape)
            .padding(18.px),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(22.px),
    ) {
        Box(Modifier.size(96.px).clip(RoundedCornerShape(16.px)).background(Ink.LineSoft)) {
            track.art?.let { art ->
                Image(remember(art) { art.asImageBitmap() }, null, Modifier.size(96.px), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.px)) {
            Mono(track.title, 22, tracking = 1, bold = true, ellipsis = true)
            Mono(listOf(track.artist, track.app).filter { it.isNotBlank() }.joinToString(" · "), 15, color = Ink.Grey, ellipsis = true)
            if (track.durationMs > 0) Progress(track)
        }
        val side = Modifier.focusProperties { this.up = up; this.down = down }
        MediaButton(PixelIcons.Previous, side.focusProperties { left = FocusRequester.Cancel }, onPrevious)
        MediaButton(if (track.playing) PixelIcons.Pause else PixelIcons.Play, side.focusRequester(playRequester), onPlayPause)
        MediaButton(PixelIcons.Next, side, onNext)
        // Close: smaller and set apart, so it isn't taken for a playback control.
        Spacer(Modifier.width(2.px))
        MediaButton(PixelIcons.Close, side.focusProperties { right = FocusRequester.Cancel }.alpha(closeAlpha), onClose, size = 48)
    }
}

/** A row of small blocks; it moves on its own between the app's updates. */
@Composable
private fun Progress(track: Track) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(track) {
        do { now = SystemClock.elapsedRealtime(); delay(1000) } while (track.playing)
    }
    val position = track.positionMs + if (track.playing) (now - track.at).coerceAtLeast(0) else 0
    val done = (position.toFloat() / track.durationMs).coerceIn(0f, 1f)
    val played = Ink.Paper
    val left = Ink.Line
    Canvas(Modifier.fillMaxWidth().height(6.px)) {
        val count = 80
        val pitch = size.width / count
        for (i in 0 until count) drawRect(if (i < done * count) played else left, Offset(i * pitch, 0f), Size(pitch * .75f, size.height))
    }
}

/** A round button: a fine edge at rest, filled off-white with a dark icon when focused (like Ridge's pills). */
@Composable
private fun MediaButton(icon: List<String>, modifier: Modifier, onClick: () -> Unit, size: Int = 64) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Box(
        modifier
            .size(size.px)
            .border(if (focused) 4.px else 1.px, if (focused) Ink.Accent else Ink.Line, CircleShape)
            .clip(CircleShape)
            .background(if (focused) Ink.Paper else Color.Transparent)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(icon, if (focused) Ink.Bg else Ink.Paper)
    }
}
