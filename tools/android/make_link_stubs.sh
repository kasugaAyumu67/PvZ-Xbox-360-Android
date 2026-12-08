#!/usr/bin/env bash
# Creates empty libpthread.a and librt.a for the Android (bionic) link.
#
# Bionic puts pthread and rt inside libc, so there are no separate libraries. The ReXGlue SDK's
# CMake still adds -lpthread and -lrt on Unix, which fails to link ("unable to find library").
# The stubs are archives with one unused object: nothing is pulled from them, they only satisfy
# the names. Usage: make_link_stubs.sh <ndk-root> <output-dir>
set -euo pipefail
NDK="$1"
OUT="$2"
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
TARGET="aarch64-linux-android33"   # arm64-v8a, API 33: the ABI and API the build uses

mkdir -p "$OUT"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
echo 'int ewj_link_stub;' > "$tmp/stub.c"
"$BIN/clang" --target="$TARGET" -c "$tmp/stub.c" -o "$tmp/stub.o"
for lib in pthread rt; do
  "$BIN/llvm-ar" rcs "$OUT/lib$lib.a" "$tmp/stub.o"
done
ls -l "$OUT"
