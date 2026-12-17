package dev.mono.remote.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Lets Android hand us other apps' media sessions (an app must be an enabled notification listener
 * for that). It never reads or touches notifications. Android keeps it running in the background,
 * which is what lets [KeepPlaying] continue the music after an album ends while Mono is closed.
 */
class SpotifyListener : NotificationListenerService() {
    private var watcher: LocalSpotify? = null
    private var keepPlaying: KeepPlaying? = null

    override fun onListenerConnected() {
        if (watcher != null) return
        val keep = KeepPlaying(applicationContext, MonoGraph.api(applicationContext))
        val w = LocalSpotify(applicationContext)
        w.onChange = { keep.onTrack(w.track.value) }
        w.start()
        watcher = w
        keepPlaying = keep
    }

    override fun onListenerDisconnected() {
        watcher?.stop()
        keepPlaying?.close()
        watcher = null
        keepPlaying = null
    }

    override fun onDestroy() {
        onListenerDisconnected()
        super.onDestroy()
    }
}

/** What Spotify's own media session on this phone says is playing. */
data class LocalTrack(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val positionMs: Long,
    /** elapsedRealtime when [positionMs] was reported. */
    val stamp: Long,
    val paused: Boolean,
    /** Cover as a web URL, if Spotify gives one. */
    val artUrl: String?,
    /** Cover as a bitmap, if Spotify gives one. */
    val art: Bitmap?,
)

/**
 * Follows the Spotify app on this phone directly through its media session (the same thing the
 * lock-screen player uses). Unlike the Web API this can't "lose" the phone: as long as Spotify is
 * open, we see it, instantly and without the network. Needs Notification access.
 */
class LocalSpotify(private val context: Context) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, SpotifyListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("local_spotify", Context.MODE_PRIVATE)

    private var controller: MediaController? = null
    private var started = false

    /** Called on the main thread whenever [track] changes. */
    var onChange: (() -> Unit)? = null

    private val _track = MutableStateFlow<LocalTrack?>(null)
    val track: StateFlow<LocalTrack?> = _track

    private val _hasAccess = MutableStateFlow(false)
    val hasAccess: StateFlow<Boolean> = _hasAccess

    private val _promptDismissed = MutableStateFlow(prefs.getBoolean(KEY_DISMISSED, false))
    /** The user closed the "allow access" prompt: don't nag again. */
    val promptDismissed: StateFlow<Boolean> = _promptDismissed

    /** Spotify's playback controls, when its session is available. */
    val controls: MediaController.TransportControls? get() = controller?.transportControls

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { attach(it) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = attach(null)
    }

    /** Start following Spotify (safe to call repeatedly; re-checks access each time). */
    fun start() {
        _hasAccess.value = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        if (!_hasAccess.value || started) return
        try {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener, main)
            started = true
            attach(sessions.getActiveSessions(listener))
        } catch (e: SecurityException) {
            Log.w(TAG, "No media session access", e)
            _hasAccess.value = false
        }
    }

    fun stop() {
        if (started) runCatching { sessions.removeOnActiveSessionsChangedListener(sessionsChanged) }
        started = false
        attach(null)
    }

    /** Opens the system screen where Notification access is switched on. */
    fun openAccessSettings() {
        val component = listener.flattenToString()
        val detail = Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS")
            .putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val target = if (android.os.Build.VERSION.SDK_INT >= 30 &&
            detail.resolveActivity(context.packageManager) != null) detail else list
        runCatching { context.startActivity(target) }.onFailure { runCatching { context.startActivity(list) } }
    }

    fun dismissPrompt() {
        prefs.edit().putBoolean(KEY_DISMISSED, true).apply()
        _promptDismissed.value = true
    }

    private fun attach(list: List<MediaController>?) {
        val spotify = list?.firstOrNull { it.packageName == SPOTIFY_PACKAGE }
        if (spotify?.sessionToken == controller?.sessionToken && (spotify == null) == (controller == null)) {
            if (spotify == null) publish()
            return
        }
        controller?.unregisterCallback(callback)
        controller = spotify
        spotify?.registerCallback(callback, main)
        publish()
    }

    private fun publish() {
        val c = controller
        val m = c?.metadata
        val ps = c?.playbackState
        val title = m?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val next = if (c == null || m == null || title.isEmpty() || ps == null ||
            ps.state == PlaybackState.STATE_NONE || ps.state == PlaybackState.STATE_STOPPED
        ) null else {
            val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty()
            val id = m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID).orEmpty()
            val artUrl = listOf(
                MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
                MediaMetadata.METADATA_KEY_ART_URI,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
            ).firstNotNullOfOrNull { k -> m.getString(k)?.takeIf { it.startsWith("http") } }
            val stamp = ps.lastPositionUpdateTime.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
            LocalTrack(
                uri = id.ifEmpty { "local:$title\u0000$artist" },
                title = title,
                artist = artist,
                album = m.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
                durationMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0),
                positionMs = ps.position.coerceAtLeast(0),
                stamp = stamp,
                paused = ps.state != PlaybackState.STATE_PLAYING,
                artUrl = artUrl,
                art = if (artUrl != null) null
                    else m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART),
            )
        }
        if (next == _track.value) return
        _track.value = next
        onChange?.invoke()
    }

    private companion object {
        const val TAG = "Mono"
        const val SPOTIFY_PACKAGE = "com.spotify.music"
        const val KEY_DISMISSED = "prompt_dismissed"
    }
}
