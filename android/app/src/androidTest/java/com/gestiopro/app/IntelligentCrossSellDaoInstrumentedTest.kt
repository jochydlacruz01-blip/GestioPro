package com.gestiopro.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import com.gestiopro.app.data.local.GestionProDatabase
import com.gestiopro.app.data.local.ProductEntity
import com.gestiopro.app.data.local.SaleEntity
import com.gestiopro.app.data.local.SaleLineEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
// Exercises the real Room query against persisted sales and inventory rows.
class IntelligentCrossSellDaoInstrumentedTest {
    private lateinit var database: GestionProDatabase
    private val dao get() = database.gestionProDao()

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            GestionProDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
        GestionProDatabase.closeInstance()
    }

    @Test
    fun coPurchaseSuggestionsRankByDistinctSalesAndExcludeCartInactiveEmptyAndCancelledItems() = runBlocking {
        listOf(
            product("anchor", "SKU-A", "Producto ancla", 10_000L),
            product("frequent", "SKU-B", "Complemento frecuente", 10_000L),
            product("occasional", "SKU-C", "Complemento ocasional", 10_000L),
            product("cancelled-only", "SKU-D", "Solo venta anulada", 10_000L),
            product("inactive", "SKU-E", "Producto inactivo", 10_000L, active = false),
            product("empty", "SKU-F", "Sin existencia", 0L)
        ).forEach { dao.createProductWithOpeningStock(it) }

        recordSale("sale-b-1", "anchor", "frequent")
        recordSale("sale-b-2", "anchor", "frequent")
        recordSale("sale-c-1", "anchor", "occasional")
        recordSale("sale-cancelled", "anchor", "cancelled-only", status = "cancelled")
        recordSale("sale-inactive", "anchor", "inactive")
        recordSale("sale-empty", "anchor", "empty")

        assertEquals(
            listOf("frequent", "occasional"),
            dao.productsOftenBoughtWith(listOf("anchor"), 8).map { it.id }
        )
        assertEquals(
            listOf("frequent"),
            dao.productsOftenBoughtWith(listOf("anchor"), 1).map { it.id }
        )
        assertEquals(
            emptyList<String>(),
            dao.productsOftenBoughtWith(listOf("anchor", "frequent", "occasional"), 8).map { it.id }
        )
    }

    private suspend fun recordSale(
        saleId: String,
        anchorId: String,
        candidateId: String,
        status: String = "paid"
    ) {
        val timestamp = now()
        dao.insertSale(
            SaleEntity(
                id = saleId,
                customerId = null,
                subtotalCents = 20_000L,
                discountCents = 0L,
                totalCents = 20_000L,
                paidCents = if (status == "cancelled") 0L else 20_000L,
                balanceCents = if (status == "cancelled") 20_000L else 0L,
                status = status,
                createdAt = timestamp
            )
        )
        dao.insertSaleLines(
            listOf(
                line("$saleId-anchor", saleId, anchorId),
                line("$saleId-candidate", saleId, candidateId)
            )
        )
    }

    private fun product(
        id: String,
        sku: String,
        name: String,
        stock: Long,
        active: Boolean = true
    ) = ProductEntity(
        id = id,
        sku = sku,
        name = name,
        costCents = 5_000L,
        priceCents = 10_000L,
        stockMilliUnits = stock,
        active = active,
        updatedAt = now()
    )

    private fun line(id: String, saleId: String, productId: String) = SaleLineEntity(
        id = id,
        saleId = saleId,
        productId = productId,
        description = productId,
        quantityMilliUnits = 1_000L,
        unitPriceCents = 10_000L,
        lineTotalCents = 10_000L,
        unitCostCents = 5_000L,
        costSnapshotKnown = true
    )

    private fun now(): String = LocalDateTime.now().withNano(0).toString()
}
