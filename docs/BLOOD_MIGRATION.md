# SkyDive Blood migration

## Goal

Move SkyDive's reusable application logic into Blood while retaining a thin Android host for platform APIs that require Android integration. This is an incremental migration, not a destructive rewrite. The existing Kotlin app and Node.js backend remain the known-good fallback until each Blood replacement passes tests.

## Verified toolchain facts

- Upstream compiler: https://github.com/anomalyco/blood
- Language documentation: https://blood-lang.org
- Blood is pre-alpha; syntax, APIs and compiler compatibility may change before 1.0.
- The upstream target table includes `android-arm64`, LLVM triple `aarch64-unknown-linux-android28`, with `exe`, `cdylib`, `dylib` and IR outputs. It requires Android NDK API 28 or newer.
- The current Android app has minSdk 26. A Blood native library targeting API 28 cannot be loaded on API 26–27. The app keeps a Kotlin fallback for those devices; minSdk remains 26.
- Blood's own cryptography and TLS are not audited. Do not use Blood TLS/crypto for production secrets or network transport. Keep the current HTTPS boundary (the Node.js backend / Android platform TLS).
- Blood's Android target emits a shared library. Android integration uses a small JNI bridge built with the NDK; Kotlin remains responsible for Android speech APIs, permissions, lifecycle, and UI.

## Migration stages

### Stage 0 — isolated foundation

- Added a standalone Blood package with a narrow, pure validation API.
- Added a reproducible Android ARM64 shared-library build script.
- Kept current Kotlin, Node.js, MCP, voice, approval, and SQLite-cache behavior.
- Pinned Blood compiler v0.0.25 and Android NDK 27.2.12479018 in CI.

### Stage 1 — native bridge (CI build verified; device test pending)

- Added `NativeCore.kt`, which loads the Blood library before the JNI bridge on Android API 28+.
- Added `skydive_jni.c`, which adapts Kotlin strings to the Blood C ABI.
- Added Gradle packaging from `app/build/generated/blood/jniLibs`.
- Updated the teacher-answer flow to validate the question through Blood when both libraries load.
- Kotlin validation remains the fallback on API 26–27 and on builds where optional native libraries are absent.
- The build script runs Blood checks/tests, builds the ARM64 shared library, generates the C header, compiles the JNI bridge, and stages both libraries for APK packaging.

**Verified in GitHub Actions run #79:**
- Blood compiler v0.0.25 installed successfully.
- `blood check` passed.
- Blood test runner reported 3 tests passed, 0 failed.
- Blood `skydive_core` Android ARM64 shared library built.
- JNI bridge compiled and linked against `libskydive_core.so`.
- Android debug APK assembled successfully.
- APK artifact `skydive-debug-apk` uploaded.

The APK was downloaded and inspected: it contains both `lib/arm64-v8a/libskydive_core.so` and `lib/arm64-v8a/libskydive_jni.so`. ELF inspection confirmed both are AArch64 shared objects, the Blood validation symbol is exported, the JNI entry point is exported, and the JNI library declares its dependency on the Blood library.

Still required: install and run on a physical ARM64 Android device, confirm `NativeCore.isNativeAvailable()` is true, and exercise valid/invalid input through the actual Kotlin-to-JNI-to-Blood call. CI compilation and static ELF inspection do not prove runtime loading on every device.

### Stage 2 — migrate deterministic core

After the device smoke test, move pure, testable logic first: cache matching/scoring, safe text normalization, request bounds, task state transitions, approval payload validation, and MCP JSON-RPC message validation. Keep Android-specific speech/UI and platform storage behind narrow host interfaces. Preserve Kotlin parity tests and fallback until the Blood implementation passes the same cases.

### Stage 3 — service and protocol modules

Port MCP request construction/parsing and orchestration only after the Blood HTTP/JSON APIs and Android ABI integration have tests. Keep network I/O on the existing Android HTTPS implementation until Blood TLS is independently audited.

### Stage 4 — remove duplicated legacy logic

Remove Kotlin/Node implementations only after parity tests, device tests, migration of stored data, and rollback coverage. Do not delete existing implementations during early stages.

## Build the Blood core and JNI bridge

The repository CI pins Blood compiler v0.0.25 and Android NDK 27.2.12479018. For a local build, install the upstream Blood compiler and Android NDK API 28+, then run:

```sh
export ANDROID_NDK_HOME="$ANDROID_NDK_HOME"
bash ./scripts/build-blood-android.sh
./gradlew --no-daemon assembleDebug
```

The script emits the Blood ARM64 shared library and generated C header under `build/blood/android-arm64`, compiles the JNI adapter, and stages both libraries under `app/build/generated/blood/jniLibs/arm64-v8a`. Gradle packages that generated directory. Builds without this optional step remain functional through the Kotlin fallback.

## Acceptance gates

- [x] `blood check` and `blood test` pass for the core package.
- [x] Android ARM64 shared library builds with the configured NDK.
- [x] JNI bridge compiles and links against the Blood library.
- [x] APK contains both ARM64 native libraries.
- [x] Blood validation and JNI symbols are present in the built ELF files.
- [x] Existing backend tests and Android debug build pass.
- [ ] Install on a physical ARM64 device and confirm native library loading.
- [ ] Exercise valid, empty, whitespace-only, and over-limit inputs through JNI on-device.
- [ ] Confirm API 26–27 Kotlin fallback and builds without generated native libraries.
- [x] No secrets or network transport were moved into the Blood core.

## Current status

Stage 1 passes CI build, unit tests, JNI compilation/linking, static ELF checks, and APK packaging. A debug APK artifact is available from GitHub Actions run #79. No physical-device test has been performed, so runtime JNI loading remains unverified. The existing Kotlin fallback remains the functional baseline. PR #3 remains separate from `main` and has not been merged.
