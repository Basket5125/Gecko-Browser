#!/bin/bash
# usage: stage.sh x86|arm : strips Gecko's libraries into $ENGINE_OUT/<arch> and checks them
# against API 16. Needs GECKO_SRC; reads the objdir built by build-gecko.sh.
set -e
a=$1; case $a in x86) o=x86;; arm) o=armopt;; *) echo "usage: $0 x86|arm" >&2; exit 2;; esac
: "${GECKO_SRC:?set GECKO_SRC}" "${ENGINE_OUT:?set ENGINE_OUT}"
PORT=$(cd "$(dirname "$0")" && pwd); ENGINE_OUT=$(mkdir -p "$ENGINE_OUT" && cd "$ENGINE_OUT" && pwd)
D=$ENGINE_OUT/$a; rm -rf "$D"; mkdir -p "$D"
ST=${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}/clang/bin/llvm-strip
for l in "$GECKO_SRC"/obj-$o/dist/bin/*.so; do "$ST" --strip-unneeded -o "$D/$(basename "$l")" "$l" & done; wait
cp "$PORT/out/$a/libcompat16.so" "$D/"
[ $a = x86 ] && (cd "$D"; python3 -I "$PORT/guardfix.py" $(ls *.so | grep -v compat16) > /dev/null)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
cd "$D"
for l in *.so; do readelf -W --dyn-syms $l; done | awk '$7!="UND"&&$8!=""{sub(/@.*/,"",$8);print $8}' | LC_ALL=C sort -u > "$T/def"
LC_ALL=C sort -u "$PORT/data/sys16.txt" > "$T/sys16"
for l in *.so; do
  readelf -W --dyn-syms $l | awk '$7=="UND"&&$5=="GLOBAL"{sub(/@.*/,"",$8);print $8}' | LC_ALL=C sort -u | LC_ALL=C comm -23 - "$T/def" | LC_ALL=C comm -23 - "$T/sys16" | sed "s/^/$l missing: /"
  echo "$l $(readelf -Wd $l | grep -oE '\((GNU_HASH|HASH|RELR|ANDROID_REL|TEXTREL)\)' | paste -sd' ' -) $(readelf -Wd $l | grep NEEDED | grep -oE '\[[^]]+' | tr -d '[' | paste -sd, -)"
done
