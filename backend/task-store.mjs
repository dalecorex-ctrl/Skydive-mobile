import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";

export class TaskStore {
  constructor(filePath) {
    this.filePath = path.resolve(filePath);
    this.tasks = new Map();
    fs.mkdirSync(path.dirname(this.filePath), { recursive: true, mode: 0o700 });
    this.load();
  }

  load() {
    if (!fs.existsSync(this.filePath)) return;
    const lines = fs.readFileSync(this.filePath, "utf8").split("\n");
    for (let index = 0; index < lines.length; index++) {
      const line = lines[index].trim();
      if (!line) continue;
      let event;
      try {
        event = JSON.parse(line);
      } catch {
        throw new Error("Invalid task store entry at line " + (index + 1));
      }
      this.apply(event);
    }
    const now = new Date().toISOString();
    for (const task of [...this.tasks.values()]) {
      if (task.status !== "running") continue;
      this.append("task.interrupted", {
        ...task,
        status: "interrupted",
        error: "Backend restarted before task completion",
        updatedAt: now,
        completedAt: now
      });
    }
  }

  apply(event) {
    if (!event || !event.task || typeof event.task.id !== "string") {
      throw new Error("Invalid task store event");
    }
    this.tasks.set(event.task.id, event.task);
  }

  append(type, task) {
    const event = { type, task };
    fs.appendFileSync(this.filePath, JSON.stringify(event) + "\n", { encoding: "utf8", mode: 0o600 });
    this.tasks.set(task.id, task);
  }

  create({ tenantId, serverId, toolName, argumentDigest, encryptedArguments }) {
    const now = new Date().toISOString();
    const task = {
      id: crypto.randomUUID(),
      tenantId,
      serverId,
      toolName,
      argumentDigest,
      encryptedArguments,
      status: "approval_required",
      createdAt: now,
      updatedAt: now
    };
    this.append("task.created", task);
    return task;
  }

  get(id, tenantId) {
    const task = this.tasks.get(id);
    if (!task || (tenantId && task.tenantId !== tenantId)) return null;
    return task;
  }

  list(tenantId) {
    return [...this.tasks.values()]
      .filter((task) => !tenantId || task.tenantId === tenantId)
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
      .slice(0, 100);
  }

  listQueued() {
    return [...this.tasks.values()]
      .filter((task) => task.status === "queued")
      .sort((a, b) => a.createdAt.localeCompare(b.createdAt));
  }

  queue(id, tenantId) {
    const task = this.get(id, tenantId);
    if (!task) throw new Error("Task not found");
    if (task.status !== "approval_required") throw new Error("Task is not awaiting approval");
    const updated = { ...task, status: "queued", updatedAt: new Date().toISOString() };
    this.append("task.queued", updated);
    return updated;
  }

  start(id, tenantId) {
    const task = this.get(id, tenantId);
    if (!task) throw new Error("Task not found");
    if (task.status !== "queued") throw new Error("Task is not queued");
    const updated = { ...task, status: "running", updatedAt: new Date().toISOString() };
    this.append("task.started", updated);
    return updated;
  }

  complete(id, tenantId, encryptedResult) {
    const task = this.get(id, tenantId);
    if (!task) throw new Error("Task not found");
    if (task.status !== "running") throw new Error("Task is not running");
    const now = new Date().toISOString();
    const updated = { ...task, status: "completed", encryptedResult, updatedAt: now, completedAt: now };
    this.append("task.completed", updated);
    return updated;
  }

  fail(id, tenantId, error) {
    const task = this.get(id, tenantId);
    if (!task) throw new Error("Task not found");
    if (task.status !== "queued" && task.status !== "running") throw new Error("Task is not queued or running");
    const now = new Date().toISOString();
    const updated = {
      ...task,
      status: "failed",
      error: String(error || "Unknown error").slice(0, 500),
      updatedAt: now,
      completedAt: now
    };
    this.append("task.failed", updated);
    return updated;
  }
}
