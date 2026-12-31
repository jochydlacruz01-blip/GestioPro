package com.gestiopro.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

@Database(
    entities = [
        CustomerEntity::class,
        ProductEntity::class,
        ProductBarcodeEntity::class,
        SaleEntity::class,
        SaleLineEntity::class,
        PaymentEntity::class,
        SupplierEntity::class,
        PurchaseEntity::class,
        PurchaseLineEntity::class,
        SupplierPaymentEntity::class,
        CustomerOpeningBalancePaymentEntity::class,
        SupplierOpeningBalancePaymentEntity::class,
        OpeningBalanceAdjustmentEntity::class,
        StockMovementEntity::class,
        SaleReturnEntity::class,
        SaleReturnLineEntity::class,
        PurchaseReturnEntity::class,
        PurchaseReturnLineEntity::class,
        PeriodClosingEntity::class,
        ExpenseEntity::class,
        CashOpeningBalanceEntity::class,
        BankOpeningBalanceEntity::class,
        CashBankTransferEntity::class,
        BankAccountEntity::class,
        BankAccountOpeningBalanceEntity::class,
        BankAccountMovementEntity::class,
        ProductionBatchEntity::class,
        ProductionConsumptionEntity::class,
        ServiceCategoryEntity::class,
        ServiceEntity::class,
        AppointmentEntity::class,
        BusinessNoteEntity::class,
        ModuleFeatureSettingsEntity::class,
        ServiceChargeEntity::class,
        ServicePaymentEntity::class,
        SaleServiceLineEntity::class
    ],
    version = 46,
    exportSchema = true
)
abstract class GestionProDatabase : RoomDatabase() {
    abstract fun gestionProDao(): GestionProDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS suppliers (
                    id TEXT NOT NULL, name TEXT NOT NULL, document TEXT, phone TEXT NOT NULL,
                    address TEXT NOT NULL, createdAt TEXT NOT NULL, PRIMARY KEY(id))""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_suppliers_document ON suppliers(document)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS purchases (
                    id TEXT NOT NULL, supplierId TEXT, subtotalCents INTEGER NOT NULL,
                    discountCents INTEGER NOT NULL, totalCents INTEGER NOT NULL, paidCents INTEGER NOT NULL,
                    balanceCents INTEGER NOT NULL, status TEXT NOT NULL, createdAt TEXT NOT NULL,
                    PRIMARY KEY(id), FOREIGN KEY(supplierId) REFERENCES suppliers(id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchases_supplierId ON purchases(supplierId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchases_createdAt ON purchases(createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchases_status ON purchases(status)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS purchase_lines (
                    id TEXT NOT NULL, purchaseId TEXT NOT NULL, productId TEXT NOT NULL,
                    description TEXT NOT NULL, quantityMilliUnits INTEGER NOT NULL,
                    unitCostCents INTEGER NOT NULL, lineTotalCents INTEGER NOT NULL,
                    PRIMARY KEY(id), FOREIGN KEY(purchaseId) REFERENCES purchases(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(productId) REFERENCES products(id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_lines_purchaseId ON purchase_lines(purchaseId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_lines_productId ON purchase_lines(productId)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS supplier_payments (
                    id TEXT NOT NULL, purchaseId TEXT NOT NULL, amountCents INTEGER NOT NULL,
                    paidAt TEXT NOT NULL, note TEXT NOT NULL, externalReference TEXT,
                    PRIMARY KEY(id), FOREIGN KEY(purchaseId) REFERENCES purchases(id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_supplier_payments_purchaseId ON supplier_payments(purchaseId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_supplier_payments_paidAt ON supplier_payments(paidAt)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_supplier_payments_externalReference ON supplier_payments(externalReference)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS stock_movements (
                    id TEXT NOT NULL, productId TEXT NOT NULL, movementType TEXT NOT NULL,
                    direction TEXT NOT NULL, quantityMilliUnits INTEGER NOT NULL,
                    balanceBeforeMilliUnits INTEGER NOT NULL, balanceAfterMilliUnits INTEGER NOT NULL,
                    reference TEXT NOT NULL, sourceId TEXT, createdAt TEXT NOT NULL,
                    PRIMARY KEY(id), FOREIGN KEY(productId) REFERENCES products(id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_movements_productId ON stock_movements(productId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_movements_createdAt ON stock_movements(createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_movements_sourceId ON stock_movements(sourceId)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS sales_returns (
                    id TEXT NOT NULL, saleId TEXT NOT NULL, amountCents INTEGER NOT NULL,
                    settlement TEXT NOT NULL, reason TEXT NOT NULL, createdAt TEXT NOT NULL,
                    PRIMARY KEY(id), FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sales_returns_saleId ON sales_returns(saleId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sales_returns_createdAt ON sales_returns(createdAt)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS sale_return_lines (
                    id TEXT NOT NULL, returnId TEXT NOT NULL, saleLineId TEXT NOT NULL,
                    productId TEXT NOT NULL, quantityMilliUnits INTEGER NOT NULL,
                    amountCents INTEGER NOT NULL, costCents INTEGER NOT NULL, condition TEXT NOT NULL,
                    PRIMARY KEY(id), FOREIGN KEY(returnId) REFERENCES sales_returns(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(productId) REFERENCES products(id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_return_lines_returnId ON sale_return_lines(returnId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_return_lines_productId ON sale_return_lines(productId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_return_lines_saleLineId ON sale_return_lines(saleLineId)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS period_closings (
                    id TEXT NOT NULL, month TEXT NOT NULL, salesTotalCents INTEGER NOT NULL,
                    collectionsCents INTEGER NOT NULL, receivablesCents INTEGER NOT NULL,
                    purchasesTotalCents INTEGER NOT NULL, supplierPaymentsCents INTEGER NOT NULL,
                    payablesCents INTEGER NOT NULL, grossProfitCents INTEGER NOT NULL,
                    closedAt TEXT NOT NULL, PRIMARY KEY(id))""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_period_closings_month ON period_closings(month)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS expenses (
                    id TEXT NOT NULL, category TEXT NOT NULL, description TEXT NOT NULL,
                    amountCents INTEGER NOT NULL, occurredAt TEXT NOT NULL,
                    paymentMethod TEXT NOT NULL, note TEXT NOT NULL, createdAt TEXT NOT NULL,
                    PRIMARY KEY(id))""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_expenses_occurredAt ON expenses(occurredAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_expenses_category ON expenses(category)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN dueAt TEXT")
                db.execSQL("ALTER TABLE purchases ADD COLUMN dueAt TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sales_dueAt ON sales(dueAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchases_dueAt ON purchases(dueAt)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sale_lines ADD COLUMN unitCostCents INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sale_lines ADD COLUMN costSnapshotKnown INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE period_closings ADD COLUMN profitReliable INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE suppliers ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE period_closings ADD COLUMN expensesTotalCents INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE period_closings ADD COLUMN netCashFlowCents INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE period_closings ADD COLUMN refundsTotalCents INTEGER NOT NULL DEFAULT 0")
                backfillClosingSalesAndRefunds(db)
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN voidedAt TEXT")
                db.execSQL("ALTER TABLE expenses ADD COLUMN voidReason TEXT")
                backfillClosingSalesAndRefunds(db)
            }
        }

        /** Rebuilds historical net sales and cash flow from immutable sale/return/payment ledgers. */
        private fun backfillClosingSalesAndRefunds(db: SupportSQLiteDatabase) {
            db.execSQL("""
                UPDATE period_closings
                SET salesTotalCents =
                    COALESCE((SELECT SUM(s.subtotalCents - s.discountCents) FROM sales s
                        WHERE substr(s.createdAt, 1, 7) = period_closings.month AND s.status != 'cancelled'), 0) -
                    COALESCE((SELECT SUM(sr.amountCents) FROM sales_returns sr
                        WHERE substr(sr.createdAt, 1, 7) = period_closings.month), 0)
            """.trimIndent())
            db.execSQL("""
                UPDATE period_closings
                SET refundsTotalCents = COALESCE((SELECT SUM(sr.amountCents) FROM sales_returns sr
                    WHERE substr(sr.createdAt, 1, 7) = period_closings.month AND sr.settlement = 'refund'), 0)
            """.trimIndent())
            db.execSQL("""
                UPDATE period_closings
                SET netCashFlowCents = collectionsCents - refundsTotalCents - supplierPaymentsCents - expensesTotalCents
            """.trimIndent())
            db.execSQL("""
                UPDATE period_closings
                SET grossProfitCents =
                    COALESCE((SELECT SUM(s.subtotalCents - s.discountCents) FROM sales s
                        WHERE substr(s.createdAt, 1, 7) = period_closings.month AND s.status != 'cancelled'), 0) -
                    COALESCE((SELECT SUM((sl.quantityMilliUnits * sl.unitCostCents + 500) / 1000)
                        FROM sale_lines sl INNER JOIN sales s ON s.id = sl.saleId
                        WHERE substr(s.createdAt, 1, 7) = period_closings.month AND s.status != 'cancelled'), 0) -
                    COALESCE((SELECT SUM(sr.amountCents) FROM sales_returns sr
                        WHERE substr(sr.createdAt, 1, 7) = period_closings.month), 0) +
                    COALESCE((SELECT SUM(CASE WHEN srl.condition = 'restock' THEN srl.costCents ELSE 0 END)
                        FROM sale_return_lines srl INNER JOIN sales_returns sr ON sr.id = srl.returnId
                        WHERE substr(sr.createdAt, 1, 7) = period_closings.month), 0)
            """.trimIndent())
            db.execSQL("""
                UPDATE period_closings
                SET profitReliable = CASE WHEN
                    EXISTS(SELECT 1 FROM sale_lines sl INNER JOIN sales s ON s.id = sl.saleId
                        WHERE substr(s.createdAt, 1, 7) = period_closings.month
                          AND s.status != 'cancelled' AND sl.costSnapshotKnown = 0)
                    OR EXISTS(SELECT 1 FROM sale_return_lines srl
                        INNER JOIN sales_returns sr ON sr.id = srl.returnId
                        INNER JOIN sale_lines sl ON sl.id = srl.saleLineId
                        WHERE substr(sr.createdAt, 1, 7) = period_closings.month
                          AND srl.condition = 'restock' AND sl.costSnapshotKnown = 0)
                    THEN 0 ELSE 1 END
            """.trimIndent())
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN leadTimeDays INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE products ADD COLUMN safetyStockDays INTEGER NOT NULL DEFAULT 7")
                backfillClosingSalesAndRefunds(db)
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN description TEXT NOT NULL DEFAULT ''")
            }
        }

        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN supplierId TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_products_supplierId ON products(supplierId)")
            }
        }

        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS purchase_returns (
                        id TEXT NOT NULL,
                        purchaseId TEXT NOT NULL,
                        amountCents INTEGER NOT NULL,
                        settlement TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        createdAt TEXT NOT NULL,
                        PRIMARY KEY(id),
                        FOREIGN KEY(purchaseId) REFERENCES purchases(id)
                            ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_returns_purchaseId ON purchase_returns(purchaseId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_returns_createdAt ON purchase_returns(createdAt)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS purchase_return_lines (
                        id TEXT NOT NULL,
                        returnId TEXT NOT NULL,
                        purchaseLineId TEXT NOT NULL,
                        productId TEXT NOT NULL,
                        quantityMilliUnits INTEGER NOT NULL,
                        amountCents INTEGER NOT NULL,
                        PRIMARY KEY(id),
                        FOREIGN KEY(returnId) REFERENCES purchase_returns(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(purchaseLineId) REFERENCES purchase_lines(id)
                            ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(productId) REFERENCES products(id)
                            ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_lines_returnId ON purchase_return_lines(returnId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_lines_purchaseLineId ON purchase_return_lines(purchaseLineId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_return_lines_productId ON purchase_return_lines(productId)")
            }
        }

        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE period_closings ADD COLUMN supplierRefundsCents INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Some field deployments retained the cost snapshot columns while the
        // Room version marker remained at 15. Keep this migration safe for that
        // partially-upgraded schema instead of failing with "duplicate column".
        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!hasColumn(db, "stock_movements", "costBeforeCents")) {
                    db.execSQL("ALTER TABLE stock_movements ADD COLUMN costBeforeCents INTEGER")
                }
                if (!hasColumn(db, "stock_movements", "costAfterCents")) {
                    db.execSQL("ALTER TABLE stock_movements ADD COLUMN costAfterCents INTEGER")
                }
            }
        }

        private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean {
            require(table.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")))
            require(column.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")))
            db.query("PRAGMA table_info($table)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIndex) == column) return true
                }
            }
            return false
        }

        internal val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE payments ADD COLUMN paymentMethod TEXT NOT NULL DEFAULT 'Sin clasificar'")
                db.execSQL("ALTER TABLE supplier_payments ADD COLUMN paymentMethod TEXT NOT NULL DEFAULT 'Sin clasificar'")
            }
        }

        internal val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales_returns ADD COLUMN paymentMethod TEXT NOT NULL DEFAULT 'Sin clasificar'")
                db.execSQL("ALTER TABLE purchase_returns ADD COLUMN paymentMethod TEXT NOT NULL DEFAULT 'Sin clasificar'")
            }
        }

        internal val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS cash_opening_balances (
                    id TEXT NOT NULL PRIMARY KEY,
                    businessDate TEXT NOT NULL,
                    amountCents INTEGER NOT NULL,
                    note TEXT NOT NULL,
                    createdAt TEXT NOT NULL
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cash_opening_balances_businessDate_createdAt ON cash_opening_balances(businessDate, createdAt)")
            }
        }


        internal val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS production_batches (
                    id TEXT NOT NULL PRIMARY KEY,
                    operationId TEXT NOT NULL,
                    productId TEXT NOT NULL,
                    quantityMilliUnits INTEGER NOT NULL,
                    totalCostCents INTEGER NOT NULL,
                    unitCostCents INTEGER NOT NULL,
                    mode TEXT NOT NULL,
                    notes TEXT NOT NULL,
                    createdAt TEXT NOT NULL,
                    FOREIGN KEY(productId) REFERENCES products(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_production_batches_operationId ON production_batches(operationId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_production_batches_productId ON production_batches(productId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_production_batches_createdAt ON production_batches(createdAt)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS production_consumptions (
                    id TEXT NOT NULL PRIMARY KEY,
                    batchId TEXT NOT NULL,
                    productId TEXT NOT NULL,
                    quantityMilliUnits INTEGER NOT NULL,
                    unitCostCents INTEGER NOT NULL,
                    totalCostCents INTEGER NOT NULL,
                    FOREIGN KEY(batchId) REFERENCES production_batches(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(productId) REFERENCES products(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_production_consumptions_batchId ON production_consumptions(batchId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_production_consumptions_productId ON production_consumptions(productId)")
            }
        }


        internal val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE production_batches ADD COLUMN additionalCostCents INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN openingBalanceCents INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE customers ADD COLUMN openingBalanceAt TEXT")
                db.execSQL("ALTER TABLE suppliers ADD COLUMN openingBalanceCents INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE suppliers ADD COLUMN openingBalanceAt TEXT")
            }
        }

        internal val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS bank_opening_balances (
                    id TEXT NOT NULL PRIMARY KEY,
                    businessDate TEXT NOT NULL,
                    amountCents INTEGER NOT NULL,
                    note TEXT NOT NULL,
                    createdAt TEXT NOT NULL
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bank_opening_balances_businessDate_createdAt ON bank_opening_balances(businessDate, createdAt)")
            }
        }

        internal val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customer_opening_balance_payments ADD COLUMN reversalOfPaymentId TEXT")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_customer_opening_balance_payments_reversalOfPaymentId ON customer_opening_balance_payments(reversalOfPaymentId)")
                db.execSQL("ALTER TABLE supplier_opening_balance_payments ADD COLUMN reversalOfPaymentId TEXT")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_supplier_opening_balance_payments_reversalOfPaymentId ON supplier_opening_balance_payments(reversalOfPaymentId)")
            }
        }

        /** Reconcile the supplierId index omitted by some v25 Room entity definitions. */
        internal val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_products_supplierId ON products(supplierId)")
            }
        }

        /** Adds an optional delivery charge to existing sales without changing historical totals. */
        internal val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Some legacy restore paths may already contain this column while
                // retaining an older user_version. Make the migration safe to replay.
                val hasDeliveryColumn = db.query("PRAGMA table_info(sales)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    require(nameIndex >= 0) { "No se pudo inspeccionar la tabla de ventas." }
                    var found = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameIndex) == "deliveryCents") found = true
                    }
                    found
                }
                if (!hasDeliveryColumn) {
                    db.execSQL("ALTER TABLE sales ADD COLUMN deliveryCents INTEGER NOT NULL DEFAULT 0")
                }
            }
        }

        /** Adds barcode aliases while preserving every existing product SKU as its first barcode. */
        internal val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS product_barcodes (
                        barcode TEXT NOT NULL COLLATE NOCASE,
                        productId TEXT NOT NULL,
                        createdAt TEXT NOT NULL,
                        PRIMARY KEY(barcode),
                        FOREIGN KEY(productId) REFERENCES products(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_product_barcodes_productId ON product_barcodes(productId)")
                db.execSQL("""
                    INSERT OR IGNORE INTO product_barcodes(barcode, productId, createdAt)
                    SELECT trim(sku), id, updatedAt
                    FROM products
                    WHERE trim(sku) != ''
                    ORDER BY rowid
                """.trimIndent())
            }
        }

        internal val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS customer_opening_balance_payments (
                    id TEXT NOT NULL PRIMARY KEY,
                    customerId TEXT NOT NULL,
                    amountCents INTEGER NOT NULL,
                    paidAt TEXT NOT NULL,
                    note TEXT NOT NULL,
                    externalReference TEXT,
                    paymentMethod TEXT NOT NULL DEFAULT 'Sin clasificar',
                    FOREIGN KEY(customerId) REFERENCES customers(id)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_customer_opening_balance_payments_customerId ON customer_opening_balance_payments(customerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_customer_opening_balance_payments_paidAt ON customer_opening_balance_payments(paidAt)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_customer_opening_balance_payments_externalReference ON customer_opening_balance_payments(externalReference)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS supplier_opening_balance_payments (
                    id TEXT NOT NULL PRIMARY KEY,
                    supplierId TEXT NOT NULL,
                    amountCents INTEGER NOT NULL,
                    paidAt TEXT NOT NULL,
                    note TEXT NOT NULL,
                    externalReference TEXT,
                    paymentMethod TEXT NOT NULL DEFAULT 'Sin clasificar',
                    FOREIGN KEY(supplierId) REFERENCES suppliers(id)
                        ON UPDATE NO ACTION ON DELETE RESTRICT
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_supplier_opening_balance_payments_supplierId ON supplier_opening_balance_payments(supplierId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_supplier_opening_balance_payments_paidAt ON supplier_opening_balance_payments(paidAt)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_supplier_opening_balance_payments_externalReference ON supplier_opening_balance_payments(externalReference)")
            }
        }

        internal val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS services (
                    id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, category TEXT NOT NULL,
                    description TEXT NOT NULL, priceCents INTEGER NOT NULL, estimatedCostCents INTEGER,
                    durationMinutes INTEGER NOT NULL, active INTEGER NOT NULL DEFAULT 1,
                    createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_services_active ON services(active)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_services_category ON services(category)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS appointments (
                    id TEXT NOT NULL PRIMARY KEY, customerId TEXT, serviceId TEXT, title TEXT NOT NULL,
                    scheduledAt TEXT NOT NULL, durationMinutes INTEGER NOT NULL, agreedPriceCents INTEGER NOT NULL,
                    status TEXT NOT NULL, notes TEXT NOT NULL, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL,
                    FOREIGN KEY(customerId) REFERENCES customers(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(serviceId) REFERENCES services(id) ON UPDATE NO ACTION ON DELETE RESTRICT)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_appointments_customerId ON appointments(customerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_appointments_serviceId ON appointments(serviceId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_appointments_scheduledAt ON appointments(scheduledAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_appointments_status ON appointments(status)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS business_notes (
                    id TEXT NOT NULL PRIMARY KEY, customerId TEXT, appointmentId TEXT, title TEXT NOT NULL,
                    content TEXT NOT NULL, reminderAt TEXT, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL,
                    FOREIGN KEY(customerId) REFERENCES customers(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(appointmentId) REFERENCES appointments(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_business_notes_customerId ON business_notes(customerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_business_notes_appointmentId ON business_notes(appointmentId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_business_notes_createdAt ON business_notes(createdAt)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS module_feature_settings (
                    id TEXT NOT NULL PRIMARY KEY, servicesEnabled INTEGER NOT NULL DEFAULT 0,
                    agendaEnabled INTEGER NOT NULL DEFAULT 0, updatedAt TEXT NOT NULL)""")
                db.execSQL("INSERT OR IGNORE INTO module_feature_settings(id, servicesEnabled, agendaEnabled, updatedAt) VALUES('default', 0, 0, '')")
            }
        }

        internal val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS service_categories (
                    id TEXT NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL COLLATE NOCASE,
                    description TEXT NOT NULL,
                    active INTEGER NOT NULL DEFAULT 1,
                    createdAt TEXT NOT NULL,
                    updatedAt TEXT NOT NULL)""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_service_categories_name ON service_categories(name)")
                val serviceColumns = mutableSetOf<String>()
                db.query("PRAGMA table_info(services)").use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) serviceColumns += cursor.getString(nameIndex)
                }
                if ("categoryId" !in serviceColumns) {
                    db.execSQL("ALTER TABLE services ADD COLUMN categoryId TEXT")
                }
                db.execSQL("CREATE INDEX IF NOT EXISTS index_services_categoryId ON services(categoryId)")
                // Preserve every existing free-text category by promoting it to a managed category.
                db.execSQL("""INSERT OR IGNORE INTO service_categories(id, name, description, active, createdAt, updatedAt)
                    SELECT lower(hex(randomblob(16))), trim(category), '', 1, MIN(createdAt), MAX(updatedAt)
                    FROM services
                    WHERE trim(category) <> ''
                    GROUP BY trim(category) COLLATE NOCASE""")
                db.execSQL("""UPDATE services
                    SET categoryId = (
                        SELECT id FROM service_categories
                        WHERE service_categories.name = trim(services.category) COLLATE NOCASE
                        LIMIT 1
                    )
                    WHERE trim(category) <> ''""")
            }
        }


        internal val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS service_charges (
                    id TEXT NOT NULL PRIMARY KEY, appointmentId TEXT, serviceId TEXT, customerId TEXT,
                    description TEXT NOT NULL, performedAt TEXT NOT NULL,
                    amountCents INTEGER NOT NULL CHECK(amountCents >= 0), costCents INTEGER,
                    status TEXT NOT NULL, createdAt TEXT NOT NULL, updatedAt TEXT NOT NULL,
                    FOREIGN KEY(appointmentId) REFERENCES appointments(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(customerId) REFERENCES customers(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_service_charges_appointmentId ON service_charges(appointmentId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_charges_customerId ON service_charges(customerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_charges_performedAt ON service_charges(performedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_charges_status ON service_charges(status)")
                db.execSQL("""CREATE TABLE IF NOT EXISTS service_payments (
                    id TEXT NOT NULL PRIMARY KEY, chargeId TEXT NOT NULL,
                    amountCents INTEGER NOT NULL CHECK(amountCents > 0), paymentMethod TEXT NOT NULL,
                    paidAt TEXT NOT NULL, note TEXT NOT NULL, externalReference TEXT,
                    reversedAt TEXT, reversalReason TEXT,
                    FOREIGN KEY(chargeId) REFERENCES service_charges(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_payments_chargeId ON service_payments(chargeId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_payments_paidAt ON service_payments(paidAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_payments_reversedAt ON service_payments(reversedAt)")
            }
        }

        internal val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS sale_service_lines (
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
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_service_lines_saleId ON sale_service_lines(saleId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_service_lines_serviceId ON sale_service_lines(serviceId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sale_service_lines_legacyChargeId ON sale_service_lines(legacyChargeId)")

                // Convert active historical service charges into the unified sales ledger.
                // Keep legacy rows untouched; legacyChargeId prevents financial double counting.
                db.execSQL("""
                    INSERT OR IGNORE INTO sales (
                        id, customerId, subtotalCents, discountCents, totalCents,
                        paidCents, balanceCents, status, createdAt, dueAt, deliveryCents
                    )
                    SELECT
                        'legacy-service-sale:' || sc.id,
                        sc.customerId,
                        sc.amountCents,
                        0,
                        sc.amountCents,
                        COALESCE((
                            SELECT SUM(sp.amountCents)
                            FROM service_payments sp
                            WHERE sp.chargeId = sc.id AND sp.reversedAt IS NULL
                        ), 0),
                        MAX(0, sc.amountCents - COALESCE((
                            SELECT SUM(sp.amountCents)
                            FROM service_payments sp
                            WHERE sp.chargeId = sc.id AND sp.reversedAt IS NULL
                        ), 0)),
                        CASE
                            WHEN sc.amountCents = 0 THEN 'paid'
                            WHEN COALESCE((
                                SELECT SUM(sp.amountCents)
                                FROM service_payments sp
                                WHERE sp.chargeId = sc.id AND sp.reversedAt IS NULL
                            ), 0) <= 0 THEN 'open'
                            WHEN COALESCE((
                                SELECT SUM(sp.amountCents)
                                FROM service_payments sp
                                WHERE sp.chargeId = sc.id AND sp.reversedAt IS NULL
                            ), 0) < sc.amountCents THEN 'partial'
                            ELSE 'paid'
                        END,
                        sc.performedAt,
                        NULL,
                        0
                    FROM service_charges sc
                    WHERE sc.status != 'voided'
                """)
                db.execSQL("""
                    INSERT OR IGNORE INTO sale_service_lines (
                        id, saleId, serviceId, description, quantityMilliUnits,
                        unitPriceCents, lineTotalCents, unitCostCents, legacyChargeId
                    )
                    SELECT
                        'legacy-service-line:' || sc.id,
                        'legacy-service-sale:' || sc.id,
                        sc.serviceId,
                        sc.description,
                        1000,
                        sc.amountCents,
                        sc.amountCents,
                        sc.costCents,
                        sc.id
                    FROM service_charges sc
                    WHERE sc.status != 'voided'
                """)
                db.execSQL("""
                    INSERT OR IGNORE INTO payments (
                        id, saleId, amountCents, paidAt, note, externalReference, paymentMethod
                    )
                    SELECT
                        'legacy-service-payment:' || sp.id,
                        'legacy-service-sale:' || sp.chargeId,
                        sp.amountCents,
                        sp.paidAt,
                        sp.note,
                        'LEGACY_SERVICE_PAYMENT:' || sp.id,
                        sp.paymentMethod
                    FROM service_payments sp
                    INNER JOIN service_charges sc ON sc.id = sp.chargeId
                    WHERE sc.status != 'voided'
                """)
                db.execSQL("""
                    INSERT OR IGNORE INTO payments (
                        id, saleId, amountCents, paidAt, note, externalReference, paymentMethod
                    )
                    SELECT
                        'legacy-service-reversal:' || sp.id,
                        'legacy-service-sale:' || sp.chargeId,
                        -sp.amountCents,
                        sp.reversedAt,
                        COALESCE(sp.reversalReason, 'Reversión de cobro histórico'),
                        'LEGACY_SERVICE_REVERSAL:' || sp.id,
                        sp.paymentMethod
                    FROM service_payments sp
                    INNER JOIN service_charges sc ON sc.id = sp.chargeId
                    WHERE sc.status != 'voided' AND sp.reversedAt IS NOT NULL
                """)
            }
        }

        internal val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Preserve every historic service line and associate migrated legacy
                // charges with their appointment when the original charge had one.
                db.execSQL("""CREATE TABLE sale_service_lines_new (
                    id TEXT NOT NULL PRIMARY KEY,
                    saleId TEXT NOT NULL,
                    serviceId TEXT,
                    description TEXT NOT NULL,
                    quantityMilliUnits INTEGER NOT NULL CHECK(quantityMilliUnits > 0),
                    unitPriceCents INTEGER NOT NULL CHECK(unitPriceCents >= 0),
                    lineTotalCents INTEGER NOT NULL CHECK(lineTotalCents >= 0),
                    unitCostCents INTEGER,
                    legacyChargeId TEXT,
                    appointmentId TEXT,
                    FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(appointmentId) REFERENCES appointments(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                )""")
                db.execSQL("""
                    INSERT INTO sale_service_lines_new (
                        id, saleId, serviceId, description, quantityMilliUnits,
                        unitPriceCents, lineTotalCents, unitCostCents, legacyChargeId, appointmentId
                    )
                    SELECT line.id, line.saleId, line.serviceId, line.description, line.quantityMilliUnits,
                           line.unitPriceCents, line.lineTotalCents, line.unitCostCents, line.legacyChargeId,
                           charge.appointmentId
                    FROM sale_service_lines line
                    LEFT JOIN service_charges charge ON charge.id = line.legacyChargeId
                """)
                db.execSQL("DROP TABLE sale_service_lines")
                db.execSQL("ALTER TABLE sale_service_lines_new RENAME TO sale_service_lines")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_service_lines_saleId ON sale_service_lines(saleId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sale_service_lines_serviceId ON sale_service_lines(serviceId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sale_service_lines_legacyChargeId ON sale_service_lines(legacyChargeId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sale_service_lines_appointmentId ON sale_service_lines(appointmentId)")
            }
        }

        internal val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales_returns ADD COLUMN refundStatus TEXT NOT NULL DEFAULT 'not_applicable'")
                db.execSQL("ALTER TABLE sales_returns ADD COLUMN refundCompletedAt TEXT")
                db.execSQL("ALTER TABLE purchase_returns ADD COLUMN refundStatus TEXT NOT NULL DEFAULT 'not_applicable'")
                db.execSQL("ALTER TABLE purchase_returns ADD COLUMN refundCompletedAt TEXT")
                // Every legacy refund had already been counted as a real movement.
                // Preserve its historical effect and date; credit returns never move cash.
                db.execSQL("""
                    UPDATE sales_returns
                    SET refundStatus = CASE WHEN settlement = 'refund' THEN 'completed' ELSE 'not_applicable' END,
                        refundCompletedAt = CASE WHEN settlement = 'refund' THEN createdAt ELSE NULL END
                """.trimIndent())
                db.execSQL("""
                    UPDATE purchase_returns
                    SET refundStatus = CASE WHEN settlement = 'refund' THEN 'completed' ELSE 'not_applicable' END,
                        refundCompletedAt = CASE WHEN settlement = 'refund' THEN createdAt ELSE NULL END
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sales_returns_refundCompletedAt ON sales_returns(refundCompletedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_returns_refundCompletedAt ON purchase_returns(refundCompletedAt)")
            }
        }

        internal val MIGRATION_34_35 = object : Migration(34, 35) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Some restored databases may already contain this column while
                // their Room version marker is still 34. Keep the migration idempotent.
                if (!hasColumn(db, "module_feature_settings", "agendaMode")) {
                    db.execSQL("ALTER TABLE module_feature_settings ADD COLUMN agendaMode TEXT NOT NULL DEFAULT 'BOTH'")
                }
            }
        }

        internal val MIGRATION_35_36 = object : Migration(35, 36) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS opening_balance_adjustments (
                        id TEXT NOT NULL,
                        accountType TEXT NOT NULL,
                        accountId TEXT NOT NULL,
                        previousAmountCents INTEGER NOT NULL,
                        newAmountCents INTEGER NOT NULL,
                        previousBusinessDate TEXT,
                        newBusinessDate TEXT,
                        reason TEXT NOT NULL,
                        changedAt TEXT NOT NULL,
                        PRIMARY KEY(id)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_opening_balance_adjustments_accountType_accountId_changedAt ON opening_balance_adjustments(accountType, accountId, changedAt)")
            }
        }

        internal val MIGRATION_36_37 = object : Migration(36, 37) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS cash_bank_transfers (
                    id TEXT NOT NULL,
                    direction TEXT NOT NULL,
                    amountCents INTEGER NOT NULL,
                    occurredAt TEXT NOT NULL,
                    note TEXT NOT NULL,
                    createdAt TEXT NOT NULL,
                    PRIMARY KEY(id)
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cash_bank_transfers_occurredAt ON cash_bank_transfers(occurredAt)")
            }
        }

        internal val MIGRATION_37_38 = object : Migration(37, 38) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS bank_accounts (
                        id TEXT NOT NULL PRIMARY KEY,
                        bankName TEXT NOT NULL,
                        accountName TEXT NOT NULL,
                        currency TEXT NOT NULL,
                        active INTEGER NOT NULL DEFAULT 1,
                        createdAt TEXT NOT NULL,
                        updatedAt TEXT NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bank_accounts_active ON bank_accounts(active)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bank_accounts_currency ON bank_accounts(currency)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS bank_account_opening_balances (
                        id TEXT NOT NULL PRIMARY KEY,
                        bankAccountId TEXT NOT NULL,
                        businessDate TEXT NOT NULL,
                        amountCents INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        createdAt TEXT NOT NULL,
                        FOREIGN KEY(bankAccountId) REFERENCES bank_accounts(id)
                            ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bank_account_opening_balances_bankAccountId_businessDate ON bank_account_opening_balances(bankAccountId, businessDate)")
                // Some legacy backup-recovery paths may already contain these nullable
                // columns even when their recorded Room version is older. Make this
                // migration safe for both pristine v37 databases and those recovered files.
                fun hasColumn(table: String, column: String): Boolean =
                    db.query("PRAGMA table_info(`$table`)").use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        var found = false
                        while (cursor.moveToNext()) {
                            if (nameIndex >= 0 && cursor.getString(nameIndex) == column) {
                                found = true
                                break
                            }
                        }
                        found
                    }
                if (!hasColumn("cash_bank_transfers", "sourceBankAccountId")) {
                    db.execSQL("ALTER TABLE cash_bank_transfers ADD COLUMN sourceBankAccountId TEXT REFERENCES bank_accounts(id) ON DELETE RESTRICT")
                }
                if (!hasColumn("cash_bank_transfers", "destinationBankAccountId")) {
                    db.execSQL("ALTER TABLE cash_bank_transfers ADD COLUMN destinationBankAccountId TEXT REFERENCES bank_accounts(id) ON DELETE RESTRICT")
                }
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cash_bank_transfers_sourceBankAccountId ON cash_bank_transfers(sourceBankAccountId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_cash_bank_transfers_destinationBankAccountId ON cash_bank_transfers(destinationBankAccountId)")
            }
        }

        internal val MIGRATION_38_39 = object : Migration(38, 39) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS bank_account_movements (
                        id TEXT NOT NULL PRIMARY KEY,
                        bankAccountId TEXT NOT NULL,
                        movementType TEXT NOT NULL,
                        referenceType TEXT NOT NULL,
                        referenceId TEXT NOT NULL,
                        amountCents INTEGER NOT NULL,
                        occurredAt TEXT NOT NULL,
                        createdAt TEXT NOT NULL,
                        reversalOfMovementId TEXT,
                        FOREIGN KEY(bankAccountId) REFERENCES bank_accounts(id)
                            ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(reversalOfMovementId) REFERENCES bank_account_movements(id)
                            ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bank_account_movements_bankAccountId ON bank_account_movements(bankAccountId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bank_account_movements_occurredAt ON bank_account_movements(occurredAt)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bank_account_movements_referenceType_referenceId_movementType ON bank_account_movements(referenceType, referenceId, movementType)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bank_account_movements_reversalOfMovementId ON bank_account_movements(reversalOfMovementId)")
            }
        }

        /** Adds full bank-account identity fields without changing balances or historical movements. */
        internal val MIGRATION_39_40 = object : Migration(39, 40) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Some historical backup paths already contain one or both identity columns
                // while retaining an older user_version. Keep the migration safe for both.
                fun hasColumn(column: String): Boolean =
                    db.query("PRAGMA table_info(`bank_accounts`)").use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        var found = false
                        while (cursor.moveToNext()) {
                            if (nameIndex >= 0 && cursor.getString(nameIndex) == column) {
                                found = true
                                break
                            }
                        }
                        found
                    }
                if (!hasColumn("accountNumber")) {
                    db.execSQL("ALTER TABLE bank_accounts ADD COLUMN accountNumber TEXT NOT NULL DEFAULT ''")
                }
                if (!hasColumn("accountType")) {
                    db.execSQL("ALTER TABLE bank_accounts ADD COLUMN accountType TEXT NOT NULL DEFAULT 'Sin especificar'")
                }
            }
        }

        /** Adds a traceable, one-time reversal link to internal cash/bank transfers. */
        internal val MIGRATION_40_41 = object : Migration(40, 41) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Historical encrypted backups may already contain the column while
                // their user_version still reports 40. Keep restoration idempotent.
                val hasReversalColumn = db.query("PRAGMA table_info(`cash_bank_transfers`)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && cursor.getString(nameIndex) == "reversalOfTransferId") {
                            found = true
                            break
                        }
                    }
                    found
                }
                if (!hasReversalColumn) {
                    db.execSQL("ALTER TABLE cash_bank_transfers ADD COLUMN reversalOfTransferId TEXT")
                }
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_cash_bank_transfers_reversalOfTransferId ON cash_bank_transfers(reversalOfTransferId)")
            }
        }

        /** Adds nullable ISO currency metadata without guessing legacy operation currencies. */
        internal val MIGRATION_41_42 = object : Migration(41, 42) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Some encrypted backups may have been interrupted after a subset of
                // columns was added. Reconcile each column independently and never
                // rewrite historical amounts or infer a currency.
                fun addCurrencyColumnIfMissing(table: String) {
                    val exists = db.query("PRAGMA table_info($table)").use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        var found = false
                        while (cursor.moveToNext()) {
                            if (nameIndex >= 0 && cursor.getString(nameIndex) == "currencyCode") {
                                found = true
                                break
                            }
                        }
                        found
                    }
                    if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN currencyCode TEXT")
                }
                listOf("sales", "purchases", "expenses", "service_charges", "customers", "suppliers")
                    .forEach(::addCurrencyColumnIfMissing)
            }
        }

        /** Adds explicit product price/cost currencies; historical values remain unknown. */
        internal val MIGRATION_42_43 = object : Migration(42, 43) {
            override fun migrate(db: SupportSQLiteDatabase) {
                fun addCurrencyColumnIfMissing(column: String) {
                    val exists = db.query("PRAGMA table_info(products)").use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        var found = false
                        while (cursor.moveToNext()) {
                            if (nameIndex >= 0 && cursor.getString(nameIndex) == column) {
                                found = true
                                break
                            }
                        }
                        found
                    }
                    if (!exists) db.execSQL("ALTER TABLE products ADD COLUMN $column TEXT")
                }
                addCurrencyColumnIfMissing("costCurrencyCode")
                addCurrencyColumnIfMissing("priceCurrencyCode")
            }
        }

        /** Adds a verified currency to new monthly closings; historical rows stay NULL. */
        internal val MIGRATION_43_44 = object : Migration(43, 44) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val exists = db.query("PRAGMA table_info(period_closings)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && cursor.getString(nameIndex) == "currencyCode") {
                            found = true
                            break
                        }
                    }
                    found
                }
                if (!exists) db.execSQL("ALTER TABLE period_closings ADD COLUMN currencyCode TEXT DEFAULT NULL")
            }
        }

        /**
         * Adds nullable cost-currency snapshots. Existing rows remain NULL because
         * their historical currency cannot be safely inferred from the current product.
         */
        internal val MIGRATION_44_45 = object : Migration(44, 45) {
            override fun migrate(db: SupportSQLiteDatabase) {
                fun addColumnIfMissing(table: String, column: String) {
                    val exists = db.query("PRAGMA table_info($table)").use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        var found = false
                        while (cursor.moveToNext()) {
                            if (nameIndex >= 0 && cursor.getString(nameIndex) == column) {
                                found = true
                                break
                            }
                        }
                        found
                    }
                    if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column TEXT DEFAULT NULL")
                }
                addColumnIfMissing("stock_movements", "costCurrencyCode")
                addColumnIfMissing("production_batches", "costCurrencyCode")
                addColumnIfMissing("production_consumptions", "costCurrencyCode")
            }
        }

        /**
         * Allows one closing per month and verified currency. Historical NULL
         * currency remains untouched and is separately unique per month.
         */
        internal val MIGRATION_45_46 = object : Migration(45, 46) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val cashCurrencyColumnExists = db.query("PRAGMA table_info(cash_opening_balances)").use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    var found = false
                    while (cursor.moveToNext()) if (nameIndex >= 0 && cursor.getString(nameIndex) == "currencyCode") found = true
                    found
                }
                if (!cashCurrencyColumnExists) {
                    db.execSQL("ALTER TABLE cash_opening_balances ADD COLUMN currencyCode TEXT DEFAULT NULL")
                }
                db.execSQL("DROP INDEX IF EXISTS index_period_closings_month")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_period_closings_month_currencyCode " +
                        "ON period_closings(month, currencyCode)"
                )
                ensureUnknownCurrencyClosingConstraints(db)
            }
        }

        /** One migration chain shared by normal startup and encrypted-backup import. */
        internal fun registeredMigrations(): Array<Migration> = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
            MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18,
            MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22,
            MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26,
            MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35,
            MIGRATION_35_36, MIGRATION_36_37, MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41,
            MIGRATION_41_42, MIGRATION_42_43, MIGRATION_43_44, MIGRATION_44_45,
            MIGRATION_45_46
        )

        @Volatile private var INSTANCE: GestionProDatabase? = null

        private fun ensureUnknownCurrencyClosingConstraints(db: SupportSQLiteDatabase) {
            // Room manages the composite index, but SQLite considers NULL values distinct.
            // These triggers keep the one-unassigned-closing-per-month invariant on both
            // fresh databases and databases upgraded from earlier schemas.
            db.execSQL("""
                CREATE TRIGGER IF NOT EXISTS trg_period_closings_unknown_currency_unique_insert
                BEFORE INSERT ON period_closings
                WHEN NEW.currencyCode IS NULL
                BEGIN
                    SELECT CASE WHEN EXISTS (
                        SELECT 1 FROM period_closings
                        WHERE month = NEW.month AND currencyCode IS NULL
                    ) THEN RAISE(ABORT, 'duplicate unresolved monthly closing') END;
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER IF NOT EXISTS trg_period_closings_unknown_currency_unique_update
                BEFORE UPDATE OF month, currencyCode ON period_closings
                WHEN NEW.currencyCode IS NULL
                BEGIN
                    SELECT CASE WHEN EXISTS (
                        SELECT 1 FROM period_closings
                        WHERE month = NEW.month AND currencyCode IS NULL AND id != OLD.id
                    ) THEN RAISE(ABORT, 'duplicate unresolved monthly closing') END;
                END
            """.trimIndent())
        }

        private val unknownCurrencyClosingCallback = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                ensureUnknownCurrencyClosingConstraints(db)
            }

            override fun onOpen(db: SupportSQLiteDatabase) {
                ensureUnknownCurrencyClosingConstraints(db)
            }
        }

        private const val DATABASE_NAME = "gestiopro-local.db"
        private const val ROLLBACK_NAME = "$DATABASE_NAME.rollback"

        fun closeInstance() = synchronized(this) {
            INSTANCE?.close()
            INSTANCE = null
        }

        /**
         * Recovers the old database if the process stopped after moving it aside
         * but before installing the validated incoming database. If the new
         * database is already in place, the rollback copy is stale and can be removed.
         */
        private fun recoverInterruptedRestore(context: Context) {
            val database = context.getDatabasePath(DATABASE_NAME)
            val rollback = File(database.parentFile, ROLLBACK_NAME)
            if (!database.exists() && rollback.exists()) {
                check(rollback.renameTo(database)) {
                    "No se pudo recuperar la base de datos anterior después de una restauración interrumpida."
                }
            } else if (database.exists() && rollback.exists()) {
                check(rollback.delete()) {
                    "No se pudo limpiar el respaldo temporal de una restauración anterior."
                }
            }
            // SQLite owns the -wal and -shm lifecycle. Never delete these files
            // during ordinary startup: committed transactions may still live in the WAL.
        }

        /** Opens an imported database under Room so all registered migrations run before restore. */
        fun migrateBackupFile(context: Context, databaseName: String) {
            val backup = Room.databaseBuilder(
                context.applicationContext,
                GestionProDatabase::class.java,
                databaseName
            ).addMigrations(
                *registeredMigrations()
            ).build()
            try {
                backup.openHelper.writableDatabase
            } finally {
                backup.close()
            }
        }

        fun getInstance(context: Context): GestionProDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    recoverInterruptedRestore(context.applicationContext)
                    val passphrase = DatabaseEncryption.prepare(context.applicationContext, DATABASE_NAME)
                    val encryptedFactory = net.zetetic.database.sqlcipher.SupportOpenHelperFactory(passphrase)
                    Room.databaseBuilder(
                        context.applicationContext,
                        GestionProDatabase::class.java,
                        DATABASE_NAME
                    ).openHelperFactory(encryptedFactory).addMigrations(
                        *registeredMigrations()
                    ).addCallback(unknownCurrencyClosingCallback).build().also { database ->
                        try {
                            // Force the encrypted database open before marking first-run initialization complete.
                            database.openHelper.writableDatabase
                            DatabaseEncryption.markDatabaseReady(context.applicationContext)
                            INSTANCE = database
                        } catch (failure: Exception) {
                            database.close()
                            throw failure
                        }
                    }
                }
            }
    }
}
