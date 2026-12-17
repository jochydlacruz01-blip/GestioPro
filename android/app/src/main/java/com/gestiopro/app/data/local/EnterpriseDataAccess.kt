package com.gestiopro.app.data.local

/**
 * Application-facing data access bundle.
 *
 * Compose receives only the existing read/action contracts. The Room DAO and concrete
 * adapters are assembled once here, outside the UI layer. This is a composition boundary,
 * not a tenant/branch authorization boundary; the current adapters retain legacy scope.
 */
internal data class EnterpriseDataAccess(
    val transactionHistoryReads: TransactionHistoryDataSource,
    val lookupReads: EnterpriseLookupDataSource,
    val accountStatementReads: AccountStatementDataSource,
    val operationalReads: EnterpriseOperationalReadDataSource,
    val reportingReads: EnterpriseReportingDataSource,
    val configurationReads: EnterpriseConfigurationDataSource,
    val directoryActions: EnterpriseDirectoryActions,
    val stockAdjustmentActions: EnterpriseStockAdjustmentActions,
    val expenseActions: EnterpriseExpenseActions,
    val openingBalancePaymentActions: EnterpriseOpeningBalancePaymentActions,
    val transactionPaymentActions: EnterpriseTransactionPaymentActions,
    val returnActions: EnterpriseReturnActions,
    val transactionActions: EnterpriseTransactionActions,
    val financialActions: EnterpriseFinancialActions,
    val cancellationActions: EnterpriseCancellationActions
)

/**
 * Room composition root for the current single-database application.
 *
 * Keep this factory behavior-preserving: all validation, SQL and transaction semantics
 * remain in the existing DAO methods. Future tenant-aware implementations must replace
 * this factory with dependencies built from a trusted authenticated scope.
 */
internal object RoomEnterpriseDataAccessFactory {
    fun create(database: GestionProDatabase): EnterpriseDataAccess {
        val dao = database.gestionProDao()
        return EnterpriseDataAccess(
            transactionHistoryReads = RoomTransactionHistoryDataSource(dao),
            lookupReads = RoomEnterpriseLookupDataSource(dao),
            accountStatementReads = RoomAccountStatementDataSource(dao),
            operationalReads = RoomEnterpriseOperationalReadDataSource(dao),
            reportingReads = RoomEnterpriseReportingDataSource(dao),
            configurationReads = RoomEnterpriseConfigurationDataSource(dao),
            directoryActions = RoomEnterpriseDirectoryActions(dao),
            stockAdjustmentActions = RoomEnterpriseStockAdjustmentActions(dao),
            expenseActions = RoomEnterpriseExpenseActions(dao),
            openingBalancePaymentActions = RoomEnterpriseOpeningBalancePaymentActions(dao),
            transactionPaymentActions = RoomEnterpriseTransactionPaymentActions(dao),
            returnActions = RoomEnterpriseReturnActions(dao),
            transactionActions = RoomEnterpriseTransactionActions(dao),
            financialActions = RoomEnterpriseFinancialActions(dao),
            cancellationActions = RoomEnterpriseCancellationActions(dao)
        )
    }
}
