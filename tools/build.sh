#!/usr/bin/env bash
#
#build.sh — baut die APK ohne Gradle/Android Studio.
#
#Vorher einmalig:  ./tools/setup-toolchain.sh
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TC="$ROOT/tools/toolchain"
JAVA="$TC/jdk/jdk4py/java-runtime/bin/java"
AAPT2="$TC/aapt2"
APP="$ROOT/app"
SRC="$APP/src/main"
BUILD="$APP/build/offline"

MIN_SDK=26
TARGET_SDK=34
VERSION_CODE=1
VERSION_NAME=1.0

step() { printf '\n\033[1;36m==>\033[0m %s\n' "$*"; }

for f in "$AAPT2" "$TC/android.jar" "$TC/d8.jar" "$TC/apksigner.jar" "$TC/ecj.jar" "$TC/debug.keystore" "$JAVA"; do
  if [ ! -e "$f" ]; then
    echo "FEHLER: '$f' fehlt. Bitte zuerst ./tools/setup-toolchain.sh ausfuehren." >&2
    exit 1
  fi
done

rm -rf "$BUILD"
mkdir -p "$BUILD/res" "$BUILD/classes" "$BUILD/dex" "$BUILD/apk" "$BUILD/gen"

step "1/8  aapt2 compile (Ressourcen)"
"$AAPT2" compile --dir "$SRC/res" -o "$BUILD/res/compiled.zip"

step "2/8  aapt2 link (Manifest + Ressourcen -> resources.apk, R.java)"
"$AAPT2" link \
  -o "$BUILD/apk/resources.apk" \
  -I "$TC/android.jar" \
  --manifest "$SRC/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --min-sdk-version "$MIN_SDK" \
  --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --auto-add-overlay \
  "$BUILD/res/compiled.zip"

step "3/8  Java kompilieren (ECJ, Bytecode 1.8)"
find "$SRC/java" "$BUILD/gen" -name '*.java' | sort > "$BUILD/sources.txt"
"$JAVA" -jar "$TC/ecj.jar" \
  -source 1.8 -target 1.8 \
  -encoding UTF-8 -proc:none \
  -bootclasspath "$TC/android.jar" \
  -classpath "$TC/android.jar" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt"

step "4/8  DEX erzeugen (d8)"
find "$BUILD/classes" -name '*.class' | sort > "$BUILD/classes.txt"
"$JAVA" -cp "$TC/d8.jar" com.android.tools.r8.D8 \
  --release --min-api "$MIN_SDK" \
  --lib "$TC/android.jar" \
  --output "$BUILD/dex" \
  @"$BUILD/classes.txt"

step "5/8  APK zusammenstellen"
cp "$BUILD/apk/resources.apk" "$BUILD/apk/unsigned.apk"
( cd "$BUILD/dex" && zip -q -0 -X "$BUILD/apk/unsigned.apk" ./*.dex )
if [ -d "$SRC/assets" ] && [ -n "$(ls -A "$SRC/assets" 2>/dev/null)" ]; then
  ( cd "$SRC" && zip -q -r -X "$BUILD/apk/unsigned.apk" assets )
fi

step "6/8  zipalign"
python3 "$ROOT/tools/zipalign.py" 4 "$BUILD/apk/unsigned.apk" "$BUILD/apk/aligned.apk"

step "7/8  signieren (debug-keystore)"
"$JAVA" -jar "$TC/apksigner.jar" sign \
  --ks "$TC/debug.keystore" \
  --ks-key-alias androiddebugkey \
  --ks-pass pass:android \
  --key-pass pass:android \
  --v1-signing-enabled false \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$BUILD/apk/xbulkloader-debug.apk" \
  "$BUILD/apk/aligned.apk"

step "8/8  pruefen"
"$JAVA" -jar "$TC/apksigner.jar" verify --print-certs "$BUILD/apk/xbulkloader-debug.apk" | sed 's/^/  /'
python3 "$ROOT/tools/zipalign.py" --check 4 "$BUILD/apk/xbulkloader-debug.apk" | sed 's/^/  /'
"$AAPT2" dump badging "$BUILD/apk/xbulkloader-debug.apk" | grep -E '^(package|sdkVersion|targetSdkVersion|application-label|launchable-activity|uses-permission)' | sed 's/^/  /'

echo
echo "Fertig: $BUILD/apk/xbulkloader-debug.apk"
ls -la "$BUILD/apk/xbulkloader-debug.apk"
