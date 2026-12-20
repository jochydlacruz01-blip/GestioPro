const test = require("node:test");
const assert = require("node:assert/strict");
const { isEntitlementActive } = require("../license-policy");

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
