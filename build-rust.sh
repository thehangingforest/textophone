#!/usr/bin/env bash
# libtinyasr.a (arm64). ANDROID_NDK_HOME required. Rust required.
# Source is vendored at third_party/tinyasr (Apache-2.0). TASRC overrides it.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
DEST="$HERE/app/src/main/jniLibs/arm64-v8a"
INC="$HERE/app/src/main/cpp/include"

# C API v10, one language. Same tinyasr.h as the 0.1.2 build.
PIN="c2e03f26442ab2e4b9e14c3919a85eede2f86d84"
TASRC="${TASRC:-$HERE/third_party/tinyasr}"

: "${ANDROID_NDK_HOME:?NDK missing. export ANDROID_NDK_HOME=<android-ndk-r27c>}"

if [ ! -f "$TASRC/Cargo.toml" ]; then
    echo "tinyasr source missing: $TASRC" >&2
    exit 1
fi
if [ -f "$TASRC/PINNED" ] && [ "$(tr -d '[:space:]' < "$TASRC/PINNED")" != "$PIN" ]; then
    echo "third_party/tinyasr PINNED is not $PIN" >&2
    exit 1
fi

if ! command -v rustc >/dev/null 2>&1 || ! command -v cargo >/dev/null 2>&1; then
    echo "rustc/cargo missing. On the build machine:" >&2
    echo "  rustup-init -y --default-toolchain stable" >&2
    echo "  rustup target add aarch64-linux-android" >&2
    exit 1
fi

HOST_TAG="linux-x86_64"
CLANG="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin/aarch64-linux-android26-clang"
if [ ! -x "$CLANG" ]; then
    echo "clang not found: $CLANG" >&2
    exit 1
fi

if [ ! -d "$(rustc --print sysroot)/lib/rustlib/aarch64-linux-android" ]; then
    if ! command -v rustup >/dev/null 2>&1; then
        echo "target aarch64-linux-android missing and rustup is not installed" >&2
        exit 1
    fi
    rustup target add aarch64-linux-android
fi

mkdir -p "$DEST" "$INC"
export CC_aarch64_linux_android="$CLANG"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CLANG"
(
    cd "$TASRC"
    cargo build --release --target aarch64-linux-android --features c-api
)
cp "$TASRC/target/aarch64-linux-android/release/libtinyasr.a" "$DEST/"
cp "$TASRC/include/tinyasr.h" "$INC/"
echo "ok: $DEST/libtinyasr.a"
