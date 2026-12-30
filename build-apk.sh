#!/usr/bin/env bash
# Enchaine : verification NDK -> build-rust.sh -> assets -> gradle -> zipalign -> apksigner v2.
# NE PAS lancer avant installation du NDK / SDK / Gradle / JDK.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
cd "$HERE"

: "${ANDROID_NDK_HOME:?ANDROID_NDK_HOME non defini}"
: "${ANDROID_HOME:=${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
ASSETS="$HERE/app/src/main/assets"
mkdir -p "$ASSETS"

echo "==> 1/6 lib Rust"
./build-rust.sh

echo "==> 2/6 modeles et licences dans assets/"
# Les modeles sont deja dans assets/. MODELS, s'il est defini, les remplace.
if [ -n "${MODELS:-}" ]; then
    cp "$MODELS/fr-de.tzf" "$ASSETS/fr-de.tzf"
    cp "$MODELS/en-km.tzf" "$ASSETS/en-km.tzf"
    cp "$MODELS/silero_vad.onnx" "$ASSETS/silero_vad.onnx"
fi
for f in fr-de.tzf en-km.tzf silero_vad.onnx; do
    [ -f "$ASSETS/$f" ] || { echo "asset manquant : $ASSETS/$f" >&2; exit 1; }
done
mkdir -p "$ASSETS/licenses"
cp "$HERE/LICENSE" "$ASSETS/licenses/LICENSE"
cp "$HERE/NOTICE" "$ASSETS/licenses/NOTICE"
cp "$HERE/LICENSES/INDEX.txt" "$ASSETS/licenses/INDEX.txt"
cp "$HERE/LICENSES/silero-vad-MIT.txt" "$ASSETS/licenses/silero-vad-MIT.txt"

echo "==> 3/6 gradle assembleRelease"
if [ -x "$HERE/gradlew" ]; then "$HERE/gradlew" assembleRelease; else gradle assembleRelease; fi
UNSIGNED="$HERE/app/build/outputs/apk/release/app-release-unsigned.apk"
[ -f "$UNSIGNED" ] || UNSIGNED="$HERE/app/build/outputs/apk/release/app-release.apk"

echo "==> 4/6 keystore de debug si absent"
KS="$HERE/debug.keystore"
if [ ! -f "$KS" ]; then
    keytool -genkeypair -v -keystore "$KS" -alias dicteefr \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass android -keypass android \
        -dname "CN=Dictee FR Debug, OU=Hermes, O=Hermes, L=Paris, C=FR"
fi

# zipalign / apksigner : chercher la version de build-tools la plus recente
BT="$(ls -d "$ANDROID_HOME"/build-tools/* 2>/dev/null | sort -V | tail -n1)"
[ -n "$BT" ] || { echo "build-tools absent sous $ANDROID_HOME" >&2; exit 1; }
ALIGNED="$HERE/app/build/outputs/apk/release/app-release-aligned.apk"
FINAL="$HERE/app/build/outputs/apk/release/dictee-fr-release.apk"

echo "==> 5/6 zipalign"
"$BT/zipalign" -f -p 4 "$UNSIGNED" "$ALIGNED"

echo "==> 6/6 apksigner v2"
"$BT/apksigner" sign --v2-signing-enabled true --v1-signing-enabled false \
    --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out "$FINAL" "$ALIGNED"
"$BT/apksigner" verify --verbose "$FINAL"

echo
echo "APK finale : $FINAL ($(stat -c%s "$FINAL") o)"
