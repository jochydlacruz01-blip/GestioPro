function isEntitlementActive(entitlement, nowMillis = Date.now()) {
  if (!entitlement || entitlement.status !== "ACTIVE") return false;

  const expiresAt = entitlement.expiresAt;
  if (!expiresAt || typeof expiresAt.toMillis !== "function") return false;

  const expiryMillis = expiresAt.toMillis();
  return Number.isFinite(expiryMillis) && expiryMillis > nowMillis;
}

function isSameRedeemedLicense(entitlement, codeHash) {
  return Boolean(
    entitlement &&
    entitlement.status === "ACTIVE" &&
    entitlement.source === "FIREBASE_DEMO_CODE" &&
    typeof codeHash === "string" &&
    entitlement.redeemedCodeHash === codeHash
  );
}

function resolveFirstSignInTrial(existing, nowMillis = Date.now()) {
  if (existing) {
    if (isEntitlementActive(existing, nowMillis)) {
      return { kind: "ACTIVE", expiresAtMillis: existing.expiresAt.toMillis() };
    }
    return { kind: "BLOCKED" };
  }

  const durationMillis = 30 * 24 * 60 * 60 * 1000;
  return {
    kind: "CREATE",
    activatedAtMillis: nowMillis,
    expiresAtMillis: nowMillis + durationMillis
  };
}

module.exports = { isEntitlementActive, isSameRedeemedLicense, resolveFirstSignInTrial };
