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

## Limitations

This is an MCP voice-control foundation, not a complete autonomous computer-use agent. It does not yet include an LLM planner, remote browser/computer worker, live screen streaming, account sign-in, multi-device task synchronization, background task execution, or server-backed pause/resume/cancel orchestration. A connected MCP server exposes only the capabilities that server implements. Voice transcripts are not automatically interpreted or executed by an AI planner.

This client handles JSON and basic SSE data responses for Streamable HTTP. It does not implement legacy stdio or legacy HTTP+SSE transports.

## Security

Use only MCP endpoints you control or trust. HTTPS is mandatory. Review tool descriptions and arguments before approval. Do not paste passwords or API keys into tool arguments. The local history stores tool names and outcomes, not arguments or returned data. Multi-user isolation, encrypted server-side secret storage, server-side audit trails, and remote computer execution belong in a separately secured backend and are not included in this Android app.
