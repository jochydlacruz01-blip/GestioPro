package com.gestiopro.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "customers", indices = [Index(value = ["document"], unique = true)])
data class CustomerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val document: String? = null,
    val phone: String = "",
    val address: String = "",
    val createdAt: String,
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    @ColumnInfo(defaultValue = "0") val openingBalanceCents: Long = 0L,
    val openingBalanceAt: String? = null
)

@Entity(tableName = "products", indices = [Index(value = ["sku"], unique = true), Index(value = ["supplierId"])])
data class ProductEntity(
    @PrimaryKey val id: String,
    val sku: String,
    val name: String,
    val costCents: Long,
    val priceCents: Long,
    /** Quantity stored in thousandths: 1 unit = 1000. */
    val stockMilliUnits: Long,
    val active: Boolean = true,
    val updatedAt: String,
    @ColumnInfo(defaultValue = "7") val leadTimeDays: Int = 7,
    @ColumnInfo(defaultValue = "7") val safetyStockDays: Int = 7,
    @ColumnInfo(defaultValue = "''") val description: String = "",
    val supplierId: String? = null
)

@Entity(
    tableName = "sales",
    foreignKeys = [ForeignKey(
        entity = CustomerEntity::class,
        parentColumns = ["id"],
        childColumns = ["customerId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("customerId"), Index("createdAt"), Index("status"), Index("dueAt")]
)
data class SaleEntity(
    @PrimaryKey val id: String,
    val customerId: String?,
    val subtotalCents: Long,
    val discountCents: Long,
    val totalCents: Long,
    val paidCents: Long,
    val balanceCents: Long,
    val status: String = "open",
    val createdAt: String,
    val dueAt: String? = null,
    @ColumnInfo(defaultValue = "0") val deliveryCents: Long = 0L
)

@Entity(
    tableName = "sale_lines",
    foreignKeys = [ForeignKey(
        entity = SaleEntity::class,
        parentColumns = ["id"],
        childColumns = ["saleId"],
        onDelete = ForeignKey.CASCADE
    ), ForeignKey(
        entity = ProductEntity::class,
        parentColumns = ["id"],
        childColumns = ["productId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("saleId"), Index("productId")]
)
data class SaleLineEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val productId: String,
    val description: String,
    val quantityMilliUnits: Long,
    val unitPriceCents: Long,
    val lineTotalCents: Long,
    /** Cost snapshot captured at sale time for historical margin reports. */
    @ColumnInfo(defaultValue = "0") val unitCostCents: Long = 0L,
    @ColumnInfo(defaultValue = "0") val costSnapshotKnown: Boolean = false
)

@Entity(
    tableName = "payments",
    foreignKeys = [ForeignKey(
        entity = SaleEntity::class,
        parentColumns = ["id"],
        childColumns = ["saleId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("saleId"), Index("paidAt"), Index(value = ["externalReference"], unique = true)]
)
data class PaymentEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val amountCents: Long,
    val paidAt: String,
    val note: String = "",
    /** Optional idempotency key supplied by import/sync clients. */
    val externalReference: String? = null,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar"
)


@Entity(tableName = "suppliers", indices = [Index(value = ["document"], unique = true)])
data class SupplierEntity(
    @PrimaryKey val id: String,
    val name: String,
    val document: String?,
    val phone: String,
    val address: String,
    val createdAt: String,
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    @ColumnInfo(defaultValue = "0") val openingBalanceCents: Long = 0L,
    val openingBalanceAt: String? = null
)

@Entity(
    tableName = "purchases",
    foreignKeys = [ForeignKey(
        entity = SupplierEntity::class,
        parentColumns = ["id"],
        childColumns = ["supplierId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("supplierId"), Index("createdAt"), Index("status"), Index("dueAt")]
)
data class PurchaseEntity(
    @PrimaryKey val id: String,
    val supplierId: String?,
    val subtotalCents: Long,
    val discountCents: Long,
    val totalCents: Long,
    val paidCents: Long,
    val balanceCents: Long,
    val status: String,
    val createdAt: String,
    val dueAt: String? = null
)

@Entity(
    tableName = "purchase_lines",
    foreignKeys = [ForeignKey(
        entity = PurchaseEntity::class,
        parentColumns = ["id"],
        childColumns = ["purchaseId"],
        onDelete = ForeignKey.CASCADE
    ), ForeignKey(
        entity = ProductEntity::class,
        parentColumns = ["id"],
        childColumns = ["productId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("purchaseId"), Index("productId")]
)
data class PurchaseLineEntity(
    @PrimaryKey val id: String,
    val purchaseId: String,
    val productId: String,
    val description: String,
    val quantityMilliUnits: Long,
    val unitCostCents: Long,
    val lineTotalCents: Long
)

@Entity(
    tableName = "supplier_payments",
    foreignKeys = [ForeignKey(
        entity = PurchaseEntity::class,
        parentColumns = ["id"],
        childColumns = ["purchaseId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("purchaseId"), Index("paidAt"), Index(value = ["externalReference"], unique = true)]
)
data class SupplierPaymentEntity(
    @PrimaryKey val id: String,
    val purchaseId: String,
    val amountCents: Long,
    val paidAt: String,
    val note: String,
    val externalReference: String?,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar"
)

@Entity(
    tableName = "customer_opening_balance_payments",
    foreignKeys = [ForeignKey(
        entity = CustomerEntity::class,
        parentColumns = ["id"],
        childColumns = ["customerId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("customerId"), Index("paidAt"), Index(value = ["externalReference"], unique = true), Index(value = ["reversalOfPaymentId"], unique = true)]
)
data class CustomerOpeningBalancePaymentEntity(
    @PrimaryKey val id: String,
    val customerId: String,
    val amountCents: Long,
    val paidAt: String,
    val note: String,
    val externalReference: String? = null,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar",
    val reversalOfPaymentId: String? = null
)

@Entity(
    tableName = "supplier_opening_balance_payments",
    foreignKeys = [ForeignKey(
        entity = SupplierEntity::class,
        parentColumns = ["id"],
        childColumns = ["supplierId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("supplierId"), Index("paidAt"), Index(value = ["externalReference"], unique = true), Index(value = ["reversalOfPaymentId"], unique = true)]
)
data class SupplierOpeningBalancePaymentEntity(
    @PrimaryKey val id: String,
    val supplierId: String,
    val amountCents: Long,
    val paidAt: String,
    val note: String,
    val externalReference: String? = null,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar",
    val reversalOfPaymentId: String? = null
)

/**
 * Immutable audit record for every edit to a customer's or supplier's opening balance.
 * Account type is CUSTOMER or SUPPLIER; accountId is intentionally retained even if
 * the related account is later deactivated.
 */
@Entity(
    tableName = "opening_balance_adjustments",
    indices = [Index(value = ["accountType", "accountId", "changedAt"])]
)
data class OpeningBalanceAdjustmentEntity(
    @PrimaryKey val id: String,
    val accountType: String,
    val accountId: String,
    val previousAmountCents: Long,
    val newAmountCents: Long,
    val previousBusinessDate: String?,
    val newBusinessDate: String?,
    val reason: String,
    val changedAt: String
)

@Entity(
    tableName = "stock_movements",
    foreignKeys = [ForeignKey(
        entity = ProductEntity::class,
        parentColumns = ["id"],
        childColumns = ["productId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("productId"), Index("createdAt"), Index("sourceId")]
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val productId: String,
    val movementType: String,
    val direction: String,
    val quantityMilliUnits: Long,
    val balanceBeforeMilliUnits: Long,
    val balanceAfterMilliUnits: Long,
    val reference: String,
    val sourceId: String?,
    val createdAt: String,
    /** Weighted-average inventory cost immediately before/after this movement when known. */
    val costBeforeCents: Long? = null,
    val costAfterCents: Long? = null
)

@Entity(
    tableName = "sales_returns",
    foreignKeys = [ForeignKey(
        entity = SaleEntity::class,
        parentColumns = ["id"],
        childColumns = ["saleId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("saleId"), Index("createdAt"), Index("refundCompletedAt")]
)
data class SaleReturnEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val amountCents: Long,
    /** credit reduces receivables; refund represents money returned to the customer. */
    val settlement: String,
    val reason: String,
    val createdAt: String,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar",
    @ColumnInfo(defaultValue = "'not_applicable'") val refundStatus: String = if (settlement == "refund") "pending" else "not_applicable",
    val refundCompletedAt: String? = null
)

@Entity(
    tableName = "sale_return_lines",
    foreignKeys = [ForeignKey(
        entity = SaleReturnEntity::class,
        parentColumns = ["id"],
        childColumns = ["returnId"],
        onDelete = ForeignKey.CASCADE
    ), ForeignKey(
        entity = ProductEntity::class,
        parentColumns = ["id"],
        childColumns = ["productId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("returnId"), Index("productId"), Index("saleLineId")]
)
data class SaleReturnLineEntity(
    @PrimaryKey val id: String,
    val returnId: String,
    val saleLineId: String,
    val productId: String,
    val quantityMilliUnits: Long,
    val amountCents: Long,
    val costCents: Long,
    /** restock or damaged */
    val condition: String
)

@Entity(
    tableName = "purchase_returns",
    foreignKeys = [ForeignKey(
        entity = PurchaseEntity::class,
        parentColumns = ["id"],
        childColumns = ["purchaseId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("purchaseId"), Index("createdAt"), Index("refundCompletedAt")]
)
data class PurchaseReturnEntity(
    @PrimaryKey val id: String,
    val purchaseId: String,
    val amountCents: Long,
    /** credit reduces the supplier payable; refund records money received back. */
    val settlement: String,
    val reason: String,
    val createdAt: String,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar",
    @ColumnInfo(defaultValue = "'not_applicable'") val refundStatus: String = if (settlement == "refund") "pending" else "not_applicable",
    val refundCompletedAt: String? = null
)

@Entity(
    tableName = "purchase_return_lines",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseReturnEntity::class,
            parentColumns = ["id"],
            childColumns = ["returnId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PurchaseLineEntity::class,
            parentColumns = ["id"],
            childColumns = ["purchaseLineId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("returnId"), Index("purchaseLineId"), Index("productId")]
)
data class PurchaseReturnLineEntity(
    @PrimaryKey val id: String,
    val returnId: String,
    val purchaseLineId: String,
    val productId: String,
    val quantityMilliUnits: Long,
    val amountCents: Long
)

@Entity(tableName = "period_closings", indices = [Index(value = ["month"], unique = true)])
data class PeriodClosingEntity(
    @PrimaryKey val id: String,
    val month: String,
    val salesTotalCents: Long,
    val collectionsCents: Long,
    val receivablesCents: Long,
    val purchasesTotalCents: Long,
    val supplierPaymentsCents: Long,
    val payablesCents: Long,
    val grossProfitCents: Long,
    @ColumnInfo(defaultValue = "0") val expensesTotalCents: Long = 0L,
    @ColumnInfo(defaultValue = "0") val netCashFlowCents: Long = 0L,
    @ColumnInfo(defaultValue = "0") val refundsTotalCents: Long = 0L,
    val closedAt: String,
    @ColumnInfo(defaultValue = "0") val profitReliable: Boolean = false,
    @ColumnInfo(defaultValue = "0") val supplierRefundsCents: Long = 0L
)


/** Immutable per-currency snapshot captured atomically when a monthly period is closed. */
@Entity(
    tableName = "period_closing_currency_breakdowns",
    primaryKeys = ["closingId", "currencyCode", "referenceType"],
    foreignKeys = [ForeignKey(
        entity = PeriodClosingEntity::class,
        parentColumns = ["id"],
        childColumns = ["closingId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("currencyCode"), Index("referenceType")]
)
data class PeriodClosingCurrencyBreakdownEntity(
    val closingId: String,
    val currencyCode: String,
    val referenceType: String,
    val recordCount: Int,
    val knownAmountCount: Int,
    /** Null unless every record in this group has a known original amount. */
    val originalAmountMinorUnits: Long?,
    /** Null unless every record has a known base amount and one common base currency. */
    val baseAmountCents: Long?,
    val baseCurrencyCode: String?
)


@Entity(tableName = "cash_opening_balances", indices = [Index(value = ["businessDate", "createdAt"])])
data class CashOpeningBalanceEntity(
    @PrimaryKey val id: String,
    val businessDate: String,
    val amountCents: Long,
    val note: String,
    val createdAt: String
)

@Entity(tableName = "bank_opening_balances", indices = [Index(value = ["businessDate", "createdAt"])])
data class BankOpeningBalanceEntity(
    @PrimaryKey val id: String,
    val businessDate: String,
    val amountCents: Long,
    val note: String,
    val createdAt: String
)

@Entity(
    tableName = "bank_accounts",
    indices = [Index("active"), Index("currency")]
)
data class BankAccountEntity(
    @PrimaryKey val id: String,
    val bankName: String,
    val accountName: String,
    /** ISO currency code; balances from different currencies are never combined. */
    val currency: String,
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    val createdAt: String,
    val updatedAt: String
)

@Entity(
    tableName = "bank_account_opening_balances",
    foreignKeys = [ForeignKey(
        entity = BankAccountEntity::class,
        parentColumns = ["id"],
        childColumns = ["bankAccountId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index(value = ["bankAccountId", "businessDate"], unique = true)]
)
data class BankAccountOpeningBalanceEntity(
    @PrimaryKey val id: String,
    val bankAccountId: String,
    val businessDate: String,
    val amountCents: Long,
    val note: String,
    val createdAt: String
)

@Entity(
    tableName = "cash_bank_transfers",
    foreignKeys = [
        ForeignKey(entity = BankAccountEntity::class, parentColumns = ["id"], childColumns = ["sourceBankAccountId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = BankAccountEntity::class, parentColumns = ["id"], childColumns = ["destinationBankAccountId"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [
        Index("occurredAt"),
        Index("sourceBankAccountId"),
        Index("destinationBankAccountId")
    ]
)
data class CashBankTransferEntity(
    @PrimaryKey val id: String,
    /** CASH_TO_BANK, BANK_TO_CASH or BANK_TO_BANK. Null account IDs are retained only for legacy movements. */
    val direction: String,
    val amountCents: Long,
    val occurredAt: String,
    val note: String,
    val createdAt: String,
    val sourceBankAccountId: String? = null,
    val destinationBankAccountId: String? = null
)

@Entity(
    tableName = "bank_account_movements",
    foreignKeys = [
        ForeignKey(
            entity = BankAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["bankAccountId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = BankAccountMovementEntity::class,
            parentColumns = ["id"],
            childColumns = ["reversalOfMovementId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("bankAccountId"),
        Index("occurredAt"),
        Index(value = ["referenceType", "referenceId", "movementType"], unique = true),
        Index(value = ["reversalOfMovementId"], unique = true)
    ]
)
data class BankAccountMovementEntity(
    @PrimaryKey val id: String,
    val bankAccountId: String,
    /** Stable domain category, e.g. EXPENSE, CUSTOMER_PAYMENT, SUPPLIER_PAYMENT or REFUND. */
    val movementType: String,
    val referenceType: String,
    val referenceId: String,
    /** Signed cents: incoming is positive, outgoing is negative. */
    val amountCents: Long,
    val occurredAt: String,
    val createdAt: String,
    val reversalOfMovementId: String? = null
)

@Entity(tableName = "expenses", indices = [Index("occurredAt"), Index("category")])
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val category: String,
    val description: String,
    val amountCents: Long,
    val occurredAt: String,
    val paymentMethod: String,
    val note: String,
    val createdAt: String,
    val voidedAt: String? = null,
    val voidReason: String? = null
)


@Entity(
    tableName = "production_batches",
    foreignKeys = [ForeignKey(
        entity = ProductEntity::class,
        parentColumns = ["id"],
        childColumns = ["productId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index(value = ["operationId"], unique = true), Index("productId"), Index("createdAt")]
)
data class ProductionBatchEntity(
    @PrimaryKey val id: String,
    val operationId: String,
    val productId: String,
    val quantityMilliUnits: Long,
    val totalCostCents: Long,
    val unitCostCents: Long,
    @ColumnInfo(defaultValue = "0") val additionalCostCents: Long = 0L,
    /** quick or recipe */
    val mode: String,
    val notes: String,
    val createdAt: String
)

@Entity(
    tableName = "production_consumptions",
    foreignKeys = [
        ForeignKey(
            entity = ProductionBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["batchId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index("batchId"), Index("productId")]
)
data class ProductionConsumptionEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val productId: String,
    val quantityMilliUnits: Long,
    val unitCostCents: Long,
    val totalCostCents: Long
)

@Entity(
    tableName = "product_barcodes",
    foreignKeys = [ForeignKey(
        entity = ProductEntity::class,
        parentColumns = ["id"],
        childColumns = ["productId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["productId"])]
)
data class ProductBarcodeEntity(
    @PrimaryKey
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val barcode: String,
    val productId: String,
    val createdAt: String
)



/** Financial charge created only after a service is actually performed. */
@Entity(
    tableName = "service_charges",
    foreignKeys = [
        ForeignKey(entity = AppointmentEntity::class, parentColumns = ["id"], childColumns = ["appointmentId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = CustomerEntity::class, parentColumns = ["id"], childColumns = ["customerId"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index(value = ["appointmentId"], unique = true), Index("customerId"), Index("performedAt"), Index("status")]
)
data class ServiceChargeEntity(
    @PrimaryKey val id: String,
    val appointmentId: String?,
    val serviceId: String?,
    val customerId: String?,
    val description: String,
    val performedAt: String,
    val amountCents: Long,
    /** Null means the historical cost is unknown, not zero. */
    val costCents: Long?,
    /** open, partially_paid, paid, voided */
    val status: String,
    val createdAt: String,
    val updatedAt: String
)

/** Payment history is retained; reversals mark rather than delete the original row. */
@Entity(
    tableName = "service_payments",
    foreignKeys = [ForeignKey(entity = ServiceChargeEntity::class, parentColumns = ["id"], childColumns = ["chargeId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("chargeId"), Index("paidAt"), Index("reversedAt")]
)
data class ServicePaymentEntity(
    @PrimaryKey val id: String,
    val chargeId: String,
    val amountCents: Long,
    val paymentMethod: String,
    val paidAt: String,
    val note: String = "",
    val externalReference: String? = null,
    val reversedAt: String? = null,
    val reversalReason: String? = null
)

/** A service line belongs to the same invoice as product lines and never references inventory. */
@Entity(
    tableName = "sale_service_lines",
    foreignKeys = [
        ForeignKey(
            entity = SaleEntity::class,
            parentColumns = ["id"],
            childColumns = ["saleId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AppointmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["appointmentId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("saleId"),
        Index("serviceId"),
        Index(value = ["legacyChargeId"], unique = true),
        Index(value = ["appointmentId"], unique = true)
    ]
)
data class SaleServiceLineEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    /** Nullable so historical invoices survive service catalog archival/removal. */
    val serviceId: String?,
    val description: String,
    val quantityMilliUnits: Long,
    val unitPriceCents: Long,
    val lineTotalCents: Long,
    /** Null means the service cost was not known when the invoice was created. */
    val unitCostCents: Long?,
    /** Links a converted legacy charge exactly once; null for new sales. */
    val legacyChargeId: String? = null,
    /** Links a performed appointment to its single unified invoice service line. */
    val appointmentId: String? = null
)

/** User-managed service categories; archived categories remain available to historical services. */
@Entity(
    tableName = "service_categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class ServiceCategoryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val description: String,
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    val createdAt: String,
    val updatedAt: String
)

/** Optional service catalog entry. Services never own or mutate physical stock. */
@Entity(tableName = "services", indices = [Index("active"), Index("category"), Index("categoryId")])
data class ServiceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val description: String,
    val priceCents: Long,
    val estimatedCostCents: Long?,
    val durationMinutes: Int,
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    val createdAt: String,
    val updatedAt: String,
    val categoryId: String? = null
)

/** A booking is operational only; it does not create a sale or a payment. */
@Entity(
    tableName = "appointments",
    foreignKeys = [
        ForeignKey(entity = CustomerEntity::class, parentColumns = ["id"], childColumns = ["customerId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = ServiceEntity::class, parentColumns = ["id"], childColumns = ["serviceId"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index("customerId"), Index("serviceId"), Index("scheduledAt"), Index("status")]
)
data class AppointmentEntity(
    @PrimaryKey val id: String,
    val customerId: String?,
    val serviceId: String?,
    val title: String,
    val scheduledAt: String,
    val durationMinutes: Int,
    val agreedPriceCents: Long,
    /** pending, confirmed, completed, cancelled */
    val status: String,
    val notes: String,
    val createdAt: String,
    val updatedAt: String
)

/** General, customer-linked, or appointment-linked notes. */
@Entity(
    tableName = "business_notes",
    foreignKeys = [
        ForeignKey(entity = CustomerEntity::class, parentColumns = ["id"], childColumns = ["customerId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = AppointmentEntity::class, parentColumns = ["id"], childColumns = ["appointmentId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("customerId"), Index("appointmentId"), Index("createdAt")]
)
data class BusinessNoteEntity(
    @PrimaryKey val id: String,
    val customerId: String?,
    val appointmentId: String?,
    val title: String,
    val content: String,
    val reminderAt: String?,
    val createdAt: String,
    val updatedAt: String
)

/** Independent feature switches; disabling a module never deletes its records. */
@Entity(tableName = "module_feature_settings")
data class ModuleFeatureSettingsEntity(
    @PrimaryKey val id: String = "default",
    @ColumnInfo(defaultValue = "0") val servicesEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "0") val agendaEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "'BOTH'") val agendaMode: String = "BOTH",
    val updatedAt: String
)


/**
 * Immutable, auditable exchange-rate snapshot. The decimal is stored as TEXT
 * so SQLite never converts it through binary floating point.
 */
@Entity(
    tableName = "exchange_rates",
    indices = [Index(value = ["sourceCurrency", "targetCurrency", "effectiveAt"])]
)
data class ExchangeRateEntity(
    @PrimaryKey val id: String,
    val sourceCurrency: String,
    val targetCurrency: String,
    /** Exact decimal text, never REAL/Double. */
    val rate: String,
    val effectiveAt: String,
    val source: String,
    val createdAt: String
) {
    init {
        com.gestiopro.app.domain.ExchangeRate.fromDecimal(
            sourceCurrency, targetCurrency, rate, effectiveAt, source
        )
        require(id.isNotBlank()) { "El identificador de la tasa es obligatorio." }
        require(createdAt.isNotBlank()) { "La fecha de registro de la tasa es obligatoria." }
    }

    fun toDomain() = com.gestiopro.app.domain.ExchangeRate.fromDecimal(
        sourceCurrency, targetCurrency, rate, effectiveAt, source
    )
}

/**
 * Currency assigned when a new business operation is confirmed.
 * No foreign key is intentional: referenceType/referenceId spans several
 * immutable business ledgers and legacy rows remain unassigned.
 */
@Entity(
    tableName = "transaction_currency_metadata",
    primaryKeys = ["referenceType", "referenceId"],
    indices = [Index(value = ["currencyCode"])]
)
data class TransactionCurrencyEntity(
    val referenceType: String,
    val referenceId: String,
    val currencyCode: String,
    val recordedAt: String,
    /** Original transaction amount in the operation currency's ISO minor units. */
    val originalAmountMinorUnits: Long? = null,
    /** Amount posted to the legacy business ledger, expressed in base-currency cents. */
    val baseAmountCents: Long? = null,
    /** Business/reporting currency used by the ledger at confirmation time. */
    val baseCurrencyCode: String? = null,
    /** Immutable exchange-rate observation used for this transaction, when currencies differ. */
    val exchangeRateId: String? = null
) {
    init {
        require(referenceType.isNotBlank()) { "El tipo de operación es obligatorio." }
        require(referenceId.isNotBlank()) { "La referencia de operación es obligatoria." }
        require(com.gestiopro.app.domain.Money.isSupportedCurrency(currencyCode)) {
            "Código de moneda ISO 4217 no soportado."
        }
        require(recordedAt.isNotBlank()) { "La fecha de asignación de moneda es obligatoria." }
        require(originalAmountMinorUnits == null || originalAmountMinorUnits >= 0L) { "El importe original no puede ser negativo." }
        require(baseAmountCents == null || baseAmountCents >= 0L) { "El equivalente en moneda base no puede ser negativo." }
        require(baseCurrencyCode == null || com.gestiopro.app.domain.Money.isCompatibleWithLegacyCentStorage(baseCurrencyCode)) {
            "La moneda base debe usar dos decimales mientras el libro contable opere en centavos."
        }
        require((exchangeRateId == null) || (originalAmountMinorUnits != null && baseAmountCents != null && baseCurrencyCode != null)) {
            "Una operación convertida debe conservar sus importes original y equivalente."
        }
    }
}
