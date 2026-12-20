#!/usr/bin/env bash
# Builds the NovaTV APK without Gradle: aapt2 + javac + d8 + zipalign + apksigner.
# Requirements: JDK 17 and Android SDK (platform 34, build-tools 34.0.0).
# Third-party jars in app/libs: ExoPlayer 2.15.1 (Apache-2.0) and Guava (Apache-2.0).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_SDK_ROOT:-/tmp/tools/sdk}"
BT="$SDK/build-tools/34.0.0"
AJAR="$SDK/platforms/android-34/android.jar"
if [ -d /tmp/tools/jdk ]; then
    export JAVA_HOME=/tmp/tools/jdk
    export PATH="$JAVA_HOME/bin:$PATH"
fi

VERSION="$(grep -oP 'VERSION_NAME = "\K[^"]+' "$ROOT/app/src/app/novatv/iptv/Config.java")"
VERSION_CODE="$(grep -oP 'android:versionCode="\K[0-9]+' "$ROOT/app/AndroidManifest.xml")"
MIN_SDK=21
OUT="$ROOT/build"
DIST="$ROOT/dist"
APK_NAME="NovaTV-${VERSION}.apk"
LIBS="$(ls "$ROOT"/app/libs/*.jar | tr '\n' ':')"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$DIST"

echo "==> 1/7 aapt2 compile"
"$BT/aapt2" compile --dir "$ROOT/app/res" -o "$OUT/res.zip"

echo "==> 2/7 aapt2 link"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$AJAR" \
    --manifest "$ROOT/app/AndroidManifest.xml" \
    -R "$OUT/res.zip" \
    --java "$OUT/gen" \
    --auto-add-overlay \
    --min-sdk-version "$MIN_SDK" --target-sdk-version 34 \
    --version-code "$VERSION_CODE" --version-name "$VERSION"

echo "==> 3/7 javac"
find "$ROOT/app/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 8 -target 8 -Xlint:-options -classpath "$AJAR:$LIBS" -encoding UTF-8 \
    -d "$OUT/classes" @"$OUT/sources.txt"

echo "==> 4/7 d8"
CLASSES=$(find "$OUT/classes" -name '*.class')
"$BT/d8" --release --lib "$AJAR" --min-api "$MIN_SDK" --output "$OUT/dex" $CLASSES "$ROOT"/app/libs/*.jar
ls -la "$OUT/dex"
(cd "$OUT/dex" && zip -q -j "$OUT/unsigned.apk" classes*.dex)

echo "==> 5/7 zipalign"
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "==> 6/7 sign"
KS_DIR="$ROOT/keystore"
KS="$KS_DIR/novatv.jks"
PROP="$KS_DIR/keystore.properties"
if [ ! -f "$KS" ]; then
    echo "    creating new signing key in keystore/novatv.jks (keep this file safe!)"
    mkdir -p "$KS_DIR"
    PASS="$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)"
    keytool -genkeypair -keystore "$KS" -alias novatv -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass "$PASS" -keypass "$PASS" \
        -dname "CN=NovaTV, OU=Family, O=NovaTV, L=Berlin, C=DE" >/dev/null 2>&1
    printf 'storePassword=%s\nkeyAlias=novatv\nkeyPassword=%s\n' "$PASS" "$PASS" > "$PROP"
    chmod 600 "$PROP" "$KS"
fi
PASS="$(sed -n 's/^storePassword=//p' "$PROP")"
ALIAS="$(sed -n 's/^keyAlias=//p' "$PROP")"
KPASS="$(sed -n 's/^keyPassword=//p' "$PROP")"
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$ALIAS" --ks-pass "pass:$PASS" --key-pass "pass:$KPASS" \
    --min-sdk-version "$MIN_SDK" --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --out "$DIST/$APK_NAME" "$OUT/aligned.apk"

echo "==> 7/7 verify and publish"
"$BT/apksigner" verify --verbose --print-certs "$DIST/$APK_NAME" | head -12
"$BT/aapt2" dump badging "$DIST/$APK_NAME" | grep -E "^(package|application-label|launchable-activity|sdkVersion|targetSdkVersion|uses-permission)" || true
cp "$DIST/$APK_NAME" "$ROOT/server/download/novatv.apk"
SIZE="$(stat -c%s "$DIST/$APK_NAME")"
SHA="$(sha256sum "$DIST/$APK_NAME" | cut -d' ' -f1)"
printf '{\n  "code": %s,\n  "name": "%s",\n  "apk": "novatv.apk",\n  "size": %s,\n  "sha256": "%s"\n}\n' \
    "$VERSION_CODE" "$VERSION" "$SIZE" "$SHA" > "$ROOT/server/download/version.json"
ls -lh "$DIST/$APK_NAME"
echo "DONE: $DIST/$APK_NAME ($SIZE bytes, sha256 $SHA)"
