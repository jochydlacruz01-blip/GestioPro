package com.gestiopro.app

import com.gestiopro.app.domain.calculateLineTotalCents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SaleMathTest {
    @Test
    fun wholeAndFractionalQuantitiesUseExactCents() {
        assertEquals(2_500L, calculateLineTotalCents(1_000, 2_500))
        assertEquals(1_250L, calculateLineTotalCents(500, 2_500))
        assertEquals(625L, calculateLineTotalCents(250, 2_500))
    }

    @Test
    fun roundsHalfUpToOneCent() {
        assertEquals(1L, calculateLineTotalCents(500, 1))
        assertEquals(2L, calculateLineTotalCents(1_500, 1))
    }

    @Test
    fun rejectsInvalidQuantityAndPrice() {
        assertThrows(IllegalArgumentException::class.java) { calculateLineTotalCents(0, 100) }
        assertThrows(IllegalArgumentException::class.java) { calculateLineTotalCents(-1, 100) }
        assertThrows(IllegalArgumentException::class.java) { calculateLineTotalCents(1_000, -1) }
    }

    @Test
    fun detectsLongOverflowInsteadOfWrapping() {
        assertThrows(ArithmeticException::class.java) {
            calculateLineTotalCents(Long.MAX_VALUE, Long.MAX_VALUE)
        }
    }
}
