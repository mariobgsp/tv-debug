#!/usr/bin/env bash
# Push this repo's wallpapers to a Gathin / CleanYourTV launcher and restart Home.
# Usage: ./push-wallpapers.sh <tv-ip[:port]>
set -euo pipefail

DEVICE="${1:?usage: $0 <tv-ip[:port]>}"
[[ "$DEVICE" == *:* ]] || DEVICE="${DEVICE}:5555"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REMOTE=/sdcard/Android/data/com.gathin.tvhome/files
PKG=com.gathin.tvhome
STAMP=$(date +%Y%m%d-%H%M%S)

command -v adb >/dev/null || { echo "adb not found"; exit 1; }
[ -d "$ROOT/wallpapers" ] || { echo "wallpapers/ not found"; exit 1; }

adb start-server >/dev/null
adb connect "$DEVICE" >/dev/null 2>&1 || true
state=$(adb devices | awk -v t="$DEVICE" '$1==t{print $2}')
if [ "$state" != device ]; then
  echo "device state: ${state:-missing}"
  echo "Accept the USB debugging prompt on the TV, then rerun."
  exit 2
fi

count=$(find "$ROOT/wallpapers" -maxdepth 1 -type f | wc -l)
echo "Pushing $count files to $REMOTE"
adb -s "$DEVICE" shell "rm -rf '$REMOTE/wallpapers.new' && mkdir -p '$REMOTE/wallpapers.new'"
for f in "$ROOT"/wallpapers/*; do
  adb -s "$DEVICE" push "$f" "$REMOTE/wallpapers.new/$(basename "$f")" >/dev/null
done

adb -s "$DEVICE" shell "cd '$REMOTE' && if [ -d wallpapers ]; then mv wallpapers 'wallpapers.original-$STAMP'; fi && mv wallpapers.new wallpapers"
active=$(adb -s "$DEVICE" shell "ls '$REMOTE/wallpapers'/*.jpg 2>/dev/null | wc -l" | tr -d '\r')
echo "Active wallpapers: $active"
echo "Previous folder:   $REMOTE/wallpapers.original-$STAMP"

adb -s "$DEVICE" shell am force-stop "$PKG" >/dev/null 2>&1 || true
adb -s "$DEVICE" shell am start -n "$PKG/.MainActivity" >/dev/null
echo "Home restarted. If the screen is black, press Home on the remote."
