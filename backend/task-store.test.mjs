import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { TaskStore } from "./task-store.mjs";

function tempStore(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skydive-task-store-"));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return path.join(dir, "tasks.jsonl");
}

test("task state persists across restarts", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = store.create({ serverId: "primary", toolName: "noop", argumentDigest: "abc123" });
  assert.equal(task.status, "approval_required");
  store.start(task.id);
  store.complete(task.id);
  const reloaded = new TaskStore(file);
  assert.equal(reloaded.get(task.id).status, "completed");
  assert.equal(reloaded.get(task.id).argumentDigest, "abc123");
  assert.equal(reloaded.list().length, 1);
});

test("failed tasks retain an audit error", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = store.create({ serverId: "primary", toolName: "noop", argumentDigest: "abc123" });
  store.start(task.id);
  const failed = store.fail(task.id, "tool failed");
  assert.equal(failed.status, "failed");
  assert.equal(failed.error, "tool failed");
  assert.equal(new TaskStore(file).get(task.id).status, "failed");
});

test("running tasks are marked interrupted after restart", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = store.create({ serverId: "primary", toolName: "noop", argumentDigest: "abc123" });
  store.start(task.id);
  const reloaded = new TaskStore(file);
  assert.equal(reloaded.get(task.id).status, "interrupted");
  assert.match(reloaded.get(task.id).error, /restarted/);
});

test("invalid task transitions are rejected", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = store.create({ serverId: "primary", toolName: "noop", argumentDigest: "abc123" });
  assert.throws(() => store.complete(task.id), /not running/);
  assert.throws(() => store.start("missing"), /not found/);
});
