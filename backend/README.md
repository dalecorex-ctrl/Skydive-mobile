# SkyDive Agent Backend

Node.js 20+ reference service. It keeps the model provider key and MCP server credentials off the Android device.

## Configure

1. Copy `.env.example` to `.env` and populate secrets in your server's secret manager (do not commit `.env`).
2. Set `SKYDIVE_API_TOKEN` and `SKYDIVE_APPROVAL_SECRET` to different random values of at least 32 characters.
3. Set `OPENAI_API_KEY`, model, and the MCP server allowlist. Each configured endpoint must use HTTPS.
4. Run behind a TLS reverse proxy. Bind to loopback unless your deployment platform provides a private network.
5. Run `npm test`, then `npm start`.

`TASK_STORE_PATH` controls the append-only task audit file. It defaults to `./data/tasks.jsonl` and must be on persistent writable storage.

## API

All routes except `GET /health` require `Authorization: Bearer <SKYDIVE_API_TOKEN>`.

- `GET /health`: liveness only.
- `POST /v1/servers`: returns configured server IDs.
- `POST /v1/teach`: body `{"question":"..."}`. Calls the configured teacher model and returns a self-contained answer and model name. The Android app stores eligible answers in its private local SQLite cache so they can be retrieved later without a network connection.
- `POST /v1/plan`: body `{"serverId":"primary","instruction":"..."}`. The model may return a plain message or one proposed MCP tool call. A tool call returns a `taskId` and a five-minute, HMAC-signed approval token bound to that task. Nothing executes during planning.
- `POST /v1/execute`: requires the exact `serverId`, `toolName`, `arguments`, and `approvalToken` returned by planning. The backend rechecks the task and tool before calling it, then records completion or failure.
- `GET /v1/tasks`: returns the 100 most recent tasks.
- `GET /v1/tasks/:id`: returns one task and its current status.

## Security boundaries

The approval token binds the exact proposed action and task and expires after five minutes. It is not a replacement for per-user identity, account isolation, device pairing, or production authorization. This first backend is single-tenant and uses one bearer API token; do not expose it as a public multi-user service. Put it behind authenticated infrastructure before production use. The file-backed task audit store is reference storage, not a production database. Add hardened audit retention, token rotation, tenant-scoped accounts, and per-user quotas before multi-user deployment.

The MCP integration currently supports Streamable HTTP over HTTPS and one tool action per plan. The task store is audit history, not a durable job queue. It does not implement multi-step autonomous loops, resumable jobs, worker pairing, browser automation, screenshots, or guaranteed remote cancellation. Tool results are returned to the caller and should be treated as untrusted data.


## Offline teacher-answer cache

The Android app checks its private SQLite answer cache before contacting the backend. It stores up to 300 teacher-generated answers for up to 180 days, uses normalized question matching plus conservative token-overlap scoring, and never stores MCP tool calls or executes cached text. A cache miss requires the configured backend and internet access. The cache is local to the app installation; it is not synchronized to the backend or other devices. Users can inspect or clear it in the app. Obvious credential strings, email addresses, and phone-like values are excluded from caching. Similarity is lexical rather than embedding-based, so paraphrases with different vocabulary may not match.