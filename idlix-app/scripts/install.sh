#!/usr/bin/env bash
# Install or update IDLIX TV on the TV.
#   ./scripts/install.sh [tv-ip[:port]]          # update, keep watch history
#   ./scripts/install.sh --fresh [tv-ip[:port]]  # remove first (new signing key)
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
APK="${APK:-$ROOT/build/IDLIX-TV-3.0.0.apk}"
FRESH=0
DEVICE=""

for arg in "$@"; do
  case "$arg" in
    --fresh) FRESH=1 ;;
    *) DEVICE="$arg" ;;
  esac
done

if [ ! -f "$APK" ]; then
  echo "APK not found: $APK" >&2
  echo "Run $ROOT/scripts/build.sh first." >&2
  exit 1
fi

if [ -n "$DEVICE" ]; then
  [[ "$DEVICE" == *:* ]] || DEVICE="$DEVICE:5555"
  adb connect "$DEVICE" >/dev/null
  ADB=(adb -s "$DEVICE")
else
  ADB=(adb)
fi

if [ "$FRESH" -eq 1 ]; then
  echo "==> Removing tv.idlix.tv"
  "${ADB[@]}" uninstall tv.idlix.tv >/dev/null 2>&1 || true
fi

echo "==> Installing $APK"
if ! "${ADB[@]}" install -r "$APK"; then
  echo "==> Update failed (different signature?); retrying as a fresh install"
  "${ADB[@]}" uninstall tv.idlix.tv >/dev/null 2>&1 || true
  "${ADB[@]}" install "$APK"
fi

echo "==> Launching"
"${ADB[@]}" shell am force-stop tv.idlix.tv >/dev/null 2>&1 || true
"${ADB[@]}" shell am start -n tv.idlix.tv/.MainActivity >/dev/null

echo "==> Installed package"
"${ADB[@]}" shell dumpsys package tv.idlix.tv | grep -E 'versionName|versionCode|firstInstallTime' | head -4
"${ADB[@]}" shell pm path tv.idlix.tv
