<p align="center">
  <img src="docs/readme/hero.webp" width="100%" alt="Nocturne: one music player for YouTube Music, Spotify, SoundCloud, Apple Music and Deezer">
</p>

<p align="center"><b>English</b> · <a href="README.uk.md">Українська</a></p>

<p align="center">
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest"><img src="https://img.shields.io/github/v/release/Lenny-Akumu/Nocturne?style=for-the-badge&label=Version&color=8B6BFF&labelColor=3B2A80&logo=github" alt="Version"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases"><img src="https://raw.githubusercontent.com/Lenny-Akumu/Nocturne/badges/downloads.svg" alt="Downloads"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/stargazers"><img src="https://img.shields.io/github/stars/Lenny-Akumu/Nocturne?style=for-the-badge&label=Stars&color=FFB547&labelColor=7A4A00&logo=github" alt="Stars"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-4FC3F7?style=for-the-badge&labelColor=0B4A66" alt="GPL-3.0"></a>
</p>

<p align="center">
  A music player that plays <b>YouTube Music</b>, <b>Spotify</b>, <b>SoundCloud</b>, <b>Apple Music</b> and <b>Deezer</b> in one place.<br>
  No ads, open source, one Kotlin Multiplatform codebase.
</p>

<p align="center">
  <a href="https://rookieenough.github.io/Orion-Data/app/?id=nocturne"><img src="docs/orion-store-badge.png" height="56" alt="Get on Orion Store"></a>
</p>

<p align="center"><img src="docs/readme/divider.svg" width="640" alt=""></p>

<p align="center">
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-android.apk"><img src="docs/readme/dl/android.svg" height="72" alt="Android"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-ios.ipa"><img src="docs/readme/dl/iphone.svg" height="72" alt="iPhone"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-Setup.exe"><img src="docs/readme/dl/windows.svg" height="72" alt="Windows"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-macos-arm64.dmg"><img src="docs/readme/dl/macos.svg" height="72" alt="macOS"></a>
</p>

<p align="center">
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-linux-x64.deb"><img src="docs/readme/dl/deb.svg" height="72" alt="Linux Mint, Ubuntu, Debian"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-linux-x64.rpm"><img src="docs/readme/dl/rpm.svg" height="72" alt="Fedora, openSUSE"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-linux-x64.tar.gz"><img src="docs/readme/dl/targz.svg" height="72" alt="Arch, CachyOS and other Linux"></a>
</p>

<p align="center"><img src="docs/readme/divider.svg" width="640" alt=""></p>

<p align="center">
  <a href="https://t.me/nocturne_mus"><img src="docs/readme/dl/telegram.svg" height="72" alt="Telegram: join the channel"></a>
</p>

<details>
<summary><b>Where the music comes from</b></summary>
<br>

Every track, album and playlist shows a badge for where it came from.

| | Source | What you get | Where the audio comes from |
|---|---|---|---|
| 🔴 | **YouTube Music** | home feed, search (songs, albums, playlists, artists), radio, search suggestions | YouTube |
| 🟢 | **Spotify** | search, albums, playlists, artists, new releases | the original recording in the Spotify app (Premium), otherwise the same recording from YouTube Music |
| 🟠 | **SoundCloud** | search, tracks, sets, artists, charts | SoundCloud, otherwise YouTube Music when a track has no stream |
| 🩷 | **Apple Music** | search, songs, albums, artists, no sign-in needed | the same recording from YouTube Music |
| 🟣 | **Deezer** | search, songs, albums, playlists, artists, no sign-in needed | the same recording from YouTube Music |
| 📁 | **On device** | your own audio files | the file itself |

Paste `music.youtube.com`, `youtube.com`, `open.spotify.com`, `soundcloud.com`, `music.apple.com` and `deezer.com` links straight into search, or open and share them to Nocturne on Android.

If a song won't play, Nocturne tries a fresh link, another format, then the same song on another service. You can also switch a song's source right in the player.

</details>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-screens.svg" height="30" align="top"> Screenshots

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/1.jpg" width="100%" alt="Home"><br><sub>Home</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/2.jpg" width="100%" alt="Player"><br><sub>Player</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/3.jpg" width="100%" alt="Lyrics"><br><sub>Synced lyrics</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/4.jpg" width="100%" alt="Queue"><br><sub>Up next</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/5.jpg" width="100%" alt="Search"><br><sub>Search across services</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/6.jpg" width="100%" alt="Settings"><br><sub>Settings</sub></td>
  </tr>
</table>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-features.svg" height="30" align="top"> Features

<table>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-services.svg" height="48" alt=""><br>
      <strong>Five services in one</strong><br>
      Search, libraries and recommendations from YouTube Music, Spotify, SoundCloud, Apple Music and Deezer. Likes and playlists sync with your accounts, and you pick which services feed your recommendations.<br><br>
      <code>YouTube Music</code> <code>Spotify</code> <code>SoundCloud</code> <code>Apple Music</code> <code>Deezer</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-lyrics.svg" height="48" alt=""><br>
      <strong>Lyrics</strong><br>
      Synced lyrics, line-by-line translation, your own syncing, lyric cards for stories, and lyrics recognised from the song itself.<br><br>
      <code>LRCLIB</code> <code>Translation</code> <code>Desktop widget</code>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-sound.svg" height="48" alt=""><br>
      <strong>Sound</strong><br>
      Equalizer with presets, Bass Boost, Slowed + Reverb, Nightcore, DJ transitions, crossfade, gapless playback, even loudness, and speed changes that keep the pitch.<br><br>
      <code>EQ</code> <code>Slowed + Reverb</code> <code>Nightcore</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-together.svg" height="48" alt=""><br>
      <strong>Listen together</strong><br>
      Friends, chat and music DNA. One queue with friends: flying emoji, song suggestions with voting, Blend, and playlists you edit together.<br><br>
      <code>Friends</code> <code>Chat</code> <code>Blend</code>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-radio.svg" height="48" alt=""><br>
      <strong>Radio and podcasts</strong><br>
      Thousands of live stations from any country, podcast subscriptions that resume where you stopped, and live transcripts.<br><br>
      <code>Radio</code> <code>Podcasts</code> <code>Android Auto</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-library.svg" height="48" alt=""><br>
      <strong>A smart library</strong><br>
      Smart playlists with your own rules, mood mixes, a time capsule, listening stats and achievements.<br><br>
      <code>Mixes</code> <code>Stats</code> <code>Achievements</code>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-designs.svg" height="48" alt=""><br>
      <strong>Seven designs</strong><br>
      Material You 3, Liquid Glass with real lens refraction, Windows Aurora, Pixel, Linux, Arch and Terminal on phones, tablets and desktop. A design for each device, accent colour from the playing song, seasonal effects and your own background.<br><br>
      <code>Material You</code> <code>Liquid Glass</code> <code>Aurora</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-desktop.svg" height="48" alt=""><br>
      <strong>On desktop</strong><br>
      Mica and Acrylic on Windows 11, system tray, a floating mini player, global hotkeys, Discord Rich Presence and MPRIS on Linux.<br><br>
      <code>Windows</code> <code>macOS</code> <code>Linux</code>
    </td>
  </tr>
</table>

### And more

- **What's playing?** Nocturne recognises the song playing around you.
- **Search by lyrics**: type a line you remember and find the song.
- **Comments** from YouTube and SoundCloud with clickable timestamps.
- **Offline**: download songs, playlists and albums from any service; a ring shows how much is saved. Auto-download liked songs over Wi-Fi.
- **Playlists your way**: your own photo as a cover, folders, sorting, copying a playlist to another service.
- **Nocturne account and device sync**: phone, PC and iPhone share one library, and an update reaches all your devices.
- **Last.fm scrobbling**, widgets in every size, and iPhone lock screen widgets.
- **13 languages**: English, Ukrainian, Polish, Czech, German, French, Spanish, Italian, Portuguese, Turkish, Japanese, Korean, Chinese.

<details>
<summary><b>Desktop hotkeys</b></summary>
<br>

| Keys | Action |
|---|---|
| `Ctrl` + `Space` | play / pause |
| `Ctrl` + `→` / `←` | next / previous track |
| `Ctrl` + `Shift` + `→` / `←` | seek forward / back |
| Media keys | work anywhere while something plays |
| `Esc` | back |

Every key can be changed in **Settings → Keyboard shortcuts**. On Windows they also work while the window is minimised.

</details>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-install.svg" height="30" align="top"> Install

The buttons at the top always point to the latest version. Every build is also on the [**Releases**](https://github.com/Lenny-Akumu/Nocturne/releases) page.

| Platform | File | How to install |
|---|---|---|
| **Android** 8.0+ | `Nocturne-android.apk` | Open the APK, or install from [**Orion Store**](https://rookieenough.github.io/Orion-Data/app/?id=nocturne) to get updates automatically |
| **Windows** 10 / 11 | `Nocturne-Setup.exe` | Run the installer. The audio engine (libVLC) is built in, and updates install from the app |
| **macOS** (Apple Silicon) | `Nocturne-macos-arm64.dmg` | Open the dmg and drag Nocturne to Applications |
| **Linux** Mint, Ubuntu, Debian, Pop!_OS, Zorin | `Nocturne-linux-x64.deb` | Open it, the package installer adds VLC too |
| **Linux** Fedora, openSUSE, Nobara | `Nocturne-linux-x64.rpm` | Open it, or `sudo dnf install ./Nocturne-linux-x64.rpm` |
| **Linux** Arch, CachyOS, Manjaro, any other | `Nocturne-linux-x64.tar.gz` | One command below (updates install from the app), or `makepkg -si` with [`packaging/linux/PKGBUILD`](packaging/linux/PKGBUILD) |
| **iPhone** | `Nocturne-ios.ipa` | With TrollStore, SideStore or AltStore. Updates install from the app |

> **Windows:** if SmartScreen says "Windows protected your PC", click **More info** → **Run anyway**. The installer isn't code-signed yet, so Windows doesn't know it. The app is open source and built here on GitHub Actions.

> **macOS:** Nocturne isn't signed by Apple. If macOS says the app is damaged or can't be opened, run this once in Terminal:
>
> ```sh
> xattr -cr /Applications/Nocturne.app
> ```

**Linux** in one command, on any distro: downloads the latest version, installs VLC if needed, and adds Nocturne to your app menu and a `nocturne` command. Works on GNOME, KDE, Cinnamon and tiling setups like niri, Hyprland and Sway.

```sh
curl -fsSL https://raw.githubusercontent.com/Lenny-Akumu/Nocturne/main/install.sh | sh
```

Uninstall: `curl -fsSL https://raw.githubusercontent.com/Lenny-Akumu/Nocturne/main/install.sh | sh -s -- --uninstall`

<details>
<summary><b>Signing in to your accounts</b></summary>
<br>

**Settings → Accounts**: sign in to bring in your liked songs, playlists, albums and artists.

- **YouTube Music**: "Sign in with Google" on Android, or sign in on the PC with a QR code from your phone.
- **SoundCloud**: sign in with the built-in browser.
- **Spotify**: create an app at [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard), add the Redirect URIs `nocturne://spotify-callback` (Android, iOS) and `http://127.0.0.1:43821/callback` (desktop), add your Spotify account's email under "User Management", paste the **Client ID** into Settings → Accounts → Spotify and tap "Continue with Spotify". Sign-in uses PKCE, no Client Secret needed.

</details>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-build.svg" height="30" align="top"> Building from source

You need **JDK 17+**, and the **Android SDK** (compileSdk 37) for Android.

```bash
# Android APK
./gradlew :composeApp:assembleRelease

# Run the desktop app
./gradlew :composeApp:run

# App image for the current OS (Windows, macOS or Linux)
./gradlew :composeApp:createReleaseDistributable
```

To sign the APK with your own key, set `NOCTURNE_KEYSTORE`, `NOCTURNE_KEYSTORE_PASSWORD`, `NOCTURNE_KEY_ALIAS` and `NOCTURNE_KEY_PASSWORD`. Without them a debug key is used.

For CI, add the secrets `NOCTURNE_KEYSTORE_BASE64` (your `.jks` in base64), `NOCTURNE_KEYSTORE_PASSWORD`, `NOCTURNE_KEY_ALIAS` and `NOCTURNE_KEY_PASSWORD` under **Settings → Secrets and variables → Actions**. Without them every build is signed with a new throwaway key, and a new version won't install over the old one.

The version lives in `composeApp/src/commonMain/kotlin/app/nocturne/BuildInfo.kt`. To release, run **Actions → Build → Run workflow** with *release* ticked, or push a `v<version>` tag. The release notes come from the app's "What's new" in `Changelog.kt`.

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-structure.svg" height="30" align="top"> How the project is built

<table>
  <tr><td><strong>Part</strong></td><td><strong>What it does</strong></td></tr>
  <tr><td><code>composeApp/src/commonMain</code></td><td>Shared UI (Compose Multiplatform, Material 3), models, the player queue, InnerTube (YouTube Music), Spotify Web API, LRCLIB, the library</td></tr>
  <tr><td><code>composeApp/src/jvmShared</code></td><td>Code shared by Android and desktop: NewPipe Extractor (YouTube and SoundCloud streams), file storage</td></tr>
  <tr><td><code>composeApp/src/androidMain</code></td><td>Media3 ExoPlayer, MediaSessionService, Android Auto, widgets, Material You</td></tr>
  <tr><td><code>composeApp/src/desktopMain</code></td><td>Bundled libVLC (vlcj), Mica and Acrylic through DWM, tray, MPRIS, updates that download only changed files</td></tr>
  <tr><td><code>composeApp/src/iosMain</code> · <code>iosApp</code></td><td>The iPhone player and widgets</td></tr>
  <tr><td><code>.github/workflows/build.yml</code></td><td>Builds for every platform and releases: each platform joins the release as soon as it's built</td></tr>
</table>

| Layer | Stack |
|---|---|
| UI | Compose Multiplatform, Material 3, MaterialKolor, Coil 3, Backdrop (Liquid Glass), Haze |
| Network | Ktor, OkHttp, kotlinx.serialization |
| Streams | NewPipe Extractor |
| Playback | Media3 ExoPlayer (Android), libVLC through vlcj (desktop), AVFoundation (iPhone) |

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-thanks.svg" height="30" align="top"> Credits

- **[Metrolist](https://github.com/mostafaalagamy/Metrolist)**: inspiration for the player.
- **[NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor)** (GPL-3.0): YouTube and SoundCloud streams.
- **[LRCLIB](https://lrclib.net)**: synced lyrics.
- **[MaterialKolor](https://github.com/jordond/MaterialKolor)** (MIT): Material You colours from artwork.
- **[Backdrop](https://github.com/Kyant0/AndroidLiquidGlass)** by Kyant (Apache-2.0): Liquid Glass lens refraction.
- **[Haze](https://github.com/chrisbanes/haze)** (Apache-2.0): background blur.
- **[Monocraft](https://github.com/IdreesInc/Monocraft)** (SIL OFL 1.1): the pixel font.

## <img src="docs/readme/s-disclaimer.svg" height="30" align="top"> Disclaimer

Nocturne is an unofficial client and isn't affiliated with YouTube, Google, Spotify, SoundCloud, Apple or Deezer. All trademarks belong to their owners. Use it in line with each service's terms and your local laws.

## <img src="docs/readme/s-license.svg" height="30" align="top"> License

Nocturne is released under the [GNU GPL v3.0](LICENSE): the code is open, and you're free to use, change and share it as long as derived works stay under GPL-3.0.

<p align="center">Made with 💜 for music</p>
