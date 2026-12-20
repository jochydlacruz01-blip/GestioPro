function isEntitlementActive(entitlement, nowMillis = Date.now()) {
  if (!entitlement || entitlement.status !== "ACTIVE") return false;

  const expiresAt = entitlement.expiresAt;
  if (!expiresAt || typeof expiresAt.toMillis !== "function") return false;

  const expiryMillis = expiresAt.toMillis();
  return Number.isFinite(expiryMillis) && expiryMillis > nowMillis;
}

module.exports = { isEntitlementActive };
