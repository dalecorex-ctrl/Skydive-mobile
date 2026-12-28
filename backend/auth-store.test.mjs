import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { AuthStore } from "./auth-store.mjs";

function tempAuthStore(t, options) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "skydive-auth-store-"));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return { file: path.join(dir, "auth.json"), options };
}

test("registration and login create persistent sessions", (t) => {
  const { file } = tempAuthStore(t);
  const store = new AuthStore(file);
  const registered = store.register("Alice", "correct horse battery staple");
  assert.equal(registered.user.username, "alice");
  assert.equal(registered.user.passwordHash, undefined);
  assert.ok(registered.sessionToken);
  assert.equal(store.authenticate(registered.sessionToken).user.id, registered.user.id);
  const reloaded = new AuthStore(file);
  assert.equal(reloaded.authenticate(registered.sessionToken).user.username, "alice");
  const login = reloaded.login("alice", "correct horse battery staple");
  assert.ok(login.sessionToken);
  assert.throws(() => reloaded.login("alice", "wrong password"), /Invalid username or password/);
  const state = JSON.parse(fs.readFileSync(file, "utf8"));
  assert.ok(state.users[0].passwordHash.startsWith("scrypt$"));
  assert.ok(!JSON.stringify(state).includes(registered.sessionToken));
});

test("duplicate usernames and weak passwords are rejected", (t) => {
  const { file } = tempAuthStore(t);
  const store = new AuthStore(file);
  store.register("alice", "correct horse battery staple");
  assert.throws(() => store.register("alice", "another strong password"), /already exists/);
  assert.throws(() => store.register("x", "correct horse battery staple"), /username/);
  assert.throws(() => store.register("bob", "short"), /password/);
});

test("logout revokes the session", (t) => {
  const { file } = tempAuthStore(t);
  const store = new AuthStore(file);
  const registered = store.register("alice", "correct horse battery staple");
  assert.ok(store.authenticate(registered.sessionToken));
  assert.equal(store.revoke(registered.sessionToken), true);
  assert.equal(store.authenticate(registered.sessionToken), null);
});

test("expired sessions are rejected", async (t) => {
  const { file } = tempAuthStore(t);
  const store = new AuthStore(file, { sessionTtlMs: 1 });
  const registered = store.register("alice", "correct horse battery staple");
  await new Promise((resolve) => setTimeout(resolve, 10));
  assert.equal(store.authenticate(registered.sessionToken), null);
});
