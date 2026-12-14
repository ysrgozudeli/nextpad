#!/usr/bin/env bash
#
# Builds a NextPad installer for the current platform with jpackage (JDK 21+).
#
#   packaging/package.sh <version> <type> <platform-label>
#
#   version         e.g. 0.2.0 (what the app reports; also used in the file name)
#   type            msi | dmg | deb | rpm | app-image | portable (zipped app-image)
#   platform-label  e.g. windows-x64, macos-arm64, macos-x64, linux-amd64, linux-x86_64
#
# Run after `mvn install` with the same version. Output: packaging/out/NextPad-<version>-<label>.<ext>
# The installers bundle their own Java runtime, so users do not need Java.
set -euo pipefail

VERSION="${1:?version}"
TYPE="${2:?type}"
LABEL="${3:?platform label}"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

# The installers bundle the JDK that builds them, so refuse JDKs without the Java4Shell fix
# (CVE-2026-114938, OpenJDK Base64 decoder; NextPad decodes Base64 in the JWT tool and drawings).
MIN_JDK="21.0.13.1"
JDK_VERSION=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.version = //p' | head -1 | tr -d '\r')
if [ "$(printf '%s\n' "$MIN_JDK" "$JDK_VERSION" | sort -V | head -1)" != "$MIN_JDK" ]; then
  echo "ERROR: JDK $JDK_VERSION is older than $MIN_JDK (Java4Shell, CVE-2026-114938). Update the JDK first." >&2
  exit 1
fi
echo "Bundling JDK $JDK_VERSION"

DIST="nextpad-launcher/target/dist"
OUT="packaging/out"
rm -rf "$DIST" "$OUT/tmp"
mkdir -p "$DIST" "$OUT"

# Application jar + all runtime libraries (JavaFX jars for this OS included), flat in one folder.
cp "nextpad-launcher/target/nextpad-launcher-${VERSION}.jar" "$DIST/"
mvn -B -q dependency:copy-dependencies -pl nextpad-launcher \
    -DincludeScope=runtime -DoutputDirectory=target/dist

# jpackage needs a purely numeric x.y.z; macOS also rejects a leading 0 (CFBundleVersion),
# so 0.x versions get a "1." prefix there. The app itself always shows the real version.
NUMERIC="${VERSION%%-*}"
APP_VERSION="$NUMERIC"
if [[ "$TYPE" == "dmg" && "$NUMERIC" == 0.* ]]; then
  APP_VERSION="1.${NUMERIC#0.}"
fi

# Java modules the app needs (JavaFX itself is on the class path).
MODULES="java.base,java.desktop,java.logging,java.management,java.naming,java.net.http,java.prefs,\
java.scripting,java.sql,java.xml,jdk.jsobject,jdk.unsupported,jdk.unsupported.desktop,jdk.xml.dom,\
jdk.crypto.ec,jdk.localedata,jdk.charsets,jdk.zipfs,jdk.accessibility"

COMMON=(
  --name NextPad
  --app-version "$APP_VERSION"
  --vendor "Maislog"
  --description "A lightweight text editor for developers"
  --copyright "Copyright 2024-2026 Yasar Gozudeli - a maislog.dev tool"
  --input "$DIST"
  --main-jar "nextpad-launcher-${VERSION}.jar"
  --main-class com.maislog.nextpad.Launcher
  --add-modules "$MODULES"
  --java-options "-Dfile.encoding=UTF-8"
  --dest "$OUT/tmp"
)

case "$TYPE" in
  msi)
    PLATFORM=(
      --icon packaging/icons/nextpad.ico
      --license-file LICENSE
      --win-menu --win-menu-group NextPad
      --win-shortcut --win-shortcut-prompt
      --win-dir-chooser
      --win-per-user-install
      # Fixed upgrade code: a newer NextPad installer replaces the old one in place.
      --win-upgrade-uuid 6f2b8a3e-7c1d-4e5f-9a0b-3c2d1e4f5a6b
    )
    ;;
  dmg)
    PLATFORM=(
      --icon packaging/icons/nextpad.icns
      --license-file LICENSE
      --mac-package-name NextPad
    )
    ;;
  deb|rpm)
    PLATFORM=(
      --icon packaging/icons/nextpad.png
      --license-file LICENSE
      --linux-package-name nextpad
      --linux-shortcut
      --linux-menu-group Development
      --linux-app-category devel
      --linux-deb-maintainer "Maislog <93402281+ysrgozudeli@users.noreply.github.com>"
      # .desktop file with StartupWMClass, so the window groups under the NextPad icon
      --resource-dir packaging/linux-resources
    )
    ;;
  app-image|portable)
    if [[ "$LABEL" == windows* ]]; then ICON=packaging/icons/nextpad.ico
    elif [[ "$LABEL" == macos* ]]; then ICON=packaging/icons/nextpad.icns
    else ICON=packaging/icons/nextpad.png; fi
    PLATFORM=(--icon "$ICON")
    ;;
  *)
    echo "Unknown type: $TYPE" >&2
    exit 1
    ;;
esac

JPACKAGE_TYPE="$TYPE"
if [[ "$TYPE" == "portable" ]]; then JPACKAGE_TYPE="app-image"; fi
jpackage --type "$JPACKAGE_TYPE" "${COMMON[@]}" "${PLATFORM[@]}"

# Give the result a predictable name for the GitHub release (the update checker relies on it).
if [[ "$TYPE" == "app-image" ]]; then
  rm -rf "$OUT/NextPad-${VERSION}-${LABEL}"
  mv "$OUT/tmp/NextPad"* "$OUT/NextPad-${VERSION}-${LABEL}"
elif [[ "$TYPE" == "portable" ]]; then
  # A zip that runs without installing (e.g. on locked-down VDIs): unzip and start NextPad(.exe).
  ZIP="NextPad-${VERSION}-${LABEL}-portable.zip"
  rm -f "$OUT/$ZIP"
  # The marker makes NextPad keep its settings in a "settings" folder next to the program (see AppPaths).
  for APP_DIR in "$OUT"/tmp/NextPad*/; do
    printf '%s\r\n' "NextPad keeps its settings, open tabs and unsaved work in the \"settings\" folder next to" \
      "NextPad.exe while this file is here, so everything travels with this folder." \
      "Delete this file to keep them in your user profile (%APPDATA%\\NextPad) instead." > "$APP_DIR/portable.txt"
  done
  (cd "$OUT/tmp" && if command -v zip >/dev/null; then zip -qr "../$ZIP" NextPad*;      else powershell -NoProfile -Command "Compress-Archive -Path 'NextPad*' -DestinationPath '../$ZIP'"; fi)
else
  mv "$OUT"/tmp/*."$TYPE" "$OUT/NextPad-${VERSION}-${LABEL}.${TYPE}"
fi
rm -rf "$OUT/tmp"
ls -la "$OUT"
