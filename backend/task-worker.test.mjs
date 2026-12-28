import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { TaskStore } from "./task-store.mjs";
import { TaskWorker } from "./task-worker.mjs";

function tempStore(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skydive-task-worker-"));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return path.join(dir, "tasks.jsonl");
}

function createQueuedTask(store) {
  const task = store.create({
    tenantId: "tenant-a",
    serverId: "primary",
    toolName: "noop",
    argumentDigest: "abc123",
    encryptedArguments: "encrypted-args"
  });
  store.queue(task.id, "tenant-a");
  return task;
}

function workerFor(tasks, overrides = {}) {
  return new TaskWorker({
    tasks,
    getUser: () => ({ id: "tenant-a", username: "alice" }),
    getServer: () => ({ id: "primary" }),
    listTools: async () => [{ name: "noop" }],
    executeTool: async () => ({ ok: true }),
    decryptPayload: () => ({ path: "README.md" }),
    encryptPayload: () => "encrypted-result",
    intervalMs: 10000,
    ...overrides
  });
}

test("worker executes queued tasks after reload and stores encrypted results", async (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createQueuedTask(store);
  const reloaded = new TaskStore(file);
  const worker = workerFor(reloaded);
  await worker.process();
  const completed = reloaded.get(task.id, "tenant-a");
  assert.equal(completed.status, "completed");
  assert.equal(completed.encryptedResult, "encrypted-result");
  assert.equal(reloaded.listQueued().length, 0);
});

test("worker records execution failures", async (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createQueuedTask(store);
  const worker = workerFor(store, {
    executeTool: async () => { throw new Error("tool failed"); }
  });
  await worker.process();
  const failed = store.get(task.id, "tenant-a");
  assert.equal(failed.status, "failed");
  assert.equal(failed.error, "tool failed");
});

test("worker records missing tools", async (t) => {
  const file = tempStore(t);
  const store = new TaskStore(file);
  const task = createQueuedTask(store);
  const worker = workerFor(store, { listTools: async () => [] });
  await worker.process();
  const failed = store.get(task.id, "tenant-a");
  assert.equal(failed.status, "failed");
  assert.match(failed.error, /no longer available/);
});
