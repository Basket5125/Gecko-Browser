#!/bin/bash
# usage: GECKO_SRC=... ENGINE_OUT=... package.sh x86|arm
# Builds the AAR with Gradle, replaces its libraries with the stripped ones plus libcompat16.so
# and writes $ENGINE_OUT/aar/<arch>.aar, $ENGINE_OUT/<arch>/*.so and $ENGINE_OUT/SHA256SUMS.
# Do not run two of these at once: the two Gradle builds share folders.
set -e -o pipefail
a=$1; case $a in x86) o=x86; cfg=mozconfig-x86; abi=x86;; arm) o=armopt; cfg=mozconfig-armopt; abi=armeabi-v7a;; *) echo "usage: $0 x86|arm" >&2; exit 2;; esac
: "${GECKO_SRC:?set GECKO_SRC}" "${ENGINE_OUT:?set ENGINE_OUT}"
export PORT_DIR=$(cd "$(dirname "$0")" && pwd)
export GECKO_SRC=$(cd "$GECKO_SRC" && pwd)
mkdir -p "$ENGINE_OUT/aar"; export ENGINE_OUT=$(cd "$ENGINE_OUT" && pwd)
exec 9> "$ENGINE_OUT/.package.lock"; flock 9

(cd "$GECKO_SRC" && MOZCONFIG=$PORT_DIR/$cfg ./mach --no-interactive gradle geckoview:assembleDebug)

"$PORT_DIR/stage.sh" $a | tee "$ENGINE_OUT/stage-$a.txt"
if grep -E "missing|RELR|GNU_HASH|nativewindow|mediandk" "$ENGINE_OUT/stage-$a.txt"; then
  echo "the libraries above will not load on API 16" >&2; exit 9
fi

W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
(cd "$W"
 unzip -qo "$GECKO_SRC/obj-$o/gradle/build/mobile/android/geckoview/outputs/aar/geckoview-debug.aar"
 rm -rf jni; mkdir -p jni/$abi; cp "$ENGINE_OUT/$a"/*.so jni/$abi/
 rm -f "$ENGINE_OUT/aar/$a.aar"; zip -q -1 -r "$ENGINE_OUT/aar/$a.aar" .)

(cd "$ENGINE_OUT" && find . -type f \( -name '*.so' -o -name '*.aar' \) -print0 | xargs -0 sha256sum > SHA256SUMS)
echo "done: $ENGINE_OUT"
