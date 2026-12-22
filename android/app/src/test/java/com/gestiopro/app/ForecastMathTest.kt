package com.gestiopro.app

import com.gestiopro.app.domain.forecastNextMonth
import com.gestiopro.app.domain.forecastNextMonthFromHistory
import com.gestiopro.app.domain.calculateInventoryHealth
import com.gestiopro.app.domain.isBelowReorderPoint
import com.gestiopro.app.domain.isOutOfStock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.YearMonth

class ForecastMathTest {
    @Test
    fun lowStockUsesReorderPointEvenWhenSuggestedOrderRoundsToZero() {
        // A very small but real demand produces a reorder point of one milli-unit.
        // The order target also rounds to one, so suggestedOrder is zero at this balance.
        val forecast = com.gestiopro.app.domain.forecastReplenishment(
            soldLast90DaysMilliUnits = 1L,
            currentStockMilliUnits = 1L,
            leadTimeDays = 7,
            safetyStockDays = 7
        )
        assertEquals(1L, forecast.reorderPointMilliUnits)
        assertEquals(0L, forecast.suggestedOrderMilliUnits)
        assertEquals(true, isBelowReorderPoint(1L, 1L, 7, 7))
    }

    @Test
    fun zeroStockIsCountedAsOutOfStockNotLowStock() {
        assertEquals(true, isOutOfStock(0L))
        assertEquals(false, isOutOfStock(1L))
        assertEquals(false, isBelowReorderPoint(1_000L, 0L, 7, 7))
    }

    @Test
    fun lowStockRequiresPositiveDemandAndStockAtOrBelowReorderPoint() {
        assertEquals(true, isBelowReorderPoint(90_000L, 14_000L, 7, 7))
        assertEquals(false, isBelowReorderPoint(90_000L, 15_000L, 7, 7))
        assertEquals(false, isBelowReorderPoint(0L, 1_000L, 7, 7))
    }

    @Test
    fun inventoryAlertThresholdRespondsToConfiguredLeadAndSafetyDays() {
        // 90 units sold in 90 days = 1 unit/day.
        // 7 lead days + 7 safety days means alert at 14 units.
        assertEquals(true, isBelowReorderPoint(90_000L, 14_000L, 7, 7))
        // Reducing safety days lowers the reorder point to 7 units.
        assertEquals(false, isBelowReorderPoint(90_000L, 14_000L, 7, 0))
        // Increasing lead time raises the threshold to 21 units.
        assertEquals(true, isBelowReorderPoint(90_000L, 14_000L, 14, 7))
    }


    @Test
    fun inventoryHealthCountsOnlyProductsAboveReorderPointAsHealthy() {
        val health = calculateInventoryHealth(
            activeProductCount = 4,
            lowStockProductCount = 1,
            outOfStockProductCount = 1
        )
        assertEquals(2, health.healthyProducts)
        assertEquals(1, health.lowStockProducts)
        assertEquals(1, health.outOfStockProducts)
        assertEquals(50, health.healthyPercent)
    }

    @Test
    fun productsWithoutDemandHistoryAreNotCountedAsHealthy() {
        val health = calculateInventoryHealth(
            activeProductCount = 5,
            lowStockProductCount = 1,
            outOfStockProductCount = 1,
            notEvaluatedProductCount = 2
        )
        assertEquals(1, health.healthyProducts)
        assertEquals(2, health.notEvaluatedProducts)
        assertEquals(33, health.healthyPercent)
    }

    @Test
    fun allProductsWithoutDemandHistoryHaveNoEvaluableHealthPercentage() {
        val health = calculateInventoryHealth(
            activeProductCount = 2,
            lowStockProductCount = 0,
            outOfStockProductCount = 0,
            notEvaluatedProductCount = 2
        )
        assertEquals(0, health.healthyProducts)
        assertEquals(2, health.notEvaluatedProducts)
        assertEquals(0, health.healthyPercent)
    }

    @Test
    fun emptyInventoryHasZeroHealthyPercent() {
        val health = calculateInventoryHealth(0, 0, 0)
        assertEquals(0, health.healthyPercent)
        assertEquals(0, health.healthyProducts)
    }

    @Test
    fun inventoryHealthRejectsOverlappingOrInvalidCounts() {
        assertThrows(IllegalArgumentException::class.java) {
            calculateInventoryHealth(2, 2, 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            calculateInventoryHealth(-1, 0, 0)
        }
    }

    @Test
    fun availabilityPercentUsesPositiveStockNotReorderPoint() {
        assertEquals(100, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(1, 1))
        assertEquals(50, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(4, 2))
        assertEquals(40, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(5, 2))
        assertEquals(0, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(5, 0))
    }

    @Test
    fun inventoryHealthIsNotTheSameAsPhysicalAvailability() {
        val lowStockHealth = calculateInventoryHealth(
            activeProductCount = 1,
            lowStockProductCount = 1,
            outOfStockProductCount = 0
        )
        assertEquals(0, lowStockHealth.healthyPercent)
        // The product is still physically available even when it needs replenishment.
        assertEquals(100, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(1, 1))

        val twoUnitsLowStockHealth = calculateInventoryHealth(
            activeProductCount = 1,
            lowStockProductCount = 1,
            outOfStockProductCount = 0
        )
        assertEquals(0, twoUnitsLowStockHealth.healthyPercent)
        assertEquals(100, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(1, 1))
    }

    @Test
    fun inventoryAvailabilityAndOutOfStockHandleZeroOneTwoAndFiveUnits() {
        // One product is exhausted; the other three have 1, 2 and 5 units.
        assertEquals(true, isOutOfStock(0L))
        assertEquals(false, isOutOfStock(1_000L))
        assertEquals(false, isOutOfStock(2_000L))
        assertEquals(false, isOutOfStock(5_000L))
        assertEquals(75, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(4, 3))
    }

    @Test
    fun emptyInventoryHasZeroAvailabilityPercent() {
        assertEquals(0, com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(0, 0))
    }

    @Test
    fun availabilityPercentRejectsInvalidCounts() {
        assertThrows(IllegalArgumentException::class.java) {
            com.gestiopro.app.domain.calculateInventoryAvailabilityPercent(2, 3)
        }
    }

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
    fun calendarForecastFloorsNegativeNetSalesOnlyForForecast() {
        val history = mapOf(
            YearMonth.of(2026, 9) to 10_000L,
            YearMonth.of(2026, 10) to -20_000L,
            YearMonth.of(2026, 11) to 10_000L
        )
        val forecast = forecastNextMonthFromHistory(history, YearMonth.of(2026, 12))!!
        assertEquals(6_666L, forecast.expectedCents)
        assertEquals(3, forecast.monthsUsed)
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
