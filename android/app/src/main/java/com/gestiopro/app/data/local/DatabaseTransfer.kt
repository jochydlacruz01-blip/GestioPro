package com.gestiopro.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Offline database backup/restore.
 * Older backups are migrated with Room, then validated against the current schema and integrity checks.
 */
object DatabaseTransfer {
    private const val DATABASE_NAME = "gestiopro-local.db"
    private const val SUPPORTED_SCHEMA_VERSION = 12

    fun export(context: Context, output: OutputStream, passphrase: CharArray) {
        val database = GestionProDatabase.getInstance(context)
        database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
            check(cursor.moveToFirst()) { "No se pudo completar el checkpoint de SQLite." }
            val busy = cursor.getInt(0)
            val logFrames = cursor.getInt(1)
            val checkpointedFrames = cursor.getInt(2)
            check(busy == 0 && (logFrames < 0 || checkpointedFrames >= logFrames)) {
                "No se pudo consolidar todo el registro de SQLite; inténtalo de nuevo."
            }
        }
        GestionProDatabase.closeInstance()
        try {
            val source = context.getDatabasePath(DATABASE_NAME)
            check(source.isFile) { "No se encontró la base de datos local." }
            source.inputStream().buffered().use { input -> BackupEncryption.encrypt(input, output, passphrase) }
        } finally {
            GestionProDatabase.getInstance(context)
        }
    }

    fun restore(context: Context, input: InputStream, passphrase: CharArray) {
        val databaseFile = context.getDatabasePath(DATABASE_NAME)
        val parent = databaseFile.parentFile ?: error("No se encontró el directorio de datos.")
        check(parent.exists() || parent.mkdirs()) { "No se pudo preparar el almacenamiento local." }
        val incoming = File(parent, "$DATABASE_NAME.incoming")
        val rollback = File(parent, "$DATABASE_NAME.rollback")
        val wal = File(parent, "$DATABASE_NAME-wal")
        val shm = File(parent, "$DATABASE_NAME-shm")

        try {
            incoming.outputStream().buffered().use { output -> BackupEncryption.decrypt(input.buffered(), output, passphrase) }
            GestionProDatabase.migrateBackupFile(context, incoming.name)
            File(parent, incoming.name + "-wal").delete()
            File(parent, incoming.name + "-shm").delete()
            validate(incoming)
            GestionProDatabase.closeInstance()
            wal.delete()
            shm.delete()
            rollback.delete()
            if (databaseFile.exists()) {
                check(databaseFile.renameTo(rollback)) { "No se pudo proteger la base de datos actual." }
            }
            try {
                check(incoming.renameTo(databaseFile)) { "No se pudo instalar la copia restaurada." }
                rollback.delete()
            } catch (error: Exception) {
                databaseFile.delete()
                if (rollback.exists()) rollback.renameTo(databaseFile)
                throw error
            }
        } finally {
            incoming.delete()
        }
    }

    private fun validate(file: File) {
        check(file.isFile && file.length() > 0L) { "El archivo de respaldo está vacío." }
        val database = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            database.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok") {
                    "La copia no superó la comprobación de integridad."
                }
            }
            database.rawQuery("PRAGMA user_version", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getInt(0) == SUPPORTED_SCHEMA_VERSION) {
                    "La copia no corresponde a esta versión de GestiónPro."
                }
            }
            val requiredTables = setOf(
                "customers", "products", "sales", "sale_lines", "payments",
                "suppliers", "purchases", "purchase_lines", "supplier_payments",
                "stock_movements", "sales_returns", "sale_return_lines",
                "period_closings", "expenses"
            )
            val foundTables = mutableSetOf<String>()
            database.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
                while (cursor.moveToNext()) foundTables += cursor.getString(0)
            }
            check(foundTables.containsAll(requiredTables)) {
                "La copia no contiene todas las tablas necesarias de GestiónPro."
            }
            val requiredColumns = mapOf(
                "sale_lines" to setOf("costSnapshotKnown", "unitCostCents"),
                "period_closings" to setOf("profitReliable", "grossProfitCents", "expensesTotalCents", "netCashFlowCents", "refundsTotalCents"),
                "customers" to setOf("active"),
                "suppliers" to setOf("active"),
                "expenses" to setOf("voidedAt", "voidReason"),
                "products" to setOf("active", "leadTimeDays", "safetyStockDays", "description")
            )
            requiredColumns.forEach { (table, columns) ->
                val foundColumns = mutableSetOf<String>()
                database.rawQuery("PRAGMA table_info(" + table + ")", null).use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) foundColumns += cursor.getString(nameIndex)
                }
                check(foundColumns.containsAll(columns)) {
                    "La copia tiene una estructura incompleta en $table."
                }
            }
            database.rawQuery("PRAGMA foreign_key_check", null).use { cursor ->
                check(!cursor.moveToFirst()) { "La copia contiene relaciones de datos inválidas." }
            }
        } finally {
            database.close()
        }
    }
}
