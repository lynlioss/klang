![Klang mockup: lyrics, home and now playing](assets/banner.png)

# Klang

<div align="center">

[![Stars](https://shieldcn.dev/github/stars/lynlioss/klang.svg)](https://github.com/lynlioss/klang/stargazers)
[![License](https://shieldcn.dev/github/license/lynlioss/klang.svg)](https://github.com/lynlioss/klang/blob/main/LICENSE)
[![Version](https://shieldcn.dev/github/release/lynlioss/klang.svg)](https://github.com/lynlioss/klang/releases/latest)
[![Downloads](https://shieldcn.dev/github/downloads/lynlioss/klang.svg)](https://github.com/lynlioss/klang/releases)

</div>

A lightweight music player for Android, built with Material 3 Expressive.

*Klang* is the German word for "sound" or "tone". It covers the note itself and the way it carries across a room.

> Beta. Klang is unstable and in active development, so some features are not ready yet and things move around between releases.

## Features

- Play local music with artwork and track details read from your files.
- Podcasts have a separate space for shows, episodes, listening progress and video playback. Enable it during onboarding or in Settings → Podcasts.
- Edit descriptive metadata and choose Song or Podcast in Properties → Edit.
- My Mix shuffles your music library automatically. Delete audio files from Properties with confirmation.
- Import public Spotify and YouTube Music songs and playlists, with background progress, embedded artwork and original audio quality.
- Create and manage playlists, and arrange the songs in any order.
- Adjust the sound with a 10-band EQ, custom presets and separate speaker and Bluetooth settings.
- Connect to other services through plugins.
- Add **Sync** from Recommended plugins to search your Spotify library, manage playlists, stream matching recordings from YouTube Music or Qobuz, and download songs for offline playback.
- Follow synced lyrics, with word-by-word highlighting when available.
- Browse your library and control playback through a Material 3 Expressive interface.
- Analytics are optional and off until you choose Yes. Change your choice in Settings → Privacy.

![Klang mockup: the equalizer and the song properties sheet](assets/banner2.png)

## Get it

Grab the latest build from the [releases page](https://github.com/lynlioss/klang/releases/latest).

Klang's updater downloads only Klang's official release APK, checks its published
SHA-256 and size, and verifies that its package, version and signing key match the
installed app before opening Android's installation confirmation. Android's
install permission and Play Protect checks still apply.

App plugins are installed separately: Klang opens their GitHub release page in
your browser. Download and install the plugin APK yourself, return to Klang, and
enable it in Plugins. Klang never downloads plugin APKs. JSON lyrics plugins can
still be added inside Klang.

Read the [podcast guide](docs/podcasts.md) for podcast storage, classification and Sync support.

Read the [music import guide](docs/music-imports.md) for source support and quality details.

To create a lyrics, music source, or music download provider, read the [plugin guide](docs/plugins.md). Plugin API 1 lets community plugins provide catalog pages, accounts, playlist actions, streams and downloads through separately installed APKs. The optional [Sync](https://github.com/lynlioss/klang-sync) and [Music Import plugin](https://github.com/lynlioss/music-import-klang) keep service APIs and download runtimes outside Klang and update independently.

## Build it yourself

You need JDK 17 and the Android SDK with platform 37.2 and build tools 37.

```sh
git clone https://github.com/lynlioss/klang.git
cd klang
printf 'sdk.dir=/path/to/Android/sdk\n' > local.properties
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`. A release build runs `./gradlew assembleRelease` and is signed with the key named in `keystore.properties`, or with the debug key when no keystore is configured.

Klang is released under the GNU GPL v3. The licenses for the bundled fonts and icons are in `licenses/`.
