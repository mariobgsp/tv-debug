#!/usr/bin/env bash
# Install Cuaca TV and make it the Android TV screensaver.
#
# Usage:
#   ./install.sh <tv-ip[:port]> [--start] [--preview] [--no-activate] [--restore]
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
PKG=dev.mariobgsp.tvweather
COMPONENT="$PKG/.WeatherDreamService"
PREV_FILE="$ROOT/.last-screensaver"
PREV_ACTIVATION="$ROOT/.last-activation"
GATHIN_PKG=com.gathin.tvhome
GATHIN_CONFIG=/sdcard/Android/data/com.gathin.tvhome/files/config.json

DEVICE=""
START=0
PREVIEW=0
ACTIVATE=1
RESTORE=0

for arg in "$@"; do
  case "$arg" in
    --start) START=1 ;;
    --preview) PREVIEW=1 ;;
    --no-activate) ACTIVATE=0 ;;
    --restore) RESTORE=1 ;;
    -*)
      echo "Argumen tidak dikenal: $arg" >&2
      exit 2
      ;;
    *)
      if [ -z "$DEVICE" ]; then
        DEVICE="$arg"
      else
        echo "Alamat TV sudah diisi: $DEVICE" >&2
        exit 2
      fi
      ;;
  esac
done

if [ -z "$DEVICE" ]; then
  echo "Pakai: $0 <ip-tv[:port]> [--start] [--preview] [--no-activate] [--restore]" >&2
  exit 2
fi
[[ "$DEVICE" == *:* ]] || DEVICE="$DEVICE:5555"

command -v adb >/dev/null || { echo "adb tidak ditemukan." >&2; exit 1; }
adb start-server >/dev/null
adb connect "$DEVICE" >/dev/null 2>&1 || true
state=$(adb devices | awk -v t="$DEVICE" '$1==t{print $2}')
if [ "$state" != "device" ]; then
  echo "TV belum terhubung (status: ${state:-tidak ada})." >&2
  echo "Terima dialog USB debugging di TV, lalu jalankan ulang." >&2
  exit 3
fi

set_gathin_idle() {
  local value="$1" tmp
  adb -s "$DEVICE" shell "test -f $GATHIN_CONFIG" >/dev/null 2>&1 || return 0
  tmp=$(mktemp)
  if ! adb -s "$DEVICE" pull "$GATHIN_CONFIG" "$tmp" >/dev/null 2>&1; then
    rm -f "$tmp"
    return 0
  fi
  if ! python3 - "$tmp" "$value" <<'PY'
import json
import sys

path, value = sys.argv[1], sys.argv[2]
try:
    with open(path) as handle:
        data = json.load(handle)
except Exception:
    sys.exit(1)
data["home_idle_clock_minutes"] = int(value)
with open(path, "w") as handle:
    json.dump(data, handle, indent=1)
PY
  then
    rm -f "$tmp"
    return 0
  fi
  adb -s "$DEVICE" push "$tmp" "$GATHIN_CONFIG" >/dev/null 2>&1 || true
  rm -f "$tmp"
  adb -s "$DEVICE" shell am force-stop "$GATHIN_PKG" >/dev/null 2>&1 || true
  adb -s "$DEVICE" shell am start -n "$GATHIN_PKG/.MainActivity" >/dev/null 2>&1 || true
}

if [ "$RESTORE" -eq 1 ]; then
  if [ ! -s "$PREV_FILE" ]; then
    echo "Tidak ada screensaver sebelumnya yang tersimpan." >&2
    exit 4
  fi
  prev=$(cat "$PREV_FILE")
  adb -s "$DEVICE" shell settings put secure screensaver_components "$prev"
  echo "Screensaver dikembalikan ke: $prev"

  if [ -s "$PREV_ACTIVATION" ]; then
    stay_on=$(sed -n 's/^stay_on=//p' "$PREV_ACTIVATION" | head -1)
    screen_off=$(sed -n 's/^screen_off=//p' "$PREV_ACTIVATION" | head -1)
    gathin_idle=$(sed -n 's/^gathin_idle=//p' "$PREV_ACTIVATION" | head -1)
    if [ -n "$stay_on" ]; then
      adb -s "$DEVICE" shell settings put global stay_on_while_plugged_in "$stay_on"
    fi
    if [ -n "$screen_off" ]; then
      adb -s "$DEVICE" shell settings put system screen_off_timeout "$screen_off"
    fi
    if [ -n "$gathin_idle" ]; then
      set_gathin_idle "$gathin_idle"
      echo "Jam idle Gathin dikembalikan ke $gathin_idle menit."
    fi
    rm -f "$PREV_ACTIVATION"
  fi
  exit 0
fi

APK=$(ls -t "$ROOT"/build/Cuaca-TV-*.apk 2>/dev/null | head -1 || true)
if [ -z "$APK" ]; then
  echo "APK belum ada. Jalankan ./scripts/build.sh dulu." >&2
  exit 1
fi

echo "Memasang $(basename "$APK")"
adb -s "$DEVICE" install -r "$APK" >/dev/null
adb -s "$DEVICE" shell pm grant "$PKG" android.permission.ACCESS_COARSE_LOCATION >/dev/null 2>&1 || true
adb -s "$DEVICE" shell pm grant "$PKG" android.permission.ACCESS_FINE_LOCATION >/dev/null 2>&1 || true

APP_FILES=/sdcard/Android/data/dev.mariobgsp.tvweather/files
APP_WALLS="$APP_FILES/wallpapers"
GATHIN_WALLS=/sdcard/Android/data/com.gathin.tvhome/files/wallpapers
SOURCE_WALLS="$ROOT/../wallpapers"
adb -s "$DEVICE" shell "mkdir -p $APP_WALLS"
if adb -s "$DEVICE" shell "test -d $GATHIN_WALLS" >/dev/null 2>&1 \
  && adb -s "$DEVICE" shell "cp $GATHIN_WALLS/*.jpg $GATHIN_WALLS/captions.txt $APP_WALLS/" >/dev/null 2>&1; then
  echo "Wallpaper disalin dari paket Gathin."
elif [ -d "$SOURCE_WALLS" ]; then
  adb -s "$DEVICE" push "$SOURCE_WALLS"/*.jpg "$SOURCE_WALLS"/captions.txt "$APP_WALLS/" >/dev/null
  echo "Wallpaper disalin dari repo."
fi

if [ "$ACTIVATE" -eq 1 ]; then
  prev=$(adb -s "$DEVICE" shell settings get secure screensaver_components | tr -d '\r')
  if [ "$prev" != "null" ] && [ -n "$prev" ] && [ "$prev" != "$COMPONENT" ]; then
    printf '%s\n' "$prev" > "$PREV_FILE"
    echo "Screensaver sebelumnya: $prev"
  fi

  if [ ! -s "$PREV_ACTIVATION" ]; then
    stay_on=$(adb -s "$DEVICE" shell settings get global stay_on_while_plugged_in | tr -d '\r')
    screen_off=$(adb -s "$DEVICE" shell settings get system screen_off_timeout | tr -d '\r')
    gathin_idle=""
    if adb -s "$DEVICE" shell "test -f $GATHIN_CONFIG" >/dev/null 2>&1; then
      gathin_idle=$(adb -s "$DEVICE" shell "cat $GATHIN_CONFIG" 2>/dev/null \
        | python3 -c 'import json,sys; print(json.load(sys.stdin).get("home_idle_clock_minutes", ""))' \
        2>/dev/null || true)
    fi
    printf 'stay_on=%s\nscreen_off=%s\ngathin_idle=%s\n' \
      "$stay_on" "$screen_off" "$gathin_idle" > "$PREV_ACTIVATION"
  fi

  adb -s "$DEVICE" shell settings put secure screensaver_components "$COMPONENT"
  adb -s "$DEVICE" shell settings put secure screensaver_enabled 1
  adb -s "$DEVICE" shell settings put global stay_on_while_plugged_in 0
  adb -s "$DEVICE" shell settings put system screen_off_timeout 300000
  set_gathin_idle 1440

  echo "Cuaca TV aktif sebagai screensaver."
  echo "Screensaver sistem mulai setelah layar diam 5 menit."
  echo "Jam idle Gathin dimatikan supaya layar lama tidak menutupi."
  echo "Kembalikan dengan: $0 $DEVICE --restore"
fi

timeout_ms=$(adb -s "$DEVICE" shell settings get system screen_off_timeout | tr -d '\r')
echo "Screensaver mulai setelah layar diam selama $((timeout_ms / 60000)) menit."

if [ "$PREVIEW" -eq 1 ]; then
  adb -s "$DEVICE" shell am start -n "$PKG/.PreviewActivity" >/dev/null
  echo "Pratinjau dibuka. Tekan Back untuk keluar."
fi

if [ "$START" -eq 1 ]; then
  adb -s "$DEVICE" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
  sleep 3
  adb -s "$DEVICE" shell am start -n com.android.systemui/.Somnambulator >/dev/null 2>&1 || true
  echo "Screensaver dijalankan. Tekan tombol apa saja untuk keluar."
fi
