package com.gestiopro.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gestiopro.app.data.local.DatabaseTransfer
import com.gestiopro.app.data.local.GestionProDatabase
import com.gestiopro.app.data.local.BackupEncryption
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomHistoricalMigrationValidationInstrumentedTest {

    @Test
    fun historicalRoomMigrationsThroughFortyFivePassRoomSchemaValidation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(
            instrumentation,
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        listOf(26, 27, 28, 37).forEach { sourceVersion ->
            val databaseName = "room-v${sourceVersion}-schema-validation-${java.util.UUID.randomUUID()}.db"
            val legacy = helper.createDatabase(databaseName, sourceVersion)
            legacy.close()

            try {
                val migrated = helper.runMigrationsAndValidate(
                    databaseName,
                    46,
                    true,
                    *GestionProDatabase.registeredMigrations()
                )
                try {
                    migrated.query("PRAGMA user_version").use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals(46, cursor.getInt(0))
                    }
                    migrated.query(
                        "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN " +
                            "('opening_balance_adjustments', 'cash_bank_transfers', 'service_categories', 'sale_service_lines', 'bank_accounts', 'bank_account_opening_balances', 'bank_account_movements')"
                    ).use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals(7, cursor.getInt(0))
                    }
                    migrated.query(
                        "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name IN " +
                            "('index_bank_account_movements_bankAccountId', 'index_bank_account_movements_occurredAt', " +
                            "'index_bank_account_movements_referenceType_referenceId_movementType', " +
                            "'index_bank_account_movements_reversalOfMovementId')"
                    ).use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("La migración debe crear los cuatro índices del ledger bancario.", 4, cursor.getInt(0))
                    }
                    migrated.query("PRAGMA integrity_check").use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals("ok", cursor.getString(0))
                    }
                    migrated.query("PRAGMA foreign_key_check").use { cursor ->
                        assertTrue("La migración Room v${sourceVersion}→v46 no debe crear referencias rotas.", !cursor.moveToFirst())
                    }
                } finally {
                    migrated.close()
                }
            } finally {
                instrumentation.targetContext.deleteDatabase(databaseName)
            }
        }
    }

    @Test
    fun migrationFortyFiveToFortySixPreservesHistoricalClosingsAndSeparatesCurrencies() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(
            instrumentation, GestionProDatabase::class.java, emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "room-v45-to-v46-" + java.util.UUID.randomUUID() + ".db"
        val legacy = helper.createDatabase(databaseName, 45)
        legacy.execSQL("""
            INSERT INTO period_closings(
                id, month, salesTotalCents, collectionsCents, receivablesCents,
                purchasesTotalCents, supplierPaymentsCents, payablesCents, grossProfitCents,
                expensesTotalCents, netCashFlowCents, refundsTotalCents, closedAt,
                profitReliable, supplierRefundsCents, currencyCode
            ) VALUES(
                'legacy-null-closing', '2026-10', 12000, 9000, 3000,
                7000, 4000, 3000, 5000, 800, 4200, 100,
                '2026-11-02T09:00:00', 0, 50, NULL
            )
        """.trimIndent())
        legacy.execSQL("""
            INSERT INTO cash_opening_balances(id, businessDate, amountCents, note, createdAt)
            VALUES('legacy-cash-opening-currency', '2026-10-01', 45000, 'Apertura histórica sin moneda', '2026-10-01T08:00:00')
        """.trimIndent())
        legacy.close()

        try {
            val migrated = helper.runMigrationsAndValidate(
                databaseName, 46, true, *GestionProDatabase.registeredMigrations()
            )
            try {
                migrated.query("SELECT month, salesTotalCents, collectionsCents, currencyCode FROM period_closings WHERE id = 'legacy-null-closing'").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("2026-10", cursor.getString(0))
                    assertEquals(12000L, cursor.getLong(1))
                    assertEquals(9000L, cursor.getLong(2))
                    assertTrue("La moneda histórica debe permanecer NULL.", cursor.isNull(3))
                }
                fun insertClosing(id: String, currency: String?) {
                    val currencySql = currency?.let { "'" + it + "'" } ?: "NULL"
                    migrated.execSQL("""
                        INSERT INTO period_closings(
                            id, month, salesTotalCents, collectionsCents, receivablesCents,
                            purchasesTotalCents, supplierPaymentsCents, payablesCents, grossProfitCents,
                            expensesTotalCents, netCashFlowCents, refundsTotalCents, closedAt,
                            profitReliable, supplierRefundsCents, currencyCode
                        ) VALUES(
                            '$id', '2026-11', 100, 80, 20, 40, 30, 10, 60, 5, 75, 0,
                            '2026-12-02T09:00:00', 1, 0, $currencySql
                        )
                    """.trimIndent())
                }
                insertClosing("nov-dop", "DOP")
                insertClosing("nov-usd", "USD")
                assertTrue("No debe admitir dos cierres del mismo mes y moneda.", runCatching {
                    insertClosing("nov-dop-duplicate", "DOP")
                }.isFailure)
                insertClosing("nov-null", null)
                assertTrue("Los cierres históricos NULL también deben ser únicos por mes.", runCatching {
                    insertClosing("nov-null-duplicate", null)
                }.isFailure)
                migrated.query("SELECT COUNT(*) FROM period_closings WHERE month = '2026-11'").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(3, cursor.getInt(0))
                }
                migrated.query("SELECT amountCents, currencyCode FROM cash_opening_balances WHERE id = 'legacy-cash-opening-currency'").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(45000L, cursor.getLong(0))
                    assertTrue("La moneda de una apertura histórica no debe inferirse.", cursor.isNull(1))
                }
                migrated.query("PRAGMA integrity_check").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("ok", cursor.getString(0))
                }
            } finally { migrated.close() }
        } finally { instrumentation.targetContext.deleteDatabase(databaseName) }
    }

    @Test
    fun migrationFortyToFortyFivePreservesUnknownProductCurrenciesAndLegacyAmounts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(
            instrumentation, GestionProDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "room-v40-to-v46-currency-${java.util.UUID.randomUUID()}.db"
        val legacy = helper.createDatabase(databaseName, 40)
        legacy.execSQL("INSERT INTO customers(id, name, phone, address, createdAt, openingBalanceCents) VALUES('legacy-customer-currency', 'Cliente histórico', '', '', '2026-12-20T09:00:00', 12500)")
        legacy.execSQL("INSERT INTO products(id, sku, name, costCents, priceCents, stockMilliUnits, active, updatedAt) VALUES('legacy-product-currency', 'LEGACY-CURRENCY', 'Producto histórico', 3250, 6500, 1000, 1, '2026-12-20T09:00:00')")
        legacy.execSQL("INSERT INTO stock_movements(id, productId, movementType, direction, quantityMilliUnits, balanceBeforeMilliUnits, balanceAfterMilliUnits, reference, sourceId, createdAt, costBeforeCents, costAfterCents) VALUES('legacy-stock-currency', 'legacy-product-currency', 'PURCHASE', 'IN', 1000, 0, 1000, 'Compra histórica', 'legacy-purchase-currency', '2026-12-20T09:00:00', 3000, 3250)")
        legacy.execSQL("INSERT INTO production_batches(id, operationId, productId, quantityMilliUnits, totalCostCents, unitCostCents, additionalCostCents, mode, notes, createdAt) VALUES('legacy-production-currency', 'legacy-production-operation', 'legacy-product-currency', 1000, 3250, 3250, 0, 'quick', '', '2026-12-20T09:00:00')")
        legacy.execSQL("INSERT INTO production_consumptions(id, batchId, productId, quantityMilliUnits, unitCostCents, totalCostCents) VALUES('legacy-consumption-currency', 'legacy-production-currency', 'legacy-product-currency', 1000, 3250, 3250)")
        legacy.execSQL("INSERT INTO period_closings(id, month, salesTotalCents, collectionsCents, receivablesCents, purchasesTotalCents, supplierPaymentsCents, payablesCents, grossProfitCents, closedAt) VALUES('legacy-closing-currency', '2026-11', 12000, 9000, 3000, 7000, 4000, 3000, 5000, '2026-12-20T09:00:00')")
        // Simulate an interrupted import where one currency column already exists.
        legacy.execSQL("ALTER TABLE customers ADD COLUMN currencyCode TEXT")
        legacy.execSQL("INSERT INTO suppliers(id, name, document, phone, address, createdAt, openingBalanceCents) VALUES('legacy-supplier-currency', 'Proveedor histórico', NULL, '', '', '2026-12-20T09:00:00', 7500)")
        legacy.execSQL("INSERT INTO sales(id, customerId, subtotalCents, discountCents, totalCents, paidCents, balanceCents, status, createdAt) VALUES('legacy-sale-currency', 'legacy-customer-currency', 12500, 0, 12500, 0, 12500, 'open', '2026-12-20T09:00:00')")
        legacy.execSQL("INSERT INTO purchases(id, supplierId, subtotalCents, discountCents, totalCents, paidCents, balanceCents, status, createdAt) VALUES('legacy-purchase-currency', 'legacy-supplier-currency', 7500, 0, 7500, 0, 7500, 'open', '2026-12-20T09:00:00')")
        legacy.execSQL("INSERT INTO expenses(id, category, description, amountCents, occurredAt, paymentMethod, note, createdAt) VALUES('legacy-expense-currency', 'Operativo', 'Gasto histórico', 3500, '2026-12-20T09:00:00', 'Efectivo', '', '2026-12-20T09:00:00')")
        legacy.execSQL("INSERT INTO service_charges(id, description, performedAt, amountCents, status, createdAt, updatedAt) VALUES('legacy-service-currency', 'Servicio histórico', '2026-12-20T09:00:00', 5000, 'open', '2026-12-20T09:00:00', '2026-12-20T09:00:00')")
        legacy.close()
        try {
            val migrated = helper.runMigrationsAndValidate(databaseName, 46, true, *GestionProDatabase.registeredMigrations())
            try {
                listOf("customers", "suppliers", "sales", "purchases", "expenses", "service_charges").forEach { table ->
                    migrated.query("PRAGMA table_info($table)").use { cursor ->
                        val index = cursor.getColumnIndex("name")
                        var found = false
                        while (cursor.moveToNext()) if (index >= 0 && cursor.getString(index) == "currencyCode") found = true
                        assertTrue("La tabla $table debe tener currencyCode.", found)
                    }
                }
                val checks = listOf(
                    "SELECT openingBalanceCents, currencyCode FROM customers WHERE id = 'legacy-customer-currency'" to 12500L,
                    "SELECT openingBalanceCents, currencyCode FROM suppliers WHERE id = 'legacy-supplier-currency'" to 7500L,
                    "SELECT totalCents, currencyCode FROM sales WHERE id = 'legacy-sale-currency'" to 12500L,
                    "SELECT totalCents, currencyCode FROM purchases WHERE id = 'legacy-purchase-currency'" to 7500L,
                    "SELECT amountCents, currencyCode FROM expenses WHERE id = 'legacy-expense-currency'" to 3500L,
                    "SELECT amountCents, currencyCode FROM service_charges WHERE id = 'legacy-service-currency'" to 5000L
                )
                checks.forEach { (query, expectedAmount) ->
                    migrated.query(query).use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertEquals(expectedAmount, cursor.getLong(0))
                        assertTrue("Los registros históricos deben permanecer con moneda desconocida.", cursor.isNull(1))
                    }
                }
                migrated.query("SELECT costCents, priceCents, costCurrencyCode, priceCurrencyCode FROM products WHERE id = 'legacy-product-currency'").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(3250L, cursor.getLong(0))
                    assertEquals(6500L, cursor.getLong(1))
                    assertTrue("El costo histórico del producto debe seguir sin moneda verificada.", cursor.isNull(2))
                    assertTrue("El precio histórico del producto debe seguir sin moneda verificada.", cursor.isNull(3))
                }
                migrated.query("SELECT salesTotalCents, currencyCode FROM period_closings WHERE id = 'legacy-closing-currency'").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(12000L, cursor.getLong(0))
                    assertTrue("Los cierres históricos no deben recibir una moneda inventada.", cursor.isNull(1))
                }
                listOf("stock_movements", "production_batches", "production_consumptions").forEach { table ->
                    migrated.query("PRAGMA table_info($table)").use { cursor ->
                        val index = cursor.getColumnIndex("name")
                        var found = false
                        while (cursor.moveToNext()) if (index >= 0 && cursor.getString(index) == "costCurrencyCode") found = true
                        assertTrue("La tabla $table debe conservar el snapshot de moneda del costo.", found)
                    }
                }
                listOf(
                    "SELECT costBeforeCents, costAfterCents, costCurrencyCode FROM stock_movements WHERE id = 'legacy-stock-currency'",
                    "SELECT totalCostCents, costCurrencyCode FROM production_batches WHERE id = 'legacy-production-currency'",
                    "SELECT totalCostCents, costCurrencyCode FROM production_consumptions WHERE id = 'legacy-consumption-currency'"
                ).forEach { query ->
                    migrated.query(query).use { cursor ->
                        assertTrue(cursor.moveToFirst())
                        assertTrue("Los costos históricos deben permanecer intactos.", cursor.getLong(0) > 0L)
                        assertTrue("La moneda histórica no debe inferirse durante la migración.", cursor.isNull(cursor.columnCount - 1))
                    }
                }
                migrated.query("PRAGMA integrity_check").use { cursor -> assertTrue(cursor.moveToFirst()); assertEquals("ok", cursor.getString(0)) }
                migrated.query("PRAGMA foreign_key_check").use { cursor -> assertTrue(!cursor.moveToFirst()) }
            } finally { migrated.close() }
        } finally { instrumentation.targetContext.deleteDatabase(databaseName) }
    }
    @Test
    fun migrationFortyToFortyOneAddsUniqueReversalLinkAndPreservesExistingTransfers() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(
            instrumentation,
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "room-v40-to-v41-reversal-${java.util.UUID.randomUUID()}.db"
        val legacy = helper.createDatabase(databaseName, 40)
        legacy.execSQL("""
            INSERT INTO bank_accounts(
                id, bankName, accountName, currency, createdAt, updatedAt
            ) VALUES(
                'bank-v40', 'Banco de prueba', 'Cuenta histórica', 'DOP',
                '2026-12-20T09:00:00', '2026-12-20T09:00:00'
            )
        """.trimIndent())
        legacy.execSQL("""
            INSERT INTO cash_bank_transfers(
                id, direction, amountCents, occurredAt, note, createdAt,
                sourceBankAccountId, destinationBankAccountId
            ) VALUES(
                'v40-transfer', 'CASH_TO_BANK', 12500, '2026-12-20T10:00:00',
                'Depósito histórico', '2026-12-20T10:00:00', NULL, 'bank-v40'
            )
        """.trimIndent())
        legacy.close()

        try {
            val migrated = helper.runMigrationsAndValidate(
                databaseName, 46, true, *GestionProDatabase.registeredMigrations()
            )
            try {
                val reversalColumnExists = migrated.query(
                    "PRAGMA table_info(cash_bank_transfers)"
                ).use { cursor ->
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
                assertTrue("Room v41 debe añadir reversalOfTransferId.", reversalColumnExists)

                migrated.query("""
                    SELECT direction, amountCents, reversalOfTransferId
                    FROM cash_bank_transfers WHERE id = 'v40-transfer'
                """.trimIndent()).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("CASH_TO_BANK", cursor.getString(0))
                    assertEquals(12500L, cursor.getLong(1))
                    assertTrue("El movimiento original no debe convertirse en reversión.", cursor.isNull(2))
                }

                migrated.query("""
                    SELECT sql FROM sqlite_master
                    WHERE type = 'index'
                      AND name = 'index_cash_bank_transfers_reversalOfTransferId'
                """.trimIndent()).use { cursor ->
                    assertTrue("Debe existir el índice único de reversión.", cursor.moveToFirst())
                    assertTrue(cursor.getString(0).contains("UNIQUE", ignoreCase = true))
                }
                migrated.query("PRAGMA integrity_check").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("ok", cursor.getString(0))
                }
                migrated.query("PRAGMA foreign_key_check").use { cursor ->
                    assertTrue("La migración no debe crear referencias rotas.", !cursor.moveToFirst())
                }
            } finally {
                migrated.close()
            }
        } finally {
            instrumentation.targetContext.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationFortyToFortyOneAcceptsBackupWithReversalColumnAlreadyPresent() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(
            instrumentation,
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "room-v40-backup-with-reversal-${java.util.UUID.randomUUID()}.db"
        val legacy = helper.createDatabase(databaseName, 40)
        legacy.execSQL("""
            INSERT INTO bank_accounts(
                id, bankName, accountName, currency, createdAt, updatedAt
            ) VALUES(
                'bank-v40', 'Banco de prueba', 'Cuenta histórica', 'DOP',
                '2026-12-20T09:00:00', '2026-12-20T09:00:00'
            )
        """.trimIndent())
        legacy.execSQL("""
            INSERT INTO cash_bank_transfers(
                id, direction, amountCents, occurredAt, note, createdAt,
                sourceBankAccountId, destinationBankAccountId
            ) VALUES(
                'backup-transfer', 'BANK_TO_CASH', 7500, '2026-12-21T10:00:00',
                'Retiro de respaldo', '2026-12-21T10:00:00', 'bank-v40', NULL
            )
        """.trimIndent())
        // Reproduce a historical encrypted backup whose user_version is 40
        // even though its schema already contains the reversal column.
        legacy.execSQL("ALTER TABLE cash_bank_transfers ADD COLUMN reversalOfTransferId TEXT")
        legacy.close()

        try {
            val migrated = helper.runMigrationsAndValidate(
                databaseName, 46, true, *GestionProDatabase.registeredMigrations()
            )
            try {
                migrated.query("""
                    SELECT amountCents, reversalOfTransferId
                    FROM cash_bank_transfers WHERE id = 'backup-transfer'
                """.trimIndent()).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(7500L, cursor.getLong(0))
                    assertTrue(cursor.isNull(1))
                }
                migrated.query("""
                    SELECT sql FROM sqlite_master
                    WHERE type = 'index'
                      AND name = 'index_cash_bank_transfers_reversalOfTransferId'
                """.trimIndent()).use { cursor ->
                    assertTrue("La migración idempotente debe crear el índice faltante.", cursor.moveToFirst())
                    assertTrue(cursor.getString(0).contains("UNIQUE", ignoreCase = true))
                }
                migrated.query("PRAGMA integrity_check").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("ok", cursor.getString(0))
                }
            } finally {
                migrated.close()
            }
        } finally {
            instrumentation.targetContext.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationThirtySevenToFortyTwoPreservesLegacyTransfersAsUnassigned() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(
            instrumentation,
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "room-v37-bank-transfer-preservation-${java.util.UUID.randomUUID()}.db"
        val legacy = helper.createDatabase(databaseName, 37)
        legacy.execSQL("""
            INSERT INTO cash_bank_transfers(id, direction, amountCents, occurredAt, note, createdAt)
            VALUES('legacy-bank-transfer', 'CASH_TO_BANK', 12500,
                '2026-12-20T10:00:00', 'Movimiento histórico sin cuenta asignada',
                '2026-12-20T10:00:00')
        """.trimIndent())
        legacy.close()

        try {
            val migrated = helper.runMigrationsAndValidate(
                databaseName,
                46,
                true,
                *GestionProDatabase.registeredMigrations()
            )
            try {
                migrated.query("""
                    SELECT direction, amountCents, sourceBankAccountId, destinationBankAccountId
                    FROM cash_bank_transfers WHERE id = 'legacy-bank-transfer'
                """.trimIndent()).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("CASH_TO_BANK", cursor.getString(0))
                    assertEquals(12500L, cursor.getLong(1))
                    assertTrue(cursor.isNull(2))
                    assertTrue(cursor.isNull(3))
                }
                migrated.query("SELECT COUNT(*) FROM bank_accounts").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
                migrated.query("PRAGMA foreign_key_check").use { cursor ->
                    assertTrue("Los movimientos históricos sin cuenta no deben producir referencias rotas.", !cursor.moveToFirst())
                }
            } finally {
                migrated.close()
            }
        } finally {
            instrumentation.targetContext.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migrationThirtyNineToFortyAddsAccountIdentityWithoutChangingLegacyRows() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val helper = MigrationTestHelper(
            instrumentation,
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "room-v39-bank-account-identity-${java.util.UUID.randomUUID()}.db"
        val legacy = helper.createDatabase(databaseName, 39)
        legacy.execSQL("""
            INSERT INTO bank_accounts(id, bankName, accountName, currency, active, createdAt, updatedAt)
            VALUES('legacy-account', 'Banco Histórico', 'Titular Histórico', 'DOP', 1,
                '2026-12-01T08:00:00', '2026-12-01T08:00:00')
        """.trimIndent())
        legacy.close()
        try {
            val migrated = helper.runMigrationsAndValidate(
                databaseName, 40, true, *GestionProDatabase.registeredMigrations()
            )
            try {
                migrated.query("""
                    SELECT bankName, accountName, accountNumber, accountType, currency
                    FROM bank_accounts WHERE id = 'legacy-account'
                """.trimIndent()).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("Banco Histórico", cursor.getString(0))
                    assertEquals("Titular Histórico", cursor.getString(1))
                    assertEquals("", cursor.getString(2))
                    assertEquals("Sin especificar", cursor.getString(3))
                    assertEquals("DOP", cursor.getString(4))
                }
                migrated.query("PRAGMA foreign_key_check").use { cursor ->
                    assertTrue(!cursor.moveToFirst())
                }
            } finally {
                migrated.close()
            }
        } finally {
            instrumentation.targetContext.deleteDatabase(databaseName)
        }
    }

    @Test
    fun encryptedVersionTwentyEightBackupRestoresFinancialLedgersAfterRoomMigrations() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val helper = MigrationTestHelper(
            instrumentation,
            GestionProDatabase::class.java,
            emptyList(),
            FrameworkSQLiteOpenHelperFactory()
        )
        val databaseName = "room-v28-financial-backup-${java.util.UUID.randomUUID()}.db"
        val legacy = helper.createDatabase(databaseName, 28)
        val isolated = IsolatedRoomMigrationBackupContext(targetContext)
        val pin = "R28B9C".toCharArray()
        var backupBytes: ByteArray? = null

        try {
            legacy.execSQL("""
                INSERT INTO customers(id, name, document, phone, address, createdAt, active,
                    openingBalanceCents, openingBalanceAt)
                VALUES('v28-customer', 'Cliente v28', NULL, '8091111111', 'Dirección v28',
                    '2026-02-01T08:00:00', 1, 12000, '2026-02-01')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO suppliers(id, name, document, phone, address, createdAt, active,
                    openingBalanceCents, openingBalanceAt)
                VALUES('v28-supplier', 'Proveedor v28', NULL, '8092222222', 'Almacén v28',
                    '2026-02-02T08:00:00', 1, 8000, '2026-02-02')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO products(id, sku, name, costCents, priceCents, stockMilliUnits,
                    active, updatedAt, leadTimeDays, safetyStockDays, description, supplierId)
                VALUES('v28-product', 'SKU-V28', 'Producto v28', 2500, 5000, 6000,
                    1, '2026-02-03T08:00:00', 4, 2, 'Producto histórico', 'v28-supplier')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO sales(id, customerId, subtotalCents, discountCents, totalCents,
                    paidCents, balanceCents, status, createdAt, dueAt, deliveryCents)
                VALUES('v28-sale', 'v28-customer', 10000, 500, 9500, 4000, 5500,
                    'partial', '2026-02-04T09:00:00', '2026-03-04', 300)
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO sale_lines(id, saleId, productId, description, quantityMilliUnits,
                    unitPriceCents, lineTotalCents, unitCostCents, costSnapshotKnown)
                VALUES('v28-sale-line', 'v28-sale', 'v28-product', 'Producto v28',
                    2000, 5000, 10000, 2500, 1)
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO payments(id, saleId, amountCents, paidAt, note, externalReference, paymentMethod)
                VALUES('v28-payment', 'v28-sale', 4000, '2026-02-04T09:30:00',
                    'Abono conservado', 'V28-PAYMENT-REF', 'Efectivo')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO purchases(id, supplierId, subtotalCents, discountCents, totalCents,
                    paidCents, balanceCents, status, createdAt, dueAt)
                VALUES('v28-purchase', 'v28-supplier', 7000, 500, 6500, 2500, 4000,
                    'partial', '2026-02-05T09:00:00', '2026-03-05')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO purchase_lines(id, purchaseId, productId, description,
                    quantityMilliUnits, unitCostCents, lineTotalCents)
                VALUES('v28-purchase-line', 'v28-purchase', 'v28-product',
                    'Producto comprado v28', 2000, 3500, 7000)
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO supplier_payments(id, purchaseId, amountCents, paidAt, note,
                    externalReference, paymentMethod)
                VALUES('v28-supplier-payment', 'v28-purchase', 2500, '2026-02-05T09:30:00',
                    'Abono proveedor conservado', 'V28-SUPPLIER-REF', 'Transferencia')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO sales_returns(id, saleId, amountCents, settlement, reason, createdAt, paymentMethod)
                VALUES('v28-sale-return', 'v28-sale', 1000, 'refund', 'Devolución histórica',
                    '2026-02-06T10:00:00', 'Efectivo')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO purchase_returns(id, purchaseId, amountCents, settlement, reason, createdAt, paymentMethod)
                VALUES('v28-purchase-return', 'v28-purchase', 500, 'refund', 'Devolución proveedor',
                    '2026-02-06T11:00:00', 'Transferencia')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO cash_opening_balances(id, businessDate, amountCents, note, createdAt)
                VALUES('v28-cash-opening', '2026-02-01', 30000, 'Caja inicial v28', '2026-02-01T07:00:00')
            """.trimIndent())
            legacy.execSQL("""
                INSERT INTO bank_opening_balances(id, businessDate, amountCents, note, createdAt)
                VALUES('v28-bank-opening', '2026-02-01', 45000, 'Banco inicial v28', '2026-02-01T07:05:00')
            """.trimIndent())
            legacy.close()

            val sourceFile = targetContext.getDatabasePath(databaseName)
            assertTrue("El fixture Room v28 debe existir antes de crear el respaldo.", sourceFile.isFile)
            DatabaseTransfer.validate(sourceFile)

            val encrypted = ByteArrayOutputStream()
            sourceFile.inputStream().buffered().use { input ->
                BackupEncryption.encrypt(input, encrypted, pin)
            }
            backupBytes = encrypted.toByteArray()
            assertTrue("El respaldo cifrado v28 no debe estar vacío.", backupBytes!!.isNotEmpty())

            DatabaseTransfer.verifyBackup(isolated, ByteArrayInputStream(backupBytes!!), "R28B9C".toCharArray())
            DatabaseTransfer.restore(isolated, ByteArrayInputStream(backupBytes!!), "R28B9C".toCharArray())

            val restored = GestionProDatabase.getInstance(isolated)
            val database = restored.openHelper.readableDatabase
            database.query("PRAGMA user_version").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("El backup histórico debe abrirse migrado a Room v46.", 46, cursor.getInt(0))
            }
            database.query("""
                SELECT costCents, priceCents, costCurrencyCode, priceCurrencyCode
                FROM products WHERE id = 'v28-product'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(2500L, cursor.getLong(0))
                assertEquals(5000L, cursor.getLong(1))
                assertTrue("La migración no debe inventar moneda del costo histórico.", cursor.isNull(2))
                assertTrue("La migración no debe inventar moneda del precio histórico.", cursor.isNull(3))
            }
            database.query("""
                SELECT totalCents, paidCents, balanceCents, deliveryCents
                FROM sales WHERE id = 'v28-sale'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(9500L, cursor.getLong(0))
                assertEquals(4000L, cursor.getLong(1))
                assertEquals(5500L, cursor.getLong(2))
                assertEquals(300L, cursor.getLong(3))
            }
            database.query("""
                SELECT amountCents, paymentMethod FROM payments WHERE id = 'v28-payment'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(4000L, cursor.getLong(0))
                assertEquals("Efectivo", cursor.getString(1))
            }
            database.query("""
                SELECT totalCents, paidCents, balanceCents FROM purchases WHERE id = 'v28-purchase'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(6500L, cursor.getLong(0))
                assertEquals(2500L, cursor.getLong(1))
                assertEquals(4000L, cursor.getLong(2))
            }
            database.query("""
                SELECT refundStatus, refundCompletedAt FROM sales_returns WHERE id = 'v28-sale-return'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("completed", cursor.getString(0))
                assertEquals("2026-02-06T10:00:00", cursor.getString(1))
            }
            database.query("""
                SELECT refundStatus, refundCompletedAt FROM purchase_returns WHERE id = 'v28-purchase-return'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("completed", cursor.getString(0))
                assertEquals("2026-02-06T11:00:00", cursor.getString(1))
            }
            database.query("""
                SELECT COUNT(*) FROM cash_opening_balances WHERE id = 'v28-cash-opening'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            database.query("""
                SELECT COUNT(*) FROM bank_opening_balances WHERE id = 'v28-bank-opening'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            database.query("PRAGMA integrity_check").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("ok", cursor.getString(0))
            }
            database.query("PRAGMA foreign_key_check").use { cursor ->
                assertTrue("La restauración histórica no debe dejar referencias rotas.", !cursor.moveToFirst())
            }
            database.query("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name = 'cash_bank_transfers'
            """.trimIndent()).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            GestionProDatabase.closeInstance()
        } finally {
            runCatching { legacy.close() }
            GestionProDatabase.closeInstance()
            targetContext.deleteDatabase(databaseName)
            isolated.cleanup()
            pin.fill('\u0000')
        }
    }
}

private class IsolatedRoomMigrationBackupContext(base: Context) : ContextWrapper(base) {
    private val root = File(base.cacheDir, "room-migration-backup-test-" + java.util.UUID.randomUUID()).apply {
        check(mkdirs() || isDirectory)
    }
    private val preferences = mutableMapOf<String, SharedPreferences>()

    override fun getApplicationContext(): Context = this
    override fun getDatabasePath(name: String): File =
        File(File(root, "databases").apply { mkdirs() }, name)
    override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
    override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
    override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        preferences.getOrPut(name) {
            baseContext.getSharedPreferences(root.name + "-" + name, mode)
        }

    fun cleanup() {
        preferences.values.forEach { it.edit().clear().commit() }
        root.deleteRecursively()
    }
}
