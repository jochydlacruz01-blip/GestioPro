package com.gestiopro.app.data.local

/**
 * Read boundary for operational lists and paginated histories used by the application shell.
 * The Room adapter preserves the existing legacy database scope; it does not provide tenant isolation.
 */
interface EnterpriseOperationalReadDataSource {
    suspend fun productionBatchesPage(limit: Int, offset: Int): List<ProductionBatchEntity>
    suspend fun productionBatchCount(): Int
    suspend fun stockMovementsPage(limit: Int, offset: Int): List<StockMovementEntity>
    suspend fun stockMovementCount(): Int
    suspend fun allCustomers(): List<CustomerEntity>
    suspend fun allProducts(): List<ProductEntity>
    suspend fun allSuppliers(): List<SupplierEntity>
    suspend fun salesPage(limit: Int, offset: Int): List<SaleEntity>
    suspend fun salesCount(): Int
    suspend fun purchasesPage(limit: Int, offset: Int): List<PurchaseEntity>
    suspend fun purchasesCount(): Int
    suspend fun expensesBetween(startInclusive: String, endExclusive: String): List<ExpenseEntity>
    suspend fun voidedExpensesBetween(startInclusive: String, endExclusive: String): List<ExpenseEntity>
    suspend fun openReceivables(): List<SaleEntity>
    suspend fun openPayables(): List<PurchaseEntity>
    suspend fun productDemandBetween(startInclusive: String, endExclusive: String): List<ProductDemand>
    suspend fun periodClosingForMonth(month: String): PeriodClosingEntity?
    suspend fun allPeriodClosings(): List<PeriodClosingEntity>
}

internal class RoomEnterpriseOperationalReadDataSource(
    private val dao: GestionProDao
) : EnterpriseOperationalReadDataSource {
    override suspend fun productionBatchesPage(limit: Int, offset: Int) = dao.productionBatchesPage(limit, offset)
    override suspend fun productionBatchCount() = dao.productionBatchCount()
    override suspend fun stockMovementsPage(limit: Int, offset: Int) = dao.stockMovementsPage(limit, offset)
    override suspend fun stockMovementCount() = dao.stockMovementCount()
    override suspend fun allCustomers() = dao.allCustomers()
    override suspend fun allProducts() = dao.allProducts()
    override suspend fun allSuppliers() = dao.allSuppliers()
    override suspend fun salesPage(limit: Int, offset: Int) = dao.salesPage(limit, offset)
    override suspend fun salesCount() = dao.salesCount()
    override suspend fun purchasesPage(limit: Int, offset: Int) = dao.purchasesPage(limit, offset)
    override suspend fun purchasesCount() = dao.purchasesCount()
    override suspend fun expensesBetween(startInclusive: String, endExclusive: String) = dao.expensesBetween(startInclusive, endExclusive)
    override suspend fun voidedExpensesBetween(startInclusive: String, endExclusive: String) = dao.voidedExpensesBetween(startInclusive, endExclusive)
    override suspend fun openReceivables() = dao.openReceivables()
    override suspend fun openPayables() = dao.openPayables()
    override suspend fun productDemandBetween(startInclusive: String, endExclusive: String) = dao.productDemandBetween(startInclusive, endExclusive)
    override suspend fun periodClosingForMonth(month: String) = dao.periodClosingForMonth(month)
    override suspend fun allPeriodClosings() = dao.allPeriodClosings()
}
