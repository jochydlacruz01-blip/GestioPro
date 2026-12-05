package com.gestiopro.app.domain

import kotlin.math.sqrt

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
        require(value.isFinite() && value <= Long.MAX_VALUE.toDouble()) {
            "La predicción supera el límite permitido."
        }
        return value.coerceAtLeast(0.0).toLong()
    }

    return SalesForecast(
        expectedCents = boundedLong(mean),
        lowerBoundCents = boundedLong(mean - margin),
        upperBoundCents = boundedLong(mean + margin),
        monthsUsed = sample.size
    )
}
