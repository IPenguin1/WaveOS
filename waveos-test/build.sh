#!/usr/bin/env bash
# Builds waveos-test.apk with the tools in ~/WaveOSTools (no Gradle).
set -e
cd "$(dirname "$0")"
T="$(cygpath -m "${WAVEOS_TOOLS:-$HOME/WaveOSTools}")"
B="$T/sdk/build-tools/34.0.0"
JAR="$T/sdk/platforms/android-17/android.jar"
export JAVA_HOME="$T/jdk"
rm -rf out && mkdir -p out/classes
[ -f "$T/debug.keystore" ] || "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$T/debug.keystore" \
  -storepass android -keypass android -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Debug"
"$B/aapt.exe" package -f -M AndroidManifest.xml -I "$JAR" -F out/unsigned.apk
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR" -d out/classes src/com/waveos/test/*.java
"$B/d8.bat" --min-api 17 --lib "$JAR" --output out out/classes/com/waveos/test/*.class
(cd out && "$B/aapt.exe" add unsigned.apk classes.dex >/dev/null)
"$B/zipalign.exe" -f 4 out/unsigned.apk out/aligned.apk
"$B/apksigner.bat" sign --ks "$T/debug.keystore" --ks-pass pass:android --out waveos-test.apk out/aligned.apk
"$B/apksigner.bat" verify --verbose --min-sdk-version 17 waveos-test.apk
"$B/aapt.exe" dump badging waveos-test.apk
rm -rf out waveos-test.apk.idsig
