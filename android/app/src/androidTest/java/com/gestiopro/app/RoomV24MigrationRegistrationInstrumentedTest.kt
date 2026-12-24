package com.gestiopro.app

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gestiopro.app.data.local.GestionProDatabase
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomV24MigrationRegistrationInstrumentedTest {

    @Test
    fun historicalBuilderWithoutTwentyFourToTwentyFiveFailsAtRoomRuntime() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "historical-v24-missing-migration-${java.util.UUID.randomUUID()}.db"
        createV24Database(context.getDatabasePath(name))

        val omittedMigration = GestionProDatabase.registeredMigrations()
            .filterNot { it.startVersion == 24 }
            .toTypedArray()
        val database = Room.databaseBuilder(context, GestionProDatabase::class.java, name)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .addMigrations(*omittedMigration)
            .build()

        var failure: IllegalStateException? = null
        try {
            database.openHelper.writableDatabase
        } catch (error: IllegalStateException) {
            failure = error
        } finally {
            database.close()
            context.deleteDatabase(name)
        }

        assertNotNull("Room debe rechazar la apertura si el builder histórico omite 24→25.", failure)
        assertTrue(
            "Room debe identificar que no existe una ruta desde la versión 24 hasta la versión actual 40: ${failure?.message}",
            failure?.message.orEmpty().contains("from 24 to 41") &&
                failure?.message.orEmpty().contains("required but not found")
        )
    }

    @Test
    fun actualTwentyFourToTwentyFiveMigrationPreservesAmountsAndEnforcesNullableUniqueReversalIds() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "room-v24-to-v25-migration-${java.util.UUID.randomUUID()}.db"
        createV24Database(context.getDatabasePath(name))

        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(25) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    assertEquals(24, oldVersion)
                    assertEquals(25, newVersion)
                    GestionProDatabase.MIGRATION_24_25.migrate(db)
                }
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)

        try {
            val db = helper.writableDatabase
            db.query("SELECT amountCents, reversalOfPaymentId FROM customer_opening_balance_payments WHERE id = 'customer-payment'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(12345L, cursor.getLong(0))
                assertTrue(cursor.isNull(1))
            }
            db.query("SELECT amountCents, reversalOfPaymentId FROM supplier_opening_balance_payments WHERE id = 'supplier-payment'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(6789L, cursor.getLong(0))
                assertTrue(cursor.isNull(1))
            }

            db.execSQL("INSERT INTO customer_opening_balance_payments(id, amountCents, paidAt, note, externalReference, reversalOfPaymentId) VALUES('customer-null-2', 10, '2026-01-02', '', NULL, NULL)")
            db.execSQL("INSERT INTO supplier_opening_balance_payments(id, amountCents, paidAt, note, externalReference, reversalOfPaymentId) VALUES('supplier-null-2', 20, '2026-01-02', '', NULL, NULL)")
            db.execSQL("UPDATE customer_opening_balance_payments SET reversalOfPaymentId = 'reversal-customer' WHERE id = 'customer-payment'")
            db.execSQL("UPDATE supplier_opening_balance_payments SET reversalOfPaymentId = 'reversal-supplier' WHERE id = 'supplier-payment'")

            var customerDuplicateRejected = false
            try {
                db.execSQL("INSERT INTO customer_opening_balance_payments(id, amountCents, paidAt, note, externalReference, reversalOfPaymentId) VALUES('customer-duplicate', 1, '2026-01-03', '', NULL, 'reversal-customer')")
            } catch (_: SQLiteConstraintException) {
                customerDuplicateRejected = true
            }
            var supplierDuplicateRejected = false
            try {
                db.execSQL("INSERT INTO supplier_opening_balance_payments(id, amountCents, paidAt, note, externalReference, reversalOfPaymentId) VALUES('supplier-duplicate', 1, '2026-01-03', '', NULL, 'reversal-supplier')")
            } catch (_: SQLiteConstraintException) {
                supplierDuplicateRejected = true
            }
            assertTrue("El índice único de reversión de clientes debe rechazar duplicados.", customerDuplicateRejected)
            assertTrue("El índice único de reversión de proveedores debe rechazar duplicados.", supplierDuplicateRejected)

            db.query("PRAGMA integrity_check").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("ok", cursor.getString(0))
            }
        } finally {
            helper.close()
            context.deleteDatabase(name)
        }
    }

    private fun createV24Database(file: File) {
        file.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            db.execSQL("""
                CREATE TABLE customer_opening_balance_payments (
                    id TEXT NOT NULL PRIMARY KEY,
                    amountCents INTEGER NOT NULL,
                    paidAt TEXT NOT NULL,
                    note TEXT NOT NULL,
                    externalReference TEXT
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE supplier_opening_balance_payments (
                    id TEXT NOT NULL PRIMARY KEY,
                    amountCents INTEGER NOT NULL,
                    paidAt TEXT NOT NULL,
                    note TEXT NOT NULL,
                    externalReference TEXT
                )
            """.trimIndent())
            db.execSQL("INSERT INTO customer_opening_balance_payments VALUES('customer-payment', 12345, '2026-01-01', 'centinela cliente', 'C-24')")
            db.execSQL("INSERT INTO supplier_opening_balance_payments VALUES('supplier-payment', 6789, '2026-01-01', 'centinela proveedor', 'S-24')")
            db.version = 24
        } finally {
            db.close()
        }
    }
}
