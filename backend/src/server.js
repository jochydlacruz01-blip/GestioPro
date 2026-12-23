import { initializeApp, applicationDefault, cert, getApps } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { Pool } from "pg";
import { createApp } from "./app.js";
import { createPlayPublisher } from "./play-api.js";
import { PurchaseOwnershipRepository } from "./repository.js";
import { createRtdnHandler } from "./rtdn.js";
import { loadPurchaseTokenKeyring } from "./token-crypto.js";
import { closeServerAndRepository, parsePort } from "./lifecycle.js";
import { postgresPoolOptions } from "./resource-limits.js";

function required(name) {
  const value = process.env[name];
  if (!value) throw new Error(`Missing required environment variable: ${name}`);
  return value;
}

function loadFirebaseAdmin() {
  if (getApps().length) return getAuth();
  const projectId = required("FIREBASE_PROJECT_ID");
  const encoded = process.env.FIREBASE_SERVICE_ACCOUNT_JSON_B64;
  const credential = encoded
    ? cert(JSON.parse(Buffer.from(encoded, "base64").toString("utf8")))
    : applicationDefault();
  initializeApp({ credential, projectId });
  return getAuth();
}

function loadPlayCredentials() {
  return JSON.parse(Buffer.from(required("GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_B64"), "base64").toString("utf8"));
}

const port = parsePort();
const pool = new Pool({
  connectionString: required("DATABASE_URL"),
  ssl: { rejectUnauthorized: true },
  ...postgresPoolOptions(process.env)
});
pool.on("error", (error) => {
  process.stderr.write(`PostgreSQL pool error: ${error?.code ?? "UNKNOWN"}\n`);
});
const encryptionKeyring = loadPurchaseTokenKeyring(process.env);
const repository = new PurchaseOwnershipRepository(pool, { encryptionKey: encryptionKeyring });
const firebaseAuth = loadFirebaseAdmin();
const publisher = createPlayPublisher({ credentials: loadPlayCredentials() });
const rtdnHandler = createRtdnHandler({ publisher, repository });
const trustedProxyCidrs = (process.env.TRUST_PROXY_CIDRS ?? "").split(",").map((value) => value.trim()).filter(Boolean);
const app = createApp({
  trustedProxyCidrs,
  firebaseAuth,
  publisher,
  repository,
  rtdnHandler,
  rtdnAuth: {
    audience: required("PUBSUB_PUSH_AUDIENCE"),
    serviceAccountEmail: required("PUBSUB_PUSH_SERVICE_ACCOUNT_EMAIL")
  }
});

const server = app.listen(port, "0.0.0.0", () => {
  process.stdout.write(`PrimordiaSyn billing verification service listening on port ${port}\n`);
});

let shuttingDown = false;
async function shutdown(signal) {
  if (shuttingDown) return;
  shuttingDown = true;
  process.stdout.write(`Received ${signal}; shutting down gracefully\n`);
  try {
    await closeServerAndRepository({ server, repository });
    process.exitCode = 0;
  } catch (error) {
    process.stderr.write(`Graceful shutdown failed: ${error?.message ?? "unknown error"}\n`);
    process.exitCode = 1;
  }
}
process.on("SIGTERM", () => { void shutdown("SIGTERM"); });
process.on("SIGINT", () => { void shutdown("SIGINT"); });
