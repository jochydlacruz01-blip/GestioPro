package com.gestiopro.app

import com.gestiopro.app.domain.forecastReplenishment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplenishmentForecastTest {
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
    fun zeroDemandDoesNotCreateAnArtificialOrder() {
        val forecast = forecastReplenishment(0L, 5_000L, 7, 7)
        assertEquals(0L, forecast.suggestedOrderMilliUnits)
        assertNull(forecast.daysOfCover)
    }
}
