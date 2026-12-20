package app.ridge.launcher.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class Profile(val id: String, val name: String)

/** A place for the weather, picked from Open-Meteo's place search. */
data class Place(val name: String, val latitude: Double, val longitude: Double)

/** Everything the household sets up in Settings. Nothing here is hardcoded per household. */
data class LauncherSettings(
    val profiles: List<Profile> = listOf(Profile(DEFAULT_PROFILE_ID, "Home")),
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    /** Package names in dock order, or null until the user has edited the dock (then a default is derived). */
    val dock: List<String>? = null,
    val wallpaper: String = "outpost",
    val clock24: Boolean = true,
    /** Null until a place is picked in Settings; the weather lines stay hidden until then. */
    val place: Place? = null,
    val fahrenheit: Boolean = false,
    val showWeather: Boolean = true,
    val weatherEffects: Boolean = true,
    /** The scenes' gentle movement (stars, glints, lamps, birds). */
    val sceneMotion: Boolean = true,
    /** Focus rings, the sun, the location dot, progress bars and badges. ARGB. */
    val accent: Long = 0xFFFF3B1F,
    /** "dot", "sans", "thin" or "mono". */
    val clockFont: String = "dot",
    /** "original", "glyph" or "dot". */
    val iconStyle: String = "original",
    /** On photos with a cut-out, the clock sits behind the scenery; off keeps it in front everywhere. */
    val clockBehind: Boolean = true,
    /** Keep watching: apps left off the shelf (package names). */
    val hiddenApps: Set<String> = emptySet(),
    /** Photos wallpaper: photos left out of the rotation (their names, such as "night-cloudy-2"). */
    val hiddenPhotos: Set<String> = emptySet(),
    /** Photos wallpaper: a photo chosen in the gallery, shown whatever the time and weather; null follows them. */
    val pinnedPhoto: String? = null,
    /** The "Continue listening" line under the clock: "off", "plain", "artwork" or "dots". */
    val musicCaption: String = "artwork",
    /** How long after music stops the line stays, in hours. */
    val musicHours: Int = 6,
    /** While true, nothing new is saved to Keep watching (guests, surprises). */
    val recordingPaused: Boolean = false,
    /** False until the first-run walkthrough is finished or skipped. */
    val firstRunDone: Boolean = false,
    /** The dock's frosted glass bar: 0 clear (no bar), 1 light, 2 medium, 3 strong blur and tint. */
    val dockFrost: Int = 2,
    /** How solid the big clock is, in percent: 100 solid, 80 soft, 60 glass (the wallpaper shows through). */
    val clockOpacity: Int = 80,
    /** How big the big clock is, in percent of its placement: 70 small, 85 medium, 100 large. */
    val clockSize: Int = 85,
    /** Photos wallpaper: 0 follows the time of day and the weather; 5, 15 or 30 shows any photo that's on, changing every that many minutes. */
    val photoShuffle: Int = 0,
    /** Library: the country for where to watch (ISO code such as "PT"); null uses the TV's region. */
    val watchCountry: String? = null,
    /** Profiles that send what they watch in iPlayer, Disney+ and Prime Video to their Trakt (off by default). */
    val traktScrobble: Set<String> = emptySet(),
) {
    val activeProfile: Profile get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()
    val weatherActive: Boolean get() = showWeather && place != null

    companion object {
        const val DEFAULT_PROFILE_ID = "home"
        const val MAX_PROFILES = 5
        /** Ten fit across the home screen (about 1590 of 1920 px) and the Settings row at full size. */
        const val MAX_DOCK = 10
        const val MAX_NAME = 12
    }
}

private val Context.dataStore by preferencesDataStore(name = "settings")

private object Keys {
    val profiles = stringPreferencesKey("profiles")
    val active = stringPreferencesKey("active_profile")
    val dock = stringPreferencesKey("dock")
    val wallpaper = stringPreferencesKey("wallpaper")
    val clock24 = booleanPreferencesKey("clock24")
    val place = stringPreferencesKey("place")
    val fahrenheit = booleanPreferencesKey("fahrenheit")
    val showWeather = booleanPreferencesKey("show_weather")
    val weatherEffects = booleanPreferencesKey("weather_effects")
    val sceneMotion = booleanPreferencesKey("scene_motion")
    val lastWeather = stringPreferencesKey("last_weather")
    val accent = androidx.datastore.preferences.core.longPreferencesKey("accent")
    val clockFont = stringPreferencesKey("clock_font")
    val iconStyle = stringPreferencesKey("icon_style")
    val clockBehind = booleanPreferencesKey("clock_behind")
    val hiddenApps = stringPreferencesKey("hidden_apps")
    val hiddenPhotos = stringPreferencesKey("hidden_photos")
    val pinnedPhoto = stringPreferencesKey("pinned_photo")
    val musicCaption = stringPreferencesKey("music_caption")
    val musicHours = androidx.datastore.preferences.core.intPreferencesKey("music_hours")
    val recordingPaused = booleanPreferencesKey("recording_paused")
    val firstRunDone = booleanPreferencesKey("first_run_done")
    val dockFrost = androidx.datastore.preferences.core.intPreferencesKey("dock_frost")
    val clockOpacity = androidx.datastore.preferences.core.intPreferencesKey("clock_opacity")
    val clockSize = androidx.datastore.preferences.core.intPreferencesKey("clock_size")
    val photoShuffle = androidx.datastore.preferences.core.intPreferencesKey("photo_shuffle")
    val watchCountry = stringPreferencesKey("watch_country")
    val traktScrobble = stringPreferencesKey("trakt_scrobble")
    val dockFrosted = booleanPreferencesKey("dock_frosted")   // before frost levels: on became medium
}

class SettingsRepository(private val context: Context) {

    val settings: Flow<LauncherSettings> = context.dataStore.data.map(::read)

    /** The last weather reading, so the home screen has something to show before the first refresh. */
    val lastWeather: Flow<String?> = context.dataStore.data.map { it[Keys.lastWeather] }

    suspend fun saveWeather(json: String) {
        context.dataStore.edit { it[Keys.lastWeather] = json }
    }

    suspend fun update(transform: (LauncherSettings) -> LauncherSettings) {
        context.dataStore.edit { prefs -> write(prefs, transform(read(prefs))) }
    }

    private fun read(p: Preferences): LauncherSettings {
        val defaults = LauncherSettings()
        val profiles = p[Keys.profiles]?.let(::decodeProfiles)?.takeIf { it.isNotEmpty() } ?: defaults.profiles
        return LauncherSettings(
            profiles = profiles,
            activeProfileId = p[Keys.active]?.takeIf { id -> profiles.any { it.id == id } } ?: profiles.first().id,
            dock = p[Keys.dock]?.let { s -> s.split(',').filter { it.isNotBlank() } },
            wallpaper = p[Keys.wallpaper] ?: defaults.wallpaper,
            clock24 = p[Keys.clock24] ?: defaults.clock24,
            place = p[Keys.place]?.let(::decodePlace),
            fahrenheit = p[Keys.fahrenheit] ?: defaults.fahrenheit,
            showWeather = p[Keys.showWeather] ?: defaults.showWeather,
            weatherEffects = p[Keys.weatherEffects] ?: defaults.weatherEffects,
            sceneMotion = p[Keys.sceneMotion] ?: defaults.sceneMotion,
            accent = p[Keys.accent] ?: defaults.accent,
            clockFont = p[Keys.clockFont] ?: defaults.clockFont,
            iconStyle = p[Keys.iconStyle] ?: defaults.iconStyle,
            clockBehind = p[Keys.clockBehind] ?: defaults.clockBehind,
            hiddenApps = p[Keys.hiddenApps]?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: defaults.hiddenApps,
            hiddenPhotos = p[Keys.hiddenPhotos]?.split(',')?.filter { it.isNotBlank() }
                ?.map { Photos.RENAMED[it] ?: it }?.toSet() ?: defaults.hiddenPhotos,
            pinnedPhoto = p[Keys.pinnedPhoto]?.takeIf { it.isNotBlank() }?.let { Photos.RENAMED[it] ?: it },
            musicCaption = p[Keys.musicCaption] ?: defaults.musicCaption,
            musicHours = p[Keys.musicHours] ?: defaults.musicHours,
            recordingPaused = p[Keys.recordingPaused] ?: defaults.recordingPaused,
            // Households set up before the walkthrough existed already have profiles saved: skip it for them.
            firstRunDone = p[Keys.firstRunDone] ?: (p[Keys.profiles] != null),
            clockOpacity = p[Keys.clockOpacity] ?: defaults.clockOpacity,
            clockSize = p[Keys.clockSize] ?: defaults.clockSize,
            photoShuffle = p[Keys.photoShuffle] ?: defaults.photoShuffle,
            watchCountry = p[Keys.watchCountry],
            traktScrobble = p[Keys.traktScrobble]?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet(),
            dockFrost = p[Keys.dockFrost] ?: p[Keys.dockFrosted]?.let { if (it) 2 else 0 } ?: defaults.dockFrost,
        )
    }

    private fun write(p: MutablePreferences, s: LauncherSettings) {
        p[Keys.profiles] = encodeProfiles(s.profiles)
        p[Keys.active] = s.activeProfileId
        if (s.dock != null) p[Keys.dock] = s.dock.joinToString(",") else p.remove(Keys.dock)
        p[Keys.wallpaper] = s.wallpaper
        p[Keys.clock24] = s.clock24
        if (s.place != null) p[Keys.place] = encodePlace(s.place) else p.remove(Keys.place)
        p[Keys.fahrenheit] = s.fahrenheit
        p[Keys.showWeather] = s.showWeather
        p[Keys.weatherEffects] = s.weatherEffects
        p[Keys.sceneMotion] = s.sceneMotion
        p[Keys.accent] = s.accent
        p[Keys.clockFont] = s.clockFont
        p[Keys.iconStyle] = s.iconStyle
        p[Keys.clockBehind] = s.clockBehind
        p[Keys.hiddenApps] = s.hiddenApps.joinToString(",")
        p[Keys.hiddenPhotos] = s.hiddenPhotos.joinToString(",")
        p[Keys.pinnedPhoto] = s.pinnedPhoto.orEmpty()
        p[Keys.musicCaption] = s.musicCaption
        p[Keys.musicHours] = s.musicHours
        p[Keys.recordingPaused] = s.recordingPaused
        p[Keys.firstRunDone] = s.firstRunDone
        p[Keys.dockFrost] = s.dockFrost
        p[Keys.clockOpacity] = s.clockOpacity
        p[Keys.clockSize] = s.clockSize
        p[Keys.photoShuffle] = s.photoShuffle
        if (s.watchCountry != null) p[Keys.watchCountry] = s.watchCountry else p.remove(Keys.watchCountry)
        p[Keys.traktScrobble] = s.traktScrobble.joinToString(",")
    }

    private fun encodeProfiles(list: List<Profile>): String =
        JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name) }).toString()

    private fun decodeProfiles(json: String): List<Profile> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { i -> a.getJSONObject(i).let { Profile(it.getString("id"), it.getString("name")) } }
    }.getOrDefault(emptyList())

    private fun encodePlace(p: Place): String =
        JSONObject().put("name", p.name).put("lat", p.latitude).put("lon", p.longitude).toString()

    private fun decodePlace(json: String): Place? = runCatching {
        JSONObject(json).let { Place(it.getString("name"), it.getDouble("lat"), it.getDouble("lon")) }
    }.getOrNull()
}
