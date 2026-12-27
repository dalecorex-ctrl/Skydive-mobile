#!/bin/sh
set -eu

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

mkdir -p build/blood/android-arm64/include build/blood/android-arm64/lib
blood check blood
blood test blood
blood build blood --target android-arm64 --release --emit cdylib \
  --emit-header build/blood/android-arm64/include/skydive_core.h \
  -o build/blood/android-arm64/lib/libskydive_core.so

echo "Blood Android ARM64 library built at build/blood/android-arm64/lib/libskydive_core.so"
