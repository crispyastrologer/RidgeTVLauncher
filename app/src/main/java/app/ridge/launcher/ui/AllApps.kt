package app.ridge.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import app.ridge.launcher.data.LaunchableApp

private const val COLUMNS = 7

/**
 * Every installed app, for the ones that aren't on the dock. Opened by pressing Right on the dock's last
 * app; OK opens an app, holding OK opens its App info (Force stop, Uninstall), Back returns to the dock.
 */
@Composable
fun AllAppsScreen(apps: List<LaunchableApp>, onLaunch: (String) -> Unit, onAppInfo: (String) -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    BackHandler { onClose() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }

    Box(Modifier.fillMaxSize().background(Color(0xF00A0A0B))) {
        Column(Modifier.fillMaxSize().padding(start = 120.px, end = 120.px, top = 90.px)) {
            Sans("All apps", 52)
            Spacer(Modifier.height(12.px))
            Mono("${apps.size} apps · OK to open · Hold OK for app info · Back to home", 17, color = Ink.Muted, tracking = 1.5)
            Spacer(Modifier.height(36.px))
            LazyVerticalGrid(
                columns = GridCells.Fixed(COLUMNS),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 16.px, bottom = 120.px),
                verticalArrangement = Arrangement.spacedBy(36.px),
                horizontalArrangement = Arrangement.spacedBy(24.px),
            ) {
                itemsIndexed(apps, key = { _, app -> app.packageName }) { i, app ->
                    AppCell(
                        app,
                        if (i == 0) Modifier.focusRequester(first) else Modifier,
                        onClick = { onLaunch(app.packageName) },
                        onHold = { onAppInfo(app.packageName) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppCell(app: LaunchableApp, modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, tween(160), label = "appScale")
    Column(
        modifier
            .fillMaxWidth()
            .onLongOk(onHold)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.px),
    ) {
        Box(
            Modifier
                .padding(top = 12.px)
                .size(112.px)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(if (focused) 6.px else 1.px, if (focused) Ink.Accent.copy(alpha = .9f) else Ink.Line, CircleShape)
                .padding(if (focused) 6.px else 1.px)
                .clip(CircleShape)
                .background(iconBackground(focused)),
        ) {
            AppIcon(app, Modifier.fillMaxSize(), onLight = focused)
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 4.px), contentAlignment = Alignment.Center) {
            Sans(app.label, 20, color = if (focused) Ink.Paper else Ink.Grey, weight = FontWeight.Medium)
        }
    }
}
