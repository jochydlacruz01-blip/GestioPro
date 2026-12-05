package com.gestiopro.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.gestiopro.app.domain.Cents
import com.gestiopro.app.domain.PaymentValidation
import com.gestiopro.app.domain.applyPayment
import com.gestiopro.app.domain.calculateLineTotalCents
import java.util.UUID

data class DashboardSummary(
    val salesTodayCents: Long,
    val receivablesCents: Long,
    val customerCount: Int,
    val activeProductCount: Int
)

@Dao
abstract class GestionProDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCustomer(customer: CustomerEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertProduct(product: ProductEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSale(sale: SaleEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertSaleLines(lines: List<SaleLineEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertPayment(payment: PaymentEntity)

    /** Decrements stock only when the product is active and sufficient stock remains. */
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

    /** Reads dashboard totals from persisted records; cancelled sales are excluded. */
    @Query("""
        SELECT
            (SELECT COALESCE(SUM(totalCents), 0) FROM sales
             WHERE substr(createdAt, 1, 10) = :localDate AND status != 'cancelled') AS salesTodayCents,
            (SELECT COALESCE(SUM(balanceCents), 0) FROM sales
             WHERE status != 'cancelled') AS receivablesCents,
            (SELECT COUNT(*) FROM customers) AS customerCount,
            (SELECT COUNT(*) FROM products WHERE active = 1) AS activeProductCount
    """)
    abstract suspend fun dashboardSummary(localDate: String): DashboardSummary

    /** Creates a sale and its detail rows atomically after validating monetary totals. */
    @Transaction
    open suspend fun createSaleWithLines(sale: SaleEntity, lines: List<SaleLineEntity>) {
        require(sale.totalCents >= 0 && sale.subtotalCents >= 0 && sale.discountCents >= 0)
        require(sale.discountCents <= sale.subtotalCents)
        require(sale.totalCents == sale.subtotalCents - sale.discountCents)
        require(sale.paidCents == 0L && sale.balanceCents == sale.totalCents)
        require(lines.isNotEmpty())
        require(lines.all {
            it.saleId == sale.id &&
                it.quantityMilliUnits > 0 &&
                it.unitPriceCents >= 0 &&
                it.lineTotalCents >= 0 &&
                it.lineTotalCents == calculateLineTotalCents(it.quantityMilliUnits, it.unitPriceCents)
        }) { "El detalle contiene cantidades o importes inconsistentes." }

        val lineSubtotal = lines.fold(0L) { acc, line -> Math.addExact(acc, line.lineTotalCents) }
        require(lineSubtotal == sale.subtotalCents) { "El subtotal no coincide con el detalle de la venta." }

        // Aggregate repeated product rows so stock is checked and deducted once per product.
        val quantitiesByProduct = linkedMapOf<String, Long>()
        lines.forEach { line ->
            quantitiesByProduct[line.productId] = Math.addExact(
                quantitiesByProduct[line.productId] ?: 0L,
                line.quantityMilliUnits
            )
        }
        val timestamp = sale.createdAt
        quantitiesByProduct.forEach { (productId, quantity) ->
            val changed = decrementStockIfAvailable(productId, quantity, timestamp)
            check(changed == 1) {
                "Existencia insuficiente o producto inactivo: $productId"
            }
        }

        // Stock, sale header and detail rows commit or roll back together.
        insertSale(sale)
        insertSaleLines(lines)
    }

    @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
    abstract suspend fun findSale(saleId: String): SaleEntity?

    @Query("SELECT * FROM payments WHERE saleId = :saleId ORDER BY paidAt DESC")
    abstract suspend fun paymentsForSale(saleId: String): List<PaymentEntity>

    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE")
    abstract suspend fun allCustomers(): List<CustomerEntity>

    @Query("SELECT * FROM products WHERE active = 1 ORDER BY name COLLATE NOCASE")
    abstract suspend fun activeProducts(): List<ProductEntity>

    @Query("SELECT * FROM sales ORDER BY createdAt DESC")
    abstract suspend fun recentSales(): List<SaleEntity>

    @Query("SELECT COALESCE(SUM(balanceCents), 0) FROM sales WHERE status != 'cancelled'")
    abstract suspend fun totalReceivablesCents(): Long

    @Query("UPDATE sales SET paidCents = :paidCents, balanceCents = :balanceCents, status = :status WHERE id = :saleId")
    abstract suspend fun updateSalePayment(saleId: String, paidCents: Long, balanceCents: Long, status: String): Int

    /**
     * Payment insert and sale balance update are one SQLite transaction.
     * The sale is re-read inside the transaction to avoid stale UI balances.
     */
    @Transaction
    open suspend fun registerPayment(
        saleId: String,
        amountCents: Long,
        paidAt: String,
        note: String,
        externalReference: String? = null
    ): PaymentValidation {
        if (amountCents <= 0) return PaymentValidation.InvalidAmount
        val sale = findSale(saleId) ?: return PaymentValidation.InvalidAmount
        if (sale.status == "cancelled") return PaymentValidation.InvalidAmount
        val validation = applyPayment(
            total = Cents(sale.totalCents),
            alreadyPaid = Cents(sale.paidCents),
            amount = Cents(amountCents)
        )
        if (validation !is PaymentValidation.Accepted) return validation

        val result = validation.result
        insertPayment(
            PaymentEntity(
                id = UUID.randomUUID().toString(),
                saleId = saleId,
                amountCents = amountCents,
                paidAt = paidAt,
                note = note.trim(),
                externalReference = externalReference
            )
        )
        val nextStatus = if (result.remaining.value == 0L) "paid" else "partial"
        val changed = updateSalePayment(
            saleId = saleId,
            paidCents = result.newPaid.value,
            balanceCents = result.remaining.value,
            status = nextStatus
        )
        check(changed == 1) { "La venta cambió durante el registro del abono." }
        return validation
    }
}
