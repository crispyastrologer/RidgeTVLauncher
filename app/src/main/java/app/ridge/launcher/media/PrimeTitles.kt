package app.ridge.launcher.media

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Prime Video's media session has no title, only an Amazon content id (`amzn1.dv.gti.…`). Its public page,
 * primevideo.com/detail/<id>, names the title and has a poster, so Ridge looks the id up once and keeps
 * the answer. Only the id leaves the TV, and only to Amazon.
 */
object PrimeTitles {
    const val PACKAGE = "com.amazon.amazonvideo.livingroom"
    private const val PREFIX = "amzn1.dv.gti."

    /**
     * [name] is the page's name ("Red One", or "INVINCIBLE - SEASON 4" for an episode: an episode's id opens
     * its season's page, which lists each episode by id). An episode also has its [show], [season], [episode]
     * and [episodeName]; a film its [year] and [minutes]. [imageUrl] is a wide picture: the episode's still or
     * the film's cover, not the tall poster the page shares.
     */
    data class Title(
        val name: String,
        val imageUrl: String?,
        val show: String? = null,
        val season: Int? = null,
        val episode: Int? = null,
        val isMovie: Boolean = false,
        val year: Int? = null,
        val minutes: Int? = null,
        val episodeName: String? = null,
    ) {
        /** Keep watching's title and subtitle: an episode under its show with "S4 E3 · Name", else the page's name. */
        val cardTitle: String get() = if (show != null && episode != null) show else name
        val cardSubtitle: String? get() = if (show != null && episode != null) {
            listOfNotNull(season?.let { "S$it E$episode" } ?: "E$episode", episodeName?.takeIf { it.isNotBlank() }).joinToString(" · ")
        } else null
    }

    private val known = ConcurrentHashMap<String, Title>()
    private val pending = ConcurrentHashMap.newKeySet<String>()

    fun isPrimeId(id: String?): Boolean = id != null && id.startsWith(PREFIX) && id.length < 100 && id.all { it.isLetterOrDigit() || it == '.' || it == '-' }

    /** The title if it's already known; otherwise null, and [lookUp] fetches it. */
    fun cached(id: String): Title? = known[id]

    /** Fetches the page once per id (blocking: call off the main thread). Returns null on any failure. */
    fun lookUp(id: String): Title? {
        known[id]?.let { return it }
        if (!isPrimeId(id) || !pending.add(id)) return null
        try {
            val html = (URL("https://www.primevideo.com/detail/$id/").openConnection() as HttpURLConnection).run {
                connectTimeout = 8000; readTimeout = 8000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36")
                setRequestProperty("Accept-Language", "en-GB")
                try { if (responseCode == 200) inputStream.bufferedReader().use { it.readText() } else null } finally { disconnect() }
            } ?: return null
            val raw = Regex("<title>([^<]+)</title>").find(html)?.groupValues?.get(1) ?: return null
            val name = unescape(raw).removePrefix("Prime Video:").removePrefix("Watch ").removeSuffix("| Prime Video").trim()
            if (name.isEmpty() || name.equals("Prime Video", ignoreCase = true)) return null
            val image = Regex("""property="og:image" content="([^"]+)"""").find(html)?.groupValues?.get(1)
            return details(html, id, name, image).also { known[id] = it }
        } catch (e: Exception) {
            return null
        } finally {
            pending.remove(id)
        }
    }

    /** Reads the page's data for [id]: its episode number, the season and the show, or that it's a film. */
    private fun details(html: String, id: String, name: String, image: String?): Title {
        // The page mentions the id many times, mostly as short stubs; the fields are spread over the fuller ones.
        val entries = Regex(Regex.escape("\"$id\":{")).findAll(html).map { m ->
            val end = html.indexOf("\"amzn1.dv.gti.", m.range.last).takeIf { it > 0 } ?: html.length
            html.substring(m.range.first, minOf(end, m.range.first + 8000))
        }.toList()
        fun int(key: String, s: String) = Regex(""""$key":(\d+)""").find(s)?.groupValues?.get(1)?.toIntOrNull()
        fun int(key: String) = entries.firstNotNullOfOrNull { int(key, it) }
        fun str(key: String, s: String) = Regex(""""$key":"([^"]+)"""").find(s)?.groupValues?.get(1)
        // A wide picture: this title's own cover (an episode's still), else the page's first, else the shared one.
        val wide = entries.firstNotNullOfOrNull { str("covershot", it) } ?: str("covershot", html) ?: image
        val kind = entries.firstNotNullOfOrNull { Regex(""""entityType":"([^"]+)"""").find(it)?.groupValues?.get(1) }
        val episode = int("episodeNumber")
        val minutes = int("duration")?.let { it / 60 }
        val year = int("releaseYear")
        if (episode != null) {
            val season = int("seasonNumber", html)
            val show = Regex(""""parentTitle":"([^"]+)"""").find(html)?.groupValues?.get(1)?.let(::clean)
                ?: Regex("""^(.+?) Season \d+""").find(name)?.groupValues?.get(1)
            // The entry with the episode number starts with the episode's own title.
            val episodeName = entries.firstOrNull { int("episodeNumber", it) != null }?.let { str("title", it) }?.let(::clean)?.let(::calm)
            return Title(name, wide, show = show?.let(::calm), season = season, episode = episode, year = year, minutes = minutes, episodeName = episodeName)
        }
        return Title(name, wide, isMovie = kind == "Movie", year = year, minutes = minutes)
    }

    /** Prime writes some names in capitals ("I GOTTA GET SOME AIR"): "I Gotta Get Some Air". */
    private fun calm(s: String): String =
        if (s.any { it.isLowerCase() } || s.count { it.isLetter() } < 4) s
        else s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    /** "The Grand Tour [Ultra HD]" to "The Grand Tour". */
    private fun clean(s: String) = unescape(s).replace(Regex("""\s*\[[^]]*]"""), "").trim()

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
}
