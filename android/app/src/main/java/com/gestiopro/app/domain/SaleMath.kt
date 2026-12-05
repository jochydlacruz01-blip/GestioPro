package com.gestiopro.app.domain

import java.math.BigInteger

/**
 * Calculates a line total from quantity in thousandths and unit price in cents.
 * Rounds half up to the nearest cent without floating-point arithmetic or overflow.
 */
fun calculateLineTotalCents(quantityMilliUnits: Long, unitPriceCents: Long): Long {
    require(quantityMilliUnits > 0) { "La cantidad debe ser mayor que cero." }
    require(unitPriceCents >= 0) { "El precio no puede ser negativo." }

    val numerator = BigInteger.valueOf(quantityMilliUnits)
        .multiply(BigInteger.valueOf(unitPriceCents))
    val divisor = BigInteger.valueOf(1_000L)
    val parts = numerator.divideAndRemainder(divisor)
    val rounded = if (parts[1].multiply(BigInteger.valueOf(2L)) >= divisor) {
        parts[0].add(BigInteger.ONE)
    } else {
        parts[0]
    }
    if (rounded > BigInteger.valueOf(Long.MAX_VALUE)) {
        throw ArithmeticException("El total de la línea excede el importe máximo permitido.")
    }
    return rounded.toLong()
}
