# GeckoView 162.0.2 for Android 4.1+

GeckoView is Mozilla's browser engine as an Android library. Upstream 162 needs Android 8.0
(API 26). This directory holds the changes that make it run from Android 4.1 (API 16), on
32-bit ARM (`armeabi-v7a`) and `x86`.

- `patches/` changes to Mozilla's source code
- `port/` build scripts, mozconfigs and `libcompat16.so`, which supplies the functions that old
  Android versions do not have

## Upstream source

| | |
|---|---|
| Repository | https://github.com/mozilla-firefox/firefox |
| Tag | `FIREFOX_162_0_2_RELEASE` |
| Commit | `240969af5975604545e2a230c17bcb3868808f45` |

## Required tools

These are the versions used for the published engine. Other versions were not tried.

| Tool | Version | Used for |
|---|---|---|
| Linux x86_64 host | Debian 13, Python 3.13.5 | everything |
| clang / lld | 22.1.8 (Mozilla's toolchain, in `~/.mozbuild/clang`) | Gecko |
| Android NDK | r30 (30.0.16248370) | Gecko |
| Android NDK | r23c (23.2.8568313) | `libcompat16.so` only |
| Android SDK | platform `android-37.2`, build-tools 37.0.0 | Java part |
| JDK | 25.0.5 | Gradle |
| Gradle / Android Gradle plugin | 9.9.1 / 9.5.1 (chosen by the source tree) | Java part |
| Rust, ARM build | **1.95.0** | cross-language LTO |
| Rust, x86 build | 1.101.0 | |
| cbindgen, NASM, Node.js | 0.29.4, 3.02, 24.22.3 | Gecko |
| binutils `readelf`, `zip`, `unzip`, `flock` | host packages | packaging |

The ARM build needs Rust 1.95.0 because `rustc` and clang must use the same LLVM major version
(22) for LTO. With a newer Rust the link fails with "Invalid record".

The build machine had 32 threads and 125 GB of RAM (the minimum needed was not measured). Each
object directory takes about 15 GB. Set `JOBS` to change the number of parallel jobs.

## Build

Below, `$ENGINE` is the directory that contains this README.

1. Get the source:

       git clone --depth 1 --branch FIREFOX_162_0_2_RELEASE https://github.com/mozilla-firefox/firefox.git
       export GECKO_SRC=$PWD/firefox

2. Apply the patches, in order:

       cd "$GECKO_SRC"
       for p in "$ENGINE"/patches/*.patch; do git apply "$p" || break; done

3. Install the tools. In the source tree:

       ./mach python python/mozboot/mozboot/android.py --ndk-only --no-interactive
       ./mach python python/mozboot/mozboot/android.py --artifact-mode --no-interactive

   Then add Rust with its Android targets:

       rustup toolchain install 1.95.0 1.101.0
       rustup target add --toolchain 1.95.0 thumbv7neon-linux-androideabi
       rustup target add --toolchain 1.101.0 i686-linux-android

   Download NDK r23c and unpack it. `mach` fetches clang and the other tools into `~/.mozbuild`
   when they are missing.

4. Build `libcompat16.so` (both architectures). Both "still missing" lines must be empty:

       NDK23=/path/to/android-ndk-r23c "$ENGINE"/port/build.sh

5. ARM only: get Mozilla's profile for profile-guided optimisation. The published engine used
   the ARM profile of a **162.0.3** release build (revision
   `e23cd165345170b3e6c355b50937a8b0247c94d6`), not of 162.0.2:

       mkdir -p pgo && cd pgo
       curl -L -o profdata.tar.xz https://firefox-ci-tc.services.mozilla.com/api/queue/v1/task/PQHosjoPSci4Wo9TflOk9w/artifacts/public/build/profdata.tar.xz
       tar xJf profdata.tar.xz      # merged.profdata, en-US.log
       export PGO_DIR=$PWD

   Mozilla's server lists this artifact as expiring on 2027-12-24.

6. ARM: build, then package.

       export ENGINE_OUT=/path/to/engine-files
       "$ENGINE"/port/build-gecko.sh arm        # log: build-arm.log, last line "EXIT 0"
       "$ENGINE"/port/package.sh arm

7. x86 (emulator): build, then package. No LTO and no PGO.

       export RUSTUP_TOOLCHAIN=1.101.0
       "$ENGINE"/port/build-gecko.sh x86
       "$ENGINE"/port/package.sh x86
       unset RUSTUP_TOOLCHAIN

   Do not run two `package.sh` at once: the two Gradle builds share folders.

## Output

    $ENGINE_OUT/
      aar/arm.aar      aar/x86.aar
      arm/*.so         x86/*.so       (stripped, including libcompat16.so)
      SHA256SUMS

Tell the app build where this is, in its `local.properties`:

    gecko.engine.dir=/path/to/engine-files

The app build checks the libraries it copies against `SHA256SUMS`. `-Pgecko=x86` selects the x86
files. An AAR has no dependency list, so the app's `build.gradle` names the libraries the engine
needs (for example media3 1.2.1).

## Patches

| File | Content |
|---|---|
| `01-java-media-hls.patch` | Video and audio: `MediaCodec` without the API 21 callbacks (`JellyBeanAsyncCodec`), media3 lowered to 1.2.1 (the last version for API 16) for HLS |
| `02-java-api16.patch` | GeckoView's Java code: guards and replacements for APIs newer than 16 |
| `03-widget-gl-api16.patch` | C++: JNI and OpenGL calls that old Android does not have |
| `04-fonts.patch` | Fonts: the system font list of old Android, and font files placed in the profile |
| `05-webrender-adreno3xx.patch` | WebRender: works around shader compiler faults of Adreno 3xx drivers and caches compiled programs there |
| `06-egl-native-fence.patch` | No native fence on drivers without `eglDupNativeFenceFDANDROID` (crash on a Galaxy Note 3 with Android 5.0). Added after the published library was built; `fixNativeFence` in `app/build.gradle` makes the same change in that library |

## What `port/` does

| File | Purpose |
|---|---|
| `compat16.c` | functions missing in Android 4.1's C library and NDK libraries (media functions are stubs that report failure) |
| `tlsshim.c` | more pthread keys on Android 4.3 and older, which allow only 64 per process |
| `crashlog.c` | debug aid, inactive unless the file `/data/local/tmp/gv/crashlog` exists on the device |
| `test.c` | on-device test of `libcompat16.so` (`ctest`) |
| `build.sh` | builds `libcompat16.so` |
| `data/miss16.txt` | symbols Gecko's libraries import that API 16 lacks |
| `data/sys16.txt` | symbols that API 16 system libraries export; `stage.sh` checks against it |
| `data/sup-arm-...txt` | symbols of the NDK's `libandroid_support`, part of which is linked into `libcompat16.so` |
| `mozconfig-armopt`, `mozconfig-x86` | Gecko build options |
| `build-gecko.sh`, `stage.sh`, `package.sh` | build, strip and check, assemble the AAR |
| `guardfix.py` | x86 only: patches the stack-guard reads, which Android 4.1 breaks; run by `stage.sh` |

The lists in `data/` were made once by comparing Mozilla's official GeckoView 162 AAR with the
Android API 16 libraries. The commands for that were not saved. After moving to a new Gecko
version they have to be regenerated.

## What was checked

- The patches apply to a clean copy of the touched files at the commit above. The resulting 68
  files are identical (SHA-256) to the source tree the engine was built from.
- The scripts in `port/` were cleaned up for publication (paths became variables, and `package.sh`
  merges two earlier scripts). They pass a syntax check, but **they have not been run end to end
  in this form**, and a build from a fresh clone following these steps has not been done.
- Bit-for-bit reproducibility of the published binaries was not checked.
- Device tests according to the project notes: Galaxy S4 (Android 4.4.2), Galaxy S3 LTE
  (Android 4.3), and an Android 4.1.2 x86 emulator. **No ARM device with Android 4.1 or 4.2 was
  tested.**

## Licence

The patches change Mozilla's source files and are distributed under the
[Mozilla Public License 2.0](https://www.mozilla.org/MPL/2.0/), like the files they change. The
new Java files added by the patches carry the MPL 2.0 header.

The files in `port/` are not part of Mozilla's source tree; they are distributed under the same
licence. `libcompat16.so` also contains code from the Android NDK's `libandroid_support`, which is
covered by the NDK's own notices.

## Corrected while the app is built

`buildSrc/src/main/java/EngineFixes.java` changes these things in the engine's Java classes when the
app is built: `AccessibilityNodeInfo.setInputType()` does not exist before Android 4.4,
`EditorInfo.contentMimeTypes` does not exist before Android 7.1, and before Android 4.3
`MediaCodecInfo.getCapabilitiesForType()` is not called, because it crashes on some devices. The
answers of `HardwareCodecCapabilityUtils` are also kept between starts, because asking every codec
took 4.5 seconds on a Galaxy S4. If you
build the engine again, you can put version checks into `SessionAccessibility.java`,
`GeckoEditable.java` and `HardwareCodecCapabilityUtils.java` instead.
