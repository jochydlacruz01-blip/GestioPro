package com.gestiopro.app.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseInitializationPolicyTest {
    @Test
    fun allowsDatabaseCreationOnFirstInstallation() {
        assertTrue(
            canInitializeMissingEncryptedDatabase(
                encryptedMarker = false,
                initializationPending = false
            )
        )
    }

    @Test
    fun allowsRecoveryWhenFirstInitializationWasInterrupted() {
        assertTrue(
            canInitializeMissingEncryptedDatabase(
                encryptedMarker = true,
                initializationPending = true
            )
        )
    }

    @Test
    fun rejectsMissingDatabaseAfterInitializationWasCompleted() {
        assertFalse(
            canInitializeMissingEncryptedDatabase(
                encryptedMarker = true,
                initializationPending = false
            )
        )
    }

    @Test
    fun doesNotTreatPendingFlagAsRelevantBeforeEncryptionMarkerExists() {
        assertTrue(
            canInitializeMissingEncryptedDatabase(
                encryptedMarker = false,
                initializationPending = true
            )
        )
    }
}
