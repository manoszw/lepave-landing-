#!/usr/bin/env bash
# Compile le menu « Salon » en APK signé : ../salon.apk
# Besoin : Java 17+ et le SDK Android (platforms;android-34, build-tools;35.0.0).
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:?définis ANDROID_HOME (dossier du SDK Android)}"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-34/android.jar"
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex"

"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml --java "$OUT/gen" \
  -o "$OUT/unsigned.apk" "$OUT/res.zip"
javac -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options \
  -bootclasspath "$JAR" -classpath "$BT/core-lambda-stubs.jar" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')
"$BT/d8" --release --min-api 26 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')
(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
"$BT/apksigner" sign --ks salon.keystore --ks-pass pass:salonsalon --out ../salon.apk "$OUT/aligned.apk"
echo "OK : $(cd .. && pwd)/salon.apk"
