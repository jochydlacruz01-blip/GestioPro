package com.gestiopro.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoEntitlementPolicyTest {
    @Test
    fun activeOnlyWhenStatusIsActiveAndExpiryIsInFuture() {
        assertTrue(isDemoEntitlementActive("ACTIVE", 2_000L, 1_000L))
    }

    @Test
    fun rejectsMissingOrUnknownStatus() {
        assertFalse(isDemoEntitlementActive(null, 2_000L, 1_000L))
        assertFalse(isDemoEntitlementActive("PENDING", 2_000L, 1_000L))
    }

    @Test
    fun rejectsMissingExpiry() {
        assertFalse(isDemoEntitlementActive("ACTIVE", null, 1_000L))
    }

    @Test
    fun rejectsExpiryAtBoundaryAndInPast() {
        assertFalse(isDemoEntitlementActive("ACTIVE", 1_000L, 1_000L))
        assertFalse(isDemoEntitlementActive("ACTIVE", 999L, 1_000L))
    }
}
