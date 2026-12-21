const test = require("node:test");
const assert = require("node:assert/strict");
const {
  isEntitlementActive,
  isSameRedeemedLicense,
  resolveFirstSignInTrial
} = require("../license-policy");

const timestamp = (millis) => ({ toMillis: () => millis });

test("requires an existing ACTIVE entitlement", () => {
  assert.equal(isEntitlementActive(null, 1000), false);
  assert.equal(isEntitlementActive({}, 1000), false);
  assert.equal(isEntitlementActive({ status: "REVOKED", expiresAt: timestamp(2000) }, 1000), false);
});

test("fails closed when expiry is absent or malformed", () => {
  assert.equal(isEntitlementActive({ status: "ACTIVE" }, 1000), false);
  assert.equal(isEntitlementActive({ status: "ACTIVE", expiresAt: new Date(2000) }, 1000), false);
  assert.equal(isEntitlementActive({ status: "ACTIVE", expiresAt: { toMillis: () => NaN } }, 1000), false);
});

test("accepts only an ACTIVE entitlement whose expiry is in the future", () => {
  assert.equal(isEntitlementActive({ status: "ACTIVE", expiresAt: timestamp(1001) }, 1000), true);
  assert.equal(isEntitlementActive({ status: "ACTIVE", expiresAt: timestamp(1000) }, 1000), false);
  assert.equal(isEntitlementActive({ status: "ACTIVE", expiresAt: timestamp(999) }, 1000), false);
});

test("a redeemed code replay matches only its own active commercial entitlement", () => {
  const codeHash = "a".repeat(64);
  assert.equal(isSameRedeemedLicense({
    status: "ACTIVE",
    source: "FIREBASE_DEMO_CODE",
    redeemedCodeHash: codeHash
  }, codeHash), true);
  assert.equal(isSameRedeemedLicense({
    status: "ACTIVE",
    source: "FIRST_SIGN_IN_TRIAL",
    redeemedCodeHash: codeHash
  }, codeHash), false);
  assert.equal(isSameRedeemedLicense({
    status: "ACTIVE",
    source: "FIREBASE_DEMO_CODE",
    redeemedCodeHash: "b".repeat(64)
  }, codeHash), false);
  assert.equal(isSameRedeemedLicense({
    status: "REVOKED",
    source: "FIREBASE_DEMO_CODE",
    redeemedCodeHash: codeHash
  }, codeHash), false);
});

test("creates a first-sign-in trial with exactly 30 days from server time", () => {
  const now = 1_800_000_000_000;
  const decision = resolveFirstSignInTrial(null, now);
  assert.equal(decision.kind, "CREATE");
  assert.equal(decision.activatedAtMillis, now);
  assert.equal(decision.expiresAtMillis, now + 30 * 24 * 60 * 60 * 1000);
});

test("keeps an existing active entitlement without extending its expiry", () => {
  const now = 1_800_000_000_000;
  const existingExpiry = now + 5 * 24 * 60 * 60 * 1000;
  const decision = resolveFirstSignInTrial({ status: "ACTIVE", expiresAt: timestamp(existingExpiry) }, now);
  assert.deepEqual(decision, { kind: "ACTIVE", expiresAtMillis: existingExpiry });
});

test("never restarts a trial for expired, revoked, or malformed entitlements", () => {
  const now = 1_800_000_000_000;
  assert.deepEqual(resolveFirstSignInTrial({ status: "ACTIVE", expiresAt: timestamp(now) }, now), { kind: "BLOCKED" });
  assert.deepEqual(resolveFirstSignInTrial({ status: "REVOKED", expiresAt: timestamp(now + 1000) }, now), { kind: "BLOCKED" });
  assert.deepEqual(resolveFirstSignInTrial({ status: "ACTIVE" }, now), { kind: "BLOCKED" });
});
