package dev.mono.remote.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class Song(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String?,
    val imageUrl: String?,
    val durationMs: Long,
    /** Position inside the collection it was loaded from (used to start playback there). */
    val index: Int,
    val artists: List<ArtistRef> = emptyList(),
) {
    val artistId: String? get() = artists.firstOrNull()?.id
}

/** One credited artist: Spotify ID and display name. */
data class ArtistRef(val id: String, val name: String)

fun JSONArray?.toArtistRefs(): List<ArtistRef> =
    if (this == null) emptyList()
    else (0 until length()).mapNotNull { i ->
        val a = optJSONObject(i) ?: return@mapNotNull null
        val id = a.optString("id").ifEmpty { return@mapNotNull null }
        ArtistRef(id, a.optString("name"))
    }

data class ArtistInfo(val id: String, val name: String, val imageUrl: String?)

enum class Kind { Playlist, Album, Liked }

data class Collection(
    val id: String,
    val uri: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val kind: Kind,
)

data class SearchResults(
    val songs: List<Song>,
    val albums: List<Collection>,
    val playlists: List<Collection>,
)

class AuthExpired : Exception("Spotify session expired")

data class ApiResult(val code: Int, val json: JSONObject?, val text: String = "") {
    val ok get() = code in 200..299
    fun errorMessage(): String =
        json?.optJSONObject("error")?.optString("message")?.ifEmpty { null } ?: "HTTP $code"
    fun reason(): String? = json?.optJSONObject("error")?.optString("reason")?.ifEmpty { null }
}

/**
 * Minimal Spotify Web API client for library browsing and search.
 * Playback itself goes through the App Remote SDK (see [RemoteController]).
 */
class SpotifyApi(
    private val session: Session,
    private val clientId: String,
    private val onAuthExpired: () -> Unit,
) {
    private val cache = ConcurrentHashMap<String, Any>()

    /** Bumped after every new login so screens reload. */
    var generation by mutableIntStateOf(0)
        private set

    @Volatile var userId: String? = null
        private set
    @Volatile var displayName: String? = null
        private set

    fun onLoggedIn() {
        cache.clear()
        generation++
    }

    fun logout() {
        cache.clear()
        session.clearToken()
        userId = null
        displayName = null
    }

    // ---------------------------------------------------------------- endpoints

    suspend fun me() = cached("me") {
        val j = get("/me")
        userId = j.optString("id").ifEmpty { null }
        displayName = j.optString("display_name").ifEmpty { userId }
        displayName ?: ""
    }

    suspend fun likedCollection(): Collection {
        me()
        return Collection(
            id = "liked",
            uri = userId?.let { "spotify:user:$it:collection" } ?: "",
            title = "Liked Songs",
            subtitle = displayName ?: "",
            imageUrl = null,
            kind = Kind.Liked,
        )
    }

    suspend fun playlists(): List<Collection> = cached("playlists") {
        get("/me/playlists?limit=50").optJSONArray("items").objects().mapNotNull(::parsePlaylist)
    }

    suspend fun albums(): List<Collection> = cached("albums") {
        get("/me/albums?limit=50").optJSONArray("items").objects()
            .mapNotNull { it.optJSONObject("album")?.let(::parseAlbum) }
    }

    suspend fun recentlyPlayed(): List<Song> = cached("recent") {
        get("/me/player/recently-played?limit=40").optJSONArray("items").objects()
            .mapNotNull { it.optJSONObject("track") }
            .mapIndexedNotNull { i, t -> parseSong(t, i) }
            .distinctBy { it.uri }
    }

    suspend fun tracks(c: Collection): List<Song> = cached("tracks:${c.uri}") {
        when (c.kind) {
            Kind.Liked -> get("/me/tracks?limit=50").optJSONArray("items").objects()
                .mapIndexedNotNull { i, it -> it.optJSONObject("track")?.let { t -> parseSong(t, i) } }

            Kind.Album -> get("/albums/${c.id}/tracks?limit=50").optJSONArray("items").objects()
                .mapIndexedNotNull { i, t -> parseSong(t, i, albumName = c.title, fallbackImage = c.imageUrl) }

            Kind.Playlist -> {
                // Spotify renamed playlist "tracks" to "items" in newer API versions; support both.
                val page = try {
                    get("/playlists/${c.id}/items?limit=100")
                } catch (e: AuthExpired) {
                    throw e
                } catch (_: IOException) {
                    get("/playlists/${c.id}/tracks?limit=100")
                }
                page.optJSONArray("items").objects().mapIndexedNotNull { i, it ->
                    (it.optJSONObject("track") ?: it.optJSONObject("item"))?.let { t -> parseSong(t, i) }
                }
            }
        }
    }

    suspend fun artist(id: String): ArtistInfo = cached("artist:$id") {
        val j = get("/artists/$id")
        ArtistInfo(id, j.optString("name"), j.image())
    }

    /**
     * An artist's popular songs. Spotify removed "top tracks" from personal apps in Feb 2026, so if
     * it's unavailable this falls back to a search for the artist's songs.
     */
    suspend fun artistTopSongs(id: String, name: String): List<Song> = cached("artistTop:$id") {
        val top = runCatching { call("GET", "/artists/$id/top-tracks?market=from_token") }.getOrNull()
        val tracks = top?.takeIf { it.ok }?.json?.optJSONArray("tracks").objects()
        val list = if (tracks.isNotEmpty()) {
            tracks.mapIndexedNotNull { i, t -> parseSong(t, i) }
        } else {
            val q = URLEncoder.encode("artist:\"$name\"", "UTF-8")
            get("/search?q=$q&type=track&limit=10").optJSONObject("tracks")?.optJSONArray("items").objects()
                .mapIndexedNotNull { i, t -> parseSong(t, i) }
                .filter { s -> s.artistId == id }
                .ifEmpty { emptyList() }
        }
        list.distinctBy { it.title.lowercase() }.mapIndexed { i, s -> s.copy(index = i) }
    }

    suspend fun artistAlbums(id: String): List<Collection> = cached("artistAlbums:$id") {
        get("/artists/$id/albums?include_groups=album,single&limit=20").optJSONArray("items").objects()
            .mapNotNull(::parseAlbum)
            .distinctBy { it.title.lowercase() }
    }

    suspend fun search(query: String): SearchResults {
        val q = URLEncoder.encode(query, "UTF-8")
        val j = get("/search?q=$q&type=track,album,playlist&limit=10")
        return SearchResults(
            songs = j.optJSONObject("tracks")?.optJSONArray("items").objects()
                .mapIndexedNotNull { i, t -> parseSong(t, i) },
            albums = j.optJSONObject("albums")?.optJSONArray("items").objects().mapNotNull(::parseAlbum),
            playlists = j.optJSONObject("playlists")?.optJSONArray("items").objects().mapNotNull(::parsePlaylist),
        )
    }

    // ---------------------------------------------------------------- plumbing

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: String, block: suspend () -> T): T {
        cache[key]?.let { return it as T }
        return block().also { cache[key] = it }
    }

    private val refreshLock = Mutex()

    /** A valid access token, refreshing it with the refresh token when it has expired. */
    private suspend fun validToken(forceRefresh: Boolean = false): String? = refreshLock.withLock {
        if (!forceRefresh) session.token?.let { return it }
        val refresh = session.refreshToken ?: return null
        withContext(Dispatchers.IO) {
            val conn = (URL("https://accounts.spotify.com/api/token").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            try {
                val body = "grant_type=refresh_token" +
                    "&refresh_token=" + URLEncoder.encode(refresh, "UTF-8") +
                    "&client_id=" + URLEncoder.encode(clientId, "UTF-8")
                conn.outputStream.use { it.write(body.toByteArray()) }
                when (conn.responseCode) {
                    200 -> {
                        val j = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                        val access = j.getString("access_token")
                        session.saveToken(access, j.optInt("expires_in", 3600), j.optString("refresh_token").ifEmpty { null })
                        access
                    }
                    400, 401 -> { session.clearToken(); null } // refresh token revoked
                    else -> throw IOException("Couldn't refresh Spotify login (HTTP ${conn.responseCode})")
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private suspend fun get(path: String): JSONObject {
        val r = call("GET", path)
        if (r.code !in 200..299) throw IOException(r.errorMessage())
        return r.json ?: JSONObject()
    }

    /**
     * Any Web API request. Handles token refresh and 401 retry; returns the status code and body
     * (null for 204 No Content) without throwing on 4xx/5xx, so callers can react to e.g. 404.
     */
    suspend fun call(method: String, path: String, body: JSONObject? = null, retried: Boolean = false): ApiResult {
        val token = validToken() ?: run {
            withContext(Dispatchers.Main) { onAuthExpired() }
            throw AuthExpired()
        }
        val result = send(method, path, body, token)
        if (result.code != 401) return result
        // Token was rejected: refresh once and retry before asking the user to log in.
        if (!retried && validToken(forceRefresh = true) != null) return call(method, path, body, retried = true)
        session.clearToken()
        withContext(Dispatchers.Main) { onAuthExpired() }
        throw AuthExpired()
    }

    private suspend fun send(method: String, path: String, body: JSONObject?, token: String): ApiResult =
        withContext(Dispatchers.IO) {
            val conn = (URL("https://api.spotify.com/v1$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                setRequestProperty("Authorization", "Bearer $token")
                connectTimeout = 10_000
                readTimeout = 15_000
            }
            try {
                if (method != "GET") {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write((body?.toString() ?: "").toByteArray()) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                ApiResult(code, if (text.isBlank()) null else runCatching { JSONObject(text) }.getOrNull(), text)
            } finally {
                conn.disconnect()
            }
        }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONObject.image(): String? =
        optJSONArray("images")?.optJSONObject(0)?.optString("url")?.ifEmpty { null }

    private fun JSONObject.artistNames(): String =
        optJSONArray("artists").objects().joinToString(", ") { it.optString("name") }

    private fun parseSong(t: JSONObject, index: Int, albumName: String? = null, fallbackImage: String? = null): Song? {
        val uri = t.optString("uri")
        if (!uri.startsWith("spotify:track:")) return null
        val album = t.optJSONObject("album")
        return Song(
            uri = uri,
            title = t.optString("name"),
            artist = t.artistNames(),
            album = album?.optString("name") ?: albumName,
            imageUrl = album?.image() ?: fallbackImage,
            durationMs = t.optLong("duration_ms"),
            index = index,
            artists = t.optJSONArray("artists").toArtistRefs(),
        )
    }

    private fun parsePlaylist(p: JSONObject): Collection? {
        val uri = p.optString("uri").ifEmpty { return null }
        val owner = p.optJSONObject("owner")?.optString("display_name").orEmpty()
        return Collection(p.optString("id"), uri, p.optString("name"), owner, p.image(), Kind.Playlist)
    }

    private fun parseAlbum(a: JSONObject): Collection? {
        val uri = a.optString("uri").ifEmpty { return null }
        return Collection(a.optString("id"), uri, a.optString("name"), a.artistNames(), a.image(), Kind.Album)
    }
}
