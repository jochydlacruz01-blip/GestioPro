package com.gestiopro.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.gestiopro.app.domain.Cents
import com.gestiopro.app.domain.PaymentValidation
import com.gestiopro.app.domain.applyPayment
import com.gestiopro.app.domain.calculateNetCashFlowCents
import com.gestiopro.app.domain.calculateLineTotalCents
import com.gestiopro.app.domain.calculateProportionalAmountCents
import java.math.BigInteger
import java.util.UUID

private fun requireValidOperationCurrency(operationCurrency: String?, operationLabel: String): String {
    val code = operationCurrency?.trim()?.uppercase(java.util.Locale.ROOT)
    require(!code.isNullOrBlank()) { "La moneda de $operationLabel es obligatoria para una operación nueva." }
    val currency = runCatching { java.util.Currency.getInstance(code) }.getOrNull()
    require(currency != null && currency.currencyCode == code) {
        "La moneda de $operationLabel no es un código ISO 4217 válido."
    }
    require(currency.defaultFractionDigits == 2) {
        "La moneda de $operationLabel debe admitir exactamente dos decimales mientras el almacenamiento use centavos."
    }
    return code
}

private fun requireBankCurrencyMatch(
    account: BankAccountEntity,
    operationCurrency: String?,
    operationLabel: String
) {
    val operationCode = requireValidOperationCurrency(operationCurrency, operationLabel)
    val accountCode = requireValidOperationCurrency(account.currency, "la cuenta bancaria")
    require(operationCode == accountCode) {
        "La moneda de $operationLabel ($operationCode) no coincide con la cuenta bancaria ($accountCode). No se realiza conversión automática."
    }
}

/** Identifies the phase that failed while atomically saving a purchase. */
class PurchaseSaveException(
    val stage: String,
    cause: Throwable
) : IllegalStateException(
    "Falló el guardado de la compra durante $stage: ${cause.message ?: cause::class.java.name}",
    cause
)

/** Identifies the phase that failed while atomically saving a sale. */
class SaleSaveException(
    val stage: String,
    cause: Throwable
) : IllegalStateException(
    "Falló el guardado de la venta durante $stage: ${cause.message ?: cause::class.java.name}",
    cause
)

data class MonthlyAmount(val month: String, val totalCents: Long, val currencyCode: String? = null)
data class ProductDemand(val productId: String, val soldMilliUnits: Long)
data class PeriodProfit(val grossProfitCents: Long, val profitReliable: Boolean)
data class PeriodCurrencyStatus(val knownCurrencyCount: Int, val unknownEntries: Int, val currencyCode: String? = null)
data class PeriodReport(
    val salesCents: Long,
    val collectionsCents: Long,
    val purchasesCents: Long,
    val supplierPaymentsCents: Long,
    val expensesCents: Long,
    val refundsCents: Long,
    val receivablesCents: Long,
    val payablesCents: Long,
    val supplierRefundsCents: Long = 0L,
    val cashCollectionsCents: Long = 0L,
    val nonCashCollectionsCents: Long = 0L,
    val unclassifiedCollectionsCents: Long = 0L,
    val cashSupplierPaymentsCents: Long = 0L,
    val nonCashSupplierPaymentsCents: Long = 0L,
    val unclassifiedSupplierPaymentsCents: Long = 0L,
    val cashExpensesCents: Long = 0L,
    val nonCashExpensesCents: Long = 0L,
    val unclassifiedExpensesCents: Long = 0L,
    val cashRefundsCents: Long = 0L,
    val nonCashRefundsCents: Long = 0L,
    val unclassifiedRefundsCents: Long = 0L,
    val cashSupplierRefundsCents: Long = 0L,
    val nonCashSupplierRefundsCents: Long = 0L,
    val unclassifiedSupplierRefundsCents: Long = 0L,
    val cashOpeningBalanceCents: Long = 0L,
    val cashOpeningBusinessDate: String? = null,
    val cashOpeningConfigured: Boolean = false,
    val cashAvailableCents: Long = 0L
)

data class BankBalanceSnapshot(
    val openingBalanceCents: Long,
    val openingBusinessDate: String?,
    val openingConfigured: Boolean,
    val availableCents: Long
)

data class BankAccountBalanceRow(
    val accountId: String,
    val bankName: String,
    val accountName: String,
    val currency: String,
    val active: Boolean,
    val openingBalanceCents: Long,
    val openingBusinessDate: String?,
    val availableCents: Long
)

data class BankCurrencyBalance(val currency: String, val availableCents: Long)

/** Aggregates only account-assigned balances; currencies are never converted or combined. */
fun aggregateBankBalancesByCurrency(rows: List<BankAccountBalanceRow>): List<BankCurrencyBalance> =
    rows.groupBy { it.currency.trim().uppercase() }
        .toSortedMap()
        .map { (currency, accounts) ->
            require(currency.isNotBlank()) { "La moneda de una cuenta bancaria no puede estar vacía." }
            BankCurrencyBalance(
                currency = currency,
                availableCents = accounts.fold(0L) { total, account -> Math.addExact(total, account.availableCents) }
            )
        }
data class BankMovementRow(
    val occurredAt: String,
    val operationType: String,
    val referenceId: String,
    val sourceType: String = "",
    val counterparty: String,
    val details: String,
    val amountCents: Long,
    val impactCents: Long,
    val balanceAfterCents: Long
)
fun sameBankMovementOrigin(legacy: BankMovementRow, assigned: BankAccountHistoryRow): Boolean =
    legacy.sourceType.isNotBlank() && legacy.sourceType == assigned.sourceType &&
        legacy.referenceId == assigned.referenceId

data class BankAccountHistoryRow(
    val accountId: String,
    val bankName: String,
    val accountName: String,
    val currency: String,
    val occurredAt: String,
    val operationType: String,
    val referenceId: String,
    val sourceType: String = "",
    val description: String,
    val impactCents: Long,
    val openingBalanceCents: Long,
    val balanceAfterCents: Long,
    val reversalOfReferenceId: String? = null,
    val reversedByReferenceId: String? = null
)
data class AccountStatementPageRow(
    val occurredAt: String,
    val operationType: String,
    val referenceId: String,
    val description: String,
    val debitCents: Long,
    val creditCents: Long,
    val balanceAfterCents: Long,
    val totalRows: Int,
    val totalDebitsCents: Long,
    val totalCreditsCents: Long
)

data class AccountStatementRow(
    val occurredAt: String,
    val operationType: String,
    val referenceId: String,
    val description: String,
    val debitCents: Long,
    val creditCents: Long
)

data class OpeningBalanceAccountRow(
    val id: String,
    val name: String,
    val openingBalanceCents: Long,
    val paidCents: Long,
    val balanceCents: Long
)

data class ReportTransactionRow(
    val occurredAt: String,
    val operationType: String,
    val referenceId: String,
    val counterparty: String,
    val details: String,
    val amountCents: Long,
    val cashImpactCents: Long,
    val balanceImpactCents: Long,
    val status: String,
    /** Currency inherited from the originating document; null means unverified or unavailable. */
    val currencyCode: String? = null
)

data class InventoryMovementReportRow(
    val movementId: String,
    val productId: String,
    val productName: String,
    val sku: String,
    val movementType: String,
    val direction: String,
    val quantityMilliUnits: Long,
    val balanceBeforeMilliUnits: Long,
    val balanceAfterMilliUnits: Long,
    val reference: String,
    val sourceId: String?,
    val createdAt: String,
    val costBeforeCents: Long?,
    val costAfterCents: Long?,
    /** Null means the movement's historical cost currency is unverified. */
    val costCurrencyCode: String? = null
)

data class ReceivableAgingRow(
    val saleId: String,
    val customerId: String?,
    val customerName: String,
    val saleDate: String,
    val dueDate: String?,
    val totalCents: Long,
    val paidCents: Long,
    val balanceCents: Long,
    val overdueDays: Int,
    val sourceType: String = "Factura",
    /** Null means the source currency has not been verified; never infer from the business profile. */
    val currencyCode: String? = null
)

data class PayableAgingRow(
    val purchaseId: String,
    val supplierId: String?,
    val supplierName: String,
    val purchaseDate: String,
    val dueDate: String?,
    val totalCents: Long,
    val paidCents: Long,
    val balanceCents: Long,
    val overdueDays: Int,
    val sourceType: String = "Factura",
    /** Null means the source currency has not been verified; never infer from the business profile. */
    val currencyCode: String? = null
)

data class DashboardSummary(
    val salesTodayCents: Long,
    val receivablesCents: Long,
    val payablesCents: Long,
    val customerCount: Int,
    val activeProductCount: Int
)

@Dao

abstract class GestionProDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertBankAccountMovement(movement: BankAccountMovementEntity)

    @Query("SELECT * FROM bank_account_movements WHERE id = :movementId LIMIT 1")
    abstract suspend fun bankAccountMovementById(movementId: String): BankAccountMovementEntity?

    @Query("SELECT * FROM bank_account_movements WHERE bankAccountId = :accountId AND occurredAt < :endExclusive ORDER BY occurredAt, createdAt, id")
    abstract suspend fun bankAccountMovementsBefore(accountId: String, endExclusive: String): List<BankAccountMovementEntity>

    @Query("SELECT * FROM bank_account_movements WHERE referenceType = :referenceType AND referenceId = :referenceId AND movementType = :movementType LIMIT 1")
    abstract suspend fun bankAccountMovementByReference(
        referenceType: String, referenceId: String, movementType: String
    ): BankAccountMovementEntity?

    /**
     * Resolve a payment's bank movement by its deterministic primary key before
     * trusting its mutable reference columns. A damaged reference must never make
     * a real transfer look like a legacy cash payment during reversal.
     */
    open suspend fun verifiedOriginalPaymentBankMovement(
        paymentMethod: String,
        movementId: String,
        referenceType: String,
        referenceId: String,
        movementType: String
    ): BankAccountMovementEntity? {
        val byId = bankAccountMovementById(movementId)
        val byReference = bankAccountMovementByReference(referenceType, referenceId, movementType)
        if (byId == null) {
            require(byReference == null) {
                "La referencia bancaria del pago apunta a un movimiento distinto del identificador original."
            }
            return null // Legacy transfers may predate the per-account ledger.
        }
        require(paymentMethod == "Transferencia" &&
            byId.id == movementId &&
            byId.referenceType == referenceType &&
            byId.referenceId == referenceId &&
            byId.movementType == movementType &&
            byReference?.id == byId.id
        ) {
            "El movimiento bancario original no coincide con la identidad del pago."
        }
        return byId
    }

    /**
     * A payment reversal is only idempotent when its compensating bank-ledger
     * row is also present and exactly matches the original movement. Legacy
     * cash payments intentionally have no bank movement and must remain so.
     */
    open suspend fun requireExactPaymentReversalMovement(
        originalMovement: BankAccountMovementEntity?,
        referenceId: String,
        reversalType: String,
        reversedAt: String
    ) {
        val existingReversal = bankAccountMovementByReference(
            reversalType, referenceId, reversalType
        )
        if (originalMovement == null) {
            require(existingReversal == null) {
                "Existe un movimiento bancario compensatorio sin movimiento original."
            }
            return
        }
        require(existingReversal != null &&
            existingReversal.id == reversalType.lowercase().replace('_', '-') + ":" + referenceId &&
            existingReversal.bankAccountId == originalMovement.bankAccountId &&
            existingReversal.movementType == reversalType &&
            existingReversal.referenceType == reversalType &&
            existingReversal.referenceId == referenceId &&
            existingReversal.amountCents == -originalMovement.amountCents &&
            existingReversal.occurredAt == reversedAt &&
            existingReversal.createdAt == reversedAt &&
            existingReversal.reversalOfMovementId == originalMovement.id
        ) {
            "El movimiento bancario compensatorio no coincide exactamente con la reversión."
        }
    }

    /**
     * Persists an explicitly account-linked movement. Callers must invoke this
     * inside the same @Transaction as the originating financial operation.
     * Legacy operations are intentionally not backfilled because their account is unknown.
     */
    @Transaction
    open suspend fun recordBankAccountMovement(movement: BankAccountMovementEntity) {
        require(movement.id.isNotBlank() && movement.bankAccountId.isNotBlank()) {
            "El identificador del movimiento y la cuenta bancaria son obligatorios."
        }
        require(movement.movementType.isNotBlank() && movement.referenceType.isNotBlank() &&
            movement.referenceId.isNotBlank()) { "La referencia del movimiento bancario es obligatoria." }
        require(movement.amountCents != 0L) { "El importe del movimiento bancario no puede ser cero." }
        require(movement.occurredAt.isNotBlank() && movement.createdAt.isNotBlank()) {
            "Las fechas del movimiento bancario son obligatorias."
        }
        val account = bankAccountById(movement.bankAccountId)
            ?: throw IllegalArgumentException("La cuenta bancaria seleccionada no existe.")
        require(account.active || movement.reversalOfMovementId != null) {
            "No se pueden registrar movimientos nuevos en una cuenta bancaria inactiva."
        }
        // Enforce the cents-based currency contract at the lowest write boundary.
        // Historical reversals remain exempt so they can compensate legacy rows exactly.
        if (movement.reversalOfMovementId == null) {
            requireValidOperationCurrency(account.currency, "la cuenta bancaria")
        }
        // Revalidate the original even on idempotent retries. Otherwise an existing
        // compensating row could be accepted after its source movement was removed
        // or changed in a damaged/imported historical database.
        if (movement.reversalOfMovementId != null) {
            val original = bankAccountMovementById(movement.reversalOfMovementId)
                ?: throw IllegalArgumentException("No existe el movimiento bancario original que se desea revertir.")
            require(original.reversalOfMovementId == null) {
                "No se permite revertir una reversión bancaria."
            }
            require(original.bankAccountId == movement.bankAccountId &&
                original.amountCents == -movement.amountCents) {
                "La reversión debe compensar exactamente el movimiento original en la misma cuenta."
            }
            require(movement.occurredAt >= original.occurredAt) {
                "La reversión no puede tener fecha anterior al movimiento original."
            }
        }
        val existing = bankAccountMovementByReference(
            movement.referenceType, movement.referenceId, movement.movementType
        )
        if (existing != null) {
            require(existing.id == movement.id &&
                existing.bankAccountId == movement.bankAccountId &&
                existing.amountCents == movement.amountCents &&
                existing.occurredAt == movement.occurredAt &&
                existing.createdAt == movement.createdAt &&
                existing.reversalOfMovementId == movement.reversalOfMovementId) {
                "La referencia bancaria ya existe con datos diferentes."
            }
            return
        }
        insertBankAccountMovement(movement)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertBankAccount(account: BankAccountEntity)

    @Transaction
    open suspend fun createBankAccount(account: BankAccountEntity) {
        require(account.id.isNotBlank()) { "El identificador de la cuenta es obligatorio." }
        require(account.bankName.isNotBlank() && account.accountName.isNotBlank()) {
            "Indica el banco y el titular de la cuenta."
        }
        require(account.accountNumber.trim().length in 4..34) {
            "Indica un número de cuenta válido."
        }
        require(account.accountType in setOf("Ahorro", "Corriente")) {
            "El tipo de cuenta debe ser Ahorro o Corriente."
        }
        val currencyCode = requireValidOperationCurrency(account.currency, "la cuenta bancaria")
        require(account.createdAt.isNotBlank() && account.updatedAt.isNotBlank()) {
            "Las fechas de registro de la cuenta son obligatorias."
        }
        insertBankAccount(account.copy(
            bankName = account.bankName.trim(),
            accountName = account.accountName.trim(),
            accountNumber = account.accountNumber.trim().replace(" ", ""),
            currency = currencyCode
        ))
    }

    @Query("UPDATE bank_accounts SET bankName = :bankName, accountName = :accountName, accountNumber = :accountNumber, accountType = :accountType, currency = :currency, updatedAt = :updatedAt WHERE id = :accountId AND active = 1")
    abstract suspend fun updateBankAccountDetails(
        accountId: String,
        bankName: String,
        accountName: String,
        accountNumber: String,
        accountType: String,
        currency: String,
        updatedAt: String
    ): Int

    @Transaction
    open suspend fun updateBankAccount(
        accountId: String,
        bankName: String,
        accountName: String,
        accountNumber: String,
        accountType: String,
        currency: String,
        updatedAt: String
    ) {
        require(bankName.isNotBlank() && accountName.isNotBlank()) { "Indica el banco y el titular de la cuenta." }
        require(accountNumber.trim().length in 4..34) { "Indica un número de cuenta válido." }
        require(accountType in setOf("Ahorro", "Corriente")) { "El tipo de cuenta no es válido." }
        val currencyCode = requireValidOperationCurrency(currency, "la cuenta bancaria")
        require(updatedAt.isNotBlank()) { "La fecha de actualización es obligatoria." }
        val existing = bankAccountById(accountId)
            ?: throw IllegalArgumentException("La cuenta bancaria ya no existe.")
        val normalizedNumber = accountNumber.trim().replace(" ", "")
        val hasOpeningHistory = bankAccountOpeningBalances(accountId).isNotEmpty()
        val hasLedgerHistory = bankAccountMovementsBefore(accountId, "9999-12-31T23:59:59").isNotEmpty()
        val hasTransferHistory = cashBankTransfersBetween("0001-01-01T00:00:00", "9999-12-31T23:59:59")
            .any { it.sourceBankAccountId == accountId || it.destinationBankAccountId == accountId }
        val hasFinancialHistory = hasOpeningHistory || hasLedgerHistory || hasTransferHistory
        require(!hasFinancialHistory || existing.currency == currencyCode) {
            "No se puede cambiar la moneda de una cuenta con movimientos o saldos. Registra otra cuenta bancaria."
        }
        require(!hasFinancialHistory || existing.accountNumber.isBlank() || existing.accountNumber == normalizedNumber) {
            "No se puede cambiar el número de una cuenta con historial. Registra otra cuenta bancaria."
        }
        val changed = updateBankAccountDetails(
            accountId, bankName.trim(), accountName.trim(),
            normalizedNumber, accountType, currencyCode, updatedAt
        )
        require(changed == 1) { "La cuenta bancaria ya no existe o está inactiva." }
    }

    /** Accounts eligible for new transfer/payment selectors must have a usable account number. */
    @Query("SELECT * FROM bank_accounts WHERE active = 1 AND trim(accountNumber) <> '' ORDER BY bankName COLLATE NOCASE, accountName COLLATE NOCASE, id")
    abstract suspend fun activeBankAccounts(): List<BankAccountEntity>

    /** Centro de Control must also see legacy active accounts that still need their number completed. */
    @Query("SELECT * FROM bank_accounts WHERE active = 1 ORDER BY bankName COLLATE NOCASE, accountName COLLATE NOCASE, id")
    abstract suspend fun activeBankAccountsForManagement(): List<BankAccountEntity>

    @Query("SELECT * FROM bank_accounts WHERE id = :accountId LIMIT 1")
    abstract suspend fun bankAccountById(accountId: String): BankAccountEntity?

    @Query("UPDATE bank_accounts SET active = 0, updatedAt = :updatedAt WHERE id = :accountId AND active = 1")
    abstract suspend fun deactivateBankAccount(accountId: String, updatedAt: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertBankAccountOpeningBalance(balance: BankAccountOpeningBalanceEntity)

    @Query("SELECT * FROM bank_account_opening_balances WHERE id = :openingId LIMIT 1")
    abstract suspend fun bankAccountOpeningBalanceById(openingId: String): BankAccountOpeningBalanceEntity?

    @Transaction
    open suspend fun recordBankAccountOpeningBalance(balance: BankAccountOpeningBalanceEntity) {
        require(balance.id.isNotBlank() && balance.businessDate.isNotBlank() && balance.createdAt.isNotBlank()) {
            "Completa los datos de la apertura bancaria."
        }
        val openingDate = java.time.LocalDate.parse(balance.businessDate)
        require(!openingDate.isAfter(java.time.LocalDate.now())) { "La fecha de apertura no puede estar en el futuro." }
        require(balance.amountCents >= 0L) { "El saldo inicial no puede ser negativo." }
        val normalizedBalance = balance.copy(note = balance.note.trim())
        val existing = bankAccountOpeningBalanceById(balance.id)
        if (existing != null) {
            require(existing == normalizedBalance) {
                "El identificador de apertura bancaria ya existe con datos diferentes."
            }
            return
        }
        val account = bankAccountById(balance.bankAccountId)
            ?: throw IllegalArgumentException("La cuenta bancaria seleccionada no existe.")
        require(account.active) { "No se puede abrir saldo en una cuenta inactiva." }
        requireValidOperationCurrency(account.currency, "la cuenta bancaria de apertura")
        insertBankAccountOpeningBalance(normalizedBalance)
    }

    @Query("SELECT * FROM bank_account_opening_balances WHERE bankAccountId = :accountId ORDER BY businessDate DESC, createdAt DESC")
    abstract suspend fun bankAccountOpeningBalances(accountId: String): List<BankAccountOpeningBalanceEntity>

    @Query("""
        SELECT
            account.id AS accountId,
            account.bankName AS bankName,
            account.accountName AS accountName,
            account.currency AS currency,
            account.active AS active,
            COALESCE((
                SELECT opening.amountCents
                FROM bank_account_opening_balances opening
                WHERE opening.bankAccountId = account.id
                  AND (opening.businessDate || 'T00:00:00') < :endExclusive
                ORDER BY opening.businessDate DESC, opening.createdAt DESC
                LIMIT 1
            ), 0) AS openingBalanceCents,
            (
                SELECT opening.businessDate
                FROM bank_account_opening_balances opening
                WHERE opening.bankAccountId = account.id
                  AND (opening.businessDate || 'T00:00:00') < :endExclusive
                ORDER BY opening.businessDate DESC, opening.createdAt DESC
                LIMIT 1
            ) AS openingBusinessDate,
            COALESCE((
                SELECT opening.amountCents
                FROM bank_account_opening_balances opening
                WHERE opening.bankAccountId = account.id
                  AND (opening.businessDate || 'T00:00:00') < :endExclusive
                ORDER BY opening.businessDate DESC, opening.createdAt DESC
                LIMIT 1
            ), 0) + COALESCE((
                SELECT SUM(CASE
                    WHEN transfer.direction = 'CASH_TO_BANK'
                         AND transfer.destinationBankAccountId = account.id THEN transfer.amountCents
                    WHEN transfer.direction = 'BANK_TO_CASH'
                         AND transfer.sourceBankAccountId = account.id THEN -transfer.amountCents
                    WHEN transfer.direction = 'BANK_TO_BANK'
                         AND transfer.destinationBankAccountId = account.id THEN transfer.amountCents
                    WHEN transfer.direction = 'BANK_TO_BANK'
                         AND transfer.sourceBankAccountId = account.id THEN -transfer.amountCents
                    ELSE 0
                END)
                FROM cash_bank_transfers transfer
                WHERE transfer.occurredAt >= COALESCE((
                    SELECT opening.businessDate || 'T00:00:00'
                    FROM bank_account_opening_balances opening
                    WHERE opening.bankAccountId = account.id
                      AND (opening.businessDate || 'T00:00:00') < :endExclusive
                    ORDER BY opening.businessDate DESC, opening.createdAt DESC
                    LIMIT 1
                ), '0001-01-01T00:00:00')
                  AND transfer.occurredAt < :endExclusive
                  AND (transfer.sourceBankAccountId = account.id OR transfer.destinationBankAccountId = account.id)
            ), 0) + COALESCE((
                SELECT SUM(movement.amountCents)
                FROM bank_account_movements movement
                WHERE movement.bankAccountId = account.id
                  AND movement.occurredAt >= COALESCE((
                    SELECT opening.businessDate || 'T00:00:00'
                    FROM bank_account_opening_balances opening
                    WHERE opening.bankAccountId = account.id
                      AND (opening.businessDate || 'T00:00:00') < :endExclusive
                    ORDER BY opening.businessDate DESC, opening.createdAt DESC
                    LIMIT 1
                  ), '0001-01-01T00:00:00')
                  AND movement.occurredAt < :endExclusive
            ), 0) AS availableCents
        FROM bank_accounts account
        ORDER BY account.currency, account.bankName COLLATE NOCASE, account.accountName COLLATE NOCASE
    """)
    abstract suspend fun bankAccountBalancesAt(endExclusive: String): List<BankAccountBalanceRow>

    @Query("""
        SELECT * FROM bank_account_movements
        WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive
        ORDER BY occurredAt, createdAt, id
    """)
    abstract suspend fun bankAccountMovementsBetween(
        startInclusive: String,
        endExclusive: String
    ): List<BankAccountMovementEntity>

    /**
     * Builds the account-assigned bank history from the same append-only sources
     * used by bankAccountBalancesAt. Legacy transfers without account IDs remain
     * outside this result and continue to be shown in the unassigned history.
     */
    @Transaction
    open suspend fun bankAccountHistoryBetween(
        startInclusive: String,
        endExclusive: String
    ): List<BankAccountHistoryRow> {
        require(startInclusive < endExclusive) { "El rango del historial bancario no es válido." }

        data class Event(
            val accountId: String,
            val occurredAt: String,
            val createdAt: String,
            val priority: Int,
            val operationType: String,
            val referenceId: String,
            val sourceType: String,
            val description: String,
            val impactCents: Long,
            val resetBalanceToCents: Long? = null,
            val reversalOfReferenceId: String? = null,
            val reversedByReferenceId: String? = null
        )

        val openingSnapshots = bankAccountBalancesAt(startInclusive)
        val accounts = openingSnapshots.associateBy { it.accountId }
        val events = mutableListOf<Event>()

        val ledgerMovements = bankAccountMovementsBetween(startInclusive, endExclusive)
        val reversedLedgerReferences = ledgerMovements
            .filter { it.reversalOfMovementId != null }
            .associate { it.reversalOfMovementId!! to it.id }
        ledgerMovements.forEach { movement ->
            require(accounts.containsKey(movement.bankAccountId)) {
                "El historial contiene un movimiento asociado a una cuenta bancaria inexistente."
            }
            events += Event(
                accountId = movement.bankAccountId,
                occurredAt = movement.occurredAt,
                createdAt = movement.createdAt,
                priority = 0,
                operationType = movement.movementType,
                referenceId = movement.referenceId,
                sourceType = movement.referenceType,
                description = movement.referenceType,
                impactCents = movement.amountCents,
                reversalOfReferenceId = movement.reversalOfMovementId,
                reversedByReferenceId = reversedLedgerReferences[movement.id]
            )
        }

        val transfers = cashBankTransferPairsBetween(startInclusive, endExclusive)
        val reversedTransfers = transfers
            .filter { it.reversalOfTransferId != null }
            .associate { it.reversalOfTransferId!! to it.id }
        transfers.filter { it.occurredAt >= startInclusive && it.occurredAt < endExclusive }.forEach { transfer ->
            val operation = when {
                transfer.reversalOfTransferId != null -> "Reversión de transferencia interna"
                transfer.direction == "CASH_TO_BANK" -> "Depósito desde caja"
                transfer.direction == "BANK_TO_CASH" -> "Retiro hacia caja"
                else -> "Transferencia entre cuentas"
            }
            val description = transfer.note.ifBlank { operation }
            val sourceId = transfer.sourceBankAccountId
            val destinationId = transfer.destinationBankAccountId
            // A damaged or legacy orphan account ID must not make the entire history
            // unreadable. Keep any side that still resolves to a real account; the
            // transfer remains visible in its dedicated history with an unavailable-account label.
            if (sourceId != null && accounts.containsKey(sourceId)) {
                events += Event(
                    accountId = sourceId,
                    occurredAt = transfer.occurredAt,
                    createdAt = transfer.createdAt,
                    priority = 0,
                    operationType = if (transfer.direction == "BANK_TO_BANK") "Transferencia enviada" else operation,
                    referenceId = transfer.id,
                    sourceType = "CASH_BANK_TRANSFER",
                    description = description,
                    impactCents = -transfer.amountCents,
                    reversalOfReferenceId = transfer.reversalOfTransferId,
                    reversedByReferenceId = reversedTransfers[transfer.id]
                )
            }
            if (destinationId != null && accounts.containsKey(destinationId)) {
                events += Event(
                    accountId = destinationId,
                    occurredAt = transfer.occurredAt,
                    createdAt = transfer.createdAt,
                    priority = 0,
                    operationType = if (transfer.direction == "BANK_TO_BANK") "Transferencia recibida" else operation,
                    referenceId = transfer.id,
                    sourceType = "CASH_BANK_TRANSFER",
                    description = description,
                    impactCents = transfer.amountCents,
                    reversalOfReferenceId = transfer.reversalOfTransferId,
                    reversedByReferenceId = reversedTransfers[transfer.id]
                )
            }
        }

        openingSnapshots.forEach { account ->
            bankAccountOpeningBalances(account.accountId)
                // The starting snapshot is exclusive: include an opening effective exactly
                // at startInclusive as a ledger event so it is not lost at the boundary.
                .filter { it.businessDate + "T00:00:00" >= startInclusive &&
                    it.businessDate + "T00:00:00" < endExclusive }
                .forEach { opening ->
                    events += Event(
                        accountId = account.accountId,
                        occurredAt = opening.businessDate + "T00:00:00",
                        createdAt = opening.createdAt,
                        priority = -1,
                        operationType = "Nuevo saldo inicial",
                        referenceId = opening.id,
                        sourceType = "BANK_ACCOUNT_OPENING_BALANCE",
                        description = opening.note,
                        impactCents = 0L,
                        resetBalanceToCents = opening.amountCents
                    )
                }
        }

        val runningBalances = openingSnapshots.associate { it.accountId to it.availableCents }.toMutableMap()
        val orderedEvents = events.sortedWith(
            compareBy<Event> { it.occurredAt }
                .thenBy { it.priority }
                .thenBy { it.createdAt }
                .thenBy { it.referenceId }
                .thenBy { it.accountId }
        )
        val history = orderedEvents.map { event ->
            val before = runningBalances[event.accountId] ?: 0L
            val impact = event.resetBalanceToCents?.let { Math.subtractExact(it, before) } ?: event.impactCents
            val after = event.resetBalanceToCents ?: Math.addExact(before, event.impactCents)
            runningBalances[event.accountId] = after
            val account = accounts.getValue(event.accountId)
            BankAccountHistoryRow(
                accountId = account.accountId,
                bankName = account.bankName,
                accountName = account.accountName,
                currency = account.currency,
                occurredAt = event.occurredAt,
                operationType = event.operationType,
                referenceId = event.referenceId,
                sourceType = event.sourceType,
                description = event.description,
                impactCents = impact,
                openingBalanceCents = openingSnapshots.first { it.accountId == event.accountId }.availableCents,
                balanceAfterCents = after,
                reversalOfReferenceId = event.reversalOfReferenceId,
                reversedByReferenceId = event.reversedByReferenceId
            )
        }

        val expectedBalances = bankAccountBalancesAt(endExclusive).associate { it.accountId to it.availableCents }
        openingSnapshots.forEach { account ->
            require(runningBalances[account.accountId] == expectedBalances[account.accountId]) {
                "El historial de ${account.bankName} · ${account.accountName} no concilia con el saldo del libro bancario."
            }
        }
        return history
    }

    @Transaction
    open suspend fun recordBankAccountTransfer(transfer: CashBankTransferEntity, cashCurrency: String) {
        require(transfer.direction in setOf("CASH_TO_BANK", "BANK_TO_CASH", "BANK_TO_BANK")) {
            "Tipo de transferencia bancaria no válido."
        }
        require(transfer.id.isNotBlank()) { "El identificador de la transferencia es obligatorio." }
        require(transfer.amountCents > 0L) { "El importe debe ser mayor que cero." }
        require(transfer.occurredAt.isNotBlank() && transfer.createdAt.isNotBlank()) {
            "La fecha del movimiento es obligatoria."
        }
        val existing = cashBankTransferById(transfer.id)
        if (existing != null) {
            require(existing == transfer) {
                "El identificador de la transferencia ya existe con datos diferentes."
            }
            return
        }
        // New internal movements must respect the selected bank/cash currency lock.
        // Exact retries above remain idempotent even after that period is later closed.
        val sourceId = transfer.sourceBankAccountId
        val destinationId = transfer.destinationBankAccountId
        when (transfer.direction) {
            "CASH_TO_BANK" -> {
                require(sourceId == null && !destinationId.isNullOrBlank()) {
                    "Selecciona la cuenta bancaria de destino del depósito."
                }
            }
            "BANK_TO_CASH" -> {
                require(!sourceId.isNullOrBlank() && destinationId == null) {
                    "Selecciona la cuenta bancaria de origen del retiro."
                }
            }
            "BANK_TO_BANK" -> {
                require(!sourceId.isNullOrBlank() && !destinationId.isNullOrBlank()) {
                    "Selecciona las cuentas bancaria de origen y destino."
                }
                require(sourceId != destinationId) {
                    "La cuenta de origen y destino deben ser diferentes."
                }
            }
        }
        val accountIds = listOfNotNull(sourceId, destinationId).distinct()
        val accounts = accountIds.map { id ->
            bankAccountById(id) ?: throw IllegalArgumentException("Una de las cuentas bancarias seleccionadas ya no existe.")
        }
        require(accounts.all { it.active }) { "No se pueden usar cuentas bancarias inactivas." }
        fun normalizedIsoCurrency(value: String): String =
            requireValidOperationCurrency(value, "la transferencia bancaria")
        val accountCurrencies = accounts.map { normalizedIsoCurrency(it.currency) }.distinct()
        require(accountCurrencies.size <= 1) {
            "No se puede transferir directamente entre cuentas de monedas distintas."
        }
        if (transfer.direction != "BANK_TO_BANK") {
            val normalizedCashCurrency = normalizedIsoCurrency(cashCurrency)
            require(accountCurrencies.single() == normalizedCashCurrency) {
                "La cuenta bancaria debe usar la misma moneda que caja. No se permite conversión automática."
            }
        }
        requireOpenPeriod(transfer.occurredAt, accountCurrencies.singleOrNull() ?: cashCurrency)
        insertCashBankTransfer(transfer)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCashBankTransfer(transfer: CashBankTransferEntity)

    @Transaction
    open suspend fun recordCashBankTransfer(transfer: CashBankTransferEntity) {
        require(transfer.id.isNotBlank()) { "El identificador de la transferencia es obligatorio." }
        require(transfer.direction == "CASH_TO_BANK" || transfer.direction == "BANK_TO_CASH") {
            "Tipo de transferencia interna no válido."
        }
        require(transfer.amountCents > 0L) { "El importe debe ser mayor que cero." }
        require(transfer.occurredAt.isNotBlank() && transfer.createdAt.isNotBlank()) {
            "La fecha del movimiento es obligatoria."
        }
        require(transfer.sourceBankAccountId == null && transfer.destinationBankAccountId == null) {
            "Las transferencias vinculadas a cuentas deben registrarse mediante recordBankAccountTransfer()."
        }

        // This compatibility path is limited to historical transfers with no identified account.
        // Legacy callers can safely retry after an uncertain response. Reuse the
        // operation only when its complete persisted payload is identical.
        val existing = cashBankTransferById(transfer.id)
        if (existing != null) {
            require(existing == transfer) {
                "El identificador de la transferencia ya existe con datos diferentes."
            }
            return
        }
        requireOpenPeriod(transfer.occurredAt)
        insertCashBankTransfer(transfer)
    }

    @Query("SELECT * FROM cash_bank_transfers WHERE id = :transferId LIMIT 1")
    abstract suspend fun cashBankTransferById(transferId: String): CashBankTransferEntity?

    @Query("SELECT * FROM cash_bank_transfers WHERE reversalOfTransferId = :originalTransferId LIMIT 1")
    abstract suspend fun cashBankTransferReversal(originalTransferId: String): CashBankTransferEntity?

    /** Appends an exact inverse transfer; the original remains immutable. */
    @Transaction
    open suspend fun reverseCashBankTransfer(
        originalTransferId: String,
        reversalId: String,
        reversedAt: String,
        reason: String
    ): CashBankTransferEntity {
        require(reversalId.isNotBlank()) { "El identificador de la reversión es obligatorio." }
        require(reversedAt.isNotBlank()) { "La fecha de reversión es obligatoria." }
        require(reason.isNotBlank()) { "Indica el motivo de la reversión." }
        val reversalDate = parseBusinessDate(reversedAt)
        val original = cashBankTransferById(originalTransferId)
            ?: throw IllegalArgumentException("No existe la transferencia que deseas revertir.")
        require(original.amountCents > 0L) {
            "La transferencia original tiene un importe inválido y no puede revertirse."
        }
        require(original.reversalOfTransferId == null) {
            "No se permite revertir una reversión bancaria."
        }
        val originalOccurredAt = runCatching { java.time.LocalDateTime.parse(original.occurredAt) }
            .getOrElse { parseBusinessDate(original.occurredAt).atStartOfDay() }
        val reversalOccurredAt = runCatching { java.time.LocalDateTime.parse(reversedAt) }
            .getOrElse { reversalDate.atStartOfDay() }
        require(!reversalOccurredAt.isBefore(originalOccurredAt)) {
            "La reversión no puede tener fecha anterior al movimiento original."
        }
        val reasonText = reason.trim()
        require(
            when (original.direction) {
                "CASH_TO_BANK" -> !original.destinationBankAccountId.isNullOrBlank()
                "BANK_TO_CASH" -> !original.sourceBankAccountId.isNullOrBlank()
                "BANK_TO_BANK" -> !original.sourceBankAccountId.isNullOrBlank() &&
                    !original.destinationBankAccountId.isNullOrBlank() &&
                    original.sourceBankAccountId != original.destinationBankAccountId
                else -> false
            }
        ) { "No se pueden revertir transferencias históricas sin cuentas bancarias identificadas y distintas." }
        // Resolve every referenced bank account before creating the reversal.
        // Historical rows can contain non-null IDs that no longer resolve; checking
        // only the two-account direction left CASH_TO_BANK/BANK_TO_CASH vulnerable.
        when (original.direction) {
            "CASH_TO_BANK" -> {
                val destination = bankAccountById(original.destinationBankAccountId!!)
                    ?: throw IllegalArgumentException("La cuenta bancaria de destino ya no existe.")
                require(destination.id == original.destinationBankAccountId)
            }
            "BANK_TO_CASH" -> {
                val source = bankAccountById(original.sourceBankAccountId!!)
                    ?: throw IllegalArgumentException("La cuenta bancaria de origen ya no existe.")
                require(source.id == original.sourceBankAccountId)
            }
            "BANK_TO_BANK" -> {
                val sourceAccount = bankAccountById(original.sourceBankAccountId!!)
                    ?: throw IllegalArgumentException("La cuenta bancaria de origen ya no existe.")
                val destinationAccount = bankAccountById(original.destinationBankAccountId!!)
                    ?: throw IllegalArgumentException("La cuenta bancaria de destino ya no existe.")
                require(sourceAccount.currency == destinationAccount.currency) {
                    "No se puede revertir una transferencia entre cuentas de monedas distintas."
                }
            }
        }
        // Validate persisted account currencies again at reversal time. Legacy or
        // externally modified rows may outlive the validation performed when the
        // original transfer was created; never reverse an invalid currency record.
        val referencedAccounts = listOfNotNull(
            original.sourceBankAccountId,
            original.destinationBankAccountId
        ).map { accountId ->
            bankAccountById(accountId)
                ?: throw IllegalArgumentException("Una de las cuentas bancarias de la transferencia ya no existe.")
        }
        fun requireIsoCurrency(account: BankAccountEntity): String {
            val code = account.currency.trim().uppercase(java.util.Locale.ROOT)
            require(code.length == 3 && runCatching {
                java.util.Currency.getInstance(code).currencyCode == code
            }.getOrDefault(false)) {
                "La cuenta bancaria contiene una moneda ISO 4217 no válida."
            }
            return code
        }
        val referencedCurrencies = referencedAccounts.map { account -> requireIsoCurrency(account) }.distinct()
        require(referencedCurrencies.size == 1) {
            "No se puede revertir una transferencia entre cuentas de monedas distintas."
        }
        val existingReversal = cashBankTransferReversal(originalTransferId)
        if (existingReversal != null) {
            // A retry after a committed request (for example, a lost UI response)
            // must return the already committed reversal, not create a duplicate.
            // Accept it only when every business field still matches the requested
            // inverse; a damaged or differently motivated row is never idempotent.
            val expectedDirection = when (original.direction) {
                "CASH_TO_BANK" -> "BANK_TO_CASH"
                "BANK_TO_CASH" -> "CASH_TO_BANK"
                "BANK_TO_BANK" -> "BANK_TO_BANK"
                else -> ""
            }
            val expectedSource = when (original.direction) {
                "CASH_TO_BANK" -> original.destinationBankAccountId
                "BANK_TO_CASH" -> null
                "BANK_TO_BANK" -> original.destinationBankAccountId
                else -> null
            }
            val expectedDestination = when (original.direction) {
                "CASH_TO_BANK" -> null
                "BANK_TO_CASH" -> original.sourceBankAccountId
                "BANK_TO_BANK" -> original.sourceBankAccountId
                else -> null
            }
            require(
                existingReversal.id == reversalId &&
                    existingReversal.direction == expectedDirection &&
                    existingReversal.amountCents == original.amountCents &&
                    existingReversal.sourceBankAccountId == expectedSource &&
                    existingReversal.destinationBankAccountId == expectedDestination &&
                    existingReversal.occurredAt == reversedAt &&
                    existingReversal.createdAt == reversedAt &&
                    existingReversal.note == "Reversión de ${original.id}: ${reasonText}" &&
                    existingReversal.reversalOfTransferId == original.id
            ) {
                "La reversión existente no coincide con el movimiento y motivo solicitados."
            }
            return existingReversal
        }
        // A correction to a historical transfer is recorded in an open period;
        // never backdate a new reversal into a month that has already been closed.
        requireOpenPeriod(reversedAt, referencedCurrencies.single())
        val reversed = when (original.direction) {
            "CASH_TO_BANK" -> original.copy(
                id = reversalId, direction = "BANK_TO_CASH",
                sourceBankAccountId = original.destinationBankAccountId,
                destinationBankAccountId = null,
                occurredAt = reversedAt, createdAt = reversedAt,
                note = "Reversión de " + original.id + ": " + reasonText,
                reversalOfTransferId = original.id
            )
            "BANK_TO_CASH" -> original.copy(
                id = reversalId, direction = "CASH_TO_BANK",
                sourceBankAccountId = null,
                destinationBankAccountId = original.sourceBankAccountId,
                occurredAt = reversedAt, createdAt = reversedAt,
                note = "Reversión de " + original.id + ": " + reasonText,
                reversalOfTransferId = original.id
            )
            "BANK_TO_BANK" -> original.copy(
                id = reversalId,
                sourceBankAccountId = original.destinationBankAccountId,
                destinationBankAccountId = original.sourceBankAccountId,
                occurredAt = reversedAt, createdAt = reversedAt,
                note = "Reversión de " + original.id + ": " + reasonText,
                reversalOfTransferId = original.id
            )
            else -> throw IllegalArgumentException("El tipo de transferencia no permite reversión.")
        }
        insertCashBankTransfer(reversed)
        return reversed
    }

    @Query("SELECT * FROM cash_bank_transfers WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive ORDER BY occurredAt, id")
    abstract suspend fun cashBankTransfersBetween(startInclusive: String, endExclusive: String): List<CashBankTransferEntity>

    /** Returns both sides of a reversal pair when either side falls inside the selected period. */
    @Query("""
        SELECT * FROM cash_bank_transfers
        WHERE (occurredAt >= :startInclusive AND occurredAt < :endExclusive)
           OR id IN (
                SELECT reversalOfTransferId FROM cash_bank_transfers
                WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive
                  AND reversalOfTransferId IS NOT NULL
           )
           OR reversalOfTransferId IN (
                SELECT id FROM cash_bank_transfers
                WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive
           )
        ORDER BY occurredAt, id
    """)
    abstract suspend fun cashBankTransferPairsBetween(startInclusive: String, endExclusive: String): List<CashBankTransferEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertProductionBatch(batch: ProductionBatchEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertProductionConsumptions(lines: List<ProductionConsumptionEntity>)

    @Query("""
        SELECT
            (SELECT COUNT(*) FROM products WHERE costCents != 0 OR priceCents != 0 OR stockMilliUnits != 0) +
            (SELECT COUNT(*) FROM sale_lines) +
            (SELECT COUNT(*) FROM purchase_lines) +
            (SELECT COUNT(*) FROM sales) +
            (SELECT COUNT(*) FROM purchases) +
            (SELECT COUNT(*) FROM payments) +
            (SELECT COUNT(*) FROM supplier_payments) +
            (SELECT COUNT(*) FROM customer_opening_balance_payments) +
            (SELECT COUNT(*) FROM supplier_opening_balance_payments) +
            (SELECT COUNT(*) FROM stock_movements) +
            (SELECT COUNT(*) FROM sales_returns) +
            (SELECT COUNT(*) FROM sale_return_lines) +
            (SELECT COUNT(*) FROM purchase_returns) +
            (SELECT COUNT(*) FROM purchase_return_lines) +
            (SELECT COUNT(*) FROM period_closings) +
            (SELECT COUNT(*) FROM cash_opening_balances) +
            (SELECT COUNT(*) FROM bank_opening_balances) +
            (SELECT COUNT(*) FROM bank_accounts) +
            (SELECT COUNT(*) FROM bank_account_opening_balances) +
            (SELECT COUNT(*) FROM cash_bank_transfers) +
            (SELECT COUNT(*) FROM expenses) +
            (SELECT COUNT(*) FROM production_batches) +
            (SELECT COUNT(*) FROM production_consumptions) +
            (SELECT COUNT(*) FROM services WHERE priceCents != 0 OR estimatedCostCents IS NOT NULL) +
            (SELECT COUNT(*) FROM appointments WHERE agreedPriceCents != 0) +
            (SELECT COUNT(*) FROM service_charges) +
            (SELECT COUNT(*) FROM service_payments) +
            (SELECT COUNT(*) FROM sale_service_lines) +
            (SELECT COUNT(*) FROM customers WHERE openingBalanceCents != 0) +
            (SELECT COUNT(*) FROM suppliers WHERE openingBalanceCents != 0)
    """)
    abstract suspend fun financialOperationCount(): Int

    @Query("SELECT * FROM production_batches ORDER BY createdAt DESC, rowid DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun productionBatchesPage(limit: Int, offset: Int): List<ProductionBatchEntity>

    @Query("SELECT * FROM production_batches WHERE operationId = :operationId LIMIT 1")
    abstract suspend fun productionBatchByOperationId(operationId: String): ProductionBatchEntity?

    @Query("SELECT COUNT(*) FROM production_batches")
    abstract suspend fun productionBatchCount(): Int

    @Query("UPDATE products SET stockMilliUnits = :stock, costCents = :cost, updatedAt = :updatedAt WHERE id = :productId AND active = 1")
    abstract suspend fun updateProductStockAndCost(productId: String, stock: Long, cost: Long, updatedAt: String): Int

    @Query("SELECT * FROM production_consumptions WHERE batchId = :batchId ORDER BY rowid")
    abstract suspend fun productionConsumptionsForBatch(batchId: String): List<ProductionConsumptionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCustomer(customer: CustomerEntity)

    /** Creates a customer and validates any opening receivable against closed accounting periods. */
    @Transaction
    open suspend fun createCustomerWithOpeningBalance(customer: CustomerEntity) {
        require(customer.name.isNotBlank()) { "El nombre del cliente es obligatorio." }
        require(customer.openingBalanceCents >= 0L) { "El saldo inicial del cliente no puede ser negativo." }
        require(customer.createdAt.isNotBlank()) { "La fecha de registro del cliente es obligatoria." }
        parseBusinessDate(customer.createdAt)
        if (customer.openingBalanceCents > 0L) {
            val effectiveDate = customer.openingBalanceAt
                ?: throw IllegalArgumentException("Indica la fecha del saldo inicial del cliente.")
            val parsedDate = parseBusinessDate(effectiveDate)
            require(!parsedDate.isAfter(java.time.LocalDate.now())) {
                "La fecha del saldo inicial del cliente no puede estar en el futuro."
            }
            requireOpenPeriod(effectiveDate, customer.currencyCode)
        } else {
            require(customer.openingBalanceAt == null) {
                "Un cliente sin saldo inicial no debe conservar una fecha de deuda."
            }
        }
        insertCustomer(customer.copy(name = customer.name.trim()))
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertProduct(product: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertProductBarcode(barcode: ProductBarcodeEntity)

    @Query("""
        SELECT p.* FROM product_barcodes b
        INNER JOIN products p ON p.id = b.productId
        WHERE b.barcode = :barcode COLLATE NOCASE AND p.active = 1
        LIMIT 1
    """)
    abstract suspend fun findActiveProductByBarcode(barcode: String): ProductEntity?

    @Query("SELECT barcode FROM product_barcodes WHERE productId = :productId ORDER BY barcode COLLATE NOCASE")
    abstract suspend fun productBarcodes(productId: String): List<String>

    @Query("SELECT productId FROM product_barcodes WHERE barcode = :barcode COLLATE NOCASE LIMIT 1")
    abstract suspend fun productIdForBarcode(barcode: String): String?

    /**
     * Learns a newly received unit barcode for an already selected product.
     * It never changes stock or creates a purchase; the purchase transaction remains
     * the single source of truth for inventory quantities.
     */
    @Transaction
    open suspend fun associatePurchaseBarcode(productId: String, barcode: String) {
        val normalized = barcode.trim()
        require(normalized.isNotEmpty()) { "El código leído está vacío." }
        val product = findProduct(productId)
            ?: throw IllegalArgumentException("El producto seleccionado ya no existe.")
        require(product.active) { "El producto está archivado y no puede recibir códigos nuevos." }
        val existingProductId = productIdForBarcode(normalized)
        require(existingProductId == null || existingProductId == productId) {
            "El código $normalized ya pertenece a otro producto. No se realizó ningún cambio."
        }
        if (existingProductId == null) {
            insertProductBarcode(
                ProductBarcodeEntity(normalized, productId, java.time.LocalDateTime.now().toString())
            )
        }
    }

    /** Creates a product and records its opening stock as an auditable inventory movement. */
    @Transaction
    open suspend fun createProductWithOpeningStock(product: ProductEntity, additionalBarcodes: List<String> = emptyList()) {
        requireOpenPeriod(product.updatedAt, product.costCurrencyCode)
        require(product.sku.isNotBlank()) { "El código SKU es obligatorio." }
        require(product.name.isNotBlank()) { "El nombre del producto es obligatorio." }
        require(product.costCents >= 0L && product.priceCents >= 0L) { "El costo y el precio no pueden ser negativos." }
        require((product.costCurrencyCode == null) == (product.priceCurrencyCode == null)) {
            "El costo y el precio del producto deben tener moneda identificada de forma conjunta."
        }
        listOf(product.costCurrencyCode, product.priceCurrencyCode).filterNotNull().forEach { currency ->
            requireValidOperationCurrency(currency, "el costo/precio del producto")
        }
        require(product.stockMilliUnits >= 0L) { "La existencia inicial no puede ser negativa." }
        require(product.leadTimeDays in 1..365) { "El plazo de entrega debe estar entre 1 y 365 días." }
        require(product.safetyStockDays in 0..365) { "Los días de seguridad deben estar entre 0 y 365." }
        require(product.updatedAt.isNotBlank()) { "La fecha de registro es obligatoria." }
        val normalizedSku = product.sku.trim()
        val normalizedBarcodes = (listOf(normalizedSku) + additionalBarcodes)
            .map(String::trim)
            .filter(String::isNotEmpty)
        require(normalizedBarcodes.distinctBy { it.lowercase(java.util.Locale.ROOT) }.size == normalizedBarcodes.size) {
            "El producto contiene códigos de barras repetidos."
        }
        normalizedBarcodes.forEach { code ->
            require(productIdForBarcode(code) == null) {
                "El código de barras $code ya está asignado a otro producto."
            }
        }
        insertProduct(product.copy(sku = normalizedSku, name = product.name.trim()))
        normalizedBarcodes.forEach { code ->
            insertProductBarcode(ProductBarcodeEntity(code, product.id, product.updatedAt))
        }
        if (product.stockMilliUnits > 0L) {
            insertStockMovements(listOf(StockMovementEntity(
                id = UUID.randomUUID().toString(),
                productId = product.id,
                movementType = "OPENING_BALANCE",
                direction = "IN",
                quantityMilliUnits = product.stockMilliUnits,
                balanceBeforeMilliUnits = 0L,
                balanceAfterMilliUnits = product.stockMilliUnits,
                reference = "Existencia inicial",
                sourceId = product.id,
                createdAt = product.updatedAt,
                costBeforeCents = 0L,
                costAfterCents = product.costCents,
                costCurrencyCode = product.costCurrencyCode
            )))
        }
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSale(sale: SaleEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSaleLines(lines: List<SaleLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSaleServiceLines(lines: List<SaleServiceLineEntity>)

    @Query("SELECT * FROM sale_service_lines WHERE appointmentId = :appointmentId LIMIT 1")
    abstract suspend fun saleServiceLineForAppointment(appointmentId: String): SaleServiceLineEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPayment(payment: PaymentEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSupplier(supplier: SupplierEntity)

    /** Creates a supplier and validates any opening payable against closed accounting periods. */
    @Transaction
    open suspend fun createSupplierWithOpeningBalance(supplier: SupplierEntity) {
        require(supplier.name.isNotBlank()) { "El nombre del proveedor es obligatorio." }
        require(supplier.openingBalanceCents >= 0L) { "El saldo inicial del proveedor no puede ser negativo." }
        require(supplier.createdAt.isNotBlank()) { "La fecha de registro del proveedor es obligatoria." }
        parseBusinessDate(supplier.createdAt)
        if (supplier.openingBalanceCents > 0L) {
            val effectiveDate = supplier.openingBalanceAt
                ?: throw IllegalArgumentException("Indica la fecha del saldo inicial del proveedor.")
            val parsedDate = parseBusinessDate(effectiveDate)
            require(!parsedDate.isAfter(java.time.LocalDate.now())) {
                "La fecha del saldo inicial del proveedor no puede estar en el futuro."
            }
            requireOpenPeriod(effectiveDate, supplier.currencyCode)
        } else {
            require(supplier.openingBalanceAt == null) {
                "Un proveedor sin saldo inicial no debe conservar una fecha de deuda."
            }
        }
        insertSupplier(supplier.copy(name = supplier.name.trim()))
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPurchase(purchase: PurchaseEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPurchaseLines(lines: List<PurchaseLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSupplierPayment(payment: SupplierPaymentEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCustomerOpeningBalancePayment(payment: CustomerOpeningBalancePaymentEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSupplierOpeningBalancePayment(payment: SupplierOpeningBalancePaymentEntity)

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM customer_opening_balance_payments WHERE customerId = :customerId")
    abstract suspend fun customerOpeningBalancePaymentsTotal(customerId: String): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM supplier_opening_balance_payments WHERE supplierId = :supplierId")
    abstract suspend fun supplierOpeningBalancePaymentsTotal(supplierId: String): Long

    @Query("SELECT COUNT(*) FROM customer_opening_balance_payments WHERE customerId = :customerId")
    abstract suspend fun customerOpeningBalancePaymentCount(customerId: String): Int

    @Query("SELECT COUNT(*) FROM supplier_opening_balance_payments WHERE supplierId = :supplierId")
    abstract suspend fun supplierOpeningBalancePaymentCount(supplierId: String): Int

    @Query("SELECT * FROM customer_opening_balance_payments WHERE customerId = :customerId ORDER BY paidAt DESC, id DESC")
    abstract suspend fun customerOpeningBalancePaymentHistory(customerId: String): List<CustomerOpeningBalancePaymentEntity>

    @Query("SELECT * FROM supplier_opening_balance_payments WHERE supplierId = :supplierId ORDER BY paidAt DESC, id DESC")
    abstract suspend fun supplierOpeningBalancePaymentHistory(supplierId: String): List<SupplierOpeningBalancePaymentEntity>

    @Query("SELECT * FROM customer_opening_balance_payments WHERE id = :paymentId LIMIT 1")
    abstract suspend fun customerOpeningBalancePaymentById(paymentId: String): CustomerOpeningBalancePaymentEntity?

    @Query("SELECT * FROM customer_opening_balance_payments WHERE externalReference = :externalReference LIMIT 1")
    abstract suspend fun customerOpeningBalancePaymentByExternalReference(externalReference: String): CustomerOpeningBalancePaymentEntity?

    @Query("SELECT * FROM supplier_opening_balance_payments WHERE id = :paymentId LIMIT 1")
    abstract suspend fun supplierOpeningBalancePaymentById(paymentId: String): SupplierOpeningBalancePaymentEntity?

    @Query("SELECT * FROM supplier_opening_balance_payments WHERE externalReference = :externalReference LIMIT 1")
    abstract suspend fun supplierOpeningBalancePaymentByExternalReference(externalReference: String): SupplierOpeningBalancePaymentEntity?

    @Query("SELECT COUNT(*) FROM customer_opening_balance_payments WHERE reversalOfPaymentId = :paymentId")
    abstract suspend fun customerOpeningBalancePaymentReversalCount(paymentId: String): Int

    @Query("SELECT * FROM customer_opening_balance_payments WHERE reversalOfPaymentId = :paymentId LIMIT 1")
    abstract suspend fun customerOpeningBalancePaymentReversalByPaymentId(paymentId: String): CustomerOpeningBalancePaymentEntity?

    @Query("SELECT COUNT(*) FROM supplier_opening_balance_payments WHERE reversalOfPaymentId = :paymentId")
    abstract suspend fun supplierOpeningBalancePaymentReversalCount(paymentId: String): Int

    @Query("SELECT * FROM supplier_opening_balance_payments WHERE reversalOfPaymentId = :paymentId LIMIT 1")
    abstract suspend fun supplierOpeningBalancePaymentReversalByPaymentId(paymentId: String): SupplierOpeningBalancePaymentEntity?

    /** Appends one negative compensating entry; the original receipt is never edited or deleted. */
    @Transaction
    open suspend fun reverseCustomerOpeningBalancePayment(
        paymentId: String, reversedAt: String, reason: String
    ): Boolean {
        require(reason.isNotBlank()) { "Indica el motivo de la reversión." }
        val original = customerOpeningBalancePaymentById(paymentId)
            ?: throw IllegalArgumentException("No se encontró el abono original.")
        val customer = findCustomer(original.customerId)
            ?: throw IllegalArgumentException("El cliente del abono original ya no existe.")
        val originalMovement = verifiedOriginalPaymentBankMovement(original.paymentMethod, "customer-opening-payment:${original.id}", "CUSTOMER_OPENING_PAYMENT", original.id, "CUSTOMER_OPENING_PAYMENT")
        if (originalMovement != null) {
            val account = bankAccountById(originalMovement.bankAccountId)
                ?: throw IllegalArgumentException("La cuenta bancaria del abono original ya no existe.")
            requireBankCurrencyMatch(account, customer.currencyCode, "la reversión del abono inicial del cliente")
        }
        val existingReversal = customerOpeningBalancePaymentReversalByPaymentId(paymentId)
        if (existingReversal != null) {
            require(existingReversal.customerId == original.customerId &&
                existingReversal.amountCents == -original.amountCents &&
                existingReversal.paidAt == reversedAt &&
                existingReversal.note == "REVERSIÓN de abono ${original.id}: ${reason.trim()}" &&
                existingReversal.externalReference == "REVERSAL:${original.id}" &&
                existingReversal.paymentMethod == original.paymentMethod
            ) { "La reversión del abono ya existe con datos diferentes." }
            requireExactPaymentReversalMovement(
                bankAccountMovementByReference("CUSTOMER_OPENING_PAYMENT", original.id, "CUSTOMER_OPENING_PAYMENT"),
                original.id, "CUSTOMER_OPENING_PAYMENT_REVERSAL", reversedAt
            )
            return true
        }
        requireOpenPeriod(reversedAt, customer.currencyCode)
        require(original.amountCents > 0L && original.reversalOfPaymentId == null) {
            "Solo se puede revertir un abono original, no una reversión."
        }
        require(reversedAt >= original.paidAt) { "La reversión no puede tener fecha anterior al abono original." }
        require(customerOpeningBalancePaymentReversalCount(paymentId) == 0) {
            "Este abono ya fue revertido."
        }
        val currentPaid = customerOpeningBalancePaymentsTotal(original.customerId)
        require(currentPaid >= original.amountCents) { "El saldo aplicado no permite revertir este abono." }
        insertCustomerOpeningBalancePayment(CustomerOpeningBalancePaymentEntity(
            id = UUID.randomUUID().toString(),
            customerId = original.customerId,
            amountCents = -original.amountCents,
            paidAt = reversedAt,
            note = "REVERSIÓN de abono ${original.id}: ${reason.trim()}",
            externalReference = "REVERSAL:${original.id}",
            paymentMethod = original.paymentMethod,
            reversalOfPaymentId = original.id
        ))
        if (originalMovement != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "customer-opening-payment-reversal:" + original.id,
                bankAccountId = originalMovement.bankAccountId,
                movementType = "CUSTOMER_OPENING_PAYMENT_REVERSAL",
                referenceType = "CUSTOMER_OPENING_PAYMENT_REVERSAL",
                referenceId = original.id,
                amountCents = -originalMovement.amountCents,
                occurredAt = reversedAt, createdAt = reversedAt,
                reversalOfMovementId = originalMovement.id
            )
        )
        return true
    }

    /** Appends one positive cash/bank correction by recording a negative supplier payment. */
    @Transaction
    open suspend fun reverseSupplierOpeningBalancePayment(
        paymentId: String, reversedAt: String, reason: String
    ): Boolean {
        require(reason.isNotBlank()) { "Indica el motivo de la reversión." }
        val original = supplierOpeningBalancePaymentById(paymentId)
            ?: throw IllegalArgumentException("No se encontró el pago original.")
        val supplier = findSupplier(original.supplierId)
            ?: throw IllegalArgumentException("El proveedor del pago original ya no existe.")
        val originalMovement = verifiedOriginalPaymentBankMovement(original.paymentMethod, "supplier-opening-payment:${original.id}", "SUPPLIER_OPENING_PAYMENT", original.id, "SUPPLIER_OPENING_PAYMENT")
        if (originalMovement != null) {
            val account = bankAccountById(originalMovement.bankAccountId)
                ?: throw IllegalArgumentException("La cuenta bancaria del pago original ya no existe.")
            requireBankCurrencyMatch(account, supplier.currencyCode, "la reversión del pago inicial del proveedor")
        }
        val existingReversal = supplierOpeningBalancePaymentReversalByPaymentId(paymentId)
        if (existingReversal != null) {
            require(existingReversal.supplierId == original.supplierId &&
                existingReversal.amountCents == -original.amountCents &&
                existingReversal.paidAt == reversedAt &&
                existingReversal.note == "REVERSIÓN de pago ${original.id}: ${reason.trim()}" &&
                existingReversal.externalReference == "REVERSAL:${original.id}" &&
                existingReversal.paymentMethod == original.paymentMethod
            ) { "La reversión del pago ya existe con datos diferentes." }
            requireExactPaymentReversalMovement(
                bankAccountMovementByReference("SUPPLIER_OPENING_PAYMENT", original.id, "SUPPLIER_OPENING_PAYMENT"),
                original.id, "SUPPLIER_OPENING_PAYMENT_REVERSAL", reversedAt
            )
            return true
        }
        requireOpenPeriod(reversedAt, supplier.currencyCode)
        require(original.amountCents > 0L && original.reversalOfPaymentId == null) {
            "Solo se puede revertir un pago original, no una reversión."
        }
        require(reversedAt >= original.paidAt) { "La reversión no puede tener fecha anterior al pago original." }
        require(supplierOpeningBalancePaymentReversalCount(paymentId) == 0) {
            "Este pago ya fue revertido."
        }
        val currentPaid = supplierOpeningBalancePaymentsTotal(original.supplierId)
        require(currentPaid >= original.amountCents) { "El saldo aplicado no permite revertir este pago." }
        insertSupplierOpeningBalancePayment(SupplierOpeningBalancePaymentEntity(
            id = UUID.randomUUID().toString(),
            supplierId = original.supplierId,
            amountCents = -original.amountCents,
            paidAt = reversedAt,
            note = "REVERSIÓN de pago ${original.id}: ${reason.trim()}",
            externalReference = "REVERSAL:${original.id}",
            paymentMethod = original.paymentMethod,
            reversalOfPaymentId = original.id
        ))
        if (originalMovement != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "supplier-opening-payment-reversal:" + original.id,
                bankAccountId = originalMovement.bankAccountId,
                movementType = "SUPPLIER_OPENING_PAYMENT_REVERSAL",
                referenceType = "SUPPLIER_OPENING_PAYMENT_REVERSAL",
                referenceId = original.id,
                amountCents = -originalMovement.amountCents,
                occurredAt = reversedAt, createdAt = reversedAt,
                reversalOfMovementId = originalMovement.id
            )
        )
        return true
    }

    /** Settles only the customer's recorded opening debt; it never changes a sale invoice. */
    @Transaction
    open suspend fun registerCustomerOpeningBalancePayment(
        customerId: String, amountCents: Long, paidAt: String, note: String,
        externalReference: String? = null, paymentMethod: String = "Efectivo",
        bankAccountId: String? = null
    ): PaymentValidation {
        require(paymentMethod in setOf("Efectivo", "Transferencia")) {
            "El método de cobro debe ser Efectivo o Transferencia."
        }
        require(if (paymentMethod == "Transferencia") !bankAccountId.isNullOrBlank() else bankAccountId == null) {
            "Selecciona la cuenta bancaria para el abono por transferencia."
        }
        val selectedBank = bankAccountId?.let { bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.") }
        require(selectedBank == null || selectedBank.active) { "La cuenta bancaria seleccionada está inactiva." }
        if (amountCents <= 0L) return PaymentValidation.InvalidAmount
        val customer = findCustomer(customerId) ?: return PaymentValidation.InvalidAmount
        if (selectedBank != null) requireBankCurrencyMatch(selectedBank, customer.currencyCode, "el abono al saldo inicial del cliente")
        if (!externalReference.isNullOrBlank()) {
            val existing = customerOpeningBalancePaymentByExternalReference(externalReference)
            if (existing != null) {
                require(existing.customerId == customerId &&
                    existing.amountCents == amountCents &&
                    existing.paidAt == paidAt &&
                    existing.note == note.trim() &&
                    existing.paymentMethod == paymentMethod &&
                    existing.reversalOfPaymentId == null
                ) { "La referencia del abono ya existe con datos diferentes o pertenece a otra operación." }
                require(customerOpeningBalancePaymentReversalCount(existing.id) == 0) {
                    "Este abono ya fue revertido y no puede repetirse."
                }
                val existingMovement = bankAccountMovementByReference(
                    "CUSTOMER_OPENING_PAYMENT", existing.id, "CUSTOMER_OPENING_PAYMENT"
                )
                require(
                    if (paymentMethod == "Transferencia") {
                        existingMovement != null &&
                            existingMovement.id == "customer-opening-payment:${existing.id}" &&
                            existingMovement.bankAccountId == bankAccountId &&
                            existingMovement.movementType == "CUSTOMER_OPENING_PAYMENT" &&
                            existingMovement.referenceType == "CUSTOMER_OPENING_PAYMENT" &&
                            existingMovement.referenceId == existing.id &&
                            existingMovement.amountCents == amountCents &&
                            existingMovement.occurredAt == paidAt &&
                            existingMovement.createdAt == paidAt &&
                            existingMovement.reversalOfMovementId == null
                    } else existingMovement == null
                ) { "El movimiento bancario del abono inicial no coincide exactamente con la operación original." }
                val paidNow = customerOpeningBalancePaymentsTotal(customerId)
                val remainingNow = customer.openingBalanceCents - paidNow
                require(remainingNow >= 0L) { "El saldo inicial del cliente presenta una inconsistencia." }
                return PaymentValidation.Accepted(
                    com.gestiopro.app.domain.PaymentResult(
                        Cents(paidNow), Cents(remainingNow)
                    )
                )
            }
        }
        requireOpenPeriod(paidAt, customer.currencyCode)
        val debtDate = (customer.openingBalanceAt ?: customer.createdAt).take(10)
        require(paidAt.take(10) >= debtDate) { "La fecha del abono no puede ser anterior al saldo inicial del cliente." }
        val alreadyPaid = customerOpeningBalancePaymentsTotal(customerId)
        val validation = applyPayment(
            total = Cents(customer.openingBalanceCents),
            alreadyPaid = Cents(alreadyPaid),
            amount = Cents(amountCents)
        )
        if (validation !is PaymentValidation.Accepted) return validation
        val openingReceiptId = UUID.randomUUID().toString()
        insertCustomerOpeningBalancePayment(CustomerOpeningBalancePaymentEntity(
            id = openingReceiptId, customerId = customerId,
            amountCents = amountCents, paidAt = paidAt, note = note.trim(),
            externalReference = externalReference, paymentMethod = paymentMethod
        ))
        if (bankAccountId != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "customer-opening-payment:" + openingReceiptId,
                bankAccountId = bankAccountId, movementType = "CUSTOMER_OPENING_PAYMENT",
                referenceType = "CUSTOMER_OPENING_PAYMENT", referenceId = openingReceiptId,
                amountCents = amountCents, occurredAt = paidAt, createdAt = paidAt
            )
        )
        return validation
    }

    /** Settles only the supplier's recorded opening debt; it never changes a purchase invoice. */
    @Transaction
    open suspend fun registerSupplierOpeningBalancePayment(
        supplierId: String, amountCents: Long, paidAt: String, note: String,
        externalReference: String? = null, paymentMethod: String = "Efectivo",
        bankAccountId: String? = null
    ): PaymentValidation {
        require(paymentMethod in setOf("Efectivo", "Transferencia")) {
            "El método de pago debe ser Efectivo o Transferencia."
        }
        require(if (paymentMethod == "Transferencia") !bankAccountId.isNullOrBlank() else bankAccountId == null) {
            "Selecciona la cuenta bancaria para el pago por transferencia."
        }
        val selectedBank = bankAccountId?.let { bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.") }
        require(selectedBank == null || selectedBank.active) { "La cuenta bancaria seleccionada está inactiva." }
        if (amountCents <= 0L) return PaymentValidation.InvalidAmount
        val supplier = findSupplier(supplierId) ?: return PaymentValidation.InvalidAmount
        if (selectedBank != null) requireBankCurrencyMatch(selectedBank, supplier.currencyCode, "el pago del saldo inicial del proveedor")
        if (!externalReference.isNullOrBlank()) {
            val existing = supplierOpeningBalancePaymentByExternalReference(externalReference)
            if (existing != null) {
                require(existing.supplierId == supplierId &&
                    existing.amountCents == amountCents &&
                    existing.paidAt == paidAt &&
                    existing.note == note.trim() &&
                    existing.paymentMethod == paymentMethod &&
                    existing.reversalOfPaymentId == null
                ) { "La referencia del pago ya existe con datos diferentes o pertenece a otra operación." }
                require(supplierOpeningBalancePaymentReversalCount(existing.id) == 0) {
                    "Este pago ya fue revertido y no puede repetirse."
                }
                val existingMovement = bankAccountMovementByReference(
                    "SUPPLIER_OPENING_PAYMENT", existing.id, "SUPPLIER_OPENING_PAYMENT"
                )
                require(
                    if (paymentMethod == "Transferencia") {
                        existingMovement != null &&
                            existingMovement.id == "supplier-opening-payment:${existing.id}" &&
                            existingMovement.bankAccountId == bankAccountId &&
                            existingMovement.movementType == "SUPPLIER_OPENING_PAYMENT" &&
                            existingMovement.referenceType == "SUPPLIER_OPENING_PAYMENT" &&
                            existingMovement.referenceId == existing.id &&
                            existingMovement.amountCents == -amountCents &&
                            existingMovement.occurredAt == paidAt &&
                            existingMovement.createdAt == paidAt &&
                            existingMovement.reversalOfMovementId == null
                    } else existingMovement == null
                ) { "El movimiento bancario del pago de saldo inicial no coincide exactamente con la operación original." }
                val paidNow = supplierOpeningBalancePaymentsTotal(supplierId)
                val remainingNow = supplier.openingBalanceCents - paidNow
                require(remainingNow >= 0L) { "El saldo inicial del proveedor presenta una inconsistencia." }
                return PaymentValidation.Accepted(
                    com.gestiopro.app.domain.PaymentResult(
                        Cents(paidNow), Cents(remainingNow)
                    )
                )
            }
        }
        requireOpenPeriod(paidAt, supplier.currencyCode)
        val debtDate = (supplier.openingBalanceAt ?: supplier.createdAt).take(10)
        require(paidAt.take(10) >= debtDate) { "La fecha del abono no puede ser anterior al saldo inicial del proveedor." }
        val alreadyPaid = supplierOpeningBalancePaymentsTotal(supplierId)
        val validation = applyPayment(
            total = Cents(supplier.openingBalanceCents),
            alreadyPaid = Cents(alreadyPaid),
            amount = Cents(amountCents)
        )
        if (validation !is PaymentValidation.Accepted) return validation
        val openingPaymentId = UUID.randomUUID().toString()
        insertSupplierOpeningBalancePayment(SupplierOpeningBalancePaymentEntity(
            id = openingPaymentId, supplierId = supplierId,
            amountCents = amountCents, paidAt = paidAt, note = note.trim(),
            externalReference = externalReference, paymentMethod = paymentMethod
        ))
        if (bankAccountId != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "supplier-opening-payment:" + openingPaymentId,
                bankAccountId = bankAccountId, movementType = "SUPPLIER_OPENING_PAYMENT",
                referenceType = "SUPPLIER_OPENING_PAYMENT", referenceId = openingPaymentId,
                amountCents = -amountCents, occurredAt = paidAt, createdAt = paidAt
            )
        )
        return validation
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPurchaseReturn(purchaseReturn: PurchaseReturnEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPurchaseReturnLines(lines: List<PurchaseReturnLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertStockMovements(movements: List<StockMovementEntity>)

    @Query("SELECT COUNT(*) FROM cash_opening_balances WHERE id = :operationId")
    abstract suspend fun cashOpeningBalanceOperationCount(operationId: String): Int

    @Query("SELECT * FROM cash_opening_balances WHERE id = :operationId LIMIT 1")
    abstract suspend fun cashOpeningBalanceById(operationId: String): CashOpeningBalanceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCashOpeningBalance(balance: CashOpeningBalanceEntity)

    @Query("SELECT * FROM cash_opening_balances WHERE businessDate = :businessDate ORDER BY createdAt DESC")
    abstract suspend fun cashOpeningBalancesForDate(businessDate: String): List<CashOpeningBalanceEntity>

    @Query("SELECT * FROM cash_opening_balances ORDER BY businessDate DESC, createdAt DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun cashOpeningBalancesPage(limit: Int, offset: Int): List<CashOpeningBalanceEntity>

    @Query("SELECT * FROM cash_opening_balances WHERE currencyCode = :currencyCode ORDER BY businessDate DESC, createdAt DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun cashOpeningBalancesPageForCurrency(currencyCode: String, limit: Int, offset: Int): List<CashOpeningBalanceEntity>

    @Query("SELECT * FROM cash_opening_balances WHERE currencyCode IS NULL ORDER BY businessDate DESC, createdAt DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun cashOpeningBalancesUnassignedPage(limit: Int, offset: Int): List<CashOpeningBalanceEntity>

    @Transaction
    open suspend fun recordCashOpeningBalance(balance: CashOpeningBalanceEntity) {
        val date = runCatching { java.time.LocalDate.parse(balance.businessDate) }.getOrNull()
            ?: throw IllegalArgumentException("La fecha del saldo inicial no es válida.")
        require(!date.isAfter(java.time.LocalDate.now())) { "No se puede registrar un saldo inicial futuro." }
        require(balance.amountCents >= 0L) { "El saldo inicial no puede ser negativo." }
        require(balance.createdAt.isNotBlank()) { "La fecha de registro es obligatoria." }
        require(balance.id.isNotBlank()) { "El identificador de la apertura de caja es obligatorio." }
        val normalized = balance.copy(note = balance.note.trim())
        val existing = cashOpeningBalanceById(balance.id)
        if (existing != null) {
            require(existing == normalized) {
                "La referencia de apertura de caja ya existe con datos diferentes."
            }
            return
        }
        requireOpenPeriod(balance.businessDate + "T00:00:00", balance.currencyCode)
        insertCashOpeningBalance(normalized)
    }

    @Query("SELECT COUNT(*) FROM bank_opening_balances WHERE id = :operationId")
    abstract suspend fun bankOpeningBalanceOperationCount(operationId: String): Int

    @Query("SELECT * FROM bank_opening_balances WHERE id = :operationId LIMIT 1")
    abstract suspend fun bankOpeningBalanceById(operationId: String): BankOpeningBalanceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertBankOpeningBalance(balance: BankOpeningBalanceEntity)

    @Query("SELECT * FROM bank_opening_balances WHERE businessDate = :businessDate ORDER BY createdAt DESC")
    abstract suspend fun bankOpeningBalancesForDate(businessDate: String): List<BankOpeningBalanceEntity>

    @Query("SELECT * FROM bank_opening_balances ORDER BY businessDate DESC, createdAt DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun bankOpeningBalancesPage(limit: Int, offset: Int): List<BankOpeningBalanceEntity>

    @Transaction
    open suspend fun recordBankOpeningBalance(balance: BankOpeningBalanceEntity) {
        val date = runCatching { java.time.LocalDate.parse(balance.businessDate) }.getOrNull()
            ?: throw IllegalArgumentException("La fecha del saldo inicial bancario no es válida.")
        require(!date.isAfter(java.time.LocalDate.now())) { "No se puede registrar un saldo bancario inicial futuro." }
        require(balance.amountCents >= 0L) { "El saldo inicial bancario no puede ser negativo." }
        require(balance.createdAt.isNotBlank()) { "La fecha de registro es obligatoria." }
        require(balance.id.isNotBlank()) { "El identificador de la apertura bancaria es obligatorio." }
        val normalized = balance.copy(note = balance.note.trim())
        val existing = bankOpeningBalanceById(balance.id)
        if (existing != null) {
            require(existing == normalized) {
                "La referencia de apertura bancaria ya existe con datos diferentes."
            }
            return
        }
        requireOpenPeriod(balance.businessDate + "T00:00:00")
        insertBankOpeningBalance(normalized)
    }

    @Query("SELECT COUNT(*) FROM expenses WHERE id = :operationId")
    abstract suspend fun expenseOperationCount(operationId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertExpense(expense: ExpenseEntity)

    @Query("UPDATE customers SET name = :name, document = :document, phone = :phone, address = :address WHERE id = :customerId")
    abstract suspend fun updateCustomerDetails(customerId: String, name: String, document: String?, phone: String, address: String): Int

    @Query("UPDATE customers SET openingBalanceCents = :amountCents, openingBalanceAt = :businessDate WHERE id = :customerId")
    abstract suspend fun updateCustomerOpeningBalance(customerId: String, amountCents: Long, businessDate: String?): Int

    @Transaction
    open suspend fun updateCustomerWithOpeningBalance(
        customerId: String, name: String, document: String?, phone: String, address: String,
        amountCents: Long, businessDate: String?
    ) {
        require(amountCents >= 0L) { "El saldo inicial no puede ser negativo." }
        require(amountCents == 0L || businessDate != null) { "Indica la fecha del saldo inicial del cliente." }
        val previous = findCustomer(customerId) ?: throw IllegalArgumentException("El cliente no existe.")
        if (previous.openingBalanceCents != amountCents || previous.openingBalanceAt != businessDate) {
            require(customerOpeningBalancePaymentCount(customerId) == 0) {
                "El saldo inicial ya tiene abonos registrados; no se puede modificar ni borrar para conservar el historial contable."
            }
            if (previous.openingBalanceCents > 0L) requireOpenPeriod(previous.openingBalanceAt ?: previous.createdAt, previous.currencyCode)
            businessDate?.let { date ->
                val parsedDate = parseBusinessDate(date)
                require(!parsedDate.isAfter(java.time.LocalDate.now())) { "La fecha del saldo inicial no puede estar en el futuro." }
                requireOpenPeriod(date, previous.currencyCode)
            }
        }
        val changed = updateCustomerDetails(customerId, name.trim(), document, phone.trim(), address.trim())
        check(changed == 1) { "No se encontró el cliente para actualizar." }
        check(updateCustomerOpeningBalance(customerId, amountCents, businessDate) == 1) {
            "No se pudo actualizar el saldo inicial del cliente."
        }
        if (previous.openingBalanceCents != amountCents || previous.openingBalanceAt != businessDate) {
            insertOpeningBalanceAdjustment(OpeningBalanceAdjustmentEntity(
                id = UUID.randomUUID().toString(),
                accountType = "CUSTOMER",
                accountId = customerId,
                previousAmountCents = previous.openingBalanceCents,
                newAmountCents = amountCents,
                previousBusinessDate = previous.openingBalanceAt,
                newBusinessDate = businessDate,
                reason = "Modificación del saldo inicial desde la ficha del cliente",
                changedAt = java.time.LocalDateTime.now().toString()
            ))
        }
    }

    @Query("UPDATE customers SET active = :active WHERE id = :customerId")
    abstract suspend fun setCustomerActive(customerId: String, active: Boolean): Int

    @Query("UPDATE suppliers SET name = :name, document = :document, phone = :phone, address = :address WHERE id = :supplierId")
    abstract suspend fun updateSupplierDetails(supplierId: String, name: String, document: String?, phone: String, address: String): Int

    @Query("UPDATE suppliers SET openingBalanceCents = :amountCents, openingBalanceAt = :businessDate WHERE id = :supplierId")
    abstract suspend fun updateSupplierOpeningBalance(supplierId: String, amountCents: Long, businessDate: String?): Int

    @Transaction
    open suspend fun updateSupplierWithOpeningBalance(
        supplierId: String, name: String, document: String?, phone: String, address: String,
        amountCents: Long, businessDate: String?
    ) {
        require(amountCents >= 0L) { "El saldo inicial no puede ser negativo." }
        require(amountCents == 0L || businessDate != null) { "Indica la fecha del saldo inicial del proveedor." }
        val previous = findSupplier(supplierId) ?: throw IllegalArgumentException("El proveedor no existe.")
        if (previous.openingBalanceCents != amountCents || previous.openingBalanceAt != businessDate) {
            require(supplierOpeningBalancePaymentCount(supplierId) == 0) {
                "El saldo inicial ya tiene abonos registrados; no se puede reemplazar ni borrar. Registra un ajuste auditado."
            }
            previous.openingBalanceAt?.let { requireOpenPeriod(it, previous.currencyCode) }
            businessDate?.let { date ->
                val parsedDate = parseBusinessDate(date)
                require(!parsedDate.isAfter(java.time.LocalDate.now())) { "La fecha del saldo inicial no puede estar en el futuro." }
                requireOpenPeriod(date, previous.currencyCode)
            }
        }
        val changed = updateSupplierDetails(supplierId, name.trim(), document, phone.trim(), address.trim())
        check(changed == 1) { "No se encontró el proveedor para actualizar." }
        check(updateSupplierOpeningBalance(supplierId, amountCents, businessDate) == 1) {
            "No se pudo actualizar el saldo inicial del proveedor."
        }
        if (previous.openingBalanceCents != amountCents || previous.openingBalanceAt != businessDate) {
            insertOpeningBalanceAdjustment(OpeningBalanceAdjustmentEntity(
                id = UUID.randomUUID().toString(),
                accountType = "SUPPLIER",
                accountId = supplierId,
                previousAmountCents = previous.openingBalanceCents,
                newAmountCents = amountCents,
                previousBusinessDate = previous.openingBalanceAt,
                newBusinessDate = businessDate,
                reason = "Modificación del saldo inicial desde la ficha del proveedor",
                changedAt = java.time.LocalDateTime.now().toString()
            ))
        }
    }

    @Query("UPDATE suppliers SET active = :active WHERE id = :supplierId")
    abstract suspend fun setSupplierActive(supplierId: String, active: Boolean): Int

    @Query("UPDATE products SET sku = :sku, name = :name, description = :description, costCents = :costCents, priceCents = :priceCents, costCurrencyCode = :costCurrencyCode, priceCurrencyCode = :priceCurrencyCode, leadTimeDays = :leadTimeDays, safetyStockDays = :safetyStockDays, updatedAt = :updatedAt WHERE id = :productId")
    abstract suspend fun updateProductRecord(
        productId: String, sku: String, name: String, description: String,
        costCents: Long, priceCents: Long, costCurrencyCode: String, priceCurrencyCode: String,
        leadTimeDays: Int, safetyStockDays: Int, updatedAt: String
    ): Int

    @Query("""
        SELECT
            (SELECT COUNT(*) FROM sale_lines WHERE productId = :productId) +
            (SELECT COUNT(*) FROM purchase_lines WHERE productId = :productId) +
            (SELECT COUNT(*) FROM production_batches WHERE productId = :productId) +
            (SELECT COUNT(*) FROM production_consumptions WHERE productId = :productId) +
            (SELECT COUNT(*) FROM stock_movements
             WHERE productId = :productId
               AND (costBeforeCents IS NOT NULL OR costAfterCents IS NOT NULL))
    """)
    abstract suspend fun productDocumentLineCount(productId: String): Int

    @Transaction
    open suspend fun updateProductDetails(
        productId: String,
        sku: String,
        name: String,
        description: String,
        costCents: Long,
        priceCents: Long,
        costCurrencyCode: String,
        priceCurrencyCode: String,
        leadTimeDays: Int,
        safetyStockDays: Int,
        updatedAt: String
    ): Int {
        require(sku.isNotBlank() && name.isNotBlank()) { "El código y el nombre son obligatorios." }
        require(costCents >= 0L && priceCents >= 0L) { "El costo y el precio no pueden ser negativos." }
        listOf(costCurrencyCode, priceCurrencyCode).forEach { currency ->
            val normalized = requireValidOperationCurrency(currency, "el costo/precio del producto")
            require(currency == normalized) { "Los códigos de moneda del producto deben estar normalizados en mayúsculas." }
        }
        require(leadTimeDays in 1..365) { "El plazo de entrega debe estar entre 1 y 365 días." }
        require(safetyStockDays in 0..365) { "Los días de seguridad deben estar entre 0 y 365." }
        val previous = findProduct(productId) ?: throw IllegalArgumentException("El producto no existe.")
        val hasFinancialHistory = productDocumentLineCount(productId) > 0
        require(!hasFinancialHistory || previous.costCurrencyCode == null || previous.costCurrencyCode == costCurrencyCode) {
            "No se puede cambiar la moneda de costo de un producto con historial de ventas, compras, producción o valoración de inventario."
        }
        require(!hasFinancialHistory || previous.priceCurrencyCode == null || previous.priceCurrencyCode == priceCurrencyCode) {
            "No se puede cambiar la moneda de precio de un producto con historial financiero o de producción."
        }
        if (previous.costCents != costCents || previous.costCurrencyCode != costCurrencyCode) {
            requireOpenPeriod(updatedAt, previous.costCurrencyCode)
            if (costCurrencyCode != previous.costCurrencyCode) requireOpenPeriod(updatedAt, costCurrencyCode)
        }
        val normalizedSku = sku.trim()
        val barcodeOwner = productIdForBarcode(normalizedSku)
        require(barcodeOwner == null || barcodeOwner == productId) {
            "El código de barras ya está asignado a otro producto."
        }
        val changed = updateProductRecord(
            productId, normalizedSku, name.trim(), description.trim(),
            costCents, priceCents, costCurrencyCode, priceCurrencyCode,
            leadTimeDays, safetyStockDays, updatedAt
        )
        check(changed == 1) { "No se pudo actualizar el producto." }
        if (barcodeOwner == null) {
            insertProductBarcode(ProductBarcodeEntity(normalizedSku, productId, updatedAt))
        }
        if (previous.costCents != costCents) {
            insertStockMovements(listOf(StockMovementEntity(
                id = UUID.randomUUID().toString(),
                productId = productId,
                movementType = "COST_ADJUSTMENT",
                direction = "NONE",
                quantityMilliUnits = 0L,
                balanceBeforeMilliUnits = previous.stockMilliUnits,
                balanceAfterMilliUnits = previous.stockMilliUnits,
                reference = "Ajuste manual del costo promedio",
                sourceId = null,
                createdAt = updatedAt,
                costBeforeCents = previous.costCents,
                costAfterCents = costCents,
                costCurrencyCode = if (previous.costCurrencyCode == costCurrencyCode) costCurrencyCode else null
            )))
        }
        return changed
    }

    @Query("UPDATE products SET active = :active, updatedAt = :updatedAt WHERE id = :productId")
    abstract suspend fun setProductActive(productId: String, active: Boolean, updatedAt: String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPeriodClosing(closing: PeriodClosingEntity)

    @Query("SELECT * FROM period_closings WHERE month = :month AND currencyCode = :currencyCode LIMIT 1")
    abstract suspend fun periodClosingForMonth(month: String, currencyCode: String): PeriodClosingEntity?

    @Query("SELECT * FROM period_closings WHERE month = :month AND currencyCode IS NULL LIMIT 1")
    abstract suspend fun unknownCurrencyPeriodClosingForMonth(month: String): PeriodClosingEntity?

    open suspend fun periodClosingForMonth(month: String): PeriodClosingEntity? =
        periodClosingForMonth(month, "DOP")

    @Query("SELECT * FROM period_closings ORDER BY month DESC")
    abstract suspend fun allPeriodClosings(): List<PeriodClosingEntity>

    @Query("SELECT COUNT(*) FROM period_closings WHERE month = substr(:date, 1, 7)")
    abstract suspend fun closedPeriodCountForDate(date: String): Int

    @Query("""
        SELECT COUNT(*) FROM period_closings
        WHERE month = substr(:date, 1, 7)
          AND (currencyCode = :currencyCode OR currencyCode IS NULL)
    """)
    abstract suspend fun closedPeriodCountForDateAndCurrency(date: String, currencyCode: String): Int

    private fun parseBusinessDate(date: String): java.time.LocalDate =
        runCatching { java.time.LocalDateTime.parse(date).toLocalDate() }
            .recoverCatching { java.time.LocalDate.parse(date) }
            .getOrElse {
                throw IllegalArgumentException("La fecha debe tener un formato válido (AAAA-MM-DD).")
            }

    private fun requireCreditDueDate(dueAt: String?, createdAt: String, balanceCents: Long, operation: String) {
        if (balanceCents <= 0L) return
        val dueDate = dueAt?.let { runCatching { parseBusinessDate(it) }.getOrNull() }
            ?: throw IllegalArgumentException("Indica la fecha de vencimiento de la $operation a crédito.")
        val operationDate = parseBusinessDate(createdAt)
        require(!dueDate.isBefore(operationDate)) {
            "La fecha de vencimiento de la $operation no puede ser anterior a la fecha de registro."
        }
    }

    private suspend fun requireOpenPeriod(date: String) {
        val localDate = parseBusinessDate(date)
        require(closedPeriodCountForDate(localDate.toString()) == 0) {
            "Este período ya fue cerrado. No se permiten movimientos retroactivos."
        }
    }

    /**
     * A verified currency is blocked only by its own closing or by a historical
     * closing whose currency is still unknown. A NULL currency is never assigned
     * to DOP/USD by inference; unknown-currency operations retain the global lock.
     */
    private suspend fun requireOpenPeriod(date: String, currencyCode: String?) {
        val normalizedCurrency = currencyCode?.trim()?.uppercase(java.util.Locale.ROOT)
        if (normalizedCurrency.isNullOrBlank()) {
            requireOpenPeriod(date)
            return
        }
        val localDate = parseBusinessDate(date)
        require(closedPeriodCountForDateAndCurrency(localDate.toString(), normalizedCurrency) == 0) {
            "El período ya fue cerrado en $normalizedCurrency o conserva un cierre histórico sin moneda verificada."
        }
    }

    @Query("""
        WITH
          sales_currency AS (SELECT * FROM sales WHERE currencyCode = :currencyCode),
          purchases_currency AS (SELECT * FROM purchases WHERE currencyCode = :currencyCode),
          expenses_currency AS (SELECT * FROM expenses WHERE currencyCode = :currencyCode),
          service_charges_currency AS (SELECT * FROM service_charges WHERE currencyCode = :currencyCode),
          customers_currency AS (SELECT * FROM customers WHERE currencyCode = :currencyCode),
          suppliers_currency AS (SELECT * FROM suppliers WHERE currencyCode = :currencyCode),
          sales_returns_currency AS (SELECT sr.* FROM sales_returns sr INNER JOIN sales_currency s ON s.id = sr.saleId),
          purchase_returns_currency AS (SELECT pr.* FROM purchase_returns pr INNER JOIN purchases_currency p ON p.id = pr.purchaseId),
          payments_currency AS (SELECT pay.* FROM payments pay INNER JOIN sales_currency s ON s.id = pay.saleId),
          supplier_payments_currency AS (SELECT pay.* FROM supplier_payments pay INNER JOIN purchases_currency p ON p.id = pay.purchaseId),
          customer_opening_balance_payments_currency AS (
            SELECT pay.* FROM customer_opening_balance_payments pay
            INNER JOIN customers_currency c ON c.id = pay.customerId
          ),
          supplier_opening_balance_payments_currency AS (
            SELECT pay.* FROM supplier_opening_balance_payments pay
            INNER JOIN suppliers_currency s ON s.id = pay.supplierId
          ),
          service_payments_currency AS (
            SELECT pay.* FROM service_payments pay
            INNER JOIN service_charges_currency sc ON sc.id = pay.chargeId
          ),
          stock_movements_currency AS (
            SELECT sm.* FROM stock_movements sm
            WHERE sm.sourceId IN (SELECT id FROM sales_currency UNION SELECT id FROM purchases_currency)
          ),
          cash_opening_balances_currency AS (SELECT * FROM cash_opening_balances WHERE currencyCode = :currencyCode),
          cash_bank_transfers_currency AS (
            SELECT transfer.* FROM cash_bank_transfers transfer
            WHERE CASE transfer.direction
              WHEN 'CASH_TO_BANK' THEN
                (SELECT currency FROM bank_accounts WHERE id = transfer.destinationBankAccountId)
              WHEN 'BANK_TO_CASH' THEN
                (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
              WHEN 'BANK_TO_BANK' THEN
                CASE
                  WHEN (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
                     = (SELECT currency FROM bank_accounts WHERE id = transfer.destinationBankAccountId)
                  THEN (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
                  ELSE NULL
                END
              ELSE NULL
            END = :currencyCode
          )
        SELECT
          COALESCE((SELECT SUM(s.subtotalCents - s.discountCents) FROM sales_currency s
            WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
              AND (s.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements_currency sm2
                WHERE sm2.sourceId = s.id AND sm2.movementType = 'SALE_CANCEL'))
), 0)
          - COALESCE((SELECT SUM((sl.quantityMilliUnits / 1000) * sl.unitCostCents + (sl.quantityMilliUnits % 1000) * (sl.unitCostCents / 1000) + ((sl.quantityMilliUnits % 1000) * (sl.unitCostCents % 1000) + 500) / 1000) FROM sale_lines sl
            INNER JOIN sales_currency s ON s.id = sl.saleId
            WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
              AND (s.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements_currency sm2
                WHERE sm2.sourceId = s.id AND sm2.movementType = 'SALE_CANCEL'))), 0)
          - COALESCE((SELECT SUM((ssl.quantityMilliUnits / 1000) * ssl.unitCostCents + (ssl.quantityMilliUnits % 1000) * (ssl.unitCostCents / 1000) + ((ssl.quantityMilliUnits % 1000) * (ssl.unitCostCents % 1000) + 500) / 1000)
            FROM sale_service_lines ssl INNER JOIN sales_currency s ON s.id = ssl.saleId
            WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
              AND ssl.unitCostCents IS NOT NULL
              AND (s.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements_currency sm2
                WHERE sm2.sourceId = s.id AND sm2.movementType = 'SALE_CANCEL'))), 0)
          + COALESCE((SELECT SUM(sc.amountCents - COALESCE(sc.costCents, 0))
            FROM service_charges_currency sc
            WHERE sc.performedAt >= :startInclusive AND sc.performedAt < :endExclusive
              AND sc.status != 'voided'
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)), 0)
          - COALESCE((SELECT SUM(sr.amountCents) FROM sales_returns_currency sr
            WHERE sr.createdAt >= :startInclusive AND sr.createdAt < :endExclusive), 0)
          + COALESCE((SELECT SUM(CASE WHEN srl.condition = 'restock' THEN srl.costCents ELSE 0 END) FROM sale_return_lines srl
            INNER JOIN sales_returns_currency sr ON sr.id = srl.returnId
            WHERE sr.createdAt >= :startInclusive AND sr.createdAt < :endExclusive), 0)
          - COALESCE((SELECT SUM(s.subtotalCents - s.discountCents)
              FROM (SELECT sourceId, MIN(createdAt) AS createdAt FROM stock_movements_currency
                WHERE movementType = 'SALE_CANCEL' GROUP BY sourceId) sm
              INNER JOIN sales_currency s ON s.id = sm.sourceId
              WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive), 0)
          + COALESCE((SELECT SUM((sl.quantityMilliUnits / 1000) * sl.unitCostCents + (sl.quantityMilliUnits % 1000) * (sl.unitCostCents / 1000) + ((sl.quantityMilliUnits % 1000) * (sl.unitCostCents % 1000) + 500) / 1000)
              FROM (SELECT sourceId, MIN(createdAt) AS createdAt FROM stock_movements_currency
                WHERE movementType = 'SALE_CANCEL' GROUP BY sourceId) sm
              INNER JOIN sale_lines sl ON sl.saleId = sm.sourceId
              WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive), 0)
          + COALESCE((SELECT SUM((ssl.quantityMilliUnits / 1000) * ssl.unitCostCents + (ssl.quantityMilliUnits % 1000) * (ssl.unitCostCents / 1000) + ((ssl.quantityMilliUnits % 1000) * (ssl.unitCostCents % 1000) + 500) / 1000)
              FROM (SELECT sourceId, MIN(createdAt) AS createdAt FROM stock_movements_currency
                WHERE movementType = 'SALE_CANCEL' GROUP BY sourceId) sm
              INNER JOIN sale_service_lines ssl ON ssl.saleId = sm.sourceId
              WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive
                AND ssl.unitCostCents IS NOT NULL), 0)
          AS grossProfitCents,
          CASE WHEN
            EXISTS(SELECT 1 FROM sale_lines sl INNER JOIN sales_currency s ON s.id = sl.saleId
              WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
  
                AND sl.costSnapshotKnown = 0)
            OR EXISTS(SELECT 1 FROM sale_return_lines srl
              INNER JOIN sales_returns_currency sr ON sr.id = srl.returnId
              INNER JOIN sale_lines sl ON sl.id = srl.saleLineId
              WHERE sr.createdAt >= :startInclusive AND sr.createdAt < :endExclusive
                AND srl.condition = 'restock' AND sl.costSnapshotKnown = 0)
            OR EXISTS(SELECT 1 FROM sale_service_lines ssl
              INNER JOIN sales_currency s ON s.id = ssl.saleId
              WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
                AND ssl.unitCostCents IS NULL)
            OR EXISTS(SELECT 1 FROM service_charges_currency sc
              WHERE sc.performedAt >= :startInclusive AND sc.performedAt < :endExclusive
                AND sc.status != 'voided' AND sc.costCents IS NULL
                AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id))
            OR EXISTS(SELECT 1 FROM stock_movements_currency sm
              INNER JOIN sale_lines sl ON sl.saleId = sm.sourceId
              WHERE sm.movementType = 'SALE_CANCEL'
                AND sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive
                AND sl.costSnapshotKnown = 0)
          THEN 0 ELSE 1 END AS profitReliable
    """)
    abstract suspend fun periodProfit(startInclusive: String, endExclusive: String, currencyCode: String): PeriodProfit

    open suspend fun periodProfit(startInclusive: String, endExclusive: String): PeriodProfit = periodProfit(startInclusive, endExclusive, "DOP")

    /**
     * Counts verified entries for the selected currency and separately reports
     * unverified records that remain excluded from every currency-specific total.
     * It includes period flows, outstanding balances, inventory cost/price
     * snapshots, the latest cash opening per currency, and internal transfers.
     */
    @Query("""
        WITH currency_entries(currencyCode) AS (
          SELECT currencyCode FROM sales
            WHERE createdAt < :endExclusive
              AND (createdAt >= :startInclusive OR balanceCents > 0)
              AND (status != 'cancelled' OR EXISTS (
                SELECT 1 FROM stock_movements sm WHERE sm.sourceId = sales.id AND sm.movementType = 'SALE_CANCEL'))
          UNION ALL SELECT s.currencyCode FROM payments pay
            INNER JOIN sales s ON s.id = pay.saleId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive
          UNION ALL SELECT s.currencyCode FROM sales_returns sr
            INNER JOIN sales s ON s.id = sr.saleId
            WHERE (sr.createdAt >= :startInclusive AND sr.createdAt < :endExclusive)
               OR (sr.refundCompletedAt >= :startInclusive AND sr.refundCompletedAt < :endExclusive)
          UNION ALL SELECT currencyCode FROM purchases
            WHERE createdAt < :endExclusive
              AND (createdAt >= :startInclusive OR balanceCents > 0)
              AND (status != 'cancelled' OR EXISTS (
                SELECT 1 FROM stock_movements sm WHERE sm.sourceId = purchases.id AND sm.movementType = 'PURCHASE_CANCEL'))
          UNION ALL SELECT p.currencyCode FROM supplier_payments pay
            INNER JOIN purchases p ON p.id = pay.purchaseId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive
          UNION ALL SELECT p.currencyCode FROM purchase_returns pr
            INNER JOIN purchases p ON p.id = pr.purchaseId
            WHERE (pr.createdAt >= :startInclusive AND pr.createdAt < :endExclusive)
               OR (pr.refundCompletedAt >= :startInclusive AND pr.refundCompletedAt < :endExclusive)
          UNION ALL SELECT currencyCode FROM expenses
            WHERE (occurredAt >= :startInclusive AND occurredAt < :endExclusive)
               OR (voidedAt >= :startInclusive AND voidedAt < :endExclusive)
          UNION ALL SELECT sc.currencyCode FROM service_charges sc
            WHERE sc.performedAt < :endExclusive
              AND (sc.performedAt >= :startInclusive OR sc.status IN ('open', 'partially_paid'))
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
          UNION ALL SELECT sc.currencyCode FROM service_payments pay
            INNER JOIN service_charges sc ON sc.id = pay.chargeId
            WHERE ((pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive)
               OR (pay.reversedAt >= :startInclusive AND pay.reversedAt < :endExclusive))
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
          UNION ALL SELECT currencyCode FROM customers
            WHERE openingBalanceCents > 0 AND COALESCE(openingBalanceAt || 'T00:00:00', createdAt) < :endExclusive
          UNION ALL SELECT c.currencyCode FROM customer_opening_balance_payments pay
            INNER JOIN customers c ON c.id = pay.customerId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive
          UNION ALL SELECT currencyCode FROM suppliers
            WHERE openingBalanceCents > 0 AND COALESCE(openingBalanceAt || 'T00:00:00', createdAt) < :endExclusive
          UNION ALL SELECT s.currencyCode FROM supplier_opening_balance_payments pay
            INNER JOIN suppliers s ON s.id = pay.supplierId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive
          UNION ALL SELECT pr.costCurrencyCode FROM products pr
            INNER JOIN sale_lines sl ON sl.productId = pr.id
            INNER JOIN sales s ON s.id = sl.saleId
            WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
          UNION ALL SELECT pr.priceCurrencyCode FROM products pr
            INNER JOIN sale_lines sl ON sl.productId = pr.id
            INNER JOIN sales s ON s.id = sl.saleId
            WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
          UNION ALL SELECT pr.costCurrencyCode FROM products pr
            INNER JOIN purchase_lines pl ON pl.productId = pr.id
            INNER JOIN purchases p ON p.id = pl.purchaseId
            WHERE p.createdAt >= :startInclusive AND p.createdAt < :endExclusive
          UNION ALL SELECT costCurrencyCode FROM production_batches
            WHERE createdAt >= :startInclusive AND createdAt < :endExclusive
          UNION ALL SELECT pc.costCurrencyCode FROM production_consumptions pc
            INNER JOIN production_batches pb ON pb.id = pc.batchId
            WHERE pb.createdAt >= :startInclusive AND pb.createdAt < :endExclusive
          UNION ALL SELECT sm.costCurrencyCode FROM stock_movements sm
            WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive
              AND (sm.costBeforeCents IS NOT NULL OR sm.costAfterCents IS NOT NULL)
          UNION ALL SELECT cob.currencyCode FROM cash_opening_balances cob
            WHERE cob.businessDate < :endExclusive
              AND NOT EXISTS (
                SELECT 1 FROM cash_opening_balances newer
                WHERE newer.currencyCode IS cob.currencyCode
                  AND newer.businessDate < :endExclusive
                  AND (
                    newer.businessDate > cob.businessDate
                    OR (newer.businessDate = cob.businessDate AND newer.createdAt > cob.createdAt)
                    OR (newer.businessDate = cob.businessDate AND newer.createdAt = cob.createdAt AND newer.id > cob.id)
                  )
              )
          UNION ALL SELECT destination.currency FROM cash_bank_transfers transfer
            LEFT JOIN bank_accounts destination ON destination.id = transfer.destinationBankAccountId
            WHERE transfer.occurredAt >= :startInclusive AND transfer.occurredAt < :endExclusive
              AND transfer.direction IN ('CASH_TO_BANK', 'BANK_TO_BANK')
          UNION ALL SELECT source.currency FROM cash_bank_transfers transfer
            LEFT JOIN bank_accounts source ON source.id = transfer.sourceBankAccountId
            WHERE transfer.occurredAt >= :startInclusive AND transfer.occurredAt < :endExclusive
              AND transfer.direction IN ('BANK_TO_CASH', 'BANK_TO_BANK')
          UNION ALL SELECT NULL FROM cash_bank_transfers transfer
            INNER JOIN bank_accounts source ON source.id = transfer.sourceBankAccountId
            INNER JOIN bank_accounts destination ON destination.id = transfer.destinationBankAccountId
            WHERE transfer.occurredAt >= :startInclusive AND transfer.occurredAt < :endExclusive
              AND transfer.direction = 'BANK_TO_BANK'
              AND source.currency != destination.currency
          UNION ALL SELECT NULL FROM cash_bank_transfers transfer
            WHERE transfer.occurredAt >= :startInclusive AND transfer.occurredAt < :endExclusive
              AND (
                transfer.direction NOT IN ('CASH_TO_BANK', 'BANK_TO_CASH', 'BANK_TO_BANK')
                OR (transfer.direction = 'CASH_TO_BANK' AND transfer.destinationBankAccountId IS NULL)
                OR (transfer.direction = 'BANK_TO_CASH' AND transfer.sourceBankAccountId IS NULL)
                OR (transfer.direction = 'BANK_TO_BANK' AND (transfer.sourceBankAccountId IS NULL OR transfer.destinationBankAccountId IS NULL))
              )
        )
        SELECT COUNT(DISTINCT NULLIF(TRIM(currencyCode), '')) AS knownCurrencyCount,
               COALESCE(SUM(CASE WHEN currencyCode IS NULL OR TRIM(currencyCode) = '' THEN 1 ELSE 0 END), 0) AS unknownEntries,
               MIN(NULLIF(TRIM(currencyCode), '')) AS currencyCode
        FROM currency_entries
        WHERE NULLIF(TRIM(currencyCode), '') = :currencyCode
           OR currencyCode IS NULL OR TRIM(currencyCode) = ''
    """)
    abstract suspend fun periodCurrencyStatus(
        startInclusive: String,
        endExclusive: String,
        currencyCode: String
    ): PeriodCurrencyStatus

    open suspend fun periodCurrencyStatus(startInclusive: String, endExclusive: String): PeriodCurrencyStatus =
        periodCurrencyStatus(startInclusive, endExclusive, "DOP")

    @Transaction
    open suspend fun closePeriod(month: String, currencyCode: String, closedAt: String): PeriodClosingEntity {
        require(month.matches(Regex("\\d{4}-\\d{2}"))) { "El período debe tener formato AAAA-MM." }
        require(month < java.time.LocalDate.now().toString().take(7)) {
            "Solo se puede cerrar un mes que ya haya terminado."
        }
        require(currencyCode.matches(Regex("[A-Z]{3}")) && java.util.Currency.getAvailableCurrencies().any { it.currencyCode == currencyCode }) {
            "Selecciona un código de moneda ISO 4217 válido."
        }
        require(periodClosingForMonth(month, currencyCode) == null) { "Este período ya fue cerrado en $currencyCode." }
        require(unknownCurrencyPeriodClosingForMonth(month) == null) {
            "Existe un cierre histórico de $month cuya moneda no fue verificada. Se conservará sin asignarle DOP ni USD y no se creará otro cierre para ese mes."
        }
        val closingDate = parseBusinessDate(closedAt)
        val firstDayAfterClosingMonth = java.time.LocalDate.parse("$month-01").plusMonths(1)
        require(!closingDate.isBefore(firstDayAfterClosingMonth)) {
            "La fecha del cierre debe ser posterior al último día del período."
        }
        require(!closingDate.isAfter(java.time.LocalDate.now())) {
            "La fecha del cierre no puede estar en el futuro."
        }
        val start = "$month-01"
        val end = java.time.LocalDate.parse(start).plusMonths(1).toString()
        val currencyStatus = periodCurrencyStatus(start, end, currencyCode)
        require(currencyStatus.knownCurrencyCount <= 1) {
            "No se puede cerrar $month: el conjunto de importes verificados de $currencyCode contiene más de una moneda. Los registros sin moneda verificada permanecen excluidos y no se asignan automáticamente."
        }
        val closingCurrencyCode = currencyCode
        require(closingCurrencyCode == null || (
            closingCurrencyCode !in setOf("XXX", "XTS", "ZZZ") &&
                java.util.Currency.getAvailableCurrencies().any { it.currencyCode == closingCurrencyCode }
        )) {
            "No se puede cerrar $month porque el código de moneda no es ISO 4217 válido."
        }
        val totals = periodReport(start, end, currencyCode)
        val profit = periodProfit(start, end, currencyCode)
        val closing = PeriodClosingEntity(
            id = UUID.randomUUID().toString(),
            month = month,
            salesTotalCents = totals.salesCents,
            collectionsCents = totals.collectionsCents,
            receivablesCents = totals.receivablesCents,
            purchasesTotalCents = totals.purchasesCents,
            supplierPaymentsCents = totals.supplierPaymentsCents,
            payablesCents = totals.payablesCents,
            grossProfitCents = profit.grossProfitCents,
            expensesTotalCents = totals.expensesCents,
            refundsTotalCents = totals.refundsCents,
            // A cash closing must use cash-only ledger totals. Transfers and cards
            // remain in the financial report but must never inflate/deflate physical cash.
            netCashFlowCents = calculateNetCashFlowCents(
                totals.cashCollectionsCents, totals.cashRefundsCents,
                totals.cashSupplierPaymentsCents, totals.cashExpensesCents,
                totals.cashSupplierRefundsCents
            ),
            closedAt = closedAt,
            profitReliable = profit.profitReliable,
            supplierRefundsCents = totals.supplierRefundsCents,
            currencyCode = closingCurrencyCode
        )
        insertPeriodClosing(closing)
        return closing
    }

    open suspend fun closePeriod(month: String, closedAt: String): PeriodClosingEntity =
        closePeriod(month, "DOP", closedAt)

    @Query("SELECT * FROM expenses WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive AND voidedAt IS NULL ORDER BY occurredAt DESC")
    abstract suspend fun expensesBetween(startInclusive: String, endExclusive: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive AND voidedAt IS NOT NULL ORDER BY voidedAt DESC")
    abstract suspend fun voidedExpensesBetween(startInclusive: String, endExclusive: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :expenseId LIMIT 1")
    abstract suspend fun expenseById(expenseId: String): ExpenseEntity?

    @Query("UPDATE expenses SET voidedAt = :voidedAt, voidReason = :reason WHERE id = :expenseId AND voidedAt IS NULL")
    abstract suspend fun markExpenseVoided(expenseId: String, voidedAt: String, reason: String): Int

    @Query("""
        SELECT
          COALESCE((SELECT SUM(amountCents) FROM expenses
            WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive), 0)
          - COALESCE((SELECT SUM(amountCents) FROM expenses
            WHERE voidedAt >= :startInclusive AND voidedAt < :endExclusive), 0)
    """)
    abstract suspend fun expensesTotalBetween(startInclusive: String, endExclusive: String): Long

    @Query("""
        SELECT month, currencyCode, SUM(amountCents) AS totalCents FROM (
            SELECT substr(s.createdAt, 1, 7) AS month, (s.subtotalCents - s.discountCents + s.deliveryCents) AS amountCents, s.currencyCode AS currencyCode
            FROM sales s
            WHERE s.status != 'cancelled' OR EXISTS (
                SELECT 1 FROM stock_movements sm WHERE sm.sourceId = s.id
                  AND sm.movementType = 'SALE_CANCEL'
            )
            UNION ALL
            SELECT substr(sr.createdAt, 1, 7) AS month, -sr.amountCents AS amountCents, s.currencyCode AS currencyCode
            FROM sales_returns sr INNER JOIN sales s ON s.id = sr.saleId
            UNION ALL
            SELECT substr(sc.performedAt, 1, 7) AS month, sc.amountCents, sc.currencyCode
            FROM service_charges sc
            WHERE sc.status != 'voided'
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
            UNION ALL
            SELECT substr(sm.createdAt, 1, 7), -(s.subtotalCents - s.discountCents + s.deliveryCents), s.currencyCode
            FROM (SELECT sourceId, MIN(createdAt) AS createdAt FROM stock_movements
                WHERE movementType = 'SALE_CANCEL' GROUP BY sourceId) sm
            INNER JOIN sales s ON s.id = sm.sourceId
            WHERE 1 = 1
        ) GROUP BY month, currencyCode ORDER BY month ASC, currencyCode ASC
    """)
    abstract suspend fun monthlySalesTotals(): List<MonthlyAmount>

    @Query("""
        SELECT month, currencyCode, SUM(amountCents) AS totalCents FROM (
            SELECT substr(occurredAt, 1, 7) AS month, amountCents, currencyCode
            FROM expenses
            UNION ALL
            SELECT substr(voidedAt, 1, 7) AS month, -amountCents, currencyCode
            FROM expenses WHERE voidedAt IS NOT NULL
        ) GROUP BY month, currencyCode ORDER BY month ASC, currencyCode ASC
    """)
    abstract suspend fun monthlyExpenseTotals(): List<MonthlyAmount>

    @Query("""
        SELECT month, currencyCode, SUM(amountCents) AS totalCents FROM (
            SELECT substr(p.createdAt, 1, 7) AS month, (p.subtotalCents - p.discountCents) AS amountCents, p.currencyCode AS currencyCode
            FROM purchases p
            WHERE p.status != 'cancelled' OR EXISTS (
                SELECT 1 FROM stock_movements sm WHERE sm.sourceId = p.id
                  AND sm.movementType = 'PURCHASE_CANCEL'
            )
            UNION ALL
            SELECT substr(pr.createdAt, 1, 7) AS month, -pr.amountCents AS amountCents, p.currencyCode AS currencyCode
            FROM purchase_returns pr INNER JOIN purchases p ON p.id = pr.purchaseId
            WHERE pr.amountCents > 0
              AND pr.settlement IN ('credit', 'refund')
            UNION ALL
            SELECT substr(sm.createdAt, 1, 7), -(p.subtotalCents - p.discountCents), p.currencyCode
            FROM (SELECT sourceId, MIN(createdAt) AS createdAt FROM stock_movements
                WHERE movementType = 'PURCHASE_CANCEL' GROUP BY sourceId) sm
            INNER JOIN purchases p ON p.id = sm.sourceId
            WHERE 1 = 1
        ) GROUP BY month, currencyCode ORDER BY month ASC, currencyCode ASC
    """)
    abstract suspend fun monthlyPurchaseTotals(): List<MonthlyAmount>

    @Transaction
    open suspend fun voidExpense(expenseId: String, reason: String, voidedAt: String) {
        require(reason.trim().length >= 3) { "Explica el motivo de la anulación." }
        val expense = expenseById(expenseId) ?: throw IllegalArgumentException("El gasto no existe.")
        requireOpenPeriod(voidedAt, expense.currencyCode)
        require(expense.voidedAt == null) { "El gasto ya fue anulado." }
        val originalDate = parseBusinessDate(expense.occurredAt)
        val reversalDate = parseBusinessDate(voidedAt)
        require(!reversalDate.isBefore(originalDate)) {
            "La fecha de anulación no puede ser anterior a la fecha del gasto."
        }
        check(markExpenseVoided(expenseId, voidedAt, reason.trim()) == 1) {
            "No se pudo anular el gasto."
        }
        // Resolve by the deterministic ID first: a damaged reference must not
        // silently turn a bank-paid expense into an unassigned legacy expense.
        val bankMovement = verifiedOriginalPaymentBankMovement(
            expense.paymentMethod, "expense:$expenseId", "EXPENSE", expenseId, "EXPENSE"
        )
        if (bankMovement != null) {
            require(bankMovement.amountCents == -expense.amountCents) {
                "El movimiento bancario original no coincide con el importe del gasto."
            }
            requireBankCurrencyMatch(
                bankAccountById(bankMovement.bankAccountId)
                    ?: throw IllegalArgumentException("La cuenta bancaria del gasto original ya no existe."),
                expense.currencyCode,
                "la anulación del gasto"
            )
            recordBankAccountMovement(
                BankAccountMovementEntity(
                    id = "expense-reversal:$expenseId",
                    bankAccountId = bankMovement.bankAccountId,
                    movementType = "EXPENSE_REVERSAL",
                    referenceType = "EXPENSE_REVERSAL",
                    referenceId = expenseId,
                    amountCents = -bankMovement.amountCents,
                    occurredAt = voidedAt,
                    createdAt = voidedAt,
                    reversalOfMovementId = bankMovement.id
                )
            )
        }
    }

    @Transaction
    open suspend fun recordExpense(expense: ExpenseEntity, bankAccountId: String? = null) {
        require(expense.category.isNotBlank()) { "Selecciona una categoría para el gasto." }
        require(expense.description.isNotBlank()) { "Describe el gasto." }
        require(expense.amountCents > 0L) { "El gasto debe ser mayor que cero." }
        require(expense.paymentMethod in setOf("Efectivo", "Transferencia")) {
            "Selecciona un método de pago válido para el gasto."
        }
        require(expense.id.isNotBlank()) { "El identificador del gasto es obligatorio." }
        require(expense.occurredAt.isNotBlank() && expense.createdAt.isNotBlank())
        val normalized = expense.copy(
            category = expense.category.trim(),
            description = expense.description.trim(),
            paymentMethod = expense.paymentMethod.trim(),
            note = expense.note.trim()
        )
        val retryBankAccount = bankAccountId?.let {
            bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria seleccionada no existe.")
        }
        if (retryBankAccount != null) requireBankCurrencyMatch(retryBankAccount, normalized.currencyCode, "el gasto")
        val existing = expenseById(expense.id)
        if (existing != null) {
            require(existing == normalized) {
                "La referencia del gasto ya existe con datos diferentes."
            }
            val recordedMovement = bankAccountMovementByReference("EXPENSE", expense.id, "EXPENSE")
            val isTransfer = normalized.paymentMethod == "Transferencia"
            require(if (isTransfer) !bankAccountId.isNullOrBlank() else bankAccountId == null) {
                "El método de pago del gasto no coincide con la cuenta bancaria seleccionada."
            }
            require(
                if (!isTransfer) recordedMovement == null
                else recordedMovement != null &&
                    recordedMovement.id == "expense:${normalized.id}" &&
                    recordedMovement.bankAccountId == bankAccountId &&
                    recordedMovement.movementType == "EXPENSE" &&
                    recordedMovement.referenceType == "EXPENSE" &&
                    recordedMovement.referenceId == normalized.id &&
                    recordedMovement.amountCents == -normalized.amountCents &&
                    recordedMovement.occurredAt == normalized.occurredAt &&
                    recordedMovement.createdAt == normalized.createdAt &&
                    recordedMovement.reversalOfMovementId == null
            ) {
                "El movimiento bancario del gasto no coincide exactamente con el registro original."
            }
            return
        }
        requireOpenPeriod(expense.occurredAt, normalized.currencyCode)
        if (normalized.paymentMethod == "Transferencia") {
            require(!bankAccountId.isNullOrBlank()) {
                "Selecciona la cuenta bancaria desde la que se pagó el gasto."
            }
        } else {
            require(bankAccountId == null) {
                "Solo los gastos pagados por transferencia deben asociarse a una cuenta bancaria."
            }
        }
        if (bankAccountId != null) {
            val account = bankAccountById(bankAccountId)
                ?: throw IllegalArgumentException("La cuenta bancaria seleccionada no existe.")
            require(account.active) { "No se pueden registrar gastos en una cuenta bancaria inactiva." }
        }
        insertExpense(normalized)
        if (bankAccountId != null) {
            recordBankAccountMovement(
                BankAccountMovementEntity(
                    id = "expense:" + normalized.id,
                    bankAccountId = bankAccountId,
                    movementType = "EXPENSE",
                    referenceType = "EXPENSE",
                    referenceId = normalized.id,
                    amountCents = -normalized.amountCents,
                    occurredAt = normalized.occurredAt,
                    createdAt = normalized.createdAt
                )
            )
        }
    }

    @Query("""
        UPDATE products
        SET stockMilliUnits = stockMilliUnits - :quantityMilliUnits,
            updatedAt = :updatedAt
        WHERE id = :productId AND active = 1 AND stockMilliUnits >= :quantityMilliUnits
    """)
    abstract suspend fun decrementStockIfAvailable(
        productId: String,
        quantityMilliUnits: Long,
        updatedAt: String
    ): Int

    @Query("""
        UPDATE products SET stockMilliUnits = stockMilliUnits + :quantityMilliUnits,
            updatedAt = :updatedAt
        WHERE id = :productId AND active = 1
    """)
    abstract suspend fun incrementStockIfActive(
        productId: String,
        quantityMilliUnits: Long,
        updatedAt: String
    ): Int

    @Query("UPDATE products SET costCents = :costCents, updatedAt = :updatedAt WHERE id = :productId AND active = 1")
    abstract suspend fun updateProductCostIfActive(productId: String, costCents: Long, updatedAt: String): Int

    // Returns may restore stock for an archived product; inactivity must not block
    // the inventory and cost correction associated with a valid historical return.
    @Query("UPDATE products SET costCents = :costCents, updatedAt = :updatedAt WHERE id = :productId")
    abstract suspend fun updateProductCostForReturn(productId: String, costCents: Long, updatedAt: String): Int

    @Query("""
        SELECT productId, SUM(deltaMilliUnits) AS soldMilliUnits
        FROM (
            SELECT sl.productId AS productId,
                   sl.quantityMilliUnits AS deltaMilliUnits
            FROM sales s
            INNER JOIN sale_lines sl ON sl.saleId = s.id
            WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
              AND (s.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements sm2
                WHERE sm2.sourceId = s.id AND sm2.movementType = 'SALE_CANCEL'))
              AND NOT EXISTS (SELECT 1 FROM stock_movements sm WHERE sm.sourceId = s.id
                AND sm.movementType = 'SALE_CANCEL' AND sm.createdAt < :endExclusive)
            UNION ALL
            SELECT srl.productId AS productId,
                   -srl.quantityMilliUnits AS deltaMilliUnits
            FROM sales_returns sr
            INNER JOIN sale_return_lines srl ON srl.returnId = sr.id
            WHERE sr.createdAt >= :startInclusive AND sr.createdAt < :endExclusive
              AND srl.condition = 'restock'
        )
        GROUP BY productId
        HAVING SUM(deltaMilliUnits) > 0
        ORDER BY soldMilliUnits DESC
    """)
    abstract suspend fun productDemandBetween(startInclusive: String, endExclusive: String): List<ProductDemand>

    @Query("""
        WITH
          sales_currency AS (SELECT * FROM sales WHERE currencyCode = :currencyCode),
          purchases_currency AS (SELECT * FROM purchases WHERE currencyCode = :currencyCode),
          expenses_currency AS (SELECT * FROM expenses WHERE currencyCode = :currencyCode),
          service_charges_currency AS (SELECT * FROM service_charges WHERE currencyCode = :currencyCode),
          customers_currency AS (SELECT * FROM customers WHERE currencyCode = :currencyCode),
          suppliers_currency AS (SELECT * FROM suppliers WHERE currencyCode = :currencyCode),
          sales_returns_currency AS (SELECT sr.* FROM sales_returns sr INNER JOIN sales_currency s ON s.id = sr.saleId),
          purchase_returns_currency AS (SELECT pr.* FROM purchase_returns pr INNER JOIN purchases_currency p ON p.id = pr.purchaseId),
          payments_currency AS (SELECT pay.* FROM payments pay INNER JOIN sales_currency s ON s.id = pay.saleId),
          supplier_payments_currency AS (SELECT pay.* FROM supplier_payments pay INNER JOIN purchases_currency p ON p.id = pay.purchaseId),
          customer_opening_balance_payments_currency AS (
            SELECT pay.* FROM customer_opening_balance_payments pay
            INNER JOIN customers_currency c ON c.id = pay.customerId
          ),
          supplier_opening_balance_payments_currency AS (
            SELECT pay.* FROM supplier_opening_balance_payments pay
            INNER JOIN suppliers_currency s ON s.id = pay.supplierId
          ),
          service_payments_currency AS (
            SELECT pay.* FROM service_payments pay
            INNER JOIN service_charges_currency sc ON sc.id = pay.chargeId
          ),
          stock_movements_currency AS (
            SELECT sm.* FROM stock_movements sm
            WHERE sm.sourceId IN (SELECT id FROM sales_currency UNION SELECT id FROM purchases_currency)
          ),
          cash_opening_balances_currency AS (SELECT * FROM cash_opening_balances WHERE currencyCode = :currencyCode),
          cash_bank_transfers_currency AS (
            SELECT transfer.* FROM cash_bank_transfers transfer
            WHERE CASE transfer.direction
              WHEN 'CASH_TO_BANK' THEN
                (SELECT currency FROM bank_accounts WHERE id = transfer.destinationBankAccountId)
              WHEN 'BANK_TO_CASH' THEN
                (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
              WHEN 'BANK_TO_BANK' THEN
                CASE
                  WHEN (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
                     = (SELECT currency FROM bank_accounts WHERE id = transfer.destinationBankAccountId)
                  THEN (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
                  ELSE NULL
                END
              ELSE NULL
            END = :currencyCode
          )
        SELECT
          ((SELECT COALESCE(SUM(s.subtotalCents - s.discountCents + s.deliveryCents), 0) FROM sales_currency s
              WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive
                AND (s.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements_currency sm2
                  WHERE sm2.sourceId = s.id AND sm2.movementType = 'SALE_CANCEL'))
)
            - (SELECT COALESCE(SUM(amountCents), 0) FROM sales_returns_currency WHERE createdAt >= :startInclusive AND createdAt < :endExclusive)
            - (SELECT COALESCE(SUM(s.subtotalCents - s.discountCents + s.deliveryCents), 0)
                FROM (SELECT sourceId, MIN(createdAt) AS createdAt FROM stock_movements_currency
                  WHERE movementType = 'SALE_CANCEL' GROUP BY sourceId) sm
                INNER JOIN sales_currency s ON s.id = sm.sourceId
                WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive)
            + (SELECT COALESCE(SUM(sc.amountCents), 0)
                FROM service_charges_currency sc
                WHERE sc.performedAt >= :startInclusive AND sc.performedAt < :endExclusive
                  AND sc.status != 'voided'
                  AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id))) AS salesCents,
          ((SELECT COALESCE(SUM(amountCents), 0) FROM payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive)
           + (SELECT COALESCE(SUM(amountCents), 0) FROM customer_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive)
           + (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId))
           - (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE reversedAt >= :startInclusive AND reversedAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId))) AS collectionsCents,
          ((SELECT COALESCE(SUM(p.subtotalCents - p.discountCents), 0) FROM purchases_currency p
              WHERE p.createdAt >= :startInclusive AND p.createdAt < :endExclusive
                AND (p.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements_currency sm2
                  WHERE sm2.sourceId = p.id AND sm2.movementType = 'PURCHASE_CANCEL'))
)
            - (SELECT COALESCE(SUM(pr.amountCents), 0) FROM purchase_returns_currency pr
              WHERE pr.createdAt >= :startInclusive AND pr.createdAt < :endExclusive
                AND pr.amountCents > 0
                AND pr.settlement IN ('credit', 'refund'))
            - (SELECT COALESCE(SUM(p.subtotalCents - p.discountCents), 0)
                FROM (SELECT sourceId, MIN(createdAt) AS createdAt FROM stock_movements_currency
                  WHERE movementType = 'PURCHASE_CANCEL' GROUP BY sourceId) sm
                INNER JOIN purchases_currency p ON p.id = sm.sourceId
                WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive)) AS purchasesCents,
          ((SELECT COALESCE(SUM(amountCents), 0) FROM supplier_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive)
           + (SELECT COALESCE(SUM(amountCents), 0) FROM supplier_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive)) AS supplierPaymentsCents,
          ((SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency
              WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive)
            - (SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency
              WHERE voidedAt >= :startInclusive AND voidedAt < :endExclusive)) AS expensesCents,
          (SELECT COALESCE(SUM(amountCents), 0) FROM sales_returns_currency WHERE createdAt >= :startInclusive AND createdAt < :endExclusive AND settlement = 'refund') AS refundsCents,
          (SELECT COALESCE(SUM(
              (s.subtotalCents - s.discountCents + s.deliveryCents)
              - COALESCE((SELECT SUM(p.amountCents) FROM payments_currency p
                  WHERE p.saleId = s.id AND p.paidAt < :endExclusive), 0)
              - COALESCE((SELECT SUM(sr.amountCents) FROM sales_returns_currency sr
                  WHERE sr.saleId = s.id AND sr.settlement = 'credit'
                    AND sr.createdAt < :endExclusive), 0)
            ), 0)
            FROM sales_currency s
            WHERE s.createdAt < :endExclusive
              AND (s.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements_currency sm2
                WHERE sm2.sourceId = s.id AND sm2.movementType = 'SALE_CANCEL'))
              AND NOT EXISTS (
                SELECT 1 FROM stock_movements_currency sm
                WHERE sm.sourceId = s.id AND sm.movementType = 'SALE_CANCEL'
                  AND sm.createdAt < :endExclusive
              ))
              + COALESCE((SELECT SUM(c.openingBalanceCents) FROM customers_currency c
                  WHERE c.openingBalanceCents > 0
                    AND COALESCE(c.openingBalanceAt || 'T00:00:00', c.createdAt) < :endExclusive), 0)
              - COALESCE((SELECT SUM(pay.amountCents) FROM customer_opening_balance_payments_currency pay
                  WHERE pay.paidAt < :endExclusive), 0)
              + COALESCE((SELECT SUM(
                  sc.amountCents
                  - COALESCE((SELECT SUM(pay.amountCents) FROM service_payments_currency pay
                      WHERE pay.chargeId = sc.id AND pay.paidAt < :endExclusive
                        AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)), 0)
                  + COALESCE((SELECT SUM(pay.amountCents) FROM service_payments_currency pay
                      WHERE pay.chargeId = sc.id AND pay.reversedAt < :endExclusive
                        AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)), 0)
                )
                FROM service_charges_currency sc
                WHERE sc.performedAt < :endExclusive AND sc.status != 'voided'
                  AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)), 0)
              AS receivablesCents,
          (SELECT COALESCE(SUM(
              (p.subtotalCents - p.discountCents)
              - COALESCE((SELECT SUM(sp.amountCents) FROM supplier_payments_currency sp
                  WHERE sp.purchaseId = p.id AND sp.paidAt < :endExclusive), 0)
              - COALESCE((SELECT SUM(pr.amountCents) FROM purchase_returns_currency pr
                  WHERE pr.purchaseId = p.id AND pr.settlement = 'credit'
                    AND pr.createdAt < :endExclusive), 0)
            ), 0)
            FROM purchases_currency p
            WHERE p.createdAt < :endExclusive
              AND (p.status != 'cancelled' OR EXISTS (SELECT 1 FROM stock_movements_currency sm2
                WHERE sm2.sourceId = p.id AND sm2.movementType = 'PURCHASE_CANCEL'))
              AND NOT EXISTS (
                SELECT 1 FROM stock_movements_currency sm
                WHERE sm.sourceId = p.id AND sm.movementType = 'PURCHASE_CANCEL'
                  AND sm.createdAt < :endExclusive
              ))
              + COALESCE((SELECT SUM(s.openingBalanceCents) FROM suppliers_currency s
                  WHERE s.openingBalanceCents > 0
                    AND COALESCE(s.openingBalanceAt || 'T00:00:00', s.createdAt) < :endExclusive), 0)
              - COALESCE((SELECT SUM(pay.amountCents) FROM supplier_opening_balance_payments_currency pay
                  WHERE pay.paidAt < :endExclusive), 0)
              AS payablesCents,
          (SELECT COALESCE(SUM(amountCents), 0) FROM purchase_returns_currency
              WHERE createdAt >= :startInclusive AND createdAt < :endExclusive
                AND amountCents > 0 AND settlement = 'refund'
                AND refundStatus IN ('pending', 'completed')) AS supplierRefundsCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM customer_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId) AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            - (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE reversedAt >= :startInclusive AND reversedAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId) AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))) AS cashCollectionsCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM customer_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId) AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer'))
            - (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE reversedAt >= :startInclusive AND reversedAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId) AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer'))) AS nonCashCollectionsCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM customer_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId) AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer'))
            - (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency WHERE reversedAt >= :startInclusive AND reversedAt < :endExclusive
             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId) AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer'))) AS unclassifiedCollectionsCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM supplier_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM supplier_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))) AS cashSupplierPaymentsCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM supplier_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM supplier_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer'))) AS nonCashSupplierPaymentsCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM supplier_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM supplier_opening_balance_payments_currency WHERE paidAt >= :startInclusive AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer'))) AS unclassifiedSupplierPaymentsCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash')) - (SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency WHERE voidedAt >= :startInclusive AND voidedAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))) AS cashExpensesCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer')) - (SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency WHERE voidedAt >= :startInclusive AND voidedAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer'))) AS nonCashExpensesCents,
           ((SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer')) - (SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency WHERE voidedAt >= :startInclusive AND voidedAt < :endExclusive AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer'))) AS unclassifiedExpensesCents
,
           (SELECT COALESCE(SUM(amountCents), 0) FROM sales_returns_currency WHERE refundStatus = 'completed' AND refundCompletedAt >= :startInclusive AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash')) AS cashRefundsCents,
           (SELECT COALESCE(SUM(amountCents), 0) FROM sales_returns_currency WHERE refundStatus = 'completed' AND refundCompletedAt >= :startInclusive AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer')) AS nonCashRefundsCents,
           (SELECT COALESCE(SUM(amountCents), 0) FROM sales_returns_currency WHERE refundStatus = 'completed' AND refundCompletedAt >= :startInclusive AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer')) AS unclassifiedRefundsCents,
           (SELECT COALESCE(SUM(amountCents), 0) FROM purchase_returns_currency WHERE refundStatus = 'completed' AND refundCompletedAt >= :startInclusive AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash')) AS cashSupplierRefundsCents,
           (SELECT COALESCE(SUM(amountCents), 0) FROM purchase_returns_currency WHERE refundStatus = 'completed' AND refundCompletedAt >= :startInclusive AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) IN ('transferencia', 'transfer')) AS nonCashSupplierRefundsCents,
           (SELECT COALESCE(SUM(amountCents), 0) FROM purchase_returns_currency WHERE refundStatus = 'completed' AND refundCompletedAt >= :startInclusive AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) NOT IN ('efectivo', 'cash', 'transferencia', 'transfer')) AS unclassifiedSupplierRefundsCents
,
          COALESCE((SELECT amountCents FROM cash_opening_balances_currency
             WHERE businessDate < :endExclusive
             ORDER BY businessDate DESC, createdAt DESC LIMIT 1), 0) AS cashOpeningBalanceCents,
          (SELECT businessDate FROM cash_opening_balances_currency
             WHERE businessDate < :endExclusive
             ORDER BY businessDate DESC, createdAt DESC LIMIT 1) AS cashOpeningBusinessDate,
          CASE WHEN EXISTS (SELECT 1 FROM cash_opening_balances_currency WHERE businessDate < :endExclusive)
               THEN 1 ELSE 0 END AS cashOpeningConfigured,
          (
            COALESCE((SELECT amountCents FROM cash_opening_balances_currency
              WHERE businessDate < :endExclusive
              ORDER BY businessDate DESC, createdAt DESC LIMIT 1), 0)
            + (SELECT COALESCE(SUM(amountCents), 0) FROM customer_opening_balance_payments_currency
              WHERE paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                '0001-01-01T00:00:00')
                AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM payments_currency
              WHERE paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                '0001-01-01T00:00:00')
                AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency
              WHERE NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId)
                AND paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1), '0001-01-01T00:00:00')
                AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            - (SELECT COALESCE(SUM(amountCents), 0) FROM service_payments_currency
              WHERE NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = service_payments_currency.chargeId)
                AND reversedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1), '0001-01-01T00:00:00')
                AND reversedAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            - (SELECT COALESCE(SUM(amountCents), 0) FROM sales_returns_currency
              WHERE refundStatus = 'completed' AND refundCompletedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                '0001-01-01T00:00:00')
                AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            - (SELECT COALESCE(SUM(amountCents), 0) FROM supplier_opening_balance_payments_currency
              WHERE paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                '0001-01-01T00:00:00')
                AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            - (SELECT COALESCE(SUM(amountCents), 0) FROM supplier_payments_currency
              WHERE paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                '0001-01-01T00:00:00')
                AND paidAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            - ((SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency
                WHERE occurredAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                  WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                  '0001-01-01T00:00:00')
                  AND occurredAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash')
                 )
              - (SELECT COALESCE(SUM(amountCents), 0) FROM expenses_currency
                WHERE voidedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                  WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                  '0001-01-01T00:00:00')
                  AND voidedAt < :endExclusive AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash')))
            + (SELECT COALESCE(SUM(amountCents), 0) FROM purchase_returns_currency
              WHERE refundStatus = 'completed' AND refundCompletedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1),
                '0001-01-01T00:00:00')
                AND refundCompletedAt < :endExclusive AND settlement = 'refund' AND LOWER(TRIM(paymentMethod)) IN ('efectivo', 'cash'))
            + COALESCE((SELECT SUM(CASE WHEN direction = 'CASH_TO_BANK' THEN -amountCents WHEN direction = 'BANK_TO_CASH' THEN amountCents ELSE 0 END)
                FROM cash_bank_transfers_currency
                WHERE occurredAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM cash_opening_balances_currency
                    WHERE businessDate < :endExclusive ORDER BY businessDate DESC, createdAt DESC LIMIT 1), '0001-01-01T00:00:00')
                  AND occurredAt < :endExclusive), 0)
          ) AS cashAvailableCents
    """)
    abstract suspend fun periodReport(startInclusive: String, endExclusive: String, currencyCode: String): PeriodReport

    open suspend fun periodReport(startInclusive: String, endExclusive: String): PeriodReport = periodReport(startInclusive, endExclusive, "DOP")

    /**
     * Compatibility snapshot derived exclusively from the per-account ledger.
     * A scalar snapshot is only meaningful when all bank accounts share one
     * currency; callers needing a multi-currency result must use
     * bankAccountBalancesAt()/aggregateBankBalancesByCurrency().
     */
    open suspend fun bankBalanceAt(endExclusive: String): BankBalanceSnapshot {
        val accounts = bankAccountBalancesAt(endExclusive)
        val currencies = accounts.map { it.currency.trim().uppercase(java.util.Locale.ROOT) }.distinct()
        require(currencies.size <= 1) {
            "El saldo bancario global no puede expresarse como un único importe porque existen varias monedas. Consulta los saldos agrupados por moneda."
        }
        return BankBalanceSnapshot(
            openingBalanceCents = accounts.fold(0L) { total, account -> Math.addExact(total, account.openingBalanceCents) },
            openingBusinessDate = accounts.mapNotNull { it.openingBusinessDate }.distinct().singleOrNull(),
            openingConfigured = accounts.any { it.openingBusinessDate != null },
            availableCents = accounts.fold(0L) { total, account -> Math.addExact(total, account.availableCents) }
        )
    }

    /** Transfer-only bank ledger with a chronological running balance. */
    @Query("""
        WITH opening AS (
          SELECT amountCents, businessDate FROM bank_opening_balances
          WHERE businessDate < :endExclusive
          ORDER BY businessDate DESC, createdAt DESC LIMIT 1
        ), movements AS (
          SELECT pay.paidAt AS occurredAt, 'Cobro / abono' AS operationType, CASE WHEN pay.amountCents < 0 AND pay.externalReference LIKE 'REVERSAL:%' THEN substr(pay.externalReference, 10) ELSE pay.id END AS referenceId,
                 COALESCE(c.name, 'Cliente ocasional') AS counterparty,
                 COALESCE(pay.note, '') || ' · Transferencia' AS details,
                 pay.amountCents AS amountCents, pay.amountCents AS impactCents,
                 CASE WHEN pay.amountCents < 0 THEN 'SALE_PAYMENT_REVERSAL' ELSE 'SALE_PAYMENT' END AS sourceType
          FROM payments pay
          INNER JOIN sales s ON s.id = pay.saleId
          LEFT JOIN customers c ON c.id = s.customerId
          WHERE LOWER(TRIM(pay.paymentMethod)) IN ('transferencia', 'transfer')
            AND pay.paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND pay.paidAt < :endExclusive

          UNION ALL
          SELECT pay.paidAt, 'Cobro de servicio', pay.id, COALESCE(c.name, 'Cliente ocasional'),
                 COALESCE(pay.note, '') || ' · Servicio · Transferencia', pay.amountCents, pay.amountCents, 'SERVICE_PAYMENT' AS sourceType
          FROM service_payments pay
          INNER JOIN service_charges sc ON sc.id = pay.chargeId
          LEFT JOIN customers c ON c.id = sc.customerId
          WHERE LOWER(TRIM(pay.paymentMethod)) IN ('transferencia', 'transfer')
            AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
            AND pay.paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND pay.paidAt < :endExclusive

          UNION ALL
          SELECT pay.reversedAt, 'Reversión de cobro de servicio', pay.id, COALESCE(c.name, 'Cliente ocasional'),
                 COALESCE(pay.reversalReason, 'Reversión') || ' · Servicio · Reversión de transferencia',
                 pay.amountCents, -pay.amountCents, 'SERVICE_PAYMENT_REVERSAL' AS sourceType
          FROM service_payments pay
          INNER JOIN service_charges sc ON sc.id = pay.chargeId
          LEFT JOIN customers c ON c.id = sc.customerId
          WHERE pay.reversedAt IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
            AND LOWER(TRIM(pay.paymentMethod)) IN ('transferencia', 'transfer')
            AND pay.reversedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND pay.reversedAt < :endExclusive

          UNION ALL
          SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial cliente' ELSE 'Reversión de abono saldo inicial cliente' END, COALESCE(pay.reversalOfPaymentId, pay.id), COALESCE(c.name, 'Cliente archivado'),
                 COALESCE(pay.note, '') || ' · Transferencia', pay.amountCents, pay.amountCents,
                 CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'CUSTOMER_OPENING_PAYMENT' ELSE 'CUSTOMER_OPENING_PAYMENT_REVERSAL' END AS sourceType
          FROM customer_opening_balance_payments pay
          INNER JOIN customers c ON c.id = pay.customerId
          WHERE LOWER(TRIM(pay.paymentMethod)) IN ('transferencia', 'transfer')
            AND pay.paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND pay.paidAt < :endExclusive

          UNION ALL
          SELECT pay.paidAt,
                 CASE WHEN pay.amountCents < 0 THEN 'Reversión de pago a proveedor' ELSE 'Pago a proveedor' END,
                 CASE WHEN pay.amountCents < 0 AND pay.externalReference LIKE 'REVERSAL:%' THEN substr(pay.externalReference, 10) ELSE pay.id END, COALESCE(sp.name, 'Sin proveedor'),
                 COALESCE(pay.note, '') || CASE WHEN pay.amountCents < 0 THEN ' · Reversión de transferencia' ELSE ' · Transferencia' END,
                 pay.amountCents, -pay.amountCents,
                 CASE WHEN pay.amountCents < 0 THEN 'SUPPLIER_PAYMENT_REVERSAL' ELSE 'SUPPLIER_PAYMENT' END AS sourceType
          FROM supplier_payments pay
          INNER JOIN purchases p ON p.id = pay.purchaseId
          LEFT JOIN suppliers sp ON sp.id = p.supplierId
          WHERE LOWER(TRIM(pay.paymentMethod)) IN ('transferencia', 'transfer')
            AND pay.paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND pay.paidAt < :endExclusive

          UNION ALL
          SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial proveedor' ELSE 'Reversión de pago de saldo inicial proveedor' END, COALESCE(pay.reversalOfPaymentId, pay.id), COALESCE(sp.name, 'Proveedor archivado'),
                 COALESCE(pay.note, '') || ' · Transferencia', pay.amountCents, -pay.amountCents,
                 CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'SUPPLIER_OPENING_PAYMENT' ELSE 'SUPPLIER_OPENING_PAYMENT_REVERSAL' END AS sourceType
          FROM supplier_opening_balance_payments pay
          INNER JOIN suppliers sp ON sp.id = pay.supplierId
          WHERE LOWER(TRIM(pay.paymentMethod)) IN ('transferencia', 'transfer')
            AND pay.paidAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND pay.paidAt < :endExclusive

          UNION ALL
          SELECT e.occurredAt, 'Gasto', e.id, e.category,
                 e.description || ' · Transferencia', e.amountCents, -e.amountCents, 'EXPENSE' AS sourceType
          FROM expenses e
          WHERE LOWER(TRIM(e.paymentMethod)) IN ('transferencia', 'transfer')
            AND e.occurredAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND e.occurredAt < :endExclusive

          UNION ALL
          SELECT e.voidedAt, 'Anulación de gasto', e.id, e.category,
                 e.description || ' · Reversión de transferencia', e.amountCents, e.amountCents, 'EXPENSE_REVERSAL' AS sourceType
          FROM expenses e
          WHERE e.voidedAt IS NOT NULL
            AND LOWER(TRIM(e.paymentMethod)) IN ('transferencia', 'transfer')
            AND e.voidedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND e.voidedAt < :endExclusive

          UNION ALL
          SELECT ret.refundCompletedAt, 'Devolución de venta', ret.id, COALESCE(c.name, 'Cliente ocasional'),
                 ret.reason || ' · Reembolso por transferencia', ret.amountCents, -ret.amountCents, 'SALE_REFUND' AS sourceType
          FROM sales_returns ret
          INNER JOIN sales s ON s.id = ret.saleId
          LEFT JOIN customers c ON c.id = s.customerId
          WHERE ret.settlement = 'refund' AND ret.refundStatus = 'completed'
            AND LOWER(TRIM(ret.paymentMethod)) IN ('transferencia', 'transfer')
            AND ret.refundCompletedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND ret.refundCompletedAt < :endExclusive

          UNION ALL
          SELECT ret.refundCompletedAt, 'Reembolso de proveedor', ret.id, COALESCE(sp.name, 'Sin proveedor'),
                 ret.reason || ' · Reembolso por transferencia', ret.amountCents, ret.amountCents, 'PURCHASE_REFUND' AS sourceType
          FROM purchase_returns ret
          INNER JOIN purchases p ON p.id = ret.purchaseId
          LEFT JOIN suppliers sp ON sp.id = p.supplierId
          WHERE ret.settlement = 'refund' AND ret.refundStatus = 'completed'
            AND LOWER(TRIM(ret.paymentMethod)) IN ('transferencia', 'transfer')
            AND ret.refundCompletedAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND ret.refundCompletedAt < :endExclusive

          UNION ALL
          SELECT transfer.occurredAt,
                 CASE WHEN transfer.direction = 'CASH_TO_BANK' THEN 'Depósito de caja a banco' WHEN transfer.direction = 'BANK_TO_CASH' THEN 'Retiro de banco a caja' ELSE 'Transferencia entre cuentas bancarias' END,
                 transfer.id, 'Transferencia interna',
                 COALESCE(transfer.note, '') || CASE WHEN transfer.direction = 'CASH_TO_BANK' THEN ' · Depósito de efectivo' WHEN transfer.direction = 'BANK_TO_CASH' THEN ' · Retiro de efectivo' ELSE ' · Movimiento interno entre bancos' END,
                 transfer.amountCents,
                 CASE WHEN transfer.direction = 'CASH_TO_BANK' THEN transfer.amountCents WHEN transfer.direction = 'BANK_TO_CASH' THEN -transfer.amountCents ELSE 0 END,
                 'CASH_BANK_TRANSFER' AS sourceType
          FROM cash_bank_transfers transfer
          WHERE transfer.occurredAt >= COALESCE((SELECT businessDate || 'T00:00:00' FROM opening), '0001-01-01T00:00:00')
            AND transfer.occurredAt < :endExclusive
        ), filtered_movements AS (
          -- Preserve the complete query for ledger reconciliation. The legacy
          -- history uses a separate filtered stream so assigned account events
          -- cannot leak into its running balance. Internal transfers have their
          -- own history section and are not duplicated here.
          SELECT currentMovement.*
          FROM movements currentMovement
          WHERE :onlyUnassigned = 0
             OR (
                currentMovement.sourceType != 'CASH_BANK_TRANSFER'
                AND NOT EXISTS (
                    SELECT 1
                    FROM bank_account_movements assigned
                    WHERE assigned.referenceType = currentMovement.sourceType
                      AND assigned.referenceId = currentMovement.referenceId
                )
             )
        ), balances AS (
          SELECT currentMovement.*,
                 COALESCE((SELECT amountCents FROM opening), 0)
                 + COALESCE((
                     SELECT SUM(previousMovement.impactCents)
                     FROM filtered_movements previousMovement
                     WHERE previousMovement.occurredAt < currentMovement.occurredAt
                        OR (previousMovement.occurredAt = currentMovement.occurredAt
                            AND previousMovement.operationType < currentMovement.operationType)
                        OR (previousMovement.occurredAt = currentMovement.occurredAt
                            AND previousMovement.operationType = currentMovement.operationType
                            AND previousMovement.referenceId <= currentMovement.referenceId)
                   ), 0) AS balanceAfterCents
          FROM filtered_movements currentMovement
        )
        SELECT occurredAt, operationType, referenceId, counterparty, details,
               amountCents, impactCents, sourceType, balanceAfterCents
        FROM balances
        WHERE occurredAt >= :startInclusive AND occurredAt < :endExclusive
        ORDER BY occurredAt DESC, operationType DESC, referenceId DESC
        LIMIT :limit OFFSET :offset
    """)
    abstract suspend fun bankMovementsBetweenInternal(
        startInclusive: String,
        endExclusive: String,
        limit: Int,
        offset: Int,
        onlyUnassigned: Boolean
    ): List<BankMovementRow>

    open suspend fun bankMovementsBetween(
        startInclusive: String,
        endExclusive: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<BankMovementRow> =
        bankMovementsBetweenInternal(startInclusive, endExclusive, limit, offset, false)

    open suspend fun unassignedBankMovementsBetween(
        startInclusive: String,
        endExclusive: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<BankMovementRow> =
        bankMovementsBetweenInternal(startInclusive, endExclusive, limit, offset, true)
    @Query("""
        SELECT * FROM (
            SELECT s.createdAt AS occurredAt, 'Venta' AS operationType, s.id AS referenceId,
                   COALESCE(c.name, 'Cliente ocasional') AS counterparty,
                   TRIM(
                       COALESCE((SELECT GROUP_CONCAT(sl.description, ' / ')
                           FROM sale_lines sl WHERE sl.saleId = s.id), '') ||
                       CASE WHEN EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.saleId = s.id)
                           THEN CASE WHEN EXISTS (SELECT 1 FROM sale_lines sl WHERE sl.saleId = s.id)
                               THEN ' / ' ELSE '' END ||
                               COALESCE((SELECT GROUP_CONCAT(ssl.description, ' / ')
                                   FROM sale_service_lines ssl WHERE ssl.saleId = s.id), '')
                           ELSE '' END ||
                       CASE WHEN s.deliveryCents > 0 THEN ' · Delivery ¤ ' || printf('%d.%02d', s.deliveryCents / 100, s.deliveryCents % 100) ELSE '' END
                   ) AS details,
                   (s.subtotalCents - s.discountCents + s.deliveryCents) AS amountCents,
                   COALESCE((SELECT SUM(initialPay.amountCents) FROM payments initialPay
                       WHERE initialPay.saleId = s.id
                         AND initialPay.amountCents > 0
                         AND LOWER(TRIM(COALESCE(initialPay.note, ''))) = 'pago inicial'
                         AND LOWER(TRIM(initialPay.paymentMethod)) IN ('efectivo', 'cash')), 0) AS cashImpactCents,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM stock_movements cancel
                       WHERE cancel.sourceId = s.id AND cancel.movementType = 'SALE_CANCEL'
                         AND cancel.createdAt < :endExclusive
                   ) THEN 0 ELSE
                       (s.subtotalCents - s.discountCents + s.deliveryCents)
                       - COALESCE((SELECT SUM(pay.amountCents) FROM payments pay
                           WHERE pay.saleId = s.id AND pay.paidAt < :endExclusive), 0)
                       - COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                           WHERE ret.saleId = s.id AND ret.settlement = 'credit'
                             AND ret.createdAt < :endExclusive), 0)
                   END AS balanceImpactCents,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM stock_movements cancel
                       WHERE cancel.sourceId = s.id AND cancel.movementType = 'SALE_CANCEL'
                         AND cancel.createdAt < :endExclusive
                   ) THEN 'cancelled'
                   WHEN ((s.subtotalCents - s.discountCents + s.deliveryCents)
                       - COALESCE((SELECT SUM(pay.amountCents) FROM payments pay
                           WHERE pay.saleId = s.id AND pay.paidAt < :endExclusive), 0)
                       - COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                           WHERE ret.saleId = s.id AND ret.settlement = 'credit'
                             AND ret.createdAt < :endExclusive), 0)) <= 0 THEN 'paid'
                   WHEN COALESCE((SELECT SUM(pay.amountCents) FROM payments pay
                       WHERE pay.saleId = s.id AND pay.paidAt < :endExclusive), 0) > 0 THEN 'partial'
                   ELSE 'open' END AS status, s.currencyCode
            FROM sales s
            LEFT JOIN customers c ON c.id = s.customerId
            WHERE s.createdAt >= :startInclusive AND s.createdAt < :endExclusive

            UNION ALL

            SELECT sc.performedAt, 'Servicio realizado', sc.id,
                   COALESCE(c.name, 'Cliente ocasional'), sc.description,
                   sc.amountCents, 0,
                   CASE WHEN sc.status = 'voided' THEN 0 ELSE
                     sc.amountCents
                     - COALESCE((SELECT SUM(pay.amountCents) FROM service_payments pay
                         WHERE pay.chargeId = sc.id AND pay.paidAt < :endExclusive
                           AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)), 0)
                     + COALESCE((SELECT SUM(pay.amountCents) FROM service_payments pay
                         WHERE pay.chargeId = sc.id AND pay.reversedAt < :endExclusive
                           AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)), 0)
                   END,
                   CASE WHEN sc.status = 'voided' THEN 'voided'
                     WHEN (sc.amountCents
                       - COALESCE((SELECT SUM(pay.amountCents) FROM service_payments pay
                           WHERE pay.chargeId = sc.id AND pay.paidAt < :endExclusive
                             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)), 0)
                       + COALESCE((SELECT SUM(pay.amountCents) FROM service_payments pay
                           WHERE pay.chargeId = sc.id AND pay.reversedAt < :endExclusive
                             AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)), 0)) <= 0 THEN 'paid'
                     WHEN COALESCE((SELECT SUM(pay.amountCents) FROM service_payments pay
                         WHERE pay.chargeId = sc.id AND pay.paidAt < :endExclusive
                           AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)), 0) > 0 THEN 'partial'
                     ELSE 'open' END, sc.currencyCode
            FROM service_charges sc
            LEFT JOIN customers c ON c.id = sc.customerId
            WHERE sc.performedAt >= :startInclusive AND sc.performedAt < :endExclusive
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)

            UNION ALL

            SELECT pay.paidAt, 'Cobro de servicio', pay.id,
                   COALESCE(c.name, 'Cliente ocasional'),
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod,
                   pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN pay.amountCents ELSE 0 END,
                   0, 'registrado', sc.currencyCode
            FROM service_payments pay
            INNER JOIN service_charges sc ON sc.id = pay.chargeId
            LEFT JOIN customers c ON c.id = sc.customerId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)

            UNION ALL

            SELECT pay.reversedAt, 'Reversión de cobro de servicio', pay.id,
                   COALESCE(c.name, 'Cliente ocasional'),
                   COALESCE(pay.reversalReason, 'Reversión') || ' · ' || pay.paymentMethod,
                   -pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN -pay.amountCents ELSE 0 END,
                   0, 'revertido', sc.currencyCode
            FROM service_payments pay
            INNER JOIN service_charges sc ON sc.id = pay.chargeId
            LEFT JOIN customers c ON c.id = sc.customerId
            WHERE pay.reversedAt >= :startInclusive AND pay.reversedAt < :endExclusive
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = pay.chargeId)

            UNION ALL

            SELECT p.createdAt, 'Compra', p.id, COALESCE(sp.name, 'Sin proveedor'),
                   COALESCE(GROUP_CONCAT(pl.description || ' × ' || printf('%.3f', pl.quantityMilliUnits / 1000.0) || ' · costo ¤ ' || printf('%d.%02d', pl.unitCostCents / 100, pl.unitCostCents % 100) || ' · subtotal ¤ ' || printf('%d.%02d', pl.lineTotalCents / 100, pl.lineTotalCents % 100), ' | '), ''),
                   (p.subtotalCents - p.discountCents), 0,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM stock_movements cancel
                       WHERE cancel.sourceId = p.id AND cancel.movementType = 'PURCHASE_CANCEL'
                         AND cancel.createdAt < :endExclusive
                   ) THEN 0 ELSE
                       (p.subtotalCents - p.discountCents)
                       - COALESCE((SELECT SUM(pay.amountCents) FROM supplier_payments pay
                           WHERE pay.purchaseId = p.id AND pay.paidAt < :endExclusive), 0)
                       - COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                           WHERE ret.purchaseId = p.id AND ret.settlement = 'credit'
                             AND ret.createdAt < :endExclusive), 0)
                   END,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM stock_movements cancel
                       WHERE cancel.sourceId = p.id AND cancel.movementType = 'PURCHASE_CANCEL'
                         AND cancel.createdAt < :endExclusive
                   ) THEN 'cancelled'
                   WHEN ((p.subtotalCents - p.discountCents)
                       - COALESCE((SELECT SUM(pay.amountCents) FROM supplier_payments pay
                           WHERE pay.purchaseId = p.id AND pay.paidAt < :endExclusive), 0)
                       - COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                           WHERE ret.purchaseId = p.id AND ret.settlement = 'credit'
                             AND ret.createdAt < :endExclusive), 0)) <= 0 THEN 'paid'
                   WHEN COALESCE((SELECT SUM(pay.amountCents) FROM supplier_payments pay
                       WHERE pay.purchaseId = p.id AND pay.paidAt < :endExclusive), 0) > 0 THEN 'partial'
                   ELSE 'open' END, p.currencyCode
            FROM purchases p
            LEFT JOIN suppliers sp ON sp.id = p.supplierId
            LEFT JOIN purchase_lines pl ON pl.purchaseId = p.id
            WHERE p.createdAt >= :startInclusive AND p.createdAt < :endExclusive
            GROUP BY p.id

            UNION ALL

            SELECT pb.createdAt, 'Producción propia', pb.id, 'Producción interna',
                   COALESCE(output.name, 'Producto terminado') || ' × ' ||
                   printf('%.3f', pb.quantityMilliUnits / 1000.0) || ' · ' ||
                   CASE WHEN pb.mode = 'recipe' THEN 'Por receta' ELSE 'Producción rápida' END ||
                   ' · Costo unitario ¤ ' || printf('%d.%02d', pb.unitCostCents / 100, pb.unitCostCents % 100) ||
                   ' · Insumos: ' || COALESCE((
                       SELECT GROUP_CONCAT(
                           COALESCE(ingredient.name, 'Ingrediente archivado') || ' × ' ||
                           printf('%.3f', pc.quantityMilliUnits / 1000.0) || ' · costo ¤ ' ||
                           printf('%d.%02d', pc.totalCostCents / 100, pc.totalCostCents % 100), ' / '
                       )
                       FROM production_consumptions pc
                       LEFT JOIN products ingredient ON ingredient.id = pc.productId
                       WHERE pc.batchId = pb.id
                   ), 'No desglosados en producción rápida'),
                   pb.totalCostCents, 0, 0, 'registrado', pb.costCurrencyCode
            FROM production_batches pb
            LEFT JOIN products output ON output.id = pb.productId
            WHERE pb.createdAt >= :startInclusive AND pb.createdAt < :endExclusive

            UNION ALL

            SELECT cancel.createdAt, 'Anulación de venta', s.id,
                   COALESCE(c.name, 'Cliente ocasional'),
                   COALESCE(GROUP_CONCAT(sl.description, ' / '), ''),
                   -(s.subtotalCents - s.discountCents + s.deliveryCents), 0, 0, 'anulado', s.currencyCode
            FROM (
                SELECT sourceId, MIN(createdAt) AS createdAt
                FROM stock_movements WHERE movementType = 'SALE_CANCEL'
                  AND createdAt >= :startInclusive AND createdAt < :endExclusive
                GROUP BY sourceId
            ) cancel
            INNER JOIN sales s ON s.id = cancel.sourceId
            LEFT JOIN customers c ON c.id = s.customerId
            LEFT JOIN sale_lines sl ON sl.saleId = s.id
            GROUP BY s.id, cancel.createdAt

            UNION ALL

            SELECT cancel.createdAt, 'Anulación de compra', p.id,
                   COALESCE(sp.name, 'Sin proveedor'),
                   COALESCE(GROUP_CONCAT(pl.description || ' × ' || printf('%.3f', pl.quantityMilliUnits / 1000.0) || ' · costo ¤ ' || printf('%d.%02d', pl.unitCostCents / 100, pl.unitCostCents % 100) || ' · subtotal ¤ ' || printf('%d.%02d', pl.lineTotalCents / 100, pl.lineTotalCents % 100), ' | '), ''),
                   -(p.subtotalCents - p.discountCents), 0, 0, 'anulado', p.currencyCode
            FROM (
                SELECT sourceId, MIN(createdAt) AS createdAt
                FROM stock_movements WHERE movementType = 'PURCHASE_CANCEL'
                  AND createdAt >= :startInclusive AND createdAt < :endExclusive
                GROUP BY sourceId
            ) cancel
            INNER JOIN purchases p ON p.id = cancel.sourceId
            LEFT JOIN suppliers sp ON sp.id = p.supplierId
            LEFT JOIN purchase_lines pl ON pl.purchaseId = p.id
            GROUP BY p.id, cancel.createdAt

            UNION ALL

            SELECT CASE WHEN sr.refundStatus = 'completed' THEN sr.refundCompletedAt ELSE sr.createdAt END, 'Devolución de venta', sr.id,
                   COALESCE(c.name, 'Cliente ocasional'),
                   COALESCE(GROUP_CONCAT(sl.description, ' / '), '') || ' · ' || sr.paymentMethod,
                   sr.amountCents,
                   CASE WHEN sr.settlement = 'refund' AND sr.refundStatus = 'completed' AND LOWER(TRIM(sr.paymentMethod)) IN ('efectivo', 'cash') THEN -sr.amountCents ELSE 0 END,
                   CASE WHEN sr.settlement = 'credit' THEN -sr.amountCents ELSE 0 END,
                   sr.settlement, s.currencyCode
            FROM sales_returns sr
            INNER JOIN sales s ON s.id = sr.saleId
            LEFT JOIN customers c ON c.id = s.customerId
            LEFT JOIN sale_return_lines srl ON srl.returnId = sr.id
            LEFT JOIN sale_lines sl ON sl.id = srl.saleLineId
            WHERE (CASE WHEN sr.refundStatus = 'completed' THEN sr.refundCompletedAt ELSE sr.createdAt END) >= :startInclusive
               AND (CASE WHEN sr.refundStatus = 'completed' THEN sr.refundCompletedAt ELSE sr.createdAt END) < :endExclusive
            GROUP BY sr.id

            UNION ALL

            SELECT CASE WHEN pr.refundStatus = 'completed' THEN pr.refundCompletedAt ELSE pr.createdAt END, 'Devolución a proveedor', pr.id,
                   COALESCE(sp.name, 'Sin proveedor'),
                   COALESCE(GROUP_CONCAT(pl.description, ' / '), '') || ' · ' || pr.paymentMethod,
                   pr.amountCents,
                   CASE WHEN pr.settlement = 'refund' AND pr.refundStatus = 'completed' AND LOWER(TRIM(pr.paymentMethod)) IN ('efectivo', 'cash') THEN pr.amountCents ELSE 0 END,
                   CASE WHEN pr.settlement = 'credit' THEN -pr.amountCents ELSE 0 END,
                   pr.settlement, p.currencyCode
            FROM purchase_returns pr
            INNER JOIN purchases p ON p.id = pr.purchaseId
            LEFT JOIN suppliers sp ON sp.id = p.supplierId
            LEFT JOIN purchase_return_lines prl ON prl.returnId = pr.id
            LEFT JOIN purchase_lines pl ON pl.id = prl.purchaseLineId
            WHERE (CASE WHEN pr.refundStatus = 'completed' THEN pr.refundCompletedAt ELSE pr.createdAt END) >= :startInclusive
               AND (CASE WHEN pr.refundStatus = 'completed' THEN pr.refundCompletedAt ELSE pr.createdAt END) < :endExclusive
               AND pr.amountCents > 0
               AND pr.settlement IN ('credit', 'refund')
            GROUP BY pr.id

            UNION ALL

            SELECT pay.paidAt, 'Cobro', pay.id, COALESCE(c.name, 'Cliente ocasional'),
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents, CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN pay.amountCents ELSE 0 END, 0, 'registrado', s.currencyCode
            FROM payments pay
            INNER JOIN sales s ON s.id = pay.saleId
            LEFT JOIN customers c ON c.id = s.customerId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive
              AND NOT (
                pay.amountCents > 0
                AND LOWER(TRIM(COALESCE(pay.note, ''))) = 'pago inicial'
            )

            UNION ALL

            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial cliente' ELSE 'Reversión de abono saldo inicial cliente' END, pay.id, c.name,
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN pay.amountCents ELSE 0 END,
                   0, 'registrado', c.currencyCode
            FROM customer_opening_balance_payments pay
            INNER JOIN customers c ON c.id = pay.customerId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive

            UNION ALL

            SELECT pay.paidAt, 'Pago a proveedor', pay.id, COALESCE(sp.name, 'Sin proveedor'),
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents, CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN -pay.amountCents ELSE 0 END, 0, 'registrado', p.currencyCode
            FROM supplier_payments pay
            INNER JOIN purchases p ON p.id = pay.purchaseId
            LEFT JOIN suppliers sp ON sp.id = p.supplierId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive

            UNION ALL

            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial proveedor' ELSE 'Reversión de pago de saldo inicial proveedor' END, pay.id, sp.name,
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN -pay.amountCents ELSE 0 END,
                   0, 'registrado', sp.currencyCode
            FROM supplier_opening_balance_payments pay
            INNER JOIN suppliers sp ON sp.id = pay.supplierId
            WHERE pay.paidAt >= :startInclusive AND pay.paidAt < :endExclusive

            UNION ALL

            SELECT e.occurredAt, 'Gasto', e.id, e.category, e.description || ' · ' || e.paymentMethod, e.amountCents,
                   CASE WHEN LOWER(TRIM(e.paymentMethod)) IN ('efectivo', 'cash') THEN -e.amountCents ELSE 0 END,
                   0, CASE WHEN e.voidedAt IS NULL OR e.voidedAt >= :endExclusive THEN 'registrado' ELSE 'anulado' END, e.currencyCode
            FROM expenses e
            WHERE e.occurredAt >= :startInclusive AND e.occurredAt < :endExclusive

            UNION ALL

            SELECT e.voidedAt, 'Anulación de gasto', e.id, e.category, e.description || ' · ' || e.paymentMethod,
                   -e.amountCents, CASE WHEN LOWER(TRIM(e.paymentMethod)) IN ('efectivo', 'cash') THEN e.amountCents ELSE 0 END, 0, 'anulado', e.currencyCode
            FROM expenses e
            WHERE e.voidedAt >= :startInclusive AND e.voidedAt < :endExclusive

            UNION ALL

            SELECT transfer.occurredAt,
                   CASE WHEN transfer.direction = 'CASH_TO_BANK' THEN 'Depósito de efectivo a banco' WHEN transfer.direction = 'BANK_TO_CASH' THEN 'Retiro de banco a caja' ELSE 'Transferencia entre cuentas bancarias' END,
                   transfer.id, 'Transferencia interna', COALESCE(transfer.note, ''), transfer.amountCents,
                   CASE WHEN transfer.direction = 'CASH_TO_BANK' THEN -transfer.amountCents WHEN transfer.direction = 'BANK_TO_CASH' THEN transfer.amountCents ELSE 0 END,
                   0, 'registrado',
                   CASE WHEN transfer.direction = 'CASH_TO_BANK' THEN (SELECT currency FROM bank_accounts WHERE id = transfer.destinationBankAccountId)
                        WHEN transfer.direction = 'BANK_TO_CASH' THEN (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
                        WHEN transfer.direction = 'BANK_TO_BANK' THEN (SELECT currency FROM bank_accounts WHERE id = transfer.sourceBankAccountId)
                        ELSE NULL END
            FROM cash_bank_transfers transfer
            WHERE transfer.direction IN ('CASH_TO_BANK', 'BANK_TO_CASH')
              AND transfer.occurredAt >= :startInclusive AND transfer.occurredAt < :endExclusive
        )
        WHERE currencyCode = :currencyCode
        ORDER BY occurredAt, operationType, referenceId
        LIMIT :limit OFFSET :offset

    """)
    abstract suspend fun periodTransactionsPage(
        startInclusive: String,
        endExclusive: String,
        limit: Int,
        offset: Int,
        currencyCode: String
    ): List<ReportTransactionRow>

    open suspend fun periodTransactionsPage(
        startInclusive: String,
        endExclusive: String,
        limit: Int,
        offset: Int
    ): List<ReportTransactionRow> =
        periodTransactionsPage(startInclusive, endExclusive, limit, offset, "DOP")

    /** Latest business events across sales, purchases, collections, payments, returns,
     * expenses, cancellations, production and manual inventory adjustments. */
    @Query("""
        SELECT *, CASE WHEN operationType = 'Producción propia' THEN (SELECT costCurrencyCode FROM production_batches WHERE id = referenceId) ELSE NULL END AS currencyCode FROM (
            SELECT s.createdAt AS occurredAt, 'Venta' AS operationType, s.id AS referenceId,
                   COALESCE(c.name, 'Cliente ocasional') AS counterparty,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM payments initialPay
                       WHERE initialPay.saleId = s.id
                         AND initialPay.amountCents > 0
                         AND LOWER(TRIM(COALESCE(initialPay.note, ''))) = 'pago inicial'
                   ) THEN 'Venta registrada · Pago inicial · ' || COALESCE((
                       SELECT GROUP_CONCAT(DISTINCT initialPay.paymentMethod)
                       FROM payments initialPay
                       WHERE initialPay.saleId = s.id
                         AND initialPay.amountCents > 0
                         AND LOWER(TRIM(COALESCE(initialPay.note, ''))) = 'pago inicial'
                   ), '') ELSE 'Venta registrada' END ||
                   CASE WHEN EXISTS (SELECT 1 FROM sale_lines sl WHERE sl.saleId = s.id)
                       THEN ' · ' || COALESCE((SELECT GROUP_CONCAT(sl.description, ' / ')
                           FROM sale_lines sl WHERE sl.saleId = s.id), '') ELSE '' END ||
                   CASE WHEN EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.saleId = s.id)
                       THEN ' · Servicio: ' || COALESCE((SELECT GROUP_CONCAT(ssl.description, ' / ')
                           FROM sale_service_lines ssl WHERE ssl.saleId = s.id), '') ELSE '' END AS details,
                   s.totalCents AS amountCents,
                   COALESCE((SELECT SUM(initialPay.amountCents) FROM payments initialPay
                       WHERE initialPay.saleId = s.id
                         AND initialPay.amountCents > 0
                         AND LOWER(TRIM(COALESCE(initialPay.note, ''))) = 'pago inicial'
                         AND LOWER(TRIM(initialPay.paymentMethod)) IN ('efectivo', 'cash')), 0) AS cashImpactCents,
                   0 AS balanceImpactCents, s.status AS status
            FROM sales s LEFT JOIN customers c ON c.id = s.customerId
            WHERE s.status != 'cancelled'

            UNION ALL

            SELECT p.createdAt, 'Compra', p.id, COALESCE(sp.name, 'Sin proveedor'),
                   'Compra registrada', p.totalCents, 0, 0, p.status
            FROM purchases p LEFT JOIN suppliers sp ON sp.id = p.supplierId
            WHERE p.status != 'cancelled'

            UNION ALL

            SELECT pay.paidAt, 'Cobro / abono', pay.id, COALESCE(c.name, 'Cliente ocasional'),
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN pay.amountCents ELSE 0 END,
                   0, 'registrado'
            FROM payments pay
            INNER JOIN sales s ON s.id = pay.saleId
            LEFT JOIN customers c ON c.id = s.customerId
            WHERE NOT (
                pay.amountCents > 0
                AND LOWER(TRIM(COALESCE(pay.note, ''))) = 'pago inicial'
            )

            UNION ALL

            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial cliente' ELSE 'Reversión de abono saldo inicial cliente' END, pay.id, COALESCE(c.name, 'Cliente archivado'),
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN pay.amountCents ELSE 0 END,
                   0, 'registrado'
            FROM customer_opening_balance_payments pay
            INNER JOIN customers c ON c.id = pay.customerId

            UNION ALL

            SELECT pay.paidAt, 'Pago a proveedor', pay.id, COALESCE(sp.name, 'Sin proveedor'),
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN -pay.amountCents ELSE 0 END,
                   0, 'registrado'
            FROM supplier_payments pay
            INNER JOIN purchases p ON p.id = pay.purchaseId
            LEFT JOIN suppliers sp ON sp.id = p.supplierId

            UNION ALL

            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial proveedor' ELSE 'Reversión de pago de saldo inicial proveedor' END, pay.id, COALESCE(sp.name, 'Proveedor archivado'),
                   COALESCE(pay.note, '') || ' · ' || pay.paymentMethod, pay.amountCents,
                   CASE WHEN LOWER(TRIM(pay.paymentMethod)) IN ('efectivo', 'cash') THEN -pay.amountCents ELSE 0 END,
                   0, 'registrado'
            FROM supplier_opening_balance_payments pay
            INNER JOIN suppliers sp ON sp.id = pay.supplierId

            UNION ALL

            SELECT e.occurredAt, 'Gasto', e.id, e.category, e.description || ' · ' || e.paymentMethod,
                   e.amountCents,
                   CASE WHEN LOWER(TRIM(e.paymentMethod)) IN ('efectivo', 'cash') THEN -e.amountCents ELSE 0 END,
                   0, CASE WHEN e.voidedAt IS NULL THEN 'registrado' ELSE 'anulado' END
            FROM expenses e

            UNION ALL

            SELECT e.voidedAt, 'Anulación de gasto', e.id, e.category, e.voidReason,
                   -e.amountCents,
                   CASE WHEN LOWER(TRIM(e.paymentMethod)) IN ('efectivo', 'cash') THEN e.amountCents ELSE 0 END,
                   0, 'anulado'
            FROM expenses e WHERE e.voidedAt IS NOT NULL

            UNION ALL

            SELECT CASE WHEN sr.refundStatus = 'completed' THEN sr.refundCompletedAt ELSE sr.createdAt END, 'Devolución de venta', sr.id, COALESCE(c.name, 'Cliente ocasional'),
                   sr.reason || ' · ' || sr.paymentMethod, sr.amountCents,
                   CASE WHEN sr.settlement = 'refund' AND sr.refundStatus = 'completed' AND LOWER(TRIM(sr.paymentMethod)) IN ('efectivo', 'cash') THEN -sr.amountCents ELSE 0 END,
                   CASE WHEN sr.settlement = 'credit' THEN -sr.amountCents ELSE 0 END, sr.settlement
            FROM sales_returns sr
            INNER JOIN sales s ON s.id = sr.saleId
            LEFT JOIN customers c ON c.id = s.customerId

            UNION ALL

            SELECT CASE WHEN pr.refundStatus = 'completed' THEN pr.refundCompletedAt ELSE pr.createdAt END, 'Devolución a proveedor', pr.id, COALESCE(sp.name, 'Sin proveedor'),
                   pr.reason || ' · ' || pr.paymentMethod, pr.amountCents,
                   CASE WHEN pr.settlement = 'refund' AND pr.refundStatus = 'completed' AND LOWER(TRIM(pr.paymentMethod)) IN ('efectivo', 'cash') THEN pr.amountCents ELSE 0 END,
                   CASE WHEN pr.settlement = 'credit' THEN -pr.amountCents ELSE 0 END, pr.settlement
            FROM purchase_returns pr
            INNER JOIN purchases p ON p.id = pr.purchaseId
            LEFT JOIN suppliers sp ON sp.id = p.supplierId

            UNION ALL

            SELECT pb.createdAt, 'Producción propia', pb.id, 'Producción interna',
                   COALESCE(output.name, 'Producto terminado') || ' × ' || printf('%.3f', pb.quantityMilliUnits / 1000.0),
                   pb.totalCostCents, 0, 0, 'registrado'
            FROM production_batches pb LEFT JOIN products output ON output.id = pb.productId

            UNION ALL

            SELECT cancel.cancelledAt, 'Anulación de venta', s.id, COALESCE(c.name, 'Cliente ocasional'),
                   'Factura anulada', -(s.subtotalCents - s.discountCents + s.deliveryCents), 0, 0, 'anulado'
            FROM (
                SELECT sourceId, MIN(createdAt) AS cancelledAt
                FROM stock_movements WHERE movementType = 'SALE_CANCEL' GROUP BY sourceId
            ) cancel
            INNER JOIN sales s ON s.id = cancel.sourceId
            LEFT JOIN customers c ON c.id = s.customerId

            UNION ALL

            SELECT cancel.cancelledAt, 'Anulación de compra', p.id, COALESCE(sp.name, 'Sin proveedor'),
                   'Compra anulada', -(p.subtotalCents - p.discountCents), 0, 0, 'anulado'
            FROM (
                SELECT sourceId, MIN(createdAt) AS cancelledAt
                FROM stock_movements WHERE movementType = 'PURCHASE_CANCEL' GROUP BY sourceId
            ) cancel
            INNER JOIN purchases p ON p.id = cancel.sourceId
            LEFT JOIN suppliers sp ON sp.id = p.supplierId

            UNION ALL

            SELECT sm.createdAt,
                   CASE WHEN sm.movementType = 'COST_ADJUSTMENT' THEN 'Ajuste de costo' ELSE 'Ajuste de inventario' END,
                   sm.id, COALESCE(pr.name, 'Producto archivado'),
                   sm.reference || ' · ' || sm.direction || ' ' || printf('%.3f', sm.quantityMilliUnits / 1000.0),
                   0, 0, 0, 'registrado'
            FROM stock_movements sm
            LEFT JOIN products pr ON pr.id = sm.productId
            WHERE sm.movementType IN ('ADJUSTMENT', 'COST_ADJUSTMENT')
        )
        ORDER BY occurredAt DESC, operationType, referenceId
        LIMIT :limit
    """)
    abstract suspend fun recentBusinessActivities(limit: Int): List<ReportTransactionRow>


    /**
     * Complete chronological customer account ledger. Sales increase the balance;
     * receipts, credit returns and recorded sale cancellations reduce it.
     * Cash refunds are intentionally excluded because they do not settle receivables.
     */
    @Query("""
        SELECT * FROM (
            SELECT COALESCE(c.openingBalanceAt, c.createdAt) AS occurredAt,
                   'Saldo inicial' AS operationType, c.id AS referenceId,
                   'Saldo pendiente al iniciar el registro' AS description,
                   c.openingBalanceCents AS debitCents, 0 AS creditCents
            FROM customers c
            WHERE c.id = :customerId AND c.openingBalanceCents > 0
            UNION ALL
            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial' ELSE 'Reversión de abono saldo inicial' END,
                   pay.id, pay.note,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN 0 ELSE -pay.amountCents END,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN pay.amountCents ELSE 0 END
            FROM customer_opening_balance_payments pay
            WHERE pay.customerId = :customerId
            UNION ALL
            SELECT s.createdAt AS occurredAt, 'Venta' AS operationType, s.id AS referenceId,
                   'Factura de venta' AS description,
                   (s.subtotalCents - s.discountCents + s.deliveryCents) AS debitCents, 0 AS creditCents
            FROM sales s
            WHERE s.customerId = :customerId
              AND (s.status != 'cancelled' OR EXISTS (
                  SELECT 1 FROM stock_movements sm
                  WHERE sm.sourceId = s.id AND sm.movementType = 'SALE_CANCEL'
              ))
            UNION ALL
            SELECT pay.paidAt,
                   CASE WHEN pay.amountCents < 0 THEN 'Reversión de abono' ELSE 'Abono' END,
                   pay.id, pay.note,
                   CASE WHEN pay.amountCents < 0 THEN -pay.amountCents ELSE 0 END,
                   CASE WHEN pay.amountCents > 0 THEN pay.amountCents ELSE 0 END
            FROM payments pay
            INNER JOIN sales s ON s.id = pay.saleId
            WHERE s.customerId = :customerId
            UNION ALL
            SELECT sc.performedAt, 'Servicio realizado', sc.id, sc.description, sc.amountCents, 0
            FROM service_charges sc
            WHERE sc.customerId = :customerId AND sc.status != 'voided'
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
            UNION ALL
            SELECT pay.paidAt, 'Cobro de servicio', pay.id, pay.note, 0, pay.amountCents
            FROM service_payments pay
            INNER JOIN service_charges sc ON sc.id = pay.chargeId
            WHERE sc.customerId = :customerId
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
            UNION ALL
            SELECT pay.reversedAt, 'Reversión de cobro de servicio', pay.id,
                   COALESCE(pay.reversalReason, 'Reversión'), pay.amountCents, 0
            FROM service_payments pay
            INNER JOIN service_charges sc ON sc.id = pay.chargeId
            WHERE sc.customerId = :customerId
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id) AND pay.reversedAt IS NOT NULL
            UNION ALL
            SELECT ret.createdAt, 'Devolución a crédito', ret.id, ret.reason, 0, ret.amountCents
            FROM sales_returns ret
            INNER JOIN sales s ON s.id = ret.saleId
            WHERE s.customerId = :customerId AND ret.settlement = 'credit'
            UNION ALL
            SELECT cancel.cancelledAt, 'Anulación de venta', s.id, 'Anulación de factura',
                   0, (s.subtotalCents - s.discountCents + s.deliveryCents)
            FROM (
                SELECT sourceId, MIN(createdAt) AS cancelledAt
                FROM stock_movements WHERE movementType = 'SALE_CANCEL'
                GROUP BY sourceId
            ) cancel
            INNER JOIN sales s ON s.id = cancel.sourceId
            WHERE s.customerId = :customerId
        )
        ORDER BY occurredAt,
                 CASE operationType
                     WHEN 'Saldo inicial' THEN 0
                     WHEN 'Venta' THEN 1
                     WHEN 'Servicio realizado' THEN 1
                     WHEN 'Compra' THEN 1
                     WHEN 'Abono saldo inicial' THEN 2
                     WHEN 'Abono' THEN 2
                     WHEN 'Pago' THEN 2
                     WHEN 'Cobro de servicio' THEN 2
                     WHEN 'Devolución a crédito' THEN 3
                     WHEN 'Anulación de venta' THEN 4
                     WHEN 'Anulación de compra' THEN 4
                     WHEN 'Reversión de abono saldo inicial' THEN 5
                     WHEN 'Reversión de abono' THEN 5
                     WHEN 'Reversión de pago' THEN 5
                     WHEN 'Reversión de cobro de servicio' THEN 5
                     ELSE 6
                 END,
                 referenceId
    """)
    abstract suspend fun customerAccountStatement(customerId: String): List<AccountStatementRow>

    /**
     * Complete chronological supplier ledger. Purchases increase the payable;
     * supplier payments, credit returns and purchase cancellations reduce it.
     * Cash refunds are intentionally excluded because they do not settle payables.
     */
    @Query("""
        SELECT * FROM (
            SELECT COALESCE(s.openingBalanceAt, s.createdAt) AS occurredAt,
                   'Saldo inicial' AS operationType, s.id AS referenceId,
                   'Saldo pendiente al iniciar el registro' AS description,
                   s.openingBalanceCents AS debitCents, 0 AS creditCents
            FROM suppliers s
            WHERE s.id = :supplierId AND s.openingBalanceCents > 0
            UNION ALL
            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial' ELSE 'Reversión de abono saldo inicial' END,
                   pay.id, pay.note,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN 0 ELSE -pay.amountCents END,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN pay.amountCents ELSE 0 END
            FROM supplier_opening_balance_payments pay
            WHERE pay.supplierId = :supplierId
            UNION ALL
            SELECT p.createdAt AS occurredAt, 'Compra' AS operationType, p.id AS referenceId,
                   'Factura de compra' AS description,
                   (p.subtotalCents - p.discountCents) AS debitCents, 0 AS creditCents
            FROM purchases p
            WHERE p.supplierId = :supplierId
              AND (p.status != 'cancelled' OR EXISTS (
                  SELECT 1 FROM stock_movements sm
                  WHERE sm.sourceId = p.id AND sm.movementType = 'PURCHASE_CANCEL'
              ))
            UNION ALL
            SELECT pay.paidAt,
                   CASE WHEN pay.amountCents < 0 THEN 'Reversión de pago' ELSE 'Pago' END,
                   pay.id, pay.note,
                   CASE WHEN pay.amountCents < 0 THEN -pay.amountCents ELSE 0 END,
                   CASE WHEN pay.amountCents > 0 THEN pay.amountCents ELSE 0 END
            FROM supplier_payments pay
            INNER JOIN purchases p ON p.id = pay.purchaseId
            WHERE p.supplierId = :supplierId
            UNION ALL
            SELECT ret.createdAt, 'Devolución a crédito', ret.id, ret.reason, 0, ret.amountCents
            FROM purchase_returns ret
            INNER JOIN purchases p ON p.id = ret.purchaseId
            WHERE p.supplierId = :supplierId AND ret.settlement = 'credit'
            UNION ALL
            SELECT cancel.cancelledAt, 'Anulación de compra', p.id, 'Anulación de factura',
                   0, (p.subtotalCents - p.discountCents)
            FROM (
                SELECT sourceId, MIN(createdAt) AS cancelledAt
                FROM stock_movements WHERE movementType = 'PURCHASE_CANCEL'
                GROUP BY sourceId
            ) cancel
            INNER JOIN purchases p ON p.id = cancel.sourceId
            WHERE p.supplierId = :supplierId
        )
        ORDER BY occurredAt,
                 CASE operationType
                     WHEN 'Saldo inicial' THEN 0
                     WHEN 'Venta' THEN 1
                     WHEN 'Servicio realizado' THEN 1
                     WHEN 'Compra' THEN 1
                     WHEN 'Abono saldo inicial' THEN 2
                     WHEN 'Abono' THEN 2
                     WHEN 'Pago' THEN 2
                     WHEN 'Cobro de servicio' THEN 2
                     WHEN 'Devolución a crédito' THEN 3
                     WHEN 'Anulación de venta' THEN 4
                     WHEN 'Anulación de compra' THEN 4
                     WHEN 'Reversión de abono saldo inicial' THEN 5
                     WHEN 'Reversión de abono' THEN 5
                     WHEN 'Reversión de pago' THEN 5
                     WHEN 'Reversión de cobro de servicio' THEN 5
                     ELSE 6
                 END,
                 referenceId
    """)
    abstract suspend fun supplierAccountStatement(supplierId: String): List<AccountStatementRow>

    /** SQL-paged customer ledger with chronological running balance and full-ledger totals. */
    @Query("""
WITH ledger AS (
SELECT * FROM (
            SELECT COALESCE(c.openingBalanceAt, c.createdAt) AS occurredAt,
                   'Saldo inicial' AS operationType, c.id AS referenceId,
                   'Saldo pendiente al iniciar el registro' AS description,
                   c.openingBalanceCents AS debitCents, 0 AS creditCents
            FROM customers c
            WHERE c.id = :customerId AND c.openingBalanceCents > 0
            UNION ALL
            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial' ELSE 'Reversión de abono saldo inicial' END,
                   pay.id, pay.note,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN 0 ELSE -pay.amountCents END,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN pay.amountCents ELSE 0 END
            FROM customer_opening_balance_payments pay
            WHERE pay.customerId = :customerId
            UNION ALL
            SELECT s.createdAt AS occurredAt, 'Venta' AS operationType, s.id AS referenceId,
                   'Factura de venta' AS description,
                   (s.subtotalCents - s.discountCents + s.deliveryCents) AS debitCents, 0 AS creditCents
            FROM sales s
            WHERE s.customerId = :customerId
              AND (s.status != 'cancelled' OR EXISTS (
                  SELECT 1 FROM stock_movements sm
                  WHERE sm.sourceId = s.id AND sm.movementType = 'SALE_CANCEL'
              ))
            UNION ALL
            SELECT pay.paidAt,
                   CASE WHEN pay.amountCents < 0 THEN 'Reversión de abono' ELSE 'Abono' END,
                   pay.id, pay.note,
                   CASE WHEN pay.amountCents < 0 THEN -pay.amountCents ELSE 0 END,
                   CASE WHEN pay.amountCents > 0 THEN pay.amountCents ELSE 0 END
            FROM payments pay
            INNER JOIN sales s ON s.id = pay.saleId
            WHERE s.customerId = :customerId
            UNION ALL
            SELECT sc.performedAt, 'Servicio realizado', sc.id, sc.description, sc.amountCents, 0
            FROM service_charges sc
            WHERE sc.customerId = :customerId AND sc.status != 'voided'
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
            UNION ALL
            SELECT pay.paidAt, 'Cobro de servicio', pay.id, pay.note, 0, pay.amountCents
            FROM service_payments pay
            INNER JOIN service_charges sc ON sc.id = pay.chargeId
            WHERE sc.customerId = :customerId
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id)
            UNION ALL
            SELECT pay.reversedAt, 'Reversión de cobro de servicio', pay.id,
                   COALESCE(pay.reversalReason, 'Reversión'), pay.amountCents, 0
            FROM service_payments pay
            INNER JOIN service_charges sc ON sc.id = pay.chargeId
            WHERE sc.customerId = :customerId
              AND NOT EXISTS (SELECT 1 FROM sale_service_lines ssl WHERE ssl.legacyChargeId = sc.id) AND pay.reversedAt IS NOT NULL
            UNION ALL
            SELECT ret.createdAt, 'Devolución a crédito', ret.id, ret.reason, 0, ret.amountCents
            FROM sales_returns ret
            INNER JOIN sales s ON s.id = ret.saleId
            WHERE s.customerId = :customerId AND ret.settlement = 'credit'
            UNION ALL
            SELECT cancel.cancelledAt, 'Anulación de venta', s.id, 'Anulación de factura',
                   0, (s.subtotalCents - s.discountCents + s.deliveryCents)
            FROM (
                SELECT sourceId, MIN(createdAt) AS cancelledAt
                FROM stock_movements WHERE movementType = 'SALE_CANCEL'
                GROUP BY sourceId
            ) cancel
            INNER JOIN sales s ON s.id = cancel.sourceId
            WHERE s.customerId = :customerId
        )
        ORDER BY occurredAt,
                 CASE operationType
                     WHEN 'Saldo inicial' THEN 0
                     WHEN 'Venta' THEN 1
                     WHEN 'Servicio realizado' THEN 1
                     WHEN 'Compra' THEN 1
                     WHEN 'Abono saldo inicial' THEN 2
                     WHEN 'Abono' THEN 2
                     WHEN 'Pago' THEN 2
                     WHEN 'Cobro de servicio' THEN 2
                     WHEN 'Devolución a crédito' THEN 3
                     WHEN 'Anulación de venta' THEN 4
                     WHEN 'Anulación de compra' THEN 4
                     WHEN 'Reversión de abono saldo inicial' THEN 5
                     WHEN 'Reversión de abono' THEN 5
                     WHEN 'Reversión de pago' THEN 5
                     WHEN 'Reversión de cobro de servicio' THEN 5
                     ELSE 6
                 END,
                 referenceId
),
balances AS (
    SELECT ledger.*,
           SUM(debitCents - creditCents) OVER (
               ORDER BY occurredAt, CASE operationType
 WHEN 'Saldo inicial' THEN 0 WHEN 'Venta' THEN 1 WHEN 'Servicio realizado' THEN 1 WHEN 'Compra' THEN 1
 WHEN 'Abono saldo inicial' THEN 2 WHEN 'Abono' THEN 2 WHEN 'Pago' THEN 2 WHEN 'Cobro de servicio' THEN 2
 WHEN 'Devolución a crédito' THEN 3 WHEN 'Anulación de venta' THEN 4 WHEN 'Anulación de compra' THEN 4
 WHEN 'Reversión de abono saldo inicial' THEN 5 WHEN 'Reversión de abono' THEN 5
 WHEN 'Reversión de pago' THEN 5 WHEN 'Reversión de cobro de servicio' THEN 5 ELSE 6 END, referenceId
               ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
           ) AS balanceAfterCents,
           COUNT(*) OVER () AS totalRows,
           SUM(debitCents) OVER () AS totalDebitsCents,
           SUM(creditCents) OVER () AS totalCreditsCents
    FROM ledger
)
SELECT occurredAt, operationType, referenceId, description, debitCents, creditCents,
       balanceAfterCents, totalRows, totalDebitsCents, totalCreditsCents
FROM balances
ORDER BY occurredAt DESC, CASE operationType
 WHEN 'Saldo inicial' THEN 0 WHEN 'Venta' THEN 1 WHEN 'Servicio realizado' THEN 1 WHEN 'Compra' THEN 1
 WHEN 'Abono saldo inicial' THEN 2 WHEN 'Abono' THEN 2 WHEN 'Pago' THEN 2 WHEN 'Cobro de servicio' THEN 2
 WHEN 'Devolución a crédito' THEN 3 WHEN 'Anulación de venta' THEN 4 WHEN 'Anulación de compra' THEN 4
 WHEN 'Reversión de abono saldo inicial' THEN 5 WHEN 'Reversión de abono' THEN 5
 WHEN 'Reversión de pago' THEN 5 WHEN 'Reversión de cobro de servicio' THEN 5 ELSE 6 END DESC, referenceId DESC
LIMIT :limit OFFSET :offset
    """)
    abstract suspend fun customerAccountStatementPage(customerId: String, limit: Int, offset: Int): List<AccountStatementPageRow>

    /** SQL-paged supplier ledger with chronological running balance and full-ledger totals. */
    @Query("""
WITH ledger AS (
SELECT * FROM (
            SELECT COALESCE(s.openingBalanceAt, s.createdAt) AS occurredAt,
                   'Saldo inicial' AS operationType, s.id AS referenceId,
                   'Saldo pendiente al iniciar el registro' AS description,
                   s.openingBalanceCents AS debitCents, 0 AS creditCents
            FROM suppliers s
            WHERE s.id = :supplierId AND s.openingBalanceCents > 0
            UNION ALL
            SELECT pay.paidAt, CASE WHEN pay.reversalOfPaymentId IS NULL THEN 'Abono saldo inicial' ELSE 'Reversión de abono saldo inicial' END,
                   pay.id, pay.note,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN 0 ELSE -pay.amountCents END,
                   CASE WHEN pay.reversalOfPaymentId IS NULL THEN pay.amountCents ELSE 0 END
            FROM supplier_opening_balance_payments pay
            WHERE pay.supplierId = :supplierId
            UNION ALL
            SELECT p.createdAt AS occurredAt, 'Compra' AS operationType, p.id AS referenceId,
                   'Factura de compra' AS description,
                   (p.subtotalCents - p.discountCents) AS debitCents, 0 AS creditCents
            FROM purchases p
            WHERE p.supplierId = :supplierId
              AND (p.status != 'cancelled' OR EXISTS (
                  SELECT 1 FROM stock_movements sm
                  WHERE sm.sourceId = p.id AND sm.movementType = 'PURCHASE_CANCEL'
              ))
            UNION ALL
            SELECT pay.paidAt,
                   CASE WHEN pay.amountCents < 0 THEN 'Reversión de pago' ELSE 'Pago' END,
                   pay.id, pay.note,
                   CASE WHEN pay.amountCents < 0 THEN -pay.amountCents ELSE 0 END,
                   CASE WHEN pay.amountCents > 0 THEN pay.amountCents ELSE 0 END
            FROM supplier_payments pay
            INNER JOIN purchases p ON p.id = pay.purchaseId
            WHERE p.supplierId = :supplierId
            UNION ALL
            SELECT ret.createdAt, 'Devolución a crédito', ret.id, ret.reason, 0, ret.amountCents
            FROM purchase_returns ret
            INNER JOIN purchases p ON p.id = ret.purchaseId
            WHERE p.supplierId = :supplierId AND ret.settlement = 'credit'
            UNION ALL
            SELECT cancel.cancelledAt, 'Anulación de compra', p.id, 'Anulación de factura',
                   0, (p.subtotalCents - p.discountCents)
            FROM (
                SELECT sourceId, MIN(createdAt) AS cancelledAt
                FROM stock_movements WHERE movementType = 'PURCHASE_CANCEL'
                GROUP BY sourceId
            ) cancel
            INNER JOIN purchases p ON p.id = cancel.sourceId
            WHERE p.supplierId = :supplierId
        )
        ORDER BY occurredAt,
                 CASE operationType
                     WHEN 'Saldo inicial' THEN 0
                     WHEN 'Venta' THEN 1
                     WHEN 'Servicio realizado' THEN 1
                     WHEN 'Compra' THEN 1
                     WHEN 'Abono saldo inicial' THEN 2
                     WHEN 'Abono' THEN 2
                     WHEN 'Pago' THEN 2
                     WHEN 'Cobro de servicio' THEN 2
                     WHEN 'Devolución a crédito' THEN 3
                     WHEN 'Anulación de venta' THEN 4
                     WHEN 'Anulación de compra' THEN 4
                     WHEN 'Reversión de abono saldo inicial' THEN 5
                     WHEN 'Reversión de abono' THEN 5
                     WHEN 'Reversión de pago' THEN 5
                     WHEN 'Reversión de cobro de servicio' THEN 5
                     ELSE 6
                 END,
                 referenceId
),
balances AS (
    SELECT ledger.*,
           SUM(debitCents - creditCents) OVER (
               ORDER BY occurredAt, CASE operationType
 WHEN 'Saldo inicial' THEN 0 WHEN 'Venta' THEN 1 WHEN 'Servicio realizado' THEN 1 WHEN 'Compra' THEN 1
 WHEN 'Abono saldo inicial' THEN 2 WHEN 'Abono' THEN 2 WHEN 'Pago' THEN 2 WHEN 'Cobro de servicio' THEN 2
 WHEN 'Devolución a crédito' THEN 3 WHEN 'Anulación de venta' THEN 4 WHEN 'Anulación de compra' THEN 4
 WHEN 'Reversión de abono saldo inicial' THEN 5 WHEN 'Reversión de abono' THEN 5
 WHEN 'Reversión de pago' THEN 5 WHEN 'Reversión de cobro de servicio' THEN 5 ELSE 6 END, referenceId
               ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
           ) AS balanceAfterCents,
           COUNT(*) OVER () AS totalRows,
           SUM(debitCents) OVER () AS totalDebitsCents,
           SUM(creditCents) OVER () AS totalCreditsCents
    FROM ledger
)
SELECT occurredAt, operationType, referenceId, description, debitCents, creditCents,
       balanceAfterCents, totalRows, totalDebitsCents, totalCreditsCents
FROM balances
ORDER BY occurredAt DESC, CASE operationType
 WHEN 'Saldo inicial' THEN 0 WHEN 'Venta' THEN 1 WHEN 'Servicio realizado' THEN 1 WHEN 'Compra' THEN 1
 WHEN 'Abono saldo inicial' THEN 2 WHEN 'Abono' THEN 2 WHEN 'Pago' THEN 2 WHEN 'Cobro de servicio' THEN 2
 WHEN 'Devolución a crédito' THEN 3 WHEN 'Anulación de venta' THEN 4 WHEN 'Anulación de compra' THEN 4
 WHEN 'Reversión de abono saldo inicial' THEN 5 WHEN 'Reversión de abono' THEN 5
 WHEN 'Reversión de pago' THEN 5 WHEN 'Reversión de cobro de servicio' THEN 5 ELSE 6 END DESC, referenceId DESC
LIMIT :limit OFFSET :offset
    """)
    abstract suspend fun supplierAccountStatementPage(supplierId: String, limit: Int, offset: Int): List<AccountStatementPageRow>

    /** Returns only reversal IDs; never loads every customer payment into the statement UI. */
    @Query("""
        SELECT reversalOfPaymentId AS paymentId
        FROM customer_opening_balance_payments
        WHERE customerId = :customerId AND reversalOfPaymentId IS NOT NULL
        UNION
        SELECT SUBSTR(pay.externalReference, 10) AS paymentId
        FROM payments pay
        INNER JOIN sales s ON s.id = pay.saleId
        WHERE s.customerId = :customerId AND pay.externalReference LIKE 'REVERSAL:%'
    """)
    abstract suspend fun customerReversedPaymentIds(customerId: String): List<String>

    /** Returns only reversal IDs; never loads every supplier payment into the statement UI. */
    @Query("""
        SELECT reversalOfPaymentId AS paymentId
        FROM supplier_opening_balance_payments
        WHERE supplierId = :supplierId AND reversalOfPaymentId IS NOT NULL
        UNION
        SELECT SUBSTR(pay.externalReference, 10) AS paymentId
        FROM supplier_payments pay
        INNER JOIN purchases p ON p.id = pay.purchaseId
        WHERE p.supplierId = :supplierId AND pay.externalReference LIKE 'REVERSAL:%'
    """)
    abstract suspend fun supplierReversedPaymentIds(supplierId: String): List<String>

    @Query("""
        SELECT c.id AS id, c.name AS name, c.openingBalanceCents AS openingBalanceCents,
               COALESCE(SUM(pay.amountCents), 0) AS paidCents,
               c.openingBalanceCents - COALESCE(SUM(pay.amountCents), 0) AS balanceCents
        FROM customers c
        LEFT JOIN customer_opening_balance_payments pay ON pay.customerId = c.id
        GROUP BY c.id
        HAVING c.openingBalanceCents - COALESCE(SUM(pay.amountCents), 0) > 0
        ORDER BY c.name COLLATE NOCASE
    """)
    abstract suspend fun openCustomerOpeningBalances(): List<OpeningBalanceAccountRow>

    @Query("""
        SELECT s.id AS id, s.name AS name, s.openingBalanceCents AS openingBalanceCents,
               COALESCE(SUM(pay.amountCents), 0) AS paidCents,
               s.openingBalanceCents - COALESCE(SUM(pay.amountCents), 0) AS balanceCents
        FROM suppliers s
        LEFT JOIN supplier_opening_balance_payments pay ON pay.supplierId = s.id
        GROUP BY s.id
        HAVING s.openingBalanceCents - COALESCE(SUM(pay.amountCents), 0) > 0
        ORDER BY s.name COLLATE NOCASE
    """)
    abstract suspend fun openSupplierOpeningBalances(): List<OpeningBalanceAccountRow>

    @Query("SELECT * FROM customers WHERE id = :customerId LIMIT 1")
    abstract suspend fun findCustomer(customerId: String): CustomerEntity?

    @Query("SELECT * FROM suppliers WHERE id = :supplierId LIMIT 1")
    abstract suspend fun findSupplier(supplierId: String): SupplierEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertOpeningBalanceAdjustment(adjustment: OpeningBalanceAdjustmentEntity)

    @Query("""
        SELECT * FROM opening_balance_adjustments
        WHERE accountType = :accountType AND accountId = :accountId
        ORDER BY changedAt DESC, id DESC
    """)
    abstract suspend fun openingBalanceAdjustmentHistory(
        accountType: String,
        accountId: String
    ): List<OpeningBalanceAdjustmentEntity>

    @Query("SELECT * FROM products WHERE id = :productId LIMIT 1")
    abstract suspend fun findProduct(productId: String): ProductEntity?

    @Transaction
    open suspend fun registerProductBarcode(productId: String, barcode: String, createdAt: String) {
        val normalized = barcode.trim()
        require(normalized.isNotEmpty()) { "El código de barras no puede estar vacío." }
        require(normalized.length <= 100) { "El código de barras supera los 100 caracteres." }
        findProduct(productId) ?: throw IllegalArgumentException("El producto no existe.")
        val owner = productIdForBarcode(normalized)
        require(owner == null || owner == productId) {
            "Este código de barras ya está asignado a otro producto."
        }
        if (owner == null) {
            insertProductBarcode(ProductBarcodeEntity(normalized, productId, createdAt))
        }
    }

    @Query("SELECT * FROM purchases WHERE id = :purchaseId LIMIT 1")
    abstract suspend fun findPurchase(purchaseId: String): PurchaseEntity?

    @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
    abstract suspend fun findSale(saleId: String): SaleEntity?

    @Query("SELECT * FROM payments WHERE saleId = :saleId ORDER BY paidAt DESC")
    abstract suspend fun paymentsForSale(saleId: String): List<PaymentEntity>

    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE")
    abstract suspend fun allCustomers(): List<CustomerEntity>

    @Query("""
        SELECT p.* FROM products p
        INNER JOIN sale_lines sl ON sl.productId = p.id
        INNER JOIN sales s ON s.id = sl.saleId
        WHERE p.active = 1 AND s.status != 'cancelled'
        GROUP BY p.id
        ORDER BY MAX(s.createdAt) DESC, p.name COLLATE NOCASE
        LIMIT :limit
    """)
    abstract suspend fun recentlySoldProducts(limit: Int): List<ProductEntity>

    /**
     * Suggests in-stock products frequently purchased in the same historical sales
     * as any product already in the cart. This is read-only and needs no schema change.
     */
    @Query("""
        SELECT candidate.* FROM products candidate
        INNER JOIN sale_lines candidateLine ON candidateLine.productId = candidate.id
        INNER JOIN sales coSale ON coSale.id = candidateLine.saleId
        INNER JOIN sale_lines anchorLine ON anchorLine.saleId = coSale.id
        WHERE anchorLine.productId IN (:cartProductIds)
          AND candidate.id NOT IN (:cartProductIds)
          AND candidate.active = 1
          AND candidate.stockMilliUnits > 0
          AND coSale.status != 'cancelled'
        GROUP BY candidate.id
        ORDER BY COUNT(DISTINCT coSale.id) DESC,
                 MAX(coSale.createdAt) DESC,
                 candidate.name COLLATE NOCASE
        LIMIT :limit
    """)
    abstract suspend fun productsOftenBoughtWith(
        cartProductIds: List<String>,
        limit: Int
    ): List<ProductEntity>

    @Query("SELECT * FROM products WHERE active = 1 ORDER BY name COLLATE NOCASE")
    abstract suspend fun activeProducts(): List<ProductEntity>

    @Query("SELECT * FROM products ORDER BY active DESC, name COLLATE NOCASE")
    abstract suspend fun allProducts(): List<ProductEntity>


    @Query("SELECT * FROM sales WHERE balanceCents > 0 AND status != 'cancelled' ORDER BY CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, createdAt DESC")
    abstract suspend fun openReceivables(): List<SaleEntity>

    @Query("SELECT * FROM sales WHERE balanceCents > 0 AND status != 'cancelled' AND dueAt IS NOT NULL AND dueAt < :today ORDER BY dueAt ASC")
    abstract suspend fun overdueReceivables(today: String): List<SaleEntity>

    /**
     * Invoice-level accounts-receivable aging. Days overdue are counted from dueAt,
     * not the sale date; invoices without a due date remain explicitly unaged.
     */
    @Query("""
        SELECT * FROM (
            SELECT s.id AS saleId, s.customerId AS customerId,
                   COALESCE(c.name, 'Venta directa') AS customerName,
                   s.createdAt AS saleDate, s.dueAt AS dueDate,
                   s.currencyCode AS currencyCode,
                    (s.totalCents + COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                        WHERE ret.saleId = s.id
                          AND ret.createdAt >= date(:today, '+1 day') || 'T00:00:00'), 0)) AS totalCents,
                    (COALESCE((SELECT SUM(pay.amountCents) FROM payments pay
                        WHERE pay.saleId = s.id
                          AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0)
                     - COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                        WHERE ret.saleId = s.id AND ret.settlement = 'refund'
                          AND ret.createdAt < date(:today, '+1 day') || 'T00:00:00'), 0)) AS paidCents,
                    (s.totalCents + COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                        WHERE ret.saleId = s.id
                          AND ret.createdAt >= date(:today, '+1 day') || 'T00:00:00'), 0))
                    - (COALESCE((SELECT SUM(pay.amountCents) FROM payments pay
                        WHERE pay.saleId = s.id
                          AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0)
                       - COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                          WHERE ret.saleId = s.id AND ret.settlement = 'refund'
                            AND ret.createdAt < date(:today, '+1 day') || 'T00:00:00'), 0)) AS balanceCents,
                    CASE WHEN s.dueAt IS NOT NULL AND substr(s.dueAt, 1, 10) < :today
                         THEN CAST(julianday(:today) - julianday(substr(s.dueAt, 1, 10)) AS INTEGER)
                         ELSE 0 END AS overdueDays,
                    'Factura' AS sourceType
             FROM sales s
             LEFT JOIN customers c ON c.id = s.customerId
             WHERE s.createdAt < date(:today, '+1 day') || 'T00:00:00'
               AND (s.totalCents + COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                   WHERE ret.saleId = s.id
                     AND ret.createdAt >= date(:today, '+1 day') || 'T00:00:00'), 0))
                   > (COALESCE((SELECT SUM(pay.amountCents) FROM payments pay
                       WHERE pay.saleId = s.id
                         AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0)
                      - COALESCE((SELECT SUM(ret.amountCents) FROM sales_returns ret
                         WHERE ret.saleId = s.id AND ret.settlement = 'refund'
                           AND ret.createdAt < date(:today, '+1 day') || 'T00:00:00'), 0))
               AND s.status != 'cancelled'

            UNION ALL

            SELECT 'OPENING-' || c.id AS saleId, c.id AS customerId, c.name AS customerName,
                   COALESCE(c.openingBalanceAt, substr(c.createdAt, 1, 10)) AS saleDate,
                   COALESCE(c.openingBalanceAt, substr(c.createdAt, 1, 10)) AS dueDate,
                   c.currencyCode AS currencyCode,
                   c.openingBalanceCents AS totalCents,
                   COALESCE((SELECT SUM(pay.amountCents) FROM customer_opening_balance_payments pay
                       WHERE pay.customerId = c.id
                         AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0) AS paidCents,
                   c.openingBalanceCents - COALESCE((SELECT SUM(pay.amountCents) FROM customer_opening_balance_payments pay
                       WHERE pay.customerId = c.id
                         AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0) AS balanceCents,
                   CASE WHEN COALESCE(c.openingBalanceAt, substr(c.createdAt, 1, 10)) < :today
                        THEN CAST(julianday(:today) - julianday(COALESCE(c.openingBalanceAt, substr(c.createdAt, 1, 10))) AS INTEGER)
                        ELSE 0 END AS overdueDays,
                   'Saldo inicial' AS sourceType
            FROM customers c
            WHERE c.openingBalanceCents > COALESCE((SELECT SUM(pay.amountCents)
                FROM customer_opening_balance_payments pay
                WHERE pay.customerId = c.id
                  AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0)
              AND COALESCE(c.openingBalanceAt, substr(c.createdAt, 1, 10)) <= :today
        )
        ORDER BY CASE WHEN sourceType = 'Saldo inicial' THEN 0
                      WHEN dueDate IS NULL THEN 2
                      WHEN substr(dueDate, 1, 10) >= :today THEN 1 ELSE 0 END,
                 dueDate ASC, customerName COLLATE NOCASE, saleDate ASC
    """)
    abstract suspend fun receivablesAging(today: String): List<ReceivableAgingRow>

    /**
     * Supplier payable aging from the existing purchase/payment ledgers.
     * Payment rows are summed through the requested cutoff; negative compensating
     * entries therefore reverse prior payments without rewriting historical rows.
     * Opening balances use their own dated payment ledger.
     */
    @Query("""
        SELECT * FROM (
            SELECT p.id AS purchaseId, p.supplierId AS supplierId,
                   COALESCE(s.name, 'Proveedor no asignado') AS supplierName,
                   p.createdAt AS purchaseDate, p.dueAt AS dueDate,
                   p.currencyCode AS currencyCode,
                   (p.totalCents + COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                       WHERE ret.purchaseId = p.id
                         AND ret.createdAt >= date(:today, '+1 day') || 'T00:00:00'), 0)) AS totalCents,
                   (COALESCE((SELECT SUM(pay.amountCents) FROM supplier_payments pay
                       WHERE pay.purchaseId = p.id
                         AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0) - COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                       WHERE ret.purchaseId = p.id AND ret.settlement = 'refund'
                         AND ret.createdAt < date(:today, '+1 day') || 'T00:00:00'), 0)) AS paidCents,
                   (p.totalCents + COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                       WHERE ret.purchaseId = p.id
                         AND ret.createdAt >= date(:today, '+1 day') || 'T00:00:00'), 0))
                   - (COALESCE((SELECT SUM(pay.amountCents) FROM supplier_payments pay
                       WHERE pay.purchaseId = p.id
                         AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0) - COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                       WHERE ret.purchaseId = p.id AND ret.settlement = 'refund'
                         AND ret.createdAt < date(:today, '+1 day') || 'T00:00:00'), 0)) AS balanceCents,
                   CASE WHEN p.dueAt IS NOT NULL AND substr(p.dueAt, 1, 10) < :today
                        THEN CAST(julianday(:today) - julianday(substr(p.dueAt, 1, 10)) AS INTEGER)
                        ELSE 0 END AS overdueDays,
                   'Factura' AS sourceType
            FROM purchases p
            LEFT JOIN suppliers s ON s.id = p.supplierId
            WHERE p.status != 'cancelled'
              AND (p.totalCents + COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                  WHERE ret.purchaseId = p.id
                    AND ret.createdAt >= date(:today, '+1 day') || 'T00:00:00'), 0)) > (
                  COALESCE((SELECT SUM(pay.amountCents) FROM supplier_payments pay
                      WHERE pay.purchaseId = p.id
                        AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0)
                  - COALESCE((SELECT SUM(ret.amountCents) FROM purchase_returns ret
                      WHERE ret.purchaseId = p.id AND ret.settlement = 'refund'
                        AND ret.createdAt < date(:today, '+1 day') || 'T00:00:00'), 0)
              )

            UNION ALL

            SELECT 'OPENING-' || s.id AS purchaseId, s.id AS supplierId, s.name AS supplierName,
                   COALESCE(s.openingBalanceAt, substr(s.createdAt, 1, 10)) AS purchaseDate,
                   COALESCE(s.openingBalanceAt, substr(s.createdAt, 1, 10)) AS dueDate,
                   s.currencyCode AS currencyCode,
                   s.openingBalanceCents AS totalCents,
                   COALESCE((SELECT SUM(pay.amountCents) FROM supplier_opening_balance_payments pay
                       WHERE pay.supplierId = s.id
                         AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0) AS paidCents,
                   s.openingBalanceCents - COALESCE((SELECT SUM(pay.amountCents) FROM supplier_opening_balance_payments pay
                       WHERE pay.supplierId = s.id
                         AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0) AS balanceCents,
                   CASE WHEN COALESCE(s.openingBalanceAt, substr(s.createdAt, 1, 10)) < :today
                        THEN CAST(julianday(:today) - julianday(COALESCE(s.openingBalanceAt, substr(s.createdAt, 1, 10))) AS INTEGER)
                        ELSE 0 END AS overdueDays,
                   'Saldo inicial' AS sourceType
            FROM suppliers s
            WHERE s.openingBalanceCents > COALESCE((SELECT SUM(pay.amountCents)
                FROM supplier_opening_balance_payments pay
                WHERE pay.supplierId = s.id
                  AND pay.paidAt < date(:today, '+1 day') || 'T00:00:00'), 0)
              AND COALESCE(s.openingBalanceAt, substr(s.createdAt, 1, 10)) <= :today
        )
        ORDER BY CASE WHEN sourceType = 'Saldo inicial' THEN 0
                      WHEN dueDate IS NULL THEN 2
                      WHEN substr(dueDate, 1, 10) >= :today THEN 1 ELSE 0 END,
                 dueDate ASC, supplierName COLLATE NOCASE, purchaseDate ASC
    """)
    abstract suspend fun payablesAging(today: String): List<PayableAgingRow>

    @Query("SELECT * FROM purchases WHERE balanceCents > 0 AND status != 'cancelled' ORDER BY CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, createdAt DESC")
    abstract suspend fun openPayables(): List<PurchaseEntity>

    @Query("SELECT * FROM supplier_payments WHERE purchaseId = :purchaseId ORDER BY paidAt DESC")
    abstract suspend fun supplierPaymentsForPurchase(purchaseId: String): List<SupplierPaymentEntity>

    @Query("SELECT * FROM supplier_payments WHERE id = :paymentId LIMIT 1")
    abstract suspend fun supplierPaymentById(paymentId: String): SupplierPaymentEntity?

    @Query("SELECT * FROM supplier_payments WHERE externalReference = :reference LIMIT 1")
    abstract suspend fun supplierPaymentByExternalReference(reference: String): SupplierPaymentEntity?

    @Query("""
        SELECT pay.* FROM supplier_payments pay
        INNER JOIN purchases p ON p.id = pay.purchaseId
        WHERE p.supplierId = :supplierId
        ORDER BY pay.paidAt, pay.id
    """)
    abstract suspend fun allSupplierPaymentsForSupplier(supplierId: String): List<SupplierPaymentEntity>

    @Query("SELECT COUNT(*) FROM supplier_payments WHERE externalReference = :reference")
    abstract suspend fun supplierPaymentReferenceCount(reference: String): Int

    /** Reverses a supplier payment by appending a negative ledger entry; the original row is retained. */
    @Transaction
    open suspend fun reverseSupplierPayment(
        paymentId: String, reversedAt: String, reason: String
    ): Boolean {
        require(reason.isNotBlank()) { "Indica el motivo de la reversión." }
        val original = supplierPaymentById(paymentId)
            ?: throw IllegalArgumentException("No se encontró el pago original.")
        val purchase = findPurchase(original.purchaseId)
            ?: throw IllegalArgumentException("La compra asociada ya no existe.")
        val originalBankMovement = verifiedOriginalPaymentBankMovement(original.paymentMethod, "supplier-payment:${original.id}", "SUPPLIER_PAYMENT", original.id, "SUPPLIER_PAYMENT")
        if (originalBankMovement != null) {
            val account = bankAccountById(originalBankMovement.bankAccountId)
                ?: throw IllegalArgumentException("La cuenta bancaria del pago original ya no existe.")
            requireBankCurrencyMatch(account, purchase.currencyCode, "la reversión del pago de compra")
        }
        val reversalReference = "REVERSAL:$paymentId"
        val existingReversal = supplierPaymentByExternalReference(reversalReference)
        if (existingReversal != null) {
            require(existingReversal.purchaseId == original.purchaseId &&
                existingReversal.amountCents == -original.amountCents &&
                existingReversal.paidAt == reversedAt &&
                existingReversal.note == "REVERSIÓN de pago ${original.id}: ${reason.trim()}" &&
                existingReversal.paymentMethod == original.paymentMethod
            ) { "La reversión ya existe con datos diferentes." }
            requireExactPaymentReversalMovement(
                bankAccountMovementByReference("SUPPLIER_PAYMENT", original.id, "SUPPLIER_PAYMENT"),
                original.id, "SUPPLIER_PAYMENT_REVERSAL", reversedAt
            )
            return true
        }
        requireOpenPeriod(reversedAt, purchase.currencyCode)
        require(original.amountCents > 0L && !original.externalReference.orEmpty().startsWith("REVERSAL:")) {
            "Solo se puede revertir un pago original."
        }
        require(reversedAt >= original.paidAt) {
            "La reversión no puede tener fecha anterior al pago original."
        }
        require(supplierPaymentReferenceCount(reversalReference) == 0) {
            "Este pago ya fue revertido."
        }
        require(purchase.status != "cancelled") { "No se puede revertir un pago de una compra anulada." }
        require(purchase.paidCents >= original.amountCents) {
            "El saldo aplicado no permite revertir este pago."
        }
        val nextPaid = purchase.paidCents - original.amountCents
        val nextBalance = purchase.totalCents - nextPaid
        require(nextPaid >= 0L && nextBalance >= 0L) { "La reversión produciría saldos inconsistentes." }
        insertSupplierPayment(SupplierPaymentEntity(
            id = UUID.randomUUID().toString(),
            purchaseId = original.purchaseId,
            amountCents = -original.amountCents,
            paidAt = reversedAt,
            note = "REVERSIÓN de pago ${original.id}: ${reason.trim()}",
            externalReference = reversalReference,
            paymentMethod = original.paymentMethod
        ))
        if (originalBankMovement != null) {
            recordBankAccountMovement(
                BankAccountMovementEntity(
                    id = "supplier-payment-reversal:" + original.id,
                    bankAccountId = originalBankMovement.bankAccountId,
                    movementType = "SUPPLIER_PAYMENT_REVERSAL",
                    referenceType = "SUPPLIER_PAYMENT_REVERSAL",
                    referenceId = original.id,
                    amountCents = -originalBankMovement.amountCents,
                    occurredAt = reversedAt,
                    createdAt = reversedAt,
                    reversalOfMovementId = originalBankMovement.id
                )
            )
        }
        val nextStatus = if (nextPaid == 0L) "open" else "partial"
        check(updatePurchasePayment(original.purchaseId, nextPaid, nextBalance, nextStatus) == 1) {
            "No se pudo actualizar el saldo de la compra tras la reversión."
        }
        return true
    }

    @Query("SELECT * FROM payments WHERE saleId = :saleId ORDER BY paidAt DESC")
    abstract suspend fun paymentHistoryForSale(saleId: String): List<PaymentEntity>

    @Query("""
        SELECT pay.* FROM payments pay
        INNER JOIN sales sale ON sale.id = pay.saleId
        WHERE sale.customerId = :customerId
        ORDER BY pay.paidAt, pay.id
    """)
    abstract suspend fun allPaymentsForCustomer(customerId: String): List<PaymentEntity>

    @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
    abstract suspend fun saleById(saleId: String): SaleEntity?

    @Query("SELECT COUNT(*) FROM sales_returns WHERE saleId = :saleId")
    abstract suspend fun saleReturnCount(saleId: String): Int

    @Query("SELECT * FROM sales_returns WHERE id = :returnId LIMIT 1")
    abstract suspend fun saleReturnById(returnId: String): SaleReturnEntity?

    @Query("UPDATE sales_returns SET refundStatus = 'completed', refundCompletedAt = :completedAt, paymentMethod = :paymentMethod WHERE id = :returnId AND settlement = 'refund' AND refundStatus = 'pending'")
    abstract suspend fun markSaleRefundCompleted(returnId: String, completedAt: String, paymentMethod: String): Int

    @Transaction
    open suspend fun completeSaleRefund(
        returnId: String, completedAt: String, paymentMethod: String, bankAccountId: String? = null
    ) {
        val refund = saleReturnById(returnId) ?: throw IllegalArgumentException("La devolución de venta no existe.")
        require(refund.settlement == "refund") { "La devolución no genera un reembolso." }
        if (refund.refundStatus == "completed") {
            require(refund.refundCompletedAt == completedAt && refund.paymentMethod == paymentMethod) {
                "El reembolso ya fue completado con otros datos."
            }
            require(paymentMethod in setOf("Efectivo", "Transferencia")) {
                "El método de reembolso registrado no es válido."
            }
            val existingMovement = bankAccountMovementByReference(
                "SALE_REFUND", returnId, "SALE_REFUND"
            )
            if (paymentMethod == "Transferencia") {
                val selectedBank = bankAccountId?.let {
                    bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.")
                } ?: throw IllegalArgumentException("Selecciona la cuenta bancaria del reembolso.")
                val sale = findSale(refund.saleId)
                    ?: throw IllegalArgumentException("La venta de origen no existe.")
                requireBankCurrencyMatch(selectedBank, sale.currencyCode, "el reembolso de venta")
                require(existingMovement != null &&
                    existingMovement.id == "sale-refund:$returnId" &&
                    existingMovement.bankAccountId == bankAccountId &&
                    existingMovement.movementType == "SALE_REFUND" &&
                    existingMovement.referenceType == "SALE_REFUND" &&
                    existingMovement.referenceId == returnId &&
                    existingMovement.amountCents == -refund.amountCents &&
                    existingMovement.occurredAt == completedAt &&
                    existingMovement.createdAt == completedAt &&
                    existingMovement.reversalOfMovementId == null) {
                    "El reembolso bancario existente no coincide exactamente con la operación."
                }
            } else {
                require(bankAccountId == null && existingMovement == null) {
                    "El reembolso en efectivo no debe tener un movimiento bancario asociado."
                }
            }
            return
        }
        require(refund.refundStatus == "pending") { "El estado del reembolso no es válido." }
        require(paymentMethod in setOf("Efectivo", "Transferencia")) { "Selecciona un método válido para el reembolso." }
        require(if (paymentMethod == "Transferencia") !bankAccountId.isNullOrBlank() else bankAccountId == null) {
            "Selecciona la cuenta bancaria desde la que se realizará el reembolso."
        }
        val selectedBank = bankAccountId?.let { bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.") }
        require(selectedBank == null || selectedBank.active) { "La cuenta bancaria seleccionada está inactiva." }
        if (selectedBank != null) {
            val sale = findSale(refund.saleId) ?: throw IllegalArgumentException("La venta de origen no existe.")
            requireBankCurrencyMatch(selectedBank, sale.currencyCode, "el reembolso de venta")
        }
        require(completedAt >= refund.createdAt) { "La fecha del reembolso no puede ser anterior a la devolución." }
        val saleForPeriod = findSale(refund.saleId) ?: throw IllegalArgumentException("La venta de origen no existe.")
        requireOpenPeriod(completedAt, saleForPeriod.currencyCode)
        check(markSaleRefundCompleted(returnId, completedAt, paymentMethod) == 1) {
            "No se pudo confirmar el reembolso de la venta."
        }
        if (bankAccountId != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "sale-refund:" + returnId, bankAccountId = bankAccountId,
                movementType = "SALE_REFUND", referenceType = "SALE_REFUND",
                referenceId = returnId, amountCents = -refund.amountCents,
                occurredAt = completedAt, createdAt = completedAt
            )
        )
    }

    @Query("SELECT * FROM sale_return_lines WHERE returnId = :returnId ORDER BY id")
    abstract suspend fun saleReturnLinesById(returnId: String): List<SaleReturnLineEntity>

    @Query("SELECT * FROM sales_returns WHERE saleId = :saleId ORDER BY createdAt DESC")
    abstract suspend fun saleReturnsForSale(saleId: String): List<SaleReturnEntity>

    @Query("SELECT COUNT(*) FROM payments WHERE saleId = :saleId")
    abstract suspend fun salePaymentCount(saleId: String): Int

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM payments WHERE saleId = :saleId")
    abstract suspend fun netSalePaymentsCents(saleId: String): Long

    @Query("SELECT COUNT(*) FROM supplier_payments WHERE purchaseId = :purchaseId")
    abstract suspend fun purchasePaymentCount(purchaseId: String): Int

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM supplier_payments WHERE purchaseId = :purchaseId")
    abstract suspend fun netPurchasePaymentsCents(purchaseId: String): Long

    @Query("SELECT * FROM purchase_lines WHERE purchaseId = :purchaseId")
    abstract suspend fun purchaseLinesForPurchase(purchaseId: String): List<PurchaseLineEntity>

    @Query("SELECT * FROM purchase_lines WHERE id = :lineId LIMIT 1")
    abstract suspend fun purchaseLineById(lineId: String): PurchaseLineEntity?

    @Transaction
    open suspend fun purchaseLineNetAmountCents(purchaseId: String, lineId: String): Long {
        val purchase = findPurchase(purchaseId) ?: throw IllegalArgumentException("La compra no existe.")
        val lines = purchaseLinesForPurchase(purchaseId)
        val line = lines.firstOrNull { it.id == lineId }
            ?: throw IllegalArgumentException("La línea de compra no existe.")
        return discountedLineAmountCents(
            purchase.subtotalCents, purchase.discountCents,
            lines.map { it.id to it.lineTotalCents }, line.id
        )
    }

    @Query("SELECT COALESCE(SUM(quantityMilliUnits), 0) FROM purchase_return_lines WHERE purchaseLineId = :lineId")
    abstract suspend fun returnedQuantityForPurchaseLine(lineId: String): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM purchase_return_lines WHERE purchaseLineId = :lineId")
    abstract suspend fun returnedAmountForPurchaseLine(lineId: String): Long

    @Query("SELECT COUNT(*) FROM purchase_returns WHERE purchaseId = :purchaseId")
    abstract suspend fun purchaseReturnCount(purchaseId: String): Int

    @Query("SELECT * FROM purchase_returns WHERE id = :returnId LIMIT 1")
    abstract suspend fun purchaseReturnById(returnId: String): PurchaseReturnEntity?

    @Query("UPDATE purchase_returns SET refundStatus = 'completed', refundCompletedAt = :completedAt, paymentMethod = :paymentMethod WHERE id = :returnId AND settlement = 'refund' AND refundStatus = 'pending'")
    abstract suspend fun markPurchaseRefundCompleted(returnId: String, completedAt: String, paymentMethod: String): Int

    @Transaction
    open suspend fun completePurchaseRefund(
        returnId: String, completedAt: String, paymentMethod: String, bankAccountId: String? = null
    ) {
        val refund = purchaseReturnById(returnId) ?: throw IllegalArgumentException("La devolución al proveedor no existe.")
        require(refund.settlement == "refund") { "La devolución no genera un reembolso." }
        if (refund.refundStatus == "completed") {
            require(refund.refundCompletedAt == completedAt && refund.paymentMethod == paymentMethod) {
                "El reembolso ya fue completado con otros datos."
            }
            require(paymentMethod in setOf("Efectivo", "Transferencia")) {
                "El método de reembolso registrado no es válido."
            }
            val existingMovement = bankAccountMovementByReference(
                "PURCHASE_REFUND", returnId, "PURCHASE_REFUND"
            )
            if (paymentMethod == "Transferencia") {
                val selectedBank = bankAccountId?.let {
                    bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.")
                } ?: throw IllegalArgumentException("Selecciona la cuenta bancaria del reembolso.")
                val purchase = findPurchase(refund.purchaseId)
                    ?: throw IllegalArgumentException("La compra de origen no existe.")
                requireBankCurrencyMatch(selectedBank, purchase.currencyCode, "el reembolso de compra")
                require(existingMovement != null &&
                    existingMovement.id == "purchase-refund:$returnId" &&
                    existingMovement.bankAccountId == bankAccountId &&
                    existingMovement.movementType == "PURCHASE_REFUND" &&
                    existingMovement.referenceType == "PURCHASE_REFUND" &&
                    existingMovement.referenceId == returnId &&
                    existingMovement.amountCents == refund.amountCents &&
                    existingMovement.occurredAt == completedAt &&
                    existingMovement.createdAt == completedAt &&
                    existingMovement.reversalOfMovementId == null) {
                    "El reembolso bancario existente no coincide exactamente con la operación."
                }
            } else {
                require(bankAccountId == null && existingMovement == null) {
                    "El reembolso en efectivo no debe tener un movimiento bancario asociado."
                }
            }
            return
        }
        require(refund.refundStatus == "pending") { "El estado del reembolso no es válido." }
        require(paymentMethod in setOf("Efectivo", "Transferencia")) { "Selecciona un método válido para el reembolso." }
        require(if (paymentMethod == "Transferencia") !bankAccountId.isNullOrBlank() else bankAccountId == null) {
            "Selecciona la cuenta bancaria donde se recibirá el reembolso."
        }
        val selectedBank = bankAccountId?.let { bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.") }
        require(selectedBank == null || selectedBank.active) { "La cuenta bancaria seleccionada está inactiva." }
        if (selectedBank != null) {
            val purchase = findPurchase(refund.purchaseId) ?: throw IllegalArgumentException("La compra de origen no existe.")
            requireBankCurrencyMatch(selectedBank, purchase.currencyCode, "el reembolso de compra")
        }
        require(completedAt >= refund.createdAt) { "La fecha del reembolso no puede ser anterior a la devolución." }
        val purchaseForPeriod = findPurchase(refund.purchaseId) ?: throw IllegalArgumentException("La compra de origen no existe.")
        requireOpenPeriod(completedAt, purchaseForPeriod.currencyCode)
        check(markPurchaseRefundCompleted(returnId, completedAt, paymentMethod) == 1) {
            "No se pudo confirmar el reembolso del proveedor."
        }
        if (bankAccountId != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "purchase-refund:" + returnId, bankAccountId = bankAccountId,
                movementType = "PURCHASE_REFUND", referenceType = "PURCHASE_REFUND",
                referenceId = returnId, amountCents = refund.amountCents,
                occurredAt = completedAt, createdAt = completedAt
            )
        )
    }

    @Query("SELECT * FROM purchase_return_lines WHERE returnId = :returnId ORDER BY id")
    abstract suspend fun purchaseReturnLinesById(returnId: String): List<PurchaseReturnLineEntity>

    @Query("SELECT * FROM purchase_returns WHERE purchaseId = :purchaseId ORDER BY createdAt DESC")
    abstract suspend fun purchaseReturnsForPurchase(purchaseId: String): List<PurchaseReturnEntity>

    @Query("UPDATE purchases SET totalCents = :total, paidCents = :paid, balanceCents = :balance, status = :status WHERE id = :purchaseId")
    abstract suspend fun applyReturnToPurchase(purchaseId: String, total: Long, paid: Long, balance: Long, status: String): Int

    @Query("UPDATE sales SET status = 'cancelled', balanceCents = 0 WHERE id = :saleId AND status != 'cancelled'")
    abstract suspend fun markSaleCancelled(saleId: String): Int

    @Query("UPDATE purchases SET status = 'cancelled', balanceCents = 0 WHERE id = :purchaseId AND status != 'cancelled'")
    abstract suspend fun markPurchaseCancelled(purchaseId: String): Int

    @Query("SELECT * FROM stock_movements WHERE sourceId = :purchaseId AND movementType = 'PURCHASE' ORDER BY productId")
    abstract suspend fun purchaseCostMovements(purchaseId: String): List<StockMovementEntity>

    @Query("""
        SELECT EXISTS(
            SELECT 1 FROM stock_movements later
            WHERE later.productId = :productId
              AND later.rowid > (SELECT original.rowid FROM stock_movements original WHERE original.id = :movementId)
              AND NOT (
                later.movementType = 'SALE_CANCEL'
                AND EXISTS (
                    SELECT 1 FROM stock_movements originalSale
                    WHERE originalSale.sourceId = later.sourceId
                      AND originalSale.productId = :productId
                      AND originalSale.movementType = 'SALE'
                      AND originalSale.rowid < (SELECT original.rowid FROM stock_movements original WHERE original.id = :movementId)
                )
              )
        )
    """)
    abstract suspend fun hasLaterStockMovement(productId: String, movementId: String): Boolean

    @Query("UPDATE products SET costCents = :costCents, updatedAt = :updatedAt WHERE id = :productId")
    abstract suspend fun restoreProductCost(productId: String, costCents: Long, updatedAt: String): Int

    @Query("UPDATE products SET stockMilliUnits = stockMilliUnits + :quantity, updatedAt = :updatedAt WHERE id = :productId")
    abstract suspend fun addStockForReversal(productId: String, quantity: Long, updatedAt: String): Int

    @Query("UPDATE products SET stockMilliUnits = stockMilliUnits - :quantity, updatedAt = :updatedAt WHERE id = :productId AND stockMilliUnits >= :quantity")
    abstract suspend fun subtractStockForReversal(productId: String, quantity: Long, updatedAt: String): Int

    @Query("SELECT * FROM purchases WHERE id = :purchaseId LIMIT 1")
    abstract suspend fun purchaseById(purchaseId: String): PurchaseEntity?

    @Query("SELECT * FROM sales ORDER BY createdAt DESC, id DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun salesPage(limit: Int, offset: Int): List<SaleEntity>

    @Query("SELECT COUNT(*) FROM sales")
    abstract suspend fun salesCount(): Int

    @Query("SELECT * FROM sales WHERE status != 'cancelled' ORDER BY createdAt DESC, id DESC")
    abstract suspend fun salesForReturnSelection(): List<SaleEntity>

    @Query("SELECT * FROM sales WHERE status != 'cancelled' ORDER BY createdAt DESC, id DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun salesForReturnSelectionPage(limit: Int, offset: Int): List<SaleEntity>

    @Query("SELECT COUNT(*) FROM sales WHERE status != 'cancelled'")
    abstract suspend fun salesForReturnSelectionCount(): Int

    @Query("SELECT COALESCE(SUM(balanceCents), 0) FROM sales WHERE status != 'cancelled'")
    abstract suspend fun totalReceivablesCents(): Long

    @Query("SELECT * FROM suppliers ORDER BY name COLLATE NOCASE")
    abstract suspend fun allSuppliers(): List<SupplierEntity>

    @Query("SELECT * FROM purchases ORDER BY createdAt DESC, id DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun purchasesPage(limit: Int, offset: Int): List<PurchaseEntity>

    @Query("SELECT COUNT(*) FROM purchases")
    abstract suspend fun purchasesCount(): Int

    @Query("SELECT * FROM purchases WHERE status != 'cancelled' ORDER BY createdAt DESC, id DESC")
    abstract suspend fun purchasesForReturnSelection(): List<PurchaseEntity>

    @Query("SELECT * FROM purchases WHERE status != 'cancelled' ORDER BY createdAt DESC, id DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun purchasesForReturnSelectionPage(limit: Int, offset: Int): List<PurchaseEntity>

    @Query("SELECT COUNT(*) FROM purchases WHERE status != 'cancelled'")
    abstract suspend fun purchasesForReturnSelectionCount(): Int

    @Query("UPDATE sales SET paidCents = :paidCents, balanceCents = :balanceCents, status = :status WHERE id = :saleId")
    abstract suspend fun updateSalePayment(saleId: String, paidCents: Long, balanceCents: Long, status: String): Int

    @Query("UPDATE purchases SET paidCents = :paidCents, balanceCents = :balanceCents, status = :status WHERE id = :purchaseId")
    abstract suspend fun updatePurchasePayment(purchaseId: String, paidCents: Long, balanceCents: Long, status: String): Int

    @Query("""
        SELECT
            ((SELECT COALESCE(SUM(subtotalCents - discountCents + deliveryCents), 0) FROM sales s
             WHERE substr(s.createdAt, 1, 10) = :localDate
               AND (:currencyCode IS NULL OR s.currencyCode = :currencyCode)
               AND (s.status != 'cancelled' OR EXISTS (
                   SELECT 1 FROM stock_movements sm
                   WHERE sm.sourceId = s.id AND sm.movementType = 'SALE_CANCEL'
               )))
             - (SELECT COALESCE(SUM(sr.amountCents), 0) FROM sales_returns sr
                INNER JOIN sales s ON s.id = sr.saleId
                WHERE substr(sr.createdAt, 1, 10) = :localDate
                  AND (:currencyCode IS NULL OR s.currencyCode = :currencyCode))
             - (SELECT COALESCE(SUM(s.subtotalCents - s.discountCents + s.deliveryCents), 0)
                FROM (SELECT sourceId, MIN(createdAt) AS cancelledAt
                      FROM stock_movements
                      WHERE movementType = 'SALE_CANCEL'
                      GROUP BY sourceId) cancelled
                INNER JOIN sales s ON s.id = cancelled.sourceId
                WHERE substr(cancelled.cancelledAt, 1, 10) = :localDate
                  AND substr(s.createdAt, 1, 10) = :localDate
                  AND (:currencyCode IS NULL OR s.currencyCode = :currencyCode))
              + (SELECT COALESCE(SUM(sc.amountCents), 0)
                 FROM service_charges sc
                 WHERE substr(sc.performedAt, 1, 10) = :localDate
                   AND sc.status != 'voided'
                   AND (:currencyCode IS NULL OR sc.currencyCode = :currencyCode)
                   AND NOT EXISTS (
                       SELECT 1 FROM sale_service_lines ssl
                       WHERE ssl.legacyChargeId = sc.id
                   ))
            ) AS salesTodayCents,
            (SELECT COALESCE(SUM(balanceCents), 0) FROM sales
             WHERE status != 'cancelled' AND (:currencyCode IS NULL OR currencyCode = :currencyCode))
             + (SELECT COALESCE(SUM(openingBalanceCents), 0) FROM customers
                WHERE :currencyCode IS NULL OR currencyCode = :currencyCode)
             - (SELECT COALESCE(SUM(pay.amountCents), 0) FROM customer_opening_balance_payments pay
                INNER JOIN customers c ON c.id = pay.customerId
                WHERE :currencyCode IS NULL OR c.currencyCode = :currencyCode) AS receivablesCents,
             (SELECT COALESCE(SUM(balanceCents), 0) FROM purchases
              WHERE status != 'cancelled' AND (:currencyCode IS NULL OR currencyCode = :currencyCode))
             + (SELECT COALESCE(SUM(openingBalanceCents), 0) FROM suppliers
                WHERE :currencyCode IS NULL OR currencyCode = :currencyCode)
             - (SELECT COALESCE(SUM(pay.amountCents), 0) FROM supplier_opening_balance_payments pay
                INNER JOIN suppliers s ON s.id = pay.supplierId
                WHERE :currencyCode IS NULL OR s.currencyCode = :currencyCode) AS payablesCents,
            (SELECT COUNT(*) FROM customers WHERE active = 1) AS customerCount,
            (SELECT COUNT(*) FROM products WHERE active = 1) AS activeProductCount
    """)
    abstract suspend fun dashboardSummary(localDate: String, currencyCode: String? = null): DashboardSummary

    /**
     * Records a sale, its lines, stock deductions and stock ledger entries atomically.
     * Duplicate product lines are aggregated before stock is checked.
     */
    @Transaction
    open suspend fun createSaleWithLines(
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        serviceLines: List<SaleServiceLineEntity> = emptyList()
    ) {
        var stage = "VALIDATE_PERIOD"
        try {
            requireOpenPeriod(sale.createdAt, sale.currencyCode)
            stage = "VALIDATE_SALE_HEADER"
            require(sale.totalCents >= 0 && sale.subtotalCents >= 0 && sale.discountCents >= 0)
            require(sale.discountCents <= sale.subtotalCents)
            require(sale.deliveryCents >= 0L)
            require(sale.totalCents == Math.addExact(sale.subtotalCents - sale.discountCents, sale.deliveryCents))
            require(sale.paidCents == 0L && sale.balanceCents == sale.totalCents)
            require(sale.status == "open")
            stage = "VALIDATE_CUSTOMER"
            sale.customerId?.let { customerId ->
                val customer = findCustomer(customerId) ?: throw IllegalArgumentException("El cliente no existe.")
                require(customer.active) { "No se pueden registrar ventas a un cliente archivado." }
            }
            stage = "VALIDATE_SERVICE_LINES"
            require(serviceLines.all { line ->
                line.saleId == sale.id &&
                    line.description.isNotBlank() &&
                    line.quantityMilliUnits > 0L &&
                    line.unitPriceCents >= 0L &&
                    line.lineTotalCents >= 0L &&
                    line.lineTotalCents == calculateLineTotalCents(line.quantityMilliUnits, line.unitPriceCents) &&
                    (line.unitCostCents == null || line.unitCostCents >= 0L)
            }) { "El detalle de servicios contiene datos inválidos." }
            val linkedAppointments = serviceLines.mapNotNull { it.appointmentId }
            require(linkedAppointments.distinct().size == linkedAppointments.size) {
                "Una cita no puede facturarse dos veces en la misma venta."
            }
            serviceLines.forEach { line ->
                line.appointmentId?.let { appointmentId ->
                    val appointment = appointmentById(appointmentId)
                        ?: throw IllegalArgumentException("La cita vinculada no existe.")
                    require(appointment.status == "completed") {
                        "Solo se puede facturar un servicio cuya cita esté realizada."
                    }
                    require(appointment.customerId == null || appointment.customerId == sale.customerId) {
                        "La cita pertenece a otro cliente."
                    }
                    require(appointment.serviceId == null || appointment.serviceId == line.serviceId) {
                        "El servicio de la factura no coincide con el servicio de la cita."
                    }
                    require(saleServiceLineForAppointment(appointmentId) == null) {
                        "Esta cita ya está vinculada a una factura."
                    }
                }
            }
            val serviceLinesWithCostSnapshot = serviceLines.map { line ->
                line.serviceId?.let { serviceId ->
                    val service = serviceById(serviceId)
                        ?: throw IllegalArgumentException("El servicio ya no existe: $serviceId")
                    require(service.active) { "El servicio está archivado: ${service.name}" }
                }
                // Catalog-linked and ad-hoc services share the same accounting rule:
                // they do not consume inventory, and an unspecified direct cost is zero.
                line.copy(unitCostCents = line.unitCostCents ?: 0L)
            }
            require(lines.isNotEmpty() || serviceLinesWithCostSnapshot.isNotEmpty()) {
                "Agrega al menos un producto o servicio a la venta."
            }
            stage = "RESOLVE_PRODUCT_LINES"
            val saleLinesWithCostSnapshot = lines.map { line ->
                val product = findProduct(line.productId)
                    ?: throw IllegalArgumentException("Producto inexistente: ${line.productId}")
                if (sale.currencyCode != null || product.priceCurrencyCode != null) {
                    require(sale.currencyCode == product.priceCurrencyCode) {
                        "La moneda de precio del producto ${product.name} (${product.priceCurrencyCode ?: "desconocida"}) no coincide con la moneda de la venta (${sale.currencyCode ?: "desconocida"}). No se realiza conversión automática."
                    }
                }
                if (sale.currencyCode != null || product.costCurrencyCode != null) {
                    require(sale.currencyCode == product.costCurrencyCode) {
                        "La moneda de costo del producto ${product.name} (${product.costCurrencyCode ?: "desconocida"}) no coincide con la moneda de la venta (${sale.currencyCode ?: "desconocida"}). No se calcula margen entre monedas distintas."
                    }
                }
                line.copy(
                    unitCostCents = product.costCents,
                    costSnapshotKnown = product.costCents > 0L
                )
            }
            stage = "VALIDATE_SALE_LINES"
            if (saleLinesWithCostSnapshot.isNotEmpty()) validateSaleLines(sale, saleLinesWithCostSnapshot)
            val combinedSubtotal = Math.addExact(
                saleLinesWithCostSnapshot.fold(0L) { total, line -> Math.addExact(total, line.lineTotalCents) },
                serviceLinesWithCostSnapshot.fold(0L) { total, line -> Math.addExact(total, line.lineTotalCents) }
            )
            require(combinedSubtotal == sale.subtotalCents) {
                "El subtotal no coincide con los productos y servicios de la venta."
            }
            stage = "AGGREGATE_PRODUCT_QUANTITIES"
            val quantities = aggregateQuantities(saleLinesWithCostSnapshot.map { it.productId to it.quantityMilliUnits })
            val movements = mutableListOf<StockMovementEntity>()
            stage = "UPDATE_INVENTORY"
            quantities.forEach { (productId, quantity) ->
                val product = findProduct(productId)
                    ?: throw IllegalArgumentException("Producto inexistente: $productId")
                require(product.active) { "El producto está inactivo: $productId" }
                require(product.stockMilliUnits >= quantity) { "Existencia insuficiente: ${product.name}" }
                val changed = decrementStockIfAvailable(productId, quantity, sale.createdAt)
                check(changed == 1) { "No se pudo descontar el inventario: ${product.name}" }
                movements += StockMovementEntity(
                    id = UUID.randomUUID().toString(), productId = productId,
                    movementType = "SALE", direction = "OUT", quantityMilliUnits = quantity,
                    balanceBeforeMilliUnits = product.stockMilliUnits,
                    balanceAfterMilliUnits = product.stockMilliUnits - quantity,
                    reference = "Venta ${sale.id}", sourceId = sale.id, createdAt = sale.createdAt,
                    costBeforeCents = product.costCents,
                    costAfterCents = product.costCents,
                    costCurrencyCode = product.costCurrencyCode
                )
            }
            stage = "INSERT_SALE_HEADER"
            insertSale(sale)
            stage = "INSERT_SALE_LINES"
            if (saleLinesWithCostSnapshot.isNotEmpty()) insertSaleLines(saleLinesWithCostSnapshot)
            if (serviceLinesWithCostSnapshot.isNotEmpty()) insertSaleServiceLines(serviceLinesWithCostSnapshot)
            if (movements.isNotEmpty()) {
                stage = "INSERT_INVENTORY_MOVEMENTS"
                insertStockMovements(movements)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: SaleSaveException) {
            throw failure
        } catch (failure: Exception) {
            throw SaleSaveException(stage, failure)
        }
    }

    private fun discountedLineAmountCents(
        subtotalCents: Long,
        discountCents: Long,
        lines: List<Pair<String, Long>>,
        targetLineId: String
    ): Long {
        require(discountCents >= 0L && subtotalCents >= discountCents)
        val ordered = lines.sortedBy { it.first }
        val target = ordered.firstOrNull { it.first == targetLineId }
            ?: throw IllegalArgumentException("La línea no pertenece a la operación.")
        if (discountCents == 0L || subtotalCents == 0L) return target.second

        var allocatedDiscount = 0L
        ordered.forEachIndexed { index, line ->
            val share = if (index == ordered.lastIndex) {
                discountCents - allocatedDiscount
            } else {
                BigInteger.valueOf(discountCents)
                    .multiply(BigInteger.valueOf(line.second))
                    .divide(BigInteger.valueOf(subtotalCents))
                    .toLong()
            }
            if (line.first == targetLineId) return Math.subtractExact(line.second, share)
            allocatedDiscount = Math.addExact(allocatedDiscount, share)
        }
        throw IllegalArgumentException("No se pudo asignar el descuento de la operación.")
    }

    private fun validateSaleLines(sale: SaleEntity, lines: List<SaleLineEntity>) {
        require(lines.isNotEmpty())
        require(lines.all {
            it.saleId == sale.id && it.quantityMilliUnits > 0 &&
                it.unitPriceCents >= 0 && it.unitCostCents >= 0 && it.lineTotalCents >= 0 &&
                it.lineTotalCents == calculateLineTotalCents(it.quantityMilliUnits, it.unitPriceCents)
        }) { "El detalle contiene cantidades o importes inconsistentes." }
    }

    /** Cancels only unpaid, non-returned sales and recognizes an exact retry without restoring stock twice. */
    @Transaction
    open suspend fun cancelUnpaidSale(saleId: String, cancelledAt: String) {
        val sale = findSale(saleId) ?: throw IllegalArgumentException("La venta no existe.")
        val lines = saleLinesForSale(saleId)
        val quantities = aggregateQuantities(lines.map { it.productId to it.quantityMilliUnits })
        if (sale.status == "cancelled") {
            if (quantities.isEmpty()) {
                require(
                    saleServiceLinesForSale(saleId).isNotEmpty() &&
                        cancellationMovements(saleId, "SALE_CANCEL").isEmpty()
                ) {
                    "La venta anulada no conserva sus líneas originales; no se puede validar el reintento."
                }
                return
            }
            val movements = cancellationMovements(saleId, "SALE_CANCEL")
            require(movements.size == quantities.size && movements.map { it.productId }.toSet() == quantities.keys) {
                "La anulación existente no conserva un historial de inventario completo."
            }
            require(movements.all { movement ->
                movement.direction == "IN" &&
                    movement.quantityMilliUnits == quantities[movement.productId] &&
                    movement.createdAt == cancelledAt &&
                    movement.reference == "Anulación de venta $saleId" &&
                    movement.costBeforeCents == movement.costAfterCents
            }) { "La venta ya está anulada con datos diferentes o movimientos inconsistentes." }
            return
        }
        requireOpenPeriod(cancelledAt, sale.currencyCode)
        require(sale.paidCents == 0L && netSalePaymentsCents(saleId) == 0L) {
            "No se puede anular: primero debe resolverse el dinero recibido mediante un reembolso registrado."
        }
        require(saleReturnCount(saleId) == 0) { "No se puede anular una venta que ya tiene devoluciones." }
        quantities.forEach { (productId, quantity) ->
            val product = findProduct(productId) ?: throw IllegalArgumentException("Producto inexistente.")
            val after = Math.addExact(product.stockMilliUnits, quantity)
            check(addStockForReversal(productId, quantity, cancelledAt) == 1) { "No se pudo restaurar el inventario." }
            insertStockMovements(listOf(StockMovementEntity(
                UUID.randomUUID().toString(), productId, "SALE_CANCEL", "IN", quantity,
                product.stockMilliUnits, after, "Anulación de venta $saleId", saleId, cancelledAt,
                costBeforeCents = product.costCents,
                costAfterCents = product.costCents,
                costCurrencyCode = product.costCurrencyCode
            )))
        }
        check(markSaleCancelled(saleId) == 1) { "La venta cambió durante la anulación." }
    }

    /** Cancels only unpaid purchases and recognizes exact retries without changing stock or cost twice. */
    @Transaction
    open suspend fun cancelUnpaidPurchase(purchaseId: String, cancelledAt: String) {
        val purchase = findPurchase(purchaseId) ?: throw IllegalArgumentException("La compra no existe.")
        val lines = purchaseLinesForPurchase(purchaseId)
        val quantities = aggregateQuantities(lines.map { it.productId to it.quantityMilliUnits })
        val costMovements = purchaseCostMovements(purchaseId).associateBy { it.productId }
        if (purchase.status == "cancelled") {
            require(quantities.isNotEmpty()) {
                "La compra anulada no conserva sus líneas originales; no se puede validar el reintento."
            }
            val movements = cancellationMovements(purchaseId, "PURCHASE_CANCEL")
            require(costMovements.keys == quantities.keys &&
                movements.size == quantities.size &&
                movements.map { it.productId }.toSet() == quantities.keys) {
                "La anulación existente no conserva un historial de inventario y costos completo."
            }
            require(movements.all { movement ->
                val original = costMovements[movement.productId]
                movement.direction == "OUT" &&
                    movement.quantityMilliUnits == quantities[movement.productId] &&
                    movement.createdAt == cancelledAt &&
                    movement.reference == "Anulación de compra $purchaseId" &&
                    original != null &&
                    original.costBeforeCents != null &&
                    original.costAfterCents != null &&
                    movement.costBeforeCents == original.costAfterCents &&
                    movement.costAfterCents == original.costBeforeCents
            }) { "La compra ya está anulada con datos diferentes o movimientos inconsistentes." }
            return
        }
        requireOpenPeriod(cancelledAt, purchase.currencyCode)
        require(purchase.paidCents == 0L && netPurchasePaymentsCents(purchaseId) == 0L) {
            "No se puede anular una compra con pagos netos pendientes de reversión."
        }
        require(purchaseReturnCount(purchaseId) == 0) { "No se puede anular una compra que ya tiene devoluciones registradas." }
        require(costMovements.keys == quantities.keys) {
            "No se puede anular esta compra porque no conserva el historial de costos necesario. Registra una devolución al proveedor para corregirla sin alterar el costo histórico."
        }
        quantities.forEach { (productId, quantity) ->
            val costMovement = costMovements.getValue(productId)
            require(costMovement.costBeforeCents != null && costMovement.costAfterCents != null) {
                "Esta compra no tiene una captura histórica de costo. No se modificará el costo del inventario automáticamente."
            }
            require(!hasLaterStockMovement(productId, costMovement.id)) {
                "No se puede anular esta compra porque el producto tiene movimientos posteriores. Registra una devolución al proveedor para conservar el costo promedio correcto."
            }
            val product = findProduct(productId) ?: throw IllegalArgumentException("Producto inexistente.")
            require(product.stockMilliUnits >= quantity) {
                "No se puede anular: parte del inventario comprado ya no está disponible."
            }
            val after = product.stockMilliUnits - quantity
            check(subtractStockForReversal(productId, quantity, cancelledAt) == 1) {
                "No se pudo revertir el inventario de la compra."
            }
            check(restoreProductCost(productId, costMovement.costBeforeCents!!, cancelledAt) == 1) {
                "No se pudo restaurar el costo promedio anterior de ${product.name}."
            }
            insertStockMovements(listOf(StockMovementEntity(
                UUID.randomUUID().toString(), productId, "PURCHASE_CANCEL", "OUT", quantity,
                product.stockMilliUnits, after, "Anulación de compra $purchaseId", purchaseId, cancelledAt,
                costBeforeCents = costMovement.costAfterCents,
                costAfterCents = costMovement.costBeforeCents,
                costCurrencyCode = costMovement.costCurrencyCode
            )))
        }
        check(markPurchaseCancelled(purchaseId) == 1) { "La compra cambió durante la anulación." }
    }

    /** Records supplier purchase, detail, stock additions and ledger rows atomically. */
    @Transaction
    open suspend fun createPurchaseWithLines(purchase: PurchaseEntity, lines: List<PurchaseLineEntity>) {
        var stage = "VALIDATE_PURCHASE"
        try {
        requireOpenPeriod(purchase.createdAt, purchase.currencyCode)
        require(purchase.subtotalCents >= 0 && purchase.discountCents >= 0)
        require(purchase.discountCents <= purchase.subtotalCents)
        require(purchase.totalCents == purchase.subtotalCents - purchase.discountCents)
        require(purchase.paidCents == 0L && purchase.balanceCents == purchase.totalCents)
        require(purchase.status == "open")
        purchase.supplierId?.let { supplierId ->
            val supplier = findSupplier(supplierId) ?: throw IllegalArgumentException("El proveedor no existe.")
            require(supplier.active) { "No se pueden registrar compras a un proveedor archivado." }
        }
        require(lines.isNotEmpty())
        require(lines.all {
            it.purchaseId == purchase.id && it.quantityMilliUnits > 0 &&
                it.unitCostCents >= 0 && it.lineTotalCents >= 0 &&
                it.lineTotalCents == calculateLineTotalCents(it.quantityMilliUnits, it.unitCostCents)
        }) { "El detalle de compra contiene cantidades o importes inconsistentes." }
        val subtotal = lines.fold(0L) { acc, line -> Math.addExact(acc, line.lineTotalCents) }
        require(subtotal == purchase.subtotalCents) { "El subtotal no coincide con el detalle de compra." }

        stage = "UPDATE_INVENTORY_AND_PRODUCT_COST"
        val quantities = aggregateQuantities(lines.map { it.productId to it.quantityMilliUnits })
        val lineAmounts = lines.map { it.id to it.lineTotalCents }
        val linesByProduct = lines.groupBy { it.productId }
        val movements = mutableListOf<StockMovementEntity>()
        quantities.forEach { (productId, quantity) ->
            val product = findProduct(productId)
                ?: throw IllegalArgumentException("Producto inexistente: $productId")
            require(product.active) { "El producto está inactivo: $productId" }
            if (purchase.currencyCode != null || product.costCurrencyCode != null) {
                require(purchase.currencyCode == product.costCurrencyCode) {
                    "La moneda de costo del producto ${product.name} (${product.costCurrencyCode ?: "desconocida"}) no coincide con la moneda de la compra (${purchase.currencyCode ?: "desconocida"}). No se realiza conversión automática."
                }
            }
            val after = Math.addExact(product.stockMilliUnits, quantity)
            val productPurchaseValueCents = linesByProduct.getValue(productId).fold(0L) { total, line ->
                Math.addExact(
                    total,
                    discountedLineAmountCents(
                        purchase.subtotalCents,
                        purchase.discountCents,
                        lineAmounts,
                        line.id
                    )
                )
            }
            val purchaseValueNumerator = BigInteger.valueOf(productPurchaseValueCents)
                .multiply(BigInteger.valueOf(1_000L))
            val costNumerator = if (product.costCents == 0L) {
                // A zero cost means the value of existing stock is unknown, not free.
                // Establish the first usable cost from this purchase instead of averaging it with zero.
                purchaseValueNumerator
            } else {
                BigInteger.valueOf(product.stockMilliUnits)
                    .multiply(BigInteger.valueOf(product.costCents))
                    .add(purchaseValueNumerator)
            }
            val costDenominator = if (product.costCents == 0L) quantity else after
            val roundedCost = costNumerator
                .add(BigInteger.valueOf(costDenominator / 2L))
                .divide(BigInteger.valueOf(costDenominator))
            check(roundedCost.signum() >= 0 && roundedCost <= BigInteger.valueOf(Long.MAX_VALUE)) {
                "El costo promedio calculado supera el rango permitido."
            }
            val nextAverageCostCents = roundedCost.toLong()
            val changed = incrementStockIfActive(productId, quantity, purchase.createdAt)
            check(changed == 1) { "No se pudo actualizar el inventario: ${product.name}" }
            check(updateProductCostIfActive(productId, nextAverageCostCents, purchase.createdAt) == 1) {
                "No se pudo actualizar el costo promedio de ${product.name}."
            }
            movements += StockMovementEntity(
                id = UUID.randomUUID().toString(), productId = productId,
                movementType = "PURCHASE", direction = "IN", quantityMilliUnits = quantity,
                balanceBeforeMilliUnits = product.stockMilliUnits,
                balanceAfterMilliUnits = after,
                reference = "Compra ${purchase.id}", sourceId = purchase.id, createdAt = purchase.createdAt,
                costBeforeCents = product.costCents,
                costAfterCents = nextAverageCostCents,
                costCurrencyCode = product.costCurrencyCode
            )
        }
        stage = "INSERT_PURCHASE_AND_LINES"
        insertPurchase(purchase)
        insertPurchaseLines(lines)
        if (movements.isNotEmpty()) {
            stage = "INSERT_STOCK_MOVEMENTS"
            insertStockMovements(movements)
        }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: PurchaseSaveException) {
            throw failure
        } catch (failure: Exception) {
            throw PurchaseSaveException(stage, failure)
        }
    }

    /** Registers supplier returns, stock deductions, financial adjustments and ledger rows atomically. */
    @Transaction
    open suspend fun createPurchaseReturn(
        purchaseReturn: PurchaseReturnEntity,
        lines: List<PurchaseReturnLineEntity>
    ) {
        val normalizedReturn = purchaseReturn.copy(
            reason = purchaseReturn.reason.trim(),
            paymentMethod = "Sin clasificar",
            refundStatus = if (purchaseReturn.settlement == "refund") "pending" else "not_applicable",
            refundCompletedAt = null
        )
        val existingReturn = purchaseReturnById(purchaseReturn.id)
        if (existingReturn != null) {
            val persistedLines = purchaseReturnLinesById(purchaseReturn.id)
                .sortedBy { it.purchaseLineId }
                .map { it.copy(id = "") }
            val requestedLines = lines.sortedBy { it.purchaseLineId }.map { it.copy(id = "") }
            require(existingReturn == normalizedReturn && persistedLines == requestedLines) {
                "El identificador de devolución al proveedor ya existe con datos diferentes."
            }
            return
        }
        val purchaseForPeriod = findPurchase(purchaseReturn.purchaseId)
            ?: throw IllegalArgumentException("La compra no existe.")
        requireOpenPeriod(purchaseReturn.createdAt, purchaseForPeriod.currencyCode)
        require(purchaseReturn.amountCents > 0L && lines.isNotEmpty())
        require(purchaseReturn.settlement == "credit" || purchaseReturn.settlement == "refund")
        require(purchaseReturn.paymentMethod in setOf("Efectivo", "Transferencia", "Sin clasificar"))
        require(purchaseReturn.settlement != "credit" || purchaseReturn.paymentMethod == "Sin clasificar")
        require(purchaseReturn.refundStatus == if (purchaseReturn.settlement == "refund") "pending" else "not_applicable")
        require(purchaseReturn.refundCompletedAt == null)
        require(purchaseReturn.reason.isNotBlank())
        val purchase = findPurchase(purchaseReturn.purchaseId)
            ?: throw IllegalArgumentException("La compra no existe.")
        require(purchase.status != "cancelled") { "No se puede devolver una compra anulada." }
        val originalPurchaseLines = purchaseLinesForPurchase(purchase.id)
        require(lines.map { it.purchaseLineId }.distinct().size == lines.size) {
            "No repitas una misma línea en la devolución al proveedor."
        }
        require(lines.all {
            it.returnId == purchaseReturn.id && it.quantityMilliUnits > 0L && it.amountCents > 0L
        }) { "El detalle de devolución al proveedor contiene datos inválidos." }
        require(lines.fold(0L) { total, line -> Math.addExact(total, line.amountCents) } == purchaseReturn.amountCents) {
            "El importe no coincide con el detalle de la devolución."
        }
        require(purchaseReturn.amountCents <= purchase.totalCents) {
            "La devolución supera el importe restante de la compra."
        }

        val stockByProduct = linkedMapOf<String, Long>()
        lines.forEach { line ->
            val original = purchaseLineById(line.purchaseLineId)
                ?: throw IllegalArgumentException("La línea original de compra no existe.")
            require(original.purchaseId == purchase.id && original.productId == line.productId) {
                "La línea no pertenece a esta compra."
            }
            val cumulativeQuantity = Math.addExact(
                returnedQuantityForPurchaseLine(original.id),
                line.quantityMilliUnits
            )
            require(cumulativeQuantity <= original.quantityMilliUnits) {
                "La cantidad devuelta supera la cantidad comprada."
            }
            val cumulativeAmount = Math.addExact(
                returnedAmountForPurchaseLine(original.id),
                line.amountCents
            )
            val netLineAmount = discountedLineAmountCents(
                purchase.subtotalCents, purchase.discountCents,
                originalPurchaseLines.map { it.id to it.lineTotalCents }, original.id
            )
            val proportionalLimit = calculateProportionalAmountCents(
                netLineAmount, original.quantityMilliUnits, cumulativeQuantity
            )
            require(cumulativeAmount <= proportionalLimit) {
                "El importe devuelto supera el costo correspondiente a la cantidad devuelta."
            }
            stockByProduct[line.productId] = Math.addExact(
                stockByProduct[line.productId] ?: 0L,
                line.quantityMilliUnits
            )
        }

        stockByProduct.forEach { (productId, quantity) ->
            val product = findProduct(productId)
                ?: throw IllegalArgumentException("El producto devuelto ya no existe.")
            require(product.stockMilliUnits >= quantity) {
                "No hay inventario suficiente de ${product.name} para devolverlo al proveedor."
            }
            val after = product.stockMilliUnits - quantity
            check(subtractStockForReversal(productId, quantity, purchaseReturn.createdAt) == 1) {
                "No se pudo descontar el inventario devuelto al proveedor."
            }
            insertStockMovements(listOf(StockMovementEntity(
                id = UUID.randomUUID().toString(),
                productId = productId,
                movementType = "PURCHASE_RETURN",
                direction = "OUT",
                quantityMilliUnits = quantity,
                balanceBeforeMilliUnits = product.stockMilliUnits,
                balanceAfterMilliUnits = after,
                reference = "Devolución a proveedor ${purchaseReturn.id}",
                sourceId = purchaseReturn.id,
                createdAt = purchaseReturn.createdAt,
                // A supplier return removes units at the current weighted-average
                // carrying cost; the average of the remaining homogeneous stock is unchanged.
                costBeforeCents = product.costCents,
                costAfterCents = product.costCents,
                costCurrencyCode = product.costCurrencyCode
            )))
        }

        val nextTotal: Long
        val nextPaid: Long
        val nextBalance: Long
        if (purchaseReturn.settlement == "credit") {
            require(purchaseReturn.amountCents <= purchase.balanceCents) {
                "El crédito del proveedor no puede superar el saldo pendiente."
            }
            nextTotal = purchase.totalCents - purchaseReturn.amountCents
            nextPaid = purchase.paidCents
            nextBalance = purchase.balanceCents - purchaseReturn.amountCents
        } else {
            require(purchaseReturn.amountCents <= purchase.paidCents) {
                "El reembolso del proveedor no puede superar lo que ya se le pagó."
            }
            nextTotal = purchase.totalCents - purchaseReturn.amountCents
            nextPaid = purchase.paidCents - purchaseReturn.amountCents
            nextBalance = purchase.balanceCents
        }

        insertPurchaseReturn(normalizedReturn)
        insertPurchaseReturnLines(lines)
        val nextStatus = when {
            nextBalance == 0L -> "paid"
            nextPaid == 0L -> "open"
            else -> "partial"
        }
        check(applyReturnToPurchase(purchase.id, nextTotal, nextPaid, nextBalance, nextStatus) == 1) {
            "No se pudo actualizar el saldo de la compra."
        }
    }

    /** Creates a sale and its optional initial collection atomically. */
    @Transaction
    open suspend fun createSaleWithInitialPayment(
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        initialPaymentCents: Long,
        paidAt: String,
        paymentMethod: String = "Efectivo",
        serviceLines: List<SaleServiceLineEntity> = emptyList(),
        bankAccountId: String? = null
    ) {
        var stage = "VALIDATE_INPUT"
        try {
            require(sale.totalCents > 0L) { "El total de la venta debe ser mayor que cero." }
            require(initialPaymentCents >= 0L && initialPaymentCents <= sale.totalCents) {
                "El pago inicial debe estar entre cero y el total de la venta."
            }
            requireCreditDueDate(sale.dueAt, sale.createdAt, sale.totalCents - initialPaymentCents, "venta")
            require(sale.customerId != null || initialPaymentCents == sale.totalCents) {
                "Las ventas a clientes ocasionales deben pagarse completas al contado. Registra al cliente para venderle a crédito."
            }
            stage = "CREATE_SALE_AND_UPDATE_INVENTORY"
            createSaleWithLines(sale, lines, serviceLines)
            if (initialPaymentCents > 0L) {
                stage = "RECORD_INITIAL_COLLECTION_AND_UPDATE_RECEIVABLE"
                val result = registerPayment(
                    sale.id, initialPaymentCents, paidAt, "Pago inicial",
                    paymentMethod = paymentMethod,
                    bankAccountId = bankAccountId
                )
                check(result is PaymentValidation.Accepted) {
                    "No se pudo registrar el cobro inicial del cliente."
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: SaleSaveException) {
            throw failure
        } catch (failure: Exception) {
            throw SaleSaveException(stage, failure)
        }
    }

    /**
     * Saves a sale exactly once using the sale ID as its durable idempotency key.
     * The sale header, inventory movements, sale lines and initial payment remain
     * inside the existing Room transaction. A retry with the same key and payload
     * is a no-op; reusing the key for different content is rejected.
     *
     * @return true when a new sale was committed, false when the identical sale
     *         had already been committed.
     */
    @Transaction
    open suspend fun createSaleWithInitialPaymentIdempotent(
        idempotencyKey: String,
        sale: SaleEntity,
        lines: List<SaleLineEntity>,
        initialPaymentCents: Long,
        paidAt: String,
        paymentMethod: String = "Efectivo",
        serviceLines: List<SaleServiceLineEntity> = emptyList(),
        bankAccountId: String? = null
    ): Boolean {
        require(idempotencyKey.isNotBlank()) { "La clave de idempotencia es obligatoria." }
        require(sale.id == idempotencyKey) {
            "La clave de idempotencia debe coincidir con el identificador único de la venta."
        }
        requireCreditDueDate(sale.dueAt, sale.createdAt, sale.totalCents - initialPaymentCents, "venta")
        val existing = findSale(idempotencyKey)
        if (existing != null) {
            val sameHeader = existing.id == sale.id &&
                existing.customerId == sale.customerId &&
                existing.subtotalCents == sale.subtotalCents &&
                existing.discountCents == sale.discountCents &&
                existing.totalCents == sale.totalCents &&
                existing.createdAt == sale.createdAt &&
                existing.dueAt == sale.dueAt &&
                existing.deliveryCents == sale.deliveryCents &&
                existing.currencyCode == sale.currencyCode
            require(sameHeader) {
                "La clave de esta venta ya fue utilizada con otros datos."
            }
            val savedLines = saleLinesForSale(idempotencyKey)
                .map { listOf(it.productId, it.description, it.quantityMilliUnits, it.unitPriceCents, it.lineTotalCents) }
                .sortedBy { it.joinToString("|") }
            val requestedLines = lines
                .map { listOf(it.productId, it.description, it.quantityMilliUnits, it.unitPriceCents, it.lineTotalCents) }
                .sortedBy { it.joinToString("|") }
            require(savedLines == requestedLines) {
                "La clave de esta venta ya fue utilizada con otro detalle de productos."
            }
            val savedServices = saleServiceLinesForSale(idempotencyKey)
                .map { listOf(it.serviceId, it.description, it.quantityMilliUnits, it.unitPriceCents, it.lineTotalCents, it.appointmentId) }
                .sortedBy { it.joinToString("|") }
            val requestedServices = serviceLines
                .map { listOf(it.serviceId, it.description, it.quantityMilliUnits, it.unitPriceCents, it.lineTotalCents, it.appointmentId) }
                .sortedBy { it.joinToString("|") }
            require(savedServices == requestedServices) {
                "La clave de esta venta ya fue utilizada con otros servicios."
            }
            val savedInitialPayments = paymentsForSale(idempotencyKey)
                .filter { it.note == "Pago inicial" }
            if (initialPaymentCents == 0L) {
                require(savedInitialPayments.isEmpty()) {
                    "La clave de esta venta ya fue utilizada con un abono inicial diferente."
                }
            } else {
                require(
                    savedInitialPayments.size == 1 &&
                        savedInitialPayments.single().amountCents == initialPaymentCents &&
                        savedInitialPayments.single().paidAt == paidAt &&
                        savedInitialPayments.single().paymentMethod == paymentMethod &&
                        bankAccountMovementByReference(
                            "SALE_PAYMENT", savedInitialPayments.single().id, "SALE_PAYMENT"
                        )?.bankAccountId == bankAccountId
                ) {
                    "La clave de esta venta ya fue utilizada con otros datos de cobro inicial."
                }
            }
            return false
        }
        createSaleWithInitialPayment(
            sale = sale,
            lines = lines,
            initialPaymentCents = initialPaymentCents,
            paidAt = paidAt,
            paymentMethod = paymentMethod,
            serviceLines = serviceLines,
            bankAccountId = bankAccountId
        )
        return true
    }

    /** Creates a purchase and its optional initial supplier payment atomically. */
    @Transaction
    open suspend fun createPurchaseWithInitialPayment(
        purchase: PurchaseEntity,
        lines: List<PurchaseLineEntity>,
        initialPaymentCents: Long,
        paidAt: String,
        paymentMethod: String = "Efectivo",
        bankAccountId: String? = null
    ) {
        var stage = "VALIDATE_INPUT"
        try {
            require(purchase.totalCents > 0L) { "El total de la compra debe ser mayor que cero." }
            require(initialPaymentCents >= 0L && initialPaymentCents <= purchase.totalCents) {
                "El abono inicial debe estar entre cero y el total de la compra."
            }
            requireCreditDueDate(purchase.dueAt, purchase.createdAt, purchase.totalCents - initialPaymentCents, "compra")
            stage = "CREATE_PURCHASE_AND_UPDATE_INVENTORY"
            // This nested @Transaction runs inside this method's Room transaction.
            // It validates lines, updates stock/cost, and inserts purchase + movement rows.
            createPurchaseWithLines(purchase, lines)
            if (initialPaymentCents > 0L) {
                stage = "RECORD_INITIAL_PAYMENT_AND_UPDATE_SUPPLIER_BALANCE"
                val result = registerSupplierPayment(
                    purchase.id, initialPaymentCents, paidAt, "Pago inicial",
                    paymentMethod = paymentMethod,
                    bankAccountId = bankAccountId
                )
                check(result is PaymentValidation.Accepted) {
                    "No se pudo registrar el pago inicial al proveedor."
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: PurchaseSaveException) {
            throw failure
        } catch (failure: Exception) {
            throw PurchaseSaveException(stage, failure)
        }
    }

    /** Prevents overpayment and commits supplier payment and payable balance together. */
    @Transaction
    open suspend fun registerSupplierPayment(
        purchaseId: String,
        amountCents: Long,
        paidAt: String,
        note: String,
        externalReference: String? = null,
        paymentMethod: String = "Sin clasificar",
        bankAccountId: String? = null
    ): PaymentValidation {
        var stage = "VALIDATE_SUPPLIER_PAYMENT"
        try {
        require(paymentMethod.trim().lowercase() in setOf("efectivo", "cash", "transferencia", "transfer", "sin clasificar")) { "El método de pago debe ser Efectivo, Transferencia o Sin clasificar." }
        require(
            if (paymentMethod.trim().lowercase() in setOf("transferencia", "transfer")) !bankAccountId.isNullOrBlank()
            else bankAccountId == null
        ) { "Selecciona una cuenta bancaria únicamente para pagos por transferencia." }
        val selectedBank = bankAccountId?.let { bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.") }
        require(selectedBank == null || selectedBank.active) { "La cuenta bancaria seleccionada está inactiva." }
        if (amountCents <= 0) return PaymentValidation.InvalidAmount
        val purchase = findPurchase(purchaseId) ?: return PaymentValidation.InvalidAmount
        if (purchase.status == "cancelled") return PaymentValidation.InvalidAmount
        if (selectedBank != null) requireBankCurrencyMatch(selectedBank, purchase.currencyCode, "el pago de compra")
        if (!externalReference.isNullOrBlank()) {
            val existing = supplierPaymentByExternalReference(externalReference)
            if (existing != null) {
                require(existing.purchaseId == purchaseId && existing.amountCents == amountCents &&
                    existing.paidAt == paidAt && existing.note == note.trim() &&
                    existing.paymentMethod == paymentMethod && existing.amountCents > 0L &&
                    !existing.externalReference.orEmpty().startsWith("REVERSAL:")
                ) { "La referencia del pago ya existe con datos diferentes o pertenece a otra operación." }
                val existingMovement = bankAccountMovementByReference(
                    "SUPPLIER_PAYMENT", existing.id, "SUPPLIER_PAYMENT"
                )
                require(
                    if (bankAccountId == null) existingMovement == null
                    else existingMovement != null &&
                        existingMovement.id == "supplier-payment:${existing.id}" &&
                        existingMovement.bankAccountId == bankAccountId &&
                        existingMovement.movementType == "SUPPLIER_PAYMENT" &&
                        existingMovement.referenceType == "SUPPLIER_PAYMENT" &&
                        existingMovement.referenceId == existing.id &&
                        existingMovement.amountCents == -amountCents &&
                        existingMovement.occurredAt == paidAt &&
                        existingMovement.createdAt == paidAt &&
                        existingMovement.reversalOfMovementId == null
                ) { "El movimiento bancario del pago no coincide exactamente con la operación original." }
                require(supplierPaymentReferenceCount("REVERSAL:${existing.id}") == 0) {
                    "Este pago ya fue revertido y no puede repetirse."
                }
                return PaymentValidation.Accepted(
                    com.gestiopro.app.domain.PaymentResult(Cents(purchase.paidCents), Cents(purchase.balanceCents))
                )
            }
        }
        requireOpenPeriod(paidAt, purchase.currencyCode)
        val validation = applyPayment(
            total = Cents(purchase.totalCents),
            alreadyPaid = Cents(purchase.paidCents),
            amount = Cents(amountCents)
        )
        if (validation !is PaymentValidation.Accepted) return validation
        val result = validation.result
        stage = "INSERT_SUPPLIER_PAYMENT"
        val supplierPaymentId = UUID.randomUUID().toString()
        insertSupplierPayment(
            SupplierPaymentEntity(
                id = supplierPaymentId, purchaseId = purchaseId,
                amountCents = amountCents, paidAt = paidAt, note = note.trim(),
                externalReference = externalReference,
                paymentMethod = paymentMethod
            )
        )
        if (bankAccountId != null) {
            recordBankAccountMovement(
                BankAccountMovementEntity(
                    id = "supplier-payment:$supplierPaymentId",
                    bankAccountId = bankAccountId,
                    movementType = "SUPPLIER_PAYMENT",
                    referenceType = "SUPPLIER_PAYMENT",
                    referenceId = supplierPaymentId,
                    amountCents = -amountCents,
                    occurredAt = paidAt,
                    createdAt = paidAt
                )
            )
        }
        stage = "UPDATE_SUPPLIER_PAYABLE_BALANCE"
        val nextStatus = if (result.remaining.value == 0L) "paid" else "partial"
        check(updatePurchasePayment(
            purchaseId, result.newPaid.value, result.remaining.value, nextStatus
        ) == 1) { "La compra cambió durante el registro del pago." }
        return validation
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: PurchaseSaveException) {
            throw failure
        } catch (failure: Exception) {
            throw PurchaseSaveException(stage, failure)
        }
    }

    @Transaction
    open suspend fun registerPayment(
        saleId: String,
        amountCents: Long,
        paidAt: String,
        note: String,
        externalReference: String? = null,
        paymentMethod: String = "Sin clasificar",
        bankAccountId: String? = null
    ): PaymentValidation {
        require(paymentMethod.trim().lowercase() in setOf("efectivo", "cash", "transferencia", "transfer", "sin clasificar")) { "El método de cobro debe ser Efectivo, Transferencia o Sin clasificar." }
        require(
            if (paymentMethod.trim().lowercase() in setOf("transferencia", "transfer")) !bankAccountId.isNullOrBlank()
            else bankAccountId == null
        ) { "Selecciona una cuenta bancaria únicamente para cobros por transferencia." }
        val selectedBank = bankAccountId?.let { bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.") }
        require(selectedBank == null || selectedBank.active) { "La cuenta bancaria seleccionada está inactiva." }
        if (amountCents <= 0) return PaymentValidation.InvalidAmount
        val sale = findSale(saleId) ?: return PaymentValidation.InvalidAmount
        if (sale.status == "cancelled") return PaymentValidation.InvalidAmount
        if (selectedBank != null) requireBankCurrencyMatch(selectedBank, sale.currencyCode, "el cobro de venta")
        if (!externalReference.isNullOrBlank()) {
            val existing = paymentByExternalReference(externalReference)
            if (existing != null) {
                require(existing.saleId == saleId && existing.amountCents == amountCents &&
                    existing.paidAt == paidAt && existing.note == note.trim() &&
                    existing.paymentMethod == paymentMethod && existing.amountCents > 0L &&
                    !existing.externalReference.orEmpty().startsWith("REVERSAL:")
                ) { "La referencia del cobro ya existe con datos diferentes o pertenece a otra operación." }
                val existingMovement = bankAccountMovementByReference(
                    "SALE_PAYMENT", existing.id, "SALE_PAYMENT"
                )
                require(
                    if (bankAccountId == null) existingMovement == null
                    else existingMovement != null &&
                        existingMovement.id == "sale-payment:${existing.id}" &&
                        existingMovement.bankAccountId == bankAccountId &&
                        existingMovement.movementType == "SALE_PAYMENT" &&
                        existingMovement.referenceType == "SALE_PAYMENT" &&
                        existingMovement.referenceId == existing.id &&
                        existingMovement.amountCents == amountCents &&
                        existingMovement.occurredAt == paidAt &&
                        existingMovement.createdAt == paidAt &&
                        existingMovement.reversalOfMovementId == null
                ) { "El movimiento bancario del cobro no coincide exactamente con la operación original." }
                require(paymentReferenceCount("REVERSAL:${existing.id}") == 0) {
                    "Este cobro ya fue revertido y no puede repetirse."
                }
                return PaymentValidation.Accepted(
                    com.gestiopro.app.domain.PaymentResult(Cents(sale.paidCents), Cents(sale.balanceCents))
                )
            }
        }
        requireOpenPeriod(paidAt, sale.currencyCode)
        val validation = applyPayment(
            total = Cents(sale.totalCents),
            alreadyPaid = Cents(sale.paidCents),
            amount = Cents(amountCents)
        )
        if (validation !is PaymentValidation.Accepted) return validation
        val result = validation.result
        val salePaymentId = UUID.randomUUID().toString()
        insertPayment(
            PaymentEntity(
                id = salePaymentId, saleId = saleId,
                amountCents = amountCents, paidAt = paidAt, note = note.trim(),
                externalReference = externalReference,
                paymentMethod = paymentMethod
            )
        )
        if (bankAccountId != null) {
            recordBankAccountMovement(
                BankAccountMovementEntity(
                    id = "sale-payment:$salePaymentId",
                    bankAccountId = bankAccountId,
                    movementType = "SALE_PAYMENT",
                    referenceType = "SALE_PAYMENT",
                    referenceId = salePaymentId,
                    amountCents = amountCents,
                    occurredAt = paidAt,
                    createdAt = paidAt
                )
            )
        }
        val nextStatus = if (result.remaining.value == 0L) "paid" else "partial"
        check(updateSalePayment(
            saleId, result.newPaid.value, result.remaining.value, nextStatus
        ) == 1) { "La venta cambió durante el registro del abono." }
        return validation
    }


    @Query("SELECT * FROM payments WHERE id = :paymentId LIMIT 1")
    abstract suspend fun paymentById(paymentId: String): PaymentEntity?

    @Query("SELECT * FROM payments WHERE externalReference = :reference LIMIT 1")
    abstract suspend fun paymentByExternalReference(reference: String): PaymentEntity?

    @Query("SELECT COUNT(*) FROM payments WHERE externalReference = :reference")
    abstract suspend fun paymentReferenceCount(reference: String): Int

    /** Reverses a customer collection using a negative compensating ledger row. */
    @Transaction
    open suspend fun reverseSalePayment(
        paymentId: String, reversedAt: String, reason: String
    ): Boolean {
        require(reason.isNotBlank()) { "Indica el motivo de la reversión." }
        val original = paymentById(paymentId)
            ?: throw IllegalArgumentException("No se encontró el cobro original.")
        val sale = findSale(original.saleId)
            ?: throw IllegalArgumentException("La venta asociada ya no existe.")
        val originalBankMovement = verifiedOriginalPaymentBankMovement(original.paymentMethod, "sale-payment:${original.id}", "SALE_PAYMENT", original.id, "SALE_PAYMENT")
        if (originalBankMovement != null) {
            val account = bankAccountById(originalBankMovement.bankAccountId)
                ?: throw IllegalArgumentException("La cuenta bancaria del cobro original ya no existe.")
            requireBankCurrencyMatch(account, sale.currencyCode, "la reversión del cobro de venta")
        }
        val reversalReference = "REVERSAL:$paymentId"
        val existingReversal = paymentByExternalReference(reversalReference)
        if (existingReversal != null) {
            require(existingReversal.saleId == original.saleId &&
                existingReversal.amountCents == -original.amountCents &&
                existingReversal.paidAt == reversedAt &&
                existingReversal.note == "REVERSIÓN de cobro ${original.id}: ${reason.trim()}" &&
                existingReversal.paymentMethod == original.paymentMethod
            ) { "La reversión ya existe con datos diferentes." }
            requireExactPaymentReversalMovement(
                bankAccountMovementByReference("SALE_PAYMENT", original.id, "SALE_PAYMENT"),
                original.id, "SALE_PAYMENT_REVERSAL", reversedAt
            )
            return true
        }
        requireOpenPeriod(reversedAt, sale.currencyCode)
        require(original.amountCents > 0L) {
            "Solo se puede revertir un cobro original."
        }
        require(reversedAt >= original.paidAt) {
            "La reversión no puede tener fecha anterior al cobro original."
        }
        require(paymentReferenceCount(reversalReference) == 0) {
            "Este cobro ya fue revertido."
        }
        require(sale.status != "cancelled") {
            "No se puede revertir un cobro de una venta anulada."
        }
        require(sale.paidCents >= original.amountCents) {
            "El saldo aplicado no permite revertir este cobro."
        }
        val nextPaid = sale.paidCents - original.amountCents
        val nextBalance = sale.totalCents - nextPaid
        require(nextPaid >= 0L && nextBalance >= 0L) {
            "La reversión produciría saldos inconsistentes."
        }
        insertPayment(PaymentEntity(
            id = UUID.randomUUID().toString(),
            saleId = original.saleId,
            amountCents = -original.amountCents,
            paidAt = reversedAt,
            note = "REVERSIÓN de cobro ${original.id}: ${reason.trim()}",
            externalReference = reversalReference,
            paymentMethod = original.paymentMethod
        ))
        if (originalBankMovement != null) {
            recordBankAccountMovement(
                BankAccountMovementEntity(
                    id = "sale-payment-reversal:" + original.id,
                    bankAccountId = originalBankMovement.bankAccountId,
                    movementType = "SALE_PAYMENT_REVERSAL",
                    referenceType = "SALE_PAYMENT_REVERSAL",
                    referenceId = original.id,
                    amountCents = -originalBankMovement.amountCents,
                    occurredAt = reversedAt,
                    createdAt = reversedAt,
                    reversalOfMovementId = originalBankMovement.id
                )
            )
        }
        val nextStatus = if (nextPaid == 0L) "open" else if (nextBalance == 0L) "paid" else "partial"
        check(updateSalePayment(original.saleId, nextPaid, nextBalance, nextStatus) == 1) {
            "No se pudo actualizar el saldo de la venta tras la reversión."
        }
        return true
    }


    @Query("SELECT * FROM sale_lines WHERE saleId = :saleId")
    abstract suspend fun saleLinesForSale(saleId: String): List<SaleLineEntity>

    @Query("SELECT * FROM sale_service_lines WHERE saleId = :saleId ORDER BY id")
    abstract suspend fun saleServiceLinesForSale(saleId: String): List<SaleServiceLineEntity>
    @Query("SELECT * FROM sale_lines WHERE id = :lineId LIMIT 1")
    abstract suspend fun saleLineById(lineId: String): SaleLineEntity?

    @Transaction
    open suspend fun saleLineNetAmountCents(saleId: String, lineId: String): Long {
        val sale = findSale(saleId) ?: throw IllegalArgumentException("La venta no existe.")
        val lines = saleLinesForSale(saleId)
        val line = lines.firstOrNull { it.id == lineId }
            ?: throw IllegalArgumentException("La línea de venta no existe.")
        return discountedLineAmountCents(
            sale.subtotalCents, sale.discountCents,
            lines.map { it.id to it.lineTotalCents }, line.id
        )
    }
    @Query("SELECT COALESCE(SUM(quantityMilliUnits), 0) FROM sale_return_lines WHERE saleLineId = :lineId")
    abstract suspend fun returnedQuantityForSaleLine(lineId: String): Long
    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM sales_returns WHERE saleId = :saleId")
    abstract suspend fun totalReturnsForSale(saleId: String): Long
    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM sale_return_lines WHERE saleLineId = :lineId")
    abstract suspend fun returnedAmountForSaleLine(lineId: String): Long
    @Query("UPDATE products SET stockMilliUnits = stockMilliUnits + :quantity, updatedAt = :updatedAt WHERE id = :productId")
    abstract suspend fun addReturnedStock(productId: String, quantity: Long, updatedAt: String): Int
    @Query("UPDATE sales SET totalCents = :total, paidCents = :paid, balanceCents = :balance, status = :status WHERE id = :saleId")
    abstract suspend fun applyReturnToSale(saleId: String, total: Long, paid: Long, balance: Long, status: String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSaleReturn(saleReturn: SaleReturnEntity)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSaleReturnLines(lines: List<SaleReturnLineEntity>)

    @Query("SELECT * FROM sale_return_lines WHERE returnId = :returnId ORDER BY id")
    abstract suspend fun saleReturnLinesForReturn(returnId: String): List<SaleReturnLineEntity>

    /** Atomically registers a return. settlement is "credit" or "refund". */
    @Transaction
    open suspend fun createSaleReturn(saleReturn: SaleReturnEntity, lines: List<SaleReturnLineEntity>) {
        val normalizedReturn = saleReturn.copy(
            reason = saleReturn.reason.trim(),
            paymentMethod = "Sin clasificar",
            refundStatus = if (saleReturn.settlement == "refund") "pending" else "not_applicable",
            refundCompletedAt = null
        )
        val existingReturn = saleReturnById(saleReturn.id)
        if (existingReturn != null) {
            val persistedLines = saleReturnLinesById(saleReturn.id)
                .sortedBy { it.saleLineId }
                .map { it.copy(id = "") }
            val requestedLines = lines.sortedBy { it.saleLineId }.map { it.copy(id = "") }
            require(existingReturn == normalizedReturn && persistedLines == requestedLines) {
                "El identificador de devolución de venta ya existe con datos diferentes."
            }
            return
        }
        val saleForPeriod = findSale(saleReturn.saleId) ?: throw IllegalArgumentException("La venta no existe.")
        requireOpenPeriod(saleReturn.createdAt, saleForPeriod.currencyCode)
        require(saleReturn.amountCents > 0 && lines.isNotEmpty())
        require(saleReturn.settlement == "credit" || saleReturn.settlement == "refund")
        require(saleReturn.paymentMethod in setOf("Efectivo", "Transferencia", "Sin clasificar"))
        require(saleReturn.settlement != "credit" || saleReturn.paymentMethod == "Sin clasificar")
        require(saleReturn.refundStatus == if (saleReturn.settlement == "refund") "pending" else "not_applicable")
        require(saleReturn.refundCompletedAt == null)
        require(saleReturn.reason.isNotBlank())
        val sale = findSale(saleReturn.saleId) ?: throw IllegalArgumentException("La venta no existe.")
        require(sale.status != "cancelled") { "No se puede devolver una venta cancelada." }
        val originalSaleLines = saleLinesForSale(sale.id)
        require(lines.map { it.saleLineId }.distinct().size == lines.size) { "No repitas una misma línea en la devolución." }
        require(lines.all { it.returnId == saleReturn.id && it.quantityMilliUnits > 0 &&
            it.amountCents > 0 && it.costCents >= 0 && (it.condition == "restock" || it.condition == "damaged") }) {
            "El detalle de devolución contiene datos inválidos."
        }
        require(lines.fold(0L) { acc, line -> Math.addExact(acc, line.amountCents) } == saleReturn.amountCents) {
            "El importe no coincide con el detalle de la devolución."
        }
        require(saleReturn.amountCents <= sale.totalCents) {
            "La devolución supera el importe pendiente de devolver."
        }
        val restockTotals = linkedMapOf<String, Pair<Long, Long>>()
        lines.forEach { line ->
            val original = saleLineById(line.saleLineId) ?: throw IllegalArgumentException("La línea original no existe.")
            require(original.saleId == sale.id && original.productId == line.productId) {
                "La línea no pertenece a esta venta."
            }
            require(line.costCents == calculateLineTotalCents(line.quantityMilliUnits, original.unitCostCents)) {
                "El costo devuelto no coincide con el costo histórico de la venta."
            }
            val alreadyReturned = returnedQuantityForSaleLine(original.id)
            val cumulativeReturnedQuantity = Math.addExact(alreadyReturned, line.quantityMilliUnits)
            require(cumulativeReturnedQuantity <= original.quantityMilliUnits) {
                "La cantidad devuelta supera la cantidad vendida."
            }
            val cumulativeReturnedAmount = Math.addExact(returnedAmountForSaleLine(original.id), line.amountCents)
            val netLineAmount = discountedLineAmountCents(
                sale.subtotalCents, sale.discountCents,
                originalSaleLines.map { it.id to it.lineTotalCents }, original.id
            )
            val proportionalAmountLimit = calculateProportionalAmountCents(
                netLineAmount, original.quantityMilliUnits, cumulativeReturnedQuantity
            )
            require(cumulativeReturnedAmount <= proportionalAmountLimit) {
                "El importe devuelto supera el valor correspondiente a la cantidad devuelta."
            }
            if (line.condition == "restock") {
                val previous = restockTotals[line.productId] ?: (0L to 0L)
                restockTotals[line.productId] = Math.addExact(previous.first, line.quantityMilliUnits) to
                    Math.addExact(previous.second, line.costCents)
            }
        }
        // Aggregate every returned line for the same product before rounding once.
        restockTotals.forEach { (productId, totals) ->
            val quantity = totals.first
            val returnedCostCents = totals.second
            val product = findProduct(productId) ?: throw IllegalArgumentException("El producto no existe.")
            val after = Math.addExact(product.stockMilliUnits, quantity)
            // Restocked goods re-enter inventory at their original sale cost snapshot.
            // Recalculate the weighted average instead of retaining a later purchase's cost.
            val costBefore = product.costCents
            val returnedCostNumerator = BigInteger.valueOf(returnedCostCents)
                .multiply(BigInteger.valueOf(1_000L))
            val averageCostNumerator = if (product.stockMilliUnits == 0L || costBefore == 0L) {
                returnedCostNumerator
            } else {
                BigInteger.valueOf(product.stockMilliUnits)
                    .multiply(BigInteger.valueOf(costBefore))
                    .add(returnedCostNumerator)
            }
            val averageCostDenominator = if (product.stockMilliUnits == 0L || costBefore == 0L) {
                quantity
            } else {
                after
            }
            val roundedAverageCost = averageCostNumerator
                .add(BigInteger.valueOf(averageCostDenominator / 2L))
                .divide(BigInteger.valueOf(averageCostDenominator))
            check(roundedAverageCost.signum() >= 0 && roundedAverageCost <= BigInteger.valueOf(Long.MAX_VALUE)) {
                "El costo promedio de la devolución supera el rango permitido."
            }
            val costAfter = roundedAverageCost.toLong()
            check(addReturnedStock(productId, quantity, saleReturn.createdAt) == 1) {
                "No se pudo reponer el inventario."
            }
            check(updateProductCostForReturn(productId, costAfter, saleReturn.createdAt) == 1) {
                "No se pudo actualizar el costo promedio del producto devuelto."
            }
            insertStockMovements(listOf(StockMovementEntity(
                id = UUID.randomUUID().toString(), productId = productId,
                movementType = "SALE_RETURN", direction = "IN",
                quantityMilliUnits = quantity,
                balanceBeforeMilliUnits = product.stockMilliUnits,
                balanceAfterMilliUnits = after, reference = "Devolución " + saleReturn.id,
                sourceId = saleReturn.id, createdAt = saleReturn.createdAt,
                costBeforeCents = costBefore,
                costAfterCents = costAfter,
                costCurrencyCode = product.costCurrencyCode
            )))
        }
        val nextTotal: Long
        val nextPaid: Long
        val nextBalance: Long
        if (saleReturn.settlement == "credit") {
            require(saleReturn.amountCents <= sale.balanceCents) {
                "El crédito de devolución no puede superar el saldo pendiente."
            }
            nextTotal = sale.totalCents - saleReturn.amountCents
            nextPaid = sale.paidCents
            nextBalance = sale.balanceCents - saleReturn.amountCents
        } else {
            require(saleReturn.amountCents <= sale.paidCents) {
                "El reembolso no puede superar lo que el cliente ha pagado."
            }
            nextTotal = sale.totalCents - saleReturn.amountCents
            nextPaid = sale.paidCents - saleReturn.amountCents
            nextBalance = sale.balanceCents
        }
        insertSaleReturn(normalizedReturn)
        insertSaleReturnLines(lines)
        val nextStatus = when {
            nextBalance == 0L -> "paid"
            nextPaid == 0L -> "open"
            else -> "partial"
        }
        check(applyReturnToSale(sale.id, nextTotal, nextPaid, nextBalance, nextStatus) == 1) {
            "No se pudo actualizar el saldo de la venta."
        }
    }

    @Query("UPDATE products SET stockMilliUnits = :newBalance, updatedAt = :updatedAt WHERE id = :productId AND active = 1")
    abstract suspend fun setProductStock(productId: String, newBalance: Long, updatedAt: String): Int

    @Query("SELECT * FROM stock_movements WHERE productId = :productId ORDER BY createdAt DESC, rowid DESC")
    abstract suspend fun stockMovementsForProduct(productId: String): List<StockMovementEntity>

    @Query("SELECT * FROM stock_movements WHERE productId = :productId ORDER BY createdAt DESC, rowid DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun stockMovementsForProductPage(productId: String, limit: Int, offset: Int): List<StockMovementEntity>

    @Query("SELECT COUNT(*) FROM stock_movements WHERE productId = :productId")
    abstract suspend fun stockMovementsForProductCount(productId: String): Int

    @Query("SELECT * FROM stock_movements WHERE sourceId = :sourceId AND movementType = :movementType ORDER BY productId, createdAt, id")
    abstract suspend fun cancellationMovements(sourceId: String, movementType: String): List<StockMovementEntity>

    @Query("SELECT * FROM stock_movements ORDER BY createdAt DESC, rowid DESC LIMIT :limit")
    abstract suspend fun recentStockMovements(limit: Int = 100): List<StockMovementEntity>

    @Query("SELECT * FROM stock_movements ORDER BY createdAt DESC, rowid DESC LIMIT :limit OFFSET :offset")
    abstract suspend fun stockMovementsPage(limit: Int, offset: Int): List<StockMovementEntity>

    @Query("SELECT COUNT(*) FROM stock_movements")
    abstract suspend fun stockMovementCount(): Int

    @Query("""
        SELECT sm.id AS movementId, sm.productId AS productId, p.name AS productName,
               p.sku AS sku, sm.movementType AS movementType, sm.direction AS direction,
               sm.quantityMilliUnits AS quantityMilliUnits,
               sm.balanceBeforeMilliUnits AS balanceBeforeMilliUnits,
               sm.balanceAfterMilliUnits AS balanceAfterMilliUnits,
               sm.reference AS reference, sm.sourceId AS sourceId, sm.createdAt AS createdAt,
               sm.costBeforeCents AS costBeforeCents, sm.costAfterCents AS costAfterCents, sm.costCurrencyCode AS costCurrencyCode
        FROM stock_movements sm
        INNER JOIN products p ON p.id = sm.productId
        WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive
          AND (:productId IS NULL OR sm.productId = :productId)
        ORDER BY sm.createdAt ASC, sm.rowid ASC
    """)
    abstract suspend fun inventoryMovementsReport(
        startInclusive: String,
        endExclusive: String,
        productId: String? = null
    ): List<InventoryMovementReportRow>

    @Query("""
        SELECT sm.id AS movementId, sm.productId AS productId, p.name AS productName,
               p.sku AS sku, sm.movementType AS movementType, sm.direction AS direction,
               sm.quantityMilliUnits AS quantityMilliUnits,
               sm.balanceBeforeMilliUnits AS balanceBeforeMilliUnits,
               sm.balanceAfterMilliUnits AS balanceAfterMilliUnits,
               sm.reference AS reference, sm.sourceId AS sourceId, sm.createdAt AS createdAt,
               sm.costBeforeCents AS costBeforeCents, sm.costAfterCents AS costAfterCents, sm.costCurrencyCode AS costCurrencyCode
        FROM stock_movements sm
        INNER JOIN products p ON p.id = sm.productId
        WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive
          AND (:productId IS NULL OR sm.productId = :productId)
        ORDER BY sm.createdAt ASC, sm.rowid ASC
        LIMIT :limit OFFSET :offset
    """)
    abstract suspend fun inventoryMovementsReportPage(
        startInclusive: String,
        endExclusive: String,
        productId: String?,
        limit: Int,
        offset: Int
    ): List<InventoryMovementReportRow>

    @Query("""
        SELECT COUNT(*) FROM stock_movements sm
        WHERE sm.createdAt >= :startInclusive AND sm.createdAt < :endExclusive
          AND (:productId IS NULL OR sm.productId = :productId)
    """)
    abstract suspend fun inventoryMovementsReportCount(
        startInclusive: String,
        endExclusive: String,
        productId: String?
    ): Int

    @Query("""
        SELECT COUNT(*) FROM stock_movements
        WHERE movementType = 'ADJUSTMENT' AND sourceId = :operationId
    """)
    abstract suspend fun adjustmentOperationCount(operationId: String): Int

    @Query("""
        SELECT * FROM stock_movements
        WHERE movementType = 'ADJUSTMENT' AND sourceId = :operationId
        ORDER BY createdAt ASC, id ASC
    """)
    abstract suspend fun adjustmentMovementsByOperationId(operationId: String): List<StockMovementEntity>

    /** Manual stock correction with an idempotent operation key and an auditable ledger row. */
    @Transaction
    open suspend fun adjustStock(
        productId: String,
        deltaMilliUnits: Long,
        reason: String,
        occurredAt: String,
        operationId: String
    ) {
        require(operationId.isNotBlank()) { "La referencia del ajuste es obligatoria." }
        require(deltaMilliUnits != 0L && deltaMilliUnits != Long.MIN_VALUE) {
            "Indica una cantidad válida distinta de cero."
        }
        require(reason.isNotBlank()) { "Indica el motivo del ajuste." }
        require(occurredAt.isNotBlank()) { "La fecha del ajuste es obligatoria." }
        val existing = adjustmentMovementsByOperationId(operationId)
        if (existing.isNotEmpty()) {
            val expectedDirection = if (deltaMilliUnits > 0L) "IN" else "OUT"
            require(existing.size == 1 &&
                existing.single().productId == productId &&
                existing.single().direction == expectedDirection &&
                existing.single().quantityMilliUnits == kotlin.math.abs(deltaMilliUnits) &&
                existing.single().reference == reason.trim() &&
                existing.single().createdAt == occurredAt
            ) {
                "La referencia del ajuste ya existe con datos diferentes."
            }
            return
        }
        val product = findProduct(productId)
            ?: throw IllegalArgumentException("El producto no existe.")
        requireOpenPeriod(occurredAt, product.costCurrencyCode)
        require(product.active) { "No se puede ajustar un producto inactivo." }
        val next = Math.addExact(product.stockMilliUnits, deltaMilliUnits)
        require(next >= 0L) { "El ajuste no puede dejar existencias negativas." }
        check(setProductStock(productId, next, occurredAt) == 1) {
            "No se pudo actualizar la existencia."
        }
        insertStockMovements(listOf(StockMovementEntity(
            id = UUID.randomUUID().toString(),
            productId = productId,
            movementType = "ADJUSTMENT",
            direction = if (deltaMilliUnits > 0L) "IN" else "OUT",
            quantityMilliUnits = Math.abs(deltaMilliUnits),
            balanceBeforeMilliUnits = product.stockMilliUnits,
            balanceAfterMilliUnits = next,
            reference = reason.trim(),
            sourceId = operationId,
            createdAt = occurredAt,
            costBeforeCents = product.costCents,
            costAfterCents = product.costCents,
            costCurrencyCode = product.costCurrencyCode
        )))
    }



    /**
     * Registers a production lot atomically: ingredient stock is consumed, finished
     * stock is increased at weighted-average cost, and every movement is auditable.
     * operationId is unique so a retried save can never apply the lot twice.
     */
    @Transaction
    open suspend fun registerProductionBatch(
        batch: ProductionBatchEntity,
        consumptions: List<ProductionConsumptionEntity>,
        newProduct: ProductEntity? = null
    ) {
        require(batch.id.isNotBlank() && batch.operationId.isNotBlank()) { "La referencia de producción es obligatoria." }
        // A retry is a no-op only when the operation key and its original input
        // describe the same production. Reusing the key with edited input is a conflict.
        val previousBatch = productionBatchByOperationId(batch.operationId)
        if (previousBatch != null) {
            require(previousBatch.id == batch.id) {
                "La referencia de esta operación ya pertenece a otro lote de producción."
            }
            require(
                previousBatch.productId == batch.productId &&
                    previousBatch.quantityMilliUnits == batch.quantityMilliUnits &&
                    previousBatch.additionalCostCents == batch.additionalCostCents &&
                    previousBatch.mode == batch.mode &&
                    previousBatch.notes == batch.notes &&
                    previousBatch.createdAt == batch.createdAt &&
                    (batch.totalCostCents == 0L || previousBatch.totalCostCents == batch.totalCostCents) &&
                    (batch.unitCostCents == 0L || previousBatch.unitCostCents == batch.unitCostCents)
            ) {
                "La referencia de producción ya fue utilizada con datos diferentes."
            }
            require(consumptions.all { it.quantityMilliUnits > 0L && it.productId != batch.productId }) {
                "Los ingredientes del reintento no son válidos."
            }
            val requestedConsumptions = consumptions.groupBy { it.productId }.mapValues { (_, rows) ->
                rows.fold(0L) { total, row -> Math.addExact(total, row.quantityMilliUnits) }
            }
            val savedConsumptionRows = productionConsumptionsForBatch(previousBatch.id)
            val savedConsumptions = savedConsumptionRows
                .associate { it.productId to it.quantityMilliUnits }
            require(requestedConsumptions == savedConsumptions) {
                "La referencia de producción ya fue utilizada con ingredientes diferentes."
            }
            val retryOutput = findProduct(batch.productId)
                ?: throw IllegalArgumentException("El producto terminado del reintento ya no existe.")
            val retryCurrency = requireValidOperationCurrency(
                retryOutput.costCurrencyCode,
                "costo del producto terminado ${retryOutput.name}"
            )
            require(previousBatch.costCurrencyCode == retryCurrency) {
                "La moneda del lote de producción ya no coincide con la moneda de costo del producto terminado."
            }
            require(savedConsumptionRows.all { saved ->
                saved.costCurrencyCode == retryCurrency &&
                    findProduct(saved.productId)?.costCurrencyCode == retryCurrency
            }) {
                "La moneda de un consumo guardado ya no coincide con la moneda del lote o del ingrediente."
            }
            val outputMovements = stockMovementsForProduct(batch.productId)
                .filter { it.sourceId == batch.id }
            require(outputMovements.size == 1) {
                "El historial de inventario del lote de producción está incompleto o duplicado."
            }
            val outputMovement = outputMovements.single()
            require(
                outputMovement.movementType == "PRODUCTION" &&
                    outputMovement.direction == "IN" &&
                    outputMovement.quantityMilliUnits == previousBatch.quantityMilliUnits &&
                    outputMovement.createdAt == previousBatch.createdAt &&
                    outputMovement.costCurrencyCode == retryCurrency
            ) {
                "El movimiento de entrada del lote no coincide con su registro de producción."
            }
            savedConsumptionRows.forEach { saved ->
                val ingredientMovements = stockMovementsForProduct(saved.productId)
                    .filter { it.sourceId == batch.id }
                val ingredientMovement = ingredientMovements.singleOrNull()
                require(
                    ingredientMovement != null &&
                        ingredientMovement.movementType == "PRODUCTION_CONSUMPTION" &&
                        ingredientMovement.direction == "OUT" &&
                        ingredientMovement.quantityMilliUnits == saved.quantityMilliUnits &&
                        ingredientMovement.createdAt == previousBatch.createdAt &&
                        ingredientMovement.costCurrencyCode == retryCurrency &&
                        ingredientMovement.costBeforeCents == saved.unitCostCents &&
                        ingredientMovement.costAfterCents == saved.unitCostCents
                ) {
                    "El movimiento de consumo de ${saved.productId} no coincide con el lote de producción."
                }
            }
            if (newProduct != null) {
                val savedProduct = findProduct(batch.productId)
                val expectedProduct = newProduct.copy(
                    sku = newProduct.sku.trim(),
                    name = newProduct.name.trim(),
                    costCents = 0L,
                    stockMilliUnits = 0L
                )
                require(
                    savedProduct?.copy(costCents = 0L, stockMilliUnits = 0L) == expectedProduct
                ) {
                    "La referencia de producción ya fue utilizada con datos de producto diferentes."
                }
            } else {
                require(findProduct(batch.productId) != null) { "El producto terminado del reintento ya no existe." }
            }
            return
        }
        requireOpenPeriod(batch.createdAt, batch.costCurrencyCode)
        require(batch.quantityMilliUnits > 0L) { "La cantidad producida debe ser mayor que cero." }
        require(batch.createdAt.isNotBlank()) { "La fecha de producción es obligatoria." }
        require(batch.mode == "quick" || batch.mode == "recipe") { "El tipo de producción no es válido." }
        require(batch.notes.length <= 2_000) { "Las notas superan el tamaño permitido." }
        if (newProduct != null) {
            require(newProduct.id == batch.productId) { "El producto nuevo no coincide con el lote de producción." }
            require(newProduct.sku.isNotBlank() && newProduct.name.isNotBlank()) { "El código y el nombre del producto son obligatorios." }
            require(newProduct.costCents == 0L && newProduct.stockMilliUnits == 0L) {
                "El producto nuevo debe iniciar sin existencias; la producción registrará su inventario y costo."
            }
            require(newProduct.priceCents > 0L) { "Configura un precio de venta válido para el producto nuevo." }
            require(newProduct.updatedAt == batch.createdAt) { "La fecha del producto no coincide con la fecha del lote." }
            val normalizedSku = newProduct.sku.trim()
            require(productIdForBarcode(normalizedSku) == null) { "El código SKU ya está asignado como código de barras a otro producto." }
            insertProduct(newProduct.copy(sku = normalizedSku, name = newProduct.name.trim()))
            insertProductBarcode(ProductBarcodeEntity(normalizedSku, newProduct.id, batch.createdAt))
        } else {
            require(findProduct(batch.productId) != null) { "El producto terminado no existe." }
        }
        val output = findProduct(batch.productId) ?: throw IllegalArgumentException("El producto terminado no existe.")
        require(output.active) { "El producto terminado está inactivo." }
        val outputCostCurrency = requireValidOperationCurrency(
            output.costCurrencyCode,
            "costo del producto terminado ${output.name}"
        )
        require(output.stockMilliUnits == 0L || output.costCents > 0L) { "El costo del inventario actual de ${output.name} no está configurado. Corrige su costo antes de fabricar más unidades." }
        require(consumptions.all { it.quantityMilliUnits > 0L }) { "Las cantidades de ingredientes deben ser mayores que cero." }
        require(consumptions.none { it.productId == batch.productId }) { "El producto terminado no puede consumirse como ingrediente del mismo lote." }
        if (batch.mode == "quick") {
            require(consumptions.isEmpty()) { "La producción rápida no debe incluir consumos de receta." }
        } else {
            require(consumptions.isNotEmpty()) { "Agrega al menos un ingrediente para la producción por receta." }
        }

        val grouped = consumptions.groupBy { it.productId }
        var calculatedCost = 0L
        val normalizedLines = mutableListOf<ProductionConsumptionEntity>()
        grouped.forEach { (ingredientId, lines) ->
            val ingredient = findProduct(ingredientId)
                ?: throw IllegalArgumentException("Uno de los ingredientes ya no existe.")
            require(ingredient.active) { "Un ingrediente está inactivo: ${ingredient.name}." }
            val ingredientCostCurrency = requireValidOperationCurrency(
                ingredient.costCurrencyCode,
                "costo del ingrediente ${ingredient.name}"
            )
            require(ingredientCostCurrency == outputCostCurrency) {
                "No se puede fabricar ${output.name} con ${ingredient.name}: sus costos están en monedas diferentes ($outputCostCurrency y $ingredientCostCurrency). Ajusta la moneda del costo antes de registrar la producción."
            }
            require(ingredient.costCents > 0L) { "El costo promedio de ${ingredient.name} no está configurado. Registra su costo antes de usarlo en una receta." }
            val quantity = lines.fold(0L) { total, line -> Math.addExact(total, line.quantityMilliUnits) }
            require(ingredient.stockMilliUnits >= quantity) { "Existencia insuficiente de ${ingredient.name}. Disponible: ${ingredient.stockMilliUnits / 1000.0}." }
            val lineCost = divideHalfUp(BigInteger.valueOf(ingredient.costCents).multiply(BigInteger.valueOf(quantity)), BigInteger.valueOf(1000L))
            calculatedCost = Math.addExact(calculatedCost, lineCost)
            normalizedLines += ProductionConsumptionEntity(
                id = UUID.randomUUID().toString(),
                batchId = batch.id,
                productId = ingredientId,
                quantityMilliUnits = quantity,
                unitCostCents = ingredient.costCents,
                totalCostCents = lineCost,
                costCurrencyCode = ingredientCostCurrency
            )
        }
        require(batch.additionalCostCents >= 0L) { "Los costos adicionales no pueden ser negativos." }
        val totalCost = if (batch.mode == "recipe") Math.addExact(calculatedCost, batch.additionalCostCents) else batch.totalCostCents
        require(totalCost > 0L) { "El costo de producción debe ser mayor que cero para calcular correctamente la ganancia." }
        if (batch.mode == "recipe") {
            require(batch.totalCostCents == 0L || batch.totalCostCents == totalCost) {
                "El costo de la receta cambió; vuelve a calcular el lote antes de guardarlo."
            }
        }
        val unitCost = divideHalfUp(
            BigInteger.valueOf(totalCost).multiply(BigInteger.valueOf(1000L)),
            BigInteger.valueOf(batch.quantityMilliUnits)
        )
        val nextStock = Math.addExact(output.stockMilliUnits, batch.quantityMilliUnits)
        val weightedCost = divideHalfUp(
            BigInteger.valueOf(output.stockMilliUnits).multiply(BigInteger.valueOf(output.costCents))
                .add(BigInteger.valueOf(batch.quantityMilliUnits).multiply(BigInteger.valueOf(unitCost))),
            BigInteger.valueOf(nextStock)
        )
        val savedBatch = batch.copy(
            totalCostCents = totalCost,
            unitCostCents = unitCost,
            costCurrencyCode = outputCostCurrency
        )
        insertProductionBatch(savedBatch)
        if (normalizedLines.isNotEmpty()) {
            insertProductionConsumptions(normalizedLines)
            normalizedLines.forEach { line ->
                val ingredient = findProduct(line.productId)!!
                val after = ingredient.stockMilliUnits - line.quantityMilliUnits
                check(setProductStock(ingredient.id, after, batch.createdAt) == 1) {
                    "No se pudo descontar el ingrediente ${ingredient.name}."
                }
                insertStockMovements(listOf(StockMovementEntity(
                    id = UUID.randomUUID().toString(), productId = ingredient.id,
                    movementType = "PRODUCTION_CONSUMPTION", direction = "OUT",
                    quantityMilliUnits = line.quantityMilliUnits,
                    balanceBeforeMilliUnits = ingredient.stockMilliUnits,
                    balanceAfterMilliUnits = after,
                    reference = "Consumo de producción ${batch.id}",
                    sourceId = batch.id, createdAt = batch.createdAt,
                    costBeforeCents = ingredient.costCents,
                    costAfterCents = ingredient.costCents,
                    costCurrencyCode = outputCostCurrency
                )))
            }
        }
        check(updateProductStockAndCost(batch.productId, nextStock, weightedCost, batch.createdAt) == 1) {
            "No se pudo incorporar el producto terminado al inventario."
        }
        insertStockMovements(listOf(StockMovementEntity(
            id = UUID.randomUUID().toString(), productId = output.id,
            movementType = "PRODUCTION", direction = "IN",
            quantityMilliUnits = batch.quantityMilliUnits,
            balanceBeforeMilliUnits = output.stockMilliUnits,
            balanceAfterMilliUnits = nextStock,
            reference = "Producción propia ${batch.id}",
            sourceId = batch.id, createdAt = batch.createdAt,
            costBeforeCents = output.costCents,
            costAfterCents = weightedCost,
            costCurrencyCode = outputCostCurrency
        )))
    }

    private fun divideHalfUp(numerator: BigInteger, denominator: BigInteger): Long {
        require(denominator.signum() > 0)
        val parts = numerator.divideAndRemainder(denominator)
        val rounded = if (parts[1].abs().multiply(BigInteger.valueOf(2L)) >= denominator.abs()) {
            parts[0].add(BigInteger.valueOf(if (numerator.signum() >= 0) 1L else -1L))
        } else parts[0]
        require(rounded >= BigInteger.valueOf(Long.MIN_VALUE) && rounded <= BigInteger.valueOf(Long.MAX_VALUE)) { "El costo de producción supera el límite permitido." }
        return rounded.toLong()
    }

    private fun aggregateQuantities(items: List<Pair<String, Long>>): Map<String, Long> {
        val result = linkedMapOf<String, Long>()
        items.forEach { (id, quantity) ->
            require(quantity > 0)
            result[id] = Math.addExact(result[id] ?: 0L, quantity)
        }
        return result
    }


    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertServiceCategory(category: ServiceCategoryEntity)

    @Query("UPDATE service_categories SET name = :name, description = :description, updatedAt = :updatedAt WHERE id = :categoryId")
    abstract suspend fun updateServiceCategory(categoryId: String, name: String, description: String, updatedAt: String): Int

    @Query("UPDATE services SET category = :categoryName WHERE categoryId = :categoryId")
    abstract suspend fun updateServicesCategoryLabel(categoryId: String, categoryName: String): Int

    @Query("UPDATE service_categories SET active = :active, updatedAt = :updatedAt WHERE id = :categoryId")
    abstract suspend fun setServiceCategoryActive(categoryId: String, active: Boolean, updatedAt: String): Int

    @Query("SELECT * FROM service_categories WHERE active = 1 ORDER BY name COLLATE NOCASE")
    abstract suspend fun activeServiceCategories(): List<ServiceCategoryEntity>

    @Query("SELECT * FROM service_categories ORDER BY active DESC, name COLLATE NOCASE")
    abstract suspend fun allServiceCategories(): List<ServiceCategoryEntity>

    @Query("SELECT * FROM service_categories WHERE id = :categoryId LIMIT 1")
    abstract suspend fun serviceCategoryById(categoryId: String): ServiceCategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertService(service: ServiceEntity)

    @Query("""UPDATE services SET name = :name, category = :category, categoryId = :categoryId,
        description = :description, priceCents = :priceCents, estimatedCostCents = :estimatedCostCents,
        durationMinutes = :durationMinutes, updatedAt = :updatedAt
        WHERE id = :serviceId""")
    abstract suspend fun updateService(
        serviceId: String, name: String, category: String, categoryId: String?,
        description: String, priceCents: Long, estimatedCostCents: Long?,
        durationMinutes: Int, updatedAt: String
    ): Int

    @Query("UPDATE services SET active = :active, updatedAt = :updatedAt WHERE id = :serviceId")
    abstract suspend fun setServiceActive(serviceId: String, active: Boolean, updatedAt: String): Int

    @Query("SELECT * FROM services WHERE active = 1 ORDER BY category COLLATE NOCASE, name COLLATE NOCASE")
    abstract suspend fun activeServices(): List<ServiceEntity>

    @Query("SELECT * FROM services ORDER BY category COLLATE NOCASE, name COLLATE NOCASE")
    abstract suspend fun allServices(): List<ServiceEntity>

    @Query("SELECT * FROM services WHERE id = :serviceId LIMIT 1")
    abstract suspend fun serviceById(serviceId: String): ServiceEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertAppointment(appointment: AppointmentEntity)

    @Query("SELECT * FROM appointments ORDER BY scheduledAt ASC, id ASC")
    abstract suspend fun allAppointments(): List<AppointmentEntity>

    @Query("""
        SELECT a.* FROM appointments a
        WHERE a.status = 'completed'
          AND NOT EXISTS (
              SELECT 1 FROM sale_service_lines line
              WHERE line.appointmentId = a.id
          )
        ORDER BY a.scheduledAt DESC, a.id DESC
    """)
    abstract suspend fun completedUnbilledAppointments(): List<AppointmentEntity>

    @Query("SELECT * FROM appointments WHERE id = :appointmentId LIMIT 1")
    abstract suspend fun appointmentById(appointmentId: String): AppointmentEntity?

    @Query("UPDATE appointments SET status = :status, updatedAt = :updatedAt WHERE id = :appointmentId")
    protected abstract suspend fun persistAppointmentStatus(appointmentId: String, status: String, updatedAt: String): Int

    /**
     * Enforces the appointment lifecycle at the data boundary. A completed or cancelled
     * appointment is terminal; retries of the same status remain idempotent.
     */
    @Transaction
    open suspend fun updateAppointmentStatus(appointmentId: String, status: String, updatedAt: String): Int {
        require(status in setOf("pending", "confirmed", "completed", "cancelled")) {
            "El estado de la cita no es válido."
        }
        require(updatedAt.isNotBlank()) { "La fecha de actualización es obligatoria." }
        val current = appointmentById(appointmentId)
            ?: throw IllegalArgumentException("La cita no existe.")
        if (current.status == status) return 1
        val allowedNext = when (current.status) {
            "pending" -> setOf("confirmed", "completed", "cancelled")
            "confirmed" -> setOf("completed", "cancelled")
            "completed", "cancelled" -> emptySet()
            else -> emptySet()
        }
        require(status in allowedNext) {
            "No se puede cambiar una cita de ${current.status} a ${status}."
        }
        return persistAppointmentStatus(appointmentId, status, updatedAt)
    }

    @Query("UPDATE appointments SET notes = :notes, updatedAt = :updatedAt WHERE id = :appointmentId AND status IN ('pending', 'confirmed')")
    protected abstract suspend fun persistAppointmentNotes(appointmentId: String, notes: String, updatedAt: String): Int

    @Transaction
    open suspend fun updateAppointmentNotes(appointmentId: String, notes: String, updatedAt: String): Int {
        require(updatedAt.isNotBlank()) { "La fecha de actualización es obligatoria." }
        val current = appointmentById(appointmentId)
            ?: throw IllegalArgumentException("La cita no existe.")
        require(current.status == "pending" || current.status == "confirmed") {
            "Las notas de una cita realizada o cancelada no se pueden modificar."
        }
        return persistAppointmentNotes(appointmentId, notes, updatedAt)
    }

    @Query("""
        UPDATE appointments SET title = :title, scheduledAt = :scheduledAt,
            durationMinutes = :durationMinutes, agreedPriceCents = :agreedPriceCents,
            notes = :notes, updatedAt = :updatedAt
        WHERE id = :appointmentId AND status IN ('pending', 'confirmed')
    """)
    protected abstract suspend fun persistAppointmentDetails(
        appointmentId: String, title: String, scheduledAt: String,
        durationMinutes: Int, agreedPriceCents: Long, notes: String, updatedAt: String
    ): Int

    /** Edits operational details without allowing completed/cancelled history to be rewritten. */
    @Transaction
    open suspend fun updateAppointmentDetails(
        appointmentId: String, title: String, scheduledAt: String,
        durationMinutes: Int, agreedPriceCents: Long, notes: String, updatedAt: String
    ): Int {
        require(title.isNotBlank()) { "El motivo o título de la cita es obligatorio." }
        require(runCatching { java.time.LocalDateTime.parse(scheduledAt) }.isSuccess) {
            "La fecha y hora de la cita no son válidas."
        }
        require(durationMinutes in 1..1440) { "La duración debe estar entre 1 y 1440 minutos." }
        require(agreedPriceCents >= 0L) { "El precio acordado no puede ser negativo." }
        require(updatedAt.isNotBlank()) { "La fecha de actualización es obligatoria." }
        val current = appointmentById(appointmentId)
            ?: throw IllegalArgumentException("La cita no existe.")
        require(current.status == "pending" || current.status == "confirmed") {
            "Las citas realizadas o canceladas no se pueden modificar."
        }
        require(serviceChargeForAppointment(appointmentId) == null &&
            saleServiceLineForAppointment(appointmentId) == null) {
            "La cita ya tiene un registro financiero vinculado y no se puede modificar."
        }
        return persistAppointmentDetails(
            appointmentId, title.trim(), scheduledAt, durationMinutes,
            agreedPriceCents, notes, updatedAt
        )
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertServiceCharge(charge: ServiceChargeEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertServicePayment(payment: ServicePaymentEntity)

    @Query("SELECT * FROM service_charges WHERE id = :chargeId LIMIT 1")
    abstract suspend fun serviceChargeById(chargeId: String): ServiceChargeEntity?

    @Query("SELECT * FROM service_charges WHERE appointmentId = :appointmentId LIMIT 1")
    abstract suspend fun serviceChargeForAppointment(appointmentId: String): ServiceChargeEntity?

    @Query("SELECT * FROM service_payments WHERE id = :paymentId LIMIT 1")
    abstract suspend fun servicePaymentById(paymentId: String): ServicePaymentEntity?

    @Query("SELECT * FROM service_payments WHERE externalReference = :reference LIMIT 1")
    abstract suspend fun servicePaymentByExternalReference(reference: String): ServicePaymentEntity?

    @Query("SELECT COUNT(*) FROM service_payments WHERE externalReference = :reference")
    abstract suspend fun servicePaymentReferenceCount(reference: String): Int

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM service_payments WHERE chargeId = :chargeId AND reversedAt IS NULL")
    abstract suspend fun netServicePaymentsCents(chargeId: String): Long

    @Query("UPDATE service_charges SET status = :status, updatedAt = :updatedAt WHERE id = :chargeId")
    abstract suspend fun updateServiceChargeStatus(chargeId: String, status: String, updatedAt: String): Int

    @Query("UPDATE service_payments SET reversedAt = :reversedAt, reversalReason = :reason WHERE id = :paymentId AND reversedAt IS NULL")
    abstract suspend fun markServicePaymentReversed(paymentId: String, reversedAt: String, reason: String): Int

    /**
     * Recognizes revenue only after the appointment is marked completed. A charge is
     * independent of inventory and never creates a sale or stock movement.
     */
    @Transaction
    open suspend fun recordPerformedServiceCharge(charge: ServiceChargeEntity) {
        requireValidOperationCurrency(charge.currencyCode, "el cargo de servicio")
        requireOpenPeriod(charge.performedAt, charge.currencyCode)
        require(charge.id.isNotBlank() && charge.description.isNotBlank()) {
            "La descripción del servicio es obligatoria."
        }
        require(charge.amountCents > 0L) { "El importe del servicio debe ser mayor que cero." }
        require(charge.costCents == null || charge.costCents >= 0L) {
            "El costo estimado no puede ser negativo."
        }
        require(charge.status == "open") { "El cargo nuevo debe iniciar pendiente de cobro." }
        if (charge.appointmentId != null) {
            val appointment = appointmentById(charge.appointmentId)
                ?: throw IllegalArgumentException("La cita asociada no existe.")
            require(appointment.status == "completed") {
                "Solo se puede generar un cargo cuando la cita está marcada como realizada."
            }
            require(serviceChargeForAppointment(charge.appointmentId) == null) {
                "Esta cita ya tiene un cargo de servicio registrado."
            }
            require(appointment.customerId == charge.customerId &&
                appointment.serviceId == charge.serviceId) {
                "El cliente o servicio del cargo no coincide con la cita."
            }
        }
        if (charge.serviceId != null) {
            require(serviceById(charge.serviceId) != null) { "El servicio asociado no existe." }
        }
        insertServiceCharge(charge)
    }

    /** Partial collections are applied only to the outstanding service balance. */
    @Transaction
    open suspend fun registerServicePayment(
        chargeId: String, amountCents: Long, paidAt: String, note: String,
        externalReference: String? = null, paymentMethod: String = "Sin clasificar",
        bankAccountId: String? = null
    ): PaymentValidation {
        require(paymentMethod.trim().lowercase() in setOf(
            "efectivo", "cash", "transferencia", "transfer", "sin clasificar"
        )) { "El método de cobro debe ser Efectivo, Transferencia o Sin clasificar." }
        val isTransfer = paymentMethod.trim().lowercase() in setOf("transferencia", "transfer")
        require(if (isTransfer) !bankAccountId.isNullOrBlank()
            else bankAccountId == null) {
            "Selecciona una cuenta bancaria únicamente para cobros por transferencia."
        }
        val selectedBank = bankAccountId?.let {
            bankAccountById(it) ?: throw IllegalArgumentException("La cuenta bancaria no existe.")
        }
        require(selectedBank == null || selectedBank.active) {
            "La cuenta bancaria seleccionada está inactiva."
        }
        if (amountCents <= 0L) return PaymentValidation.InvalidAmount
        val charge = serviceChargeById(chargeId) ?: return PaymentValidation.InvalidAmount
        if (charge.status == "voided") return PaymentValidation.InvalidAmount
        if (selectedBank != null) requireBankCurrencyMatch(selectedBank, charge.currencyCode, "el cobro de servicio")
        if (!externalReference.isNullOrBlank()) {
            val existing = servicePaymentByExternalReference(externalReference)
            if (existing != null) {
                require(existing.chargeId == chargeId && existing.amountCents == amountCents &&
                    existing.paidAt == paidAt && existing.note == note.trim() &&
                    existing.paymentMethod == paymentMethod && existing.reversedAt == null
                ) { "La referencia del cobro ya existe con datos diferentes." }
                val existingMovement = bankAccountMovementByReference(
                    "SERVICE_PAYMENT", existing.id, "SERVICE_PAYMENT"
                )
                require(
                    if (bankAccountId == null) existingMovement == null
                    else existingMovement != null &&
                        existingMovement.id == "service-payment:${existing.id}" &&
                        existingMovement.bankAccountId == bankAccountId &&
                        existingMovement.movementType == "SERVICE_PAYMENT" &&
                        existingMovement.referenceType == "SERVICE_PAYMENT" &&
                        existingMovement.referenceId == existing.id &&
                        existingMovement.amountCents == amountCents &&
                        existingMovement.occurredAt == paidAt &&
                        existingMovement.createdAt == paidAt &&
                        existingMovement.reversalOfMovementId == null
                ) {
                    "El movimiento bancario del cobro de servicio no coincide exactamente con la operación original."
                }
                return PaymentValidation.Accepted(
                    com.gestiopro.app.domain.PaymentResult(
                        Cents(netServicePaymentsCents(chargeId)),
                        Cents((charge.amountCents - netServicePaymentsCents(chargeId)).coerceAtLeast(0L))
                    )
                )
            }
        }
        requireOpenPeriod(paidAt, charge.currencyCode)
        val alreadyPaid = netServicePaymentsCents(chargeId)
        val validation = applyPayment(
            total = Cents(charge.amountCents),
            alreadyPaid = Cents(alreadyPaid),
            amount = Cents(amountCents)
        )
        if (validation !is PaymentValidation.Accepted) return validation
        val servicePaymentId = UUID.randomUUID().toString()
        insertServicePayment(ServicePaymentEntity(
            id = servicePaymentId, chargeId = chargeId,
            amountCents = amountCents, paidAt = paidAt, note = note.trim(),
            externalReference = externalReference, paymentMethod = paymentMethod
        ))
        if (bankAccountId != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "service-payment:$servicePaymentId",
                bankAccountId = bankAccountId,
                movementType = "SERVICE_PAYMENT",
                referenceType = "SERVICE_PAYMENT",
                referenceId = servicePaymentId,
                amountCents = amountCents,
                occurredAt = paidAt,
                createdAt = paidAt
            )
        )
        val status = if (validation.result.remaining.value == 0L) "paid" else "partially_paid"
        check(updateServiceChargeStatus(chargeId, status, paidAt) == 1) {
            "El cargo de servicio cambió durante el registro del cobro."
        }
        return validation
    }

    /** Reverses a service collection without deleting its audit history. */
    @Transaction
    open suspend fun reverseServicePayment(
        paymentId: String, reversedAt: String, reason: String
    ): Boolean {
        require(reason.isNotBlank()) { "Indica el motivo de la reversión." }
        val original = servicePaymentById(paymentId)
            ?: throw IllegalArgumentException("No se encontró el cobro de servicio.")
        val charge = serviceChargeById(original.chargeId)
            ?: throw IllegalArgumentException("El cargo de servicio asociado no existe.")
        val originalMovement = verifiedOriginalPaymentBankMovement(original.paymentMethod, "service-payment:${original.id}", "SERVICE_PAYMENT", original.id, "SERVICE_PAYMENT")
        if (originalMovement != null) {
            val account = bankAccountById(originalMovement.bankAccountId)
                ?: throw IllegalArgumentException("La cuenta bancaria del cobro de servicio ya no existe.")
            requireBankCurrencyMatch(account, charge.currencyCode, "la reversión del cobro de servicio")
        }
        if (original.reversedAt != null) {
            require(original.reversedAt == reversedAt &&
                original.reversalReason == reason.trim()) {
                "El cobro ya fue revertido con datos diferentes."
            }
            requireExactPaymentReversalMovement(
                bankAccountMovementByReference("SERVICE_PAYMENT", original.id, "SERVICE_PAYMENT"),
                original.id, "SERVICE_PAYMENT_REVERSAL", reversedAt
            )
            return true
        }
        require(original.amountCents > 0L) { "Solo se puede revertir un cobro original." }
        require(reversedAt >= original.paidAt) {
            "La reversión no puede tener fecha anterior al cobro original."
        }
        requireOpenPeriod(reversedAt, charge.currencyCode)
        require(charge.status != "voided") { "No se puede revertir un cobro de un cargo anulado." }
        check(markServicePaymentReversed(paymentId, reversedAt, reason.trim()) == 1) {
            "El cobro cambió durante la reversión."
        }
        if (originalMovement != null) recordBankAccountMovement(
            BankAccountMovementEntity(
                id = "service-payment-reversal:" + original.id,
                bankAccountId = originalMovement.bankAccountId,
                movementType = "SERVICE_PAYMENT_REVERSAL",
                referenceType = "SERVICE_PAYMENT_REVERSAL",
                referenceId = original.id,
                amountCents = -originalMovement.amountCents,
                occurredAt = reversedAt,
                createdAt = reversedAt,
                reversalOfMovementId = originalMovement.id
            )
        )
        val remaining = (charge.amountCents - netServicePaymentsCents(charge.id)).coerceAtLeast(0L)
        val status = if (remaining == charge.amountCents) "open" else if (remaining == 0L) "paid" else "partially_paid"
        check(updateServiceChargeStatus(charge.id, status, reversedAt) == 1)
        return true
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertBusinessNote(note: BusinessNoteEntity)

    @Query("""
        UPDATE business_notes
        SET title = :title, content = :content, reminderAt = :reminderAt, updatedAt = :updatedAt
        WHERE id = :noteId
    """)
    protected abstract suspend fun persistBusinessNote(
        noteId: String, title: String, content: String, reminderAt: String?, updatedAt: String
    ): Int

    @Transaction
    open suspend fun updateBusinessNote(
        noteId: String, title: String, content: String, reminderAt: String?, updatedAt: String
    ): Int {
        require(noteId.isNotBlank()) { "La anotación no es válida." }
        require(title.isNotBlank()) { "El título de la anotación es obligatorio." }
        require(content.isNotBlank()) { "El detalle de la anotación es obligatorio." }
        require(updatedAt.isNotBlank()) { "La fecha de actualización es obligatoria." }
        if (reminderAt != null) {
            val reminder = runCatching { java.time.LocalDateTime.parse(reminderAt) }.getOrNull()
                ?: throw IllegalArgumentException("La fecha del recordatorio no es válida.")
            require(reminder.isAfter(java.time.LocalDateTime.now())) {
                "La fecha del recordatorio debe ser futura."
            }
        }
        require(allBusinessNotes().any { it.id == noteId }) { "La anotación no existe." }
        return persistBusinessNote(noteId, title.trim(), content.trim(), reminderAt, updatedAt)
    }

    @Query("DELETE FROM business_notes WHERE id = :noteId")
    protected abstract suspend fun persistDeleteBusinessNote(noteId: String): Int

    @Transaction
    open suspend fun deleteBusinessNote(noteId: String): Int {
        require(noteId.isNotBlank()) { "La anotación no es válida." }
        require(allBusinessNotes().any { it.id == noteId }) { "La anotación no existe." }
        return persistDeleteBusinessNote(noteId)
    }

    @Query("SELECT * FROM business_notes ORDER BY COALESCE(reminderAt, createdAt) ASC, id ASC")
    abstract suspend fun allBusinessNotes(): List<BusinessNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun saveModuleFeatureSettings(settings: ModuleFeatureSettingsEntity)

    @Query("SELECT * FROM module_feature_settings WHERE id = 'default' LIMIT 1")
    abstract suspend fun moduleFeatureSettings(): ModuleFeatureSettingsEntity?

}
