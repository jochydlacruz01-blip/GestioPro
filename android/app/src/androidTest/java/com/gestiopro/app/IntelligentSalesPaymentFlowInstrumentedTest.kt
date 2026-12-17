package com.gestiopro.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gestiopro.app.data.local.CustomerEntity
import com.gestiopro.app.data.local.GestionProDatabase
import com.gestiopro.app.data.local.ProductEntity
import com.gestiopro.app.data.local.SaleEntity
import com.gestiopro.app.data.local.SaleLineEntity
import com.gestiopro.app.domain.PaymentValidation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
class IntelligentSalesPaymentFlowInstrumentedTest {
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

    // Verifies the real Room sale, payment ledger, and stock paths together.
    @Test
    fun discountedDeliverySaleTracksCashAndTransferCollectionsAndInventoryAtomically() = runBlocking {
        val createdAt = now()
        dao.createCustomerWithOpeningBalance(
            CustomerEntity(id = "customer-1", name = "Cliente de prueba", createdAt = createdAt)
        )
        dao.createProductWithOpeningStock(
            ProductEntity(
                id = "product-1", sku = "POS-001", name = "Producto POS",
                costCents = 5_000L, priceCents = 11_000L,
                stockMilliUnits = 10_000L, updatedAt = createdAt
            )
        )

        // 22,000 subtotal - 5,000 discount + 3,000 delivery = 20,000 total.
        val sale = SaleEntity(
            id = "sale-pos-1", customerId = "customer-1",
            subtotalCents = 22_000L, discountCents = 5_000L,
            totalCents = 20_000L, paidCents = 0L, balanceCents = 20_000L,
            status = "open", createdAt = createdAt, deliveryCents = 3_000L
        )
        val line = SaleLineEntity(
            id = "sale-line-1", saleId = sale.id, productId = "product-1",
            description = "Producto POS", quantityMilliUnits = 2_000L,
            unitPriceCents = 11_000L, lineTotalCents = 22_000L,
            unitCostCents = 5_000L, costSnapshotKnown = true
        )

        dao.createSaleWithInitialPayment(
            sale = sale, lines = listOf(line), initialPaymentCents = 7_000L,
            paidAt = createdAt, paymentMethod = "Transferencia"
        )

        val cashResult = dao.registerPayment(
            saleId = sale.id, amountCents = 5_000L, paidAt = now(),
            note = "Cobro combinado", paymentMethod = "Efectivo"
        )
        assertTrue(cashResult is PaymentValidation.Accepted)

        val transferResult = dao.registerPayment(
            saleId = sale.id, amountCents = 8_000L, paidAt = now(),
            note = "Cobro combinado", paymentMethod = "Transferencia"
        )
        assertTrue(transferResult is PaymentValidation.Accepted)

        val savedSale = dao.findSale(sale.id)!!
        assertEquals(20_000L, savedSale.totalCents)
        assertEquals(20_000L, savedSale.paidCents)
        assertEquals(0L, savedSale.balanceCents)
        assertEquals("paid", savedSale.status)
        assertEquals(8_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        val payments = dao.paymentsForSale(sale.id)
        assertEquals(3, payments.size)
        assertEquals(15_000L, payments.filter { it.paymentMethod == "Transferencia" }.sumOf { it.amountCents })
        assertEquals(5_000L, payments.filter { it.paymentMethod == "Efectivo" }.sumOf { it.amountCents })
        assertEquals(20_000L, payments.sumOf { it.amountCents })

        // The existing financial report must separate physical cash from bank transfers.
        val businessDate = LocalDate.parse(createdAt.substring(0, 10))
        val report = dao.periodReport(businessDate.toString(), businessDate.plusDays(1).toString())
        assertEquals(5_000L, report.cashCollectionsCents)
        assertEquals(15_000L, report.nonCashCollectionsCents)
        assertEquals(20_000L, report.collectionsCents)
    }

    private fun now(): String = LocalDateTime.now().withNano(0).toString()
}
