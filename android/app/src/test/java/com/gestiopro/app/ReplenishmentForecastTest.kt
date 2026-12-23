package com.gestiopro.app

import com.gestiopro.app.domain.forecastReplenishment
import com.gestiopro.app.domain.isBelowReorderPoint
import com.gestiopro.app.domain.calculateInventoryHealth
import com.gestiopro.app.domain.calculateInventoryAvailabilityPercent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplenishmentForecastTest {
    @Test
    fun lowStockAlertUsesLeadTimeAndSafetyStockThreshold() {
        assertEquals(true, isBelowReorderPoint(9_000L, 1_400L, 7, 7))
        assertEquals(false, isBelowReorderPoint(9_000L, 1_401L, 7, 7))
        assertEquals(false, isBelowReorderPoint(9_000L, 0L, 7, 7))
        assertEquals(false, isBelowReorderPoint(0L, 500L, 7, 7))
    }

    @Test
    fun zeroOrNegativeStockIsUnavailable() {
        assertEquals(true, com.gestiopro.app.domain.isOutOfStock(0L))
        assertEquals(true, com.gestiopro.app.domain.isOutOfStock(-1L))
        assertEquals(true, com.gestiopro.app.domain.isOutOfStock(-1_000L))
        assertEquals(false, com.gestiopro.app.domain.isOutOfStock(1L))
    }

    @Test
    fun inventoryHealthCountsLowAndEmptyProductsSeparatelyFromAvailability() {
        val health = calculateInventoryHealth(
            activeProductCount = 10,
            lowStockProductCount = 2,
            outOfStockProductCount = 1
        )
        assertEquals(7, health.healthyProducts)
        assertEquals(2, health.lowStockProducts)
        assertEquals(1, health.outOfStockProducts)
        assertEquals(70, health.healthyPercent)
    }

    @Test
    fun inventoryHealthRejectsCategoryCountsThatOverflowIntAddition() {
        try {
            calculateInventoryHealth(
                activeProductCount = Int.MAX_VALUE,
                lowStockProductCount = Int.MAX_VALUE,
                outOfStockProductCount = 1
            )
            throw AssertionError("Expected invalid inventory category counts to be rejected")
        } catch (_: IllegalArgumentException) {
            // The sum is validated in Long so Int overflow cannot admit invalid counts.
        }
    }

    @Test
    fun inventoryPercentagesDoNotOverflowForLargeCatalogs() {
        val maximum = Int.MAX_VALUE
        assertEquals(100, calculateInventoryAvailabilityPercent(maximum, maximum))
        assertEquals(49, calculateInventoryAvailabilityPercent(maximum, maximum / 2))
        val health = calculateInventoryHealth(
            activeProductCount = maximum,
            lowStockProductCount = 0,
            outOfStockProductCount = 0
        )
        assertEquals(100, health.healthyPercent)
    }

    @Test
    fun forecastBoundsSaturateInsteadOfFailingAtMaximumRepresentableSales() {
        val forecast = com.gestiopro.app.domain.forecastNextMonth(
            listOf(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE)
        )
        assertEquals(Long.MAX_VALUE, forecast?.expectedCents)
        assertEquals(Long.MAX_VALUE, forecast?.upperBoundCents)
    }

    @Test
    fun calculatesReorderPointAndTargetFromLeadTimeAndSafetyStock() {
        val forecast = forecastReplenishment(9_000L, 1_000L, 7, 7)
        assertEquals(1_400L, forecast.reorderPointMilliUnits)
        assertEquals(5_280L, forecast.targetStockMilliUnits)
        assertEquals(4_280L, forecast.suggestedOrderMilliUnits)
        assertEquals(10L, forecast.daysOfCover)
    }

    @Test
    fun doesNotSuggestOrderingBeforeReorderPoint() {
        val forecast = forecastReplenishment(9_000L, 2_000L, 7, 7)
        assertEquals(0L, forecast.suggestedOrderMilliUnits)
        assertEquals(20L, forecast.daysOfCover)
    }

    @Test
    fun exactIntegerDemandThresholdsDoNotGainAnExtraUnitFromDecimalRounding() {
        val forecast = forecastReplenishment(
            soldLast90DaysMilliUnits = 89L,
            currentStockMilliUnits = 89L,
            leadTimeDays = 83,
            safetyStockDays = 7,
            planningHorizonDays = 30,
            bufferPercent = 20
        )
        assertEquals(89L, forecast.reorderPointMilliUnits)
        assertEquals(143L, forecast.targetStockMilliUnits)
        assertEquals(54L, forecast.suggestedOrderMilliUnits)
        assertEquals(90L, forecast.daysOfCover)
    }

    @Test
    fun zeroDemandDoesNotCreateAnArtificialOrder() {
        val forecast = forecastReplenishment(0L, 5_000L, 7, 7)
        assertEquals(0L, forecast.suggestedOrderMilliUnits)
        assertNull(forecast.daysOfCover)
    }

    @Test
    fun inventoryAvailabilityCountsProductsWithStockForZeroOneTwoAndFiveOfFive() {
        assertEquals(0, calculateInventoryAvailabilityPercent(activeProductCount = 5, inStockProductCount = 0))
        assertEquals(20, calculateInventoryAvailabilityPercent(activeProductCount = 5, inStockProductCount = 1))
        assertEquals(40, calculateInventoryAvailabilityPercent(activeProductCount = 5, inStockProductCount = 2))
        assertEquals(100, calculateInventoryAvailabilityPercent(activeProductCount = 5, inStockProductCount = 5))
    }

    @Test
    fun oneProductAvailabilityDependsOnWhetherStockIsPositiveNotItsUnitQuantity() {
        assertEquals(0, calculateInventoryAvailabilityPercent(activeProductCount = 1, inStockProductCount = 0))
        listOf(1L, 2L, 5L).forEach { positiveStock ->
            assertEquals(
                "Un producto sigue disponible tanto si tiene 1, 2 o 5 unidades.",
                100,
                calculateInventoryAvailabilityPercent(activeProductCount = 1, inStockProductCount = 1)
            )
            assertEquals(false, com.gestiopro.app.domain.isOutOfStock(positiveStock))
        }
    }

    @Test
    fun inventoryAvailabilityAndReplenishmentHealthAreDifferentMetrics() {
        val health = calculateInventoryHealth(
            activeProductCount = 5,
            lowStockProductCount = 2,
            outOfStockProductCount = 0,
            notEvaluatedProductCount = 3
        )

        assertEquals(0, health.healthyPercent)
        assertEquals(100, calculateInventoryAvailabilityPercent(activeProductCount = 5, inStockProductCount = 5))
    }

}
