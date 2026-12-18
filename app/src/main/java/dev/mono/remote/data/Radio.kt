package dev.mono.remote.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.random.Random

/**
 * Mono Radio: a personal station of songs you haven't been playing, by the artists you play
 * most. Spotify's own recommendations are closed to personal apps, so the station is built from
 * what they do allow:
 *  - your taste: artists from Recently Played (counted double) and Liked Songs;
 *  - their popular songs (features on them bring in artists you don't know yet);
 *  - their newest single or album, so new releases turn up.
 * Anything you've played recently or liked is left out. A station is prepared ahead of time so
 * the tap plays at once; the next one is prepared right after.
 */
class Radio(private val api: SpotifyApi) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var next: Deferred<List<Song>>? = null

    /** Starts preparing a station in the background, if one isn't ready or on its way. */
    fun prepare() {
        if (next == null) next = scope.async { runCatching { build() }.getOrDefault(emptyList()) }
    }

    /** A fresh station (empty if your history is too thin to build one). Main thread only. */
    suspend fun take(): List<Song> {
        prepare()
        val station = next!!.await()
        next = null
        prepare()
        return station
    }

    private suspend fun build(): List<Song> = coroutineScope {
        val recent = async { runCatching { api.recentlyPlayed() }.getOrDefault(emptyList()) }
        val liked = async { runCatching { api.tracks(api.likedCollection()) }.getOrDefault(emptyList()) }
        val r = recent.await()
        val l = liked.await()

        val known = HashSet<String>()
        (r + l).forEach { known += it.uri; known += it.key() }

        // How much each artist is part of your listening.
        val weight = LinkedHashMap<String, Pair<ArtistRef, Float>>()
        fun count(s: Song, w: Float) = s.artists.take(2).forEachIndexed { i, a ->
            val add = if (i == 0) w else w / 2f
            weight[a.id] = a to ((weight[a.id]?.second ?: 0f) + add)
        }
        r.forEach { count(it, 2f) }
        l.forEach { count(it, 1f) }
        val ranked = weight.values.sortedByDescending { it.second }.take(14)
        if (ranked.isEmpty()) return@coroutineScope emptyList()
        val seeds = weightedSample(ranked, 6)

        val picks = seeds.mapIndexed { i, a ->
            async {
                val popular = runCatching { api.artistTopSongs(a.id, a.name) }.getOrDefault(emptyList())
                // New releases from half the seeds keeps the request count down.
                val fresh = if (i % 2 == 0) newest(a.id) else emptyList()
                val pool = (fresh.take(3) + popular).filter { it.uri !in known && it.key() !in known }
                // Prefer ones that bring someone new in, then the rest.
                pool.shuffled().sortedByDescending { s -> s.artists.any { it.id !in weight } }.take(4)
            }
        }.awaitAll().flatten()

        picks.distinctBy { it.key() }
            .shuffled()
            .take(30)
            .mapIndexed { i, s -> s.copy(index = i) }
    }

    /** Songs from the artist's newest release (single or album). */
    private suspend fun newest(artistId: String): List<Song> = runCatching {
        val d = api.artistDiscography(artistId)
        val latest = (d.singles.take(1) + d.albums.take(1)).maxByOrNull { it.year.orEmpty() } ?: return emptyList()
        api.tracks(latest).shuffled()
    }.getOrDefault(emptyList())

    /** Picks [n] different artists, likelier the more you play them. */
    private fun weightedSample(items: List<Pair<ArtistRef, Float>>, n: Int): List<ArtistRef> {
        val pool = items.toMutableList()
        val out = ArrayList<ArtistRef>()
        while (out.size < n && pool.isNotEmpty()) {
            var x = Random.nextFloat() * pool.sumOf { it.second.toDouble() }.toFloat()
            val i = pool.indexOfFirst { x -= it.second; x <= 0f }.takeIf { it >= 0 } ?: pool.lastIndex
            out += pool.removeAt(i).first
        }
        return out
    }

    /** Same song across versions (remasters, singles vs album cuts). */
    private fun Song.key() = title.lowercase().substringBefore(" (").substringBefore(" - ").trim() + "|" + artist.lowercase()
}
