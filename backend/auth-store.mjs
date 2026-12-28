import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";

const SCRYPT_OPTIONS = { N: 16384, r: 8, p: 1 };
const KEY_LENGTH = 64;
const DEFAULT_SESSION_TTL_MS = 7 * 24 * 60 * 60 * 1000;

function httpError(status, message) {
  return Object.assign(new Error(message), { status });
}

function normalizeUsername(value) {
  const username = String(value || "").trim().toLowerCase();
  if (!/^[a-z0-9._-]{3,64}$/.test(username)) {
    throw httpError(400, "username must be 3–64 characters using letters, numbers, dot, underscore, or hyphen");
  }
  return username;
}

function validatePassword(value) {
  const password = String(value || "");
  if (password.length < 12 || password.length > 1024) {
    throw httpError(400, "password must be 12–1024 characters");
  }
  return password;
}

function hashPassword(password) {
  const salt = crypto.randomBytes(16);
  const hash = crypto.scryptSync(password, salt, KEY_LENGTH, SCRYPT_OPTIONS);
  return "scrypt$" + salt.toString("base64url") + "$" + hash.toString("base64url");
}

function verifyPassword(password, encoded) {
  if (typeof password !== "string" || password.length === 0 || password.length > 1024) return false;
  try {
    const [scheme, salt, expected] = String(encoded || "").split("$");
    if (scheme !== "scrypt" || !salt || !expected) return false;
    const actual = crypto.scryptSync(password, Buffer.from(salt, "base64url"), KEY_LENGTH, SCRYPT_OPTIONS);
    const expectedBuffer = Buffer.from(expected, "base64url");
    return actual.length === expectedBuffer.length && crypto.timingSafeEqual(actual, expectedBuffer);
  } catch {
    return false;
  }
}

function hashToken(token) {
  return crypto.createHash("sha256").update(token).digest("hex");
}

function publicUser(user) {
  return { id: user.id, username: user.username, createdAt: user.createdAt };
}

export class AuthStore {
  constructor(filePath, { sessionTtlMs = DEFAULT_SESSION_TTL_MS } = {}) {
    this.filePath = path.resolve(filePath);
    this.sessionTtlMs = sessionTtlMs;
    this.users = new Map();
    this.usersByUsername = new Map();
    this.sessions = new Map();
    fs.mkdirSync(path.dirname(this.filePath), { recursive: true, mode: 0o700 });
    this.load();
  }

  load() {
    if (!fs.existsSync(this.filePath)) return;
    let state;
    try {
      state = JSON.parse(fs.readFileSync(this.filePath, "utf8"));
    } catch {
      throw new Error("Invalid authentication store");
    }
    if (!state || !Array.isArray(state.users) || !Array.isArray(state.sessions)) {
      throw new Error("Invalid authentication store");
    }
    for (const user of state.users) {
      this.users.set(user.id, user);
      this.usersByUsername.set(user.username, user);
    }
    for (const session of state.sessions) this.sessions.set(session.tokenHash, session);
    this.pruneSessions();
  }

  save() {
    this.pruneSessions();
    const state = { users: [...this.users.values()], sessions: [...this.sessions.values()] };
    const temporary = this.filePath + ".tmp";
    fs.writeFileSync(temporary, JSON.stringify(state, null, 2) + "\n", { encoding: "utf8", mode: 0o600 });
    fs.renameSync(temporary, this.filePath);
  }

  pruneSessions() {
    const now = Date.now();
    for (const [hash, session] of this.sessions) {
      if (new Date(session.expiresAt).getTime() <= now) this.sessions.delete(hash);
    }
  }

  createSession(user) {
    const token = crypto.randomBytes(32).toString("base64url");
    const now = Date.now();
    const session = {
      tokenHash: hashToken(token),
      userId: user.id,
      createdAt: new Date(now).toISOString(),
      expiresAt: new Date(now + this.sessionTtlMs).toISOString()
    };
    this.sessions.set(session.tokenHash, session);
    return { token, expiresAt: session.expiresAt };
  }

  register(usernameValue, passwordValue) {
    const username = normalizeUsername(usernameValue);
    const password = validatePassword(passwordValue);
    if (this.usersByUsername.has(username)) throw httpError(409, "Username already exists");
    const user = {
      id: crypto.randomUUID(),
      username,
      passwordHash: hashPassword(password),
      createdAt: new Date().toISOString()
    };
    this.users.set(user.id, user);
    this.usersByUsername.set(username, user);
    const session = this.createSession(user);
    this.save();
    return { user: publicUser(user), sessionToken: session.token, expiresAt: session.expiresAt };
  }

  login(usernameValue, passwordValue) {
    const username = normalizeUsername(usernameValue);
    const password = String(passwordValue || "");
    const user = this.usersByUsername.get(username);
    if (!user || !verifyPassword(password, user.passwordHash)) {
      throw httpError(401, "Invalid username or password");
    }
    const session = this.createSession(user);
    this.save();
    return { user: publicUser(user), sessionToken: session.token, expiresAt: session.expiresAt };
  }

  getUser(id) {
    const user = this.users.get(id);
    return user ? publicUser(user) : null;
  }

  authenticate(token) {
    if (typeof token !== "string" || token.length < 32 || token.length > 8192) return null;
    const tokenHash = hashToken(token);
    const session = this.sessions.get(tokenHash);
    if (!session) return null;
    if (new Date(session.expiresAt).getTime() <= Date.now()) {
      this.sessions.delete(tokenHash);
      this.save();
      return null;
    }
    const user = this.users.get(session.userId);
    if (!user) {
      this.sessions.delete(tokenHash);
      this.save();
      return null;
    }
    return { user: publicUser(user), tokenHash, expiresAt: session.expiresAt };
  }

  revoke(token) {
    if (typeof token !== "string") return false;
    const revoked = this.sessions.delete(hashToken(token));
    if (revoked) this.save();
    return revoked;
  }
}
