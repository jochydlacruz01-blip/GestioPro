package com.gestiopro.app.data.local

/**
 * Narrow read boundary for inline sale/purchase history in Compose.
 * The Room implementation is legacy-scoped and does not provide tenant or branch isolation.
 */
interface TransactionHistoryDataSource {
    suspend fun saleReturnsForSale(saleId: String): List<SaleReturnEntity>
    suspend fun paymentHistoryForSale(saleId: String): List<PaymentEntity>
    suspend fun purchaseLinesForPurchase(purchaseId: String): List<PurchaseLineEntity>
    suspend fun findProduct(productId: String): ProductEntity?
    suspend fun purchaseReturnsForPurchase(purchaseId: String): List<PurchaseReturnEntity>
    suspend fun supplierPaymentsForPurchase(purchaseId: String): List<SupplierPaymentEntity>
    suspend fun saleLinesForSale(saleId: String): List<SaleLineEntity>
    suspend fun productionConsumptionsForBatch(batchId: String): List<ProductionConsumptionEntity>
    suspend fun returnedQuantityForSaleLine(lineId: String): Long
    suspend fun returnedAmountForSaleLine(lineId: String): Long
    suspend fun saleLineNetAmountCents(saleId: String, lineId: String): Long
    suspend fun returnedQuantityForPurchaseLine(lineId: String): Long
    suspend fun returnedAmountForPurchaseLine(lineId: String): Long
    suspend fun purchaseLineNetAmountCents(purchaseId: String, lineId: String): Long
    suspend fun salesForReturnSelection(): List<SaleEntity>
    suspend fun purchasesForReturnSelection(): List<PurchaseEntity>
}

/** Behavior-preserving adapter over the existing Room DAO. */
internal class RoomTransactionHistoryDataSource(
    private val dao: GestionProDao
) : TransactionHistoryDataSource {
    override suspend fun saleReturnsForSale(saleId: String) =
        dao.saleReturnsForSale(saleId)

    override suspend fun paymentHistoryForSale(saleId: String) =
        dao.paymentHistoryForSale(saleId)

    override suspend fun purchaseLinesForPurchase(purchaseId: String) =
        dao.purchaseLinesForPurchase(purchaseId)

    override suspend fun findProduct(productId: String) =
        dao.findProduct(productId)

    override suspend fun purchaseReturnsForPurchase(purchaseId: String) =
        dao.purchaseReturnsForPurchase(purchaseId)

    override suspend fun supplierPaymentsForPurchase(purchaseId: String) =
        dao.supplierPaymentsForPurchase(purchaseId)

    override suspend fun saleLinesForSale(saleId: String) =
        dao.saleLinesForSale(saleId)

    override suspend fun productionConsumptionsForBatch(batchId: String) =
        dao.productionConsumptionsForBatch(batchId)

    override suspend fun returnedQuantityForSaleLine(lineId: String) =
        dao.returnedQuantityForSaleLine(lineId)

    override suspend fun returnedAmountForSaleLine(lineId: String) =
        dao.returnedAmountForSaleLine(lineId)

    override suspend fun saleLineNetAmountCents(saleId: String, lineId: String) =
        dao.saleLineNetAmountCents(saleId, lineId)

    override suspend fun returnedQuantityForPurchaseLine(lineId: String) =
        dao.returnedQuantityForPurchaseLine(lineId)

    override suspend fun returnedAmountForPurchaseLine(lineId: String) =
        dao.returnedAmountForPurchaseLine(lineId)

    override suspend fun purchaseLineNetAmountCents(purchaseId: String, lineId: String) =
        dao.purchaseLineNetAmountCents(purchaseId, lineId)

    override suspend fun salesForReturnSelection() = dao.salesForReturnSelection()

    override suspend fun purchasesForReturnSelection() = dao.purchasesForReturnSelection()
}
