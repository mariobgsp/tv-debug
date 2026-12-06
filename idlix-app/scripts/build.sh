#!/usr/bin/env bash
# Build IDLIX TV into build/IDLIX-TV-<version>.apk.
#
# Toolchain resolution order:
#   $ANDROID_SDK_ROOT / $ANDROID_HOME, then $TOOLCHAIN_DIR/sdk,
#   then ~/.cache/idlix-tv-toolchain/sdk.
# JDK: $JAVA_HOME, then the JDK next to the SDK.
set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
APP="$ROOT/app"
BUILD="$ROOT/build"
VERSION="2.0.0"
VERSION_CODE="2"
MIN_SDK="23"
TARGET_SDK="34"
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-34.0.0}"
DEBUG=0

for arg in "$@"; do
  case "$arg" in
    --debug) DEBUG=1 ;;
    *) echo "unknown argument: $arg" >&2; exit 2 ;;
  esac
done

TOOLCHAIN_DIR="${TOOLCHAIN_DIR:-$HOME/.cache/idlix-tv-toolchain}"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$TOOLCHAIN_DIR/sdk}}"
if [ ! -d "$SDK/platforms/android-$TARGET_SDK" ] && [ -d "$TOOLCHAIN_DIR/sdk/platforms/android-$TARGET_SDK" ]; then
  SDK="$TOOLCHAIN_DIR/sdk"
fi
if [ ! -d "$SDK/platforms/android-$TARGET_SDK" ]; then
  echo "Android SDK platform $TARGET_SDK not found." >&2
  echo "Run $ROOT/scripts/bootstrap-toolchain.sh first." >&2
  exit 1
fi

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  :
elif [ -x "$TOOLCHAIN_DIR/jdk17/bin/javac" ]; then
  JAVA_HOME="$TOOLCHAIN_DIR/jdk17"
elif ls -d "$TOOLCHAIN_DIR"/jdk-*/bin/javac >/dev/null 2>&1; then
  JAVA_HOME="$(dirname "$(dirname "$(ls -d "$TOOLCHAIN_DIR"/jdk-*/bin/javac | head -1)")")"
else
  echo "No JDK found. Run $ROOT/scripts/bootstrap-toolchain.sh first." >&2
  exit 1
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

BT="$SDK/build-tools/$BUILD_TOOLS_VERSION"
ANDROID_JAR="$SDK/platforms/android-$TARGET_SDK/android.jar"
AAPT2="$BT/aapt2"
D8="$BT/d8"
ZIPALIGN="$BT/zipalign"
APKSIGNER="$BT/apksigner"
for tool in "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER"; do
  if [ ! -x "$tool" ]; then
    echo "Missing build tool: $tool" >&2
    exit 1
  fi
done

rm -rf "$BUILD"
mkdir -p "$BUILD/res" "$BUILD/gen" "$BUILD/gen-src" "$BUILD/classes" "$BUILD/assets"

echo "==> Compiling resources"
"$AAPT2" compile --dir "$APP/res" -o "$BUILD/res"

echo "==> Linking resources"
MANIFEST="$APP/AndroidManifest.xml"
if [ "$DEBUG" -eq 1 ]; then
  MANIFEST="$BUILD/AndroidManifest.xml"
  sed 's/android:debuggable="false"/android:debuggable="true"/' "$APP/AndroidManifest.xml" > "$MANIFEST"
fi
"$AAPT2" link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$MANIFEST" \
  --java "$BUILD/gen" \
  --min-sdk-version "$MIN_SDK" \
  --target-sdk-version "$TARGET_SDK" \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION" \
  "$BUILD"/res/*.flat

echo "==> Generating BuildConfig"
mkdir -p "$BUILD/gen-src/tv/idlix/tv"
DEBUG_VALUE=false
[ "$DEBUG" -eq 1 ] && DEBUG_VALUE=true
cat > "$BUILD/gen-src/tv/idlix/tv/BuildConfig.java" <<EOF
package tv.idlix.tv;

public final class BuildConfig {
    public static final boolean DEBUG = $DEBUG_VALUE;
    public static final String VERSION_NAME = "$VERSION";
}
EOF

echo "==> Compiling Java"
mapfile -t SOURCES < <(find "$APP/src" -name '*.java' ! -name 'BuildConfig.java' | sort)
mapfile -t R_SOURCES < <(find "$BUILD/gen" -name '*.java' | sort)
"$JAVA_HOME/bin/javac" \
  -source 8 -target 8 -Xlint:-options \
  -bootclasspath "$ANDROID_JAR" \
  -d "$BUILD/classes" \
  "${SOURCES[@]}" "${R_SOURCES[@]}" "$BUILD/gen-src/tv/idlix/tv/BuildConfig.java"

echo "==> Dexing"
mapfile -t CLASSES < <(find "$BUILD/classes" -name '*.class' | sort)
"$D8" --lib "$ANDROID_JAR" --release --min-api "$MIN_SDK" --output "$BUILD" "${CLASSES[@]}"

echo "==> Packaging"
cp -R "$APP/assets/." "$BUILD/assets/"
(cd "$BUILD" && zip -q -r base.apk assets)
(cd "$BUILD" && zip -q base.apk classes.dex)

echo "==> Aligning and signing"
"$ZIPALIGN" -f -p 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

KEYSTORE_DIR="$ROOT/.keystore"
KEYSTORE="$KEYSTORE_DIR/idlix-tv.jks"
KEY_PASS="${IDLIX_KEY_PASS:-idlix-tv-2026}"
mkdir -p "$KEYSTORE_DIR"
if [ ! -f "$KEYSTORE" ]; then
  echo "==> Creating signing key"
  "$JAVA_HOME/bin/keytool" -genkeypair \
    -keystore "$KEYSTORE" -alias idlix \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KEY_PASS" -keypass "$KEY_PASS" \
    -dname "CN=IDLIX TV, O=IDLIX, C=ID" >/dev/null 2>&1
fi

SUFFIX=""
[ "$DEBUG" -eq 1 ] && SUFFIX="-debug"
APK="$BUILD/IDLIX-TV-$VERSION$SUFFIX.apk"
"$APKSIGNER" sign \
  --ks "$KEYSTORE" --ks-key-alias idlix \
  --ks-pass "pass:$KEY_PASS" --key-pass "pass:$KEY_PASS" \
  --out "$APK" "$BUILD/aligned.apk"
"$APKSIGNER" verify --print-certs "$APK" >/dev/null

rm -f "$BUILD/aligned.apk"
echo
echo "APK: $APK"
ls -lh "$APK"
sha256sum "$APK"
"$AAPT2" dump badging "$APK" | sed -n '1p'
