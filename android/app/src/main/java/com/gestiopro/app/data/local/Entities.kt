package com.gestiopro.app.data.local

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
    val createdAt: String
)

@Entity(tableName = "products", indices = [Index(value = ["sku"], unique = true)])
data class ProductEntity(
    @PrimaryKey val id: String,
    val sku: String,
    val name: String,
    val costCents: Long,
    val priceCents: Long,
    /** Quantity stored in thousandths: 1 unit = 1000. */
    val stockMilliUnits: Long,
    val active: Boolean = true,
    val updatedAt: String
)

@Entity(
    tableName = "sales",
    foreignKeys = [ForeignKey(
        entity = CustomerEntity::class,
        parentColumns = ["id"],
        childColumns = ["customerId"],
        onDelete = ForeignKey.RESTRICT
    )],
    indices = [Index("customerId"), Index("createdAt"), Index("status")]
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
    val createdAt: String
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
    val lineTotalCents: Long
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
    val externalReference: String? = null
)
