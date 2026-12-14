#!/usr/bin/env bash
#
# Builds a NextPad installer for the current platform with jpackage (JDK 21+).
#
#   packaging/package.sh <version> <type> <platform-label>
#
#   version         e.g. 0.2.0 (what the app reports; also used in the file name)
#   type            msi | dmg | deb | app-image
#   platform-label  e.g. windows-x64, macos-arm64, macos-x64, linux-amd64
#
# Run after `mvn install` with the same version. Output: packaging/out/NextPad-<version>-<label>.<ext>
# The installers bundle their own Java runtime, so users do not need Java.
set -euo pipefail

VERSION="${1:?version}"
TYPE="${2:?type}"
LABEL="${3:?platform label}"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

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
  --vendor "NextPad"
  --description "A lightweight text editor for developers"
  --copyright "Copyright 2024-2026 The NextPad Authors"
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
  deb)
    PLATFORM=(
      --icon packaging/icons/nextpad.png
      --license-file LICENSE
      --linux-package-name nextpad
      --linux-shortcut
      --linux-menu-group Development
      --linux-app-category devel
      --linux-deb-maintainer "nextpad@users.noreply.github.com"
    )
    ;;
  app-image)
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

jpackage --type "$TYPE" "${COMMON[@]}" "${PLATFORM[@]}"

# Give the result a predictable name for the GitHub release (the update checker relies on it).
if [[ "$TYPE" == "app-image" ]]; then
  rm -rf "$OUT/NextPad-${VERSION}-${LABEL}"
  mv "$OUT/tmp/NextPad"* "$OUT/NextPad-${VERSION}-${LABEL}"
else
  mv "$OUT"/tmp/*."$TYPE" "$OUT/NextPad-${VERSION}-${LABEL}.${TYPE}"
fi
rm -rf "$OUT/tmp"
ls -la "$OUT"
