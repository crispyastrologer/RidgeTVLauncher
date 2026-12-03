package app.ridge.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import app.ridge.launcher.media.MusicMode

/**
 * From alexandre-farah's Ridge 1.2.0.
 * What apps themselves suggest: the rows they post to Android TV's shared lists (the ones Google TV's
 * home draws). Reading other apps' rows needs READ_TV_LISTINGS, switched on once over ADB:
 * `adb shell pm grant app.ridge.launcher android.permission.READ_TV_LISTINGS`. Only rows an app marks
 * searchable are visible. Netflix posts only what you're part way through; some apps post nothing.
 */
data class Suggestion(
    /** The dock app it belongs under. */
    val packageName: String,
    /** The app that posted it, which also opens it. */
    val source: String,
    val kind: Kind,
    /** The app's own name for its list, such as "Subscriptions"; empty when it has none. */
    val list: String,
    val title: String,
    val detail: String,
    val art: String?,
    val link: String?,
    val progress: Float,
    /** A wide (landscape) picture for the card: the row's own when it has one, else looked up (Stremio). */
    val wideArt: String? = null,
    /** The IMDb id in the row's link ("tt0944947") and whether it's a "series" or "movie", when present. */
    val imdb: String? = null,
    val imdbType: String? = null,
) {
    enum class Kind { ForYou, Playlist, Continue }
}

object Suggestions {
    private const val PERMISSION = "android.permission.READ_TV_LISTINGS"
    private const val PLAYLIST = 10

    /** Empty without the permission, or when no app posts anything. Blocks; run it off the main thread. */
    fun load(context: Context): List<Suggestion> {
        if (context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val lists = HashMap<Long, String>()
        read(context, "channel", "_id", "display_name") { lists[it.getLong(0)] = it.getString(1).orEmpty() }

        val posted = ArrayList<Pair<Int, Suggestion>>()
        read(context, "preview_program", "package_name", "type", "title", "poster_art_uri", "intent_uri", "channel_id", "weight", "thumbnail_uri", "poster_art_aspect_ratio", "thumbnail_aspect_ratio") { c ->
            val source = c.getString(0) ?: return@read
            val title = c.getString(2)?.takeIf { it.isNotBlank() } ?: return@read
            val list = lists[c.getLong(5)].orEmpty()
            var owner = source
            var kind = if (c.getInt(1) == PLAYLIST) Suggestion.Kind.Playlist else Suggestion.Kind.ForYou
            if (source == MusicMode.YOUTUBE) {
                // YouTube posts YouTube Music's playlists among its own lists; Trending isn't about you.
                if (list == "Trending") return@read
                if (list == "YouTube Music") {
                    owner = MusicMode.YOUTUBE_MUSIC
                    kind = Suggestion.Kind.Playlist
                } else kind = Suggestion.Kind.ForYou
            }
            val link = c.getString(4)
            val (imdb, type) = imdbOf(link)
            posted += c.getInt(6) to Suggestion(
                owner, source, kind, list, title, "", web(c.getString(3)), link, 0f,
                wideArt = wide(c.getString(3), c.getInt(9), c.getString(7), c.getInt(8)), imdb = imdb, imdbType = type,
            )
        }
        // YouTube's recommendations come before its subscriptions; otherwise each app's own order (weight).
        val suggested = posted.sortedWith(
            compareBy<Pair<Int, Suggestion>> { if (it.second.list == "Subscriptions") 1 else 0 }.thenByDescending { it.first },
        ).map { it.second }

        val resume = ArrayList<Pair<Long, Suggestion>>()
        read(
            context, "watch_next_program", "package_name", "title", "episode_title", "poster_art_uri", "intent_uri",
            "last_playback_position_millis", "duration_millis", "last_engagement_time_utc_millis",
            "thumbnail_uri", "poster_art_aspect_ratio", "thumbnail_aspect_ratio",
        ) { c ->
            val source = c.getString(0) ?: return@read
            val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: return@read
            val link = c.getString(4)?.takeIf { it.isNotBlank() } ?: return@read
            val length = c.getLong(6)
            val progress = if (length > 0) (c.getLong(5).toFloat() / length).coerceIn(0f, 1f) else 0f
            val (imdb, type) = imdbOf(link)
            val item = Suggestion(
                source, source, Suggestion.Kind.Continue, "", title, c.getString(2).orEmpty(), web(c.getString(3)), link, progress,
                wideArt = wide(c.getString(3), c.getInt(9), c.getString(8), c.getInt(10)), imdb = imdb, imdbType = type,
            )
            resume += c.getLong(7) to item
        }
        return suggested + resume.sortedByDescending { it.first }.map { it.second }
    }

    private fun web(url: String?) = url?.takeIf { it.startsWith("https://") }

    /** Android TV's aspect codes: 0 is 16:9, 1 is 3:2, 2 is 4:3 (the wide ones). */
    private fun isWide(aspect: Int) = aspect in 0..2

    /**
     * The row's wide picture: its thumbnail, when it has one and calls it wide. Posters are never trusted
     * as wide: 0 (16:9) is also the code apps leave when they don't say (Stremio's upright posters do).
     */
    @Suppress("UNUSED_PARAMETER")
    private fun wide(poster: String?, posterAspect: Int, thumbnail: String?, thumbnailAspect: Int): String? =
        web(thumbnail)?.takeIf { isWide(thumbnailAspect) }

    /** The IMDb id (and kind) in a row's link, such as Stremio's stremio:///detail/series/tt0944947/... */
    private fun imdbOf(link: String?): Pair<String?, String?> {
        val m = Regex("(series|movie)[/%2F]+(tt\\d{5,10})").find(link ?: return null to null)
            ?: Regex("tt\\d{5,10}").find(link)?.let { return it.value to null }
            ?: return null to null
        return m.groupValues[2] to m.groupValues[1]
    }

    private val cinemeta = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * Fills in wide pictures for rows that only have posters but name an IMDb id (Stremio's): the
     * "background" from Cinemeta, Stremio's own public catalogue (only the IMDb id is sent). Blocks.
     */
    fun widen(items: List<Suggestion>): List<Suggestion> = items.map { s ->
        if (s.wideArt != null || s.imdb == null) return@map s
        val art = cinemeta[s.imdb] ?: runCatching {
            val types = listOfNotNull(s.imdbType) + listOf("series", "movie").filter { it != s.imdbType }
            types.firstNotNullOfOrNull { type ->
                val c = java.net.URL("https://v3-cinemeta.strem.io/meta/$type/${s.imdb}.json").openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000
                try {
                    if (c.responseCode != 200) null
                    else org.json.JSONObject(c.inputStream.bufferedReader().readText()).optJSONObject("meta")
                        ?.optString("background")?.takeIf { it.startsWith("https://") }
                } finally { c.disconnect() }
            }
        }.getOrNull()?.also { cinemeta[s.imdb] = it }
        if (art != null) s.copy(wideArt = art) else s
    }

    private fun read(context: Context, table: String, vararg columns: String, row: (Cursor) -> Unit) {
        // The provider rejects any filter from an ordinary app, so ask for everything and sort it here.
        runCatching {
            context.contentResolver.query(Uri.parse("content://android.media.tv/$table"), arrayOf(*columns), null, null, null)
                ?.use { c -> while (c.moveToNext()) row(c) }
        }
    }

    /**
     * The suggestion's own link, held to the app that posted it: another app's text must not be able to
     * start anything else. False when there is no usable link.
     */
    fun open(context: Context, item: Suggestion): Boolean {
        val link = item.link ?: return false
        return runCatching {
            val intent = Intent.parseUri(link, Intent.URI_INTENT_SCHEME)
            intent.selector = null
            intent.clipData = null
            if (intent.component?.packageName != item.source) intent.component = null
            intent.setPackage(item.source)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(intent)
        }.isSuccess
    }
}
