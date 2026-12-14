#!/usr/bin/env bash
# Runs the chess self-check on the computer (no player needed).
set -e
cd "$(dirname "$0")/.."
T="$(cygpath -m "${WAVEOS_TOOLS:-$HOME/WaveOSTools}")"
J="$T/jdk/bin"
O=out-test
rm -rf $O && mkdir -p $O/classes $O/res
"$J/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -nowarn -d $O/classes src/chess/*.java src/com/waveos/home/ChessGame.java tools/MakeBook.java test/com/waveos/home/ChessGameCheck.java
cp resources/kpk.bitbase resources/krkp.winmasks $O/res/
"$J/java" -cp "$O/classes" MakeBook resources/book.txt $O/res/book.bin
"$J/java" -ea -cp "$O/classes;$O/res" com.waveos.home.ChessGameCheck
rm -rf $O
