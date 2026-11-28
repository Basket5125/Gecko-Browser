#!/bin/sh
# Rebuilds ../jniLibs/armeabi-v7a/libs.so from tlsshim.c without the NDK:
# any clang with the ARM backend plus ld.lld (e.g. rust-lld -flavor gnu).
# usage: build.sh [path-to-ld.lld]
set -e
cd "$(dirname "$0")"
LLD="${1:-ld.lld}"
T=$(mktemp -d)
# Stub libc.so/libdl.so, only so the shim records them as DT_NEEDED.
printf 'void dlopen(void){}\nvoid dlsym(void){}\n' > "$T/dl.c"
printf 'void pthread_once(void){}\nvoid *realloc(void *p, unsigned n){return 0;}\nvoid free(void *p){}\n' > "$T/c.c"
for x in dl c; do
  clang --target=armv7a-linux-androideabi -mthumb -fPIC -c "$T/$x.c" -o "$T/$x.o"
  "$LLD" -flavor gnu -shared -soname lib$x.so -o "$T/lib$x.so" "$T/$x.o" 2>/dev/null \
    || "$LLD" -shared -soname lib$x.so -o "$T/lib$x.so" "$T/$x.o"
done
clang --target=armv7a-linux-androideabi -march=armv7-a -mthumb -mfloat-abi=softfp -fPIC -O2 \
  -ffreestanding -fno-stack-protector -fvisibility=hidden -Wall -c tlsshim.c -o "$T/tlsshim.o"
ARGS="-shared -soname libs.so --hash-style=sysv -z noexecstack -z max-page-size=4096 --build-id=none"
"$LLD" -flavor gnu $ARGS -o ../jniLibs/armeabi-v7a/libs.so "$T/tlsshim.o" "$T/libc.so" "$T/libdl.so" 2>/dev/null \
  || "$LLD" $ARGS -o ../jniLibs/armeabi-v7a/libs.so "$T/tlsshim.o" "$T/libc.so" "$T/libdl.so"
rm -rf "$T"
