import test from "node:test";
import assert from "node:assert/strict";
import { issueApproval, verifyApproval, consumeApproval, validateTeacherQuestion } from "./server.mjs";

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
