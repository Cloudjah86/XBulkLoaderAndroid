#!/usr/bin/env bash
#
#setup-toolchain.sh — besorgt die komplette Android-Build-Toolchain für
#XBulkLoader *ohne* Android Studio / Gradle / SDK Manager.
#
#Alles wird lokal in tools/toolchain/ abgelegt (ist in .gitignore).
#Quellen (alle ohne Login):
#  - npm:        @drxiaozhi/minapk   (android.jar, d8/r8, apksigner, ecj, Keystore)
#  - npm:        aaptjs3             (Linux-aapt2)
#  - pypi:       jdk4py              (Java-21-Laufzeit, wird zum Ausführen der Jars gebraucht)
#
#Voraussetzungen auf dem Rechner: bash, curl, tar, python3 (Standard auf Linux/macOS).
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TC="$ROOT/tools/toolchain"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

say() { printf '\033[1;36m==>\033[0m %s\n' "$*"; }

mkdir -p "$TC"
cd "$TMP"

# ---------------------------------------------------------------------------
# 1) minapk: android.jar + d8/r8 + apksigner + ecj + Debug-Keystore
# ---------------------------------------------------------------------------
say "Lade minapk (android.jar, d8, apksigner, ecj) ..."
curl -fsSL --retry 3 -o minapk.tgz \
  "https://registry.npmjs.org/@drxiaozhi/minapk/-/minapk-0.5.1.tgz"
mkdir -p minapk && tar xzf minapk.tgz -C minapk
cp minapk/package/tools/android.jar       "$TC/android.jar"
cp minapk/package/tools/d8.jar            "$TC/d8.jar"
cp minapk/package/tools/apksigner.jar     "$TC/apksigner.jar"
cp minapk/package/tools/ecj-3.45.0.jar    "$TC/ecj.jar"
cp minapk/package/tools/debug.keystore    "$TC/debug.keystore"

# ---------------------------------------------------------------------------
# 2) aaptjs3: nativer aapt2-Binary (Linux)
# ---------------------------------------------------------------------------
say "Lade aapt2 (Linux x64) ..."
curl -fsSL --retry 3 -o aaptjs3.tgz \
  "https://registry.npmjs.org/aaptjs3/-/aaptjs3-2.0.2.tgz"
mkdir -p aaptjs3 && tar xzf aaptjs3.tgz -C aaptjs3
install -m 0755 aaptjs3/package/bin/x64/linux/aapt2 "$TC/aapt2"

# ---------------------------------------------------------------------------
# 3) jdk4py: Java-Laufzeit (zum Starten von ecj/d8/apksigner)
# ---------------------------------------------------------------------------
say "Lade Java-Laufzeit (jdk4py) ..."
python3 - "$TC" <<'PY'
import json, os, re, sys, urllib.request

tc = sys.argv[1]
ver = "21.0.13.1"
with urllib.request.urlopen("https://pypi.org/pypi/jdk4py/json", timeout=60) as r:
    data = json.load(r)

import platform
mach = platform.machine().lower()          # x86_64 / amd64 / arm64 / aarch64
system = platform.system().lower()        # linux / darwin / windows
cands = []
for f in data["releases"][ver]:
    fn = f["filename"]
    if system == "linux" and "manylinux" in fn and ("x86_64" in fn or "amd64" in fn):
        cands = [f]; break
    if system == "linux" and "manylinux" in fn and ("aarch64" in fn or "arm64" in fn) and mach in ("aarch64", "arm64"):
        cands = [f]; break
    if system == "darwin" and "macosx" in fn and ((mach in ("arm64", "aarch64") and "arm64" in fn) or (mach in ("x86_64", "amd64") and "x86_64" in fn)):
        cands = [f]; break
    if system == "windows" and "win_amd64" in fn:
        cands = [f]; break
if not cands:
    sys.exit(f"Kein passendes jdk4py-Wheel fuer {system}/{mach} gefunden.")
whl = cands[0]
print("  Wheel:", whl["filename"])
with urllib.request.urlopen(whl["url"], timeout=300) as r, open("jdk4py.whl", "wb") as out:
    while True:
        chunk = r.read(1 << 20)
        if not chunk:
            break
        out.write(chunk)

import zipfile
with zipfile.ZipFile("jdk4py.whl") as z:
    z.extractall(os.path.join(tc, "jdk"))

# Das Wheel ist ein ZIP und bewahrt keine Unix-Rechte -> binaere nachziehen
bindir = os.path.join(tc, "jdk", "jdk4py", "java-runtime", "bin")
for name in os.listdir(bindir):
    p = os.path.join(bindir, name)
    if os.path.isfile(p):
        os.chmod(p, 0o755)
PY

# jdk4py legt die Laufzeit unter jdk/jdk4py/java-runtime ab
if [ -x "$TC/jdk/jdk4py/java-runtime/bin/java" ]; then
  JAVA_BIN="$TC/jdk/jdk4py/java-runtime/bin/java"
elif [ -f "$TC/jdk/jdk4py/java-runtime/bin/java.exe" ]; then
  JAVA_BIN="$TC/jdk/jdk4py/java-runtime/bin/java.exe"
else
  echo "FEHLER: java wurde im jdk4py-Paket nicht gefunden." >&2
  exit 1
fi

# ---------------------------------------------------------------------------
# 4) Plausibilitätsprüfung
# ---------------------------------------------------------------------------
say "Prüfe Toolchain ..."
"$TC/aapt2" version
"$JAVA_BIN" -version 2>&1 | head -1
"$JAVA_BIN" -jar "$TC/apksigner.jar" --version >/dev/null && echo "  apksigner ok"

cat <<EOF

Toolchain bereit in: $TC
  aapt2        : $TC/aapt2
  java         : $JAVA_BIN
  android.jar  : $TC/android.jar
  d8/r8        : $TC/d8.jar
  apksigner    : $TC/apksigner.jar
  ecj          : $TC/ecj.jar
  debug.keystore: $TC/debug.keystore

Naechster Schritt:  ./tools/build.sh
EOF
