package dev.mono.remote

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsIntent
import java.util.UUID
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.spotify.sdk.android.auth.PKCEInformationFactory
import com.spotify.sdk.android.auth.TokenExchangeRequest
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.mono.remote.data.MonoGraph
import dev.mono.remote.data.RemoteController
import dev.mono.remote.data.Session
import dev.mono.remote.data.SpotifyApi
import dev.mono.remote.ui.MonoApp
import dev.mono.remote.ui.MonoTheme
import dev.mono.remote.ui.SetupScreen
import dev.mono.remote.ui.ThemeMode
import dev.mono.remote.ui.WelcomeScreen

class MainActivity : ComponentActivity() {

    private lateinit var session: Session
    private lateinit var api: SpotifyApi
    private lateinit var remote: RemoteController

    private var signedIn by mutableStateOf(false)
    private var authError by mutableStateOf<String?>(null)
    private var themeMode by mutableStateOf(ThemeMode.Dark)
    private var loginInFlight = false
    /** The user's Spotify Client ID ("" until set up), and whether they're changing it. */
    private var clientId by mutableStateOf("")
    private var editingClientId by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        session = Session(this)
        clientId = session.clientId
        api = MonoGraph.api(this).also { it.onAuthExpired = ::startLogin }
        remote = RemoteController(applicationContext, api)
        themeMode = runCatching { ThemeMode.valueOf(session.themeMode) }.getOrDefault(ThemeMode.Dark)
        signedIn = session.hasCredentials
        handleRedirect(intent)

        setContent {
            MonoTheme(themeMode) {
                when {
                    clientId.isBlank() || (editingClientId && !signedIn) -> SetupScreen(
                        initial = clientId,
                        onCancel = if (clientId.isNotBlank()) ({ editingClientId = false }) else null,
                        onDone = { id ->
                            if (id != clientId) api.logout() // tokens belong to the old app
                            session.clientId = id
                            clientId = id
                            editingClientId = false
                            authError = null
                            startLogin()
                        },
                    )
                    !signedIn -> WelcomeScreen(
                        authError,
                        onConnect = ::startLogin,
                        onChangeClientId = { editingClientId = true },
                    )
                    else -> MonoApp(
                        api = api,
                        remote = remote,
                        themeMode = themeMode,
                        onThemeChange = {
                            themeMode = it
                            session.themeMode = it.name
                        },
                        onLogout = {
                            api.logout()
                            remote.disconnect()
                            signedIn = false
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRedirect(intent)
    }

    override fun onResume() {
        super.onResume()
        // Back from the browser without a redirect: the tab was closed, or Spotify showed an error
        // page (a wrong Client ID or Redirect URI never redirects back). Allow another attempt.
        if (loginInFlight && !signedIn && authError == null) {
            authError = "Login didn't finish. If Spotify said INVALID_CLIENT, check your Client ID and that the " +
                "Redirect URI is exactly ${BuildConfig.REDIRECT_URI}."
        }
        loginInFlight = false
    }

    /** Handles the login redirect (mono-remote://callback?code=…&state=…) from the browser. */
    private fun handleRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != Uri.parse(BuildConfig.REDIRECT_URI).scheme) return
        setIntent(Intent()) // don't process the same redirect twice (e.g. on rotation)
        loginInFlight = false
        val error = data.getQueryParameter("error")
        val code = data.getQueryParameter("code")
        when {
            error != null -> authError = if (error == "access_denied") "Login was cancelled." else "Spotify login failed: $error"
            data.getQueryParameter("state") != session.pendingState -> authError = "Spotify login failed: state mismatch. Try again."
            else -> exchangeCode(code)
        }
    }

    override fun onStart() {
        super.onStart()
        if (signedIn) remote.connect()
    }

    override fun onStop() {
        super.onStop()
        remote.disconnect()
    }

    override fun onDestroy() {
        super.onDestroy()
        // The API client outlives this activity (the background listener uses it too).
        api.onAuthExpired = {}
        remote.disconnect()
    }

    /**
     * Authorization Code flow with PKCE (Spotify removed the old token flow in Nov 2025), done in a
     * browser tab. Going through the installed Spotify app fails with
     * AUTHENTICATION_SERVICE_UNAVAILABLE on current Spotify versions; the web login is reliable.
     * Normally only needed once: afterwards the refresh token keeps the session alive.
     */
    private fun startLogin() {
        if (loginInFlight || clientId.isBlank()) return
        loginInFlight = true
        val pkce = PKCEInformationFactory.create()
        val state = UUID.randomUUID().toString()
        session.pendingVerifier = pkce.verifier
        session.pendingState = state
        val url = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", BuildConfig.REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", pkce.challenge)
            .appendQueryParameter("scope", SCOPES.joinToString(" "))
            .appendQueryParameter("state", state)
            .build()
        val tab = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setColorScheme(CustomTabsIntent.COLOR_SCHEME_DARK)
            .build()
        runCatching { tab.launchUrl(this, url) }.onFailure {
            // No Custom Tabs browser: fall back to any browser.
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
                .onFailure { loginInFlight = false; authError = "No browser found to log in with." }
        }
    }

    private fun exchangeCode(code: String?) {
        val verifier = session.pendingVerifier
        if (code.isNullOrEmpty() || verifier == null) {
            authError = "Spotify login failed: no authorization code."
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    TokenExchangeRequest.Builder()
                        .setClientId(clientId)
                        .setCode(code)
                        .setRedirectUri(BuildConfig.REDIRECT_URI)
                        .setCodeVerifier(verifier)
                        .build()
                        .execute()
                }
            }
            val token = result.getOrNull()
            if (token != null && token.isSuccess && !token.accessToken.isNullOrEmpty()) {
                session.pendingVerifier = null
                session.saveToken(token.accessToken!!, token.expiresIn, token.refreshToken)
                authError = null
                signedIn = true
                api.onLoggedIn()
                remote.connect()
            } else {
                authError = "Spotify login failed: " +
                    (token?.errorDescription ?: token?.error ?: result.exceptionOrNull()?.message ?: "token exchange failed")
            }
        }
    }

    private companion object {
        val SCOPES = arrayOf(
            "app-remote-control",
            "user-read-private",
            "user-library-read",
            "user-library-modify",
            "playlist-read-private",
            "playlist-read-collaborative",
            "playlist-modify-public",
            "playlist-modify-private",
            "user-read-recently-played",
            "user-read-playback-state",
            "user-modify-playback-state",
        )
    }
}
