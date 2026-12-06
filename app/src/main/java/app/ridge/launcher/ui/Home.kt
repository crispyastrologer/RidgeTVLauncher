@file:OptIn(ExperimentalComposeUiApi::class)

package app.ridge.launcher.ui

import androidx.activity.compose.BackHandler
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import app.ridge.launcher.data.Condition
import app.ridge.launcher.data.DaySlot
import app.ridge.launcher.data.Photo
import app.ridge.launcher.data.Photos
import app.ridge.launcher.data.HistoryItem
import app.ridge.launcher.data.UpNextItem
import app.ridge.launcher.data.WeatherReading
import app.ridge.launcher.data.Wmo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import app.ridge.launcher.R
import app.ridge.launcher.data.LaunchableApp
import app.ridge.launcher.data.LauncherSettings
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ColorMatrix

@Composable
fun rememberNow(): LocalDateTime {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay((60 - value.second).coerceAtLeast(1) * 1000L)
        }
    }
    return now
}

private val TIME_24 = DateTimeFormatter.ofPattern("HH:mm")
private val TIME_12 = DateTimeFormatter.ofPattern("h:mm")

fun formatTime(t: LocalDateTime, h24: Boolean): String = t.format(if (h24) TIME_24 else TIME_12)

/** The big dot-matrix clock: Doto 900, 360 px, top 130 px, centred. Only the ridge's peaks touch the digits. */
@Composable
fun BigClock(text: String, shadow: Boolean = false, top: Int = 130, size: Int = 360, font: String = "dot", opacity: Int = 100) {
    val face = clockFace(font)
    val k = size / 360f
    BasicText(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(top = (top + face.dy * k).px),
        style = TextStyle(
            fontFamily = face.family,
            fontWeight = face.weight,
            fontSize = (size * face.scale).tx,
            lineHeight = (size * face.scale).tx,
            letterSpacing = (face.spacing * k).tx,
            color = Ink.Paper.copy(alpha = opacity / 100f),
            // A faint lift so white digits still read on bright sky, without a dark halo on the photo.
            shadow = if (shadow) Shadow(Color(0x38000000), Offset(0f, 2f), blurRadius = 16f) else null,
            textAlign = TextAlign.Center,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
    )
}

@Composable
fun HomeScreen(
    settings: LauncherSettings,
    dock: List<LaunchableApp>,
    apps: List<LaunchableApp>,
    weather: WeatherReading?,
    history: List<HistoryItem>,
    mediaAccess: Boolean,
    previewSky: Condition?,
    photo: Photo?,
    animate: Boolean,
    resetKey: Int,
    gearRequester: FocusRequester,
    onLaunch: (String) -> Unit,
    onResume: (HistoryItem) -> Unit,
    upNext: List<UpNextItem>,
    suggestions: List<app.ridge.launcher.data.Suggestion>,
    onOpenSuggestion: (app.ridge.launcher.data.Suggestion) -> Unit,
    track: app.ridge.launcher.media.Track?,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCloseMusic: () -> Unit,
    musicClosed: Boolean,
    artFallback: Map<String, String>,
    onOpenUpNext: (UpNextItem) -> Unit,
    onSwitchProfile: (String) -> Unit,
    onOpenSettings: () -> Unit,
    allAppsOpen: Boolean,
    onOpenAllApps: () -> Unit,
    /** Opens the Trakt library (Left on the first dock app); null when this build has no Trakt keys. */
    onOpenLibrary: (() -> Unit)? = null,
    libraryOpen: Boolean = false,
    onRemoveCard: (packageName: String, title: String) -> Unit,
    /** Hold OK on a dock app: Android's App info page (Force stop, Uninstall). */
    onAppInfo: (String) -> Unit = {},
) {
    // Which dock app is selected. Read only inside the hint and the shelf, so moving along the dock
    // recomposes those two small pieces, never the whole home screen (which used to rebuild the dock).
    val selected = remember { mutableStateOf<String?>(null) }
    var shelf by remember { mutableStateOf(false) }
    val firstApp = remember { FocusRequester() }
    val dockGroup = remember { FocusRequester() }
    val firstCard = remember { FocusRequester() }
    val appRequesters = remember(dock.size) { List(dock.size) { FocusRequester() } }
    val topRow = remember { FocusRequester() }
    val wallLayer = rememberGraphicsLayer()
    val blurLayer = rememberGraphicsLayer()
    val wallTopLeft = remember { mutableStateOf(Offset.Zero) }
    // The frosted dock bar blurs a still snapshot of the wallpaper, not the live one: blurring a wallpaper
    // that animates (rain, snow) on every frame kept the TV's processor at about 80%.
    var backdrop by remember { mutableStateOf<ImageBitmap?>(null) }
    val musicCaption = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }
    val now = rememberNow()
    // The last song played, for a while after it stops ("Continue listening", Settings > Keep watching).
    val musicApps = remember(apps) { apps.filter { it.isMusic }.map { it.packageName }.toSet() }
    val lastMusic = remember(history, musicApps, settings.musicCaption, settings.musicHours, now) {
        if (settings.musicCaption == "off") null
        else history.firstOrNull {
            !it.isOpened && it.packageName in musicApps &&
                System.currentTimeMillis() - it.updatedAt < settings.musicHours * 3_600_000L
        }
    }
    // Idle: after a minute with no button press the dock, its hint, the profile switch and the gear tuck
    // away, leaving the wallpaper, clock, weather and music. The first button press only brings them back.
    var idle by remember { mutableStateOf(false) }
    var keyTick by remember { mutableIntStateOf(0) }
    var swallowUp by remember { mutableStateOf(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) keyTick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(keyTick, resetKey, shelf, allAppsOpen, libraryOpen) {
        idle = false
        if (shelf || allAppsOpen || libraryOpen) return@LaunchedEffect
        delay(IDLE_MS)
        idle = true
    }
    val tuck by animateFloatAsState(if (idle) 1f else 0f, tween(if (idle) 1200 else 350), label = "tuck")
    // While music plays on the home screen, keep the TV awake, so the system screensaver doesn't cover it.
    // With nothing playing the usual screensaver and sleep timers apply.
    val view = androidx.compose.ui.platform.LocalView.current
    val musicPlaying = track?.playing == true
    DisposableEffect(musicPlaying) {
        view.keepScreenOn = musicPlaying
        onDispose { view.keepScreenOn = false }
    }
    // Where the clock's digits end, so the caption sits just under them (photos place the clock per photo).
    var clockBottom by remember { mutableIntStateOf(520) }

    // Start (and come back to Home) with focus on the first dock app.
    LaunchedEffect(resetKey, dock.isNotEmpty()) {
        shelf = false
        if (dock.isNotEmpty()) { withFrameNanos { }; runCatching { firstApp.requestFocus() } }
    }
    fun closeShelf() {
        shelf = false
        runCatching { dockGroup.requestFocus() }.onFailure { runCatching { firstApp.requestFocus() } }
    }
    BackHandler(enabled = shelf) { closeShelf() }
    // After a long press removes a card, focus moves to the first card left, or back to the dock.
    val scope = rememberCoroutineScope()
    val removeCard = { pkg: String, title: String ->
        onRemoveCard(pkg, title)
        scope.launch {
            kotlinx.coroutines.delay(350)
            runCatching { firstCard.requestFocus() }.onFailure { closeShelf() }
        }
        Unit
    }
    // Coming back from All apps: focus returns to the dock's last app, where Right opened it.
    var allAppsWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(allAppsOpen) {
        if (allAppsOpen) allAppsWasOpen = true
        else if (allAppsWasOpen && appRequesters.isNotEmpty()) { withFrameNanos { }; runCatching { appRequesters.last().requestFocus() } }
    }
    // Coming back from the Library: focus returns to the first app, where Left opened it.
    var libraryWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(libraryOpen) {
        if (libraryOpen) libraryWasOpen = true
        else if (libraryWasOpen && appRequesters.isNotEmpty()) { withFrameNanos { }; runCatching { appRequesters.first().requestFocus() } }
    }
    // The shelf's cards are only built while it is showing; give them a frame, then focus the first.
    LaunchedEffect(shelf) {
        if (shelf) { withFrameNanos { }; withFrameNanos { }; runCatching { firstCard.requestFocus() } }
    }

    val progress by animateFloatAsState(
        targetValue = if (shelf) 1f else 0f,
        animationSpec = tween(420, easing = CubicBezierEasing(.2f, .7f, .2f, 1f)),
        label = "shelf",
    )
    val lift = with(LocalDensity.current) { 480.px.toPx() }
    // Weather on the wallpaper.
    val condition = previewSky ?: weather?.takeIf { settings.weatherActive && settings.weatherEffects }
        ?.let { Wmo.condition(it.code, it.isDay) }
    val fx = remember { WeatherFx() }
    var frame by remember { mutableLongStateOf(0L) }
    val stillOnly = rememberAnimationsOff()
    val solid = Solids.byId(settings.wallpaper)
    // Every wallpaper shows its own sky (a picture, or a plain colour), so only weather in the air plays on it.
    LaunchedEffect(condition, animate) {
        if (condition == null) { frame = -1L; return@LaunchedEffect }
        if (fx.condition != condition) fx.reset(condition)
        // Draw once and stop when nothing visible moves (clear skies), so an idle home screen stops
        // redrawing 60 times a second.
        if (!animate || stillOnly || !fx.airMoves) { fx.step(0f); frame++; return@LaunchedEffect }
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.05f)
                last = t
                fx.step(dt)
                frame = t
            }
        }
    }
    val scene = if (photo == null && solid == null) Scenes.byId(settings.wallpaper) else null
    val slot = daySlot(settings, weather, previewSky, now)
    // The scenes' gentle movement (stars, glints, lamps, birds), in seconds; it holds still when Scene movement
    // or the TV's animations are off, or the home screen isn't showing.
    var sceneTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(scene != null, animate, stillOnly, settings.sceneMotion) {
        if (scene == null || !animate || stillOnly || !settings.sceneMotion) return@LaunchedEffect
        val start = withFrameNanos { it } - (sceneTime * 1e9f).toLong()
        // 20 updates a second: the movement is slow enough to look the same, and each update redraws the
        // whole screen, so this keeps the processor mostly idle.
        while (true) {
            withFrameNanos { sceneTime = (it - start) / 1e9f }
            delay(40)
        }
    }
    LaunchedEffect(settings.wallpaper, photo?.asset, slot, condition, settings.dockFrost) {
        if (settings.dockFrost == 0) { backdrop = null; return@LaunchedEffect }
        while (true) {
            delay(1600)   // after cross-fades settle
            runCatching { if (wallLayer.size.width > 0) backdrop = wallLayer.toImageBitmap() }
            delay(120_000)   // and now and then, for slow changes (the sun moving, a new photo hour)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            // Coming back from Settings or All apps (focus returns here) counts as a button press.
            .onFocusChanged { if (it.hasFocus) keyTick++ }
            .onPreviewKeyEvent { e ->
                when {
                    // Waking from idle: this press (and its release) only brings the dock back.
                    e.type == KeyEventType.KeyDown && idle -> { swallowUp = true; keyTick++; true }
                    e.type == KeyEventType.KeyUp && swallowUp -> { swallowUp = false; true }
                    e.type == KeyEventType.KeyDown -> {
                        keyTick++
                        if (shelf && e.key == Key.DirectionUp) { closeShelf(); true } else false
                    }
                    else -> false
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .requiredHeight(1560.px)
                .graphicsLayer { translationY = -lift * progress },
        ) {
            Box(Modifier.fillMaxWidth().height(1080.px)) {
                // The wallpaper, recorded as a layer the frosted dock bar draws blurred behind itself.
                Box(
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { wallTopLeft.value = it.positionInRoot() }
                        .drawWithContent {
                            wallLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(wallLayer)
                        },
                ) {
                if (photo != null) {
                    // The photo already shows the sky, so only weather in the air plays on top of it.
                    val context = LocalContext.current
                    val behind = settings.clockBehind
                    val look by produceState<PhotoLook?>(null, photo.asset, behind) {
                        value = withContext(Dispatchers.IO) {
                            Photos.load(context, photo.asset, 1920)?.let { img ->
                                if (!behind) PhotoLook(img, null, 130, 360)
                                else Photos.placement(context, photo).let { p -> PhotoLook(img, Photos.loadMask(context, photo), p.clockTop, p.clockSize) }
                            }
                        }
                    }
                    SideEffect { clockBottom = look?.let { it.clockTop + it.clockSize + 30 } ?: 520 }
                    PhotoWallpaper(
                        look = look,
                        modifier = Modifier.fillMaxSize(),
                        airFx = if (condition != null) ({ frame; fx.drawAir(this) }) else null,
                    ) { clockTop, clockSize ->
                        BigClock(formatTime(now, settings.clock24), shadow = true, top = clockTop, size = clockSize, font = settings.clockFont, opacity = settings.clockOpacity)
                    }
                } else if (solid != null || scene == null) {
                    SideEffect { clockBottom = 520 }
                    SolidWallpaper(
                        color = solid?.let { Solids.colorOf(it, Color(settings.accent)) } ?: Color.Black,
                        modifier = Modifier.fillMaxSize(),
                        airFx = if (condition != null) ({ frame; fx.drawAir(this) }) else null,
                    ) {
                        BigClock(formatTime(now, settings.clock24), font = settings.clockFont, opacity = settings.clockOpacity)
                    }
                } else {
                    // A drawn scene: its picture for the time of day, with weather in the air on top.
                    val context = LocalContext.current
                    val behind = settings.clockBehind
                    val look by produceState<PhotoLook?>(null, scene.id, slot, behind) {
                        value = withContext(Dispatchers.IO) { Scenes.look(context, scene, slot, behind) }
                    }
                    SideEffect { clockBottom = look?.let { it.clockTop + it.clockSize + 30 } ?: 520 }
                    PhotoWallpaper(
                        look = look,
                        modifier = Modifier.fillMaxSize(),
                        airFx = if (condition != null) ({ frame; fx.drawAir(this) }) else null,
                        time = { sceneTime },
                    ) { clockTop, clockSize ->
                        BigClock(formatTime(now, settings.clock24), shadow = true, top = clockTop, size = clockSize, font = settings.clockFont, opacity = settings.clockOpacity)
                    }
                }
                }
                DotGrid()
                if (track != null) {
                    // Live music: the card, kept clear of the dock whatever height the photo puts the clock at.
                    Box(Modifier.fillMaxWidth().padding(top = clockBottom.coerceAtMost(640).px), contentAlignment = Alignment.TopCenter) {
                        MusicCard(track, playButton, up = topRow, down = dockGroup, onPrevious, onPlayPause, onNext, onClose = {
                            runCatching { dockGroup.requestFocus() }
                            onCloseMusic()
                        })
                    }
                } else if (!musicClosed) lastMusic?.let { item ->
                    Box(Modifier.fillMaxWidth().padding(top = clockBottom.px), contentAlignment = Alignment.TopCenter) {
                        MusicCaption(
                            item = item,
                            style = settings.musicCaption,
                            modifier = Modifier
                                .focusRequester(musicCaption)
                                .focusProperties { up = topRow; down = dockGroup },
                            onClick = { onLaunch(item.packageName) },
                        )
                    }
                }
                Header(
                    date = now.format(DateTimeFormatter.ofPattern("EEE d MMM")),
                    place = settings.place?.name?.takeIf { settings.weatherActive },
                    reading = weather?.takeIf { settings.weatherActive },
                    settings = settings,
                    gearRequester = gearRequester,
                    topRowRequester = topRow,
                    dockRequester = dockGroup,
                    onTopRowFocus = { selected.value = null },
                    onSwitchProfile = onSwitchProfile,
                    onOpenSettings = onOpenSettings,
                    tuck = { tuck },
                )
                Column(
                    Modifier.fillMaxWidth().padding(top = 816.px)
                        .graphicsLayer { alpha = 1f - tuck; translationY = tuck * 90f },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.px),
                ) {
                    Row(
                        Modifier
                            .then(if (settings.dockFrost > 0) Modifier.dockBar(backdrop, blurLayer, wallTopLeft) else Modifier)
                            .focusRequester(dockGroup).focusRestorer().focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(if (settings.dockFrost > 0) 28.px else 40.px),
                    ) {
                        dock.forEachIndexed { i, app ->
                            DockApp(
                                app = app,
                                // Explicit neighbours: Left and Right only ever move along the dock, and stop at the ends.
                                modifier = Modifier
                                    .then(if (i == 0) Modifier.focusRequester(firstApp) else Modifier)
                                    .focusRequester(appRequesters[i])
                                    .focusProperties {
                                        left = if (i > 0) appRequesters[i - 1] else FocusRequester.Cancel
                                        right = if (i < dock.lastIndex) appRequesters[i + 1] else FocusRequester.Cancel
                                        up = when { track != null -> playButton; lastMusic != null && !musicClosed -> musicCaption; else -> topRow }
                                    },
                                onFocus = { selected.value = app.packageName },
                                onClick = { onLaunch(app.packageName) },
                                onDown = { shelf = true },
                                onRight = if (i == dock.lastIndex) onOpenAllApps else null,
                                onLeft = if (i == 0) onOpenLibrary else null,
                                onHold = { onAppInfo(app.packageName) },
                            )
                        }
                    }
                    DockHint(selected, dock, shelf, onOpenLibrary != null)
                }
            }
            // Keep watching pictures load in the background now, so the cards show them at once.
            val cacheDir = LocalContext.current.cacheDir
            LaunchedEffect(suggestions, history, upNext, artFallback) {
                CardArt.dir = java.io.File(cacheDir, "card-art")
                CardArt.preload(
                    (history.mapNotNull { it.artPath ?: artFallback[it.title] } +
                        upNext.mapNotNull { it.artPath } +
                        suggestions.mapNotNull { it.wideArt ?: it.art }).take(60),
                )
            }
            ShelfArea(
                modifier = Modifier.offset(y = 1080.px),
                visible = { shelf || progress > 0f },
                selected = selected,
                dock = dock,
                apps = apps,
                history = history,
                upNext = upNext,
                suggestions = suggestions,
                onOpenSuggestion = onOpenSuggestion,
                artFallback = artFallback,
                now = now,
                settings = settings,
                mediaAccess = mediaAccess,
                firstCard = firstCard,
                onResume = onResume,
                onOpenUpNext = onOpenUpNext,
                onRemoveCard = removeCard,
            )
        }
    }
}

/** How long the home screen waits, with no button pressed, before the dock tucks away. */
private const val IDLE_MS = 60_000L

fun weatherLine(w: WeatherReading, fahrenheit: Boolean): String {
    fun d(c: Double) = (if (fahrenheit) c * 9 / 5 + 32 else c).roundToInt()
    return "${d(w.temperature)}° ${Wmo.describe(w.code)} · H ${d(w.high)}° L ${d(w.low)}°"
}

/** Dawn, day, sunset or night, from the real sunrise and sunset where the weather is set; a night preview counts as night. */
fun daySlot(settings: LauncherSettings, weather: WeatherReading?, previewSky: Condition?, now: LocalDateTime): DaySlot {
    if (previewSky?.night == true) return DaySlot.Night
    val reading = weather?.takeIf { settings.weatherActive }
    return Photos.slot(now, reading?.sunriseTime, reading?.sunsetTime)
}

/** The photo for right now when the wallpaper is set to Photos, otherwise null. */
@Composable
fun rememberCurrentPhoto(settings: LauncherSettings, weather: WeatherReading?, previewSky: Condition?, now: LocalDateTime): Photo? {
    val context = LocalContext.current
    val all = remember { Photos.all(context) }
    if (settings.wallpaper != Photos.WALLPAPER_ID) return null
    val reading = weather?.takeIf { settings.weatherActive }
    val sky = previewSky?.sky ?: reading?.let { Wmo.condition(it.code, it.isDay).sky }
    val slot = daySlot(settings, weather, previewSky, now)
    // A photo chosen in the gallery stays on screen.
    all.firstOrNull { it.key == settings.pinnedPhoto }?.let { return it }
    // Photos the household hid don't come up (unless every photo is hidden).
    val shown = remember(all, settings.hiddenPhotos) { all.filter { it.key !in settings.hiddenPhotos }.ifEmpty { all } }
    return Photos.pick(shown, slot, sky, now, settings.photoShuffle)
}

/** True when the TV's "Remove animations" accessibility setting is on: draw one still frame instead. */
@Composable
fun rememberAnimationsOff(): Boolean {
    val context = LocalContext.current
    return remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

private fun shelfWord(app: LaunchableApp?) = if (app?.isMusic == true) "Keep listening" else "Keep watching"

@Composable
private fun Header(
    date: String,
    place: String?,
    reading: WeatherReading?,
    settings: LauncherSettings,
    gearRequester: FocusRequester,
    topRowRequester: FocusRequester,
    dockRequester: FocusRequester,
    onTopRowFocus: () -> Unit,
    onSwitchProfile: (String) -> Unit,
    onOpenSettings: () -> Unit,
    tuck: () -> Float = { 0f },
) {
    Box(Modifier.fillMaxWidth().padding(start = 96.px, end = 96.px, top = 64.px)) {
        // Centred, like the clock and the dock; its first line sits level with the profile switch.
        androidx.compose.runtime.CompositionLocalProvider(LocalTextLift provides if (Ink.lightState.value) null else TextLift) {
            WeatherCentred(date, place, reading, settings.fahrenheit, Modifier.align(Alignment.TopCenter).padding(top = 8.px))
        }
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .graphicsLayer { alpha = 1f - tuck() }
                .focusRequester(topRowRequester)
                .focusProperties { down = dockRequester }
                .focusRestorer()
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(16.px),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (settings.profiles.size > 1) {
                val shape = RoundedCornerShape(percent = 50)
                Row(
                    Modifier.clip(shape).background(Ink.PillGroup).border(1.px, Ink.PillLine, shape).padding(6.px),
                    horizontalArrangement = Arrangement.spacedBy(6.px),
                ) {
                    settings.profiles.forEach { p ->
                        ProfilePill(
                            name = p.name,
                            active = p.id == settings.activeProfileId,
                            onFocus = onTopRowFocus,
                            onClick = { onSwitchProfile(p.id) },
                        )
                    }
                }
            }
            GearButton(Modifier.focusRequester(gearRequester), onFocus = onTopRowFocus, onClick = onOpenSettings)
        }
    }
}

@Composable
private fun ProfilePill(name: String, active: Boolean, onFocus: () -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) { focusLog("pill $name"); onFocus() } }
    val shape = RoundedCornerShape(percent = 50)
    Row(
        Modifier
            .height(56.px)
            .clip(shape)
            .background(if (active) Ink.Paper else Color.Transparent)
            .then(if (focused) Modifier.border(4.px, Ink.Accent, shape) else Modifier)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(start = 8.px, end = 24.px),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.px),
    ) {
        Box(
            Modifier.size(40.px).clip(CircleShape).background(if (active) Ink.Bg else Ink.LineSoft),
            contentAlignment = Alignment.Center,
        ) { Mono(name.take(1), 20, color = Ink.Paper, tracking = 0, bold = true) }
        Mono(name, 20, color = if (active) Ink.Bg else Ink.Grey)
    }
}

@Composable
private fun GearButton(modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) { focusLog("gear"); onFocus() } }
    Box(
        modifier
            .size(70.px)
            .clip(CircleShape)
            .background(if (focused) Ink.Paper else Ink.PillGroup)
            .border(if (focused) 4.px else 1.px, if (focused) Ink.Accent else Ink.PillLine, CircleShape)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.ic_gear),
            contentDescription = "Settings",
            modifier = Modifier.size(30.px),
            colorFilter = ColorFilter.tint(if (focused) Ink.Bg else Ink.Paper),
        )
    }
}

/** A dock app: the app's real icon in the round mask. Focus = selected: scale 1.14, red ring, name shown. */
@Composable
private fun DockApp(
    app: LaunchableApp,
    modifier: Modifier,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onDown: () -> Unit,
    onRight: (() -> Unit)? = null,
    onLeft: (() -> Unit)? = null,
    onHold: () -> Unit = {},
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) { focusLog("dock ${app.label}"); onFocus() } }
    val scale by animateFloatAsState(if (focused) 1.18f else 1f, tween(180), label = "dockScale")
    // Icons stay round; the focused one gets a white edge and a soft accent glow that follow the circle.
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(220), label = "dockGlow")
    val shape = RoundedCornerShape(percent = 50)
    val roundTile = LocalIconStyle.current == "disc" && app.tile != null
    Column(
        Modifier.width(128.px),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.px),
    ) {
        Box(
            modifier
                .size(112.px)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .focusGlow(glow, shape)
                // No outline at rest; a white edge only on the focused app.
                .then(if (focused) Modifier.border(3.px, Ink.Paper, shape) else Modifier)
                .onPreviewKeyEvent { e ->
                    when {
                        e.type != KeyEventType.KeyDown -> false
                        e.key == Key.DirectionDown -> { onDown(); true }
                        e.key == Key.DirectionRight && onRight != null -> { onRight(); true }
                        e.key == Key.DirectionLeft && onLeft != null -> { onLeft(); true }
                        else -> false
                    }
                }
                .onLongOk(onHold)
                .clickable(interactionSource = source, indication = null, onClick = onClick)
                .padding(if (focused) 3.px else 0.px)
                // A ready-made round picture already has a smooth edge: clipping it again, over a dark
                // disc, left a jagged dark rim. Only drawn icons get the disc.
                .softCircle()
                .then(if (roundTile) Modifier else Modifier.background(iconBackground(false), shape)),
        ) {
            AppIcon(app, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(14.px))
        Mono(
            app.label,
            15,
            modifier = Modifier.wrapContentWidth(unbounded = true),
            color = if (focused) Ink.Paper else Color.Transparent,
            tracking = 1.5,
        )
        Box(Modifier.size(6.px).clip(CircleShape).background(if (focused) Ink.Paper else Color.Transparent))
    }
}

/**
 * The glass dock bar behind the icons, in the manner of Apple's: a pill whose ends follow the round icons
 * (the same padding all round, so its corners are concentric with theirs), the wallpaper behind it heavily
 * blurred with a little more colour, a faint even tint, a hairline that catches the light along the top
 * and fades towards the bottom, and a soft shadow outside it only. The blurred wallpaper comes from a still
 * snapshot ([wall]) lined up with the real one. Blur needs Android 12; on Android 11 the bar is tint only.
 */
private fun Modifier.dockBar(wall: ImageBitmap?, blur: GraphicsLayer, wallTopLeft: State<Offset>): Modifier = composed {
    val unit = LocalUnit.current
    val density = LocalDensity.current
    var myTopLeft by remember { mutableStateOf(Offset.Zero) }
    onGloballyPositioned { myTopLeft = it.positionInRoot() }.drawBehind {
        fun px(v: Float) = with(density) { (v * unit).dp.toPx() }
        val pad = px(20f)                       // glass around each 112 px icon
        val side = px(DOCK_SLOT_EDGE)           // each dock slot is a little wider than its icon
        val top = -pad
        val bottom = px(112f) + pad
        val left = side - pad
        val right = size.width - side + pad
        val r = CornerRadius((bottom - top) / 2)   // a pill: its ends are concentric with the icons
        val barSize = Size(right - left, bottom - top)
        val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, right, bottom, r)) }
        // A soft shadow under the bar, outside it only, so the glass itself stays clear.
        clipPath(shape, ClipOp.Difference) {
            drawIntoCanvas { canvas ->
                val paint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.argb(70, 0, 0, 0)
                    maskFilter = android.graphics.BlurMaskFilter(px(28f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                }
                canvas.nativeCanvas.drawRoundRect(left, top + px(10f), right, bottom + px(10f), r.x, r.y, paint)
            }
        }
        // The wallpaper right behind the bar, frosted: soft, but its shapes and light still show through.
        if (wall != null) {
            val radius = px(14f)
            blur.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
            blur.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.35f) })
            blur.record(androidx.compose.ui.unit.IntSize(wall.width, wall.height)) { drawImage(wall) }
            val shift = wallTopLeft.value - myTopLeft
            clipPath(shape) { translate(shift.x, shift.y) { drawLayer(blur) } }
        }
        // A faint, even lift (more on Android 11, which has no blur).
        drawRoundRect(Color.White.copy(alpha = if (wall != null) .10f else .16f), topLeft = Offset(left, top), size = barSize, cornerRadius = r)
        // The hairline: bright along the top, almost gone at the bottom.
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = .45f), Color.White.copy(alpha = .10f), Color.White.copy(alpha = .05f)), startY = top, endY = bottom),
            topLeft = Offset(left + .5f, top + .5f), size = Size(barSize.width - 1f, barSize.height - 1f), cornerRadius = r,
            style = Stroke(width = px(1.2f)),
        )
    }
}

/**
 * A title reduced for telling cards apart: case, punctuation, bracketed tags ("[Ultra HD]") and a trailing
 * season or series ("- Season 4", ": Series 2", "S4") left out. Prime Video's page names a show "Invincible -
 * Season 4" while its own continue row says "Invincible"; without this both showed (6 December).
 */
internal fun sameTitle(title: String): String {
    fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val short = title
        .replace(Regex("""\s*[\[(][^\])]*[\])]"""), "")
        .replace(Regex("""(?<=\S)[\s:\-–—,.]+(?:season|series)\s*\d+\b.*$|(?<=\S)[\s:\-–—,.]+S\d+(?:\s*E\d+)?\b.*$""", RegexOption.IGNORE_CASE), "")
    // A title that is only a season ("Series 7 Killers" keeps its words) falls back to the whole title.
    return key(short).ifEmpty { key(title) }
}

/** How much wider each dock slot is than its icon, on each side ((128 - 112) / 2). */
private const val DOCK_SLOT_EDGE = 8f

/**
 * Draws round icons with a soft edge (about 1.5 screen pixels) instead of a hard clip: the TV scales
 * Ridge's 1080p picture up to 4K, and a hard one-pixel edge shows as steps around every circle.
 */
private fun Modifier.softCircle(): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val radius = size.minDimension / 2
            val feather = 1.5f
            // Over the whole square: everything outside the circle must go too, not only inside it.
            drawRect(
                Brush.radialGradient(
                    0f to Color.Black, ((radius - feather) / radius).coerceIn(0f, 1f) to Color.Black, 1f to Color.Transparent,
                    center = center, radius = radius,
                ),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
            )
        }

/**
 * A soft glow around the focused (round) dock app, fading in with [amount]. Drawn as radial gradients that
 * follow a Gaussian blur's fall-off outside the circle: a blur mask filter looked the same but was redrawn
 * at 4K on every frame of the focus animation and halved the dock's frame rate (6 December).
 */
@Suppress("UNUSED_PARAMETER")
private fun Modifier.focusGlow(amount: Float, shape: RoundedCornerShape): Modifier = composed {
    val unit = LocalUnit.current
    val density = LocalDensity.current
    val accent = Ink.Accent
    drawBehind {
        if (amount <= 0f) return@drawBehind
        val r = size.minDimension / 2
        // Refined, not neon: a faint wide halo that is mostly white with a hint of the accent, then a soft
        // white light hugging the edge.
        val tinted = androidx.compose.ui.graphics.lerp(accent, Color.White, .6f)
        for ((blurDp, colour) in listOf(40f to tinted.copy(alpha = .38f), 12f to Color.White.copy(alpha = .30f))) {
            val b = with(density) { (blurDp * unit).dp.toPx() }
            val outer = r + 1.75f * b
            fun at(d: Float) = (r + d * b) / outer
            val c = colour.copy(alpha = colour.alpha * amount)
            fun a(k: Float) = c.copy(alpha = c.alpha * k)
            drawCircle(
                Brush.radialGradient(
                    0f to Color.Transparent, (r - 0.5f) / outer to Color.Transparent,
                    at(0f) to a(.5f), at(.29f) to a(.31f), at(.58f) to a(.16f), at(1.16f) to a(.023f), 1f to Color.Transparent,
                    center = center, radius = outer,
                ),
                radius = outer,
            )
        }
    }
}

@Composable
private fun Hint(up: Boolean, text: String) {
    val shape = RoundedCornerShape(percent = 50)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(320.px).height(1.px).background(Ink.LineSoft))
        Row(
            Modifier
                .padding(horizontal = 18.px)
                .height(48.px)
                .clip(shape)
                .background(Color(0x330A0A0A))
                .border(1.px, Ink.LineSoft, shape)
                .padding(horizontal = 22.px),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.px),
        ) {
            Chevron(up, Modifier.size(18.px))
            Mono(text, 17, color = Ink.Grey)
        }
        Box(Modifier.width(320.px).height(1.px).background(Ink.LineSoft))
    }
}

@Composable
private fun Chevron(up: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val s = size.width / 24f
        val p = Path().apply {
            if (up) { moveTo(6 * s, 15 * s); lineTo(12 * s, 9 * s); lineTo(18 * s, 15 * s) }
            else { moveTo(6 * s, 9 * s); lineTo(12 * s, 15 * s); lineTo(18 * s, 9 * s) }
        }
        drawPath(p, Ink.Accent, style = Stroke(width = 2.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Keep watching: up to 8 cards, four on screen, scrolling sideways with focus from the active profile's history, newest first. */
@Composable
private fun Shelf(
    modifier: Modifier,
    title: String,
    scope: String,
    who: String,
    cards: List<ShelfCard>,
    appsByPkg: Map<String, LaunchableApp>,
    emptyText: String,
    firstCard: FocusRequester,
) {
    Column(
        modifier
            .fillMaxWidth()
            .height(480.px)
            .background(Ink.Bg)
            .padding(start = 96.px, end = 96.px, top = 40.px, bottom = 56.px),
        verticalArrangement = Arrangement.spacedBy(28.px),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.px)) {
            Mono(title, 26, bold = true)
            Box(Modifier.clip(RoundedCornerShape(16.px)).background(Ink.Paper).padding(horizontal = 14.px, vertical = 6.px)) {
                Mono(scope, 18, color = Ink.Bg)
            }
            Spacer(Modifier.weight(1f))
            Mono("Watching as $who", 18, color = Ink.Muted)
        }
        if (cards.isEmpty()) {
            val dash = with(LocalDensity.current) { 8.px.toPx() }
            val stroke = with(LocalDensity.current) { 1.px.toPx().coerceAtLeast(1f) }
            val radius = with(LocalDensity.current) { 20.px.toPx() }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(233.px)
                    .drawBehind {
                        drawRoundRect(
                            color = Color(0x33FFFFFF),
                            cornerRadius = CornerRadius(radius),
                            style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Mono(emptyText, 18, color = Ink.Muted)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(24.px),
            ) {
                cards.forEachIndexed { i, card ->
                    key(card.key) { HistoryCard(
                        card = card,
                        app = appsByPkg[card.packageName],
                        modifier = if (i == 0) Modifier.focusRequester(firstCard) else Modifier,
                        onClick = card.open,
                    ) }
                }
            }
        }
    }
}

/** "just now", "12 min ago", "3 h ago", "yesterday", "4 days ago". */
private fun ago(at: Long): String {
    val mins = ((System.currentTimeMillis() - at) / 60_000).coerceAtLeast(0)
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "$mins min ago"
        mins < 24 * 60 -> "${mins / 60} h ago"
        mins < 48 * 60 -> "yesterday"
        else -> "${mins / (24 * 60)} days ago"
    }
}

/** "S4 E7 · 24 min left · ends 21:27", from what the app told us. */
private fun metaLine(item: HistoryItem, now: LocalDateTime, clock24: Boolean): String {
    val parts = mutableListOf<String>()
    item.subtitle?.let { parts += it }
    if (item.durationMs > 0) {
        val leftMs = (item.durationMs - item.positionMs).coerceAtLeast(0)
        val mins = (leftMs / 60_000).toInt()
        parts += when {
            item.positionMs < 30_000 -> "from the start"
            mins >= 60 -> "${mins / 60} h ${mins % 60} min left"
            else -> "${mins.coerceAtLeast(1)} min left"
        }
        if (item.positionMs >= 30_000) parts += "ends " + formatTime(now.plusSeconds(leftMs / 1000), clock24)
    }
    return parts.joinToString(" · ")
}

@Composable
private fun HistoryCard(card: ShelfCard, app: LaunchableApp?, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) focusLog("card ${card.title}") }
    val art by produceState(card.artPath?.let { CardArt.cached(it) }, card.artPath) {
        if (value == null) value = card.artPath?.let { path -> withContext(Dispatchers.IO) { CardArt.load(path) } }
    }
    val shape = RoundedCornerShape(20.px)
    Column(
        modifier.width(414.px).onLongOk(card.remove).clickable(interactionSource = source, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(14.px),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(233.px)
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xFF3B3B3D), Color(0xFF161617))))
                .then(if (focused) Modifier.border(4.px, Ink.Paper, shape) else Modifier),
        ) {
            val a = art
            if (a != null) {
                // Upright posters (from apps' rows) are shown whole on the card's dark background.
                Image(a, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = if (a.height > a.width) ContentScale.Fit else ContentScale.Crop)
                // Keeps the app name and progress bar readable on bright artwork.
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x55000000), Color.Transparent, Color(0x99000000)))))
            } else if (app != null) {
                AppIcon(app, Modifier.align(Alignment.Center).size(96.px).clip(CircleShape))
            }
            Mono(app?.label ?: "", 14, Modifier.align(Alignment.TopEnd).padding(top = 18.px, end = 18.px), color = Color(0xBFFFFFFF), tracking = 1.5)
            card.badge?.let { badge ->
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 18.px, start = 18.px)
                        .clip(RoundedCornerShape(14.px))
                        .background(Ink.Accent)
                        .padding(horizontal = 12.px, vertical = 5.px),
                ) { Mono(badge, 14, color = Ink.Bg, tracking = 1.5, bold = true) }
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(20.px)
                    .fillMaxWidth()
                    .height(4.px)
                    .clip(RoundedCornerShape(2.px))
                    .background(Color(0x33FFFFFF)),
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(card.progress).background(Ink.Accent))
            }
        }
        Sans(card.title, 26)
        Mono(card.meta, 16, Modifier.fillMaxWidth(), color = Ink.Muted, tracking = 1, ellipsis = true)
    }
}

/** One card on the Keep watching shelf: something part-watched, or the next episode of something finished. */
class ShelfCard(
    val key: String,
    val packageName: String,
    val title: String,
    val meta: String,
    val artPath: String?,
    val progress: Float,
    val badge: String?,
    val updatedAt: Long,
    val open: () -> Unit,
    /** Long-press OK: take the card off the shelf. */
    val remove: () -> Unit,
)

/** The hint under the dock. Reads the selection itself, so a dock move only redraws this line. */
@Composable
private fun DockHint(selected: State<String?>, dock: List<LaunchableApp>, shelf: Boolean, library: Boolean) {
    val app = dock.firstOrNull { it.packageName == selected.value }
    // On the last app, Right opens every installed app; on the first, Left opens the Library. Say so there.
    val more = when {
        app != null && app == dock.lastOrNull() -> " · Right for all apps"
        library && app != null && app == dock.firstOrNull() -> " · Left for library"
        else -> ""
    }
    Hint(up = shelf, text = if (shelf) "Back to home" else "${shelfWord(app)} · ${app?.label ?: "all apps"}$more")
}

/** Works out the shelf's cards for the selected app (or all non-music apps) and draws the shelf. */
@Composable
private fun ShelfArea(
    modifier: Modifier,
    visible: () -> Boolean,
    selected: State<String?>,
    dock: List<LaunchableApp>,
    apps: List<LaunchableApp>,
    history: List<HistoryItem>,
    upNext: List<UpNextItem>,
    suggestions: List<app.ridge.launcher.data.Suggestion>,
    onOpenSuggestion: (app.ridge.launcher.data.Suggestion) -> Unit,
    artFallback: Map<String, String>,
    now: LocalDateTime,
    settings: LauncherSettings,
    mediaAccess: Boolean,
    firstCard: FocusRequester,
    onResume: (HistoryItem) -> Unit,
    onOpenUpNext: (UpNextItem) -> Unit,
    onRemoveCard: (packageName: String, title: String) -> Unit,
) {
    // Hidden below the screen most of the time: building 8 cards on every dock move made moving slow.
    val show by remember { derivedStateOf(visible) }
    if (!show) return
    val selectedApp = dock.firstOrNull { it.packageName == selected.value }
    val music = remember(apps) { apps.filter { it.isMusic }.map { it.packageName }.toSet() }
    val appsByPkg = remember(apps) { apps.associateBy { it.packageName } }
    val shows = { pkg: String ->
        pkg !in settings.hiddenApps && (if (selectedApp != null) pkg == selectedApp.packageName else pkg !in music)
    }
    // What apps post to Android TV themselves: "continue" rows (part-watched, from the app) and suggestions.
    val continuing = suggestions.filter { it.kind == app.ridge.launcher.data.Suggestion.Kind.Continue && shows(it.packageName) }
    // Dock apps that have never told Ridge what they play (and post no continue row) get a plain "opened" card.
    val watched = remember(history, suggestions) {
        history.filter { !it.isOpened }.map { it.packageName }.toSet() + continuing.map { it.packageName }
    }
    val dockPkgs = remember(dock) { dock.map { it.packageName }.toSet() }
    val cards = (
        history.filter { it.isOpened && it.packageName in dockPkgs && it.packageName !in watched && shows(it.packageName) }.map { item ->
            ShelfCard(
                key = "o/${item.packageName}",
                packageName = item.packageName,
                title = appsByPkg[item.packageName]?.label ?: item.packageName,
                meta = "Opened " + ago(item.updatedAt) + " · carry on in the app",
                artPath = null,
                progress = 0f,
                badge = null,
                updatedAt = item.updatedAt,
                open = { onResume(item) },
                remove = { onRemoveCard(item.packageName, item.title) },
            )
        } +
        history.filter { !it.isOpened && !it.finished && shows(it.packageName) }.map { item ->
            ShelfCard(
                key = "h/${item.packageName}/${item.title}",
                packageName = item.packageName,
                title = item.title,
                meta = metaLine(item, now, settings.clock24),
                artPath = item.artPath ?: artFallback[item.title],
                progress = item.progress,
                badge = null,
                updatedAt = item.updatedAt,
                open = { onResume(item) },
                remove = { onRemoveCard(item.packageName, item.title) },
            )
        } + upNext.filter { shows(it.packageName) }.map { next ->
            ShelfCard(
                key = "u/${next.packageName}/${next.show}",
                packageName = next.packageName,
                title = next.show,
                meta = next.label,
                artPath = next.artPath,
                progress = 0f,
                badge = "Up next",
                updatedAt = next.updatedAt,
                open = { onOpenUpNext(next) },
                // The Up next card comes from the finished episode; removing that drops the card.
                remove = { onRemoveCard(next.packageName, next.show) },
            )
        }
    ).sortedByDescending { it.updatedAt }
    // The apps' own continue rows come after Ridge's own history (skipping anything Ridge already has);
    // with an app selected, its suggestions follow ("For you", its playlists).
    // Same show, slightly different names ("The Body" / "THE BODY:", "Invincible - Season 4" / "Invincible")
    // count as the same card.
    fun same(title: String) = sameTitle(title)
    val known = cards.map { it.packageName to same(it.title) }.toMutableSet()
    fun card(s: app.ridge.launcher.data.Suggestion, meta: String) = ShelfCard(
        key = "s/${s.source}/${s.kind}/${s.title}",
        packageName = s.packageName,
        title = s.title,
        meta = meta,
        artPath = s.wideArt ?: s.art,
        progress = s.progress,
        badge = null,
        updatedAt = 0L,
        open = { onOpenSuggestion(s) },
        remove = {},   // the app's own row: it decides what's on it
    )
    val fromApps = (continuing.map { it to it.detail.ifBlank { "Continue watching" } } +
        (if (selectedApp == null) emptyList() else suggestions
            .filter { it.packageName == selectedApp.packageName && it.kind != app.ridge.launcher.data.Suggestion.Kind.Continue }
            .map { it to it.list.ifBlank { "For you" } }))
        .filter { (s, _) -> known.add(s.packageName to same(s.title)) }   // also drops repeats between the app's rows
        .map { (s, meta) -> card(s, meta) }
    val allCards = (cards.take(8) + fromApps).distinctBy { it.key }.take(12)
    Shelf(
        modifier = modifier,
        title = shelfWord(selectedApp),
        scope = selectedApp?.let { "In ${it.label}" } ?: "All apps",
        who = settings.activeProfile.name,
        cards = allCards,
        appsByPkg = appsByPkg,
        emptyText = when {
            !mediaAccess -> "Keep watching needs media access. Turn it on in Settings › Keep watching."
            selectedApp != null -> "Nothing from ${selectedApp.label} yet for ${settings.activeProfile.name}."
            else -> "Nothing here yet. What ${settings.activeProfile.name} plays will show up here."
        },
        firstCard = firstCard,
    )
}

/** Decoded card pictures, kept in memory so moving along the dock doesn't reload them from storage. */
/**
 * Keep watching pictures, ready before the shelf opens: Home [preload]s every card's picture in the
 * background (four at a time) as soon as it has the list. Each is decoded straight at card size (big
 * pictures are sampled down while decoding, not after), kept in memory, and a picture from the web is also
 * kept on disk at card size, so after a restart it's there without the network.
 */
internal object CardArt {
    private const val WIDTH = 640
    private val cache = object : android.util.LruCache<String, ImageBitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
    private val pending = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile var dir: java.io.File? = null

    fun cached(path: String): ImageBitmap? = cache.get(path)

    fun load(path: String): ImageBitmap? = cache.get(path)
        ?: runCatching { if (path.startsWith("https://")) web(path) else sampled(java.io.File(path).readBytes()) }
            .getOrNull()?.asImageBitmap()?.also { cache.put(path, it) }

    /** Starts loading pictures that aren't in memory yet, in the background. */
    fun preload(paths: List<String>) {
        paths.distinct().filter { cache.get(it) == null && pending.add(it) }.forEach { path ->
            pool.execute { try { load(path) } finally { pending.remove(path) } }
        }
    }

    /** A web picture: from the disk copy if there is one, else downloaded, sized and saved. */
    private fun web(url: String): android.graphics.Bitmap? {
        val file = dir?.let { java.io.File(it, sha1(url) + ".jpg") }
        if (file != null && file.exists()) sampled(file.readBytes())?.let { return it }
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        val bytes = try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
        val b = sampled(bytes) ?: return null
        if (file != null) runCatching {
            file.parentFile?.mkdirs()
            val tmp = java.io.File(file.path + ".tmp")
            tmp.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            tmp.renameTo(file)
        }
        return b
    }

    /** Decodes at about card width: sampled down while decoding, then scaled to [WIDTH] if still wider. */
    private fun sampled(bytes: ByteArray): android.graphics.Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= WIDTH) sample *= 2
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return if (b.width > WIDTH) android.graphics.Bitmap.createScaledBitmap(b, WIDTH, (b.height * WIDTH.toFloat() / b.width).toInt().coerceAtLeast(1), true) else b
    }

    private fun sha1(s: String) = java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
