import test from "node:test";
import assert from "node:assert/strict";
import { decodeRtdnMessage, createRtdnHandler, verifyPubSubPush } from "../src/rtdn.js";

function envelope(payload) {
  return { message: { data: Buffer.from(JSON.stringify(payload)).toString("base64"), messageId: "pubsub-1" } };
}

test("RTDN validates package and product before processing", () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: { version: "1.0", notificationType: 2, purchaseToken: "purchase-token", subscriptionId: "primordiasyn_subscription" }
  };
  assert.equal(decodeRtdnMessage(envelope(payload)).notification.purchaseToken, "purchase-token");
  assert.throws(() => decodeRtdnMessage(envelope({ ...payload, packageName: "attacker.package" })));
  assert.throws(() => decodeRtdnMessage(envelope({ ...payload, subscriptionNotification: { ...payload.subscriptionNotification, subscriptionId: "other" } })));
});

test("RTDN test notification is accepted without touching Play or the database", async () => {
  const handler = createRtdnHandler({
    publisher: {},
    repository: {
      async beginRtdnEvent() { throw new Error("test notification must not create a purchase event"); }
    }
  });
  const result = await handler(envelope({
    packageName: "com.gestiopro.app",
    testNotification: { version: "1.0" }
  }));
  assert.deepEqual(result, { processed: true, testNotification: true });
});

test("RTDN re-fetches Play state and updates only an already claimed token", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: { version: "1.0", notificationType: 3, purchaseToken: "purchase-token", subscriptionId: "primordiasyn_subscription" }
  };
  const calls = [];
  const publisher = { purchases: { subscriptionsv2: { async get(input) {
    calls.push(["get", input]);
    return { data: {
      subscriptionState: "SUBSCRIPTION_STATE_CANCELED",
      acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
      lineItems: [{ productId: "primordiasyn_subscription", expiryTime: "2027-01-01T00:00:00.000Z" }]
    }};
  }}}};
  const repository = {
    async beginRtdnEvent(input) { calls.push(["begin", input]); return { status: "CLAIMED", leaseGeneration: 1 }; },
    async completeRtdnEvent(id, generation) { calls.push(["complete", id, generation]); return true; },
    async failRtdnEvent(id, generation) { calls.push(["fail", id, generation]); },
    async findPurchaseTokenForNotification(token) { calls.push(["lookup", token]); return token; },
    async updateFromNotification(input) { calls.push(["update", input]); return true; }
  };
  const handler = createRtdnHandler({ publisher, repository, clock: () => new Date("2026-12-15T00:00:00.000Z") });
  const result = await handler(envelope(payload));
  assert.equal(result.processed, true);
  assert.equal(result.entitlement, "CANCELLED_UNTIL_EXPIRY");
  assert.deepEqual(calls.map((call) => call[0]), ["begin", "lookup", "get", "update", "complete"]);
});

test("RTDN for an unclaimed token never grants access", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: { version: "1.0", notificationType: 1, purchaseToken: "unknown-token", subscriptionId: "primordiasyn_subscription" }
  };
  const publisher = { purchases: { subscriptionsv2: { async get() {
    return { data: { subscriptionState: "SUBSCRIPTION_STATE_ACTIVE", lineItems: [{ productId: "primordiasyn_subscription", expiryTime: "2027-01-01T00:00:00.000Z" }] }};
  }}}};
  const repository = {
    async beginRtdnEvent() { return { status: "CLAIMED", leaseGeneration: 1 }; },
    async completeRtdnEvent() { return true; },
    async failRtdnEvent() {},
    async findPurchaseTokenForNotification() { return null; }
  };
  const handler = createRtdnHandler({ publisher, repository });
  assert.deepEqual(await handler(envelope(payload)), { processed: false, reason: "UNCLAIMED_PURCHASE" });
});

test("Pub/Sub OIDC verifier accepts a normal bearer token and checks audience and service identity", async () => {
  let input;
  const request = { get(name) { assert.equal(name, "authorization"); return "Bearer token-string-with-s"; } };
  const client = {
    async verifyIdToken(args) {
      input = args;
      return { getPayload: () => ({
        email: "push@example.iam.gserviceaccount.com",
        email_verified: true,
        aud: "https://primordiasyn.example/rtdn"
      }) };
    }
  };
  const claims = await verifyPubSubPush(request, {
    audience: "https://primordiasyn.example/rtdn",
    serviceAccountEmail: "push@example.iam.gserviceaccount.com"
  }, client);
  assert.equal(input.idToken, "token-string-with-s");
  assert.equal(input.audience, "https://primordiasyn.example/rtdn");
  assert.equal(claims.email_verified, true);
});

test("Pub/Sub OIDC verifier rejects invalid credentials with a stable auth code", async () => {
  const request = { get: () => "Bearer invalid-token" };
  const client = { async verifyIdToken() { throw new Error("invalid signature"); } };
  await assert.rejects(
    verifyPubSubPush(request, { audience: "https://example.test", serviceAccountEmail: "push@example.test" }, client),
    (error) => error.code === "UNAUTHORIZED_PUSH"
  );
});

test("malformed RTDN JSON is rejected as a permanent input error", () => {
  const malformed = { message: { data: Buffer.from("{not-json").toString("base64") } };
  assert.throws(() => decodeRtdnMessage(malformed), (error) => error.code === "INVALID_RTDN");
});

test("RTDN duplicate delivery is acknowledged without reprocessing", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: { version: "1.0", notificationType: 2, purchaseToken: "purchase-token", subscriptionId: "primordiasyn_subscription" }
  };
  let playCalls = 0;
  const publisher = { purchases: { subscriptionsv2: { async get() { playCalls++; throw new Error("must not be called"); } } } };
  const repository = {
    async beginRtdnEvent() { return { status: "DUPLICATE" }; }
  };
  const handler = createRtdnHandler({ publisher, repository });
  assert.deepEqual(await handler(envelope(payload)), { processed: true, duplicate: true });
  assert.equal(playCalls, 0);
});

test("RTDN concurrent delivery requests retry instead of acknowledging in-flight work", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: { version: "1.0", notificationType: 2, purchaseToken: "purchase-token", subscriptionId: "primordiasyn_subscription" }
  };
  const repository = { async beginRtdnEvent() { return { status: "IN_PROGRESS" }; } };
  const handler = createRtdnHandler({ publisher: {}, repository });
  await assert.rejects(handler(envelope(payload)), (error) => error.code === "RTDN_RETRY");
});


test("RTDN does not acknowledge an event when its durable completion write fails", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: { version: "1.0", notificationType: 2, purchaseToken: "purchase-token", subscriptionId: "primordiasyn_subscription" }
  };
  let failed = false;
  const publisher = { purchases: { subscriptionsv2: { async get() {
    return { data: {
      subscriptionState: "SUBSCRIPTION_STATE_CANCELED",
      acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
      lineItems: [{ productId: "primordiasyn_subscription", expiryTime: "2027-01-01T00:00:00.000Z" }]
    }};
  }}}};
  const repository = {
    async beginRtdnEvent() { return { status: "CLAIMED", leaseGeneration: 1 }; },
    async findPurchaseTokenForNotification(token) { return token; },
    async updateFromNotification() { return true; },
    async completeRtdnEvent() { return false; },
    async failRtdnEvent(id, generation) { failed = true; }
  };
  const handler = createRtdnHandler({ publisher, repository });
  await assert.rejects(handler(envelope(payload)), (error) => error.code === "RTDN_LEDGER_UPDATE_FAILED");
  assert.equal(failed, true);
});

test("Pub/Sub OIDC verifier rejects mismatched service identity as unauthorized", async () => {
  const request = { get: () => "Bearer valid-signature" };
  const client = {
    async verifyIdToken() {
      return { getPayload: () => ({
        email: "attacker@example.iam.gserviceaccount.com",
        email_verified: true,
        aud: "https://example.test"
      }) };
    }
  };
  await assert.rejects(
    verifyPubSubPush(request, { audience: "https://example.test", serviceAccountEmail: "push@example.iam.gserviceaccount.com" }, client),
    (error) => error.code === "UNAUTHORIZED_PUSH"
  );
});


test("revocation RTDN reconciles against current Play state and disables expired access", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: {
      version: "1.0",
      notificationType: 12,
      purchaseToken: "revoked-purchase-token",
      subscriptionId: "primordiasyn_subscription"
    }
  };
  const calls = [];
  const publisher = { purchases: { subscriptionsv2: { async get(input) {
    calls.push(["get", input]);
    return { data: {
      subscriptionState: "SUBSCRIPTION_STATE_EXPIRED",
      acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
      lineItems: [{
        productId: "primordiasyn_subscription",
        expiryTime: "2026-12-14T00:00:00.000Z",
        autoRenewingPlan: { autoRenewEnabled: false }
      }]
    }};
  }}}};
  const repository = {
    async beginRtdnEvent(input) { calls.push(["begin", input]); return { status: "CLAIMED", leaseGeneration: 1 }; },
    async findPurchaseTokenForNotification(token) { calls.push(["lookup", token]); return token; },
    async updateFromNotification(input) { calls.push(["update", input]); return true; },
    async completeRtdnEvent(id, generation) { calls.push(["complete", id, generation]); return true; },
    async failRtdnEvent(id, generation) { calls.push(["fail", id, generation]); }
  };
  const handler = createRtdnHandler({
    publisher,
    repository,
    clock: () => new Date("2026-12-15T00:00:00.000Z")
  });
  const result = await handler(envelope(payload));
  assert.deepEqual(result, { processed: true, entitlement: "EXPIRED" });
  const update = calls.find(([kind]) => kind === "update")[1];
  assert.equal(update.verification.entitlement, "EXPIRED");
  assert.equal(update.verification.readOnlyMode, true);
  assert.equal(update.verification.autoRenewEnabled, false);
  assert.deepEqual(calls.map(([kind]) => kind), ["begin", "lookup", "get", "update", "complete"]);
});


test("RTDN marks an owned token expired when Play returns permanent HTTP 410", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: {
      version: "1.0",
      notificationType: 13,
      purchaseToken: "old-owned-token",
      subscriptionId: "primordiasyn_subscription"
    }
  };
  const calls = [];
  const publisher = { purchases: { subscriptionsv2: { async get() {
    const error = new Error("purchase token no longer queryable");
    error.code = 410;
    throw error;
  }}}};
  const repository = {
    async beginRtdnEvent() { calls.push("begin"); return { status: "CLAIMED", leaseGeneration: 1 }; },
    async findPurchaseTokenForNotification(token) { calls.push("lookup"); return token; },
    async markExpiredFromNotification(token, lease) { calls.push(["expire", token, lease]); return true; },
    async completeRtdnEvent() { calls.push("complete"); return true; },
    async failRtdnEvent() { calls.push("fail"); }
  };
  const handler = createRtdnHandler({ publisher, repository });
  const result = await handler(envelope(payload));
  assert.deepEqual(result, {
    processed: true,
    entitlement: "EXPIRED",
    reason: "PLAY_TOKEN_NO_LONGER_QUERYABLE"
  });
  assert.deepEqual(calls, ["begin", "lookup", ["expire", "old-owned-token", { messageId: "pubsub-1", leaseGeneration: 1 }], "complete"]);
});

test("RTDN does not acknowledge HTTP 410 if the durable expiry update fails", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: {
      version: "1.0",
      notificationType: 13,
      purchaseToken: "old-owned-token",
      subscriptionId: "primordiasyn_subscription"
    }
  };
  let failed = false;
  const publisher = { purchases: { subscriptionsv2: { async get() {
    const error = new Error("subscription no longer available");
    error.response = { status: 410 };
    throw error;
  }}}};
  const repository = {
    async beginRtdnEvent() { return { status: "CLAIMED", leaseGeneration: 1 }; },
    async findPurchaseTokenForNotification(token) { return token; },
    async markExpiredFromNotification() { return false; },
    async completeRtdnEvent() { throw new Error("must not complete"); },
    async failRtdnEvent(id, generation) { failed = true; }
  };
  const handler = createRtdnHandler({ publisher, repository });
  await assert.rejects(handler(envelope(payload)), (error) => error.code === "RTDN_LEDGER_UPDATE_FAILED");
  assert.equal(failed, true);
});


test("RTDN accepts only voided subscription notifications for this product family", () => {
  const payload = {
    packageName: "com.gestiopro.app",
    voidedPurchaseNotification: {
      purchaseToken: "voided-subscription-token",
      orderId: "GPA.1234-5678-9012-34567",
      productType: 1,
      refundType: 1
    }
  };
  const decoded = decodeRtdnMessage(envelope(payload));
  assert.equal(decoded.notification.purchaseToken, "voided-subscription-token");
  assert.equal(decoded.isVoidedPurchase, true);
  assert.throws(() => decodeRtdnMessage(envelope({
    ...payload,
    voidedPurchaseNotification: { ...payload.voidedPurchaseNotification, productType: 2 }
  })), (error) => error.code === "INVALID_RTDN");
});

test("voided subscription notification re-fetches Play and persists revoked state before acknowledging event", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    voidedPurchaseNotification: {
      purchaseToken: "voided-subscription-token",
      orderId: "GPA.1234-5678-9012-34567",
      productType: 1,
      refundType: 1
    }
  };
  const calls = [];
  const publisher = { purchases: { subscriptionsv2: { async get(input) {
    calls.push(["get", input]);
    return { data: {
      subscriptionState: "SUBSCRIPTION_STATE_EXPIRED",
      acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
      lineItems: [{
        productId: "primordiasyn_subscription",
        expiryTime: "2026-12-14T00:00:00.000Z",
        autoRenewingPlan: { autoRenewEnabled: false }
      }]
    }};
  }}}};
  const repository = {
    async beginRtdnEvent(input) { calls.push(["begin", input]); return { status: "CLAIMED", leaseGeneration: 1 }; },
    async findPurchaseTokenForNotification(token) { calls.push(["lookup", token]); return token; },
    async updateFromNotification(input) { calls.push(["update", input]); return true; },
    async completeRtdnEvent(id, generation) { calls.push(["complete", id, generation]); return true; },
    async failRtdnEvent(id, generation) { calls.push(["fail", id, generation]); }
  };
  const handler = createRtdnHandler({
    publisher,
    repository,
    clock: () => new Date("2026-12-15T00:00:00.000Z")
  });
  const result = await handler(envelope(payload));
  assert.deepEqual(result, {
    processed: true,
    entitlement: "EXPIRED",
    voidedPurchaseReconciled: true
  });
  assert.equal(calls.find(([kind]) => kind === "update")[1].verification.readOnlyMode, true);
  assert.deepEqual(calls.map(([kind]) => kind), ["begin", "lookup", "get", "update", "complete"]);
});

test("voided prior renewal does not revoke a subscription that Play still reports active", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    voidedPurchaseNotification: {
      purchaseToken: "renewed-subscription-token",
      orderId: "GPA.1234-5678-9012-34567",
      productType: 1,
      refundType: 1
    }
  };
  const calls = [];
  const publisher = { purchases: { subscriptionsv2: { async get() {
    calls.push("get");
    return { data: {
      subscriptionState: "SUBSCRIPTION_STATE_ACTIVE",
      acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
      lineItems: [{
        productId: "primordiasyn_subscription",
        expiryTime: "2027-01-15T00:00:00.000Z",
        autoRenewingPlan: { autoRenewEnabled: true }
      }]
    }};
  }}}};
  const repository = {
    async beginRtdnEvent() { calls.push("begin"); return { status: "CLAIMED", leaseGeneration: 1 }; },
    async findPurchaseTokenForNotification(token) { calls.push("lookup"); return token; },
    async updateFromNotification(input) { calls.push(["update", input]); return true; },
    async completeRtdnEvent() { calls.push("complete"); return true; },
    async failRtdnEvent() { calls.push("fail"); }
  };
  const handler = createRtdnHandler({
    publisher,
    repository,
    clock: () => new Date("2026-12-15T00:00:00.000Z")
  });
  const result = await handler(envelope(payload));
  assert.equal(result.entitlement, "ACTIVE");
  assert.equal(result.voidedPurchaseReconciled, true);
  assert.equal(calls.find((call) => Array.isArray(call) && call[0] === "update")[1].verification.readOnlyMode, false);
  assert.deepEqual(calls.map((call) => Array.isArray(call) ? call[0] : call), ["begin", "lookup", "get", "update", "complete"]);
});
