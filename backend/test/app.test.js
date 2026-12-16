import test from "node:test";
import assert from "node:assert/strict";
import { createServer } from "node:http";
import { createApp } from "../src/app.js";

async function withServer(app, run) {
  const server = createServer(app);
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const address = server.address();
  try {
    await run(`http://127.0.0.1:${address.port}`);
  } finally {
    await new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve()));
  }
}

function fixture({ owned = true, linkedPurchaseToken = null, acknowledgementPending = false, databaseReady = true, ipRateAllowed = true, uidRateAllowed = true, rateLimitUnavailable = false, trustedProxyCidrs = [] } = {}) {
  const calls = { uid: null, token: null, linkedToken: null, claims: 0, acknowledgements: 0, authChecks: 0, rateLimits: [] };
  const firebaseAuth = {
    async verifyIdToken(token, checkRevoked) {
      calls.authChecks += 1;
      assert.equal(token, "valid-firebase-id-token");
      assert.equal(checkRevoked, true);
      return { uid: "verified-user-123" };
    }
  };
  const publisher = {
    purchases: {
      subscriptionsv2: {
        async get({ packageName, token }) {
          assert.equal(packageName, "com.gestiopro.app");
          calls.token = token;
          return {
            data: {
              ...(linkedPurchaseToken ? { linkedPurchaseToken } : {}),
              subscriptionState: "SUBSCRIPTION_STATE_ACTIVE",
              acknowledgementState: acknowledgementPending ? "ACKNOWLEDGEMENT_STATE_PENDING" : "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
              lineItems: [{
                productId: "primordiasyn_subscription",
                expiryTime: "2027-01-15T12:00:00.000Z",
                autoRenewingPlan: { autoRenewEnabled: true }
              }]
            }
          };
        }
      },
      subscriptions: {
        async acknowledge() { calls.acknowledgements += 1; }
      }
    }
  };
  const repository = {
    async checkConnection() {
      if (!databaseReady) throw new Error("database unavailable");
      return true;
    },
    async consumeRateLimit(key, limit, windowSeconds) {
      calls.rateLimits.push({ key, limit, windowSeconds });
      if (rateLimitUnavailable) throw new Error("rate limit store unavailable");
      return { allowed: key.startsWith("verify:ip:") ? ipRateAllowed : uidRateAllowed, remaining: 0, resetAt: Date.now() + 60000 };
    },
    async claimOrUpdate(input) {
      calls.uid = input.firebaseUid;
      calls.linkedToken = input.linkedPurchaseToken;
      calls.claims += 1;
      return owned;
    }
  };
  return {
    app: createApp({ firebaseAuth, publisher, repository, trustedProxyCidrs, clock: () => new Date("2026-12-15T12:00:00.000Z") }),
    calls
  };
}

test("verification requires a Firebase bearer token", async () => {
  const { app } = fixture();
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ purchaseToken: "play-token" })
    });
    assert.equal(response.status, 401);
    assert.equal((await response.json()).code, "UNAUTHENTICATED");
  });
});

test("request rejects client-supplied account or product fields", async () => {
  const { app } = fixture();
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: {
        authorization: "Bearer valid-firebase-id-token",
        "content-type": "application/json"
      },
      body: JSON.stringify({ purchaseToken: "play-token", firebaseUid: "attacker", productId: "other" })
    });
    assert.equal(response.status, 400);
    assert.equal((await response.json()).code, "INVALID_REQUEST");
  });
});

test("invalid verification payload is rejected before Firebase token verification", async () => {
  const { app, calls } = fixture();
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: {
        authorization: "Bearer valid-firebase-id-token",
        "content-type": "application/json"
      },
      body: JSON.stringify({ purchaseToken: "valid-token", unexpected: "field" })
    });
    assert.equal(response.status, 400);
    assert.equal((await response.json()).code, "INVALID_REQUEST");
    assert.equal(calls.authChecks, 0);
    assert.equal(calls.claims, 0);
  });
});

test("verified purchase is associated with the UID from Firebase, not request data", async () => {
  const { app, calls } = fixture();
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: {
        authorization: "Bearer valid-firebase-id-token",
        "content-type": "application/json"
      },
      body: JSON.stringify({ purchaseToken: "sensitive-play-token" })
    });
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(body.entitlement, "ACTIVE");
    assert.equal(body.readOnlyMode, false);
    assert.equal(calls.uid, "verified-user-123");
    assert.equal(calls.token, "sensitive-play-token");
    assert.equal(calls.claims, 1);
  });
});

test("purchase ownership conflict does not grant entitlement", async () => {
  const { app } = fixture({ owned: false });
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: {
        authorization: "Bearer valid-firebase-id-token",
        "content-type": "application/json"
      },
      body: JSON.stringify({ purchaseToken: "already-owned-token" })
    });
    assert.equal(response.status, 403);
    assert.equal((await response.json()).code, "PURCHASE_OWNED_BY_OTHER_ACCOUNT");
  });
});


test("verified replacement purchase passes Google's linked token into ownership checks", async () => {
  const { app, calls } = fixture({ linkedPurchaseToken: "previous-google-play-token" });
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: {
        authorization: "Bearer valid-firebase-id-token",
        "content-type": "application/json"
      },
      body: JSON.stringify({ purchaseToken: "replacement-google-play-token" })
    });
    assert.equal(response.status, 200);
    assert.equal(calls.linkedToken, "previous-google-play-token");
  });
});

test("purchase ownership conflict is rejected before acknowledgement", async () => {
  const { app, calls } = fixture({ owned: false, acknowledgementPending: true });
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: {
        authorization: "Bearer valid-firebase-id-token",
        "content-type": "application/json"
      },
      body: JSON.stringify({ purchaseToken: "already-owned-token" })
    });
    assert.equal(response.status, 403);
    assert.equal(calls.acknowledgements, 0);
  });
});

test("readiness probe reports database availability without changing liveness", async () => {
  const ready = fixture();
  await withServer(ready.app, async (base) => {
    const health = await fetch(`${base}/healthz`);
    const readiness = await fetch(`${base}/readyz`);
    assert.equal(health.status, 200);
    assert.equal(readiness.status, 200);
    assert.equal((await readiness.json()).status, "ready");
  });

  const unavailable = fixture({ databaseReady: false });
  await withServer(unavailable.app, async (base) => {
    const health = await fetch(`${base}/healthz`);
    const readiness = await fetch(`${base}/readyz`);
    assert.equal(health.status, 200);
    assert.equal(readiness.status, 503);
    assert.deepEqual(await readiness.json(), { status: "not_ready", dependency: "database" });
  });
});


test("oversized JSON bodies are rejected with HTTP 413 before route handling", async () => {
  const { app, calls } = fixture();
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: {
        authorization: "Bearer valid-firebase-id-token",
        "content-type": "application/json"
      },
      body: JSON.stringify({ purchaseToken: "x".repeat(70 * 1024) })
    });
    assert.equal(response.status, 413);
    assert.equal((await response.json()).code, "PAYLOAD_TOO_LARGE");
    assert.equal(calls.claims, 0);
  });
});

test("IP rate limit rejects abusive verification traffic before Firebase work", async () => {
  const { app, calls } = fixture({ ipRateAllowed: false });
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: { authorization: "Bearer valid-firebase-id-token", "content-type": "application/json" },
      body: JSON.stringify({ purchaseToken: "play-token" })
    });
    assert.equal(response.status, 429);
    assert.equal((await response.json()).scope, "ip");
    assert.ok(Number(response.headers.get("retry-after")) >= 1);
    assert.equal(calls.authChecks, 0);
    assert.equal(calls.rateLimits[0].limit, 60);
  });
});

test("Firebase UID rate limit rejects repeated verification before Google Play calls", async () => {
  const { app, calls } = fixture({ uidRateAllowed: false });
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: { authorization: "Bearer valid-firebase-id-token", "content-type": "application/json" },
      body: JSON.stringify({ purchaseToken: "play-token" })
    });
    assert.equal(response.status, 429);
    assert.equal((await response.json()).scope, "account");
    assert.equal(calls.authChecks, 1);
    assert.equal(calls.token, null);
    assert.equal(calls.claims, 0);
    assert.equal(calls.rateLimits[1].limit, 10);
  });
});

test("verification fails closed when the shared rate limit store is unavailable", async () => {
  const { app, calls } = fixture({ rateLimitUnavailable: true });
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: { authorization: "Bearer valid-firebase-id-token", "content-type": "application/json" },
      body: JSON.stringify({ purchaseToken: "play-token" })
    });
    assert.equal(response.status, 503);
    assert.equal((await response.json()).code, "RATE_LIMIT_UNAVAILABLE");
    assert.equal(calls.authChecks, 0);
  });
});


test("untrusted X-Forwarded-For cannot spoof the IP rate-limit identity", async () => {
  const { app, calls } = fixture();
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: { authorization: "Bearer valid-firebase-id-token", "content-type": "application/json", "x-forwarded-for": "198.51.100.77" },
      body: JSON.stringify({ purchaseToken: "play-token" })
    });
    assert.equal(response.status, 200);
    assert.match(calls.rateLimits[0].key, /127\\.0\\.0\\.1/);
    assert.doesNotMatch(calls.rateLimits[0].key, /198\\.51\\.100\\.77/);
  });
});

test("configured trusted proxy CIDR supplies the forwarded client IP to rate limiting", async () => {
  const { app, calls } = fixture({ trustedProxyCidrs: ["127.0.0.1/32"] });
  await withServer(app, async (base) => {
    const response = await fetch(`${base}/v1/google-play/subscriptions/verify`, {
      method: "POST",
      headers: { authorization: "Bearer valid-firebase-id-token", "content-type": "application/json", "x-forwarded-for": "198.51.100.77" },
      body: JSON.stringify({ purchaseToken: "play-token" })
    });
    assert.equal(response.status, 200);
    assert.match(calls.rateLimits[0].key, /198\\.51\\.100\\.77/);
  });
});
