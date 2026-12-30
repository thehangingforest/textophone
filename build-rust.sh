#!/usr/bin/env bash
# Compile la lib Rust statique tinyasr pour aarch64-linux-android et la depose
# dans app/src/main/jniLibs/arm64-v8a/ (liee par CMake via IMPORTED).
set -euo pipefail

: "${ANDROID_NDK_HOME:?ANDROID_NDK_HOME non defini (chemin du NDK, ex. ~/Android/Sdk/ndk/26.1.10909125)}"
: "${TASRC:?TASRC non defini — clone https://github.com/dkaraush/tinyasr et exporte TASRC}"
HERE="$(cd "$(dirname "$0")" && pwd)"
DEST="$HERE/app/src/main/jniLibs/arm64-v8a"
CLANG="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"

[ -x "$CLANG" ] || { echo "clang NDK introuvable: $CLANG" >&2; exit 1; }
[ -f "$TASRC/Cargo.toml" ] || { echo "sources Rust introuvables: $TASRC" >&2; exit 1; }

# Cible deja installee a la main depuis l'archive rust-std-1.101.0 (cf. README du jour) :
# rustup target add echouerait sur un conflit de fichiers. On verifie seulement sa presence.
RUSTLIB="$(rustc --print sysroot)/lib/rustlib/aarch64-linux-android"
[ -d "$RUSTLIB" ] || { echo "cible aarch64-linux-android absente de $RUSTLIB" >&2; exit 1; }
echo "==> cible aarch64-linux-android presente ($RUSTLIB)"

echo "==> cargo build --release --features c-api"
( cd "$TASRC" && CC_aarch64_linux_android="$CLANG" \
    cargo build --release --target aarch64-linux-android --features c-api )

mkdir -p "$DEST/include"
cp "$TASRC/target/aarch64-linux-android/release/libtinyasr.a" "$DEST/libtinyasr.a"
cp "$TASRC/include/tinyasr.h" "$DEST/include/tinyasr.h"
echo "==> $DEST/libtinyasr.a ($(stat -c%s "$DEST/libtinyasr.a") o)"
