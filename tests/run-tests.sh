#!/usr/bin/env bash
#
# run-tests.sh — kompiliert die Android-freie Domaenenlogik und fuehrt die
# Tests auf dem Desktop-JVM aus (kein Android-SDK noetig).
#
# Vorher einmalig: ./tools/setup-toolchain.sh
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TC="$ROOT/tools/toolchain"
JAVA="$TC/jdk/jdk4py/java-runtime/bin/java"
ECJ="$TC/ecj.jar"
OUT="$ROOT/app/build/tests"
SRC="$ROOT/app/src/main/java/de/cloudjah86/xbulkloader"

for f in "$JAVA" "$ECJ"; do
  if [ ! -e "$f" ]; then
    echo "FEHLER: '$f' fehlt. Bitte zuerst ./tools/setup-toolchain.sh ausfuehren." >&2
    exit 1
  fi
done

cd "$ROOT"
rm -rf "$OUT"
mkdir -p "$OUT"

# Nur Android-freie Pakete (MainActivity, UI und Storage bleiben aussen vor)
find "$SRC/model" "$SRC/api" "$SRC/net" "$SRC/download" -name '*.java' > "$OUT/sources.txt"
find tests/lib/jsonjava -name '*.java' >> "$OUT/sources.txt"
find tests/java -name '*.java' >> "$OUT/sources.txt"

echo "==> Kompiliere Domaenenlogik + Tests (ECJ)"
"$JAVA" -jar "$ECJ" -source 1.8 -target 1.8 -nowarn \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo
echo "==> Fuehre Tests aus"
"$JAVA" -cp "$OUT/classes" de.cloudjah86.xbulkloader.TestRunner
