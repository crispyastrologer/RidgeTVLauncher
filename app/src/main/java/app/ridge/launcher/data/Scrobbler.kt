package app.ridge.launcher.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** One title sent to Trakt as watched, for the list in Settings › Library. */
data class Sent(val profileId: String, val app: String, val label: String, val type: String, val traktId: Long, val at: Long, val undone: Boolean = false)

/**
 * Sends what's watched in apps that don't talk to Trakt themselves (BBC iPlayer, Disney+, Prime Video) to
 * the profile's Trakt, for profiles that switched it on. Only confident matches are sent: a show and
 * its season and episode numbers (iPlayer, Prime), a show and a unique episode name (Disney+), or a film
 * by title with its year or running time to tell films apart. Anything else is skipped, never guessed.
 * Trakt marks a title watched when a "stop" arrives at 80% or more; Ridge sends it from 90%.
 * Stremio sends its own, so it's left out (it would count twice). Called from the media listener, off
 * the main thread.
 */
object Scrobbler {
    private const val TAG = "RidgeTrakt"
    const val IPLAYER = "bbc.iplayer.android"
    const val DISNEY = "com.disney.disneyplus"
    val APPS = mapOf(IPLAYER to "BBC iPlayer", DISNEY to "Disney+", app.ridge.launcher.media.PrimeTitles.PACKAGE to "Prime Video")

    /** "Series 1: Episode 4", "S2 E5", "Season 2, Episode 3". */
    private val SE = Regex("""(?:Series|Season|S)\s*(\d{1,2})\s*[:·.,\-]?\s*(?:(?:Episode|Ep|E)\s*|(?=\d{1,3}\.))(\d{1,3})""", RegexOption.IGNORE_CASE)

    /** What a playing title was matched to (null: no confident match), per profile and title. */
    private val matches = ConcurrentHashMap<String, Trakt.Match?>()
    /** The last scrobble action sent per key, so each is sent once per change. */
    private val lastAction = ConcurrentHashMap<String, String>()

    private val _sent = MutableStateFlow<List<Sent>>(emptyList())
    val sent: StateFlow<List<Sent>> = _sent
    /** The last time Trakt refused a scrobble (missing /scrobble permission, for one). */
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "trakt-sent.json")
        _sent.value = runCatching {
            val a = JSONArray(file!!.readText())
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                Sent(it.getString("p"), it.getString("app"), it.getString("label"), it.getString("type"), it.getLong("id"), it.getLong("at"), it.optBoolean("undone"))
            }
        }.getOrDefault(emptyList())
    }

    private fun save(list: List<Sent>) {
        _sent.value = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("p", it.profileId).put("app", it.app).put("label", it.label).put("type", it.type).put("id", it.traktId).put("at", it.at).put("undone", it.undone)) }
        file?.let { f -> File(f.path + ".tmp").also { it.writeText(a.toString()) }.renameTo(f) }
    }

    /**
     * A playback update from [pkg]: [playing] or paused, at [positionMs] of [durationMs]. [prime] carries
     * Prime Video's looked-up details; for other apps [title] and [subtitle] are what the app sent.
     */
    fun update(
        profileId: String,
        pkg: String,
        title: String,
        subtitle: String?,
        prime: app.ridge.launcher.media.PrimeTitles.Title?,
        playing: Boolean,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (pkg !in APPS || !Trakt.available || profileId !in Trakt.accounts.value) return
        if (durationMs < 5 * 60_000) return // trailers and clips
        val key = "$profileId|$pkg|$title|${subtitle.orEmpty()}"
        val match = if (matches.containsKey(key)) matches[key] else match(profileId, pkg, title, subtitle, prime, durationMs).also {
            matches[key] = it
            Log.i(TAG, if (it == null) "no confident match in $pkg" else "matched ${it.type} in $pkg")
        }
        match ?: return
        val progress = (positionMs * 100f / durationMs).coerceIn(0f, 100f)
        if (lastAction[key] == "stop") return
        val action = when {
            progress >= 90f -> "stop"
            playing -> "start"
            else -> "pause"
        }
        if (lastAction[key] == action) return
        if (lastAction[key] == null && action == "pause") return // paused before anything was sent
        val code = Trakt.scrobble(profileId, action, match, progress)
        Log.i(TAG, "$action ${match.type} -> $code")
        when (code) {
            in 200..299, 409 -> {
                lastAction[key] = action
                _problem.value = null
                if (action == "stop" && code != 409) {
                    save((listOf(Sent(profileId, APPS[pkg]!!, match.label, match.type, match.traktId, System.currentTimeMillis())) + _sent.value).take(30))
                }
            }
            401, 403 -> _problem.value = "Trakt refused: tick /scrobble on Ridge's app page at trakt.tv/oauth/applications"
            else -> {}
        }
    }

    private fun match(profileId: String, pkg: String, title: String, subtitle: String?, prime: app.ridge.launcher.media.PrimeTitles.Title?, durationMs: Long): Trakt.Match? {
        val minutes = (durationMs / 60_000).toInt()
        if (prime != null) {
            return when {
                prime.show != null && prime.season != null && prime.episode != null -> Trakt.matchEpisode(profileId, prime.show, prime.season, prime.episode)
                prime.isMovie -> Trakt.matchMovie(profileId, prime.name, prime.year, prime.minutes ?: minutes)
                else -> null
            }
        }
        val sub = subtitle?.trim().orEmpty()
        SE.find(sub)?.let { m -> return Trakt.matchEpisode(profileId, title, m.groupValues[1].toInt(), m.groupValues[2].toInt()) }
        return when {
            // Disney+ sends the show and the episode's name.
            pkg == DISNEY && sub.isNotEmpty() -> Trakt.matchEpisodeByName(profileId, title, sub)
            sub.isEmpty() && minutes >= 60 -> Trakt.matchMovie(profileId, title, null, minutes)
            else -> null
        }
    }

    /** Undo in Settings: takes the play off Trakt's history. */
    fun undo(item: Sent): Boolean {
        val ok = Trakt.removeFromHistory(item.profileId, Trakt.Match(item.type, item.traktId, item.label))
        if (ok) save(_sent.value.map { if (it == item) it.copy(undone = true) else it })
        return ok
    }
}
