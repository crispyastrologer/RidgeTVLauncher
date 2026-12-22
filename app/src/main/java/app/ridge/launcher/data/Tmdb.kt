package app.ridge.launcher.data

import android.content.Context
import app.ridge.launcher.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** A title's pictures and the services that carry it in one country, from TMDB (where-to-watch is JustWatch data). */
data class TmdbInfo(val poster: String?, val backdrop: String?, val providers: List<String>)

/**
 * Posters, backdrops and watch providers for Library titles. One call per title (details with the watch
 * providers appended), cached on disk for three days and in memory. Only TMDB ids leave the TV.
 */
object Tmdb {
    private const val CACHE_MS = 3 * 24 * 3600_000L
    private const val IMG = "https://image.tmdb.org/t/p/"
    val available: Boolean get() = BuildConfig.TMDB_KEY.isNotBlank()
    private val memory = ConcurrentHashMap<String, TmdbInfo>()

    fun cached(type: String, id: Long, country: String): TmdbInfo? = memory["$type$id$country"]

    /** Blocking. Null when TMDB couldn't be reached and nothing is cached. */
    fun info(context: Context, type: String, id: Long, country: String): TmdbInfo? {
        val key = "$type$id$country"
        memory[key]?.let { return it }
        if (!available) return null
        val kind = if (type == "movie") "movie" else "tv"
        val file = File(File(context.cacheDir, "tmdb").apply { mkdirs() }, "$kind$id.json")
        val json = if (file.exists() && System.currentTimeMillis() - file.lastModified() < CACHE_MS) file.readText()
        else get("https://api.themoviedb.org/3/$kind/$id?api_key=${BuildConfig.TMDB_KEY}&append_to_response=watch/providers")?.also { file.writeText(it) }
            ?: file.takeIf { it.exists() }?.readText() ?: return null
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val region = o.optJSONObject("watch/providers")?.optJSONObject("results")?.optJSONObject(country)
        val names = linkedSetOf<String>()
        for (group in listOf("flatrate", "free", "ads")) {
            val a = region?.optJSONArray(group) ?: continue
            for (i in 0 until a.length()) names += a.getJSONObject(i).optString("provider_name")
        }
        val info = TmdbInfo(
            poster = o.optString("poster_path").takeIf { it.startsWith("/") }?.let { IMG + "w342" + it },
            backdrop = o.optString("backdrop_path").takeIf { it.startsWith("/") }?.let { IMG + "w1280" + it },
            providers = names.toList(),
        )
        memory[key] = info
        return info
    }

    /** An episode's still (a frame from it), else the show's backdrop, by TMDB id. */
    fun episodeStill(showId: Long, season: Int, number: Int): String? {
        if (!available) return null
        val key = "api_key=${BuildConfig.TMDB_KEY}"
        get("https://api.themoviedb.org/3/tv/$showId/season/$season/episode/$number?$key")
            ?.let { runCatching { JSONObject(it).optString("still_path") }.getOrNull() }
            ?.takeIf { it.startsWith("/") }?.let { return IMG + "w780" + it }
        return get("https://api.themoviedb.org/3/tv/$showId?$key")
            ?.let { runCatching { JSONObject(it).optString("backdrop_path") }.getOrNull() }
            ?.takeIf { it.startsWith("/") }?.let { IMG + "w780" + it }
    }

    /** A film's or show's wide backdrop by TMDB id ("movie" or "tv"). */
    fun backdrop(kind: String, id: Long): String? {
        if (!available) return null
        return get("https://api.themoviedb.org/3/$kind/$id?api_key=${BuildConfig.TMDB_KEY}")
            ?.let { runCatching { JSONObject(it).optString("backdrop_path") }.getOrNull() }
            ?.takeIf { it.startsWith("/") }?.let { IMG + "w780" + it }
    }

    /** The backdrop of the best-known film with exactly this title (punctuation and case aside), if any. */
    fun filmBackdrop(title: String): String? {
        if (!available) return null
        val q = java.net.URLEncoder.encode(title, "UTF-8")
        val json = get("https://api.themoviedb.org/3/search/movie?api_key=${BuildConfig.TMDB_KEY}&query=$q") ?: return null
        val results = runCatching { JSONObject(json).optJSONArray("results") }.getOrNull() ?: return null
        // "Four" and "4" count as the same (Disney+ says The Fantastic Four: First Steps, TMDB The Fantastic 4).
        fun key(s: String) = NUMBERS.replace(s.lowercase()) { (NUMBER_WORDS.indexOf(it.value) + 1).toString() }
            .filter { it.isLetterOrDigit() }
        val want = key(title)
        val match = (0 until results.length()).map { results.getJSONObject(it) }
            .filter { key(it.optString("title")) == want || key(it.optString("original_title")) == want }
            .maxByOrNull { it.optDouble("popularity") } ?: return null
        val path = match.optString("backdrop_path").takeIf { it.startsWith("/") }
            ?: match.optString("poster_path").takeIf { it.startsWith("/") } ?: return null
        return IMG + "w780" + path
    }

    private val NUMBER_WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
    private val NUMBERS = Regex("""\b(?:one|two|three|four|five|six|seven|eight|nine|ten)\b""")

    private fun get(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    }.getOrNull()

    /** TMDB's service names that differ from the app's label on the TV. */
    private val ALIASES = mapOf("amazonprimevideo" to "primevideo", "amazonvideo" to "primevideo", "appletv" to "appletv", "channel4" to "channel4", "itvx" to "itvx", "bbciplayer" to "iplayer")

    private fun norm(s: String) = s.lowercase().replace("plus", "").replace("with ads", "").filter { it.isLetterOrDigit() }
        .let { n -> ALIASES[n] ?: n }

    /**
     * The installed apps that carry a title, in TMDB's order (its best first). Matched by name, so any
     * installed app whose label matches a service counts, whatever its package.
     */
    fun installedApps(providers: List<String>, apps: List<LaunchableApp>): List<LaunchableApp> {
        val out = linkedSetOf<LaunchableApp>()
        for (p in providers) {
            val n = norm(p)
            if (n.length < 3) continue
            apps.firstOrNull { a -> val l = norm(a.label); l.length >= 3 && (l == n || l.contains(n) || n.contains(l)) }?.let { out += it }
        }
        return out.toList()
    }
}
