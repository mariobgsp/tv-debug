#!/usr/bin/env bash
# Connect to an Android TV over ADB.
# Usage: ./connect.sh <tv-ip[:port]>
set -euo pipefail

DEVICE="${1:?usage: $0 <tv-ip[:port]>}"
[[ "$DEVICE" == *:* ]] || DEVICE="${DEVICE}:5555"

adb start-server >/dev/null
adb connect "$DEVICE"
adb devices -l
