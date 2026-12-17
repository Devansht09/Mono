package dev.mono.remote.data

import android.content.Context
import dev.mono.remote.BuildConfig

/** Stores the Web API access token and app preferences. */
class Session(context: Context) {
    private val prefs = context.getSharedPreferences("mono_session", Context.MODE_PRIVATE)

    /** A token that is still valid for at least another minute, or null. */
    val token: String?
        get() {
            val t = prefs.getString(KEY_TOKEN, null) ?: return null
            val expiresAt = prefs.getLong(KEY_EXPIRES, 0L)
            return if (System.currentTimeMillis() < expiresAt - 60_000) t else null
        }

    /** Long-lived; used to get a fresh access token without asking the user again. */
    val refreshToken: String? get() = prefs.getString(KEY_REFRESH, null)

    val hasCredentials: Boolean get() = token != null || refreshToken != null

    fun saveToken(token: String, expiresInSeconds: Int, refreshToken: String?) {
        val editor = prefs.edit()
            .putString(KEY_TOKEN, token)
            .putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresInSeconds * 1000L)
        // Spotify may or may not rotate the refresh token; keep the old one if not.
        if (!refreshToken.isNullOrEmpty()) editor.putString(KEY_REFRESH, refreshToken)
        editor.apply()
    }

    fun clearToken() {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_EXPIRES).remove(KEY_REFRESH).apply()
    }

    /** PKCE verifier for a login that is in progress (survives the app being killed meanwhile). */
    var pendingVerifier: String?
        get() = prefs.getString(KEY_VERIFIER, null)
        set(value) = prefs.edit().putString(KEY_VERIFIER, value).apply()

    /** OAuth state for a login in progress, to reject forged redirects. */
    var pendingState: String?
        get() = prefs.getString(KEY_STATE, null)
        set(value) = prefs.edit().putString(KEY_STATE, value).apply()

    var themeMode: String
        get() = prefs.getString(KEY_THEME, "Dark") ?: "Dark"
        set(value) = prefs.edit().putString(KEY_THEME, value).apply()

    /**
     * The user's own Spotify app Client ID, entered on the setup screen. A build can bake one in
     * (local.properties) as the default; published APKs don't, so everyone brings their own.
     */
    var clientId: String
        get() = prefs.getString(KEY_CLIENT_ID, null)?.ifBlank { null } ?: BuildConfig.SPOTIFY_CLIENT_ID
        set(value) = prefs.edit().putString(KEY_CLIENT_ID, value.trim()).apply()

    /** When an album or playlist runs out, keep the music going with similar songs. */
    var keepPlaying: Boolean
        get() = prefs.getBoolean(KEY_KEEP_PLAYING, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_PLAYING, value).apply()

    private companion object {
        const val KEY_KEEP_PLAYING = "keep_playing"
        const val KEY_CLIENT_ID = "client_id"
        const val KEY_TOKEN = "token"
        const val KEY_EXPIRES = "expires_at"
        const val KEY_THEME = "theme"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_VERIFIER = "pkce_verifier"
        const val KEY_STATE = "oauth_state"
    }
}
