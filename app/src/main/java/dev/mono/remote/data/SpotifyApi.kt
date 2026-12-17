package dev.mono.remote.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    /** Spotify ID of the song's album, when known. */
    val albumId: String? = null,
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

/** An artist's releases: albums with the most popular first, then the newest singles and EPs. */
data class Discography(val albums: List<Collection>, val singles: List<Collection>)

enum class Kind { Playlist, Album, Liked }

data class Collection(
    val id: String,
    val uri: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val kind: Kind,
    /** Playlists: the owner's user ID, and whether others may add to it. */
    val ownerId: String? = null,
    val collaborative: Boolean = false,
    /** Albums: year of release. */
    val year: String? = null,
)

data class SearchResults(
    val artists: List<ArtistInfo>,
    val songs: List<Song>,
    val albums: List<Collection>,
    val playlists: List<Collection>,
)

class AuthExpired : Exception("Spotify session expired")

/** The login predates a permission Mono now needs (e.g. editing playlists): sign in again. */
class NeedsPermission : Exception("Spotify needs to grant Mono another permission")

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
    /** Read on every use: the user can change it on the setup screen. */
    private val clientIdOf: () -> String,
    /** Called when the login can't be refreshed and the user has to sign in again. */
    @Volatile var onAuthExpired: () -> Unit = {},
) {
    private val cache = ConcurrentHashMap<String, Any>()

    /** Playlists deleted this session: hidden everywhere at once (Spotify's lists lag a little). */
    val removedPlaylists = mutableStateListOf<String>()

    /** Bumped when a playlist is created, so playlist lists reload. */
    var playlistsVersion by mutableIntStateOf(0)
        private set

    /** Bumped after every new login so screens reload. */
    var generation by mutableIntStateOf(0)
        private set

    @Volatile var userId: String? = null
        private set
    @Volatile var displayName: String? = null
        private set
    /** The user's Spotify profile picture, if they have one. */
    @Volatile var avatarUrl: String? = null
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
        // Spotify lists the small (64px) and large (300px) versions; take the larger.
        avatarUrl = j.optJSONArray("images").objects().maxByOrNull { it.optInt("width") }?.optString("url")?.ifEmpty { null }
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
     * An artist's popular songs. Spotify blocks "top tracks" for personal apps (403 since Feb
     * 2026), so this falls back to searching the artist's songs: search ranks by popularity, so the
     * first hits are their biggest songs. Search returns at most 10 per page, so it reads a few.
     */
    suspend fun artistTopSongs(id: String, name: String): List<Song> = cached("artistTop:$id") {
        val top = runCatching { call("GET", "/artists/$id/top-tracks?market=from_token") }.getOrNull()
        val tracks = top?.takeIf { it.ok }?.json?.optJSONArray("tracks").objects()
        val list = if (tracks.isNotEmpty()) {
            tracks.mapIndexedNotNull { i, t -> parseSong(t, i) }
        } else coroutineScope {
            val q = URLEncoder.encode("artist:\"$name\"", "UTF-8")
            (0 until 4).map { page ->
                async {
                    runCatching {
                        get("/search?q=$q&type=track&limit=10&offset=${page * 10}")
                            .optJSONObject("tracks")?.optJSONArray("items").objects()
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
                .mapIndexedNotNull { i, t -> parseSong(t, i) }
                // Their own songs first, then ones they're featured on.
                .filter { s -> s.artists.any { it.id == id } }
                .sortedBy { s -> if (s.artistId == id) 0 else 1 }
        }
        list.distinctBy { it.title.lowercase().substringBefore(" (").substringBefore(" - ") }
            .take(10)
            .mapIndexed { i, s -> s.copy(index = i) }
    }

    /** Albums (up to 40) and the 10 newest singles. Spotify allows at most 10 per request here. */
    suspend fun artistDiscography(id: String): Discography = cached("artistDisco:$id") {
        coroutineScope {
            suspend fun page(group: String, offset: Int) = runCatching {
                get("/artists/$id/albums?include_groups=$group&limit=10&offset=$offset")
            }.getOrNull()
            val singles = async { page("single", 0)?.optJSONArray("items").objects().mapNotNull(::parseAlbum) }
            val first = page("album", 0)
            val total = first?.optInt("total") ?: 0
            val rest = (10 until minOf(total, 40) step 10).map { o -> async { page("album", o) } }.awaitAll()
            val albums = (listOf(first) + rest).flatMap { it?.optJSONArray("items").objects() }.mapNotNull(::parseAlbum)
            Discography(
                albums = albums.distinctBy { it.title.lowercase() },
                singles = singles.await().distinctBy { it.title.lowercase() },
            )
        }
    }

    /** Playlists this user can add songs to (their own and collaborative ones). */
    suspend fun addablePlaylists(): List<Collection> {
        me()
        return playlists().filter { it.ownerId == userId || it.collaborative }
    }

    /**
     * Adds a song to a playlist. Returns true on success; throws [NeedsPermission] if the login
     * was made before Mono asked for playlist editing.
     */
    suspend fun addToPlaylist(playlist: Collection, songUri: String): Boolean {
        val body = JSONObject().put("uris", JSONArray().put(songUri))
        var r = call("POST", "/playlists/${playlist.id}/items", body)
        if (!r.ok && !r.isScopeError()) r = call("POST", "/playlists/${playlist.id}/tracks", body) // older API
        if (r.code == 403 && r.isScopeError()) throw NeedsPermission()
        if (r.ok) cache.remove("tracks:${playlist.uri}")
        return r.ok
    }

    /** Creates a private playlist with this song in it. Returns it, or null if that failed. */
    suspend fun createPlaylist(name: String, songUri: String?): Collection? {
        me()
        val body = JSONObject().put("name", name).put("public", false)
        var r = call("POST", "/me/playlists", body)
        if (!r.ok && !r.isScopeError()) r = call("POST", "/users/${userId}/playlists", body) // older API
        if (r.code == 403 && r.isScopeError()) throw NeedsPermission()
        val created = r.takeIf { it.ok }?.json?.let(::parsePlaylist) ?: return null
        cache.remove("playlists")
        if (songUri != null) runCatching { addToPlaylist(created, songUri) }
        withContext(Dispatchers.Main) { playlistsVersion++ }
        return created
    }

    /** Whether this user may change a playlist (theirs, or collaborative). */
    fun canEdit(c: Collection): Boolean = c.kind == Kind.Playlist && (c.collaborative || (c.ownerId != null && c.ownerId == userId))

    /**
     * Deletes a playlist the user owns, or removes someone else's from their library. (Spotify
     * "deletes" by unfollowing: for the owner it disappears from everywhere.)
     */
    suspend fun deletePlaylist(c: Collection): Boolean {
        // Spotify blocks the old "unfollow" endpoint for personal apps (plain 403 "Forbidden");
        // removing it from the library is the current way, so try that first.
        var r = call("DELETE", "/me/library?uris=" + URLEncoder.encode(c.uri, "UTF-8"))
        if (!r.ok) r = call("DELETE", "/playlists/${c.id}/followers") // older API
        if (r.code == 403 && r.isScopeError()) throw NeedsPermission()
        if (r.ok) {
            cache.remove("playlists")
            withContext(Dispatchers.Main) { removedPlaylists.add(c.uri) }
        }
        return r.ok
    }

    /** Signs in again (with the permissions Mono asks for now). */
    fun requestPermissions() = onAuthExpired()

    /** Spotify says "Insufficient client scope" for a missing permission (a bare "Forbidden" is a blocked endpoint). */
    private fun ApiResult.isScopeError(): Boolean = text.contains("scope", ignoreCase = true)

    suspend fun search(query: String): SearchResults {
        val q = URLEncoder.encode(query, "UTF-8")
        val j = get("/search?q=$q&type=artist,track,album,playlist&limit=10")
        return SearchResults(
            artists = j.optJSONObject("artists")?.optJSONArray("items").objects().mapNotNull { a ->
                val id = a.optString("id").ifEmpty { return@mapNotNull null }
                ArtistInfo(id, a.optString("name"), a.image())
            },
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
                    "&client_id=" + URLEncoder.encode(clientIdOf(), "UTF-8")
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
            albumId = album?.optString("id")?.ifEmpty { null },
        )
    }

    private fun parsePlaylist(p: JSONObject): Collection? {
        val uri = p.optString("uri").ifEmpty { return null }
        val owner = p.optJSONObject("owner")?.optString("display_name").orEmpty()
        return Collection(
            p.optString("id"), uri, p.optString("name"), owner, p.image(), Kind.Playlist,
            ownerId = p.optJSONObject("owner")?.optString("id")?.ifEmpty { null },
            collaborative = p.optBoolean("collaborative"),
        )
    }

    private fun parseAlbum(a: JSONObject): Collection? {
        val uri = a.optString("uri").ifEmpty { return null }
        return Collection(
            a.optString("id"), uri, a.optString("name"), a.artistNames(), a.image(), Kind.Album,
            year = a.optString("release_date").take(4).ifEmpty { null },
        )
    }
}
