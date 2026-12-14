#!/usr/bin/env bash
# Builds waveos.apk with the tools in $WAVEOS_TOOLS (default ~/WaveOSTools). No Gradle.
set -e
cd "$(dirname "$0")"
T="$(cygpath -m "${WAVEOS_TOOLS:-$HOME/WaveOSTools}")"
B="$T/sdk/build-tools/34.0.0"
JAR="$T/sdk/platforms/android-17/android.jar"
export JAVA_HOME="$T/jdk"
rm -rf out && mkdir -p out/classes
"$B/aapt.exe" package -f -M AndroidManifest.xml -I "$JAR" -F out/unsigned.apk
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$JAR" -d out/classes $(find src -name '*.java')
"$B/d8.bat" --min-api 17 --lib "$JAR" --output out $(find out/classes -name '*.class')
(cd out && "$B/aapt.exe" add unsigned.apk classes.dex >/dev/null)
# Chess engine data goes at the root of the APK, where the engine looks for it.
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp out/classes -d out/tools tools/MakeBook.java
mkdir -p out/res && cp resources/kpk.bitbase resources/krkp.winmasks out/res/
"$JAVA_HOME/bin/java" -cp "out/classes;out/tools" MakeBook resources/book.txt out/res/book.bin
(cd out/res && "$B/aapt.exe" add ../unsigned.apk book.bin kpk.bitbase krkp.winmasks >/dev/null)
"$B/zipalign.exe" -f 4 out/unsigned.apk out/aligned.apk
"$B/apksigner.bat" sign --ks "$T/debug.keystore" --ks-pass pass:android --out waveos.apk out/aligned.apk
rm -rf out waveos.apk.idsig
