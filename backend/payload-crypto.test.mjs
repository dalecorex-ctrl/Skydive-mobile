import test from "node:test";
import assert from "node:assert/strict";
import { encryptPayload, decryptPayload } from "./payload-crypto.mjs";

test("payload encryption round trips and rejects the wrong secret", () => {
  const value = { path: "README.md", nested: { b: 2, a: 1 } };
  const secret = "a".repeat(40);
  const encrypted = encryptPayload(value, secret);
  assert.deepEqual(decryptPayload(encrypted, secret), value);
  assert.throws(() => decryptPayload(encrypted, "b".repeat(40)));
});

test("tampered payloads are rejected", () => {
  const secret = "a".repeat(40);
  const parsed = JSON.parse(encryptPayload({ text: "hello" }, secret));
  parsed.data = (parsed.data[0] === "A" ? "B" : "A") + parsed.data.slice(1);
  assert.throws(() => decryptPayload(JSON.stringify(parsed), secret));
});
