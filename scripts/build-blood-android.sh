#!/bin/sh
set -eu

ROOT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
BLOOD_DIR="$ROOT_DIR/blood"

if ! command -v blood >/dev/null 2>&1; then
  echo "Blood compiler not found. Install it from https://github.com/anomalyco/blood first." >&2
  exit 1
fi

if [ -z "${ANDROID_NDK_HOME:-}" ] && [ -n "${ANDROID_HOME:-}" ]; then
  for candidate in "$ANDROID_HOME/ndk/"*; do
    if [ -d "$candidate" ]; then ANDROID_NDK_HOME="$candidate"; fi
  done
  export ANDROID_NDK_HOME
fi

if [ -z "${ANDROID_NDK_HOME:-}" ] || [ ! -d "$ANDROID_NDK_HOME" ]; then
  echo "Set ANDROID_NDK_HOME to an installed Android NDK (API 28+)." >&2
  exit 1
fi

case "$(uname -s)" in
  Linux) HOST_TAG=linux-x86_64 ;;
  Darwin) HOST_TAG=darwin-x86_64 ;;
  *) echo "Unsupported NDK host: $(uname -s)" >&2; exit 1 ;;
esac

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG"
CC="$TOOLCHAIN/bin/aarch64-linux-android28-clang"
if [ ! -x "$CC" ]; then
  echo "Android ARM64 API 28 compiler not found: $CC" >&2
  exit 1
fi

OUT_DIR="$ROOT_DIR/build/blood/android-arm64"
LIB_DIR="$OUT_DIR/lib"
INCLUDE_DIR="$OUT_DIR/include"
JNI_DIR="$ROOT_DIR/app/build/generated/blood/jniLibs/arm64-v8a"
mkdir -p "$LIB_DIR" "$INCLUDE_DIR" "$JNI_DIR"

# Blood resolves package.blood from the current directory. Run inside the
# package instead of passing its directory as a package/symbol argument.
cd "$BLOOD_DIR"
blood check
blood test
blood build skydive_core --target android-arm64 --release --emit cdylib \
  --emit-header "$INCLUDE_DIR/skydive_core.h" \
  -o "$LIB_DIR/libskydive_core.so"

"$CC" -std=c11 -O2 -fPIC -shared \
  -I "$TOOLCHAIN/sysroot/usr/include" \
  -I "$INCLUDE_DIR" \
  "$ROOT_DIR/app/src/main/cpp/skydive_jni.c" \
  -L "$LIB_DIR" -lskydive_core \
  -Wl,-soname,libskydive_jni.so \
  -o "$JNI_DIR/libskydive_jni.so"

cp "$LIB_DIR/libskydive_core.so" "$JNI_DIR/libskydive_core.so"
echo "Blood core and JNI bridge staged for Gradle under $JNI_DIR"
echo "Now run: ./gradlew --no-daemon assembleDebug"
