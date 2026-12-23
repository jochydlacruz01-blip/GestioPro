package com.gestiopro.app

import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gestiopro.app.data.local.BankAccountEntity
import com.gestiopro.app.data.local.CashBankTransferEntity
import com.gestiopro.app.data.local.GestionProDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BankAccountLedgerInstrumentedTest {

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
            dao.createBankAccount(dopA)
            dao.createBankAccount(dopB)
            dao.createBankAccount(usd)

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
            val saved = dao.cashBankTransfersBetween("0001-01-01", "9999-12-31")
            assertEquals(1, saved.size)
            assertEquals(dopA.id, saved.single().sourceBankAccountId)
            assertEquals(dopB.id, saved.single().destinationBankAccountId)

            val globalLedger = dao.bankMovementsBetween("0001-01-01", "9999-12-31")
            assertEquals(1, globalLedger.size)
            assertEquals(
                "Una transferencia entre bancos no debe alterar el total bancario global.",
                0L,
                globalLedger.single().impactCents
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

            val balances = dao.bankAccountBalancesAt(LocalDateTime.now().toLocalDate().plusDays(1).toString())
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

    private fun account(bank: String, name: String, currency: String, now: String) =
        BankAccountEntity(
            id = UUID.randomUUID().toString(),
            bankName = bank,
            accountName = name,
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
}
