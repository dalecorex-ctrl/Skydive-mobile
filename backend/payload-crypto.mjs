import crypto from "node:crypto";

function encryptionKey(secret) {
  return Buffer.from(crypto.hkdfSync(
    "sha256",
    String(secret),
    "skydive-payload-salt-v1",
    "task-payload-encryption",
    32
  ));
}

export function encryptPayload(value, secret) {
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", encryptionKey(secret), iv);
  const data = Buffer.concat([cipher.update(JSON.stringify(value), "utf8"), cipher.final()]);
  return JSON.stringify({
    iv: iv.toString("base64url"),
    tag: cipher.getAuthTag().toString("base64url"),
    data: data.toString("base64url")
  });
}

export function decryptPayload(payload, secret) {
  const parsed = typeof payload === "string" ? JSON.parse(payload) : payload;
  const decipher = crypto.createDecipheriv(
    "aes-256-gcm",
    encryptionKey(secret),
    Buffer.from(parsed.iv, "base64url")
  );
  decipher.setAuthTag(Buffer.from(parsed.tag, "base64url"));
  const decrypted = Buffer.concat([
    decipher.update(Buffer.from(parsed.data, "base64url")),
    decipher.final()
  ]).toString("utf8");
  return JSON.parse(decrypted);
}
