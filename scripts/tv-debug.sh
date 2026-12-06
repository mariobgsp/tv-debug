#!/usr/bin/env bash
# Read-only health check for an Android TV over ADB.
# Usage: ./tv-debug.sh <tv-ip[:port]> [log-file] [screenshot.png]
set -u

DEVICE="${1:?usage: $0 <tv-ip[:port]> [log-file] [screenshot.png]}"
[[ "$DEVICE" == *:* ]] || DEVICE="${DEVICE}:5555"
OUT="${2:-tv-debug.log}"
SHOT="${3:-tv-screen.png}"
RAW="${SHOT%.png}.raw"

: >"$OUT"
say() { printf '\n\033[1m== %s ==\033[0m\n' "$*" | tee -a "$OUT"; }
S() { adb -s "$DEVICE" shell "$@" 2>&1; }

adb start-server >/dev/null 2>&1
say "connect"
adb connect "$DEVICE" 2>&1 | tee -a "$OUT"

say "waiting for authorization (accept the prompt on the TV)"
state=""
for _ in $(seq 1 90); do
  state=$(adb devices | awk -v t="$DEVICE" '$1==t{print $2}')
  case "$state" in
    device) echo "authorized." | tee -a "$OUT"; break ;;
    unauthorized) printf '.' ;;
  esac
  sleep 2
done
echo
if [ "$state" != device ]; then
  echo "NOT AUTHORIZED (state=${state:-missing}). Accept the debugging prompt on the TV, then rerun." | tee -a "$OUT"
  exit 2
fi

say "identity"
{
  echo "model:        $(S getprop ro.product.model)"
  echo "vendor:       $(S getprop ro.product.brand) / $(S getprop ro.product.manufacturer)"
  echo "device:       $(S getprop ro.product.device) ($(S getprop ro.boot.hardware))"
  echo "android:      $(S getprop ro.build.version.release) (SDK $(S getprop ro.build.version.sdk))"
  echo "build:        $(S getprop ro.build.display.id)"
  echo "fingerprint:  $(S getprop ro.build.fingerprint)"
  echo "build date:   $(S getprop ro.build.date)"
  echo "security:     $(S getprop ro.build.version.security_patch)"
  echo "serial:       $(S getprop ro.serialno)"
} | tee -a "$OUT"

say "uptime / load"
S uptime | tee -a "$OUT"

say "storage"
S df -h /data /cache 2>/dev/null | tee -a "$OUT"

say "memory"
S cat /proc/meminfo | head -5 | tee -a "$OUT"

say "wifi link"
S cmd wifi status 2>&1 | head -20 | tee -a "$OUT"
S dumpsys wifi 2>/dev/null | grep -iE 'mWifiInfo|SSID:|RSSI|Link speed|frequency' | head -12 | tee -a "$OUT"

say "power / display"
S dumpsys power 2>/dev/null | grep -iE 'mWakefulness=|Display Power|mHolding' | head -8 | tee -a "$OUT"

say "foreground app"
S dumpsys activity activities 2>/dev/null | grep -m3 -E 'mResumedActivity|topResumedActivity' | tee -a "$OUT"

say "third-party packages"
S pm list packages -3 2>/dev/null | sed 's/^package://' | sort | tee -a "$OUT"

say "top cpu"
S top -b -n 1 -m 12 2>/dev/null | head -16 | tee -a "$OUT"

say "crash buffer"
S logcat -d -b crash -t 120 2>/dev/null | tail -60 | tee -a "$OUT"

say "recent errors/warnings"
S logcat -d -v brief -t 400 '*:W' 2>/dev/null | grep -viE 'chatty|beginning of' | tail -80 | tee -a "$OUT"

say "thermal"
S dumpsys thermalservice 2>/dev/null | grep -iE 'Temperature\{|mStatus' | head -10 | tee -a "$OUT"

say "screenshot"
adb -s "$DEVICE" exec-out screencap -p >"$RAW" 2>>"$OUT" || true
if python3 - "$RAW" "$SHOT" <<'PY'
import sys

raw = open(sys.argv[1], "rb").read()
offset = raw.find(b"\x89PNG\r\n\x1a\n")
if offset < 0:
    sys.exit(1)
open(sys.argv[2], "wb").write(raw[offset:])
PY
then
  echo "saved $SHOT" | tee -a "$OUT"
else
  echo "screencap failed or returned no PNG signature" | tee -a "$OUT"
fi
rm -f "$RAW"

say "done"
echo "full log: $OUT" | tee -a "$OUT"
