package com.gestiopro.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gestiopro.app.data.local.DatabaseTransfer
import com.gestiopro.app.data.local.GestionProDatabase
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTransferSchemaBoundaryInstrumentedTest {

    @Test
    fun rejectsSchemaImmediatelyBelowMinimumWithoutTouchingSourceFile() {
        assertUnsupportedSchemaRejected(23)
    }

    @Test
    fun rejectsSchemaImmediatelyAboveMaximumWithoutTouchingSourceFile() {
        assertUnsupportedSchemaRejected(47)
    }

    @Test
    fun acceptsCompleteCurrentVersionFortySixDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "backup-schema-v46-${java.util.UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GestionProDatabase::class.java, name)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .build()
        val file = context.getDatabasePath(name)
        try {
            database.openHelper.writableDatabase
            database.close()
            assertTrue("La base v46 de Room debe existir.", file.isFile)
            DatabaseTransfer.validate(file)
            val check = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                assertEquals(46, check.version)
                check.rawQuery("PRAGMA table_info(products)", null).use { cursor ->
                    val names = mutableSetOf<String>()
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) if (nameIndex >= 0) names += cursor.getString(nameIndex)
                    assertTrue(names.contains("costCurrencyCode"))
                    assertTrue(names.contains("priceCurrencyCode"))
                }
                check.rawQuery("PRAGMA table_info(period_closings)", null).use { cursor ->
                    val names = mutableSetOf<String>()
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) if (nameIndex >= 0) names += cursor.getString(nameIndex)
                    assertTrue("La base v46 debe conservar la moneda verificada de cada cierre.", names.contains("currencyCode"))
                }
                listOf("stock_movements", "production_batches", "production_consumptions").forEach { table ->
                    check.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
                        val names = mutableSetOf<String>()
                        val nameIndex = cursor.getColumnIndex("name")
                        while (cursor.moveToNext()) if (nameIndex >= 0) names += cursor.getString(nameIndex)
                        assertTrue("La base v46 debe conservar costCurrencyCode en $table.", names.contains("costCurrencyCode"))
                    }
                }
                check.rawQuery("PRAGMA table_info(cash_opening_balances)", null).use { cursor ->
                    val names = mutableSetOf<String>()
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) if (nameIndex >= 0) names += cursor.getString(nameIndex)
                    assertTrue("La base v46 debe conservar la moneda de nuevas aperturas de caja.", names.contains("currencyCode"))
                }
                check.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("ok", cursor.getString(0))
                }
            } finally {
                check.close()
            }
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(name)
        }
    }

    @Test
    fun rejectsVersionThirtyNineBackupMissingUniqueBankMovementReversalIndex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "backup-v39-missing-movement-reversal-index-${java.util.UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GestionProDatabase::class.java, name)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .build()
        val file = context.getDatabasePath(name)
        try {
            database.openHelper.writableDatabase
            database.close()
            val damaged = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                damaged.execSQL("DROP INDEX index_bank_account_movements_reversalOfMovementId")
                damaged.version = 39
            } finally {
                damaged.close()
            }
            val failure = runCatching { DatabaseTransfer.validate(file) }.exceptionOrNull()
            assertTrue("Una copia v39 sin el índice único de reversión bancaria debe rechazarse.", failure is IllegalStateException)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(name)
        }
    }

    @Test
    fun rejectsVersionFortySixBackupMissingUniqueClosingCurrencyIndex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "backup-v46-missing-closing-index-${java.util.UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GestionProDatabase::class.java, name)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .build()
        val file = context.getDatabasePath(name)
        try {
            database.openHelper.writableDatabase
            database.close()
            val damaged = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                damaged.execSQL("DROP INDEX index_period_closings_month_currencyCode")
                damaged.version = 46
            } finally {
                damaged.close()
            }
            val failure = runCatching { DatabaseTransfer.validate(file) }.exceptionOrNull()
            assertTrue("Una copia v46 sin el índice único por moneda debe rechazarse.", failure is IllegalStateException)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(name)
        }
    }

    @Test
    fun rejectsVersionFortyOneBackupMissingTransferReversalColumn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "backup-v41-missing-reversal-${java.util.UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GestionProDatabase::class.java, name)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .build()
        val file = context.getDatabasePath(name)
        try {
            database.openHelper.writableDatabase
            database.close()
            val damaged = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                damaged.execSQL("DROP INDEX index_cash_bank_transfers_reversalOfTransferId")
                damaged.execSQL("ALTER TABLE cash_bank_transfers DROP COLUMN reversalOfTransferId")
                damaged.version = 41
            } finally {
                damaged.close()
            }

            val failure = runCatching { DatabaseTransfer.validate(file) }.exceptionOrNull()
            assertTrue("Una copia v41 sin reversalOfTransferId debe rechazarse antes de restaurar.", failure is IllegalStateException)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(name)
        }
    }

    @Test
    fun rejectsVersionFortyOneBackupMissingUniqueReversalIndex() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "backup-v41-missing-reversal-index-${java.util.UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GestionProDatabase::class.java, name)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .build()
        val file = context.getDatabasePath(name)
        try {
            database.openHelper.writableDatabase
            database.close()
            val damaged = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                damaged.execSQL("DROP INDEX index_cash_bank_transfers_reversalOfTransferId")
                damaged.version = 41
            } finally {
                damaged.close()
            }

            val failure = runCatching { DatabaseTransfer.validate(file) }.exceptionOrNull()
            assertTrue("Una copia v41 sin el índice único de reversión debe rechazarse.", failure is IllegalStateException)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(name)
        }
    }

    @Test
    fun rejectsVersionFortyTwoBackupMissingOperationCurrencyColumns() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "backup-v42-missing-currency-${java.util.UUID.randomUUID()}.db"
        val database = Room.databaseBuilder(context, GestionProDatabase::class.java, name)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .build()
        val file = context.getDatabasePath(name)
        try {
            database.openHelper.writableDatabase
            database.close()
            val damaged = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                listOf("sales", "purchases", "expenses", "service_charges", "customers", "suppliers").forEach { table ->
                    damaged.execSQL("ALTER TABLE $table DROP COLUMN currencyCode")
                }
                damaged.version = 42
            } finally {
                damaged.close()
            }

            val failure = runCatching { DatabaseTransfer.validate(file) }.exceptionOrNull()
            assertTrue("Una copia v42 sin currencyCode en sus tablas financieras debe rechazarse.", failure is IllegalStateException)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(name)
        }
    }

    private fun assertUnsupportedSchemaRejected(version: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "unsupported-schema-v$version-${java.util.UUID.randomUUID()}.db")
        val database = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            database.version = version
            database.execSQL("CREATE TABLE boundary_probe(id INTEGER PRIMARY KEY, value TEXT NOT NULL)")
            database.close()

            var failure: IllegalStateException? = null
            try {
                DatabaseTransfer.validate(file)
            } catch (error: IllegalStateException) {
                failure = error
            }
            assertTrue("El esquema v$version debe rechazarse explícitamente.", failure != null)
            assertTrue(
                "El error debe identificar el intervalo admitido.",
                failure!!.message.orEmpty().contains("24 a 46")
            )

            val unchanged = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            try {
                assertEquals("La validación no debe modificar user_version.", version, unchanged.version)
                unchanged.rawQuery("SELECT COUNT(*) FROM boundary_probe", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(0, cursor.getInt(0))
                }
            } finally {
                unchanged.close()
            }
        } finally {
            runCatching { database.close() }
            file.delete()
        }
    }
}
