package dev.mono.remote.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** One timed line of synced lyrics. Empty [text] marks an instrumental gap. */
data class LyricLine(val timeMs: Long, val text: String)

sealed interface Lyrics {
    /** Time-synced lines, sorted by time. */
    data class Synced(val lines: List<LyricLine>) : Lyrics
    /** Lyrics without timing information. */
    data class Plain(val lines: List<String>) : Lyrics
    data object Instrumental : Lyrics
    data object NotFound : Lyrics
}

/**
 * Looks up lyrics on LRCLIB (lrclib.net), a free, community-maintained lyrics database with
 * time-synced lyrics. Spotify doesn't offer lyrics to third-party apps.
 * Results are fetched at runtime and cached in memory per track.
 */
object LyricsRepository {
    private val cache = ConcurrentHashMap<String, Lyrics>()

    fun cached(trackUri: String): Lyrics? = cache[trackUri]

    suspend fun lyricsFor(np: NowPlaying): Lyrics {
        cache[np.uri]?.let { return it }
        val artist = np.artist.substringBefore(',').trim()
        val result = runCatching {
            exact(np.title, artist, np.album, np.durationMs)
                ?: search(np.title, artist, np.durationMs)
                ?: Lyrics.NotFound
        }.getOrElse { return Lyrics.NotFound } // network error: don't cache, retry next time
        cache[np.uri] = result
        return result
    }

    private suspend fun exact(title: String, artist: String, album: String, durationMs: Long): Lyrics? {
        val url = "https://lrclib.net/api/get?track_name=${enc(title)}&artist_name=${enc(artist)}" +
            "&album_name=${enc(album)}&duration=${durationMs / 1000}"
        val (code, body) = fetch(url)
        if (code == 404) return null
        if (code !in 200..299) error("LRCLIB HTTP $code")
        return parse(JSONObject(body))
    }

    /** Fuzzy fallback: best match by duration, preferring entries with synced lyrics. */
    private suspend fun search(title: String, artist: String, durationMs: Long): Lyrics? {
        val (code, body) = fetch("https://lrclib.net/api/search?track_name=${enc(title)}&artist_name=${enc(artist)}")
        if (code !in 200..299) return null
        val arr = JSONArray(body)
        val candidates = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { kotlin.math.abs(it.optDouble("duration", 0.0) * 1000 - durationMs) < 4000 }
        val best = candidates.firstOrNull { !it.isNull("syncedLyrics") } ?: candidates.firstOrNull() ?: return null
        return parse(best)
    }

    private fun parse(j: JSONObject): Lyrics {
        if (j.optBoolean("instrumental")) return Lyrics.Instrumental
        val synced = j.optString("syncedLyrics").takeIf { !j.isNull("syncedLyrics") && it.isNotBlank() }
        if (synced != null) {
            val lines = parseLrc(synced)
            if (lines.isNotEmpty()) return Lyrics.Synced(lines)
        }
        val plain = j.optString("plainLyrics").takeIf { !j.isNull("plainLyrics") && it.isNotBlank() }
        if (plain != null) return Lyrics.Plain(plain.lines())
        return Lyrics.NotFound
    }

    private val timeTag = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /** Parses LRC: "[mm:ss.xx] text", possibly with several time tags per line. */
    fun parseLrc(lrc: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (raw in lrc.lineSequence()) {
            val tags = timeTag.findAll(raw).toList()
            if (tags.isEmpty()) continue
            val text = raw.substring(tags.last().range.last + 1).trim()
            for (t in tags) {
                val min = t.groupValues[1].toLong()
                val sec = t.groupValues[2].toLong()
                val frac = t.groupValues[3]
                val ms = when (frac.length) { 0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong() }
                out += LyricLine(min * 60_000 + sec * 1000 + ms, text)
            }
        }
        out.sortBy { it.timeMs }
        // Collapse consecutive empty lines into one gap marker.
        return out.filterIndexed { i, l -> !(l.text.isEmpty() && i > 0 && out[i - 1].text.isEmpty()) }
    }

    private suspend fun fetch(url: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", "Mono/1.0 (personal Spotify remote)")
            connectTimeout = 8_000
            readTimeout = 12_000
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            code to (stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
