package com.gestiopro.app.data.local

/**
 * Application command boundary for atomic sales, purchases and production batches.
 * The Room adapter preserves the existing transaction implementation and validation.
 */
internal interface EnterpriseTransactionActions {
    suspend fun createSaleWithInitialPayment(
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        initialPaymentCents: Long,
        paidAt: String,
        paymentMethod: String
    )

    suspend fun createPurchaseWithInitialPayment(
        purchase: PurchaseEntity,
        lines: List<PurchaseLineEntity>,
        initialPaymentCents: Long,
        paidAt: String,
        paymentMethod: String
    )

    suspend fun registerProductionBatch(
        batch: ProductionBatchEntity,
        consumptions: List<ProductionConsumptionEntity>
    )
}

/** Legacy adapter: no tenant/branch authorization is implied until trusted scope is introduced. */
internal class RoomEnterpriseTransactionActions(
    private val dao: GestionProDao
) : EnterpriseTransactionActions {
    override suspend fun createSaleWithInitialPayment(
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        initialPaymentCents: Long,
        paidAt: String,
        paymentMethod: String
    ) = dao.createSaleWithInitialPayment(sale, lines, initialPaymentCents, paidAt, paymentMethod)

    override suspend fun createPurchaseWithInitialPayment(
        purchase: PurchaseEntity,
        lines: List<PurchaseLineEntity>,
        initialPaymentCents: Long,
        paidAt: String,
        paymentMethod: String
    ) = dao.createPurchaseWithInitialPayment(purchase, lines, initialPaymentCents, paidAt, paymentMethod)

    override suspend fun registerProductionBatch(
        batch: ProductionBatchEntity,
        consumptions: List<ProductionConsumptionEntity>
    ) = dao.registerProductionBatch(batch, consumptions)
}
