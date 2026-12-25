# Sonova

<p align="center"><img src="assets/sonova-logo.png" alt="Sonova logo" width="160"></p>

Sonova is based on [Unstream](https://github.com/amiralibg/unstream) by Amirali Beigi, unofficial Android build. All credit for the original idea and the desktop app goes to him.
This repository is a separate Kotlin codebase written for Android, not a fork of the
desktop code, and it is not affiliated with the original project.

Sonova was built with the help of AI agents, directed and tested by Mehdi Rajabi.

Paste a Spotify, Deezer, Apple Music, YouTube or SoundCloud track, album or playlist
link, or search every catalog at once, then stream or download tagged audio files.
No accounts and no API keys. Downloads land in Music/Unstream with cover art and
lyrics in the tags.

## Features

- Search across Deezer, Apple Music, SoundCloud and YouTube at once, with All,
  Songs, Artists, Albums and Playlists categories. Each service answers on its
  own: results show as soon as the first service replies, and one failing
  service never hides the others. Artist search ranks the real artist first
  using followers, catalog presence, verified signals and cross-provider
  agreement, so empty same-name accounts sink.
- Smart home with trending chart, new releases and a daily mix from your local
  taste. Artist pages carry top tracks, discography and similar artists, with
  one-tap download of all top tracks. Batch downloads with pause, resume,
  cancel and retry, offline mode, listening stats, duplicate finder and
  playlist export as M3U.
- Identify music playing around you: a Shazam-style recognizer records a short
  clip, builds the DejaVu audio signature on device and uploads only that
  signature (never the audio). Recognition history is kept locally and can be
  replayed from the player.
- Spotify-style radio: start a station from any song, artist or genre seed,
  with continuous tracks, live lyrics and a queue you can control. The Live
  radio tab streams thousands of stations from Radio Browser with ICY
  now-playing metadata and synced lyrics.
- Redesigned Settings: appearance (theme mode + six palettes), playback
  (quality, six equalizer presets, loudness, offline mode), language, storage
  and data tools (cache size, clear cache, clear search/recognition/listening
  history, replay welcome tour), yt-dlp updates, About/licenses and
  diagnostics (connection test, copy/clear reports).
- Launcher shortcuts: long-press the app icon to jump straight into Identify,
  Radio or Search.
- Paste a track, album or playlist link from Spotify, Deezer, Apple Music, YouTube
  or SoundCloud.
- Downloads at 128, 192 or 320 kbps mp3, or the original stream, tagged with cover
  art and lyrics. Matching prefers the official upload over remixes, live versions
  and covers.
- Full music player: queue with swipe remove and reorder, shuffle, repeat, sleep
  timer with fade out, playback speed with pitch preserved, equalizer presets,
  loudness balance, synced lyrics with tap to seek, favorites, recently played,
  most played, and a big Shuffle all button for the whole local library.
- Library reads music from the whole device storage, with albums, artists,
  playlists and search.
- English by default, Farsi with full RTL switchable in settings. Vazirmatn typeface.
- Built for low-end phones: minSdk 26, split APKs per ABI, bounded image caches,
  lazy lists, at most two parallel downloads, no heavy blur or constant animation.

## Download

Direct APK download (v1.0.21, arm64-v8a, suits most phones):
https://github.com/sudoRmMyLife/sonova/releases/download/v1.0.21/sonova-v1.0.21-arm64.apk

All versions are on the Releases page. This app is not on Google Play.

## Build

Requires JDK 17 or newer and the Android SDK (platform 35, build-tools 35).

The font files, the yt-dlp zipapp and the Gradle wrapper jar are binary, so
they are fetched once instead of stored in git. Downloads are verified against
pinned SHA-256 checksums:

    sh scripts/fetch-assets.sh
    ./gradlew testDebugUnitTest assembleDebug

If you already have Gradle 8.14 installed, `gradle wrapper` also restores the
wrapper jar. Pull requests and pushes run the same tests and debug build in
GitHub Actions (.github/workflows/ci.yml).

## Credits

- Original Unstream by Amirali Beigi: https://github.com/amiralibg/unstream
- youtubedl-android, which bundles yt-dlp, Python and ffmpeg for Android
- yt-dlp and ffmpeg for finding and converting audio
- AndroidX Media3 for playback
- Vazirmatn font by Saber Rastikerdar, SIL Open Font License 1.1

See NOTICE for the full list.

## License

MIT for the app's own source code. The original Unstream copyright notice is
preserved in LICENSE alongside the copyright for this Android port.

The music recognition module is a clean-room Kotlin port of GPL-3.0 open-source
implementations (Metrolist, Flow, Echo Music and SongRec) and is distributed
under GPL-3.0; see licenses/GPL-3.0.txt. Licenses for every bundled third-party
component are also listed in NOTICE and inside the app (Settings → Open source
licenses).
