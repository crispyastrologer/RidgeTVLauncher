package app.ridge.launcher.data

import android.content.Context
import app.ridge.launcher.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Ridge is installed from GitHub, so nothing updates it by itself. This asks GitHub for the latest release
 * (at most twice a day, nothing about the TV is sent) so Settings can say when a newer Ridge is out.
 */
object Updates {
    private const val LATEST = "https://api.github.com/repos/crispyastrologer/RidgeTVLauncher/releases/latest"
    private const val PREFS = "updates"
    private const val EVERY = 12 * 60 * 60 * 1000L

    /** The newest version on GitHub, such as "1.6.0", when it's newer than this one; otherwise null. */
    suspend fun check(context: Context): String? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked", 0L) > EVERY) {
            runCatching { fetch() }.onSuccess { prefs.edit().putString("latest", it).putLong("checked", now).apply() }
        }
        prefs.getString("latest", null)?.takeIf { newer(it, BuildConfig.VERSION_NAME) }
    }

    private fun fetch(): String {
        val c = URL(LATEST).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Ridge")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            val tag = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getString("tag_name")
            return tag.removePrefix("v")
        } finally {
            c.disconnect()
        }
    }

    /** Whether version [a] comes after [b], comparing each number in turn ("1.10.0" is after "1.9.2"). */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
