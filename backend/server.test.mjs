import test from "node:test";
import assert from "node:assert/strict";
import { issueApproval, verifyApproval, consumeApproval, validateTeacherQuestion, createServer } from "./server.mjs";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";

test("approval token verifies only with its signing secret", () => {
  const token = issueApproval({ serverId: "primary", toolName: "read_file", arguments: { path: "README.md" } }, "a".repeat(40), 1000);
  const value = verifyApproval(token, "a".repeat(40), 1001);
  assert.equal(value.serverId, "primary");
  assert.equal(value.toolName, "read_file");
  assert.deepEqual(value.arguments, { path: "README.md" });
  assert.equal(verifyApproval(token, "b".repeat(40), 1001), null);
});
test("approval token expires", () => {
  const token = issueApproval({ serverId: "primary", toolName: "noop", arguments: {} }, "a".repeat(40), 1000);
  assert.equal(verifyApproval(token, "a".repeat(40), 400_000), null);
});
test("tampered approval token is rejected", () => {
  const token = issueApproval({ serverId: "primary", toolName: "noop", arguments: {} }, "a".repeat(40), 1000);
  assert.equal(verifyApproval(token + "x", "a".repeat(40), 1001), null);
});

test("approval token can be consumed only once", () => {
  const token = issueApproval({ serverId: "primary", toolName: "send_message", arguments: { text: "hello" } }, "c".repeat(40), 1000);
  assert.ok(consumeApproval(token, "c".repeat(40), 1001));
  assert.equal(consumeApproval(token, "c".repeat(40), 1002), null);
});

test("teacher question validation trims valid questions", () => {
  assert.equal(validateTeacherQuestion("  Explain photosynthesis  "), "Explain photosynthesis");
});
test("teacher question validation rejects empty and oversized questions", () => {
  assert.throws(() => validateTeacherQuestion("   "), /question must be/);
  assert.throws(() => validateTeacherQuestion("x".repeat(4001)), /question must be/);
});

test("session authentication and tenant scoping protect backend routes", async (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skydive-server-test-"));
  const previous = {
    SKYDIVE_APPROVAL_SECRET: process.env.SKYDIVE_APPROVAL_SECRET,
    TASK_STORE_PATH: process.env.TASK_STORE_PATH,
    AUTH_STORE_PATH: process.env.AUTH_STORE_PATH,
    SESSION_TTL_MS: process.env.SESSION_TTL_MS,
    MCP_SERVERS: process.env.MCP_SERVERS
  };
  t.after(() => {
    for (const [key, value] of Object.entries(previous)) {
      if (value === undefined) delete process.env[key];
      else process.env[key] = value;
    }
    fs.rmSync(dir, { recursive: true, force: true });
  });
  process.env.SKYDIVE_APPROVAL_SECRET = "b".repeat(40);
  process.env.TASK_STORE_PATH = path.join(dir, "tasks.jsonl");
  process.env.AUTH_STORE_PATH = path.join(dir, "auth.json");
  process.env.SESSION_TTL_MS = "604800000";
  process.env.MCP_SERVERS = JSON.stringify([
    { id: "primary", url: "https://primary.example/mcp", tenants: ["alice"] },
    { id: "secondary", url: "https://secondary.example/mcp", tenants: ["bob"] }
  ]);
  const server = createServer();
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  t.after(() => new Promise((resolve) => {
    server.close(resolve);
    server.closeAllConnections();
  }));
  const base = "http://127.0.0.1:" + server.address().port;
  const post = (route, body, token) => fetch(base + route, {
    method: "POST",
    headers: { "content-type": "application/json", ...(token ? { authorization: "Bearer " + token } : {}) },
    body: JSON.stringify(body)
  });
  const get = (route, token) => fetch(base + route, {
    headers: token ? { authorization: "Bearer " + token } : {}
  });
  assert.equal((await get("/v1/tasks")).status, 401);
  const aliceRegistration = await post("/v1/auth/register", { username: "alice", password: "correct horse battery staple" });
  assert.equal(aliceRegistration.status, 201);
  const alice = await aliceRegistration.json();
  assert.ok(alice.sessionToken);
  const aliceTasks = await get("/v1/tasks", alice.sessionToken);
  assert.equal(aliceTasks.status, 200);
  assert.deepEqual(await aliceTasks.json(), { tasks: [] });
  const aliceServers = await get("/v1/servers", alice.sessionToken);
  assert.deepEqual(await aliceServers.json(), { servers: [{ id: "primary" }] });
  const bobRegistration = await post("/v1/auth/register", { username: "bob", password: "another strong password" });
  assert.equal(bobRegistration.status, 201);
  const bob = await bobRegistration.json();
  const bobServers = await get("/v1/servers", bob.sessionToken);
  assert.deepEqual(await bobServers.json(), { servers: [{ id: "secondary" }] });
  const logout = await post("/v1/auth/logout", {}, alice.sessionToken);
  assert.equal(logout.status, 200);
  assert.equal((await get("/v1/tasks", alice.sessionToken)).status, 401);
});
