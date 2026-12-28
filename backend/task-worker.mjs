export class TaskWorker {
  constructor({ tasks, getUser, getServer, listTools, executeTool, decryptPayload, encryptPayload, intervalMs = 1000 }) {
    this.tasks = tasks;
    this.getUser = getUser;
    this.getServer = getServer;
    this.listTools = listTools;
    this.executeTool = executeTool;
    this.decryptPayload = decryptPayload;
    this.encryptPayload = encryptPayload;
    this.intervalMs = intervalMs;
    this.timer = null;
    this.processing = false;
  }

  start() {
    if (this.timer) return;
    this.timer = setInterval(() => { void this.process(); }, this.intervalMs);
    void this.process();
  }

  stop() {
    if (this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
  }

  async process() {
    if (this.processing) return;
    this.processing = true;
    try {
      while (true) {
        const task = this.tasks.listQueued()[0];
        if (!task) break;
        await this.processTask(task);
      }
    } catch (error) {
      process.stderr.write("Task worker error: " + error.message + "\n");
    } finally {
      this.processing = false;
    }
  }

  async processTask(task) {
    try {
      const user = this.getUser(task.tenantId);
      if (!user) throw new Error("Task owner no longer exists");
      const server = this.getServer(task.serverId, user);
      this.tasks.start(task.id, task.tenantId);
      const args = this.decryptPayload(task.encryptedArguments);
      const tools = await this.listTools(server);
      if (!tools.some((tool) => tool.name === task.toolName)) {
        throw new Error("The approved tool is no longer available.");
      }
      const result = await this.executeTool(server, task.toolName, args);
      this.tasks.complete(task.id, task.tenantId, this.encryptPayload(result));
    } catch (error) {
      this.tasks.fail(task.id, task.tenantId, error.message);
    }
  }
}
