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
}
