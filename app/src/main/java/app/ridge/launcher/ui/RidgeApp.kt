package app.ridge.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ridge.launcher.LauncherViewModel
import app.ridge.launcher.data.Condition
import app.ridge.launcher.data.Trakt
import kotlin.math.min

/**
 * Root of the launcher. [homePresses] goes up each time the Home button is pressed while we're in front,
 * which closes whatever is open and returns to the dock. [previewSky] forces a weather effect (debug builds).
 */
@Composable
fun RidgeApp(vm: LauncherViewModel, homePresses: Int, previewSky: Condition?, debugStyle: Map<String, String> = emptyMap()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val weather by vm.weather.collectAsStateWithLifecycle()
    val history by vm.historyItems.collectAsStateWithLifecycle()
    val mediaAccess by vm.mediaAccess.collectAsStateWithLifecycle()
    val homeButton by vm.homeButton.collectAsStateWithLifecycle()
    val upNext by vm.upNext.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val track by vm.nowPlaying.track.collectAsStateWithLifecycle()
    val musicClosed by vm.nowPlaying.musicClosed.collectAsStateWithLifecycle()
    val artFallback by vm.artFallback.collectAsStateWithLifecycle()
    val screensaver by vm.screensaver.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    var showSettings by remember { mutableStateOf(false) }
    var showAllApps by remember { mutableStateOf(false) }
    var showLibrary by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<TextRequest?>(null) }
    var settingsWasOpen by remember { mutableStateOf(false) }
    val gear = remember { FocusRequester() }

    // A launcher has nowhere to go back to: Back on the home screen does nothing.
    BackHandler { }

    LaunchedEffect(homePresses) {
        showSettings = false
        showAllApps = false
        showLibrary = false
        request = null
    }
    LaunchedEffect(showSettings) {
        if (showSettings) settingsWasOpen = true
        else if (settingsWasOpen) { withFrameNanos { }; runCatching { gear.requestFocus() } }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.Bg)) {
        val unit = min(maxWidth.value / 1920f, maxHeight.value / 1080f)
        CompositionLocalProvider(LocalUnit provides unit) {
            val saved = settings ?: return@CompositionLocalProvider
            // Debug builds can force a style for screenshots (see HomeActivity); otherwise the saved settings.
            val s = saved.copy(
                clockFont = debugStyle["font"] ?: saved.clockFont,
                iconStyle = debugStyle["icons"] ?: saved.iconStyle,
                accent = debugStyle["accent"]?.toLongOrNull(16) ?: saved.accent,
            )
            // On a solid wallpaper the home screen follows it: black ink on light colours, and on the Accent
            // solid the focus ring and dots turn near-black so they don't vanish into the background.
            // Settings and All apps keep the usual dark look.
            val solid = Solids.byId(s.wallpaper)
            val solidColor = solid?.let { Solids.colorOf(it, Color(s.accent)) }
            val homeOnly = !showSettings && !showAllApps && !showLibrary && request == null && s.firstRunDone
            val lightHome = homeOnly && solidColor != null && Solids.isLight(solidColor)
            val accentHome = homeOnly && solid?.color == null && solid != null
            SideEffect {
                Ink.lightState.value = lightHome
                Ink.accentState.value = if (accentHome) Color(0xFF111111) else Color(s.accent)
            }
            val dock = LauncherViewModel.dockApps(s, apps)
            val now = rememberNow()
            val photo = rememberCurrentPhoto(s, weather, previewSky, now)
            val notificationPage: (() -> Unit)? = if (vm.notificationAccessPage != null) vm::openNotificationAccess else null
            val homeSwitch: ((Boolean) -> Unit)? = if (vm.canSwitchHome) vm::setHomeButton else null
            val screensaverSwitch = if (vm.canSwitchHome) ScreensaverSwitch(screensaver, vm::setScreensaver) else null
            CompositionLocalProvider(
                LocalIconStyle provides s.iconStyle, LocalNotificationAccess provides notificationPage, LocalHomeSwitch provides homeSwitch,
                LocalScreensaver provides screensaverSwitch, LocalUpdate provides update,
            ) {
            HomeScreen(
                settings = s,
                dock = dock,
                apps = apps,
                weather = weather,
                history = history,
                mediaAccess = mediaAccess,
                previewSky = previewSky,
                photo = photo,
                animate = !showSettings && !showAllApps && !showLibrary,
                // Changes when the walkthrough finishes too, so Home then starts on the dock.
                resetKey = homePresses * 2 + if (s.firstRunDone) 1 else 0,
                gearRequester = gear,
                onLaunch = vm::launch,
                onResume = vm::resume,
                upNext = upNext,
                suggestions = suggestions,
                onOpenSuggestion = vm::openSuggestion,
                track = track,
                onPrevious = vm.nowPlaying::previous,
                onPlayPause = vm.nowPlaying::playPause,
                onNext = vm.nowPlaying::next,
                onCloseMusic = vm.nowPlaying::close,
                musicClosed = musicClosed,
                artFallback = artFallback,
                onOpenUpNext = vm::openUpNext,
                onSwitchProfile = { id -> vm.update { it.copy(activeProfileId = id) } },
                onOpenSettings = { showSettings = true },
                allAppsOpen = showAllApps,
                onOpenAllApps = { showAllApps = true },
                onOpenLibrary = if (Trakt.available) ({ showLibrary = true }) else null,
                libraryOpen = showLibrary,
                onRemoveCard = vm::removeCard,
                onAppInfo = vm::openAppInfo,
            )
            if (showAllApps) {
                AllAppsScreen(
                    apps = apps,
                    onLaunch = { pkg -> showAllApps = false; vm.launch(pkg) },
                    onAppInfo = vm::openAppInfo,
                    onClose = { showAllApps = false },
                )
            }
            if (showLibrary) {
                LibraryScreen(
                    settings = s,
                    apps = apps,
                    onLaunch = { pkg -> showLibrary = false; vm.launch(pkg) },
                    onClose = { showLibrary = false },
                )
            }
            if (showSettings) {
                SettingsScreen(
                    settings = s,
                    apps = apps,
                    dock = dock,
                    onUpdate = { transform ->
                        // The first dock edit saves the derived default, so edits apply to what's on screen.
                        vm.update { cur -> transform(if (cur.dock == null) cur.copy(dock = dock.map { it.packageName }) else cur) }
                    },
                    onAsk = { label, initial, onDone -> request = TextRequest(label, initial, onDone) },
                    onSearchPlaces = vm::searchPlaces,
                    onChoosePlace = vm::choosePlace,
                    photo = photo,
                    mediaAccess = mediaAccess,
                    onCheckMediaAccess = vm::refreshMediaAccess,
                    onClearHistory = vm::clearHistory,
                    onOpenTvSettings = vm::openTvSettings,
                    homeButton = homeButton,
                    onOpenAccessibility = vm::openAccessibilitySettings,
                    onClose = { showSettings = false },
                )
            }
            if (!s.firstRunDone) {
                FirstRunScreen(
                    settings = s,
                    apps = apps,
                    dock = dock,
                    onUpdate = { transform ->
                        vm.update { cur -> transform(if (cur.dock == null) cur.copy(dock = dock.map { it.packageName }) else cur) }
                    },
                    onAsk = { label, initial, onDone -> request = TextRequest(label, initial, onDone) },
                    onSearchPlaces = vm::searchPlaces,
                    onChoosePlace = vm::choosePlace,
                    mediaAccess = mediaAccess,
                    onCheck = vm::refreshMediaAccess,
                    homeButton = homeButton,
                    onOpenAccessibility = vm::openAccessibilitySettings,
                    onFinish = { vm.update { it.copy(firstRunDone = true) } },
                )
            }
            request?.let { TextEntryDialog(it, onDismiss = { request = null }) }
            }
        }
    }
}
