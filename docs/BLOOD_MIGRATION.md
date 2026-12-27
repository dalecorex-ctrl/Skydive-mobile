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

### Stage 1 — native bridge

- Add a JNI C bridge that calls only stable exported Blood C ABI functions.
- Add Android Gradle packaging for `arm64-v8a`.
- Check the native library load and validation behavior on an actual Android device.
- Keep Java-side validation as fallback until native parity tests pass.

### Stage 2 — migrate deterministic core

Move pure, testable logic first: question validation, request bounds, cache matching/scoring, safe text normalization, task state transitions, approval payload validation, and MCP JSON-RPC message validation. Keep Android-specific speech/UI and platform storage behind narrow host interfaces.

### Stage 3 — service and protocol modules

Port MCP request construction/parsing and orchestration only after the Blood HTTP/JSON APIs and Android ABI integration have tests. Keep network I/O on the existing audited HTTPS implementation until TLS is audited.

### Stage 4 — remove duplicated legacy logic

Remove Java/Node implementations only after parity tests, device tests, migration of stored data, and rollback coverage. Do not delete existing implementations during the early stages.

## Build the Blood core

Install the upstream Blood compiler following its official instructions, install Android NDK API 28+, then run:

```sh
export ANDROID_NDK_HOME="$ANDROID_NDK_HOME"
./scripts/build-blood-android.sh
```

The script emits an ARM64 Android shared library and generated C header under ignored build output. This is a cross-build; it does not prove the JNI integration or the whole APK works.

## Acceptance gates

- `blood check` and `blood test` pass for the core package.
- Android ARM64 shared library links with the configured NDK.
- JNI bridge tests cover empty, whitespace-only, valid, and over-limit questions.
- Existing backend tests and Android debug build remain green.
- Real-device smoke test confirms library loading and behavior on the supported Android API level.
- No API keys, approval secrets, MCP credentials, or user content are logged by the native core.

## Current status

Stage 0 scaffold only. No production logic has been migrated yet, no APK has been rebuilt with Blood, and no device test has been performed. The existing application remains the functional baseline.
