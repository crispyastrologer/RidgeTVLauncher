package app.ridge.launcher.data

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.random.Random

/** Time of day, as the photo set names it. */
enum class DaySlot { Dawn, Day, Sunset, Night }

/** A bundled photo, named `<slot>-<weather>-<n>.jpg`, for example `dawn-fog-2.jpg`. */
data class Photo(val asset: String, val key: String, val slot: String, val weather: String)

/** Who made a photo and under which licence; see docs/PHOTO-CREDITS.md. */
data class PhotoCredit(val title: String, val author: String, val licence: String, val source: String) {
    /** Where it came from: couch-tv for its scenes, otherwise Wikimedia Commons. */
    val where get() = if ("couch-tv" in source) "couch-tv" else "Wikimedia Commons"
}

object Photos {
    /** The wallpaper setting value that means "photos that follow the time and weather". */
    const val WALLPAPER_ID = "photos"

    /** How long one photo stays before the next one that fits. */
    private const val ROTATE_SECONDS = 30 * 60L

    private val NAME = Regex("^(dawn|day|sunset|night)-([a-z]+)-\\d+\\.jpg$")
    @Volatile private var photos: List<Photo>? = null
    @Volatile private var credits: Map<String, PhotoCredit>? = null

    fun all(context: Context): List<Photo> = photos ?: context.assets.list("photos").orEmpty()
        .mapNotNull { name ->
            NAME.find(name)?.let { Photo("photos/$name", name.removeSuffix(".jpg"), it.groupValues[1], it.groupValues[2]) }
        }
        .sortedBy { it.key }
        .also { photos = it }

    fun credit(context: Context, photo: Photo): PhotoCredit? {
        val map = credits ?: runCatching {
            val json = JSONObject(context.assets.open("photo-credits.json").bufferedReader().use { it.readText() })
            json.keys().asSequence().associateWith { k ->
                json.getJSONObject(k).let {
                    PhotoCredit(it.optString("title"), it.optString("author"), it.optString("licence"), it.optString("source"))
                }
            }
        }.getOrDefault(emptyMap()).also { credits = it }
        return map[photo.key]
    }

    /**
     * Dawn and sunset are the hour or so around the real sunrise and sunset where the weather is set;
     * without a forecast, rough hours stand in.
     */
    fun slot(now: LocalDateTime, sunrise: LocalDateTime?, sunset: LocalDateTime?): DaySlot {
        if (sunrise != null && sunset != null) {
            val rise = sunrise.withYear(now.year).withDayOfYear(now.dayOfYear)
            val set = sunset.withYear(now.year).withDayOfYear(now.dayOfYear)
            return when {
                now.isBefore(rise.minusMinutes(45)) -> DaySlot.Night
                now.isBefore(rise.plusMinutes(75)) -> DaySlot.Dawn
                now.isBefore(set.minusMinutes(75)) -> DaySlot.Day
                now.isBefore(set.plusMinutes(45)) -> DaySlot.Sunset
                else -> DaySlot.Night
            }
        }
        return when (now.hour) {
            in 6..7 -> DaySlot.Dawn
            in 8..15 -> DaySlot.Day
            in 16..17 -> DaySlot.Sunset
            else -> DaySlot.Night
        }
    }

    /**
     * Which photo weather tags suit the sky, best first. Four tags: clear, cloudy (fog and mist too),
     * haze (dust too) and rain. The set has no snow or storm photos.
     */
    fun weatherTags(sky: Sky?): List<String> = when (sky) {
        null, Sky.Clear -> listOf("clear", "haze")
        Sky.PartlyCloudy -> listOf("cloudy", "clear")
        Sky.Overcast, Sky.Snow -> listOf("cloudy")
        Sky.Fog -> listOf("cloudy", "haze")
        Sky.Drizzle, Sky.Rain, Sky.Storm -> listOf("rain", "cloudy")
    }

    /**
     * Photos renamed when fog joined cloudy and dust joined haze (after 1.2.1), so hidden and chosen
     * photos saved under the old names still apply.
     */
    val RENAMED = mapOf(
        "dawn-dust-1" to "dawn-haze-4",
        "dawn-fog-1" to "dawn-cloudy-4",
        "dawn-fog-2" to "dawn-cloudy-5",
        "dawn-fog-3" to "dawn-cloudy-6",
        "day-dust-1" to "day-haze-4",
        "day-dust-3" to "day-haze-5",
        "day-dust-4" to "day-haze-6",
        "day-fog-3" to "day-cloudy-6",
    )

    /**
     * The photo for now: the best weather match within the time of day, changing every 30 minutes
     * (the same choice for the whole half hour, so it doesn't jump on every recomposition).
     * With [shuffleMinutes] above 0, time and weather are ignored: any of [all], changing that often.
     */
    fun pick(all: List<Photo>, slot: DaySlot, sky: Sky?, now: LocalDateTime, shuffleMinutes: Int = 0): Photo? {
        if (all.isEmpty()) return null
        val seconds = now.toEpochSecond(ZoneOffset.UTC)
        if (shuffleMinutes > 0) return shuffled(all, "any", seconds / (shuffleMinutes * 60L))
        val s = slot.name.lowercase()
        val inSlot = all.filter { it.slot == s }.ifEmpty { all }
        val matches = weatherTags(sky).asSequence()
            .map { tag -> inSlot.filter { it.weather == tag } }
            .firstOrNull { it.isNotEmpty() } ?: inSlot
        return shuffled(matches, s, seconds / ROTATE_SECONDS)
    }

    /**
     * A shuffle without repeats: every photo comes up once before any comes back. The time blocks are taken
     * in rounds of matches.size; each round is its own fixed shuffle, so the pick for a block is the same on
     * every redraw. A round never starts with the photo the last one ended on.
     */
    private fun shuffled(matches: List<Photo>, salt: String, block: Long): Photo {
        val n = matches.size
        if (n == 1) return matches[0]
        val sorted = matches.sortedBy { it.key }
        val seed = sorted.joinToString(",") { it.key }.hashCode().toLong() * 31 + salt.hashCode()
        fun round(r: Long) = sorted.shuffled(Random(seed * 1_000_003 + r))
        val r = Math.floorDiv(block, n.toLong())
        val order = round(r).toMutableList()
        if (order[0] == round(r - 1).last()) order[0] = order[1].also { order[1] = order[0] }
        return order[Math.floorMod(block, n.toLong()).toInt()]
    }

    /** Where the clock goes on a photo, from tools/photo_masks.py. */
    data class ClockPlacement(val hasMask: Boolean, val clockTop: Int, val clockSize: Int)

    @Volatile private var placements: Map<String, ClockPlacement>? = null

    fun placement(context: Context, photo: Photo): ClockPlacement {
        val map = placements ?: runCatching {
            val json = JSONObject(context.assets.open("photo-clock.json").bufferedReader().use { it.readText() })
            json.keys().asSequence().associateWith { k ->
                json.getJSONObject(k).let { ClockPlacement(it.optBoolean("mask"), it.optInt("clockTop", 130), it.optInt("clockSize", 360)) }
            }
        }.getOrDefault(emptyMap()).also { placements = it }
        return map[photo.key] ?: ClockPlacement(false, 130, 360)
    }

    /** The scenery mask (alpha = in front of the clock), or null when the clock stays in front. */
    fun loadMask(context: Context, photo: Photo): ImageBitmap? {
        if (!placement(context, photo).hasMask) return null
        return runCatching {
            context.assets.open("photo-masks/${photo.key}.png").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }.getOrNull()
    }

    /** Decodes a photo no wider than [maxWidth] pixels. Call off the main thread. */
    fun load(context: Context, asset: String, maxWidth: Int): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(asset).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.assets.open(asset).use { BitmapFactory.decodeStream(it, null, opts) }?.asImageBitmap()
    }.getOrNull()
}
