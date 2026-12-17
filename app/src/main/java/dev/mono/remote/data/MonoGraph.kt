package dev.mono.remote.data

import android.content.Context

/**
 * Process-wide singletons. The Web API client is shared by the app and the background listener:
 * Spotify rotates refresh tokens, so two clients refreshing on their own would log each other out.
 */
object MonoGraph {
    @Volatile private var api: SpotifyApi? = null

    fun api(context: Context): SpotifyApi = api ?: synchronized(this) {
        api ?: Session(context.applicationContext).let { session ->
            SpotifyApi(session, clientIdOf = { session.clientId })
        }.also { api = it }
    }
}
