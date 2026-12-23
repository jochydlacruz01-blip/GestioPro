package com.gestiopro.app.domain

/** Net cash for a period: collections less customer refunds, supplier payments and expenses. */
fun calculateNetCashFlowCents(
    collectionsCents: Long,
    refundsCents: Long,
    supplierPaymentsCents: Long,
    expensesCents: Long,
    supplierRefundsCents: Long = 0L
): Long {
    // Collections, supplier payments and expenses are net period flows: a reversal
    // or a void recorded in this period may legitimately make any of them negative.
    // Refund categories are stored as positive outflows/inflows and remain non-negative.
    require(refundsCents >= 0L && supplierRefundsCents >= 0L) {
        "Los reembolsos no pueden ser negativos."
    }
    return Math.addExact(
        Math.subtractExact(
            Math.subtractExact(
                Math.subtractExact(collectionsCents, refundsCents),
                supplierPaymentsCents
            ),
            expensesCents
        ),
        supplierRefundsCents
    )
}


/**
 * Allocates a line's net amount proportionally to returned milli-units.
 * Uses integer arithmetic and half-up rounding without overflowing Long.
 */
fun calculateProportionalAmountCents(
    totalAmountCents: Long,
    totalQuantityMilliUnits: Long,
    quantityMilliUnits: Long
): Long {
    require(totalAmountCents >= 0L && totalQuantityMilliUnits > 0L)
    require(quantityMilliUnits in 0L..totalQuantityMilliUnits)
    val numerator = java.math.BigInteger.valueOf(totalAmountCents)
        .multiply(java.math.BigInteger.valueOf(quantityMilliUnits))
    val denominator = java.math.BigInteger.valueOf(totalQuantityMilliUnits)
    val division = numerator.divideAndRemainder(denominator)
    val rounded = if (division[1].multiply(java.math.BigInteger.valueOf(2L)) >= denominator) {
        division[0].add(java.math.BigInteger.ONE)
    } else {
        division[0]
    }
    require(rounded <= java.math.BigInteger.valueOf(Long.MAX_VALUE)) { "El importe proporcional supera el rango permitido." }
    return rounded.toLong()
}

/** Gross profit less expenses entered for the same period; excludes unrecorded costs and taxes. */
fun calculateOperatingResultCents(grossProfitCents: Long, expensesCents: Long): Long {
    require(expensesCents >= 0L) { "Los gastos no pueden ser negativos." }
    return Math.subtractExact(grossProfitCents, expensesCents)
}
