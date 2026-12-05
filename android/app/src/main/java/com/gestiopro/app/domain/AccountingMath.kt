package com.gestiopro.app.domain

/** Net cash for a period: collections less customer refunds, supplier payments and expenses. */
fun calculateNetCashFlowCents(
    collectionsCents: Long,
    refundsCents: Long,
    supplierPaymentsCents: Long,
    expensesCents: Long
): Long {
    require(collectionsCents >= 0L && refundsCents >= 0L &&
        supplierPaymentsCents >= 0L && expensesCents >= 0L) {
        "Los movimientos de caja no pueden ser negativos."
    }
    return Math.subtractExact(
        Math.subtractExact(
            Math.subtractExact(collectionsCents, refundsCents),
            supplierPaymentsCents
        ),
        expensesCents
    )
}
