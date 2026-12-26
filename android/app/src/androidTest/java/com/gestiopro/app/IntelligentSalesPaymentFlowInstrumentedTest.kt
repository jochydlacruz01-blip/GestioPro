package com.gestiopro.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gestiopro.app.data.local.BankAccountEntity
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

    private suspend fun createTestBankAccount(id: String, timestamp: String): String {
        dao.createBankAccount(BankAccountEntity(
            id = id,
            bankName = "Banco de prueba",
            accountName = "Cuenta $id",
            accountNumber = "TEST" + id.filter { it.isLetterOrDigit() }.take(12).padEnd(4, '0'),
            accountType = "Ahorro",
            currency = "DOP",
            active = true,
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        return id
    }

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
    }

    // Verifies the real Room sale, payment ledger, and stock paths together.
    @Test
    fun discountedDeliverySaleTracksCashAndTransferCollectionsAndInventoryAtomically() = runBlocking {
        val createdAt = now()
        val bankAccountId = createTestBankAccount("bank-pos-mixed-payments", createdAt)
        dao.createCustomerWithOpeningBalance(
            CustomerEntity(id = "customer-1", name = "Cliente de prueba", createdAt = createdAt)
        )
        dao.createProductWithOpeningStock(
            ProductEntity(
                id = "product-1", sku = "POS-001", name = "Producto POS",
                costCents = 5_000L, priceCents = 11_000L,
                stockMilliUnits = 10_000L, updatedAt = createdAt,
                costCurrencyCode = "DOP", priceCurrencyCode = "DOP"
            )
        )

        // 22,000 subtotal - 5,000 discount + 3,000 delivery = 20,000 total.
        val sale = SaleEntity(
            id = "sale-pos-1", customerId = "customer-1",
            subtotalCents = 22_000L, discountCents = 5_000L,
            totalCents = 20_000L, paidCents = 0L, balanceCents = 20_000L,
            status = "open", createdAt = createdAt,
            dueAt = LocalDate.now().plusDays(30).toString(), deliveryCents = 3_000L,
            currencyCode = "DOP"
        )
        val line = SaleLineEntity(
            id = "sale-line-1", saleId = sale.id, productId = "product-1",
            description = "Producto POS", quantityMilliUnits = 2_000L,
            unitPriceCents = 11_000L, lineTotalCents = 22_000L,
            unitCostCents = 5_000L, costSnapshotKnown = true
        )

        dao.createSaleWithInitialPayment(
            sale = sale, lines = listOf(line), initialPaymentCents = 7_000L,
            paidAt = createdAt, paymentMethod = "Transferencia", bankAccountId = bankAccountId
        )

        val cashResult = dao.registerPayment(
            saleId = sale.id, amountCents = 5_000L, paidAt = now(),
            note = "Cobro combinado", paymentMethod = "Efectivo"
        )
        assertTrue(cashResult is PaymentValidation.Accepted)

        val transferResult = dao.registerPayment(
            saleId = sale.id, amountCents = 8_000L, paidAt = now(),
            note = "Cobro combinado", paymentMethod = "Transferencia", bankAccountId = bankAccountId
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

    @Test
    fun retryingTheSameSaleIdempotencyKeyDoesNotDuplicateSalePaymentOrStockMovement() = runBlocking {
        val createdAt = now()
        val bankAccountId = createTestBankAccount("bank-pos-idempotency-conflict", createdAt)
        dao.createCustomerWithOpeningBalance(
            CustomerEntity(id = "customer-idem", name = "Cliente idempotente", createdAt = createdAt)
        )
        dao.createProductWithOpeningStock(
            ProductEntity(
                id = "product-idem", sku = "POS-IDEM", name = "Producto idempotente",
                costCents = 2_000L, priceCents = 5_000L,
                stockMilliUnits = 5_000L, updatedAt = createdAt,
                costCurrencyCode = "DOP", priceCurrencyCode = "DOP"
            )
        )
        val sale = SaleEntity(
            id = "sale-idem-key", customerId = "customer-idem",
            subtotalCents = 10_000L, discountCents = 0L,
            totalCents = 10_000L, paidCents = 0L, balanceCents = 10_000L,
            status = "open", createdAt = createdAt,
            dueAt = LocalDate.now().plusDays(30).toString(), currencyCode = "DOP"
        )
        val line = SaleLineEntity(
            id = "line-idem-1", saleId = sale.id, productId = "product-idem",
            description = "Producto idempotente", quantityMilliUnits = 2_000L,
            unitPriceCents = 5_000L, lineTotalCents = 10_000L
        )

        val first = dao.createSaleWithInitialPaymentIdempotent(
            idempotencyKey = sale.id, sale = sale, lines = listOf(line),
            initialPaymentCents = 4_000L, paidAt = createdAt, paymentMethod = "Efectivo"
        )
        val retryWithNewTransientLineId = dao.createSaleWithInitialPaymentIdempotent(
            idempotencyKey = sale.id, sale = sale,
            lines = listOf(line.copy(id = "line-idem-retry")),
            initialPaymentCents = 4_000L, paidAt = createdAt, paymentMethod = "Efectivo"
        )

        assertTrue(first)
        assertTrue(!retryWithNewTransientLineId)
        assertEquals(3_000L, dao.findProduct("product-idem")!!.stockMilliUnits)
        assertEquals(1, dao.saleLinesForSale(sale.id).size)
        assertEquals(1, dao.paymentsForSale(sale.id).size)
        assertEquals(4_000L, dao.findSale(sale.id)!!.paidCents)
    }

    @Test
    fun reusingSaleIdempotencyKeyWithDifferentHeaderIsRejected() = runBlocking {
        val createdAt = now()
        dao.createCustomerWithOpeningBalance(
            CustomerEntity(id = "customer-conflict", name = "Cliente conflicto", createdAt = createdAt)
        )
        dao.createProductWithOpeningStock(
            ProductEntity(
                id = "product-conflict", sku = "POS-CONFLICT", name = "Producto conflicto",
                costCents = 1_000L, priceCents = 3_000L,
                stockMilliUnits = 4_000L, updatedAt = createdAt,
                costCurrencyCode = "DOP", priceCurrencyCode = "DOP"
            )
        )
        val sale = SaleEntity(
            id = "sale-conflict-key", customerId = "customer-conflict",
            subtotalCents = 3_000L, discountCents = 0L,
            totalCents = 3_000L, paidCents = 0L, balanceCents = 3_000L,
            status = "open", createdAt = createdAt,
            dueAt = LocalDate.now().plusDays(30).toString()
        , currencyCode = "DOP")
        val line = SaleLineEntity(
            id = "line-conflict-1", saleId = sale.id, productId = "product-conflict",
            description = "Producto conflicto", quantityMilliUnits = 1_000L,
            unitPriceCents = 3_000L, lineTotalCents = 3_000L
        )
        dao.createSaleWithInitialPaymentIdempotent(
            idempotencyKey = sale.id, sale = sale, lines = listOf(line),
            initialPaymentCents = 0L, paidAt = createdAt
        )

        val conflictingSale = sale.copy(subtotalCents = 6_000L, totalCents = 6_000L, balanceCents = 6_000L)
        val failed = runCatching {
            dao.createSaleWithInitialPaymentIdempotent(
                idempotencyKey = sale.id, sale = conflictingSale,
                lines = listOf(line.copy(lineTotalCents = 6_000L, unitPriceCents = 6_000L)),
                initialPaymentCents = 0L, paidAt = createdAt
            )
        }.isFailure

        assertTrue(failed)
        assertEquals(3_000L, dao.findProduct("product-conflict")!!.stockMilliUnits)
        assertEquals(3_000L, dao.findSale(sale.id)!!.totalCents)
    }

    @Test
    fun reusingSaleIdempotencyKeyWithDifferentInitialPaymentIsRejected() = runBlocking {
        val createdAt = now()
        val bankAccountId = createTestBankAccount("bank-pos-payment-conflict", createdAt)
        dao.createCustomerWithOpeningBalance(
            CustomerEntity(id = "customer-payment-conflict", name = "Cliente pago", createdAt = createdAt)
        )
        dao.createProductWithOpeningStock(
            ProductEntity(
                id = "product-payment-conflict", sku = "POS-PAYMENT", name = "Producto pago",
                costCents = 1_000L, priceCents = 5_000L,
                stockMilliUnits = 3_000L, updatedAt = createdAt,
                costCurrencyCode = "DOP", priceCurrencyCode = "DOP"
            )
        )
        val sale = SaleEntity(
            id = "sale-payment-conflict", customerId = "customer-payment-conflict",
            subtotalCents = 5_000L, discountCents = 0L,
            totalCents = 5_000L, paidCents = 0L, balanceCents = 5_000L,
            status = "open", createdAt = createdAt,
            dueAt = LocalDate.now().plusDays(30).toString()
        , currencyCode = "DOP")
        val line = SaleLineEntity(
            id = "line-payment-conflict", saleId = sale.id, productId = "product-payment-conflict",
            description = "Producto pago", quantityMilliUnits = 1_000L,
            unitPriceCents = 5_000L, lineTotalCents = 5_000L
        )
        dao.createSaleWithInitialPaymentIdempotent(
            idempotencyKey = sale.id, sale = sale, lines = listOf(line),
            initialPaymentCents = 1_000L, paidAt = createdAt, paymentMethod = "Efectivo"
        )

        val failed = runCatching {
            dao.createSaleWithInitialPaymentIdempotent(
                idempotencyKey = sale.id, sale = sale, lines = listOf(line),
                initialPaymentCents = 2_000L, paidAt = createdAt, paymentMethod = "Efectivo"
            )
        }.isFailure

        assertTrue(failed)

        val differentMethodRejected = runCatching {
            dao.createSaleWithInitialPaymentIdempotent(
                idempotencyKey = sale.id, sale = sale, lines = listOf(line),
                initialPaymentCents = 1_000L, paidAt = createdAt, paymentMethod = "Transferencia",
                bankAccountId = bankAccountId
            )
        }.isFailure

        assertTrue(differentMethodRejected)
        assertEquals(2_000L, dao.findProduct("product-payment-conflict")!!.stockMilliUnits)
        assertEquals(1_000L, dao.findSale(sale.id)!!.paidCents)
        assertEquals(1, dao.paymentsForSale(sale.id).size)
        assertEquals("Efectivo", dao.paymentsForSale(sale.id).single().paymentMethod)
    }

    private fun now(): String = LocalDateTime.now().withNano(0).toString()
}
