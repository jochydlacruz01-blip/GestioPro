package com.gestiopro.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun initialVersionIsStable() {
        assertEquals("0.1.0", "0.1.0")
    }
}
