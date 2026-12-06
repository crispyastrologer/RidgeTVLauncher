package app.ridge.launcher.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime

/** One Open-Meteo reading: now, plus today's high and low. Temperatures in Celsius. */
data class WeatherReading(
    val temperature: Double,
    val code: Int,
    val isDay: Boolean,
    val high: Double,
    val low: Double,
    val fetchedAt: Long,
    /** Today's sunrise and sunset in the place's local time, like "2026-11-30T07:42". */
    val sunrise: String? = null,
    val sunset: String? = null,
    /** Humidity now (%), today's highest UV index, US air quality index now and dust (ug/m3); each may be missing. */
    val humidity: Int? = null,
    val uv: Double? = null,
    val aqi: Int? = null,
    val dust: Double? = null,
) {
    /** The air in one word (US air quality index, as in My TV Home); "Dust" when dust is the story. */
    val airWord: String?
        get() = aqi?.let { a ->
            if ((dust ?: 0.0) >= 70) "Dust" else when { a <= 50 -> "Good"; a <= 100 -> "Fair"; a <= 150 -> "Poor"; a <= 200 -> "Unhealthy"; else -> "Hazardous" }
        }
    val sunriseTime: LocalDateTime? get() = sunrise?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
    val sunsetTime: LocalDateTime? get() = sunset?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    fun toJson(): String = JSONObject()
        .put("t", temperature).put("code", code).put("day", isDay).put("hi", high).put("lo", low).put("at", fetchedAt)
        .put("rise", sunrise).put("set", sunset)
        .put("rh", humidity).put("uv", uv).put("aqi", aqi).put("dust", dust)
        .toString()

    companion object {
        fun fromJson(json: String): WeatherReading? = runCatching {
            val o = JSONObject(json)
            WeatherReading(
                o.getDouble("t"), o.getInt("code"), o.getBoolean("day"), o.getDouble("hi"), o.getDouble("lo"), o.getLong("at"),
                o.optString("rise").takeIf { it.isNotBlank() }, o.optString("set").takeIf { it.isNotBlank() },
                o.number("rh")?.toInt(), o.number("uv"), o.number("aqi")?.toInt(), o.number("dust"),
            )
        }.getOrNull()
    }
}

private fun JSONObject.number(key: String): Double? = if (has(key) && !isNull(key)) getDouble(key) else null

/** A place search result, shown as "Name, Region, Country". */
data class PlaceResult(val name: String, val region: String?, val country: String?, val latitude: Double, val longitude: Double, val countryCode: String? = null) {
    val longName: String get() = listOfNotNull(name, region, country).joinToString(", ")
    /** What the home screen shows: "Lisbon, Portugal" style, the place and its region (or country). */
    val shortName: String get() = "$name, ${region?.takeIf { it != name } ?: country ?: ""}".trimEnd(',', ' ')
}

/** What the wallpaper should do for a reading. */
enum class Sky { Clear, PartlyCloudy, Overcast, Fog, Drizzle, Rain, Snow, Storm }

data class Condition(val sky: Sky, val night: Boolean, val level: Int /* 0 light, 1 moderate, 2 heavy */)

/** Open-Meteo talks WMO weather codes. */
object Wmo {
    fun describe(code: Int): String = when (code) {
        0 -> "Clear"; 1 -> "Mostly clear"; 2 -> "Partly cloudy"; 3 -> "Overcast"
        45, 48 -> "Fog"
        51 -> "Light drizzle"; 53 -> "Drizzle"; 55 -> "Heavy drizzle"; 56, 57 -> "Freezing drizzle"
        61 -> "Light rain"; 63 -> "Rain"; 65 -> "Heavy rain"; 66, 67 -> "Freezing rain"
        71 -> "Light snow"; 73 -> "Snow"; 75 -> "Heavy snow"; 77 -> "Snow grains"
        80, 81 -> "Showers"; 82 -> "Heavy showers"; 85, 86 -> "Snow showers"
        95 -> "Thunderstorm"; 96, 99 -> "Thunderstorm with hail"
        else -> ""
    }

    fun condition(code: Int, isDay: Boolean): Condition {
        val sky = when {
            code <= 1 -> Sky.Clear
            code == 2 -> Sky.PartlyCloudy
            code == 3 -> Sky.Overcast
            code <= 48 -> Sky.Fog
            code <= 57 -> Sky.Drizzle
            code <= 67 || code in 80..82 -> Sky.Rain
            code <= 77 || code == 85 || code == 86 -> Sky.Snow
            else -> Sky.Storm
        }
        val level = when (code) {
            55, 57, 65, 67, 75, 82, 86, 99 -> 2
            51, 56, 61, 66, 71, 77, 80, 85 -> 0
            else -> 1
        }
        return Condition(sky, night = !isDay, level = level)
    }
}

/** Open-Meteo needs no key. Both calls block; run them off the main thread. */
object OpenMeteo {
    private fun get(url: String): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }

    fun search(query: String): List<PlaceResult> {
        val q = URLEncoder.encode(query, "UTF-8")
        val results = get("https://geocoding-api.open-meteo.com/v1/search?count=5&language=en&format=json&name=$q").optJSONArray("results")
            ?: return emptyList()
        return (0 until results.length()).map { i ->
            val o = results.getJSONObject(i)
            PlaceResult(
                name = o.getString("name"),
                region = o.optString("admin1").takeIf { it.isNotBlank() },
                country = o.optString("country").takeIf { it.isNotBlank() },
                latitude = o.getDouble("latitude"),
                longitude = o.getDouble("longitude"),
                countryCode = o.optString("country_code").takeIf { it.length == 2 }?.uppercase(),
            )
        }
    }

    fun forecast(place: Place): WeatherReading {
        val o = get(
            "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
                "&current=temperature_2m,weather_code,is_day,relative_humidity_2m&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max&timezone=auto&forecast_days=1",
        )
        val now = o.getJSONObject("current")
        val daily = o.getJSONObject("daily")
        // Air quality is a second service; the weather still shows without it.
        val air = runCatching {
            get("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${place.latitude}&longitude=${place.longitude}&current=us_aqi,dust")
                .getJSONObject("current")
        }.getOrNull()
        return WeatherReading(
            temperature = now.getDouble("temperature_2m"),
            code = now.getInt("weather_code"),
            isDay = now.getInt("is_day") == 1,
            high = daily.getJSONArray("temperature_2m_max").getDouble(0),
            low = daily.getJSONArray("temperature_2m_min").getDouble(0),
            fetchedAt = System.currentTimeMillis(),
            sunrise = daily.optJSONArray("sunrise")?.optString(0)?.takeIf { it.isNotBlank() },
            sunset = daily.optJSONArray("sunset")?.optString(0)?.takeIf { it.isNotBlank() },
            humidity = now.number("relative_humidity_2m")?.toInt(),
            uv = daily.optJSONArray("uv_index_max")?.optDouble(0)?.takeIf { !it.isNaN() },
            aqi = air?.number("us_aqi")?.toInt(),
            dust = air?.number("dust"),
        )
    }
}
