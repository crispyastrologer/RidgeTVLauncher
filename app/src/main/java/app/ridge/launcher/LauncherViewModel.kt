package app.ridge.launcher

import app.ridge.launcher.media.MusicMode
import app.ridge.launcher.home.HomeWatch
import app.ridge.launcher.data.Trakt
import app.ridge.launcher.data.Scrobbler
import app.ridge.launcher.setup.SelfSetup
import app.ridge.launcher.media.NowPlaying
import app.ridge.launcher.data.Suggestion
import app.ridge.launcher.data.Suggestions
import android.app.ActivityOptions
import android.app.Application
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.ridge.launcher.data.Apps
import app.ridge.launcher.data.HistoryItem
import app.ridge.launcher.data.LaunchableApp
import app.ridge.launcher.data.LauncherSettings
import app.ridge.launcher.data.OpenMeteo
import app.ridge.launcher.data.PlaceResult
import app.ridge.launcher.data.RidgeDatabase
import app.ridge.launcher.data.SettingsRepository
import app.ridge.launcher.data.UpNext
import app.ridge.launcher.data.UpNextItem
import kotlinx.coroutines.flow.collectLatest
import app.ridge.launcher.data.WeatherReading
import app.ridge.launcher.media.MediaListener
import app.ridge.launcher.media.Sessions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SettingsRepository(app)
    init {
        Trakt.init(app); Scrobbler.init(app)
    }
    private val history = RidgeDatabase.get(app).history()

    val settings: StateFlow<LauncherSettings?> =
        repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // The Library's Trakt lists, fetched behind the home screen for each profile that comes in, so they're ready.
        viewModelScope.launch(Dispatchers.IO) {
            settings.filterNotNull().map { it.activeProfileId }.distinctUntilChanged().collect { runCatching { Trakt.preload(it) } }
        }
    }

    private val _apps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    val apps: StateFlow<List<LaunchableApp>> = _apps.asStateFlow()

    private val _weather = MutableStateFlow<WeatherReading?>(null)
    val weather: StateFlow<WeatherReading?> = _weather.asStateFlow()

    private val _homeButton = MutableStateFlow(HomeWatch.isOn(app))
    /** Whether the remote's Home button opens Ridge (Settings, TV settings; the walkthrough). */
    val homeButton: StateFlow<Boolean> = _homeButton.asStateFlow()

    private val _mediaAccess = MutableStateFlow(MediaListener.isGranted(app))
    val mediaAccess: StateFlow<Boolean> = _mediaAccess.asStateFlow()

    /** The active profile's history, newest first. */
    val historyItems: StateFlow<List<HistoryItem>> = settings.filterNotNull()
        .map { it.activeProfileId }.distinctUntilChanged()
        .flatMapLatest { history.observe(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _upNext = MutableStateFlow<List<UpNextItem>>(emptyList())
    /** The next episode of anything the active profile finished in the last 30 days (TVmaze). */
    val upNext: StateFlow<List<UpNextItem>> = _upNext.asStateFlow()

    /** What a music app is playing or has paused, for the music card (follows sessions while Ridge is in front). */
    val nowPlaying = NowPlaying(getApplication())

    private val _suggestions = MutableStateFlow<List<Suggestion>>(emptyList())
    /** What apps post to Android TV: their continue-watching rows and suggestions (needs READ_TV_LISTINGS). */
    val suggestions: StateFlow<List<Suggestion>> = _suggestions.asStateFlow()

    private val _artFallback = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Episode pictures for history items whose app sent none (iPlayer), by title. */
    val artFallback: StateFlow<Map<String, String>> = _artFallback.asStateFlow()

    /**
     * Repairs videos that show another video's picture. Before 1.2.1 an app moving on to the next video
     * could send the new title a moment before the new picture, so the new video saved the last one's
     * picture. When two videos of one app share a picture, it belongs to the one that saved it first; the
     * later copies are dropped (the card shows the app until the video plays again and saves its own).
     * Music is left alone: songs from one album share a cover. True when something changed.
     */
    private fun dropBorrowedPictures(items: List<HistoryItem>): Boolean {
        val music = _apps.value.filter { it.isMusic }.map { it.packageName }.toSet() + app.ridge.launcher.data.MUSIC_APPS
        val borrowed = items
            .filter { it.artPath != null && it.packageName !in music }
            .groupBy { it.packageName }.values
            .flatMap { group ->
                val prints = group.mapNotNull { item ->
                    val file = java.io.File(item.artPath!!)
                    pictureFingerprint(file)?.let { Triple(item, file.lastModified(), it) }
                }.sortedBy { it.second }
                prints.filterIndexed { i, (_, _, print) ->
                    prints.take(i).any { (_, _, earlier) -> earlier.indices.sumOf { kotlin.math.abs(earlier[it] - print[it]) } / print.size < 6 }
                }.map { it.first }
            }
        // Prime Video's tall posters (saved before 1.6.4): dropped, so the card finds a wide picture instead.
        val tall = items.filter { it.packageName == app.ridge.launcher.media.PrimeTitles.PACKAGE && it.artPath != null && it !in borrowed &&
            app.ridge.launcher.media.MediaListener.isTallPicture(it.artPath!!) }
        val dropped = borrowed + tall
        dropped.forEach { item ->
            android.util.Log.i("RidgeMedia", "dropping a borrowed or tall picture (${item.packageName})")
            runCatching { java.io.File(item.artPath!!).delete() }
        }
        if (dropped.isEmpty()) return false
        viewModelScope.launch(Dispatchers.IO) { dropped.forEach { history.upsert(it.copy(artPath = null)) } }
        return true
    }

    /** Season cards already asked about this run, so each is looked up once. */
    private val seasonTried = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Prime Video cards saved before 1.6.4 carry the season's name ("INVINCIBLE - SEASON 4") and no episode.
     * For a profile on Trakt, the episode paused there names the card again ("Invincible", "S4 E3 · ...").
     * True when something changed.
     */
    private suspend fun nameSeasonCards(items: List<HistoryItem>): Boolean {
        val season = Regex("""^(.+?\S)[\s:\-–—,.]+(?:season|series)\s*(\d+)$""", RegexOption.IGNORE_CASE)
        var changed = false
        items.filter { it.packageName == app.ridge.launcher.media.PrimeTitles.PACKAGE && it.subtitle.isNullOrBlank() && it.profileId in Trakt.accounts.value }
            .forEach { item ->
                val m = season.find(item.title) ?: return@forEach
                if (!seasonTried.add(item.profileId + item.title)) return@forEach
                // Played since: the new card names the episode, so the old season card goes.
                if (items.any { it.packageName == item.packageName && it.profileId == item.profileId && !it.subtitle.isNullOrBlank() && app.ridge.launcher.ui.sameTitle(it.title) == app.ridge.launcher.ui.sameTitle(item.title) }) {
                    history.remove(item.profileId, item.packageName, item.title); changed = true; return@forEach
                }
                val p = Trakt.pausedEpisode(item.profileId, m.groupValues[1], m.groupValues[2].toInt()) ?: return@forEach
                val sub = "S${p.season} E${p.number}" + if (p.title.isNotBlank()) " · ${p.title}" else ""
                android.util.Log.i("RidgeMedia", "named a Prime season card from Trakt: $sub")
                history.remove(item.profileId, item.packageName, item.title)
                history.upsert(item.copy(title = p.show, subtitle = sub))
                changed = true
            }
        return changed
    }

    private val prints = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, IntArray>>()

    /** A saved picture boiled down to 8 x 8 greys; cached by file and time. */
    private fun pictureFingerprint(file: java.io.File): IntArray? {
        val stamp = file.lastModified().takeIf { it > 0 } ?: return null
        prints[file.path]?.takeIf { it.first == stamp }?.let { return it.second }
        val b = android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) ?: return null
        val small = android.graphics.Bitmap.createScaledBitmap(b, 8, 8, true)
        val print = IntArray(64) { i ->
            val c = small.getPixel(i % 8, i / 8)
            ((c shr 16 and 0xFF) * 3 + (c shr 8 and 0xFF) * 6 + (c and 0xFF)) / 10
        }
        prints[file.path] = stamp to print
        return print
    }

    init {
        viewModelScope.launch {
            historyItems.collectLatest { items ->
                withContext(Dispatchers.IO) {
                    if (dropBorrowedPictures(items)) return@withContext   // the list comes again, repaired
                    if (nameSeasonCards(items)) return@withContext
                    val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
                    val finished = items.filter { !it.isOpened && it.finished && it.updatedAt > cutoff }.distinctBy { it.title }.take(6)
                    _upNext.value = finished.mapNotNull { UpNext.next(getApplication(), it) }
                    val missing = items.filter { !it.isOpened && !it.finished && it.artPath == null }.distinctBy { it.title }.take(30)
                    _artFallback.value = missing.mapNotNull { i -> (UpNext.episodeArt(getApplication(), i) ?: UpNext.filmArt(getApplication(), i))?.let { i.title to it } }.toMap()
                }
            }
        }
        // Weather: show the last reading at once, then refresh for the chosen place every 30 minutes.
        viewModelScope.launch {
            repo.lastWeather.first()?.let { _weather.value = WeatherReading.fromJson(it) }
            settings.filterNotNull().map { it.place?.takeIf { _ -> it.showWeather } }.distinctUntilChanged().collect { place ->
                weatherJob?.cancel()
                if (place == null) return@collect
                weatherJob = viewModelScope.launch {
                    while (true) {
                        runCatching { withContext(Dispatchers.IO) { OpenMeteo.forecast(place) } }
                            .onSuccess { _weather.value = it; repo.saveWeather(it.toJson()) }
                        delay(30 * 60 * 1000L)
                    }
                }
            }
        }
        // A removed profile takes its history with it.
        viewModelScope.launch {
            settings.filterNotNull().map { s -> s.profiles.map { it.id } }.distinctUntilChanged().collect { ids ->
                history.deleteOtherProfiles(ids)
            }
        }
    }

    private var weatherJob: kotlinx.coroutines.Job? = null

    fun refreshApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val rows = Suggestions.load(getApplication())
            _suggestions.value = rows
            // Then swap posters for wide pictures where an IMDb id lets Ridge find one (Stremio's rows).
            _suggestions.value = Suggestions.widen(rows)
        }
        viewModelScope.launch(Dispatchers.Default) {
            val fresh = Apps.load(getApplication())
            // Same apps, same objects (from the cache): don't redraw the home screen for nothing.
            if (fresh.size != _apps.value.size || fresh.indices.any { fresh[it] !== _apps.value[it] }) _apps.value = fresh
        }
    }

    fun refreshMediaAccess() {
        _mediaAccess.value = MediaListener.isGranted(getApplication())
        _homeButton.value = HomeWatch.isOn(getApplication())
    }

    fun update(transform: (LauncherSettings) -> LauncherSettings) {
        viewModelScope.launch { repo.update(transform) }
    }

    /** A new place clears the old reading so the home never shows one town's weather under another's name. */
    fun choosePlace(place: PlaceResult) {
        _weather.value = null
        // The Library's where-to-watch follows the place's country (a country picked by hand is replaced).
        update { it.copy(place = app.ridge.launcher.data.Place(place.shortName, place.latitude, place.longitude), watchCountry = place.countryCode ?: it.watchCountry) }
    }

    suspend fun searchPlaces(query: String): List<PlaceResult> = withContext(Dispatchers.IO) { OpenMeteo.search(query) }

    fun launch(packageName: String) {
        if (!Apps.launch(getApplication(), packageName)) return
        MusicMode.opened(getApplication(), packageName)
        nowPlaying.musicAppOpened(packageName)
        // Note the opening for the active profile, for apps that never tell Ridge what they play.
        val profile = settings.value?.activeProfileId ?: return
        if (apps.value.firstOrNull { it.packageName == packageName }?.isMusic == true) return
        viewModelScope.launch(Dispatchers.IO) { history.upsert(HistoryItem.opened(profile, packageName, System.currentTimeMillis())) }
    }

    /** Opens a suggestion through its own link (held to the app that posted it), or else just the app. */
    fun openSuggestion(item: Suggestion) {
        if (!Suggestions.open(getApplication(), item)) launch(item.packageName)
    }

    /** Takes one card off Keep watching (long press on the card). */
    fun removeCard(packageName: String, title: String) {
        val profile = settings.value?.activeProfileId ?: return
        viewModelScope.launch(Dispatchers.IO) { history.remove(profile, packageName, title) }
    }

    /** Clears the active profile's Keep watching (Settings, Keep watching). */
    fun clearHistory() {
        val profile = settings.value?.activeProfileId ?: return
        viewModelScope.launch(Dispatchers.IO) { history.clear(profile) }
    }

    /** Resume a card: the app's own "what's playing" intent while we still hold it, otherwise open the app. */
    fun resume(item: HistoryItem) {
        val intent = Sessions.intentFor(item.packageName, item.title)
        val sent = intent != null && runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val opts = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                intent.send(getApplication(), 0, null, null, null, null, opts.toBundle())
            } else intent.send()
        }.isSuccess
        if (sent) nowPlaying.musicAppOpened(item.packageName) else launch(item.packageName)
    }

    /**
     * Open an Up next card: Stremio straight to the episode by IMDb id when it accepts the link,
     * otherwise the app itself.
     */
    fun openUpNext(item: UpNextItem) {
        val app = getApplication<Application>()
        if (item.packageName == "com.stremio.one" && item.imdbId != null) {
            val uri = android.net.Uri.parse("stremio:///detail/series/${item.imdbId}/${item.imdbId}:${item.season}:${item.number}")
            val intent = Intent(Intent.ACTION_VIEW, uri).setPackage(item.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { app.startActivity(intent) }.isSuccess) return
        }
        launch(item.packageName)
    }

    /**
     * Hold OK on an app: Android's App info page, with Force stop and Uninstall. (Only the system may
     * force-stop or uninstall an app, so Ridge hands over rather than offering its own buttons.)
     */
    fun openAppInfo(packageName: String) {
        // A fresh Settings task each time, so App info pages don't pile up behind one another.
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (runCatching { getApplication<Application>().startActivity(intent) }.isFailure) openTvSettings()
    }

    /** The TV's own Android settings, for anything Ridge doesn't cover. */
    /** The TV's notification access page for Ridge, where the TV has one; null otherwise. */
    val notificationAccessPage: Intent? = SelfSetup.notificationAccessIntent(app)

    /** Ridge can switch its Home button helper itself (it holds WRITE_SECURE_SETTINGS). */
    val canSwitchHome: Boolean = SelfSetup.canWriteSecureSettings(app)

    private val _screensaver = MutableStateFlow(SelfSetup.isRidgeScreensaver(app))
    /** Whether the TV's screensaver is Ridge's (Settings › Wallpaper). */
    val screensaver: StateFlow<Boolean> = _screensaver.asStateFlow()

    fun setScreensaver(on: Boolean) {
        SelfSetup.setRidgeScreensaver(getApplication(), on)
        _screensaver.value = SelfSetup.isRidgeScreensaver(getApplication())
    }

    private val _update = MutableStateFlow<String?>(null)
    /** A newer Ridge on GitHub, such as "1.6.0", or null (Settings › TV settings, and a dot on the gear). */
    val update: StateFlow<String?> = _update.asStateFlow()

    fun checkForUpdate() {
        // The Library's Trakt lists, fetched behind the home screen so they're ready when it opens.
        settings.value?.activeProfileId?.let { id -> viewModelScope.launch(Dispatchers.IO) { runCatching { Trakt.preload(id) } } }
        _screensaver.value = SelfSetup.isRidgeScreensaver(getApplication())
        viewModelScope.launch { _update.value = app.ridge.launcher.data.Updates.check(getApplication()) }
    }

    fun setHomeButton(on: Boolean) {
        SelfSetup.setHomeWanted(getApplication(), on)
        _homeButton.value = HomeWatch.isOn(getApplication())
    }

    fun openNotificationAccess() {
        notificationAccessPage?.let { runCatching { getApplication<Application>().startActivity(it) } }
    }

    /** The TV's accessibility settings, where "Ridge Home button" is switched on. */
    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { getApplication<Application>().startActivity(intent) }.isFailure) openTvSettings()
    }

    fun openTvSettings() {
        val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    companion object {
        private const val DEFAULT_DOCK_SIZE = 6

        /**
         * Well-known watching apps, in the order a new dock lists them. A fresh install's dock is the ones of
         * these that are installed, topped up with other TV apps (never Ridge's own helpers like settings,
         * stores or galleries) until the user edits it.
         */
        private val WATCHING_APPS = listOf(
            "com.netflix.ninja", "com.google.android.youtube.tv", "com.disney.disneyplus", "com.amazon.amazonvideo.livingroom",
            "com.stremio.one", "bbc.iplayer.android", "air.ITVMobilePlayer", "com.channel4.ondemand", "com.channel5.my5",
            "com.apple.atve.androidtv.appletv", "com.wbd.stream", "com.hbo.hbonow", "com.plexapp.android", "org.jellyfin.androidtv",
            "org.xbmc.kodi", "com.cbs.ott", "com.peacocktv.peacockandroid", "tv.pluto.android", "com.crunchyroll.crunchyroid",
            "com.spotify.tv.android", "com.google.android.youtube.tvmusic", "tv.twitch.android.app", "com.nowtv.uk",
        )
        private val NOT_FOR_DOCK = setOf(
            "com.android.tv.settings", "com.android.vending", "com.google.android.play.games", "com.android.gallery3d",
            "com.google.android.apps.photos", "com.google.android.videos", "com.google.android.tvrecommendations",
        )

        /** The dock as installed apps: the saved order, or a sensible default until the user edits it. */
        fun dockApps(settings: LauncherSettings, apps: List<LaunchableApp>): List<LaunchableApp> {
            val byPkg = apps.associateBy { it.packageName }
            val saved = settings.dock ?: return defaultDock(apps)
            return saved.mapNotNull { byPkg[it] }
        }

        private fun defaultDock(apps: List<LaunchableApp>): List<LaunchableApp> {
            val byPkg = apps.associateBy { it.packageName }
            val known = WATCHING_APPS.mapNotNull { byPkg[it] }
            val others = apps.filter { it !in known && it.packageName !in NOT_FOR_DOCK && !it.packageName.contains("launcher") }
            return (known + others).take(DEFAULT_DOCK_SIZE)
        }
    }
}
