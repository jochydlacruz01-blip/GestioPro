package com.gestiopro.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gestiopro.app.data.local.*
import com.gestiopro.app.domain.PaymentValidation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class GestionProDaoInstrumentedTest {
    private lateinit var database: GestionProDatabase
    private val isolatedContexts = mutableListOf<IsolatedInstrumentedContext>()
    private val dao: GestionProDao get() = database.gestionProDao()

    private suspend fun createTestBankAccount(id: String, timestamp: String = now()): String {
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

    private fun isolatedTestContext(): Context =
        IsolatedInstrumentedContext(ApplicationProvider.getApplicationContext<Context>())
            .also(isolatedContexts::add)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            GestionProDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @Test
    fun productionAndBackupImportShareACompleteSequentialRoomMigrationChain() {
        val migrations = GestionProDatabase.registeredMigrations()
            .associateBy { it.startVersion to it.endVersion }
        assertEquals(45, migrations.size)
        for (version in 1 until 46) {
            assertTrue(
                "Debe registrarse la migración Room $version → ${version + 1} en el arranque y en la importación de respaldos.",
                migrations.containsKey(version to (version + 1))
            )
        }
    }

    @Test
    fun monthlyClosingsAndAggregatedReportsRemainIndependentForDopAndUsd() = runBlocking {
        val month = LocalDate.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
        val start = month + "-01"
        val end = LocalDate.parse(start).plusMonths(1).toString()
        val occurredAt = month + "-15T10:00:00"
        dao.insertSale(sale("currency-period-dop", 12500L).copy(createdAt = occurredAt, currencyCode = "DOP"))
        dao.insertSale(sale("currency-period-usd", 27500L).copy(createdAt = occurredAt, currencyCode = "USD"))
        dao.recordExpense(ExpenseEntity(
            id = "currency-period-expense-dop", category = "Operativo",
            description = "Gasto DOP", amountCents = 2_000L,
            occurredAt = occurredAt, paymentMethod = "Efectivo", note = "",
            createdAt = occurredAt, currencyCode = "DOP"
        ))
        dao.recordExpense(ExpenseEntity(
            id = "currency-period-expense-usd", category = "Operativo",
            description = "Gasto USD", amountCents = 3_000L,
            occurredAt = occurredAt, paymentMethod = "Efectivo", note = "",
            createdAt = occurredAt, currencyCode = "USD"
        ))
        dao.recordPerformedServiceCharge(ServiceChargeEntity(
            id = "currency-period-service-dop", appointmentId = null, serviceId = null,
            customerId = null, description = "Servicio DOP", performedAt = occurredAt,
            amountCents = 1_500L, costCents = 0L, status = "open",
            createdAt = occurredAt, updatedAt = occurredAt, currencyCode = "DOP"
        ))
        dao.recordPerformedServiceCharge(ServiceChargeEntity(
            id = "currency-period-service-usd", appointmentId = null, serviceId = null,
            customerId = null, description = "Servicio USD", performedAt = occurredAt,
            amountCents = 2_500L, costCents = 0L, status = "open",
            createdAt = occurredAt, updatedAt = occurredAt, currencyCode = "USD"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "currency-period-purchase-dop", supplierId = null,
            subtotalCents = 10_000L, discountCents = 0L, totalCents = 10_000L,
            paidCents = 0L, balanceCents = 10_000L, status = "open",
            createdAt = occurredAt, currencyCode = "DOP"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "currency-period-purchase-usd", supplierId = null,
            subtotalCents = 15_000L, discountCents = 0L, totalCents = 15_000L,
            paidCents = 0L, balanceCents = 15_000L, status = "open",
            createdAt = occurredAt, currencyCode = "USD"
        ))
        dao.insertPayment(PaymentEntity(
            id = "currency-period-payment-dop", saleId = "currency-period-dop",
            amountCents = 5_000L, paidAt = occurredAt, note = "Cobro DOP",
            externalReference = null, paymentMethod = "Efectivo"
        ))
        dao.insertPayment(PaymentEntity(
            id = "currency-period-payment-usd", saleId = "currency-period-usd",
            amountCents = 6_000L, paidAt = occurredAt, note = "Cobro USD",
            externalReference = null, paymentMethod = "Efectivo"
        ))
        dao.insertSupplierPayment(SupplierPaymentEntity(
            id = "currency-period-supplier-payment-dop", purchaseId = "currency-period-purchase-dop",
            amountCents = 1_000L, paidAt = occurredAt, note = "Pago DOP",
            externalReference = null, paymentMethod = "Efectivo"
        ))
        dao.insertSupplierPayment(SupplierPaymentEntity(
            id = "currency-period-supplier-payment-usd", purchaseId = "currency-period-purchase-usd",
            amountCents = 2_000L, paidAt = occurredAt, note = "Pago USD",
            externalReference = null, paymentMethod = "Efectivo"
        ))
        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "currency-period-cash-dop", businessDate = start,
            amountCents = 10_000L, note = "Apertura DOP", createdAt = occurredAt,
            currencyCode = "DOP"
        ))
        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "currency-period-cash-usd", businessDate = "$month-02",
            amountCents = 20_000L, note = "Apertura USD", createdAt = "$month-02T10:00:00",
            currencyCode = "USD"
        ))
        repeat(9) { index ->
            dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
                id = "currency-period-cash-usd-$index",
                businessDate = "$month-02",
                amountCents = 20_000L,
                note = "Apertura USD histórica $index",
                createdAt = "$month-02T10:00:${(index + 1).toString().padStart(2, '0')}",
                currencyCode = "USD"
            ))
        }
        val dopBankAccountId = createTestBankAccount("currency-period-bank-dop", occurredAt)
        val usdBankAccountId = "currency-period-bank-usd"
        dao.createBankAccount(BankAccountEntity(
            id = usdBankAccountId, bankName = "Banco de prueba", accountName = "Cuenta USD",
            accountNumber = "TESTUSD", accountType = "Ahorro", currency = "USD",
            active = true, createdAt = occurredAt, updatedAt = occurredAt
        ))
        // Simulate an invalid historical transfer across currencies. It must remain
        // visible as unresolved, but must not be counted in either currency's cash.
        dao.insertCashBankTransfer(CashBankTransferEntity(
            id = "currency-period-cross-currency-transfer",
            direction = "BANK_TO_BANK", amountCents = 5_000L,
            occurredAt = occurredAt, note = "Transferencia histórica incompatible",
            createdAt = occurredAt, sourceBankAccountId = dopBankAccountId,
            destinationBankAccountId = usdBankAccountId
        ))
        val dopOpeningPage = dao.cashOpeningBalancesPageForCurrency("DOP", 10, 0)
        val usdOpeningPage = dao.cashOpeningBalancesPageForCurrency("USD", 10, 0)
        assertEquals(listOf("DOP"), dopOpeningPage.map { it.currencyCode }.distinct())
        assertEquals(10, usdOpeningPage.size)
        assertTrue(usdOpeningPage.all { it.currencyCode == "USD" })
        val dopReport = dao.periodReport(start, end, "DOP")
        val usdReport = dao.periodReport(start, end, "USD")
        val dopProfit = dao.periodProfit(start, end, "DOP")
        val usdProfit = dao.periodProfit(start, end, "USD")
        assertEquals(14_000L, dopReport.salesCents)
        assertEquals(30_000L, usdReport.salesCents)
        assertEquals(2_000L, dopReport.expensesCents)
        assertEquals(3_000L, usdReport.expensesCents)
        assertEquals(10_000L, dopReport.purchasesCents)
        assertEquals(15_000L, usdReport.purchasesCents)
        assertEquals(5_000L, dopReport.collectionsCents)
        assertEquals(6_000L, usdReport.collectionsCents)
        assertEquals(1_000L, dopReport.supplierPaymentsCents)
        assertEquals(2_000L, usdReport.supplierPaymentsCents)
        assertEquals("La apertura de caja DOP debe aparecer solo en el informe DOP.", 10_000L, dopReport.cashOpeningBalanceCents)
        assertEquals("La apertura de caja USD debe aparecer solo en el informe USD.", 20_000L, usdReport.cashOpeningBalanceCents)
        assertEquals(12_000L, dopReport.cashAvailableCents)
        assertEquals(21_000L, usdReport.cashAvailableCents)
        assertEquals(14_000L, dopProfit.grossProfitCents)
        assertEquals(30_000L, usdProfit.grossProfitCents)
        val dopStatus = dao.periodCurrencyStatus(start, end, "DOP")
        val usdStatus = dao.periodCurrencyStatus(start, end, "USD")
        assertEquals(1, dopStatus.knownCurrencyCount)
        assertEquals(1, usdStatus.knownCurrencyCount)
        assertEquals("La transferencia entre monedas distintas debe quedar sin asignar.", 1, dopStatus.unknownEntries)
        assertEquals("La transferencia entre monedas distintas debe quedar sin asignar.", 1, usdStatus.unknownEntries)
        val dopRows = dao.periodTransactionsPage(start, end, 100, 0, "DOP")
        val usdRows = dao.periodTransactionsPage(start, end, 100, 0, "USD")
        assertTrue(dopRows.isNotEmpty() && dopRows.all { it.currencyCode == "DOP" })
        assertTrue(usdRows.isNotEmpty() && usdRows.all { it.currencyCode == "USD" })
        val closedAt = LocalDateTime.now().toString()
        val dopClosing = dao.closePeriod(month, "DOP", closedAt)
        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "currency-period-usd-after-dop-close",
            businessDate = "$month-03",
            amountCents = 25_000L,
            note = "Apertura USD posterior al cierre DOP",
            createdAt = "$month-03T10:00:00",
            currencyCode = "USD"
        ))
        assertTrue("El cierre DOP no debe bloquear operaciones USD del mismo mes.", runCatching {
            dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
                id = "currency-period-dop-after-dop-close",
                businessDate = "$month-03",
                amountCents = 11_000L,
                note = "Apertura DOP posterior a su cierre",
                createdAt = "$month-03T10:00:01",
                currencyCode = "DOP"
            ))
        }.isFailure)
        val usdClosing = dao.closePeriod(month, "USD", closedAt)
        assertEquals("DOP", dopClosing.currencyCode)
        assertEquals("USD", usdClosing.currencyCode)
        assertEquals(14_000L, dao.periodClosingForMonth(month, "DOP")?.salesTotalCents)
        assertEquals(30_000L, dao.periodClosingForMonth(month, "USD")?.salesTotalCents)
        assertEquals(10_000L, dao.periodClosingForMonth(month, "DOP")?.purchasesTotalCents)
        assertEquals(15_000L, dao.periodClosingForMonth(month, "USD")?.purchasesTotalCents)
        assertTrue("No debe duplicar el cierre DOP del mismo mes.", runCatching {
            dao.closePeriod(month, "DOP", closedAt)
        }.isFailure)
    }

    @Test
    fun unknownCashOpeningStaysUnassignedAndDoesNotMixWithVerifiedCurrency() = runBlocking {
        val month = LocalDate.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
        val start = "$month-01"
        val end = LocalDate.parse(start).plusMonths(1).toString()
        val occurredAt = "$month-15T10:00:00"
        dao.insertSale(sale("unknown-cash-opening-sale", 15000L).copy(
            createdAt = occurredAt,
            currencyCode = "DOP"
        ))
        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "unknown-cash-opening",
            businessDate = start,
            amountCents = 45000L,
            note = "Apertura histórica no verificada",
            createdAt = occurredAt,
            currencyCode = null
        ))

        val status = dao.periodCurrencyStatus(start, end, "DOP")
        assertTrue("La apertura histórica sin moneda debe seguir identificada como desconocida.", status.unknownEntries > 0)
        assertEquals(null, dao.cashOpeningBalanceById("unknown-cash-opening")?.currencyCode)
        assertEquals(
            "El historial sin moneda debe seguir visible en la consulta de registros no asignados.",
            "unknown-cash-opening",
            dao.cashOpeningBalancesUnassignedPage(10, 0).single().id
        )
        assertTrue(
            dao.cashOpeningBalancesPageForCurrency("DOP", 10, 0).none { it.id == "unknown-cash-opening" }
        )
        val report = dao.periodReport(start, end, "DOP")
        assertEquals("La apertura desconocida no debe sumarse al saldo inicial DOP.", 0L, report.cashOpeningBalanceCents)
        assertFalse("La apertura desconocida no debe configurar el saldo inicial DOP.", report.cashOpeningConfigured)
        val closing = dao.closePeriod(month, "DOP", LocalDateTime.now().toString())
        assertEquals("DOP", closing.currencyCode)
        assertEquals(null, dao.cashOpeningBalanceById("unknown-cash-opening")?.currencyCode)
    }

    @Test
    fun historicalUnknownClosingIsPreservedAndCannotBeDuplicatedAsDopOrUsd() = runBlocking {
        val month = LocalDate.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
        dao.insertPeriodClosing(PeriodClosingEntity(
            id = "legacy-unknown-closing",
            month = month,
            salesTotalCents = 0L,
            collectionsCents = 0L,
            receivablesCents = 0L,
            purchasesTotalCents = 0L,
            supplierPaymentsCents = 0L,
            payablesCents = 0L,
            grossProfitCents = 0L,
            closedAt = LocalDateTime.now().toString(),
            currencyCode = null
        ))

        assertEquals(null, dao.periodClosingForMonth(month, "DOP"))
        assertEquals(null, dao.periodClosingForMonth(month, "USD"))
        assertTrue("Un cierre histórico sin moneda debe impedir crear un cierre DOP duplicado.", runCatching {
            dao.closePeriod(month, "DOP", LocalDateTime.now().toString())
        }.isFailure)
        assertTrue("Un cierre histórico sin moneda debe impedir crear un cierre USD duplicado.", runCatching {
            dao.closePeriod(month, "USD", LocalDateTime.now().toString())
        }.isFailure)
    }

    @Test
    fun freshEncryptedDatabaseEnforcesUnknownCurrencyClosingUniqueness() = runBlocking {
        val context = isolatedTestContext()
        GestionProDatabase.closeInstance()
        context.deleteDatabase("gestiopro-local.db")
        try {
            val persistentDao = GestionProDatabase.getInstance(context).gestionProDao()
            val month = LocalDate.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
            val closing = PeriodClosingEntity(
                id = "fresh-unknown-closing",
                month = month,
                salesTotalCents = 0L,
                collectionsCents = 0L,
                receivablesCents = 0L,
                purchasesTotalCents = 0L,
                supplierPaymentsCents = 0L,
                payablesCents = 0L,
                grossProfitCents = 0L,
                closedAt = LocalDateTime.now().toString(),
                currencyCode = null
            )
            persistentDao.insertPeriodClosing(closing)

            assertTrue(
                "Una base nueva también debe impedir un segundo cierre sin moneda en el mismo mes.",
                runCatching {
                    persistentDao.insertPeriodClosing(closing.copy(id = "fresh-unknown-closing-duplicate"))
                }.isFailure
            )
            assertEquals(
                1,
                persistentDao.allPeriodClosings().count { it.month == month && it.currencyCode == null }
            )
        } finally {
            GestionProDatabase.closeInstance()
            context.deleteDatabase("gestiopro-local.db")
        }
    }

    @Test
    fun migrationThirtySixToThirtySevenCreatesInternalTransferTableAndIndexIdempotently() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS cash_bank_transfers")

        GestionProDatabase.MIGRATION_36_37.migrate(db)
        db.execSQL("""
            INSERT INTO cash_bank_transfers(id, direction, amountCents, occurredAt, note, createdAt)
            VALUES('migration-transfer', 'CASH_TO_BANK', 12500, '2026-12-20T10:00:00', 'Depósito', '2026-12-20T10:00:00')
        """.trimIndent())

        GestionProDatabase.MIGRATION_36_37.migrate(db)
        val count = db.query("SELECT COUNT(*) FROM cash_bank_transfers").use {
            assertTrue(it.moveToFirst())
            it.getInt(0)
        }
        val indexCount = db.query("""
            SELECT COUNT(*) FROM sqlite_master
            WHERE type = 'index' AND name = 'index_cash_bank_transfers_occurredAt'
        """.trimIndent()).use {
            assertTrue(it.moveToFirst())
            it.getInt(0)
        }
        assertEquals(1, count)
        assertEquals(1, indexCount)
    }

    @Test
    fun internalCashBankTransfersReconcileBothBalancesWithoutCreatingIncomeOrExpense() = runBlocking {
        val timestamp = now()
        val today = LocalDate.now()
        val start = today.toString()
        val end = today.plusDays(1).toString()
        val startAt = start + "T00:00:00"
        val endAt = end + "T00:00:00"
        val bankAccountId = createTestBankAccount("transfer-bank-account", timestamp)

        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "transfer-cash-opening", businessDate = today.minusDays(1).toString(),
            amountCents = 100_000L, note = "Caja inicial", createdAt = timestamp
        ))
        dao.recordBankAccountOpeningBalance(BankAccountOpeningBalanceEntity(
            id = "transfer-bank-opening", bankAccountId = bankAccountId,
            businessDate = today.minusDays(1).toString(), amountCents = 200_000L,
            note = "Banco inicial", createdAt = timestamp
        ))

        dao.recordBankAccountTransfer(CashBankTransferEntity(
            id = "cash-bank-deposit-test", direction = "CASH_TO_BANK",
            amountCents = 30_000L, occurredAt = timestamp, note = "Depósito de prueba", createdAt = timestamp,
            destinationBankAccountId = bankAccountId
        ), "DOP")
        val withdrawalAt = LocalDateTime.parse(timestamp).plusSeconds(1).toString()
        dao.recordBankAccountTransfer(CashBankTransferEntity(
            id = "cash-bank-withdrawal-test", direction = "BANK_TO_CASH",
            amountCents = 10_000L, occurredAt = withdrawalAt, note = "Retiro de prueba", createdAt = withdrawalAt,
            sourceBankAccountId = bankAccountId
        ), "DOP")

        val report = dao.periodReport(start, end)
        val bank = dao.bankBalanceAt(end)
        val cashRows = dao.periodTransactionsPage(startAt, endAt, 100, 0)
            .filter { it.operationType.contains("Depósito") || it.operationType.contains("Retiro") }
        val bankRows = dao.bankMovementsBetween(startAt, endAt, 100, 0)

        assertEquals(80_000L, report.cashAvailableCents)
        assertEquals(220_000L, bank.availableCents)
        assertEquals(300_000L, report.cashAvailableCents + bank.availableCents)
        assertEquals(-20_000L, cashRows.sumOf { it.cashImpactCents })
        assertEquals(20_000L, bankRows.sumOf { it.impactCents })
        assertEquals(2, cashRows.size)
        assertEquals(2, bankRows.size)
        assertEquals(0L, report.salesCents)
        assertEquals(0L, report.purchasesCents)
        assertEquals(0L, report.expensesCents)
        assertEquals(0L, report.refundsCents)
        assertEquals(0L, report.cashCollectionsCents)
        assertEquals(0L, report.cashSupplierPaymentsCents)
        assertEquals(0L, report.cashExpensesCents)
        assertTrue(bankRows.any { it.operationType == "Depósito de caja a banco" && it.impactCents == 30_000L })
        assertTrue(bankRows.any { it.operationType == "Retiro de banco a caja" && it.impactCents == -10_000L })
        assertTrue(runCatching {
            dao.recordBankAccountTransfer(CashBankTransferEntity(
                id = "cash-bank-deposit-test", direction = "CASH_TO_BANK",
                amountCents = 30_000L, occurredAt = timestamp, note = "Duplicado", createdAt = timestamp,
                destinationBankAccountId = bankAccountId
            ), "DOP")
        }.isFailure)
        assertTrue(runCatching {
            dao.recordBankAccountTransfer(CashBankTransferEntity(
                id = "invalid-cash-bank-transfer", direction = "CASH_TO_BANK",
                amountCents = 0L, occurredAt = timestamp, note = "", createdAt = timestamp,
                destinationBankAccountId = bankAccountId
            ), "DOP")
        }.isFailure)
        assertTrue(runCatching {
            dao.recordBankAccountTransfer(CashBankTransferEntity(
                id = "invalid-transfer-direction", direction = "OTHER",
                amountCents = 1_000L, occurredAt = timestamp, note = "", createdAt = timestamp
            ), "DOP")
        }.isFailure)
    }

    @Test
    fun internalTransferReversalsAreExactIdempotentAndRestoreCashAndBankBalances() = runBlocking {
        val timestamp = now()
        val today = LocalDate.now()
        val start = today.toString()
        val end = today.plusDays(1).toString()
        val bankA = createTestBankAccount("transfer-reversal-bank-a", timestamp)
        val bankB = createTestBankAccount("transfer-reversal-bank-b", timestamp)

        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "transfer-reversal-cash-opening",
            businessDate = today.minusDays(1).toString(),
            amountCents = 100_000L,
            note = "Saldo inicial de caja",
            createdAt = timestamp
        ))
        dao.recordBankAccountOpeningBalance(BankAccountOpeningBalanceEntity(
            id = "transfer-reversal-bank-a-opening",
            bankAccountId = bankA,
            businessDate = today.minusDays(1).toString(),
            amountCents = 200_000L,
            note = "Saldo inicial A",
            createdAt = timestamp
        ))
        dao.recordBankAccountOpeningBalance(BankAccountOpeningBalanceEntity(
            id = "transfer-reversal-bank-b-opening",
            bankAccountId = bankB,
            businessDate = today.minusDays(1).toString(),
            amountCents = 150_000L,
            note = "Saldo inicial B",
            createdAt = timestamp
        ))

        val deposit = CashBankTransferEntity(
            id = "transfer-reversal-deposit",
            direction = "CASH_TO_BANK",
            amountCents = 30_000L,
            occurredAt = timestamp,
            note = "Depósito original",
            createdAt = timestamp,
            destinationBankAccountId = bankA
        )
        dao.recordBankAccountTransfer(deposit, "DOP")
        val tooEarlyReversalAt = LocalDateTime.parse(timestamp).minusSeconds(1).toString()
        assertTrue(
            "Una reversión no puede preceder al movimiento original ni siquiera dentro del mismo día.",
            runCatching {
                dao.reverseCashBankTransfer(
                    deposit.id, "transfer-reversal-too-early", tooEarlyReversalAt, "Fecha anterior"
                )
            }.isFailure
        )
        val depositReversedAt = LocalDateTime.parse(timestamp).plusSeconds(1).toString()
        val depositReversal = dao.reverseCashBankTransfer(
            deposit.id, "transfer-reversal-deposit-reversal", depositReversedAt, "Depósito duplicado"
        )
        assertEquals("BANK_TO_CASH", depositReversal.direction)
        assertEquals(bankA, depositReversal.sourceBankAccountId)
        assertEquals(null, depositReversal.destinationBankAccountId)
        assertEquals(deposit.amountCents, depositReversal.amountCents)
        assertEquals(deposit.id, depositReversal.reversalOfTransferId)
        assertEquals(
            depositReversal,
            dao.reverseCashBankTransfer(
                deposit.id, "transfer-reversal-deposit-reversal", depositReversedAt, "Depósito duplicado"
            )
        )
        assertTrue(
            "Un reintento con motivo diferente no debe aceptar una reversión distinta.",
            runCatching {
                dao.reverseCashBankTransfer(
                    deposit.id, "transfer-reversal-deposit-reversal", depositReversedAt, "Otro motivo"
                )
            }.isFailure
        )
        assertTrue(
            "Un reintento con una fecha distinta no debe reutilizar silenciosamente otra reversión.",
            runCatching {
                dao.reverseCashBankTransfer(
                    deposit.id,
                    "transfer-reversal-deposit-reversal",
                    LocalDateTime.parse(depositReversedAt).plusSeconds(1).toString(),
                    "Depósito duplicado"
                )
            }.isFailure
        )
        assertTrue(
            "Un reintento con otro identificador no debe aceptar la reversión anterior.",
            runCatching {
                dao.reverseCashBankTransfer(
                    deposit.id, "transfer-reversal-deposit-reversal-new-id", depositReversedAt, "Depósito duplicado"
                )
            }.isFailure
        )
        assertTrue(
            "Una reversión no puede revertirse nuevamente.",
            runCatching {
                dao.reverseCashBankTransfer(
                    depositReversal.id, "transfer-reversal-of-reversal", depositReversedAt, "Segundo intento"
                )
            }.isFailure
        )
        assertEquals(deposit, dao.cashBankTransferById(deposit.id))

        val interbankAt = LocalDateTime.parse(timestamp).plusSeconds(2).toString()
        val interbank = CashBankTransferEntity(
            id = "transfer-reversal-between-banks",
            direction = "BANK_TO_BANK",
            amountCents = 10_000L,
            occurredAt = interbankAt,
            note = "Transferencia entre cuentas",
            createdAt = interbankAt,
            sourceBankAccountId = bankA,
            destinationBankAccountId = bankB
        )
        dao.recordBankAccountTransfer(interbank, "DOP")
        val interbankReversedAt = LocalDateTime.parse(timestamp).plusSeconds(3).toString()
        val interbankReversal = dao.reverseCashBankTransfer(
            interbank.id, "transfer-reversal-between-banks-reversal", interbankReversedAt, "Cuenta incorrecta"
        )
        assertEquals("BANK_TO_BANK", interbankReversal.direction)
        assertEquals(bankB, interbankReversal.sourceBankAccountId)
        assertEquals(bankA, interbankReversal.destinationBankAccountId)
        assertEquals(interbank.id, interbankReversal.reversalOfTransferId)

        val balances = dao.bankAccountBalancesAt(end)
        assertEquals(200_000L, balances.single { it.accountId == bankA }.availableCents)
        assertEquals(150_000L, balances.single { it.accountId == bankB }.availableCents)
        assertEquals(350_000L, dao.bankBalanceAt(end).availableCents)
        val report = dao.periodReport(start, end)
        assertEquals(100_000L, report.cashAvailableCents)
        assertEquals(0L, report.salesCents)
        assertEquals(0L, report.purchasesCents)
        assertEquals(0L, report.expensesCents)
        assertEquals(0L, report.refundsCents)
        assertEquals(
            4,
            dao.cashBankTransfersBetween(start, end).size
        )
    }

    @Test
    fun internalTransfersCannotBeRecordedOrReversedInsideAClosedPeriod() = runBlocking {
        val timestamp = now()
        val today = LocalDate.now()
        val closedMonth = today.minusMonths(1).withDayOfMonth(1)
        val monthKey = closedMonth.toString().take(7)
        val accountId = createTestBankAccount("closed-period-transfer-bank", timestamp)
        dao.insertPeriodClosing(PeriodClosingEntity(
            id = "closed-period-transfer-closing",
            month = monthKey,
            salesTotalCents = 0L,
            collectionsCents = 0L,
            receivablesCents = 0L,
            purchasesTotalCents = 0L,
            supplierPaymentsCents = 0L,
            payablesCents = 0L,
            grossProfitCents = 0L,
            closedAt = timestamp,
            currencyCode = "DOP"
        ))

        val originalAt = closedMonth.plusDays(10).atTime(10, 0).toString()
        val original = CashBankTransferEntity(
            id = "historical-transfer-for-reversal",
            direction = "CASH_TO_BANK",
            amountCents = 5_000L,
            occurredAt = originalAt,
            note = "Movimiento histórico",
            createdAt = originalAt,
            destinationBankAccountId = accountId
        )
        assertTrue(
            "No se debe registrar un depósito retroactivo dentro de un período cerrado.",
            runCatching { dao.recordBankAccountTransfer(original, "DOP") }.isFailure
        )
        assertTrue(
            "Tampoco se deben registrar movimientos de caja históricos en un período cerrado.",
            runCatching {
                dao.recordCashBankTransfer(original.copy(
                    id = "historical-cash-transfer",
                    destinationBankAccountId = null
                ))
            }.isFailure
        )

        // Simulate an existing legacy transfer that predates the period closing.
        dao.insertCashBankTransfer(original)
        val reversalInsideClosedMonth = closedMonth.plusDays(11).atTime(10, 0).toString()
        assertTrue(
            "La reversión no puede alterar retroactivamente un mes ya cerrado.",
            runCatching {
                dao.reverseCashBankTransfer(
                    original.id, "closed-month-reversal", reversalInsideClosedMonth, "Corrección"
                )
            }.isFailure
        )

        val currentReversal = dao.reverseCashBankTransfer(
            original.id, "open-month-reversal", timestamp, "Corrección en período abierto"
        )
        assertEquals(original.id, currentReversal.reversalOfTransferId)
        assertEquals("BANK_TO_CASH", currentReversal.direction)
    }

    @After
    fun tearDown() {
        database.close()
        GestionProDatabase.closeInstance()
        isolatedContexts.forEach(IsolatedInstrumentedContext::cleanup)
        isolatedContexts.clear()
    }

    @Test
    fun migrationTwelveToThirteenAddsSupplierIdAndIndexPreservingLegacyProducts() {
        val db = database.openHelper.writableDatabase
        // Room abre el fixture en v26; reconstruimos solo products con su esquema histórico v12.
        db.execSQL("PRAGMA foreign_keys=OFF")
        db.execSQL("DROP TABLE products")
        db.execSQL("""
            CREATE TABLE products (
                id TEXT NOT NULL PRIMARY KEY,
                sku TEXT NOT NULL,
                name TEXT NOT NULL,
                costCents INTEGER NOT NULL,
                priceCents INTEGER NOT NULL,
                stockMilliUnits INTEGER NOT NULL,
                active INTEGER NOT NULL DEFAULT 1,
                updatedAt TEXT NOT NULL,
                leadTimeDays INTEGER NOT NULL DEFAULT 7,
                safetyStockDays INTEGER NOT NULL DEFAULT 7,
                description TEXT NOT NULL DEFAULT ''
            )
        """.trimIndent())
        db.execSQL("""
            INSERT INTO products (
                id, sku, name, costCents, priceCents, stockMilliUnits,
                active, updatedAt, leadTimeDays, safetyStockDays, description
            ) VALUES (
                'legacy-product-12', 'SKU-12', 'Producto histórico', 1250, 2500, 3750,
                1, '2026-08-15T10:30:00', 9, 4, 'Descripción preservada'
            )
        """.trimIndent())

        GestionProDatabase.MIGRATION_12_13.migrate(db)

        val product = db.query("""
            SELECT id, sku, name, costCents, priceCents, stockMilliUnits,
                   active, updatedAt, leadTimeDays, safetyStockDays, description, supplierId
            FROM products WHERE id = 'legacy-product-12'
        """.trimIndent()).use { cursor ->
            assertTrue("El producto anterior a v13 debe conservarse.", cursor.moveToFirst())
            listOf(
                cursor.getString(0), cursor.getString(1), cursor.getString(2),
                cursor.getLong(3), cursor.getLong(4), cursor.getLong(5),
                cursor.getInt(6), cursor.getString(7), cursor.getInt(8),
                cursor.getInt(9), cursor.getString(10),
                if (cursor.isNull(11)) null else cursor.getString(11)
            )
        }
        assertEquals(
            listOf("legacy-product-12", "SKU-12", "Producto histórico", 1250L, 2500L,
                3750L, 1, "2026-08-15T10:30:00", 9, 4, "Descripción preservada", null),
            product
        )

        val supplierIdColumn = db.query("PRAGMA table_info(products)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            var found = false
            while (cursor.moveToNext()) if (cursor.getString(nameIndex) == "supplierId") found = true
            found
        }
        assertTrue("La columna supplierId debe existir tras la migración.", supplierIdColumn)

        val supplierIndex = db.query("PRAGMA index_list(products)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            var found = false
            while (cursor.moveToNext()) if (cursor.getString(nameIndex) == "index_products_supplierId") found = true
            found
        }
        assertTrue("Debe crearse el índice index_products_supplierId.", supplierIndex)
    }

    @Test
    fun migrationThirteenToFourteenCreatesPurchaseReturnsSchemaIndexesAndForeignKeys() {
        val db = database.openHelper.writableDatabase
        // Room's in-memory database is created at the current schema version (26).
        // Remove current-version tables so this test exercises the 13->14 DDL itself.
        db.execSQL("PRAGMA foreign_keys=OFF")
        db.execSQL("DROP TABLE IF EXISTS purchase_return_lines")
        db.execSQL("DROP TABLE IF EXISTS purchase_returns")
        db.execSQL("DROP TABLE IF EXISTS purchase_lines")
        db.execSQL("DROP TABLE IF EXISTS purchases")
        db.execSQL("DROP TABLE IF EXISTS products")
        db.execSQL("CREATE TABLE purchases (id TEXT NOT NULL PRIMARY KEY)")
        db.execSQL("CREATE TABLE purchase_lines (id TEXT NOT NULL PRIMARY KEY)")
        db.execSQL("CREATE TABLE products (id TEXT NOT NULL PRIMARY KEY)")
        db.execSQL("INSERT INTO purchases (id) VALUES ('legacy-purchase-13')")
        db.execSQL("INSERT INTO purchase_lines (id) VALUES ('legacy-line-13')")
        db.execSQL("INSERT INTO products (id) VALUES ('legacy-product-13')")

        GestionProDatabase.MIGRATION_13_14.migrate(db)

        db.execSQL("""
            INSERT INTO purchase_returns
            (id, purchaseId, amountCents, settlement, reason, createdAt)
            VALUES ('legacy-return-13', 'legacy-purchase-13', 2500, 'CREDIT', 'damaged', '2026-09-01')
        """.trimIndent())
        db.execSQL("""
            INSERT INTO purchase_return_lines
            (id, returnId, purchaseLineId, productId, quantityMilliUnits, amountCents)
            VALUES ('legacy-return-line-13', 'legacy-return-13', 'legacy-line-13', 'legacy-product-13', 1000, 2500)
        """.trimIndent())

        val preserved = db.query("""
            SELECT r.purchaseId, r.amountCents, r.settlement, l.purchaseLineId,
                   l.productId, l.quantityMilliUnits, l.amountCents
            FROM purchase_returns r
            JOIN purchase_return_lines l ON l.returnId = r.id
            WHERE r.id = 'legacy-return-13'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getString(0), cursor.getLong(1), cursor.getString(2),
                cursor.getString(3), cursor.getString(4), cursor.getLong(5), cursor.getLong(6))
        }
        assertEquals(listOf("legacy-purchase-13", 2500L, "CREDIT", "legacy-line-13",
            "legacy-product-13", 1000L, 2500L), preserved)

        val expectedIndexes = setOf(
            "index_purchase_returns_purchaseId",
            "index_purchase_returns_createdAt",
            "index_purchase_return_lines_returnId",
            "index_purchase_return_lines_purchaseLineId",
            "index_purchase_return_lines_productId"
        )
        val actualIndexes = mutableSetOf<String>()
        listOf("purchase_returns", "purchase_return_lines").forEach { table ->
            db.query("PRAGMA index_list($table)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) actualIndexes.add(cursor.getString(nameIndex))
            }
        }
        assertTrue("Faltan índices de la migración: ${expectedIndexes - actualIndexes}",
            actualIndexes.containsAll(expectedIndexes))

        val foreignKeys = mutableSetOf<String>()
        listOf("purchase_returns", "purchase_return_lines").forEach { table ->
            db.query("PRAGMA foreign_key_list($table)").use { cursor ->
                val tableIndex = cursor.getColumnIndexOrThrow("table")
                val fromIndex = cursor.getColumnIndexOrThrow("from")
                val toIndex = cursor.getColumnIndexOrThrow("to")
                while (cursor.moveToNext()) {
                    foreignKeys.add("${table}.${cursor.getString(fromIndex)}->${cursor.getString(tableIndex)}.${cursor.getString(toIndex)}")
                }
            }
        }
        assertEquals(setOf(
            "purchase_returns.purchaseId->purchases.id",
            "purchase_return_lines.returnId->purchase_returns.id",
            "purchase_return_lines.purchaseLineId->purchase_lines.id",
            "purchase_return_lines.productId->products.id"
        ), foreignKeys)

        GestionProDatabase.MIGRATION_13_14.migrate(db)
        val rowCount = db.query("SELECT COUNT(*) FROM purchase_return_lines").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getInt(0)
        }
        assertEquals(1, rowCount)
    }

    @Test
    fun migrationFourteenToFifteenAddsSupplierRefundsAndPreservesClosingRows() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS period_closings")
        db.execSQL("""CREATE TABLE period_closings (
            id TEXT NOT NULL PRIMARY KEY,
            period TEXT NOT NULL,
            salesTotalCents INTEGER NOT NULL
        )""")
        db.execSQL("""INSERT INTO period_closings (id, period, salesTotalCents)
            VALUES ('legacy-closing-14', '2026-09', 125000)""")

        GestionProDatabase.MIGRATION_14_15.migrate(db)

        val closing = db.query("""
            SELECT period, salesTotalCents, supplierRefundsCents
            FROM period_closings WHERE id = 'legacy-closing-14'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getString(0), cursor.getLong(1), cursor.getLong(2))
        }
        assertEquals(listOf("2026-09", 125000L, 0L), closing)

        var foundColumn = false
        db.query("PRAGMA table_info(period_closings)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            val notNullIndex = cursor.getColumnIndexOrThrow("notnull")
            while (cursor.moveToNext()) {
                if (cursor.getString(nameIndex) == "supplierRefundsCents") {
                    foundColumn = true
                    assertEquals(1, cursor.getInt(notNullIndex))
                }
            }
        }
        assertTrue("supplierRefundsCents debe existir y ser NOT NULL.", foundColumn)
    }

    @Test
    fun migrationFifteenToSixteenToleratesExistingCostSnapshotColumnsAndPreservesRows() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS stock_movements")
        db.execSQL("""CREATE TABLE stock_movements (
            id TEXT NOT NULL PRIMARY KEY,
            productId TEXT NOT NULL,
            movementType TEXT NOT NULL,
            direction TEXT NOT NULL,
            quantityMilliUnits INTEGER NOT NULL,
            balanceBeforeMilliUnits INTEGER NOT NULL,
            balanceAfterMilliUnits INTEGER NOT NULL,
            reference TEXT NOT NULL,
            sourceId TEXT,
            createdAt TEXT NOT NULL,
            costBeforeCents INTEGER
        )""")
        db.execSQL("""INSERT INTO stock_movements
            (id, productId, movementType, direction, quantityMilliUnits,
             balanceBeforeMilliUnits, balanceAfterMilliUnits, reference, sourceId,
             createdAt, costBeforeCents)
            VALUES ('legacy-stock-movement', 'legacy-product', 'PURCHASE', 'IN',
                    2500, 1000, 3500, 'Compra histórica', 'legacy-purchase',
                    '2026-09-04T10:00:00', 125)""")

        GestionProDatabase.MIGRATION_15_16.migrate(db)

        val row = db.query("""
            SELECT productId, movementType, quantityMilliUnits, balanceAfterMilliUnits,
                   reference, sourceId, costBeforeCents, costAfterCents
            FROM stock_movements WHERE id = 'legacy-stock-movement'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(
                cursor.getString(0), cursor.getString(1), cursor.getLong(2),
                cursor.getLong(3), cursor.getString(4), cursor.getString(5),
                cursor.getLong(6), cursor.isNull(7)
            )
        }
        assertEquals(
            listOf("legacy-product", "PURCHASE", 2500L, 3500L,
                "Compra histórica", "legacy-purchase", 125L, true),
            row
        )

        // A retry after a partially applied migration must not add duplicate columns.
        GestionProDatabase.MIGRATION_15_16.migrate(db)
        val columns = mutableListOf<String>()
        db.query("PRAGMA table_info(stock_movements)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) columns += cursor.getString(nameIndex)
        }
        assertEquals(1, columns.count { it == "costBeforeCents" })
        assertEquals(1, columns.count { it == "costAfterCents" })
        assertEquals(1, db.query(
            "SELECT COUNT(*) FROM stock_movements WHERE id = 'legacy-stock-movement'"
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) })
    }

    @Test
    fun migrationSixteenToSeventeenAddsPaymentMethodsAndPreservesRows() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS payments")
        db.execSQL("DROP TABLE IF EXISTS supplier_payments")
        db.execSQL("""CREATE TABLE payments (
            id TEXT NOT NULL PRIMARY KEY,
            saleId TEXT NOT NULL,
            amountCents INTEGER NOT NULL,
            paidAt TEXT NOT NULL,
            note TEXT NOT NULL,
            externalReference TEXT
        )""")
        db.execSQL("""CREATE TABLE supplier_payments (
            id TEXT NOT NULL PRIMARY KEY,
            purchaseId TEXT NOT NULL,
            amountCents INTEGER NOT NULL,
            paidAt TEXT NOT NULL,
            note TEXT NOT NULL,
            externalReference TEXT
        )""")
        db.execSQL("""INSERT INTO payments
            (id, saleId, amountCents, paidAt, note, externalReference)
            VALUES ('legacy-payment', 'sale-seed', 2750, '2026-10-02T09:00:00', 'Cobro anterior', 'legacy-pay-ref')""")
        db.execSQL("""INSERT INTO supplier_payments
            (id, purchaseId, amountCents, paidAt, note, externalReference)
            VALUES ('legacy-supplier-payment', 'purchase-seed', 1850, '2026-10-03T10:00:00', 'Pago anterior', 'legacy-supplier-ref')""")

        GestionProDatabase.MIGRATION_16_17.migrate(db)

        val payment = db.query("""
            SELECT amountCents, note, externalReference, paymentMethod
            FROM payments WHERE id = 'legacy-payment'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getString(3))
        }
        val supplierPayment = db.query("""
            SELECT amountCents, note, externalReference, paymentMethod
            FROM supplier_payments WHERE id = 'legacy-supplier-payment'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getString(3))
        }

        assertEquals(listOf(2750L, "Cobro anterior", "legacy-pay-ref", "Sin clasificar"), payment)
        assertEquals(listOf(1850L, "Pago anterior", "legacy-supplier-ref", "Sin clasificar"), supplierPayment)
    }

    @Test
    fun migrationSeventeenToEighteenAddsReturnPaymentMethodsAndPreservesRows() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS sales_returns")
        db.execSQL("DROP TABLE IF EXISTS purchase_returns")
        db.execSQL("""CREATE TABLE sales_returns (
            id TEXT NOT NULL PRIMARY KEY,
            saleId TEXT NOT NULL,
            amountCents INTEGER NOT NULL,
            settlement TEXT NOT NULL,
            reason TEXT NOT NULL,
            createdAt TEXT NOT NULL
        )""")
        db.execSQL("""CREATE TABLE purchase_returns (
            id TEXT NOT NULL PRIMARY KEY,
            purchaseId TEXT NOT NULL,
            amountCents INTEGER NOT NULL,
            settlement TEXT NOT NULL,
            reason TEXT NOT NULL,
            createdAt TEXT NOT NULL
        )""")
        db.execSQL("""INSERT INTO sales_returns
            (id, saleId, amountCents, settlement, reason, createdAt)
            VALUES ('legacy-sale-return', 'sale-seed', 4500, 'refund', 'Prueba', '2026-11-02T10:00:00')""")
        db.execSQL("""INSERT INTO purchase_returns
            (id, purchaseId, amountCents, settlement, reason, createdAt)
            VALUES ('legacy-purchase-return', 'purchase-seed', 3200, 'refund', 'Prueba', '2026-11-03T11:00:00')""")

        GestionProDatabase.MIGRATION_17_18.migrate(db)

        val salesReturn = db.query("""
            SELECT amountCents, settlement, paymentMethod
            FROM sales_returns WHERE id = 'legacy-sale-return'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getLong(0), cursor.getString(1), cursor.getString(2))
        }
        val purchaseReturn = db.query("""
            SELECT amountCents, settlement, paymentMethod
            FROM purchase_returns WHERE id = 'legacy-purchase-return'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getLong(0), cursor.getString(1), cursor.getString(2))
        }

        assertEquals(listOf(4500L, "refund", "Sin clasificar"), salesReturn)
        assertEquals(listOf(3200L, "refund", "Sin clasificar"), purchaseReturn)

        for (table in listOf("sales_returns", "purchase_returns")) {
            val column = db.query("PRAGMA table_info($table)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                val notNullIndex = cursor.getColumnIndexOrThrow("notnull")
                var paymentMethodNotNull = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIndex) == "paymentMethod") {
                        paymentMethodNotNull = cursor.getInt(notNullIndex) == 1
                    }
                }
                paymentMethodNotNull
            }
            assertTrue("$table.paymentMethod must be NOT NULL", column)
            val count = db.query("SELECT COUNT(*) FROM $table").use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getLong(0)
            }
            assertEquals(1L, count)
        }
    }

    @Test
    fun migrationEighteenToNineteenCreatesCashOpeningBalancesAndIndex() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS cash_opening_balances")

        val customersBefore = db.query("SELECT COUNT(*) FROM customers").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }

        GestionProDatabase.MIGRATION_18_19.migrate(db)

        val columns = mutableMapOf<String, Pair<Boolean, Int>>()
        db.query("PRAGMA table_info(cash_opening_balances)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            val notNull = cursor.getColumnIndexOrThrow("notnull")
            val primaryKey = cursor.getColumnIndexOrThrow("pk")
            while (cursor.moveToNext()) {
                columns[cursor.getString(name)] =
                    (cursor.getInt(notNull) == 1) to cursor.getInt(primaryKey)
            }
        }
        assertEquals(
            setOf("id", "businessDate", "amountCents", "note", "createdAt"),
            columns.keys
        )
        assertEquals(true to 1, columns["id"])
        for (column in listOf("businessDate", "amountCents", "note", "createdAt")) {
            assertEquals("$column must be NOT NULL and not a primary key", true to 0, columns[column])
        }

        val indexes = mutableSetOf<String>()
        db.query("PRAGMA index_list(cash_opening_balances)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) indexes += cursor.getString(name)
        }
        assertTrue(
            indexes.contains("index_cash_opening_balances_businessDate_createdAt")
        )

        val indexedColumns = mutableListOf<String>()
        db.query(
            "PRAGMA index_info(index_cash_opening_balances_businessDate_createdAt)"
        ).use { cursor ->
            val columnName = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) indexedColumns += cursor.getString(columnName)
        }
        assertEquals(listOf("businessDate", "createdAt"), indexedColumns)

        db.execSQL(
            """INSERT INTO cash_opening_balances
               (id, businessDate, amountCents, note, createdAt)
               VALUES ('cash-opening-test', '2026-12-01', 125000, 'Semilla de prueba',
                       '2026-12-01T08:00:00')"""
        )
        val savedAmount = db.query(
            "SELECT amountCents FROM cash_opening_balances WHERE id = 'cash-opening-test'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }
        assertEquals(125000L, savedAmount)

        val customersAfter = db.query("SELECT COUNT(*) FROM customers").use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }
        assertEquals(customersBefore, customersAfter)

        // The migration must be safe to retry and must not duplicate the index.
        GestionProDatabase.MIGRATION_18_19.migrate(db)
        var indexCount = 0
        db.query("PRAGMA index_list(cash_opening_balances)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                if (cursor.getString(name) == "index_cash_opening_balances_businessDate_createdAt") {
                    indexCount++
                }
            }
        }
        assertEquals(1, indexCount)
        val rowsAfterRetry = db.query(
            "SELECT COUNT(*) FROM cash_opening_balances WHERE id = 'cash-opening-test'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }
        assertEquals(1L, rowsAfterRetry)
    }

    @Test
    fun migrationNineteenToTwentyCreatesProductionTablesIndexesAndForeignKeys() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS production_consumptions")
        db.execSQL("DROP TABLE IF EXISTS production_batches")

        GestionProDatabase.MIGRATION_19_20.migrate(db)

        val expectedColumns = mapOf(
            "production_batches" to setOf(
                "id", "operationId", "productId", "quantityMilliUnits",
                "totalCostCents", "unitCostCents", "mode", "notes", "createdAt"
            ),
            "production_consumptions" to setOf(
                "id", "batchId", "productId", "quantityMilliUnits",
                "unitCostCents", "totalCostCents"
            )
        )
        for ((table, expected) in expectedColumns) {
            val columns = mutableSetOf<String>()
            db.query("PRAGMA table_info($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) columns += cursor.getString(name)
            }
            assertTrue("Missing columns in $table: ${expected - columns}", columns.containsAll(expected))
        }

        val expectedIndexes = mapOf(
            "production_batches" to setOf(
                "index_production_batches_operationId",
                "index_production_batches_productId",
                "index_production_batches_createdAt"
            ),
            "production_consumptions" to setOf(
                "index_production_consumptions_batchId",
                "index_production_consumptions_productId"
            )
        )
        for ((table, expected) in expectedIndexes) {
            val indexes = mutableSetOf<String>()
            db.query("PRAGMA index_list($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) indexes += cursor.getString(name)
            }
            assertTrue("Missing indexes in $table: ${expected - indexes}", indexes.containsAll(expected))
        }

        val batchForeignKeys = mutableSetOf<Pair<String, String>>()
        db.query("PRAGMA foreign_key_list(production_batches)").use { cursor ->
            val from = cursor.getColumnIndexOrThrow("from")
            val target = cursor.getColumnIndexOrThrow("table")
            val onDelete = cursor.getColumnIndexOrThrow("on_delete")
            while (cursor.moveToNext()) {
                batchForeignKeys += cursor.getString(from) to cursor.getString(onDelete)
                if (cursor.getString(from) == "productId") assertEquals("RESTRICT", cursor.getString(onDelete))
                assertEquals("products", cursor.getString(target))
            }
        }
        assertEquals(setOf("productId" to "RESTRICT"), batchForeignKeys)

        val consumptionForeignKeys = mutableMapOf<String, Pair<String, String>>()
        db.query("PRAGMA foreign_key_list(production_consumptions)").use { cursor ->
            val from = cursor.getColumnIndexOrThrow("from")
            val target = cursor.getColumnIndexOrThrow("table")
            val onDelete = cursor.getColumnIndexOrThrow("on_delete")
            while (cursor.moveToNext()) {
                consumptionForeignKeys[cursor.getString(from)] =
                    cursor.getString(target) to cursor.getString(onDelete)
            }
        }
        assertEquals("production_batches" to "CASCADE", consumptionForeignKeys["batchId"])
        assertEquals("products" to "RESTRICT", consumptionForeignKeys["productId"])

        // CREATE TABLE/INDEX IF NOT EXISTS must be safe on a repeated migration.
        GestionProDatabase.MIGRATION_19_20.migrate(db)
        for ((table, expected) in expectedIndexes) {
            val indexes = mutableListOf<String>()
            db.query("PRAGMA index_list($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) indexes += cursor.getString(name)
            }
            for (index in expected) assertEquals(1, indexes.count { it == index })
        }
    }

    @Test
    fun migrationTwentyToTwentyOneAddsAdditionalCostAndPreservesExistingProductionBatch() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE production_batches")
        db.execSQL("""CREATE TABLE production_batches (
            id TEXT NOT NULL PRIMARY KEY,
            operationId TEXT NOT NULL,
            productId TEXT NOT NULL,
            quantityMilliUnits INTEGER NOT NULL,
            totalCostCents INTEGER NOT NULL,
            unitCostCents INTEGER NOT NULL,
            mode TEXT NOT NULL,
            notes TEXT NOT NULL,
            createdAt TEXT NOT NULL
        )""")
        db.execSQL("""INSERT INTO production_batches (
            id, operationId, productId, quantityMilliUnits, totalCostCents,
            unitCostCents, mode, notes, createdAt
        ) VALUES ('legacy-batch', 'legacy-operation', 'legacy-product', 2500, 12500,
            5000, 'manual', 'Lote anterior', '2026-11-01T10:00:00')""")

        GestionProDatabase.MIGRATION_20_21.migrate(db)

        val migrated = db.query("""
            SELECT operationId, quantityMilliUnits, totalCostCents, unitCostCents,
                   mode, notes, createdAt, additionalCostCents
            FROM production_batches WHERE id = 'legacy-batch'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(
                cursor.getString(0),
                cursor.getLong(1).toString(),
                cursor.getLong(2).toString(),
                cursor.getLong(3).toString(),
                cursor.getString(4),
                cursor.getString(5),
                cursor.getString(6),
                cursor.getLong(7).toString()
            )
        }
        assertEquals(
            listOf("legacy-operation", "2500", "12500", "5000", "manual",
                "Lote anterior", "2026-11-01T10:00:00", "0"),
            migrated
        )

        db.execSQL("UPDATE production_batches SET additionalCostCents = 2750 WHERE id = 'legacy-batch'")
        val savedCost = db.query(
            "SELECT additionalCostCents FROM production_batches WHERE id = 'legacy-batch'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }
        assertEquals(2750L, savedCost)
    }

    @Test
    fun migrationTwentyOneToTwentyTwoAddsOpeningBalancesWithSafeDefaults() {
        val db = database.openHelper.writableDatabase
        db.execSQL("ALTER TABLE customers DROP COLUMN openingBalanceCents")
        db.execSQL("ALTER TABLE customers DROP COLUMN openingBalanceAt")
        db.execSQL("ALTER TABLE suppliers DROP COLUMN openingBalanceCents")
        db.execSQL("ALTER TABLE suppliers DROP COLUMN openingBalanceAt")

        val customerCountBefore = db.query("SELECT COUNT(*) FROM customers").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        val supplierCountBefore = db.query("SELECT COUNT(*) FROM suppliers").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

        GestionProDatabase.MIGRATION_21_22.migrate(db)

        for (table in listOf("customers", "suppliers")) {
            val defaults = mutableMapOf<String, String?>()
            db.query("PRAGMA table_info($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                val defaultValue = cursor.getColumnIndexOrThrow("dflt_value")
                while (cursor.moveToNext()) {
                    val column = cursor.getString(name)
                    if (column == "openingBalanceCents" || column == "openingBalanceAt") {
                        defaults[column] = if (cursor.isNull(defaultValue)) null else cursor.getString(defaultValue)
                    }
                }
            }
            assertEquals("0", defaults["openingBalanceCents"])
            assertEquals(null, defaults["openingBalanceAt"])
        }

        val customerCountAfter = db.query("SELECT COUNT(*) FROM customers").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        val supplierCountAfter = db.query("SELECT COUNT(*) FROM suppliers").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
        assertEquals(customerCountBefore, customerCountAfter)
        assertEquals(supplierCountBefore, supplierCountAfter)
    }

    @Test
    fun migrationTwentyTwoToTwentyThreeCreatesBankOpeningBalanceAndIndex() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS bank_opening_balances")

        GestionProDatabase.MIGRATION_22_23.migrate(db)

        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(bank_opening_balances)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) columns += cursor.getString(name)
        }
        assertTrue(columns.containsAll(setOf("id", "businessDate", "amountCents", "note", "createdAt")))

        val indexes = mutableSetOf<String>()
        db.query("PRAGMA index_list(bank_opening_balances)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) indexes += cursor.getString(name)
        }
        assertTrue(indexes.contains("index_bank_opening_balances_businessDate_createdAt"))

        // Migration uses IF NOT EXISTS and must remain safe to retry.
        GestionProDatabase.MIGRATION_22_23.migrate(db)
        var indexCount = 0
        db.query("PRAGMA index_list(bank_opening_balances)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                if (cursor.getString(name) == "index_bank_opening_balances_businessDate_createdAt") indexCount++
            }
        }
        assertEquals(1, indexCount)
    }

    @Test
    fun migrationTwentyThreeToTwentyFourCreatesOpeningBalancePaymentTables() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE IF EXISTS customer_opening_balance_payments")
        db.execSQL("DROP TABLE IF EXISTS supplier_opening_balance_payments")

        GestionProDatabase.MIGRATION_23_24.migrate(db)

        val expected = mapOf(
            "customer_opening_balance_payments" to "customerId",
            "supplier_opening_balance_payments" to "supplierId"
        )
        for ((table, ownerColumn) in expected) {
            val columns = mutableMapOf<String, String?>()
            db.query("PRAGMA table_info($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                val defaultValue = cursor.getColumnIndexOrThrow("dflt_value")
                while (cursor.moveToNext()) {
                    columns[cursor.getString(name)] =
                        if (cursor.isNull(defaultValue)) null else cursor.getString(defaultValue)
                }
            }
            assertTrue(columns.containsKey(ownerColumn))
            assertEquals("'Sin clasificar'", columns["paymentMethod"])
            assertTrue(columns.containsKey("externalReference"))

            val indexes = mutableMapOf<String, Boolean>()
            db.query("PRAGMA index_list($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                val unique = cursor.getColumnIndexOrThrow("unique")
                while (cursor.moveToNext()) indexes[cursor.getString(name)] = cursor.getInt(unique) == 1
            }
            assertEquals(true, indexes["index_${table}_externalReference"])

            var foreignKeyFound = false
            db.query("PRAGMA foreign_key_list($table)").use { cursor ->
                val from = cursor.getColumnIndexOrThrow("from")
                val onDelete = cursor.getColumnIndexOrThrow("on_delete")
                while (cursor.moveToNext()) {
                    if (cursor.getString(from) == ownerColumn) {
                        foreignKeyFound = true
                        assertEquals("RESTRICT", cursor.getString(onDelete))
                    }
                }
            }
            assertTrue(foreignKeyFound)
        }

        // Both CREATE TABLE and CREATE INDEX statements must tolerate a retry.
        GestionProDatabase.MIGRATION_23_24.migrate(db)
        for (table in expected.keys) {
            var count = 0
            db.query("PRAGMA index_list($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    if (cursor.getString(name) == "index_${table}_externalReference") count++
                }
            }
            assertEquals(1, count)
        }
    }

    @Test
    fun migrationTwentyFourToTwentyFiveAddsUniqueReversalIndexes() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE customer_opening_balance_payments")
        db.execSQL("DROP TABLE supplier_opening_balance_payments")
        db.execSQL("""CREATE TABLE customer_opening_balance_payments (
            id TEXT NOT NULL PRIMARY KEY, customerId TEXT NOT NULL,
            amountCents INTEGER NOT NULL, paidAt TEXT NOT NULL, note TEXT NOT NULL,
            externalReference TEXT, paymentMethod TEXT NOT NULL
        )""")
        db.execSQL("""CREATE TABLE supplier_opening_balance_payments (
            id TEXT NOT NULL PRIMARY KEY, supplierId TEXT NOT NULL,
            amountCents INTEGER NOT NULL, paidAt TEXT NOT NULL, note TEXT NOT NULL,
            externalReference TEXT, paymentMethod TEXT NOT NULL
        )""")

        GestionProDatabase.MIGRATION_24_25.migrate(db)

        for (table in listOf("customer_opening_balance_payments", "supplier_opening_balance_payments")) {
            val columns = mutableSetOf<String>()
            db.query("PRAGMA table_info($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) columns += cursor.getString(name)
            }
            assertTrue(columns.contains("reversalOfPaymentId"))

            val indexes = mutableMapOf<String, Boolean>()
            db.query("PRAGMA index_list($table)").use { cursor ->
                val name = cursor.getColumnIndexOrThrow("name")
                val unique = cursor.getColumnIndexOrThrow("unique")
                while (cursor.moveToNext()) indexes[cursor.getString(name)] = cursor.getInt(unique) == 1
            }
            assertEquals(true, indexes["index_${table}_reversalOfPaymentId"])
        }
    }

    @Test
    fun migrationTwentySixToTwentySevenAddsZeroDeliveryAndPreservesHistoricalTotals() {
        val db = database.openHelper.writableDatabase
        db.execSQL("ALTER TABLE sales DROP COLUMN deliveryCents")
        db.execSQL("""INSERT INTO sales (
            id, customerId, subtotalCents, discountCents, totalCents,
            paidCents, balanceCents, status, createdAt, dueAt
        ) VALUES ('legacy-delivery-sale', NULL, 10000, 1000, 9000, 0, 9000, 'open', '2026-12-01T10:00:00', NULL)""")

        GestionProDatabase.MIGRATION_26_27.migrate(db)
        // Re-running the migration is safe when a restore path already added the column.
        GestionProDatabase.MIGRATION_26_27.migrate(db)

        db.query("SELECT deliveryCents, totalCents, balanceCents FROM sales WHERE id = 'legacy-delivery-sale'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0L, cursor.getLong(0))
            assertEquals(9_000L, cursor.getLong(1))
            assertEquals(9_000L, cursor.getLong(2))
        }
    }

    @Test
    fun migrationTwentyFiveToTwentySixCreatesProductSupplierIndex() {
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE products")
        db.execSQL("CREATE TABLE products (id TEXT NOT NULL PRIMARY KEY, supplierId TEXT)")
        
        GestionProDatabase.MIGRATION_25_26.migrate(db)

        val indexes = mutableSetOf<String>()
        db.query("PRAGMA index_list(products)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) indexes += cursor.getString(name)
        }
        assertTrue(indexes.contains("index_products_supplierId"))
        
        // The migration is intentionally safe to retry.
        GestionProDatabase.MIGRATION_25_26.migrate(db)
        db.query("PRAGMA index_list(products)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            var count = 0
            while (cursor.moveToNext()) if (cursor.getString(name) == "index_products_supplierId") count++
            assertEquals(1, count)
        }
    }

    @Test
    fun financialEntriesRejectCardAndOtherPaymentMethods() = runBlocking {
        val timestamp = now()
        dao.insertSale(sale("method-sale", 10_000L))
        dao.insertPurchase(PurchaseEntity(
            id = "method-purchase", supplierId = null,
            subtotalCents = 10_000L, discountCents = 0L, totalCents = 10_000L,
            paidCents = 0L, balanceCents = 10_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))

        assertTrue(runCatching {
            dao.registerPayment("method-sale", 1_000L, timestamp, "Prueba", paymentMethod = "Tarjeta")
        }.isFailure)
        assertTrue(runCatching {
            dao.registerPayment("method-sale", 1_000L, timestamp, "Prueba", paymentMethod = "Otro")
        }.isFailure)
        assertTrue(runCatching {
            dao.registerSupplierPayment("method-purchase", 1_000L, timestamp, "Prueba", paymentMethod = "Tarjeta")
        }.isFailure)
        assertTrue(runCatching {
            dao.registerSupplierPayment("method-purchase", 1_000L, timestamp, "Prueba", paymentMethod = "Otro")
        }.isFailure)
        assertTrue(runCatching {
            dao.recordExpense(ExpenseEntity(
                id = "method-expense", category = "Prueba", description = "Método no permitido",
                amountCents = 1_000L, occurredAt = timestamp, paymentMethod = "Tarjeta",
                note = "", createdAt = timestamp
            ))
        }.isFailure)

        assertTrue(dao.registerPayment(
            "method-sale", 1_000L, timestamp, "Cobro sin clasificar por defecto"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment(
            "method-purchase", 1_000L, timestamp, "Pago sin clasificar por defecto"
        ) is PaymentValidation.Accepted)

        val start = LocalDate.now().toString()
        val end = LocalDate.now().plusDays(1).toString()
        val report = dao.periodReport(start, end)
        assertEquals(1_000L, report.unclassifiedCollectionsCents)
        assertEquals(1_000L, report.unclassifiedSupplierPaymentsCents)
        assertEquals(0L, report.cashCollectionsCents)
        assertEquals(0L, report.nonCashCollectionsCents)
        assertEquals(0L, report.cashSupplierPaymentsCents)
        assertEquals(0L, report.nonCashSupplierPaymentsCents)
        assertEquals("Sin clasificar", dao.paymentsForSale("method-sale").single().paymentMethod)
        assertEquals("Sin clasificar", dao.supplierPaymentsForPurchase("method-purchase").single().paymentMethod)
        assertTrue(dao.expensesBetween(start + "T00:00:00", end + "T00:00:00").isEmpty())
    }

    @Test
    fun retryingSameCustomerCollectionOperationDoesNotDuplicatePaymentOrReceivableBalance() = runBlocking {
        val timestamp = now()
        val saleId = "payment-idempotency-sale"
        dao.insertSale(SaleEntity(
            id = saleId, customerId = null, subtotalCents = 10_000L, discountCents = 0L,
            totalCents = 10_000L, paidCents = 0L, balanceCents = 10_000L,
            status = "open", createdAt = timestamp
        ))

        assertTrue(dao.registerPayment(
            saleId, 2_500L, timestamp, "Cobro de prueba",
            externalReference = "payment-idempotency-customer-1", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(runCatching {
            dao.registerPayment(
                saleId, 2_500L, timestamp, "Reintento del mismo cobro",
                externalReference = "payment-idempotency-customer-1", paymentMethod = "Efectivo"
            )
        }.isFailure)

        val saved = dao.findSale(saleId)!!
        assertEquals(2_500L, saved.paidCents)
        assertEquals(7_500L, saved.balanceCents)
        assertEquals(1, dao.paymentHistoryForSale(saleId).size)
    }

    @Test
    fun retryingSameSupplierPaymentOperationDoesNotDuplicatePaymentOrPayableBalance() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-idempotency-supplier", timestamp)
        val purchaseId = "payment-idempotency-purchase"
        dao.insertPurchase(PurchaseEntity(
            id = purchaseId, supplierId = null, subtotalCents = 10_000L, currencyCode = "DOP", discountCents = 0L,
            totalCents = 10_000L, paidCents = 0L, balanceCents = 10_000L,
            status = "open", createdAt = timestamp
        ))

        assertTrue(dao.registerSupplierPayment(
            purchaseId, 3_000L, timestamp, "Pago de prueba",
            externalReference = "payment-idempotency-supplier-1", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        assertTrue("El reintento exacto debe aceptarse sin duplicar.", dao.registerSupplierPayment(
            purchaseId, 3_000L, timestamp, "Pago de prueba",
            externalReference = "payment-idempotency-supplier-1", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        assertTrue("La referencia con importe diferente debe rechazarse.", runCatching {
            dao.registerSupplierPayment(purchaseId, 3_100L, timestamp, "Pago de prueba",
                externalReference = "payment-idempotency-supplier-1", paymentMethod = "Transferencia", bankAccountId = bankAccountId)
        }.isFailure)

        val saved = dao.findPurchase(purchaseId)!!
        assertEquals(3_000L, saved.paidCents)
        assertEquals(7_000L, saved.balanceCents)
        assertEquals(1, dao.supplierPaymentsForPurchase(purchaseId).size)
    }

    @Test
    fun reversingSupplierInvoicePaymentAppearsAsDebitAndRestoresPayableAging() = runBlocking {
        val today = LocalDate.now()
        val timestamp = today.toString() + "T10:00:00"
        val bankAccountId = createTestBankAccount("bank-supplier-reversal", timestamp)
        dao.insertSupplier(SupplierEntity(
            id = "supplier-reversal-statement", name = "Proveedor reversión", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "supplier-reversal-purchase", supplierId = "supplier-reversal-statement", currencyCode = "DOP",
            subtotalCents = 10_000L, discountCents = 0L, totalCents = 10_000L,
            paidCents = 0L, balanceCents = 10_000L, status = "open",
            createdAt = timestamp, dueAt = today.minusDays(2).toString()
        ))
        assertTrue(dao.registerSupplierPayment(
            "supplier-reversal-purchase", 3_000L, timestamp, "Pago original",
            externalReference = "supplier-reversal-original", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        val original = dao.supplierPaymentsForPurchase("supplier-reversal-purchase").single()
        assertTrue(dao.reverseSupplierPayment(original.id, timestamp, "Pago duplicado"))
        assertTrue("El reintento exacto debe ser idempotente.", dao.reverseSupplierPayment(original.id, timestamp, "Pago duplicado"))
        assertTrue(runCatching { dao.reverseSupplierPayment(original.id, timestamp, "Motivo diferente") }.isFailure)
        val originalBankMovement = dao.bankAccountMovementByReference(
            "SUPPLIER_PAYMENT", original.id, "SUPPLIER_PAYMENT"
        )
        val reversalBankMovement = dao.bankAccountMovementByReference(
            "SUPPLIER_PAYMENT_REVERSAL", original.id, "SUPPLIER_PAYMENT_REVERSAL"
        )
        assertTrue("El pago bancario original debe conservar su movimiento.", originalBankMovement != null)
        assertTrue("La reversión del pago al proveedor debe quedar en el ledger.", reversalBankMovement != null)
        assertEquals(originalBankMovement!!.bankAccountId, reversalBankMovement!!.bankAccountId)
        assertEquals(-originalBankMovement.amountCents, reversalBankMovement.amountCents)
        assertEquals(originalBankMovement.id, reversalBankMovement.reversalOfMovementId)

        val purchase = dao.findPurchase("supplier-reversal-purchase")!!
        assertEquals(0L, purchase.paidCents)
        assertEquals(10_000L, purchase.balanceCents)
        assertEquals("open", purchase.status)
        val ledger = dao.supplierAccountStatement("supplier-reversal-statement")
        assertEquals(3_000L, ledger.single { it.operationType == "Pago" }.creditCents)
        assertEquals(3_000L, ledger.single { it.operationType == "Reversión de pago" }.debitCents)
        assertEquals(10_000L, ledger.sumOf { it.debitCents - it.creditCents })
        val payments = dao.allSupplierPaymentsForSupplier("supplier-reversal-statement")
        assertEquals(2, payments.size)
        assertTrue(payments.any { it.externalReference == "REVERSAL:${original.id}" && it.amountCents == -3_000L })
        val aging = dao.payablesAging(today.toString()).single { it.purchaseId == "supplier-reversal-purchase" }
        assertEquals(0L, aging.paidCents)
        assertEquals(10_000L, aging.balanceCents)

        val bank = dao.bankBalanceAt(today.plusDays(1).toString() + "T00:00:00")
        assertEquals(0L, bank.availableCents)
        val bankRows = dao.bankMovementsBetween(
            today.toString() + "T00:00:00", today.plusDays(1).toString() + "T00:00:00", 50, 0
        )
        assertEquals(2, bankRows.size)
        assertTrue(bankRows.any { it.operationType == "Reversión de pago a proveedor" && it.impactCents == 3_000L })
        assertEquals(0L, bankRows.sumOf { it.impactCents })

        dao.insertPurchase(PurchaseEntity(
            id = "supplier-reversal-cash-purchase", supplierId = "supplier-reversal-statement",
            subtotalCents = 5_000L, discountCents = 0L, totalCents = 5_000L,
            paidCents = 0L, balanceCents = 5_000L, status = "open", createdAt = timestamp,
            dueAt = today.minusDays(1).toString()
        ))
        assertTrue(dao.registerSupplierPayment(
            "supplier-reversal-cash-purchase", 2_000L, timestamp, "Pago en efectivo",
            paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        val cashOriginal = dao.supplierPaymentsForPurchase("supplier-reversal-cash-purchase").single()
        assertTrue(dao.reverseSupplierPayment(cashOriginal.id, timestamp, "Corrección de efectivo"))
        val report = dao.periodReport(
            today.toString() + "T00:00:00", today.plusDays(1).toString() + "T00:00:00"
        )
        assertEquals(0L, report.cashSupplierPaymentsCents)
        assertEquals(0L, report.cashAvailableCents)
    }

    @Test
    fun customerAndSupplierAccountStatementsShowChronologicalDebitsAndCredits() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-statement-supplier", timestamp)
        dao.insertCustomer(CustomerEntity(
            id = "statement-customer", name = "Cliente de prueba", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSupplier(SupplierEntity(
            id = "statement-supplier", name = "Proveedor de prueba", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSale(sale("statement-sale", 10_000L).copy(customerId = "statement-customer", createdAt = timestamp))
        dao.insertPurchase(PurchaseEntity(
            id = "statement-purchase", supplierId = "statement-supplier",
            subtotalCents = 8_000L, discountCents = 0L, totalCents = 8_000L,
            paidCents = 0L, balanceCents = 8_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        assertTrue(dao.registerPayment(
            "statement-sale", 3_000L, timestamp, "Abono cliente", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment(
            "statement-purchase", 2_000L, timestamp, "Pago proveedor", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)

        val customerRows = dao.customerAccountStatement("statement-customer")
        assertEquals(2, customerRows.size)
        assertEquals(10_000L, customerRows.single { it.operationType == "Venta" }.debitCents)
        assertEquals(3_000L, customerRows.single { it.operationType == "Abono" }.creditCents)
        assertEquals(7_000L, customerRows.sumOf { it.debitCents - it.creditCents })

        val supplierRows = dao.supplierAccountStatement("statement-supplier")
        assertEquals(2, supplierRows.size)
        assertEquals(8_000L, supplierRows.single { it.operationType == "Compra" }.debitCents)
        assertEquals(2_000L, supplierRows.single { it.operationType == "Pago" }.creditCents)
        assertEquals(6_000L, supplierRows.sumOf { it.debitCents - it.creditCents })
    }

    @Test
    fun unknownCurrencyOpeningBalanceCannotBePaidFromAnArbitraryBankAccount() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-opening-unknown-currency", timestamp)
        dao.insertCustomer(CustomerEntity(
            id = "opening-customer-unknown-currency", name = "Cliente histórico sin moneda",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 1_000L,
            openingBalanceAt = LocalDate.now().minusDays(2).toString()
        ))
        assertTrue("Un saldo inicial de moneda desconocida no debe asociarse a una cuenta arbitraria.", runCatching {
            dao.registerCustomerOpeningBalancePayment(
                "opening-customer-unknown-currency", 500L, timestamp, "Moneda no confirmada",
                externalReference = "opening-customer-unknown-currency-ref",
                paymentMethod = "Transferencia", bankAccountId = bankAccountId
            )
        }.isFailure)
    }

    @Test
    fun financialRetriesRejectBankAccountsWhoseCurrencyNoLongerMatchesTheOperation() = runBlocking {
        val timestamp = now()
        val previousDate = LocalDate.now().minusDays(2).toString()
        suspend fun account(id: String) = createTestBankAccount(id, timestamp)
        fun changeCurrency(id: String, currency: String) {
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_accounts SET currency = ? WHERE id = ?",
                arrayOf(currency, id)
            )
        }
        suspend fun assertCurrencyRetryRejected(id: String, retry: suspend () -> Unit) {
            changeCurrency(id, "USD")
            val rejected = try {
                retry()
                false
            } catch (_: Exception) {
                true
            } finally {
                changeCurrency(id, "DOP")
            }
            assertTrue("El reintento debe rechazar la cuenta $id después de cambiar su moneda.", rejected)
        }

        val saleAccount = account("retry-currency-sale")
        dao.insertSale(SaleEntity(
            id = "retry-currency-sale", customerId = null, subtotalCents = 5_000L,
            discountCents = 0L, totalCents = 5_000L, paidCents = 0L,
            balanceCents = 5_000L, status = "open", createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.registerPayment("retry-currency-sale", 1_000L, timestamp, "Cobro", "retry-currency-sale-ref",
            "Transferencia", saleAccount)
        assertCurrencyRetryRejected(saleAccount) {
            dao.registerPayment("retry-currency-sale", 1_000L, timestamp, "Cobro", "retry-currency-sale-ref",
                "Transferencia", saleAccount)
        }

        val purchaseAccount = account("retry-currency-purchase")
        dao.insertPurchase(PurchaseEntity(
            id = "retry-currency-purchase", supplierId = null, subtotalCents = 5_000L,
            discountCents = 0L, totalCents = 5_000L, paidCents = 0L,
            balanceCents = 5_000L, status = "open", createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.registerSupplierPayment("retry-currency-purchase", 1_000L, timestamp, "Pago", "retry-currency-purchase-ref",
            "Transferencia", purchaseAccount)
        assertCurrencyRetryRejected(purchaseAccount) {
            dao.registerSupplierPayment("retry-currency-purchase", 1_000L, timestamp, "Pago", "retry-currency-purchase-ref",
                "Transferencia", purchaseAccount)
        }

        val customerAccount = account("retry-currency-customer-opening")
        dao.insertCustomer(CustomerEntity(
            id = "retry-currency-customer", name = "Cliente", createdAt = timestamp,
            openingBalanceCents = 5_000L, openingBalanceAt = previousDate, currencyCode = "DOP"
        ))
        dao.registerCustomerOpeningBalancePayment("retry-currency-customer", 1_000L, timestamp, "Abono",
            "retry-currency-customer-ref", "Transferencia", customerAccount)
        assertCurrencyRetryRejected(customerAccount) {
            dao.registerCustomerOpeningBalancePayment("retry-currency-customer", 1_000L, timestamp, "Abono",
                "retry-currency-customer-ref", "Transferencia", customerAccount)
        }

        val supplierAccount = account("retry-currency-supplier-opening")
        dao.insertSupplier(SupplierEntity(
            id = "retry-currency-supplier", name = "Proveedor", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 5_000L, openingBalanceAt = previousDate, currencyCode = "DOP"
        ))
        dao.registerSupplierOpeningBalancePayment("retry-currency-supplier", 1_000L, timestamp, "Pago",
            "retry-currency-supplier-ref", "Transferencia", supplierAccount)
        assertCurrencyRetryRejected(supplierAccount) {
            dao.registerSupplierOpeningBalancePayment("retry-currency-supplier", 1_000L, timestamp, "Pago",
                "retry-currency-supplier-ref", "Transferencia", supplierAccount)
        }

        val serviceAccount = account("retry-currency-service")
        dao.insertServiceCharge(ServiceChargeEntity(
            id = "retry-currency-service", appointmentId = null, serviceId = null, customerId = null,
            description = "Servicio", performedAt = timestamp, amountCents = 5_000L, costCents = null,
            status = "open", createdAt = timestamp, updatedAt = timestamp, currencyCode = "DOP"
        ))
        dao.registerServicePayment("retry-currency-service", 1_000L, timestamp, "Cobro",
            "retry-currency-service-ref", "Transferencia", serviceAccount)
        assertCurrencyRetryRejected(serviceAccount) {
            dao.registerServicePayment("retry-currency-service", 1_000L, timestamp, "Cobro",
                "retry-currency-service-ref", "Transferencia", serviceAccount)
        }

        val expenseAccount = account("retry-currency-expense")
        val expense = ExpenseEntity(
            id = "retry-currency-expense", category = "Prueba", description = "Gasto",
            amountCents = 1_000L, occurredAt = timestamp, paymentMethod = "Transferencia",
            note = "Gasto de prueba", createdAt = timestamp, currencyCode = "DOP"
        )
        dao.recordExpense(expense, expenseAccount)
        assertCurrencyRetryRejected(expenseAccount) { dao.recordExpense(expense, expenseAccount) }

        val saleRefundAccount = account("retry-currency-sale-refund")
        dao.insertSale(SaleEntity(
            id = "retry-currency-sale-refund-parent", customerId = null, subtotalCents = 5_000L,
            discountCents = 0L, totalCents = 5_000L, paidCents = 5_000L,
            balanceCents = 0L, status = "paid", createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.insertSaleReturn(SaleReturnEntity(
            id = "retry-currency-sale-refund", saleId = "retry-currency-sale-refund-parent",
            amountCents = 1_000L, settlement = "refund", reason = "Prueba", createdAt = timestamp
        ))
        dao.completeSaleRefund("retry-currency-sale-refund", timestamp, "Transferencia", saleRefundAccount)
        assertCurrencyRetryRejected(saleRefundAccount) {
            dao.completeSaleRefund("retry-currency-sale-refund", timestamp, "Transferencia", saleRefundAccount)
        }

        val purchaseRefundAccount = account("retry-currency-purchase-refund")
        dao.insertPurchase(PurchaseEntity(
            id = "retry-currency-purchase-refund-parent", supplierId = null, subtotalCents = 5_000L,
            discountCents = 0L, totalCents = 5_000L, paidCents = 5_000L,
            balanceCents = 0L, status = "paid", createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "retry-currency-purchase-refund", purchaseId = "retry-currency-purchase-refund-parent",
            amountCents = 1_000L, settlement = "refund", reason = "Prueba", createdAt = timestamp
        ))
        dao.completePurchaseRefund("retry-currency-purchase-refund", timestamp, "Transferencia", purchaseRefundAccount)
        assertCurrencyRetryRejected(purchaseRefundAccount) {
            dao.completePurchaseRefund("retry-currency-purchase-refund", timestamp, "Transferencia", purchaseRefundAccount)
        }

        val reversedAt = LocalDateTime.parse(timestamp).plusSeconds(10).toString()
        val salePaymentId = dao.paymentByExternalReference("retry-currency-sale-ref")!!.id
        assertCurrencyRetryRejected(saleAccount) {
            dao.reverseSalePayment(salePaymentId, reversedAt, "Moneda alterada")
        }
        val supplierPaymentId = dao.supplierPaymentByExternalReference("retry-currency-purchase-ref")!!.id
        assertCurrencyRetryRejected(purchaseAccount) {
            dao.reverseSupplierPayment(supplierPaymentId, reversedAt, "Moneda alterada")
        }
        val customerOpeningPaymentId = dao.customerOpeningBalancePaymentByExternalReference("retry-currency-customer-ref")!!.id
        assertCurrencyRetryRejected(customerAccount) {
            dao.reverseCustomerOpeningBalancePayment(customerOpeningPaymentId, reversedAt, "Moneda alterada")
        }
        val supplierOpeningPaymentId = dao.supplierOpeningBalancePaymentByExternalReference("retry-currency-supplier-ref")!!.id
        assertCurrencyRetryRejected(supplierAccount) {
            dao.reverseSupplierOpeningBalancePayment(supplierOpeningPaymentId, reversedAt, "Moneda alterada")
        }
        val servicePaymentId = dao.servicePaymentByExternalReference("retry-currency-service-ref")!!.id
        assertCurrencyRetryRejected(serviceAccount) {
            dao.reverseServicePayment(servicePaymentId, reversedAt, "Moneda alterada")
        }
    }

    @Test
    fun servicePaymentRetryRejectsBankMovementWithAlteredTypeWithoutChangingBalances() = runBlocking {
        val timestamp = now()
        val accountId = createTestBankAccount("service-retry-integrity-account", timestamp)
        dao.insertServiceCharge(ServiceChargeEntity(
            id = "service-retry-integrity-charge", appointmentId = null, serviceId = null,
            customerId = null, description = "Servicio de prueba", performedAt = timestamp,
            amountCents = 5_000L, costCents = null, status = "open",
            createdAt = timestamp, updatedAt = timestamp, currencyCode = "DOP"
        ))

        val reference = "service-retry-integrity-reference"
        val first = dao.registerServicePayment(
            "service-retry-integrity-charge", 1_000L, timestamp, "Cobro de prueba",
            reference, "Transferencia", accountId
        )
        assertTrue(first is PaymentValidation.Accepted)
        val payment = dao.servicePaymentByExternalReference(reference)
            ?: throw AssertionError("Debe persistirse el cobro original.")

        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
            arrayOf("ALTERED_SERVICE_PAYMENT", "service-payment:${payment.id}")
        )

        assertTrue(
            "Un reintento no debe aceptar un movimiento bancario cuyo tipo fue alterado.",
            runCatching {
                dao.registerServicePayment(
                    "service-retry-integrity-charge", 1_000L, timestamp, "Cobro de prueba",
                    reference, "Transferencia", accountId
                )
            }.isFailure
        )
        assertEquals(1, dao.servicePaymentReferenceCount(reference))
        assertEquals(1_000L, dao.netServicePaymentsCents("service-retry-integrity-charge"))

        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
            arrayOf("SERVICE_PAYMENT", "service-payment:${payment.id}")
        )
        assertTrue(dao.registerServicePayment(
            "service-retry-integrity-charge", 1_000L, timestamp, "Cobro de prueba",
            reference, "Transferencia", accountId
        ) is PaymentValidation.Accepted)
        assertEquals(1, dao.servicePaymentReferenceCount(reference))
        assertEquals(1_000L, dao.netServicePaymentsCents("service-retry-integrity-charge"))
    }

    @Test
    fun financialPaymentRetriesRejectAlteredBankMovementIdentity() = runBlocking {
        val timestamp = now()
        val accountId = createTestBankAccount("retry-movement-identity-account", timestamp)
        val db = database.openHelper.writableDatabase

        suspend fun assertMovementIdentityRejected(
            movementId: String,
            movementType: String,
            retry: suspend () -> Unit
        ) {
            db.execSQL(
                "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
                arrayOf("ALTERED_$movementType", movementId)
            )
            assertTrue(
                "El reintento debe rechazar la identidad bancaria alterada: $movementId",
                runCatching { retry() }.isFailure
            )
            db.execSQL(
                "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
                arrayOf(movementType, movementId)
            )
            retry()
        }

        dao.insertCustomer(CustomerEntity(
            id = "retry-identity-customer", name = "Cliente prueba",
            createdAt = timestamp, openingBalanceCents = 5_000L,
            openingBalanceAt = timestamp.take(10), currencyCode = "DOP"
        ))
        val customerOpeningRef = "retry-identity-customer-opening"
        assertTrue(dao.registerCustomerOpeningBalancePayment(
            "retry-identity-customer", 1_000L, timestamp, "Abono",
            customerOpeningRef, "Transferencia", accountId
        ) is PaymentValidation.Accepted)
        val customerOpening = dao.customerOpeningBalancePaymentByExternalReference(customerOpeningRef)!!
        assertMovementIdentityRejected(
            "customer-opening-payment:${customerOpening.id}", "CUSTOMER_OPENING_PAYMENT"
        ) {
            assertTrue(dao.registerCustomerOpeningBalancePayment(
                "retry-identity-customer", 1_000L, timestamp, "Abono",
                customerOpeningRef, "Transferencia", accountId
            ) is PaymentValidation.Accepted)
        }

        dao.insertSupplier(SupplierEntity(
            id = "retry-identity-supplier", name = "Proveedor prueba",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 5_000L, openingBalanceAt = timestamp.take(10),
            currencyCode = "DOP"
        ))
        val supplierOpeningRef = "retry-identity-supplier-opening"
        assertTrue(dao.registerSupplierOpeningBalancePayment(
            "retry-identity-supplier", 1_000L, timestamp, "Pago",
            supplierOpeningRef, "Transferencia", accountId
        ) is PaymentValidation.Accepted)
        val supplierOpening = dao.supplierOpeningBalancePaymentByExternalReference(supplierOpeningRef)!!
        assertMovementIdentityRejected(
            "supplier-opening-payment:${supplierOpening.id}", "SUPPLIER_OPENING_PAYMENT"
        ) {
            assertTrue(dao.registerSupplierOpeningBalancePayment(
                "retry-identity-supplier", 1_000L, timestamp, "Pago",
                supplierOpeningRef, "Transferencia", accountId
            ) is PaymentValidation.Accepted)
        }

        dao.insertSale(SaleEntity(
            id = "retry-identity-sale", customerId = null, subtotalCents = 5_000L,
            discountCents = 0L, totalCents = 5_000L, paidCents = 0L,
            balanceCents = 5_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        val saleRef = "retry-identity-sale-payment"
        assertTrue(dao.registerPayment(
            "retry-identity-sale", 1_000L, timestamp, "Cobro",
            externalReference = saleRef, paymentMethod = "Transferencia", bankAccountId = accountId
        ) is PaymentValidation.Accepted)
        val salePayment = dao.paymentByExternalReference(saleRef)!!
        assertMovementIdentityRejected("sale-payment:${salePayment.id}", "SALE_PAYMENT") {
            assertTrue(dao.registerPayment(
                "retry-identity-sale", 1_000L, timestamp, "Cobro",
                externalReference = saleRef, paymentMethod = "Transferencia", bankAccountId = accountId
            ) is PaymentValidation.Accepted)
        }

        dao.insertPurchase(PurchaseEntity(
            id = "retry-identity-purchase", supplierId = null, subtotalCents = 5_000L,
            discountCents = 0L, totalCents = 5_000L, paidCents = 0L,
            balanceCents = 5_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        val supplierRef = "retry-identity-supplier-payment"
        assertTrue(dao.registerSupplierPayment(
            "retry-identity-purchase", 1_000L, timestamp, "Pago",
            externalReference = supplierRef, paymentMethod = "Transferencia", bankAccountId = accountId
        ) is PaymentValidation.Accepted)
        val supplierPayment = dao.supplierPaymentByExternalReference(supplierRef)!!
        assertMovementIdentityRejected("supplier-payment:${supplierPayment.id}", "SUPPLIER_PAYMENT") {
            assertTrue(dao.registerSupplierPayment(
                "retry-identity-purchase", 1_000L, timestamp, "Pago",
                externalReference = supplierRef, paymentMethod = "Transferencia", bankAccountId = accountId
            ) is PaymentValidation.Accepted)
        }

        assertEquals(1, dao.paymentHistoryForSale("retry-identity-sale").size)
        assertEquals(1, dao.supplierPaymentsForPurchase("retry-identity-purchase").size)
        db.query("SELECT COUNT(*) FROM customer_opening_balance_payments WHERE customerId = 'retry-identity-customer'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        db.query("SELECT COUNT(*) FROM supplier_opening_balance_payments WHERE supplierId = 'retry-identity-supplier'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
    }

    @Test
    fun openingBalancePaymentsAreAuditedSeparatelyAndCannotOverpayOrRewriteDebt() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-opening-balances", timestamp)
        dao.insertCustomer(CustomerEntity(
            id = "opening-customer", name = "Cliente con saldo inicial", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 6_000L, openingBalanceAt = LocalDate.now().minusDays(2).toString(),
            currencyCode = "DOP"
        ))
        dao.insertSupplier(SupplierEntity(
            id = "opening-supplier", name = "Proveedor con saldo inicial", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 5_000L, openingBalanceAt = LocalDate.now().minusDays(2).toString(),
            currencyCode = "DOP"
        ))

        val usdAccount = dao.bankAccountById(bankAccountId)!!.copy(
            id = "bank-opening-balances-usd",
            accountNumber = "TESTOPENINGUSD",
            currency = "USD"
        )
        dao.createBankAccount(usdAccount)
        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "opening-cash-test", businessDate = LocalDate.now().minusDays(1).toString(),
            amountCents = 10_000L, note = "Apertura de prueba", createdAt = timestamp
        ))
        assertTrue("Un saldo inicial DOP no puede cobrarse en una cuenta USD.", runCatching {
            dao.registerCustomerOpeningBalancePayment(
                "opening-customer", 500L, timestamp, "Moneda distinta",
                externalReference = "opening-customer-wrong-currency",
                paymentMethod = "Transferencia", bankAccountId = usdAccount.id
            )
        }.isFailure)
        assertTrue(dao.registerCustomerOpeningBalancePayment(
            "opening-customer", 2_000L, timestamp, "Abono a deuda anterior",
            externalReference = "opening-customer-payment-1", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        assertTrue("Un saldo inicial DOP de proveedor no puede pagarse desde una cuenta USD.", runCatching {
            dao.registerSupplierOpeningBalancePayment(
                "opening-supplier", 500L, timestamp, "Moneda distinta",
                externalReference = "opening-supplier-wrong-currency",
                paymentMethod = "Transferencia", bankAccountId = usdAccount.id
            )
        }.isFailure)
        assertTrue(dao.registerSupplierOpeningBalancePayment(
            "opening-supplier", 1_500L, timestamp, "Pago de deuda anterior",
            externalReference = "opening-supplier-payment-1", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierOpeningBalancePayment(
            "opening-supplier", 500L, timestamp, "Pago bancario de deuda anterior",
            externalReference = "opening-supplier-payment-2", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)

        assertFalse(dao.registerCustomerOpeningBalancePayment(
            "opening-customer", 4_001L, timestamp, "Intento de sobrepago"
        ) is PaymentValidation.Accepted)
        assertFalse(dao.registerSupplierOpeningBalancePayment(
            "opening-supplier", 3_501L, timestamp, "Intento de sobrepago"
        ) is PaymentValidation.Accepted)
        assertTrue(runCatching {
            dao.registerCustomerOpeningBalancePayment(
                "opening-customer", 500L, timestamp, "Duplicado",
                externalReference = "opening-customer-payment-1"
            )
        }.isFailure)
        assertTrue(runCatching {
            dao.registerSupplierOpeningBalancePayment(
                "opening-supplier", 500L, timestamp, "Pago duplicado",
                externalReference = "opening-supplier-payment-1"
            )
        }.isFailure)
        assertEquals(1, dao.customerOpeningBalancePaymentHistory("opening-customer").size)
        assertEquals(2, dao.supplierOpeningBalancePaymentHistory("opening-supplier").size)

        val customerRows = dao.customerAccountStatement("opening-customer")
        assertEquals(2, customerRows.size)
        assertEquals(6_000L, customerRows.single { it.operationType == "Saldo inicial" }.debitCents)
        assertEquals(2_000L, customerRows.single { it.operationType == "Abono saldo inicial" }.creditCents)
        assertEquals(4_000L, customerRows.sumOf { it.debitCents - it.creditCents })

        val supplierRows = dao.supplierAccountStatement("opening-supplier")
        assertEquals(3, supplierRows.size)
        assertEquals(5_000L, supplierRows.single { it.operationType == "Saldo inicial" }.debitCents)
        assertEquals(2_000L, supplierRows.filter { it.operationType == "Abono saldo inicial" }.sumOf { it.creditCents })
        assertEquals(3_000L, supplierRows.sumOf { it.debitCents - it.creditCents })
        assertEquals(4_000L, dao.openCustomerOpeningBalances().single { it.id == "opening-customer" }.balanceCents)
        assertEquals(3_000L, dao.openSupplierOpeningBalances().single { it.id == "opening-supplier" }.balanceCents)

        assertTrue(runCatching {
            dao.registerCustomerOpeningBalancePayment(
                "opening-customer", 500L,
                LocalDate.now().minusDays(3).toString() + "T10:00:00",
                "Fecha anterior a la deuda"
            )
        }.isFailure)

        val agingRow = dao.receivablesAging(LocalDate.now().toString())
            .single { it.sourceType == "Saldo inicial" && it.customerId == "opening-customer" }
        assertEquals(6_000L, agingRow.totalCents)
        assertEquals(2_000L, agingRow.paidCents)
        assertEquals(4_000L, agingRow.balanceCents)
        assertEquals(2, agingRow.overdueDays)

        val start = LocalDate.now().minusDays(1).toString() + "T00:00:00"
        val end = LocalDate.now().plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(start, end)
        assertEquals(2_000L, report.collectionsCents)
        assertEquals(2_000L, report.supplierPaymentsCents)
        assertEquals(2_000L, report.nonCashCollectionsCents)
        assertEquals(1_500L, report.cashSupplierPaymentsCents)
        assertEquals(500L, report.nonCashSupplierPaymentsCents)
        assertEquals(8_500L, report.cashAvailableCents)
        assertEquals(4_000L, report.receivablesCents)
        assertEquals(3_000L, report.payablesCents)
        val dashboard = dao.dashboardSummary(LocalDate.now().toString())
        assertEquals(4_000L, dashboard.receivablesCents)
        assertEquals(3_000L, dashboard.payablesCents)
        assertEquals(1_500L, dao.bankAccountBalancesAt(end).single { it.accountId == bankAccountId }.availableCents)
        val bankRows = dao.bankMovementsBetween(start, end, 50)
        assertEquals(2, bankRows.size)
        assertEquals(1_500L, bankRows.sumOf { it.impactCents })

        val periodRows = dao.periodTransactionsPage(start, end, 50, 0)
        assertTrue(periodRows.any { it.operationType == "Abono saldo inicial cliente" && it.cashImpactCents == 0L })
        assertTrue(periodRows.any { it.operationType == "Abono saldo inicial proveedor" && it.cashImpactCents == -1_500L })
        assertTrue(periodRows.any { it.operationType == "Abono saldo inicial proveedor" && it.cashImpactCents == 0L })
        assertTrue(dao.recentBusinessActivities(50).any { it.operationType == "Abono saldo inicial cliente" })
        assertTrue(dao.recentBusinessActivities(50).any { it.operationType == "Abono saldo inicial proveedor" })

        assertTrue(runCatching {
            dao.updateCustomerWithOpeningBalance(
                "opening-customer", "Cliente con saldo inicial", null, "", "", 7_000L,
                LocalDate.now().minusDays(2).toString()
            )
        }.isFailure)
        assertTrue(runCatching {
            dao.updateSupplierWithOpeningBalance(
                "opening-supplier", "Proveedor con saldo inicial", null, "", "", 6_000L,
                LocalDate.now().minusDays(2).toString()
            )
        }.isFailure)

        val customerOpeningPayment = dao.customerOpeningBalancePaymentHistory("opening-customer").single()
        assertTrue(dao.reverseCustomerOpeningBalancePayment(
            customerOpeningPayment.id, timestamp, "Abono aplicado por error"
        ))
        assertTrue("El reintento exacto de reversión debe ser idempotente.", dao.reverseCustomerOpeningBalancePayment(
            customerOpeningPayment.id, timestamp, "Abono aplicado por error"
        ))
        assertTrue(runCatching {
            dao.reverseCustomerOpeningBalancePayment(customerOpeningPayment.id, timestamp, "Motivo diferente")
        }.isFailure)
        val supplierPayments = dao.supplierOpeningBalancePaymentHistory("opening-supplier")
            .filter { it.reversalOfPaymentId == null }
        val cashOpeningPayment = supplierPayments.single { it.paymentMethod == "Efectivo" }
        val transferOpeningPayment = supplierPayments.single { it.paymentMethod == "Transferencia" }
        assertTrue(dao.reverseSupplierOpeningBalancePayment(cashOpeningPayment.id, timestamp, "Pago duplicado en efectivo"))
        assertTrue("El reintento exacto del pago revertido debe ser idempotente.", dao.reverseSupplierOpeningBalancePayment(
            cashOpeningPayment.id, timestamp, "Pago duplicado en efectivo"
        ))
        assertTrue(runCatching {
            dao.reverseSupplierOpeningBalancePayment(cashOpeningPayment.id, timestamp, "Motivo diferente")
        }.isFailure)
        assertTrue(dao.reverseSupplierOpeningBalancePayment(transferOpeningPayment.id, timestamp, "Transferencia duplicada"))
        assertTrue(dao.reverseSupplierOpeningBalancePayment(transferOpeningPayment.id, timestamp, "Transferencia duplicada"))
        val accountMovements = dao.bankAccountMovementsBefore(bankAccountId, end)
        assertEquals(4, accountMovements.size)
        assertEquals(0L, accountMovements.sumOf { it.amountCents })
        assertTrue(accountMovements.all { it.bankAccountId == bankAccountId })
        assertEquals(
            0L,
            dao.bankAccountBalancesAt(end).single { it.accountId == bankAccountId }.availableCents
        )
        assertTrue(runCatching {
            dao.reverseCustomerOpeningBalancePayment(
                dao.customerOpeningBalancePaymentHistory("opening-customer")
                    .single { it.reversalOfPaymentId == null }.id,
                timestamp, "Segundo intento de reversión"
            )
        }.isFailure)
        assertTrue(runCatching {
            dao.reverseCustomerOpeningBalancePayment(
                dao.customerOpeningBalancePaymentHistory("opening-customer")
                    .single { it.reversalOfPaymentId != null }.id,
                timestamp, "Intento de revertir la reversión"
            )
        }.isFailure)

        // Original payments and their negative reversal entries must net to zero.
        // The outstanding debt is asserted separately through openCustomer/ SupplierOpeningBalances.
        assertEquals(0L, dao.customerOpeningBalancePaymentsTotal("opening-customer"))
        assertEquals(0L, dao.supplierOpeningBalancePaymentsTotal("opening-supplier"))
        assertEquals(2, dao.customerOpeningBalancePaymentCount("opening-customer"))
        assertEquals(4, dao.supplierOpeningBalancePaymentCount("opening-supplier"))
        assertTrue(runCatching {
            dao.updateCustomerWithOpeningBalance(
                "opening-customer", "Cliente con saldo inicial", null, "", "", 7_000L,
                LocalDate.now().minusDays(2).toString()
            )
        }.isFailure)
        assertTrue(runCatching {
            dao.updateSupplierWithOpeningBalance(
                "opening-supplier", "Proveedor con saldo inicial", null, "", "", 6_000L,
                LocalDate.now().minusDays(2).toString()
            )
        }.isFailure)
        assertEquals(6_000L, dao.openCustomerOpeningBalances().single().balanceCents)
        assertEquals(5_000L, dao.openSupplierOpeningBalances().single().balanceCents)
        val reversedCustomerRows = dao.customerAccountStatement("opening-customer")
        val customerReversalRow = reversedCustomerRows.single { it.operationType == "Reversión de abono saldo inicial" }
        assertEquals(2_000L, customerReversalRow.debitCents)
        assertEquals(0L, customerReversalRow.creditCents)
        assertEquals(6_000L, reversedCustomerRows.sumOf { it.debitCents - it.creditCents })
        val reversedSupplierRows = dao.supplierAccountStatement("opening-supplier")
        assertEquals(2_000L, reversedSupplierRows.filter { it.operationType == "Reversión de abono saldo inicial" }.sumOf { it.debitCents })
        assertEquals(5_000L, reversedSupplierRows.sumOf { it.debitCents - it.creditCents })

        val reversedReport = dao.periodReport(start, end)
        assertEquals(0L, reversedReport.collectionsCents)
        assertEquals(0L, reversedReport.supplierPaymentsCents)
        assertEquals(0L, reversedReport.cashSupplierPaymentsCents)
        assertEquals(0L, reversedReport.nonCashSupplierPaymentsCents)
        assertEquals(10_000L, reversedReport.cashAvailableCents)
        assertEquals(6_000L, reversedReport.receivablesCents)
        assertEquals(5_000L, reversedReport.payablesCents)
        assertEquals(0L, dao.bankAccountBalancesAt(end).single { it.accountId == bankAccountId }.availableCents)
        assertEquals(0L, dao.bankMovementsBetween(start, end, 50).sumOf { it.impactCents })
        val reversedPeriodRows = dao.periodTransactionsPage(start, end, 50, 0)
        assertTrue(reversedPeriodRows.any { it.operationType == "Reversión de abono saldo inicial cliente" && it.amountCents == -2_000L })
        assertTrue(reversedPeriodRows.any { it.operationType == "Reversión de pago de saldo inicial proveedor" && it.cashImpactCents == 1_500L })
    }

    @Test
    fun legacyCardEntriesAreNotMisreportedAsBankTransfers() = runBlocking {
        val timestamp = now()
        dao.insertSale(sale("legacy-card-sale", 10_000L))
        dao.insertPayment(PaymentEntity(
            id = "legacy-card-payment", saleId = "legacy-card-sale",
            amountCents = 2_000L, paidAt = timestamp, note = "Registro histórico",
            paymentMethod = "Tarjeta"
        ))
        val report = dao.periodReport(
            LocalDate.now().toString() + "T00:00:00",
            LocalDate.now().plusDays(1).toString() + "T00:00:00"
        )
        assertEquals(0L, report.nonCashCollectionsCents)
        assertEquals(2_000L, report.unclassifiedCollectionsCents)
        assertEquals(0L, dao.bankBalanceAt(LocalDate.now().plusDays(1).toString()).availableCents)
        assertTrue(dao.bankMovementsBetween(
            LocalDate.now().toString() + "T00:00:00",
            LocalDate.now().plusDays(1).toString() + "T00:00:00",
            50
        ).isEmpty())
    }

    @Test
    fun reversingOpeningBalancePaymentsReconcilesCashBankAndAccountLedgers() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-opening-reversals", timestamp)
        val openingDate = LocalDate.now().minusDays(1).toString()
        val endExclusive = LocalDate.now().plusDays(1).toString() + "T00:00:00"
        dao.insertCustomer(CustomerEntity(
            id = "reversal-customer", name = "Cliente reversión", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 10_000L, openingBalanceAt = openingDate,
            currencyCode = "DOP"
        ))
        dao.insertSupplier(SupplierEntity(
            id = "reversal-supplier", name = "Proveedor reversión", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 10_000L, openingBalanceAt = openingDate,
            currencyCode = "DOP"
        ))
        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "reversal-cash-opening", businessDate = openingDate,
            amountCents = 50_000L, note = "Apertura de prueba", createdAt = timestamp
        ))
        dao.recordBankAccountOpeningBalance(BankAccountOpeningBalanceEntity(
            id = "reversal-bank-opening", bankAccountId = bankAccountId,
            businessDate = openingDate, amountCents = 100_000L,
            note = "Apertura de prueba", createdAt = timestamp
        ))

        assertTrue(dao.registerCustomerOpeningBalancePayment(
            "reversal-customer", 3_000L, timestamp, "Cobro transferencia",
            externalReference = "reversal-customer-bank", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerCustomerOpeningBalancePayment(
            "reversal-customer", 1_000L, timestamp, "Cobro efectivo",
            externalReference = "reversal-customer-cash", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierOpeningBalancePayment(
            "reversal-supplier", 2_000L, timestamp, "Pago transferencia",
            externalReference = "reversal-supplier-bank", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierOpeningBalancePayment(
            "reversal-supplier", 500L, timestamp, "Pago efectivo",
            externalReference = "reversal-supplier-cash", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)

        val customerPayments = dao.customerOpeningBalancePaymentHistory("reversal-customer")
        val supplierPayments = dao.supplierOpeningBalancePaymentHistory("reversal-supplier")
        assertTrue(dao.reverseCustomerOpeningBalancePayment(
            customerPayments.single { it.externalReference == "reversal-customer-bank" }.id,
            LocalDateTime.parse(timestamp).plusSeconds(1).toString(), "Cobro duplicado"
        ))
        assertTrue(dao.reverseCustomerOpeningBalancePayment(
            customerPayments.single { it.externalReference == "reversal-customer-cash" }.id,
            LocalDateTime.parse(timestamp).plusSeconds(2).toString(), "Cobro incorrecto"
        ))
        assertTrue(dao.reverseSupplierOpeningBalancePayment(
            supplierPayments.single { it.externalReference == "reversal-supplier-bank" }.id,
            LocalDateTime.parse(timestamp).plusSeconds(3).toString(), "Pago duplicado"
        ))
        assertTrue(dao.reverseSupplierOpeningBalancePayment(
            supplierPayments.single { it.externalReference == "reversal-supplier-cash" }.id,
            LocalDateTime.parse(timestamp).plusSeconds(4).toString(), "Pago incorrecto"
        ))

        val cashReport = dao.periodReport(openingDate, endExclusive)
        val bank = dao.bankBalanceAt(endExclusive)
        val bankRows = dao.bankMovementsBetween(openingDate + "T00:00:00", endExclusive, 50)
        val cashRows = dao.periodTransactionsPage(openingDate, endExclusive, 100, 0)
            .filter { it.cashImpactCents != 0L }

        assertEquals(0L, cashReport.cashCollectionsCents)
        assertEquals(0L, cashReport.cashSupplierPaymentsCents)
        assertEquals(50_000L, cashReport.cashAvailableCents)
        assertEquals(100_000L, bank.availableCents)
        assertEquals(4, bankRows.size)
        assertEquals(0L, bankRows.sumOf { it.impactCents })
        assertEquals(0L, cashRows.sumOf { it.cashImpactCents })
        assertEquals(10_000L, dao.customerAccountStatement("reversal-customer")
            .sumOf { it.debitCents - it.creditCents })
        assertEquals(10_000L, dao.supplierAccountStatement("reversal-supplier")
            .sumOf { it.debitCents - it.creditCents })
    }

    @Test
    fun compatibilityBankBalanceUsesAccountLedgersAndRejectsMixedCurrencies() = runBlocking {
        val timestamp = now()
        val dopAccount = createTestBankAccount("global-balance-dop-1", timestamp)
        val secondDop = createTestBankAccount("global-balance-dop-2", timestamp)
        dao.insertBankAccountMovement(
            BankAccountMovementEntity(
                id = "global-balance-movement-1",
                bankAccountId = dopAccount,
                movementType = "TEST_CREDIT",
                referenceType = "TEST",
                referenceId = "global-balance-1",
                amountCents = 12_500L,
                occurredAt = timestamp,
                createdAt = timestamp
            )
        )
        dao.insertBankAccountMovement(
            BankAccountMovementEntity(
                id = "global-balance-movement-2",
                bankAccountId = secondDop,
                movementType = "TEST_CREDIT",
                referenceType = "TEST",
                referenceId = "global-balance-2",
                amountCents = 7_500L,
                occurredAt = timestamp,
                createdAt = timestamp
            )
        )
        val end = LocalDate.now().plusDays(1).toString() + "T00:00:00"
        val snapshot = dao.bankBalanceAt(end)
        assertEquals(20_000L, snapshot.availableCents)

        dao.createBankAccount(
            BankAccountEntity(
                id = "global-balance-usd",
                bankName = "Banco de prueba",
                accountName = "Cuenta USD",
                accountNumber = "TESTUSD0001",
                accountType = "Ahorro",
                currency = "USD",
                active = true,
                createdAt = timestamp,
                updatedAt = timestamp
            )
        )
        dao.insertBankAccountMovement(
            BankAccountMovementEntity(
                id = "global-balance-movement-usd",
                bankAccountId = "global-balance-usd",
                movementType = "TEST_CREDIT",
                referenceType = "TEST",
                referenceId = "global-balance-usd",
                amountCents = 5_000L,
                occurredAt = timestamp,
                createdAt = timestamp
            )
        )
        assertTrue(
            "Un saldo global escalar debe rechazar monedas distintas en lugar de sumarlas.",
            runCatching { dao.bankBalanceAt(end) }.isFailure
        )
        assertEquals(
            listOf("DOP" to 20_000L, "USD" to 5_000L),
            aggregateBankBalancesByCurrency(dao.bankAccountBalancesAt(end))
                .map { it.currency to it.availableCents }
        )
    }

    @Test
    fun bankBalanceSeparatesTransferMovementsFromCash() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-balance-separates", timestamp)
        dao.recordBankAccountOpeningBalance(BankAccountOpeningBalanceEntity(
            id = "bank-opening-test", bankAccountId = bankAccountId,
            businessDate = LocalDate.now().minusDays(1).toString(),
            amountCents = 100_000L, note = "Saldo inicial de prueba", createdAt = timestamp
        ))
        dao.insertSale(sale("bank-sale", 30_000L).copy(createdAt = timestamp, currencyCode = "DOP"))
        assertTrue(dao.registerPayment(
            "bank-sale", 25_000L, timestamp, "Cobro por transferencia", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        dao.insertPurchase(PurchaseEntity(
            id = "bank-purchase", supplierId = null,
            subtotalCents = 20_000L, discountCents = 0L, totalCents = 20_000L,
            paidCents = 0L, balanceCents = 20_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        assertTrue(dao.registerSupplierPayment(
            "bank-purchase", 10_000L, timestamp, "Pago por transferencia", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        dao.recordExpense(ExpenseEntity(
            id = "bank-expense", category = "Servicios", description = "Internet",
            amountCents = 5_000L, occurredAt = timestamp, paymentMethod = "Transferencia",
            note = "", createdAt = timestamp,
            currencyCode = "DOP"
        ), bankAccountId)
        dao.insertSaleReturn(SaleReturnEntity(
            id = "bank-sale-refund", saleId = "bank-sale", amountCents = 2_000L,
            settlement = "refund", reason = "Reembolso de prueba", createdAt = timestamp,
            paymentMethod = "Transferencia",
        ))
        dao.completeSaleRefund("bank-sale-refund", timestamp, "Transferencia", bankAccountId)
        dao.voidExpense("bank-expense", "Anulación de prueba", timestamp)
        assertTrue(runCatching {
            dao.voidExpense("bank-expense", "Segunda anulación", timestamp)
        }.isFailure)
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "bank-supplier-refund", purchaseId = "bank-purchase", amountCents = 4_000L,
            settlement = "refund", reason = "Reembolso de proveedor", createdAt = timestamp,
            paymentMethod = "Transferencia",
        ))
        dao.completePurchaseRefund("bank-supplier-refund", timestamp, "Transferencia", bankAccountId)

        val bank = dao.bankBalanceAt(LocalDate.now().plusDays(1).toString())
        assertTrue(bank.openingConfigured)
        assertEquals(100_000L, bank.openingBalanceCents)
        assertEquals(117_000L, bank.availableCents)
        val bankRows = dao.bankMovementsBetween(
            LocalDate.now().toString() + "T00:00:00",
            LocalDate.now().plusDays(1).toString() + "T00:00:00",
            50
        )
        assertEquals(6, bankRows.size)
        assertEquals(17_000L, bankRows.sumOf { it.impactCents })

        val cash = dao.periodReport(LocalDate.now().minusDays(1).toString(), LocalDate.now().plusDays(1).toString())
        assertEquals(0L, cash.cashCollectionsCents)
        assertEquals(0L, cash.cashSupplierPaymentsCents)
    }

    @Test
    fun cashAndBankLedgersReconcileTogetherAcrossMixedMovementsAndVoids() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-cash-bank-reconcile", timestamp)
        val today = LocalDate.now()
        val start = today.toString()
        val end = today.plusDays(1).toString()
        val startAt = start + "T00:00:00"
        val endAt = end + "T00:00:00"

        dao.recordCashOpeningBalance(CashOpeningBalanceEntity(
            id = "combined-cash-opening", businessDate = today.minusDays(1).toString(),
            amountCents = 100_000L, note = "Caja inicial sintética", createdAt = timestamp
        ))
        dao.recordBankAccountOpeningBalance(BankAccountOpeningBalanceEntity(
            id = "combined-bank-opening", bankAccountId = bankAccountId,
            businessDate = today.minusDays(1).toString(), amountCents = 200_000L,
            note = "Banco inicial sintético", createdAt = timestamp
        ))

        dao.insertSale(sale("combined-sale", 50_000L).copy(createdAt = timestamp, currencyCode = "DOP"))
        assertTrue(dao.registerPayment(
            "combined-sale", 10_000L, timestamp, "Cobro efectivo", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerPayment(
            "combined-sale", 15_000L, timestamp, "Cobro transferencia", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)

        dao.insertPurchase(PurchaseEntity(
            id = "combined-purchase", supplierId = null,
            subtotalCents = 30_000L, discountCents = 0L, totalCents = 30_000L,
            paidCents = 0L, balanceCents = 30_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        assertTrue(dao.registerSupplierPayment(
            "combined-purchase", 5_000L, timestamp, "Abono efectivo", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment(
            "combined-purchase", 7_000L, timestamp, "Abono transferencia", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)

        dao.insertExpense(ExpenseEntity(
            id = "combined-cash-expense", category = "Prueba", description = "Gasto efectivo anulado",
            amountCents = 2_000L, occurredAt = timestamp, paymentMethod = "Efectivo",
            note = "", createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.recordExpense(ExpenseEntity(
            id = "combined-bank-expense", category = "Prueba", description = "Gasto transferencia",
            amountCents = 3_000L, occurredAt = timestamp, paymentMethod = "Transferencia",
            note = "", createdAt = timestamp,
            currencyCode = "DOP"
        ), bankAccountId)
        dao.voidExpense("combined-cash-expense", "Anulación sintética", timestamp)

        dao.insertSaleReturn(SaleReturnEntity(
            id = "combined-sale-refund-cash", saleId = "combined-sale",
            amountCents = 4_000L, settlement = "refund", reason = "Devolución efectivo",
            createdAt = timestamp, paymentMethod = "Efectivo",
            refundStatus = "completed", refundCompletedAt = timestamp
        ))
        dao.insertSaleReturn(SaleReturnEntity(
            id = "combined-sale-refund-bank", saleId = "combined-sale",
            amountCents = 6_000L, settlement = "refund", reason = "Devolución transferencia",
            createdAt = timestamp, paymentMethod = "Transferencia"
        ))
        dao.completeSaleRefund("combined-sale-refund-bank", timestamp, "Transferencia", bankAccountId)
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "combined-supplier-refund-cash", purchaseId = "combined-purchase",
            amountCents = 3_000L, settlement = "refund", reason = "Reembolso efectivo",
            createdAt = timestamp, paymentMethod = "Efectivo",
            refundStatus = "completed", refundCompletedAt = timestamp
        ))
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "combined-supplier-refund-bank", purchaseId = "combined-purchase",
            amountCents = 4_000L, settlement = "refund", reason = "Reembolso transferencia",
            createdAt = timestamp, paymentMethod = "Transferencia"
        ))
        dao.completePurchaseRefund("combined-supplier-refund-bank", timestamp, "Transferencia", bankAccountId)

        val report = dao.periodReport(start, end)
        val cashRows = dao.periodTransactionsPage(startAt, endAt, 100, 0)
            .filter { it.cashImpactCents != 0L }
        val bank = dao.bankBalanceAt(end)
        val bankRows = dao.bankMovementsBetween(startAt, endAt, 100, 0)

        // Caja: 100,000 + 10,000 - 5,000 - 2,000 + 2,000 - 4,000 + 3,000.
        assertEquals(4_000L, cashRows.sumOf { it.cashImpactCents })
        assertEquals(100_000L, report.cashOpeningBalanceCents)
        assertEquals(104_000L, report.cashAvailableCents)
        assertEquals(report.cashAvailableCents,
            report.cashOpeningBalanceCents + cashRows.sumOf { it.cashImpactCents })

        // Banco: 200,000 + 15,000 - 7,000 - 3,000 + 3,000 - 6,000 + 4,000.
        assertTrue(bank.openingConfigured)
        assertEquals(200_000L, bank.openingBalanceCents)
        assertEquals(3_000L, bankRows.sumOf { it.impactCents })
        assertEquals(203_000L, bank.availableCents)
        assertEquals(bank.availableCents, bank.openingBalanceCents + bankRows.sumOf { it.impactCents })

        assertEquals(10_000L, report.cashCollectionsCents)
        assertEquals(5_000L, report.cashSupplierPaymentsCents)
        assertEquals(4_000L, report.cashRefundsCents)
        assertEquals(3_000L, report.cashSupplierRefundsCents)
        assertEquals(5, bankRows.size)
        assertTrue(cashRows.none { it.referenceId == "combined-bank-expense" })
        assertTrue(bankRows.none { it.referenceId == "combined-cash-expense" })
    }

    @Test
    fun bankMovementHistoryCanBeReadAcrossPagesWithoutOmittingRows() = runBlocking {
        val start = LocalDate.now().toString() + "T00:00:00"
        val end = LocalDate.now().plusDays(1).toString() + "T00:00:00"
        repeat(65) { index ->
            val occurredAt = LocalDate.now().atTime(12, 0).plusSeconds(index.toLong()).toString()
            dao.insertExpense(ExpenseEntity(
                id = "bank-page-expense-$index",
                category = "Prueba",
                description = "Transferencia de prueba $index",
                amountCents = 100L,
                occurredAt = occurredAt,
                paymentMethod = "Transferencia",
                note = "",
                createdAt = occurredAt
            ))
        }

        val firstPage = dao.bankMovementsBetween(start, end, 50, 0)
        val secondPage = dao.bankMovementsBetween(start, end, 50, 50)
        val allRows = firstPage + secondPage

        assertEquals(50, firstPage.size)
        assertEquals(15, secondPage.size)
        assertEquals(65, allRows.size)
        assertEquals(65, allRows.map { it.referenceId }.distinct().size)
        assertEquals(-6_500L, allRows.sumOf { it.impactCents })
    }

    @Test
    fun editedProductPriceIsUsedBySaleAndIncludedInCashDrawer() = runBlocking {
        val timestamp = now()
        val original = product(stock = 2_000L)
        dao.createProductWithOpeningStock(original)

        assertEquals(1, dao.updateProductDetails(
            productId = original.id,
            sku = original.sku,
            name = original.name,
            description = original.description,
            costCents = original.costCents,
            priceCents = 2_500L,
            costCurrencyCode = "DOP",
            priceCurrencyCode = "DOP",
            leadTimeDays = original.leadTimeDays,
            safetyStockDays = original.safetyStockDays,
            updatedAt = timestamp
        ))
        val updated = dao.findProduct(original.id)!!
        assertEquals(2_500L, updated.priceCents)

        val saleId = "edited-production-price-cash-sale"
        val sale = sale(saleId, updated.priceCents).copy(createdAt = timestamp)
        val line = saleLine(saleId).copy(
            unitPriceCents = updated.priceCents,
            lineTotalCents = updated.priceCents,
            unitCostCents = updated.costCents
        )
        dao.createSaleWithInitialPayment(
            sale = sale,
            lines = listOf(line),
            initialPaymentCents = updated.priceCents,
            paidAt = timestamp,
            paymentMethod = "Efectivo"
        )

        val dayStart = timestamp.take(10) + "T00:00:00"
        val dayEnd = LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(dayStart, dayEnd)
        assertEquals(2_500L, dao.findSale(saleId)?.totalCents)
        assertEquals(2_500L, dao.paymentHistoryForSale(saleId).sumOf { it.amountCents })
        assertEquals(2_500L, report.cashCollectionsCents)
        assertEquals(2_500L, report.cashAvailableCents)
    }

    @Test
    fun recipeCreatedProductEditedPriceIsUsedBySaleAndIncludedInCashDrawer() = runBlocking {
        val timestamp = now()
        val ingredient = product(5_000L).copy(
            id = "recipe-edited-price-ingredient",
            sku = "RECIPE-EDITED-PRICE-ING",
            name = "Ingrediente para prueba de caja",
            costCents = 1_500L,
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(ingredient)

        val created = product(0L).copy(
            id = "recipe-edited-price-product",
            sku = "RECIPE-EDITED-PRICE",
            name = "Producto de receta con precio editado",
            costCents = 0L,
            priceCents = 5_500L,
            stockMilliUnits = 0L,
            updatedAt = timestamp
        )
        val batch = ProductionBatchEntity(
            id = "recipe-edited-price-batch",
            operationId = "recipe-edited-price-operation",
            productId = created.id,
            quantityMilliUnits = 3_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            additionalCostCents = 600L,
            mode = "recipe",
            notes = "Regresión de precio después de producción por receta",
            createdAt = timestamp
        )
        val consumptions = listOf(
            ProductionConsumptionEntity(
                id = "recipe-edited-price-consumption",
                batchId = batch.id,
                productId = ingredient.id,
                quantityMilliUnits = 2_000L,
                unitCostCents = 0L,
                totalCostCents = 0L
            )
        )

        dao.registerProductionBatch(batch, consumptions, created)
        val produced = dao.findProduct(created.id)!!
        assertEquals(1_200L, produced.costCents)
        assertEquals(3_000L, produced.stockMilliUnits)
        assertEquals(5_500L, produced.priceCents)
        assertEquals(3_000L, dao.findProduct(ingredient.id)!!.stockMilliUnits)

        assertEquals(1, dao.updateProductDetails(
            productId = produced.id,
            sku = produced.sku,
            name = produced.name,
            description = produced.description,
            costCents = produced.costCents,
            priceCents = 2_500L,
            costCurrencyCode = "DOP",
            priceCurrencyCode = "DOP",
            leadTimeDays = produced.leadTimeDays,
            safetyStockDays = produced.safetyStockDays,
            updatedAt = timestamp
        ))

        val updated = dao.findProduct(created.id)!!
        assertEquals(2_500L, updated.priceCents)
        assertEquals(1_200L, updated.costCents)

        val saleId = "recipe-edited-price-cash-sale"
        val sale = sale(saleId, updated.priceCents).copy(createdAt = timestamp)
        val line = saleLine(saleId).copy(
            productId = updated.id,
            unitPriceCents = updated.priceCents,
            lineTotalCents = updated.priceCents,
            unitCostCents = updated.costCents
        )
        assertTrue(dao.createSaleWithInitialPaymentIdempotent(
            idempotencyKey = saleId,
            sale = sale,
            lines = listOf(line),
            initialPaymentCents = updated.priceCents,
            paidAt = timestamp,
            paymentMethod = "Efectivo"
        ))

        val savedSale = dao.findSale(saleId)!!
        val savedLine = dao.saleLinesForSale(saleId).single()
        val savedPayment = dao.paymentHistoryForSale(saleId).single()
        val date = timestamp.take(10)
        val end = LocalDate.parse(date).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(date + "T00:00:00", end)
        val finalProduct = dao.findProduct(created.id)!!

        assertEquals(2_500L, savedSale.totalCents)
        assertEquals(2_500L, savedLine.unitPriceCents)
        assertEquals(1_200L, savedLine.unitCostCents)
        assertEquals(2_500L, savedPayment.amountCents)
        assertEquals("Efectivo", savedPayment.paymentMethod)
        assertEquals(2_500L, report.cashCollectionsCents)
        assertEquals(2_500L, report.cashAvailableCents)
        assertEquals(2_000L, finalProduct.stockMilliUnits)
        assertEquals(2_500L, finalProduct.priceCents)
    }

    @Test
    fun manualSalePriceOverrideKeepsCatalogCostProfitInventoryAndCashConsistent() = runBlocking {
        val timestamp = now()
        val original = product(stock = 2_000L).copy(costCents = 500L, priceCents = 1_000L)
        dao.createProductWithOpeningStock(original)

        // The catalog remains at RD$10 while this transaction is manually priced at RD$15.
        val saleId = "manual-sale-price-override"
        val salePriceCents = 1_500L
        val line = saleLine(saleId).copy(
            unitPriceCents = salePriceCents,
            lineTotalCents = salePriceCents,
            unitCostCents = original.costCents
        )
        dao.createSaleWithInitialPayment(
            sale = sale(saleId, salePriceCents).copy(createdAt = timestamp),
            lines = listOf(line),
            initialPaymentCents = salePriceCents,
            paidAt = timestamp,
            paymentMethod = "Efectivo"
        )

        val savedProduct = dao.findProduct(original.id)!!
        val savedLine = dao.saleLinesForSale(saleId).single()
        val date = timestamp.substring(0, 10)
        val end = LocalDate.parse(date).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(date + "T00:00:00", end)
        val profit = dao.periodProfit(date + "T00:00:00", end)

        assertEquals("El precio habitual no debe cambiar por editar el precio en el carrito.", 1_000L, savedProduct.priceCents)
        assertEquals("El costo del producto debe permanecer intacto.", 500L, savedProduct.costCents)
        assertEquals("La línea debe guardar el precio manual.", salePriceCents, savedLine.unitPriceCents)
        assertEquals("La línea debe conservar el costo histórico.", 500L, savedLine.unitCostCents)
        assertEquals("La venta debe cobrar el precio manual.", salePriceCents, dao.findSale(saleId)?.totalCents)
        assertEquals("El inventario debe descontar una unidad.", 1_000L, savedProduct.stockMilliUnits)
        assertEquals("La caja debe reflejar el cobro real.", salePriceCents, report.cashCollectionsCents)
        assertEquals("La ganancia bruta debe ser RD$10.", 1_000L, profit.grossProfitCents)
    }

    @Test
    fun cashSaleInitialTransferIsVisibleInBankWithoutOpeningBalance() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-initial-sale-transfer", timestamp)
        dao.createProductWithOpeningStock(product(stock = 1_000L))

        dao.createSaleWithInitialPayment(
            sale("initial-transfer-sale", 10_000L).copy(createdAt = timestamp),
            listOf(saleLine("initial-transfer-sale")),
            initialPaymentCents = 10_000L,
            paidAt = timestamp,
            paymentMethod = "Transferencia",
            bankAccountId = bankAccountId
        )

        val savedPayment = dao.paymentHistoryForSale("initial-transfer-sale").single()
        assertEquals("Transferencia", savedPayment.paymentMethod)
        assertEquals(10_000L, savedPayment.amountCents)

        val bank = dao.bankBalanceAt(LocalDate.now().plusDays(1).toString())
        assertFalse("El test debe representar un banco sin apertura configurada.", bank.openingConfigured)
        assertEquals(10_000L, bank.availableCents)

        val movements = dao.bankMovementsBetween(
            LocalDate.now().toString() + "T00:00:00",
            LocalDate.now().plusDays(1).toString() + "T00:00:00",
            50
        )
        assertEquals(1, movements.size)
        assertEquals("Cobro / abono", movements.single().operationType)
        assertEquals(10_000L, movements.single().impactCents)
        assertTrue(movements.single().details.contains("Transferencia"))
    }

    @Test
    fun recentBusinessActivitiesIncludesSalesCollectionsSupplierPaymentsExpensesAndStockAdjustments() = runBlocking {
        val timestamp = now()
        dao.insertCustomer(CustomerEntity(
            id = "activity-customer", name = "Cliente actividad", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSupplier(SupplierEntity(
            id = "activity-supplier", name = "Proveedor actividad", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSale(sale("activity-sale", 10_000L).copy(
            customerId = "activity-customer", createdAt = timestamp
        ))
        assertTrue(dao.registerPayment(
            "activity-sale", 2_000L, timestamp, "Abono de cliente", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        dao.insertPurchase(PurchaseEntity(
            id = "activity-purchase", supplierId = "activity-supplier",
            subtotalCents = 8_000L, discountCents = 0L, totalCents = 8_000L,
            paidCents = 0L, balanceCents = 8_000L, status = "open", createdAt = timestamp
        ))
        assertTrue(dao.registerSupplierPayment(
            "activity-purchase", 1_500L, timestamp, "Abono a proveedor", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        dao.insertExpense(ExpenseEntity(
            id = "activity-expense", category = "Transporte", description = "Entrega",
            amountCents = 500L, occurredAt = timestamp, paymentMethod = "Efectivo",
            note = "", createdAt = timestamp
        ))
        dao.createProductWithOpeningStock(product(stock = 2_000L).copy(updatedAt = timestamp))
        dao.adjustStock("product-1", -500L, "Merma", timestamp, "test-adjustment-669")

        val activities = dao.recentBusinessActivities(10)
        val types = activities.map { it.operationType }.toSet()
        assertTrue(types.contains("Venta"))
        assertTrue(types.contains("Compra"))
        assertTrue(types.contains("Cobro / abono"))
        assertTrue(types.contains("Pago a proveedor"))
        assertTrue(types.contains("Gasto"))
        assertTrue(types.contains("Ajuste de inventario"))
        assertEquals("Cada operación del escenario debe aparecer una sola vez.", 6, activities.size)
        assertEquals(-1_500L, activities.single { it.operationType == "Pago a proveedor" }.cashImpactCents)
        assertEquals(2_000L, activities.single { it.operationType == "Cobro / abono" }.cashImpactCents)
    }

    @Test
    fun recentActivitiesCombinesInitialSalePaymentButKeepsLaterCollectionsSeparate() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-recent-activities", timestamp)
        dao.insertSale(sale("activity-initial-payment", 10_000L).copy(createdAt = timestamp))
        assertTrue(dao.registerPayment(
            "activity-initial-payment", 6_000L, timestamp, "Pago inicial", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerPayment(
            "activity-initial-payment", 1_000L, timestamp, "Abono posterior", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)

        val activities = dao.recentBusinessActivities(10)
        val saleActivity = activities.single { it.operationType == "Venta" }
        assertTrue(saleActivity.details.contains("Pago inicial"))
        assertTrue(saleActivity.details.contains("Efectivo"))
        assertEquals(6_000L, saleActivity.cashImpactCents)
        assertEquals(1, activities.count { it.operationType == "Cobro / abono" })
        assertEquals("Abono posterior", activities.single { it.operationType == "Cobro / abono" }.details.substringBefore(" · "))
        assertEquals(2, activities.size)
    }

    @Test
    fun periodReportDetailIncludesInitialCashPaymentInSaleCashImpact() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-period-report-detail", timestamp)
        val today = LocalDate.now()
        dao.insertSale(sale("report-initial-cash", 10_000L).copy(createdAt = timestamp))
        // SaleLineEntity.productId is a real FK: create its parent product fixture
        // before inserting either line. Keep the stock ledger and FK checks enabled.
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(updatedAt = timestamp))
        // Two product lines must remain one financial sale row, not multiply its total.
        dao.insertSaleLines(listOf(
            saleLine("report-initial-cash").copy(
                id = "report-initial-cash-line-a", description = "Producto A",
                unitPriceCents = 6_000L, lineTotalCents = 6_000L
            ),
            saleLine("report-initial-cash").copy(
                id = "report-initial-cash-line-b", description = "Producto B",
                unitPriceCents = 4_000L, lineTotalCents = 4_000L
            )
        ))
        assertTrue(dao.registerPayment(
            "report-initial-cash", 6_000L, timestamp, "Pago inicial", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerPayment(
            "report-initial-cash", 1_000L, timestamp, "Abono posterior", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)

        val rows = dao.periodTransactionsPage(
            today.toString(), today.plusDays(1).toString(), 100, 0
        )
        val saleRow = rows.single { it.operationType == "Venta" && it.referenceId == "report-initial-cash" }
        assertEquals(6_000L, saleRow.cashImpactCents)
        assertEquals(10_000L, saleRow.amountCents)
        assertTrue(saleRow.details.contains("Producto A"))
        assertTrue(saleRow.details.contains("Producto B"))
        dao.insertSaleServiceLines(listOf(
            SaleServiceLineEntity(
                id = "report-initial-cash-service-line",
                saleId = "report-initial-cash",
                serviceId = null,
                description = "Lavado de cabello",
                quantityMilliUnits = 1_000L,
                unitPriceCents = 2_000L,
                lineTotalCents = 2_000L,
                unitCostCents = 500L
            )
        ))
        val mixedSaleRow = dao.periodTransactionsPage(
            today.toString(), today.plusDays(1).toString(), 100, 0
        ).single { it.operationType == "Venta" && it.referenceId == "report-initial-cash" }
        assertTrue("El detalle debe incluir servicios de la misma factura.", mixedSaleRow.details.contains("Lavado de cabello"))
        assertTrue(mixedSaleRow.details.contains("Producto A"))
        assertEquals(1, rows.count { it.operationType == "Venta" && it.referenceId == "report-initial-cash" })
        // Initial collection is consolidated into the sale row; it must not
        // appear as a second "Cobro" row. Later collections remain independent rows.
        assertEquals(0, rows.count {
            it.operationType == "Cobro" && it.details.substringBefore(" · ") == "Pago inicial"
        })
        val laterCollection = rows.single {
            it.operationType == "Cobro" && it.details.contains("Abono posterior")
        }
        assertEquals(1_000L, laterCollection.amountCents)
    }

    @Test
    fun cashSupplierAdvanceAppearsAsCashOutflowAndSupplierPaymentMovement() = runBlocking {
        val timestamp = now()
        val today = LocalDate.now()
        dao.insertSupplier(SupplierEntity(
            id = "cash-flow-supplier", name = "Proveedor efectivo", document = null,
            phone = "", address = "", createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "cash-flow-purchase", supplierId = "cash-flow-supplier",
            subtotalCents = 10_000L, discountCents = 0L, totalCents = 10_000L,
            paidCents = 0L, balanceCents = 10_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))

        assertTrue(dao.registerSupplierPayment(
            "cash-flow-purchase", 2_500L, timestamp, "Abono en efectivo",
            paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)

        val report = dao.periodReport(today.toString(), today.plusDays(1).toString())
        assertEquals(2_500L, report.supplierPaymentsCents)
        assertEquals(2_500L, report.cashSupplierPaymentsCents)
        assertEquals(0L, report.nonCashSupplierPaymentsCents)

        val cashMovements = dao.periodTransactionsPage(
            today.toString(), today.plusDays(1).toString(), 100, 0
        ).filter { it.cashImpactCents != 0L }
        val supplierPayment = cashMovements.single { it.operationType == "Pago a proveedor" }
        assertEquals("Proveedor efectivo", supplierPayment.counterparty)
        assertEquals(-2_500L, supplierPayment.cashImpactCents)
        assertTrue(supplierPayment.details.contains("Efectivo"))
    }

    @Test
    fun inventoryMovementReportAndReceivablesAgingUseAuditedBalancesAndDueDates() = runBlocking {
        val today = LocalDate.now()
        val todayTimestamp = today.toString() + "T10:00:00"
        dao.createProductWithOpeningStock(product(stock = 1_500L).copy(updatedAt = todayTimestamp))
        dao.adjustStock("product-1", -500L, "Salida de prueba", todayTimestamp, "test-adjustment-722")

        val movements = dao.inventoryMovementsReport(
            today.toString() + "T00:00:00",
            today.plusDays(1).toString() + "T00:00:00"
        )
        assertEquals(2, movements.size)
        assertEquals(1_500L, movements.single { it.movementType == "OPENING_BALANCE" }.quantityMilliUnits)
        assertEquals("IN", movements.single { it.movementType == "OPENING_BALANCE" }.direction)
        val outflow = movements.single { it.movementType == "ADJUSTMENT" }
        assertEquals(500L, outflow.quantityMilliUnits)
        assertEquals("OUT", outflow.direction)
        assertEquals(1_500L, outflow.balanceBeforeMilliUnits)
        assertEquals(1_000L, outflow.balanceAfterMilliUnits)

        dao.insertCustomer(CustomerEntity(
            id = "aging-customer", name = "Cliente con mora", document = null,
            phone = "", address = "", createdAt = todayTimestamp, currencyCode = "DOP"
        ))
        dao.insertSale(sale("aging-overdue", 10_000L).copy(
            customerId = "aging-customer",
            createdAt = today.minusDays(20).toString() + "T09:00:00",
            dueAt = today.minusDays(9).toString()
        ))
        dao.insertSale(sale("aging-current", 4_000L).copy(
            customerId = "aging-customer", dueAt = today.plusDays(2).toString()
        ))
        dao.insertSale(sale("aging-no-due-date", 3_000L).copy(customerId = "aging-customer", dueAt = null))
        val aging = dao.receivablesAging(today.toString())
        val overdue = aging.single { it.saleId == "aging-overdue" }
        assertEquals("Cliente con mora", overdue.customerName)
        assertEquals(9, overdue.overdueDays)
        assertEquals(10_000L, overdue.balanceCents)
        assertEquals(0, aging.single { it.saleId == "aging-current" }.overdueDays)
        assertEquals(0, aging.single { it.saleId == "aging-no-due-date" }.overdueDays)
        assertEquals(null, aging.single { it.saleId == "aging-no-due-date" }.dueDate)
    }

    @Test
    fun agingReportsExcludeOpeningBalancesThatAreNotEffectiveYet() = runBlocking {
        val today = LocalDate.now()
        val timestamp = today.toString() + "T10:00:00"
        dao.insertCustomer(CustomerEntity(
            id = "future-opening-customer", name = "Cliente saldo futuro", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 7_000L, openingBalanceAt = today.plusDays(1).toString()
        ))
        dao.insertSupplier(SupplierEntity(
            id = "future-opening-supplier", name = "Proveedor saldo futuro", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 8_000L, openingBalanceAt = today.plusDays(1).toString()
        ))

        assertFalse(dao.receivablesAging(today.toString()).any {
            it.saleId == "OPENING-future-opening-customer"
        })
        assertFalse(dao.payablesAging(today.toString()).any {
            it.purchaseId == "OPENING-future-opening-supplier"
        })
        assertEquals(7_000L, dao.receivablesAging(today.plusDays(1).toString())
            .single { it.saleId == "OPENING-future-opening-customer" }.balanceCents)
        assertEquals(8_000L, dao.payablesAging(today.plusDays(1).toString())
            .single { it.purchaseId == "OPENING-future-opening-supplier" }.balanceCents)
    }

    @Test
    fun receivablesAgingUsesPaymentLedgerAtRequestedHistoricalCutoff() = runBlocking {
        val today = LocalDate.now()
        val timestamp = today.toString() + "T10:00:00"
        val customerId = "aging-cutoff-customer"
        dao.insertCustomer(CustomerEntity(
            id = customerId, name = "Cliente corte histórico", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSale(sale("aging-cutoff-sale", 10_000L).copy(
            customerId = customerId, createdAt = timestamp, dueAt = today.toString()
        ))

        val futurePaymentAt = today.plusDays(1).toString() + "T10:00:00"
        assertTrue(dao.registerPayment(
            "aging-cutoff-sale", 4_000L, futurePaymentAt, "Abono posterior al corte",
            externalReference = "aging-cutoff-future-payment"
        ) is PaymentValidation.Accepted)

        val asOfToday = dao.receivablesAging(today.toString())
            .single { it.saleId == "aging-cutoff-sale" }
        assertEquals("El corte no debe incluir cobros posteriores.", 0L, asOfToday.paidCents)
        assertEquals(10_000L, asOfToday.balanceCents)

        val asOfPaymentDate = dao.receivablesAging(today.plusDays(1).toString())
            .single { it.saleId == "aging-cutoff-sale" }
        assertEquals(4_000L, asOfPaymentDate.paidCents)
        assertEquals(6_000L, asOfPaymentDate.balanceCents)
    }

    @Test
    fun receivablesAndPayablesAgingPreserveEachDocumentCurrencyAndUnknownHistory() = runBlocking {
        val today = LocalDate.now()
        val timestamp = now()

        dao.insertCustomer(CustomerEntity(
            id = "aging-currency-customer-usd", name = "Cliente USD",
            document = null, phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSale(sale("aging-currency-sale-usd", 12_500L).copy(
            customerId = "aging-currency-customer-usd",
            createdAt = timestamp,
            dueAt = today.plusDays(10).toString(),
            currencyCode = "USD"
        ))
        dao.insertSale(sale("aging-currency-sale-dop", 3_000L).copy(
            createdAt = timestamp,
            dueAt = today.plusDays(10).toString(),
            currencyCode = "DOP"
        ))
        dao.insertCustomer(CustomerEntity(
            id = "aging-currency-customer-unknown", name = "Cliente histórico sin moneda",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 5_000L,
            openingBalanceAt = today.minusDays(2).toString(),
            currencyCode = null
        ))

        dao.insertSupplier(SupplierEntity(
            id = "aging-currency-supplier-eur", name = "Proveedor EUR",
            document = null, phone = "", address = "", createdAt = timestamp, currencyCode = "EUR"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "aging-currency-purchase-eur", supplierId = "aging-currency-supplier-eur",
            subtotalCents = 20_000L, discountCents = 0L, totalCents = 20_000L,
            paidCents = 0L, balanceCents = 20_000L, status = "open",
            createdAt = timestamp, dueAt = today.plusDays(10).toString(),
            currencyCode = "EUR"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "aging-currency-purchase-dop", supplierId = null,
            subtotalCents = 4_000L, discountCents = 0L, totalCents = 4_000L,
            paidCents = 0L, balanceCents = 4_000L, status = "open",
            createdAt = timestamp, dueAt = today.plusDays(10).toString(),
            currencyCode = "DOP"
        ))
        dao.insertSupplier(SupplierEntity(
            id = "aging-currency-supplier-unknown", name = "Proveedor histórico sin moneda",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 7_000L,
            openingBalanceAt = today.minusDays(3).toString(),
            currencyCode = null
        ))

        val receivables = dao.receivablesAging(today.toString())
        assertEquals("USD", receivables.single { it.saleId == "aging-currency-sale-usd" }.currencyCode)
        assertEquals(null, receivables.single { it.sourceType == "Saldo inicial" }.currencyCode)

        val payables = dao.payablesAging(today.toString())
        assertEquals("EUR", payables.single { it.purchaseId == "aging-currency-purchase-eur" }.currencyCode)
        assertEquals(null, payables.single { it.sourceType == "Saldo inicial" }.currencyCode)

        val usdTransactionRows = dao.periodTransactionsPage(today.toString(), today.plusDays(1).toString(), 100, 0, "USD")
        val eurTransactionRows = dao.periodTransactionsPage(today.toString(), today.plusDays(1).toString(), 100, 0, "EUR")
        assertEquals("USD", usdTransactionRows.single { it.referenceId == "aging-currency-sale-usd" }.currencyCode)
        assertEquals("EUR", eurTransactionRows.single { it.referenceId == "aging-currency-purchase-eur" }.currencyCode)

        val month = today.toString().take(7)
        val monthlySales = dao.monthlySalesTotals().filter { it.month == month }.associate { it.currencyCode to it.totalCents }
        assertEquals(12_500L, monthlySales["USD"])
        assertEquals(3_000L, monthlySales["DOP"])
        val monthlyPurchases = dao.monthlyPurchaseTotals().filter { it.month == month }.associate { it.currencyCode to it.totalCents }
        assertEquals(20_000L, monthlyPurchases["EUR"])
        assertEquals(4_000L, monthlyPurchases["DOP"])
    }

    @Test
    fun receivablesAgingTreatsDueTodayAsCurrentAndYesterdayAsOneDayOverdue() = runBlocking {
        val today = LocalDate.now()
        val timestamp = today.toString() + "T10:00:00"
        dao.insertCustomer(CustomerEntity(
            id = "aging-boundary-customer", name = "Cliente límite de vencimiento",
            document = null, phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSale(sale("aging-due-yesterday", 1_000L).copy(
            customerId = "aging-boundary-customer",
            createdAt = today.minusDays(5).toString() + "T09:00:00",
            dueAt = today.minusDays(1).toString()
        ))
        dao.insertSale(sale("aging-due-today", 2_000L).copy(
            customerId = "aging-boundary-customer",
            dueAt = today.toString()
        ))
        dao.insertSale(sale("aging-due-tomorrow", 3_000L).copy(
            customerId = "aging-boundary-customer",
            dueAt = today.plusDays(1).toString()
        ))
        dao.insertSale(sale("aging-no-due-date-boundary", 4_000L).copy(
            customerId = "aging-boundary-customer",
            dueAt = null
        ))

        val rows = dao.receivablesAging(today.toString()).associateBy { it.saleId }
        assertEquals(1, rows.getValue("aging-due-yesterday").overdueDays)
        assertEquals(0, rows.getValue("aging-due-today").overdueDays)
        assertEquals(0, rows.getValue("aging-due-tomorrow").overdueDays)
        assertEquals(0, rows.getValue("aging-no-due-date-boundary").overdueDays)
        assertEquals(today.toString(), rows.getValue("aging-due-today").dueDate)
        assertEquals(null, rows.getValue("aging-no-due-date-boundary").dueDate)
    }

    @Test
    fun payablesAgingIncludesSupplierInvoicesOpeningBalancesAndDatedReversals() = runBlocking {
        val today = LocalDate.now()
        val timestamp = today.toString() + "T10:00:00"
        dao.insertSupplier(SupplierEntity(
            id = "payables-aging-supplier", name = "Proveedor auxiliar", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 5_000L, openingBalanceAt = today.minusDays(3).toString()
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "payables-aging-overdue", supplierId = "payables-aging-supplier",
            subtotalCents = 10_000L, discountCents = 0L, totalCents = 10_000L,
            paidCents = 0L, balanceCents = 10_000L, status = "open",
            createdAt = today.minusDays(8).toString() + "T10:00:00",
            dueAt = today.minusDays(1).toString()
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "payables-aging-today", supplierId = "payables-aging-supplier",
            subtotalCents = 2_000L, discountCents = 0L, totalCents = 2_000L,
            paidCents = 0L, balanceCents = 2_000L, status = "open",
            createdAt = timestamp, dueAt = today.toString()
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "payables-aging-future", supplierId = "payables-aging-supplier",
            subtotalCents = 3_000L, discountCents = 0L, totalCents = 3_000L,
            paidCents = 0L, balanceCents = 3_000L, status = "open",
            createdAt = timestamp, dueAt = today.plusDays(1).toString()
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "payables-aging-undated", supplierId = "payables-aging-supplier",
            subtotalCents = 4_000L, discountCents = 0L, totalCents = 4_000L,
            paidCents = 0L, balanceCents = 4_000L, status = "open", createdAt = timestamp
        ))
        assertTrue(dao.registerSupplierPayment(
            "payables-aging-overdue", 2_000L, today.minusDays(1).toString() + "T12:00:00",
            "Abono original", externalReference = "payables-aging-payment-ref",
            paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        val originalPayment = dao.supplierPaymentsForPurchase("payables-aging-overdue").single()
        assertTrue(dao.reverseSupplierPayment(
            originalPayment.id, timestamp, "Reversión de prueba"
        ))
        assertTrue(dao.registerSupplierPayment(
            "payables-aging-overdue", 1_500L, timestamp,
            "Abono neto posterior", externalReference = "payables-aging-net-payment-ref",
            paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        dao.insertSupplierPayment(SupplierPaymentEntity(
            id = "payables-aging-future-payment", purchaseId = "payables-aging-overdue",
            amountCents = 1_000L, paidAt = today.plusDays(1).toString() + "T09:00:00",
            note = "Pago futuro fuera de corte", externalReference = "payables-aging-future-ref",
            paymentMethod = "Efectivo"
        ))
        dao.insertSupplierOpeningBalancePayment(SupplierOpeningBalancePaymentEntity(
            id = "payables-aging-opening-payment", supplierId = "payables-aging-supplier",
            amountCents = 2_000L, paidAt = timestamp, note = "Abono inicial",
            externalReference = "payables-aging-opening-ref", paymentMethod = "Transferencia"
        ))
        dao.insertSupplierOpeningBalancePayment(SupplierOpeningBalancePaymentEntity(
            id = "payables-aging-opening-reversal", supplierId = "payables-aging-supplier",
            amountCents = -2_000L, paidAt = timestamp, note = "Reversión",
            externalReference = "payables-aging-opening-reversal-ref",
            paymentMethod = "Transferencia", reversalOfPaymentId = "payables-aging-opening-payment"
        ))

        val rows = dao.payablesAging(today.toString()).associateBy { it.purchaseId }
        val overdue = rows.getValue("payables-aging-overdue")
        assertEquals("Proveedor auxiliar", overdue.supplierName)
        assertEquals(1, overdue.overdueDays)
        assertEquals(10_000L, overdue.totalCents)
        assertEquals(1_500L, overdue.paidCents)
        assertEquals(8_500L, overdue.balanceCents)
        assertEquals(0, rows.getValue("payables-aging-today").overdueDays)
        assertEquals(0, rows.getValue("payables-aging-future").overdueDays)
        assertEquals(null, rows.getValue("payables-aging-undated").dueDate)
        val opening = rows.getValue("OPENING-payables-aging-supplier")
        assertEquals("Saldo inicial", opening.sourceType)
        assertEquals(5_000L, opening.totalCents)
        assertEquals(0L, opening.paidCents)
        assertEquals(5_000L, opening.balanceCents)
        assertEquals(3, opening.overdueDays)
        assertFalse(rows.containsKey("cancelled-or-settled"))
    }

    @Test
    fun openingBalancesCanBeUpdatedAndClearedWithoutRemovingAccountHistory() = runBlocking {
        val timestamp = now()
        dao.insertCustomer(CustomerEntity(
            id = "opening-customer", name = "Cliente inicial", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSupplier(SupplierEntity(
            id = "opening-supplier", name = "Proveedor inicial", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.updateCustomerWithOpeningBalance(
            "opening-customer", "Cliente actualizado", null, "", "", 12_500L, "2026-01-15"
        )
        dao.updateSupplierWithOpeningBalance(
            "opening-supplier", "Proveedor actualizado", null, "", "", 8_750L, "2026-01-16"
        )
        val customerOpening = dao.customerAccountStatement("opening-customer").single()
        val supplierOpening = dao.supplierAccountStatement("opening-supplier").single()
        assertEquals("Saldo inicial", customerOpening.operationType)
        assertEquals(12_500L, customerOpening.debitCents)
        assertEquals("Saldo inicial", supplierOpening.operationType)
        assertEquals(8_750L, supplierOpening.debitCents)
        dao.updateCustomerWithOpeningBalance(
            "opening-customer", "Cliente actualizado", null, "", "", 0L, null
        )
        dao.updateSupplierWithOpeningBalance(
            "opening-supplier", "Proveedor actualizado", null, "", "", 0L, null
        )
        assertTrue(dao.customerAccountStatement("opening-customer").isEmpty())
        assertTrue(dao.supplierAccountStatement("opening-supplier").isEmpty())

        val customerAdjustments = dao.openingBalanceAdjustmentHistory("CUSTOMER", "opening-customer")
        val supplierAdjustments = dao.openingBalanceAdjustmentHistory("SUPPLIER", "opening-supplier")
        assertEquals(2, customerAdjustments.size)
        assertEquals(2, supplierAdjustments.size)
        assertEquals(12_500L, customerAdjustments.last().newAmountCents)
        assertEquals(0L, customerAdjustments.first().newAmountCents)
        assertEquals(8_750L, supplierAdjustments.last().newAmountCents)
        assertEquals(0L, supplierAdjustments.first().newAmountCents)
    }

    @Test
    fun openingBalancesAreIncludedInDashboardAndPeriodReceivablePayableTotals() = runBlocking {
        val openingDate = LocalDate.now().minusDays(5)
        val timestamp = openingDate.toString() + "T10:00:00"
        dao.insertCustomer(CustomerEntity(
            id = "totals-opening-customer", name = "Cliente con saldo inicial", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 12_500L, openingBalanceAt = openingDate.toString(), currencyCode = "DOP"
        ))
        dao.insertSupplier(SupplierEntity(
            id = "totals-opening-supplier", name = "Proveedor con saldo inicial", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 8_750L, openingBalanceAt = openingDate.toString(), currencyCode = "DOP"
        ))
        dao.insertSale(sale("totals-opening-sale", 10_000L).copy(
            customerId = "totals-opening-customer", createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "totals-opening-purchase", supplierId = "totals-opening-supplier",
            subtotalCents = 8_000L, discountCents = 0L, totalCents = 8_000L,
            paidCents = 0L, balanceCents = 8_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        assertTrue(dao.registerPayment(
            "totals-opening-sale", 3_000L, now(), "Abono de prueba", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment(
            "totals-opening-purchase", 2_000L, now(), "Pago de prueba", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)

        val end = LocalDate.now().plusDays(1).toString()
        val report = dao.periodReport(openingDate.toString(), end)
        assertEquals(19_500L, report.receivablesCents)
        assertEquals(14_750L, report.payablesCents)

        val dashboard = dao.dashboardSummary(LocalDate.now().toString())
        assertEquals(19_500L, dashboard.receivablesCents)
        assertEquals(14_750L, dashboard.payablesCents)

        val beforeOpening = dao.periodReport(
            openingDate.minusDays(5).toString(), openingDate.toString()
        )
        assertEquals(0L, beforeOpening.receivablesCents)
        assertEquals(0L, beforeOpening.payablesCents)
    }

    @Test
    fun creatingCustomerAndSupplierOpeningBalancesRejectsClosedPeriodsAtomically() = runBlocking {
        val timestamp = now()
        val currentDate = LocalDate.now().toString()
        val currentCustomer = CustomerEntity(
            id = "created-open-customer", name = "Cliente actual", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 2_500L, openingBalanceAt = currentDate, currencyCode = "DOP"
        )
        val currentSupplier = SupplierEntity(
            id = "created-open-supplier", name = "Proveedor actual", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 3_500L, openingBalanceAt = currentDate, currencyCode = "DOP"
        )
        dao.createCustomerWithOpeningBalance(currentCustomer)
        dao.createSupplierWithOpeningBalance(currentSupplier)
        assertEquals(2_500L, dao.findCustomer(currentCustomer.id)!!.openingBalanceCents)
        assertEquals(3_500L, dao.findSupplier(currentSupplier.id)!!.openingBalanceCents)

        val closedMonthDate = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val closedMonth = closedMonthDate.toString().take(7)
        val closedOpeningDate = closedMonthDate.plusDays(5).toString()
        dao.closePeriod(closedMonth, timestamp)

        val historicalCustomer = currentCustomer.copy(
            id = "created-closed-customer", name = "Cliente histórico",
            openingBalanceCents = 4_500L, openingBalanceAt = closedOpeningDate
        )
        val historicalSupplier = currentSupplier.copy(
            id = "created-closed-supplier", name = "Proveedor histórico",
            openingBalanceCents = 5_500L, openingBalanceAt = closedOpeningDate
        )
        assertTrue(
            "No se debe crear un saldo inicial de cliente dentro de un período cerrado.",
            runCatching { dao.createCustomerWithOpeningBalance(historicalCustomer) }.isFailure
        )
        assertTrue(
            "No se debe crear un saldo inicial de proveedor dentro de un período cerrado.",
            runCatching { dao.createSupplierWithOpeningBalance(historicalSupplier) }.isFailure
        )
        assertEquals(null, dao.findCustomer(historicalCustomer.id))
        assertEquals(null, dao.findSupplier(historicalSupplier.id))
    }

    @Test
    fun openingBalancesCannotBeAddedOrChangedInsideClosedPeriods() = runBlocking {
        val closedMonthDate = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val closedMonth = closedMonthDate.toString().take(7)
        val closedOpeningDate = closedMonthDate.plusDays(5).toString()
        val timestamp = now()

        dao.insertCustomer(CustomerEntity(
            id = "closed-opening-customer", name = "Cliente", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSupplier(SupplierEntity(
            id = "closed-opening-supplier", name = "Proveedor", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.closePeriod(closedMonth, timestamp)

        val customerAttempt = runCatching {
            dao.updateCustomerWithOpeningBalance(
                "closed-opening-customer", "Cliente", null, "", "", 5_000L, closedOpeningDate
            )
        }
        val supplierAttempt = runCatching {
            dao.updateSupplierWithOpeningBalance(
                "closed-opening-supplier", "Proveedor", null, "", "", 7_000L, closedOpeningDate
            )
        }
        assertTrue("No se debe insertar un saldo inicial dentro de un mes cerrado.", customerAttempt.isFailure)
        assertTrue("No se debe insertar un saldo inicial de proveedor dentro de un mes cerrado.", supplierAttempt.isFailure)
        assertEquals(0L, dao.findCustomer("closed-opening-customer")!!.openingBalanceCents)
        assertEquals(0L, dao.findSupplier("closed-opening-supplier")!!.openingBalanceCents)
    }

    @Test
    fun openingBalancesCannotBeClearedAfterTheirPeriodIsClosed() = runBlocking {
        val closedMonthDate = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val closedMonth = closedMonthDate.toString().take(7)
        val closedOpeningDate = closedMonthDate.plusDays(5).toString()
        val timestamp = now()

        dao.insertCustomer(CustomerEntity(
            id = "existing-opening-customer", name = "Cliente", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 5_000L, openingBalanceAt = closedOpeningDate, currencyCode = "DOP"
        ))
        dao.insertSupplier(SupplierEntity(
            id = "existing-opening-supplier", name = "Proveedor", document = null,
            phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 7_000L, openingBalanceAt = closedOpeningDate, currencyCode = "DOP"
        ))
        dao.closePeriod(closedMonth, timestamp)

        val customerAttempt = runCatching {
            dao.updateCustomerWithOpeningBalance(
                "existing-opening-customer", "Cliente", null, "", "", 0L, null
            )
        }
        val supplierAttempt = runCatching {
            dao.updateSupplierWithOpeningBalance(
                "existing-opening-supplier", "Proveedor", null, "", "", 0L, null
            )
        }
        assertTrue("No se debe borrar un saldo inicial histórico ya cerrado.", customerAttempt.isFailure)
        assertTrue("No se debe borrar un saldo inicial de proveedor ya cerrado.", supplierAttempt.isFailure)
        assertEquals(5_000L, dao.findCustomer("existing-opening-customer")!!.openingBalanceCents)
        assertEquals(7_000L, dao.findSupplier("existing-opening-supplier")!!.openingBalanceCents)
    }

    @Test
    fun unclassifiedOpeningBalancePaymentsStayOutOfCashAndBankTotals() = runBlocking {
        val timestamp = now()
        val debtDate = LocalDate.now().minusDays(1).toString()
        dao.insertCustomer(CustomerEntity(
            id = "unclassified-opening-customer", name = "Cliente sin clasificar",
            document = null, phone = "", address = "", createdAt = timestamp, currencyCode = "DOP",
            openingBalanceCents = 2_000L, openingBalanceAt = debtDate
        ))
        dao.insertSupplier(SupplierEntity(
            id = "unclassified-opening-supplier", name = "Proveedor sin clasificar",
            document = null, phone = "", address = "", createdAt = timestamp, currencyCode = "DOP",
            openingBalanceCents = 2_000L, openingBalanceAt = debtDate
        ))
        dao.insertCustomerOpeningBalancePayment(CustomerOpeningBalancePaymentEntity(
            id = "unclassified-opening-customer-payment",
            customerId = "unclassified-opening-customer",
            amountCents = 500L, paidAt = timestamp, note = "Registro histórico sin método"
        ))
        dao.insertSupplierOpeningBalancePayment(SupplierOpeningBalancePaymentEntity(
            id = "unclassified-opening-supplier-payment",
            supplierId = "unclassified-opening-supplier",
            amountCents = 500L, paidAt = timestamp, note = "Registro histórico sin método"
        ))

        val start = LocalDate.now().toString()
        val end = LocalDate.now().plusDays(1).toString()
        val report = dao.periodReport(start, end)

        assertEquals(500L, report.collectionsCents)
        assertEquals(500L, report.unclassifiedCollectionsCents)
        assertEquals(0L, report.cashCollectionsCents)
        assertEquals(0L, report.nonCashCollectionsCents)
        assertEquals(500L, report.supplierPaymentsCents)
        assertEquals(500L, report.unclassifiedSupplierPaymentsCents)
        assertEquals(0L, report.cashSupplierPaymentsCents)
        assertEquals(0L, report.nonCashSupplierPaymentsCents)
        assertEquals(0L, report.cashAvailableCents)
        assertEquals(0L, dao.bankBalanceAt(end).availableCents)
        assertTrue(dao.bankMovementsBetween(start + "T00:00:00", end + "T00:00:00", 20).isEmpty())
        val rows = dao.periodTransactionsPage(start, end, 20, 0)
        assertTrue(rows.any { it.referenceId == "unclassified-opening-customer-payment" && it.cashImpactCents == 0L })
        assertTrue(rows.any { it.referenceId == "unclassified-opening-supplier-payment" && it.cashImpactCents == 0L })
    }

    @Test
    fun periodReportSeparatesCashNonCashAndUnclassifiedPaymentsAndExpenses() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-period-report-methods", timestamp)
        dao.insertSale(sale("sale-methods", 10_000L).copy(createdAt = timestamp, currencyCode = "DOP"))
        dao.insertPurchase(PurchaseEntity(
            id = "purchase-methods", supplierId = null, subtotalCents = 10_000L,
            discountCents = 0L, totalCents = 10_000L, paidCents = 0L,
            balanceCents = 10_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        assertTrue(dao.registerPayment("sale-methods", 2_000L, timestamp, "cash", paymentMethod = "Efectivo") is PaymentValidation.Accepted)
        assertTrue(dao.registerPayment("sale-methods", 3_000L, timestamp, "transfer", paymentMethod = "Transferencia", bankAccountId = bankAccountId) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment("purchase-methods", 1_000L, timestamp, "cash", paymentMethod = "Efectivo") is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment("purchase-methods", 2_000L, timestamp, "transfer", paymentMethod = "Transferencia", bankAccountId = bankAccountId) is PaymentValidation.Accepted)
        dao.recordExpense(ExpenseEntity("expense-cash-method", "Operativo", "Taxi", 500L, timestamp, "Efectivo", "", timestamp, currencyCode = "DOP"))
        dao.recordExpense(ExpenseEntity("expense-transfer-method", "Operativo", "Servicio", 700L, timestamp, "Transferencia", "", timestamp, currencyCode = "DOP"), bankAccountId)

        val start = timestamp.substring(0, 10)
        val end = LocalDate.parse(start).plusDays(1).toString()
        val report = dao.periodReport(start, end)
        assertEquals(5_000L, report.collectionsCents)
        assertEquals(2_000L, report.cashCollectionsCents)
        assertEquals(3_000L, report.nonCashCollectionsCents)
        assertEquals(0L, report.unclassifiedCollectionsCents)
        assertEquals(3_000L, report.supplierPaymentsCents)
        assertEquals(1_000L, report.cashSupplierPaymentsCents)
        assertEquals(2_000L, report.nonCashSupplierPaymentsCents)
        assertEquals(0L, report.unclassifiedSupplierPaymentsCents)
        assertEquals(1_200L, report.expensesCents)
        assertEquals(500L, report.cashExpensesCents)
        assertEquals(700L, report.nonCashExpensesCents)
        assertEquals(0L, report.unclassifiedExpensesCents)

        val transactions = dao.periodTransactionsPage(start, end, 50, 0)
        assertEquals(2_000L, transactions.single { it.operationType == "Cobro" && it.details.contains("cash") }.cashImpactCents)
        assertEquals(0L, transactions.single { it.operationType == "Cobro" && it.details.contains("transfer") }.cashImpactCents)
        assertEquals(-500L, transactions.single { it.operationType == "Gasto" && it.referenceId == "expense-cash-method" }.cashImpactCents)
        assertEquals(0L, transactions.single { it.operationType == "Gasto" && it.referenceId == "expense-transfer-method" }.cashImpactCents)
    }

    @Test
    fun cashAvailableRecognizesLegacyCashPaymentMethodAliases() = runBlocking {
        val timestamp = now()
        dao.insertSale(sale("cash-alias-sale", 5_000L).copy(createdAt = timestamp, currencyCode = "DOP"))
        dao.insertPurchase(PurchaseEntity(
            id = "cash-alias-purchase", supplierId = null, subtotalCents = 3_000L,
            discountCents = 0L, totalCents = 3_000L, paidCents = 0L,
            balanceCents = 3_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        assertTrue(dao.registerPayment(
            "cash-alias-sale", 2_000L, timestamp, "cash-alias-customer-payment",
            paymentMethod = "cash"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment(
            "cash-alias-purchase", 500L, timestamp, "cash-alias-supplier-payment",
            paymentMethod = "cash"
        ) is PaymentValidation.Accepted)

        val start = timestamp.substring(0, 10)
        val end = LocalDate.parse(start).plusDays(1).toString()
        val report = dao.periodReport(start, end)

        assertEquals(2_000L, report.cashCollectionsCents)
        assertEquals(0L, report.nonCashCollectionsCents)
        assertEquals(500L, report.cashSupplierPaymentsCents)
        assertEquals(0L, report.nonCashSupplierPaymentsCents)
        assertEquals(1_500L, report.cashAvailableCents)

        val transactions = dao.periodTransactionsPage(start, end, 20, 0)
        assertEquals(2_000L, transactions.single { it.operationType == "Cobro" }.cashImpactCents)
        assertEquals(-500L, transactions.single { it.operationType == "Pago a proveedor" }.cashImpactCents)
    }

    @Test
    fun monthlyClosingSeparatesKnownCurrenciesAndExcludesUnknownHistory() = runBlocking {
        val month = LocalDate.now().minusMonths(1).withDayOfMonth(1).toString().take(7)
        val start = "$month-01"
        val end = LocalDate.parse(start).plusMonths(1).toString()
        val closedAt = LocalDate.now().toString() + "T12:00:00"

        dao.insertSale(sale("closing-currency-dop", 10_000L).copy(
            createdAt = "$month-05T10:00:00", currencyCode = "DOP"
        ))
        dao.insertSale(sale("closing-currency-usd", 5_000L).copy(
            createdAt = "$month-06T10:00:00", currencyCode = "USD"
        ))
        assertEquals(1, dao.periodCurrencyStatus(start, end, "DOP").knownCurrencyCount)
        assertEquals(1, dao.periodCurrencyStatus(start, end, "USD").knownCurrencyCount)

        val dopClosing = dao.closePeriod(month, "DOP", closedAt)
        val usdClosing = dao.closePeriod(month, "USD", closedAt)
        assertEquals(10_000L, dopClosing.salesTotalCents)
        assertEquals(5_000L, usdClosing.salesTotalCents)
        assertEquals("DOP", dao.periodClosingForMonth(month, "DOP")?.currencyCode)
        assertEquals("USD", dao.periodClosingForMonth(month, "USD")?.currencyCode)

        val unknownMonth = LocalDate.now().minusMonths(2).withDayOfMonth(1).toString().take(7)
        val unknownStart = "$unknownMonth-01"
        val unknownEnd = LocalDate.parse(unknownStart).plusMonths(1).toString()
        dao.insertSale(sale("closing-currency-unknown", 7_500L).copy(
            createdAt = "$unknownMonth-05T10:00:00", currencyCode = null
        ))
        val unknown = dao.periodCurrencyStatus(unknownStart, unknownEnd, "DOP")
        assertEquals(0, unknown.knownCurrencyCount)
        assertEquals(1, unknown.unknownEntries)
        val unknownSafeClosing = dao.closePeriod(unknownMonth, "DOP", closedAt)
        assertEquals(0L, unknownSafeClosing.salesTotalCents)
        assertEquals(null, dao.findSale("closing-currency-unknown")?.currencyCode)

        val invalidMonth = LocalDate.now().minusMonths(3).withDayOfMonth(1).toString().take(7)
        dao.insertSale(sale("closing-currency-invalid", 2_500L).copy(
            createdAt = "$invalidMonth-05T10:00:00", currencyCode = "ZZZ"
        ))
        assertTrue(
            "El cierre debe rechazar códigos de moneda que no pertenecen a ISO 4217.",
            runCatching { dao.closePeriod(invalidMonth, "ZZZ", closedAt) }.isFailure
        )
        assertEquals(null, dao.periodClosingForMonth(invalidMonth, "ZZZ"))
    }

    @Test
    fun periodClosingNetCashFlowExcludesTransfers() = runBlocking {
        val month = LocalDate.now().minusMonths(1).toString().substring(0, 7)
        val timestamp = "${month}-15T12:00:00"
        val bankAccountId = createTestBankAccount("bank-period-closing", timestamp)
        val closedAt = LocalDate.now().atTime(12, 0).toString()

        dao.insertSale(sale("closing-cash-sale", 10_000L).copy(createdAt = timestamp, currencyCode = "DOP"))
        dao.insertPurchase(PurchaseEntity(
            id = "closing-cash-purchase", supplierId = null, subtotalCents = 10_000L,
            discountCents = 0L, totalCents = 10_000L, paidCents = 0L,
            balanceCents = 10_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        ))
        assertTrue(dao.registerPayment("closing-cash-sale", 2_000L, timestamp, "cash", paymentMethod = "Efectivo") is PaymentValidation.Accepted)
        assertTrue(dao.registerPayment("closing-cash-sale", 3_000L, timestamp, "transfer", paymentMethod = "Transferencia", bankAccountId = bankAccountId) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment("closing-cash-purchase", 1_000L, timestamp, "cash", paymentMethod = "Efectivo") is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment("closing-cash-purchase", 2_000L, timestamp, "transfer", paymentMethod = "Transferencia", bankAccountId = bankAccountId) is PaymentValidation.Accepted)
        dao.recordExpense(ExpenseEntity("closing-cash-expense", "Operativo", "Gasto efectivo", 500L, timestamp, "Efectivo", "", timestamp, currencyCode = "DOP"))
        dao.recordExpense(ExpenseEntity("closing-noncash-expense", "Operativo", "Gasto transferencia", 700L, timestamp, "Transferencia", "", timestamp, currencyCode = "DOP"), bankAccountId)

        val closing = dao.closePeriod(month, closedAt)

        // 2,000 cash collected - 1,000 cash supplier payment - 500 cash expense.
        // Transfers 3,000 + 2,000 + 700 must not affect the cash closing.
        assertEquals(500L, closing.netCashFlowCents)
        assertEquals("DOP", closing.currencyCode)
    }

    @Test
    fun saleDeliveryChargeIsPersistedAndIncludedInReceivableTotal() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(updatedAt = timestamp))
        dao.insertCustomer(CustomerEntity(
            id = "delivery-customer", name = "Cliente delivery", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        val sale = sale("delivery-sale", 10_000L).copy(
            customerId = "delivery-customer",
            createdAt = timestamp,
            dueAt = "2027-12-31",
            discountCents = 1_000L,
            deliveryCents = 500L,
            totalCents = 9_500L,
            balanceCents = 9_500L
        )

        dao.createSaleWithLines(sale, listOf(saleLine("delivery-sale")))

        val saved = dao.findSale("delivery-sale")!!
        assertEquals(500L, saved.deliveryCents)
        assertEquals(9_500L, saved.totalCents)
        assertEquals(9_500L, saved.balanceCents)
        assertEquals(0L, saved.paidCents)

        val date = timestamp.substring(0, 10)
        val start = "$date" + "T00:00:00"
        val end = LocalDate.parse(date).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(start, end)
        assertEquals("Reportes debe incluir delivery en ventas netas.", 9_500L, report.salesCents)
        assertEquals("CxC debe incluir delivery pendiente.", 9_500L, report.receivablesCents)
        assertEquals("La antigüedad debe conservar el total facturado.", 9_500L,
            dao.receivablesAging(date).single { it.saleId == "delivery-sale" }.totalCents)
        assertEquals("La antigüedad debe conservar el saldo pendiente.", 9_500L,
            dao.receivablesAging(date).single { it.saleId == "delivery-sale" }.balanceCents)
        assertEquals(9_500L, dao.customerAccountStatement("delivery-customer").sumOf { it.debitCents - it.creditCents })
        assertEquals(9_500L, dao.monthlySalesTotals().single { it.month == date.substring(0, 7) }.totalCents)
        assertEquals(9_500L, dao.dashboardSummary(date).salesTodayCents)

        val transaction = dao.periodTransactionsPage(start, end, 50, 0).single { it.referenceId == "delivery-sale" }
        assertEquals(9_500L, transaction.amountCents)
        assertEquals(9_500L, transaction.balanceImpactCents)
        assertTrue("El detalle debe identificar el cargo separado.", transaction.details.contains("Delivery ¤ 5.00"))

        // Delivery is a service charge and must not inflate product gross profit.
        assertEquals(4_000L, dao.periodProfit(start, end).grossProfitCents)
    }

    @Test
    fun dashboardSummaryKeepsReceivablesAndPayablesInsideSelectedCurrency() = runBlocking {
        val timestamp = now()
        val date = timestamp.substring(0, 10)

        dao.insertCustomer(CustomerEntity(
            id = "dashboard-currency-customer-dop", name = "Cliente DOP",
            createdAt = timestamp, openingBalanceCents = 3_000L, currencyCode = "DOP"
        ))
        dao.insertCustomer(CustomerEntity(
            id = "dashboard-currency-customer-usd", name = "Cliente USD",
            createdAt = timestamp, openingBalanceCents = 5_000L, currencyCode = "USD"
        ))
        dao.insertCustomer(CustomerEntity(
            id = "dashboard-currency-customer-unknown", name = "Cliente sin moneda",
            createdAt = timestamp, openingBalanceCents = 7_000L, currencyCode = null
        ))
        dao.insertSupplier(SupplierEntity(
            id = "dashboard-currency-supplier-dop", name = "Proveedor DOP",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 2_000L, currencyCode = "DOP"
        ))
        dao.insertSupplier(SupplierEntity(
            id = "dashboard-currency-supplier-usd", name = "Proveedor USD",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 6_000L, currencyCode = "USD"
        ))
        dao.insertSupplier(SupplierEntity(
            id = "dashboard-currency-supplier-unknown", name = "Proveedor sin moneda",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 9_000L, currencyCode = null
        ))

        dao.insertSale(sale("dashboard-currency-sale-dop", 10_000L).copy(
            createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.insertSale(sale("dashboard-currency-sale-usd", 20_000L).copy(
            createdAt = timestamp, currencyCode = "USD"
        ))
        dao.insertSale(sale("dashboard-currency-sale-unknown", 30_000L).copy(
            createdAt = timestamp, currencyCode = null
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "dashboard-currency-purchase-dop", supplierId = null,
            subtotalCents = 4_000L, discountCents = 0L, totalCents = 4_000L,
            paidCents = 0L, balanceCents = 4_000L, status = "open",
            createdAt = timestamp, currencyCode = "DOP"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "dashboard-currency-purchase-usd", supplierId = null,
            subtotalCents = 8_000L, discountCents = 0L, totalCents = 8_000L,
            paidCents = 0L, balanceCents = 8_000L, status = "open",
            createdAt = timestamp, currencyCode = "USD"
        ))
        dao.insertPurchase(PurchaseEntity(
            id = "dashboard-currency-purchase-unknown", supplierId = null,
            subtotalCents = 12_000L, discountCents = 0L, totalCents = 12_000L,
            paidCents = 0L, balanceCents = 12_000L, status = "open",
            createdAt = timestamp, currencyCode = null
        ))

        val dop = dao.dashboardSummary(date, "DOP")
        assertEquals(10_000L, dop.salesTodayCents)
        assertEquals(13_000L, dop.receivablesCents)
        assertEquals(6_000L, dop.payablesCents)

        val usd = dao.dashboardSummary(date, "USD")
        assertEquals(20_000L, usd.salesTodayCents)
        assertEquals(25_000L, usd.receivablesCents)
        assertEquals(14_000L, usd.payablesCents)
    }

    @Test
    fun dashboardNetSalesTodayAttributesSaleCancellationsToCancellationDate() = runBlocking {
        val today = LocalDate.now()
        val todayTimestamp = today.atTime(12, 0).toString()
        val yesterdayTimestamp = today.minusDays(1).atTime(12, 0).toString()
        dao.createProductWithOpeningStock(product(stock = 3_000L).copy(updatedAt = todayTimestamp))

        // A sale created and cancelled today must net to zero for today.
        dao.createSaleWithLines(
            sale("dashboard-same-day-cancel", 10_000L).copy(createdAt = todayTimestamp),
            listOf(saleLine("dashboard-same-day-cancel"))
        )
        dao.cancelUnpaidSale("dashboard-same-day-cancel", todayTimestamp)

        // A prior-day sale cancelled today must not alter today's sales KPI.
        dao.createSaleWithLines(
            sale("dashboard-prior-day-cancel", 10_000L).copy(createdAt = yesterdayTimestamp),
            listOf(saleLine("dashboard-prior-day-cancel"))
        )
        dao.cancelUnpaidSale("dashboard-prior-day-cancel", todayTimestamp)

        val summary = dao.dashboardSummary(today.toString())

        assertEquals(0L, summary.salesTodayCents)
        assertEquals(3_000L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun dashboardSummaryMatchesPersistedSaleReturnReceivableAndActiveCounts() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(updatedAt = timestamp))
        dao.insertCustomer(
            CustomerEntity("dashboard-customer", "Cliente de prueba", null, "", "", timestamp, true)
        )
        dao.createSaleWithLines(
            sale("dashboard-sale", 10_000L).copy(
                customerId = "dashboard-customer",
                createdAt = timestamp
            ),
            listOf(saleLine("dashboard-sale"))
        )
        dao.createSaleReturn(
            SaleReturnEntity(
                "dashboard-return", "dashboard-sale", 5_000L,
                "credit", "Devolución parcial", timestamp
            ),
            listOf(SaleReturnLineEntity(
                "dashboard-return-line", "dashboard-return", "line-dashboard-sale",
                "product-1", 500L, 5_000L, 2_500L, "restock"
            ))
        )

        val summary = dao.dashboardSummary(timestamp.substring(0, 10))

        assertEquals(5_000L, summary.salesTodayCents)
        assertEquals(5_000L, summary.receivablesCents)
        dao.insertPurchase(
            PurchaseEntity(
                "dashboard-purchase", null, 8_000L, 0L, 8_000L,
                0L, 8_000L, "open", timestamp
            )
        )
        assertTrue(
            dao.registerSupplierPayment(
                "dashboard-purchase", 3_000L, timestamp, "Abono a proveedor"
            ) is PaymentValidation.Accepted
        )
        val refreshedSummary = dao.dashboardSummary(timestamp.substring(0, 10))
        assertEquals(5_000L, refreshedSummary.payablesCents)
        assertEquals(5_000L, refreshedSummary.receivablesCents)
        assertEquals(1, summary.customerCount)
        assertEquals(1, summary.activeProductCount)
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
    fun stockMovementHistoryUsesInsertionOrderWhenTimestampsAreIdentical() = runBlocking {
        val sameTimestamp = "2026-12-01T10:00:00"
        dao.createProductWithOpeningStock(
            product(stock = 2_000L).copy(updatedAt = sameTimestamp)
        )
        dao.createPurchaseWithLines(
            PurchaseEntity(
                "same-time-purchase", null, 4_000L, 0L, 4_000L,
                0L, 4_000L, "open", sameTimestamp
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "same-time-purchase-line", "same-time-purchase", "product-1",
                "Producto de prueba", 1_000L, 4_000L, 4_000L
            ))
        )
        dao.createSaleWithLines(
            sale("same-time-sale", 10_000L).copy(createdAt = sameTimestamp),
            listOf(saleLine("same-time-sale"))
        )

        val newestFirst = dao.stockMovementsForProduct("product-1")
        assertEquals(
            listOf("SALE", "PURCHASE", "OPENING_BALANCE"),
            newestFirst.map { it.movementType }
        )

        var expectedBalance = 0L
        newestFirst.asReversed().forEach { movement ->
            assertEquals(expectedBalance, movement.balanceBeforeMilliUnits)
            val delta = if (movement.direction == "IN") movement.quantityMilliUnits
                else if (movement.direction == "OUT") -movement.quantityMilliUnits else 0L
            assertEquals(expectedBalance + delta, movement.balanceAfterMilliUnits)
            expectedBalance = movement.balanceAfterMilliUnits
        }
        assertEquals(2_000L, expectedBalance)
        assertEquals(expectedBalance, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun stockLedgerBalancesReconcileWithPersistedProductStockAcrossMovementTypes() = runBlocking {
        val openingAt = "2026-12-01T08:00:00"
        val adjustmentAt = "2026-12-01T09:00:00"
        val saleAt = "2026-12-01T10:00:00"
        dao.createProductWithOpeningStock(product(stock = 2_000L).copy(updatedAt = openingAt))
        dao.createPurchaseWithLines(
            PurchaseEntity(
                "ledger-reconcile-purchase", null, 4_000L, 0L, 4_000L,
                0L, 4_000L, "open", adjustmentAt
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "ledger-reconcile-purchase-line", "ledger-reconcile-purchase", "product-1",
                "Producto de prueba", 1_000L, 4_000L, 4_000L
            ))
        )
        dao.createSaleWithLines(
            sale("ledger-reconcile-sale", 10_000L).copy(createdAt = saleAt),
            listOf(saleLine("ledger-reconcile-sale"))
        )
        val historicalSaleUnitCost = dao.saleLinesForSale("ledger-reconcile-sale").single().unitCostCents
        val returnedHistoricalCost = (500L * historicalSaleUnitCost + 500L) / 1_000L
        dao.createSaleReturn(
            SaleReturnEntity(
                "ledger-reconcile-sale-return", "ledger-reconcile-sale", 5_000L,
                "credit", "Devolución parcial para conciliación", "2026-12-01T11:00:00"
            ),
            listOf(SaleReturnLineEntity(
                "ledger-reconcile-sale-return-line", "ledger-reconcile-sale-return",
                "line-ledger-reconcile-sale", "product-1", 500L, 5_000L, returnedHistoricalCost, "restock"
            ))
        )
        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                "ledger-reconcile-purchase-return", "ledger-reconcile-purchase",
                2_000L, "credit", "Devolución parcial para conciliación", "2026-12-01T12:00:00"
            ),
            listOf(PurchaseReturnLineEntity(
                "ledger-reconcile-purchase-return-line", "ledger-reconcile-purchase-return",
                "ledger-reconcile-purchase-line", "product-1", 500L, 2_000L
            ))
        )

        val persistedStock = dao.findProduct("product-1")!!.stockMilliUnits
        val movements = dao.stockMovementsForProduct("product-1").sortedBy { it.createdAt }
        assertEquals(5, movements.size)

        var expectedBalance = 0L
        var netMovement = 0L
        movements.forEach { movement ->
            assertEquals("El saldo inicial de cada movimiento debe coincidir con el saldo anterior.",
                expectedBalance, movement.balanceBeforeMilliUnits)
            val delta = when (movement.direction) {
                "IN" -> movement.quantityMilliUnits
                "OUT" -> -movement.quantityMilliUnits
                "NONE" -> 0L
                else -> throw AssertionError("Dirección de inventario desconocida: ${movement.direction}")
            }
            assertEquals("El saldo posterior debe reflejar la dirección y cantidad del movimiento.",
                movement.balanceBeforeMilliUnits + delta, movement.balanceAfterMilliUnits)
            expectedBalance = movement.balanceAfterMilliUnits
            netMovement += delta
        }

        assertEquals("La suma neta del libro de movimientos debe coincidir con el stock persistido.",
            persistedStock, netMovement)
        assertEquals("El último saldo del libro debe coincidir con la existencia del producto.",
            persistedStock, expectedBalance)
        assertEquals(2_000L, persistedStock)

        // The user-facing inventory report must expose every ledger entry exactly once
        // and preserve the same running balances as the authoritative stock ledger.
        val reportRows = dao.inventoryMovementsReport(
            "2026-12-01T08:00:00", "2026-12-01T13:00:00", "product-1"
        )
        assertEquals(5, reportRows.size)
        assertEquals(5, reportRows.map { it.movementId }.distinct().size)
        assertEquals(movements.map { it.id }.toSet(), reportRows.map { it.movementId }.toSet())
        assertEquals(persistedStock, reportRows.last().balanceAfterMilliUnits)
        reportRows.forEachIndexed { index, row ->
            if (index > 0) {
                assertEquals(reportRows[index - 1].balanceAfterMilliUnits, row.balanceBeforeMilliUnits)
            }
        }
        assertTrue(dao.inventoryMovementsReport(
            "2026-12-01T13:00:00", "2026-12-01T14:00:00", "product-1"
        ).isEmpty())
    }

    @Test
    fun stockMovementHistoryCanBeReadAcrossPagesWithoutOmittingRows() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.adjustStock("product-1", 100L, "Ajuste de prueba 1", now(), "test-adjustment-1256")
        dao.adjustStock("product-1", 200L, "Ajuste de prueba 2", now(), "test-adjustment-1257")

        val firstPage = dao.stockMovementsPage(limit = 2, offset = 0)
        val secondPage = dao.stockMovementsPage(limit = 2, offset = 2)

        assertEquals(3, dao.stockMovementCount())
        assertEquals(2, firstPage.size)
        assertEquals(1, secondPage.size)
        assertEquals(3, (firstPage + secondPage).map { it.id }.distinct().size)
    }

    @Test
    fun salesAndPurchasesHistoryCanBeReadAcrossPagesAndReturnPickersExcludeCancelledRows() = runBlocking {
        val timestamp = now()
        repeat(31) { index ->
            val id = "page-sale-${index.toString().padStart(2, '0')}"
            dao.insertSale(sale(id, 100L).copy(
                status = if (index == 0) "cancelled" else "open",
                createdAt = timestamp
            ))
            val purchaseId = "page-purchase-${index.toString().padStart(2, '0')}"
            dao.insertPurchase(PurchaseEntity(
                id = purchaseId,
                supplierId = null,
                subtotalCents = 100L,
                discountCents = 0L,
                totalCents = 100L,
                paidCents = 0L,
                balanceCents = 100L,
                status = if (index == 0) "cancelled" else "open",
                createdAt = timestamp
            ))
        }

        val firstSalesPage = dao.salesPage(limit = 25, offset = 0)
        val secondSalesPage = dao.salesPage(limit = 25, offset = 25)
        val firstPurchasesPage = dao.purchasesPage(limit = 25, offset = 0)
        val secondPurchasesPage = dao.purchasesPage(limit = 25, offset = 25)

        assertEquals(31, dao.salesCount())
        assertEquals(31, dao.purchasesCount())
        assertEquals(25, firstSalesPage.size)
        assertEquals(6, secondSalesPage.size)
        assertEquals(25, firstPurchasesPage.size)
        assertEquals(6, secondPurchasesPage.size)
        assertEquals(31, (firstSalesPage + secondSalesPage).map { it.id }.distinct().size)
        assertEquals(31, (firstPurchasesPage + secondPurchasesPage).map { it.id }.distinct().size)
        assertEquals(30, dao.salesForReturnSelection().size)
        assertEquals(30, dao.purchasesForReturnSelection().size)
    }

    @Test
    fun customerAndSupplierStatementsUseSqlPagesAndPreserveRunningBalances() = runBlocking {
        val customerId = "statement-page-customer"
        dao.insertCustomer(CustomerEntity(
            id = customerId, name = "Cliente paginado", document = null,
            phone = "", address = "", createdAt = "2026-01-01T08:00:00",
            openingBalanceCents = 1_000L, openingBalanceAt = "2026-01-01T08:00:00"
        ))
        repeat(25) { index ->
            val day = index + 2
            dao.insertSale(sale("statement-sale-$index", 200L).copy(
                customerId = customerId,
                createdAt = "2026-01-%02dT09:00:00".format(day)
            ))
        }
        val customerFirst = dao.customerAccountStatementPage(customerId, 10, 0)
        val customerSecond = dao.customerAccountStatementPage(customerId, 10, 10)
        assertEquals(10, customerFirst.size)
        assertEquals(10, customerSecond.size)
        assertEquals(26, customerFirst.first().totalRows)
        assertEquals(6_000L, customerFirst.first().totalDebitsCents)
        assertEquals(0L, customerFirst.first().totalCreditsCents)
        assertEquals(6_000L, customerFirst.first().balanceAfterCents)
        assertEquals(4_000L, customerSecond.first().balanceAfterCents)

        val supplierId = "statement-page-supplier"
        dao.insertSupplier(SupplierEntity(
            id = supplierId, name = "Proveedor paginado", document = null,
            phone = "", address = "", createdAt = "2026-01-01T08:00:00",
            openingBalanceCents = 500L, openingBalanceAt = "2026-01-01T08:00:00"
        ))
        repeat(12) { index ->
            val day = index + 2
            dao.insertPurchase(PurchaseEntity(
                id = "statement-purchase-$index", supplierId = supplierId,
                subtotalCents = 300L, discountCents = 0L, totalCents = 300L,
                paidCents = 0L, balanceCents = 300L, status = "open",
                createdAt = "2026-02-%02dT09:00:00".format(day)
            ))
        }
        val supplierFirst = dao.supplierAccountStatementPage(supplierId, 10, 0)
        val supplierSecond = dao.supplierAccountStatementPage(supplierId, 10, 10)
        assertEquals(10, supplierFirst.size)
        assertEquals(3, supplierSecond.size)
        assertEquals(13, supplierFirst.first().totalRows)
        assertEquals(4_100L, supplierFirst.first().totalDebitsCents)
        assertEquals(4_100L, supplierFirst.first().balanceAfterCents)
        assertEquals(1_100L, supplierSecond.first().balanceAfterCents)
    }

    @Test
    fun customerAndSupplierStatementPagesReverseTheExactChronologicalTieBreak() = runBlocking {
        val timestamp = "2026-03-10T10:00:00"
        val customerId = "statement-tie-customer"
        val supplierId = "statement-tie-supplier"
        dao.insertCustomer(CustomerEntity(
            id = customerId, name = "Cliente empate", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSupplier(SupplierEntity(
            id = supplierId, name = "Proveedor empate", document = null,
            phone = "", address = "", createdAt = timestamp
        ))

        val saleId = "statement-tie-sale"
        dao.insertSale(sale(saleId, 1_000L).copy(
            customerId = customerId, createdAt = timestamp
        ))
        assertTrue(dao.registerPayment(
            saleId, 200L, timestamp, "Abono con misma fecha",
            externalReference = "statement-tie-customer-payment"
        ) is PaymentValidation.Accepted)
        dao.insertSaleReturn(SaleReturnEntity(
            id = "statement-tie-sale-return", saleId = saleId,
            amountCents = 100L, settlement = "credit",
            reason = "Devolución a crédito", createdAt = timestamp
        ))

        val purchaseId = "statement-tie-purchase"
        dao.insertPurchase(PurchaseEntity(
            id = purchaseId, supplierId = supplierId,
            subtotalCents = 1_000L, discountCents = 0L, totalCents = 1_000L,
            paidCents = 0L, balanceCents = 1_000L, status = "open",
            createdAt = timestamp
        ))
        assertTrue(dao.registerSupplierPayment(
            purchaseId, 200L, timestamp, "Pago con misma fecha",
            externalReference = "statement-tie-supplier-payment"
        ) is PaymentValidation.Accepted)
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "statement-tie-purchase-return", purchaseId = purchaseId,
            amountCents = 100L, settlement = "credit",
            reason = "Devolución a crédito", createdAt = timestamp
        ))

        val customerAll = dao.customerAccountStatementPage(customerId, 10, 0)
        val supplierAll = dao.supplierAccountStatementPage(supplierId, 10, 0)
        assertEquals(
            listOf("Devolución a crédito", "Abono", "Venta"),
            customerAll.map { it.operationType }
        )
        assertEquals(
            listOf("Devolución a crédito", "Pago", "Compra"),
            supplierAll.map { it.operationType }
        )
        assertEquals(listOf(700L, 800L, 1_000L), customerAll.map { it.balanceAfterCents })
        assertEquals(listOf(700L, 800L, 1_000L), supplierAll.map { it.balanceAfterCents })

        val customerPages = dao.customerAccountStatementPage(customerId, 2, 0) +
            dao.customerAccountStatementPage(customerId, 2, 2)
        val supplierPages = dao.supplierAccountStatementPage(supplierId, 2, 0) +
            dao.supplierAccountStatementPage(supplierId, 2, 2)
        assertEquals(customerAll.map { it.referenceId }, customerPages.map { it.referenceId })
        assertEquals(supplierAll.map { it.referenceId }, supplierPages.map { it.referenceId })
        assertEquals(3, customerPages.map { it.referenceId }.distinct().size)
        assertEquals(3, supplierPages.map { it.referenceId }.distinct().size)
    }

    @Test
    fun performanceBaselineHandlesFiftyThousandStockMovementsWithBoundedPages() = runBlocking {
        val productId = "performance-50k-product"
        dao.createProductWithOpeningStock(product(stock = 0L).copy(id = productId))
        val runtime = Runtime.getRuntime()
        System.gc()
        val memoryBefore = runtime.totalMemory() - runtime.freeMemory()
        val insertStarted = System.nanoTime()
        repeat(50) { batch ->
            val rows = (0 until 1_000).map { offset ->
                val index = batch * 1_000 + offset
                StockMovementEntity(
                    id = "performance-stock-movement-$index",
                    productId = productId,
                    movementType = "ADJUSTMENT",
                    direction = "IN",
                    quantityMilliUnits = 1L,
                    balanceBeforeMilliUnits = index.toLong(),
                    balanceAfterMilliUnits = index.toLong() + 1L,
                    reference = "Carga de rendimiento",
                    sourceId = null,
                    createdAt = "2026-01-01T00:00:00"
                )
            }
            dao.insertStockMovements(rows)
        }
        val insertMillis = (System.nanoTime() - insertStarted) / 1_000_000L

        System.gc()
        val queryMemoryBefore = runtime.totalMemory() - runtime.freeMemory()
        val pageStarted = System.nanoTime()
        val firstPage = dao.stockMovementsForProductPage(productId, 500, 0)
        val secondPage = dao.stockMovementsForProductPage(productId, 500, 500)
        val pageMillis = (System.nanoTime() - pageStarted) / 1_000_000L
        val queryMemoryAfter = runtime.totalMemory() - runtime.freeMemory()

        val reportStarted = System.nanoTime()
        val reportCount = dao.inventoryMovementsReportCount(
            "2025-12-31T00:00:00", "2026-01-02T00:00:00", productId
        )
        val reportPage = dao.inventoryMovementsReportPage(
            "2025-12-31T00:00:00", "2026-01-02T00:00:00", productId, 500, 0
        )
        val reportMillis = (System.nanoTime() - reportStarted) / 1_000_000L

        assertEquals(50_000, dao.stockMovementsForProductCount(productId))
        assertEquals(50_000, reportCount)
        assertEquals(500, firstPage.size)
        assertEquals(500, secondPage.size)
        assertEquals(500, reportPage.size)
        println(
            "PERF_50K stockInsertMs=$insertMillis productPage500Ms=$pageMillis " +
                "inventoryReportPage500Ms=$reportMillis pageQueryHeapDeltaBytes=${queryMemoryAfter - queryMemoryBefore}"
        )
    }

    @Test
    fun returnSelectionAndInventoryReportQueriesExposeStableSqlPagesAndCounts() = runBlocking {
        repeat(31) { index ->
            dao.insertSale(sale("return-page-sale-$index", 1_000L).copy(
                createdAt = "2026-01-%02dT10:00:00".format((index % 28) + 1)
            ))
            dao.insertPurchase(PurchaseEntity(
                id = "return-page-purchase-$index",
                supplierId = null,
                subtotalCents = 1_000L,
                discountCents = 0L,
                totalCents = 1_000L,
                paidCents = 0L,
                balanceCents = 1_000L,
                status = "pending",
                createdAt = "2026-01-%02dT10:00:00".format((index % 28) + 1)
            ))
        }
        dao.createProductWithOpeningStock(product(stock = 31_000L))
        val firstSales = dao.salesForReturnSelectionPage(25, 0)
        val secondSales = dao.salesForReturnSelectionPage(25, 25)
        val firstPurchases = dao.purchasesForReturnSelectionPage(25, 0)
        val secondPurchases = dao.purchasesForReturnSelectionPage(25, 25)
        assertEquals(31, dao.salesForReturnSelectionCount())
        assertEquals(31, dao.purchasesForReturnSelectionCount())
        assertEquals(25, firstSales.size)
        assertEquals(6, secondSales.size)
        assertEquals(25, firstPurchases.size)
        assertEquals(6, secondPurchases.size)
        assertEquals(31, (firstSales + secondSales).map { it.id }.distinct().size)
        assertEquals(31, (firstPurchases + secondPurchases).map { it.id }.distinct().size)

        val start = "1900-01-01T00:00:00"
        val end = "9999-12-31T23:59:59"
        val pageOne = dao.inventoryMovementsReportPage(start, end, null, 1, 0)
        val pageTwo = dao.inventoryMovementsReportPage(start, end, null, 1, 1)
        assertEquals(dao.inventoryMovementsReport(start, end).size, dao.inventoryMovementsReportCount(start, end, null))
        assertTrue(pageOne.size <= 1)
        assertTrue(pageTwo.size <= 1)
    }

    @Test
    fun customerRefundIsIncludedInTheReturnMonthCashAndSalesReports() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val saleDate = LocalDate.now().minusDays(2)
        val returnDate = LocalDate.now().minusDays(1)
        val saleTimestamp = saleDate.atTime(10, 0).toString()
        val returnTimestamp = returnDate.atTime(10, 0).toString()
        dao.createSaleWithLines(
            sale("sale-2", 10_000L).copy(createdAt = saleTimestamp),
            listOf(saleLine("sale-2"))
        )
        val payment = dao.registerPayment("sale-2", 10_000L, returnDate.atTime(9, 0).toString(), "Pago completo")
        assertTrue(payment is PaymentValidation.Accepted)

        val returnId = "return-1"
        dao.createSaleReturn(
            SaleReturnEntity(returnId, "sale-2", 5_000L, "refund", "Producto devuelto", returnTimestamp),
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

        val reportStart = saleDate.withDayOfMonth(1).toString()
        val reportEnd = saleDate.withDayOfMonth(1).plusMonths(1).toString()
        val report = dao.periodReport(reportStart, reportEnd)
        val demandBeforeReturn = dao.productDemandBetween(saleDate.toString(), returnDate.toString())

        assertEquals(1_000L, demandBeforeReturn.single().soldMilliUnits)
        assertEquals(5_000L, report.salesCents)
        assertEquals(10_000L, report.collectionsCents)
        assertEquals(5_000L, report.refundsCents)
        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(2_500L, dao.periodProfit(reportStart, reportEnd).grossProfitCents)
    }

    @Test
    fun returnOfAnOlderSaleReducesDemandInTheReturnPeriod() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val saleDate = LocalDate.now().minusDays(3)
        val returnDate = LocalDate.now()
        val saleTimestamp = saleDate.atTime(10, 0).toString()
        val returnTimestamp = returnDate.atTime(10, 0).toString()
        dao.createSaleWithLines(
            sale("sale-return-prior-period", 10_000L).copy(createdAt = saleTimestamp),
            listOf(saleLine("sale-return-prior-period"))
        )
        val payment = dao.registerPayment(
            "sale-return-prior-period", 10_000L,
            returnDate.atTime(9, 0).toString(), "Pago completo"
        )
        assertTrue(payment is PaymentValidation.Accepted)

        dao.createSaleReturn(
            SaleReturnEntity(
                "return-prior-period", "sale-return-prior-period", 5_000L,
                "refund", "Devolución de una venta anterior", returnTimestamp
            ),
            listOf(
                SaleReturnLineEntity(
                    id = "return-line-prior-period",
                    returnId = "return-prior-period",
                    saleLineId = "line-sale-return-prior-period",
                    productId = "product-1",
                    quantityMilliUnits = 500L,
                    amountCents = 5_000L,
                    costCents = 2_500L,
                    condition = "restock"
                )
            )
        )

        val demandDuringReturnDay = dao.productDemandBetween(
            returnDate.toString(), returnDate.plusDays(1).toString()
        )
        assertTrue("Una devolución de una venta anterior no debe inflar la demanda del día.", demandDuringReturnDay.isEmpty())
        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun cancellingOneSaleDoesNotEraseDemandFromAnotherSaleInTheSamePeriod() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 3_000L))
        dao.createSaleWithLines(
            sale("demand-cancelled-sale", 10_000L).copy(createdAt = timestamp),
            listOf(saleLine("demand-cancelled-sale"))
        )
        dao.cancelUnpaidSale("demand-cancelled-sale", timestamp)
        dao.createSaleWithLines(
            sale("demand-surviving-sale", 10_000L).copy(createdAt = timestamp),
            listOf(saleLine("demand-surviving-sale"))
        )

        val start = timestamp.substring(0, 10)
        val end = LocalDate.parse(start).plusDays(1).toString()
        val demand = dao.productDemandBetween(start, end)

        assertEquals(
            "La anulación debe neutralizar solo su propia venta, no la demanda de otra venta.",
            1_000L,
            demand.single { it.productId == "product-1" }.soldMilliUnits
        )
        assertEquals(2_000L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun damagedReturnDoesNotReduceInventoryDemandWhenStockWasNotRestored() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(updatedAt = timestamp))
        dao.createSaleWithLines(
            sale("sale-demand-damaged", 10_000L).copy(createdAt = timestamp),
            listOf(saleLine("sale-demand-damaged"))
        )
        dao.createSaleReturn(
            SaleReturnEntity(
                "return-demand-damaged", "sale-demand-damaged", 5_000L,
                "credit", "Producto devuelto dañado", timestamp
            ),
            listOf(SaleReturnLineEntity(
                "return-line-demand-damaged", "return-demand-damaged",
                "line-sale-demand-damaged", "product-1", 500L, 5_000L, 2_500L, "damaged"
            ))
        )

        val demand = dao.productDemandBetween(monthStart(), nextMonthStart())

        assertEquals(
            "Una devolución dañada no debe reducir la demanda porque el artículo no volvió al inventario.",
            1_000L,
            demand.single().soldMilliUnits
        )
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun damagedReturnDoesNotRestoreInventoryCostInGrossProfit() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-damaged", 10_000L), listOf(saleLine("sale-damaged")))
        val payment = dao.registerPayment("sale-damaged", 10_000L, now(), "Pago completo")
        assertTrue(payment is PaymentValidation.Accepted)

        dao.createSaleReturn(
            SaleReturnEntity("return-damaged", "sale-damaged", 5_000L, "refund", "Producto dañado", now()),
            listOf(SaleReturnLineEntity(
                id = "return-line-damaged",
                returnId = "return-damaged",
                saleLineId = "line-sale-damaged",
                productId = "product-1",
                quantityMilliUnits = 500L,
                amountCents = 5_000L,
                costCents = 2_500L,
                condition = "damaged"
            ))
        )

        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.periodProfit(monthStart(), nextMonthStart()).grossProfitCents)
    }

    @Test
    fun unclassifiedSaleRefundIsExcludedFromCashFlow() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(
            sale("sale-unclassified-refund", 5_000L),
            listOf(saleLine("sale-unclassified-refund").copy(
                unitPriceCents = 5_000L, lineTotalCents = 5_000L
            ))
        )
        assertTrue(dao.registerPayment(
            "sale-unclassified-refund", 5_000L, now(), "Cobro original", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)

        dao.createSaleReturn(
            SaleReturnEntity(
                "sale-unclassified-refund-return", "sale-unclassified-refund",
                2_500L, "refund", "Reembolso sin método especificado", now()
            ),
            listOf(SaleReturnLineEntity(
                "sale-unclassified-refund-line", "sale-unclassified-refund-return",
                "line-sale-unclassified-refund", "product-1", 500L, 2_500L, 2_500L, "damaged"
            ))
        )

        // A pending refund is not a cash-flow event. Keep a completed legacy
        // refund with an unclassified method to verify the separate bucket.
        val completedAt = now()
        dao.insertSaleReturn(SaleReturnEntity(
            id = "sale-unclassified-refund-completed",
            saleId = "sale-unclassified-refund",
            amountCents = 1_500L,
            settlement = "refund",
            reason = "Reembolso histórico sin clasificar",
            createdAt = completedAt,
            paymentMethod = "Cheque",
            refundStatus = "completed",
            refundCompletedAt = completedAt
        ))

        val report = dao.periodReport(monthStart(), nextMonthStart())
        assertEquals(4_000L, report.refundsCents)
        assertEquals(0L, report.cashRefundsCents)
        assertEquals(0L, report.nonCashRefundsCents)
        assertEquals(1_500L, report.unclassifiedRefundsCents)
        val row = dao.periodTransactionsPage(monthStart(), nextMonthStart(), 50, 0)
            .single { it.referenceId == "sale-unclassified-refund-return" }
        assertEquals(0L, row.cashImpactCents)
    }

    @Test
    fun saleRefundCashImpactUsesActualRefundPaymentMethod() = runBlocking {
        val bankAccountId = createTestBankAccount("bank-sale-refund-methods")
        val otherBankAccountId = createTestBankAccount("bank-sale-refund-other")
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-refund-methods", 10_000L), listOf(saleLine("sale-refund-methods")))
        assertTrue(dao.registerPayment("sale-refund-methods", 10_000L, now(), "Pago completo") is PaymentValidation.Accepted)

        dao.createSaleReturn(
            SaleReturnEntity(
                id = "return-refund-transfer",
                saleId = "sale-refund-methods",
                amountCents = 5_000L,
                settlement = "refund",
                reason = "Reembolso por transferencia",
                createdAt = now(),
                paymentMethod = "Transferencia"
            ),
            listOf(SaleReturnLineEntity(
                "return-line-refund-transfer", "return-refund-transfer", "line-sale-refund-methods",
                "product-1", 500L, 5_000L, 2_500L, "damaged"
            ))
        )
        val refundCompletedAt = now()
        dao.completeSaleRefund("return-refund-transfer", refundCompletedAt, "Transferencia", bankAccountId)
        dao.completeSaleRefund("return-refund-transfer", refundCompletedAt, "Transferencia", bankAccountId)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
            arrayOf("ALTERED_SALE_REFUND", "sale-refund:return-refund-transfer")
        )
        assertTrue("Un reintento debe rechazar un tipo de movimiento de reembolso alterado.", runCatching {
            dao.completeSaleRefund("return-refund-transfer", refundCompletedAt, "Transferencia", bankAccountId)
        }.isFailure)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
            arrayOf("SALE_REFUND", "sale-refund:return-refund-transfer")
        )
        dao.completeSaleRefund("return-refund-transfer", refundCompletedAt, "Transferencia", bankAccountId)
        assertTrue("Un reintento no puede reasignar el reembolso a otra cuenta.", runCatching {
            dao.completeSaleRefund("return-refund-transfer", refundCompletedAt, "Transferencia", otherBankAccountId)
        }.isFailure)
        val refundMovement = dao.bankAccountMovementByReference(
            "SALE_REFUND", "return-refund-transfer", "SALE_REFUND"
        )
        assertEquals(bankAccountId, refundMovement?.bankAccountId)
        assertEquals(-5_000L, refundMovement?.amountCents)
        val accountBalance = dao.bankAccountBalancesAt(
            LocalDate.now().plusDays(1).toString() + "T00:00:00"
        )
        assertEquals(-5_000L, accountBalance.single { it.accountId == bankAccountId }.availableCents)
        assertEquals(0L, accountBalance.single { it.accountId == otherBankAccountId }.availableCents)
        dao.createSaleReturn(
            SaleReturnEntity(
                id = "return-refund-cash",
                saleId = "sale-refund-methods",
                amountCents = 5_000L,
                settlement = "refund",
                reason = "Reembolso en efectivo",
                createdAt = now(),
                paymentMethod = "Efectivo"
            ),
            listOf(SaleReturnLineEntity(
                "return-line-refund-cash", "return-refund-cash", "line-sale-refund-methods",
                "product-1", 500L, 5_000L, 2_500L, "damaged"
            ))
        )
        dao.completeSaleRefund("return-refund-cash", now(), "Efectivo")

        val report = dao.periodReport(monthStart(), nextMonthStart())
        assertEquals(10_000L, report.refundsCents)
        assertEquals(5_000L, report.cashRefundsCents)
        assertEquals(5_000L, report.nonCashRefundsCents)
        assertEquals(0L, report.unclassifiedRefundsCents)

        val transactions = dao.periodTransactionsPage(monthStart(), nextMonthStart(), 100, 0)
        assertEquals(-5_000L, transactions.single { it.referenceId == "return-refund-cash" }.cashImpactCents)
        assertEquals(0L, transactions.single { it.referenceId == "return-refund-transfer" }.cashImpactCents)
    }

    @Test
    fun purchaseRefundTransferUpdatesSelectedAccountAndCannotBeReassigned() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-purchase-refund", timestamp)
        val otherBankAccountId = createTestBankAccount("bank-purchase-refund-other", timestamp)
        val purchaseId = "purchase-bank-refund"
        val returnId = "purchase-bank-refund-return"
        val lineId = "purchase-bank-refund-line"
        dao.createProductWithOpeningStock(product(stock = 0L).copy(costCurrencyCode = "DOP", priceCurrencyCode = "DOP"))
        dao.createPurchaseWithLines(
            PurchaseEntity(
                id = purchaseId, supplierId = null, subtotalCents = 10_000L,
                discountCents = 0L, totalCents = 10_000L, paidCents = 0L,
                balanceCents = 10_000L, status = "open", createdAt = timestamp, currencyCode = "DOP"
            ),
            listOf(PurchaseLineEntity(
                id = lineId, purchaseId = purchaseId, productId = "product-1",
                description = "Producto de prueba", quantityMilliUnits = 2_000L,
                unitCostCents = 5_000L, lineTotalCents = 10_000L
            ))
        )
        assertTrue(dao.registerSupplierPayment(
            purchaseId, 10_000L, timestamp, "Pago completo",
            paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)
        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                id = returnId, purchaseId = purchaseId, amountCents = 5_000L,
                settlement = "refund", reason = "Reembolso por transferencia",
                createdAt = timestamp, paymentMethod = "Transferencia"
            ),
            listOf(PurchaseReturnLineEntity(
                id = "purchase-bank-refund-return-line", returnId = returnId,
                purchaseLineId = lineId, productId = "product-1",
                quantityMilliUnits = 1_000L, amountCents = 5_000L
            ))
        )
        val completedAt = now()
        dao.completePurchaseRefund(returnId, completedAt, "Transferencia", bankAccountId)
        dao.completePurchaseRefund(returnId, completedAt, "Transferencia", bankAccountId)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
            arrayOf("ALTERED_PURCHASE_REFUND", "purchase-refund:$returnId")
        )
        assertTrue("Un reintento debe rechazar un tipo de movimiento de reembolso alterado.", runCatching {
            dao.completePurchaseRefund(returnId, completedAt, "Transferencia", bankAccountId)
        }.isFailure)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET movementType = ? WHERE id = ?",
            arrayOf("PURCHASE_REFUND", "purchase-refund:$returnId")
        )
        dao.completePurchaseRefund(returnId, completedAt, "Transferencia", bankAccountId)
        assertTrue("Un reintento no puede reasignar el reembolso a otra cuenta.", runCatching {
            dao.completePurchaseRefund(returnId, completedAt, "Transferencia", otherBankAccountId)
        }.isFailure)
        val movement = dao.bankAccountMovementByReference(
            "PURCHASE_REFUND", returnId, "PURCHASE_REFUND"
        )
        assertEquals(bankAccountId, movement?.bankAccountId)
        assertEquals(5_000L, movement?.amountCents)
        val balances = dao.bankAccountBalancesAt(
            LocalDate.now().plusDays(1).toString() + "T00:00:00"
        )
        assertEquals(-5_000L, balances.single { it.accountId == bankAccountId }.availableCents)
        assertEquals(0L, balances.single { it.accountId == otherBankAccountId }.availableCents)
    }

    @Test
    fun restockedSaleReturnRecalculatesAverageUsingHistoricalSaleCost() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 5_000L))
        val saleId = "sale-return-cost-average"
        dao.createSaleWithLines(
            sale(saleId, 5_000L),
            listOf(saleLine(saleId).copy(quantityMilliUnits = 500L, lineTotalCents = 5_000L))
        )
        dao.createPurchaseWithLines(
            PurchaseEntity(
                "purchase-after-sale", null, 4_500L, 0L, 4_500L,
                0L, 4_500L, "open", now()
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-after-sale-line", "purchase-after-sale", "product-1",
                "Producto de prueba", 500L, 9_000L, 4_500L
            ))
        )
        assertEquals(7_000L, dao.findProduct("product-1")!!.costCents)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        val saleMovement = dao.stockMovementsForProduct("product-1").single { it.movementType == "SALE" }
        assertEquals(5_000L, saleMovement.costBeforeCents)
        assertEquals(5_000L, saleMovement.costAfterCents)

        dao.createSaleReturn(
            SaleReturnEntity(
                "sale-return-cost-average-header", saleId, 5_000L,
                "credit", "Reintegro a inventario con costo histórico", now()
            ),
            listOf(SaleReturnLineEntity(
                "sale-return-cost-average-line", "sale-return-cost-average-header",
                "line-$saleId", "product-1", 500L, 5_000L, 2_500L, "restock"
            ))
        )

        val restoredProduct = dao.findProduct("product-1")!!
        assertEquals(1_500L, restoredProduct.stockMilliUnits)
        assertEquals(6_333L, restoredProduct.costCents)
        val movement = dao.stockMovementsForProduct("product-1").single {
            it.sourceId == "sale-return-cost-average-header"
        }
        assertEquals(7_000L, movement.costBeforeCents)
        assertEquals(6_333L, movement.costAfterCents)
    }

    @Test
    fun restockedSaleReturnWorksForArchivedProduct() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 5_000L))
        val saleId = "sale-return-archived-product"
        dao.createSaleWithLines(
            sale(saleId, 5_000L),
            listOf(saleLine(saleId).copy(quantityMilliUnits = 500L, lineTotalCents = 5_000L))
        )
        dao.setProductActive("product-1", false, now())

        dao.createSaleReturn(
            SaleReturnEntity(
                "return-archived-product", saleId, 5_000L,
                "credit", "Devolución de producto archivado", now()
            ),
            listOf(SaleReturnLineEntity(
                "return-line-archived-product", "return-archived-product",
                "line-$saleId", "product-1", 500L, 5_000L, 2_500L, "restock"
            ))
        )

        val restored = dao.findProduct("product-1")!!
        assertFalse(restored.active)
        assertEquals(1_000L, restored.stockMilliUnits)
        assertEquals(5_000L, restored.costCents)
        val movement = dao.stockMovementsForProduct("product-1").single {
            it.sourceId == "return-archived-product"
        }
        assertEquals(500L, movement.quantityMilliUnits)
        assertEquals(1_000L, movement.balanceAfterMilliUnits)
    }

    @Test
    fun supplierReturnWorksForArchivedProduct() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L).copy(costCents = 5_000L))
        val purchaseId = "purchase-return-archived-product"
        dao.createPurchaseWithLines(
            PurchaseEntity(
                purchaseId, null, 8_000L, 0L, 8_000L,
                0L, 8_000L, "open", now()
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-line-archived-product", purchaseId, "product-1",
                "Producto de prueba", 1_000L, 8_000L, 8_000L
            ))
        )
        dao.setProductActive("product-1", false, now())

        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                "purchase-return-archived-product", purchaseId,
                4_000L, "credit", "Devolución al proveedor de producto archivado", now()
            ),
            listOf(PurchaseReturnLineEntity(
                "purchase-return-line-archived-product",
                "purchase-return-archived-product",
                "purchase-line-archived-product", "product-1",
                500L, 4_000L
            ))
        )

        val returned = dao.findProduct("product-1")!!
        assertFalse(returned.active)
        assertEquals(500L, returned.stockMilliUnits)
        assertEquals(4_000L, dao.findPurchase(purchaseId)!!.balanceCents)
        val movement = dao.stockMovementsForProduct("product-1").single {
            it.movementType == "PURCHASE_RETURN" && it.sourceId == "purchase-return-archived-product"
        }
        assertEquals(500L, movement.quantityMilliUnits)
        assertEquals(500L, movement.balanceAfterMilliUnits)
    }

    @Test
    fun supplierReturnRemovesStockAtCurrentAverageWithoutChangingRemainingAverage() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L).copy(costCents = 5_000L))
        dao.createPurchaseWithLines(
            PurchaseEntity(
                "purchase-return-average", null, 8_000L, 0L, 8_000L,
                0L, 8_000L, "open", now()
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-return-average-line", "purchase-return-average", "product-1",
                "Producto de prueba", 1_000L, 8_000L, 8_000L
            ))
        )
        assertEquals(8_000L, dao.findProduct("product-1")!!.costCents)
        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                "purchase-return-average-header", "purchase-return-average",
                4_000L, "credit", "Devolución parcial al proveedor", now()
            ),
            listOf(PurchaseReturnLineEntity(
                "purchase-return-average-line-return", "purchase-return-average-header",
                "purchase-return-average-line", "product-1", 500L, 4_000L
            ))
        )

        val remaining = dao.findProduct("product-1")!!
        assertEquals(500L, remaining.stockMilliUnits)
        assertEquals(8_000L, remaining.costCents)
        val movement = dao.stockMovementsForProduct("product-1").single {
            it.sourceId == "purchase-return-average-header"
        }
        assertEquals(8_000L, movement.costBeforeCents)
        assertEquals(8_000L, movement.costAfterCents)
    }

    @Test
    fun retryingSameManualStockAdjustmentOperationDoesNotApplyInventoryTwice() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val operationId = "manual-adjustment-operation-1"
        val occurredAt = now()

        dao.adjustStock("product-1", 250L, "Conteo físico", occurredAt, operationId)
        dao.adjustStock("product-1", 250L, "Conteo físico", occurredAt, operationId)

        assertEquals(1_250L, dao.findProduct("product-1")!!.stockMilliUnits)
        val adjustments = dao.stockMovementsForProduct("product-1").filter {
            it.movementType == "ADJUSTMENT" && it.sourceId == operationId
        }
        assertEquals(1, adjustments.size)
        assertEquals(1_000L, adjustments.single().balanceBeforeMilliUnits)
        assertEquals(1_250L, adjustments.single().balanceAfterMilliUnits)
    }

    @Test
    fun cancellingAnUnpaidPurchaseRestoresStockAndCostOnlyOnce() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 100L))
        val purchaseId = "purchase-cancel-once"
        dao.createPurchaseWithLines(
            PurchaseEntity(
                purchaseId, null, 200L, 0L, 200L, 0L, 200L, "open", now()
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-cancel-once-line", purchaseId, "product-1",
                "Producto de prueba", 1_000L, 200L, 200L
            ))
        )

        assertEquals(150L, dao.findProduct("product-1")!!.costCents)
        val cancelledAt = now()
        dao.cancelUnpaidPurchase(purchaseId, cancelledAt)
        val retry = runCatching { dao.cancelUnpaidPurchase(purchaseId, cancelledAt) }

        assertTrue("El reintento exacto de anulación debe ser aceptado sin revertir dos veces.", retry.isSuccess)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(100L, dao.findProduct("product-1")!!.costCents)
        assertEquals("cancelled", dao.purchaseById(purchaseId)!!.status)
        assertEquals(1, dao.stockMovementsForProduct("product-1").count {
            it.sourceId == purchaseId && it.movementType == "PURCHASE_CANCEL"
        })
    }

    @Test
    fun cancellingAnUnpaidSaleRestoresStockOnlyOnce() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-3", 10_000L), listOf(saleLine("sale-3")))

        val cancelledAt = now()
        dao.cancelUnpaidSale("sale-3", cancelledAt)
        val secondAttempt = runCatching { dao.cancelUnpaidSale("sale-3", cancelledAt) }

        assertTrue("El reintento exacto de anulación debe ser aceptado como operación sin cambios.", secondAttempt.isSuccess)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("cancelled", dao.saleById("sale-3")!!.status)
    }

    @Test
    fun archivedCustomerCannotReceiveNewSale() = runBlocking {
        dao.insertCustomer(CustomerEntity("customer-archived", "Cliente archivado", null, "", "", now(), false))
        dao.createProductWithOpeningStock(product(stock = 1_000L))

        val attempt = runCatching {
            dao.createSaleWithLines(
                sale("sale-archived-customer", 10_000L).copy(customerId = "customer-archived"),
                listOf(saleLine("sale-archived-customer"))
            )
        }

        assertTrue(attempt.isFailure)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertTrue(dao.saleById("sale-archived-customer") == null)
    }

    @Test
    fun archivedSupplierCannotReceiveNewPurchase() = runBlocking {
        dao.insertSupplier(SupplierEntity("supplier-archived", "Proveedor archivado", null, "", "", now(), false))
        dao.createProductWithOpeningStock(product(stock = 0L))

        val attempt = runCatching {
            dao.createPurchaseWithLines(
                PurchaseEntity("purchase-archived-supplier", "supplier-archived", 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now()),
                listOf(PurchaseLineEntity("purchase-archived-line", "purchase-archived-supplier", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
            )
        }

        assertTrue(attempt.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertTrue(dao.purchaseById("purchase-archived-supplier") == null)
    }

    @Test
    fun manualProductCostChangeCreatesAuditableCostMovement() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 5_000L))

        val changed = dao.updateProductDetails(
            productId = "product-1",
            sku = "SKU-1",
            name = "Producto de prueba",
            description = "Costo corregido manualmente",
            costCents = 7_500L,
            priceCents = 10_000L,
            costCurrencyCode = "DOP",
            priceCurrencyCode = "DOP",
            leadTimeDays = 7,
            safetyStockDays = 7,
            updatedAt = now()
        )

        assertEquals(1, changed)
        val product = dao.findProduct("product-1")!!
        assertEquals(1_000L, product.stockMilliUnits)
        assertEquals(7_500L, product.costCents)
        val adjustment = dao.stockMovementsForProduct("product-1").single {
            it.movementType == "COST_ADJUSTMENT"
        }
        assertEquals(5_000L, adjustment.costBeforeCents)
        assertEquals(7_500L, adjustment.costAfterCents)
        assertEquals(1_000L, adjustment.balanceBeforeMilliUnits)
        assertEquals(1_000L, adjustment.balanceAfterMilliUnits)
    }

    @Test
    fun purchasesUpdateZeroCostProductsAndWeightedAverageIncludingDiscounts() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L).copy(costCents = 0L))

        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-cost-first", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-cost-line-first", "purchase-cost-first", "product-1",
                "Producto de prueba", 1_000L, 10_000L, 10_000L
            ))
        )
        assertEquals(10_000L, dao.findProduct("product-1")!!.costCents)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-cost-second", null, 18_000L, 6_000L, 12_000L, 0L, 12_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-cost-line-second", "purchase-cost-second", "product-1",
                "Producto de prueba", 3_000L, 6_000L, 18_000L
            ))
        )

        val valuedProduct = dao.findProduct("product-1")!!
        assertEquals(4_000L, valuedProduct.stockMilliUnits)
        assertEquals(5_500L, valuedProduct.costCents)

        dao.createSaleWithLines(
            sale("sale-cost-snapshot-after-purchase", 9_000L),
            listOf(SaleLineEntity(
                "sale-cost-line-after-purchase",
                "sale-cost-snapshot-after-purchase",
                "product-1",
                "Producto de prueba",
                1_000L,
                9_000L,
                9_000L,
                valuedProduct.costCents,
                true
            ))
        )
        val savedSaleLine = dao.saleLinesForSale("sale-cost-snapshot-after-purchase").single()
        assertEquals(5_500L, savedSaleLine.unitCostCents)
        assertTrue(savedSaleLine.costSnapshotKnown)
    }

    @Test
    fun firstPurchaseEstablishesCostForExistingStockWithUnknownValue() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-cost-unknown-opening", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-cost-unknown-opening-line", "purchase-cost-unknown-opening", "product-1",
                "Producto de prueba", 1_000L, 5_000L, 5_000L
            ))
        )

        val valued = dao.findProduct("product-1")!!
        assertEquals(2_000L, valued.stockMilliUnits)
        assertEquals(5_000L, valued.costCents)
    }

    @Test
    fun saleWithUnknownProductCostIsMarkedUnreliableInsteadOfReportingZeroCostAsKnown() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 0L))
        dao.createSaleWithLines(
            sale("sale-unknown-cost", 10_000L),
            listOf(SaleLineEntity(
                "sale-unknown-cost-line", "sale-unknown-cost", "product-1",
                "Producto de prueba", 1_000L, 10_000L, 10_000L, 9_999L, true
            ))
        )

        val savedLine = dao.saleLinesForSale("sale-unknown-cost").single()
        assertEquals(0L, savedLine.unitCostCents)
        assertFalse(savedLine.costSnapshotKnown)
        assertFalse(dao.periodProfit(monthStart(), nextMonthStart()).profitReliable)
    }

    @Test
    fun supplierPaymentsUpdatePayableAndKeepPaymentHistory() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-payment", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-payment-line", "purchase-payment", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )

        val payment = dao.registerSupplierPayment("purchase-payment", 2_000L, now(), "Abono proveedor")
        val overpayment = dao.registerSupplierPayment("purchase-payment", 3_001L, now(), "Sobrepago")

        assertTrue(payment is PaymentValidation.Accepted)
        assertTrue(overpayment !is PaymentValidation.Accepted)
        assertEquals(3_000L, dao.purchaseById("purchase-payment")!!.balanceCents)
        assertEquals(1, dao.supplierPaymentsForPurchase("purchase-payment").size)
    }

    @Test
    fun unpaidPurchaseCanBeCancelledAndStockLedgerIsReversed() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-cancel", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-cancel-line", "purchase-cancel", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )

        dao.cancelUnpaidPurchase("purchase-cancel", now())

        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("cancelled", dao.purchaseById("purchase-cancel")!!.status)
        assertTrue(dao.stockMovementsForProduct("product-1").any { it.movementType == "PURCHASE_CANCEL" })
    }

    @Test
    fun cancellingPurchaseRestoresThePreviousWeightedAverageCost() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 100L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-cost-cancel", null, 200L, 0L, 200L, 0L, 200L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-cost-cancel-line", "purchase-cost-cancel", "product-1",
                "Producto de prueba", 1_000L, 200L, 200L
            ))
        )

        assertEquals(150L, dao.findProduct("product-1")!!.costCents)

        dao.cancelUnpaidPurchase("purchase-cost-cancel", now())

        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(100L, dao.findProduct("product-1")!!.costCents)
        val reversal = dao.stockMovementsForProduct("product-1").single { it.movementType == "PURCHASE_CANCEL" }
        assertEquals(150L, reversal.costBeforeCents)
        assertEquals(100L, reversal.costAfterCents)
    }

    @Test
    fun purchaseCancellationIsRejectedWhenLaterStockMovementsExist() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L).copy(costCents = 100L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-cost-later", null, 200L, 0L, 200L, 0L, 200L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-cost-later-line", "purchase-cost-later", "product-1",
                "Producto de prueba", 1_000L, 200L, 200L
            ))
        )
        dao.adjustStock("product-1", 100L, "Ajuste posterior", now(), "test-adjustment-1969")

        val attempt = runCatching { dao.cancelUnpaidPurchase("purchase-cost-later", now()) }

        assertTrue(attempt.isFailure)
        assertEquals("open", dao.purchaseById("purchase-cost-later")!!.status)
        assertEquals(2_100L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(150L, dao.findProduct("product-1")!!.costCents)
    }

    @Test
    fun purchaseCancellationIsRejectedAfterPurchasedStockHasBeenSold() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-1", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-line-1", "purchase-1", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        dao.createSaleWithLines(sale("sale-from-purchase", 10_000L), listOf(saleLine("sale-from-purchase")))

        val cancellation = runCatching { dao.cancelUnpaidPurchase("purchase-1", now()) }

        assertTrue(cancellation.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("open", dao.purchaseById("purchase-1")!!.status)
    }

    @Test
    fun supplierReturnReducesStockAndPayableInOneTransaction() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-return-credit", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-return-line-credit", "purchase-return-credit", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )

        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-return-credit-1", "purchase-return-credit", 2_500L, "credit", "Devolución parcial", now()),
            listOf(PurchaseReturnLineEntity("purchase-return-credit-line-1", "purchase-return-credit-1", "purchase-return-line-credit", "product-1", 500L, 2_500L))
        )

        val saved = dao.purchaseById("purchase-return-credit")!!
        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(2_500L, saved.totalCents)
        assertEquals(0L, saved.paidCents)
        assertEquals(2_500L, saved.balanceCents)
        assertEquals(1, dao.purchaseReturnCount("purchase-return-credit"))
        assertTrue(dao.stockMovementsForProduct("product-1").any { it.movementType == "PURCHASE_RETURN" && it.direction == "OUT" })
    }

    @Test
    fun oneSaleReturnCanContainSeveralDifferentProductsAtomically() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createProductWithOpeningStock(
            product(stock = 1_000L).copy(id = "product-2", sku = "SKU-2", name = "Segundo producto")
        )
        val sale = SaleEntity("sale-multi-return", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", now(), currencyCode = "DOP")
        val first = saleLine("sale-multi-return")
        val second = SaleLineEntity(
            "line-sale-multi-return-2", sale.id, "product-2", "Segundo producto",
            1_000L, 10_000L, 10_000L, 5_000L, true
        )
        dao.createSaleWithLines(sale.copy(subtotalCents = 20_000L, totalCents = 20_000L, balanceCents = 20_000L), listOf(first, second))

        dao.createSaleReturn(
            SaleReturnEntity("sale-multi-return-header", sale.id, 10_000L, "credit", "Devolución de dos artículos", now()),
            listOf(
                SaleReturnLineEntity("sale-multi-return-line-1", "sale-multi-return-header", first.id, "product-1", 500L, 5_000L, 2_500L, "restock"),
                SaleReturnLineEntity("sale-multi-return-line-2", "sale-multi-return-header", second.id, "product-2", 500L, 5_000L, 2_500L, "damaged")
            )
        )

        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.findProduct("product-2")!!.stockMilliUnits)
        assertEquals(10_000L, dao.saleById(sale.id)!!.totalCents)
        assertEquals(10_000L, dao.saleById(sale.id)!!.balanceCents)
        assertEquals(2, dao.saleReturnLinesForReturn("sale-multi-return-header").size)
    }

    @Test
    fun oneSupplierReturnCanContainSeveralDifferentProductsAtomically() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createProductWithOpeningStock(
            product(stock = 0L).copy(id = "product-2", sku = "SKU-2", name = "Segundo producto")
        )
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-multi-return", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", now(), currencyCode = "DOP"),
            listOf(
                PurchaseLineEntity("purchase-multi-line-1", "purchase-multi-return", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L),
                PurchaseLineEntity("purchase-multi-line-2", "purchase-multi-return", "product-2", "Segundo producto", 1_000L, 5_000L, 5_000L)
            )
        )

        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-multi-return-header", "purchase-multi-return", 5_000L, "credit", "Dos artículos devueltos", now()),
            listOf(
                PurchaseReturnLineEntity("purchase-multi-return-line-1", "purchase-multi-return-header", "purchase-multi-line-1", "product-1", 500L, 2_500L),
                PurchaseReturnLineEntity("purchase-multi-return-line-2", "purchase-multi-return-header", "purchase-multi-line-2", "product-2", 500L, 2_500L)
            )
        )

        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(500L, dao.findProduct("product-2")!!.stockMilliUnits)
        assertEquals(5_000L, dao.purchaseById("purchase-multi-return")!!.totalCents)
        assertEquals(5_000L, dao.purchaseById("purchase-multi-return")!!.balanceCents)
        assertEquals(1, dao.purchaseReturnCount("purchase-multi-return"))
    }

    @Test
    fun retryingSameSaleReturnOperationDoesNotDuplicateInventoryOrBalanceChanges() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        val saleId = "sale-return-retry"
        dao.createSaleWithLines(sale(saleId, 10_000L), listOf(saleLine(saleId)))
        val header = SaleReturnEntity(
            "sale-return-retry-operation", saleId, 5_000L, "credit", "Devolución parcial", now()
        )
        val lines = listOf(
            SaleReturnLineEntity(
                "sale-return-retry-line", header.id, "line-$saleId",
                "product-1", 500L, 5_000L, 2_500L, "restock"
            )
        )

        dao.createSaleReturn(header, lines)
        // Un reintento idéntico es idempotente: debe aceptarse como no-op.
        dao.createSaleReturn(header, lines)

        assertEquals(1, dao.saleReturnCount(saleId))
        assertEquals(1, dao.saleReturnLinesForReturn(header.id).size)
        assertEquals(1_500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(5_000L, dao.saleById(saleId)!!.totalCents)
    }

    @Test
    fun retryingSamePurchaseReturnOperationDoesNotDuplicateInventoryOrBalanceChanges() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        val purchaseId = "purchase-return-retry"
        dao.createPurchaseWithLines(
            PurchaseEntity(purchaseId, null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", now(), currencyCode = "DOP"),
            listOf(
                PurchaseLineEntity(
                    "line-$purchaseId", purchaseId, "product-1", "Producto de prueba",
                    1_000L, 10_000L, 10_000L
                )
            )
        )
        val header = PurchaseReturnEntity(
            "purchase-return-retry-operation", purchaseId, 5_000L, "credit", "Devolución parcial", now()
        )
        val lines = listOf(
            PurchaseReturnLineEntity(
                "purchase-return-retry-line", header.id, "line-$purchaseId",
                "product-1", 500L, 5_000L
            )
        )

        dao.createPurchaseReturn(header, lines)
        // Un reintento idéntico es idempotente: debe aceptarse como no-op.
        dao.createPurchaseReturn(header, lines)

        assertEquals(1, dao.purchaseReturnCount(purchaseId))
        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(5_000L, dao.purchaseById(purchaseId)!!.totalCents)
    }

    @Test
    fun saleReturnUsesOriginalHeaderDiscountWhenCalculatingRefund() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createProductWithOpeningStock(
            product(stock = 1_000L).copy(id = "product-2", sku = "SKU-2", name = "Segundo producto")
        )
        val sale = SaleEntity("sale-discount-return", null, 10_000L, 2_000L, 8_000L, 0L, 8_000L, "open", now(), currencyCode = "DOP")
        val first = saleLine("sale-discount-return").copy(
            unitPriceCents = 5_000L,
            lineTotalCents = 5_000L
        )
        val second = SaleLineEntity(
            "line-sale-discount-return-2", sale.id, "product-2", "Segundo producto",
            1_000L, 5_000L, 5_000L, 2_500L, true
        )
        dao.createSaleWithLines(sale, listOf(first, second))

        val excessive = runCatching {
            dao.createSaleReturn(
                SaleReturnEntity("sale-discount-return-too-much", sale.id, 2_500L, "credit", "Importe bruto", now()),
                listOf(SaleReturnLineEntity("sale-discount-return-too-much-line", "sale-discount-return-too-much", first.id, first.productId, 500L, 2_500L, 2_500L, "restock"))
            )
        }
        assertTrue("La devolución debe respetar el descuento original de la venta.", excessive.isFailure)

        dao.createSaleReturn(
            SaleReturnEntity("sale-discount-return-valid", sale.id, 2_000L, "credit", "Importe neto", now()),
            listOf(SaleReturnLineEntity("sale-discount-return-valid-line", "sale-discount-return-valid", first.id, first.productId, 500L, 2_000L, 2_500L, "restock"))
        )

        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(6_000L, dao.saleById(sale.id)!!.totalCents)
        assertEquals(6_000L, dao.saleById(sale.id)!!.balanceCents)
    }

    @Test
    fun purchaseReturnUsesOriginalHeaderDiscountWhenCalculatingSupplierCredit() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createProductWithOpeningStock(
            product(stock = 0L).copy(id = "product-2", sku = "SKU-2", name = "Segundo producto")
        )
        val purchase = PurchaseEntity("purchase-discount-return", null, 10_000L, 2_000L, 8_000L, 0L, 8_000L, "open", now(), currencyCode = "DOP")
        val first = PurchaseLineEntity("purchase-discount-return-line-1", purchase.id, "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L)
        val second = PurchaseLineEntity("purchase-discount-return-line-2", purchase.id, "product-2", "Segundo producto", 1_000L, 5_000L, 5_000L)
        dao.createPurchaseWithLines(purchase, listOf(first, second))

        val excessive = runCatching {
            dao.createPurchaseReturn(
                PurchaseReturnEntity("purchase-discount-return-too-much", purchase.id, 2_500L, "credit", "Importe bruto", now()),
                listOf(PurchaseReturnLineEntity("purchase-discount-return-too-much-line", "purchase-discount-return-too-much", first.id, first.productId, 500L, 2_500L))
            )
        }
        assertTrue("La devolución debe respetar el descuento original de la compra.", excessive.isFailure)

        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-discount-return-valid", purchase.id, 2_000L, "credit", "Importe neto", now()),
            listOf(PurchaseReturnLineEntity("purchase-discount-return-valid-line", "purchase-discount-return-valid", first.id, first.productId, 500L, 2_000L))
        )

        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(6_000L, dao.purchaseById(purchase.id)!!.totalCents)
        assertEquals(6_000L, dao.purchaseById(purchase.id)!!.balanceCents)
    }

    @Test
    fun consecutivePartialReturnsAllocateRoundedCentsWithoutExceedingOriginalNetTotal() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 2_000L).copy(costCents = 1L))
        val sale = SaleEntity("sale-rounding-return", null, 6L, 1L, 5L, 0L, 5L, "open", now(), currencyCode = "DOP")
        val saleLine = SaleLineEntity(
            "sale-rounding-line", sale.id, "product-1", "Producto de prueba",
            2_000L, 3L, 6L, 1L, true
        )
        dao.createSaleWithLines(sale, listOf(saleLine))
        dao.createSaleReturn(
            SaleReturnEntity("sale-rounding-return-1", sale.id, 3L, "credit", "Primera mitad", now()),
            listOf(SaleReturnLineEntity("sale-rounding-line-1", "sale-rounding-return-1", saleLine.id, "product-1", 1_000L, 3L, 1L, "restock"))
        )
        dao.createSaleReturn(
            SaleReturnEntity("sale-rounding-return-2", sale.id, 2L, "credit", "Segunda mitad", now()),
            listOf(SaleReturnLineEntity("sale-rounding-line-2", "sale-rounding-return-2", saleLine.id, "product-1", 1_000L, 2L, 1L, "restock"))
        )
        assertEquals(2_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.saleById(sale.id)!!.totalCents)

        dao.createProductWithOpeningStock(product(stock = 0L).copy(id = "product-2", sku = "SKU-2", name = "Producto de compra"))
        val purchase = PurchaseEntity("purchase-rounding-return", null, 6L, 1L, 5L, 0L, 5L, "open", now(), currencyCode = "DOP")
        val purchaseLine = PurchaseLineEntity(
            "purchase-rounding-line", purchase.id, "product-2", "Producto de compra",
            2_000L, 3L, 6L
        )
        dao.createPurchaseWithLines(purchase, listOf(purchaseLine))
        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-rounding-return-1", purchase.id, 3L, "credit", "Primera mitad", now()),
            listOf(PurchaseReturnLineEntity("purchase-rounding-line-1", "purchase-rounding-return-1", purchaseLine.id, "product-2", 1_000L, 3L))
        )
        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-rounding-return-2", purchase.id, 2L, "credit", "Segunda mitad", now()),
            listOf(PurchaseReturnLineEntity("purchase-rounding-line-2", "purchase-rounding-return-2", purchaseLine.id, "product-2", 1_000L, 2L))
        )
        assertEquals(0L, dao.findProduct("product-2")!!.stockMilliUnits)
        assertEquals(0L, dao.purchaseById(purchase.id)!!.totalCents)
    }

    @Test
    fun supplierRefundCannotExceedPaidAmountAndFailureRollsBackStockAndLedger() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-return-refund", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-return-line-refund", "purchase-return-refund", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        dao.registerSupplierPayment("purchase-return-refund", 2_500L, now(), "Pago parcial")

        val attempt = runCatching {
            dao.createPurchaseReturn(
                PurchaseReturnEntity("purchase-return-refund-1", "purchase-return-refund", 5_000L, "refund", "Reembolso excesivo", now()),
                listOf(PurchaseReturnLineEntity("purchase-return-refund-line-1", "purchase-return-refund-1", "purchase-return-line-refund", "product-1", 1_000L, 5_000L))
            )
        }

        assertTrue("No se puede reembolsar más dinero del pagado al proveedor.", attempt.isFailure)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(5_000L, dao.purchaseById("purchase-return-refund")!!.totalCents)
        assertEquals(2_500L, dao.purchaseById("purchase-return-refund")!!.paidCents)
        assertEquals(2_500L, dao.purchaseById("purchase-return-refund")!!.balanceCents)
        assertEquals(0, dao.purchaseReturnCount("purchase-return-refund"))
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "PURCHASE_RETURN" })
    }

    @Test
    fun supplierReturnCannotRemoveUnitsAlreadySoldOrAlterPayable() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-return-no-stock", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-return-no-stock-line", "purchase-return-no-stock", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        dao.adjustStock("product-1", -1_000L, "Unidades ya vendidas", now(), "test-adjustment-2269")

        val attempt = runCatching {
            dao.createPurchaseReturn(
                PurchaseReturnEntity("purchase-return-no-stock-1", "purchase-return-no-stock", 2_500L, "credit", "Intento sin existencias", now()),
                listOf(PurchaseReturnLineEntity("purchase-return-no-stock-line-1", "purchase-return-no-stock-1", "purchase-return-no-stock-line", "product-1", 500L, 2_500L))
            )
        }

        assertTrue("No se puede devolver al proveedor mercancía que ya no está en inventario.", attempt.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(5_000L, dao.purchaseById("purchase-return-no-stock")!!.totalCents)
        assertEquals(5_000L, dao.purchaseById("purchase-return-no-stock")!!.balanceCents)
        assertEquals(0, dao.purchaseReturnCount("purchase-return-no-stock"))
    }

    @Test
    fun purchaseWithReturnCannotBeCancelledAndEraseItsReturnHistory() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-return-cancel", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-return-line-cancel", "purchase-return-cancel", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-return-cancel-1", "purchase-return-cancel", 2_500L, "credit", "Devolución parcial", now()),
            listOf(PurchaseReturnLineEntity("purchase-return-cancel-line-1", "purchase-return-cancel-1", "purchase-return-line-cancel", "product-1", 500L, 2_500L))
        )

        val cancellation = runCatching { dao.cancelUnpaidPurchase("purchase-return-cancel", now()) }

        assertTrue(cancellation.isFailure)
        assertEquals(500L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(1, dao.purchaseReturnCount("purchase-return-cancel"))
        assertEquals("open", dao.purchaseById("purchase-return-cancel")!!.status)
    }

    @Test
    fun validSupplierReturnsReducePurchasesEvenWithoutDetailLines() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        val timestamp = now()
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-report-return", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-report-return-line", "purchase-report-return", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        dao.registerSupplierPayment("purchase-report-return", 5_000L, timestamp, "Pago completo")
        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-report-return-1", "purchase-report-return", 2_500L, "refund", "Reembolso parcial", timestamp),
            listOf(PurchaseReturnLineEntity("purchase-report-return-line-1", "purchase-report-return-1", "purchase-report-return-line", "product-1", 500L, 2_500L))
        )

        // A pending refund is not a cash-flow event. Preserve coverage for a
        // completed legacy refund whose payment method is not classified.
        val completedAt = now()
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "purchase-report-return-completed",
            purchaseId = "purchase-report-return",
            amountCents = 1_500L,
            settlement = "refund",
            reason = "Reembolso histórico sin clasificar",
            createdAt = completedAt,
            paymentMethod = "Cheque",
            refundStatus = "completed",
            refundCompletedAt = completedAt
        ))

        // Invalid legacy headers are ignored: zero amount or unsupported settlement.
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "purchase-report-return-zero",
            purchaseId = "purchase-report-return",
            amountCents = 0L,
            settlement = "refund",
            reason = "Registro incompleto sin importe",
            createdAt = timestamp
        ))
        dao.insertPurchaseReturn(PurchaseReturnEntity(
            id = "purchase-report-return-invalid-settlement",
            purchaseId = "purchase-report-return",
            amountCents = 900L,
            settlement = "voided",
            reason = "Estado no reconocido",
            createdAt = timestamp
        ))

        val report = dao.periodReport(monthStart(), nextMonthStart())

        assertEquals(1_000L, report.purchasesCents)
        assertEquals(
            "Las devoluciones válidas reducen compras aunque el histórico no tenga líneas; encabezados incompletos o con liquidación no reconocida se excluyen.",
            1_000L,
            dao.monthlyPurchaseTotals().single { it.month == timestamp.take(7) }.totalCents
        )
        assertEquals(5_000L, report.supplierPaymentsCents)
        assertEquals(4_000L, report.supplierRefundsCents)
        assertEquals(1_500L, report.unclassifiedSupplierRefundsCents)
        assertEquals(0L, report.cashSupplierRefundsCents)
        assertEquals(0L, com.gestiopro.app.domain.calculateNetCashFlowCents(
            report.cashCollectionsCents, report.cashRefundsCents, report.cashSupplierPaymentsCents,
            report.cashExpensesCents, report.cashSupplierRefundsCents
        ))
        val firstPage = dao.periodTransactionsPage(monthStart(), nextMonthStart(), 2, 0)
        val secondPage = dao.periodTransactionsPage(monthStart(), nextMonthStart(), 2, 2)
        val operations = firstPage + secondPage
        assertEquals(4, operations.size)
        assertTrue(operations.any { it.operationType == "Compra" })
        assertTrue(operations.any { it.operationType == "Pago a proveedor" })
        assertTrue(operations.any { it.operationType == "Devolución a proveedor" })
        assertEquals(0L, operations.first { it.operationType == "Devolución a proveedor" }.cashImpactCents)
    }

    @Test
    fun monthlyClosingRejectsMalformedOrBackdatedClosingTimestamp() = runBlocking {
        val month = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val monthKey = month.toString().take(7)
        val malformed = runCatching { dao.closePeriod(monthKey, "not-a-date") }
        val backdated = runCatching {
            dao.closePeriod(monthKey, month.plusDays(10).atTime(12, 0).toString())
        }
        val future = runCatching {
            dao.closePeriod(monthKey, LocalDate.now().plusDays(1).atTime(12, 0).toString())
        }

        assertTrue("El cierre debe rechazar una fecha inválida.", malformed.isFailure)
        assertTrue("El cierre no puede registrarse dentro del mismo período cerrado.", backdated.isFailure)
        assertTrue("El cierre no puede tener una fecha futura.", future.isFailure)
        assertEquals(null, dao.periodClosingForMonth(monthKey))
    }

    @Test
    fun periodReportCalculatesReceivablesAndPayablesAsOfPeriodEnd() = runBlocking {
        val periodStart = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val periodTimestamp = periodStart.plusDays(5).atTime(10, 0).toString()
        val nextPeriodStart = LocalDate.now().withDayOfMonth(1).toString()
        dao.createProductWithOpeningStock(product(stock = 10_000L))

        dao.createSaleWithLines(
            sale("sale-period-balance", 10_000L).copy(createdAt = periodTimestamp),
            listOf(saleLine("sale-period-balance"))
        )
        dao.registerPayment("sale-period-balance", 3_000L, periodTimestamp, "Abono del período")
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-period-balance", null, 8_000L, 0L, 8_000L, 0L, 8_000L, "open", periodTimestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-period-balance-line", "purchase-period-balance", "product-1", "Producto de prueba", 1_000L, 8_000L, 8_000L))
        )
        dao.registerSupplierPayment("purchase-period-balance", 2_000L, periodTimestamp, "Abono del período")

        dao.registerPayment("sale-period-balance", 7_000L, nextPeriodStart + "T09:00:00", "Abono posterior")
        dao.registerSupplierPayment("purchase-period-balance", 6_000L, nextPeriodStart + "T09:00:00", "Pago posterior")

        dao.createSaleWithLines(
            sale("sale-after-period", 10_000L),
            listOf(saleLine("sale-after-period"))
        )
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-after-period", null, 8_000L, 0L, 8_000L, 0L, 8_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-after-period-line", "purchase-after-period", "product-1", "Producto de prueba", 1_000L, 8_000L, 8_000L))
        )

        val report = dao.periodReport(periodStart.toString(), nextPeriodStart)

        assertEquals("El cierre debe excluir ventas posteriores al período.", 7_000L, report.receivablesCents)
        assertEquals("El cierre debe excluir compras posteriores al período.", 6_000L, report.payablesCents)

        val historicalRows = dao.periodTransactionsPage(periodStart.toString(), nextPeriodStart, 50, 0)
        val historicalSale = historicalRows.single { it.referenceId == "sale-period-balance" }
        val historicalPurchase = historicalRows.single { it.referenceId == "purchase-period-balance" }
        assertEquals("El historial debe mostrar el saldo de la venta al cierre del período.", 7_000L, historicalSale.balanceImpactCents)
        assertEquals("El historial debe mostrar el estado de la venta al cierre del período.", "partial", historicalSale.status)
        assertEquals("El historial debe mostrar el saldo de la compra al cierre del período.", 6_000L, historicalPurchase.balanceImpactCents)
        assertEquals("El historial debe mostrar el estado de la compra al cierre del período.", "partial", historicalPurchase.status)
    }

    @Test
    fun monthlySalesAndPurchaseTotalsAssignReturnsAndCancellationsToEventMonth() = runBlocking {
        val originalMonth = LocalDate.now().minusMonths(3).withDayOfMonth(1)
        val returnMonth = originalMonth.plusMonths(1)
        val cancellationMonth = originalMonth.plusMonths(2)
        val originalAt = originalMonth.plusDays(5).atTime(10, 0).toString()
        val returnAt = returnMonth.plusDays(5).atTime(10, 0).toString()
        val cancellationAt = cancellationMonth.plusDays(5).atTime(10, 0).toString()

        dao.createProductWithOpeningStock(product(stock = 2_000L))
        dao.createProductWithOpeningStock(
            product(stock = 1_000L).copy(id = "monthly-sale-cancel-product", sku = "MONTHLY-SALE-CANCEL")
        )
        dao.createProductWithOpeningStock(
            product(stock = 0L).copy(id = "monthly-purchase-cancel-product", sku = "MONTHLY-PURCHASE-CANCEL")
        )

        val returnedSale = sale("monthly-sale-return", 10_000L).copy(createdAt = originalAt)
        val returnedSaleLine = saleLine(returnedSale.id)
        dao.createSaleWithLines(returnedSale, listOf(returnedSaleLine))
        dao.createSaleReturn(
            SaleReturnEntity("monthly-sale-return-event", returnedSale.id, 5_000L, "credit", "Devolución en mes posterior", returnAt),
            listOf(SaleReturnLineEntity(
                "monthly-sale-return-line", "monthly-sale-return-event", returnedSaleLine.id,
                "product-1", 500L, 5_000L, 2_500L, "restock"
            ))
        )

        val returnedPurchase = PurchaseEntity(
            "monthly-purchase-return", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", originalAt
        , currencyCode = "DOP")
        val returnedPurchaseLine = PurchaseLineEntity(
            "monthly-purchase-return-line", returnedPurchase.id, "product-1", "Producto de prueba",
            1_000L, 10_000L, 10_000L
        )
        dao.createPurchaseWithLines(returnedPurchase, listOf(returnedPurchaseLine))
        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                "monthly-purchase-return-event", returnedPurchase.id, 5_000L,
                "credit", "Devolución al proveedor en mes posterior", returnAt
            ),
            listOf(PurchaseReturnLineEntity(
                "monthly-purchase-return-line-event", "monthly-purchase-return-event",
                returnedPurchaseLine.id, "product-1", 500L, 5_000L
            ))
        )

        val cancelledSaleId = "monthly-sale-cancel"
        val cancelledSaleLine = saleLine(cancelledSaleId).copy(
            productId = "monthly-sale-cancel-product",
            unitPriceCents = 7_000L,
            lineTotalCents = 7_000L
        )
        dao.createSaleWithLines(
            sale(cancelledSaleId, 7_000L).copy(createdAt = originalAt),
            listOf(cancelledSaleLine)
        )
        val cancelledPurchaseId = "monthly-purchase-cancel"
        dao.createPurchaseWithLines(
            PurchaseEntity(
                cancelledPurchaseId, null, 9_000L, 0L, 9_000L, 0L, 9_000L, "open", originalAt
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "monthly-purchase-cancel-line", cancelledPurchaseId,
                "monthly-purchase-cancel-product", "Producto compra anulada",
                1_000L, 9_000L, 9_000L
            ))
        )
        dao.cancelUnpaidSale(cancelledSaleId, cancellationAt)
        dao.cancelUnpaidPurchase(cancelledPurchaseId, cancellationAt)

        val salesByMonth = dao.monthlySalesTotals().associate { it.month to it.totalCents }
        val purchasesByMonth = dao.monthlyPurchaseTotals().associate { it.month to it.totalCents }
        val originalKey = originalMonth.toString().take(7)
        val returnKey = returnMonth.toString().take(7)
        val cancellationKey = cancellationMonth.toString().take(7)

        assertEquals(17_000L, salesByMonth[originalKey])
        assertEquals(-5_000L, salesByMonth[returnKey])
        assertEquals(-7_000L, salesByMonth[cancellationKey])
        assertEquals(19_000L, purchasesByMonth[originalKey])
        assertEquals(-5_000L, purchasesByMonth[returnKey])
        assertEquals(-9_000L, purchasesByMonth[cancellationKey])
    }

    @Test
    fun monthlyClosingSnapshotsNetSupplierReturnsAndRefundCashFlow() = runBlocking {
        val month = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val timestamp = month.plusDays(5).atTime(10, 0).toString()
        dao.createProductWithOpeningStock(product(stock = 0L).copy(costCurrencyCode = "DOP", priceCurrencyCode = "DOP"))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-closing-return", null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity("purchase-closing-return-line", "purchase-closing-return", "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        dao.registerSupplierPayment("purchase-closing-return", 5_000L, timestamp, "Pago completo", paymentMethod = "Efectivo")
        dao.createPurchaseReturn(
            PurchaseReturnEntity("purchase-closing-return-1", "purchase-closing-return", 2_500L, "refund", "Reembolso del proveedor", timestamp, "Efectivo"),
            listOf(PurchaseReturnLineEntity("purchase-closing-return-line-1", "purchase-closing-return-1", "purchase-closing-return-line", "product-1", 500L, 2_500L))
        )
        dao.completePurchaseRefund("purchase-closing-return-1", timestamp, "Efectivo")

        val closing = dao.closePeriod(month.toString().take(7), now())

        assertEquals(2_500L, closing.purchasesTotalCents)
        assertEquals(2_500L, closing.supplierRefundsCents)
        assertEquals(-2_500L, closing.netCashFlowCents)
        assertEquals("DOP", closing.currencyCode)
    }

    @Test
    fun expenseVoidedAfterOriginalMonthCloseKeepsOriginalAndDatedReversal() = runBlocking {
        val originalMonth = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val originalAt = originalMonth.plusDays(5).atTime(10, 0).toString()
        val cancellationAt = now()
        val originalMonthKey = originalMonth.format(DateTimeFormatter.ofPattern("yyyy-MM"))
        val originalStart = originalMonth.toString()
        val cancellationStart = LocalDate.now().withDayOfMonth(1).toString()
        val nextMonthStart = LocalDate.now().withDayOfMonth(1).plusMonths(1).toString()

        dao.recordExpense(ExpenseEntity(
            id = "expense-cross-period-void",
            category = "Transporte",
            description = "Gasto del mes anterior",
            amountCents = 2_500L,
            occurredAt = originalAt,
            paymentMethod = "Efectivo",
            note = "",
            createdAt = originalAt,
            currencyCode = "DOP"
        ))
        val closing = dao.closePeriod(originalMonthKey, cancellationAt)

        dao.voidExpense("expense-cross-period-void", "Anulación posterior", cancellationAt)

        assertEquals(2_500L, closing.expensesTotalCents)
        assertEquals("DOP", closing.currencyCode)
        assertEquals(2_500L, dao.periodReport(originalStart, cancellationStart).expensesCents)
        assertEquals(-2_500L, dao.periodReport(cancellationStart, nextMonthStart).expensesCents)
        val rows = dao.periodTransactionsPage(cancellationStart, nextMonthStart, 50, 0)
        assertTrue(rows.any {
            it.referenceId == "expense-cross-period-void" &&
                it.operationType.contains("anul", ignoreCase = true) &&
                it.occurredAt == cancellationAt
        })
    }

    @Test
    fun cashLedgerIncludesMovementsBeforeSelectedReportStartSinceLastOpening() = runBlocking {
        val openingDate = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val openingTimestamp = openingDate.plusDays(2).atTime(8, 0).toString()
        val cashPaymentAt = openingDate.plusDays(2).atTime(9, 0).toString()
        val reportStart = LocalDate.now().withDayOfMonth(1).toString()
        val reportEnd = LocalDate.now().plusDays(1).toString()

        dao.recordCashOpeningBalance(
            CashOpeningBalanceEntity(
                "cash-ledger-prior-opening", openingDate.toString(), 10_000L,
                "Apertura anterior al informe", openingTimestamp
            )
        )
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(
            sale("cash-ledger-prior-sale", 5_000L).copy(createdAt = openingTimestamp),
            listOf(
                saleLine("cash-ledger-prior-sale").copy(
                    unitPriceCents = 5_000L,
                    lineTotalCents = 5_000L
                )
            )
        )
        assertTrue(
            dao.registerPayment(
                "cash-ledger-prior-sale", 5_000L, cashPaymentAt,
                "Cobro anterior al inicio del informe", paymentMethod = "Efectivo"
            ) is PaymentValidation.Accepted
        )

        val report = dao.periodReport(reportStart, reportEnd)
        val ledgerRows = dao.periodTransactionsPage(
            report.cashOpeningBusinessDate!!, reportEnd, 100, 0
        ).filter { it.cashImpactCents != 0L }

        assertEquals(openingDate.toString(), report.cashOpeningBusinessDate)
        assertEquals(15_000L, report.cashAvailableCents)
        assertTrue(
            "El historial debe incluir el cobro posterior a la apertura aunque preceda al rango del informe.",
            ledgerRows.any { it.operationType == "Cobro" && it.cashImpactCents == 5_000L }
        )
        assertEquals(
            "La apertura más los movimientos visibles debe conciliar con el efectivo disponible.",
            report.cashAvailableCents,
            report.cashOpeningBalanceCents + ledgerRows.sumOf { it.cashImpactCents }
        )
    }

    @Test
    fun cashOpeningBalanceHistoryCalculatesPhysicalCashAvailable() = runBlocking {
        val date = monthStart()
        val bankAccountId = createTestBankAccount("bank-cash-opening-history")
        dao.recordCashOpeningBalance(
            CashOpeningBalanceEntity("cash-opening-1", date, 10_000L, "Apertura inicial", now())
        )
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        dao.createSaleWithLines(
            sale("cash-opening-sale", 5_000L).copy(currencyCode = "DOP"),
            listOf(saleLine("cash-opening-sale").copy(lineTotalCents = 5_000L, unitPriceCents = 5_000L))
        )
        assertTrue(dao.registerPayment(
            "cash-opening-sale", 5_000L, now(), "Cobro efectivo",
            externalReference = "cash-opening-cash-payment", paymentMethod = "Efectivo"
        ) is PaymentValidation.Accepted)

        dao.createSaleWithLines(
            sale("cash-opening-transfer-sale", 2_000L).copy(currencyCode = "DOP"),
            listOf(saleLine("cash-opening-transfer-sale").copy(lineTotalCents = 2_000L, unitPriceCents = 2_000L))
        )
        assertTrue(dao.registerPayment(
            "cash-opening-transfer-sale", 2_000L, now(), "Cobro transferencia",
            externalReference = "cash-opening-transfer-payment", paymentMethod = "Transferencia", bankAccountId = bankAccountId
        ) is PaymentValidation.Accepted)

        dao.recordExpense(ExpenseEntity(
            "cash-opening-expense", "Operativo", "Gasto efectivo", 1_000L,
            now(), "Efectivo", "", now(), currencyCode = "DOP"
        ))

        var report = dao.periodReport(monthStart(), nextMonthStart())
        assertTrue(report.cashOpeningConfigured)
        assertEquals(date, report.cashOpeningBusinessDate)
        assertEquals(10_000L, report.cashOpeningBalanceCents)
        assertEquals(5_000L, report.cashCollectionsCents)
        assertEquals(2_000L, report.nonCashCollectionsCents)
        assertEquals(1_000L, report.cashExpensesCents)
        assertEquals(14_000L, report.cashAvailableCents)

        val cashRows = dao.periodTransactionsPage(monthStart(), nextMonthStart(), 100, 0)
            .filter { it.cashImpactCents != 0L }
        assertEquals(4_000L, cashRows.sumOf { it.cashImpactCents })
        assertEquals(
            report.cashAvailableCents,
            report.cashOpeningBalanceCents + cashRows.sumOf { it.cashImpactCents }
        )

        dao.recordCashOpeningBalance(
            CashOpeningBalanceEntity("cash-opening-2", date, 15_000L, "Corrección de apertura", LocalDateTime.now().plusSeconds(1).toString())
        )
        report = dao.periodReport(monthStart(), nextMonthStart())
        assertEquals(15_000L, report.cashOpeningBalanceCents)
        assertEquals(19_000L, report.cashAvailableCents)
        assertEquals(
            report.cashAvailableCents,
            report.cashOpeningBalanceCents + cashRows.sumOf { it.cashImpactCents }
        )
        assertEquals(2, dao.cashOpeningBalancesForDate(date).size)
    }

    @Test
    fun expenseRejectsUnknownPaymentMethodWithoutPersisting() = runBlocking {
        val attempt = runCatching {
            dao.recordExpense(
                ExpenseEntity(
                    id = "expense-invalid-method",
                    category = "Operativo",
                    description = "Gasto con método inválido",
                    amountCents = 500L,
                    occurredAt = now(),
                    paymentMethod = "cash-ish",
                    note = "",
                    createdAt = now()
                )
            )
        }

        assertTrue("Un método de pago no reconocido debe rechazarse.", attempt.isFailure)
        assertTrue(dao.expensesBetween(monthStart(), nextMonthStart()).none {
            it.id == "expense-invalid-method"
        })
    }

    @Test
    fun voidedCashExpenseLedgerReconcilesWithCashAvailable() = runBlocking {
        val date = monthStart()
        val occurredAt = now()
        val voidedAt = LocalDateTime.parse(occurredAt).plusSeconds(1).toString()
        dao.recordCashOpeningBalance(
            CashOpeningBalanceEntity("void-expense-opening", date, 10_000L, "Apertura", occurredAt)
        )
        dao.recordExpense(ExpenseEntity(
            id = "void-cash-expense",
            category = "Transporte",
            description = "Gasto luego anulado",
            amountCents = 2_500L,
            occurredAt = occurredAt,
            paymentMethod = "Efectivo",
            note = "",
            createdAt = occurredAt
        ))
        dao.voidExpense("void-cash-expense", "Registro incorrecto", voidedAt)

        val report = dao.periodReport(monthStart(), nextMonthStart())
        val cashRows = dao.periodTransactionsPage(monthStart(), nextMonthStart(), 100, 0)
            .filter { it.cashImpactCents != 0L }

        assertEquals(0L, report.cashExpensesCents)
        assertEquals(10_000L, report.cashAvailableCents)
        assertEquals(0L, cashRows.sumOf { it.cashImpactCents })
        assertEquals(
            "La apertura más los movimientos del historial debe coincidir con el efectivo disponible.",
            report.cashAvailableCents,
            report.cashOpeningBalanceCents + cashRows.sumOf { it.cashImpactCents }
        )
    }

    @Test
    fun voidExpenseRejectsReversalDateBeforeOriginalExpenseDate() = runBlocking {
        val originalAt = LocalDate.now().atTime(12, 0).toString()
        val earlierReversalAt = LocalDate.now().minusDays(1).atTime(12, 0).toString()
        dao.recordExpense(ExpenseEntity(
            id = "expense-reversal-before-original",
            category = "Transporte",
            description = "Gasto con fecha original",
            amountCents = 2_500L,
            occurredAt = originalAt,
            paymentMethod = "Efectivo",
            note = "",
            createdAt = originalAt
        ))

        assertTrue(runCatching {
            dao.voidExpense(
                "expense-reversal-before-original",
                "Fecha de anulación inválida",
                earlierReversalAt
            )
        }.isFailure)
        assertTrue(
            dao.expensesBetween(monthStart(), nextMonthStart()).any {
                it.id == "expense-reversal-before-original" && it.voidedAt == null
            }
        )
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
        val report = dao.periodReport(monthStart(), nextMonthStart())
        assertEquals(0L, report.expensesCents)
        assertEquals(0L, report.cashExpensesCents)
    }

    @Test
    fun versionEightBackupMigratesAndRebuildsHistoricalNetSalesAndRefunds() {
        val context = isolatedTestContext()
        val databaseName = "gestiopro-migration-test.db"
        context.deleteDatabase(databaseName)

        val current = Room.databaseBuilder(
            context,
            GestionProDatabase::class.java,
            databaseName
        ).build()
        current.openHelper.writableDatabase
        current.close()

        val file = context.getDatabasePath(databaseName)
        val legacy = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            val month = LocalDate.now().minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM"))
            legacy.execSQL(
                """INSERT INTO products(id, sku, name, costCents, priceCents, stockMilliUnits, active, updatedAt, leadTimeDays, safetyStockDays)
                   VALUES('migration-product', 'MIG-1', 'Producto migración', 5000, 10000, 0, 1, ?, 7, 7)""",
                arrayOf<Any>(now())
            )
            legacy.execSQL(
                """INSERT INTO sales(id, customerId, subtotalCents, discountCents, totalCents, paidCents, balanceCents, status, createdAt, dueAt)
                   VALUES(?, NULL, 10000, 0, 5000, 5000, 0, 'paid', ?, NULL)""",
                arrayOf<Any>("migration-sale", "$month-10T10:00:00")
            )
            legacy.execSQL(
                """INSERT INTO suppliers(id, name, document, phone, address, createdAt, active)
                   VALUES('migration-supplier', 'Proveedor migración', NULL, '', '', ?, 1)""",
                arrayOf<Any>("$month-11T10:00:00")
            )
            legacy.execSQL(
                """INSERT INTO purchases(id, supplierId, subtotalCents, discountCents, totalCents, paidCents, balanceCents, status, createdAt, dueAt)
                   VALUES('migration-purchase', 'migration-supplier', 5000, 0, 5000, 1000, 4000, 'partial', ?, NULL)""",
                arrayOf<Any>("$month-12T10:00:00")
            )
            legacy.execSQL(
                """INSERT INTO purchase_lines(id, purchaseId, productId, description, quantityMilliUnits, unitCostCents, lineTotalCents)
                   VALUES('migration-purchase-line', 'migration-purchase', 'migration-product', 'Producto migración', 1000, 5000, 5000)"""
            )
            legacy.execSQL(
                """INSERT INTO supplier_payments(id, purchaseId, amountCents, paidAt, note, externalReference)
                   VALUES('migration-supplier-payment', 'migration-purchase', 1000, ?, 'Pago migración', NULL)""",
                arrayOf<Any>("$month-13T10:00:00")
            )
            legacy.execSQL(
                """INSERT INTO sale_lines(id, saleId, productId, description, quantityMilliUnits, unitPriceCents, lineTotalCents, unitCostCents, costSnapshotKnown)
                   VALUES('migration-line', 'migration-sale', 'migration-product', 'Producto migración', 1000, 10000, 10000, 5000, 1)"""
            )
            legacy.execSQL(
                """INSERT INTO sales_returns(id, saleId, amountCents, settlement, reason, createdAt)
                   VALUES('migration-return', 'migration-sale', 5000, 'refund', 'Prueba', ?)""",
                arrayOf<Any>("$month-20T10:00:00")
            )
            legacy.execSQL(
                """INSERT INTO sale_return_lines(id, returnId, saleLineId, productId, quantityMilliUnits, amountCents, costCents, condition)
                   VALUES('migration-return-line', 'migration-return', 'migration-line', 'migration-product', 500, 5000, 2500, 'restock')"""
            )
            legacy.execSQL(
                """INSERT INTO period_closings(
                    id, month, salesTotalCents, collectionsCents, receivablesCents,
                    purchasesTotalCents, supplierPaymentsCents, payablesCents,
                    grossProfitCents, expensesTotalCents, netCashFlowCents, closedAt, profitReliable
                ) VALUES('migration-closing', ?, 5000, 10000, 0, 0, 0, 0, 0, 1000, 9000, ?, 0)""",
                arrayOf<Any>(month, now())
            )

            legacy.execSQL("ALTER TABLE period_closings RENAME TO period_closings_current")
            legacy.execSQL("""
                CREATE TABLE period_closings (
                    id TEXT NOT NULL, month TEXT NOT NULL, salesTotalCents INTEGER NOT NULL,
                    collectionsCents INTEGER NOT NULL, receivablesCents INTEGER NOT NULL,
                    purchasesTotalCents INTEGER NOT NULL, supplierPaymentsCents INTEGER NOT NULL,
                    payablesCents INTEGER NOT NULL, grossProfitCents INTEGER NOT NULL,
                    expensesTotalCents INTEGER NOT NULL DEFAULT 0,
                    netCashFlowCents INTEGER NOT NULL DEFAULT 0,
                    closedAt TEXT NOT NULL, profitReliable INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(id)
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO period_closings(
                    id, month, salesTotalCents, collectionsCents, receivablesCents,
                    purchasesTotalCents, supplierPaymentsCents, payablesCents,
                    grossProfitCents, expensesTotalCents, netCashFlowCents, closedAt, profitReliable
                )
                SELECT id, month, salesTotalCents, collectionsCents, receivablesCents,
                    purchasesTotalCents, supplierPaymentsCents, payablesCents,
                    grossProfitCents, expensesTotalCents, netCashFlowCents, closedAt, profitReliable
                FROM period_closings_current
            """.trimIndent())
            legacy.execSQL("DROP TABLE period_closings_current")
            legacy.execSQL("CREATE UNIQUE INDEX index_period_closings_month ON period_closings(month)")

            // Disable FK enforcement while rebuilding legacy tables; it is restored
            // by Room when the v8 fixture is reopened for the migration.
            legacy.execSQL("PRAGMA foreign_keys = OFF")
            legacy.execSQL("ALTER TABLE expenses RENAME TO expenses_current")
            legacy.execSQL("""
                CREATE TABLE expenses (
                    id TEXT NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL,
                    amountCents INTEGER NOT NULL, occurredAt TEXT NOT NULL,
                    paymentMethod TEXT NOT NULL, note TEXT NOT NULL, createdAt TEXT NOT NULL,
                    PRIMARY KEY(id)
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO expenses(id, category, description, amountCents, occurredAt, paymentMethod, note, createdAt)
                SELECT id, category, description, amountCents, occurredAt, paymentMethod, note, createdAt
                FROM expenses_current
            """.trimIndent())
            legacy.execSQL("DROP TABLE expenses_current")
            legacy.execSQL("CREATE INDEX index_expenses_occurredAt ON expenses(occurredAt)")
            legacy.execSQL("CREATE INDEX index_expenses_category ON expenses(category)")
            legacy.execSQL("""
                CREATE TABLE products_v8 (
                    id TEXT NOT NULL, sku TEXT NOT NULL, name TEXT NOT NULL,
                    costCents INTEGER NOT NULL, priceCents INTEGER NOT NULL,
                    stockMilliUnits INTEGER NOT NULL, active INTEGER NOT NULL,
                    updatedAt TEXT NOT NULL, PRIMARY KEY(id)
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO products_v8(id, sku, name, costCents, priceCents, stockMilliUnits, active, updatedAt)
                SELECT id, sku, name, costCents, priceCents, stockMilliUnits, active, updatedAt FROM products
            """.trimIndent())
            legacy.execSQL("DROP TABLE products")
            legacy.execSQL("ALTER TABLE products_v8 RENAME TO products")
            legacy.execSQL("CREATE UNIQUE INDEX index_products_sku ON products(sku)")
            // Rewind every table/column introduced after schema v8. The test must
            // exercise a genuine v8 -> current migration, not a v25 database with
            // only three tables partially downgraded.
            legacy.execSQL("DROP TABLE IF EXISTS purchase_return_lines")
            legacy.execSQL("DROP TABLE IF EXISTS purchase_returns")
            legacy.execSQL("DROP TABLE IF EXISTS customer_opening_balance_payments")
            legacy.execSQL("DROP TABLE IF EXISTS supplier_opening_balance_payments")
            legacy.execSQL("DROP TABLE IF EXISTS bank_opening_balances")
            legacy.execSQL("DROP TABLE IF EXISTS cash_opening_balances")
            legacy.execSQL("DROP TABLE IF EXISTS production_consumptions")
            legacy.execSQL("DROP TABLE IF EXISTS production_batches")

            legacy.execSQL("""
                CREATE TABLE customers_v8 (
                    id TEXT NOT NULL, name TEXT NOT NULL, document TEXT, phone TEXT NOT NULL,
                    address TEXT NOT NULL, createdAt TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1,
                    PRIMARY KEY(id)
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO customers_v8(id, name, document, phone, address, createdAt, active)
                SELECT id, name, document, phone, address, createdAt, active FROM customers
            """.trimIndent())
            legacy.execSQL("DROP TABLE customers")
            legacy.execSQL("ALTER TABLE customers_v8 RENAME TO customers")
            legacy.execSQL("CREATE UNIQUE INDEX index_customers_document ON customers(document)")

            legacy.execSQL("""
                CREATE TABLE suppliers_v8 (
                    id TEXT NOT NULL, name TEXT NOT NULL, document TEXT, phone TEXT NOT NULL,
                    address TEXT NOT NULL, createdAt TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1,
                    PRIMARY KEY(id)
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO suppliers_v8(id, name, document, phone, address, createdAt, active)
                SELECT id, name, document, phone, address, createdAt, active FROM suppliers
            """.trimIndent())
            legacy.execSQL("DROP TABLE suppliers")
            legacy.execSQL("ALTER TABLE suppliers_v8 RENAME TO suppliers")
            legacy.execSQL("CREATE UNIQUE INDEX index_suppliers_document ON suppliers(document)")

            legacy.execSQL("""
                CREATE TABLE stock_movements_v8 (
                    id TEXT NOT NULL, productId TEXT NOT NULL, movementType TEXT NOT NULL,
                    direction TEXT NOT NULL, quantityMilliUnits INTEGER NOT NULL,
                    balanceBeforeMilliUnits INTEGER NOT NULL, balanceAfterMilliUnits INTEGER NOT NULL,
                    reference TEXT NOT NULL, sourceId TEXT, createdAt TEXT NOT NULL,
                    PRIMARY KEY(id), FOREIGN KEY(productId) REFERENCES products(id)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO stock_movements_v8(
                    id, productId, movementType, direction, quantityMilliUnits,
                    balanceBeforeMilliUnits, balanceAfterMilliUnits, reference, sourceId, createdAt
                )
                SELECT id, productId, movementType, direction, quantityMilliUnits,
                    balanceBeforeMilliUnits, balanceAfterMilliUnits, reference, sourceId, createdAt
                FROM stock_movements
            """.trimIndent())
            legacy.execSQL("DROP TABLE stock_movements")
            legacy.execSQL("ALTER TABLE stock_movements_v8 RENAME TO stock_movements")
            legacy.execSQL("CREATE INDEX index_stock_movements_productId ON stock_movements(productId)")
            legacy.execSQL("CREATE INDEX index_stock_movements_createdAt ON stock_movements(createdAt)")
            legacy.execSQL("CREATE INDEX index_stock_movements_sourceId ON stock_movements(sourceId)")

            legacy.execSQL("""
                CREATE TABLE payments_v8 (
                    id TEXT NOT NULL, saleId TEXT NOT NULL, amountCents INTEGER NOT NULL,
                    paidAt TEXT NOT NULL, note TEXT NOT NULL, externalReference TEXT,
                    PRIMARY KEY(id), FOREIGN KEY(saleId) REFERENCES sales(id)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO payments_v8(id, saleId, amountCents, paidAt, note, externalReference)
                SELECT id, saleId, amountCents, paidAt, note, externalReference FROM payments
            """.trimIndent())
            legacy.execSQL("DROP TABLE payments")
            legacy.execSQL("ALTER TABLE payments_v8 RENAME TO payments")
            legacy.execSQL("CREATE INDEX index_payments_saleId ON payments(saleId)")
            legacy.execSQL("CREATE INDEX index_payments_paidAt ON payments(paidAt)")
            legacy.execSQL("CREATE UNIQUE INDEX index_payments_externalReference ON payments(externalReference)")

            legacy.execSQL("""
                CREATE TABLE supplier_payments_v8 (
                    id TEXT NOT NULL, purchaseId TEXT NOT NULL, amountCents INTEGER NOT NULL,
                    paidAt TEXT NOT NULL, note TEXT NOT NULL, externalReference TEXT,
                    PRIMARY KEY(id), FOREIGN KEY(purchaseId) REFERENCES purchases(id)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO supplier_payments_v8(id, purchaseId, amountCents, paidAt, note, externalReference)
                SELECT id, purchaseId, amountCents, paidAt, note, externalReference FROM supplier_payments
            """.trimIndent())
            legacy.execSQL("DROP TABLE supplier_payments")
            legacy.execSQL("ALTER TABLE supplier_payments_v8 RENAME TO supplier_payments")
            legacy.execSQL("CREATE INDEX index_supplier_payments_purchaseId ON supplier_payments(purchaseId)")
            legacy.execSQL("CREATE INDEX index_supplier_payments_paidAt ON supplier_payments(paidAt)")
            legacy.execSQL("CREATE UNIQUE INDEX index_supplier_payments_externalReference ON supplier_payments(externalReference)")

            legacy.execSQL("""
                CREATE TABLE sales_returns_v8 (
                    id TEXT NOT NULL, saleId TEXT NOT NULL, amountCents INTEGER NOT NULL,
                    settlement TEXT NOT NULL, reason TEXT NOT NULL, createdAt TEXT NOT NULL,
                    PRIMARY KEY(id), FOREIGN KEY(saleId) REFERENCES sales(id)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO sales_returns_v8(id, saleId, amountCents, settlement, reason, createdAt)
                SELECT id, saleId, amountCents, settlement, reason, createdAt FROM sales_returns
            """.trimIndent())
            legacy.execSQL("DROP TABLE sales_returns")
            legacy.execSQL("ALTER TABLE sales_returns_v8 RENAME TO sales_returns")
            legacy.execSQL("CREATE INDEX index_sales_returns_saleId ON sales_returns(saleId)")
            legacy.execSQL("CREATE INDEX index_sales_returns_createdAt ON sales_returns(createdAt)")

            // The database was created from the current schema before being rewound to v8.
            // Remove columns and indexes introduced after v8 so the fixture follows
            // the same sequential migration path as a genuine legacy backup.
            legacy.execSQL("DROP INDEX IF EXISTS index_products_supplierId")
            legacy.execSQL("ALTER TABLE module_feature_settings DROP COLUMN agendaMode")
            legacy.execSQL("PRAGMA user_version = 8")
        } finally {
            legacy.close()
        }

        GestionProDatabase.migrateBackupFile(context, databaseName)

        val migrated = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            migrated.rawQuery("PRAGMA user_version", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(46, cursor.getInt(0))
            }
            migrated.rawQuery(
                "SELECT totalCents, paidCents, balanceCents, status FROM purchases WHERE id = 'migration-purchase'",
                null
            ).use { cursor ->
                assertTrue("La compra histórica debe conservarse tras migrar.", cursor.moveToFirst())
                assertEquals(5_000L, cursor.getLong(0))
                assertEquals(1_000L, cursor.getLong(1))
                assertEquals(4_000L, cursor.getLong(2))
                assertEquals("partial", cursor.getString(3))
            }
            migrated.rawQuery("SELECT COUNT(*) FROM purchase_lines WHERE purchaseId = 'migration-purchase'", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            migrated.rawQuery("SELECT COUNT(*) FROM supplier_payments WHERE purchaseId = 'migration-purchase'", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            migrated.rawQuery(
                "SELECT salesTotalCents, refundsTotalCents, netCashFlowCents, grossProfitCents, profitReliable FROM period_closings WHERE id = 'migration-closing'",
                null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(5_000L, cursor.getLong(0))
                assertEquals(5_000L, cursor.getLong(1))
                assertEquals(4_000L, cursor.getLong(2))
                assertEquals(2_500L, cursor.getLong(3))
                assertEquals(1, cursor.getInt(4))
            }
            migrated.rawQuery("PRAGMA table_info(period_closings)", null).use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertTrue("El cierre debe conservar el campo de reembolsos de proveedores.", columns.contains("supplierRefundsCents"))
            }
            migrated.rawQuery("SELECT paymentMethod FROM sales_returns WHERE id = 'migration-return'", null).use { cursor ->
                assertTrue("La devolución histórica debe conservarse.", cursor.moveToFirst())
                assertEquals("Sin clasificar", cursor.getString(0))
            }
            migrated.rawQuery("PRAGMA table_info(cash_opening_balances)", null).use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertTrue("La migración debe crear la tabla de aperturas de caja.", columns.containsAll(
                    setOf("businessDate", "amountCents", "note", "createdAt")
                ))
            }
            migrated.rawQuery("PRAGMA table_info(purchase_returns)", null).use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertTrue("La migración debe añadir el método de reembolso del proveedor.", columns.contains("paymentMethod"))
            }
            migrated.rawQuery(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN ('purchase_returns', 'purchase_return_lines')",
                null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Las tablas de devoluciones deben crearse durante la migración.", 2, cursor.getInt(0))
            }
            migrated.rawQuery("PRAGMA table_info(expenses)", null).use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertTrue(columns.containsAll(setOf("voidedAt", "voidReason")))
            migrated.rawQuery("PRAGMA table_info(products)", null).use { cursor ->
                val columns = mutableSetOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(cursor.getColumnIndexOrThrow("name"))
                assertTrue(columns.containsAll(setOf("leadTimeDays", "safetyStockDays")))
            }
            }
        } finally {
            migrated.close()
            context.deleteDatabase(databaseName)
        }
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

    @Test
    fun crossPeriodSaleAndSupplierRefundsReconcileCashAndOpenBalances() = runBlocking {
        val closedMonthDate = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val closedMonth = closedMonthDate.toString().take(7)
        val originalAt = closedMonthDate.plusDays(5).atTime(10, 0).toString()
        val currentDate = LocalDate.now().withDayOfMonth(1)
        val currentStart = currentDate.toString()
        val nextMonthStart = currentDate.plusMonths(1).toString()
        val openingAt = now()

        dao.createProductWithOpeningStock(product(stock = 2_000L).copy(costCurrencyCode = "DOP", priceCurrencyCode = "DOP"))
        dao.createSaleWithLines(
            sale("cross-period-cash-sale", 10_000L).copy(createdAt = originalAt, currencyCode = "DOP"),
            listOf(saleLine("cross-period-cash-sale"))
        )
        assertTrue(
            dao.registerPayment(
                "cross-period-cash-sale", 10_000L, originalAt, "Cobro original",
                paymentMethod = "Efectivo"
            ) is PaymentValidation.Accepted
        )
        dao.createPurchaseWithLines(
            PurchaseEntity(
                "cross-period-cash-purchase", null, 8_000L, 0L, 8_000L,
                0L, 8_000L, "open", originalAt, currencyCode = "DOP"
            ),
            listOf(PurchaseLineEntity(
                "cross-period-cash-purchase-line", "cross-period-cash-purchase",
                "product-1", "Producto de prueba", 1_000L, 8_000L, 8_000L
            ))
        )
        assertTrue(
            dao.registerSupplierPayment(
                "cross-period-cash-purchase", 8_000L, originalAt, "Pago original",
                paymentMethod = "Efectivo"
            ) is PaymentValidation.Accepted
        )
        dao.closePeriod(closedMonth, openingAt)

        dao.recordCashOpeningBalance(
            CashOpeningBalanceEntity(
                "cross-period-cash-opening", currentStart, 100_000L,
                "Apertura del período de devoluciones", openingAt
            )
        )
        dao.createSaleReturn(
            SaleReturnEntity(
                "cross-period-sale-refund", "cross-period-cash-sale", 5_000L,
                "refund", "Reembolso parcial en efectivo", now(), "Efectivo"
            ),
            listOf(SaleReturnLineEntity(
                "cross-period-sale-refund-line", "cross-period-sale-refund",
                "line-cross-period-cash-sale", "product-1", 500L, 5_000L, 2_500L, "damaged"
            ))
        )
        dao.completeSaleRefund("cross-period-sale-refund", now(), "Efectivo")
        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                "cross-period-supplier-refund", "cross-period-cash-purchase", 4_000L,
                "refund", "Reembolso parcial del proveedor", now(), "Efectivo"
            ),
            listOf(PurchaseReturnLineEntity(
                "cross-period-supplier-refund-line", "cross-period-supplier-refund",
                "cross-period-cash-purchase-line", "product-1", 500L, 4_000L
            ))
        )
        dao.completePurchaseRefund("cross-period-supplier-refund", now(), "Efectivo")

        val originalReport = dao.periodReport(closedMonthDate.toString(), currentStart)
        val currentReport = dao.periodReport(currentStart, nextMonthStart)
        val currentRows = dao.periodTransactionsPage(currentStart, nextMonthStart, 100, 0)
            .filter { it.cashImpactCents != 0L }

        assertEquals("El mes cerrado conserva su cobro efectivo original.", 10_000L, originalReport.cashCollectionsCents)
        assertEquals("El mes cerrado conserva su pago efectivo original.", 8_000L, originalReport.cashSupplierPaymentsCents)
        assertEquals(5_000L, currentReport.cashRefundsCents)
        assertEquals(4_000L, currentReport.cashSupplierRefundsCents)
        assertEquals(0L, currentReport.receivablesCents)
        assertEquals(0L, currentReport.payablesCents)
        assertEquals(-5_000L, currentRows.single { it.referenceId == "cross-period-sale-refund" }.cashImpactCents)
        assertEquals(4_000L, currentRows.single { it.referenceId == "cross-period-supplier-refund" }.cashImpactCents)
        assertEquals(
            "El saldo físico debe conciliar con las devoluciones del período.",
            99_000L,
            currentReport.cashAvailableCents
        )
        assertEquals(
            currentReport.cashAvailableCents,
            currentReport.cashOpeningBalanceCents + currentRows.sumOf { it.cashImpactCents }
        )
        assertEquals(1_500L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun cancellationInOpenMonthDoesNotRewritePreviousClosedPeriodSnapshot() = runBlocking {
        val closedMonthDate = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val closedMonth = closedMonthDate.toString().take(7)
        val originalAt = closedMonthDate.plusDays(5).atTime(10, 0).toString()
        val currentStart = LocalDate.now().withDayOfMonth(1).toString()
        val nextMonthStart = LocalDate.now().withDayOfMonth(1).plusMonths(1).toString()
        val cancellationAt = now()

        dao.createProductWithOpeningStock(product(stock = 2_000L).copy(costCurrencyCode = "DOP", priceCurrencyCode = "DOP"))
        dao.createSaleWithLines(
            sale("sale-after-period-close", 10_000L).copy(createdAt = originalAt, currencyCode = "DOP"),
            listOf(saleLine("sale-after-period-close"))
        )

        val closing = dao.closePeriod(closedMonth, cancellationAt)
        assertEquals(10_000L, closing.salesTotalCents)
        assertEquals(5_000L, closing.grossProfitCents)

        dao.cancelUnpaidSale("sale-after-period-close", cancellationAt)

        val persistedClosing = dao.periodClosingForMonth(closedMonth)!!
        val originalReport = dao.periodReport(closedMonthDate.toString(), currentStart)
        val cancellationReport = dao.periodReport(currentStart, nextMonthStart)
        val cancellationProfit = dao.periodProfit(currentStart, nextMonthStart)

        assertEquals("El cierre histórico debe permanecer inmutable.", closing, persistedClosing)
        assertEquals("La venta debe permanecer atribuida al mes cerrado.", 10_000L, originalReport.salesCents)
        assertEquals("La anulación debe afectar el mes abierto.", -10_000L, cancellationReport.salesCents)
        assertEquals("La reversión del costo debe afectar el mes de anulación.", -5_000L, cancellationProfit.grossProfitCents)
    }

    @Test
    fun malformedTransactionDatesAreRejectedWithoutChangingFinancialData() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-invalid-date", 10_000L), listOf(saleLine("sale-invalid-date")))

        val invalidPayment = runCatching {
            dao.registerPayment("sale-invalid-date", 2_000L, "mañana", "Fecha inválida")
        }
        val invalidExpense = runCatching {
            dao.recordExpense(ExpenseEntity(
                id = "expense-invalid-date",
                category = "Transporte",
                description = "Fecha inválida",
                amountCents = 500L,
                occurredAt = "ayer",
                paymentMethod = "Efectivo",
                note = "",
                createdAt = now()
            ))
        }

        assertTrue("No debe aceptarse una fecha inválida para un cobro.", invalidPayment.isFailure)
        assertTrue("No debe aceptarse una fecha inválida para un gasto.", invalidExpense.isFailure)
        assertEquals(0L, dao.saleById("sale-invalid-date")!!.paidCents)
        assertTrue(dao.expensesBetween(monthStart(), nextMonthStart()).isEmpty())
    }

    @Test
    fun duplicateSaleLinesForSameProductCannotBypassAggregatedStockValidation() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val sale = SaleEntity(
            "sale-duplicate-product-lines", null, 12_000L, 0L, 12_000L,
            0L, 12_000L, "open", now()
        , currencyCode = "DOP")
        val lines = listOf(
            SaleLineEntity(
                "sale-duplicate-product-line-1", sale.id, "product-1",
                "Producto de prueba", 600L, 10_000L, 6_000L, 5_000L, true
            ),
            SaleLineEntity(
                "sale-duplicate-product-line-2", sale.id, "product-1",
                "Producto de prueba", 600L, 10_000L, 6_000L, 5_000L, true
            )
        )

        val attempt = runCatching { dao.createSaleWithLines(sale, lines) }

        assertTrue("Las dos líneas suman más existencias de las disponibles.", attempt.isFailure)
        assertTrue(attempt.exceptionOrNull()?.message.orEmpty().contains("Existencia insuficiente"))
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertTrue(dao.saleById(sale.id) == null)
        assertTrue(dao.saleLinesForSale(sale.id).isEmpty())
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "SALE" })
    }

    @Test
    fun failedMultiProductSaleRollsBackEveryEarlierStockMutation() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createProductWithOpeningStock(
            product(stock = 0L).copy(id = "product-2", sku = "SKU-2", name = "Sin existencias")
        )
        val sale = SaleEntity("sale-atomic-failure", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", now())
        val lines = listOf(
            SaleLineEntity("sale-atomic-line-1", sale.id, "product-1", "Producto de prueba", 500L, 10_000L, 5_000L, 5_000L, true),
            SaleLineEntity("sale-atomic-line-2", sale.id, "product-2", "Sin existencias", 500L, 10_000L, 5_000L, 5_000L, true)
        )

        val attempt = runCatching { dao.createSaleWithLines(sale, lines) }

        assertTrue("La venta debe fallar por falta de stock en el segundo producto.", attempt.isFailure)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.findProduct("product-2")!!.stockMilliUnits)
        assertTrue(dao.saleById(sale.id) == null)
        assertTrue(dao.saleLinesForSale(sale.id).isEmpty())
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "SALE" })
    }

    @Test
    fun failedMultiProductPurchaseRollsBackEarlierStockAndCostChanges() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createProductWithOpeningStock(
            product(stock = 0L).copy(id = "product-2", sku = "SKU-2", name = "Producto archivado", active = false)
        )
        val purchase = PurchaseEntity(
            "purchase-atomic-failure", null, 10_000L, 0L, 10_000L,
            0L, 10_000L, "open", now()
        )
        val lines = listOf(
            PurchaseLineEntity("purchase-atomic-line-1", purchase.id, "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L),
            PurchaseLineEntity("purchase-atomic-line-2", purchase.id, "product-2", "Producto archivado", 1_000L, 5_000L, 5_000L)
        )

        val attempt = runCatching { dao.createPurchaseWithLines(purchase, lines) }

        assertTrue("La compra debe fallar al encontrar un producto archivado.", attempt.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(5_000L, dao.findProduct("product-1")!!.costCents)
        assertTrue(dao.purchaseById(purchase.id) == null)
        assertTrue(dao.purchaseLinesForPurchase(purchase.id).isEmpty())
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "PURCHASE" })
    }

    @Test
    fun failedInitialPaymentRollsBackSaleAndInventory() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.insertCustomer(CustomerEntity("customer-atomic", "Cliente prueba", null, "", "", now()))
        val saleId = "sale-initial-payment-atomic"
        val attempt = runCatching {
            dao.createSaleWithInitialPayment(
                sale(saleId, 10_000L).copy(customerId = "customer-atomic"),
                listOf(saleLine(saleId)),
                initialPaymentCents = 2_500L,
                paidAt = "fecha-invalida"
            )
        }

        assertTrue("El pago inicial con fecha inválida debe hacer fallar toda la operación.", attempt.isFailure)
        assertTrue(dao.saleById(saleId) == null)
        assertTrue(dao.saleLinesForSale(saleId).isEmpty())
        assertTrue(dao.paymentHistoryForSale(saleId).isEmpty())
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "SALE" })
    }

    @Test
    fun invalidSecondLineInSaleReturnLeavesAllProductsAndLedgerUnchanged() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createProductWithOpeningStock(
            product(stock = 1_000L).copy(id = "product-2", sku = "SKU-2", name = "Segundo producto")
        )
        val saleId = "sale-return-atomic-multi"
        val first = saleLine(saleId)
        val second = SaleLineEntity(
            "line-sale-return-atomic-multi-2", saleId, "product-2", "Segundo producto",
            1_000L, 10_000L, 10_000L, 5_000L, true
        )
        dao.createSaleWithLines(
            SaleEntity(saleId, null, 20_000L, 0L, 20_000L, 0L, 20_000L, "open", now(), currencyCode = "DOP"),
            listOf(first, second)
        )

        val attempt = runCatching {
            dao.createSaleReturn(
                SaleReturnEntity(
                    "sale-return-atomic-invalid", saleId, 10_000L,
                    "credit", "Devolución con segunda línea inválida", now()
                ),
                listOf(
                    SaleReturnLineEntity(
                        "sale-return-atomic-valid-line", "sale-return-atomic-invalid",
                        first.id, "product-1", 500L, 5_000L, 2_500L, "restock"
                    ),
                    SaleReturnLineEntity(
                        "sale-return-atomic-invalid-line", "sale-return-atomic-invalid",
                        second.id, "product-2", 1_500L, 5_000L, 7_500L, "restock"
                    )
                )
            )
        }

        assertTrue("Una línea inválida debe cancelar toda la devolución.", attempt.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.findProduct("product-2")!!.stockMilliUnits)
        assertEquals(20_000L, dao.saleById(saleId)!!.totalCents)
        assertEquals(20_000L, dao.saleById(saleId)!!.balanceCents)
        assertEquals(0, dao.saleReturnCount(saleId))
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "SALE_RETURN" })
        assertTrue(dao.stockMovementsForProduct("product-2").none { it.movementType == "SALE_RETURN" })
    }

    @Test
    fun supplierReturnStockFailureRollsBackEarlierProductAndLedgerChanges() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createProductWithOpeningStock(
            product(stock = 0L).copy(id = "product-2", sku = "SKU-2", name = "Segundo producto")
        )
        val purchaseId = "purchase-return-stock-rollback"
        dao.createPurchaseWithLines(
            PurchaseEntity(
                purchaseId, null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", timestamp
            , currencyCode = "DOP"),
            listOf(
                PurchaseLineEntity(
                    "purchase-return-stock-line-1", purchaseId, "product-1",
                    "Producto de prueba", 1_000L, 5_000L, 5_000L
                ),
                PurchaseLineEntity(
                    "purchase-return-stock-line-2", purchaseId, "product-2",
                    "Segundo producto", 1_000L, 5_000L, 5_000L
                )
            )
        )
        // The first product can be returned, but the second has no remaining stock.
        dao.adjustStock("product-2", -1_000L, "Consumo previo de prueba", timestamp, "supplier-return-deplete-second")

        val attempt = runCatching {
            dao.createPurchaseReturn(
                PurchaseReturnEntity(
                    "supplier-return-stock-rollback", purchaseId, 5_000L,
                    "credit", "Prueba de reversión atómica", timestamp
                ),
                listOf(
                    PurchaseReturnLineEntity(
                        "supplier-return-stock-line-1", "supplier-return-stock-rollback",
                        "purchase-return-stock-line-1", "product-1", 500L, 2_500L
                    ),
                    PurchaseReturnLineEntity(
                        "supplier-return-stock-line-2", "supplier-return-stock-rollback",
                        "purchase-return-stock-line-2", "product-2", 500L, 2_500L
                    )
                )
            )
        }

        assertTrue("La devolución debe fallar porque el segundo producto no tiene existencias.", attempt.isFailure)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.findProduct("product-2")!!.stockMilliUnits)
        assertEquals(10_000L, dao.purchaseById(purchaseId)!!.totalCents)
        assertEquals(10_000L, dao.purchaseById(purchaseId)!!.balanceCents)
        assertEquals(0, dao.purchaseReturnCount(purchaseId))
        assertTrue(dao.stockMovementsForProduct("product-1").none {
            it.movementType == "PURCHASE_RETURN" && it.sourceId == "supplier-return-stock-rollback"
        })
        assertTrue(dao.stockMovementsForProduct("product-2").none {
            it.movementType == "PURCHASE_RETURN" && it.sourceId == "supplier-return-stock-rollback"
        })
    }

    @Test
    fun duplicateSaleOperationIdCannotApplyInventoryTwice() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        val saleId = "sale-operation-idempotent"
        val sale = sale(saleId, 10_000L)
        val lines = listOf(saleLine(saleId))

        dao.createSaleWithLines(sale, lines)
        val retry = runCatching {
            dao.createSaleWithLines(
                sale.copy(createdAt = now()),
                listOf(lines.single().copy(id = "retry-sale-line"))
            )
        }

        assertTrue("El mismo identificador de operación debe rechazar el reintento.", retry.isFailure)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("open", dao.saleById(saleId)!!.status)
        assertEquals(1, dao.saleLinesForSale(saleId).size)
        assertEquals(1, dao.stockMovementsForProduct("product-1").count { it.movementType == "SALE" })
    }

    @Test
    fun duplicatePurchaseOperationIdCannotApplyInventoryOrCostTwice() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L).copy(costCents = 5_000L))
        val purchaseId = "purchase-operation-idempotent"
        val purchase = PurchaseEntity(
            purchaseId, null, 8_000L, 0L, 8_000L, 0L, 8_000L, "open", now()
        , currencyCode = "DOP")
        val lines = listOf(PurchaseLineEntity(
            "purchase-operation-line", purchaseId, "product-1", "Producto de prueba",
            1_000L, 8_000L, 8_000L
        ))

        dao.createPurchaseWithLines(purchase, lines)
        val retry = runCatching {
            dao.createPurchaseWithLines(
                purchase.copy(createdAt = now()),
                listOf(lines.single().copy(id = "retry-purchase-line"))
            )
        }

        assertTrue("El mismo identificador de operación debe rechazar el reintento.", retry.isFailure)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(8_000L, dao.findProduct("product-1")!!.costCents)
        assertEquals("open", dao.purchaseById(purchaseId)!!.status)
        assertEquals(1, dao.purchaseLinesForPurchase(purchaseId).size)
        assertEquals(1, dao.stockMovementsForProduct("product-1").count { it.movementType == "PURCHASE" })
    }

    @Test
    fun duplicateSupplierPaymentExternalReferenceCannotApplyPaymentTwice() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 0L))
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-supplier-idempotent", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", now(), currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "purchase-supplier-idempotent-line", "purchase-supplier-idempotent",
                "product-1", "Producto de prueba", 1_000L, 10_000L, 10_000L
            ))
        )

        val first = dao.registerSupplierPayment(
            "purchase-supplier-idempotent", 2_500L, now(), "Pago externo",
            externalReference = "gateway-supplier-payment-001"
        )
        val duplicate = runCatching {
            dao.registerSupplierPayment(
                "purchase-supplier-idempotent", 2_500L, now(), "Reintento duplicado",
                externalReference = "gateway-supplier-payment-001"
            )
        }

        assertTrue(first is PaymentValidation.Accepted)
        assertTrue("La referencia externa repetida debe rechazarse.", duplicate.isFailure)
        assertEquals(2_500L, dao.purchaseById("purchase-supplier-idempotent")!!.paidCents)
        assertEquals(7_500L, dao.purchaseById("purchase-supplier-idempotent")!!.balanceCents)
        assertEquals(1, dao.supplierPaymentsForPurchase("purchase-supplier-idempotent").size)
    }


    @Test
    fun reversingSalePaymentAppendsCompensatingEntryAndRestoresReceivable() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-sale-payment-reversal", timestamp)
        val customerId = "sale-payment-reversal-customer"
        dao.insertCustomer(CustomerEntity(
            id = customerId, name = "Cliente reversión factura", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(
            sale("sale-payment-reversal", 10_000L).copy(customerId = customerId),
            listOf(saleLine("sale-payment-reversal"))
        )
        val accepted = dao.registerPayment(
            "sale-payment-reversal", 3_000L, timestamp, "Cobro transferencia",
            externalReference = "sale-payment-reversal-original",
            paymentMethod = "Transferencia", bankAccountId = bankAccountId
        )
        assertTrue(accepted is PaymentValidation.Accepted)
        val original = dao.paymentHistoryForSale("sale-payment-reversal").single()

        assertTrue(dao.reverseSalePayment(
            original.id, LocalDateTime.parse(timestamp).plusSeconds(1).toString(),
            "Cobro aplicado por error"
        ))

        val saleAfter = dao.saleById("sale-payment-reversal")!!
        val history = dao.paymentHistoryForSale("sale-payment-reversal")
        assertEquals(0L, saleAfter.paidCents)
        assertEquals(10_000L, saleAfter.balanceCents)
        assertEquals("open", saleAfter.status)
        assertEquals(2, history.size)
        assertEquals(3_000L, history.single { it.externalReference == "sale-payment-reversal-original" }.amountCents)
        assertEquals(-3_000L, history.single { it.externalReference == "REVERSAL:${original.id}" }.amountCents)
        assertEquals(0L, history.sumOf { it.amountCents })

        val statement = dao.customerAccountStatement(customerId)
        assertTrue(statement.any { it.operationType == "Abono" && it.creditCents == 3_000L })
        assertTrue(statement.any { it.operationType == "Reversión de abono" && it.debitCents == 3_000L })
        assertEquals(10_000L, statement.sumOf { it.debitCents - it.creditCents })
        val aging = dao.receivablesAging(LocalDate.now().toString())
        assertEquals(10_000L, aging.single { it.saleId == "sale-payment-reversal" }.balanceCents)

        val reportEnd = LocalDateTime.parse(timestamp).plusMinutes(1).toString()
        val bankBalance = dao.bankBalanceAt(reportEnd)
        assertEquals(0L, bankBalance.availableCents)
        val bankRows = dao.bankMovementsBetween(
            "0001-01-01T00:00:00", reportEnd, limit = 20, offset = 0
        )
        val salePaymentRows = bankRows.filter {
            it.referenceId == original.id || it.details.contains("REVERSIÓN", ignoreCase = true)
        }
        assertEquals(2, salePaymentRows.size)
        assertEquals(0L, salePaymentRows.sumOf { it.impactCents })

        assertTrue("El reintento exacto de reversión debe ser idempotente.", dao.reverseSalePayment(
            original.id, LocalDateTime.parse(timestamp).plusSeconds(1).toString(), "Cobro aplicado por error"
        ))
        val originalBankMovement = dao.bankAccountMovementByReference(
            "SALE_PAYMENT", original.id, "SALE_PAYMENT"
        )
        val reversalBankMovement = dao.bankAccountMovementByReference(
            "SALE_PAYMENT_REVERSAL", original.id, "SALE_PAYMENT_REVERSAL"
        )
        assertTrue("El cobro bancario original debe conservar su movimiento.", originalBankMovement != null)
        assertTrue("La reversión del cobro debe quedar en el ledger.", reversalBankMovement != null)
        assertEquals(originalBankMovement!!.bankAccountId, reversalBankMovement!!.bankAccountId)
        assertEquals(-originalBankMovement.amountCents, reversalBankMovement.amountCents)
        assertEquals(originalBankMovement.id, reversalBankMovement.reversalOfMovementId)
        val mismatchedReversal = runCatching {
            dao.reverseSalePayment(original.id, LocalDateTime.parse(timestamp).plusSeconds(1).toString(), "Motivo diferente")
        }
        assertTrue("Una reversión con datos diferentes debe rechazarse.", mismatchedReversal.isFailure)
        assertEquals(2, dao.paymentHistoryForSale("sale-payment-reversal").size)
    }

    @Test
    fun invoicePaymentRetriesAreIdempotentAndRejectChangedPayloads() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-idempotent", 10_000L), listOf(saleLine("sale-idempotent")))

        val first = dao.registerPayment(
            "sale-idempotent", 2_500L, timestamp, "Cobro externo", externalReference = "gateway-payment-001"
        )
        val duplicate = dao.registerPayment(
            "sale-idempotent", 2_500L, timestamp, "Cobro externo", externalReference = "gateway-payment-001"
        )
        val mismatch = runCatching {
            dao.registerPayment("sale-idempotent", 2_600L, timestamp, "Cobro externo", externalReference = "gateway-payment-001")
        }

        assertTrue(first is PaymentValidation.Accepted)
        assertTrue("El reintento exacto debe aceptarse sin duplicar.", duplicate is PaymentValidation.Accepted)
        assertTrue("La referencia con importe diferente debe rechazarse.", mismatch.isFailure)
        assertEquals(2_500L, dao.saleById("sale-idempotent")!!.paidCents)
        assertEquals(7_500L, dao.saleById("sale-idempotent")!!.balanceCents)
        assertEquals(1, dao.paymentHistoryForSale("sale-idempotent").size)
    }

    @Test
    fun encryptedBackupRestoresAllProductBarcodeAliasesAndSharedStock() = runBlocking {
        val context = isolatedTestContext()
        val password = "123456".toCharArray()
        GestionProDatabase.closeInstance()
        context.deleteDatabase("gestiopro-local.db")
        try {
            val persistent = GestionProDatabase.getInstance(context)
            val persistentDao = persistent.gestionProDao()
            val product = ProductEntity(
                id = "backup-barcode-product",
                sku = "BACKUP-PRIMARY",
                name = "Producto con códigos respaldados",
                costCents = 500L,
                priceCents = 900L,
                stockMilliUnits = 7_000L,
                active = true,
                updatedAt = "2026-12-14T12:00:00"
            )
            persistentDao.createProductWithOpeningStock(
                product,
                additionalBarcodes = listOf("7501234567890")
            )
            persistentDao.registerProductBarcode(product.id, "7501234567891", product.updatedAt)
            persistentDao.insertCustomer(CustomerEntity(
                id = "backup-audit-customer", name = "Cliente de respaldo", document = null,
                phone = "", address = "", createdAt = product.updatedAt
            ))
            persistentDao.updateCustomerWithOpeningBalance(
                "backup-audit-customer", "Cliente de respaldo", null, "", "", 12_500L, "2026-12-14"
            )

            val backup = ByteArrayOutputStream()
            DatabaseTransfer.export(context, backup, password)
            DatabaseTransfer.verifyBackup(
                context,
                ByteArrayInputStream(backup.toByteArray()),
                "123456".toCharArray()
            )

            // DatabaseTransfer.export closes and reopens the Room singleton.
            // The DAO captured before export belongs to the closed instance and its
            // coroutine scope is cancelled; reacquire the DAO from the reopened database.
            val daoAfterBackup = GestionProDatabase.getInstance(context).gestionProDao()
            assertEquals(
                1,
                daoAfterBackup.setProductStock(product.id, 2_000L, "2026-12-14T12:01:00")
            )
            DatabaseTransfer.restore(
                context,
                ByteArrayInputStream(backup.toByteArray()),
                "123456".toCharArray()
            )
            GestionProDatabase.closeInstance()

            val restoredDao = GestionProDatabase.getInstance(context).gestionProDao()
            assertEquals(
                listOf("7501234567890", "7501234567891", "BACKUP-PRIMARY"),
                restoredDao.productBarcodes(product.id)
            )
            for (barcode in listOf("BACKUP-PRIMARY", "7501234567890", "7501234567891")) {
                assertEquals(product.id, restoredDao.findActiveProductByBarcode(barcode)?.id)
            }
            assertEquals(7_000L, restoredDao.findProduct(product.id)?.stockMilliUnits)
            assertEquals(1, restoredDao.allProducts().count { it.id == product.id })
            val restoredAdjustments = restoredDao.openingBalanceAdjustmentHistory("CUSTOMER", "backup-audit-customer")
            assertEquals(1, restoredAdjustments.size)
            assertEquals(12_500L, restoredAdjustments.single().newAmountCents)
        } finally {
            GestionProDatabase.closeInstance()
            context.deleteDatabase("gestiopro-local.db")
            password.fill(0.toChar())
        }
    }

    @Test
    fun productPersistsIndependentValidatedCostAndPriceCurrencies() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val product = product(stock = 0L).copy(
                costCurrencyCode = "DOP",
                priceCurrencyCode = "USD"
            )
            dao.createProductWithOpeningStock(product)
            val saved = dao.findProduct(product.id)!!
            assertEquals("DOP", saved.costCurrencyCode)
            assertEquals("USD", saved.priceCurrencyCode)
            dao.updateProductDetails(
                productId = product.id,
                sku = product.sku,
                name = product.name,
                description = product.description,
                costCents = product.costCents,
                priceCents = product.priceCents,
                costCurrencyCode = "DOP",
                priceCurrencyCode = "EUR",
                leadTimeDays = product.leadTimeDays,
                safetyStockDays = product.safetyStockDays,
                updatedAt = now()
            )
            assertEquals("EUR", dao.findProduct(product.id)!!.priceCurrencyCode)

            val invalidCurrency = runCatching {
                dao.createProductWithOpeningStock(
                    product(stock = 0L).copy(id = "invalid-product-currency", costCurrencyCode = "DOP", priceCurrencyCode = "ZZZ")
                )
            }
            assertTrue("La moneda inválida de precio debe rechazarse.", invalidCurrency.isFailure)

            val partialCurrency = runCatching {
                dao.createProductWithOpeningStock(
                    product(stock = 0L).copy(id = "partial-product-currency", costCurrencyCode = "DOP")
                )
            }
            assertTrue("No se debe guardar costo identificado con precio sin moneda.", partialCurrency.isFailure)
        } finally {
            database.close()
        }
    }

    @Test
    fun productionHistoryPreventsChangingProductCostCurrency() = runBlocking {
        val timestamp = now()
        val ingredient = product(stock = 2_000L).copy(
            id = "production-currency-immutable-ingredient",
            sku = "PROD-CURRENCY-ING",
            costCurrencyCode = "DOP",
            priceCurrencyCode = "DOP",
            updatedAt = timestamp
        )
        val output = product(stock = 0L).copy(
            id = "production-currency-immutable-output",
            sku = "PROD-CURRENCY-OUT",
            costCurrencyCode = "DOP",
            priceCurrencyCode = "DOP",
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(ingredient)
        dao.createProductWithOpeningStock(output)
        val batch = ProductionBatchEntity(
            id = "production-currency-immutable-batch",
            operationId = "production-currency-immutable-operation",
            productId = output.id,
            quantityMilliUnits = 1_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            mode = "recipe",
            notes = "Protección de moneda histórica",
            createdAt = timestamp
        )
        val consumption = ProductionConsumptionEntity(
            id = "production-currency-immutable-consumption",
            batchId = batch.id,
            productId = ingredient.id,
            quantityMilliUnits = 1_000L,
            unitCostCents = 0L,
            totalCostCents = 0L
        )
        dao.registerProductionBatch(batch, listOf(consumption))

        val produced = dao.findProduct(output.id)!!
        val outputCurrencyChange = runCatching {
            dao.updateProductDetails(
                productId = produced.id,
                sku = produced.sku,
                name = produced.name,
                description = produced.description,
                costCents = produced.costCents,
                priceCents = produced.priceCents,
                costCurrencyCode = "USD",
                priceCurrencyCode = "USD",
                leadTimeDays = produced.leadTimeDays,
                safetyStockDays = produced.safetyStockDays,
                updatedAt = timestamp
            )
        }
        assertTrue("El producto terminado no puede cambiar moneda tras registrar producción.", outputCurrencyChange.isFailure)
        val savedIngredient = dao.findProduct(ingredient.id)!!
        val ingredientCurrencyChange = runCatching {
            dao.updateProductDetails(
                productId = savedIngredient.id,
                sku = savedIngredient.sku,
                name = savedIngredient.name,
                description = savedIngredient.description,
                costCents = savedIngredient.costCents,
                priceCents = savedIngredient.priceCents,
                costCurrencyCode = "USD",
                priceCurrencyCode = "USD",
                leadTimeDays = savedIngredient.leadTimeDays,
                safetyStockDays = savedIngredient.safetyStockDays,
                updatedAt = timestamp
            )
        }
        assertTrue("El ingrediente no puede cambiar moneda tras quedar vinculado a producción.", ingredientCurrencyChange.isFailure)
        assertEquals("DOP", dao.findProduct(output.id)?.costCurrencyCode)
        assertEquals("DOP", dao.findProduct(ingredient.id)?.costCurrencyCode)
    }

    @Test
    fun productionRetryRejectsAlteredCurrencySnapshot() = runBlocking {
        val timestamp = now()
        val ingredient = product(stock = 2_000L).copy(
            id = "production-currency-retry-ingredient",
            sku = "PROD-CURRENCY-RETRY-ING",
            costCurrencyCode = "DOP",
            priceCurrencyCode = "DOP",
            updatedAt = timestamp
        )
        val output = product(stock = 0L).copy(
            id = "production-currency-retry-output",
            sku = "PROD-CURRENCY-RETRY-OUT",
            costCurrencyCode = "DOP",
            priceCurrencyCode = "DOP",
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(ingredient)
        dao.createProductWithOpeningStock(output)
        val batch = ProductionBatchEntity(
            id = "production-currency-retry-batch",
            operationId = "production-currency-retry-operation",
            productId = output.id,
            quantityMilliUnits = 1_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            mode = "recipe",
            notes = "Validación del snapshot en reintento",
            createdAt = timestamp
        )
        val consumption = ProductionConsumptionEntity(
            id = "production-currency-retry-consumption",
            batchId = batch.id,
            productId = ingredient.id,
            quantityMilliUnits = 1_000L,
            unitCostCents = 0L,
            totalCostCents = 0L
        )
        dao.registerProductionBatch(batch, listOf(consumption))
        // registerProductionBatch normalizes recipe rows with generated IDs; mutate
        // the persisted row rather than the caller's pre-normalized input ID.
        val persistedConsumptionId = dao.productionConsumptionsForBatch(batch.id).single().id
        database.openHelper.writableDatabase.execSQL(
            "UPDATE production_consumptions SET costCurrencyCode = 'USD' WHERE id = ?",
            arrayOf<Any>(persistedConsumptionId)
        )
        assertEquals(
            "La alteración SQL debe quedar persistida antes de probar el reintento.",
            "USD",
            dao.productionConsumptionsForBatch(batch.id).single().costCurrencyCode
        )
        assertTrue(
            "Un reintento debe rechazar un snapshot de consumo cuya moneda fue alterada.",
            runCatching { dao.registerProductionBatch(batch, listOf(consumption)) }.isFailure
        )
        assertEquals(1, dao.productionBatchCount())
        assertEquals(1_000L, dao.findProduct(output.id)?.stockMilliUnits)
    }

    @Test
    fun salesAndPurchasesRejectProductCurrencyMismatchWithoutConversion() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val product = product(stock = 1_000L).copy(
                costCurrencyCode = "DOP",
                priceCurrencyCode = "USD"
            )
            dao.createProductWithOpeningStock(product)

            val saleId = "sale-product-currency-mismatch"
            val sale = sale(saleId, product.priceCents).copy(
                currencyCode = "USD",
                createdAt = now()
            )
            val line = saleLine(saleId).copy(
                productId = product.id,
                unitPriceCents = product.priceCents,
                lineTotalCents = product.priceCents
            )
            assertTrue(
                "No se debe calcular margen de una venta USD con costo de producto DOP.",
                runCatching { dao.createSaleWithLines(sale, listOf(line)) }.isFailure
            )

            val purchase = PurchaseEntity(
                id = "purchase-product-currency-mismatch",
                supplierId = null,
                subtotalCents = 2_000L,
                discountCents = 0L,
                totalCents = 2_000L,
                paidCents = 0L,
                balanceCents = 2_000L,
                status = "open",
                createdAt = now(),
                currencyCode = "USD"
            )
            val purchaseLine = PurchaseLineEntity(
                id = "purchase-product-currency-mismatch-line",
                purchaseId = purchase.id,
                productId = product.id,
                description = product.name,
                quantityMilliUnits = 1_000L,
                unitCostCents = 2_000L,
                lineTotalCents = 2_000L
            )
            assertTrue(
                "No se debe promediar un costo DOP con una compra USD.",
                runCatching { dao.createPurchaseWithLines(purchase, listOf(purchaseLine)) }.isFailure
            )
            assertEquals(1_000L, dao.findProduct(product.id)!!.stockMilliUnits)
        } finally {
            database.close()
        }
    }

    @Test
    fun encryptedDatabaseBackupRejectsWrongPasswordAndRestoresVerifiedData() = runBlocking {
        val context = isolatedTestContext()
        val backupPassword = "123456".toCharArray()
        val wrongPassword = "654321".toCharArray()
        GestionProDatabase.closeInstance()
        context.deleteDatabase("gestiopro-local.db")
        try {
            var persistent = GestionProDatabase.getInstance(context)
            val persistentDao = persistent.gestionProDao()
            persistentDao.createProductWithOpeningStock(
                product(stock = 1_000L).copy(costCurrencyCode = "DOP", priceCurrencyCode = "USD")
            )
            persistentDao.createProductWithOpeningStock(
                product(stock = 0L).copy(id = "product-2", sku = "SKU-2", name = "Producto con devolución", costCurrencyCode = "DOP", priceCurrencyCode = "DOP")
            )
            persistentDao.createProductWithOpeningStock(
                product(stock = 0L).copy(id = "product-3", sku = "SKU-3", name = "Producto histórico sin moneda", costCurrencyCode = null, priceCurrencyCode = null)
            )
            persistentDao.insertPeriodClosing(PeriodClosingEntity(
                id = "backup-closing-usd", month = "2026-10",
                salesTotalCents = 12_500L, collectionsCents = 10_000L, receivablesCents = 2_500L,
                purchasesTotalCents = 0L, supplierPaymentsCents = 0L, payablesCents = 0L,
                grossProfitCents = 5_000L, closedAt = now(), currencyCode = "USD"
            ))
            persistentDao.insertPeriodClosing(PeriodClosingEntity(
                id = "backup-closing-unknown", month = "2026-09",
                salesTotalCents = 7_500L, collectionsCents = 7_500L, receivablesCents = 0L,
                purchasesTotalCents = 0L, supplierPaymentsCents = 0L, payablesCents = 0L,
                grossProfitCents = 0L, closedAt = now(), currencyCode = null
            ))
            persistentDao.insertSupplier(SupplierEntity("backup-supplier", "Proveedor respaldo", null, "", "", now()))
            persistentDao.createPurchaseWithLines(
                PurchaseEntity("backup-purchase", "backup-supplier", 2_000L, 0L, 2_000L, 0L, 2_000L, "open", now(), currencyCode = "DOP"),
                listOf(PurchaseLineEntity("backup-purchase-line", "backup-purchase", "product-2", "Producto con devolución", 1_000L, 2_000L, 2_000L))
            )
            persistentDao.createPurchaseReturn(
                PurchaseReturnEntity("backup-purchase-return", "backup-purchase", 1_000L, "credit", "Respaldo de devolución", now()),
                listOf(PurchaseReturnLineEntity("backup-purchase-return-line", "backup-purchase-return", "backup-purchase-line", "product-2", 500L, 1_000L))
            )
            val backup = ByteArrayOutputStream()
            DatabaseTransfer.export(context, backup, backupPassword)
            DatabaseTransfer.verifyBackup(
                context,
                ByteArrayInputStream(backup.toByteArray()),
                "123456".toCharArray()
            )

            persistent = GestionProDatabase.getInstance(context)
            assertEquals(1, persistent.gestionProDao().setProductStock("product-1", 2_500L, now()))
            assertEquals(2_500L, persistent.gestionProDao().findProduct("product-1")!!.stockMilliUnits)
            assertEquals(1, persistent.gestionProDao().setProductStock("product-2", 1_000L, now()))

            val wrongPasswordResult = runCatching {
                DatabaseTransfer.restore(context, ByteArrayInputStream(backup.toByteArray()), wrongPassword)
            }
            assertTrue("La restauración debe rechazar una contraseña incorrecta.", wrongPasswordResult.isFailure)
            assertEquals(
                2_500L,
                GestionProDatabase.getInstance(context).gestionProDao().findProduct("product-1")!!.stockMilliUnits
            )

            DatabaseTransfer.restore(
                context,
                ByteArrayInputStream(backup.toByteArray()),
                "123456".toCharArray()
            )
            GestionProDatabase.closeInstance()
            val restored = GestionProDatabase.getInstance(context)
            val restoredFirstProduct = restored.gestionProDao().findProduct("product-1")!!
            assertEquals(1_000L, restoredFirstProduct.stockMilliUnits)
            assertEquals("DOP", restoredFirstProduct.costCurrencyCode)
            assertEquals("USD", restoredFirstProduct.priceCurrencyCode)
            val restoredPurchaseProduct = restored.gestionProDao().findProduct("product-2")!!
            assertEquals(500L, restoredPurchaseProduct.stockMilliUnits)
            assertEquals("DOP", restoredPurchaseProduct.costCurrencyCode)
            assertEquals("DOP", restoredPurchaseProduct.priceCurrencyCode)
            val restoredLegacyProduct = restored.gestionProDao().findProduct("product-3")!!
            assertEquals(null, restoredLegacyProduct.costCurrencyCode)
            assertEquals(null, restoredLegacyProduct.priceCurrencyCode)
            val restoredUsdClosing = restored.gestionProDao().periodClosingForMonth("2026-10", "USD")!!
            assertEquals("USD", restoredUsdClosing.currencyCode)
            assertEquals(12_500L, restoredUsdClosing.salesTotalCents)
            val restoredUnknownClosing = restored.gestionProDao().unknownCurrencyPeriodClosingForMonth("2026-09")!!
            assertEquals(null, restoredUnknownClosing.currencyCode)
            assertEquals(7_500L, restoredUnknownClosing.salesTotalCents)
            assertEquals(1, restored.gestionProDao().purchaseReturnCount("backup-purchase"))
            assertEquals(1_000L, restored.gestionProDao().purchaseById("backup-purchase")!!.totalCents)
        } finally {
            GestionProDatabase.closeInstance()
            context.deleteDatabase("gestiopro-local.db")
        }
    }

    @Test
    fun encryptedBackupRestoresProductReferencePhotosAndDescription() = runBlocking {
        val context = isolatedTestContext()
        val productId = "123e4567-e89b-12d3-a456-426614174000"
        val photoDirectory = java.io.File(context.filesDir, "product_images")
        val photoFile = java.io.File(photoDirectory, "$productId.jpg")
        val originalPhoto = byteArrayOf(12, 34, 56, 78, 90, 11)
        GestionProDatabase.closeInstance()
        context.deleteDatabase("gestiopro-local.db")
        photoDirectory.deleteRecursively()
        try {
            photoDirectory.mkdirs()
            photoFile.writeBytes(originalPhoto)
            BusinessProfile(
                businessName = "Negocio de respaldo",
                ownerName = "Propietario de prueba",
                whatsapp = "18095550123",
                productionModuleEnabled = true
            ).save(context)
            val persistent = GestionProDatabase.getInstance(context)
            persistent.gestionProDao().createProductWithOpeningStock(
                product(stock = 1_000L).copy(id = productId, description = "Referencia azul, talla mediana")
            )
            val backup = ByteArrayOutputStream()
            DatabaseTransfer.export(context, backup, "123456".toCharArray())
            DatabaseTransfer.verifyBackup(
                context,
                ByteArrayInputStream(backup.toByteArray()),
                "123456".toCharArray()
            )

            photoFile.writeBytes(byteArrayOf(1, 1, 1))
            BusinessProfile(businessName = "Perfil temporal").save(context)
            DatabaseTransfer.restore(
                context,
                ByteArrayInputStream(backup.toByteArray()),
                "123456".toCharArray()
            )
            GestionProDatabase.closeInstance()
            val restored = GestionProDatabase.getInstance(context)
            assertEquals("Referencia azul, talla mediana", restored.gestionProDao().findProduct(productId)!!.description)
            assertArrayEquals(originalPhoto, photoFile.readBytes())
            assertEquals("Negocio de respaldo", BusinessProfile.load(context).businessName)
            assertEquals("18095550123", BusinessProfile.load(context).whatsapp)
            assertTrue("La configuración del módulo debe conservarse en el respaldo.", BusinessProfile.load(context).productionModuleEnabled)
        } finally {
            GestionProDatabase.closeInstance()
            context.deleteDatabase("gestiopro-local.db")
            photoDirectory.deleteRecursively()
            BusinessProfile().save(context)
            java.io.File(context.filesDir, "product_images.incoming").deleteRecursively()
            java.io.File(context.filesDir, "product_images.rollback").deleteRecursively()
        }
    }

    @Test
    fun businessDataPersistsAfterDatabaseIsClosedAndReopened() = runBlocking {
        val context = isolatedTestContext()
        GestionProDatabase.closeInstance()
        context.deleteDatabase("gestiopro-local.db")
        try {
            val firstOpen = GestionProDatabase.getInstance(context)
            val dao = firstOpen.gestionProDao()
            val createdAt = now()
            dao.createProductWithOpeningStock(product(stock = 2_375L))
            dao.insertCustomer(
                CustomerEntity(
                    id = "customer-persistence",
                    name = "Cliente de persistencia",
                    createdAt = createdAt
                )
            )
            dao.createSaleWithInitialPayment(
                sale("sale-persistence", 10_000L).copy(customerId = "customer-persistence"),
                listOf(saleLine("sale-persistence")),
                initialPaymentCents = 4_000L,
                paidAt = createdAt
            )
            dao.insertExpense(
                ExpenseEntity(
                    id = "expense-persistence",
                    category = "operativo",
                    description = "Gasto de prueba de persistencia",
                    amountCents = 1_234L,
                    occurredAt = createdAt,
                    paymentMethod = "cash",
                    note = "Prueba de cierre y reapertura",
                    createdAt = createdAt
                )
            )
            GestionProDatabase.closeInstance()

            val reopened = GestionProDatabase.getInstance(context)
            val reopenedDao = reopened.gestionProDao()
            val savedProduct = reopenedDao.findProduct("product-1")
            assertTrue("El producto debe sobrevivir al cierre y reapertura de la base de datos.", savedProduct != null)
            assertEquals("El inventario debe conservar el descuento de la venta.", 1_375L, savedProduct!!.stockMilliUnits)
            assertEquals("El cliente debe conservarse.", "Cliente de persistencia", reopenedDao.findCustomer("customer-persistence")!!.name)

            val savedSale = reopenedDao.saleById("sale-persistence")!!
            assertEquals("La venta debe conservar su total.", 10_000L, savedSale.totalCents)
            assertEquals("La venta debe conservar el abono.", 4_000L, savedSale.paidCents)
            assertEquals("La venta debe conservar el saldo pendiente.", 6_000L, savedSale.balanceCents)
            assertEquals("El historial de abonos debe conservarse.", 1, reopenedDao.paymentHistoryForSale("sale-persistence").size)
            assertEquals("El detalle de la venta debe conservarse.", 1, reopenedDao.saleLinesForSale("sale-persistence").size)

            val savedExpense = reopenedDao.expenseById("expense-persistence")!!
            assertEquals("El gasto debe conservar su importe.", 1_234L, savedExpense.amountCents)
        } finally {
            GestionProDatabase.closeInstance()
            context.deleteDatabase("gestiopro-local.db")
        }
    }

    @Test
    fun interruptedRestoreRecoversPreviousDatabaseOnNextOpen() = runBlocking {
        val context = isolatedTestContext()
        val databaseFile = context.getDatabasePath("gestiopro-local.db")
        val rollbackFile = java.io.File(databaseFile.parentFile, "gestiopro-local.db.rollback")
        GestionProDatabase.closeInstance()
        context.deleteDatabase("gestiopro-local.db")
        rollbackFile.delete()
        try {
            val original = GestionProDatabase.getInstance(context)
            original.gestionProDao().createProductWithOpeningStock(product(stock = 1_750L))
            GestionProDatabase.closeInstance()

            assertTrue("La base original debe existir.", databaseFile.isFile)
            assertTrue("Debe simularse el movimiento de la base original.", databaseFile.renameTo(rollbackFile))
            assertTrue(!databaseFile.exists() && rollbackFile.exists())

            val recovered = GestionProDatabase.getInstance(context)
            assertEquals(1_750L, recovered.gestionProDao().findProduct("product-1")!!.stockMilliUnits)
            assertTrue("La base recuperada debe volver a su ruta original.", databaseFile.isFile)
            assertTrue("El archivo rollback debe limpiarse tras recuperar.", !rollbackFile.exists())
        } finally {
            GestionProDatabase.closeInstance()
            context.deleteDatabase("gestiopro-local.db")
            rollbackFile.delete()
        }
    }

    @Test
    fun partialReturnCannotExceedTheProportionalValueOfReturnedUnits() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-proportional-return", 10_000L), listOf(saleLine("sale-proportional-return")))

        val attempt = runCatching {
            dao.createSaleReturn(
                SaleReturnEntity(
                    "return-over-proportional",
                    "sale-proportional-return",
                    5_001L,
                    "credit",
                    "Devolución parcial",
                    now()
                ),
                listOf(
                    SaleReturnLineEntity(
                        id = "return-line-over-proportional",
                        returnId = "return-over-proportional",
                        saleLineId = "line-sale-proportional-return",
                        productId = "product-1",
                        quantityMilliUnits = 500L,
                        amountCents = 5_001L,
                        costCents = 2_500L,
                        condition = "restock"
                    )
                )
            )
        }

        assertTrue("El reembolso no debe superar el valor proporcional de media unidad.", attempt.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "SALE_RETURN" })
        assertEquals(10_000L, dao.saleById("sale-proportional-return")!!.totalCents)
    }

    @Test
    fun multiplePartialReturnsAreValidatedAgainstTheirCumulativeProportionalValue() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.createSaleWithLines(sale("sale-cumulative-return", 10_000L), listOf(saleLine("sale-cumulative-return")))

        dao.createSaleReturn(
            SaleReturnEntity("return-first-half", "sale-cumulative-return", 5_000L, "credit", "Primera mitad", now()),
            listOf(
                SaleReturnLineEntity(
                    "return-line-first-half", "return-first-half", "line-sale-cumulative-return",
                    "product-1", 500L, 5_000L, 2_500L, "restock"
                )
            )
        )
        dao.createSaleReturn(
            SaleReturnEntity("return-second-half", "sale-cumulative-return", 5_000L, "credit", "Segunda mitad", now()),
            listOf(
                SaleReturnLineEntity(
                    "return-line-second-half", "return-second-half", "line-sale-cumulative-return",
                    "product-1", 500L, 5_000L, 2_500L, "restock"
                )
            )
        )

        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.saleById("sale-cumulative-return")!!.balanceCents)
        assertEquals(2, dao.stockMovementsForProduct("product-1").count { it.movementType == "SALE_RETURN" })
    }

    @Test
    fun partialPurchaseWithInitialPaymentIsAtomicAndRetryDoesNotDuplicateRows() = runBlocking {
        val timestamp = now()
        dao.insertSupplier(SupplierEntity(
            id = "supplier-partial-1000",
            name = "Proveedor compra parcial",
            document = null,
            phone = "",
            address = "",
            createdAt = timestamp
        ))
        dao.createProductWithOpeningStock(product(stock = 10_000L))

        fun purchase(id: String, totalCents: Long = 100_000L) = PurchaseEntity(
            id = id,
            supplierId = "supplier-partial-1000",
            subtotalCents = totalCents,
            discountCents = 0L,
            totalCents = totalCents,
            paidCents = 0L,
            balanceCents = totalCents,
            status = "open",
            createdAt = timestamp,
            dueAt = "2027-01-30",
            currencyCode = "DOP"
        )
        fun line(id: String, totalCents: Long = 100_000L) = PurchaseLineEntity(
            id = "line-$id",
            purchaseId = id,
            productId = "product-1",
            description = "Producto de prueba",
            quantityMilliUnits = 10_000L,
            unitCostCents = totalCents / 10L,
            lineTotalCents = totalCents
        )

        // Reject zero total, negative initial payment, and overpayment before persistence.
        val zeroTotal = runCatching {
            dao.createPurchaseWithInitialPayment(
                purchase("purchase-zero-total", 0L), listOf(line("purchase-zero-total", 0L)),
                0L, timestamp
            )
        }
        assertTrue(zeroTotal.isFailure)
        assertTrue(dao.purchaseById("purchase-zero-total") == null)

        val negativeTotal = runCatching {
            dao.createPurchaseWithInitialPayment(
                purchase("purchase-negative-total", -1L), listOf(line("purchase-negative-total", -1L)),
                0L, timestamp
            )
        }
        assertTrue(negativeTotal.isFailure)
        assertTrue(dao.purchaseById("purchase-negative-total") == null)

        val negativePayment = runCatching {
            dao.createPurchaseWithInitialPayment(
                purchase("purchase-negative-payment"), listOf(line("purchase-negative-payment")),
                -1L, timestamp
            )
        }
        assertTrue(negativePayment.isFailure)
        assertTrue(dao.purchaseById("purchase-negative-payment") == null)

        val overpayment = runCatching {
            dao.createPurchaseWithInitialPayment(
                purchase("purchase-overpayment"), listOf(line("purchase-overpayment")),
                100_001L, timestamp
            )
        }
        assertTrue(overpayment.isFailure)
        assertTrue(dao.purchaseById("purchase-overpayment") == null)

        // Force a failure after purchase/inventory writes, during payment validation.
        // Room must roll back every write, allowing a clean retry with the same operation ID.
        val failed = runCatching {
            dao.createPurchaseWithInitialPayment(
                purchase("purchase-partial-1000"), listOf(line("purchase-partial-1000")),
                50_000L, timestamp, "Método inválido"
            )
        }
        assertTrue(failed.exceptionOrNull() is PurchaseSaveException)
        assertEquals(
            "VALIDATE_SUPPLIER_PAYMENT",
            (failed.exceptionOrNull() as PurchaseSaveException).stage
        )
        assertTrue(dao.purchaseById("purchase-partial-1000") == null)
        assertTrue(dao.supplierPaymentsForPurchase("purchase-partial-1000").isEmpty())
        assertEquals(10_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertTrue(dao.stockMovementsForProduct("product-1").none {
            it.sourceId == "purchase-partial-1000"
        })

        // Valid retry: RD$1,000 purchase, RD$500 paid, RD$500 payable.
        dao.createPurchaseWithInitialPayment(
            purchase("purchase-partial-1000"),
            listOf(line("purchase-partial-1000")),
            50_000L,
            timestamp,
            "Efectivo"
        )

        val saved = dao.purchaseById("purchase-partial-1000")!!
        assertEquals(100_000L, saved.totalCents)
        assertEquals(50_000L, saved.paidCents)
        assertEquals(50_000L, saved.balanceCents)
        assertEquals("partial", saved.status)

        val payments = dao.supplierPaymentsForPurchase("purchase-partial-1000")
        assertEquals(1, payments.size)
        assertEquals(50_000L, payments.single().amountCents)
        assertEquals("Efectivo", payments.single().paymentMethod)

        // The supplier statement must reflect the same purchase debit and payment credit.
        val statement = dao.supplierAccountStatement("supplier-partial-1000")
        assertEquals(100_000L, statement.filter { it.operationType == "Compra" }.sumOf { it.debitCents })
        assertEquals(50_000L, statement.filter { it.operationType == "Pago" }.sumOf { it.creditCents })
        assertEquals(50_000L, statement.sumOf { it.debitCents - it.creditCents })
        assertEquals("2027-01-30", saved.dueAt)

        assertEquals(20_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        val movements = dao.stockMovementsForProduct("product-1").filter {
            it.sourceId == "purchase-partial-1000" && it.movementType == "PURCHASE"
        }
        assertEquals(1, movements.size)
        assertEquals(10_000L, movements.single().quantityMilliUnits)
    }

    @Test
    fun fullCreditSaleAndPurchaseCreateReceivableAndPayableWithoutFakePayments() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        dao.insertCustomer(CustomerEntity(
            id = "customer-full-credit",
            name = "Cliente crédito total",
            createdAt = timestamp
        ))
        dao.insertSupplier(SupplierEntity(
            id = "supplier-full-credit",
            name = "Proveedor crédito total",
            document = null,
            phone = "",
            address = "",
            createdAt = timestamp
        ))

        val saleId = "sale-full-credit"
        dao.createSaleWithInitialPayment(
            sale(saleId, 10_000L).copy(customerId = "customer-full-credit"),
            listOf(saleLine(saleId)),
            initialPaymentCents = 0L,
            paidAt = timestamp
        )
        val savedSale = dao.saleById(saleId)!!
        assertEquals(0L, savedSale.paidCents)
        assertEquals(10_000L, savedSale.balanceCents)
        assertEquals("open", savedSale.status)
        assertTrue(dao.paymentHistoryForSale(saleId).isEmpty())
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        val purchaseId = "purchase-full-credit"
        dao.createPurchaseWithInitialPayment(
            PurchaseEntity(
                id = purchaseId,
                supplierId = "supplier-full-credit",
                subtotalCents = 10_000L,
                discountCents = 0L,
                totalCents = 10_000L,
                paidCents = 0L,
                balanceCents = 10_000L,
                status = "open",
                createdAt = timestamp,
                dueAt = LocalDate.now().plusDays(30).toString()
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                id = "line-$purchaseId",
                purchaseId = purchaseId,
                productId = "product-1",
                description = "Producto de prueba",
                quantityMilliUnits = 1_000L,
                unitCostCents = 10_000L,
                lineTotalCents = 10_000L
            )),
            initialPaymentCents = 0L,
            paidAt = timestamp
        )
        val savedPurchase = dao.purchaseById(purchaseId)!!
        assertEquals(0L, savedPurchase.paidCents)
        assertEquals(10_000L, savedPurchase.balanceCents)
        assertEquals("open", savedPurchase.status)
        assertTrue(dao.supplierPaymentsForPurchase(purchaseId).isEmpty())
        assertEquals(2_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        val summary = dao.dashboardSummary(LocalDate.now().toString())
        assertEquals(10_000L, summary.receivablesCents)
        assertEquals(10_000L, summary.payablesCents)
    }

    @Test
    fun creditSalesAndPurchasesRequireDueDatesBeforeChangingInventoryOrBalances() = runBlocking {
        val timestamp = now()
        val dueDate = LocalDate.now().plusDays(15).toString()
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        dao.insertCustomer(CustomerEntity(
            id = "credit-due-customer", name = "Cliente crédito", document = null,
            phone = "", address = "", createdAt = timestamp
        ))

        val missingSaleDate = sale("credit-sale-without-due-date", 10_000L).copy(
            customerId = "credit-due-customer", createdAt = timestamp, dueAt = null
        )
        val rejectedSale = runCatching {
            dao.createSaleWithInitialPayment(
                missingSaleDate, listOf(saleLine(missingSaleDate.id)),
                initialPaymentCents = 5_000L, paidAt = timestamp
            )
        }
        assertTrue("Una venta con saldo pendiente debe exigir vencimiento.", rejectedSale.isFailure)
        assertEquals(null, dao.saleById(missingSaleDate.id))
        assertEquals(2_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        val validSale = missingSaleDate.copy(id = "credit-sale-with-due-date", dueAt = dueDate)
        dao.createSaleWithInitialPayment(
            validSale, listOf(saleLine(validSale.id)),
            initialPaymentCents = 5_000L, paidAt = timestamp
        )
        assertEquals(dueDate, dao.saleById(validSale.id)?.dueAt)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        val purchaseId = "credit-purchase-without-due-date"
        val purchaseLine = PurchaseLineEntity(
            id = "line-$purchaseId", purchaseId = purchaseId, productId = "product-1",
            description = "Producto de prueba", quantityMilliUnits = 1_000L,
            unitCostCents = 10_000L, lineTotalCents = 10_000L
        )
        val missingPurchaseDate = PurchaseEntity(
            id = purchaseId, supplierId = null, subtotalCents = 10_000L,
            discountCents = 0L, totalCents = 10_000L, paidCents = 0L,
            balanceCents = 10_000L, status = "open", createdAt = timestamp, dueAt = null
        , currencyCode = "DOP")
        val rejectedPurchase = runCatching {
            dao.createPurchaseWithInitialPayment(
                missingPurchaseDate, listOf(purchaseLine),
                initialPaymentCents = 5_000L, paidAt = timestamp
            )
        }
        assertTrue("Una compra con saldo pendiente debe exigir vencimiento.", rejectedPurchase.isFailure)
        assertEquals(null, dao.purchaseById(purchaseId))
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        val validPurchaseId = "credit-purchase-with-due-date"
        val validPurchase = missingPurchaseDate.copy(id = validPurchaseId, dueAt = dueDate)
        val validPurchaseLine = purchaseLine.copy(id = "line-$validPurchaseId", purchaseId = validPurchaseId)
        dao.createPurchaseWithInitialPayment(
            validPurchase, listOf(validPurchaseLine),
            initialPaymentCents = 5_000L, paidAt = timestamp
        )
        assertEquals(dueDate, dao.purchaseById(validPurchaseId)?.dueAt)
        assertEquals(2_000L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun occasionalSaleMustBePaidInFullAndCannotCreateReceivable() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 2_000L))

        val unpaidAttempt = runCatching {
            dao.createSaleWithInitialPayment(
                sale("sale-occasional-unpaid", 10_000L),
                listOf(saleLine("sale-occasional-unpaid")),
                initialPaymentCents = 0L,
                paidAt = now()
            )
        }

        assertTrue("No debe permitirse crédito para un cliente ocasional.", unpaidAttempt.isFailure)
        assertTrue(dao.saleById("sale-occasional-unpaid") == null)
        assertEquals(2_000L, dao.findProduct("product-1")!!.stockMilliUnits)

        dao.createSaleWithInitialPayment(
            sale("sale-occasional-paid", 10_000L),
            listOf(saleLine("sale-occasional-paid")),
            initialPaymentCents = 10_000L,
            paidAt = now()
        )

        val saved = dao.saleById("sale-occasional-paid")!!
        assertEquals(10_000L, saved.paidCents)
        assertEquals(0L, saved.balanceCents)
        assertEquals("paid", saved.status)
        assertEquals(1, dao.paymentHistoryForSale("sale-occasional-paid").size)
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun cancelledSalesAndPurchasesRemainAuditableWithoutChangingCashFlow() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))

        dao.createSaleWithLines(
            sale("sale-cancelled-report", 10_000L).copy(createdAt = timestamp),
            listOf(saleLine("sale-cancelled-report"))
        )
        dao.cancelUnpaidSale("sale-cancelled-report", timestamp)

        dao.createPurchaseWithLines(
            PurchaseEntity(
                id = "purchase-cancelled-report",
                supplierId = null,
                subtotalCents = 10_000L,
                discountCents = 0L,
                totalCents = 10_000L,
                paidCents = 0L,
                balanceCents = 10_000L,
                status = "open",
                createdAt = timestamp
            , currencyCode = "DOP"),
            listOf(
                PurchaseLineEntity(
                    id = "line-purchase-cancelled-report",
                    purchaseId = "purchase-cancelled-report",
                    productId = "product-1",
                    description = "Producto de prueba",
                    quantityMilliUnits = 1_000L,
                    unitCostCents = 10_000L,
                    lineTotalCents = 10_000L
                )
            )
        )
        dao.cancelUnpaidPurchase("purchase-cancelled-report", timestamp)

        val rows = dao.periodTransactionsPage(monthStart(), nextMonthStart(), 50, 0)
        val cancelledSale = rows.single {
            it.referenceId == "sale-cancelled-report" && it.operationType == "Venta"
        }
        val cancelledPurchase = rows.single {
            it.referenceId == "purchase-cancelled-report" && it.operationType == "Compra"
        }

        assertEquals("cancelled", cancelledSale.status)
        assertEquals("cancelled", cancelledPurchase.status)
        assertEquals(10_000L, cancelledSale.amountCents)
        assertEquals(10_000L, cancelledPurchase.amountCents)
        assertEquals(0L, cancelledSale.cashImpactCents)
        assertEquals(0L, cancelledPurchase.cashImpactCents)
        assertEquals(0L, dao.totalReceivablesCents())
        // The cancelled sale restores the opening unit; the cancelled purchase removes its unit.
        // The final stock must therefore equal the original 1,000 milli-units.
        assertEquals(1_000L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun samePeriodSaleAndPurchaseCancellationsNetToZeroInFinancialReports() = runBlocking {
        val timestamp = LocalDate.now().withDayOfMonth(6).atTime(10, 0).toString()
        val cancelledAt = LocalDate.now().withDayOfMonth(6).atTime(11, 0).toString()
        val start = LocalDate.now().withDayOfMonth(1).toString()
        val end = LocalDate.now().withDayOfMonth(1).plusMonths(1).toString()

        dao.createProductWithOpeningStock(product(stock = 2_000L))
        val secondProduct = product(stock = 0L).copy(id = "product-purchase-same-period", sku = "SKU-P")
        dao.createProductWithOpeningStock(secondProduct)
        dao.createSaleWithLines(
            sale("sale-same-period-cancel", 10_000L).copy(createdAt = timestamp),
            listOf(saleLine("sale-same-period-cancel"))
        )
        dao.createPurchaseWithLines(
            PurchaseEntity("purchase-same-period-cancel", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity("line-purchase-same-period-cancel", "purchase-same-period-cancel",
                secondProduct.id, secondProduct.name, 1_000L, 10_000L, 10_000L))
        )
        dao.cancelUnpaidSale("sale-same-period-cancel", cancelledAt)
        dao.cancelUnpaidPurchase("purchase-same-period-cancel", cancelledAt)

        val report = dao.periodReport(start, end)
        val profit = dao.periodProfit(start, end)
        assertEquals("La venta y su anulación en el mismo mes deben neutralizarse.", 0L, report.salesCents)
        assertEquals("La compra y su anulación en el mismo mes deben neutralizarse.", 0L, report.purchasesCents)
        assertEquals("La utilidad debe quedar neutralizada en el mismo mes.", 0L, profit.grossProfitCents)
        val reportRows = dao.periodTransactionsPage(start, end, 50, 0)
        assertEquals(1, reportRows.count {
            it.operationType == "Venta" && it.referenceId == "sale-same-period-cancel"
        })
        assertEquals(1, reportRows.count {
            it.operationType == "Anulación de venta" && it.referenceId == "sale-same-period-cancel"
        })
        assertEquals(1, reportRows.count {
            it.operationType == "Compra" && it.referenceId == "purchase-same-period-cancel"
        })
        assertEquals(1, reportRows.count {
            it.operationType == "Anulación de compra" && it.referenceId == "purchase-same-period-cancel"
        })
        assertEquals(2_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(0L, dao.findProduct(secondProduct.id)!!.stockMilliUnits)
    }

    @Test
    fun datedSaleAndPurchaseCancellationsReverseTheirOriginalPeriodEffects() = runBlocking {
        val originalMonth = LocalDate.now().minusMonths(1).withDayOfMonth(1)
        val originalAt = originalMonth.plusDays(5).atTime(10, 0).toString()
        val cancellationAt = LocalDate.now().withDayOfMonth(5).atTime(11, 0).toString()
        val originalStart = originalMonth.toString()
        val cancellationStart = LocalDate.now().withDayOfMonth(1).toString()
        val nextMonthStart = LocalDate.now().withDayOfMonth(1).plusMonths(1).toString()

        dao.createProductWithOpeningStock(product(stock = 2_000L))
        dao.createSaleWithLines(
            sale("sale-cross-period-cancel", 10_000L).copy(createdAt = originalAt),
            listOf(saleLine("sale-cross-period-cancel"))
        )
        dao.createPurchaseWithLines(
            PurchaseEntity(
                "purchase-cross-period-cancel", null, 10_000L, 0L, 10_000L,
                0L, 10_000L, "open", originalAt
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "line-purchase-cross-period-cancel", "purchase-cross-period-cancel",
                "product-1", "Producto de prueba", 1_000L, 10_000L, 10_000L
            ))
        )

        dao.cancelUnpaidSale("sale-cross-period-cancel", cancellationAt)
        dao.cancelUnpaidPurchase("purchase-cross-period-cancel", cancellationAt)

        val originalReport = dao.periodReport(originalStart, cancellationStart)
        val cancellationReport = dao.periodReport(cancellationStart, nextMonthStart)
        val originalProfit = dao.periodProfit(originalStart, cancellationStart)
        val cancellationProfit = dao.periodProfit(cancellationStart, nextMonthStart)
        val originalDemand = dao.productDemandBetween(originalStart, cancellationStart)
        val cancellationDemand = dao.productDemandBetween(cancellationStart, nextMonthStart)
        val movements = dao.stockMovementsForProduct("product-1")

        assertEquals("La venta debe conservarse en el mes original.", 10_000L, originalReport.salesCents)
        assertEquals("La compra debe conservarse en el mes original.", 10_000L, originalReport.purchasesCents)
        assertEquals("La anulación de venta debe fecharse en el mes real.", -10_000L, cancellationReport.salesCents)
        assertEquals("La anulación de compra debe fecharse en el mes real.", -10_000L, cancellationReport.purchasesCents)

        assertEquals("El COGS original debe permanecer en el mes de venta.", 5_000L, originalProfit.grossProfitCents)
        assertEquals("La reversión del COGS debe reflejarse en el mes de anulación.", -5_000L, cancellationProfit.grossProfitCents)
        assertTrue("El costo de venta debe ser confiable.", originalProfit.profitReliable)
        assertTrue("La reversión debe conservar la confiabilidad del costo.", cancellationProfit.profitReliable)

        assertEquals("La demanda original debe conservar las unidades vendidas.", 1_000L, originalDemand.single { it.productId == "product-1" }.soldMilliUnits)
        assertTrue("La anulación debe neutralizar la demanda del período en que ocurrió.", cancellationDemand.isEmpty())

        assertEquals("El inventario debe volver al saldo inicial tras ambas anulaciones.", 2_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("El costo promedio debe volver al valor previo a la compra anulada.", 5_000L, dao.findProduct("product-1")!!.costCents)
        assertTrue(movements.any { it.movementType == "SALE_CANCEL" && it.sourceId == "sale-cross-period-cancel" && it.createdAt == cancellationAt })
        assertTrue(movements.any { it.movementType == "PURCHASE_CANCEL" && it.sourceId == "purchase-cross-period-cancel" && it.createdAt == cancellationAt })

        val cancellationRows = dao.periodTransactionsPage(cancellationStart, nextMonthStart, 50, 0)
        assertTrue("El historial debe incluir la anulación de venta en su fecha real.", cancellationRows.any {
            it.referenceId == "sale-cross-period-cancel" && it.operationType.contains("anul", ignoreCase = true) &&
                it.occurredAt == cancellationAt
        })
        assertTrue("El historial debe incluir la anulación de compra en su fecha real.", cancellationRows.any {
            it.referenceId == "purchase-cross-period-cancel" && it.operationType.contains("anul", ignoreCase = true) &&
                it.occurredAt == cancellationAt
        })
    }

    @Test
    fun recipeProductionConsumesIngredientsAndAddsFinishedStockAtCalculatedCostAtomically() = runBlocking {
        val timestamp = now()
        val milk = product(10_000L).copy(id = "production-milk", sku = "MILK", name = "Leche", costCents = 100L, updatedAt = timestamp)
        val sugar = product(5_000L).copy(id = "production-sugar", sku = "SUGAR", name = "Azúcar", costCents = 50L, updatedAt = timestamp)
        val iceCream = product(0L).copy(id = "production-icecream", sku = "ICE", name = "Helado", costCents = 0L, updatedAt = timestamp)
        dao.createProductWithOpeningStock(milk)
        dao.createProductWithOpeningStock(sugar)
        dao.createProductWithOpeningStock(iceCream)

        val batch = ProductionBatchEntity(
            id = "production-batch-recipe",
            operationId = "production-operation-recipe",
            productId = iceCream.id,
            quantityMilliUnits = 10_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            additionalCostCents = 100L,
            mode = "recipe",
            notes = "Lote de prueba",
            createdAt = timestamp
        )
        val ingredients = listOf(
            ProductionConsumptionEntity("temp-milk", batch.id, milk.id, 2_000L, 0L, 0L),
            ProductionConsumptionEntity("temp-sugar", batch.id, sugar.id, 1_000L, 0L, 0L)
        )
        dao.registerProductionBatch(batch, ingredients)

        assertEquals(8_000L, dao.findProduct(milk.id)?.stockMilliUnits)
        assertEquals(4_000L, dao.findProduct(sugar.id)?.stockMilliUnits)
        assertEquals(10_000L, dao.findProduct(iceCream.id)?.stockMilliUnits)
        assertEquals(35L, dao.findProduct(iceCream.id)?.costCents)
        val saved = dao.productionBatchesPage(10, 0).single()
        assertEquals(350L, saved.totalCostCents)
        assertEquals(35L, saved.unitCostCents)
        assertEquals("DOP", saved.costCurrencyCode)
        val savedConsumptions = dao.productionConsumptionsForBatch(batch.id)
        assertEquals(2, savedConsumptions.size)
        assertTrue("Cada consumo debe conservar la moneda verificada de su costo.", savedConsumptions.all { it.costCurrencyCode == "DOP" })
        database.openHelper.writableDatabase.query(
            "SELECT costCurrencyCode FROM stock_movements WHERE sourceId = ? AND movementType = 'PRODUCTION_CONSUMPTION'",
            arrayOf(batch.id)
        ).use { cursor ->
            assertEquals(2, cursor.count)
            while (cursor.moveToNext()) assertEquals("DOP", cursor.getString(0))
        }
        database.openHelper.writableDatabase.query(
            "SELECT costCurrencyCode FROM stock_movements WHERE sourceId = ? AND movementType = 'PRODUCTION'",
            arrayOf(batch.id)
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("DOP", cursor.getString(0))
        }
        val reportStart = timestamp.take(10) + "T00:00:00"
        val reportEnd = LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val productionReportRow = dao.periodTransactionsPage(reportStart, reportEnd, 100, 0)
            .single { it.referenceId == batch.id }
        assertEquals("DOP", productionReportRow.currencyCode)
        val recentProductionRow = dao.recentBusinessActivities(100).single { it.referenceId == batch.id }
        assertEquals("DOP", recentProductionRow.currencyCode)
        val periodCurrencyStatus = dao.periodCurrencyStatus(
            timestamp.take(7) + "-01",
            LocalDate.parse(timestamp.take(7) + "-01").plusMonths(1).toString()
        )
        assertEquals("La moneda del costo de producción debe entrar en la validación del período.", "DOP", periodCurrencyStatus.currencyCode)
        assertEquals(1, periodCurrencyStatus.knownCurrencyCount)
        assertEquals(0, periodCurrencyStatus.unknownEntries)

        // La repetición de la misma operación confirmada debe ser idempotente y no fallar.
        dao.registerProductionBatch(batch, ingredients)
        assertEquals("Un reintento no debe volver a consumir ingredientes.", 8_000L, dao.findProduct(milk.id)?.stockMilliUnits)
        assertEquals("Un reintento no debe volver a producir unidades.", 10_000L, dao.findProduct(iceCream.id)?.stockMilliUnits)
    }

    @Test
    fun productionOperationIdCannotBeReusedWithDifferentInput() = runBlocking {
        val timestamp = now()
        val ingredient = product(5_000L).copy(
            id = "production-conflict-ingredient", sku = "PRODUCTION-CONFLICT-ING",
            name = "Ingrediente conflicto", costCents = 100L, updatedAt = timestamp
        )
        val output = product(0L).copy(
            id = "production-conflict-output", sku = "PRODUCTION-CONFLICT-OUT",
            name = "Producto conflicto", costCents = 0L, updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(ingredient)
        dao.createProductWithOpeningStock(output)
        val batch = ProductionBatchEntity(
            id = "production-conflict-batch",
            operationId = "production-conflict-operation",
            productId = output.id,
            quantityMilliUnits = 5_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            additionalCostCents = 0L,
            mode = "recipe",
            notes = "Entrada original",
            createdAt = timestamp
        )
        val lines = listOf(
            ProductionConsumptionEntity("production-conflict-line", batch.id, ingredient.id, 1_000L, 0L, 0L)
        )
        dao.registerProductionBatch(batch, lines)

        val conflictingRetry = runCatching {
            dao.registerProductionBatch(batch.copy(quantityMilliUnits = 6_000L), lines)
        }
        assertTrue("La misma clave no puede confirmar una producción con cantidad diferente.", conflictingRetry.isFailure)
        assertEquals(4_000L, dao.findProduct(ingredient.id)!!.stockMilliUnits)
        assertEquals(5_000L, dao.findProduct(output.id)!!.stockMilliUnits)
        assertEquals(1, dao.productionBatchesPage(20, 0).count { it.operationId == batch.operationId })
        assertEquals(1, dao.productionConsumptionsForBatch(batch.id).size)
    }

    @Test
    fun recipeProductionRollsBackEveryWriteWhenFinishedStockUpdateFails() = runBlocking {
        val timestamp = now()
        val milk = product(10_000L).copy(
            id = "production-rollback-milk", sku = "MILK-ROLLBACK",
            name = "Leche rollback", costCents = 100L, updatedAt = timestamp
        )
        val iceCream = product(0L).copy(
            id = "production-rollback-icecream", sku = "ICE-ROLLBACK",
            name = "Helado rollback", costCents = 0L, updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(milk)
        dao.createProductWithOpeningStock(iceCream)

        // Force a failure only after the DAO has inserted the batch/consumptions
        // and decremented the ingredient. The Room transaction must undo all of it.
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_finished_stock_update
            BEFORE UPDATE OF stockMilliUnits ON products
            WHEN NEW.id = 'production-rollback-icecream'
            BEGIN
                SELECT RAISE(ABORT, 'forced production output update failure');
            END
        """.trimIndent())

        val batch = ProductionBatchEntity(
            id = "production-rollback-batch",
            operationId = "production-rollback-operation",
            productId = iceCream.id,
            quantityMilliUnits = 5_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            additionalCostCents = 0L,
            mode = "recipe",
            notes = "Prueba de rollback",
            createdAt = timestamp
        )
        val ingredients = listOf(
            ProductionConsumptionEntity("rollback-milk-line", batch.id, milk.id, 2_000L, 0L, 0L)
        )

        val failure = runCatching { dao.registerProductionBatch(batch, ingredients) }
        assertTrue("La actualización forzada debe provocar un error.", failure.isFailure)
        assertEquals("El ingrediente debe recuperar su existencia original.", 10_000L, dao.findProduct(milk.id)?.stockMilliUnits)
        assertEquals("El producto terminado no debe recibir unidades.", 0L, dao.findProduct(iceCream.id)?.stockMilliUnits)
        assertEquals("El costo del producto terminado no debe cambiar.", 0L, dao.findProduct(iceCream.id)?.costCents)
        assertEquals("El lote debe revertirse.", 0, dao.productionBatchCount())
        assertTrue("Los consumos deben revertirse.", dao.productionConsumptionsForBatch(batch.id).isEmpty())
        assertTrue("No debe quedar movimiento parcial del lote.", dao.stockMovementsForProduct(milk.id).none { it.sourceId == batch.id })
        assertTrue("No debe quedar movimiento de entrada parcial.", dao.stockMovementsForProduct(iceCream.id).none { it.sourceId == batch.id })
    }

    @Test
    fun productionBatchAppearsInPeriodReportWithoutAffectingCashOrBalances() = runBlocking {
        val timestamp = now()
        val iceCream = product(0L).copy(
            id = "production-report-icecream", sku = "ICE-REPORT", name = "Helado para reporte",
            costCents = 0L, updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(iceCream)
        val batch = ProductionBatchEntity(
            id = "production-report-batch",
            operationId = "production-report-operation",
            productId = iceCream.id,
            quantityMilliUnits = 5_000L,
            totalCostCents = 1_000L,
            unitCostCents = 0L,
            mode = "quick",
            notes = "Lote para reporte",
            createdAt = timestamp
        )
        dao.registerProductionBatch(batch, emptyList())

        val date = timestamp.substring(0, 10)
        val rows = dao.periodTransactionsPage(
            "${date}T00:00:00",
            "${date}T23:59:59.999",
            100,
            0
        )
        val row = rows.single { it.referenceId == batch.id }
        assertEquals("Producción propia", row.operationType)
        assertEquals(1_000L, row.amountCents)
        assertEquals(0L, row.cashImpactCents)
        assertEquals(0L, row.balanceImpactCents)
        assertTrue(row.details.contains("Helado para reporte"))
        assertTrue(row.details.contains("Producción rápida"))
        assertTrue(row.details.contains("No desglosados en producción rápida"))
    }

    @Test
    fun quickProductionCanCreateFinishedProductWithIndependentSalePrice() = runBlocking {
        val timestamp = now()
        val created = product(0L).copy(
            id = "production-created-quick-product",
            sku = "PROD-CREATED-QUICK",
            name = "Producto creado en producción",
            costCents = 0L,
            priceCents = 5_500L,
            stockMilliUnits = 0L,
            updatedAt = timestamp
        )
        val batch = ProductionBatchEntity(
            id = "production-created-quick-batch",
            operationId = "production-created-quick-operation",
            productId = created.id,
            quantityMilliUnits = 3_000L,
            totalCostCents = 9_000L,
            unitCostCents = 0L,
            mode = "quick",
            notes = "Alta directa",
            createdAt = timestamp
        )

        dao.registerProductionBatch(batch, emptyList(), created)

        val saved = dao.findProduct(created.id)!!
        assertEquals("El producto nace con el precio de venta configurado.", 5_500L, saved.priceCents)
        assertEquals("El costo unitario se calcula desde el lote.", 3_000L, saved.costCents)
        assertEquals("Las unidades producidas entran al inventario.", 3_000L, saved.stockMilliUnits)
        assertEquals(created.id, dao.findActiveProductByBarcode(created.sku)?.id)
        val savedBatch = dao.productionBatchByOperationId(batch.operationId)!!
        assertEquals(9_000L, savedBatch.totalCostCents)
        assertEquals(3_000L, savedBatch.unitCostCents)

        dao.registerProductionBatch(batch, emptyList(), created)
        assertEquals("Un reintento no debe duplicar las existencias.", 3_000L, dao.findProduct(created.id)!!.stockMilliUnits)
        val changedPriceRetry = runCatching {
            dao.registerProductionBatch(batch, emptyList(), created.copy(priceCents = 5_501L))
        }
        assertTrue("Un reintento no puede alterar el precio del producto creado.", changedPriceRetry.isFailure)
        val changedDescriptionRetry = runCatching {
            dao.registerProductionBatch(batch, emptyList(), created.copy(description = "Descripción alterada"))
        }
        assertTrue("Un reintento no puede alterar la descripción del producto creado.", changedDescriptionRetry.isFailure)
        val changedLeadTimeRetry = runCatching {
            dao.registerProductionBatch(batch, emptyList(), created.copy(leadTimeDays = created.leadTimeDays + 1))
        }
        assertTrue("Un reintento no puede alterar el plazo de entrega del producto creado.", changedLeadTimeRetry.isFailure)
        assertEquals(5_500L, dao.findProduct(created.id)!!.priceCents)
        assertEquals("El retry no debe modificar los metadatos originales.", created.description, dao.findProduct(created.id)!!.description)
    }

    @Test
    fun recipeProductionCanCreateFinishedProductAndConsumeIngredientsAtomically() = runBlocking {
        val timestamp = now()
        val ingredient = product(5_000L).copy(
            id = "production-created-recipe-ingredient",
            sku = "PROD-CREATED-RECIPE-ING",
            name = "Ingrediente de prueba",
            costCents = 100L,
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(ingredient)
        val created = product(0L).copy(
            id = "production-created-recipe-product",
            sku = "PROD-CREATED-RECIPE",
            name = "Producto por receta",
            costCents = 0L,
            priceCents = 2_000L,
            stockMilliUnits = 0L,
            updatedAt = timestamp
        )
        val batch = ProductionBatchEntity(
            id = "production-created-recipe-batch",
            operationId = "production-created-recipe-operation",
            productId = created.id,
            quantityMilliUnits = 2_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            additionalCostCents = 100L,
            mode = "recipe",
            notes = "Producto creado por receta",
            createdAt = timestamp
        )
        val lines = listOf(
            ProductionConsumptionEntity("production-created-recipe-line", batch.id, ingredient.id, 2_000L, 0L, 0L)
        )

        dao.registerProductionBatch(batch, lines, created)

        assertEquals(150L, dao.findProduct(created.id)!!.costCents)
        assertEquals("La producción no debe sustituir el precio de venta.", 2_000L, dao.findProduct(created.id)!!.priceCents)
        assertEquals(2_000L, dao.findProduct(created.id)!!.stockMilliUnits)
        assertEquals(3_000L, dao.findProduct(ingredient.id)!!.stockMilliUnits)
        assertEquals(300L, dao.productionBatchByOperationId(batch.operationId)!!.totalCostCents)
        assertEquals(150L, dao.productionBatchByOperationId(batch.operationId)!!.unitCostCents)
    }

    @Test
    fun productionProductPriceEditIsUsedBySaleAndIncludedInCashLedger() = runBlocking {
        val timestamp = now()
        val finished = product(0L).copy(
            id = "production-edited-price-product",
            sku = "PROD-EDITED-PRICE",
            name = "Helado con precio actualizado",
            costCents = 100L,
            priceCents = 1_700L,
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(finished)
        dao.registerProductionBatch(
            ProductionBatchEntity(
                id = "production-edited-price-batch",
                operationId = "production-edited-price-operation",
                productId = finished.id,
                quantityMilliUnits = 5_000L,
                totalCostCents = 1_000L,
                unitCostCents = 0L,
                mode = "quick",
                notes = "",
                createdAt = timestamp
            ),
            emptyList()
        )

        assertEquals(1_700L, dao.findProduct(finished.id)!!.priceCents)
        assertEquals(5_000L, dao.findProduct(finished.id)!!.stockMilliUnits)

        assertEquals(
            1,
            dao.updateProductDetails(
                productId = finished.id,
                sku = finished.sku,
                name = finished.name,
                description = finished.description,
                costCents = finished.costCents,
                priceCents = 2_000L,
                costCurrencyCode = "DOP",
                priceCurrencyCode = "DOP",
                leadTimeDays = finished.leadTimeDays,
                safetyStockDays = finished.safetyStockDays,
                updatedAt = now()
            )
        )
        val edited = dao.findProduct(finished.id)!!
        assertEquals(2_000L, edited.priceCents)
        assertEquals(5_000L, edited.stockMilliUnits)

        val saleId = "production-edited-price-cash-sale"
        val sale = sale(saleId, 2_000L).copy(createdAt = timestamp)
        val line = saleLine(saleId).copy(
            productId = finished.id,
            description = edited.name,
            unitPriceCents = edited.priceCents,
            lineTotalCents = edited.priceCents,
            unitCostCents = edited.costCents
        )
        dao.createSaleWithInitialPayment(
            sale = sale,
            lines = listOf(line),
            initialPaymentCents = 2_000L,
            paidAt = timestamp,
            paymentMethod = "Efectivo"
        )

        val savedSale = dao.saleById(saleId)!!
        assertEquals(2_000L, savedSale.totalCents)
        assertEquals(2_000L, savedSale.paidCents)
        assertEquals(0L, savedSale.balanceCents)
        assertEquals(2_000L, dao.paymentHistoryForSale(saleId).single().amountCents)

        val date = timestamp.substring(0, 10)
        val end = LocalDate.parse(date).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(date + "T00:00:00", end)
        assertEquals(2_000L, report.cashCollectionsCents)
        assertEquals(2_000L, report.cashAvailableCents)
        val cashEntry = dao.periodTransactionsPage(date, end, 100, 0).single {
            it.referenceId == saleId
        }
        assertEquals(2_000L, cashEntry.cashImpactCents)
        // Re-reading the same period must not duplicate the collection.
        val repeatedReport = dao.periodReport(date + "T00:00:00", end)
        assertEquals(2_000L, repeatedReport.cashCollectionsCents)
        assertEquals(2_000L, repeatedReport.cashAvailableCents)
        assertEquals(
            1,
            dao.periodTransactionsPage(date, end, 100, 0).count { it.referenceId == saleId }
        )
    }

    @Test
    fun quickProductionAddsFinishedStockAndUsesWeightedAverageCost() = runBlocking {
        val timestamp = now()
        val iceCream = product(5_000L).copy(
            id = "production-quick-icecream", sku = "ICE-QUICK", name = "Helado rápido",
            costCents = 100L, updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(iceCream)
        val batch = ProductionBatchEntity(
            id = "production-batch-quick",
            operationId = "production-operation-quick",
            productId = iceCream.id,
            quantityMilliUnits = 5_000L,
            totalCostCents = 1_000L,
            unitCostCents = 0L,
            mode = "quick",
            notes = "",
            createdAt = timestamp
        )
        dao.registerProductionBatch(batch, emptyList())
        val updated = dao.findProduct(iceCream.id)!!
        assertEquals(10_000L, updated.stockMilliUnits)
        assertEquals(150L, updated.costCents)
        assertEquals(1, dao.productionBatchCount())
    }

    @Test
    fun productionRejectsIngredientsWithDifferentCostCurrenciesWithoutChangingInventory() = runBlocking {
        val timestamp = now()
        val finished = product(stock = 0L).copy(
            id = "production-currency-finished",
            sku = "PROD-CURRENCY",
            name = "Producto terminado DOP",
            costCents = 0L,
            costCurrencyCode = "DOP",
            updatedAt = timestamp
        )
        val ingredient = product(stock = 5_000L).copy(
            id = "production-currency-ingredient",
            sku = "ING-CURRENCY",
            name = "Ingrediente USD",
            costCurrencyCode = "USD",
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(finished)
        dao.createProductWithOpeningStock(ingredient)

        val batch = ProductionBatchEntity(
            id = "production-currency-batch",
            operationId = "production-currency-operation",
            productId = finished.id,
            quantityMilliUnits = 1_000L,
            totalCostCents = 0L,
            unitCostCents = 0L,
            mode = "recipe",
            notes = "",
            createdAt = timestamp
        )
        val consumption = ProductionConsumptionEntity(
            id = "production-currency-consumption",
            batchId = batch.id,
            productId = ingredient.id,
            quantityMilliUnits = 1_000L,
            unitCostCents = ingredient.costCents,
            totalCostCents = 0L
        )

        val failure = runCatching {
            dao.registerProductionBatch(batch, listOf(consumption))
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(5_000L, dao.findProduct(ingredient.id)!!.stockMilliUnits)
        assertEquals(0L, dao.findProduct(finished.id)!!.stockMilliUnits)
        assertEquals(0, dao.productionBatchCount())
        assertTrue(dao.stockMovementsForProduct(ingredient.id).none { it.sourceId == batch.id })
        assertTrue(dao.stockMovementsForProduct(finished.id).none { it.sourceId == batch.id })
    }

    @Test
    fun retryingSameProductionBatchOperationDoesNotDuplicateFinishedStockOrCost() = runBlocking {
        val timestamp = now()
        val finished = product(5_000L).copy(
            id = "production-retry-finished",
            sku = "PROD-RETRY",
            name = "Producto terminado",
            costCents = 100L,
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(finished)
        val batch = ProductionBatchEntity(
            id = "production-retry-batch",
            operationId = "production-retry-operation",
            productId = finished.id,
            quantityMilliUnits = 5_000L,
            totalCostCents = 1_000L,
            unitCostCents = 0L,
            mode = "quick",
            notes = "Reintento controlado",
            createdAt = timestamp
        )

        dao.registerProductionBatch(batch, emptyList())
        dao.registerProductionBatch(batch, emptyList())

        val saved = dao.findProduct(finished.id)!!
        assertEquals(10_000L, saved.stockMilliUnits)
        assertEquals(150L, saved.costCents)
        assertEquals(1, dao.productionBatchCount())
        assertEquals(1, dao.stockMovementsForProduct(finished.id).count {
            it.movementType == "PRODUCTION" && it.sourceId == batch.id
        })
    }

    @Test
    fun partialSaleWithInitialPaymentIsAtomicAndRetryDoesNotDuplicateRows() = runBlocking {
        val timestamp = now()
        dao.insertCustomer(CustomerEntity(
            id = "customer-sale-partial-1000",
            name = "Cliente venta parcial",
            document = null,
            phone = "",
            address = "",
            createdAt = timestamp
        ))
        dao.createProductWithOpeningStock(product(stock = 20_000L))
        val saleId = "sale-partial-1000"
        val sale = sale(saleId, 100_000L).copy(
            customerId = "customer-sale-partial-1000",
            createdAt = timestamp,
            dueAt = "2027-01-30"
        )
        val line = SaleLineEntity(
            id = "line-$saleId",
            saleId = saleId,
            productId = "product-1",
            description = "Producto de prueba",
            quantityMilliUnits = 10_000L,
            unitPriceCents = 10_000L,
            lineTotalCents = 100_000L,
            unitCostCents = 5_000L,
            costSnapshotKnown = true
        )

        // Force a failure after sale/inventory writes and verify full rollback.
        val failed = runCatching {
            dao.createSaleWithInitialPayment(
                sale, listOf(line), 50_000L, timestamp, "Método inválido"
            )
        }
        assertTrue(failed.exceptionOrNull() is SaleSaveException)
        assertEquals(
            "RECORD_INITIAL_COLLECTION_AND_UPDATE_RECEIVABLE",
            (failed.exceptionOrNull() as SaleSaveException).stage
        )
        assertTrue(dao.saleById(saleId) == null)
        assertTrue(dao.saleLinesForSale(saleId).isEmpty())
        assertTrue(dao.paymentHistoryForSale(saleId).isEmpty())
        assertEquals(20_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.sourceId == saleId })

        // Valid retry: RD$1,000 sale, RD$500 collected, RD$500 remains in CxC.
        dao.createSaleWithInitialPayment(
            sale, listOf(line), 50_000L, timestamp, "Efectivo"
        )

        val saved = dao.saleById(saleId)!!
        assertEquals(100_000L, saved.totalCents)
        assertEquals(50_000L, saved.paidCents)
        assertEquals(50_000L, saved.balanceCents)
        assertEquals("partial", saved.status)
        assertEquals("2027-01-30", saved.dueAt)
        val payments = dao.paymentHistoryForSale(saleId)
        assertEquals(1, payments.size)
        assertEquals(50_000L, payments.single().amountCents)
        assertEquals("Efectivo", payments.single().paymentMethod)
        assertEquals(10_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(1, dao.stockMovementsForProduct("product-1").count {
            it.sourceId == saleId && it.movementType == "SALE"
        })

        val statement = dao.customerAccountStatement("customer-sale-partial-1000")
        assertEquals(100_000L, statement.sumOf { it.debitCents })
        assertEquals(50_000L, statement.sumOf { it.creditCents })
        assertEquals(50_000L, statement.sumOf { it.debitCents - it.creditCents })
    }

    @Test
    fun retryingSameOpeningBalancesAndExpenseDoesNotCreateDuplicates() = runBlocking {
        val timestamp = now()
        val date = monthStart()
        val cashOpening = CashOpeningBalanceEntity(
            id = "retry-cash-opening",
            businessDate = date,
            amountCents = 25_000L,
            note = "Apertura caja idempotente",
            createdAt = timestamp
        )
        val bankOpening = BankOpeningBalanceEntity(
            id = "retry-bank-opening",
            businessDate = date,
            amountCents = 75_000L,
            note = "Apertura banco idempotente",
            createdAt = timestamp
        )
        val expense = ExpenseEntity(
            id = "retry-expense",
            category = "Operativo",
            description = "Gasto idempotente",
            amountCents = 1_250L,
            occurredAt = timestamp,
            paymentMethod = "Efectivo",
            note = "Reintento controlado",
            createdAt = timestamp
        )

        dao.recordCashOpeningBalance(cashOpening)
        dao.recordCashOpeningBalance(cashOpening)
        dao.recordBankOpeningBalance(bankOpening)
        dao.recordBankOpeningBalance(bankOpening)
        dao.recordExpense(expense)
        dao.recordExpense(expense)

        assertEquals(1, dao.cashOpeningBalanceOperationCount(cashOpening.id))
        assertEquals(1, dao.bankOpeningBalanceOperationCount(bankOpening.id))
        assertEquals(1, dao.expenseOperationCount(expense.id))
        assertEquals(25_000L, dao.cashOpeningBalancesForDate(date).single().amountCents)
        assertEquals(75_000L, dao.bankOpeningBalancesForDate(date).single().amountCents)
    }

    @Test
    fun retryingSameCustomerAndSupplierPaymentIsIdempotent() = runBlocking {
        val timestamp = now()
        val saleId = "retry-customer-payment"
        dao.insertSale(sale(saleId, 10_000L))
        val firstCustomerPayment = dao.registerPayment(
            saleId, 2_500L, timestamp, "Abono de prueba",
            externalReference = "retry-customer-payment-operation",
            paymentMethod = "Efectivo"
        )
        assertTrue(firstCustomerPayment is PaymentValidation.Accepted)

        val duplicateCustomerPayment = dao.registerPayment(
            saleId, 2_500L, timestamp, "Abono de prueba",
            externalReference = "retry-customer-payment-operation",
            paymentMethod = "Efectivo"
        )
        assertTrue("El reintento exacto del cobro debe devolver Accepted.",
            duplicateCustomerPayment is PaymentValidation.Accepted)
        assertEquals(1, dao.paymentHistoryForSale(saleId).count {
            it.externalReference == "retry-customer-payment-operation"
        })
        assertEquals(2_500L, dao.findSale(saleId)!!.paidCents)
        assertEquals(7_500L, dao.findSale(saleId)!!.balanceCents)

        val purchaseId = "retry-supplier-payment"
        dao.insertPurchase(PurchaseEntity(
            id = purchaseId, supplierId = null,
            subtotalCents = 10_000L, discountCents = 0L, totalCents = 10_000L,
            paidCents = 0L, balanceCents = 10_000L, status = "open", createdAt = timestamp
        ))
        val firstSupplierPayment = dao.registerSupplierPayment(
            purchaseId, 3_000L, timestamp, "Pago de prueba",
            externalReference = "retry-supplier-payment-operation",
            paymentMethod = "Efectivo"
        )
        assertTrue(firstSupplierPayment is PaymentValidation.Accepted)

        val duplicateSupplierPayment = dao.registerSupplierPayment(
            purchaseId, 3_000L, timestamp, "Pago de prueba",
            externalReference = "retry-supplier-payment-operation",
            paymentMethod = "Efectivo"
        )
        assertTrue("El reintento exacto del pago al proveedor debe devolver Accepted.",
            duplicateSupplierPayment is PaymentValidation.Accepted)
        assertEquals(1, dao.supplierPaymentsForPurchase(purchaseId).count {
            it.externalReference == "retry-supplier-payment-operation"
        })
        assertEquals(3_000L, dao.findPurchase(purchaseId)!!.paidCents)
        assertEquals(7_000L, dao.findPurchase(purchaseId)!!.balanceCents)
    }

    @Test
    fun openingStockCannotBeRegisteredRetroactivelyInAClosedMonth() = runBlocking {
        val closedMonth = LocalDate.now().minusMonths(1)
            .format(DateTimeFormatter.ofPattern("yyyy-MM"))
        dao.closePeriod(closedMonth, now())
        val oldTimestamp = "$closedMonth-15T12:00:00"
        val retroactiveProduct = product(stock = 1_200L).copy(
            id = "product-opening-closed",
            sku = "SKU-OPENING-CLOSED",
            name = "Producto retroactivo",
            updatedAt = oldTimestamp
        )

        val attempt = runCatching { dao.createProductWithOpeningStock(retroactiveProduct) }

        assertTrue("No se debe insertar existencia inicial en un mes cerrado.", attempt.isFailure)
        assertEquals(null, dao.findProduct(retroactiveProduct.id))
        assertTrue(dao.stockMovementsForProduct(retroactiveProduct.id).isEmpty())
    }

    @Test
    fun openingBalancesExpensesAndStockAdjustmentsRejectReusedOperationIdsWithDifferentPayloads() = runBlocking {
        val timestamp = now()
        val businessDate = LocalDate.now().toString()

        val cashOpening = CashOpeningBalanceEntity(
            id = "idempotency-cash-opening", businessDate = businessDate,
            amountCents = 12_000L, note = "Apertura", createdAt = timestamp
        )
        dao.recordCashOpeningBalance(cashOpening)
        dao.recordCashOpeningBalance(cashOpening)
        assertEquals(1, dao.cashOpeningBalancesForDate(businessDate).count { it.id == cashOpening.id })
        assertTrue(runCatching {
            dao.recordCashOpeningBalance(cashOpening.copy(amountCents = 13_000L))
        }.isFailure)

        val bankOpening = BankOpeningBalanceEntity(
            id = "idempotency-bank-opening", businessDate = businessDate,
            amountCents = 22_000L, note = "Banco", createdAt = timestamp
        )
        dao.recordBankOpeningBalance(bankOpening)
        dao.recordBankOpeningBalance(bankOpening)
        assertEquals(1, dao.bankOpeningBalancesForDate(businessDate).count { it.id == bankOpening.id })
        assertTrue(runCatching {
            dao.recordBankOpeningBalance(bankOpening.copy(note = "Otra apertura"))
        }.isFailure)

        val expense = ExpenseEntity(
            id = "idempotency-expense", category = "Transporte", description = "Entrega",
            amountCents = 1_500L, occurredAt = timestamp, paymentMethod = "Efectivo",
            note = "Ruta", createdAt = timestamp
        )
        dao.recordExpense(expense)
        dao.recordExpense(expense)
        assertEquals(1, dao.expensesBetween(
            businessDate + "T00:00:00", LocalDate.now().plusDays(1).toString() + "T00:00:00"
        ).count { it.id == expense.id })
        assertTrue(runCatching {
            dao.recordExpense(expense.copy(amountCents = 1_600L))
        }.isFailure)

        dao.createProductWithOpeningStock(product(stock = 5_000L).copy(updatedAt = timestamp))
        dao.adjustStock("product-1", 1_000L, "Conteo físico", timestamp, "idempotency-adjustment")
        dao.adjustStock("product-1", 1_000L, "Conteo físico", timestamp, "idempotency-adjustment")
        assertEquals(6_000L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(1, dao.stockMovementsForProduct("product-1").count {
            it.movementType == "ADJUSTMENT" && it.sourceId == "idempotency-adjustment"
        })
        assertTrue(runCatching {
            dao.adjustStock("product-1", 2_000L, "Conteo físico", timestamp, "idempotency-adjustment")
        }.isFailure)
        assertEquals(6_000L, dao.findProduct("product-1")!!.stockMilliUnits)
    }

    @Test
    fun openingBalancePaymentsAreIdempotentAndExternalReferencesCannotBeReused() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-opening-idempotency", timestamp)
        val businessDate = timestamp.take(10)
        val customer = CustomerEntity(
            id = "idem-opening-customer", name = "Cliente idempotencia",
            createdAt = timestamp, openingBalanceCents = 10_000L,
            openingBalanceAt = businessDate, currencyCode = "DOP"
        )
        val otherCustomer = CustomerEntity(
            id = "idem-opening-customer-other", name = "Otro cliente",
            createdAt = timestamp, openingBalanceCents = 10_000L,
            openingBalanceAt = businessDate
        )
        val supplier = SupplierEntity(
            id = "idem-opening-supplier", name = "Proveedor idempotencia",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 10_000L, openingBalanceAt = businessDate,
            currencyCode = "DOP"
        )
        val otherSupplier = SupplierEntity(
            id = "idem-opening-supplier-other", name = "Otro proveedor",
            document = null, phone = "", address = "", createdAt = timestamp,
            openingBalanceCents = 10_000L, openingBalanceAt = businessDate,
            currencyCode = "DOP"
        )
        dao.insertCustomer(customer)
        dao.insertCustomer(otherCustomer)
        dao.insertSupplier(supplier)
        dao.insertSupplier(otherSupplier)

        val customerFirst = dao.registerCustomerOpeningBalancePayment(
            customer.id, 2_500L, timestamp, "Abono", "customer-opening-retry", "Transferencia", bankAccountId
        )
        val customerRetry = dao.registerCustomerOpeningBalancePayment(
            customer.id, 2_500L, timestamp, "Abono", "customer-opening-retry", "Transferencia", bankAccountId
        )
        assertTrue(customerFirst is PaymentValidation.Accepted)
        assertTrue(customerRetry is PaymentValidation.Accepted)
        val customerOpeningPayment = dao.customerOpeningBalancePaymentHistory(customer.id).single()
        val customerOpeningMovement = dao.bankAccountMovementByReference(
            "CUSTOMER_OPENING_PAYMENT", customerOpeningPayment.id, "CUSTOMER_OPENING_PAYMENT"
        )!!
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET amountCents = amountCents + 1 WHERE id = ?",
            arrayOf(customerOpeningMovement.id)
        )
        assertTrue("El reintento del abono inicial debe rechazar un movimiento bancario alterado.", runCatching {
            dao.registerCustomerOpeningBalancePayment(
                customer.id, 2_500L, timestamp, "Abono", "customer-opening-retry", "Transferencia", bankAccountId
            )
        }.isFailure)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET amountCents = amountCents - 1 WHERE id = ?",
            arrayOf(customerOpeningMovement.id)
        )
        assertEquals(2_500L, dao.customerOpeningBalancePaymentsTotal(customer.id))
        assertEquals(1, dao.customerOpeningBalancePaymentHistory(customer.id).count {
            it.externalReference == "customer-opening-retry"
        })
        assertTrue(runCatching {
            dao.registerCustomerOpeningBalancePayment(
                customer.id, 3_000L, timestamp, "Abono", "customer-opening-retry", "Efectivo"
            )
        }.isFailure)
        assertTrue(runCatching {
            dao.registerCustomerOpeningBalancePayment(
                otherCustomer.id, 2_500L, timestamp, "Abono", "customer-opening-retry", "Efectivo"
            )
        }.isFailure)

        val supplierFirst = dao.registerSupplierOpeningBalancePayment(
            supplier.id, 3_500L, timestamp, "Pago", "supplier-opening-retry", "Transferencia", bankAccountId
        )
        val supplierRetry = dao.registerSupplierOpeningBalancePayment(
            supplier.id, 3_500L, timestamp, "Pago", "supplier-opening-retry", "Transferencia", bankAccountId
        )
        assertTrue(supplierFirst is PaymentValidation.Accepted)
        assertTrue(supplierRetry is PaymentValidation.Accepted)
        val supplierOpeningPayment = dao.supplierOpeningBalancePaymentHistory(supplier.id).single()
        val supplierOpeningMovement = dao.bankAccountMovementByReference(
            "SUPPLIER_OPENING_PAYMENT", supplierOpeningPayment.id, "SUPPLIER_OPENING_PAYMENT"
        )!!
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET occurredAt = ? WHERE id = ?",
            arrayOf(LocalDateTime.parse(timestamp).plusSeconds(1).toString(), supplierOpeningMovement.id)
        )
        assertTrue("El reintento del pago de saldo inicial debe rechazar una fecha bancaria alterada.", runCatching {
            dao.registerSupplierOpeningBalancePayment(
                supplier.id, 3_500L, timestamp, "Pago", "supplier-opening-retry", "Transferencia", bankAccountId
            )
        }.isFailure)
        database.openHelper.writableDatabase.execSQL(
            "UPDATE bank_account_movements SET occurredAt = ? WHERE id = ?",
            arrayOf(timestamp, supplierOpeningMovement.id)
        )
        assertEquals(3_500L, dao.supplierOpeningBalancePaymentsTotal(supplier.id))
        assertEquals(1, dao.supplierOpeningBalancePaymentHistory(supplier.id).count {
            it.externalReference == "supplier-opening-retry"
        })
        assertTrue(runCatching {
            dao.registerSupplierOpeningBalancePayment(
                supplier.id, 4_000L, timestamp, "Pago", "supplier-opening-retry", "Transferencia", bankAccountId
            )
        }.isFailure)
        assertTrue(runCatching {
            dao.registerSupplierOpeningBalancePayment(
                otherSupplier.id, 3_500L, timestamp, "Pago", "supplier-opening-retry", "Transferencia", bankAccountId
            )
        }.isFailure)
    }

    @Test
    fun stockAdjustmentRollsBackStockWhenMovementInsertFails() = runBlocking {
        val timestamp = now()
        val item = product(stock = 4_000L).copy(
            id = "adjustment-atomic-product", sku = "ADJUSTMENT-ATOMIC",
            name = "Producto ajuste atómico", updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(item)
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_adjustment_movement_insert
            BEFORE INSERT ON stock_movements
            WHEN NEW.movementType = 'ADJUSTMENT'
            BEGIN
                SELECT RAISE(ABORT, 'forced adjustment movement insert failure');
            END
        """.trimIndent())

        val attempt = runCatching {
            dao.adjustStock(
                item.id, 1_500L, "Conteo físico", timestamp, "adjustment-atomic-operation"
            )
        }
        assertTrue("El trigger debe provocar el fallo de la operación.", attempt.isFailure)
        assertEquals("El stock debe revertirse junto con el movimiento fallido.",
            4_000L, dao.findProduct(item.id)!!.stockMilliUnits)
        assertTrue(dao.stockMovementsForProduct(item.id).none {
            it.movementType == "ADJUSTMENT" && it.sourceId == "adjustment-atomic-operation"
        })
    }

    @Test
    fun purchaseWithInitialPaymentRollsBackPurchaseInventoryAndLedgerWhenPaymentInsertFails() = runBlocking {
        val timestamp = now()
        val item = product(stock = 0L).copy(
            id = "purchase-atomic-product", sku = "PURCHASE-ATOMIC",
            name = "Producto compra atómica", updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(item)
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_initial_supplier_payment
            BEFORE INSERT ON supplier_payments
            BEGIN
                SELECT RAISE(ABORT, 'forced supplier payment insert failure');
            END
        """.trimIndent())

        val purchaseId = "purchase-atomic-initial-payment"
        val attempt = runCatching {
            dao.createPurchaseWithInitialPayment(
                PurchaseEntity(
                    id = purchaseId, supplierId = null, subtotalCents = 10_000L,
                    discountCents = 0L, totalCents = 10_000L, paidCents = 0L,
                    balanceCents = 10_000L, status = "open", createdAt = timestamp,
                    dueAt = LocalDate.now().plusDays(30).toString()
                ),
                listOf(PurchaseLineEntity(
                    id = "purchase-atomic-line", purchaseId = purchaseId,
                    productId = item.id, description = item.name,
                    quantityMilliUnits = 1_000L, unitCostCents = 10_000L,
                    lineTotalCents = 10_000L
                )),
                initialPaymentCents = 2_500L,
                paidAt = timestamp,
                paymentMethod = "Efectivo"
            )
        }

        assertTrue("El trigger debe provocar el fallo al insertar el abono.", attempt.isFailure)
        assertEquals(null, dao.purchaseById(purchaseId))
        assertEquals(0L, dao.findProduct(item.id)!!.stockMilliUnits)
        assertTrue(dao.stockMovementsForProduct(item.id).none {
            it.movementType == "PURCHASE" && it.sourceId == purchaseId
        })
        assertTrue(dao.supplierPaymentsForPurchase(purchaseId).isEmpty())
    }

    @Test
    fun supplierRefundIsSubtractedFromHistoricalPaymentsInPayablesAging() = runBlocking {
        val timestamp = now()
        val item = product(0L).copy(
            id = "supplier-refund-aging-product",
            sku = "SUPPLIER-REFUND-AGING",
            name = "Producto devolución y antigüedad",
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(item)
        dao.insertSupplier(SupplierEntity(
            id = "supplier-refund-aging-vendor",
            name = "Proveedor devolución y antigüedad",
            document = null, phone = "", address = "", createdAt = timestamp
        ))
        val purchaseId = "supplier-refund-aging-purchase"
        val lineId = "supplier-refund-aging-line"
        dao.createPurchaseWithLines(
            PurchaseEntity(
                id = purchaseId, supplierId = "supplier-refund-aging-vendor", subtotalCents = 5_000L,
                discountCents = 0L, totalCents = 5_000L, paidCents = 0L,
                balanceCents = 5_000L, status = "open", createdAt = timestamp,
                dueAt = LocalDate.now().minusDays(2).toString()
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                id = lineId, purchaseId = purchaseId, productId = item.id,
                description = item.name, quantityMilliUnits = 1_000L,
                unitCostCents = 5_000L, lineTotalCents = 5_000L
            ))
        )
        assertTrue(
            dao.registerSupplierPayment(
                purchaseId, 4_000L, timestamp, "Abono parcial",
                paymentMethod = "Efectivo"
            ) is PaymentValidation.Accepted
        )
        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                id = "supplier-refund-aging-return", purchaseId = purchaseId,
                amountCents = 2_000L, settlement = "refund",
                reason = "Reembolso parcial del proveedor", createdAt = timestamp,
                paymentMethod = "Transferencia"
            ),
            listOf(PurchaseReturnLineEntity(
                id = "supplier-refund-aging-return-line",
                returnId = "supplier-refund-aging-return",
                purchaseLineId = lineId, productId = item.id,
                quantityMilliUnits = 400L, amountCents = 2_000L
            ))
        )

        val purchase = dao.purchaseById(purchaseId)!!
        assertEquals(3_000L, purchase.totalCents)
        assertEquals(2_000L, purchase.paidCents)
        assertEquals(1_000L, purchase.balanceCents)
        val aging = dao.payablesAging(LocalDate.now().toString())
            .firstOrNull { it.purchaseId == purchaseId }
            ?: throw AssertionError("La factura con reembolso y saldo pendiente debe aparecer en antigüedad de proveedores.")
        assertEquals(2_000L, aging.paidCents)
        assertEquals(1_000L, aging.balanceCents)
        assertEquals(2, aging.overdueDays)
    }

    @Test
    fun saleAndPurchaseReturnsRollbackStockAndBalancesWhenMovementInsertFails() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val sale = SaleEntity("return-atomic-sale", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", timestamp, currencyCode = "DOP")
        val soldLine = saleLine(sale.id)
        dao.createSaleWithLines(sale, listOf(soldLine))
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_return_stock_movement BEFORE INSERT ON stock_movements
            WHEN NEW.movementType IN ('SALE_RETURN', 'PURCHASE_RETURN')
            BEGIN SELECT RAISE(ABORT, 'forced return movement failure'); END
        """.trimIndent())
        val saleAttempt = runCatching {
            dao.createSaleReturn(
                SaleReturnEntity("return-atomic-sale-return", sale.id, 5_000L, "credit", "Prueba atómica", timestamp),
                listOf(SaleReturnLineEntity("return-atomic-sale-line", "return-atomic-sale-return", soldLine.id, "product-1", 500L, 5_000L, 2_500L, "restock"))
            )
        }
        assertTrue("El trigger debe abortar la devolución de venta.", saleAttempt.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(10_000L, dao.saleById(sale.id)!!.totalCents)
        assertEquals(0, dao.saleReturnCount(sale.id))
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_return_stock_movement")
        val item = product(0L).copy(id = "return-atomic-purchase-product", sku = "RETURN-ATOMIC", name = "Producto devolución proveedor", updatedAt = timestamp)
        dao.createProductWithOpeningStock(item)
        val purchaseId = "return-atomic-purchase"
        val lineId = "return-atomic-purchase-line"
        dao.createPurchaseWithLines(
            PurchaseEntity(purchaseId, null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity(lineId, purchaseId, item.id, item.name, 1_000L, 5_000L, 5_000L))
        )
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_purchase_return_stock_movement BEFORE INSERT ON stock_movements
            WHEN NEW.movementType = 'PURCHASE_RETURN'
            BEGIN SELECT RAISE(ABORT, 'forced supplier return movement failure'); END
        """.trimIndent())
        val purchaseAttempt = runCatching {
            dao.createPurchaseReturn(
                PurchaseReturnEntity("return-atomic-purchase-return", purchaseId, 2_500L, "credit", "Prueba atómica proveedor", timestamp),
                listOf(PurchaseReturnLineEntity("return-atomic-purchase-return-line", "return-atomic-purchase-return", lineId, item.id, 500L, 2_500L))
            )
        }
        assertTrue("El trigger debe abortar la devolución al proveedor.", purchaseAttempt.isFailure)
        assertEquals(1_000L, dao.findProduct(item.id)!!.stockMilliUnits)
        assertEquals(5_000L, dao.purchaseById(purchaseId)!!.totalCents)
        assertEquals(0, dao.purchaseReturnCount(purchaseId))
    }

    @Test
    fun customerAndSupplierPaymentReversalsRollbackWhenCompensatingInsertFails() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val sale = SaleEntity("reversal-atomic-sale", null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", timestamp, currencyCode = "DOP")
        dao.createSaleWithLines(sale, listOf(saleLine(sale.id)))
        assertTrue(dao.registerPayment(sale.id, 2_500L, timestamp, "Cobro original", externalReference = "reversal-atomic-customer") is PaymentValidation.Accepted)
        val customerPayment = dao.paymentHistoryForSale(sale.id).single()
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_customer_payment_reversal BEFORE INSERT ON payments
            WHEN NEW.externalReference = 'REVERSAL:${customerPayment.id}'
            BEGIN SELECT RAISE(ABORT, 'forced customer reversal failure'); END
        """.trimIndent())
        val customerAttempt = runCatching { dao.reverseSalePayment(customerPayment.id, timestamp, "Prueba rollback") }
        assertTrue(customerAttempt.isFailure)
        assertEquals(2_500L, dao.saleById(sale.id)!!.paidCents)
        assertEquals(7_500L, dao.saleById(sale.id)!!.balanceCents)
        assertEquals(1, dao.paymentHistoryForSale(sale.id).size)
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_customer_payment_reversal")
        val item = product(0L).copy(id = "reversal-atomic-purchase-product", sku = "REVERSAL-ATOMIC", name = "Producto pago proveedor", updatedAt = timestamp)
        dao.createProductWithOpeningStock(item)
        val purchaseId = "reversal-atomic-purchase"
        dao.createPurchaseWithLines(
            PurchaseEntity(purchaseId, null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity("reversal-atomic-purchase-line", purchaseId, item.id, item.name, 1_000L, 5_000L, 5_000L))
        )
        assertTrue(dao.registerSupplierPayment(purchaseId, 2_500L, timestamp, "Pago original", externalReference = "reversal-atomic-supplier") is PaymentValidation.Accepted)
        val supplierPayment = dao.supplierPaymentsForPurchase(purchaseId).single()
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_supplier_payment_reversal BEFORE INSERT ON supplier_payments
            WHEN NEW.externalReference = 'REVERSAL:${supplierPayment.id}'
            BEGIN SELECT RAISE(ABORT, 'forced supplier reversal failure'); END
        """.trimIndent())
        val supplierAttempt = runCatching { dao.reverseSupplierPayment(supplierPayment.id, timestamp, "Prueba rollback proveedor") }
        assertTrue(supplierAttempt.isFailure)
        assertEquals(2_500L, dao.purchaseById(purchaseId)!!.paidCents)
        assertEquals(2_500L, dao.purchaseById(purchaseId)!!.balanceCents)
        assertEquals(1, dao.supplierPaymentsForPurchase(purchaseId).size)
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_supplier_payment_reversal")
        val reversalTimestamp = LocalDateTime.parse(timestamp).plusSeconds(1).toString()
        assertTrue(dao.reverseSupplierPayment(supplierPayment.id, reversalTimestamp, "Prueba rollback proveedor"))
        val supplierHistoryAfterReversal = dao.supplierPaymentsForPurchase(purchaseId)
        assertEquals(2, supplierHistoryAfterReversal.size)
        assertEquals(0L, supplierHistoryAfterReversal.sumOf { it.amountCents })
        assertTrue("El reintento exacto de reversión de proveedor debe ser idempotente.",
            dao.reverseSupplierPayment(supplierPayment.id, reversalTimestamp, "Prueba rollback proveedor"))
        assertTrue("Una reversión de proveedor con motivo diferente debe rechazarse.",
            runCatching { dao.reverseSupplierPayment(supplierPayment.id, reversalTimestamp, "Motivo distinto") }.isFailure)
        assertEquals(2, dao.supplierPaymentsForPurchase(purchaseId).size)
    }
    @Test
    fun saleAndPurchaseCancellationRollbackStockAndStatusWhenLedgerInsertFails() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val saleId = "cancel-atomic-sale"
        dao.createSaleWithLines(sale(saleId, 10_000L), listOf(saleLine(saleId)))
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_sale_cancel_movement BEFORE INSERT ON stock_movements
            WHEN NEW.movementType = 'SALE_CANCEL'
            BEGIN SELECT RAISE(ABORT, 'forced sale cancellation ledger failure'); END
        """.trimIndent())
        val saleAttempt = runCatching { dao.cancelUnpaidSale(saleId, timestamp) }
        assertTrue("El fallo del asiento debe abortar la anulación de venta.", saleAttempt.isFailure)
        assertEquals(0L, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals("open", dao.saleById(saleId)!!.status)
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "SALE_CANCEL" && it.sourceId == saleId })
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_sale_cancel_movement")

        val purchaseId = "cancel-atomic-purchase"
        dao.createPurchaseWithLines(
            PurchaseEntity(purchaseId, null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity("cancel-atomic-purchase-line", purchaseId, "product-1", "Producto de prueba", 1_000L, 5_000L, 5_000L))
        )
        val stockBeforeCancellation = dao.findProduct("product-1")!!.stockMilliUnits
        val costBeforeCancellation = dao.findProduct("product-1")!!.costCents
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_purchase_cancel_movement BEFORE INSERT ON stock_movements
            WHEN NEW.movementType = 'PURCHASE_CANCEL'
            BEGIN SELECT RAISE(ABORT, 'forced purchase cancellation ledger failure'); END
        """.trimIndent())
        val purchaseAttempt = runCatching { dao.cancelUnpaidPurchase(purchaseId, timestamp) }
        assertTrue("El fallo del asiento debe abortar la anulación de compra.", purchaseAttempt.isFailure)
        assertEquals(stockBeforeCancellation, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(costBeforeCancellation, dao.findProduct("product-1")!!.costCents)
        assertEquals("open", dao.purchaseById(purchaseId)!!.status)
        assertTrue(dao.stockMovementsForProduct("product-1").none { it.movementType == "PURCHASE_CANCEL" && it.sourceId == purchaseId })
    }
    @Test
    fun exactSaleAndPurchaseCancellationRetriesAreNoOpsAndChangedDatesAreRejected() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val saleId = "cancel-retry-sale"
        dao.createSaleWithLines(sale(saleId, 10_000L), listOf(saleLine(saleId)))
        dao.cancelUnpaidSale(saleId, timestamp)
        val saleStockAfterCancel = dao.findProduct("product-1")!!.stockMilliUnits
        val saleMovementsAfterCancel = dao.cancellationMovements(saleId, "SALE_CANCEL")
        dao.cancelUnpaidSale(saleId, timestamp)
        assertEquals(saleStockAfterCancel, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(saleMovementsAfterCancel, dao.cancellationMovements(saleId, "SALE_CANCEL"))
        assertTrue(runCatching { dao.cancelUnpaidSale(saleId, timestamp + "-different") }.isFailure)

        val purchaseProduct = product(stock = 0L).copy(
            id = "cancel-retry-purchase-product",
            sku = "CANCEL-RETRY-PURCHASE",
            name = "Producto compra retry",
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(purchaseProduct)
        val purchaseId = "cancel-retry-purchase"
        dao.createPurchaseWithLines(
            PurchaseEntity(purchaseId, null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "cancel-retry-purchase-line", purchaseId, purchaseProduct.id,
                purchaseProduct.name, 1_000L, 5_000L, 5_000L
            ))
        )
        val costBeforeCancel = dao.findProduct(purchaseProduct.id)!!.costCents
        dao.cancelUnpaidPurchase(purchaseId, timestamp)
        val purchaseStockAfterCancel = dao.findProduct(purchaseProduct.id)!!.stockMilliUnits
        val purchaseCostAfterCancel = dao.findProduct(purchaseProduct.id)!!.costCents
        val purchaseMovementsAfterCancel = dao.cancellationMovements(purchaseId, "PURCHASE_CANCEL")
        dao.cancelUnpaidPurchase(purchaseId, timestamp)
        assertEquals(purchaseStockAfterCancel, dao.findProduct(purchaseProduct.id)!!.stockMilliUnits)
        assertEquals(purchaseCostAfterCancel, dao.findProduct(purchaseProduct.id)!!.costCents)
        assertEquals(costBeforeCancel, purchaseCostAfterCancel)
        assertEquals(purchaseMovementsAfterCancel, dao.cancellationMovements(purchaseId, "PURCHASE_CANCEL"))
        assertTrue(runCatching { dao.cancelUnpaidPurchase(purchaseId, timestamp + "-different") }.isFailure)
    }

    @Test
    fun cancellationRetryRejectsCancelledRecordsWithMissingInventoryMovements() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val saleId = "cancel-retry-missing-sale-ledger"
        dao.createSaleWithLines(sale(saleId, 10_000L), listOf(saleLine(saleId)))
        dao.cancelUnpaidSale(saleId, timestamp)
        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM stock_movements WHERE sourceId = ? AND movementType = 'SALE_CANCEL'",
            arrayOf(saleId)
        )
        assertTrue(runCatching { dao.cancelUnpaidSale(saleId, timestamp) }.isFailure)

        val emptyLinesSaleId = "cancel-retry-empty-sale-lines"
        dao.createSaleWithLines(sale(emptyLinesSaleId, 10_000L), listOf(saleLine(emptyLinesSaleId)))
        dao.cancelUnpaidSale(emptyLinesSaleId, timestamp)
        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM sale_lines WHERE saleId = ?", arrayOf(emptyLinesSaleId)
        )
        assertTrue("Un reintento no debe aceptarse si faltan las líneas originales.",
            runCatching { dao.cancelUnpaidSale(emptyLinesSaleId, timestamp) }.isFailure)

        val item = product(stock = 0L).copy(
            id = "cancel-retry-missing-purchase-product",
            sku = "CANCEL-RETRY-MISSING-PURCHASE",
            name = "Producto compra historial incompleto",
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(item)
        val purchaseId = "cancel-retry-missing-purchase-ledger"
        dao.createPurchaseWithLines(
            PurchaseEntity(purchaseId, null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "cancel-retry-missing-purchase-line", purchaseId, item.id, item.name,
                1_000L, 5_000L, 5_000L
            ))
        )
        dao.cancelUnpaidPurchase(purchaseId, timestamp)
        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM stock_movements WHERE sourceId = ? AND movementType = 'PURCHASE_CANCEL'",
            arrayOf(purchaseId)
        )
        assertTrue(runCatching { dao.cancelUnpaidPurchase(purchaseId, timestamp) }.isFailure)

        val emptyLinesPurchaseId = "cancel-retry-empty-purchase-lines"
        dao.createPurchaseWithLines(
            PurchaseEntity(emptyLinesPurchaseId, null, 5_000L, 0L, 5_000L, 0L, 5_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                "cancel-retry-empty-purchase-line", emptyLinesPurchaseId, item.id, item.name,
                1_000L, 5_000L, 5_000L
            ))
        )
        dao.cancelUnpaidPurchase(emptyLinesPurchaseId, timestamp)
        database.openHelper.writableDatabase.execSQL(
            "DELETE FROM purchase_lines WHERE purchaseId = ?", arrayOf(emptyLinesPurchaseId)
        )
        assertTrue("Un reintento no debe aceptarse si faltan las líneas originales de compra.",
            runCatching { dao.cancelUnpaidPurchase(emptyLinesPurchaseId, timestamp) }.isFailure)
    }

    @Test
    fun barcodeLookupMatchesExactActiveSkuAndRejectsUnknownOrArchivedCodes() {
        val active = product(stock = 10_000L)
        val archived = active.copy(
            id = "archived-product", sku = "ARCH-123", name = "Archivado", active = false
        )
        val products = listOf(active, archived)

        assertEquals(active.id, findProductByBarcode(products, " SKU-1 ")?.id)
        assertEquals(active.id, findProductByBarcode(products, "sku-1")?.id)
        assertEquals(active.id, findProductWithSku(products, " SKU-1 ")?.id)
        assertEquals(archived.id, findProductWithSku(products, " arch-123 ")?.id)
        assertEquals(null, findProductWithSku(products, "UNKNOWN-999"))
        assertEquals(null, findProductWithSku(products, "   "))
        assertEquals(null, findProductByBarcode(products, "SKU"))
        assertEquals(null, findProductByBarcode(products, "ARCH-123"))
        assertEquals(null, findProductByBarcode(products, "UNKNOWN-999"))
        assertEquals(null, findProductByBarcode(products, "   "))
    }

    @Test
    fun recentlySoldProductsAreDistinctNewestFirstAndExcludeCancelledOrArchivedProducts() = runBlocking {
        dao.createProductWithOpeningStock(product(stock = 10_000L))
        dao.createProductWithOpeningStock(
            product(stock = 10_000L).copy(
                id = "product-2", sku = "SKU-2", name = "Producto dos"
            )
        )
        dao.createProductWithOpeningStock(
            product(stock = 10_000L).copy(
                id = "product-archived", sku = "SKU-ARCHIVED",
                name = "Producto archivado", active = false
            )
        )

        val olderSale = sale("recent-sale-old", 10_000L).copy(
            createdAt = "2026-12-01T10:00:00", status = "paid"
        )
        dao.insertSale(olderSale)
        dao.insertSaleLines(listOf(saleLine(olderSale.id)))

        val newerSale = sale("recent-sale-new", 10_000L).copy(
            createdAt = "2026-12-02T10:00:00", status = "paid"
        )
        dao.insertSale(newerSale)
        dao.insertSaleLines(listOf(
            saleLine(newerSale.id).copy(
                productId = "product-2", description = "Producto dos"
            )
        ))

        val cancelledSale = sale("recent-sale-cancelled", 10_000L).copy(
            createdAt = "2026-12-03T10:00:00", status = "cancelled"
        )
        dao.insertSale(cancelledSale)
        dao.insertSaleLines(listOf(saleLine(cancelledSale.id)))

        val archivedSale = sale("recent-sale-archived", 10_000L).copy(
            createdAt = "2026-12-04T10:00:00", status = "paid"
        )
        dao.insertSale(archivedSale)
        dao.insertSaleLines(listOf(
            saleLine(archivedSale.id).copy(
                productId = "product-archived", description = "Producto archivado"
            )
        ))

        assertEquals(
            listOf("product-2", "product-1"),
            dao.recentlySoldProducts(8).map { it.id }
        )
        assertEquals("product-2", dao.recentlySoldProducts(1).single().id)
    }

    @Test
    fun mixedProductAndServiceSalePersistsBothDetailsAndOnlyDeductsProductInventory() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 3_000L))
        dao.insertService(ServiceEntity(
            id = "mixed-sale-service",
            name = "Instalación",
            category = "Servicio",
            description = "Instalación a domicilio",
            priceCents = 5_000L,
            estimatedCostCents = 2_000L,
            durationMinutes = 60,
            createdAt = timestamp,
            updatedAt = timestamp
        ))

        val saleId = "mixed-product-service-sale"
        val sale = sale(saleId, 16_000L).copy(createdAt = timestamp)
        val productLine = saleLine(saleId)
        val serviceLine = SaleServiceLineEntity(
            id = "mixed-service-line",
            saleId = saleId,
            serviceId = "mixed-sale-service",
            description = "Instalación",
            quantityMilliUnits = 1_000L,
            unitPriceCents = 6_000L,
            lineTotalCents = 6_000L,
            unitCostCents = 2_000L
        )

        dao.createSaleWithInitialPaymentIdempotent(
            idempotencyKey = saleId,
            sale = sale,
            lines = listOf(productLine),
            initialPaymentCents = 16_000L,
            paidAt = timestamp,
            paymentMethod = "Efectivo",
            serviceLines = listOf(serviceLine)
        )

        assertEquals(16_000L, dao.saleById(saleId)?.totalCents)
        assertEquals(1, dao.saleLinesForSale(saleId).size)
        assertEquals(1, dao.saleServiceLinesForSale(saleId).size)
        assertEquals(2_000L, dao.findProduct("product-1")?.stockMilliUnits)
        assertEquals(16_000L, dao.paymentsForSale(saleId).sumOf { it.amountCents })
        assertEquals(5_000L, dao.serviceById("mixed-sale-service")?.priceCents)
    }

    @Test
    fun receivableAndPayableAgingRestoreAmountsForReturnsRecordedAfterHistoricalCutoff() = runBlocking {
        val today = LocalDate.now()
        val yesterdayAt = today.minusDays(1).toString() + "T10:00:00"
        val todayAt = today.toString() + "T10:00:00"
        val cutoff = today.minusDays(1).toString()

        // Customer invoice: a credit return today must not rewrite yesterday's receivable.
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        dao.insertCustomer(CustomerEntity(
            id = "aging-later-return-customer", name = "Cliente corte devolución",
            document = null, phone = "", address = "", createdAt = yesterdayAt
        ))
        val saleId = "aging-later-return-sale"
        dao.createSaleWithLines(
            sale(saleId, 10_000L).copy(
                customerId = "aging-later-return-customer",
                createdAt = yesterdayAt,
                dueAt = today.plusDays(30).toString()
            ),
            listOf(saleLine(saleId))
        )
        assertTrue(dao.registerPayment(
            saleId, 5_000L, yesterdayAt, "Abono anterior al corte",
            externalReference = "aging-later-return-sale-payment"
        ) is PaymentValidation.Accepted)
        dao.createSaleReturn(
            SaleReturnEntity(
                id = "aging-later-return-sale-return", saleId = saleId,
                amountCents = 2_000L, settlement = "credit",
                reason = "Devolución posterior al corte", createdAt = todayAt
            ),
            listOf(SaleReturnLineEntity(
                id = "aging-later-return-sale-return-line",
                returnId = "aging-later-return-sale-return",
                saleLineId = "line-$saleId", productId = "product-1",
                quantityMilliUnits = 200L, amountCents = 2_000L,
                costCents = 1_000L, condition = "restock"
            ))
        )

        val receivableAsOfYesterday = dao.receivablesAging(cutoff)
            .single { it.saleId == saleId }
        assertEquals("La devolución posterior no debe reducir la deuda histórica.", 5_000L,
            receivableAsOfYesterday.balanceCents)

        // Supplier invoice: a credit return today must not rewrite yesterday's payable.
        val supplierProduct = product(stock = 0L).copy(
            id = "aging-later-return-product",
            sku = "AGING-LATER-RETURN",
            name = "Producto para devolución posterior",
            updatedAt = todayAt
        )
        dao.createProductWithOpeningStock(supplierProduct)
        dao.insertSupplier(SupplierEntity(
            id = "aging-later-return-supplier", name = "Proveedor corte devolución",
            document = null, phone = "", address = "", createdAt = yesterdayAt
        ))
        val purchaseId = "aging-later-return-purchase"
        val purchaseLineId = "aging-later-return-purchase-line"
        dao.createPurchaseWithLines(
            PurchaseEntity(
                id = purchaseId, supplierId = "aging-later-return-supplier",
                subtotalCents = 10_000L, discountCents = 0L, totalCents = 10_000L,
                paidCents = 0L, balanceCents = 10_000L, status = "open",
                createdAt = yesterdayAt, dueAt = today.plusDays(30).toString()
            , currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                id = purchaseLineId, purchaseId = purchaseId,
                productId = supplierProduct.id, description = supplierProduct.name,
                quantityMilliUnits = 1_000L, unitCostCents = 10_000L,
                lineTotalCents = 10_000L
            ))
        )
        assertTrue(dao.registerSupplierPayment(
            purchaseId, 5_000L, yesterdayAt, "Abono anterior al corte",
            externalReference = "aging-later-return-purchase-payment"
        ) is PaymentValidation.Accepted)
        dao.createPurchaseReturn(
            PurchaseReturnEntity(
                id = "aging-later-return-purchase-return", purchaseId = purchaseId,
                amountCents = 2_000L, settlement = "credit",
                reason = "Devolución posterior al corte", createdAt = todayAt
            ),
            listOf(PurchaseReturnLineEntity(
                id = "aging-later-return-purchase-return-line",
                returnId = "aging-later-return-purchase-return",
                purchaseLineId = purchaseLineId, productId = supplierProduct.id,
                quantityMilliUnits = 200L, amountCents = 2_000L
            ))
        )

        val payableAsOfYesterday = dao.payablesAging(cutoff)
            .single { it.purchaseId == purchaseId }
        assertEquals("La devolución posterior no debe reducir la deuda histórica.", 5_000L,
            payableAsOfYesterday.balanceCents)
    }

    @Test
    fun customerStatementOrdersInvoiceBeforeSameTimestampReceipt() = runBlocking {
        val timestamp = now()
        dao.insertCustomer(CustomerEntity(
            id = "same-time-statement-customer", name = "Cliente mismo instante",
            document = null, phone = "", address = "", createdAt = timestamp
        ))
        dao.insertSale(sale("same-time-statement-sale", 10_000L).copy(
            customerId = "same-time-statement-customer", createdAt = timestamp
        ))
        assertTrue(dao.registerPayment(
            "same-time-statement-sale", 3_000L, timestamp, "Abono en la misma hora",
            externalReference = "same-time-statement-payment"
        ) is PaymentValidation.Accepted)

        val rows = dao.customerAccountStatement("same-time-statement-customer")
        assertEquals(listOf("Venta", "Abono"), rows.map { it.operationType })
        var runningBalance = 0L
        val balances = rows.map { row ->
            runningBalance = Math.addExact(runningBalance, row.debitCents - row.creditCents)
            runningBalance
        }
        assertEquals(listOf(10_000L, 7_000L), balances)
    }

    @Test
    fun periodProfitDoesNotUseOverflowingSqliteIntegerMultiplication() = runBlocking {
        val timestamp = now()
        val quantity = 4_240_176_541L
        val unitAmount = 5_584_097_581L
        val exactLineTotal = com.gestiopro.app.domain.calculateLineTotalCents(quantity, unitAmount)
        val largeProduct = product(stock = quantity).copy(
            id = "large-cost-product",
            sku = "LARGE-COST-001",
            name = "Producto de importe extremo",
            costCents = unitAmount,
            priceCents = unitAmount,
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(largeProduct)
        val saleId = "large-cost-sale"
        dao.createSaleWithLines(
            sale(saleId, exactLineTotal).copy(
                createdAt = timestamp,
                subtotalCents = exactLineTotal,
                totalCents = exactLineTotal
            ),
            listOf(SaleLineEntity(
                id = "large-cost-sale-line",
                saleId = saleId,
                productId = largeProduct.id,
                description = largeProduct.name,
                quantityMilliUnits = quantity,
                unitPriceCents = unitAmount,
                lineTotalCents = exactLineTotal,
                unitCostCents = unitAmount,
                costSnapshotKnown = true
            ))
        )

        val profit = dao.periodProfit(
            LocalDate.now().toString(),
            LocalDate.now().plusDays(1).toString()
        )
        assertEquals("El costo histórico debe conservar la precisión exacta en centavos.", 0L,
            profit.grossProfitCents)
    }

    @Test
    fun receivablesAgingSubtractsCashRefundFromPaidAmountWithoutChangingDebt() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        dao.insertCustomer(CustomerEntity(
            id = "cash-refund-aging-customer", name = "Cliente reembolso efectivo",
            document = null, phone = "", address = "", createdAt = timestamp
        ))
        val saleId = "cash-refund-aging-sale"
        dao.createSaleWithLines(
            sale(saleId, 10_000L).copy(
                customerId = "cash-refund-aging-customer",
                createdAt = timestamp,
                dueAt = LocalDate.now().plusDays(30).toString()
            ),
            listOf(saleLine(saleId))
        )
        assertTrue(dao.registerPayment(
            saleId, 6_000L, timestamp, "Cobro parcial",
            externalReference = "cash-refund-aging-payment"
        ) is PaymentValidation.Accepted)
        dao.createSaleReturn(
            SaleReturnEntity(
                id = "cash-refund-aging-return", saleId = saleId,
                amountCents = 2_000L, settlement = "refund",
                reason = "Reembolso parcial", paymentMethod = "Efectivo",
                createdAt = timestamp
            ),
            listOf(SaleReturnLineEntity(
                id = "cash-refund-aging-return-line",
                returnId = "cash-refund-aging-return",
                saleLineId = "line-$saleId", productId = "product-1",
                quantityMilliUnits = 200L, amountCents = 2_000L,
                costCents = 1_000L, condition = "restock"
            ))
        )

        val row = dao.receivablesAging(LocalDate.now().toString())
            .single { it.saleId == saleId }
        assertEquals(8_000L, row.totalCents)
        assertEquals(4_000L, row.paidCents)
        assertEquals(4_000L, row.balanceCents)
    }

    private fun product(stock: Long) = ProductEntity(
        id = "product-1",
        sku = "SKU-1",
        name = "Producto de prueba",
        costCents = 5_000L,
        priceCents = 10_000L,
        stockMilliUnits = stock,
        active = true,
        updatedAt = now(),
        costCurrencyCode = "DOP",
        priceCurrencyCode = "DOP"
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
        createdAt = now(),
        dueAt = LocalDate.now().plusDays(30).toString(),
        currencyCode = "DOP"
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
    @Test
    fun exactSaleAndSupplierReturnRetriesAreNoOpsAndChangedPayloadsAreRejected() = runBlocking {
        val timestamp = now()

        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val saleId = "sale-return-idempotency"
        val sale = sale(saleId, 10_000L)
        val saleLine = saleLine(saleId)
        dao.createSaleWithLines(sale, listOf(saleLine))
        val saleReturn = SaleReturnEntity(
            "sale-return-idempotency-key", saleId, 5_000L, "credit", "Retry exacto", timestamp
        )
        val saleReturnLine = SaleReturnLineEntity(
            "sale-return-idempotency-line", saleReturn.id, saleLine.id, "product-1",
            500L, 5_000L, 2_500L, "restock"
        )
        dao.createSaleReturn(saleReturn, listOf(saleReturnLine))
        val saleStockAfterFirstReturn = dao.findProduct("product-1")!!.stockMilliUnits
        val saleBalanceAfterFirstReturn = dao.saleById(saleId)!!.balanceCents
        val saleMovementCount = dao.stockMovementsForProduct("product-1").count { it.sourceId == saleReturn.id }

        dao.createSaleReturn(saleReturn, listOf(saleReturnLine.copy(id = "sale-return-retry-new-row-id")))
        assertEquals(saleStockAfterFirstReturn, dao.findProduct("product-1")!!.stockMilliUnits)
        assertEquals(saleBalanceAfterFirstReturn, dao.saleById(saleId)!!.balanceCents)
        assertEquals(saleMovementCount, dao.stockMovementsForProduct("product-1").count { it.sourceId == saleReturn.id })
        val changedSaleReturn = runCatching {
            dao.createSaleReturn(saleReturn.copy(amountCents = 4_999L), listOf(saleReturnLine.copy(amountCents = 4_999L)))
        }
        assertTrue("La misma clave no debe aceptar una devolución de venta distinta.", changedSaleReturn.isFailure)

        val supplierProduct = product(stock = 0L).copy(
            id = "supplier-return-idempotency-product",
            sku = "SUPPLIER-RETURN-IDEMPOTENCY",
            name = "Producto devolución idempotente",
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(supplierProduct)
        val purchaseId = "purchase-return-idempotency"
        val purchaseLineId = "purchase-return-idempotency-line"
        dao.createPurchaseWithLines(
            PurchaseEntity(purchaseId, null, 10_000L, 0L, 10_000L, 0L, 10_000L, "open", timestamp, currencyCode = "DOP"),
            listOf(PurchaseLineEntity(
                purchaseLineId, purchaseId, supplierProduct.id, "Producto devolución idempotente",
                1_000L, 10_000L, 10_000L
            ))
        )
        val purchaseReturn = PurchaseReturnEntity(
            "purchase-return-idempotency-key", purchaseId, 5_000L, "credit", "Retry exacto", timestamp
        )
        val purchaseReturnLine = PurchaseReturnLineEntity(
            "purchase-return-idempotency-line", purchaseReturn.id, purchaseLineId,
            supplierProduct.id, 500L, 5_000L
        )
        dao.createPurchaseReturn(purchaseReturn, listOf(purchaseReturnLine))
        val supplierStockAfterFirstReturn = dao.findProduct(supplierProduct.id)!!.stockMilliUnits
        val supplierBalanceAfterFirstReturn = dao.purchaseById(purchaseId)!!.balanceCents
        val supplierMovementCount = dao.stockMovementsForProduct(supplierProduct.id).count {
            it.sourceId == purchaseReturn.id
        }

        dao.createPurchaseReturn(purchaseReturn, listOf(purchaseReturnLine.copy(id = "purchase-return-retry-new-row-id")))
        assertEquals(supplierStockAfterFirstReturn, dao.findProduct(supplierProduct.id)!!.stockMilliUnits)
        assertEquals(supplierBalanceAfterFirstReturn, dao.purchaseById(purchaseId)!!.balanceCents)
        assertEquals(supplierMovementCount, dao.stockMovementsForProduct(supplierProduct.id).count {
            it.sourceId == purchaseReturn.id
        })
        val changedPurchaseReturn = runCatching {
            dao.createPurchaseReturn(
                purchaseReturn.copy(amountCents = 4_999L),
                listOf(purchaseReturnLine.copy(amountCents = 4_999L))
            )
        }
        assertTrue("La misma clave no debe aceptar una devolución a proveedor distinta.", changedPurchaseReturn.isFailure)
    }

    @Test
    fun productBarcodeAliasesResolveToOneProductAndNeverDuplicateStock() = runBlocking {
        val product = ProductEntity(
            id = "barcode-product",
            sku = "PRIMARY-001",
            name = "Producto con varios códigos",
            costCents = 500,
            priceCents = 900,
            stockMilliUnits = 7_000,
            active = true,
            updatedAt = "2026-12-14T12:00:00"
        )
        dao.createProductWithOpeningStock(product)
        dao.registerProductBarcode(product.id, "7501234567890", product.updatedAt)
        dao.registerProductBarcode(product.id, "  7501234567891  ", product.updatedAt)

        assertEquals(product.id, dao.findActiveProductByBarcode("PRIMARY-001")?.id)
        assertEquals(product.id, dao.findActiveProductByBarcode("7501234567890")?.id)
        assertEquals(product.id, dao.findActiveProductByBarcode("7501234567891")?.id)
        assertEquals(listOf("7501234567890", "7501234567891", "PRIMARY-001"), dao.productBarcodes(product.id))
        assertEquals(7_000L, dao.findProduct(product.id)?.stockMilliUnits)
        assertEquals(1, dao.allProducts().count { it.id == product.id })
    }

    @Test
    fun productBarcodeCannotBeAssignedToAnotherProductOrArchivedProductCannotBeScanned() = runBlocking {
        val first = ProductEntity(
            id = "barcode-owner-a", sku = "OWNER-A", name = "Producto A",
            costCents = 100, priceCents = 200, stockMilliUnits = 1_000,
            updatedAt = "2026-12-14T12:00:00"
        )
        val second = ProductEntity(
            id = "barcode-owner-b", sku = "OWNER-B", name = "Producto B",
            costCents = 100, priceCents = 200, stockMilliUnits = 1_000,
            updatedAt = "2026-12-14T12:00:00"
        )
        dao.createProductWithOpeningStock(first)
        dao.createProductWithOpeningStock(second)
        dao.registerProductBarcode(first.id, "SHARED-CODE", first.updatedAt)
        var rejected = false
        try {
            dao.registerProductBarcode(second.id, " shared-code ", second.updatedAt)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("Un código no puede apuntar a dos productos.", rejected)
        dao.setProductActive(first.id, false, "2026-12-14T12:01:00")
        assertEquals(null, dao.findActiveProductByBarcode("SHARED-CODE"))
    }



    @Test
    fun migrationTwentySevenToTwentyEightSeedsExistingSkuWithoutChangingStock() = runBlocking {
        val product = ProductEntity(
            id = "legacy-barcode-product",
            sku = "LEGACY-SKU-28",
            name = "Producto previo a alias",
            costCents = 300,
            priceCents = 600,
            stockMilliUnits = 4_500,
            updatedAt = "2026-12-14T12:00:00"
        )
        dao.createProductWithOpeningStock(product)
        val db = database.openHelper.writableDatabase
        db.execSQL("DROP TABLE product_barcodes")

        GestionProDatabase.MIGRATION_27_28.migrate(db)

        assertEquals(1, db.query("SELECT barcode FROM product_barcodes WHERE productId = 'legacy-barcode-product'").use { cursor ->
            var count = 0
            while (cursor.moveToNext()) {
                assertEquals("LEGACY-SKU-28", cursor.getString(0))
                count++
            }
            count
        })
        assertEquals(4_500L, dao.findProduct(product.id)?.stockMilliUnits)
    }


    @Test
    fun serviceSaleDoesNotRequireProductCostAndKeepsCatalogEstimateSeparate() = runBlocking {
        val timestamp = now()
        dao.insertService(ServiceEntity(
            id = "profit-service-catalog",
            name = "Lavado de cabello",
            category = "Belleza",
            description = "",
            priceCents = 50_000L,
            estimatedCostCents = null,
            durationMinutes = 45,
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        val saleId = "service-profit-snapshot"
        dao.createSaleWithLines(
            sale = sale(saleId, 60_000L).copy(createdAt = timestamp),
            lines = emptyList(),
            serviceLines = listOf(SaleServiceLineEntity(
                id = "service-profit-line",
                saleId = saleId,
                serviceId = "profit-service-catalog",
                description = "Lavado de cabello",
                quantityMilliUnits = 1_000L,
                unitPriceCents = 60_000L,
                lineTotalCents = 60_000L,
                // A service sale has no mandatory per-line inventory cost.
                unitCostCents = null
            ))
        )

        val savedLine = dao.saleServiceLinesForSale(saleId).single()
        assertEquals("El servicio sin costo interno explícito debe guardarse con costo cero.",
            0L, savedLine.unitCostCents)
        assertEquals("El precio adicional debe guardarse como precio histórico de esta venta.",
            60_000L, savedLine.unitPriceCents)
        assertEquals("El precio personalizado de la venta no debe alterar el precio base del catálogo.",
            50_000L, dao.serviceById("profit-service-catalog")?.priceCents)
        assertEquals(null, dao.serviceById("profit-service-catalog")?.estimatedCostCents)
        val profit = dao.periodProfit(timestamp.take(10), LocalDate.parse(timestamp.take(10)).plusDays(1).toString())
        assertEquals("El servicio registra los RD$600 como ingreso; sus gastos se contabilizan aparte.",
            60_000L, profit.grossProfitCents)
        assertTrue(profit.profitReliable)
    }

    @Test
    fun legacyServiceChargesAreIncludedInGrossProfitAndUnknownCostMarksProfitUnreliable() = runBlocking {
        val date = LocalDate.now().toString()
        val db = database.openHelper.writableDatabase
        db.execSQL("""
            INSERT INTO service_charges (
                id, appointmentId, serviceId, customerId, description, performedAt,
                amountCents, costCents, status, createdAt, updatedAt, currencyCode
            ) VALUES (
                'legacy-profit-known', NULL, NULL, NULL, 'Servicio histórico con costo',
                ?, 10000, 3000, 'open', ?, ?, 'DOP'
            )
        """.trimIndent(), arrayOf("${date}T10:00:00", "${date}T10:00:00", "${date}T10:00:00"))

        val first = dao.periodProfit(date, LocalDate.parse(date).plusDays(1).toString())
        assertEquals("El servicio histórico debe aportar venta menos costo.", 7000L, first.grossProfitCents)
        assertTrue("Con costo histórico conocido, la ganancia es confiable.", first.profitReliable)

        db.execSQL("""
            INSERT INTO service_charges (
                id, appointmentId, serviceId, customerId, description, performedAt,
                amountCents, costCents, status, createdAt, updatedAt, currencyCode
            ) VALUES (
                'legacy-profit-unknown', NULL, NULL, NULL, 'Servicio histórico sin costo',
                ?, 2000, NULL, 'partially_paid', ?, ?, 'DOP'
            )
        """.trimIndent(), arrayOf("${date}T11:00:00", "${date}T11:00:00", "${date}T11:00:00"))

        val second = dao.periodProfit(date, LocalDate.parse(date).plusDays(1).toString())
        assertEquals("El importe sin costo suma a ventas, pero no inventa gastos.", 9000L, second.grossProfitCents)
        assertFalse("Un servicio sin costo conocido debe marcar la ganancia como no confiable.", second.profitReliable)
    }

    @Test
    fun servicesAndAgendaPersistIndependentlyWithoutCreatingSales() = runBlocking {
        val now = "2026-12-15T12:00:00"
        dao.insertCustomer(CustomerEntity(
            id = "agenda-customer", name = "Cliente agenda", createdAt = now
        ))
        dao.insertService(ServiceEntity(
            id = "makeup-service", name = "Maquillaje", category = "Belleza",
            description = "Servicio de maquillaje", priceCents = 250000L,
            estimatedCostCents = 50000L, durationMinutes = 60,
            createdAt = now, updatedAt = now
        ))
        dao.insertAppointment(AppointmentEntity(
            id = "appointment-1", customerId = "agenda-customer", serviceId = "makeup-service",
            title = "Maquillaje social", scheduledAt = "2026-12-16T10:00:00",
            durationMinutes = 60, agreedPriceCents = 250000L, status = "confirmed",
            notes = "Prueba de agenda", createdAt = now, updatedAt = now
        ))
        dao.insertBusinessNote(BusinessNoteEntity(
            id = "note-1", customerId = "agenda-customer", appointmentId = "appointment-1",
            title = "Preferencia", content = "Tonos neutros", reminderAt = null,
            createdAt = now, updatedAt = now
        ))
        dao.saveModuleFeatureSettings(ModuleFeatureSettingsEntity(
            servicesEnabled = true, agendaEnabled = false, updatedAt = now
        ))

        assertEquals(1, dao.activeServices().size)
        assertEquals("makeup-service", dao.appointmentById("appointment-1")?.serviceId)
        assertEquals(1, dao.allBusinessNotes().size)
        val settings = dao.moduleFeatureSettings()
        assertTrue(settings?.servicesEnabled == true)
        assertFalse(settings?.agendaEnabled == true)
        assertEquals(0, dao.salesCount())
    }


    @Test
    fun migrationThirtyOneToThirtyTwoConvertsLegacyServiceChargesPaymentsAndReversalsOnce() {
        val db = database.openHelper.writableDatabase
        db.execSQL("PRAGMA foreign_keys=OFF")
        db.execSQL("DROP TABLE IF EXISTS sale_service_lines")
        db.execSQL("""
            INSERT INTO service_charges (
                id, appointmentId, serviceId, customerId, description, performedAt,
                amountCents, costCents, status, createdAt, updatedAt
            ) VALUES
                ('legacy-open-31', NULL, NULL, NULL, 'Lavado histórico', '2026-11-01T10:00:00',
                 10000, 3000, 'open', '2026-11-01T10:00:00', '2026-11-01T10:00:00'),
                ('legacy-partial-31', NULL, NULL, NULL, 'Maquillaje histórico', '2026-11-02T10:00:00',
                 20000, NULL, 'partially_paid', '2026-11-02T10:00:00', '2026-11-02T10:00:00'),
                ('legacy-voided-31', NULL, NULL, NULL, 'Cargo anulado', '2026-11-03T10:00:00',
                 7000, 2000, 'voided', '2026-11-03T10:00:00', '2026-11-03T10:00:00'),
                ('legacy-free-31', NULL, NULL, NULL, 'Consulta gratuita', '2026-11-04T10:00:00',
                 0, 0, 'open', '2026-11-04T10:00:00', '2026-11-04T10:00:00')
        """.trimIndent())
        db.execSQL("""
            INSERT INTO service_payments (
                id, chargeId, amountCents, paymentMethod, paidAt, note, externalReference,
                reversedAt, reversalReason
            ) VALUES
                ('legacy-payment-active-31', 'legacy-partial-31', 5000, 'Efectivo',
                 '2026-11-02T11:00:00', 'Abono conservado', NULL, NULL, NULL),
                ('legacy-payment-reversed-31', 'legacy-partial-31', 3000, 'Transferencia',
                 '2026-11-02T12:00:00', 'Abono revertido', NULL, '2026-11-02T13:00:00', 'Error de importe')
        """.trimIndent())

        GestionProDatabase.MIGRATION_31_32.migrate(db)

        val converted = db.query("""
            SELECT id, totalCents, paidCents, balanceCents, status
            FROM sales WHERE id = 'legacy-service-sale:legacy-partial-31'
        """.trimIndent()).use { cursor ->
            assertTrue("El cargo histórico debe convertirse en una venta.", cursor.moveToFirst())
            listOf(cursor.getString(0), cursor.getLong(1), cursor.getLong(2),
                cursor.getLong(3), cursor.getString(4))
        }
        assertEquals(listOf("legacy-service-sale:legacy-partial-31", 20000L, 5000L, 15000L, "partial"), converted)

        val line = db.query("""
            SELECT description, quantityMilliUnits, lineTotalCents, unitCostCents, legacyChargeId
            FROM sale_service_lines WHERE legacyChargeId = 'legacy-partial-31'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getString(0), cursor.getLong(1), cursor.getLong(2),
                if (cursor.isNull(3)) null else cursor.getLong(3), cursor.getString(4))
        }
        assertEquals(listOf("Maquillaje histórico", 1000L, 20000L, null, "legacy-partial-31"), line)

        val paymentTotals = db.query("""
            SELECT SUM(CASE WHEN amountCents > 0 THEN amountCents ELSE 0 END),
                   SUM(CASE WHEN amountCents < 0 THEN amountCents ELSE 0 END),
                   COUNT(*)
            FROM payments WHERE saleId = 'legacy-service-sale:legacy-partial-31'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getLong(0), cursor.getLong(1), cursor.getLong(2))
        }
        assertEquals(listOf(8000L, -3000L, 3), paymentTotals)

        val openSaleCount = db.query("""
            SELECT COUNT(*) FROM sales WHERE id = 'legacy-service-sale:legacy-open-31'
        """.trimIndent()).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        val voidedSaleCount = db.query("""
            SELECT COUNT(*) FROM sales WHERE id = 'legacy-service-sale:legacy-voided-31'
        """.trimIndent()).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        assertEquals(1, openSaleCount)
        assertEquals(0, voidedSaleCount)

        val freeServiceStatus = db.query("""
            SELECT status FROM sales WHERE id = 'legacy-service-sale:legacy-free-31'
        """.trimIndent()).use { cursor ->
            assertTrue("El servicio gratuito debe migrarse como factura pagada.", cursor.moveToFirst())
            cursor.getString(0)
        }
        assertEquals("paid", freeServiceStatus)

        // Re-running the migration must not duplicate invoices, lines, payments or reversals.
        GestionProDatabase.MIGRATION_31_32.migrate(db)
        val rowCounts = db.query("""
            SELECT
                (SELECT COUNT(*) FROM sales WHERE id LIKE 'legacy-service-sale:%'),
                (SELECT COUNT(*) FROM sale_service_lines WHERE legacyChargeId IS NOT NULL),
                (SELECT COUNT(*) FROM payments WHERE externalReference LIKE 'LEGACY_SERVICE_%')
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getInt(0), cursor.getInt(1), cursor.getInt(2))
        }
        assertEquals(listOf(3, 3, 3), rowCounts)
    }

    @Test
    fun migrationTwentySixThroughThirtySevenPreservesHistoricalCustomersProductsSalesAndPurchases() {
        val helper = MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "migration-26-data-${java.util.UUID.randomUUID()}.db"
        val migrated = helper.createDatabase(databaseName, 26)
        try {
            // Use only columns present in the exported Room v26 fixture.
            migrated.execSQL("""
                INSERT INTO customers(id, name, document, phone, address, createdAt, active,
                    openingBalanceCents, openingBalanceAt)
                VALUES('legacy-customer-26', 'Cliente v26', NULL, '8090000026',
                    'Dirección v26', '2025-11-01T09:00:00', 1, 2600, '2025-11-01')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO suppliers(id, name, document, phone, address, createdAt, active,
                    openingBalanceCents, openingBalanceAt)
                VALUES('legacy-supplier-26', 'Proveedor v26', NULL, '8090000027',
                    'Almacén v26', '2025-11-02T09:00:00', 1, 3600, '2025-11-02')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO products(id, sku, name, costCents, priceCents, stockMilliUnits,
                    active, updatedAt, leadTimeDays, safetyStockDays, description, supplierId)
                VALUES('legacy-product-26', 'SKU-26', 'Producto v26', 5100, 9100,
                    8250, 1, '2025-11-03T09:00:00', 6, 3, 'Descripción v26',
                    'legacy-supplier-26')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO sales(id, customerId, subtotalCents, discountCents, totalCents,
                    paidCents, balanceCents, status, createdAt, dueAt)
                VALUES('legacy-sale-26', 'legacy-customer-26', 19000, 1000, 18000,
                    8000, 10000, 'partial', '2025-11-04T09:00:00', '2025-12-04')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO sale_lines(id, saleId, productId, description, quantityMilliUnits,
                    unitPriceCents, lineTotalCents, unitCostCents, costSnapshotKnown)
                VALUES('legacy-sale-line-26', 'legacy-sale-26', 'legacy-product-26',
                    'Producto v26', 2000, 9500, 19000, 5100, 1)
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO payments(id, saleId, amountCents, paidAt, note, externalReference, paymentMethod)
                VALUES('legacy-payment-26', 'legacy-sale-26', 8000, '2025-11-04T09:30:00',
                    'Abono v26', 'LEGACY-PAYMENT-26', 'Efectivo')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO purchases(id, supplierId, subtotalCents, discountCents, totalCents,
                    paidCents, balanceCents, status, createdAt, dueAt)
                VALUES('legacy-purchase-26', 'legacy-supplier-26', 13000, 500, 12500,
                    5000, 7500, 'partial', '2025-11-05T09:00:00', '2025-12-05')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO purchase_lines(id, purchaseId, productId, description,
                    quantityMilliUnits, unitCostCents, lineTotalCents)
                VALUES('legacy-purchase-line-26', 'legacy-purchase-26', 'legacy-product-26',
                    'Producto v26', 2500, 5200, 13000)
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO supplier_payments(id, purchaseId, amountCents, paidAt, note,
                    externalReference, paymentMethod)
                VALUES('legacy-supplier-payment-26', 'legacy-purchase-26', 5000,
                    '2025-11-05T09:30:00', 'Pago proveedor v26', 'LEGACY-SUPPLIER-26', 'Transferencia')
            """.trimIndent())

            val migrations = GestionProDatabase.registeredMigrations()
                .associateBy { it.startVersion to it.endVersion }
            for (version in 26 until 38) {
                val migration = migrations[version to (version + 1)]
                    ?: throw AssertionError("Falta migración $version a ${version + 1}")
                migration.migrate(migrated)
            }

            migrated.query("""
                SELECT name, phone, address, openingBalanceCents
                FROM customers WHERE id = 'legacy-customer-26'
            """.trimIndent()).use { cursor ->
                assertTrue("El cliente v26 debe sobrevivir.", cursor.moveToFirst())
                assertEquals("Cliente v26", cursor.getString(0))
                assertEquals("8090000026", cursor.getString(1))
                assertEquals("Dirección v26", cursor.getString(2))
                assertEquals(2600L, cursor.getLong(3))
            }
            migrated.query("""
                SELECT name, costCents, priceCents, stockMilliUnits, supplierId
                FROM products WHERE id = 'legacy-product-26'
            """.trimIndent()).use { cursor ->
                assertTrue("El producto v26 debe sobrevivir.", cursor.moveToFirst())
                assertEquals("Producto v26", cursor.getString(0))
                assertEquals(5100L, cursor.getLong(1))
                assertEquals(9100L, cursor.getLong(2))
                assertEquals(8250L, cursor.getLong(3))
                assertEquals("legacy-supplier-26", cursor.getString(4))
            }
            migrated.query("""
                SELECT totalCents, paidCents, balanceCents, deliveryCents, status
                FROM sales WHERE id = 'legacy-sale-26'
            """.trimIndent()).use { cursor ->
                assertTrue("La venta v26 debe sobrevivir.", cursor.moveToFirst())
                assertEquals(18000L, cursor.getLong(0))
                assertEquals(8000L, cursor.getLong(1))
                assertEquals(10000L, cursor.getLong(2))
                assertEquals(0L, cursor.getLong(3))
                assertEquals("partial", cursor.getString(4))
            }
            migrated.query("""
                SELECT amountCents, paymentMethod FROM payments WHERE id = 'legacy-payment-26'
            """.trimIndent()).use { cursor ->
                assertTrue("El abono v26 debe sobrevivir.", cursor.moveToFirst())
                assertEquals(8000L, cursor.getLong(0))
                assertEquals("Efectivo", cursor.getString(1))
            }
            migrated.query("""
                SELECT totalCents, paidCents, balanceCents, status
                FROM purchases WHERE id = 'legacy-purchase-26'
            """.trimIndent()).use { cursor ->
                assertTrue("La compra v26 debe sobrevivir.", cursor.moveToFirst())
                assertEquals(12500L, cursor.getLong(0))
                assertEquals(5000L, cursor.getLong(1))
                assertEquals(7500L, cursor.getLong(2))
                assertEquals("partial", cursor.getString(3))
            }
            migrated.query("""
                SELECT amountCents, paymentMethod FROM supplier_payments
                WHERE id = 'legacy-supplier-payment-26'
            """.trimIndent()).use { cursor ->
                assertTrue("El pago al proveedor v26 debe sobrevivir.", cursor.moveToFirst())
                assertEquals(5000L, cursor.getLong(0))
                assertEquals("Transferencia", cursor.getString(1))
            }
            migrated.query("""
                SELECT barcode, productId FROM product_barcodes WHERE barcode = 'SKU-26'
            """.trimIndent()).use { cursor ->
                assertTrue("La migración 27→28 debe conservar el SKU como código de barras.", cursor.moveToFirst())
                assertEquals("legacy-product-26", cursor.getString(1))
            }
            val integrity = migrated.query("PRAGMA integrity_check").use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getString(0)
            }
            assertEquals("ok", integrity)
            val foreignKeyViolations = migrated.query("PRAGMA foreign_key_check").use { cursor ->
                var count = 0
                while (cursor.moveToNext()) count++
                count
            }
            assertEquals("La migración no debe dejar referencias rotas.", 0, foreignKeyViolations)
        } finally {
            migrated.close()
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationTwentyEightThroughThirtySevenPreservesHistoricalCustomersProductsSalesAndPurchases() {
        val helper = MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "migration-28-data-${java.util.UUID.randomUUID()}.db"
        val migrated = helper.createDatabase(databaseName, 28)
        try {
            migrated.execSQL("""
                INSERT INTO customers(id, name, document, phone, address, createdAt, active,
                    openingBalanceCents, openingBalanceAt)
                VALUES('legacy-customer-28', 'Cliente histórico', NULL, '8090000000',
                    'Dirección anterior', '2026-01-01T09:00:00', 1, 2500, '2026-01-01')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO suppliers(id, name, document, phone, address, createdAt, active,
                    openingBalanceCents, openingBalanceAt)
                VALUES('legacy-supplier-28', 'Proveedor histórico', NULL, '8090000001',
                    'Almacén anterior', '2026-01-02T09:00:00', 1, 3500, '2026-01-02')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO products(id, sku, name, costCents, priceCents, stockMilliUnits,
                    active, updatedAt, leadTimeDays, safetyStockDays, description, supplierId)
                VALUES('legacy-product-28', 'SKU-28', 'Producto histórico', 5000, 9000,
                    7250, 1, '2026-01-03T09:00:00', 5, 2, 'Descripción conservada',
                    'legacy-supplier-28')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO sales(id, customerId, subtotalCents, discountCents, totalCents,
                    paidCents, balanceCents, status, createdAt, dueAt, deliveryCents)
                VALUES('legacy-sale-28', 'legacy-customer-28', 18000, 1000, 17000,
                    7000, 10000, 'partial', '2026-01-04T09:00:00', '2026-02-04', 500)
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO sale_lines(id, saleId, productId, description, quantityMilliUnits,
                    unitPriceCents, lineTotalCents, unitCostCents, costSnapshotKnown)
                VALUES('legacy-sale-line-28', 'legacy-sale-28', 'legacy-product-28',
                    'Producto histórico', 2000, 9000, 18000, 5000, 1)
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO payments(id, saleId, amountCents, paidAt, note, externalReference, paymentMethod)
                VALUES('legacy-payment-28', 'legacy-sale-28', 7000, '2026-01-04T09:30:00',
                    'Abono histórico', 'LEGACY-PAYMENT-28', 'Efectivo')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO purchases(id, supplierId, subtotalCents, discountCents, totalCents,
                    paidCents, balanceCents, status, createdAt, dueAt)
                VALUES('legacy-purchase-28', 'legacy-supplier-28', 12000, 500, 11500,
                    4500, 7000, 'partial', '2026-01-05T09:00:00', '2026-02-05')
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO purchase_lines(id, purchaseId, productId, description,
                    quantityMilliUnits, unitCostCents, lineTotalCents)
                VALUES('legacy-purchase-line-28', 'legacy-purchase-28', 'legacy-product-28',
                    'Producto histórico', 2000, 6000, 12000)
            """.trimIndent())
            migrated.execSQL("""
                INSERT INTO supplier_payments(id, purchaseId, amountCents, paidAt, note,
                    externalReference, paymentMethod)
                VALUES('legacy-supplier-payment-28', 'legacy-purchase-28', 4500,
                    '2026-01-05T09:30:00', 'Pago histórico', 'LEGACY-SUPPLIER-28', 'Transferencia')
            """.trimIndent())

            val migrations = GestionProDatabase.registeredMigrations()
                .associateBy { it.startVersion to it.endVersion }
            for (version in 28 until 38) {
                val migration = migrations[version to (version + 1)]
                    ?: throw AssertionError("Falta migración $version a ${version + 1}")
                migration.migrate(migrated)
            }

            migrated.query("""
                SELECT name, phone, address, openingBalanceCents
                FROM customers WHERE id = 'legacy-customer-28'
            """.trimIndent()).use { cursor ->
                assertTrue("El cliente v28 debe sobrevivir.", cursor.moveToFirst())
                assertEquals("Cliente histórico", cursor.getString(0))
                assertEquals("8090000000", cursor.getString(1))
                assertEquals("Dirección anterior", cursor.getString(2))
                assertEquals(2500L, cursor.getLong(3))
            }
            migrated.query("""
                SELECT name, costCents, priceCents, stockMilliUnits, supplierId
                FROM products WHERE id = 'legacy-product-28'
            """.trimIndent()).use { cursor ->
                assertTrue("El producto v28 debe sobrevivir.", cursor.moveToFirst())
                assertEquals("Producto histórico", cursor.getString(0))
                assertEquals(5000L, cursor.getLong(1))
                assertEquals(9000L, cursor.getLong(2))
                assertEquals(7250L, cursor.getLong(3))
                assertEquals("legacy-supplier-28", cursor.getString(4))
            }
            migrated.query("""
                SELECT totalCents, paidCents, balanceCents, deliveryCents, status
                FROM sales WHERE id = 'legacy-sale-28'
            """.trimIndent()).use { cursor ->
                assertTrue("La venta v28 debe sobrevivir.", cursor.moveToFirst())
                assertEquals(17000L, cursor.getLong(0))
                assertEquals(7000L, cursor.getLong(1))
                assertEquals(10000L, cursor.getLong(2))
                assertEquals(500L, cursor.getLong(3))
                assertEquals("partial", cursor.getString(4))
            }
            migrated.query("""
                SELECT amountCents, paymentMethod FROM payments WHERE id = 'legacy-payment-28'
            """.trimIndent()).use { cursor ->
                assertTrue("El abono histórico debe sobrevivir.", cursor.moveToFirst())
                assertEquals(7000L, cursor.getLong(0))
                assertEquals("Efectivo", cursor.getString(1))
            }
            migrated.query("""
                SELECT totalCents, paidCents, balanceCents, status
                FROM purchases WHERE id = 'legacy-purchase-28'
            """.trimIndent()).use { cursor ->
                assertTrue("La compra v28 debe sobrevivir.", cursor.moveToFirst())
                assertEquals(11500L, cursor.getLong(0))
                assertEquals(4500L, cursor.getLong(1))
                assertEquals(7000L, cursor.getLong(2))
                assertEquals("partial", cursor.getString(3))
            }
            migrated.query("""
                SELECT amountCents, paymentMethod FROM supplier_payments
                WHERE id = 'legacy-supplier-payment-28'
            """.trimIndent()).use { cursor ->
                assertTrue("El pago al proveedor debe sobrevivir.", cursor.moveToFirst())
                assertEquals(4500L, cursor.getLong(0))
                assertEquals("Transferencia", cursor.getString(1))
            }
            val integrity = migrated.query("PRAGMA integrity_check").use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getString(0)
            }
            assertEquals("ok", integrity)
            val foreignKeyViolations = migrated.query("PRAGMA foreign_key_check").use { cursor ->
                var count = 0
                while (cursor.moveToNext()) count++
                count
            }
            assertEquals("La migración no debe dejar referencias rotas.", 0, foreignKeyViolations)
        } finally {
            migrated.close()
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationTwentyEightThroughThirtySevenPreservesLegacySchemaAndCreatesOpeningBalanceAuditAndTransfers() {
        val helper = MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "migration-28-38-${java.util.UUID.randomUUID()}.db"
        val migrated = helper.createDatabase(databaseName, 28)
        try {
            val migrations = GestionProDatabase.registeredMigrations()
                .associateBy { it.startVersion to it.endVersion }
            for (version in 28 until 37) {
                val migration = migrations[version to (version + 1)]
                    ?: throw AssertionError("Falta migración $version a ${version + 1}")
                migration.migrate(migrated)
            }
            val adjustmentTableExists = migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'opening_balance_adjustments'"
            ).use { it.moveToFirst() }
            assertTrue("La migración 35→36 debe crear el libro de ajustes.", adjustmentTableExists)
            migrated.execSQL("""
                INSERT INTO opening_balance_adjustments(
                    id, accountType, accountId, previousAmountCents, newAmountCents,
                    previousBusinessDate, newBusinessDate, reason, changedAt
                ) VALUES(
                    'migration-audit-row', 'CUSTOMER', 'legacy-customer', 1000, 1500,
                    '2026-01-01', '2026-01-02', 'Prueba de migración', '2026-01-02T10:00:00'
                )
            """.trimIndent())
            migrated.query(
                "SELECT previousAmountCents, newAmountCents FROM opening_balance_adjustments WHERE id = 'migration-audit-row'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1_000L, cursor.getLong(0))
                assertEquals(1_500L, cursor.getLong(1))
            }
            val adjustmentIndexExists = migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_opening_balance_adjustments_accountType_accountId_changedAt'"
            ).use { it.moveToFirst() }
            assertTrue("Debe existir el índice del historial de ajustes.", adjustmentIndexExists)

            val transferTableExists = migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'cash_bank_transfers'"
            ).use { it.moveToFirst() }
            assertTrue("La migración 36→37 debe crear transferencias internas.", transferTableExists)
            migrated.execSQL("""
                INSERT INTO cash_bank_transfers(id, direction, amountCents, occurredAt, note, createdAt)
                VALUES('migration-transfer-row', 'CASH_TO_BANK', 12500,
                    '2026-12-20T10:00:00', 'Depósito migrado', '2026-12-20T10:00:00')
            """.trimIndent())
            migrated.query(
                "SELECT direction, amountCents FROM cash_bank_transfers WHERE id = 'migration-transfer-row'"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("CASH_TO_BANK", cursor.getString(0))
                assertEquals(12_500L, cursor.getLong(1))
            }
            val transferIndexExists = migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_cash_bank_transfers_occurredAt'"
            ).use { it.moveToFirst() }
            assertTrue("Debe existir el índice cronológico de transferencias.", transferIndexExists)
            val integrity = migrated.query("PRAGMA integrity_check").use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getString(0)
            }
            assertEquals("ok", integrity)
        } finally {
            migrated.close()
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationTwentyEightToTwentyNineCreatesServicesAgendaNotesAndIndependentFlags() {
        val helper = MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "migration-28-29-${java.util.UUID.randomUUID()}.db"
        // Validate the migration directly against the exported v28 schema.
        // MigrationTestHelper.runMigrationsAndValidate also requires a checked-in
        // v29 test asset; the generated v29 snapshot is validated separately by CI.
        val migrated = helper.createDatabase(databaseName, 28)
        GestionProDatabase.MIGRATION_28_29.migrate(migrated)
        try {
            val expectedTables = setOf("services", "appointments", "business_notes", "module_feature_settings")
            val actualTables = migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'table'"
            ).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
            assertTrue("La migración real desde v28 debe crear todas las tablas de Servicios y Agenda.", actualTables.containsAll(expectedTables))
            migrated.query("SELECT servicesEnabled, agendaEnabled FROM module_feature_settings WHERE id = 'default'").use { cursor ->
                assertTrue("Debe existir la configuración inicial de módulos.", cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
                assertEquals(0, cursor.getInt(1))
            }
        } finally {
            migrated.close()
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(databaseName)

        }
    }

    @Test
    fun migrationTwentyNineToThirtyPromotesExistingServiceCategoriesAndPreservesCatalog() {
        val helper = MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "migration-29-30-${java.util.UUID.randomUUID()}.db"
        val migrated = helper.createDatabase(databaseName, 28)
        try {
            GestionProDatabase.MIGRATION_28_29.migrate(migrated)
            migrated.execSQL(
                """INSERT INTO services(id, name, category, description, priceCents, estimatedCostCents,
                    durationMinutes, active, createdAt, updatedAt)
                    VALUES('legacy-service', 'Instalación eléctrica', 'Instalaciones', 'Trabajo residencial',
                    150000, 50000, 90, 1, '2026-12-01T09:00:00', '2026-12-01T09:00:00')"""
            )
            GestionProDatabase.MIGRATION_29_30.migrate(migrated)
            val categoryId = migrated.query("SELECT categoryId FROM services WHERE id = 'legacy-service'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                cursor.getString(0)
            }
            assertTrue("La categoría existente debe convertirse en administrable.", !categoryId.isNullOrBlank())
            migrated.query("SELECT name FROM service_categories WHERE id = ?", arrayOf(categoryId)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Instalaciones", cursor.getString(0))
            }
            migrated.query("SELECT name, priceCents FROM services WHERE id = 'legacy-service'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Instalación eléctrica", cursor.getString(0))
                assertEquals(150000L, cursor.getLong(1))
            }
            val indexExists = migrated.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_services_categoryId'"
            ).use { it.moveToFirst() }
            assertTrue(indexExists)
        } finally {
            migrated.close()
            InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(databaseName)
        }
    }



    @Test
    fun serviceChargeRequiresCompletedAppointmentAndPaymentsAreReversibleWithoutDeletingHistory() = runBlocking {
        val timestamp = now()
        dao.insertCustomer(CustomerEntity(
            id = "service-ledger-customer", name = "Cliente servicio",
            document = null, phone = "", address = "", createdAt = timestamp
        ))
        dao.insertService(ServiceEntity(
            id = "service-ledger-catalog", name = "Mantenimiento",
            category = "General", description = "Servicio de mantenimiento",
            priceCents = 10_000L, estimatedCostCents = null, durationMinutes = 45,
            createdAt = timestamp, updatedAt = timestamp
        ))
        dao.insertAppointment(AppointmentEntity(
            id = "service-ledger-appointment", customerId = "service-ledger-customer",
            serviceId = "service-ledger-catalog", title = "Mantenimiento",
            scheduledAt = timestamp, durationMinutes = 45, agreedPriceCents = 10_000L,
            status = "confirmed", notes = "", createdAt = timestamp, updatedAt = timestamp
        ))
        val charge = ServiceChargeEntity(
            id = "service-ledger-charge", appointmentId = "service-ledger-appointment",
            serviceId = "service-ledger-catalog", customerId = "service-ledger-customer",
            description = "Mantenimiento realizado", performedAt = timestamp,
            amountCents = 10_000L, costCents = null, status = "open",
            createdAt = timestamp, updatedAt = timestamp,
            currencyCode = "DOP"
        )

        assertTrue("Una cita confirmada no puede generar ingreso.", runCatching {
            dao.recordPerformedServiceCharge(charge)
        }.isFailure)
        dao.updateAppointmentStatus("service-ledger-appointment", "completed", timestamp)
        dao.recordPerformedServiceCharge(charge)
        assertTrue("No debe duplicarse el cargo de una misma cita.", runCatching {
            dao.recordPerformedServiceCharge(charge.copy(id = "service-ledger-charge-duplicate"))
        }.isFailure)

        val first = dao.registerServicePayment(
            charge.id, 3_000L, timestamp, "Primer abono",
            externalReference = "service-ledger-payment-1", paymentMethod = "Efectivo"
        )
        assertTrue(first is PaymentValidation.Accepted)
        val serviceBankAccount = com.gestiopro.app.data.local.BankAccountEntity(
            id = "service-ledger-bank-account",
            bankName = "Banco de prueba",
            accountName = "Cuenta de servicios",
            accountNumber = "TESTSERVICE123",
            accountType = "Corriente",
            currency = "DOP",
            active = true,
            createdAt = timestamp,
            updatedAt = timestamp
        )
        dao.createBankAccount(serviceBankAccount)
        val second = dao.registerServicePayment(
            charge.id, 7_000L, timestamp, "Pago final",
            externalReference = "service-ledger-payment-2",
            paymentMethod = "Transferencia",
            bankAccountId = serviceBankAccount.id
        )
        assertTrue(second is PaymentValidation.Accepted)
        assertEquals("paid", dao.serviceChargeById(charge.id)?.status)

        val excess = dao.registerServicePayment(
            charge.id, 1L, timestamp, "Intento de exceso"
        )
        assertTrue("No se debe permitir cobrar por encima del cargo.", excess is PaymentValidation.Overpayment)

        val originalPayment = dao.servicePaymentByExternalReference("service-ledger-payment-1")
            ?: throw AssertionError("El abono original debe conservarse.")
        assertTrue(dao.reverseServicePayment(originalPayment.id, timestamp, "Devolución al cliente"))
        assertEquals("partially_paid", dao.serviceChargeById(charge.id)?.status)
        assertEquals(7_000L, dao.netServicePaymentsCents(charge.id))
        assertEquals(timestamp, dao.servicePaymentById(originalPayment.id)?.reversedAt)
        assertEquals("Devolución al cliente", dao.servicePaymentById(originalPayment.id)?.reversalReason)
        assertTrue("Reintentar el mismo reverso debe ser idempotente.", dao.reverseServicePayment(
            originalPayment.id, timestamp, "Devolución al cliente"
        ))

        val dayStart = timestamp.take(10) + "T00:00:00"
        val dayEnd = java.time.LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(dayStart, dayEnd)
        assertEquals("Los cobros de servicios y sus reversos deben entrar una sola vez en el total cobrado.",
            7_000L, report.collectionsCents)
        assertEquals("El efectivo neto debe reflejar el reverso del abono en efectivo.",
            0L, report.cashCollectionsCents)
        assertEquals("La transferencia del servicio debe aparecer en cobros no efectivo.",
            7_000L, report.nonCashCollectionsCents)
        assertEquals("El saldo pendiente del servicio debe sumarse a cuentas por cobrar después de aplicar los abonos y su reversión.",
            3_000L, report.receivablesCents)
        assertEquals(
            "Ventas de hoy debe incluir servicios realizados del registro histórico, aunque sigan pendientes de cobro.",
            10_000L, dao.dashboardSummary(timestamp.take(10)).salesTodayCents
        )
        assertEquals("El reporte del período debe reconocer el servicio realizado como venta.",
            10_000L, report.salesCents)
        assertEquals("El acumulado mensual debe incluir el servicio histórico una sola vez.",
            10_000L, dao.monthlySalesTotals().single { it.month == timestamp.take(7) }.totalCents)
        val transactionRows = dao.periodTransactionsPage(dayStart, dayEnd, 100, 0)
        assertEquals(1, transactionRows.count { it.operationType == "Servicio realizado" && it.amountCents == 10_000L })
        assertEquals(2, transactionRows.count { it.operationType == "Cobro de servicio" })
        assertEquals(1, transactionRows.count { it.operationType == "Reversión de cobro de servicio" && it.amountCents == -3_000L })
        assertEquals("La reversión debe descontar el efectivo en la auditoría de transacciones.",
            0L, transactionRows.filter { it.operationType == "Cobro de servicio" || it.operationType == "Reversión de cobro de servicio" }
                .sumOf { it.cashImpactCents })

        val bank = dao.bankBalanceAt(dayEnd)
        assertEquals("El banco debe incluir la transferencia de servicio sin contar el abono en efectivo.",
            7_000L, bank.availableCents)
        val bankRows = dao.bankMovementsBetween(dayStart, dayEnd, 50, 0)
        assertEquals(1, bankRows.count { it.operationType == "Cobro de servicio" })
        assertEquals(7_000L, bankRows.single { it.operationType == "Cobro de servicio" }.impactCents)

        val statement = dao.customerAccountStatement("service-ledger-customer")
        assertEquals(1, statement.count { it.operationType == "Servicio realizado" && it.debitCents == 10_000L })
        assertEquals("El historial debe conservar el abono original y mostrar su reversión separadamente.",
            2, statement.count { it.operationType == "Cobro de servicio" })
        assertEquals(1, statement.count { it.operationType == "Reversión de cobro de servicio" && it.debitCents == 3_000L })
    }
    @Test
    fun unifiedSaleDoesNotRequireServiceCostAndIncludesServiceInDailySalesAndGrossProfit() = runBlocking {
        val timestamp = now()
        val product = ProductEntity(
            id = "unified-sale-product", sku = "UNIFIED-001", name = "Champú",
            costCents = 2_000L, priceCents = 10_000L, stockMilliUnits = 3_000L,
            active = true, updatedAt = timestamp,
            costCurrencyCode = "DOP", priceCurrencyCode = "DOP"
        )
        dao.insertProduct(product)
        val saleId = "unified-product-service-sale"
        val productLine = SaleLineEntity(
            id = "unified-product-line", saleId = saleId, productId = product.id,
            description = product.name, quantityMilliUnits = 1_000L,
            unitPriceCents = 10_000L, lineTotalCents = 10_000L,
            unitCostCents = 2_000L, costSnapshotKnown = true
        )
        val serviceLine = SaleServiceLineEntity(
            id = "unified-service-line", saleId = saleId, serviceId = null,
            description = "Lavado de cabello", quantityMilliUnits = 1_000L,
            unitPriceCents = 5_000L, lineTotalCents = 5_000L,
            unitCostCents = null
        )
        val sale = SaleEntity(
            id = saleId, customerId = null, subtotalCents = 15_000L,
            discountCents = 0L, totalCents = 15_000L, paidCents = 0L,
            balanceCents = 15_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        )

        dao.createSaleWithInitialPayment(
            sale, listOf(productLine), 15_000L, timestamp, "Efectivo",
            serviceLines = listOf(serviceLine)
        )

        assertEquals(2_000L, dao.findProduct(product.id)?.stockMilliUnits)
        assertEquals(1, dao.saleLinesForSale(saleId).size)
        assertEquals(1, dao.saleServiceLinesForSale(saleId).size)
        assertEquals(15_000L, dao.findSale(saleId)?.totalCents)
        assertEquals(0L, dao.findSale(saleId)?.balanceCents)
        assertEquals(15_000L, dao.paymentsForSale(saleId).sumOf { it.amountCents })

        val dayStart = timestamp.take(10) + "T00:00:00"
        val dayEnd = LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(dayStart, dayEnd)
        assertEquals("La venta del día debe incluir producto y servicio.", 15_000L, dao.dashboardSummary(timestamp.take(10)).salesTodayCents)
        assertEquals(15_000L, report.salesCents)
        assertEquals(15_000L, report.collectionsCents)
        assertEquals(15_000L, report.cashCollectionsCents)
        val profit = dao.periodProfit(dayStart, dayEnd)
        assertEquals("La utilidad del producto resta su costo; el servicio no exige costo de inventario.", 13_000L, profit.grossProfitCents)
        assertTrue("La venta debe calcularse sin costo obligatorio de servicio.", profit.profitReliable)
    }

    @Test
    fun serviceOnlySaleCanBeSavedWithoutCreatingInventoryLinesOrStockMovements() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-service-only-sale", timestamp)
        dao.insertService(ServiceEntity(
            id = "service-makeup",
            name = "Maquillaje",
            category = "Belleza",
            description = "Servicio de maquillaje",
            priceCents = 8_000L,
            estimatedCostCents = 3_000L,
            durationMinutes = 30,
            active = true,
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        val saleId = "unified-service-only-sale"
        val serviceLine = SaleServiceLineEntity(
            id = "unified-service-only-line", saleId = saleId, serviceId = "service-makeup",
            description = "Maquillaje", quantityMilliUnits = 1_000L,
            unitPriceCents = 8_000L, lineTotalCents = 8_000L,
            unitCostCents = null
        )
        val sale = SaleEntity(
            id = saleId, customerId = null, subtotalCents = 8_000L,
            discountCents = 0L, totalCents = 8_000L, paidCents = 0L,
            balanceCents = 8_000L, status = "open", createdAt = timestamp,
            currencyCode = "DOP"
        )

        dao.createSaleWithInitialPayment(
            sale, emptyList(), 8_000L, timestamp, "Transferencia",
            serviceLines = listOf(serviceLine),
            bankAccountId = bankAccountId
        )

        assertTrue(dao.saleLinesForSale(saleId).isEmpty())
        val persistedServiceLine = dao.saleServiceLinesForSale(saleId).single()
        assertEquals(serviceLine.copy(unitCostCents = 0L), persistedServiceLine)
        assertEquals(
            "El servicio debe registrarse sin convertir su precio en costo de producto.",
            0L, persistedServiceLine.unitCostCents
        )
        assertEquals(3_000L, dao.serviceById("service-makeup")?.estimatedCostCents)
        assertEquals(8_000L, dao.findSale(saleId)?.totalCents)
        assertEquals("Transferencia", dao.paymentsForSale(saleId).single().paymentMethod)
        assertTrue(dao.cancellationMovements(saleId, "SALE").isEmpty())
        val dayStart = timestamp.take(10) + "T00:00:00"
        val dayEnd = LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(dayStart, dayEnd)
        assertEquals("La venta del día debe incluir la venta exclusiva de servicio.", 8_000L, dao.dashboardSummary(timestamp.take(10)).salesTodayCents)
        assertEquals("El reporte debe incluir la venta exclusiva de servicio.", 8_000L, report.salesCents)
        assertEquals(8_000L, report.collectionsCents)
        assertEquals(0L, report.cashCollectionsCents)
        assertEquals(8_000L, report.nonCashCollectionsCents)
        val profit = dao.periodProfit(dayStart, dayEnd)
        assertEquals(8_000L, profit.grossProfitCents)
        assertTrue("La venta de servicio sin costo interno explícito debe ser confiable.", profit.profitReliable)
    }



    @Test
    fun catalogEstimatedServiceCostIsSnapshottedIntoUnifiedSaleAndGrossProfit() = runBlocking {
        val timestamp = now()
        val serviceId = "catalog-cost-integration-service"
        dao.insertService(ServiceEntity(
            id = serviceId,
            name = "Instalación",
            category = "Servicios",
            description = "Prueba de costo estimado",
            priceCents = 10_000L,
            estimatedCostCents = 4_000L,
            durationMinutes = 60,
            active = true,
            createdAt = timestamp,
            updatedAt = timestamp
        ))

        // Simulate a catalog edit before the sale: the latest estimate must be used.
        assertEquals(1, dao.updateService(
            serviceId, "Instalación", "Servicios", null,
            "Costo actualizado", 10_000L, 4_500L, 60, timestamp
        ))
        val catalogService = dao.serviceById(serviceId)
            ?: throw AssertionError("El servicio actualizado debe permanecer en el catálogo.")
        assertEquals(4_500L, catalogService.estimatedCostCents)

        val saleId = "catalog-cost-integration-sale"
        val sale = sale(saleId, 12_000L).copy(createdAt = timestamp)
        val serviceLine = SaleServiceLineEntity(
            id = "catalog-cost-integration-line",
            saleId = saleId,
            serviceId = serviceId,
            description = catalogService.name,
            quantityMilliUnits = 1_000L,
            unitPriceCents = 12_000L,
            lineTotalCents = 12_000L,
            // The sales cart snapshots the estimate selected from the catalog.
            unitCostCents = catalogService.estimatedCostCents
        )
        dao.createSaleWithInitialPayment(
            sale, emptyList(), 12_000L, timestamp, "Efectivo",
            serviceLines = listOf(serviceLine)
        )

        val savedLine = dao.saleServiceLinesForSale(saleId).single()
        assertEquals(4_500L, savedLine.unitCostCents)
        assertEquals(12_000L, savedLine.lineTotalCents)
        assertEquals(12_000L, dao.findSale(saleId)?.totalCents)
        assertEquals(12_000L, dao.paymentsForSale(saleId).sumOf { it.amountCents })
        assertTrue("Una línea de servicio no debe crear movimientos de inventario.",
            database.openHelper.readableDatabase.query(
                "SELECT COUNT(*) FROM stock_movements WHERE sourceId = ?",
                arrayOf(saleId)
            ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) == 0 })

        val dayStart = timestamp.take(10) + "T00:00:00"
        val dayEnd = LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val profit = dao.periodProfit(dayStart, dayEnd)
        assertEquals("La utilidad debe restar el costo estimado guardado en la factura.",
            7_500L, profit.grossProfitCents)
        assertTrue("El costo conocido del servicio debe producir una utilidad confiable.",
            profit.profitReliable)
    }



    @Test
    fun discountedServiceSaleSupportsStagedPaymentsAndKeepsProfitAndReceivablesConsistent() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-discounted-service-sale", timestamp)
        val serviceId = "discounted-service-ledger"
        dao.insertService(ServiceEntity(
            id = serviceId, name = "Reparación", category = "Servicios",
            description = "", priceCents = 12_000L, estimatedCostCents = 4_500L,
            durationMinutes = 60, active = true, createdAt = timestamp, updatedAt = timestamp
        ))
        val customerId = "discounted-service-ledger-customer"
        // Partial receivables are only valid for registered customers, never walk-in sales.
        dao.insertCustomer(CustomerEntity(
            id = customerId, name = "Cliente venta de servicio",
            document = null, phone = "", address = "", createdAt = timestamp
        ))
        val saleId = "discounted-service-ledger-sale"
        val sale = sale(saleId, 11_000L).copy(
            customerId = customerId,
            subtotalCents = 12_000L,
            discountCents = 1_000L,
            totalCents = 11_000L,
            // createSaleWithInitialPayment receives an unpaid/open header;
            // it records the initial collection and updates the receivable atomically.
            paidCents = 0L,
            balanceCents = 11_000L,
            status = "open",
            createdAt = timestamp,
            dueAt = LocalDate.now().plusDays(30).toString()
        )
        val serviceLine = SaleServiceLineEntity(
            id = "discounted-service-ledger-line", saleId = saleId,
            serviceId = serviceId, description = "Reparación",
            quantityMilliUnits = 1_000L, unitPriceCents = 12_000L,
            lineTotalCents = 12_000L, unitCostCents = 4_500L
        )

        dao.createSaleWithInitialPayment(
            sale, emptyList(), 2_000L, timestamp, "Efectivo",
            serviceLines = listOf(serviceLine)
        )
        val savedPayment = dao.paymentsForSale(saleId).single()
        assertEquals(2_000L, savedPayment.amountCents)
        assertEquals("Efectivo", savedPayment.paymentMethod)

        val secondPayment = dao.registerPayment(
            saleId, 3_000L, timestamp, "Segundo abono",
            externalReference = "discounted-service-ledger-payment-2",
            paymentMethod = "Transferencia", bankAccountId = bankAccountId
        )
        assertTrue(secondPayment is PaymentValidation.Accepted)
        assertEquals(5_000L, dao.netSalePaymentsCents(saleId))
        assertEquals(6_000L, dao.findSale(saleId)?.balanceCents)
        assertEquals(11_000L, dao.findSale(saleId)?.totalCents)
        assertEquals(4_500L, dao.saleServiceLinesForSale(saleId).single().unitCostCents)

        val dayStart = timestamp.take(10) + "T00:00:00"
        val dayEnd = LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(dayStart, dayEnd)
        assertEquals(11_000L, report.salesCents)
        assertEquals(5_000L, report.collectionsCents)
        assertEquals(2_000L, report.cashCollectionsCents)
        assertEquals(3_000L, report.nonCashCollectionsCents)
        assertEquals(6_000L, report.receivablesCents)
        val profit = dao.periodProfit(dayStart, dayEnd)
        assertEquals("La utilidad debe usar el total neto después del descuento y restar el costo estimado.",
            6_500L, profit.grossProfitCents)
        assertTrue(profit.profitReliable)
        val stockCount = database.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM stock_movements WHERE sourceId = ?",
            arrayOf(saleId)
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        assertEquals("Una venta solo de servicio no debe tocar el inventario.", 0, stockCount)
    }


    @Test
    fun mixedProductAndServiceSaleKeepsDiscountPaymentsCashInventoryAndProfitConsistent() = runBlocking {
        val timestamp = now()
        val bankAccountId = createTestBankAccount("bank-mixed-service-sale", timestamp)
        val stockProduct = product(stock = 2_000L).copy(
            id = "mixed-smart-sale-product",
            sku = "MIXED-SMART-001",
            name = "Producto mixto",
            costCents = 3_000L,
            priceCents = 8_000L,
            updatedAt = timestamp
        )
        dao.createProductWithOpeningStock(stockProduct)
        val serviceId = "mixed-smart-sale-service"
        dao.insertService(ServiceEntity(
            id = serviceId,
            name = "Instalación",
            category = "Servicios",
            description = "",
            priceCents = 12_000L,
            estimatedCostCents = 4_500L,
            durationMinutes = 60,
            active = true,
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        val customerId = "mixed-smart-sale-customer"
        dao.insertCustomer(CustomerEntity(
            id = customerId,
            name = "Cliente mixto",
            document = null,
            phone = "",
            address = "",
            createdAt = timestamp
        ))

        val saleId = "mixed-smart-sale-ledger"
        val productLine = SaleLineEntity(
            id = "mixed-smart-sale-product-line",
            saleId = saleId,
            productId = stockProduct.id,
            description = stockProduct.name,
            quantityMilliUnits = 1_000L,
            unitPriceCents = 8_000L,
            lineTotalCents = 8_000L,
            unitCostCents = 3_000L,
            costSnapshotKnown = true
        )
        val serviceLine = SaleServiceLineEntity(
            id = "mixed-smart-sale-service-line",
            saleId = saleId,
            serviceId = serviceId,
            description = "Instalación",
            quantityMilliUnits = 1_000L,
            unitPriceCents = 12_000L,
            lineTotalCents = 12_000L,
            unitCostCents = 4_500L
        )
        val sale = sale(saleId, 18_000L).copy(
            customerId = customerId,
            subtotalCents = 20_000L,
            discountCents = 2_000L,
            totalCents = 18_000L,
            paidCents = 0L,
            balanceCents = 18_000L,
            status = "open",
            createdAt = timestamp,
            dueAt = LocalDate.now().plusDays(30).toString()
        )

        dao.createSaleWithInitialPayment(
            sale = sale,
            lines = listOf(productLine),
            initialPaymentCents = 5_000L,
            paidAt = timestamp,
            paymentMethod = "Efectivo",
            serviceLines = listOf(serviceLine)
        )
        val secondPayment = dao.registerPayment(
            saleId,
            4_000L,
            timestamp,
            "Segundo abono",
            externalReference = "mixed-smart-sale-transfer",
            paymentMethod = "Transferencia", bankAccountId = bankAccountId
        )
        assertTrue("El segundo abono debe aceptarse.", secondPayment is PaymentValidation.Accepted)

        val savedSale = dao.findSale(saleId)!!
        assertEquals(20_000L, savedSale.subtotalCents)
        assertEquals(2_000L, savedSale.discountCents)
        assertEquals(18_000L, savedSale.totalCents)
        assertEquals(9_000L, savedSale.paidCents)
        assertEquals(9_000L, savedSale.balanceCents)
        assertEquals("partial", savedSale.status)
        assertEquals(3_000L, dao.saleLinesForSale(saleId).single().unitCostCents)
        assertEquals(4_500L, dao.saleServiceLinesForSale(saleId).single().unitCostCents)
        assertEquals(1_000L, dao.findProduct(stockProduct.id)!!.stockMilliUnits)

        val stockMovements = database.openHelper.readableDatabase.query(
            "SELECT COUNT(*) FROM stock_movements WHERE sourceId = ?",
            arrayOf(saleId)
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        assertEquals("Solo el producto debe generar movimiento de inventario.", 1, stockMovements)

        val dayStart = timestamp.take(10) + "T00:00:00"
        val dayEnd = LocalDate.parse(timestamp.take(10)).plusDays(1).toString() + "T00:00:00"
        val report = dao.periodReport(dayStart, dayEnd)
        assertEquals(18_000L, report.salesCents)
        assertEquals(9_000L, report.collectionsCents)
        assertEquals(5_000L, report.cashCollectionsCents)
        assertEquals(4_000L, report.nonCashCollectionsCents)
        assertEquals(9_000L, report.receivablesCents)
        val profit = dao.periodProfit(dayStart, dayEnd)
        assertEquals("La utilidad descuenta ambos costos del total neto con descuento.", 10_500L, profit.grossProfitCents)
        assertTrue(profit.profitReliable)
    }


    @Test
    fun completedAppointmentCanBeLinkedToExactlyOneUnifiedSale() = runBlocking {
        val timestamp = now()
        val appointmentId = "appointment-linked-once"
        dao.insertAppointment(AppointmentEntity(
            id = appointmentId,
            customerId = null,
            serviceId = null,
            title = "Servicio realizado",
            scheduledAt = timestamp,
            durationMinutes = 45,
            agreedPriceCents = 1_500L,
            status = "completed",
            notes = "",
            createdAt = timestamp,
            updatedAt = timestamp
        ))

        assertEquals(appointmentId, dao.completedUnbilledAppointments().single().id)

        val firstSale = sale("appointment-linked-sale-1", 1_500L)
        val firstLine = SaleServiceLineEntity(
            id = "appointment-linked-line-1",
            saleId = firstSale.id,
            serviceId = null,
            description = "Servicio realizado",
            quantityMilliUnits = 1_000L,
            unitPriceCents = 1_500L,
            lineTotalCents = 1_500L,
            unitCostCents = 0L,
            appointmentId = appointmentId
        )
        dao.createSaleWithLines(firstSale, emptyList(), listOf(firstLine))
        assertEquals(firstSale.id, dao.saleServiceLineForAppointment(appointmentId)?.saleId)
        assertTrue(dao.completedUnbilledAppointments().none { it.id == appointmentId })

        val secondSale = sale("appointment-linked-sale-2", 1_500L)
        val secondLine = firstLine.copy(id = "appointment-linked-line-2", saleId = secondSale.id)
        assertTrue("La misma cita no puede generar una segunda factura.", runCatching {
            dao.createSaleWithLines(secondSale, emptyList(), listOf(secondLine))
        }.isFailure)
        assertEquals(null, dao.findSale(secondSale.id))
        assertEquals(firstSale.id, dao.saleServiceLineForAppointment(appointmentId)?.saleId)
    }

    @Test
    fun fullyReversedSaleAndPurchasePaymentsAllowSafeCancellation() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 1_000L))
        val sale = sale("cancel-after-refund-sale", 10_000L)
        dao.createSaleWithLines(sale, listOf(saleLine(sale.id)))
        assertTrue(dao.registerPayment(sale.id, 5_000L, timestamp, "Cobro parcial") is PaymentValidation.Accepted)
        val salePayment = dao.paymentsForSale(sale.id).single()
        assertTrue(dao.reverseSalePayment(salePayment.id, timestamp, "Reembolso completo"))
        assertEquals(0L, dao.netSalePaymentsCents(sale.id))
        dao.cancelUnpaidSale(sale.id, timestamp)
        assertEquals("cancelled", dao.saleById(sale.id)?.status)
        assertEquals(1_000L, dao.findProduct("product-1")?.stockMilliUnits)

        val purchaseProduct = product(stock = 0L).copy(
            id = "cancel-after-refund-purchase-product",
            sku = "CANCEL-REFUND-PURCHASE"
        )
        dao.createProductWithOpeningStock(purchaseProduct)
        val purchase = PurchaseEntity(
            id = "cancel-after-refund-purchase",
            supplierId = null,
            subtotalCents = 5_000L,
            discountCents = 0L,
            totalCents = 5_000L,
            paidCents = 0L,
            balanceCents = 5_000L,
            status = "open",
            createdAt = timestamp
        , currencyCode = "DOP")
        val purchaseLine = PurchaseLineEntity(
            id = "cancel-after-refund-purchase-line",
            purchaseId = purchase.id,
            productId = purchaseProduct.id,
            description = purchaseProduct.name,
            quantityMilliUnits = 1_000L,
            unitCostCents = 5_000L,
            lineTotalCents = 5_000L
        )
        dao.createPurchaseWithLines(purchase, listOf(purchaseLine))
        assertTrue(dao.registerSupplierPayment(
            purchase.id, 2_500L, timestamp, "Pago parcial"
        ) is PaymentValidation.Accepted)
        val supplierPayment = dao.supplierPaymentsForPurchase(purchase.id).single()
        assertTrue(dao.reverseSupplierPayment(supplierPayment.id, timestamp, "Reembolso completo"))
        assertEquals(0L, dao.netPurchasePaymentsCents(purchase.id))
        dao.cancelUnpaidPurchase(purchase.id, timestamp)
        assertEquals("cancelled", dao.purchaseById(purchase.id)?.status)
        assertEquals(0L, dao.findProduct(purchaseProduct.id)?.stockMilliUnits)
    }

    @Test
    fun partialPaymentReversalsStillBlockSaleAndPurchaseCancellation() = runBlocking {
        val timestamp = now()
        dao.createProductWithOpeningStock(product(stock = 2_000L))
        val sale = sale("cancel-with-net-sale-payment", 10_000L)
        dao.createSaleWithLines(sale, listOf(saleLine(sale.id)))
        assertTrue(dao.registerPayment(sale.id, 4_000L, timestamp, "Primer abono") is PaymentValidation.Accepted)
        assertTrue(dao.registerPayment(sale.id, 2_000L, timestamp, "Segundo abono") is PaymentValidation.Accepted)
        val firstSalePayment = dao.paymentsForSale(sale.id).first()
        assertTrue(dao.reverseSalePayment(firstSalePayment.id, timestamp, "Reversión del primer abono"))
        assertEquals(2_000L, dao.netSalePaymentsCents(sale.id))
        assertTrue("No se anula una venta que conserva pagos netos.", runCatching {
            dao.cancelUnpaidSale(sale.id, timestamp)
        }.isFailure)
        assertEquals("partial", dao.saleById(sale.id)?.status)
        assertEquals(1_000L, dao.findProduct("product-1")?.stockMilliUnits)

        val purchaseProduct = product(stock = 0L).copy(
            id = "cancel-with-net-purchase-payment-product",
            sku = "CANCEL-NET-PURCHASE"
        )
        dao.createProductWithOpeningStock(purchaseProduct)
        val purchase = PurchaseEntity(
            id = "cancel-with-net-purchase-payment",
            supplierId = null,
            subtotalCents = 5_000L,
            discountCents = 0L,
            totalCents = 5_000L,
            paidCents = 0L,
            balanceCents = 5_000L,
            status = "open",
            createdAt = timestamp
        , currencyCode = "DOP")
        val purchaseLine = PurchaseLineEntity(
            id = "cancel-with-net-purchase-payment-line",
            purchaseId = purchase.id,
            productId = purchaseProduct.id,
            description = purchaseProduct.name,
            quantityMilliUnits = 1_000L,
            unitCostCents = 5_000L,
            lineTotalCents = 5_000L
        )
        dao.createPurchaseWithLines(purchase, listOf(purchaseLine))
        assertTrue(dao.registerSupplierPayment(
            purchase.id, 2_000L, timestamp, "Primer abono"
        ) is PaymentValidation.Accepted)
        assertTrue(dao.registerSupplierPayment(
            purchase.id, 1_000L, timestamp, "Segundo abono"
        ) is PaymentValidation.Accepted)
        val firstSupplierPayment = dao.supplierPaymentsForPurchase(purchase.id).first()
        assertTrue(dao.reverseSupplierPayment(firstSupplierPayment.id, timestamp, "Reversión del primer abono"))
        assertEquals(1_000L, dao.netPurchasePaymentsCents(purchase.id))
        assertTrue("No se anula una compra que conserva pagos netos.", runCatching {
            dao.cancelUnpaidPurchase(purchase.id, timestamp)
        }.isFailure)
        assertEquals("partial", dao.purchaseById(purchase.id)?.status)
        assertEquals(1_000L, dao.findProduct(purchaseProduct.id)?.stockMilliUnits)
    }

    @Test
    fun migrationThirtyTwoToThirtyThreePreservesLegacyAppointmentLinks() = runBlocking {
        val timestamp = now()
        val appointmentId = "migration-appointment-32"
        dao.insertAppointment(AppointmentEntity(
            id = appointmentId, customerId = null, serviceId = null,
            title = "Cita histórica", scheduledAt = timestamp, durationMinutes = 30,
            agreedPriceCents = 1_500L, status = "completed", notes = "",
            createdAt = timestamp, updatedAt = timestamp
        ))
        dao.insertSale(sale("migration-sale-32", 1_500L))
        dao.insertServiceCharge(ServiceChargeEntity(
            id = "migration-charge-32", appointmentId = appointmentId,
            serviceId = null, customerId = null, description = "Servicio histórico",
            performedAt = timestamp, amountCents = 1_500L, costCents = 500L,
            status = "open", createdAt = timestamp, updatedAt = timestamp
        ))

        val db = database.openHelper.writableDatabase
        db.execSQL("PRAGMA foreign_keys=OFF")
        db.execSQL("DROP TABLE sale_service_lines")
        db.execSQL("""CREATE TABLE sale_service_lines (
            id TEXT NOT NULL PRIMARY KEY,
            saleId TEXT NOT NULL,
            serviceId TEXT,
            description TEXT NOT NULL,
            quantityMilliUnits INTEGER NOT NULL CHECK(quantityMilliUnits > 0),
            unitPriceCents INTEGER NOT NULL CHECK(unitPriceCents >= 0),
            lineTotalCents INTEGER NOT NULL CHECK(lineTotalCents >= 0),
            unitCostCents INTEGER,
            legacyChargeId TEXT,
            FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )""")
        db.execSQL("""
            INSERT INTO sale_service_lines (
                id, saleId, serviceId, description, quantityMilliUnits,
                unitPriceCents, lineTotalCents, unitCostCents, legacyChargeId
            ) VALUES (
                'migration-line-32', 'migration-sale-32', NULL, 'Servicio histórico',
                1000, 1500, 1500, 500, 'migration-charge-32'
            )
        """)
        GestionProDatabase.MIGRATION_32_33.migrate(db)
        db.execSQL("PRAGMA foreign_keys=ON")

        val migrated = db.query("""
            SELECT appointmentId, description, lineTotalCents, legacyChargeId
            FROM sale_service_lines WHERE id = 'migration-line-32'
        """).use { cursor ->
            assertTrue(cursor.moveToFirst())
            listOf(cursor.getString(0), cursor.getString(1), cursor.getLong(2), cursor.getString(3))
        }
        assertEquals(listOf(appointmentId, "Servicio histórico", 1_500L, "migration-charge-32"), migrated)

        val foreignKeys = db.query("PRAGMA foreign_key_list('sale_service_lines')").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(2) to cursor.getString(3))
            }
        }
        assertTrue(foreignKeys.contains("appointments" to "appointmentId"))
        db.execSQL("INSERT INTO sales_returns (id, saleId, amountCents, settlement, reason, createdAt, paymentMethod) VALUES ('legacy-sale-refund', 'migration-sale-32', 500, 'refund', 'Histórico', '$timestamp', 'Efectivo')")
        // This in-memory database starts at the current schema (v34). Rewind only
        // the return tables to their genuine v33 shape before exercising 33 -> 34.
        db.execSQL("DROP INDEX IF EXISTS index_sales_returns_refundCompletedAt")
        db.execSQL("DROP INDEX IF EXISTS index_purchase_returns_refundCompletedAt")
        db.execSQL("ALTER TABLE sales_returns DROP COLUMN refundCompletedAt")
        db.execSQL("ALTER TABLE sales_returns DROP COLUMN refundStatus")
        db.execSQL("ALTER TABLE purchase_returns DROP COLUMN refundCompletedAt")
        db.execSQL("ALTER TABLE purchase_returns DROP COLUMN refundStatus")
        GestionProDatabase.MIGRATION_33_34.migrate(db)
        val legacyRefunds = db.query("""
            SELECT refundStatus, refundCompletedAt FROM sales_returns WHERE id = 'legacy-sale-refund'
        """.trimIndent()).use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getString(0) to cursor.getString(1)
        }
        assertEquals("completed" to timestamp, legacyRefunds)
        val purchaseRefundColumns = db.query("PRAGMA table_info('purchase_returns')").use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) }
        }
        assertTrue(purchaseRefundColumns.containsAll(setOf("refundStatus", "refundCompletedAt")))

        // A partially restored v34 database may already contain agendaMode.
        // Re-running 34 -> 35 must remain safe and must not duplicate the column.
        GestionProDatabase.MIGRATION_34_35.migrate(db)
        val agendaModeColumns = db.query("PRAGMA table_info('module_feature_settings')").use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == "agendaMode") add(cursor.getString(1))
                }
            }
        }
        assertEquals(listOf("agendaMode"), agendaModeColumns)
    }

    @Test
    fun appointmentCannotBeInvoicedBeforeCompletionOrToAnotherCustomer() = runBlocking {
        val timestamp = now()
        dao.insertAppointment(AppointmentEntity(
            id = "appointment-not-completed",
            customerId = null,
            serviceId = null,
            title = "Cita pendiente",
            scheduledAt = timestamp,
            durationMinutes = 30,
            agreedPriceCents = 1_000L,
            status = "confirmed",
            notes = "",
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        val pendingSale = sale("appointment-pending-sale", 1_000L)
        val pendingLine = SaleServiceLineEntity(
            "appointment-pending-line", pendingSale.id, null, "Servicio", 1_000L,
            1_000L, 1_000L, 0L, appointmentId = "appointment-not-completed"
        )
        assertTrue(runCatching {
            dao.createSaleWithLines(pendingSale, emptyList(), listOf(pendingLine))
        }.isFailure)
        assertEquals(null, dao.findSale(pendingSale.id))

        // A completed appointment owned by customer A must never be billed to customer B.
        dao.insertCustomer(CustomerEntity(
            id = "appointment-owner-a", name = "Cliente A", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertCustomer(CustomerEntity(
            id = "appointment-owner-b", name = "Cliente B", document = null,
            phone = "", address = "", createdAt = timestamp
        ))
        dao.insertAppointment(AppointmentEntity(
            id = "appointment-customer-mismatch",
            customerId = "appointment-owner-a",
            serviceId = null,
            title = "Servicio de Cliente A",
            scheduledAt = timestamp,
            durationMinutes = 30,
            agreedPriceCents = 1_000L,
            status = "completed",
            notes = "",
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        val wrongCustomerSale = sale("appointment-wrong-customer-sale", 1_000L)
            .copy(customerId = "appointment-owner-b")
        val wrongCustomerLine = SaleServiceLineEntity(
            "appointment-wrong-customer-line", wrongCustomerSale.id, null,
            "Servicio de Cliente A", 1_000L, 1_000L, 1_000L, 0L,
            appointmentId = "appointment-customer-mismatch"
        )
        val mismatch = runCatching {
            dao.createSaleWithLines(wrongCustomerSale, emptyList(), listOf(wrongCustomerLine))
        }
        assertTrue("Una cita no puede facturarse a un cliente distinto.", mismatch.isFailure)
        assertEquals(null, dao.findSale(wrongCustomerSale.id))
        assertEquals(null, dao.saleServiceLineForAppointment("appointment-customer-mismatch"))
    }

    @Test
    fun appointmentLifecycleRejectsInvalidStatesAndTerminalStateResurrection() = runBlocking {
        val timestamp = now()
        val appointmentId = "appointment-lifecycle-guard"
        dao.insertAppointment(AppointmentEntity(
            id = appointmentId,
            customerId = null,
            serviceId = null,
            title = "Cita de prueba",
            scheduledAt = timestamp,
            durationMinutes = 30,
            agreedPriceCents = 0L,
            status = "pending",
            notes = "",
            createdAt = timestamp,
            updatedAt = timestamp
        ))

        assertEquals(1, dao.updateAppointmentStatus(appointmentId, "confirmed", timestamp))
        assertEquals("confirmed", dao.appointmentById(appointmentId)?.status)
        assertEquals(1, dao.updateAppointmentStatus(appointmentId, "completed", timestamp))
        assertEquals("completed", dao.appointmentById(appointmentId)?.status)
        assertTrue("Una cita realizada no debe volver a pendiente.", runCatching {
            dao.updateAppointmentStatus(appointmentId, "pending", timestamp)
        }.isFailure)
        assertTrue("Una cita realizada no debe poder cancelarse retroactivamente.", runCatching {
            dao.updateAppointmentStatus(appointmentId, "cancelled", timestamp)
        }.isFailure)
        assertTrue("No se aceptan estados inventados.", runCatching {
            dao.updateAppointmentStatus(appointmentId, "paid", timestamp)
        }.isFailure)
        assertEquals("completed", dao.appointmentById(appointmentId)?.status)
    }
 
    @Test
    fun businessNotesCanBeEditedAndDeletedWithReminderLifecycleFields() = runBlocking {
        val timestamp = now()
        val firstReminder = LocalDateTime.now().plusDays(1).withSecond(0).withNano(0).toString()
        val nextReminder = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0).toString()
        val id = "business-note-edit-delete"
        dao.insertBusinessNote(BusinessNoteEntity(
            id = id, customerId = null, appointmentId = null,
            title = "Seguimiento inicial", content = "Detalle inicial",
            reminderAt = firstReminder, createdAt = timestamp, updatedAt = timestamp
        ))
        assertEquals(1, dao.updateBusinessNote(
            id, "Seguimiento actualizado", "Detalle actualizado",
            nextReminder, now()
        ))
        val edited = dao.allBusinessNotes().single { it.id == id }
        assertEquals("Seguimiento actualizado", edited.title)
        assertEquals("Detalle actualizado", edited.content)
        assertEquals(nextReminder, edited.reminderAt)

        assertTrue("No se aceptan recordatorios pasados.", runCatching {
            dao.updateBusinessNote(id, "Seguimiento", "Detalle", "2000-01-01T10:00:00", now())
        }.isFailure)
        assertEquals("Seguimiento actualizado", dao.allBusinessNotes().single { it.id == id }.title)

        assertEquals(1, dao.updateBusinessNote(
            id, "Sin recordatorio", "Detalle conservado", null, now()
        ))
        assertEquals(null, dao.allBusinessNotes().single { it.id == id }.reminderAt)
        assertEquals(1, dao.deleteBusinessNote(id))
        assertTrue(dao.allBusinessNotes().none { it.id == id })
        assertTrue("No se permite eliminar dos veces la misma anotación.", runCatching {
            dao.deleteBusinessNote(id)
        }.isFailure)
    }

    @Test
    fun appointmentDetailsCanBeEditedOnlyBeforeCompletionAndPreserveFinancialLinks() = runBlocking {
        val timestamp = now()
        val id = "appointment-edit-guard"
        dao.insertAppointment(AppointmentEntity(
            id = id, customerId = null, serviceId = null, title = "Cita inicial",
            scheduledAt = timestamp, durationMinutes = 30, agreedPriceCents = 1500L,
            status = "pending", notes = "Nota inicial", createdAt = timestamp, updatedAt = timestamp
        ))
        assertEquals(1, dao.updateAppointmentDetails(
            id, "Cita corregida", "2026-12-20T11:30:00", 45, 2500L,
            "Nota corregida", "2026-12-19T12:00:00"
        ))
        val edited = dao.appointmentById(id)!!
        assertEquals("Cita corregida", edited.title)
        assertEquals("2026-12-20T11:30:00", edited.scheduledAt)
        assertEquals(45, edited.durationMinutes)
        assertEquals(2500L, edited.agreedPriceCents)
        assertEquals("Nota corregida", edited.notes)
        dao.updateAppointmentStatus(id, "completed", "2026-12-20T12:00:00")
        assertTrue("Una cita realizada conserva su historial y no puede reescribirse.", runCatching {
            dao.updateAppointmentDetails(id, "Cambio indebido", "2026-12-21T10:00:00", 30, 1000L, "", "2026-12-20T12:01:00")
        }.isFailure)
        assertEquals("Cita corregida", dao.appointmentById(id)?.title)
        assertTrue("Las notas de una cita realizada tampoco deben reescribirse.", runCatching {
            dao.updateAppointmentNotes(id, "Cambio posterior", "2026-12-20T12:02:00")
        }.isFailure)
        assertEquals("Nota corregida", dao.appointmentById(id)?.notes)
    }

    @Test
    fun serviceCatalogAppointmentsAndChargesLockBusinessCurrency() = runBlocking {
        assertEquals(0, dao.financialOperationCount())

        val timestamp = now()
        dao.insertService(ServiceEntity(
            id = "currency-lock-service",
            name = "Servicio de prueba",
            category = "General",
            description = "",
            priceCents = 12_500L,
            estimatedCostCents = 4_000L,
            durationMinutes = 30,
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        assertEquals("Un servicio con precio o costo registrado fija la moneda del negocio.", 1, dao.financialOperationCount())

        dao.insertCustomer(CustomerEntity(
            id = "currency-lock-customer",
            name = "Cliente de prueba",
            document = null,
            phone = "",
            address = "",
            createdAt = timestamp
        ))
        dao.insertAppointment(AppointmentEntity(
            id = "currency-lock-appointment",
            customerId = "currency-lock-customer",
            serviceId = "currency-lock-service",
            title = "Servicio agendado",
            scheduledAt = timestamp,
            durationMinutes = 30,
            agreedPriceCents = 15_000L,
            status = "confirmed",
            notes = "",
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        assertEquals("El precio acordado de una cita también debe fijar la moneda.", 2, dao.financialOperationCount())

        dao.insertServiceCharge(ServiceChargeEntity(
            id = "currency-lock-charge",
            appointmentId = null,
            serviceId = null,
            customerId = null,
            description = "Cargo histórico independiente",
            performedAt = timestamp,
            amountCents = 8_000L,
            costCents = null,
            status = "open",
            createdAt = timestamp,
            updatedAt = timestamp
        ))
        assertEquals("Los cargos de servicio independientes deben fijar la moneda.", 3, dao.financialOperationCount())

        dao.insertServicePayment(ServicePaymentEntity(
            id = "currency-lock-payment",
            chargeId = "currency-lock-charge",
            amountCents = 2_000L,
            paymentMethod = "Efectivo",
            paidAt = timestamp
        ))
        assertEquals("Los pagos de servicios deben permanecer dentro del bloqueo monetario.", 4, dao.financialOperationCount())
    }



}

/**
 * Persistent database/backup tests must never touch the installed app's real
 * database, preferences, cache, or product photos. Every test gets a private
 * directory and namespaced preferences, even when the instrumentation runs on
 * a user's physical device.
 */
internal class IsolatedInstrumentedContext(base: Context) : ContextWrapper(base) {
    private val root = java.io.File(base.cacheDir, "gestiopro-instrumented-${java.util.UUID.randomUUID()}").apply {
        check(mkdirs() || isDirectory)
    }
    private val isolatedPreferences = mutableMapOf<String, SharedPreferences>()

    override fun getApplicationContext(): Context = this

    override fun getDatabasePath(name: String): java.io.File =
        java.io.File(java.io.File(root, "databases").apply { mkdirs() }, name)

    override fun getFilesDir(): java.io.File =
        java.io.File(root, "files").apply { mkdirs() }

    override fun getCacheDir(): java.io.File =
        java.io.File(root, "cache").apply { mkdirs() }

    override fun getNoBackupFilesDir(): java.io.File =
        java.io.File(root, "no_backup").apply { mkdirs() }

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        isolatedPreferences.getOrPut(name) {
            baseContext.getSharedPreferences("${root.name}-$name", mode)
        }

    override fun deleteDatabase(name: String): Boolean {
        val file = getDatabasePath(name)
        return listOf(file, java.io.File(file.path + "-wal"), java.io.File(file.path + "-shm"))
            .all { !it.exists() || it.delete() }
    }

    fun cleanup() {
        isolatedPreferences.values.forEach { it.edit().clear().commit() }
        root.deleteRecursively()
    }









}


