#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Android SDK is required}}"
NDK="$SDK/ndk/27.2.12479018"
TOOLS="$SDK/build-tools/36.0.0"
JAR="$SDK/platforms/android-36/android.jar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
export CARGO_TARGET_DIR="$PWD/target"
OUT="$PWD/target/android-apk"
mkdir -p "$OUT"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/classes" "$WORK/dex" "$WORK/lib/arm64-v8a"
cargo build --release -p ayu-android --target aarch64-linux-android
cp target/aarch64-linux-android/release/libayu_android.so "$WORK/lib/arm64-v8a/"
# Keep the JDK's real Java 8 compiler API; android.jar contains runtime stubs.
# D8 separately resolves Android APIs and emits DEX for minSdk 24.
echo "Compiling Java Android adapter"
javac -encoding UTF-8 --release 8 -classpath "$JAR" -d "$WORK/classes" android/src/org/ayugram/rust/preview/MainActivity.java
jar cf "$WORK/classes.jar" -C "$WORK/classes" .
test -f "$WORK/classes/org/ayugram/rust/preview/MainActivity.class"
echo "Compiling DEX"
"$TOOLS/d8" --release --min-api 24 --lib "$JAR" --output "$WORK/dex" "$WORK/classes.jar"
test -s "$WORK/dex/classes.dex"
echo "Packaging Android manifest"
"$TOOLS/aapt2" link -I "$JAR" --manifest android/AndroidManifest.xml -o "$WORK/unsigned.apk"
cp "$WORK/dex/classes.dex" "$WORK/classes.dex"
# Optional original fonts for local builds; never committed or uploaded by CI.
if [[ -d original-assets/assets/fonts && "${AYU_LOCAL_FONTS:-0}" == 1 ]]; then
    mkdir -p "$WORK/assets/fonts"
    for font in rregular.ttf rmedium.ttf; do
        cp "original-assets/assets/fonts/$font" "$WORK/assets/fonts/"
    done
    (cd "$WORK" && zip -q -0 unsigned.apk assets/fonts/*.ttf)
fi
(cd "$WORK" && zip -q -0 unsigned.apk classes.dex lib/arm64-v8a/libayu_android.so)
"$TOOLS/zipalign" -P 16 -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
# Preview-only key. Supply a persistent key locally to enable upgrades.
if [[ -z "${AYU_KEYSTORE:-}" ]]; then
    AYU_KEYSTORE="$WORK/preview.jks"
    export AYU_STORE_PASSWORD=android
    export AYU_KEY_PASSWORD=android
    AYU_KEY_ALIAS=preview
    keytool -genkeypair -keystore "$AYU_KEYSTORE" -storepass:env AYU_STORE_PASSWORD -keypass:env AYU_KEY_PASSWORD -alias "$AYU_KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 3650 -dname "CN=AyuGram Rust Preview" -storetype JKS
fi
"$TOOLS/apksigner" sign --ks "$AYU_KEYSTORE" --ks-key-alias "${AYU_KEY_ALIAS:?}" --ks-pass env:AYU_STORE_PASSWORD --key-pass env:AYU_KEY_PASSWORD --out "$OUT/AyuGram-Rust-stage3-arm64.apk" "$WORK/aligned.apk"
"$TOOLS/apksigner" verify --verbose "$OUT/AyuGram-Rust-stage3-arm64.apk"
"$TOOLS/zipalign" -c -P 16 -v 4 "$OUT/AyuGram-Rust-stage3-arm64.apk"
"$TOOLS/aapt2" dump badging "$OUT/AyuGram-Rust-stage3-arm64.apk"
python3 tools/check-apk.py "$OUT/AyuGram-Rust-stage3-arm64.apk"
(cd "$OUT" && sha256sum AyuGram-Rust-stage3-arm64.apk > SHA256SUMS)
