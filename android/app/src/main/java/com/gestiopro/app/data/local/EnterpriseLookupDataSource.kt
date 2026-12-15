package com.gestiopro.app.data.local

/**
 * Narrow read boundary for catalog lookups and legacy opening-balance account lists.
 * The Room adapter preserves current queries; it does not provide tenant/branch isolation.
 */
interface EnterpriseLookupDataSource {
    suspend fun findActiveProductByBarcode(barcode: String): ProductEntity?
    suspend fun recentlySoldProducts(limit: Int): List<ProductEntity>
    suspend fun openCustomerOpeningBalances(): List<OpeningBalanceAccountRow>
    suspend fun openSupplierOpeningBalances(): List<OpeningBalanceAccountRow>
}

/** Behavior-preserving adapter over the existing Room DAO. */
internal class RoomEnterpriseLookupDataSource(
    private val dao: GestionProDao
) : EnterpriseLookupDataSource {
    override suspend fun findActiveProductByBarcode(barcode: String) =
        dao.findActiveProductByBarcode(barcode)

    override suspend fun recentlySoldProducts(limit: Int) =
        dao.recentlySoldProducts(limit)

    override suspend fun openCustomerOpeningBalances() =
        dao.openCustomerOpeningBalances()

    override suspend fun openSupplierOpeningBalances() =
        dao.openSupplierOpeningBalances()
}


/**
 * Narrow command boundary for stock adjustments.
 * The caller supplies the original timestamp and operation ID unchanged.
 */
internal interface EnterpriseStockAdjustmentActions {
    suspend fun adjustStock(
        productId: String,
        delta: Long,
        reason: String,
        occurredAt: String,
        operationId: String
    )
}

/** Behavior-preserving Room adapter; authorization/scope is not yet implemented here. */
internal class RoomEnterpriseStockAdjustmentActions(
    private val dao: GestionProDao
) : EnterpriseStockAdjustmentActions {
    override suspend fun adjustStock(
        productId: String,
        delta: Long,
        reason: String,
        occurredAt: String,
        operationId: String
    ) {
        dao.adjustStock(productId, delta, reason, occurredAt, operationId)
    }
}
