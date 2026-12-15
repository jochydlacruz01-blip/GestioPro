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
}
