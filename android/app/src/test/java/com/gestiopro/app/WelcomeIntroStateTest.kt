package com.gestiopro.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WelcomeIntroStateTest {
    @Test
    fun firstLaunchWithoutBusinessProfileShowsWelcome() {
        assertTrue(shouldShowWelcomeIntro(welcomeAlreadySeen = false, businessName = ""))
    }

    @Test
    fun completedWelcomeDoesNotShowAgain() {
        assertFalse(shouldShowWelcomeIntro(welcomeAlreadySeen = true, businessName = ""))
    }

    @Test
    fun existingConfiguredBusinessSkipsFirstRunWelcome() {
        assertFalse(shouldShowWelcomeIntro(welcomeAlreadySeen = false, businessName = "Mi negocio"))
    }
}
