package com.gestiopro.app.data.local

/** Read boundary for inventory and account-aging reports. The Room adapter remains legacy-scoped. */
interface EnterpriseReportingDataSource {
    suspend fun inventoryMovementsReport(
        startInclusive: String,
        endExclusive: String,
        productId: String? = null
    ): List<InventoryMovementReportRow>

    suspend fun payablesAging(today: String): List<PayableAgingRow>

    suspend fun receivablesAging(today: String): List<ReceivableAgingRow>

    suspend fun periodReport(startInclusive: String, endExclusive: String): PeriodReport

    suspend fun periodProfit(startInclusive: String, endExclusive: String): PeriodProfit

    suspend fun periodTransactionsPage(
        startInclusive: String,
        endExclusive: String,
        limit: Int,
        offset: Int
    ): List<ReportTransactionRow>

    suspend fun cashOpeningBalancesPage(limit: Int, offset: Int): List<CashOpeningBalanceEntity>

    suspend fun bankOpeningBalancesPage(limit: Int, offset: Int): List<BankOpeningBalanceEntity>

    suspend fun bankBalanceAt(endExclusive: String): BankBalanceSnapshot

    suspend fun bankMovementsBetween(
        startInclusive: String,
        endExclusive: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<BankMovementRow>

    suspend fun dashboardSummary(localDate: String): DashboardSummary

    suspend fun monthlySalesTotals(): List<MonthlyAmount>

    suspend fun monthlyPurchaseTotals(): List<MonthlyAmount>

    suspend fun recentBusinessActivities(limit: Int): List<ReportTransactionRow>
}

/** Behavior-preserving adapter over the current Room queries. */
internal class RoomEnterpriseReportingDataSource(
    private val dao: GestionProDao
) : EnterpriseReportingDataSource {
    override suspend fun inventoryMovementsReport(
        startInclusive: String,
        endExclusive: String,
        productId: String?
    ) = dao.inventoryMovementsReport(startInclusive, endExclusive, productId)

    override suspend fun payablesAging(today: String) = dao.payablesAging(today)

    override suspend fun receivablesAging(today: String) = dao.receivablesAging(today)

    override suspend fun periodReport(startInclusive: String, endExclusive: String) =
        dao.periodReport(startInclusive, endExclusive)

    override suspend fun periodProfit(startInclusive: String, endExclusive: String) =
        dao.periodProfit(startInclusive, endExclusive)

    override suspend fun periodTransactionsPage(
        startInclusive: String,
        endExclusive: String,
        limit: Int,
        offset: Int
    ) = dao.periodTransactionsPage(startInclusive, endExclusive, limit, offset)

    override suspend fun cashOpeningBalancesPage(limit: Int, offset: Int) =
        dao.cashOpeningBalancesPage(limit, offset)

    override suspend fun bankOpeningBalancesPage(limit: Int, offset: Int) =
        dao.bankOpeningBalancesPage(limit, offset)

    override suspend fun bankBalanceAt(endExclusive: String) = dao.bankBalanceAt(endExclusive)

    override suspend fun bankMovementsBetween(
        startInclusive: String,
        endExclusive: String,
        limit: Int,
        offset: Int
    ) = dao.bankMovementsBetween(startInclusive, endExclusive, limit, offset)

    override suspend fun dashboardSummary(localDate: String) = dao.dashboardSummary(localDate)

    override suspend fun monthlySalesTotals() = dao.monthlySalesTotals()

    override suspend fun monthlyPurchaseTotals() = dao.monthlyPurchaseTotals()

    override suspend fun recentBusinessActivities(limit: Int) = dao.recentBusinessActivities(limit)
}
