#!/bin/bash
# usage: GECKO_SRC=/path/to/firefox build-gecko.sh x86|arm [mach args]
# Builds Gecko. Run build.sh first: the link needs out/<arch>/libcompat16.so.
# The log goes to $LOG_DIR/build-<arch>.log, its last line is "EXIT <code>".
set -e
a=$1; shift || true
export PORT_DIR=$(cd "$(dirname "$0")" && pwd)
case $a in x86) cfg=mozconfig-x86;; arm) cfg=mozconfig-armopt;; *) echo "usage: $0 x86|arm [mach args]" >&2; exit 2;; esac
: "${GECKO_SRC:?set GECKO_SRC to the patched source tree}"
LOG=${LOG_DIR:-$PWD}/build-$a.log
cd "$GECKO_SRC"; export MOZCONFIG=$PORT_DIR/$cfg
[ $# = 0 ] && set -- build
set +e
{ ./mach --no-interactive "$@"; rc=$?; echo "EXIT $rc"; } > "$LOG" 2>&1
tail -n 1 "$LOG"; exit $rc
