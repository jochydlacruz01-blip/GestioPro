import test from "node:test";
import assert from "node:assert/strict";
import { decodeRtdnMessage, createRtdnHandler } from "../src/rtdn.js";

function envelope(payload) {
  return { message: { data: Buffer.from(JSON.stringify(payload)).toString("base64"), messageId: "pubsub-1" } };
}

test("RTDN accepts only expected package and subscription product", () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: {
      version: "1.0", notificationType: 2,
      purchaseToken: "purchase-token", subscriptionId: "primordiasyn_subscription"
    }
  };
  assert.equal(decodeRtdnMessage(envelope(payload)).notification.purchaseToken, "purchase-token");
  assert.throws(() => decodeRtdnMessage(envelope({ ...payload, packageName: "attacker.package" })));
  assert.throws(() => decodeRtdnMessage(envelope({
    ...payload, subscriptionNotification: { ...payload.subscriptionNotification, subscriptionId: "other" }
  })));
});

test("RTDN re-fetches Play state and updates only a previously claimed token", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: {
      version: "1.0", notificationType: 3,
      purchaseToken: "purchase-token", subscriptionId: "primordiasyn_subscription"
    }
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
    async findPurchaseTokenForNotification(token) { calls.push(["lookup", token]); return token; },
    async updateFromNotification(input) { calls.push(["update", input]); return true; }
  };
  const handler = createRtdnHandler({ publisher, repository, clock: () => new Date("2026-12-15T00:00:00.000Z") });
  const result = await handler(envelope(payload));
  assert.equal(result.processed, true);
  assert.equal(result.entitlement, "CANCELLED_UNTIL_EXPIRY");
  assert.deepEqual(calls.map((call) => call[0]), ["get", "lookup", "update"]);
});

test("RTDN for an unclaimed token never grants access", async () => {
  const payload = {
    packageName: "com.gestiopro.app",
    subscriptionNotification: {
      version: "1.0", notificationType: 1,
      purchaseToken: "unknown-token", subscriptionId: "primordiasyn_subscription"
    }
  };
  const publisher = { purchases: { subscriptionsv2: { async get() {
    return { data: {
      subscriptionState: "SUBSCRIPTION_STATE_ACTIVE",
      lineItems: [{ productId: "primordiasyn_subscription", expiryTime: "2027-01-01T00:00:00.000Z" }]
    }};
  }}}};
  const repository = { async findPurchaseTokenForNotification() { return null; } };
  const handler = createRtdnHandler({ publisher, repository });
  assert.deepEqual(await handler(envelope(payload)), { processed: false, reason: "UNCLAIMED_PURCHASE" });
});
