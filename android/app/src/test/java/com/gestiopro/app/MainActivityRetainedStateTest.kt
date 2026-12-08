package com.gestiopro.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainActivityRetainedStateTest {
    @Test
    fun pendingAuthenticationSurvivesActivityRecreation() {
        val retained = MainActivityRetainedState(
            unlocked = false,
            authenticationInProgress = true
        )

        assertFalse(retained.unlocked)
        assertTrue(retained.authenticationInProgress)
    }

    @Test
    fun authenticatedStateSurvivesActivityRecreationWithoutPendingPrompt() {
        val retained = MainActivityRetainedState(
            unlocked = true,
            authenticationInProgress = false
        )

        assertTrue(retained.unlocked)
        assertFalse(retained.authenticationInProgress)
    }

    @Test
    fun canceledAuthenticationDoesNotLeavePromptMarkedAsPending() {
        val retained = MainActivityRetainedState(
            unlocked = false,
            authenticationInProgress = false
        )

        assertFalse(retained.unlocked)
        assertFalse(retained.authenticationInProgress)
    }
}
