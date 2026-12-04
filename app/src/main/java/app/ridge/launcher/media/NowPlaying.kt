package app.ridge.launcher.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Track(
    val app: String,
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    /** SystemClock.elapsedRealtime() when [positionMs] was true. */
    val at: Long,
)

/**
 * From alexandre-farah's Ridge 1.2.0. The music card: follows what Spotify or YouTube Music has playing or paused, and sends
 * previous / play-pause / next to it. Uses the media access Keep watching already has ([MediaListener]).
 * Only runs while Ridge is on screen; call [start] and [stop] on the main thread.
 */
class NowPlaying(context: Context) {
    private val permit = ComponentName(context, MediaListener::class.java)
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var current: MediaController? = null
    private var listening = false

    private val _track = MutableStateFlow<Track?>(null)
    val track = _track.asStateFlow()

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }
    private val changed = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = report()
        override fun onMetadataChanged(metadata: MediaMetadata?) = report()
        override fun onSessionDestroyed() { current = null; report() }
    }

    fun start() {
        if (listening) return
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, permit, main)
            listening = true
            follow(manager.getActiveSessions(permit))
        }.onFailure { Log.w(TAG, "Now playing not allowed (media access off)") }
    }

    fun stop() {
        if (listening) manager.removeOnActiveSessionsChangedListener(sessionsChanged)
        current?.unregisterCallback(changed)
        current = null
        listening = false
    }

    fun playPause() {
        val c = current ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() { current?.transportControls?.skipToNext() }

    /** The song the card was closed on (app and title), and whether it was paused then. */
    private var closed: Pair<String, Boolean>? = null
        set(v) { field = v; _musicClosed.value = v != null }

    /** True while the card is closed; Home then hides the "Continue" line under the clock too. */
    private val _musicClosed = MutableStateFlow(false)
    val musicClosed = _musicClosed.asStateFlow()

    /**
     * Closes the card. It stays closed for this song; it comes back for the next song, or when a song that
     * was paused when it was closed starts playing again.
     */
    fun close() {
        val t = _track.value ?: return
        closed = "${t.app}|${t.title}" to t.playing
        _track.value = null
    }

    fun previous() { current?.transportControls?.skipToPrevious() }

    /** The first followed app in the TV's list (the one that played last comes first). */
    private fun follow(list: List<MediaController>) {
        val found = list.firstOrNull { it.packageName in APPS }
        if (found != null && found.sessionToken == current?.sessionToken) return
        current?.unregisterCallback(changed)
        current = found
        found?.registerCallback(changed, main)
        report()
    }

    private fun report() {
        val c = current
        val meta = c?.metadata
        val state = c?.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING || state?.state == PlaybackState.STATE_BUFFERING
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        if (c == null || meta == null || state == null || title.isBlank() || !(playing || state.state == PlaybackState.STATE_PAUSED)) {
            _track.value = null
            return
        }
        val artist = listOf(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            .firstNotNullOfOrNull { k -> meta.getString(k)?.takeIf { it.isNotBlank() && it != title } }.orEmpty()
        val now = SystemClock.elapsedRealtime()
        var position = state.position
        if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
            position += ((now - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        }
        closed?.let { (song, wasPlaying) ->
            val same = song == "${APPS.getValue(c.packageName)}|$title"
            if (same && (wasPlaying || !playing)) { _track.value = null; return }
            closed = null
        }
        _track.value = Track(
            app = APPS.getValue(c.packageName),
            title = title,
            artist = artist,
            art = cover(meta, "$title|$artist"),
            playing = playing,
            positionMs = position.coerceAtLeast(0),
            durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION),
            at = now,
        )
    }

    private var coverSong = ""
    private var coverShown: Bitmap? = null

    /**
     * Spotify re-sends its info when the volume changes, sometimes with only its small logo. So for the same
     * song, an update without a real cover, or with a smaller one, never replaces the cover already shown.
     */
    private fun cover(meta: MediaMetadata, song: String): Bitmap? {
        val real = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val shown = coverShown?.takeIf { song == coverSong }
        if (shown != null && (real == null || real.width * real.height <= shown.width * shown.height)) return shown
        if (real == null) return meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        coverSong = song
        coverShown = real
        return real
    }

    private companion object {
        const val TAG = "RidgeMedia"
        val APPS = mapOf(
            "com.spotify.tv.android" to "Spotify",
            "com.google.android.youtube.tvmusic" to "YouTube Music",
            "com.amazon.music.tv" to "Amazon Music",
            "com.apple.android.music" to "Apple Music",
            "deezer.android.tv" to "Deezer",
            "com.aspiro.tidal" to "Tidal",
        )
    }
}
