import test from "node:test";
import assert from "node:assert/strict";
import { createServer } from "node:http";
import { createApp } from "../src/app.js";

async function request(app, headers = {}) {
  const server = createServer(app);
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const address = server.address();
  try {
    return await fetch(`http://127.0.0.1:${address.port}/v1/google-play/rtdn`, {
      method: "POST",
      headers: { "content-type": "application/json", ...headers },
      body: JSON.stringify({ message: { data: "eyJwYWNrYWdlTmFtZSI6ImNvbS5nZXN0aW9wcm8uYXBwIn0=" } })
    });
  } finally {
    await new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve()));
  }
}

test("RTDN endpoint rejects invalid push identity", async () => {
  const app = createApp({
    firebaseAuth: {},
    publisher: {},
    repository: {},
    rtdnHandler: async () => ({ processed: true }),
    rtdnAuth: { audience: "https://service.example/rtdn", serviceAccountEmail: "pubsub@example.iam.gserviceaccount.com" },
    verifyRtdnPush: async () => { const error = new Error("Pub/Sub push identity is not authorized."); error.code = "UNAUTHORIZED_PUSH"; throw error; }
  });
  const response = await request(app, { authorization: "Bearer invalid" });
  assert.equal(response.status, 401);
  assert.equal((await response.json()).code, "UNAUTHORIZED_PUSH");
});

test("RTDN endpoint acknowledges successfully processed notifications", async () => {
  const app = createApp({
    firebaseAuth: {},
    publisher: {},
    repository: {},
    rtdnHandler: async () => ({ processed: true, entitlement: "EXPIRED" }),
    rtdnAuth: { audience: "https://service.example/rtdn", serviceAccountEmail: "pubsub@example.iam.gserviceaccount.com" },
    verifyRtdnPush: async (_request, auth) => assert.equal(auth.audience, "https://service.example/rtdn")
  });
  const response = await request(app, { authorization: "Bearer valid" });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).result.entitlement, "EXPIRED");
});

test("RTDN endpoint returns retryable status when processing fails", async () => {
  const app = createApp({
    firebaseAuth: {},
    publisher: {},
    repository: {},
    rtdnHandler: async () => { throw new Error("temporary database failure"); },
    rtdnAuth: { audience: "https://service.example/rtdn", serviceAccountEmail: "pubsub@example.iam.gserviceaccount.com" },
    verifyRtdnPush: async () => ({ email: "pubsub@example.iam.gserviceaccount.com" })
  });
  const response = await request(app, { authorization: "Bearer valid" });
  assert.equal(response.status, 503);
});

test("RTDN endpoint rejects malformed decoded notification without retrying", async () => {
  const app = createApp({
    firebaseAuth: {},
    publisher: {},
    repository: {},
    rtdnHandler: async () => { const error = new Error("Invalid Pub/Sub JSON payload."); error.code = "INVALID_RTDN"; throw error; },
    rtdnAuth: { audience: "https://service.example/rtdn", serviceAccountEmail: "pubsub@example.iam.gserviceaccount.com" },
    verifyRtdnPush: async () => ({ email: "pubsub@example.iam.gserviceaccount.com" })
  });
  const response = await request(app, { authorization: "Bearer valid" });
  assert.equal(response.status, 400);
  assert.equal((await response.json()).code, "INVALID_NOTIFICATION");
});

test("RTDN endpoint classifies INVALID_RTDN by code even when message text changes", async () => {
  const app = createApp({
    firebaseAuth: {},
    publisher: {},
    repository: {},
    rtdnHandler: async () => { const error = new Error("opaque validation failure"); error.code = "INVALID_RTDN"; throw error; },
    rtdnAuth: { audience: "https://service.example/rtdn", serviceAccountEmail: "pubsub@example.iam.gserviceaccount.com" },
    verifyRtdnPush: async () => ({ email: "pubsub@example.iam.gserviceaccount.com" })
  });
  const response = await request(app, { authorization: "Bearer valid" });
  assert.equal(response.status, 400);
  assert.equal((await response.json()).code, "INVALID_NOTIFICATION");
});
