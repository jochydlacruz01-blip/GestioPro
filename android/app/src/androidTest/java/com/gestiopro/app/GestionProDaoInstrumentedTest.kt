package com.gestiopro.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gestiopro.app.data.local.*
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
import java.time.format.DateTimeFormatter

@RunWith(AndroidJUnit4::class)
class GestionProDaoInstrumentedTest {
    private lateinit var database: GestionProDatabase
    private val dao: GestionProDao get() = database.gestionProDao()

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
    }

    @Test
    fun openingStockSaleAndPaymentKeepInventoryAndReceivableInSync() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        dao.createSaleWithLines(sale("sale-1", 10_000L), listOf(saleLine("sale-1")))

        val payment = dao.registerPayment("sale-1", 4_000L, now(), "Abono de prueba")

        assertTrue(payment is PaymentValidation.Accepted)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(6_000L, dao.saleById("sale-1")!!.balanceCents)
        val overpayment = dao.registerPayment("sale-1", 6_001L, now(), "Sobrepago")
        assertTrue(overpayment !is PaymentValidation.Accepted)
        assertEquals(6_000L, dao.saleById("sale-1")!!.balanceCents)
        assertEquals(1, dao.paymentHistoryForSale("sale-1").size)
        assertEquals(
            setOf("OPENING_BALANCE", "SALE"),
            dao.stockMovementsForProduct("product-1").map { it.movementType }.toSet()
        )
    }

    @Test
    fun customerRefundIsIncludedInTheReturnMonthCashAndSalesReports() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-2", 10_000L), listOf(saleLine("sale-2")))
        val payment = dao.registerPayment("sale-2", 10_000L, now(), "Pago completo")
        assertTrue(payment is PaymentValidation.Accepted)

        val returnId = "return-1"
        dao.createSaleReturn(
            SaleReturnEntity(returnId, "sale-2", 5_000L, "refund", "Producto devuelto", now()),
            listOf(SaleReturnLineEntity(
                id = "return-line-1",
                returnId = returnId,
                saleLineId = "line-sale-2",
                productId = "product-1",
                quantityMilliUnits = 500L,
                amountCents = 5_000L,
                costCents = 2_500L,
                condition = "restock"
            ))
        )

        val report = dao.periodReport(monthStart(), nextMonthStart())

        assertEquals(5_000L, report.salesCents)
        assertEquals(10_000L, report.collectionsCents)
        assertEquals(5_000L, report.refundsCents)
        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(2_500L, dao.periodProfit(monthStart(), nextMonthStart()).grossProfitCents)
    }

    @Test
    fun cancellingAnUnpaidSaleRestoresStockOnlyOnce() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-3", 10_000L), listOf(saleLine("sale-3")))

        dao.cancelUnpaidSale("sale-3", now())
        val secondAttempt = runCatching { dao.cancelUnpaidSale("sale-3", now()) }

        assertTrue(secondAttempt.isFailure)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("cancelled", dao.saleById("sale-3")!!.status)
    }

    @Test
    fun purchaseCancellationIsRejectedAfterPurchasedStockHasBeenSold() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-1", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now()),
            listOf(PurchaseLineEntity("purchase-line-1", "purchase-1", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        dao.createSaleWithLines(sale("sale-from-purchase", 10_000L), listOf(saleLine("sale-from-purchase")))

        val cancellation = runCatching { dao.cancelUnpaidPurchase("purchase-1", now()) }

        assertTrue(cancellation.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("open", dao.purchaseById("purchase-1")!!.status)
    }

    @Test
    fun voidedExpenseRemainsAuditableButDoesNotAffectReports() = runBlocking {
        val timestamp = now()
        dao.recordExpense(ExpenseEntity(
            id = "expense-1",
            category = "Transporte",
            description = "Gasto duplicado",
            amountCents = 2_500L,
            occurredAt = timestamp,
            paymentMethod = "Efectivo",
            note = "",
            createdAt = timestamp
        ))

        dao.voidExpense("expense-1", "Registro duplicado", timestamp)

        assertTrue(dao.expensesBetween(monthStart(), nextMonthStart()).isEmpty())
        val voided = dao.voidedExpensesBetween(monthStart(), nextMonthStart())
        assertEquals(1, voided.size)
        assertEquals("Registro duplicado", voided.single().voidReason)
        assertEquals(0L, dao.periodReport(monthStart(), nextMonthStart()).expensesCents)
    }

    @Test
    fun closedMonthRejectsRetroactiveExpense() = runBlocking {
        val closedMonth = LocalDate.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
        dao.closePeriod(closedMonth, now())
        val oldDate = "$closedMonth-15T12:00:00"
        val attempt = runCatching {
            dao.recordExpense(ExpenseEntity(
                id = "expense-closed",
                category = "Prueba",
                description = "No debe entrar",
                amountCents = 100L,
                occurredAt = oldDate,
                paymentMethod = "Efectivo",
                note = "",
                createdAt = now()
            ))
        }

        assertTrue(attempt.isFailure)
        assertTrue(attempt.exceptionOrNull()?.message.orEmpty().contains("período ya fue cerrado", ignoreCase = true))
    }

    private fun product(stock: Long) = ProductEntity(
        id = "product-1",
        sku = "SKU-1",
        name = "Producto de prueba",
        costCents = 5_000L,
        priceCents = 10_000L,
        stockMilliUnits = stock,
        active = true,
        updatedAt = now()
    )

    private fun sale(id: String, total: Long) = SaleEntity(
        id = id,
        customerId = null,
        subtotalCents = total,
        discountCents = 0L,
        totalCents = total,
        paidCents = 0L,
        balanceCents = total,
        status = "open",
        createdAt = now()
    )

    private fun saleLine(saleId: String) = SaleLineEntity(
        id = "line-$saleId",
        saleId = saleId,
        productId = "product-1",
        description = "Producto de prueba",
        quantityMilliUnits = 1_000L,
        unitPriceCents = 10_000L,
        lineTotalCents = 10_000L,
        unitCostCents = 5_000L,
        costSnapshotKnown = true
    )

    private fun now(): String = LocalDateTime.now().withNano(0).toString()
    private fun monthStart(): String = LocalDate.now().withDayOfMonth(1).toString()
    private fun nextMonthStart(): String = LocalDate.now().withDayOfMonth(1).plusMonths(1).toString()
}
