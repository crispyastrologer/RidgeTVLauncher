package app.ridge.launcher.data

import android.content.Context
import app.ridge.launcher.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A profile's Trakt sign-in. Kept in its own file, never in settings or backups of them. */
data class TraktAccount(val username: String, val access: String, val refresh: String, val expiresAt: Long)

/** The code a profile types at trakt.tv/activate. */
data class DeviceCode(val deviceCode: String, val userCode: String, val url: String, val expiresAt: Long, val intervalMs: Long)

/** One film or show on a Trakt list. */
data class TraktTitle(
    val type: String, // "movie" or "show"
    val traktId: Long,
    val title: String,
    val year: Int?,
    val imdb: String?,
    val tmdb: Long?,
    val overview: String,
    val runtime: Int?,
    val genres: List<String>,
    val listedAt: String,
    /** Shows on Up next: the next unwatched episode and how far through the show the profile is. */
    val next: NextEpisode? = null,
)

data class NextEpisode(val season: Int, val number: Int, val title: String, val watched: Int, val aired: Int)

/** A list in the Library's left column. [owner] is the Trakt user slug; null for the profile's own. */
data class TraktList(val key: String, val name: String, val count: Int, val traktId: Long?, val owner: String?, val group: String)

/**
 * Trakt for the Library: sign-in with Trakt's device code, then read-only use of the profile's watchlist,
 * lists, liked lists and progress, plus removing a title from the watchlist. Nothing is posted about what
 * the household watches. Blocking calls; run them off the main thread.
 */
object Trakt {
    private const val API = "https://api.trakt.tv"
    val available: Boolean get() = BuildConfig.TRAKT_ID.isNotBlank()

    /** The client id, plus the secret only for older Trakt apps that have one (apps made since October 2026 don't). */
    private fun client(o: JSONObject = JSONObject()): JSONObject = o.put("client_id", BuildConfig.TRAKT_ID).apply {
        if (BuildConfig.TRAKT_SECRET.isNotBlank()) put("client_secret", BuildConfig.TRAKT_SECRET)
    }

    private val _accounts = MutableStateFlow<Map<String, TraktAccount>>(emptyMap())
    /** Signed-in profiles by profile id. */
    val accounts: StateFlow<Map<String, TraktAccount>> = _accounts
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "trakt.json")
        _accounts.value = runCatching {
            val o = JSONObject(file!!.readText())
            o.keys().asSequence().associateWith { id ->
                o.getJSONObject(id).let { TraktAccount(it.getString("user"), it.getString("access"), it.getString("refresh"), it.getLong("expires")) }
            }
        }.getOrDefault(emptyMap())
    }

    private fun save(map: Map<String, TraktAccount>) {
        _accounts.value = map
        val o = JSONObject()
        map.forEach { (id, a) -> o.put(id, JSONObject().put("user", a.username).put("access", a.access).put("refresh", a.refresh).put("expires", a.expiresAt)) }
        file?.let { f -> File(f.path + ".tmp").also { it.writeText(o.toString()) }.renameTo(f) }
    }

    fun disconnect(profileId: String) {
        val a = _accounts.value[profileId] ?: return
        runCatching { post("/oauth/revoke", client(JSONObject().put("token", a.access)), null) }
        save(_accounts.value - profileId)
    }

    /** Asks Trakt for a code to show on screen. */
    fun deviceCode(): DeviceCode? {
        val (code, body) = post("/oauth/device/code", JSONObject().put("client_id", BuildConfig.TRAKT_ID), null)
        if (code != 200 || body == null) return null
        val o = JSONObject(body)
        return DeviceCode(
            o.getString("device_code"), o.getString("user_code"), o.optString("verification_url", "https://trakt.tv/activate"),
            System.currentTimeMillis() + o.optLong("expires_in", 600) * 1000, o.optLong("interval", 5) * 1000,
        )
    }

    sealed interface Poll { data object Waiting : Poll; data object Expired : Poll; data object Denied : Poll; data class Done(val account: TraktAccount) : Poll }

    /** One check whether the code has been entered. On success the profile is signed in. */
    fun poll(profileId: String, device: DeviceCode): Poll {
        val (code, body) = post(
            "/oauth/device/token",
            client(JSONObject().put("code", device.deviceCode)),
            null,
        )
        return when (code) {
            200 -> {
                val t = JSONObject(body ?: return Poll.Waiting)
                val access = t.getString("access_token")
                val user = username(access)
                val account = TraktAccount(user, access, t.getString("refresh_token"), expiry(t))
                save(_accounts.value + (profileId to account))
                Poll.Done(account)
            }
            404, 410 -> Poll.Expired
            418 -> Poll.Denied
            else -> Poll.Waiting // 400 pending, 429 slow down
        }
    }

    /** The account's name to show: its username, else its slug or display name. */
    private fun username(access: String): String = runCatching {
        val u = JSONObject(get("/users/settings", access)!!).getJSONObject("user")
        listOf(u.optString("username"), u.optJSONObject("ids")?.optString("slug").orEmpty(), u.optString("name"))
            .firstOrNull { it.isNotBlank() && it != "null" }
    }.getOrNull() ?: ""

    private fun expiry(t: JSONObject) = (t.optLong("created_at", System.currentTimeMillis() / 1000) + t.optLong("expires_in", 7776000)) * 1000

    /** The profile's access token, refreshed when it's within a day of running out. */
    private fun token(profileId: String): String? {
        val a = _accounts.value[profileId] ?: return null
        if (a.expiresAt - System.currentTimeMillis() > 24 * 3600_000L) return a.access
        val (code, body) = post(
            "/oauth/token",
            client(JSONObject().put("refresh_token", a.refresh).put("redirect_uri", "urn:ietf:wg:oauth:2.0:oob").put("grant_type", "refresh_token")),
            null,
        )
        if (code != 200 || body == null) return a.access
        val t = JSONObject(body)
        val fresh = a.copy(access = t.getString("access_token"), refresh = t.getString("refresh_token"), expiresAt = expiry(t))
        save(_accounts.value + (profileId to fresh))
        return fresh.access
    }

    /** Watchlist and Up next, then the profile's own lists, then lists it liked. */
    fun lists(profileId: String): List<TraktList> {
        val t = token(profileId) ?: return emptyList()
        _accounts.value[profileId]?.takeIf { it.username.isBlank() }?.let { a ->
            username(t).takeIf { it.isNotBlank() }?.let { save(_accounts.value + (profileId to a.copy(username = it))) }
        }
        val out = mutableListOf(TraktList("watchlist", "Watchlist", -1, null, null, ""), TraktList("upnext", "Up next", -1, null, null, ""))
        runCatching {
            val a = JSONArray(get("/users/me/lists", t)!!)
            for (i in 0 until a.length()) a.getJSONObject(i).let {
                out += TraktList("own:" + it.getJSONObject("ids").getLong("trakt"), it.getString("name"), it.optInt("item_count"), it.getJSONObject("ids").getLong("trakt"), null, "Your lists")
            }
        }
        runCatching {
            val a = JSONArray(get("/users/likes/lists?limit=50", t)!!)
            for (i in 0 until a.length()) a.getJSONObject(i).optJSONObject("list")?.let {
                val owner = it.getJSONObject("user").getJSONObject("ids").getString("slug")
                out += TraktList("liked:" + it.getJSONObject("ids").getLong("trakt"), it.getString("name"), it.optInt("item_count"), it.getJSONObject("ids").getLong("trakt"), owner, "Liked lists")
            }
        }
        return out
    }

    /** The films and shows on a list, newest first. Null when Trakt couldn't be reached. */
    fun items(profileId: String, list: TraktList): List<TraktTitle>? {
        val t = token(profileId) ?: return null
        return runCatching {
            when {
                list.key == "watchlist" -> listOf("movies", "shows").flatMap { parse(JSONArray(get("/sync/watchlist/$it?extended=full", t)!!)) }
                list.key == "upnext" -> upNext(t)
                list.owner == null -> parse(JSONArray(get("/users/me/lists/${list.traktId}/items/movie,show?extended=full", t)!!))
                else -> parse(JSONArray(get("/users/${list.owner}/lists/${list.traktId}/items/movie,show?extended=full", t)!!))
            }.sortedByDescending { it.listedAt }
        }.getOrNull()
    }

    private fun parse(a: JSONArray): List<TraktTitle> = (0 until a.length()).mapNotNull { i ->
        val e = a.getJSONObject(i)
        val type = e.optString("type").takeIf { it == "movie" || it == "show" } ?: return@mapNotNull null
        title(type, e.getJSONObject(type), e.optString("listed_at"))
    }

    private fun title(type: String, o: JSONObject, listedAt: String, next: NextEpisode? = null): TraktTitle {
        val ids = o.getJSONObject("ids")
        val genres = o.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.getString(it).replaceFirstChar(Char::uppercase) } }.orEmpty()
        return TraktTitle(
            type = type, traktId = ids.getLong("trakt"), title = o.optString("title"), year = o.optInt("year").takeIf { it > 0 },
            imdb = ids.optString("imdb").takeIf { it.startsWith("tt") }, tmdb = ids.optLong("tmdb").takeIf { it > 0 },
            overview = o.optString("overview").takeIf { it != "null" }.orEmpty(), runtime = o.optInt("runtime").takeIf { it > 0 },
            genres = genres, listedAt = listedAt, next = next,
        )
    }

    /** Shows watched lately that have an aired episode still to watch, most recently watched first. */
    private fun upNext(t: String): List<TraktTitle> {
        val watched = JSONArray(get("/sync/watched/shows?extended=noseasons", t)!!)
        val recent = (0 until watched.length()).map { watched.getJSONObject(it) }
            .sortedByDescending { it.optString("last_watched_at") }.take(25)
        return recent.mapNotNull { w ->
            val show = w.getJSONObject("show")
            val id = show.getJSONObject("ids").getLong("trakt")
            val p = runCatching { JSONObject(get("/shows/$id/progress/watched?hidden=false&specials=false", t)!!) }.getOrNull() ?: return@mapNotNull null
            val n = p.optJSONObject("next_episode") ?: return@mapNotNull null
            val full = runCatching { JSONObject(get("/shows/$id?extended=full", t)!!) }.getOrDefault(show)
            title("show", full, w.optString("last_watched_at"), NextEpisode(n.optInt("season"), n.optInt("number"), n.optString("title").takeIf { it != "null" }.orEmpty(), p.optInt("completed"), p.optInt("aired")))
        }
    }

    fun removeFromWatchlist(profileId: String, item: TraktTitle): Boolean {
        val t = token(profileId) ?: return false
        val body = JSONObject().put(if (item.type == "movie") "movies" else "shows", JSONArray().put(JSONObject().put("ids", JSONObject().put("trakt", item.traktId))))
        return post("/sync/watchlist/remove", body, t).first in 200..299
    }

    // ------------------------------------------------------------ Sending what's watched (scrobbling)

    /** What Ridge matched a playing title to: an episode or a film, by Trakt id, with a label for Settings. */
    data class Match(val type: String, val traktId: Long, val label: String)

    private fun norm(s: String) = s.lowercase().replace("&", "and").filter { it.isLetterOrDigit() }

    /** The show whose title matches exactly (punctuation aside); the most popular such show if several. */
    private fun findShow(t: String, title: String): Long? = findShowIds(t, title)?.optLong("trakt")?.takeIf { it > 0 }

    private fun findShowIds(t: String, title: String): JSONObject? = runCatching {
        val a = JSONArray(get("/search/show?query=" + java.net.URLEncoder.encode(title, "UTF-8") + "&limit=10", t)!!)
        (0 until a.length()).map { a.getJSONObject(it).getJSONObject("show") }
            .firstOrNull { norm(it.optString("title")) == norm(title) }?.getJSONObject("ids")
    }.getOrNull()

    /** The next episode to watch of a show, by the profile's Trakt progress, with the ids to find its picture. */
    data class ShowNext(val season: Int, val number: Int, val name: String, val imdb: String?, val tmdb: Long?)

    /**
     * Keep watching's Up next for a profile that connected Trakt: the next aired episode of [show] the
     * profile hasn't watched, wherever it was watched (Stremio, a phone, what Ridge sent). Success with
     * null: Trakt knows the show and nothing aired is left. Failure: not connected, or the show couldn't
     * be placed; Ridge then asks TVmaze as before.
     */
    fun nextEpisode(profileId: String, show: String): Result<ShowNext?> = runCatching {
        val t = token(profileId) ?: error("not connected")
        val ids = findShowIds(t, show) ?: error("show not found")
        val id = ids.getLong("trakt")
        val p = JSONObject(get("/shows/$id/progress/watched?hidden=false&specials=false", t) ?: error("no progress"))
        val n = p.optJSONObject("next_episode") ?: return@runCatching null
        ShowNext(
            season = n.optInt("season"), number = n.optInt("number"),
            name = n.optString("title").takeIf { it != "null" }.orEmpty(),
            imdb = ids.optString("imdb").takeIf { it.startsWith("tt") },
            tmdb = ids.optLong("tmdb").takeIf { it > 0 },
        )
    }

    /** An episode by show title and season and episode numbers. */
    fun matchEpisode(profileId: String, show: String, season: Int, number: Int): Match? {
        val t = token(profileId) ?: return null
        val id = findShow(t, show) ?: return null
        return runCatching {
            val e = JSONObject(get("/shows/$id/seasons/$season/episodes/$number", t)!!)
            Match("episode", e.getJSONObject("ids").getLong("trakt"), "$show · S$season E$number")
        }.getOrNull()
    }

    /** An episode by show title and the episode's own name; only when exactly one episode has that name. */
    fun matchEpisodeByName(profileId: String, show: String, episode: String): Match? {
        val t = token(profileId) ?: return null
        val id = findShow(t, show) ?: return null
        return runCatching {
            val seasons = JSONArray(get("/shows/$id/seasons?extended=episodes", t)!!)
            val hits = (0 until seasons.length()).flatMap { i ->
                val s = seasons.getJSONObject(i)
                val eps = s.optJSONArray("episodes") ?: return@flatMap emptyList()
                (0 until eps.length()).map { eps.getJSONObject(it) }
                    .filter { s.optInt("number") > 0 && norm(it.optString("title")) == norm(episode) }
                    .map { Triple(s.optInt("number"), it.optInt("number"), it.getJSONObject("ids").getLong("trakt")) }
            }
            hits.singleOrNull()?.let { (s, n, eid) -> Match("episode", eid, "$show · S$s E$n") }
        }.getOrNull()
    }

    /** A film by title, and by year or running time when several films share the title. */
    fun matchMovie(profileId: String, title: String, year: Int?, durationMin: Int?): Match? {
        val t = token(profileId) ?: return null
        return runCatching {
            val a = JSONArray(get("/search/movie?query=" + java.net.URLEncoder.encode(title, "UTF-8") + "&limit=10&extended=full", t)!!)
            var films = (0 until a.length()).map { a.getJSONObject(it).getJSONObject("movie") }.filter { norm(it.optString("title")) == norm(title) }
            if (films.size > 1 && year != null) films = films.filter { it.optInt("year") == year }
            if (films.size > 1 && durationMin != null) films = films.filter { kotlin.math.abs(it.optInt("runtime") - durationMin) <= 8 }
            films.singleOrNull()?.let { Match("movie", it.getJSONObject("ids").getLong("trakt"), it.optString("title") + (it.optInt("year").takeIf { y -> y > 0 }?.let { y -> " ($y)" } ?: "")) }
        }.getOrNull()
    }

    /** Trakt's scrobble: "start", "pause" or "stop" (stop at 80% or more marks it watched). Returns the HTTP code. */
    fun scrobble(profileId: String, action: String, match: Match, progress: Float): Int {
        val t = token(profileId) ?: return -1
        val body = JSONObject().put(match.type, JSONObject().put("ids", JSONObject().put("trakt", match.traktId))).put("progress", progress.toDouble())
        return post("/scrobble/$action", body, t).first
    }

    /** Takes a play back off the profile's Trakt history (Settings › Library, Undo). */
    fun removeFromHistory(profileId: String, match: Match): Boolean {
        val t = token(profileId) ?: return false
        val body = JSONObject().put(if (match.type == "movie") "movies" else "episodes", JSONArray().put(JSONObject().put("ids", JSONObject().put("trakt", match.traktId))))
        return post("/sync/history/remove", body, t).first in 200..299
    }

    private fun open(path: String, token: String?): HttpURLConnection =
        (URL(API + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 15000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("trakt-api-version", "2")
            setRequestProperty("trakt-api-key", BuildConfig.TRAKT_ID)
            setRequestProperty("User-Agent", "Ridge TV launcher")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }

    private fun get(path: String, token: String?): String? {
        val c = open(path, token)
        return try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    }

    private fun post(path: String, body: JSONObject, token: String?): Pair<Int, String?> {
        val c = open(path, token)
        return try {
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            code to (if (code in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null)
        } catch (e: Exception) { -1 to null } finally { c.disconnect() }
    }
}
