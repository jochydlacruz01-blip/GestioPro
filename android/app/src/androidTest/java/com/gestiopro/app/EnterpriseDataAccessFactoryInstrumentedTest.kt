package com.gestiopro.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gestiopro.app.data.local.GestionProDatabase
import com.gestiopro.app.data.local.RoomEnterpriseDataAccessFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies that the application composition root exposes the existing Room contracts
 * and that representative read adapters preserve the DAO results on an isolated database.
 */
@RunWith(AndroidJUnit4::class)
class EnterpriseDataAccessFactoryInstrumentedTest {
    private lateinit var database: GestionProDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            GestionProDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
        GestionProDatabase.closeInstance()
    }

    @Test
    fun factoryProvidesEveryExistingReadAndActionContract() {
        val access = RoomEnterpriseDataAccessFactory.create(database)

        assertNotNull(access.transactionHistoryReads)
        assertNotNull(access.lookupReads)
        assertNotNull(access.accountStatementReads)
        assertNotNull(access.operationalReads)
        assertNotNull(access.reportingReads)
        assertNotNull(access.configurationReads)
        assertNotNull(access.directoryActions)
        assertNotNull(access.stockAdjustmentActions)
        assertNotNull(access.expenseActions)
        assertNotNull(access.openingBalancePaymentActions)
        assertNotNull(access.transactionPaymentActions)
        assertNotNull(access.returnActions)
        assertNotNull(access.transactionActions)
        assertNotNull(access.financialActions)
        assertNotNull(access.cancellationActions)
    }

    @Test
    fun representativeReadAdaptersPreserveCurrentRoomResults() = runBlocking {
        val dao = database.gestionProDao()
        val access = RoomEnterpriseDataAccessFactory.create(database)

        assertEquals(dao.recentlySoldProducts(10), access.lookupReads.recentlySoldProducts(10))
        assertEquals(dao.allProducts(), access.operationalReads.allProducts())
        assertEquals(
            dao.salesForReturnSelection(),
            access.transactionHistoryReads.salesForReturnSelection()
        )
        assertEquals(
            dao.financialOperationCount(),
            access.configurationReads.financialOperationCount()
        )
        assertEquals(
            dao.dashboardSummary("2026-12-17"),
            access.reportingReads.dashboardSummary("2026-12-17")
        )
    }
}
