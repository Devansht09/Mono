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

## Install

1. On your phone, download the latest `Mono-….apk` from
   [Releases](https://github.com/Devansht09/Mono/releases/latest) and open it. If Android asks,
   allow your browser to install apps.
2. Make sure the Spotify app is installed and you're logged in. You need Spotify Premium.

## First launch (about 2 minutes, all on the phone)

Spotify gives every app its own free key (a *Client ID*), so you make one for Mono. Mono walks
you through it:

1. **Create a Spotify app.** Tap *Open Spotify Dashboard*, log in, tap **Create app**, and give
   it any name and description.
2. **Add the Redirect URI.** Paste `mono-remote://callback` (Mono has a Copy button) as the
   Redirect URI and tap **Add**. Tick **Web API**, agree to the terms and save.
3. **Paste the Client ID.** Copy the Client ID from the top of your new app's page and go back to
   Mono. It notices the ID on your clipboard and offers to paste it. Then log in.

That's all: no package name, no SHA-1 fingerprint, and no User Management (your own account is
allowed automatically).

Afterwards Mono asks for **Notification access**. Turn it on so Mono always sees what Spotify is
playing. It only reads Spotify's player, never your notifications.

*If Android won't let you turn on Notification access* (Android 13+ blocks it for apps installed
from a browser), open *Settings → Apps → Mono → ⋮ → Allow restricted settings*, then try again.

**Sharing with friends:** a friend can use your Client ID if you add their Spotify account under
*User Management* in your app's dashboard. Spotify only allows a handful of people per personal
app, so each friend can also just make their own.

## Build from source

You need JDK 17 or 21 (Gradle 8.11 doesn't run on newer JDKs). With the phone plugged in and USB
debugging on:

```
gradlew installDebug
```

Or open the folder in Android Studio and press Run. If sync fails, set *Settings → Build → Gradle
→ Gradle JDK* to a JDK 17 or 21 (for example the bundled `jbr-21`).

Optional: put `spotify.clientId=YOUR_CLIENT_ID` in `local.properties` to skip the setup screen on
your own builds.

## Publishing a release

Releases are built and signed by GitHub Actions (`.github/workflows/release.yml`) whenever you push
a version tag.

**Once: make a signing key and give it to GitHub.** Every release must be signed with the *same*
key, or phones refuse to install it as an update. Keep the file and passwords somewhere safe and
backed up, outside this repo.

1. Create the key (`keytool` ships with Android Studio, in its `jbr/bin` folder):
   ```
   keytool -genkeypair -v -keystore mono-release.jks -alias mono -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Add four repository secrets under *GitHub → Settings → Secrets and variables → Actions*:

   | Secret | Value |
   |---|---|
   | `MONO_KEYSTORE_BASE64` | the key file as Base64 (below) |
   | `MONO_KEYSTORE_PASSWORD` | the keystore password you chose |
   | `MONO_KEY_ALIAS` | `mono` |
   | `MONO_KEY_PASSWORD` | the key password (the same as the keystore password if you pressed Enter) |

   To get the Base64 text on Windows (PowerShell), which copies it to the clipboard:
   ```
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("mono-release.jks")) | Set-Clipboard
   ```
   On macOS or Linux: `base64 -i mono-release.jks | pbcopy` (or `base64 -w0 mono-release.jks`).

**Each release:**

```
git tag v1.0.0
git push origin v1.0.0
```

The action builds `Mono-v1.0.0.apk` and attaches it to a new GitHub Release with generated notes.
Follow it in the repo's *Actions* tab. Use a higher version for each release (v1.0.1, v1.1.0…).

To sign release builds on your own machine, add `release.keystore`, `release.storePassword`,
`release.keyAlias` and `release.keyPassword` to `local.properties`.

## Notes

- Login opens in the browser (Authorization Code with PKCE). Mono then refreshes the token on its own.
- Your Client ID is stored only on your phone. To switch to another one, tap *Use a different
  Client ID* on the welcome screen.
- The Spotify app must be running on the phone. If nothing is playing, Mono starts playback there.
- The volume slider sets the phone's media volume.
- The blur effect needs Android 12+. Older versions show a solid tinted surface instead.
- Lyrics come from [LRCLIB](https://lrclib.net) when available.
