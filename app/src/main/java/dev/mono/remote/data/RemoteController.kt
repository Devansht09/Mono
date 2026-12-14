package dev.mono.remote.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class NowPlaying(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val positionMs: Long,
    /** elapsedRealtime when [positionMs] was reported. */
    val stamp: Long,
    val paused: Boolean,
    val shuffle: Boolean,
    /** 0 = off, 1 = repeat one track, 2 = repeat the whole context. */
    val repeatMode: Int,
    val canNext: Boolean,
    val canPrev: Boolean,
    val canSeek: Boolean,
    /** Every credited artist, in order (each name links to its own page). */
    val artists: List<ArtistRef> = emptyList(),
    /** Cover URL; matches [Artwork.key] once that cover has loaded. */
    val imageUrl: String? = null,
) {
    fun positionAt(now: Long): Long =
        if (paused) positionMs else (positionMs + (now - stamp)).coerceIn(0, durationMs)
}

/** Album art plus colours pulled from it for the now-playing background. */
data class Artwork(
    val key: String,
    val image: ImageBitmap,
    val colors: List<Color>,
)

sealed interface Connection {
    data object Idle : Connection
    data object Connecting : Connection
    data object Connected : Connection
    data class Failed(val message: String, val needsSpotifyOpen: Boolean = false) : Connection
}

/**
 * Controls playback through the Spotify Web API (Spotify Connect). The Spotify app on the phone
 * plays the audio; we read its state by polling and send commands over HTTPS.
 *
 * (The App Remote SDK would push state instead, but its in-app authorization is broken on current
 * Spotify versions, so this avoids it entirely.)
 */
class RemoteController(
    private val appContext: Context,
    private val api: SpotifyApi,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val images = ImageLoader(appContext)
    private var pollJob: Job? = null
    private var refreshJob: Job? = null

    /** Bumped by every command so a poll that started earlier can't overwrite optimistic state. */
    private var epoch = 0

    private val _connection = MutableStateFlow<Connection>(Connection.Idle)
    val connection: StateFlow<Connection> = _connection

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying

    private val _artwork = MutableStateFlow<Artwork?>(null)
    val artwork: StateFlow<Artwork?> = _artwork

    private val _playingFrom = MutableStateFlow<String?>(null)
    val playingFrom: StateFlow<String?> = _playingFrom

    private val _liked = MutableStateFlow(false)
    val liked: StateFlow<Boolean> = _liked

    /** After a play command: the track we expect, and until when stale polls are ignored. */
    private var pendingUri: String? = null
    private var pendingUntil = 0L
    /** Tracks we've optimistically moved past: a poll still reporting one of these is stale. */
    private val staleUris = HashSet<String>()

    private val _currentUri = MutableStateFlow<String?>(null)
    /** Just the playing track URI; changes rarely, so lists can observe it cheaply. */
    val currentUri: StateFlow<String?> = _currentUri

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private var lastImageUrl: String? = null
    private var lastTrack: String? = null

    // Instant skips: what's up next (from Spotify's queue) and what played before (seen here),
    // so next/previous can show the new song the moment they're tapped. Covers are pre-decoded.
    @Volatile private var upNext: Song? = null
    private val history = ArrayDeque<Song>()
    @Volatile private var goingBack = false
    private val artCache = object : LinkedHashMap<String, Artwork>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Artwork>?) = size > 8
    }
    private var queueJob: Job? = null
    /** Track whose "up next" we've already looked up (so it isn't re-fetched every poll). */
    @Volatile private var queueFor: String? = null
    private var emptySince = 0L
    /** Commands go out one at a time: a burst of skips mustn't race each other at Spotify. */
    private val commandLock = Mutex()
    private var lastContext: String? = null
    private val contextNames = HashMap<String, String?>()

    // ---------------------------------------------------------------- lifecycle

    /** Start following playback (call when the app comes to the foreground). */
    fun connect() {
        if (pollJob?.isActive == true) return
        if (!isSpotifyInstalled()) {
            _connection.value = Connection.Failed("Install the Spotify app on this phone, then come back.")
            return
        }
        if (_connection.value !is Connection.Connected) _connection.value = Connection.Connecting
        pollJob = scope.launch {
            while (isActive) {
                val playing = refresh()
                delay(if (playing) 1000 else 2500)
            }
        }
    }

    /** Stop polling (call when the app goes to the background). */
    fun disconnect() {
        pollJob?.cancel()
        pollJob = null
        refreshJob?.cancel()
        _connection.value = Connection.Idle
    }

    /** Banner tap: open Spotify if it has to be running, otherwise just retry. */
    fun retry() {
        val failed = _connection.value as? Connection.Failed
        if (failed?.needsSpotifyOpen == true) {
            appContext.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE)?.let {
                appContext.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        pollJob?.cancel()
        pollJob = null
        connect()
    }

    private fun isSpotifyInstalled() =
        appContext.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE) != null

    // ---------------------------------------------------------------- state

    private fun setNowPlaying(np: NowPlaying?) {
        val prev = _nowPlaying.value
        if (prev != null && np != null && prev.uri != np.uri) {
            if (!goingBack) {
                synchronized(history) {
                    history.addLast(prev.toSong())
                    while (history.size > 30) history.removeFirst()
                }
            }
            goingBack = false
            fetchUpNext()
        }
        _nowPlaying.value = np
        _currentUri.value = np?.uri
        _isPlaying.value = np != null && !np.paused
    }

    /** Fetches the player state. Returns true if something is playing. */
    private suspend fun refresh(): Boolean {
        val started = epoch
        val r = try {
            api.call("GET", "/me/player?additional_types=episode")
        } catch (_: AuthExpired) {
            return false
        } catch (e: CancellationException) {
            throw e // a superseded poll, not a network problem
        } catch (e: Exception) {
            Log.w(TAG, "Player state failed", e)
            _connection.value = Connection.Failed("Can't reach Spotify. Check your connection.")
            return false
        }
        if (started != epoch) return _nowPlaying.value?.paused == false

        when {
            pendingUri != null && SystemClock.elapsedRealtime() < pendingUntil &&
                (r.code == 204 || (r.ok && r.json?.optJSONObject("item") == null)) -> return true
            r.code == 204 || (r.ok && r.json?.optJSONObject("item") == null) -> {
                // Nothing playing according to Spotify Connect. This also happens for a while
                // when Spotify's servers lose track of the phone (e.g. after a burst of skips)
                // even though music is still playing: keep showing the last song, with working
                // controls (commands re-attach to the phone), and only clear it if it lasts.
                _connection.value = Connection.Connected
                val now = SystemClock.elapsedRealtime()
                if (emptySince == 0L) emptySince = now
                if (r.code == 204 && now - emptySince > 45_000) setNowPlaying(null)
                return false
            }
            r.code == 429 -> {
                delay(3000) // rate limited: back off
                return false
            }
            !r.ok -> {
                Log.w(TAG, "Player state HTTP ${r.code}: ${r.text}")
                _connection.value = Connection.Failed(
                    if (r.code == 403) "Spotify refused playback control. Is this account Premium?"
                    else "Spotify error: ${r.errorMessage()}",
                )
                return false
            }
        }

        _connection.value = Connection.Connected
        emptySince = 0L
        val j = r.json!!
        val item = j.getJSONObject("item")
        val uri = item.optString("uri")
        // Spotify takes a moment to report a track we just started: keep showing ours until it does.
        val pending = pendingUri
        if (pending != null) {
            val stale = synchronized(staleUris) { uri in staleUris }
            when {
                // Spotify caught up with what we're showing.
                uri == pending -> { pendingUri = null; synchronized(staleUris) { staleUris.clear() } }
                // Still reporting a track we already skipped past: ignore it for a moment.
                stale && SystemClock.elapsedRealtime() < pendingUntil -> return true
                // Anything else is the truth (e.g. our guess of the next song was off): show it now.
                else -> { pendingUri = null; synchronized(staleUris) { staleUris.clear() } }
            }
        }
        val isEpisode = item.optString("type") == "episode"
        val album = item.optJSONObject("album")
        val show = item.optJSONObject("show")
        val disallows = j.optJSONObject("actions")?.optJSONObject("disallows")
        val playing = j.optBoolean("is_playing")

        setNowPlaying(NowPlaying(
            uri = uri,
            title = item.optString("name"),
            artist = if (isEpisode) show?.optString("name").orEmpty() else item.artistNames(),
            album = album?.optString("name").orEmpty(),
            durationMs = item.optLong("duration_ms"),
            positionMs = j.optLong("progress_ms"),
            stamp = SystemClock.elapsedRealtime(),
            paused = !playing,
            shuffle = j.optBoolean("shuffle_state"),
            repeatMode = when (j.optString("repeat_state")) { "track" -> 1; "context" -> 2; else -> 0 },
            canNext = disallows?.optBoolean("skipping_next") != true,
            canPrev = disallows?.optBoolean("skipping_prev") != true,
            canSeek = disallows?.optBoolean("seeking") != true,
            artists = item.optJSONArray("artists").toArtistRefs(),
            imageUrl = (album ?: item).bestImage(),
        ))

        val imageUrl = (album ?: item).bestImage()
        if (imageUrl != null && imageUrl != lastImageUrl) {
            lastImageUrl = imageUrl
            scope.launch { loadArtwork(imageUrl) }
        }
        if (queueFor != uri && queueJob?.isActive != true) fetchUpNext()
        if (uri != lastTrack) {
            lastTrack = uri
            scope.launch { _liked.value = isSaved(uri) }
        }
        val context = j.optJSONObject("context")
        val contextUri = context?.optString("uri")
        if (contextUri != lastContext) {
            lastContext = contextUri
            scope.launch { _playingFrom.value = contextName(context, album) }
        }
        return playing
    }

    private suspend fun loadArtwork(url: String) {
        val a = decodeArtwork(url) ?: return
        if (lastImageUrl == url) _artwork.value = a
    }

    private suspend fun decodeArtwork(url: String): Artwork? {
        synchronized(artCache) { artCache[url] }?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            val req = ImageRequest.Builder(appContext).data(url).allowHardware(false).build()
            (images.execute(req) as? SuccessResult)?.drawable?.toBitmap()
        } ?: return null
        val colors = withContext(Dispatchers.Default) { extractColors(bmp) }
        val a = Artwork(url, bmp.asImageBitmap(), colors)
        synchronized(artCache) { artCache[url] = a }
        return a
    }

    /** Looks up the next track in Spotify's queue and pre-decodes its cover. */
    private fun fetchUpNext() {
        queueJob?.cancel()
        upNext = null
        queueJob = scope.launch {
            // Spotify needs a moment to move to the new track; a queue read too early is the
            // *old* track's queue. Only trust it once Spotify's current track matches ours.
            for (wait in longArrayOf(400, 700, 1200, 2000)) {
                delay(wait)
                val expected = _nowPlaying.value?.uri ?: return@launch
                val r = runCatching { api.call("GET", "/me/player/queue") }.getOrNull() ?: continue
                val current = r.json?.optJSONObject("currently_playing")?.optString("uri")
                if (current != expected) continue
                queueFor = expected
                val song = r.json?.optJSONArray("queue")?.optJSONObject(0)?.toQueueSong() ?: return@launch
                if (_nowPlaying.value?.uri != expected) return@launch
                upNext = song
                song.imageUrl?.let { decodeArtwork(it) }
                return@launch
            }
        }
    }

    private fun JSONObject.toQueueSong(): Song? {
        val uri = optString("uri").ifEmpty { return null }
        val album = optJSONObject("album")
        val show = optJSONObject("show")
        return Song(
            uri = uri,
            title = optString("name"),
            artist = if (show != null) show.optString("name") else artistNames(),
            album = album?.optString("name"),
            imageUrl = (album ?: this).bestImage(),
            durationMs = optLong("duration_ms"),
            index = 0,
            artists = optJSONArray("artists").toArtistRefs(),
        )
    }

    private fun NowPlaying.toSong() = Song(uri, title, artist, album, imageUrl, durationMs, 0, artists)

    private suspend fun contextName(context: JSONObject?, album: JSONObject?): String? {
        val uri = context?.optString("uri")?.ifEmpty { null } ?: return null
        contextNames[uri]?.let { return it }
        val id = uri.substringAfterLast(':')
        val name = when (context.optString("type")) {
            "album" -> album?.optString("name")
            "collection" -> "Liked Songs"
            "playlist" -> runCatching { api.call("GET", "/playlists/$id?fields=name").json?.optString("name") }.getOrNull()
            "artist" -> runCatching { api.call("GET", "/artists/$id").json?.optString("name") }.getOrNull()
            else -> null
        }?.ifEmpty { null }
        contextNames[uri] = name
        return name
    }

    /** Four colours for the animated background, darkened enough for white text. */
    private fun extractColors(bmp: Bitmap): List<Color> {
        val p = Palette.from(bmp).maximumColorCount(24).generate()
        val fallback = p.getDominantColor(0xFF3A3A3C.toInt())
        val picks = listOf(
            p.getVibrantColor(fallback),
            p.getDominantColor(fallback),
            p.getMutedColor(fallback),
            p.getDarkVibrantColor(p.getDarkMutedColor(fallback)),
        )
        return picks.map { c ->
            var out = c
            while (ColorUtils.calculateLuminance(out) > 0.22) out = ColorUtils.blendARGB(out, 0xFF000000.toInt(), 0.18f)
            Color(out)
        }
    }

    // ---------------------------------------------------------------- liked songs

    private suspend fun isSaved(uri: String): Boolean = runCatching {
        if (!uri.startsWith("spotify:track:")) return false
        val id = uri.substringAfterLast(':')
        var r = api.call("GET", "/me/tracks/contains?ids=$id")
        if (!r.ok) r = api.call("GET", "/me/library/contains?uris=" + enc(uri)) // newer API
        JSONArray(r.text).optBoolean(0)
    }.getOrDefault(false)

    fun toggleLike() {
        val uri = _nowPlaying.value?.uri ?: return
        if (!uri.startsWith("spotify:track:")) return
        val add = !_liked.value
        _liked.value = add
        scope.launch {
            runCatching {
                val id = uri.substringAfterLast(':')
                val method = if (add) "PUT" else "DELETE"
                val r = api.call(method, "/me/tracks?ids=$id")
                if (!r.ok) api.call(method, "/me/library?uris=" + enc(uri))
            }
        }
    }

    // ---------------------------------------------------------------- controls

    /** Runs a command, falling back to an explicit device if none is active. */
    private fun command(optimistic: (NowPlaying) -> NowPlaying? = { null }, send: suspend (devicePath: String) -> ApiResult) {
        epoch++
        _nowPlaying.value?.let { np -> optimistic(np)?.let { setNowPlaying(it) } }
        scope.launch {
            commandLock.withLock { try {
                var r = send("")
                if (r.code == 404 || r.reason() == "NO_ACTIVE_DEVICE") {
                    val device = pickDevice()
                    if (device == null) {
                        _connection.value = Connection.Failed(
                            "Spotify isn't running. Tap to open it, then come back.",
                            needsSpotifyOpen = true,
                        )
                        return@launch
                    }
                    r = send("device_id=" + enc(device))
                }
                if (!r.ok) Log.w(TAG, "Command failed HTTP ${r.code}: ${r.text}")
            } catch (_: AuthExpired) {
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Command failed", e)
            } }
            scheduleRefresh()
        }
    }

    /** Prefer this phone's Spotify; otherwise any available device. */
    private suspend fun pickDevice(): String? {
        val r = api.call("GET", "/me/player/devices")
        val devices = r.json?.optJSONArray("devices") ?: return null
        val list = (0 until devices.length()).mapNotNull { devices.optJSONObject(it) }
            .filter { !it.optBoolean("is_restricted") }
        val phone = list.firstOrNull { it.optString("type").equals("Smartphone", true) } ?: list.firstOrNull()
        return phone?.optString("id")?.ifEmpty { null }
    }

    /** Quick burst of refreshes right after a command, so changes show up fast. */
    private fun scheduleRefresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            for (wait in longArrayOf(250, 450, 700, 1000)) {
                delay(wait)
                epoch++ // invalidate any poll that started before the command landed
                refresh()
            }
        }
    }

    private fun q(path: String, devicePath: String) =
        if (devicePath.isEmpty()) path else path + (if ('?' in path) "&" else "?") + devicePath

    fun togglePlay() {
        val np = _nowPlaying.value ?: return
        val now = SystemClock.elapsedRealtime()
        command({ it.copy(paused = !np.paused, positionMs = np.positionAt(now), stamp = now) }) { d ->
            api.call("PUT", q(if (np.paused) "/me/player/play" else "/me/player/pause", d))
        }
    }

    fun next() {
        markSkip(+1)
        upNext?.let { showOptimistic(it) }
        command { d -> api.call("POST", q("/me/player/next", d)) }
    }

    /** [toTrack]: always go to the previous song (a swipe), never just restart this one. */
    fun previous(toTrack: Boolean = false) {
        markSkip(-1)
        val np = _nowPlaying.value
        // Like Spotify: a few seconds in, "previous" restarts the song.
        if (!toTrack && np != null && np.positionAt(SystemClock.elapsedRealtime()) > 3000) {
            seekTo(0)
            return
        }
        val before = synchronized(history) { history.removeLastOrNull() }
        if (before != null) {
            goingBack = true
            showOptimistic(before)
        }
        command { d -> api.call("POST", q("/me/player/previous", d)) }
    }

    @Volatile private var skipDir = 1
    @Volatile private var skipAt = 0L
    private fun markSkip(dir: Int) { skipDir = dir; skipAt = SystemClock.elapsedRealtime() }

    /** +1 if the last track change was "next" (or automatic), -1 right after "previous". */
    fun skipDirection(): Int = if (SystemClock.elapsedRealtime() - skipAt < 6000) skipDir else 1

    fun seekTo(ms: Long) = command({ it.copy(positionMs = ms, stamp = SystemClock.elapsedRealtime()) }) { d ->
        api.call("PUT", q("/me/player/seek?position_ms=$ms", d))
    }

    fun toggleShuffle() {
        val target = !(_nowPlaying.value?.shuffle ?: false)
        command({ it.copy(shuffle = target) }) { d -> api.call("PUT", q("/me/player/shuffle?state=$target", d)) }
    }

    /** Off → repeat all → repeat one → off. */
    fun cycleRepeat() {
        val next = when (_nowPlaying.value?.repeatMode ?: 0) { 0 -> 2; 2 -> 1; else -> 0 }
        val state = when (next) { 1 -> "track"; 2 -> "context"; else -> "off" }
        command({ it.copy(repeatMode = next) }) { d -> api.call("PUT", q("/me/player/repeat?state=$state", d)) }
    }

    fun playSong(song: Song, context: Collection?) {
        val ctx = context?.uri?.takeIf { it.isNotEmpty() }
        val body = if (ctx != null) {
            JSONObject().put("context_uri", ctx).put("offset", JSONObject().put("position", song.index))
        } else {
            JSONObject().put("uris", JSONArray().put(song.uri))
        }
        showOptimistic(song)
        command { d ->
            val r = api.call("PUT", q("/me/player/play", d), body)
            // Some contexts (e.g. Liked Songs) may not accept an offset: play the song alone instead.
            if (!r.ok && r.code != 404 && ctx != null) {
                api.call("PUT", q("/me/player/play", d), JSONObject().put("uris", JSONArray().put(song.uri)))
            } else r
        }
    }

    /** Show a tapped song immediately, before Spotify confirms it. */
    private fun showOptimistic(song: Song) {
        _nowPlaying.value?.uri?.let { synchronized(staleUris) { staleUris.add(it) } }
        synchronized(staleUris) { staleUris.remove(song.uri) }
        pendingUri = song.uri
        pendingUntil = SystemClock.elapsedRealtime() + 4000
        lastTrack = song.uri
        _liked.value = false
        scope.launch { _liked.value = isSaved(song.uri) }
        val shuffle = _nowPlaying.value?.shuffle ?: false
        val repeat = _nowPlaying.value?.repeatMode ?: 0
        // Cover already decoded (pre-fetched)? Show it in the very same frame as the title.
        song.imageUrl?.let { url -> synchronized(artCache) { artCache[url] } }?.let { a ->
            lastImageUrl = a.key
            _artwork.value = a
        }
        setNowPlaying(NowPlaying(
            uri = song.uri, title = song.title, artist = song.artist, album = song.album.orEmpty(),
            durationMs = song.durationMs, positionMs = 0, stamp = SystemClock.elapsedRealtime(),
            paused = false, shuffle = shuffle, repeatMode = repeat,
            canNext = true, canPrev = true, canSeek = true,
            artists = song.artists,
            imageUrl = song.imageUrl,
        ))
        song.imageUrl?.let { url ->
            if (url != lastImageUrl) {
                lastImageUrl = url
                scope.launch { loadArtwork(url) }
            }
        }
    }

    fun playCollection(c: Collection, shuffle: Boolean) = command { d ->
        val r = api.call("PUT", q("/me/player/play", d), JSONObject().put("context_uri", c.uri))
        if (r.ok) api.call("PUT", q("/me/player/shuffle?state=$shuffle", d))
        r
    }

    // ---------------------------------------------------------------- helpers

    private fun JSONObject.artistNames(): String {
        val a = optJSONArray("artists") ?: return ""
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name") }.joinToString(", ")
    }

    private fun JSONObject.bestImage(): String? =
        optJSONArray("images")?.optJSONObject(0)?.optString("url")?.ifEmpty { null }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private companion object {
        const val TAG = "Mono"
        const val SPOTIFY_PACKAGE = "com.spotify.music"
    }
}
