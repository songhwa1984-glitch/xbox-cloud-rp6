#!/bin/bash
# Rebuild Xbox Cloud RP6 APK without Gradle.
# Prereqs: OpenJDK 17, Android SDK at $ANDROID_HOME (default ~/workspace/android-sdk)
# with platforms;android-34 and build-tools;34.0.0 installed.
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/workspace/android-sdk}"
BT="$ANDROID_HOME/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar"
OUT_DIR="$HOME/workspace/your_files/xbox-cloud-rp6"
mkdir -p build/compiled build/classes build/dex "$OUT_DIR" libs
# AndroidX WebKit (document-start script injection); fetched, not vendored
if [ ! -f libs/androidx-webkit-1.12.1.jar ]; then
  curl -sL -o /tmp/androidx-webkit.aar \
    "https://dl.google.com/dl/android/maven2/androidx/webkit/webkit/1.12.1/webkit-1.12.1.aar"
  (cd /tmp && unzip -o -q androidx-webkit.aar classes.jar)
  cp /tmp/classes.jar libs/androidx-webkit-1.12.1.jar
fi

# Resources + manifest link
"$BT/aapt2" compile --dir res -o build/compiled/res.zip
"$BT/aapt2" link -o build/unsigned.apk \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  -A assets \
  -R build/compiled/res.zip \
  --auto-add-overlay

# Java -> class -> dex
find src -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -cp libs/androidx-webkit-1.12.1.jar \
  -d build/classes @build/sources.txt
"$BT/d8" --lib "$ANDROID_JAR" --output build/dex \
  $(find build/classes -name '*.class') libs/androidx-webkit-1.12.1.jar

# Add dex, align, sign
cp build/dex/classes.dex build/classes.dex
cd build && zip -q unsigned.apk classes.dex && cd ..
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk

if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out "$OUT_DIR/xbox-cloud-rp6.apk" build/aligned.apk
"$BT/apksigner" verify --verbose "$OUT_DIR/xbox-cloud-rp6.apk"
"$BT/aapt2" dump badging "$OUT_DIR/xbox-cloud-rp6.apk" | head -20
ls -lh "$OUT_DIR/xbox-cloud-rp6.apk"
