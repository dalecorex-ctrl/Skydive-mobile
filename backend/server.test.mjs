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

test("task history routes require authentication", async (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skydive-server-test-"));
  const previous = {
    SKYDIVE_API_TOKEN: process.env.SKYDIVE_API_TOKEN,
    SKYDIVE_APPROVAL_SECRET: process.env.SKYDIVE_APPROVAL_SECRET,
    TASK_STORE_PATH: process.env.TASK_STORE_PATH
  };
  t.after(() => {
    for (const [key, value] of Object.entries(previous)) {
      if (value === undefined) delete process.env[key];
      else process.env[key] = value;
    }
    fs.rmSync(dir, { recursive: true, force: true });
  });
  process.env.SKYDIVE_API_TOKEN = "a".repeat(40);
  process.env.SKYDIVE_APPROVAL_SECRET = "b".repeat(40);
  process.env.TASK_STORE_PATH = path.join(dir, "tasks.jsonl");
  const server = createServer();
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  t.after(() => new Promise((resolve) => {
    server.close(resolve);
    server.closeAllConnections();
  }));
  const base = "http://127.0.0.1:" + server.address().port;
  const unauthorized = await fetch(base + "/v1/tasks");
  assert.equal(unauthorized.status, 401);
  const response = await fetch(base + "/v1/tasks", {
    headers: { authorization: "Bearer " + "a".repeat(40) }
  });
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { tasks: [] });
});
