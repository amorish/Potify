

<p align="center">
  <img src="docs/brand/app-icons_versions/app_logo_github.png" width="124" height="124" alt="Audioaura logo" />
</p>

<h1 align="center">Audioaura</h1>

<p align="center">
  <strong>A modern, Classic-UI audio client for Spotify, YouTube Music, Live Radio, and Podcasts on Android, Android TV, and Wear OS.</strong>
</p>

<p align="center">
  <a href="https://github.com/jasonbburks/Audioaura/releases/latest"><img src="https://raw.githubusercontent.com/rubenpgrady/get-it-on-github/refs/heads/main/get-it-on-github.png" height="54" alt="Get it on GitHub" /></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2Fjasonbburks%2FAudioaura"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/refs/heads/main/assets/graphics/badge_obtainium.png" height="54" alt="Get it on Obtainium" /></a>
</p>

<p align="center">
  <a href="https://github.com/jasonbburks/Audioaura/releases"><img src="https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fjasonbburks%2FAudioaura%2Fbadges%2Fdownloads.json&style=flat-square" alt="Total Downloads" /></a>
  <a href="https://github.com/jasonbburks/Audioaura/releases/latest"><img src="https://img.shields.io/github/v/release/jasonbburks/Audioaura?style=flat-square&color=1ED760&label=Release" alt="Latest Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/jasonbburks/Audioaura?style=flat-square" alt="License: GPL-3.0" /></a>
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 10+" />
</p>

<p align="center">
  <img src="docs/brand/banner_github_potify.png" width="100%" alt="Audioaura Banner" />
  <img src="docs/brand/banner_2.jpg" width="100%" alt="Audioaura Banner 2" />
  <img src="docs/brand/banner_3.jpg" width="100%" alt="Audioaura Banner 3" />
</p>


---

## Features

- **Familiar Spotify Interface** — Home shelves, Search, Your Library, playlists, podcasts, and Connect playback.
- **Lyrics & Visual Polish** — Word-synced lyrics (`Classic` & `Apple Music` animations), animated album covers, themes, and wallpapers.
- **Two-Way Liked Music Sync** — Sync newly liked and removed tracks cleanly between Spotify and YouTube Music, including in the background.
- **Custom Icons & Adaptive Widget** — Switch launcher icon styles in Appearance settings and resize the Now Playing home-screen widget across 4 layouts.
- **Extensible & Offline-Ready** — Install user extensions for downloads, additional audio sources, and lyrics, or use **No account** mode for local files.
- **Every Form Factor** — Built for phones, tablets, Android Auto, Android TV, and Wear OS.

## Star History

<a href="https://star-history.com/#jasonbburks/Audioaura&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=jasonbburks/Audioaura&type=Date&theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=jasonbburks/Audioaura&type=Date" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=jasonbburks/Audioaura&type=Date" />
  </picture>
</a>

## Download & Setup

<!-- RELEASE_LINKS_START -->
### Direct APK Downloads (Latest Release: `v1.5.1`)

| Architecture | Description | Direct Download |
| :--- | :--- | :--- |
| **ARMv8 (`arm64-v8a`)** | Modern 64-bit Android phones & tablets (recommended) | [`Potify-1.5.1-arm64.apk`](https://github.com/jasonbburks/Audioaura/releases/download/v1.5.1/Potify-1.5.1-arm64.apk) |
| **ARMv7 (`armeabi-v7a`)** | Older 32-bit Android devices | [`Potify-1.5.1-arm32.apk`](https://github.com/jasonbburks/Audioaura/releases/download/v1.5.1/Potify-1.5.1-arm32.apk) |
| **Universal** | Both ARMv8 + ARMv7 in one APK | [`Potify-1.5.1-universal.apk`](https://github.com/jasonbburks/Audioaura/releases/download/v1.5.1/Potify-1.5.1-universal.apk) |
| **Android TV** | TV build | [`Potify-1.5.1-TV.apk`](https://github.com/jasonbburks/Audioaura/releases/download/v1.5.1/Potify-1.5.1-TV.apk) |
<!-- RELEASE_LINKS_END -->

### Latest Development Builds (`main`, unwrapped `.apk`)

| Architecture | Direct Download |
| :--- | :--- |
| **ARMv8 (`arm64-v8a`)** | [`Potify-Debug-arm64.apk`](https://github.com/jasonbburks/Audioaura/releases/download/nightly/Potify-Debug-arm64.apk) |
| **ARMv7 (`armeabi-v7a`)** | [`Potify-Debug-arm32.apk`](https://github.com/jasonbburks/Audioaura/releases/download/nightly/Potify-Debug-arm32.apk) |
| **Universal** | [`Potify-Debug-universal.apk`](https://github.com/jasonbburks/Audioaura/releases/download/nightly/Potify-Debug-universal.apk) |
| **Android TV** | [`Potify-Debug-TV.apk`](https://github.com/jasonbburks/Audioaura/releases/download/nightly/Potify-Debug-TV.apk) |

1. Download the APK matching your device above (or browse all builds on [GitHub Releases](https://github.com/jasonbburks/Audioaura/releases)), or track this repository in **Obtainium**.
2. Install on **Android 10+** and sign in with your Spotify account (or choose **No account** for offline/extension playback).
3. Release builds check for in-app updates automatically and anytime inside **Settings -> About**.

## Building

Requires **JDK 17+** and **Android SDK**. The Android project lives in `base/`:

```bash
cd base
./gradlew assembleDebug --no-configuration-cache
./gradlew testDebugUnitTest --no-configuration-cache
```

## Disclaimer & Credits

- Not affiliated with or endorsed by Spotify or YouTube. Blocking ads may violate service Terms of Use; use at your own risk.
- Offline downloads are powered strictly by user-installed extensions, not Spotify DRM streams.
- Based on [Revera](https://github.com/caruno-git/Revera), [Orpheon](https://github.com/kota-zo/Orpheon), and [Myspoti](https://github.com/kota-zo/myspoti) (GPL-3.0). See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) and [`LICENSE`](LICENSE).
