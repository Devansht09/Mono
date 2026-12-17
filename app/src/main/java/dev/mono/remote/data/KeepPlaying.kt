package dev.mono.remote.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * Keeps the music going when an album or playlist ends. Spotify stops at the end of a context
 * unless its own Autoplay kicks in, and Autoplay often doesn't for playback started remotely.
 *
 * On every track change it asks Spotify what's queued. If nothing is (the last song is playing,
 * repeat is off, Autoplay hasn't added anything), it queues a few popular songs by the artists
 * heard recently. Features bring in new artists, so this drifts like a radio station.
 */
class KeepPlaying(context: Context, private val api: SpotifyApi) {
    private val session = Session(context.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var lastUri: String? = null
    /** Track whose queue we already topped up (once per track). */
    private var extendedFor: String? = null
    /** Recently heard tracks and artists, newest last. */
    private val heard = ArrayDeque<String>()
    private val recentArtists = ArrayDeque<ArtistRef>()

    fun onTrack(t: LocalTrack?) {
        if (t == null || t.uri == lastUri) return
        lastUri = t.uri
        remember(heard, t.uri, 100)
        job?.cancel()
        if (!session.keepPlaying || !session.hasCredentials) return
        job = scope.launch {
            delay(6_000) // let Spotify settle on the new track (and Autoplay fill the queue)
            runCatching { check(t) }.onFailure { if (it !is kotlinx.coroutines.CancellationException) Log.w(TAG, "Keep playing failed", it) }
        }
    }

    fun close() = scope.cancel()

    private suspend fun check(t: LocalTrack) {
        if (extendedFor == t.uri) return
        val player = api.call("GET", "/me/player")
        if (!player.ok) return
        if (player.json?.optString("repeat_state") != "off") return
        val queue = api.call("GET", "/me/player/queue").json ?: return
        val current = queue.optJSONObject("currently_playing") ?: return
        // Only act when the servers agree on what's playing: otherwise the queue isn't trustworthy.
        if (t.uri.startsWith("spotify:") && current.optString("uri") != t.uri) return
        current.optJSONArray("artists").toArtistRefs().forEach { a ->
            recentArtists.removeAll { it.id == a.id }
            recentArtists.addLast(a)
            while (recentArtists.size > 8) recentArtists.removeFirst()
        }
        if ((queue.optJSONArray("queue")?.length() ?: 0) > 0) return

        extendedFor = t.uri
        // The current artists first, then a couple of recent ones for variety.
        val seeds = (recentArtists.takeLast(2).reversed() + recentArtists.shuffled().take(2)).distinctBy { it.id }
        val picks = seeds.flatMap { a ->
            runCatching { api.artistTopSongs(a.id, a.name) }.getOrDefault(emptyList())
                .filter { it.uri !in heard }
                .shuffled().take(3)
        }.distinctBy { it.uri }.shuffled().take(6)
        for (song in picks) {
            val r = api.call("POST", "/me/player/queue?uri=" + URLEncoder.encode(song.uri, "UTF-8"))
            if (!r.ok) { Log.w(TAG, "Queue failed HTTP ${r.code}"); break }
            remember(heard, song.uri, 100)
        }
        Log.i(TAG, "Album/playlist ending: queued ${picks.size} songs")
    }

    private fun remember(list: ArrayDeque<String>, v: String, max: Int) {
        list.remove(v)
        list.addLast(v)
        while (list.size > max) list.removeFirst()
    }

    private companion object { const val TAG = "Mono" }
}
