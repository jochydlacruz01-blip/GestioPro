package com.gestiopro.app.data.local

/** Read boundary for local configuration eligibility checks. */
interface EnterpriseConfigurationDataSource {
    suspend fun financialOperationCount(): Int
}

/** Behavior-preserving adapter over the current Room DAO. */
internal class RoomEnterpriseConfigurationDataSource(
    private val dao: GestionProDao
) : EnterpriseConfigurationDataSource {
    override suspend fun financialOperationCount() = dao.financialOperationCount()
}
