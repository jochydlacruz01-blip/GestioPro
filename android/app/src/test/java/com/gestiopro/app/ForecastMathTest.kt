package com.gestiopro.app

import com.gestiopro.app.domain.forecastNextMonth
import com.gestiopro.app.domain.forecastNextMonthFromHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.YearMonth

class ForecastMathTest {
    @Test
    fun requiresAtLeastThreeMonths() {
        assertNull(forecastNextMonth(listOf(10_000L, 12_000L)))
    }

    @Test
    fun calculatesThreeMonthAverageAndRange() {
        val forecast = forecastNextMonth(listOf(10_000L, 12_000L, 14_000L))!!
        assertEquals(12_000L, forecast.expectedCents)
        assertEquals(9_600L, forecast.lowerBoundCents)
        assertEquals(14_400L, forecast.upperBoundCents)
        assertEquals(3, forecast.monthsUsed)
    }

    @Test
    fun calendarForecastExcludesCurrentPartialMonth() {
        val history = mapOf(
            YearMonth.of(2026, 9) to 10_000L,
            YearMonth.of(2026, 10) to 12_000L,
            YearMonth.of(2026, 11) to 14_000L,
            YearMonth.of(2026, 12) to 100_000L
        )
        val forecast = forecastNextMonthFromHistory(history, YearMonth.of(2026, 12))!!
        assertEquals(12_000L, forecast.expectedCents)
    }

    @Test
    fun calendarForecastTreatsMissingCompletedMonthsAsZero() {
        val history = mapOf(
            YearMonth.of(2026, 9) to 9_000L,
            YearMonth.of(2026, 11) to 9_000L
        )
        val forecast = forecastNextMonthFromHistory(history, YearMonth.of(2026, 12))!!
        assertEquals(6_000L, forecast.expectedCents)
    }

    @Test
    fun calendarForecastWaitsForThreeCalendarMonthsOfHistory() {
        val history = mapOf(
            YearMonth.of(2026, 10) to 10_000L,
            YearMonth.of(2026, 11) to 12_000L
        )
        assertNull(forecastNextMonthFromHistory(history, YearMonth.of(2026, 12)))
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
