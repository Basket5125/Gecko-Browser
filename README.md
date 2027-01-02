# Gecko-Browser

A lightweight Android web browser built on Mozilla's [GeckoView](https://mozilla.github.io/geckoview/),
made to run well on old phones: a current Gecko engine on Android 4.1 and newer, tested on a Galaxy
S4 with Android 4.4.

> **Note:** Most of this project was written by AI. If you don't like that, don't use it, but don't complain about it.

Fork of [ethanc8/Gecko-Browser](https://github.com/ethanc8/Gecko-Browser).

<p>
  <img src="docs/screenshots/browsing.png" width="270" alt="Browsing a Wikipedia article">
  <img src="docs/screenshots/menu.png" width="270" alt="Menu opened with the menu key">
</p>

## Features

- GeckoView 162.0.2, [modified](engine/README.md) to run on Android 4.1+ (Mozilla's own needs 8.0)
- Pages drawn by the graphics chip or by the CPU, whichever works on the phone
- Tabs: full-screen tab switcher, optional "keep pages loaded in every tab" mode
- Bottom menu on the hardware menu key, history, bookmarks, downloads, share, shortcuts to pages on
  the home screen
- Light, dark and OLED (pure black) themes
- Address bar shows the domain; tap to edit the full address, with history and search suggestions
- **Lite mode** for slow devices, in three levels. Unneeded scripts, widgets and embeds never start
  downloading; Extra lite also loads news sites without scripts. *Menu → Load this site fully* turns
  it off for one site.
- **[Site rules](rules/README.md)** updated from this repository every 10 hours, plus your own blocks
- **Player** button: opens a page's video in the phone's own player or another app (MX Player,
  VLC…), with a local HTTPS proxy so old phones can play videos from modern sites
- Password manager, parental control, privacy options, HTTP or SOCKS proxy, notifications about new
  releases
- Ad and tracker blocking (Gecko's built-in lists)
- Private mode, auto-hiding address bar, long-press menu for links and images

## Download

Get the APK from [Releases](https://github.com/Basket5125/Gecko-Browser/releases):

| Version | Engine | Android | Processor |
|---|---|---|---|
| [1.0-beta.4](https://github.com/Basket5125/Gecko-Browser/releases/tag/v1.0-beta.4) | GeckoView 162 | 4.1+ | ARMv7 with NEON (`armeabi-v7a`) |
| [0.8.0](https://github.com/Basket5125/Gecko-Browser/releases/tag/v0.8.0) | GeckoView 118 | 4.0+ | ARMv7, ARM64, x86, x86_64 |

There is no ARM64 build with the new engine; 64-bit phones that still run 32-bit apps can use the
ARMv7 one. The code of the version with GeckoView 118 is in the branch `gecko118`.

Back up your data before you update from 0.8: going back to it with the same profile may not work.

## Build

Requirements: JDK 17, Android SDK (platform 34, build-tools 34.0.0), and the engine files.

The engine is our own build of GeckoView 162.0.2. Its main library is larger than GitHub's 100 MB
file limit, so the files are not in this repository. Build them from the sources in
[engine/](engine/README.md), or take the libraries out of a released APK (`lib/armeabi-v7a/`; the
Java part, `arm.aar`, still has to be built). The directory must look like this:

```
aar/arm.aar   arm/*.so      phones (armeabi-v7a)
aar/x86.aar   x86/*.so      emulator
SHA256SUMS                  optional; the libraries are checked against it
```

Name it in `local.properties` in the project root (git-ignored), next to the SDK:

```properties
sdk.dir=/path/to/Android/sdk
gecko.engine.dir=/path/to/engine-files
```

Then:

```sh
./gradlew assembleDebug                 # app/build/outputs/apk/debug/
./gradlew assembleRelease               # app/build/outputs/apk/release/
./gradlew assembleDebug -Pgecko=x86     # for an x86 emulator
./gradlew testDebugUnitTest
```

Release signing reads `keystore.properties` in the project root (git-ignored):

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without that file, release APKs are built unsigned.

Things that have to stay as they are for Android 4.x: `androidx.media3` 1.2.1 (the last version for
Android 4.1), the forced old `androidx` versions in `app/build.gradle`, multidex and desugaring.

On the Android 4.1 emulator pages stay black, because it cannot show OpenGL surfaces. Create an
empty file `files/texture-view` in the app's data directory to draw them another way.

## License

[GPL-3.0](LICENSE). GeckoView and the changes to it in [engine/](engine/README.md) are licensed under
the [MPL-2.0](https://www.mozilla.org/MPL/2.0/). The Roboto fonts (`app/src/main/assets/fonts`) are by
Google, licensed under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).
