# SkyDive Mobile

Android voice-first companion for connecting to trusted Model Context Protocol (MCP) servers.

## Implemented foundation

- Native Android Java app; no WebView wrapper.
- Voice capture through Android speech recognition and spoken status through Android TextToSpeech.
- MCP Streamable HTTP initialization, session ID handling, tool discovery, and tool calls.
- Confirmation dialog before every tool invocation.
- Best-effort cancellation of an active HTTP request.
- Local task activity history (up to 100 entries); tool arguments and returned data are not saved.
- MCP endpoint preference stored locally; no API keys or bearer tokens are persisted.
- HTTPS enforced for every MCP endpoint.
- Activity output displayed in the current app session.
- Optional SkyDive AI backend connection from the Android UI.
- Voice/text instruction planning through a server-side model provider.
- Signed, expiring approval token required before the backend executes an AI-proposed MCP tool call.
- Offline-first teacher-answer cache: teacher-generated answers are saved in private on-device SQLite storage and can be retrieved without internet.

## Build

Requires JDK 17, Android SDK 35, and Gradle 8.7.

    ./gradlew --no-daemon assembleDebug

APK: app/build/outputs/apk/debug/app-debug.apk

## Connect

1. Start an MCP server that supports Streamable HTTP over HTTPS.
2. Enter its HTTPS endpoint.
3. Tap Connect & Discover Tools.
4. Select a discovered tool and enter its JSON arguments.
5. Review the tool description and arguments, then explicitly approve the call.
6. Open Saved Task History to review recent local activity.

## Cancellation behavior

The cancel control disconnects the active Android HTTP connection. This is best-effort client-side cancellation only. It cannot guarantee that the remote MCP server stopped work after receiving the request. A server-side cancellation protocol and durable task orchestration are not implemented.

## AI backend

A reference Node.js backend is included in `backend/`. It connects the Android voice/text command to a server-side model planner and an allowlisted MCP server. The planner proposes at most one tool call; it does not execute during planning. The Android app displays the exact tool and arguments and requires explicit approval. The backend issues a five-minute signed approval token and verifies it before execution. See `backend/README.md` and `backend/.env.example`.

The Android backend URL and server ID are saved locally. The backend bearer token is entered at runtime and is not saved by the app. The backend stores model-provider and MCP credentials in its server environment.

## Limitations

The included backend is a single-tenant reference implementation using one shared API bearer token. It is not production multi-user authentication. Before public deployment, add per-user identity, tenant isolation, revocable user sessions, persistent audit storage, secret rotation, and per-user quotas. The planner currently selects at most one tool action per request; multi-step agent loops and durable resumable jobs are not implemented. There is no paired remote browser/computer worker, live screen streaming, device pairing, background task execution, or guaranteed remote cancellation. A connected MCP server exposes only the capabilities that server implements.

This client handles JSON and basic SSE data responses for Streamable HTTP. It does not implement legacy stdio or legacy HTTP+SSE transports.

## Security

Use only MCP endpoints you control or trust. HTTPS is mandatory. Review tool descriptions and arguments before approval. Do not paste passwords or API keys into tool arguments. The local history stores tool names and outcomes, not arguments or returned data. Multi-user isolation, encrypted server-side secret storage, server-side audit trails, and remote computer execution belong in a separately secured backend and are not included in this Android app.


## Backend tests

Run `cd backend && npm test` with Node.js 20+. The GitHub Actions workflow runs these tests before assembling the Android debug APK.


## Offline teacher answers

Use **ASK SKYDIVE — OFFLINE CACHE FIRST**. SkyDive first searches previously generated teacher answers on the device. If no sufficiently similar question is cached, it asks the configured teacher backend while online and saves eligible answers for later offline use. The cache holds up to 300 answers for 180 days. **VIEW / CLEAR OFFLINE ANSWER CACHE** shows stored questions and reuse counts or clears the cache.

This is a cache of teacher-generated answer text, not a transformer KV cache, not a local LLM, and not a semantic embedding database. Matching uses normalized text and token overlap, so it can miss paraphrases. Cached answers may become outdated; check current sources for changing facts. Cached text is never treated as an instruction to execute MCP tools. The cache is private to this app installation and is not synced.

## Blood-native migration (in progress)

The separate `feature/blood-native-core` branch starts an incremental migration to the Blood programming language. It adds an isolated Blood package, a first exported native validation function, and an Android ARM64 shared-library build script. The existing Java Android app and Node.js backend remain unchanged as the functional baseline.

See [docs/BLOOD_MIGRATION.md](docs/BLOOD_MIGRATION.md) for platform constraints, build instructions, migration stages, and acceptance gates. This scaffold is not yet wired into the APK; the Blood compiler/NDK build, JNI bridge, and on-device tests remain to be completed.

## Blood-native core (experimental)

The separate `feature/blood-native-core` branch now includes an optional JNI bridge for the first Blood-native function: teacher-question validation. Run `./scripts/build-blood-android.sh` with the Blood compiler and Android NDK API 28+ installed to build and stage the ARM64 Blood and JNI shared libraries before assembling the APK. Without those generated libraries, the app uses its Java fallback. Android API 26–27 always use the fallback. See [docs/BLOOD_MIGRATION.md](docs/BLOOD_MIGRATION.md).