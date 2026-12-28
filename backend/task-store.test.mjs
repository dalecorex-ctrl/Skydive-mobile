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

function createTask(store, tenantId = "tenant-a") {
  return store.create({
    tenantId,
    serverId: "primary",
    toolName: "noop",
    argumentDigest: "abc123",
    encryptedArguments: "encrypted-args"
  });
}

function queueAndStart(store, task, tenantId = "tenant-a") {
  store.queue(task.id, tenantId);
  return store.start(task.id, tenantId);
}

test("task state and encrypted results persist across restarts", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createTask(store);
  assert.equal(task.status, "approval_required");
  queueAndStart(store, task);
  store.complete(task.id, "tenant-a", "encrypted-result");
  const reloaded = new TaskStore(file);
  assert.equal(reloaded.get(task.id, "tenant-a").status, "completed");
  assert.equal(reloaded.get(task.id, "tenant-a").encryptedResult, "encrypted-result");
  assert.equal(reloaded.list("tenant-a").length, 1);
});

test("failed tasks retain an audit error", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createTask(store);
  queueAndStart(store, task);
  const failed = store.fail(task.id, "tenant-a", "tool failed");
  assert.equal(failed.status, "failed");
  assert.equal(failed.error, "tool failed");
  assert.equal(new TaskStore(file).get(task.id, "tenant-a").status, "failed");
});

test("queued tasks survive restart", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createTask(store);
  store.queue(task.id, "tenant-a");
  const reloaded = new TaskStore(file);
  assert.equal(reloaded.get(task.id, "tenant-a").status, "queued");
  assert.equal(reloaded.listQueued().length, 1);
});

test("running tasks are marked interrupted after restart", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createTask(store);
  queueAndStart(store, task);
  const reloaded = new TaskStore(file);
  assert.equal(reloaded.get(task.id, "tenant-a").status, "interrupted");
  assert.match(reloaded.get(task.id, "tenant-a").error, /restarted/);
});

test("invalid task transitions are rejected", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createTask(store);
  assert.throws(() => store.start(task.id, "tenant-a"), /not queued/);
  assert.throws(() => store.complete(task.id, "tenant-a"), /not running/);
  assert.throws(() => store.start("missing", "tenant-a"), /not found/);
});

test("cross-tenant task access is rejected", (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createTask(store, "tenant-a");
  assert.equal(store.get(task.id, "tenant-b"), null);
  assert.equal(store.list("tenant-b").length, 0);
  assert.throws(() => store.queue(task.id, "tenant-b"), /not found/);
  assert.throws(() => store.start(task.id, "tenant-b"), /not found/);
  assert.equal(store.get(task.id, "tenant-a").status, "approval_required");
});
