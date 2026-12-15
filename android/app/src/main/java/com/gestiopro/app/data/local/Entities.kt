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
    indices = [Index("saleId"), Index("createdAt")]
)
data class SaleReturnEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val amountCents: Long,
    /** credit reduces receivables; refund represents money returned to the customer. */
    val settlement: String,
    val reason: String,
    val createdAt: String,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar"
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
    indices = [Index("purchaseId"), Index("createdAt")]
)
data class PurchaseReturnEntity(
    @PrimaryKey val id: String,
    val purchaseId: String,
    val amountCents: Long,
    /** credit reduces the supplier payable; refund records money received back. */
    val settlement: String,
    val reason: String,
    val createdAt: String,
    @ColumnInfo(defaultValue = "'Sin clasificar'") val paymentMethod: String = "Sin clasificar"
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
    indices = [Index(value = ["barcode"], unique = true), Index(value = ["productId"])]
)
data class ProductBarcodeEntity(
    @PrimaryKey
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val barcode: String,
    val productId: String,
    val createdAt: String
)
