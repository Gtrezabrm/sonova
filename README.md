# Sonova

<p align="center"><img src="assets/sonova-logo.png" alt="Sonova logo" width="190"></p>

<p align="center"><strong>Search · Download · Listen · Identify · Radio</strong></p>

<p align="center">
  <a href="https://github.com/sudoRmMyLife/sonova/releases/latest"><img src="https://img.shields.io/github/v/release/sudoRmMyLife/sonova?style=for-the-badge&color=7c3aed" alt="Latest release"></a>
  <a href="https://github.com/sudoRmMyLife/sonova/releases"><img src="https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2FsudoRmMyLife%2Fsonova%2Fmain%2F.github%2Fbadges%2Fdownloads.json&style=for-the-badge" alt="Downloads"></a>
  <a href="https://github.com/sudoRmMyLife/sonova/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/sudoRmMyLife/sonova/ci.yml?style=for-the-badge&label=CI" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84?style=for-the-badge&logo=android" alt="Android 8.0+">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue?style=for-the-badge" alt="MIT license"></a>
</p>

Sonova is a free, no-account Android music app: search every major catalog at once
(or paste a link), stream instantly, download **tagged audio files with cover art and
lyrics**, identify songs playing around you, and spin up Spotify-style radio
stations, all in English and Persian (full RTL).

> Sonova is based on [Unstream](https://github.com/amiralibg/unstream) by Amirali
> Beigi, an unofficial Android build. All credit for the original idea and the
> desktop app goes to him. This repository is a separate Kotlin codebase written
> for Android, not a fork of the desktop code, and it is not affiliated with the
> original project.
>
> Built with the help of AI agents, directed and tested by **Mehdi Rajabi (LOOMDEV)**.

## Screenshots

<p align="center">
  <img src="assets/screenshots/home.png" width="250" alt="Home: search, paste a link, Identify and Radio">
  <img src="assets/screenshots/identify.png" width="250" alt="Identify music with the microphone">
  <img src="assets/screenshots/playlists.png" width="250" alt="Explore official Spotify and Deezer playlists">
</p>
<p align="center">
  <img src="assets/screenshots/radio-stations.png" width="250" alt="Radio stations by genre">
  <img src="assets/screenshots/live-radio.png" width="250" alt="Live internet radio">
  <img src="assets/screenshots/settings.png" width="250" alt="Settings: theme and palettes">
</p>
<p align="center">
  <img src="assets/screenshots/player.png" width="250" alt="Full player: queue, lyrics, speed and timer">
  <img src="assets/screenshots/playback-dark.png" width="250" alt="Full player in dark mode">
</p>

## Features

### Search and links
- One search across **Deezer, Apple Music, SoundCloud, Spotify and YouTube**, with
  All / Songs / Artists / Albums / Playlists categories. Each service answers on
  its own, results appear as soon as the first replies, and one failing service
  never hides the others.
- Artist search ranks the real artist first (followers, catalog presence, verified
  signals, cross-provider agreement), so empty same-name accounts sink.
- Paste a track, album or playlist link from Spotify, Deezer, Apple Music,
  YouTube or SoundCloud and it just works.
- Smart home with trending chart, new releases and a daily mix from your local
  taste. Artist pages carry top tracks, discography and similar artists, with
  one-tap download of all top tracks.

### Player
- Full player with queue (swipe remove, reorder), shuffle, repeat, sleep timer
  with fade-out, playback speed with pitch preserved, and a big **Shuffle all**
  button for the whole local library.
- Synced lyrics with tap-to-seek and auto-follow, favorites, recently played and
  most played.
- Six equalizer presets plus a loudness balance that lifts quiet tracks so volume
  stays even. Queue, position and modes survive restarts.

### Downloads
- Tagged audio at up to **128, 192 or 320 kbps** (the highest source bitrate
  under your cap, no lossy re-encoding), or the original stream untouched.
  Cover art and lyrics are written into the tags; files land in
  `Music/Unstream` via MediaStore so every player finds them.
- Matching prefers the official upload over remixes, live versions and covers.
  Several sources race (JioSaavn, SoundCloud, InnerTube, plus Piped, Invidious
  and Audius staggered in, with yt-dlp as fallback) with a strict match
  gate, so a fast wrong remix can't win.
- Batch downloads with pause, resume, cancel and retry; progress/ETA from real
  bytes; at most two at a time so the downloader doesn't get rate-limited.

### Library
- Reads music from the whole device, with albums, artists, playlists and search.
- Playlists you create yourself, duplicate finder, listening stats, and playlist
  export as **M3U** through the share sheet.
- **Explore playlists:** official Spotify editorial picks and charts plus Deezer
  top playlists, opened straight into play/download like any other collection.

### Identify music
- Shazam-style recognition: hold the phone near the music, Sonova records a short
  clip, builds the **DejaVu audio signature on device** and uploads only that
  signature, **never the audio**.
- Recognitions are kept in a local history and open straight in the player.
  (Clean-room Kotlin port; the module is GPL-3.0, see [Licenses](#licenses).)

### Radio
- **Stations:** start a Spotify-style station from any song, artist or genre seed
  and get a continuous track queue with live lyrics.
- **Live radio:** thousands of stations from Radio Browser with ICY now-playing
  metadata, synced lyrics, and search by station, genre or country.

### Settings and quality of life
- Appearance: system/light/dark theme plus six palettes (Midnight Gold house
  theme, Royal Purple, Ocean Sapphire, Rose Quartz, Emerald, Light Ivory).
- Playback: streaming/download quality, equalizer, loudness, **offline mode**.
- Language: English or Persian with full RTL, switchable instantly.
- Storage & data: live cache/app-data sizes, clear cache, clear search /
  recognition / listening history, replay the welcome tour.
- Downloads: yt-dlp version and one-tap update if downloads start failing.
- About: version, share the app, open-source licenses.
- Diagnostics: connection test, copyable play/search reports, clear crash log.
- Quick-jump chips at the top of Settings, and **launcher shortcuts** , 
  long-press the app icon to jump into Identify, Radio or Search.

### Built for low-end phones
- minSdk 26, split APKs per ABI plus a universal APK, bounded caches, lazy lists,
  at most two parallel downloads, light Material 3 Expressive motion (no heavy blur).

## Download

Latest release (v1.0.27): playback fix. The source race (JioSaavn, SoundCloud,
InnerTube, with Piped, Invidious and Audius staggered in, yt-dlp as fallback)
no longer dies when the player cancels a previous load, and full-stream
sources get their full time to answer on slow networks.

- **arm64** (most phones): [sonova-v1.0.27-arm64.apk](https://github.com/sudoRmMyLife/sonova/releases/download/v1.0.27/sonova-v1.0.27-arm64.apk)

> Upgrading from v1.0.22 to v1.0.25? Those builds were signed with a different
> key, so uninstall the old copy once before installing v1.0.27. Your downloaded
> music in `Music/Unstream` stays on the phone. Upgrading from v1.0.21 or
> v1.0.26 installs normally.

[All versions are on the Releases page](https://github.com/sudoRmMyLife/sonova/releases).
This app is not on Google Play. To install, download the APK and allow your
browser/file manager to install apps when Android asks.

## Permissions and privacy

| Permission | Used for |
|---|---|
| Internet | Catalog search, streaming, downloads, radio, recognition lookup |
| Microphone (`RECORD_AUDIO`) | Music identification only, requested at first use. Audio never leaves the phone, only the computed signature is uploaded |
| Notifications | Download/playback progress |
| Media/audio access | Finding songs already on your device for the Library |
| Storage (Android < 10 only) | Saving downloads to `Music/Unstream` |

No accounts, no API keys, no analytics. Listening/search history stays in the
app's private storage and can be wiped from Settings → Storage & data.

## Troubleshooting

- **Downloads suddenly fail**, YouTube changes often break the extractor.
  Settings → Downloads → **Update yt-dlp**, then retry.
- **A track plays only a 30-second preview**, every full-stream source was
  blocked on this network (often a YouTube bot-wall on the exit IP). Wait a
  while, switch networks/VPN, or download instead, the app keeps trying
  alternative sources automatically.
- **Nothing plays offline**, that's Offline mode in Settings → Playback.
  Turn it off to stream again.

## Build

Requires **JDK 17+**, **Gradle 9.9.4** (via the wrapper) and the **Android SDK** (platform 37, build-tools 37):

```bash
sh scripts/fetch-assets.sh          # fonts + yt-dlp + Gradle wrapper (SHA-256 verified)
./gradlew testDebugUnitTest         # unit tests
./gradlew assembleDebug             # debug APKs (per-ABI splits)
./gradlew assembleRelease           # minified release APKs
```

The font files, the yt-dlp zipapp and the Gradle wrapper jar are binary, so
they are fetched once instead of stored in git, every download is verified
against a pinned SHA-256 checksum. If you already have Gradle 9.9.4 installed,
`gradle wrapper` also restores the wrapper jar.

Pushes and pull requests run the same tests and debug build in GitHub Actions
([.github/workflows/ci.yml](.github/workflows/ci.yml)).

### Project layout

```
app/src/main/java/app/unstream/android/
├── core/          models, contracts, settings types
├── data/          catalog/providers, InnerTube, yt-dlp engine,
│                  lyrics, library (Room), diagnostics, radio
├── download/      download queue, tagging, MediaStore saving
├── player/        playback service, stream resolver, controller
├── recognition/   DejaVu signature + recognition client (GPL-3.0)
└── ui/            Compose screens, view models, FA/EN strings
```

## Credits

- Original [Unstream](https://github.com/amiralibg/unstream) by Amirali Beigi
- [youtubedl-android](https://github.com/yausername/youtubedl-android), bundling
  yt-dlp, Python and ffmpeg for Android
- [yt-dlp](https://github.com/yt-dlp/yt-dlp) and FFmpeg for finding/converting audio
- AndroidX Media3 (ExoPlayer) for playback, Coil for images, Room for the library
- Vazirmatn font by Saber Rastikerdar (SIL Open Font License 1.1)
- Radio Browser for the live-station directory; Deezer public API for stations

See [NOTICE](NOTICE) for the full list.

## Licenses

MIT for the app's own source code; the original Unstream copyright notice is
preserved in [LICENSE](LICENSE) alongside the copyright for this Android port.

The music recognition module is a clean-room Kotlin port of GPL-3.0 open-source
implementations (Metrolist, Flow, Echo Music and SongRec) and is distributed
under GPL-3.0, full text in [licenses/GPL-3.0.txt](licenses/GPL-3.0.txt).
Licenses for every bundled third-party component are listed in [NOTICE](NOTICE)
and inside the app (Settings → Open source licenses).

---

<p align="center">Sonova, search, download, listen. Made with open source, for music lovers.</p>
