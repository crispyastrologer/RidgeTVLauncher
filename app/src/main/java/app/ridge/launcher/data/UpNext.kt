package app.ridge.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

/** The episode after one the profile finished, shown as an "Up next" card. */
data class UpNextItem(
    val packageName: String,
    val show: String,
    val season: Int,
    val number: Int,
    val episodeName: String,
    val artPath: String?,
    val imdbId: String?,
    /** When the finished episode was last seen, so the card sorts with the rest of the shelf. */
    val updatedAt: Long,
) {
    val label: String get() = "S$season E$number" + if (episodeName.isNotBlank()) " · $episodeName" else ""
}

/**
 * Finds the next episode. For a profile that connected Trakt, from its Trakt progress (so episodes watched
 * anywhere count), with TMDB's still for the picture; otherwise, or when Trakt can't place the show, with
 * TVmaze (free, no key). Only the show's title leaves the TV. TVmaze data is cached for 12 hours in
 * filesDir/upnext, Trakt's answers for 30 minutes in memory, so the shelf doesn't refetch on every look.
 */
object UpNext {
    private const val CACHE_MS = 12 * 60 * 60 * 1000L
    /** "S1:E8", "S4 E7", "S3E5", "Series 1: Episode 1", "Season 2, Episode 3", and iPlayer's "Series 1: 2. Title". */
    private val SE = Regex("""(?:Series|Season|S)\s*(\d{1,2})\s*[:·.,\-]?\s*(?:(?:Episode|Ep|E)\s*|(?=\d{1,3}\.))(\d{1,3})""", RegexOption.IGNORE_CASE)

    private data class Episode(val id: Long, val season: Int, val number: Int, val name: String, val airdate: String?, val image: String?)
    private data class Show(val name: String, val imdb: String?, val image: String?, val episodes: List<Episode>)

    private const val TRAKT_MS = 30 * 60 * 1000L
    private val fromTrakt = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Result<UpNextItem?>>>()

    /** "Invincible - Season 4" (Prime's page) to "Invincible"; null when the title names no season. */
    private fun withoutSeason(title: String): String? =
        Regex("""^(.+?\S)[\s:\-–—,.]+(?:season|series)\s*\d+\b.*$""", RegexOption.IGNORE_CASE).find(title)?.groupValues?.get(1)

    /** Blocking; call off the main thread. Null when there's no aired next episode or the show can't be placed. */
    fun next(context: Context, item: HistoryItem): UpNextItem? {
        traktNext(context, item)?.let { r -> if (r.isSuccess) return r.getOrNull() }
        return tvmazeNext(context, item)
    }

    /**
     * Up next from the profile's Trakt progress. Only for things that are clearly episodes, so a film or a
     * video never turns into a show of the same name. Null: not Trakt's to answer.
     * A failed result: Trakt couldn't place the show, or its progress is behind what Ridge saw finish
     * (sending was off), so TVmaze answers instead.
     */
    private fun traktNext(context: Context, item: HistoryItem): Result<UpNextItem?>? {
        if (item.profileId !in Trakt.accounts.value) return null
        val bare = withoutSeason(item.title)
        // Clearly an episode: "S1 E2" in the subtitle, a season in the title, or Disney+'s episode name.
        // YouTube videos and songs never go to Trakt.
        val episode = SE.containsMatchIn(item.subtitle.orEmpty()) || bare != null ||
            item.packageName == Scrobbler.DISNEY && !item.subtitle.isNullOrBlank()
        if (!episode) return null
        val key = "${item.profileId}|${item.packageName}|${item.title}|${item.subtitle.orEmpty()}"
        fromTrakt[key]?.let { (at, r) -> if (System.currentTimeMillis() - at < TRAKT_MS) return r }
        val seen = SE.find(item.subtitle.orEmpty())
        val r = Trakt.nextEpisode(item.profileId, bare ?: item.title).mapCatching { n ->
            // Trakt has the whole show watched (a rewatch, say) but Ridge just saw an episode finish:
            // what Ridge saw wins, and TVmaze names the episode after it.
            if (n == null && seen != null) error("Trakt has nothing left, a rewatch")
            n ?: return@mapCatching null
            seen?.let { m ->
                val s = m.groupValues[1].toInt(); val e = m.groupValues[2].toInt()
                if (n.season < s || n.season == s && n.number <= e) error("Trakt is behind")
            }
            UpNextItem(
                packageName = item.packageName,
                show = item.title,
                season = n.season,
                number = n.number,
                episodeName = n.name,
                artPath = n.tmdb?.let { id -> Tmdb.episodeStill(id, n.season, n.number)?.let { saveImage(context, "tmdb${id}s${n.season}e${n.number}", it) } },
                imdbId = n.imdb,
                updatedAt = item.updatedAt,
            )
        }
        fromTrakt[key] = System.currentTimeMillis() to r
        android.util.Log.i("RidgeUpNext", "${item.packageName}: " + r.fold({ if (it == null) "Trakt: nothing left" else "Trakt: S${it.season} E${it.number}, picture ${it.artPath != null}" }, { "Trakt couldn't (${it.message}), TVmaze instead" }))
        return r
    }

    private fun tvmazeNext(context: Context, item: HistoryItem): UpNextItem? = runCatching {
        val show = show(context, item.title) ?: return null
        val sub = item.subtitle.orEmpty()
        val index = SE.find(sub)?.let { m ->
            val s = m.groupValues[1].toInt(); val e = m.groupValues[2].toInt()
            show.episodes.indexOfFirst { it.season == s && it.number == e }
        } ?: show.episodes.indexOfFirst { sub.isNotBlank() && (it.name.equals(sub, true) || sub.contains(it.name, true) && it.name.length > 3) }
        if (index < 0 || index + 1 >= show.episodes.size) return null
        val next = show.episodes[index + 1]
        val aired = next.airdate?.let { runCatching { !LocalDate.parse(it).isAfter(LocalDate.now()) }.getOrDefault(false) } ?: false
        if (!aired) return null
        UpNextItem(
            packageName = item.packageName,
            show = item.title,
            season = next.season,
            number = next.number,
            episodeName = next.name,
            artPath = (next.image ?: show.image)?.let { saveImage(context, "ep${next.id}", it) },
            imdbId = show.imdb,
            updatedAt = item.updatedAt,
        )
    }.getOrNull()

    /**
     * A picture for an episode the app sent without artwork. Only when the subtitle names an episode
     * ("Series 1: Episode 1"), so a YouTube video never borrows a random show's picture.
     */
    fun episodeArt(context: Context, item: HistoryItem): String? = runCatching {
        val m = SE.find(item.subtitle.orEmpty()) ?: return null
        val show = show(context, item.title) ?: return null
        val s = m.groupValues[1].toInt(); val e = m.groupValues[2].toInt()
        val ep = show.episodes.firstOrNull { it.season == s && it.number == e }
        val url = ep?.image ?: show.image ?: return null
        saveImage(context, ep?.let { "ep${it.id}" } ?: "show${item.title.lowercase().hashCode()}", url)
    }.getOrNull()

    /** A studio's name in front of a film's title, as Disney+ sends some: "Marvel Studios' ", "Disney and Pixar's ". */
    private val STUDIO = Regex("""^(?:Marvel Studios|Disney and Pixar|Disney Pixar|Disney|Pixar|Lucasfilm|DreamWorks)['’]s?\s+""", RegexOption.IGNORE_CASE)

    /** Films already looked up this run without a picture found, so each is asked for once. */
    private val filmTried = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * A film an app sent without a picture (Disney+ sends only the title and length): TMDB's backdrop for
     * the film of exactly that title, less a studio's name in front ("Marvel Studios' The Avengers"). A film
     * opened but never played has no length, so only short clips are left out. Only the title leaves the TV.
     * Kept on disk like episode pictures.
     */
    fun filmArt(context: Context, item: HistoryItem): String? = runCatching {
        if (!item.subtitle.isNullOrBlank() || item.durationMs in 1 until 20 * 60_000L || !Tmdb.available) return null
        val key = "film${item.title.lowercase().filter { it.isLetterOrDigit() }.hashCode().toLong() and 0xffffffffL}"
        File(File(context.filesDir, "art"), "upnext_$key.jpg").takeIf { it.exists() }?.let { return it.absolutePath }
        if (!filmTried.add(key)) return null
        val url = Tmdb.filmBackdrop(item.title) ?: STUDIO.find(item.title)?.let { Tmdb.filmBackdrop(item.title.substring(it.range.last + 1)) } ?: return null
        saveImage(context, key, url)
    }.getOrNull()

    private fun show(context: Context, title: String): Show? {
        val dir = File(context.filesDir, "upnext").apply { mkdirs() }
        val file = File(dir, "${title.lowercase().hashCode().toLong() and 0xffffffffL}.json")
        val json = if (file.exists() && System.currentTimeMillis() - file.lastModified() < CACHE_MS) {
            file.readText()
        } else {
            val q = URLEncoder.encode(title, "UTF-8")
            val text = get("https://api.tvmaze.com/singlesearch/shows?q=$q&embed=episodes") ?: return null
            file.writeText(text)
            text
        }
        val o = JSONObject(json)
        val eps = o.optJSONObject("_embedded")?.optJSONArray("episodes") ?: JSONArray()
        return Show(
            name = o.optString("name"),
            imdb = o.optJSONObject("externals")?.optString("imdb")?.takeIf { it.startsWith("tt") },
            image = o.optJSONObject("image")?.optString("original")?.takeIf { it.startsWith("http") },
            episodes = (0 until eps.length()).map { i ->
                eps.getJSONObject(i).let {
                    Episode(
                        id = it.optLong("id"),
                        season = it.optInt("season"),
                        number = it.optInt("number"),
                        name = it.optString("name"),
                        airdate = it.optString("airdate").takeIf { d -> d.isNotBlank() },
                        image = it.optJSONObject("image")?.optString("original")?.takeIf { u -> u.startsWith("http") },
                    )
                }
            }.filter { it.number > 0 },
        )
    }

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        return try {
            if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally { c.disconnect() }
    }

    private fun saveImage(context: Context, key: String, url: String): String? = runCatching {
        val dir = File(context.filesDir, "art").apply { mkdirs() }
        val file = File(dir, "upnext_$key.jpg")
        if (file.exists()) return file.absolutePath
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        val bmp = try { c.inputStream.use(BitmapFactory::decodeStream) } finally { c.disconnect() } ?: return null
        val scaled = if (bmp.width > 640) Bitmap.createScaledBitmap(bmp, 640, bmp.height * 640 / bmp.width, true) else bmp
        file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        file.absolutePath
    }.getOrNull()
}
