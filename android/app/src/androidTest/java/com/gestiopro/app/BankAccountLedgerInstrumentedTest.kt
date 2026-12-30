package com.gestiopro.app

import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gestiopro.app.data.local.BankAccountEntity
import com.gestiopro.app.data.local.BankAccountBalanceRow
import com.gestiopro.app.data.local.BankAccountMovementEntity
import com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity
import com.gestiopro.app.data.local.BankAccountHistoryRow
import com.gestiopro.app.data.local.BankMovementRow
import com.gestiopro.app.data.local.sameBankMovementOrigin
import com.gestiopro.app.data.local.BankOpeningBalanceEntity
import com.gestiopro.app.data.local.aggregateBankBalancesByCurrency
import com.gestiopro.app.data.local.CashBankTransferEntity
import com.gestiopro.app.data.local.ExpenseEntity
import com.gestiopro.app.data.local.SaleEntity
import com.gestiopro.app.data.local.PurchaseEntity
import com.gestiopro.app.data.local.ServiceChargeEntity
import com.gestiopro.app.data.local.GestionProDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BankAccountLedgerInstrumentedTest {

    @Test
    fun bankTransferReversalCannotBeReversedAgainFromHistory() {
        val original = CashBankTransferEntity(
            id = "original-transfer",
            direction = "CASH_TO_BANK",
            amountCents = 5_000L,
            occurredAt = "2026-12-20T10:00:00",
            note = "Depósito",
            createdAt = "2026-12-20T10:00:00",
            destinationBankAccountId = "bank-account"
        )
        val reversal = original.copy(
            id = "reversal-transfer",
            direction = "BANK_TO_CASH",
            sourceBankAccountId = "bank-account",
            destinationBankAccountId = null,
            reversalOfTransferId = original.id
        )

        assertTrue(canReverseCashBankTransfer(original, setOf("bank-account")))
        assertFalse(canReverseCashBankTransfer(reversal, setOf("bank-account")))
    }

    @Test
    fun orphanedBankAccountReferencesAreNeverPresentedAsCashOrReversible() {
        val knownAccount = BankAccountBalanceRow(
            accountId = "known-bank-account",
            bankName = "Banco de prueba",
            accountName = "Cuenta operativa",
            currency = "DOP",
            active = true,
            openingBalanceCents = 0L,
            openingBusinessDate = null,
            availableCents = 0L
        )
        val knownIds = setOf(knownAccount.accountId)
        val orphanedId = "missing-bank-account"

        val orphanedDeposit = CashBankTransferEntity(
            id = "orphaned-deposit",
            direction = "CASH_TO_BANK",
            amountCents = 12_500L,
            occurredAt = "2026-12-20T10:00:00",
            note = "Referencia histórica",
            createdAt = "2026-12-20T10:00:00",
            destinationBankAccountId = orphanedId
        )
        val orphanedWithdrawal = CashBankTransferEntity(
            id = "orphaned-withdrawal",
            direction = "BANK_TO_CASH",
            amountCents = 12_500L,
            occurredAt = "2026-12-20T10:00:00",
            note = "Referencia histórica",
            createdAt = "2026-12-20T10:00:00",
            sourceBankAccountId = orphanedId
        )

        assertFalse(canReverseCashBankTransfer(orphanedDeposit, knownIds))
        assertFalse(canReverseCashBankTransfer(orphanedWithdrawal, knownIds))
        assertEquals(
            "Cuenta bancaria no disponible (missing-)",
            bankTransferAccountDisplayName(null, orphanedId, isCashSide = false, role = "destino")
        )
        assertEquals(
            "Caja",
            bankTransferAccountDisplayName(null, null, isCashSide = true, role = "origen")
        )
        assertEquals(
            "Cuenta bancaria de origen no identificada",
            bankTransferAccountDisplayName(null, null, isCashSide = false, role = "origen")
        )
        assertEquals(
            "Banco de prueba · Cuenta operativa",
            bankTransferAccountDisplayName(knownAccount, knownAccount.accountId, isCashSide = false, role = "destino")
        )
    }

    @Test
    fun bankOpeningBalanceIsExcludedAtItsExactMidnightBoundary() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val businessDate = java.time.LocalDate.now().toString()
            val createdAt = "${businessDate}T00:00:00"
            val bank = account("Banco de prueba", "Cuenta de apertura", "DOP", createdAt)
            dao.createBankAccount(bank)
            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity(
                    id = "opening-boundary-${bank.id}",
                    bankAccountId = bank.id,
                    businessDate = businessDate,
                    amountCents = 10_000L,
                    note = "Saldo inicial",
                    createdAt = createdAt
                )
            )

            val atMidnight = dao.bankAccountBalancesAt("${businessDate}T00:00:00").single()
            assertEquals("La apertura no es efectiva antes de su instante de inicio.", 0L, atMidnight.availableCents)
            assertEquals(0L, atMidnight.openingBalanceCents)

            val afterMidnight = dao.bankAccountBalancesAt("${businessDate}T00:00:01").single()
            assertEquals(10_000L, afterMidnight.availableCents)
            assertEquals(10_000L, afterMidnight.openingBalanceCents)
        } finally {
            database.close()
        }
    }


    @Test
    fun bankHistoryDeduplicationRequiresMatchingOriginAndReference() {
        val legacyExpense = BankMovementRow(
            occurredAt = "2026-12-25T10:00:00",
            operationType = "Gasto",
            referenceId = "shared-reference",
            sourceType = "EXPENSE",
            counterparty = "Operación",
            details = "Gasto por transferencia",
            amountCents = 1_000L,
            impactCents = -1_000L,
            balanceAfterCents = 9_000L
        )
        val assignedExpense = BankAccountHistoryRow(
            accountId = "account-1",
            bankName = "Banco",
            accountName = "Cuenta",
            currency = "DOP",
            occurredAt = legacyExpense.occurredAt,
            operationType = "EXPENSE",
            referenceId = legacyExpense.referenceId,
            sourceType = "EXPENSE",
            description = "EXPENSE",
            impactCents = -1_000L,
            openingBalanceCents = 10_000L,
            balanceAfterCents = 9_000L
        )
        val unrelatedTransferWithSameId = assignedExpense.copy(
            operationType = "Depósito desde caja",
            sourceType = "CASH_BANK_TRANSFER"
        )

        assertTrue(sameBankMovementOrigin(legacyExpense, assignedExpense))
        assertFalse(
            "Dos tablas pueden reutilizar el mismo ID; el origen también debe coincidir.",
            sameBankMovementOrigin(legacyExpense, unrelatedTransferWithSameId)
        )
    }

    @Test
    fun bankHistorySqlDeduplicatesOnlyMatchingSourceWhenTableIdsCollide() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val start = "2026-12-25T00:00:00"
            val end = "2026-12-26T00:00:00"
            val now = "2026-12-25T10:00:00"
            val bank = account("Banco de prueba", "Cuenta de prueba", "DOP", now)
            dao.createBankAccount(bank)
            val sharedId = "same-id-across-origins"

            dao.recordExpense(
                ExpenseEntity(
                    id = sharedId,
                    category = "Operativo",
                    description = "Gasto con transferencia",
                    amountCents = 1_000L,
                    occurredAt = now,
                    paymentMethod = "Transferencia",
                    note = "",
                    createdAt = now,
                    currencyCode = "DOP"
                ),
                bank.id
            )
            dao.recordBankAccountTransfer(
                CashBankTransferEntity(
                    id = sharedId,
                    direction = "CASH_TO_BANK",
                    amountCents = 2_000L,
                    occurredAt = now,
                    note = "Depósito de prueba",
                    createdAt = now,
                    destinationBankAccountId = bank.id
                ),
                "DOP"
            )

            val legacyRows = dao.bankMovementsBetween(start, end, 100, 0)
                .filter { it.referenceId == sharedId }
            val assignedRows = dao.bankAccountHistoryBetween(start, end)
                .filter { it.referenceId == sharedId }

            assertEquals(setOf("EXPENSE", "CASH_BANK_TRANSFER"), legacyRows.map { it.sourceType }.toSet())
            assertEquals(setOf("EXPENSE", "CASH_BANK_TRANSFER"), assignedRows.map { it.sourceType }.toSet())
            assertTrue(
                "Cada movimiento legacy debe deduplicarse solo contra su misma fuente y referencia.",
                legacyRows.all { legacy -> assignedRows.any { assigned -> sameBankMovementOrigin(legacy, assigned) } }
            )
            val unassignedRows = dao.bankMovementsBetween(start, end, 100, 0).filterNot { legacy ->
                dao.bankAccountHistoryBetween(start, end).any { assigned -> sameBankMovementOrigin(legacy, assigned) }
            }
            assertTrue(unassignedRows.none { it.referenceId == sharedId })
        } finally {
            database.close()
        }
    }

    @Test
    fun unassignedBankHistoryKeepsRunningBalanceSeparateFromAccountLedger() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val start = "2026-12-25T00:00:00"
            val end = "2026-12-26T00:00:00"
            val openingDate = "2026-12-24"
            val openingAt = "2026-12-24T08:00:00"
            val assignedAt = "2026-12-25T10:00:00"
            val legacyAt = "2026-12-25T11:00:00"
            val depositAt = "2026-12-25T12:00:00"
            val legacyTransferAt = "2026-12-25T13:00:00"
            val bank = account("Banco conciliación", "Cuenta asignada", "DOP", openingAt)
            dao.createBankAccount(bank)
            dao.recordBankOpeningBalance(
                BankOpeningBalanceEntity(
                    id = "legacy-global-bank-opening",
                    businessDate = openingDate,
                    amountCents = 50_000L,
                    note = "Apertura histórica global sin cuenta",
                    createdAt = openingAt
                )
            )
            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity(
                    id = "assigned-account-opening",
                    bankAccountId = bank.id,
                    businessDate = openingDate,
                    amountCents = 20_000L,
                    note = "Apertura de cuenta identificada",
                    createdAt = openingAt
                )
            )

            val assignedExpense = ExpenseEntity(
                id = "assigned-bank-expense",
                category = "Operativo",
                description = "Gasto vinculado a cuenta",
                amountCents = 10_000L,
                occurredAt = assignedAt,
                paymentMethod = "Transferencia",
                note = "",
                createdAt = assignedAt,
                currencyCode = "DOP"
            )
            dao.recordExpense(assignedExpense, bank.id)

            val legacyExpense = ExpenseEntity(
                id = "unassigned-legacy-expense",
                category = "Operativo",
                description = "Gasto histórico sin cuenta",
                amountCents = 5_000L,
                occurredAt = legacyAt,
                paymentMethod = "Transferencia",
                note = "",
                createdAt = legacyAt,
                currencyCode = null
            )
            // Direct insertion models an imported historical row without a bank-account link.
            dao.insertExpense(legacyExpense)

            val assignedDeposit = transfer("CASH_TO_BANK", depositAt, destination = bank.id)
                .copy(id = "assigned-cash-bank-deposit", amountCents = 2_000L, createdAt = depositAt)
            dao.recordBankAccountTransfer(assignedDeposit, "DOP")

            val legacyTransfer = transfer("CASH_TO_BANK", legacyTransferAt)
                .copy(
                    id = "unassigned-legacy-transfer",
                    amountCents = 3_000L,
                    createdAt = legacyTransferAt,
                    sourceBankAccountId = null,
                    destinationBankAccountId = null
                )
            // Legacy transfer rows without account IDs remain visible in the dedicated transfer list.
            dao.insertCashBankTransfer(legacyTransfer)

            val completeHistory = dao.bankMovementsBetween(start, end, 100, 0)
            val unassignedHistory = dao.unassignedBankMovementsBetween(start, end, 100, 0)
            assertTrue(completeHistory.any { it.referenceId == assignedExpense.id })
            assertTrue(completeHistory.any { it.referenceId == assignedDeposit.id })
            assertTrue(completeHistory.any { it.referenceId == legacyTransfer.id })
            assertEquals(listOf(legacyExpense.id), unassignedHistory.map { it.referenceId })
            assertEquals(45_000L, unassignedHistory.single().balanceAfterCents)
            assertEquals(
                35_000L,
                completeHistory.single { it.referenceId == legacyExpense.id }.balanceAfterCents
            )

            val accountHistory = dao.bankAccountHistoryBetween(start, end)
            assertEquals(setOf("EXPENSE", "CASH_BANK_TRANSFER"), accountHistory.map { it.sourceType }.toSet())
            assertEquals(12_000L, accountHistory.last().balanceAfterCents)
            assertEquals(
                12_000L,
                dao.bankAccountBalancesAt(end).single { it.accountId == bank.id }.availableCents
            )
            assertTrue(
                dao.cashBankTransferPairsBetween(start, end).any { it.id == legacyTransfer.id }
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun bankMovementReversalRetryRejectsChangedOriginalMovement() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.of(2026, 12, 25, 10, 0).toString()
            val bank = account("Banco reversión retry", "Cuenta de prueba", "DOP", now)
            dao.createBankAccount(bank)
            val original = BankAccountMovementEntity(
                id = "retry-original-movement",
                bankAccountId = bank.id,
                movementType = "TEST_CREDIT",
                referenceType = "TEST_OPERATION",
                referenceId = "retry-original-reference",
                amountCents = 5_000L,
                occurredAt = now,
                createdAt = now
            )
            val reversal = BankAccountMovementEntity(
                id = "retry-original-movement-reversal",
                bankAccountId = bank.id,
                movementType = "TEST_REVERSAL",
                referenceType = "TEST_REVERSAL",
                referenceId = original.referenceId,
                amountCents = -original.amountCents,
                occurredAt = LocalDateTime.parse(now).plusMinutes(1).toString(),
                createdAt = LocalDateTime.parse(now).plusMinutes(1).toString(),
                reversalOfMovementId = original.id
            )

            dao.recordBankAccountMovement(original)
            dao.recordBankAccountMovement(reversal)
            // Preserve the reversal's foreign-key target while simulating a damaged
            // historical source row whose amount no longer matches the compensation.
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = ? WHERE id = ?",
                arrayOf<Any>(4_000L, original.id)
            )

            assertTrue(
                "Un reintento no debe aceptar una reversión cuyo movimiento original fue alterado.",
                runCatching { dao.recordBankAccountMovement(reversal) }.isFailure
            )
            assertEquals(reversal, dao.bankAccountMovementById(reversal.id))
        } finally {
            database.close()
        }
    }

    @Test
    fun bankMovementRetryMustMatchImmutableIdentityAndCreationTimestamp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.of(2026, 12, 25, 10, 0).toString()
            val bank = account("Banco de prueba", "Cuenta de prueba", "DOP", now)
            dao.createBankAccount(bank)
            val movement = BankAccountMovementEntity(
                id = "immutable-ledger-retry",
                bankAccountId = bank.id,
                movementType = "TEST_CREDIT",
                referenceType = "TEST_OPERATION",
                referenceId = "immutable-reference",
                amountCents = 5_000L,
                occurredAt = now,
                createdAt = now
            )

            dao.recordBankAccountMovement(movement)
            dao.recordBankAccountMovement(movement)
            assertEquals(movement, dao.bankAccountMovementById(movement.id))

            assertTrue("Un reintento con otro ID no debe aceptarse como la misma operación.", runCatching {
                dao.recordBankAccountMovement(movement.copy(id = "different-ledger-id"))
            }.isFailure)
            assertTrue("Un reintento con otra fecha de creación no debe aceptarse.", runCatching {
                dao.recordBankAccountMovement(
                    movement.copy(createdAt = LocalDateTime.parse(now).plusSeconds(1).toString())
                )
            }.isFailure)
            assertEquals(1, dao.bankAccountMovementsBefore(bank.id, "9999-12-31T23:59:59").size)
        } finally {
            database.close()
        }
    }

    @Test
    fun transferReversalRequiresEveryReferencedBankAccountToResolve() {
        val now = LocalDateTime.of(2026, 12, 24, 12, 0).toString()
        val account = account("Banco conocido", "Cuenta operativa", "DOP", now)
        val knownAccounts = listOf(account)
        val deposit = CashBankTransferEntity(
            id = "deposit",
            direction = "CASH_TO_BANK",
            amountCents = 1_000L,
            occurredAt = now,
            note = "Depósito",
            createdAt = now,
            destinationBankAccountId = account.id
        )
        assertTrue(canReverseCashBankTransfer(deposit, setOf(account.id)))
        assertTrue(!canReverseCashBankTransfer(
            deposit.copy(destinationBankAccountId = "missing-account"),
            setOf(account.id)
        ))
        assertTrue(!canReverseCashBankTransfer(
            deposit.copy(destinationBankAccountId = null),
            setOf(account.id)
        ))

        val withdrawal = deposit.copy(
            id = "withdrawal",
            direction = "BANK_TO_CASH",
            sourceBankAccountId = account.id,
            destinationBankAccountId = null
        )
        assertTrue(canReverseCashBankTransfer(withdrawal, setOf(account.id)))
        assertTrue(!canReverseCashBankTransfer(
            withdrawal.copy(sourceBankAccountId = "missing-account"),
            setOf(account.id)
        ))

        val betweenBanks = deposit.copy(
            id = "between-banks",
            direction = "BANK_TO_BANK",
            sourceBankAccountId = account.id,
            destinationBankAccountId = "missing-account"
        )
        assertTrue(!canReverseCashBankTransfer(betweenBanks, setOf(account.id)))
        assertTrue(!canReverseCashBankTransfer(
            betweenBanks.copy(destinationBankAccountId = account.id),
            setOf(account.id)
        ))
    }

    @Test
    fun invalidAmountAndCrossCurrencyBankTransfersAreNotOfferedForReversal() {
        val zeroDeposit = CashBankTransferEntity(
            id = "zero-deposit",
            direction = "CASH_TO_BANK",
            amountCents = 0L,
            occurredAt = "2026-12-20T10:00:00",
            note = "Importe inválido",
            createdAt = "2026-12-20T10:00:00",
            destinationBankAccountId = "dop-account"
        )
        assertFalse(canReverseCashBankTransfer(zeroDeposit, setOf("dop-account")))
        assertFalse(canReverseCashBankTransfer(
            zeroDeposit.copy(amountCents = -100L), setOf("dop-account")
        ))

        val betweenBanks = zeroDeposit.copy(
            id = "cross-currency-transfer",
            direction = "BANK_TO_BANK",
            amountCents = 1_000L,
            sourceBankAccountId = "dop-account",
            destinationBankAccountId = "usd-account"
        )
        val knownIds = setOf("dop-account", "usd-account")
        assertFalse(canReverseCashBankTransfer(
            betweenBanks,
            knownIds,
            mapOf("dop-account" to "DOP", "usd-account" to "USD")
        ))
        assertTrue(canReverseCashBankTransfer(
            betweenBanks,
            knownIds,
            mapOf("dop-account" to "DOP", "usd-account" to "DOP")
        ))
    }

    @Test
    fun orphanedTransferAccountDoesNotHideTheRestOfBankHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val timestamp = LocalDateTime.now().withNano(0).toString()
            val validAccount = account("Banco válido", "Cuenta válida", "DOP", timestamp)
            dao.createBankAccount(validAccount)
            val validAccountId = validAccount.id
            val date = LocalDateTime.parse(timestamp).toLocalDate()
            val start = date.atStartOfDay().toString()
            val end = date.plusDays(1).atStartOfDay().toString()

            val db = database.openHelper.writableDatabase
            db.execSQL("PRAGMA foreign_keys = OFF")
            try {
                db.execSQL(
                    """
                    INSERT INTO cash_bank_transfers(
                        id, direction, amountCents, occurredAt, note, createdAt,
                        sourceBankAccountId, destinationBankAccountId
                    ) VALUES (?, 'BANK_TO_BANK', 2500, ?, 'Referencia huérfana', ?, ?, ?)
                    """.trimIndent(),
                    arrayOf("orphan-transfer-history", timestamp, timestamp, validAccountId, "missing-bank-account")
                )
            } finally {
                db.execSQL("PRAGMA foreign_keys = ON")
            }

            val transfers = dao.cashBankTransferPairsBetween(start, end)
            assertEquals(1, transfers.size)
            assertFalse(canReverseCashBankTransfer(
                transfers.single(),
                setOf(validAccountId),
                mapOf(validAccountId to "DOP")
            ))

            val history = dao.bankAccountHistoryBetween(start, end)
            assertEquals("La parte de la cuenta existente debe conservarse.", 1, history.size)
            assertEquals(validAccountId, history.single().accountId)
            assertEquals("Transferencia enviada", history.single().operationType)
        } finally {
            database.close()
        }
    }

    @Test
    fun unresolvedBankAccountIsNeverPresentedAsCashAndCannotBeReversed() {
        val orphanedDeposit = CashBankTransferEntity(
            id = "orphaned-deposit",
            direction = "CASH_TO_BANK",
            amountCents = 1_000L,
            occurredAt = "2026-12-25T10:00:00",
            note = "Histórico",
            createdAt = "2026-12-25T10:00:00",
            destinationBankAccountId = "missing-account-id"
        )
        assertEquals(
            "Cuenta bancaria no disponible (missing-)",
            bankTransferAccountDisplayName(
                account = null,
                accountId = orphanedDeposit.destinationBankAccountId,
                isCashSide = false,
                role = "destino"
            )
        )
        assertTrue(!canReverseCashBankTransfer(orphanedDeposit, emptySet()))

        val genuineCashSide = bankTransferAccountDisplayName(
            account = null,
            accountId = null,
            isCashSide = true,
            role = "origen"
        )
        assertEquals("Caja", genuineCashSide)
    }

    @Test
    fun internalTransfersRequireExplicitAccountsAndPreserveCurrency() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val dopA = account("Banco A", "Ahorro principal", "DOP", now)
            val dopB = account("Banco B", "Cuenta corriente", "DOP", now)
            val usd = account("Banco C", "Cuenta USD", "USD", now)
            val euro = account("Banco D", "Cuenta EUR", "EUR", now)
            val currencyEditable = account("Banco E", "Cuenta editable", "DOP", now)
            dao.createBankAccount(currencyEditable)
            listOf("JPY", "KWD", "NOT-A-CURRENCY").forEach { unsupported ->
                assertTrue("La moneda $unsupported no es compatible con almacenamiento en centavos.", runCatching {
                    dao.updateBankAccount(
                        currencyEditable.id, currencyEditable.bankName, currencyEditable.accountName,
                        currencyEditable.accountNumber, currencyEditable.accountType, unsupported, now
                    )
                }.isFailure)
            }
            assertEquals("DOP", dao.bankAccountById(currencyEditable.id)?.currency)
            listOf("JPY", "KWD").forEach { unsupported ->
                assertTrue("La creación de una cuenta $unsupported debe rechazarse.", runCatching {
                    dao.createBankAccount(account("Banco inválido", "Cuenta $unsupported", unsupported, now))
                }.isFailure)
            }
            assertTrue("Una moneda que no pertenece a ISO 4217 debe rechazarse.", runCatching {
                dao.updateBankAccount(
                    currencyEditable.id, currencyEditable.bankName, currencyEditable.accountName,
                    currencyEditable.accountNumber, currencyEditable.accountType, "NOT-A-CURRENCY", now
                )
            }.isFailure)
            dao.createBankAccount(dopA)
            dao.createBankAccount(dopB)
            dao.createBankAccount(usd)
            dao.createBankAccount(euro)

            val missingDestination = runCatching {
                dao.recordBankAccountTransfer(
                    transfer("CASH_TO_BANK", now, destination = null),
                    "DOP"
                )
            }
            assertTrue("Un depósito no debe guardarse sin cuenta bancaria destino.", missingDestination.isFailure)

            val missingSource = runCatching {
                dao.recordBankAccountTransfer(
                    transfer("BANK_TO_CASH", now, source = null),
                    "DOP"
                )
            }
            assertTrue("Un retiro no debe guardarse sin cuenta bancaria origen.", missingSource.isFailure)

            val crossCurrency = runCatching {
                dao.recordBankAccountTransfer(
                    transfer("BANK_TO_BANK", now, source = dopA.id, destination = usd.id),
                    "DOP"
                )
            }
            assertTrue("No se deben mezclar DOP y USD en una transferencia interna.", crossCurrency.isFailure)

            // EUR has two decimal places and remains supported without conversion.
            dao.recordBankAccountTransfer(
                transfer("CASH_TO_BANK", now, destination = euro.id).copy(
                    id = "deposit-eur",
                    amountCents = 25_000L
                ),
                "EUR"
            )
            assertEquals(
                25_000L,
                dao.bankAccountBalancesAt(LocalDateTime.now().toLocalDate().plusDays(1).toString())
                    .single { it.accountId == euro.id }.availableCents
            )

            val sameAccount = runCatching {
                dao.recordBankAccountTransfer(
                    transfer("BANK_TO_BANK", now, source = dopA.id, destination = dopA.id),
                    "DOP"
                )
            }
            assertTrue("Una cuenta no puede ser origen y destino a la vez.", sameAccount.isFailure)

            dao.recordBankAccountOpeningBalance(
                com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity(
                    id = UUID.randomUUID().toString(),
                    bankAccountId = dopA.id,
                    businessDate = LocalDateTime.now().toLocalDate().toString(),
                    amountCents = 100000L,
                    note = "Apertura A",
                    createdAt = now
                )
            )
            dao.recordBankAccountOpeningBalance(
                com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity(
                    id = UUID.randomUUID().toString(),
                    bankAccountId = dopB.id,
                    businessDate = LocalDateTime.now().toLocalDate().toString(),
                    amountCents = 200000L,
                    note = "Apertura B",
                    createdAt = now
                )
            )
            val bankTransfer = transfer("BANK_TO_BANK", now, source = dopA.id, destination = dopB.id)
            dao.recordBankAccountTransfer(bankTransfer, "DOP")
            val accountBalances = dao.bankAccountBalancesAt(LocalDateTime.now().toLocalDate().plusDays(1).toString())
            val balanceA = accountBalances.single { it.accountId == dopA.id }
            val balanceB = accountBalances.single { it.accountId == dopB.id }
            assertEquals(87500L, balanceA.availableCents)
            assertEquals(212500L, balanceB.availableCents)
            assertEquals(300000L, balanceA.availableCents + balanceB.availableCents)
            val savedBankTransfer = dao.cashBankTransfersBetween("0001-01-01", "9999-12-31")
                .single { it.id == bankTransfer.id }
            assertEquals(dopA.id, savedBankTransfer.sourceBankAccountId)
            assertEquals(dopB.id, savedBankTransfer.destinationBankAccountId)

            val globalLedger = dao.bankMovementsBetween("0001-01-01", "9999-12-31")
            val bankToBankRow = globalLedger.single { it.referenceId == bankTransfer.id }
            assertEquals(
                "Una transferencia entre bancos no debe alterar el total bancario global.",
                0L,
                bankToBankRow.impactCents
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun cashDepositAndWithdrawalUpdateOnlyTheSelectedBankAccount() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val accountA = account("Banco A", "Cuenta A", "DOP", now)
            val accountB = account("Banco B", "Cuenta B", "DOP", now)
            dao.createBankAccount(accountA)
            dao.createBankAccount(accountB)

            dao.recordBankAccountTransfer(
                transfer("CASH_TO_BANK", now, destination = accountA.id),
                "DOP"
            )
            dao.recordBankAccountTransfer(
                transfer("BANK_TO_CASH", now, source = accountB.id),
                "DOP"
            )

            // Anchor the cutoff to the transfers' timestamp so midnight rollover is harmless.
            val balances = dao.bankAccountBalancesAt(LocalDateTime.parse(now).plusDays(1).toString())
            assertEquals(12500L, balances.single { it.accountId == accountA.id }.availableCents)
            assertEquals(-12500L, balances.single { it.accountId == accountB.id }.availableCents)
            val movements = dao.cashBankTransfersBetween("0001-01-01", "9999-12-31")
            assertEquals(accountA.id, movements.first { it.direction == "CASH_TO_BANK" }.destinationBankAccountId)
            assertEquals(accountB.id, movements.first { it.direction == "BANK_TO_CASH" }.sourceBankAccountId)
        } finally {
            database.close()
        }
    }

    @Test
    fun inactiveBankAccountsCannotReceiveNewTransfers() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val account = account("Banco", "Cuenta inactiva", "DOP", now)
            dao.createBankAccount(account)
            assertEquals(1, dao.deactivateBankAccount(account.id, now))
            val result = runCatching {
                dao.recordBankAccountTransfer(
                    transfer("CASH_TO_BANK", now, destination = account.id),
                    "DOP"
                )
            }
            assertTrue("Una cuenta inactiva no debe recibir nuevos movimientos.", result.isFailure)
            assertTrue(dao.activeBankAccounts().isEmpty())
            assertNotNull(dao.bankAccountById(account.id))
            val historicalBalance = dao.bankAccountBalancesAt(LocalDateTime.now().toLocalDate().plusDays(1).toString())
            assertEquals(1, historicalBalance.size)
            assertEquals(false, historicalBalance.single().active)
        } finally {
            database.close()
        }
    }

    @Test
    fun appendOnlyBankMovementsAreIdempotentAndAllowOnlyOneExactReversal() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val bank = account("Banco", "Cuenta ledger", "DOP", now)
            dao.createBankAccount(bank)
            val original = BankAccountMovementEntity(
                id = UUID.randomUUID().toString(),
                bankAccountId = bank.id,
                movementType = "EXPENSE",
                referenceType = "expense",
                referenceId = "expense-ledger-test",
                amountCents = -27500L,
                occurredAt = now,
                createdAt = now
            )
            dao.recordBankAccountMovement(original)
            // An exact retry must preserve the original immutable ledger identity.
            dao.recordBankAccountMovement(original)
            val alteredIdentityRetry = runCatching {
                dao.recordBankAccountMovement(original.copy(id = UUID.randomUUID().toString()))
            }
            assertTrue("Un reintento no puede sustituir el ID inmutable del asiento.", alteredIdentityRetry.isFailure)
            assertEquals(1, dao.bankAccountMovementsBefore(bank.id, "9999-12-31T23:59:59").size)

            val reversal = BankAccountMovementEntity(
                id = UUID.randomUUID().toString(),
                bankAccountId = bank.id,
                movementType = "REVERSAL",
                referenceType = "expense",
                referenceId = "expense-ledger-test-reversal",
                amountCents = 27500L,
                occurredAt = now,
                createdAt = now,
                reversalOfMovementId = original.id
            )
            dao.recordBankAccountMovement(reversal)
            val duplicateReversal = runCatching {
                dao.recordBankAccountMovement(
                    reversal.copy(id = UUID.randomUUID().toString(), referenceId = "expense-ledger-test-reversal-duplicate")
                )
            }
            assertTrue("Un movimiento original no puede revertirse dos veces.", duplicateReversal.isFailure)
            val saved = dao.bankAccountMovementsBefore(bank.id, "9999-12-31T23:59:59")
            assertEquals(2, saved.size)
            assertEquals(0L, saved.sumOf { it.amountCents })
        } finally {
            database.close()
        }
    }

    @Test
    fun bankPaidExpenseUpdatesSelectedAccountAndVoidAppendsExactReversal() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val account = account("Banco", "Cuenta de gastos", "DOP", now)
            val expense = ExpenseEntity(
                id = "expense-bank-ledger-test",
                category = "Transporte",
                description = "Pago de prueba",
                amountCents = 42000L,
                occurredAt = now,
                paymentMethod = "Transferencia",
                note = "",
                createdAt = now,
                currencyCode = "DOP"
            )
            assertTrue("Un gasto por transferencia no puede registrarse sin cuenta bancaria.", runCatching {
                dao.recordExpense(expense, null)
            }.isFailure)
            dao.createBankAccount(account)
            val usdAccount = account("Banco USD", "Cuenta USD", "USD", now)
            dao.createBankAccount(usdAccount)
            assertTrue("Un gasto DOP no puede registrarse en una cuenta USD.", runCatching {
                dao.recordExpense(expense, usdAccount.id)
            }.isFailure)
            dao.recordExpense(expense, account.id)
            val afterExpense = dao.bankAccountBalancesAt(LocalDateTime.now().toLocalDate().plusDays(1).toString())
                .single { it.accountId == account.id }
            assertEquals(-42000L, afterExpense.availableCents)

            val voidedAt = LocalDateTime.now().plusMinutes(1).toString()
            dao.voidExpense(expense.id, "Registro de prueba anulado", voidedAt)
            // Base the exclusive cutoff on the reversal timestamp itself. The test can
            // cross midnight between creating the expense and voiding it.
            val afterVoid = dao.bankAccountBalancesAt(LocalDateTime.parse(voidedAt).plusDays(1).toString())
                .single { it.accountId == account.id }
            assertEquals(0L, afterVoid.availableCents)
            val movements = dao.bankAccountMovementsBefore(account.id, "9999-12-31T23:59:59")
            assertEquals(2, movements.size)
            assertEquals(-42000L, movements.first { it.movementType == "EXPENSE" }.amountCents)
            assertEquals(42000L, movements.first { it.movementType == "EXPENSE_REVERSAL" }.amountCents)
        } finally {
            database.close()
        }
    }

    @Test
    fun voidExpenseRejectsDamagedOriginalBankMovementAndRollsBack() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().withNano(0).toString()
            val bank = account("Banco prueba", "Cuenta gasto", "DOP", now)
            dao.createBankAccount(bank)
            val expense = ExpenseEntity(
                id = "expense-damaged-bank-reference",
                category = "Transporte",
                description = "Gasto con referencia dañada",
                amountCents = 7_500L,
                occurredAt = now,
                paymentMethod = "Transferencia",
                note = "",
                createdAt = now,
                currencyCode = "DOP"
            )
            dao.recordExpense(expense, bank.id)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET referenceType = ? WHERE id = ?",
                arrayOf("ALTERED_EXPENSE", "expense:${expense.id}")
            )

            assertTrue(
                "No debe anularse un gasto si el movimiento bancario original perdió su referencia.",
                runCatching {
                    dao.voidExpense(expense.id, "Prueba de integridad", LocalDateTime.parse(now).plusMinutes(1).toString())
                }.isFailure
            )
            assertEquals(null, dao.expenseById(expense.id)?.voidedAt)
            assertEquals(
                -7_500L,
                dao.bankAccountBalancesAt(LocalDateTime.parse(now).toLocalDate().plusDays(1).toString())
                    .single { it.accountId == bank.id }.availableCents
            )
            assertEquals(
                1,
                dao.bankAccountMovementsBefore(bank.id, "9999-12-31T23:59:59").size
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun bankTransfersForInitialSaleAndPurchasePaymentsUseSelectedAccounts() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val salesAccount = account("Banco A", "Cobros", "DOP", now)
            val purchasesAccount = account("Banco B", "Pagos", "DOP", now)
            dao.createBankAccount(salesAccount)
            dao.createBankAccount(purchasesAccount)

            dao.insertSale(SaleEntity(
                id = "initial-bank-sale-ledger-test", customerId = null,
                subtotalCents = 45000L, discountCents = 0L, totalCents = 45000L,
                paidCents = 0L, balanceCents = 45000L, status = "open", createdAt = now,
                currencyCode = "DOP"
            ))
            dao.insertPurchase(PurchaseEntity(
                id = "initial-bank-purchase-ledger-test", supplierId = null,
                subtotalCents = 12000L, discountCents = 0L, totalCents = 12000L,
                paidCents = 0L, balanceCents = 12000L, status = "open", createdAt = now,
                currencyCode = "DOP"
            ))
            assertTrue("Un cobro por transferencia no puede omitirse la cuenta bancaria.", runCatching {
                dao.registerPayment(
                    "initial-bank-sale-ledger-test", 45000L, now, "Pago inicial",
                    externalReference = "initial-sale-missing-bank-ref",
                    paymentMethod = "Transferencia", bankAccountId = null
                )
            }.isFailure)
            assertTrue("Un pago por transferencia no puede omitirse la cuenta bancaria.", runCatching {
                dao.registerSupplierPayment(
                    "initial-bank-purchase-ledger-test", 12000L, now, "Pago inicial",
                    externalReference = "initial-purchase-missing-bank-ref",
                    paymentMethod = "Transferencia", bankAccountId = null
                )
            }.isFailure)

            val usdAccount = account("Banco USD", "Cuenta USD", "USD", now)
            dao.createBankAccount(usdAccount)
            assertTrue("Un cobro DOP no puede registrarse en una cuenta USD.", runCatching {
                dao.registerPayment(
                    "initial-bank-sale-ledger-test", 45000L, now, "Pago inicial",
                    externalReference = "initial-sale-wrong-currency-ref",
                    paymentMethod = "Transferencia", bankAccountId = usdAccount.id
                )
            }.isFailure)
            assertTrue("Un pago DOP no puede registrarse en una cuenta USD.", runCatching {
                dao.registerSupplierPayment(
                    "initial-bank-purchase-ledger-test", 12000L, now, "Pago inicial",
                    externalReference = "initial-purchase-wrong-currency-ref",
                    paymentMethod = "Transferencia", bankAccountId = usdAccount.id
                )
            }.isFailure)

            dao.registerPayment(
                "initial-bank-sale-ledger-test", 45000L, now, "Pago inicial",
                externalReference = "initial-sale-bank-ref",
                paymentMethod = "Transferencia", bankAccountId = salesAccount.id
            )
            dao.registerSupplierPayment(
                "initial-bank-purchase-ledger-test", 12000L, now, "Pago inicial",
                externalReference = "initial-purchase-bank-ref",
                paymentMethod = "Transferencia", bankAccountId = purchasesAccount.id
            )
            assertTrue("Un reintento no puede reasignar el cobro a otra cuenta.", runCatching {
                dao.registerPayment(
                    "initial-bank-sale-ledger-test", 45000L, now, "Pago inicial",
                    externalReference = "initial-sale-bank-ref",
                    paymentMethod = "Transferencia", bankAccountId = purchasesAccount.id
                )
            }.isFailure)
            assertTrue("Un reintento no puede reasignar el pago a otra cuenta.", runCatching {
                dao.registerSupplierPayment(
                    "initial-bank-purchase-ledger-test", 12000L, now, "Pago inicial",
                    externalReference = "initial-purchase-bank-ref",
                    paymentMethod = "Transferencia", bankAccountId = salesAccount.id
                )
            }.isFailure)

            val balances = dao.bankAccountBalancesAt(LocalDateTime.now().toLocalDate().plusDays(1).toString())
            assertEquals(45000L, balances.single { it.accountId == salesAccount.id }.availableCents)
            assertEquals(-12000L, balances.single { it.accountId == purchasesAccount.id }.availableCents)
            assertEquals(salesAccount.id, dao.bankAccountMovementByReference(
                "SALE_PAYMENT", dao.paymentsForSale("initial-bank-sale-ledger-test").single().id, "SALE_PAYMENT"
            )?.bankAccountId)
            assertEquals(purchasesAccount.id, dao.bankAccountMovementByReference(
                "SUPPLIER_PAYMENT", dao.supplierPaymentsForPurchase("initial-bank-purchase-ledger-test").single().id, "SUPPLIER_PAYMENT"
            )?.bankAccountId)
            val saleMovement = dao.bankAccountMovementByReference(
                "SALE_PAYMENT", dao.paymentsForSale("initial-bank-sale-ledger-test").single().id, "SALE_PAYMENT"
            )!!
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents + 1 WHERE id = ?",
                arrayOf(saleMovement.id)
            )
            assertTrue("Un reintento debe rechazar un movimiento bancario con importe alterado.", runCatching {
                dao.registerPayment(
                    "initial-bank-sale-ledger-test", 45000L, now, "Pago inicial",
                    externalReference = "initial-sale-bank-ref",
                    paymentMethod = "Transferencia", bankAccountId = salesAccount.id
                )
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents - 1 WHERE id = ?",
                arrayOf(saleMovement.id)
            )
            val supplierMovement = dao.bankAccountMovementByReference(
                "SUPPLIER_PAYMENT", dao.supplierPaymentsForPurchase("initial-bank-purchase-ledger-test").single().id, "SUPPLIER_PAYMENT"
            )!!
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET occurredAt = ? WHERE id = ?",
                arrayOf(now + "-altered", supplierMovement.id)
            )
            assertTrue("Un reintento debe rechazar un movimiento bancario con fecha alterada.", runCatching {
                dao.registerSupplierPayment(
                    "initial-bank-purchase-ledger-test", 12000L, now, "Pago inicial",
                    externalReference = "initial-purchase-bank-ref",
                    paymentMethod = "Transferencia", bankAccountId = purchasesAccount.id
                )
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET occurredAt = ? WHERE id = ?",
                arrayOf(now, supplierMovement.id)
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun bankCollectedServicePaymentUsesSelectedAccountAndReversalRestoresBalance() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val accountA = account("Banco A", "Cobros de servicios", "DOP", now)
            val accountB = account("Banco B", "Otra cuenta", "DOP", now)
            val charge = ServiceChargeEntity(
                id = "service-bank-ledger-charge",
                appointmentId = null,
                serviceId = null,
                customerId = null,
                description = "Servicio de prueba",
                performedAt = now,
                amountCents = 30000L,
                costCents = null,
                status = "open",
                createdAt = now,
                updatedAt = now,
                currencyCode = "DOP"
            )
            dao.insertServiceCharge(charge)

            assertTrue("Una transferencia nunca debe aceptarse sin cuenta bancaria, aunque aún no existan cuentas registradas.", runCatching {
                dao.registerServicePayment(
                    charge.id, 30000L, now, "Cobro sin cuenta",
                    externalReference = "service-bank-ledger-missing-account",
                    paymentMethod = "Transferencia",
                    bankAccountId = null
                )
            }.isFailure)

            dao.createBankAccount(accountA)
            dao.createBankAccount(accountB)
            val usdAccount = account("Banco USD", "Cuenta USD", "USD", now)
            dao.createBankAccount(usdAccount)
            assertTrue("Un cobro de servicio DOP no puede registrarse en una cuenta USD.", runCatching {
                dao.registerServicePayment(
                    charge.id, 30000L, now, "Cobro de servicio",
                    externalReference = "service-bank-ledger-wrong-currency",
                    paymentMethod = "Transferencia", bankAccountId = usdAccount.id
                )
            }.isFailure)

            dao.registerServicePayment(
                charge.id, 30000L, now, "Cobro de servicio",
                externalReference = "service-bank-ledger-reference",
                paymentMethod = "Transferencia",
                bankAccountId = accountA.id
            )
            assertTrue("Un reintento no puede reasignar el cobro a otra cuenta.", runCatching {
                dao.registerServicePayment(
                    charge.id, 30000L, now, "Cobro de servicio",
                    externalReference = "service-bank-ledger-reference",
                    paymentMethod = "Transferencia",
                    bankAccountId = accountB.id
                )
            }.isFailure)
            val payment = dao.servicePaymentByExternalReference("service-bank-ledger-reference")
            assertNotNull(payment)
            val originalMovement = dao.bankAccountMovementByReference(
                "SERVICE_PAYMENT", payment!!.id, "SERVICE_PAYMENT"
            )
            assertEquals(accountA.id, originalMovement?.bankAccountId)
            assertEquals(30000L, originalMovement?.amountCents)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents + 1 WHERE id = ?",
                arrayOf(originalMovement!!.id)
            )
            assertTrue("El reintento del cobro de servicio debe rechazar un movimiento alterado.", runCatching {
                dao.registerServicePayment(
                    charge.id, 30000L, now, "Cobro de servicio",
                    externalReference = "service-bank-ledger-reference",
                    paymentMethod = "Transferencia", bankAccountId = accountA.id
                )
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents - 1 WHERE id = ?",
                arrayOf(originalMovement.id)
            )

            assertTrue(dao.reverseServicePayment(payment.id, now, "Reversión de prueba"))
            assertTrue(dao.reverseServicePayment(payment.id, now, "Reversión de prueba"))
            val reversal = dao.bankAccountMovementByReference(
                "SERVICE_PAYMENT_REVERSAL", payment.id, "SERVICE_PAYMENT_REVERSAL"
            )
            assertEquals(accountA.id, reversal?.bankAccountId)
            assertEquals(-30000L, reversal?.amountCents)
            assertEquals(originalMovement?.id, reversal?.reversalOfMovementId)

            // A repeated business reversal must not silently accept a damaged
            // compensating bank-ledger row.
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents + 1 WHERE id = ?",
                arrayOf(reversal!!.id)
            )
            assertTrue("El retry debe rechazar una reversión bancaria alterada.", runCatching {
                dao.reverseServicePayment(payment.id, now, "Reversión de prueba")
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents - 1 WHERE id = ?",
                arrayOf(reversal.id)
            )

            // A retry must validate the entire compensating ledger identity,
            // not merely its amount. Corrupt each independently and restore it.
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET bankAccountId = ? WHERE id = ?",
                arrayOf(accountB.id, reversal.id)
            )
            assertTrue("El retry debe rechazar una reversión reasignada a otra cuenta.", runCatching {
                dao.reverseServicePayment(payment.id, now, "Reversión de prueba")
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET bankAccountId = ? WHERE id = ?",
                arrayOf(accountA.id, reversal.id)
            )

            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET createdAt = ? WHERE id = ?",
                arrayOf(now + "-altered", reversal.id)
            )
            assertTrue("El retry debe rechazar una fecha de creación alterada.", runCatching {
                dao.reverseServicePayment(payment.id, now, "Reversión de prueba")
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET createdAt = ? WHERE id = ?",
                arrayOf(now, reversal.id)
            )

            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET referenceType = ? WHERE id = ?",
                arrayOf("OTHER_REVERSAL", reversal.id)
            )
            assertTrue("El retry debe rechazar un tipo de referencia alterado.", runCatching {
                dao.reverseServicePayment(payment.id, now, "Reversión de prueba")
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET referenceType = ? WHERE id = ?",
                arrayOf("SERVICE_PAYMENT_REVERSAL", reversal.id)
            )
            assertTrue(dao.reverseServicePayment(payment.id, now, "Reversión de prueba"))

            val balances = dao.bankAccountBalancesAt(
                LocalDateTime.now().toLocalDate().plusDays(1).toString()
            )
            assertEquals(0L, balances.single { it.accountId == accountA.id }.availableCents)
            assertEquals(0L, balances.single { it.accountId == accountB.id }.availableCents)
        } finally {
            database.close()
        }
    }

    @Test
    fun canonicalBankAccountStoresAndUpdatesNumberTypeAndCurrency() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val account = BankAccountEntity(
                id = UUID.randomUUID().toString(),
                bankName = "Banco de Prueba",
                accountName = "Titular de Prueba",
                accountNumber = "123456789012",
                accountType = "Corriente",
                currency = "DOP",
                active = true,
                createdAt = now,
                updatedAt = now
            )
            dao.createBankAccount(account)
            val saved = dao.bankAccountById(account.id)!!
            assertEquals("123456789012", saved.accountNumber)
            assertEquals("Corriente", saved.accountType)
            assertEquals("DOP", saved.currency)

            dao.updateBankAccount(
                account.id, "Banco Actualizado", "Titular Actualizado",
                "987654321098", "Ahorro", "USD", LocalDateTime.now().plusSeconds(1).toString()
            )
            val updated = dao.bankAccountById(account.id)!!
            assertEquals("Banco Actualizado", updated.bankName)
            assertEquals("Titular Actualizado", updated.accountName)
            assertEquals("987654321098", updated.accountNumber)
            assertEquals("Ahorro", updated.accountType)
            assertEquals("USD", updated.currency)
        } finally {
            database.close()
        }
    }

    @Test
    fun legacyAccountCanCompleteMissingNumberWithoutChangingItsExistingBalance() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val legacy = account("Banco Histórico", "Cuenta sin número", "DOP", now)
                .copy(accountNumber = "")
            dao.insertBankAccount(legacy)
            dao.recordBankAccountOpeningBalance(
                com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity(
                    id = UUID.randomUUID().toString(),
                    bankAccountId = legacy.id,
                    businessDate = LocalDateTime.now().toLocalDate().toString(),
                    amountCents = 73500L,
                    note = "Apertura legacy conservada",
                    createdAt = now
                )
            )

            assertTrue(dao.activeBankAccounts().none { it.id == legacy.id })
            assertTrue(dao.activeBankAccountsForManagement().any { it.id == legacy.id })

            dao.updateBankAccount(
                legacy.id, legacy.bankName, legacy.accountName,
                "123456789012", legacy.accountType, legacy.currency,
                LocalDateTime.now().plusSeconds(1).toString()
            )

            val completed = dao.bankAccountById(legacy.id)!!
            assertEquals("123456789012", completed.accountNumber)
            assertEquals("DOP", completed.currency)
            assertEquals(legacy.id, completed.id)
            assertTrue(dao.activeBankAccounts().any { it.id == legacy.id })
            assertEquals(
                73500L,
                dao.bankAccountBalancesAt(LocalDateTime.now().toLocalDate().plusDays(1).toString())
                    .single { it.accountId == legacy.id }.availableCents
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun accountIdentityCannotReassignCurrencyOrNumberAfterFinancialHistoryExists() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val account = account("Banco Histórico", "Cuenta protegida", "DOP", now)
            dao.createBankAccount(account)
            dao.recordBankAccountOpeningBalance(
                com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity(
                    id = UUID.randomUUID().toString(),
                    bankAccountId = account.id,
                    businessDate = LocalDateTime.now().toLocalDate().toString(),
                    amountCents = 50000L,
                    note = "Saldo inicial",
                    createdAt = now
                )
            )
            val currencyChange = runCatching {
                dao.updateBankAccount(
                    account.id, account.bankName, account.accountName,
                    account.accountNumber, account.accountType, "USD", now
                )
            }
            assertTrue("Una cuenta con saldo histórico no debe cambiar de moneda.", currencyChange.isFailure)

            val numberChange = runCatching {
                dao.updateBankAccount(
                    account.id, account.bankName, account.accountName,
                    "NEWACCOUNT123", account.accountType, "DOP", now
                )
            }
            assertTrue("Una cuenta con historial no debe cambiar de número.", numberChange.isFailure)

            val unchanged = dao.bankAccountById(account.id)!!
            assertEquals("DOP", unchanged.currency)
            assertEquals(account.accountNumber, unchanged.accountNumber)
            assertEquals(50000L, dao.bankAccountBalancesAt(
                LocalDateTime.now().toLocalDate().plusDays(1).toString()
            ).single { it.accountId == account.id }.availableCents)
        } finally {
            database.close()
        }
    }

    @Test
    fun saleAndPurchaseBankRefundsRequireAndUpdateTheSelectedAccounts() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().toString()
            val completedAt = LocalDateTime.now().plusMinutes(1).toString()
            val salesAccount = account("Banco A", "Reembolsos de venta", "DOP", now)
            val supplierAccount = account("Banco B", "Reembolsos de proveedor", "DOP", now)
            dao.createBankAccount(salesAccount)
            dao.createBankAccount(supplierAccount)
            val usdAccount = account("Banco USD", "Cuenta USD", "USD", now)
            dao.createBankAccount(usdAccount)

            dao.insertSale(SaleEntity(
                id = "sale-refund-bank-ledger-test", customerId = null,
                subtotalCents = 25000L, discountCents = 0L, totalCents = 25000L,
                paidCents = 25000L, balanceCents = 0L, status = "paid", createdAt = now,
                currencyCode = "DOP"
            ))
            dao.insertPurchase(PurchaseEntity(
                id = "purchase-refund-bank-ledger-test", supplierId = null,
                subtotalCents = 18000L, discountCents = 0L, totalCents = 18000L,
                paidCents = 18000L, balanceCents = 0L, status = "paid", createdAt = now,
                currencyCode = "DOP"
            ))
            dao.insertSaleReturn(com.gestiopro.app.data.local.SaleReturnEntity(
                id = "sale-refund-bank-ledger-test-return",
                saleId = "sale-refund-bank-ledger-test",
                amountCents = 10000L, settlement = "refund",
                reason = "Prueba de reembolso bancario", createdAt = now
            ))
            dao.insertPurchaseReturn(com.gestiopro.app.data.local.PurchaseReturnEntity(
                id = "purchase-refund-bank-ledger-test-return",
                purchaseId = "purchase-refund-bank-ledger-test",
                amountCents = 7000L, settlement = "refund",
                reason = "Prueba de reembolso de proveedor", createdAt = now
            ))

            assertTrue("El reembolso de venta por transferencia debe exigir cuenta.", runCatching {
                dao.completeSaleRefund("sale-refund-bank-ledger-test-return", completedAt, "Transferencia", null)
            }.isFailure)
            assertTrue("Un reembolso DOP no puede enviarse a una cuenta USD.", runCatching {
                dao.completeSaleRefund("sale-refund-bank-ledger-test-return", completedAt, "Transferencia", usdAccount.id)
            }.isFailure)
            assertTrue("Un reembolso de compra DOP no puede enviarse a una cuenta USD.", runCatching {
                dao.completePurchaseRefund("purchase-refund-bank-ledger-test-return", completedAt, "Transferencia", usdAccount.id)
            }.isFailure)
            assertTrue("El reembolso al proveedor por transferencia debe exigir cuenta.", runCatching {
                dao.completePurchaseRefund("purchase-refund-bank-ledger-test-return", completedAt, "Transferencia", null)
            }.isFailure)

            dao.completeSaleRefund(
                "sale-refund-bank-ledger-test-return", completedAt, "Transferencia", salesAccount.id
            )
            dao.completePurchaseRefund(
                "purchase-refund-bank-ledger-test-return", completedAt, "Transferencia", supplierAccount.id
            )

            // Repeating a completed refund must validate the full compensating
            // ledger row, not merely accept the already-completed document.
            val saleRefundMovement = dao.bankAccountMovementByReference(
                "SALE_REFUND", "sale-refund-bank-ledger-test-return", "SALE_REFUND"
            )!!
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents - 1 WHERE id = ?",
                arrayOf(saleRefundMovement.id)
            )
            assertTrue("El retry del reembolso de venta debe rechazar un importe alterado.", runCatching {
                dao.completeSaleRefund(
                    "sale-refund-bank-ledger-test-return", completedAt, "Transferencia", salesAccount.id
                )
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET amountCents = amountCents + 1 WHERE id = ?",
                arrayOf(saleRefundMovement.id)
            )
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET bankAccountId = ? WHERE id = ?",
                arrayOf(supplierAccount.id, saleRefundMovement.id)
            )
            assertTrue("El retry del reembolso de venta debe rechazar una cuenta alterada.", runCatching {
                dao.completeSaleRefund(
                    "sale-refund-bank-ledger-test-return", completedAt, "Transferencia", salesAccount.id
                )
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET bankAccountId = ? WHERE id = ?",
                arrayOf(salesAccount.id, saleRefundMovement.id)
            )
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET referenceType = ? WHERE id = ?",
                arrayOf("OTHER_REFUND", saleRefundMovement.id)
            )
            assertTrue("El retry del reembolso de venta debe rechazar un tipo de referencia alterado.", runCatching {
                dao.completeSaleRefund(
                    "sale-refund-bank-ledger-test-return", completedAt, "Transferencia", salesAccount.id
                )
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET referenceType = ? WHERE id = ?",
                arrayOf("SALE_REFUND", saleRefundMovement.id)
            )
            dao.completeSaleRefund(
                "sale-refund-bank-ledger-test-return", completedAt, "Transferencia", salesAccount.id
            )

            val supplierRefundMovement = dao.bankAccountMovementByReference(
                "PURCHASE_REFUND", "purchase-refund-bank-ledger-test-return", "PURCHASE_REFUND"
            )!!
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET occurredAt = ? WHERE id = ?",
                arrayOf(completedAt + "-altered", supplierRefundMovement.id)
            )
            assertTrue("El retry del reembolso al proveedor debe rechazar una fecha alterada.", runCatching {
                dao.completePurchaseRefund(
                    "purchase-refund-bank-ledger-test-return", completedAt, "Transferencia", supplierAccount.id
                )
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_account_movements SET occurredAt = ? WHERE id = ?",
                arrayOf(completedAt, supplierRefundMovement.id)
            )
            dao.completePurchaseRefund(
                "purchase-refund-bank-ledger-test-return", completedAt, "Transferencia", supplierAccount.id
            )

            // Include both refund movements using their shared completion timestamp.
            val balances = dao.bankAccountBalancesAt(LocalDateTime.parse(completedAt).plusDays(1).toString())
            assertEquals(-10000L, balances.single { it.accountId == salesAccount.id }.availableCents)
            assertEquals(7000L, balances.single { it.accountId == supplierAccount.id }.availableCents)
            assertEquals(
                salesAccount.id,
                dao.bankAccountMovementByReference("SALE_REFUND", "sale-refund-bank-ledger-test-return", "SALE_REFUND")?.bankAccountId
            )
            assertEquals(
                supplierAccount.id,
                dao.bankAccountMovementByReference("PURCHASE_REFUND", "purchase-refund-bank-ledger-test-return", "PURCHASE_REFUND")?.bankAccountId
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun cashBankTransfersCanBeReversedExactlyOnceWithoutChangingOriginalHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().withNano(0).toString()
            val later = LocalDateTime.now().plusSeconds(2).withNano(0).toString()
            val accountA = account("Banco A", "Cuenta origen", "DOP", now)
            val accountB = account("Banco B", "Cuenta destino", "DOP", now)
            dao.createBankAccount(accountA)
            dao.createBankAccount(accountB)

            val deposit = transfer("CASH_TO_BANK", now, destination = accountA.id)
            dao.recordBankAccountTransfer(deposit, "DOP")
            val depositReversalId = UUID.randomUUID().toString()
            val depositReversal = dao.reverseCashBankTransfer(
                deposit.id, depositReversalId, later, "Depósito duplicado"
            )
            assertEquals("BANK_TO_CASH", depositReversal.direction)
            assertEquals(accountA.id, depositReversal.sourceBankAccountId)
            assertEquals(deposit.id, depositReversal.reversalOfTransferId)
            // An idempotent retry repeats the exact request, including ID and timestamp.
            val retriedDepositReversal = dao.reverseCashBankTransfer(
                deposit.id, depositReversalId, later, "Depósito duplicado"
            )
            assertEquals("Un retry idéntico debe devolver la reversión ya confirmada.", depositReversal, retriedDepositReversal)
            assertTrue("Un retry con otro motivo no debe reutilizar la reversión existente.", runCatching {
                dao.reverseCashBankTransfer(deposit.id, depositReversalId, later, "Segundo intento")
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE cash_bank_transfers SET amountCents = amountCents + 1 WHERE id = ?",
                arrayOf(depositReversal.id)
            )
            assertTrue("Un retry debe rechazar una reversión existente con importe alterado.", runCatching {
                dao.reverseCashBankTransfer(deposit.id, depositReversalId, later, "Depósito duplicado")
            }.isFailure)
            database.openHelper.writableDatabase.execSQL(
                "UPDATE cash_bank_transfers SET amountCents = amountCents - 1 WHERE id = ?",
                arrayOf(depositReversal.id)
            )
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_accounts SET currency = ? WHERE id = ?",
                arrayOf("D0P", accountA.id)
            )
            assertTrue(
                "Un reintento no debe aceptar una reversión si la cuenta original tiene una moneda inválida.",
                runCatching {
                    dao.reverseCashBankTransfer(
                        deposit.id, depositReversalId, later, "Depósito duplicado"
                    )
                }.isFailure
            )
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_accounts SET currency = ? WHERE id = ?",
                arrayOf("DOP", accountA.id)
            )
            assertEquals(
                "Al restaurar la moneda, el reintento debe devolver la reversión confirmada.",
                depositReversal,
                dao.reverseCashBankTransfer(
                    deposit.id, depositReversalId, later, "Depósito duplicado"
                )
            )
            val originalPeriodPair = dao.cashBankTransferPairsBetween(now, LocalDateTime.parse(later).plusSeconds(1).toString())
            assertTrue("El período del original debe incluir también su reversión posterior.", originalPeriodPair.any { it.id == deposit.id } &&
                originalPeriodPair.any { it.id == depositReversal.id })
            val reversalPeriodPair = dao.cashBankTransferPairsBetween(later, LocalDateTime.parse(later).plusSeconds(1).toString())
            assertTrue("El período de la reversión debe incluir el movimiento original.", reversalPeriodPair.any { it.id == deposit.id } &&
                reversalPeriodPair.any { it.id == depositReversal.id })

            // A report range containing only the reversal must still show its
            // compensating impact and reconcile against the balance at the range start.
            val reversalOnlyHistory = dao.bankAccountHistoryBetween(
                later, LocalDateTime.parse(later).plusSeconds(1).toString()
            ).filter { it.accountId == accountA.id }
            assertEquals(1, reversalOnlyHistory.size)
            assertEquals(depositReversal.id, reversalOnlyHistory.single().referenceId)
            assertEquals(deposit.id, reversalOnlyHistory.single().reversalOfReferenceId)
            assertEquals(-deposit.amountCents, reversalOnlyHistory.single().impactCents)
            assertEquals(0L, reversalOnlyHistory.single().balanceAfterCents)
            assertEquals(
                0L,
                dao.bankAccountBalancesAt(LocalDateTime.parse(later).plusSeconds(1).toString())
                    .single { it.accountId == accountA.id }.availableCents
            )

            val withdrawal = transfer("BANK_TO_CASH", now, source = accountA.id)
            dao.recordBankAccountTransfer(withdrawal, "DOP")
            val withdrawalReversal = dao.reverseCashBankTransfer(withdrawal.id, UUID.randomUUID().toString(), later, "Retiro incorrecto")
            assertEquals("CASH_TO_BANK", withdrawalReversal.direction)
            assertEquals(accountA.id, withdrawalReversal.destinationBankAccountId)

            val betweenBanks = transfer("BANK_TO_BANK", now, source = accountA.id, destination = accountB.id)
            dao.recordBankAccountTransfer(betweenBanks, "DOP")
            val bankReversal = dao.reverseCashBankTransfer(betweenBanks.id, UUID.randomUUID().toString(), later, "Cuenta destino equivocada")
            assertEquals(accountB.id, bankReversal.sourceBankAccountId)
            assertEquals(accountA.id, bankReversal.destinationBankAccountId)

            // DAO-level defense: malformed legacy rows must not reverse across
            // currencies or send funds back to the same bank account. Keep these
            // deliberately malformed fixtures outside the balances asserted below.
            val malformedLegacyAccount = account("Banco legacy", "Cuenta de pruebas inválidas", "DOP", now)
            val foreignAccount = account("Banco extranjero", "Cuenta USD", "USD", now)
            dao.createBankAccount(malformedLegacyAccount)
            dao.createBankAccount(foreignAccount)
            val mixedCurrencyTransfer = transfer(
                "BANK_TO_BANK", now, source = malformedLegacyAccount.id, destination = foreignAccount.id
            )
            dao.insertCashBankTransfer(mixedCurrencyTransfer)
            assertTrue(runCatching {
                dao.reverseCashBankTransfer(
                    mixedCurrencyTransfer.id, UUID.randomUUID().toString(), later, "Monedas distintas"
                )
            }.isFailure)
            val sameAccountTransfer = transfer(
                "BANK_TO_BANK", now, source = malformedLegacyAccount.id, destination = malformedLegacyAccount.id
            )
            dao.insertCashBankTransfer(sameAccountTransfer)
            assertTrue(runCatching {
                dao.reverseCashBankTransfer(
                    sameAccountTransfer.id, UUID.randomUUID().toString(), later, "Misma cuenta"
                )
            }.isFailure)

            // A transfer can predate currency validation or encounter a damaged
            // persisted account record. Reversal must revalidate ISO 4217 instead
            // of trusting the currency that was valid when the transfer was created.
            val damagedCurrencyAccount = account("Banco con moneda dañada", "Cuenta dañada", "DOP", now)
            val damagedCurrencyCounterparty = account("Banco contraparte de prueba", "Cuenta de prueba", "DOP", now)
            dao.createBankAccount(damagedCurrencyAccount)
            dao.createBankAccount(damagedCurrencyCounterparty)
            // Use an isolated bank-to-bank fixture: an intentionally unreversed
            // cash deposit would correctly reduce cash and invalidate the neutrality assertion.
            val damagedCurrencyTransfer = transfer(
                "BANK_TO_BANK", now,
                source = damagedCurrencyAccount.id,
                destination = damagedCurrencyCounterparty.id
            )
            dao.recordBankAccountTransfer(damagedCurrencyTransfer, "DOP")
            database.openHelper.writableDatabase.execSQL(
                "UPDATE bank_accounts SET currency = ? WHERE id = ?",
                arrayOf("D0P", damagedCurrencyAccount.id)
            )
            assertTrue(
                "No debe revertirse un movimiento cuando la moneda persistida de su cuenta dejó de ser ISO 4217.",
                runCatching {
                    dao.reverseCashBankTransfer(
                        damagedCurrencyTransfer.id, UUID.randomUUID().toString(), later, "Moneda inválida"
                    )
                }.isFailure
            )
            assertEquals(null, dao.cashBankTransferReversal(damagedCurrencyTransfer.id))

            val balances = dao.bankAccountBalancesAt(LocalDateTime.now().plusDays(1).toString())
            assertEquals(0L, balances.single { it.accountId == accountA.id }.availableCents)
            assertEquals(0L, balances.single { it.accountId == accountB.id }.availableCents)
            // Includes six valid original/reversal rows, two malformed legacy rows, and one unreversed damaged-currency transfer.
            assertEquals(9, dao.cashBankTransfersBetween("0001-01-01T00:00:00", "9999-12-31T23:59:59").size)

            // Internal transfers and their reversals must remain neutral in profit
            // and operating cash flow while restoring the cash/bank balances.
            val monthStart = java.time.LocalDate.now().withDayOfMonth(1).toString()
            val nextMonthStart = java.time.LocalDate.now().withDayOfMonth(1).plusMonths(1).toString()
            val report = dao.periodReport(monthStart, nextMonthStart)
            assertEquals(0L, report.cashAvailableCents)
            assertEquals(0L, com.gestiopro.app.domain.calculateNetCashFlowCents(
                report.cashCollectionsCents, report.cashRefundsCents, report.cashSupplierPaymentsCents,
                report.cashExpensesCents, report.cashSupplierRefundsCents
            ))
            assertEquals(0L, dao.periodProfit(monthStart, nextMonthStart).grossProfitCents)
            assertNotNull(dao.cashBankTransferById(deposit.id))
        } finally {
            database.close()
        }
    }

    @Test
    fun cashBankTransferReversalRejectsMissingReferencedAccountsForSingleAccountDirections() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().withNano(0).toString()
            val later = LocalDateTime.now().plusSeconds(2).withNano(0).toString()

            // Legacy rows can retain a direction while their bank-account reference is
            // absent. The current Room schema enforces foreign keys for non-null IDs,
            // so a dangling non-null reference cannot be inserted through this schema.
            val missingDestination = transfer("CASH_TO_BANK", now, destination = null)
            dao.insertCashBankTransfer(missingDestination)
            assertTrue("No debe revertirse un depósito sin cuenta bancaria de destino.", runCatching {
                dao.reverseCashBankTransfer(
                    missingDestination.id, UUID.randomUUID().toString(), later, "Cuenta no identificada"
                )
            }.isFailure)

            val missingSource = transfer("BANK_TO_CASH", now, source = null)
            dao.insertCashBankTransfer(missingSource)
            assertTrue("No debe revertirse un retiro sin cuenta bancaria de origen.", runCatching {
                dao.reverseCashBankTransfer(
                    missingSource.id, UUID.randomUUID().toString(), later, "Cuenta no identificada"
                )
            }.isFailure)

            assertEquals(2, dao.cashBankTransfersBetween("0001-01-01T00:00:00", "9999-12-31T23:59:59").size)
            assertEquals(null, dao.cashBankTransferReversal(missingDestination.id))
            assertEquals(null, dao.cashBankTransferReversal(missingSource.id))
        } finally {
            database.close()
        }
    }

    @Test
    fun retryingBankOpeningAndCashTransferIsIdempotentAndRejectsChangedPayloads() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().withNano(0).toString()
            val account = account("Banco idempotente", "Cuenta operativa", "DOP", now)
            dao.createBankAccount(account)

            val opening = com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity(
                id = "opening-idempotency-test",
                bankAccountId = account.id,
                businessDate = LocalDateTime.now().toLocalDate().minusDays(1).toString(),
                amountCents = 50_000L,
                note = " Apertura inicial ",
                createdAt = now
            )
            dao.recordBankAccountOpeningBalance(opening)
            dao.recordBankAccountOpeningBalance(opening.copy(note = "Apertura inicial"))
            assertEquals(1, dao.bankAccountOpeningBalances(account.id).size)
            assertTrue("Un reintento con importe distinto debe rechazarse.", runCatching {
                dao.recordBankAccountOpeningBalance(opening.copy(amountCents = 60_000L))
            }.isFailure)
            assertEquals(50_000L, dao.bankAccountOpeningBalances(account.id).single().amountCents)

            val deposit = transfer("CASH_TO_BANK", now, destination = account.id)
                .copy(id = "transfer-idempotency-test")
            dao.recordBankAccountTransfer(deposit, "DOP")
            dao.recordBankAccountTransfer(deposit, "DOP")
            assertEquals(1, dao.cashBankTransfersBetween(
                "0001-01-01T00:00:00", "9999-12-31T23:59:59"
            ).count { it.id == deposit.id })
            assertTrue("Un reintento con importe distinto debe rechazarse.", runCatching {
                dao.recordBankAccountTransfer(deposit.copy(amountCents = deposit.amountCents + 1L), "DOP")
            }.isFailure)
            assertEquals(62_500L, dao.bankAccountBalancesAt(
                LocalDateTime.now().toLocalDate().plusDays(1).toString()
            ).single { it.accountId == account.id }.availableCents)
        } finally {
            database.close()
        }
    }

    @Test
    fun cashBankTransferReversalRetryWithFreshRequestIdentityIsRejected() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().withNano(0).toString()
            val bank = account("Banco reversión idempotente", "Cuenta operativa", "DOP", now)
            dao.createBankAccount(bank)
            val original = transfer("CASH_TO_BANK", now, destination = bank.id)
                .copy(id = "cash-bank-reversal-idempotency-original")
            dao.recordBankAccountTransfer(original, "DOP")

            val first = dao.reverseCashBankTransfer(
                originalTransferId = original.id,
                reversalId = "cash-bank-reversal-first-request",
                reversedAt = LocalDateTime.parse(now).plusMinutes(1).toString(),
                reason = "Reversión solicitada por error"
            )
            assertTrue(
                "Una nueva identidad de solicitud no debe reutilizar una reversión anterior.",
                runCatching {
                    dao.reverseCashBankTransfer(
                        originalTransferId = original.id,
                        reversalId = "cash-bank-reversal-retry-new-request",
                        reversedAt = LocalDateTime.parse(now).plusMinutes(2).toString(),
                        reason = "Reversión solicitada por error"
                    )
                }.isFailure
            )

            val transfers = dao.cashBankTransfersBetween(
                "0001-01-01T00:00:00", "9999-12-31T23:59:59"
            )
            assertEquals(1, transfers.count { it.reversalOfTransferId == original.id })
            assertEquals(original.amountCents, first.amountCents)
            assertEquals(original.destinationBankAccountId, first.sourceBankAccountId)
        } finally {
            database.close()
        }
    }
    @Test
    fun retryingLegacyCashBankTransferIsIdempotentAndRejectsChangedPayload() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().withNano(0).toString()
            val original = transfer("CASH_TO_BANK", now)

            dao.recordCashBankTransfer(original)
            dao.recordCashBankTransfer(original)

            assertEquals(original, dao.cashBankTransferById(original.id))
            assertEquals(
                1,
                dao.cashBankTransfersBetween("0001-01-01T00:00:00", "9999-12-31T23:59:59")
                    .count { it.id == original.id }
            )
            assertTrue("Un ID reutilizado con otro importe debe rechazarse.", runCatching {
                dao.recordCashBankTransfer(original.copy(amountCents = original.amountCents + 1L))
            }.isFailure)
            assertTrue("Un ID vacío debe rechazarse.", runCatching {
                dao.recordCashBankTransfer(original.copy(id = " "))
            }.isFailure)

            val identifiedBank = account("Banco validado", "Cuenta validada", "DOP", now)
            dao.createBankAccount(identifiedBank)
            val bypassAttempt = transfer("CASH_TO_BANK", now, destination = identifiedBank.id)
                .copy(id = "legacy-api-must-not-create-assigned-transfer")
            assertTrue(
                "El método legacy no debe saltarse la validación de transferencias con cuenta.",
                runCatching { dao.recordCashBankTransfer(bypassAttempt) }.isFailure
            )
            assertEquals(null, dao.cashBankTransferById(bypassAttempt.id))
        } finally {
            database.close()
        }
    }


    @Test
    fun bankAccountHistoryReconcilesIndependentBalancesTransfersAndReversals() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val start = "2026-12-20T00:00:00"
            val end = "2026-12-24T00:00:00"
            val createdAt = "2026-12-20T08:00:00"
            val dopA = account("Banco A", "Cuenta A", "DOP", createdAt)
            val dopB = account("Banco B", "Cuenta B", "DOP", createdAt)
            val usd = account("Banco USD", "Cuenta USD", "USD", createdAt)
            listOf(dopA, dopB, usd).forEach { dao.createBankAccount(it) }

            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity("history-opening-a", dopA.id, "2026-12-20", 10_000L, "Apertura A", createdAt)
            )
            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity("history-opening-b", dopB.id, "2026-12-20", 20_000L, "Apertura B", createdAt)
            )
            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity("history-opening-usd", usd.id, "2026-12-20", 5_000L, "Apertura USD", createdAt)
            )

            val deposit = transfer("CASH_TO_BANK", "2026-12-21T09:00:00", destination = dopA.id)
                .copy(id = "history-deposit-a", amountCents = 5_000L, createdAt = "2026-12-21T09:00:00")
            dao.recordBankAccountTransfer(deposit, "DOP")
            val bankTransfer = transfer("BANK_TO_BANK", "2026-12-22T09:00:00", source = dopA.id, destination = dopB.id)
                .copy(id = "history-transfer-a-b", amountCents = 2_000L, createdAt = "2026-12-22T09:00:00")
            dao.recordBankAccountTransfer(bankTransfer, "DOP")
            val depositReversal = dao.reverseCashBankTransfer(
                originalTransferId = deposit.id,
                reversalId = "history-deposit-a-reversal",
                reversedAt = "2026-12-23T09:00:00",
                reason = "Prueba de reversión"
            )

            val expense = BankAccountMovementEntity(
                id = "history-bank-expense",
                bankAccountId = dopB.id,
                movementType = "BANK_EXPENSE",
                referenceType = "EXPENSE",
                referenceId = "history-expense-reference",
                amountCents = -1_000L,
                occurredAt = "2026-12-22T10:00:00",
                createdAt = "2026-12-22T10:00:00"
            )
            dao.recordBankAccountMovement(expense)
            dao.recordBankAccountMovement(
                BankAccountMovementEntity(
                    id = "history-bank-expense-reversal",
                    bankAccountId = dopB.id,
                    movementType = "BANK_EXPENSE_REVERSAL",
                    referenceType = "EXPENSE_REVERSAL",
                    referenceId = "history-expense-reference",
                    amountCents = 1_000L,
                    occurredAt = "2026-12-23T10:00:00",
                    createdAt = "2026-12-23T10:00:00",
                    reversalOfMovementId = expense.id
                )
            )

            val legacyTransfer = transfer("CASH_TO_BANK", "2026-12-22T11:00:00")
                .copy(id = "history-legacy-unassigned", createdAt = "2026-12-22T11:00:00")
            dao.recordCashBankTransfer(legacyTransfer)

            val history = dao.bankAccountHistoryBetween(start, end)
            val balancesAtStart = dao.bankAccountBalancesAt(start).associate { it.accountId to it.availableCents }
            val balancesAtEnd = dao.bankAccountBalancesAt(end).associate { it.accountId to it.availableCents }

            val accountAHistory = history.filter { it.accountId == dopA.id }
            val accountBHistory = history.filter { it.accountId == dopB.id }
            assertEquals(listOf(10_000L, 5_000L, -2_000L, -5_000L), accountAHistory.map { it.impactCents })
            assertEquals(listOf(20_000L, 22_000L, 21_000L, 22_000L), accountBHistory.map { it.balanceAfterCents })
            assertEquals(8_000L, accountAHistory.last().balanceAfterCents)
            assertEquals(22_000L, accountBHistory.last().balanceAfterCents)
            assertEquals(0L, balancesAtStart.getValue(dopA.id))
            assertEquals(0L, balancesAtStart.getValue(dopB.id))
            assertEquals(0L, balancesAtStart.getValue(usd.id))
            assertEquals(5_000L, balancesAtEnd.getValue(usd.id))
            assertEquals(balancesAtEnd.getValue(dopA.id), accountAHistory.last().balanceAfterCents)
            assertEquals(balancesAtEnd.getValue(dopB.id), accountBHistory.last().balanceAfterCents)
            assertEquals(deposit.id, accountAHistory.last().reversalOfReferenceId)
            assertEquals(depositReversal.id, accountAHistory.single { it.referenceId == deposit.id }.reversedByReferenceId)
            assertEquals("history-bank-expense", accountBHistory.last().reversalOfReferenceId)
            assertEquals("history-bank-expense-reversal", accountBHistory.single { it.referenceId == "history-expense-reference" && it.reversalOfReferenceId == null }.reversedByReferenceId)
            assertTrue("Los movimientos históricos sin cuenta no deben atribuirse a ninguna cuenta.", history.none {
                it.referenceId == legacyTransfer.id
            })
        } finally {
            database.close()
        }
    }

    @Test
    fun bankDashboardTotalsArePerCurrencyAndExcludeUnassignedLegacyOpening() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = LocalDateTime.now().withNano(0)
            val timestamp = now.toString()
            val businessDate = now.toLocalDate().toString()
            val dopA = account("Banco DOP A", "Cuenta A", "DOP", timestamp)
            val dopB = account("Banco DOP B", "Cuenta B", "DOP", timestamp)
            val usd = account("Banco USD", "Cuenta USD", "USD", timestamp)
            listOf(dopA, dopB, usd).forEach { dao.createBankAccount(it) }

            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity("opening-dop-a", dopA.id, businessDate, 100_000L, "Apertura A", timestamp)
            )
            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity("opening-dop-b", dopB.id, businessDate, 200_000L, "Apertura B", timestamp)
            )
            dao.recordBankAccountOpeningBalance(
                BankAccountOpeningBalanceEntity("opening-usd", usd.id, businessDate, 50_000L, "Apertura USD", timestamp)
            )
            dao.recordBankAccountTransfer(
                transfer("CASH_TO_BANK", timestamp, destination = dopA.id).copy(id = "deposit-dop-a", amountCents = 5_000L),
                "DOP"
            )
            dao.recordBankOpeningBalance(
                BankOpeningBalanceEntity("legacy-global-opening", businessDate, 900_000L, "Apertura global antigua sin cuenta", timestamp)
            )

            val accountRows = dao.bankAccountBalancesAt(now.toLocalDate().plusDays(1).toString())
            val totals = aggregateBankBalancesByCurrency(accountRows).associate { it.currency to it.availableCents }

            assertEquals(105_000L, accountRows.single { it.accountId == dopA.id }.availableCents)
            assertEquals(200_000L, accountRows.single { it.accountId == dopB.id }.availableCents)
            assertEquals(50_000L, accountRows.single { it.accountId == usd.id }.availableCents)
            assertEquals(mapOf("DOP" to 305_000L, "USD" to 50_000L), totals)

            assertTrue(
                "El snapshot escalar debe rechazar cuentas en varias monedas y no sumar la apertura global legacy sin cuenta.",
                runCatching { dao.bankBalanceAt(now.toLocalDate().plusDays(1).toString()) }.isFailure
            )
            assertEquals(
                "El total por moneda no debe incorporar la apertura global legacy sin cuenta.",
                305_000L,
                totals.getValue("DOP")
            )
        } finally {
            database.close()
        }
    }

    private fun account(bank: String, name: String, currency: String, now: String) =
        BankAccountEntity(
            id = UUID.randomUUID().toString(),
            bankName = bank,
            accountName = name,
            accountNumber = "TEST" + UUID.randomUUID().toString().take(8),
            accountType = "Ahorro",
            currency = currency,
            active = true,
            createdAt = now,
            updatedAt = now
        )

    private fun transfer(
        direction: String,
        now: String,
        source: String? = null,
        destination: String? = null
    ) = CashBankTransferEntity(
        id = UUID.randomUUID().toString(),
        direction = direction,
        amountCents = 12500L,
        occurredAt = now,
        note = "Prueba de transferencia interna",
        createdAt = now,
        sourceBankAccountId = source,
        destinationBankAccountId = destination
    )

    @Test
    fun lowLevelBankLedgerRejectsNewUnsupportedCurrencyButAllowsHistoricalReversal() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = "2026-12-20T10:00:00"
            // Simulate an account created before precision validation existed.
            val legacyAccount = account("Banco histórico", "Cuenta JPY histórica", "JPY", now)
            dao.insertBankAccount(legacyAccount)
            val unsupportedNewMovement = BankAccountMovementEntity(
                id = "unsupported-new-jpy-movement",
                bankAccountId = legacyAccount.id,
                movementType = "DEPOSIT",
                referenceType = "TEST",
                referenceId = "new-jpy-operation",
                amountCents = 10_000L,
                occurredAt = now,
                createdAt = now
            )
            assertTrue(
                "No se deben permitir nuevos movimientos JPY en un ledger almacenado en centavos.",
                runCatching { dao.recordBankAccountMovement(unsupportedNewMovement) }.isFailure
            )
            assertTrue(dao.bankAccountMovementsBefore(legacyAccount.id, "9999-12-31T23:59:59").isEmpty())

            // A legacy movement must still be reversible without conversion.
            val historicalOriginal = unsupportedNewMovement.copy(
                id = "historical-jpy-original",
                movementType = "LEGACY_DEPOSIT",
                referenceId = "legacy-jpy-operation"
            )
            dao.insertBankAccountMovement(historicalOriginal)
            val historicalReversal = BankAccountMovementEntity(
                id = "historical-jpy-reversal",
                bankAccountId = legacyAccount.id,
                movementType = "REVERSAL",
                referenceType = "TEST",
                referenceId = "legacy-jpy-operation-reversal",
                amountCents = -historicalOriginal.amountCents,
                occurredAt = "2026-12-21T10:00:00",
                createdAt = "2026-12-21T10:00:00",
                reversalOfMovementId = historicalOriginal.id
            )
            dao.recordBankAccountMovement(historicalReversal)
            val saved = dao.bankAccountMovementsBefore(legacyAccount.id, "9999-12-31T23:59:59")
            assertEquals(2, saved.size)
            assertEquals(0L, saved.sumOf { it.amountCents })
        } finally {
            database.close()
        }
    }

    @Test
    fun openingBalanceReversalRetryRequiresExactBankCompensatingMovement() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = "2026-12-20T10:00:00"
            val bank = account("Banco de prueba", "Cuenta de prueba", "DOP", now)
            dao.createBankAccount(bank)
            val original = BankAccountMovementEntity(
                id = "customer-opening-original",
                bankAccountId = bank.id,
                movementType = "CUSTOMER_OPENING_PAYMENT",
                referenceType = "CUSTOMER_OPENING_PAYMENT",
                referenceId = "opening-payment-1",
                amountCents = 12_500L,
                occurredAt = now,
                createdAt = now
            )
            dao.recordBankAccountMovement(original)

            assertTrue(
                "Un retry no debe aceptar la reversión comercial si falta el contramovimiento bancario.",
                runCatching {
                    dao.requireExactPaymentReversalMovement(
                        original, original.referenceId,
                        "CUSTOMER_OPENING_PAYMENT_REVERSAL", "2026-12-21T10:00:00"
                    )
                }.isFailure
            )

            val compensating = BankAccountMovementEntity(
                id = "customer-opening-payment-reversal:" + original.referenceId,
                bankAccountId = bank.id,
                movementType = "CUSTOMER_OPENING_PAYMENT_REVERSAL",
                referenceType = "CUSTOMER_OPENING_PAYMENT_REVERSAL",
                referenceId = original.referenceId,
                amountCents = -original.amountCents,
                occurredAt = "2026-12-21T10:00:00",
                createdAt = "2026-12-21T10:00:00",
                reversalOfMovementId = original.id
            )
            dao.recordBankAccountMovement(compensating)
            dao.requireExactPaymentReversalMovement(
                original, original.referenceId,
                "CUSTOMER_OPENING_PAYMENT_REVERSAL", "2026-12-21T10:00:00"
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun paymentReversalRejectsOriginalBankMovementWithAlteredReferenceIdentity() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = "2026-12-20T10:00:00"
            val bank = account("Banco identidad", "Cuenta identidad", "DOP", now)
            dao.createBankAccount(bank)
            val movementId = "customer-opening-payment:identity-payment"
            val original = BankAccountMovementEntity(
                id = movementId,
                bankAccountId = bank.id,
                movementType = "CUSTOMER_OPENING_PAYMENT",
                referenceType = "CUSTOMER_OPENING_PAYMENT",
                referenceId = "identity-payment",
                amountCents = 12_500L,
                occurredAt = now,
                createdAt = now
            )
            dao.recordBankAccountMovement(original)

            val mutations = listOf(
                "referenceType" to "ALTERED_REFERENCE",
                "referenceId" to "another-payment",
                "movementType" to "ALTERED_MOVEMENT"
            )
            for ((column, alteredValue) in mutations) {
                database.openHelper.writableDatabase.execSQL(
                    "UPDATE bank_account_movements SET $column = ? WHERE id = ?",
                    arrayOf(alteredValue, movementId)
                )
                assertTrue(
                    "La reversión debe detectar la identidad alterada en $column.",
                    runCatching {
                        dao.verifiedOriginalPaymentBankMovement(
                            "Transferencia", movementId,
                            "CUSTOMER_OPENING_PAYMENT", "identity-payment",
                            "CUSTOMER_OPENING_PAYMENT"
                        )
                    }.isFailure
                )
                val originalValue = when (column) {
                    "referenceType" -> "CUSTOMER_OPENING_PAYMENT"
                    "referenceId" -> "identity-payment"
                    else -> "CUSTOMER_OPENING_PAYMENT"
                }
                database.openHelper.writableDatabase.execSQL(
                    "UPDATE bank_account_movements SET $column = ? WHERE id = ?",
                    arrayOf(originalValue, movementId)
                )
            }

            assertEquals(
                original,
                dao.verifiedOriginalPaymentBankMovement(
                    "Transferencia", movementId,
                    "CUSTOMER_OPENING_PAYMENT", "identity-payment",
                    "CUSTOMER_OPENING_PAYMENT"
                )
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun expenseTransferRetryCannotLoseOrChangeItsBankAccount() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, GestionProDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.gestionProDao()
            val now = "2026-12-20T10:00:00"
            val bank = account("Banco gasto", "Cuenta gasto", "DOP", now)
            dao.createBankAccount(bank)
            val expense = ExpenseEntity(
                id = "expense-retry-bank-account",
                category = "Servicios",
                description = "Internet",
                amountCents = 2_500L,
                occurredAt = now,
                paymentMethod = "Transferencia",
                note = "Prueba de retry",
                createdAt = now,
                currencyCode = "DOP"
            )
            dao.recordExpense(expense, bank.id)

            assertTrue(
                "Un retry de gasto por transferencia no puede omitir la cuenta bancaria original.",
                runCatching { dao.recordExpense(expense, null) }.isFailure
            )
            dao.recordExpense(expense, bank.id)
            val movement = dao.bankAccountMovementByReference("EXPENSE", expense.id, "EXPENSE")
            assertTrue(movement != null)
            assertEquals(bank.id, movement?.bankAccountId)
            assertEquals(-expense.amountCents, movement?.amountCents)
        } finally {
            database.close()
        }
    }
}
