#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
LOCAL_DIR="$SDK_DIR/local"
ANDROID_JAR="${ANDROID_JAR:-$SDK_DIR/platforms/android-23/android.jar}"

export LD_LIBRARY_PATH="$LOCAL_DIR/usr/lib:$LOCAL_DIR/usr/lib/7zip:$LOCAL_DIR/usr/lib/x86_64-linux-gnu:$LOCAL_DIR/usr/lib/x86_64-linux-gnu/android:${LD_LIBRARY_PATH:-}"

AAPT="${AAPT:-$(command -v aapt || echo "$LOCAL_DIR/usr/lib/android-sdk/build-tools/debian/aapt")}"
ZIPALIGN="${ZIPALIGN:-$(command -v zipalign || echo "$LOCAL_DIR/usr/lib/android-sdk/build-tools/debian/zipalign")}"
APKSIGNER_JAR="${APKSIGNER_JAR:-$LOCAL_DIR/usr/share/java/apksigner.jar}"
APKSIG_JAR="${APKSIG_JAR:-$LOCAL_DIR/usr/share/java/apksig.jar}"
DX_JAR="${DX_JAR:-$LOCAL_DIR/dx.jar}"

BUILD_DIR="$PROJECT_DIR/build"
GEN_DIR="$BUILD_DIR/gen"
OBJ_DIR="$BUILD_DIR/obj"
APK_DIR="$BUILD_DIR/apk"
KEYSTORE="${KEYSTORE:-$PROJECT_DIR/auraos.keystore}"
KEY_PASS="${KEY_PASS:-auraos123}"

rm -rf "$BUILD_DIR"
mkdir -p "$GEN_DIR" "$OBJ_DIR" "$APK_DIR"

echo "[1/5] Generating R.java and packaging resources..."
"$AAPT" package -f -m \
  -J "$GEN_DIR" \
  -M "$PROJECT_DIR/AndroidManifest.xml" \
  -S "$PROJECT_DIR/res" \
  -I "$ANDROID_JAR"

echo "[2/5] Compiling Java sources (Java 8 -> API 23)..."
find "$PROJECT_DIR/src" "$GEN_DIR" -name "*.java" > "$BUILD_DIR/sources.txt"
javac --release 8 -cp "$ANDROID_JAR" -d "$OBJ_DIR" @"$BUILD_DIR/sources.txt"

echo "[3/5] Converting bytecode to classes.dex..."
java -cp "$DX_JAR" com.android.dx.command.Main --dex --output="$APK_DIR/classes.dex" "$OBJ_DIR"

echo "[4/5] Building APK and zipaligning..."
"$AAPT" package -f \
  -M "$PROJECT_DIR/AndroidManifest.xml" \
  -S "$PROJECT_DIR/res" \
  -I "$ANDROID_JAR" \
  -F "$APK_DIR/unsigned.apk"

(cd "$APK_DIR" && "$AAPT" add unsigned.apk classes.dex >/dev/null)
"$ZIPALIGN" -f 4 "$APK_DIR/unsigned.apk" "$APK_DIR/aligned.apk"

echo "[5/5] Signing APK..."
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass "$KEY_PASS" \
    -keypass "$KEY_PASS" \
    -alias auraos \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=AuraOS, O=CustomShell, C=US" >/dev/null 2>&1
fi

if command -v apksigner >/dev/null 2>&1; then
  apksigner sign \
    --ks "$KEYSTORE" \
    --ks-key-alias auraos \
    --ks-pass "pass:$KEY_PASS" \
    --key-pass "pass:$KEY_PASS" \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --out "$PROJECT_DIR/AuraOS.apk" \
    "$APK_DIR/aligned.apk"
else
  java -cp "$APKSIGNER_JAR:$APKSIG_JAR" com.android.apksigner.ApkSignerTool sign \
    --ks "$KEYSTORE" \
    --ks-key-alias auraos \
    --ks-pass "pass:$KEY_PASS" \
    --key-pass "pass:$KEY_PASS" \
    --v1-signing-enabled true \
    --v2-signing-enabled true \
    --out "$PROJECT_DIR/AuraOS.apk" \
    "$APK_DIR/aligned.apk"
fi

ls -lh "$PROJECT_DIR/AuraOS.apk"
echo "BUILD SUCCESS: $PROJECT_DIR/AuraOS.apk"
