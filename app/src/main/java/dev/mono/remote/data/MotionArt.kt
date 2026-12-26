package dev.mono.remote.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** An animated album cover: a short, silent, looping HLS video. */
data class MotionArt(
    val url: String,
    /** 3:4 portrait artwork made for full-width players; otherwise it's square like the cover. */
    val tall: Boolean,
)

/**
 * Finds Apple Music's animated cover for an album, if it has one. Spotify doesn't offer any to
 * third-party apps. The album is looked up with Apple's public iTunes Search API, and the video
 * address is read from the album's public web page. No account or key is involved.
 */
object MotionArtRepository {
    private class Entry(val art: MotionArt?)
    private val cache = ConcurrentHashMap<String, Entry>()

    fun key(artist: String, album: String) = "$artist\u0000$album"

    fun cached(artist: String, album: String): MotionArt? = cache[key(artist, album)]?.art
    fun isKnown(artist: String, album: String) = cache.containsKey(key(artist, album))

    /** Null if the album has no animated cover (remembered) or the lookup failed (tried again later). */
    suspend fun find(artist: String, album: String): MotionArt? {
        cache[key(artist, album)]?.let { return it.art }
        if (artist.isBlank() || album.isBlank()) return null
        return try {
            val found = albums(artist, album).firstNotNullOfOrNull { fromPage(it) }
            cache[key(artist, album)] = Entry(found)
            found
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Apple's IDs for this album, best match first (clean, explicit and deluxe editions are separate). */
    private suspend fun albums(artist: String, album: String): List<Long> {
        val lead = artist.substringBefore(',').trim()
        val term = URLEncoder.encode("$lead ${base(album)}", "UTF-8")
        val results = JSONObject(fetch("https://itunes.apple.com/search?term=$term&entity=album&limit=25"))
            .getJSONArray("results")
        val wantArtists = squash(artist)
        val wantLead = squash(lead)
        val wantBase = squash(base(album))
        return (0 until results.length()).mapNotNull { results.optJSONObject(it) }
            .filter {
                val a = squash(it.optString("artistName"))
                a.isNotEmpty() && (a in wantArtists || wantLead in a) &&
                    squash(base(it.optString("collectionName"))) == wantBase
            }
            // The very same edition before other editions of the album.
            .sortedByDescending { squash(it.optString("collectionName")) == squash(album) }
            .map { it.optLong("collectionId") }
            .filter { it > 0 }
            .take(4)
    }

    private suspend fun fromPage(albumId: Long): MotionArt? {
        val page = fetch("https://music.apple.com/us/album/$albumId")
        fun video(name: String) =
            Regex("\"$name\":\\{.*?\"video\":\"(https://[^\"]+\\.m3u8)\"").find(page)?.groupValues?.get(1)
        return video("motionDetailTall")?.let { MotionArt(it, tall = true) }
            ?: video("motionDetailSquare")?.let { MotionArt(it, tall = false) }
    }

    /** "Midnights (3am Edition)" and "Blinding Lights - Single" without the extras. */
    private fun base(album: String): String =
        album.replace(Regex("""\s*[(\[].*?[)\]]"""), "")
            .replace(Regex("""\s+-\s+(Single|EP)$""", RegexOption.IGNORE_CASE), "")
            .trim().ifEmpty { album }

    private fun squash(s: String) = s.lowercase().replace(Regex("""[^\p{L}\p{N}]"""), "").ifEmpty { s }

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", "Mono/1.0")
            connectTimeout = 8_000
            readTimeout = 12_000
        }
        try {
            if (conn.responseCode == 404) return@withContext "{\"results\":[]}"
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
