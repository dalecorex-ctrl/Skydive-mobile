# SKYDALE Mobile

Android voice-first companion for connecting to trusted Model Context Protocol (MCP) servers.

## Implemented foundation

- Native Android Kotlin app; no WebView wrapper.
- Offline Piper text-to-speech and Vosk speech-to-text models embedded in the Android APK.
- Kotlin Multiplatform JavaScript web client for backend planning and teacher answers.
- Voice capture through Android speech recognition and spoken status through Android TextToSpeech.
- MCP Streamable HTTP initialization, session ID handling, tool discovery, and tool calls.
- Confirmation dialog before every tool invocation.
- Best-effort cancellation of an active HTTP request.
- Local task activity history (up to 100 entries); tool arguments and returned data are not saved.
- MCP endpoint preference stored locally; no API keys or bearer tokens are persisted.
- HTTPS enforced for every MCP endpoint.
- Activity output displayed in the current app session.
- Optional SKYDALE AI backend connection from the Android UI.
- Voice/text instruction planning through a server-side model provider.
- Signed, expiring approval token required before the backend executes an AI-proposed MCP tool call.
- File-backed backend task history with task IDs, approval/running/completed/failed/interrupted states, and authenticated task lookup; raw tool arguments and results are not persisted.
- Per-user registration, login, revocable sessions, and tenant-scoped backend tasks and MCP server access.
- Durable backend queue for approved MCP actions with encrypted arguments/results and Android task polling.
- Offline-first teacher-answer cache: teacher-generated answers are saved in private on-device SQLite storage and can be retrieved without internet.

## Build

Requires JDK 17, Android SDK 35, Gradle 8.7, and Kotlin 2.0.21.

    ./gradlew --no-daemon assembleDebug
    ./gradlew --no-daemon :web:jsBrowserDistribution

APK: app/build/outputs/apk/debug/app-debug.apk
Web: `web/index.html` and `web/build/dist/js/productionExecutable/skydale-web.js`. Serve the `web/` directory after building.

The first build downloads the offline Piper and Vosk audio models. See `docs/OFFLINE_AUDIO.md` for model sources and runtime behavior.

## Connect

1. Start an MCP server that supports Streamable HTTP over HTTPS.
2. Enter its HTTPS endpoint.
3. Tap Connect & Discover Tools.
4. Select a discovered tool and enter its JSON arguments.
5. Review the tool description and arguments, then explicitly approve the call.
6. Open Saved Task History to review recent local activity.

## Cancellation behavior

The cancel control disconnects the active Android HTTP connection. This is best-effort client-side cancellation only. It cannot guarantee that the remote MCP server stopped work after receiving the request. A server-side cancellation protocol and remote computer task orchestration are not implemented; queued backend MCP actions cannot yet be cancelled.

## AI backend

A reference Node.js backend is included in `backend/`. It connects the Android voice/text command to a server-side model planner and an allowlisted MCP server. The planner proposes at most one tool call; it does not execute during planning. The Android app displays the exact tool and arguments and requires explicit approval. The backend issues a five-minute signed approval token and verifies it before execution. Approved backend actions are queued, and the Android app polls the task until completion. See `backend/README.md` and `backend/.env.example`.

Create a user with `POST /v1/auth/register` and use the returned `sessionToken` as the backend bearer token. The previous shared `SKYDIVE_API_TOKEN` is no longer accepted.

The Android backend URL and server ID are saved locally. The backend session token is entered at runtime and is not saved by the app. The backend stores model-provider and MCP credentials in its server environment.

## Limitations

The included backend uses file-backed per-user accounts and sessions with tenant-scoped tasks and MCP server access. It is still a reference implementation, not a production identity provider. Before public deployment, add hardened user/session storage, production-grade audit storage, secret rotation, per-user quotas, and operational monitoring. The planner currently selects at most one tool action per request; multi-step agent loops are not implemented. Queued backend MCP actions survive restart, but running actions are marked interrupted. The backend worker is single-process and is not a remote computer worker queue. There is no paired remote browser/computer worker, live screen streaming, device pairing, background remote computer execution, or guaranteed remote cancellation. A connected MCP server exposes only the capabilities that server implements.

This client handles JSON and basic SSE data responses for Streamable HTTP. It does not implement legacy stdio or legacy HTTP+SSE transports.

## Security

Use only MCP endpoints you control or trust. HTTPS is mandatory. Review tool descriptions and arguments before approval. Do not paste passwords or API keys into tool arguments. The local history stores tool names and outcomes, not arguments or returned data. The Android app does not implement server-side identity, encrypted server-side secret storage, or remote computer execution; those belong to the separately secured backend. The reference backend now provides per-user sessions and tenant-scoped task/server access, but its file-backed stores still require production hardening.

## Backend tests

Run `cd backend && npm test` with Node.js 20+. The GitHub Actions workflow runs these tests before assembling the Android debug APK and building the Kotlin Multiplatform web distribution.

## Offline teacher answers

Use **ASK SKYDALE — OFFLINE CACHE FIRST**. SKYDALE first searches previously generated teacher answers on the device. If no sufficiently similar question is cached, it asks the configured teacher backend while online and saves eligible answers for later offline use. The cache holds up to 300 answers for 180 days. **VIEW / CLEAR OFFLINE ANSWER CACHE** shows stored questions and reuse counts or clears the cache.

This is a cache of teacher-generated answer text, not a transformer KV cache, not a local LLM, and not a semantic embedding database. Matching uses normalized text and token overlap, so it can miss paraphrases. Cached answers may become outdated; check current sources for changing facts. Cached text is never treated as an instruction to execute MCP tools. The cache is private to this app installation and is not synced.

## Blood-native core (experimental)

The separate `feature/blood-native-core` branch adds an optional Blood-native ARM64 question validator, loaded through JNI on Android API 28+. Kotlin validation remains the fallback on Android API 26–27 and on builds without generated native libraries.

**CI validation passed in GitHub Actions run #79:** Blood 0.0.25 check and all three package tests passed; the Android ARM64 shared library and JNI bridge compiled and linked; the debug APK assembled and was uploaded. Static inspection confirmed both AArch64 libraries and their expected symbols are present in the APK.

This does not yet establish runtime compatibility on a physical phone. The app still needs an on-device smoke test confirming the native libraries load and that the Kotlin-to-JNI-to-Blood validation path works. Do not treat the experimental branch as a production release. See [docs/BLOOD_MIGRATION.md](docs/BLOOD_MIGRATION.md) for the migration stages and acceptance gates.
