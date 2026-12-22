@file:OptIn(ExperimentalComposeUiApi::class)

package app.ridge.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import app.ridge.launcher.data.LaunchableApp
import app.ridge.launcher.data.LauncherSettings
import app.ridge.launcher.data.PlaceResult
import app.ridge.launcher.data.Photo
import app.ridge.launcher.data.Photos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.ridge.launcher.data.Profile
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha

private val SECTIONS = listOf("Profiles", "Dock", "Weather", "Wallpaper", "Style", "Clock", "Keep watching", "Library", "TV settings")
private const val LIBRARY = 7
private const val TV_SETTINGS = 8

/**
 * Settings: section list on the left, the focused section on the right. Every change saves at once.
 * Back: cancels a dock move, then returns to the section list, then closes.
 */
@Composable
fun SettingsScreen(
    settings: LauncherSettings,
    apps: List<LaunchableApp>,
    dock: List<LaunchableApp>,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onAsk: (label: String, initial: String, onDone: (String) -> Unit) -> Unit,
    onSearchPlaces: suspend (String) -> List<PlaceResult>,
    onChoosePlace: (PlaceResult) -> Unit,
    photo: Photo?,
    mediaAccess: Boolean,
    onCheckMediaAccess: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenTvSettings: () -> Unit,
    homeButton: Boolean,
    onOpenAccessibility: () -> Unit,
    onClose: () -> Unit,
) {
    var section by remember { mutableIntStateOf(0) }
    var inDetail by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Int?>(null) }
    // The photo gallery opens as its own page in place of the Wallpaper section; Back comes out of it.
    var gallery by remember { mutableStateOf(false) }
    var backFromGallery by remember { mutableStateOf(false) }
    val navRequesters = remember { List(SECTIONS.size) { FocusRequester() } }
    val firstControl = remember { FocusRequester() }
    val focusNav = { runCatching { navRequesters[section].requestFocus() }; Unit }

    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { navRequesters[0].requestFocus() } }
    BackHandler {
        when {
            moving != null -> moving = null
            gallery -> { gallery = false; backFromGallery = true }
            inDetail -> focusNav()
            else -> onClose()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Ink.Bg)
            // Keep D-pad focus inside Settings; the home screen underneath stays out of reach.
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
    ) {
        DotGrid()
        Column(
            Modifier.padding(start = 96.px, top = 64.px).width(400.px),
            verticalArrangement = Arrangement.spacedBy(8.px),
        ) {
            Row(
                Modifier.height(52.px).padding(bottom = 0.px),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.px),
            ) {
                Box(Modifier.size(10.px).clip(CircleShape).background(Ink.Accent))
                Mono("Settings", 22)
            }
            Spacer(Modifier.height(28.px))
            Column(Modifier.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(8.px)) {
                SECTIONS.forEachIndexed { i, name ->
                    NavItem(
                        name = name,
                        current = i == section,
                        modifier = Modifier.focusRequester(navRequesters[i]),
                        onFocus = { if (section != i) gallery = false; section = i; moving = null },
                        onClick = { if (i == TV_SETTINGS) onOpenTvSettings() },
                    )
                }
            }
        }
        Box(Modifier.padding(start = 552.px, top = 64.px, bottom = 64.px).width(1.px).fillMaxHeight().background(Color(0x1AFFFFFF)))
        Box(
            Modifier
                .padding(start = 616.px, top = 58.px, end = 90.px, bottom = 128.px)
                .fillMaxSize()
                .onFocusChanged { inDetail = it.hasFocus }
                .focusProperties { enter = { if (inDetail) FocusRequester.Default else firstControl } }
                .focusGroup(),
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(6.px)) {
                when (section) {
                    0 -> ProfilesSection(settings, onUpdate, onAsk, focusNav, firstControl)
                    1 -> DockSection(apps, dock, moving, { moving = it }, onUpdate, firstControl)
                    2 -> WeatherSection(settings, onUpdate, onAsk, onSearchPlaces, onChoosePlace, firstControl)
                    3 -> if (gallery) PhotoGallery(settings, photo?.key, onUpdate, firstControl)
                    else WallpaperSection(settings, onUpdate, firstControl, photo, onOpenGallery = { gallery = true }, backFromGallery) { backFromGallery = false }
                    4 -> StyleSection(settings, dock, onUpdate, firstControl)
                    5 -> ClockSection(settings, onUpdate, firstControl)
                    6 -> KeepWatchingSection(mediaAccess, onCheckMediaAccess, firstControl, settings, dock, onUpdate, onClearHistory)
                    LIBRARY -> LibrarySection(settings, onUpdate, onAsk, firstControl)
                    TV_SETTINGS -> TvSettingsSection(onOpenTvSettings, firstControl, homeButton, onOpenAccessibility, onCheckMediaAccess)
                }
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 616.px, bottom = 56.px),
            horizontalArrangement = Arrangement.spacedBy(48.px),
        ) {
            val hints = when {
                moving != null -> listOf("← →" to "Move app", "OK" to "Drop")
                gallery -> listOf("OK" to "On or off", "Hold OK" to "Show now", "Back" to "Wallpaper")
                inDetail -> listOf("Arrows" to "Move", "OK" to "Select", "Back" to "Sections")
                else -> listOf("↑ ↓" to "Section", "→" to "Open", "Back" to "Close settings")
            }
            hints.forEach { (k, v) ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.px)) { Mono(k, 16); Mono(v, 16, color = Ink.Muted) }
            }
        }
    }
}

@Composable
private fun NavItem(name: String, current: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier
            .fillMaxWidth()
            .height(72.px)
            .clip(shape)
            .background(
                when { focused -> Ink.Paper; current -> Color(0x14FFFFFF); else -> Color.Transparent },
            )
            .then(if (focused) Modifier.border(4.px, Ink.Accent, shape) else Modifier)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 28.px),
        contentAlignment = Alignment.CenterStart,
    ) {
        Mono(name, 22, color = when { focused -> Ink.Bg; current -> Ink.Paper; else -> Ink.Grey })
    }
}

@Composable
private fun Heading(title: String, desc: String) {
    Sans(title, 52)
    Spacer(Modifier.height(12.px))
    Para(desc)
    Spacer(Modifier.height(40.px))
}

@Composable
private fun Para(text: String, color: Color = Ink.Muted, size: Number = 17) {
    BasicText(
        text.uppercase(),
        modifier = Modifier.width(1000.px),
        style = TextStyle(fontFamily = SpaceMono, fontSize = size.tx, letterSpacing = 1.5.tx, lineHeight = (size.toFloat() * 1.6f).tx, color = color),
    )
}

@Composable
private fun SettingRow(modifier: Modifier = Modifier, dashed: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(28.px)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 96.px)
            .clip(shape)
            .background(if (dashed) Color.Transparent else Ink.Glass)
            .border(1.px, if (dashed) Ink.Line else Ink.LineSoft, shape)
            .padding(start = if (dashed) 20.px else 32.px, end = 20.px, top = 16.px, bottom = 16.px),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.px),
        content = content,
    )
    Spacer(Modifier.height(14.px))
}

// ---------------------------------------------------------------- Profiles

@Composable
private fun ProfilesSection(
    settings: LauncherSettings,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onAsk: (String, String, (String) -> Unit) -> Unit,
    focusNav: () -> Unit,
    first: FocusRequester,
) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val count = settings.profiles.size
    Heading("Profiles", "Everyone gets their own Keep watching. Up to ${LauncherSettings.MAX_PROFILES} profiles.")
    settings.profiles.forEachIndexed { index, p ->
        SettingRow {
            Box(Modifier.size(56.px).clip(CircleShape).background(Color(0x1FFFFFFF)), contentAlignment = Alignment.Center) {
                Mono(p.name.take(1), 22, tracking = 0, bold = true)
            }
            Sans(p.name, 28, Modifier.weight(1f), weight = FontWeight.Medium)
            if (p.id == settings.activeProfileId) Mono("Active", 20, color = Ink.Grey)
            Pill("Rename", modifier = if (index == 0) Modifier.focusRequester(first) else Modifier, onClick = {
                confirm = null
                onAsk("Profile name", p.name) { name ->
                    onUpdate { s -> s.copy(profiles = s.profiles.map { if (it.id == p.id) it.copy(name = name.take(LauncherSettings.MAX_NAME)) else it }) }
                }
            })
            if (count > 1) {
                val armed = confirm == p.id
                Pill(
                    text = if (armed) "OK again to remove" else "Remove",
                    warn = armed,
                    modifier = Modifier.onFocusChanged { if (!it.isFocused && confirm == p.id) confirm = null },
                    onClick = {
                        if (!armed) confirm = p.id
                        else {
                            confirm = null
                            onUpdate { s ->
                                val rest = s.profiles.filter { it.id != p.id }
                                s.copy(profiles = rest, activeProfileId = if (s.activeProfileId == p.id) rest.first().id else s.activeProfileId)
                            }
                            focusNav()
                        }
                    },
                )
            }
        }
    }
    if (count < LauncherSettings.MAX_PROFILES) {
        SettingRow(dashed = true) {
            Pill("+ Add profile", onClick = {
                onAsk("Profile name", "") { name ->
                    onUpdate { s -> s.copy(profiles = s.profiles + Profile("p${System.currentTimeMillis()}", name.take(LauncherSettings.MAX_NAME))) }
                }
            })
        }
    }
    Spacer(Modifier.height(10.px))
    Para("With one profile, the switch on the home screen is hidden. Removing a profile deletes its history.", size = 15)
}

// ---------------------------------------------------------------- Dock

@Composable
private fun DockSection(
    apps: List<LaunchableApp>,
    dock: List<LaunchableApp>,
    moving: Int?,
    setMoving: (Int?) -> Unit,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    first: FocusRequester,
) {
    val pkgs = dock.map { it.packageName }
    val requesters = remember(pkgs.size) { List(pkgs.size) { FocusRequester() } }
    var focusedDock by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(moving) { moving?.let { withFrameNanos { }; runCatching { requesters[it].requestFocus() } } }

    fun move(from: Int, to: Int) {
        if (to !in pkgs.indices) return
        val list = pkgs.toMutableList().apply { add(to, removeAt(from)) }
        onUpdate { it.copy(dock = list) }
        setMoving(to)
    }

    Heading("Dock", "Up to ${LauncherSettings.MAX_DOCK} apps. OK on a dock app picks it up, Left and Right move it, OK drops it.")
    Row(
        Modifier.padding(start = 8.px, top = 8.px, bottom = 36.px).focusRestorer().focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(28.px),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dock.forEachIndexed { i, app ->
            DockEditCircle(
                app = app,
                lifted = moving == i,
                modifier = Modifier
                    .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                    .focusRequester(requesters[i])
                    .onPreviewKeyEvent { e ->
                        if (moving == null || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> { move(i, i - 1); true }
                            Key.DirectionRight -> { move(i, i + 1); true }
                            Key.DirectionUp, Key.DirectionDown -> true
                            else -> false
                        }
                    },
                onFocus = { focused -> focusedDock = if (focused) i else if (focusedDock == i) null else focusedDock },
                onClick = { setMoving(if (moving == null) i else null) },
            )
        }
    }
    val label = when {
        moving != null -> "Moving ${dock.getOrNull(moving)?.label ?: ""}"
        focusedDock != null -> "${dock.getOrNull(focusedDock!!)?.label ?: ""} · OK to move"
        else -> "Installed apps"
    }
    Mono(label, 16, color = Ink.Muted)
    Spacer(Modifier.height(18.px))
    Column(verticalArrangement = Arrangement.spacedBy(16.px)) {
        apps.chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.px)) {
                row.forEach { app ->
                    val index = pkgs.indexOf(app.packageName)
                    AppTile(
                        app = app,
                        status = when {
                            index >= 0 -> "In dock · ${index + 1}"
                            pkgs.size >= LauncherSettings.MAX_DOCK -> "Dock full"
                            else -> "Add"
                        },
                        inDock = index >= 0,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val next = when {
                                index >= 0 && pkgs.size > 1 -> pkgs - app.packageName
                                index < 0 && pkgs.size < LauncherSettings.MAX_DOCK -> pkgs + app.packageName
                                else -> pkgs
                            }
                            if (next != pkgs) onUpdate { it.copy(dock = next) }
                        },
                    )
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DockEditCircle(app: LaunchableApp, lifted: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocus(focused) }
    val liftPx = with(LocalDensity.current) { 14.px.toPx() }
    Box(
        modifier
            .size(88.px)
            .graphicsLayer {
                val s = if (lifted) 1.1f else 1f
                scaleX = s; scaleY = s
                translationY = if (lifted) -liftPx else 0f
            }
            .border(
                width = if (focused || lifted) 4.px else 1.px,
                color = when { lifted -> Ink.Accent; focused -> Ink.Accent; else -> Ink.Line },
                shape = CircleShape,
            )
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(if (focused || lifted) 4.px else 1.px)
            .clip(CircleShape)
            .background(if (lifted) Ink.Accent else iconBackground(false)),
    ) {
        AppIcon(app, Modifier.fillMaxSize().graphicsLayer { alpha = if (lifted) .85f else 1f })
    }
}

@Composable
private fun AppTile(app: LaunchableApp, status: String, inDock: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(24.px)
    Column(
        modifier
            .height(156.px)
            .clip(shape)
            .background(Ink.Glass)
            .border(if (focused) 4.px else 1.px, if (focused) Ink.Accent else Ink.LineSoft, shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 12.px),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.px, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(60.px)
                .then(if (inDock) Modifier.border(3.px, Ink.Paper, CircleShape).padding(3.px) else Modifier)
                .clip(CircleShape)
                .background(iconBackground(false)),
        ) {
            AppIcon(app, Modifier.fillMaxSize())
        }
        Sans(app.label, 20, weight = FontWeight.Medium)
        Mono(status, 13, color = if (inDock) Ink.Paper else Ink.Muted, tracking = 1.5)
    }
}

// ---------------------------------------------------------------- Wallpaper

@Composable
private fun WallpaperSection(
    settings: LauncherSettings,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    first: FocusRequester,
    photo: Photo?,
    onOpenGallery: () -> Unit,
    backFromGallery: Boolean,
    onBackDone: () -> Unit,
) {
    val context = LocalContext.current
    Heading("Wallpaper", "Scenes are drawn places that change with the time of day. Photos follow the time of day and the weather, or shuffle. Solids are plain colours.")
    // The scenes as they look right now.
    val slot = remember { Photos.slot(java.time.LocalDateTime.now(), null, null) }
    Row(Modifier.focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(20.px)) {
        Scenes.all.forEachIndexed { i, scene ->
            PictureThumb(
                asset = scene.asset(slot),
                label = scene.label,
                on = settings.wallpaper == scene.id,
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                onClick = { onUpdate { it.copy(wallpaper = scene.id) } },
            )
        }
        PictureThumb(
            asset = photo?.asset ?: "photos/day-clear-2.jpg",
            label = "Photos",
            on = settings.wallpaper == Photos.WALLPAPER_ID,
            onClick = { onUpdate { it.copy(wallpaper = Photos.WALLPAPER_ID) } },
        )
    }
    Spacer(Modifier.height(28.px))
    Mono("Solid colours", 16, color = Ink.Muted)
    Spacer(Modifier.height(16.px))
    Row(Modifier.padding(6.px).focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(20.px)) {
        Solids.all.forEach { solid ->
            SolidThumb(
                color = Solids.colorOf(solid, Color(settings.accent)),
                label = solid.label,
                on = Solids.byId(settings.wallpaper) == solid,
                onClick = { onUpdate { it.copy(wallpaper = solid.id) } },
            )
        }
    }
    Spacer(Modifier.height(32.px))
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Weather effects", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Mono(if (settings.weatherActive) "Follows ${settings.place?.name}" else "Needs weather on", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("On", on = settings.weatherEffects, onClick = { onUpdate { it.copy(weatherEffects = true) } })
        Pill("Off", on = !settings.weatherEffects, onClick = { onUpdate { it.copy(weatherEffects = false) } })
    }
    Para("Rain, snow, mist and lightning follow the weather where you live, falling over the scene or photo.", size = 15)
    if (Scenes.all.any { it.id == settings.wallpaper }) {
        Spacer(Modifier.height(32.px))
        SettingRow(Modifier.focusRestorer().focusGroup()) {
            Sans("Scene movement", 28, Modifier.weight(1f), weight = FontWeight.Medium)
            Pill("On", on = settings.sceneMotion, onClick = { onUpdate { it.copy(sceneMotion = true) } })
            Pill("Off", on = !settings.sceneMotion, onClick = { onUpdate { it.copy(sceneMotion = false) } })
        }
        Para("Stars twinkle, light shimmers on the water, lamps glow and now and then birds fly by. Off keeps the scene still and the TV's processor idle.", size = 15)
    }
    Spacer(Modifier.height(32.px))
    val screensaver = LocalScreensaver.current
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Screensaver", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        if (screensaver != null) {
            Pill("Ridge", on = screensaver.on, onClick = { screensaver.set(true) })
            Pill("TV's own", on = !screensaver.on, onClick = { screensaver.set(false) })
        } else Mono("Needs Ridge Setup", 20, color = Ink.Grey)
    }
    Para(
        if (screensaver != null) "Ridge shows this wallpaper with the clock, date and weather when the TV has been idle, instead of the TV's own screensaver. The TV's settings choose when it starts."
        else "Ridge can be the TV's screensaver, showing this wallpaper with the clock. Google TV hides other apps' screensavers from its menu, so run Ridge Setup once (see Ridge's page on GitHub) and this switch appears.",
        size = 15,
    )
    if (settings.wallpaper != Photos.WALLPAPER_ID) return
    Spacer(Modifier.height(32.px))
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Change", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        listOf(0 to "With the weather", 5 to "5 min", 15 to "15 min", 30 to "30 min").forEach { (value, label) ->
            Pill(label, on = settings.photoShuffle == value, onClick = { onUpdate { it.copy(photoShuffle = value) } })
        }
    }
    Para(
        if (settings.photoShuffle == 0) "A photo that suits the time of day and the weather, a new one every half hour."
        else "Any photo that's on, whatever the time and weather, a new one every ${settings.photoShuffle} minutes.",
        size = 15,
    )
    Spacer(Modifier.height(16.px))
    val all = remember { Photos.all(context) }
    val galleryButton = remember { FocusRequester() }
    var openFocused by remember { mutableStateOf(false) }
    LaunchedEffect(backFromGallery) {
        if (backFromGallery) {
            // The closing gallery took focus with it and the pane hands it to its first control a moment
            // later, so keep asking until Open holds it.
            repeat(8) {
                withFrameNanos { }; kotlinx.coroutines.delay(60)
                if (!openFocused) runCatching { galleryButton.requestFocus() }
            }
            onBackDone()
        }
    }
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Choose photos", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Mono("${all.count { it.key !in settings.hiddenPhotos }} of ${all.size} on", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("Open", modifier = Modifier.focusRequester(galleryButton).onFocusChanged { openFocused = it.hasFocus }, onClick = onOpenGallery)
    }
    if (photo != null) {
        val credit = remember(photo) { Photos.credit(context, photo) }
        Spacer(Modifier.height(8.px))
        Para(
            "Now showing: " + (credit?.let { "${it.title}, by ${it.author} (${it.licence}, ${it.where})" } ?: photo.key),
            color = Ink.Grey, size = 15,
        )
        Spacer(Modifier.height(14.px))
        val hideButton = remember { FocusRequester() }
        Row(Modifier.focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(14.px)) {
            // Don't like this one? It leaves the rotation and the next photo that fits takes its place.
            Pill("Hide this photo", modifier = Modifier.focusRequester(hideButton), onClick = {
                onUpdate { it.copy(hiddenPhotos = it.hiddenPhotos + photo.key, pinnedPhoto = it.pinnedPhoto.takeUnless { k -> k == photo.key }) }
            })
            // A chosen photo stays until this: then the rotation chooses again.
            // The button goes away, so focus moves to Hide rather than out to the sections.
            if (settings.pinnedPhoto != null) Pill("Back to rotation", onClick = {
                onUpdate { it.copy(pinnedPhoto = null) }
                runCatching { hideButton.requestFocus() }
            })
        }
    }
}

/**
 * The photo gallery, a page of its own opened from Wallpaper, Choose photos (Back returns).
 * Every bundled photo, by time of day. OK puts a photo in the rotation or takes it out (out ones are dimmed);
 * holding OK shows it now and keeps it on ("Back to rotation" lets the rotation choose again).
 * All on / All off make it quick to start from nothing and pick a few. With none on, all are used.
 */
@Composable
private fun PhotoGallery(settings: LauncherSettings, showing: String?, onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit, first: FocusRequester) {
    val context = LocalContext.current
    val all = remember { Photos.all(context) }
    val on = all.count { it.key !in settings.hiddenPhotos }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
    Heading("Choose photos", "$on of ${all.size} on. OK puts a photo in the rotation or takes it out. Hold OK to show it now. With none on, all of them are used.")
    Row(Modifier.focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(14.px)) {
        Pill("All on", modifier = Modifier.focusRequester(first), onClick = { onUpdate { it.copy(hiddenPhotos = emptySet()) } })
        Pill("All off", onClick = { onUpdate { it.copy(hiddenPhotos = all.map { p -> p.key }.toSet(), pinnedPhoto = null) } })
    }
    listOf("dawn" to "Dawn", "day" to "Day", "sunset" to "Sunset", "night" to "Night").forEach { (slot, label) ->
        val photos = all.filter { it.slot == slot }
        if (photos.isEmpty()) return@forEach
        Spacer(Modifier.height(22.px))
        Mono(label, 15, color = Ink.Grey, tracking = 1.5)
        Spacer(Modifier.height(12.px))
        photos.chunked(5).forEach { row ->
            Row(Modifier.padding(bottom = 16.px).focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(18.px)) {
                row.forEach { p ->
                    val hidden = p.key in settings.hiddenPhotos
                    GalleryThumb(
                        p, hidden, showing = p.key == showing,
                        onClick = {
                            onUpdate { s ->
                                if (hidden) s.copy(hiddenPhotos = s.hiddenPhotos - p.key)
                                else s.copy(hiddenPhotos = s.hiddenPhotos + p.key, pinnedPhoto = s.pinnedPhoto.takeUnless { it == p.key })
                            }
                        },
                        onHold = { onUpdate { s -> s.copy(pinnedPhoto = p.key, hiddenPhotos = s.hiddenPhotos - p.key) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryThumb(photo: Photo, hidden: Boolean, showing: Boolean, onClick: () -> Unit, onHold: () -> Unit) {
    val context = LocalContext.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val image by produceState<ImageBitmap?>(null, photo.asset) {
        value = withContext(Dispatchers.IO) { Photos.load(context, photo.asset, 320) }
    }
    val shape = RoundedCornerShape(12.px)
    Box(
        Modifier
            .width(220.px)
            .height(124.px)
            .clip(shape)
            .background(Color(0xFF1A1A1B))
            .onLongOk(onHold)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        image?.let { Image(it, photo.key, Modifier.fillMaxSize().alpha(if (hidden) .28f else 1f), contentScale = ContentScale.Crop) }
        if (hidden) Mono("Off", 13, Modifier.align(Alignment.Center), color = Ink.Paper, tracking = 1.5)
        if (showing) Mono(
            "Showing", 12,
            Modifier.align(Alignment.BottomStart).padding(8.px).background(Ink.Accent, RoundedCornerShape(6.px)).padding(horizontal = 8.px, vertical = 3.px),
            color = Color(0xFF0B0B0C), tracking = 1.5,
        )
        Box(Modifier.fillMaxSize().border(if (focused) 4.px else 1.px, if (focused) Ink.Accent else Ink.LineSoft, shape))
    }
}

@Composable
private fun SolidThumb(color: Color, label: String, on: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.px)
    val ink = if (Solids.isLight(color)) Color(0xFF111111) else Color(0xFFF2F2F0)
    Column(
        Modifier.width(150.px).clickable(interactionSource = source, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(12.px),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(84.px)
                .clip(shape)
                .background(color)
                .border(
                    width = if (focused) 4.px else 2.px,
                    color = when { focused -> Ink.Accent; on -> Ink.Paper; else -> Ink.LineSoft },
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) { Mono("09:03", 22, color = ink, bold = true) }
        // Narrow tiles: "In use" goes on its own line so the name isn't cut off.
        Column(verticalArrangement = Arrangement.spacedBy(4.px)) {
            Mono(label, 14, color = if (on) Ink.Paper else Ink.Grey, tracking = 1.5)
            if (on) Mono("In use", 12, color = Ink.Paper, tracking = 1.5)
        }
    }
}

/** A wallpaper choice shown as its picture: a scene, or the photo on screen now. */
@Composable
private fun PictureThumb(asset: String, label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val image by produceState<ImageBitmap?>(null, asset) {
        value = withContext(Dispatchers.IO) { Photos.load(context, asset, 480) }
    }
    val shape = RoundedCornerShape(16.px)
    Column(
        modifier.width(216.px).clickable(interactionSource = source, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(14.px),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(122.px)
                .clip(shape)
                .background(Color(0xFF1A1A1B))
                .border(
                    width = if (focused) 4.px else 2.px,
                    color = when { focused -> Ink.Accent; on -> Ink.Paper; else -> Color.Transparent },
                    shape = shape,
                ),
        ) {
            image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Mono(label + if (on) " · In use" else "", 15, color = if (on) Ink.Paper else Ink.Grey, tracking = 1.5)
    }
}

// ---------------------------------------------------------------- Clock

@Composable
private fun ClockSection(settings: LauncherSettings, onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit, first: FocusRequester) {
    val now = rememberNow()
    Heading("Clock", "Uses the TV's time zone.")
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Format", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Mono(formatTime(now, settings.clock24), 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("24 hour", modifier = Modifier.focusRequester(first), on = settings.clock24, onClick = { onUpdate { it.copy(clock24 = true) } })
        Pill("12 hour", on = !settings.clock24, onClick = { onUpdate { it.copy(clock24 = false) } })
    }
    Spacer(Modifier.height(32.px))
    Mono("Typeface", 16, color = Ink.Muted)
    Spacer(Modifier.height(16.px))
    Row(Modifier.padding(6.px).focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(20.px)) {
        CLOCK_FACES.forEach { face ->
            StyleTile(
                label = face.label,
                on = settings.clockFont == face.id,
                onClick = { onUpdate { it.copy(clockFont = face.id) } },
            ) {
                BasicText(
                    "09:03",
                    modifier = Modifier.fillMaxWidth(),
                    style = TextStyle(
                        fontFamily = face.family, fontWeight = face.weight, fontSize = (64 * face.scale * face.tile).tx,
                        letterSpacing = (face.spacing * 64 / 360).tx, color = Ink.Paper, textAlign = TextAlign.Center,
                    ),
                )
            }
        }
    }
    Spacer(Modifier.height(32.px))

    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Look", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        listOf(100 to "Solid", 80 to "Soft", 60 to "Glass").forEach { (value, label) ->
            Pill(label, on = settings.clockOpacity == value, onClick = { onUpdate { it.copy(clockOpacity = value) } })
        }
    }
    Para("Soft and Glass let the wallpaper show through the digits a little.", size = 15)
    Spacer(Modifier.height(16.px))
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Size", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        listOf(70 to "Small", 85 to "Medium", 100 to "Large").forEach { (value, label) ->
            Pill(label, on = settings.clockSize == value, onClick = { onUpdate { it.copy(clockSize = value) } })
        }
    }
    Para("The digits grow upwards from where they sit, so scenery stays in front of them.", size = 15)
    Spacer(Modifier.height(16.px))
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Clock behind scenery", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Mono("Scenes and photos", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("On", on = settings.clockBehind, onClick = { onUpdate { it.copy(clockBehind = true) } })
        Pill("Off", on = !settings.clockBehind, onClick = { onUpdate { it.copy(clockBehind = false) } })
    }
    Spacer(Modifier.height(18.px))
}

// ---------------------------------------------------------------- Weather

private sealed interface Search {
    data object Idle : Search
    data object Loading : Search
    data class Results(val places: List<PlaceResult>) : Search
    data object Failed : Search
}

@Composable
private fun WeatherSection(
    settings: LauncherSettings,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onAsk: (String, String, (String) -> Unit) -> Unit,
    onSearchPlaces: suspend (String) -> List<PlaceResult>,
    onChoosePlace: (PlaceResult) -> Unit,
    first: FocusRequester,
) {
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf<Search>(Search.Idle) }
    val firstResult = remember { FocusRequester() }
    LaunchedEffect(search) {
        if ((search as? Search.Results)?.places?.isNotEmpty() == true) { withFrameNanos { }; runCatching { firstResult.requestFocus() } }
    }
    Heading("Weather", "Current conditions and today's high and low, from Open-Meteo. Refreshes every 30 minutes.")
    SettingRow {
        Sans("Location", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Mono(settings.place?.name ?: "Not set", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("Change", modifier = Modifier.focusRequester(first), onClick = {
            onAsk("Search for a town or city", "") { q ->
                search = Search.Loading
                scope.launch {
                    search = runCatching { Search.Results(onSearchPlaces(q)) }.getOrDefault(Search.Failed)
                }
            }
        })
    }
    when (val s = search) {
        Search.Loading -> Para("Searching…", size = 15)
        Search.Failed -> Para("Could not reach Open-Meteo. Check the TV's internet connection and try again.", color = Ink.Accent, size = 15)
        is Search.Results -> if (s.places.isEmpty()) Para("No matches. Try another spelling.", size = 15) else {
            Mono("Pick a place · Back to cancel", 16, color = Ink.Muted)
            Spacer(Modifier.height(14.px))
            s.places.forEachIndexed { i, place ->
                ResultRow(
                    text = place.longName,
                    modifier = if (i == 0) Modifier.focusRequester(firstResult) else Modifier,
                    onClick = { onChoosePlace(place); search = Search.Idle },
                )
            }
        }
        Search.Idle -> Unit
    }
    if (search != Search.Idle) Spacer(Modifier.height(14.px))
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Units", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Pill("°C", on = !settings.fahrenheit, onClick = { onUpdate { it.copy(fahrenheit = false) } })
        Pill("°F", on = settings.fahrenheit, onClick = { onUpdate { it.copy(fahrenheit = true) } })
    }
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Show weather", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Pill("On", on = settings.showWeather, onClick = { onUpdate { it.copy(showWeather = true) } })
        Pill("Off", on = !settings.showWeather, onClick = { onUpdate { it.copy(showWeather = false) } })
    }
}

@Composable
private fun ResultRow(text: String, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(24.px)
    Box(
        modifier
            .fillMaxWidth()
            .height(68.px)
            .clip(shape)
            .background(if (focused) Ink.Paper else Color.Transparent)
            .border(if (focused) 4.px else 1.px, if (focused) Ink.Accent else Ink.Line, shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 32.px),
        contentAlignment = Alignment.CenterStart,
    ) {
        Mono(text, 18, color = if (focused) Ink.Bg else Ink.Paper)
    }
    Spacer(Modifier.height(10.px))
}

// ---------------------------------------------------------------- Keep watching

/** How much each app tells Ridge while it plays (checked on a Google TV Streamer, December 2026). */
private val APP_DETAIL = mapOf(
    "com.stremio.one" to "Full details",
    "com.disney.disneyplus" to "Full details",
    "com.google.android.youtube.tv" to "Full details",
    "bbc.iplayer.android" to "Full details",
    "com.amazon.amazonvideo.livingroom" to "Title only",
    "com.channel4.ondemand" to "Opened only",
    "air.ITVMobilePlayer" to "Opened only",
    "com.netflix.ninja" to "Opened only",
)

private val MUSIC_STYLES = listOf("off" to "Off", "plain" to "Plain", "artwork" to "Artwork", "dots" to "Dots")
private val MUSIC_HOURS = listOf(2, 6, 24)

/** Switches the Home button helper on or off; null unless Ridge holds WRITE_SECURE_SETTINGS (Ridge Setup). */
/** Ridge's screensaver on or off; null unless Ridge holds WRITE_SECURE_SETTINGS (Ridge Setup). */
class ScreensaverSwitch(val on: Boolean, val set: (Boolean) -> Unit)
val LocalScreensaver = androidx.compose.runtime.compositionLocalOf<ScreensaverSwitch?> { null }

/** A newer Ridge on GitHub ("1.6.0"), or null. */
val LocalUpdate = androidx.compose.runtime.compositionLocalOf<String?> { null }

val LocalHomeSwitch = androidx.compose.runtime.staticCompositionLocalOf<((Boolean) -> Unit)?> { null }

/** Opens the TV's notification access page for Ridge; null on TVs without one (most Google TV builds). */
val LocalNotificationAccess = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

// ---------------------------------------------------------------- Library

@Composable
private fun LibrarySection(
    settings: LauncherSettings,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onAsk: (String, String, (String) -> Unit) -> Unit,
    firstControl: FocusRequester,
) {
    val accounts by app.ridge.launcher.data.Trakt.accounts.collectAsStateWithLifecycle()
    var connecting by remember { mutableStateOf<String?>(null) }
    // Signed in: back to the rows.
    LaunchedEffect(accounts, connecting) { if (connecting != null && connecting in accounts) connecting = null }
    if (!app.ridge.launcher.data.Trakt.available) {
        Heading("Library", "Your Trakt watchlist and lists, and where to watch them.")
        Para("This copy of Ridge was built without Trakt and TMDB keys, so the Library is off. See the README to add them.", color = Ink.Grey)
        return
    }
    connecting?.let { id ->
        ConnectPanel(id, onCancel = { connecting = null })
        return
    }
    Heading("Library", "Left on the dock's first app opens it. Each profile can connect its own Trakt account.")
    // (The country follows the weather location when one is picked; Change sets it by hand.)
    settings.profiles.forEachIndexed { i, p ->
        val a = accounts[p.id]
        SettingRow {
            Box(Modifier.size(56.px).clip(CircleShape).background(Ink.LineSoft), contentAlignment = Alignment.Center) {
                Mono(p.name.take(1), 22, bold = true, tracking = 0)
            }
            Sans(p.name, 28, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Mono(a?.let { it.username.ifBlank { "Connected" } } ?: "Not connected", 20, color = Ink.Grey)
            val m = if (i == 0) Modifier.focusRequester(firstControl) else Modifier
            if (a == null) Pill("Connect", modifier = m, on = true, onClick = { connecting = p.id })
            else Pill("Disconnect", modifier = m, onClick = {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { app.ridge.launcher.data.Trakt.disconnect(p.id) }
            })
        }
    }
    // Sending what's watched in apps that don't tell Trakt themselves.
    val sent by app.ridge.launcher.data.Scrobbler.sent.collectAsStateWithLifecycle()
    val problem by app.ridge.launcher.data.Scrobbler.problem.collectAsStateWithLifecycle()
    settings.profiles.filter { it.id in accounts }.forEach { p ->
        val on = p.id in settings.traktScrobble
        SettingRow {
            Column(Modifier.weight(1f)) {
                Sans("Send what ${p.name} watches", 28, weight = FontWeight.Medium)
                Spacer(Modifier.height(6.px))
                Mono("iPlayer, Disney+ and Prime Video", 16, color = Ink.Muted, tracking = 1.5)
            }
            Pill("On", on = on, onClick = { onUpdate { it.copy(traktScrobble = it.traktScrobble + p.id) } })
            Pill("Off", on = !on, onClick = { onUpdate { it.copy(traktScrobble = it.traktScrobble - p.id) } })
        }
    }
    problem?.let { Para(it, color = Ink.Accent); Spacer(Modifier.height(14.px)) }
    SettingRow {
        Sans("Country for where to watch", 28, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Mono(java.util.Locale("", watchCountry(settings)).displayCountry.ifBlank { watchCountry(settings) }, 20, color = Ink.Grey)
        Pill("Change", onClick = {
            onAsk("Country code, such as PT, GB or US", "") { code ->
                val c = code.trim().uppercase().filter { it.isLetter() }
                if (c.length == 2) onUpdate { it.copy(watchCountry = c) }
            }
        })
    }
    Spacer(Modifier.height(8.px))
    if (sent.isNotEmpty()) {
        Spacer(Modifier.height(10.px))
        Mono("Sent to Trakt", 16, color = Ink.Muted)
        Spacer(Modifier.height(14.px))
        val names = settings.profiles.associate { it.id to it.name }
        val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM HH:mm")
        sent.take(8).forEach { s ->
            SettingRow {
                Column(Modifier.weight(1f)) {
                    Sans(s.label, 24, weight = FontWeight.Medium)
                    Spacer(Modifier.height(4.px))
                    val at = java.time.Instant.ofEpochMilli(s.at).atZone(java.time.ZoneId.systemDefault()).format(fmt)
                    Mono("${names[s.profileId] ?: ""} · ${s.app} · $at", 15, color = Ink.Muted, tracking = 1.5)
                }
                if (s.undone) Mono("Undone", 18, color = Ink.Grey)
                else Pill("Undo", onClick = {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { app.ridge.launcher.data.Scrobbler.undo(s) }
                })
            }
        }
    }
    Spacer(Modifier.height(8.px))
    Para("Ridge reads your Trakt lists, watchlist and progress, and can remove titles from the watchlist. With Send on, it marks what that profile finishes in iPlayer, Disney+ and Prime Video as watched (only clear matches; Stremio does its own). Posters and where to watch come from TMDB (JustWatch data). Nothing is sent for a profile until it connects. This product uses the TMDB API but is not endorsed or certified by TMDB.")
}

@Composable
private fun KeepWatchingSection(
    granted: Boolean,
    onCheck: () -> Unit,
    first: FocusRequester,
    settings: LauncherSettings,
    dock: List<LaunchableApp>,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onClearHistory: () -> Unit,
) {
    Heading("Keep watching", "Built from what apps report while they play. It needs media access, which you grant once.")
    SettingRow {
        Sans("Media access", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Box(Modifier.size(12.px).clip(CircleShape).background(if (granted) Ink.Paper else Ink.Accent))
        Mono(if (granted) "Granted" else "Not granted", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("Check again", modifier = Modifier.focusRequester(first), onClick = onCheck)
    }
    if (!granted) {
        val openPage = LocalNotificationAccess.current
        if (openPage != null) {
            // This TV has the page: one switch.
            SettingRow(Modifier.focusRestorer().focusGroup()) {
                Sans("Notification access", 28, Modifier.weight(1f), weight = FontWeight.Medium)
                Pill("Open", onClick = openPage)
            }
            Para("Switch on Ridge on that page, then come back and press Check again.", color = Ink.Grey)
            return
        }
        Para("This TV has no menu for it, so it's granted once from a computer or phone on the same Wi-Fi. The easiest way is Ridge Setup (see Ridge's page on GitHub), which does it for you. By hand:", color = Ink.Grey)
        Spacer(Modifier.height(8.px))
        Para("1. On the TV: Settings › System › Developer options, turn on Wireless debugging.", color = Ink.Grey)
        Spacer(Modifier.height(8.px))
        Para("2. Pair and connect with adb, then run:", color = Ink.Grey)
        Spacer(Modifier.height(8.px))
        BasicText(
            "adb shell cmd notification allow_listener ${app.ridge.launcher.media.MediaListener.COMPONENT}",
            modifier = Modifier.clip(RoundedCornerShape(12.px)).background(Color(0x0FFFFFFF)).padding(horizontal = 16.px, vertical = 10.px),
            style = TextStyle(fontFamily = SpaceMono, fontSize = 16.tx, color = Ink.Paper),
        )
        Spacer(Modifier.height(8.px))
        Para("3. Come back here and press Check again.", color = Ink.Grey)
        return
    }
    Para("Each profile has its own history; whatever plays is saved to the active profile. Long-press OK on a card to remove it.", size = 15)
    Spacer(Modifier.height(24.px))

    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Recording", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Mono(if (settings.recordingPaused) "Nothing new is saved" else "Saving what plays", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("On", on = !settings.recordingPaused, onClick = { onUpdate { it.copy(recordingPaused = false) } })
        Pill("Paused", on = settings.recordingPaused, onClick = { onUpdate { it.copy(recordingPaused = true) } })
    }
    Spacer(Modifier.height(16.px))

    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Continue listening", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        MUSIC_STYLES.forEach { (id, label) ->
            Pill(label, on = settings.musicCaption == id, onClick = { onUpdate { it.copy(musicCaption = id) } })
        }
    }
    if (settings.musicCaption != "off") {
        Spacer(Modifier.height(16.px))
        SettingRow(Modifier.focusRestorer().focusGroup()) {
            Sans("Stays for", 28, Modifier.weight(1f), weight = FontWeight.Medium)
            MUSIC_HOURS.forEach { h ->
                Pill("$h h", on = settings.musicHours == h, onClick = { onUpdate { it.copy(musicHours = h) } })
            }
        }
    }
    Para("The last song you played shows under the clock; OK opens the app to carry on. YouTube Music counts as music when you open it from Ridge's YouTube Music icon.", size = 15)
    Spacer(Modifier.height(28.px))

    Mono("Apps on the shelf", 16, color = Ink.Muted)
    Spacer(Modifier.height(16.px))
    dock.filter { !it.isMusic }.forEach { app ->
        val shown = app.packageName !in settings.hiddenApps
        SettingRow(Modifier.padding(bottom = 12.px).focusRestorer().focusGroup()) {
            Box(Modifier.size(52.px).clip(CircleShape).background(iconBackground(false))) { AppIcon(app, Modifier.fillMaxSize()) }
            Sans(app.label, 26, Modifier.weight(1f), weight = FontWeight.Medium)
            Mono(APP_DETAIL[app.packageName] ?: "Depends on the app", 18, color = Ink.Grey)
            Spacer(Modifier.width(16.px))
            Pill("Shown", on = shown, onClick = { onUpdate { it.copy(hiddenApps = it.hiddenApps - app.packageName) } })
            Pill("Hidden", on = !shown, onClick = { onUpdate { it.copy(hiddenApps = it.hiddenApps + app.packageName) } })
        }
    }
    Para("Full details: title, episode, picture and progress. Title only: the name and picture. Opened only: the app tells Ridge nothing, so its card just opens it.", size = 15)
    Spacer(Modifier.height(28.px))

    // One button, so focus never jumps: the first OK asks, a second OK clears, moving away cancels.
    var confirm by remember { mutableStateOf(false) }
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Clear ${settings.activeProfile.name}'s history", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        if (confirm) Mono("Can't be undone", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill(
            if (confirm) "Press OK again to clear" else "Clear history",
            warn = confirm,
            modifier = Modifier.onFocusChanged { if (!it.isFocused) confirm = false },
            onClick = { if (confirm) { onClearHistory(); confirm = false } else confirm = true },
        )
    }
}

// ---------------------------------------------------------------- TV settings

@Composable
private fun TvSettingsSection(onOpen: () -> Unit, first: FocusRequester, homeButton: Boolean, onOpenAccessibility: () -> Unit, onCheck: () -> Unit) {
    Heading("TV settings", "The TV's own Android settings: network, display and sound, apps, accessibility, developer options and more.")
    val update = LocalUpdate.current
    SettingRow {
        Sans("Ridge ${app.ridge.launcher.BuildConfig.VERSION_NAME}", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        if (update != null) Box(Modifier.size(12.px).clip(CircleShape).background(Ink.Accent))
        Mono(if (update != null) "Ridge $update is out" else "Up to date", 20, color = Ink.Grey)
    }
    if (update != null) {
        Para("To update, run Ridge Setup again on a computer on the same Wi-Fi (see Ridge's page on GitHub, github.com/crispyastrologer/RidgeTVLauncher). It installs over this one and keeps your settings.", size = 15)
    }
    Spacer(Modifier.height(24.px))
    SettingRow {
        Sans("Android TV settings", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Pill("Open", modifier = Modifier.focusRequester(first), onClick = onOpen)
    }
    Para("Press Back or Home to come back to Ridge.", size = 15)
    Spacer(Modifier.height(24.px))
    val context = androidx.compose.ui.platform.LocalContext.current
    SettingRow {
        Sans("Developer options", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Pill("Open", onClick = {
            val dev = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(dev) }.isFailure) onOpen()
        })
    }
    Para("Wireless debugging is in there, for pairing a computer. If developer options are off, this opens the TV's settings instead.", size = 15)
    Spacer(Modifier.height(24.px))
    SettingRow {
        Sans("Restart the TV", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Pill("Restart", onClick = { if (!app.ridge.launcher.home.HomeWatch.powerMenu()) onOpen() })
    }
    Para(if (homeButton) "Opens the TV's power menu: choose Restart there." else "Needs the Home button helper (below); until then this opens the TV's settings: System › Restart.", size = 15)
    Spacer(Modifier.height(24.px))
    HomeButtonRows(homeButton, onOpenAccessibility, onCheck, null)
}

/** Whether the remote's Home button opens Ridge, and how to switch it on (no computer needed). */
@Composable
private fun HomeButtonRows(on: Boolean, onOpenAccessibility: () -> Unit, onCheck: () -> Unit, first: FocusRequester?) {
    val setHome = LocalHomeSwitch.current
    val firstMod = if (first != null) Modifier.focusRequester(first) else Modifier
    if (setHome != null) {
        // Ridge Setup gave Ridge the permission to switch its helper itself: a plain On or Off.
        SettingRow(Modifier.focusRestorer().focusGroup()) {
            Sans("Home button opens Ridge", 28, Modifier.weight(1f), weight = FontWeight.Medium)
            Pill("On", on = on, modifier = firstMod, onClick = { setHome(true) })
            Pill("Off", on = !on, onClick = { setHome(false) })
        }
        Para("Off sends the remote's Home button back to Google TV's own home screen.", size = 15)
        return
    }
    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Home button opens Ridge", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Box(Modifier.size(12.px).clip(CircleShape).background(if (on) Ink.Paper else Ink.Accent))
        Mono(if (on) "On" else "Off", 20, color = Ink.Grey)
        Spacer(Modifier.width(16.px))
        Pill("Accessibility settings", modifier = firstMod, onClick = onOpenAccessibility)
        Pill("Check again", onClick = onCheck)
    }
    if (!on) {
        Para("Google TV sends the Home button to its own home screen. To make it open Ridge: Accessibility settings › Ridge Home button › On. It only notices when the TV's own home screen opens; it reads nothing on screen.", color = Ink.Grey, size = 15)
    }
}

// ---------------------------------------------------------------- First run

private val FIRST_RUN_STEPS = listOf("Profiles", "Location", "Dock", "Home button", "Keep watching")

/**
 * The first-run walkthrough: five steps, each the same screen as its Settings section; Next moves on, changed or not.
 * Skipped steps keep the defaults (one "Home" profile, weather off, the first few video apps in the dock).
 * [onFinish] marks it done; Settings changes everything later.
 */
@Composable
fun FirstRunScreen(
    settings: LauncherSettings,
    apps: List<LaunchableApp>,
    dock: List<LaunchableApp>,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onAsk: (label: String, initial: String, onDone: (String) -> Unit) -> Unit,
    onSearchPlaces: suspend (String) -> List<PlaceResult>,
    onChoosePlace: (PlaceResult) -> Unit,
    mediaAccess: Boolean,
    onCheck: () -> Unit,
    homeButton: Boolean,
    onOpenAccessibility: () -> Unit,
    onFinish: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf<Int?>(null) }
    val next = remember { FocusRequester() }
    val firstControl = remember { FocusRequester() }
    val last = step == FIRST_RUN_STEPS.lastIndex
    fun advance() { if (last) onFinish() else { step++; moving = null } }

    // Each step starts on Next; Right goes into the step's controls.
    LaunchedEffect(step) { withFrameNanos { }; runCatching { next.requestFocus() } }
    BackHandler {
        when {
            moving != null -> moving = null
            step > 0 -> step--
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Ink.Bg)
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
    ) {
        DotGrid()
        Column(Modifier.padding(start = 96.px, top = 64.px).width(420.px)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.px)) {
                Box(Modifier.size(10.px).clip(CircleShape).background(Ink.Accent))
                Mono("Welcome to Ridge", 22)
            }
            Spacer(Modifier.height(36.px))
            Para("A few steps to set up this TV. Next moves on whether or not you change anything; everything is in Settings later.", size = 15)
            Spacer(Modifier.height(36.px))
            FIRST_RUN_STEPS.forEachIndexed { i, name ->
                Row(Modifier.height(48.px), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.px)) {
                    Mono("${i + 1}", 18, color = if (i == step) Ink.Accent else Ink.Muted, bold = true)
                    Mono(name, 20, color = when { i == step -> Ink.Paper; i < step -> Ink.Grey; else -> Ink.Muted })
                }
            }
            Spacer(Modifier.height(40.px))
            Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(16.px)) {
                // One button: moving on without changing anything is skipping. Right goes into the step.
                Pill(
                    if (last) "Done" else "Next", on = true,
                    modifier = Modifier.focusRequester(next).focusProperties { right = firstControl },
                    onClick = { advance() },
                )
            }
        }
        Box(Modifier.padding(start = 552.px, top = 64.px, bottom = 64.px).width(1.px).fillMaxHeight().background(Color(0x1AFFFFFF)))
        Box(
            Modifier
                .padding(start = 616.px, top = 58.px, end = 90.px, bottom = 64.px)
                .fillMaxSize()
                .focusGroup(),
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(6.px)) {
                val back = { runCatching { next.requestFocus() }; Unit }
                when (step) {
                    0 -> ProfilesSection(settings, onUpdate, onAsk, back, firstControl)
                    // Picking a place closes the result list under the focus; hand focus to Next.
                    1 -> WeatherSection(settings, onUpdate, onAsk, onSearchPlaces, { place -> onChoosePlace(place); back() }, firstControl)
                    2 -> DockSection(apps, dock, moving, { moving = it }, onUpdate, firstControl)
                    3 -> {
                        Heading("Home button", "Make the remote's Home button open Ridge instead of Google TV's home screen.")
                        HomeButtonRows(homeButton, onOpenAccessibility, onCheck, firstControl)
                    }
                    else -> KeepWatchingSection(mediaAccess, onCheck, firstControl, settings, dock, onUpdate, {})
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Style

private val ACCENTS = listOf(
    0xFFFF3B1F to "Signal red",
    0xFFFFA62B to "Amber",
    0xFFC8F03C to "Lime",
    0xFF3DDC97 to "Mint",
    0xFF4CC2FF to "Sky",
    0xFFA78BFA to "Violet",
    0xFFF2F2F0 to "White",
)

private val ICON_STYLES = listOf("original" to "Original", "glyph" to "Glyph", "dot" to "Dot", "tint" to "Colour", "disc" to "On colour")

@Composable
private fun StyleSection(
    settings: LauncherSettings,
    dock: List<LaunchableApp>,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    first: FocusRequester,
) {
    Heading("Style", "The accent colour, the dock and how app icons look.")

    Mono("Accent · " + (ACCENTS.firstOrNull { it.first == settings.accent }?.second ?: "Custom"), 16, color = Ink.Muted)
    Spacer(Modifier.height(16.px))
    Row(Modifier.padding(6.px).focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(22.px)) {
        ACCENTS.forEachIndexed { i, (argb, name) ->
            Swatch(
                color = Color(argb),
                name = name,
                on = settings.accent == argb,
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                onClick = { onUpdate { it.copy(accent = argb) } },
            )
        }
    }
    Spacer(Modifier.height(32.px))

    SettingRow(Modifier.focusRestorer().focusGroup()) {
        Sans("Dock background", 28, Modifier.weight(1f), weight = FontWeight.Medium)
        Pill("Glass", on = settings.dockFrost > 0, onClick = { onUpdate { it.copy(dockFrost = 1) } })
        Pill("Off", on = settings.dockFrost == 0, onClick = { onUpdate { it.copy(dockFrost = 0) } })
    }
    Spacer(Modifier.height(18.px))

    Mono("App icons", 16, color = Ink.Muted)
    Spacer(Modifier.height(16.px))
    Row(Modifier.padding(6.px).focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(20.px)) {
        ICON_STYLES.forEach { (id, label) ->
            StyleTile(label = label, on = settings.iconStyle == id, onClick = { onUpdate { it.copy(iconStyle = id) } }) {
                CompositionLocalProvider(LocalIconStyle provides id) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.px)) {
                        dock.take(3).forEach { app ->
                            Box(Modifier.size(52.px).clip(CircleShape).background(iconBackground(false))) {
                                AppIcon(app, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Box(
        modifier
            .size(64.px)
            .border(if (focused) 4.px else 2.px, if (focused) Ink.Paper else if (on) Ink.Paper.copy(alpha = .6f) else Color.Transparent, CircleShape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(7.px)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.size(14.px).clip(CircleShape).background(Ink.Bg))
    }
}

@Composable
private fun StyleTile(label: String, on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.px)
    Column(
        Modifier.width(216.px).clickable(interactionSource = source, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(14.px),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(122.px)
                .clip(shape)
                .background(Color(0xFF1A1A1B))
                .border(
                    width = if (focused) 4.px else 2.px,
                    color = when { focused -> Ink.Accent; on -> Ink.Paper; else -> Color.Transparent },
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) { content() }
        Mono(label + if (on) " · In use" else "", 15, color = if (on) Ink.Paper else Ink.Grey, tracking = 1.5)
    }
}
