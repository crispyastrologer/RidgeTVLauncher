@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.ridge.launcher.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ridge.launcher.data.DeviceCode
import app.ridge.launcher.data.LaunchableApp
import app.ridge.launcher.data.LauncherSettings
import app.ridge.launcher.data.Tmdb
import app.ridge.launcher.data.TmdbInfo
import app.ridge.launcher.data.Trakt
import app.ridge.launcher.data.TraktList
import app.ridge.launcher.data.TraktTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val STREMIO = "com.stremio.one"

/** What the Library last showed per profile, so it opens at once and refreshes behind (Trakt keeps a copy on disk too). */
private object LibraryCache {
    val lists = HashMap<String, List<TraktList>>()
    val items = HashMap<String, List<TraktTitle>>()
}

fun watchCountry(settings: LauncherSettings): String =
    settings.watchCountry ?: Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"

/**
 * The Trakt library, opened with Left on the dock's first app. Lists on the left, posters on the right;
 * OK on a poster shows where to watch it. A profile that hasn't connected Trakt sees the Connect panel.
 */
@Composable
fun LibraryScreen(settings: LauncherSettings, apps: List<LaunchableApp>, onLaunch: (String) -> Unit, onClose: () -> Unit) {
    val profile = settings.profiles.firstOrNull { it.id == settings.activeProfileId } ?: settings.profiles.first()
    val accounts by Trakt.accounts.collectAsStateWithLifecycle()
    val account = accounts[profile.id]

    // Home stays composed underneath: keep focus inside the Library, or a move with nowhere to go
    // (Down onto a filtered-out poster) landed on the dock behind it.
    Box(Modifier.fillMaxSize().background(Ink.Bg).focusProperties { exit = { FocusRequester.Cancel } }.focusGroup()) {
        DotGrid()
        if (account == null) {
            BackHandler { onClose() }
            Column(Modifier.padding(start = 96.px, top = 64.px)) {
                Kicker("Library", profile.name)
                Spacer(Modifier.height(64.px))
                ConnectPanel(profile.id, onCancel = onClose)
            }
        } else {
            LibraryBody(profile.id, profile.name, account.username, settings, apps, onLaunch, onClose)
        }
    }
}

@Composable
private fun Kicker(title: String, sub: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.px)) {
        Box(Modifier.size(10.px).clip(CircleShape).background(Ink.Accent))
        Mono(title, 22)
        Mono("· $sub", 22, color = Ink.Muted)
    }
}

/**
 * Trakt's device sign-in: a code to type at trakt.tv/activate, checked every few seconds until it's
 * entered or runs out. Used by the Library and by Settings › Library.
 */
@Composable
fun ConnectPanel(profileId: String, onCancel: () -> Unit, focusFirst: Boolean = true) {
    var attempt by remember { mutableIntStateOf(0) }
    var code by remember { mutableStateOf<DeviceCode?>(null) }
    var status by remember { mutableStateOf("Asking Trakt for a code") }
    val newCode = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focusFirst) { withFrameNanos { }; runCatching { newCode.requestFocus() } } }
    LaunchedEffect(attempt) {
        code = null; status = "Asking Trakt for a code"
        val c = withContext(Dispatchers.IO) { runCatching { Trakt.deviceCode() }.getOrNull() }
        if (c == null) { status = "Couldn't reach Trakt · try a new code"; return@LaunchedEffect }
        code = c; status = "Waiting for Trakt · the code works for ${((c.expiresAt - System.currentTimeMillis()) / 60000).coerceAtLeast(1)} minutes"
        while (System.currentTimeMillis() < c.expiresAt) {
            delay(c.intervalMs)
            when (withContext(Dispatchers.IO) { runCatching { Trakt.poll(profileId, c) }.getOrDefault(Trakt.Poll.Waiting) }) {
                is Trakt.Poll.Done -> return@LaunchedEffect
                Trakt.Poll.Expired -> break
                Trakt.Poll.Denied -> { status = "Declined on Trakt · try a new code"; return@LaunchedEffect }
                Trakt.Poll.Waiting -> {}
            }
        }
        status = "The code ran out · try a new code"
    }
    Column {
        Sans("Connect Trakt", 52)
        Spacer(Modifier.height(12.px))
        Mono("Your watchlist, your lists and what to watch next, on the TV.", 17, color = Ink.Muted, tracking = 1.5)
        Spacer(Modifier.height(40.px))
        Mono("1 · On your phone go to ${code?.url?.removePrefix("https://") ?: "trakt.tv/activate"}", 22, color = Ink.Grey, tracking = 1.5)
        Spacer(Modifier.height(14.px))
        Mono("2 · Sign in and enter this code", 22, color = Ink.Grey, tracking = 1.5)
        Spacer(Modifier.height(40.px))
        BasicText(
            code?.userCode ?: "········",
            style = TextStyle(fontFamily = Doto, fontWeight = FontWeight.Black, fontSize = 150.tx, letterSpacing = 6.tx, color = Ink.Paper),
        )
        Spacer(Modifier.height(30.px))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.px)) {
            Box(Modifier.size(12.px).clip(CircleShape).background(Ink.Accent))
            Mono(status, 17, color = Ink.Muted)
        }
        Spacer(Modifier.height(44.px))
        Row(horizontalArrangement = Arrangement.spacedBy(16.px)) {
            Pill("New code", on = true, modifier = Modifier.focusRequester(newCode), onClick = { attempt++ })
            Pill("Not now", onClick = onCancel)
        }
    }
}

@Composable
private fun LibraryBody(
    profileId: String,
    profileName: String,
    username: String,
    settings: LauncherSettings,
    apps: List<LaunchableApp>,
    onLaunch: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val country = watchCountry(settings)
    val hasStremio = apps.any { it.packageName == STREMIO }
    var lists by remember { mutableStateOf(LibraryCache.lists[profileId] ?: Trakt.savedLists(profileId)) }
    var listKey by remember { mutableStateOf("upnext") }
    var items by remember(listKey) { mutableStateOf(LibraryCache.items["$profileId/$listKey"] ?: Trakt.savedItems(profileId, listKey)) }
    var failed by remember(listKey) { mutableStateOf(false) }
    val info = remember { mutableStateMapOf<Long, TmdbInfo>() }
    var kind by remember { mutableStateOf("all") }
    var onMyApps by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<TraktTitle?>(null) }
    val firstList = remember { FocusRequester() }
    val gridFocus = remember { FocusRequester() }

    LaunchedEffect(profileId) {
        withFrameNanos { }; runCatching { firstList.requestFocus() }
        val fresh = withContext(Dispatchers.IO) { runCatching { Trakt.lists(profileId) }.getOrDefault(emptyList()) }
        if (fresh.isNotEmpty()) { lists = fresh; LibraryCache.lists[profileId] = fresh }
    }
    LaunchedEffect(profileId, listKey, lists) {
        val list = lists.firstOrNull { it.key == listKey } ?: TraktList(listKey, "Watchlist", -1, null, null, "")
        val fresh = withContext(Dispatchers.IO) { Trakt.items(profileId, list) }
        if (fresh != null) { items = fresh; LibraryCache.items["$profileId/$listKey"] = fresh } else if (items == null) failed = true
    }
    // Posters and where-to-watch, six at a time.
    LaunchedEffect(items, country) {
        val todo = items.orEmpty().filter { it.tmdb != null && it.traktId !in info }
        todo.forEach { t -> Tmdb.cached(t.type, t.tmdb!!, country)?.let { info[t.traktId] = it } }
        withContext(Dispatchers.IO) {
            todo.filter { it.traktId !in info }.chunked(6).forEach { chunk ->
                chunk.map { t -> async { t to runCatching { Tmdb.info(context, t.type, t.tmdb!!, country) }.getOrNull() } }.awaitAll()
                    .forEach { (t, i) -> if (i != null) info[t.traktId] = i }
            }
        }
    }

    val shown = items.orEmpty().filter { t ->
        (kind == "all" || (kind == "movie") == (t.type == "movie")) &&
            (!onMyApps || info[t.traktId]?.let { Tmdb.installedApps(it.providers, apps).isNotEmpty() } != false)
    }

    BackHandler(open == null) { onClose() }

    Box(Modifier.fillMaxSize()) {
        // Left: the lists.
        Column(Modifier.padding(start = 96.px, top = 64.px).width(400.px).fillMaxHeight()) {
            // The column is narrow: the profile only. Settings › Library shows the Trakt username.
            Kicker("Library", profileName)
            Spacer(Modifier.height(40.px))
            Column(
                Modifier.verticalScroll(rememberScrollState()).focusRestorer().focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.px),
            ) {
                val all = lists.ifEmpty { listOf(TraktList("upnext", "Keep watching", -1, null, null, ""), TraktList("watchlist", "Watchlist", -1, null, null, "")) }
                var lastGroup = ""
                all.forEachIndexed { i, l ->
                    if (l.group.isNotEmpty() && l.group != lastGroup) {
                        lastGroup = l.group
                        Mono(l.group, 15, color = Ink.Muted, modifier = Modifier.padding(start = 30.px, top = 18.px, bottom = 4.px))
                    }
                    ListItem(
                        l, current = l.key == listKey,
                        // Right from a list goes to the posters, not the filters above them.
                        modifier = (if (i == 0) Modifier.focusRequester(firstList) else Modifier).focusProperties { right = gridFocus },
                        onFocus = { if (listKey != l.key) listKey = l.key },
                        onClick = { runCatching { gridFocus.requestFocus() } },
                    )
                }
            }
        }
        Box(Modifier.padding(start = 552.px, top = 64.px, bottom = 64.px).width(1.px).fillMaxHeight().background(Color(0x1AFFFFFF)))
        // Right: filters and posters.
        Column(Modifier.padding(start = 616.px, end = 96.px, top = 58.px).fillMaxSize()) {
            Sans(lists.firstOrNull { it.key == listKey }?.name ?: if (listKey == "upnext") "Keep watching" else "Watchlist", 52)
            Spacer(Modifier.height(12.px))
            val desc = when {
                failed -> "Couldn't reach Trakt. Check the TV's connection."
                items == null -> "Loading from Trakt…"
                shown.isEmpty() -> "Nothing here" + if (onMyApps) " on your apps." else "."
                listKey == "upnext" -> "What you paused, and the next episode of shows you're watching. OK shows where to watch it."
                else -> "${shown.size} titles, newest first. OK shows where to watch it."
            }
            Mono(desc, 17, color = Ink.Muted, tracking = 1.5)
            Spacer(Modifier.height(30.px))
            Row(Modifier.focusProperties { down = gridFocus }.focusGroup(), horizontalArrangement = Arrangement.spacedBy(14.px), verticalAlignment = Alignment.CenterVertically) {
                Pill("All", on = kind == "all", onClick = { kind = "all" })
                Pill("Films", on = kind == "movie", onClick = { kind = "movie" })
                Pill("Shows", on = kind == "show", onClick = { kind = "show" })
                Spacer(Modifier.width(22.px))
                Pill("On my apps", on = onMyApps, onClick = { onMyApps = !onMyApps })
            }
            Spacer(Modifier.height(20.px))
            // A new list or filter starts the grid afresh, so it never restores focus to a poster that's gone.
            key(listKey, kind, onMyApps) {
                val wide = listKey == "upnext"
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (wide) 3 else 6),
                    modifier = Modifier.fillMaxWidth().focusRequester(gridFocus).focusRestorer(),
                    contentPadding = PaddingValues(top = 16.px, bottom = 120.px, start = 8.px, end = 8.px),
                    verticalArrangement = Arrangement.spacedBy(30.px),
                    horizontalArrangement = Arrangement.spacedBy(24.px),
                ) {
                    itemsIndexed(shown, key = { _, t -> t.type + t.traktId }) { _, t ->
                        val i = info[t.traktId]
                        val carriers = i?.let { Tmdb.installedApps(it.providers, apps) }.orEmpty()
                        if (wide) WideCard(t, t.still ?: i?.backdrop, carriers, onClick = { open = t })
                        else Poster(t, i, carriers, onClick = { open = t })
                    }
                }
            }
        }
        open?.let { t ->
            Detail(
                t, info[t.traktId], apps, hasStremio,
                inWatchlist = listKey == "watchlist",
                onOpen = { pkg -> openTitle(context, pkg, t, onLaunch) },
                onRemove = {
                    open = null
                    scope.launch {
                        if (withContext(Dispatchers.IO) { Trakt.removeFromWatchlist(profileId, t) }) {
                            items = items?.minus(t); items?.let { LibraryCache.items["$profileId/watchlist"] = it }
                        }
                    }
                },
                onClose = { open = null },
            )
        }
    }
}

@Composable
private fun ListItem(list: TraktList, current: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocus() }
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier.fillMaxWidth().height(72.px).clip(shape)
            .background(when { focused -> Ink.Paper; current -> Color(0x14FFFFFF); else -> Color.Transparent })
            .then(if (focused) Modifier.border(4.px, Ink.Accent, shape) else Modifier)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 30.px),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mono(list.name, 22, color = when { focused -> Ink.Bg; current -> Ink.Paper; else -> Ink.Grey }, ellipsis = true, modifier = Modifier.weight(1f))
        if (list.count >= 0) Mono("${list.count}", 17, color = if (focused) Color(0xFF555555) else Ink.Muted)
    }
}

@Composable
private fun Poster(t: TraktTitle, info: TmdbInfo?, carriers: List<LaunchableApp>, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, tween(160), label = "poster")
    val shape = RoundedCornerShape(16.px)
    Column(
        Modifier.zIndex(if (focused) 1f else 0f).clickable(interactionSource = source, indication = null, onClick = onClick),
    ) {
        Box(
            Modifier.width(184.px).height(276.px)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(if (focused) 4.px else 1.px, if (focused) Ink.Paper else Ink.LineSoft, shape)
                .padding(if (focused) 4.px else 1.px)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF2A2B2E), Color(0xFF141416)))),
        ) {
            val art = rememberArt(info?.poster)
            if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else BasicText(
                t.title, Modifier.align(Alignment.BottomStart).padding(14.px), maxLines = 4, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 20.tx, color = Ink.Paper),
            )
            Row(Modifier.align(Alignment.TopEnd).padding(8.px), horizontalArrangement = Arrangement.spacedBy(4.px)) {
                carriers.take(2).forEach { a ->
                    Box(Modifier.size(32.px).clip(CircleShape).border(1.px, Color(0x4DFFFFFF), CircleShape)) {
                        AppIcon(a, Modifier.fillMaxSize())
                    }
                }
            }
        }
        Spacer(Modifier.height(12.px))
        val line = t.next?.let { "S${it.season} E${it.number}" + if (it.aired > 0) " · ${it.watched} of ${it.aired}" else "" }
            ?: listOfNotNull(t.year?.toString(), if (t.type == "show") "Show" else "Film").joinToString(" · ")
        Sans(t.title, 20, color = if (focused) Ink.Paper else Ink.Grey, weight = FontWeight.Medium, modifier = Modifier.width(184.px))
        Spacer(Modifier.height(4.px))
        Mono(line, 14, color = Ink.Muted, tracking = 1.5, ellipsis = true, modifier = Modifier.width(184.px))
    }
}

/** "42% · 1h 5m left", or for a show's next episode "3 of 8 watched · 5 left". */
private fun progressLine(t: TraktTitle): String {
    t.progress?.let { p ->
        val left = t.runtime?.let { ((1 - p) * it).toInt().coerceAtLeast(1) }
        return "${(p * 100).toInt()}%" + (left?.let { " · " + (if (it >= 60) "${it / 60}h ${it % 60}m" else "$it min") + " left" } ?: "")
    }
    val n = t.next ?: return ""
    return if (n.aired > 0) "${n.watched} of ${n.aired} watched · ${n.aired - n.watched} left" else ""
}

/**
 * A Keep watching card, as on trakt.tv: the episode's still (or the film's backdrop), a progress bar along
 * the bottom (how far into a paused title, or through the show), then the show, the episode and what's left.
 */
@Composable
private fun WideCard(t: TraktTitle, picture: String?, carriers: List<LaunchableApp>, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(160), label = "wide")
    val shape = RoundedCornerShape(18.px)
    val bar = t.progress ?: t.next?.takeIf { it.aired > 0 }?.let { it.watched.toFloat() / it.aired }
    Column(Modifier.zIndex(if (focused) 1f else 0f).clickable(interactionSource = source, indication = null, onClick = onClick)) {
        Box(
            Modifier.width(384.px).height(216.px)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .border(if (focused) 4.px else 1.px, if (focused) Ink.Paper else Ink.LineSoft, shape)
                .padding(if (focused) 4.px else 1.px)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0xFF2A2B2E), Color(0xFF141416)))),
        ) {
            val art = rememberArt(picture)
            if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else BasicText(
                t.title, Modifier.align(Alignment.BottomStart).padding(16.px), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 24.tx, color = Ink.Paper),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.6f to Color.Transparent, 1f to Color(0x99000000))))
            if (t.progress != null) {
                Mono("Paused", 13, color = Ink.Paper, modifier = Modifier.align(Alignment.TopStart).padding(12.px)
                    .clip(RoundedCornerShape(percent = 50)).background(Color(0x99000000)).padding(horizontal = 12.px, vertical = 5.px))
            }
            Row(Modifier.align(Alignment.TopEnd).padding(10.px), horizontalArrangement = Arrangement.spacedBy(4.px)) {
                carriers.take(2).forEach { a ->
                    Box(Modifier.size(34.px).clip(CircleShape).border(1.px, Color(0x4DFFFFFF), CircleShape)) { AppIcon(a, Modifier.fillMaxSize()) }
                }
            }
            if (bar != null) {
                Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.px, vertical = 12.px).fillMaxWidth().height(5.px)
                    .clip(RoundedCornerShape(3.px)).background(Color(0x40FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(bar.coerceIn(.02f, 1f)).background(Ink.Accent))
                }
            }
        }
        Spacer(Modifier.height(12.px))
        Sans(t.title, 22, color = if (focused) Ink.Paper else Ink.Grey, weight = FontWeight.Medium, modifier = Modifier.width(384.px))
        Spacer(Modifier.height(4.px))
        val episode = t.next?.let { n -> "S${n.season} E${n.number}" + if (n.title.isNotBlank()) " · ${n.title}" else "" }
            ?: listOfNotNull(t.year?.toString(), "Film").joinToString(" · ")
        Mono(episode, 15, color = Ink.Grey, tracking = 1.2, ellipsis = true, modifier = Modifier.width(384.px))
        Spacer(Modifier.height(2.px))
        Mono(progressLine(t), 14, color = Ink.Muted, tracking = 1.5, ellipsis = true, modifier = Modifier.width(384.px))
    }
}

@Composable
private fun rememberArt(url: String?) = produceState(url?.let { CardArt.cached(it) }, url) {
    if (value == null && url != null) value = withContext(Dispatchers.IO) { CardArt.load(url) }
}.value

@Composable
private fun Detail(
    t: TraktTitle,
    info: TmdbInfo?,
    apps: List<LaunchableApp>,
    hasStremio: Boolean,
    inWatchlist: Boolean,
    onOpen: (String) -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val first = remember { FocusRequester() }
    LaunchedEffect(t) { withFrameNanos { }; runCatching { first.requestFocus() } }
    val carriers = info?.let { Tmdb.installedApps(it.providers, apps) }.orEmpty().filter { it.packageName != STREMIO }
    val stremio = apps.firstOrNull { it.packageName == STREMIO }?.takeIf { hasStremio && t.imdb != null }
    Box(Modifier.fillMaxSize().background(Ink.Bg)) {
        rememberArt(info?.backdrop)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = .55f) }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xF80A0A0A), .5f to Color(0xE60A0A0A), 1f to Color(0x660A0A0A))))
        DotGrid()
        Column(Modifier.padding(start = 96.px, top = 64.px)) { Kicker("Library", if (t.type == "show") "Show" else "Film") }
        Box(
            Modifier.padding(start = 96.px, top = 150.px).width(360.px).height(540.px).clip(RoundedCornerShape(22.px))
                .border(1.px, Ink.LineSoft, RoundedCornerShape(22.px)).background(Color(0xFF1A1B1D)),
        ) { rememberArt(info?.poster)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        Column(Modifier.padding(start = 520.px, top = 150.px, end = 160.px)) {
            BasicText(
                t.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 64.tx, color = Ink.Paper),
            )
            Spacer(Modifier.height(16.px))
            val meta = listOfNotNull(
                if (t.type == "show") "Show" else "Film", t.year?.toString(),
                t.runtime?.let { if (t.type == "movie") "${it / 60}h ${it % 60}m".removePrefix("0h ") else "$it min episodes" },
                t.genres.take(3).joinToString(", ").takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            Mono(meta, 18, color = Ink.Grey)
            if (t.overview.isNotBlank()) {
                Spacer(Modifier.height(26.px))
                BasicText(
                    t.overview, Modifier.width(1000.px), maxLines = 5, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = Inter, fontSize = 26.tx, lineHeight = 39.tx, color = Ink.Grey),
                )
            }
            t.next?.let { n ->
                Spacer(Modifier.height(30.px))
                Row(
                    Modifier.clip(RoundedCornerShape(24.px)).background(Ink.Glass).border(1.px, Ink.Line, RoundedCornerShape(24.px))
                        .padding(horizontal = 28.px, vertical = 22.px),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.px),
                ) {
                    Mono(if (t.progress != null) "Resume" else "Next", 16, color = Ink.Accent)
                    Sans("S${n.season} E${n.number}" + if (n.title.isNotBlank()) " · ${n.title}" else "", 26, weight = FontWeight.Medium)
                    if (t.progress != null) {
                        Box(Modifier.width(220.px).height(6.px).clip(RoundedCornerShape(3.px)).background(Color(0x2EFFFFFF))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(t.progress).background(Ink.Accent))
                        }
                        Mono("${(t.progress * 100).toInt()}% watched", 15, color = Ink.Muted)
                    } else if (n.aired > 0) {
                        Box(Modifier.width(220.px).height(6.px).clip(RoundedCornerShape(3.px)).background(Color(0x2EFFFFFF))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(n.watched.toFloat() / n.aired).background(Ink.Accent))
                        }
                        Mono("${n.watched} of ${n.aired}", 15, color = Ink.Muted)
                    }
                }
            }
            if (t.next == null && t.progress != null) {
                Spacer(Modifier.height(30.px))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.px)) {
                    Mono("Resume", 16, color = Ink.Accent)
                    Box(Modifier.width(220.px).height(6.px).clip(RoundedCornerShape(3.px)).background(Color(0x2EFFFFFF))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(t.progress).background(Ink.Accent))
                    }
                    Mono(progressLine(t), 15, color = Ink.Muted)
                }
            }
            Spacer(Modifier.height(40.px))
            Mono("Watch in", 16, color = Ink.Muted)
            Spacer(Modifier.height(16.px))
            val buttons = buildList {
                stremio?.let { add(it to (t.next?.let { n -> "Opens S${n.season} E${n.number}" } ?: if (t.type == "movie") "Opens the film" else "Opens the show")) }
                carriers.forEach { add(it to "Opens the app") }
            }
            Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(16.px)) {
                if (buttons.isEmpty()) {
                    Mono(if (info == null) "Checking where it's on…" else "Not on any of your apps in this country", 18, color = Ink.Grey)
                }
                buttons.forEachIndexed { i, (app, what) ->
                    WatchButton(app, what, if (i == 0) Modifier.focusRequester(first) else Modifier) { onOpen(app.packageName) }
                }
            }
            Spacer(Modifier.height(40.px))
            Row(horizontalArrangement = Arrangement.spacedBy(16.px)) {
                if (inWatchlist) Pill("Remove from watchlist", modifier = if (buttons.isEmpty()) Modifier.focusRequester(first) else Modifier, onClick = onRemove)
                Pill("Back", modifier = if (buttons.isEmpty() && !inWatchlist) Modifier.focusRequester(first) else Modifier, onClick = onClose)
            }
        }
    }
}

@Composable
private fun WatchButton(app: LaunchableApp, what: String, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier.height(84.px).clip(shape)
            .background(if (focused) Ink.Paper else Ink.Glass)
            .border(if (focused) 4.px else 1.px, if (focused) Ink.Accent else Ink.Line, shape)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(start = 12.px, end = 30.px),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.px),
    ) {
        Box(Modifier.size(60.px).clip(CircleShape).background(iconBackground(focused))) { AppIcon(app, Modifier.fillMaxSize(), onLight = focused) }
        Column {
            Sans(app.label, 24, color = if (focused) Ink.Bg else Ink.Paper, weight = FontWeight.Medium)
            Mono(what, 14, color = if (focused) Color(0xFF555555) else Ink.Muted, tracking = 1.5)
        }
    }
}

/** Stremio opens the exact film or episode by IMDb id; other apps open at their start. */
private fun openTitle(context: Context, pkg: String, t: TraktTitle, onLaunch: (String) -> Unit) {
    if (pkg == STREMIO && t.imdb != null) {
        val path = when {
            t.type == "movie" -> "movie/${t.imdb}/${t.imdb}"
            t.next != null -> "series/${t.imdb}/${t.imdb}:${t.next.season}:${t.next.number}"
            else -> "series/${t.imdb}"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("stremio:///detail/$path")).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    onLaunch(pkg)
}
