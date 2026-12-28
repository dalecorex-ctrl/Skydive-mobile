# SkyDive Agent Backend

Node.js 20+ reference service. It keeps the model provider key and MCP server credentials off the Android device.

## Configure

1. Copy `.env.example` to `.env` and populate secrets in your server's secret manager (do not commit `.env`).
2. Set `SKYDIVE_APPROVAL_SECRET` to a random value of at least 32 characters.
3. Set `OPENAI_API_KEY`, model, and the MCP server allowlist. Each configured endpoint must use HTTPS. Optional `tenants` on an MCP server entry restricts access to usernames or user IDs; omit `tenants` for a shared server.
4. Run behind a TLS reverse proxy. Bind to loopback unless your deployment platform provides a private network.
5. Run `npm test`, then `npm start`.

`AUTH_STORE_PATH` controls the persistent user/session file. It defaults to `./data/auth.json`. `TASK_STORE_PATH` controls the append-only task audit file. It defaults to `./data/tasks.jsonl`. `SESSION_TTL_MS` controls session lifetime and defaults to 604800000 milliseconds (7 days). Both data files must be on persistent writable storage.

## Authentication

- `POST /v1/auth/register`: body `{"username":"alice","password":"..."}`. Creates a user and returns `user`, `sessionToken`, and `expiresAt`.
- `POST /v1/auth/login`: same body. Returns a new session.
- `POST /v1/auth/logout`: requires the current session bearer token and revokes it.
- `GET /v1/auth/me`: returns the current user.

Passwords are hashed with scrypt. Session tokens are random and stored only as SHA-256 hashes. Use the returned `sessionToken` as `Authorization: Bearer <sessionToken>` for other routes. The previous shared `SKYDIVE_API_TOKEN` is no longer accepted.

## API

All routes except `GET /health` and the register/login endpoints require a valid session bearer token.

- `GET /health`: liveness only.
- `GET /v1/servers`: returns MCP server IDs available to the current user. `POST /v1/servers` remains supported.
- `POST /v1/teach`: body `{"question":"..."}`. Calls the configured teacher model and returns a self-contained answer and model name. The Android app stores eligible answers in its private local SQLite cache so they can be retrieved later without a network connection.
- `POST /v1/plan`: body `{"serverId":"primary","instruction":"..."}`. The model may return a plain message or one proposed MCP tool call. A tool call returns a `taskId` and a five-minute, HMAC-signed approval token bound to that task. Nothing executes during planning.
- `POST /v1/execute`: requires the exact `serverId`, `toolName`, `arguments`, and `approvalToken` returned by planning. The backend rechecks task ownership and server access, queues the action, and returns HTTP 202 with `taskId` and `status: queued`. A background worker executes it and records completion or failure.
- `GET /v1/tasks`: returns the 100 most recent tasks for the current user.
- `GET /v1/tasks/:id`: returns one task only if it belongs to the current user. Completed tasks include the decrypted result for the owning user; encrypted arguments and results are not exposed.

## Security boundaries

The approval token binds the exact proposed action and task and expires after five minutes. Execution also requires the owning user's session. It is not a replacement for device pairing or production authorization. Users, sessions, tasks, and task transitions are stored in file-backed reference stores. This is not a production database. Task arguments and results are encrypted at rest with AES-256-GCM using a key derived from `SKYDIVE_APPROVAL_SECRET`. Before public deployment, add hardened user/session storage, audit retention, secret rotation, per-user quotas, and operational monitoring.

Task and MCP server access are tenant-scoped. A user cannot list or execute another user's tasks. MCP server entries with `tenants` are visible only to listed usernames or user IDs; entries without `tenants` remain shared reference servers.

The MCP integration currently supports Streamable HTTP over HTTPS and one tool action per plan. Queued backend MCP actions survive backend restart; running actions are marked interrupted rather than automatically resumed. The worker runs in one backend process and is not a remote computer worker queue. It does not implement multi-step autonomous loops, worker pairing, browser automation, screenshots, or guaranteed remote cancellation. Tool results are returned to the owning user and should be treated as untrusted data.

## Offline teacher-answer cache

The Android app checks its private SQLite answer cache before contacting the backend. It stores up to 300 teacher-generated answers for up to 180 days, uses normalized question matching plus conservative token-overlap scoring, and never stores MCP tool calls or executes cached text. A cache miss requires the configured backend and internet access. The cache is local to the app installation; it is not synchronized to the backend or other devices. Users can inspect or clear it in the app. Obvious credential strings, email addresses, and phone-like values are excluded from caching. Similarity is lexical rather than embedding-based, so paraphrases with different vocabulary may not match.
