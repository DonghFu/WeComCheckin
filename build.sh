#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:=$ANDROID_HOME/platforms/android-35/android.jar}"
: "${TOOLS:=$ANDROID_HOME/build-tools/35.0.0}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT"/{class,dex} build
bash test.sh
"$TOOLS/aapt2" compile --dir res -o "$OUT/res.zip"
"$TOOLS/aapt2" link -I "$ANDROID_JAR" -o "$OUT/base.apk" --manifest AndroidManifest.xml "$OUT/res.zip"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$TOOLS/core-lambda-stubs.jar" -d "$OUT/class" src/*.java
jar cf "$OUT/classes.jar" -C "$OUT/class" .
"$TOOLS/d8" --release --min-api 24 --lib "$ANDROID_JAR" --output "$OUT/dex" "$OUT/classes.jar"
(cd "$OUT/dex"; zip -q -0 ../base.apk classes.dex)
"$TOOLS/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"
: "${SIGNING_KEY:?Set SIGNING_KEY to the keystore path}"
: "${SIGNING_PASS:?Set SIGNING_PASS in your local environment}"
"$TOOLS/apksigner" sign --ks "$SIGNING_KEY" --ks-pass env:SIGNING_PASS --out build/AutoCheckin-Compat-1.13.0.apk "$OUT/aligned.apk"
"$TOOLS/apksigner" verify --verbose --print-certs build/AutoCheckin-Compat-1.13.0.apk
