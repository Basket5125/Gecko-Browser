#!/bin/sh
# Builds libcompat16.so for ARM and x86 into out/<arch>/ and lists what GeckoView 162 still
# lacks on API 16 (both "still missing" lines must end up empty).
# Needs NDK r23c (the last with API 16 and libandroid_support). Set NDK23 to its directory.
set -e
cd "$(dirname "$0")"; rm -rf out; mkdir -p out/arm out/x86
T=${NDK23:-$HOME/android-ndk-r23c}/toolchains/llvm/prebuilt/linux-x86_64
[ -x "$T/bin/llvm-nm" ] || { echo "no NDK r23c at $T, set NDK23" >&2; exit 1; }
# data/miss16.txt: symbols Gecko's libraries import that API 16 does not have.
{ grep -E '^(AMedia|AHard|AImage|ANative)' data/miss16.txt | while read s; do case $s in
  *_new|*_create*|*_get*Buffer|*getWindow|*toSurface|*toString) echo "NOPTR($s)";;
  *_isCryptoSchemeSupported|AMediaFormat_get*|*_delete|*_release) echo "FALSE_($s)";;
  *) echo "NOERR($s)";; esac; done; } > out/media_stubs.h
SUP=$(sort data/miss16.txt | LC_ALL=C sort | LC_ALL=C comm -12 - data/sup-arm-linux-androideabi-libandroid_support.txt)
for s in $SUP; do echo "JUMP($s)"; done > out/support_jumps.h
one() { # dir triple libdir
  $T/bin/llvm-objcopy $(for s in $SUP; do echo "--redefine-sym $s=as_$s"; done) $T/sysroot/usr/lib/$3/libandroid_support.a out/$1/support.a
  $T/bin/$2-clang -O2 -fPIC -shared -fvisibility=hidden -fno-builtin -Wall -Wno-incompatible-library-redeclaration -Wl,-soname,libcompat16.so -Wl,--hash-style=sysv -Wl,--no-undefined -Wl,-Bsymbolic \
    -Iout -o out/$1/libcompat16.so compat16.c tlsshim.c crashlog.c -Wl,--whole-archive out/$1/support.a -Wl,--no-whole-archive -llog -ldl -lm
  $T/bin/llvm-nm -D --defined-only out/$1/libcompat16.so | awk '{sub(/@.*/,"",$3);print $3}' | LC_ALL=C sort -u > out/$1/def.txt
  echo "$1 still missing: $(LC_ALL=C sort data/miss16.txt | LC_ALL=C comm -23 - out/$1/def.txt | paste -sd' ' -)"
}
one arm armv7a-linux-androideabi16 arm-linux-androideabi & a=$!; one x86 i686-linux-android16 i686-linux-android & b=$!; wait $a; wait $b
# The test is compiled like Gecko (API 26 symbols), with the old bionic only at run time.
# To run it: push out/<arch>/libcompat16.so and ctest to an Android 4.1 device, then
# LD_LIBRARY_PATH=. ./ctest
for x in "arm armv7a-linux-androideabi26" "x86 i686-linux-android26"; do set -- $x
  $T/bin/$2-clang -O1 -pie -Wl,--hash-style=sysv -o out/$1/ctest test.c -Lout/$1 -lcompat16 -Wl,-rpath-link,out/$1; done
ls -l out/*
