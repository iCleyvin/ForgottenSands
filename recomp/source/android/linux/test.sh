#!/bin/bash
# Checks what the app does with a disc image, a ZIP or loose files, on this computer: no phone and no game files needed. Needs a JDK.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
BIN=${JAVA_HOME:+$JAVA_HOME/bin/}
mkdir "$WORK/tmp"
S=app/src/com/fsrecomp/forgottensands
"${BIN}javac" -encoding UTF-8 -Xlint:all,-serial -d "$WORK" "$S/GameFiles.java" "$S/IsoUnpacker.java" "$S/DiscException.java" "$S/DiscImage.java" "$S/ZipArchive.java" "$S/LooseFiles.java" "$S/GameCopy.java" test/DiscTest.java
"${BIN}java" -Djava.io.tmpdir="$WORK/tmp" -cp "$WORK" com.fsrecomp.forgottensands.DiscTest
