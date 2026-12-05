package com.gestiopro.app

import com.gestiopro.app.domain.forecastNextMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ForecastMathTest {
    @Test
    fun requiresAtLeastThreeMonths() {
        assertNull(forecastNextMonth(listOf(10_000L, 12_000L)))
    }

    @Test
    fun calculatesThreeMonthAverageAndRange() {
        val forecast = forecastNextMonth(listOf(10_000L, 12_000L, 14_000L))!!
        assertEquals(12_000L, forecast.expectedCents)
        assertEquals(9_000L, forecast.lowerBoundCents)
        assertEquals(15_000L, forecast.upperBoundCents)
        assertEquals(3, forecast.monthsUsed)
    }

    @Test
    fun rejectsNegativeMonthlySales() {
        assertThrows(IllegalArgumentException::class.java) {
            forecastNextMonth(listOf(10L, -1L, 12L))
        }
    }

    @Test
    fun neverReturnsNegativeLowerBound() {
        val forecast = forecastNextMonth(listOf(0L, 0L, 100L))!!
        assertEquals(0L, forecast.lowerBoundCents)
    }
}
