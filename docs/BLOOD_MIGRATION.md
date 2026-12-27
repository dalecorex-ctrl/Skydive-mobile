# SkyDive Blood migration

## Goal

Move SkyDive's reusable application logic into Blood while retaining a thin Android host for platform APIs that require Android integration. This is an incremental migration, not a destructive rewrite. The existing Java app and Node.js backend remain the known-good fallback until each Blood replacement passes tests.

## Verified toolchain facts

- Upstream compiler: https://github.com/anomalyco/blood
- Language documentation: https://blood-lang.org
- Blood is pre-alpha; syntax, APIs and compiler compatibility may change before 1.0.
- The upstream target table includes `android-arm64`, LLVM triple `aarch64-unknown-linux-android28`, with `exe`, `cdylib`, `dylib` and IR outputs. It requires Android NDK API 28 or newer.
- The current Android app has minSdk 26. A Blood native library targeting API 28 cannot be loaded on API 26–27. The app must either raise its minimum supported Android version to 28 or keep a compatible fallback for older devices. Do not silently change minSdk until product compatibility is decided.
- Blood's own cryptography and TLS are explicitly unaudited. Do not use Blood TLS/crypto for production secrets or network transport. Keep the current trusted HTTPS boundary (the Node.js backend / platform TLS) until audited alternatives exist.
- Blood's Android target emits a shared library, not a static library. Android integration therefore needs a small JNI bridge built with the NDK; Java/Kotlin remains responsible for Android speech APIs, permissions, lifecycle, and UI.

## Migration stages

### Stage 0 — isolated foundation (this branch)

- Add a standalone Blood package with a narrow, pure validation API.
- Add a reproducible Android ARM64 shared-library build script.
- Keep all current Java, Node.js, MCP, voice, approval, and SQLite-cache behavior unchanged.
- Verify the upstream compiler and NDK build in CI before connecting the library to app startup.

### Stage 1 — native bridge (source scaffold committed)

- Added `NativeCore.java`, which loads the Blood library before the JNI bridge on Android API 28+.
- Added `skydive_jni.c`, which adapts Java strings to the Blood C ABI.
- Added Gradle packaging from `app/build/generated/blood/jniLibs`.
- Updated the teacher-answer flow to validate the question through Blood when both libraries load.
- Java validation remains the fallback on API 26–27 and on builds where the optional native build has not been run.
- The build script compiles Blood, compiles the JNI bridge with the NDK API 28 compiler, and stages both shared libraries for APK packaging.

Still required: execute the cross-build, inspect the generated header and shared-library dependencies, build the APK, and test on a physical device. Source scaffolding alone does not prove ABI integration works.

### Stage 2 — migrate deterministic core

Move pure, testable logic first: question validation, request bounds, cache matching/scoring, safe text normalization, task state transitions, approval payload validation, and MCP JSON-RPC message validation. Keep Android-specific speech/UI and platform storage behind narrow host interfaces.

### Stage 3 — service and protocol modules

Port MCP request construction/parsing and orchestration only after the Blood HTTP/JSON APIs and Android ABI integration have tests. Keep network I/O on the existing audited HTTPS implementation until TLS is audited.

### Stage 4 — remove duplicated legacy logic

Remove Java/Node implementations only after parity tests, device tests, migration of stored data, and rollback coverage. Do not delete existing implementations during the early stages.

## Build the Blood core and JNI bridge

The repository CI pins Blood compiler v0.0.25 and Android NDK 27.2.12479018 (which provides Android API 28+). For a local build, use the same versions where possible. Install the upstream Blood compiler following its official instructions and Android NDK API 28+, then run:

```sh
export ANDROID_NDK_HOME="$ANDROID_NDK_HOME"
./scripts/build-blood-android.sh
```

The script emits the Blood ARM64 shared library and generated C header under `build/blood/android-arm64`, compiles the JNI adapter, and stages both libraries under `app/build/generated/blood/jniLibs/arm64-v8a`. Gradle packages that generated directory. Builds without this optional step remain functional through the Java fallback. This cross-build still needs compiler/NDK verification and a real-device smoke test.

## Acceptance gates

- `blood check` and `blood test` pass for the core package.
- Android ARM64 shared library links with the configured NDK.
- JNI bridge tests cover empty, whitespace-only, valid, and over-limit questions.
- Existing backend tests and Android debug build remain green.
- Real-device smoke test confirms library loading and behavior on the supported Android API level.
- No API keys, approval secrets, MCP credentials, or user content are logged by the native core.

## Current status

Stage 1 source scaffold is committed: Java adapter, JNI C bridge, Gradle packaging path, and optional build script are present. The first validation call is wired to use Blood when the native libraries are available. The CI workflow now installs the pinned Blood compiler and NDK, runs the Blood checks/tests and JNI cross-build, then assembles the APK. The latest run is pending; a successful source commit alone is not proof of a successful build. No device test has been performed. The existing Java fallback remains the functional baseline.
