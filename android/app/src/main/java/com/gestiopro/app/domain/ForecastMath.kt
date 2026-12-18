package com.gestiopro.app.domain

import kotlin.math.sqrt
import java.time.YearMonth

/**
 * Conservative, explainable forecast from completed monthly sales totals.
 * Values are cents; the caller must supply months in chronological order.
 */
data class SalesForecast(
    val expectedCents: Long,
    val lowerBoundCents: Long,
    val upperBoundCents: Long,
    val monthsUsed: Int
)

/**
 * Uses a three-month moving average and a dispersion-based range.
 * Returns null until at least three valid months are available.
 */
fun forecastNextMonth(monthlySalesCents: List<Long>): SalesForecast? {
    if (monthlySalesCents.size < 3) return null
    require(monthlySalesCents.all { it >= 0L }) { "Las ventas mensuales no pueden ser negativas." }

    val sample = monthlySalesCents.takeLast(3)
    val mean = sample.sumOf { it.toDouble() } / sample.size
    val variance = sample.sumOf { (it.toDouble() - mean) * (it.toDouble() - mean) } / sample.size
    val deviation = sqrt(variance)
    val margin = maxOf(mean * 0.20, deviation)

    fun boundedLong(value: Double): Long {
        require(value.isFinite()) { "La predicción no es un número válido." }
        return value.coerceIn(0.0, Long.MAX_VALUE.toDouble()).toLong()
    }

    return SalesForecast(
        expectedCents = boundedLong(mean),
        lowerBoundCents = boundedLong(mean - margin),
        upperBoundCents = boundedLong(mean + margin),
        monthsUsed = sample.size
    )
}



/** Product-count health summary for the dashboard inventory gauge. */
data class InventoryHealth(
    val healthyProducts: Int,
    val lowStockProducts: Int,
    val outOfStockProducts: Int,
    val notEvaluatedProducts: Int,
    val healthyPercent: Int
)

/**
 * Keeps products without positive net demand in the selected demand window out of
 * the "healthy" category. No sales history is not evidence that stock is sufficient.
 * Out-of-stock products remain evaluated because zero stock is always actionable.
 */
fun calculateInventoryHealth(
    activeProductCount: Int,
    lowStockProductCount: Int,
    outOfStockProductCount: Int,
    notEvaluatedProductCount: Int = 0
): InventoryHealth {
    require(activeProductCount >= 0)
    require(lowStockProductCount >= 0 && outOfStockProductCount >= 0 && notEvaluatedProductCount >= 0)
    require(
        lowStockProductCount.toLong() + outOfStockProductCount.toLong() +
            notEvaluatedProductCount.toLong() <= activeProductCount.toLong()
    )
    val evaluated = activeProductCount - notEvaluatedProductCount
    val healthy = evaluated - lowStockProductCount - outOfStockProductCount
    val percent = if (evaluated == 0) 0 else
        (healthy.toLong() * 100L / evaluated.toLong()).toInt()
    return InventoryHealth(
        healthy, lowStockProductCount, outOfStockProductCount, notEvaluatedProductCount, percent
    )
}

/**
 * Percentage of active products that have a positive stock balance.
 * Reorder-point health is reported separately and must not be used as availability.
 */
fun calculateInventoryAvailabilityPercent(activeProductCount: Int, inStockProductCount: Int): Int {
    require(activeProductCount >= 0)
    require(inStockProductCount >= 0 && inStockProductCount <= activeProductCount)
    return if (activeProductCount == 0) 0 else
        (inStockProductCount.toLong() * 100L / activeProductCount.toLong()).toInt()
}

data class ReplenishmentForecast(
    val reorderPointMilliUnits: Long,
    val targetStockMilliUnits: Long,
    val suggestedOrderMilliUnits: Long,
    val daysOfCover: Long?
)

/**
 * Inventory alert for products with a positive balance at or below the calculated
 * reorder point. Zero-stock products are counted separately as out of stock.
 */
fun isBelowReorderPoint(
    soldLast90DaysMilliUnits: Long,
    currentStockMilliUnits: Long,
    leadTimeDays: Int,
    safetyStockDays: Int
): Boolean {
    if (currentStockMilliUnits <= 0L) return false
    val forecast = forecastReplenishment(
        soldLast90DaysMilliUnits,
        currentStockMilliUnits,
        leadTimeDays,
        safetyStockDays
    )
    return forecast.reorderPointMilliUnits > 0L &&
        currentStockMilliUnits <= forecast.reorderPointMilliUnits
}

/** A product is unavailable when its recorded balance is zero or negative. */
fun isOutOfStock(currentStockMilliUnits: Long): Boolean = currentStockMilliUnits <= 0L


/**
 * Uses 90-day net demand, supplier lead time, safety days, a 30-day planning
 * horizon and a 20% uncertainty margin. Quantities are returned in thousandths.
 */
fun forecastReplenishment(
    soldLast90DaysMilliUnits: Long,
    currentStockMilliUnits: Long,
    leadTimeDays: Int,
    safetyStockDays: Int,
    planningHorizonDays: Int = 30,
    bufferPercent: Int = 20
): ReplenishmentForecast {
    require(soldLast90DaysMilliUnits >= 0L && currentStockMilliUnits >= 0L)
    require(leadTimeDays in 1..365 && safetyStockDays in 0..365)
    require(planningHorizonDays in 1..365 && bufferPercent in 0..100)

    // Keep the 90-day rate as an exact rational value. Rounding the daily
    // demand to a fixed decimal scale before applying ceil/floor can move an
    // exact integer threshold by one unit for some valid sales histories.
    val numerator = java.math.BigInteger.valueOf(soldLast90DaysMilliUnits)
    val longMax = java.math.BigInteger.valueOf(Long.MAX_VALUE)
    fun boundedLong(value: java.math.BigInteger): Long =
        value.min(longMax).toLong()
    fun ceilDivide(value: java.math.BigInteger, divisor: java.math.BigInteger): java.math.BigInteger {
        if (value.signum() == 0) return java.math.BigInteger.ZERO
        return value.add(divisor).subtract(java.math.BigInteger.ONE).divide(divisor)
    }

    val reorderDays = leadTimeDays + safetyStockDays
    val targetDays = leadTimeDays + safetyStockDays + planningHorizonDays
    val reorderPoint = boundedLong(ceilDivide(
        numerator.multiply(java.math.BigInteger.valueOf(reorderDays.toLong())),
        java.math.BigInteger.valueOf(90L)
    ))
    val target = boundedLong(ceilDivide(
        numerator.multiply(java.math.BigInteger.valueOf(targetDays.toLong()))
            .multiply(java.math.BigInteger.valueOf(100L + bufferPercent)),
        java.math.BigInteger.valueOf(9_000L)
    ))
    val suggested = if (currentStockMilliUnits <= reorderPoint) {
        (target - currentStockMilliUnits).coerceAtLeast(0L)
    } else 0L
    val cover = if (soldLast90DaysMilliUnits == 0L) null else boundedLong(
        java.math.BigInteger.valueOf(currentStockMilliUnits)
            .multiply(java.math.BigInteger.valueOf(90L))
            .divide(numerator)
    )
    return ReplenishmentForecast(reorderPoint, target, suggested, cover)
}


/**
 * Forecasts the next month from the three most recent completed calendar months.
 * Missing months count as zero; the current partial month is always excluded.
 */
fun forecastNextMonthFromHistory(
    monthlySalesByMonth: Map<YearMonth, Long>,
    currentMonth: YearMonth
): SalesForecast? {
    if (monthlySalesByMonth.isEmpty()) return null
    val firstRequiredMonth = currentMonth.minusMonths(3)
    val earliestRecordedMonth = monthlySalesByMonth.keys.minOrNull() ?: return null
    if (earliestRecordedMonth.isAfter(firstRequiredMonth)) return null

    // Net monthly sales may be negative after returns/cancellations. Keep those
    // values intact in reporting, but a demand forecast cannot predict negative sales.
    val completedMonths = (3 downTo 1).map { offset ->
        (monthlySalesByMonth[currentMonth.minusMonths(offset.toLong())] ?: 0L).coerceAtLeast(0L)
    }
    return forecastNextMonth(completedMonths)
}
