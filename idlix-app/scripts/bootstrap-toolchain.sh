#!/usr/bin/env bash
# Download a self-contained JDK 17 + Android SDK (platform 34, build-tools 34)
# into ~/.cache/idlix-tv-toolchain. Safe to re-run.
set -euo pipefail

TOOLCHAIN_DIR="${TOOLCHAIN_DIR:-$HOME/.cache/idlix-tv-toolchain}"
JDK_MAJOR="${JDK_MAJOR:-17}"
PLATFORM="${PLATFORM:-android-34}"
BUILD_TOOLS="${BUILD_TOOLS:-34.0.0}"
CMDLINE_URL="${CMDLINE_URL:-https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip}"

mkdir -p "$TOOLCHAIN_DIR"
cd "$TOOLCHAIN_DIR"

if ! ls -d jdk-* >/dev/null 2>&1; then
  echo "Downloading Temurin JDK ${JDK_MAJOR}…"
  curl -fL --retry 3 -o jdk.tar.gz \
    "https://api.adoptium.net/v3/binary/latest/${JDK_MAJOR}/ga/linux/x64/jdk/hotspot/normal/eclipse"
  tar xzf jdk.tar.gz
  rm -f jdk.tar.gz
fi

JDK_DIR="$(find "$TOOLCHAIN_DIR" -maxdepth 1 -type d -name 'jdk-*' | sort | head -1)"
if [ -z "$JDK_DIR" ]; then
  echo "JDK extraction failed" >&2
  exit 1
fi
ln -sfn "$JDK_DIR" "$TOOLCHAIN_DIR/jdk17"
export JAVA_HOME="$TOOLCHAIN_DIR/jdk17"
export PATH="$JAVA_HOME/bin:$PATH"

if [ ! -x "$TOOLCHAIN_DIR/sdk/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo "Downloading Android command-line tools…"
  curl -fL --retry 3 -o cmdline.zip "$CMDLINE_URL"
  rm -rf cmdline-tools sdk/cmdline-tools
  unzip -q cmdline.zip
  mkdir -p sdk/cmdline-tools
  if [ -d cmdline-tools/bin ]; then
    mv cmdline-tools sdk/cmdline-tools/latest
  else
    mv cmdline-tools/* sdk/cmdline-tools/latest
  fi
  rm -f cmdline.zip
fi

SDKMANAGER="$TOOLCHAIN_DIR/sdk/cmdline-tools/latest/bin/sdkmanager"
chmod +x "$SDKMANAGER" 2>/dev/null || true

echo "Accepting SDK licenses…"
yes | "$SDKMANAGER" --sdk_root="$TOOLCHAIN_DIR/sdk" --licenses >/dev/null 2>&1 || true

echo "Installing ${PLATFORM} and build-tools ${BUILD_TOOLS}…"
"$SDKMANAGER" --sdk_root="$TOOLCHAIN_DIR/sdk" "platforms;${PLATFORM}" "build-tools;${BUILD_TOOLS}"

echo
echo "Toolchain ready:"
echo "  export JAVA_HOME=$TOOLCHAIN_DIR/jdk17"
echo "  export ANDROID_SDK_ROOT=$TOOLCHAIN_DIR/sdk"
"$TOOLCHAIN_DIR/jdk17/bin/java" -version 2>&1 | head -1
"$TOOLCHAIN_DIR/sdk/build-tools/${BUILD_TOOLS}/aapt2" version
