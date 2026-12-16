import test from "node:test";
import assert from "node:assert/strict";
import { mapPlaySubscription, isAcknowledgementPending } from "../src/entitlement.js";

const now = new Date("2026-12-15T12:00:00.000Z");

function subscription(state, expiry = "2026-12-20T12:00:00.000Z") {
  return {
    subscriptionState: state,
    acknowledgementState: "ACKNOWLEDGEMENT_STATE_PENDING",
    lineItems: [{
      productId: "primordiasyn_subscription",
      expiryTime: expiry,
      autoRenewingPlan: { autoRenewEnabled: true }
    }]
  };
}

test("active and unexpired subscription grants paid access", () => {
  const result = mapPlaySubscription(subscription("SUBSCRIPTION_STATE_ACTIVE"), now);
  assert.equal(result.entitlement, "ACTIVE");
  assert.equal(result.readOnlyMode, false);
  assert.equal(result.productId, "primordiasyn_subscription");
});

test("cancelled subscription keeps access only until verified expiry", () => {
  const current = mapPlaySubscription(subscription("SUBSCRIPTION_STATE_CANCELED"), now);
  const expired = mapPlaySubscription(subscription("SUBSCRIPTION_STATE_CANCELED", "2026-12-14T12:00:00.000Z"), now);
  assert.equal(current.entitlement, "CANCELLED_UNTIL_EXPIRY");
  assert.equal(current.readOnlyMode, false);
  assert.equal(expired.entitlement, "EXPIRED");
  assert.equal(expired.readOnlyMode, true);
});

test("grace period remains accessible while pending and hold do not", () => {
  assert.equal(mapPlaySubscription(subscription("SUBSCRIPTION_STATE_IN_GRACE_PERIOD"), now).readOnlyMode, false);
  assert.equal(mapPlaySubscription(subscription("SUBSCRIPTION_STATE_PENDING"), now).readOnlyMode, true);
  assert.equal(mapPlaySubscription(subscription("SUBSCRIPTION_STATE_ON_HOLD"), now).readOnlyMode, true);
});

test("unknown states fail closed and never unlock paid access", () => {
  const result = mapPlaySubscription(subscription("SUBSCRIPTION_STATE_FUTURE"), now);
  assert.equal(result.entitlement, "UNKNOWN");
  assert.equal(result.readOnlyMode, true);
});

test("wrong product is rejected", () => {
  assert.throws(
    () => mapPlaySubscription({ ...subscription("SUBSCRIPTION_STATE_ACTIVE"), lineItems: [{ productId: "other" }] }, now),
    (error) => error.code === "PRODUCT_NOT_ALLOWED"
  );
});

test("malformed expiry is rejected", () => {
  assert.throws(
    () => mapPlaySubscription(subscription("SUBSCRIPTION_STATE_ACTIVE", "not-a-date"), now),
    /invalid expiry/
  );
});

test("renewal state is read only from the supported product line item", () => {
  const result = mapPlaySubscription({
    subscriptionState: "SUBSCRIPTION_STATE_ACTIVE",
    lineItems: [
      { productId: "unrelated_product", autoRenewingPlan: { autoRenewEnabled: true } },
      { productId: "primordiasyn_subscription", expiryTime: "2026-12-20T12:00:00.000Z" }
    ]
  }, now);
  assert.equal(result.autoRenewEnabled, null);
});

test("trial status is not guessed from incomplete Play data", () => {
  assert.equal(mapPlaySubscription(subscription("SUBSCRIPTION_STATE_ACTIVE"), now).isFreeTrial, null);
});

test("acknowledgement state is detected explicitly", () => {
  assert.equal(isAcknowledgementPending(subscription("SUBSCRIPTION_STATE_ACTIVE")), true);
  assert.equal(isAcknowledgementPending({ acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED" }), false);
});

test("free trial is derived only from the verified product offer phase", () => {
  const active = subscription("SUBSCRIPTION_STATE_ACTIVE");
  assert.equal(mapPlaySubscription({
    ...active,
    lineItems: [{ ...active.lineItems[0], offerPhase: { freeTrial: {} } }]
  }, now).isFreeTrial, true);

  assert.equal(mapPlaySubscription({
    ...active,
    lineItems: [{ ...active.lineItems[0], offerPhase: { basePrice: {} } }]
  }, now).isFreeTrial, false);

  assert.equal(mapPlaySubscription({
    ...active,
    lineItems: [
      { productId: "other_product", offerPhase: { freeTrial: {} } },
      { ...active.lineItems[0] }
    ]
  }, now).isFreeTrial, null);
});

test("free trial proration preserves the original phase classification", () => {
  const active = subscription("SUBSCRIPTION_STATE_ACTIVE");
  const result = mapPlaySubscription({
    ...active,
    lineItems: [{
      ...active.lineItems[0],
      offerPhase: { prorationPeriod: { originalOfferPhaseType: "FREE_TRIAL" } }
    }]
  }, now);
  assert.equal(result.isFreeTrial, true);
});


test("revoked pending purchase state never retains paid access", () => {
  const result = mapPlaySubscription(
    subscription("SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED"),
    now
  );
  assert.equal(result.entitlement, "REVOKED");
  assert.equal(result.readOnlyMode, true);
});
