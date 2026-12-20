function isEntitlementActive(entitlement, nowMillis = Date.now()) {
  if (!entitlement || entitlement.status !== "ACTIVE") return false;

  const expiresAt = entitlement.expiresAt;
  if (!expiresAt || typeof expiresAt.toMillis !== "function") return false;

  const expiryMillis = expiresAt.toMillis();
  return Number.isFinite(expiryMillis) && expiryMillis > nowMillis;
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

module.exports = { isEntitlementActive, resolveFirstSignInTrial };
