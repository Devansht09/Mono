# Mono: a minimal Spotify remote for Android

Mono is a clean, glassy front end for your Spotify account. Audio is still played by the official
Spotify app running in the background. Mono browses your library and controls playback through
Spotify's Web API (Spotify Connect). You need Spotify Premium.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="200" alt="Home"></td>
    <td align="center"><img src="docs/screenshots/library.png" width="200" alt="Library"></td>
    <td align="center"><img src="docs/screenshots/album.png" width="200" alt="Album page"></td>
    <td align="center"><img src="docs/screenshots/now-playing.png" width="200" alt="Now playing"></td>
  </tr>
  <tr>
    <td align="center"><b>Home</b></td>
    <td align="center"><b>Library</b></td>
    <td align="center"><b>Album</b></td>
    <td align="center"><b>Now Playing</b></td>
  </tr>
</table>

## One-time setup (about 5 minutes)

1. Go to https://developer.spotify.com/dashboard and click **Create app**.
   - Redirect URI: `mono-remote://callback`
   - APIs used: tick **Android** and **Web API**
2. In the app's settings, add an Android package:
   - Package name: `dev.mono.remote`
   - SHA-1 fingerprint: the fingerprint of the key you build with. For debug builds, get it with:
     ```
     keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
     ```
     (On Windows the keystore is at `%USERPROFILE%\.android\debug.keystore`. You can also run
     `gradlew signingReport`.)
3. If your Spotify app is in development mode, add your Spotify account under **User Management**.
4. Copy `local.properties.example` to `local.properties` in the project root, then paste in
   your app's **Client ID**:
   ```
   spotify.clientId=YOUR_CLIENT_ID
   ```
   If Android Studio already created `local.properties` (it adds `sdk.dir` on first sync), just
   add the `spotify.clientId` line to it. `local.properties` is git-ignored, so the ID never leaves
   your machine.
5. Make sure Spotify is installed on the phone and you're logged in.

## Build and install

You need JDK 17 or 21. Gradle 8.11 doesn't run on newer JDKs. Point `JAVA_HOME` at the JDK, then,
with the phone plugged in and USB debugging allowed:

```
gradlew installDebug
```

You can also open the folder in Android Studio and press Run. If Studio fails to sync, set
*Settings → Build → Gradle → Gradle JDK* to a JDK 17 or 21 (for example the bundled `jbr-21`).

## Notes

- Login opens in the browser (Authorization Code with PKCE). Mono then refreshes the token on its own.
- The Spotify app must be running on the phone. If nothing is playing, Mono starts playback there.
- The volume slider sets the phone's media volume.
- The blur effect needs Android 12+. Older versions show a solid tinted surface instead.
- Lyrics come from [LRCLIB](https://lrclib.net) when available.
