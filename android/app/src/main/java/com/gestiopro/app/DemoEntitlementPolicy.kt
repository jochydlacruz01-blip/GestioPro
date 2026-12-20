package com.gestiopro.app

/**
 * Single client-side interpretation of a Demo entitlement.
 * Server-side Firestore rules and callable validation remain authoritative.
 */
internal fun isDemoEntitlementActive(
    status: String?,
    expiresAtMillis: Long?,
    nowMillis: Long = System.currentTimeMillis()
): Boolean {
    return status == "ACTIVE" &&
        expiresAtMillis != null &&
        expiresAtMillis > nowMillis
}
