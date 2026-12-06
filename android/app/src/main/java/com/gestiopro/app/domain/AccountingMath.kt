package com.gestiopro.app.domain

/** Net cash for a period: collections less customer refunds, supplier payments and expenses. */
fun calculateNetCashFlowCents(
    collectionsCents: Long,
    refundsCents: Long,
    supplierPaymentsCents: Long,
    expensesCents: Long,
    supplierRefundsCents: Long = 0L
): Long {
    require(collectionsCents >= 0L && refundsCents >= 0L &&
        supplierPaymentsCents >= 0L && expensesCents >= 0L && supplierRefundsCents >= 0L) {
        "Los movimientos de caja no pueden ser negativos."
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


/** Gross profit less expenses entered for the same period; excludes unrecorded costs and taxes. */
fun calculateOperatingResultCents(grossProfitCents: Long, expensesCents: Long): Long {
    require(expensesCents >= 0L) { "Los gastos no pueden ser negativos." }
    return Math.subtractExact(grossProfitCents, expensesCents)
}
