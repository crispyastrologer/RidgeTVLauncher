package app.ridge.launcher.media

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import app.ridge.launcher.data.HistoryItem
import app.ridge.launcher.data.LauncherSettings
import app.ridge.launcher.data.RidgeDatabase
import app.ridge.launcher.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Builds Keep watching from media sessions. Android only lets a notification listener read other apps'
 * sessions, so this is granted once over ADB:
 * `adb shell cmd notification allow_listener app.ridge.launcher/app.ridge.launcher.media.MediaListener`
 */
class MediaListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private val tracked = HashMap<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    @Volatile private var activeProfile = LauncherSettings.DEFAULT_PROFILE_ID
    @Volatile private var paused = false
    @Volatile private var scrobbling = emptySet<String>()
    /** Trakt calls one at a time, so a title is matched once and its start, pause and stop stay in order. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val traktScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var manager: MediaSessionManager? = null

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> track(list.orEmpty()) }

    /** While something plays, positions only change in our clock, so save them every 30 seconds. */
    private val tick = object : Runnable {
        override fun run() {
            tracked.values.forEach { (c, _) -> if (c.playbackState?.state == PlaybackState.STATE_PLAYING) record(c) }
            main.postDelayed(this, 30_000)
        }
    }

    override fun onListenerConnected() {
        app.ridge.launcher.data.Trakt.init(applicationContext)
        app.ridge.launcher.data.Scrobbler.init(applicationContext)
        scope.launch {
            SettingsRepository(applicationContext).settings.collect {
                activeProfile = it.activeProfileId; paused = it.recordingPaused; scrobbling = it.traktScrobble
            }
        }
        val m = getSystemService(MediaSessionManager::class.java)
        manager = m
        val me = ComponentName(this, MediaListener::class.java)
        runCatching {
            m.addOnActiveSessionsChangedListener(sessionsChanged, me, main)
            track(m.getActiveSessions(me))
        }.onFailure { Log.w(TAG, "Cannot read media sessions", it) }
        main.postDelayed(tick, 30_000)
    }

    override fun onListenerDisconnected() {
        main.removeCallbacks(tick)
        runCatching { manager?.removeOnActiveSessionsChangedListener(sessionsChanged) }
        tracked.values.forEach { (c, cb) -> c.unregisterCallback(cb) }
        tracked.clear()
    }

    override fun onDestroy() {
        onListenerDisconnected()
        scope.cancel()
        traktScope.cancel()
        super.onDestroy()
    }

    private fun track(controllers: List<MediaController>) {
        val live = controllers.filter { it.packageName != packageName }
        val tokens = live.map { it.sessionToken }.toSet()
        tracked.keys.filter { it !in tokens }.forEach { token ->
            tracked.remove(token)?.let { (c, cb) -> record(c); c.unregisterCallback(cb) }
        }
        live.filter { it.sessionToken !in tracked }.forEach { c ->
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = record(c)
                override fun onPlaybackStateChanged(state: PlaybackState?) = record(c)
            }
            c.registerCallback(cb, main)
            tracked[c.sessionToken] = c to cb
            record(c)
        }
    }

    private fun record(c: MediaController) {
        val meta = c.metadata
        val state = c.playbackState
        if (app.ridge.launcher.BuildConfig.DEBUG) {
            // Debug builds: what each app publishes, for checking Keep watching per app (adb logcat -s RidgeMedia).
            val text = meta?.keySet()?.joinToString { k -> "$k=" + (runCatching { meta.getString(k) }.getOrNull() ?: runCatching { meta.getLong(k).toString() }.getOrNull() ?: "?") }
            Log.i(TAG, "session ${c.packageName} state=${state?.state} pos=${state?.position} meta=[$text]")
        }
        // Why a session isn't recorded, without its content (adb logcat -s RidgeMedia), to check new apps.
        fun skip(why: String) { Log.i(TAG, "skip ${c.packageName}: $why state=${state?.state} keys=${meta?.keySet()?.sorted()}") }
        if (paused) return skip("recording paused")
        if (meta == null || state == null) return skip("no metadata or state")
        if (state.state !in RECORDED_STATES) return skip("not playing")
        // Prime Video leaves the title empty and sends only a content id; Ridge looks the title up (PrimeTitles).
        val primeId = meta.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.takeIf { c.packageName == PrimeTitles.PACKAGE && PrimeTitles.isPrimeId(it) }
        val prime = primeId?.let { id ->
            PrimeTitles.cached(id) ?: run {
                scope.launch {
                    val t = PrimeTitles.lookUp(id)
                                        if (t != null) main.post { record(c) }
                }
                return skip("looking up the Prime title")
            }
        }
        val pkg = MusicMode.owner(applicationContext, c.packageName)
        // YouTube Music on Google TV sends songs with empty title and artist, only the cover and length.
        // Music still counts: it's saved under the app's own name, with the cover of whatever played last.
        val named = prime?.cardTitle ?: (meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))?.trim()?.takeIf { it.isNotEmpty() }
        val anonymousMusic = named == null && pkg != c.packageName
        val title = named ?: (if (anonymousMusic) appLabel(pkg) else null) ?: return skip("no title")
        val subtitle = if (prime != null) prime.cardSubtitle else listOf(
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM,
        ).firstNotNullOfOrNull { k -> meta.getString(k)?.trim()?.takeIf { it.isNotEmpty() && it != title } }
        // Prime Video sends no running time (-1); its page has one.
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0 }
            ?: prime?.minutes?.let { it * 60_000L } ?: 0L
        val position = if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
            state.position + ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        } else state.position
        val bitmap = listOf(MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            .firstNotNullOfOrNull { meta.getBitmap(it) }
        val artUri = listOf(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            .firstNotNullOfOrNull { meta.getString(it)?.takeIf { s -> s.isNotBlank() } } ?: prime?.imageUrl
        val profile = activeProfile
        if (profile in scrobbling && !anonymousMusic) {
            val playing = state.state == PlaybackState.STATE_PLAYING
            traktScope.launch {
                runCatching { app.ridge.launcher.data.Scrobbler.update(profile, pkg, title, subtitle, prime, playing, position, duration) }
            }
        }
        c.sessionActivity?.let { Sessions.remember(pkg, title, it) }
        // When an app moves on to the next video it can send the new title a moment before the new picture.
        // A new title still showing the last title's picture waits for its own (otherwise it's saved for good).
        val print = bitmap?.let(::fingerprint)
        val last = lastArt[pkg]
        val stalePicture = print != null && last != null && last.first != title && similar(last.second, print)
        if (print != null && !stalePicture) lastArt[pkg] = title to print
        val checkSaved = print != null && !stalePicture && checkedArt.add("$profile|$pkg|$title")

        scope.launch {
            val dao = RidgeDatabase.get(applicationContext).history()
            val existing = dao.find(profile, pkg, title)
            // Anonymous music keeps one card whose cover follows the song that's playing.
            // The saved picture is checked once against the one the app shows now, and replaced if it's
            // another video's (saved before the fix above).
            val saved = existing?.artPath?.takeIf { File(it).exists() }?.takeUnless { path ->
                checkSaved && print != null && BitmapFactory.decodeFile(path)?.let { !similar(fingerprint(it), print) } == true
            }?.takeUnless { prime != null && isTallPicture(it) }   // Prime's tall poster, saved before 1.6.4
            val art = (if (anonymousMusic) null else saved)
                ?: (if (stalePicture) null else saveArt(pkg, title, bitmap, artUri)) ?: existing?.artPath
            // At the end of an episode some apps (Disney+) report the same episode again at 0:00. Without
            // this the nearly finished episode went back to "from the start", so no Up next came (6 December).
            // From 80% (where Trakt counts it watched) a jump back to the start keeps it finished; playing on
            // past the first 5% (watching again) records as usual.
            val length = if (duration > 0) duration else existing?.durationMs ?: 0L
            val nearStart = position < length / 20
            val endReset = existing != null && !anonymousMusic && existing.progress >= 0.8f && nearStart &&
                sameEpisode(existing.subtitle, subtitle)
            if (endReset) Log.i(TAG, "$pkg went back to the start at the end: kept as finished")
            val keptDuration = if (endReset) maxOf(existing!!.durationMs, duration) else duration
            dao.upsert(
                HistoryItem(
                    profileId = profile,
                    packageName = pkg,
                    title = title,
                    subtitle = subtitle,
                    artPath = art,
                    positionMs = if (endReset) keptDuration else position.coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE),
                    durationMs = keptDuration,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    /**
     * Two subtitles for the same episode, allowing for one carrying more: "About a Girl" and
     * "S1:E3 About a Girl" (Disney+ sends both). Both empty (films) counts as the same.
     */
    private fun sameEpisode(a: String?, b: String?): Boolean {
        fun key(s: String?) = s.orEmpty().lowercase().filter { it.isLetterOrDigit() }
        val x = key(a); val y = key(b)
        return x == y || x.length >= 4 && y.length >= 4 && (x.endsWith(y) || y.endsWith(x))
    }

    /** Per app: the last title recorded and its picture's fingerprint. */
    private val lastArt = java.util.concurrent.ConcurrentHashMap<String, Pair<String, IntArray>>()

    /** Titles whose saved picture was already checked this run. */
    private val checkedArt = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** A picture boiled down to 8 x 8 greys, enough to tell two pictures apart, even after JPEG saving. */
    private fun fingerprint(b: Bitmap): IntArray {
        val small = Bitmap.createScaledBitmap(b, 8, 8, true)
        return IntArray(64) { i ->
            val c = small.getPixel(i % 8, i / 8)
            ((c shr 16 and 0xFF) * 3 + (c shr 8 and 0xFF) * 6 + (c and 0xFF)) / 10
        }
    }

    private fun similar(a: IntArray, b: IntArray) = a.indices.sumOf { kotlin.math.abs(a[it] - b[it]) } / a.size < 14

    private fun appLabel(pkg: String): String? = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    /** Saves artwork as a small JPEG we own, from the session's bitmap or its art URI. */
    private fun saveArt(pkg: String, title: String, bitmap: Bitmap?, uri: String?): String? = runCatching {
        val source = bitmap ?: uri?.let(::loadUri) ?: return null
        val dir = File(filesDir, "art").apply { mkdirs() }
        val file = File(dir, "${pkg}_${(title.hashCode().toLong() and 0xffffffffL)}.jpg")
        val width = 640
        val scaled = if (source.width > width) {
            Bitmap.createScaledBitmap(source, width, (source.height * width.toFloat() / source.width).toInt().coerceAtLeast(1), true)
        } else source
        file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        file.absolutePath
    }.getOrNull()

    private fun loadUri(uri: String): Bitmap? = runCatching {
        val u = Uri.parse(uri)
        when (u.scheme) {
            "http", "https" -> (URL(uri).openConnection() as HttpURLConnection).run {
                connectTimeout = 8000; readTimeout = 8000
                try { inputStream.use(BitmapFactory::decodeStream) } finally { disconnect() }
            }
            else -> contentResolver.openInputStream(u)?.use(BitmapFactory::decodeStream)
        }
    }.getOrNull()

    companion object {
        private const val TAG = "RidgeMedia"

        /** True for a portrait picture (a poster), which looks lost on a wide Keep watching card. */
        fun isTallPicture(path: String): Boolean = runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o)
            o.outHeight > o.outWidth
        }.getOrDefault(false)
        private val RECORDED_STATES = setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_PAUSED, PlaybackState.STATE_BUFFERING)

        fun isGranted(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        const val COMPONENT = "app.ridge.launcher/app.ridge.launcher.media.MediaListener"
    }
}

/** The app's own "open what's playing" intent, kept while the process lives, so a card can resume exactly. */
object Sessions {
    private val intents = ConcurrentHashMap<String, PendingIntent>()
    fun remember(pkg: String, title: String, intent: PendingIntent) { intents["$pkg/$title"] = intent }
    fun intentFor(pkg: String, title: String): PendingIntent? = intents["$pkg/$title"]
}
