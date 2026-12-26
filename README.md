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

Now Playing shows the cover edge to edge, and an animated cover when the album has one. Spotify
doesn't offer those to other apps, so Mono looks the album up on Apple Music's public pages (it
sends only the artist and album name). Turn on power saving to skip animated covers.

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
