package com.gestiopro.app.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.gestiopro.app.ProductPhotoSharing
import com.gestiopro.app.BusinessProfile
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Offline encrypted backup of the Room database and private product reference photos.
 * Older database-only backups remain restorable.
 */
object DatabaseTransfer {
    private const val DATABASE_NAME = "gestiopro-local.db"
    private const val MIN_SUPPORTED_SCHEMA_VERSION = 24
    private const val SUPPORTED_SCHEMA_VERSION = 46
    private const val DATABASE_ENTRY = "database/$DATABASE_NAME"
    private const val PROFILE_ENTRY = "business_profile/profile.json"
    private const val MAX_PROFILE_BYTES = 32_768L
    private const val MAX_PHOTO_FILES = 500
    private const val MAX_PHOTO_BYTES = 15_000_000L
    private const val MAX_TOTAL_PHOTO_BYTES = 250_000_000L
    private const val MAX_DATABASE_BYTES = 1_000_000_000L

    /** Uses a dedicated app-private, non-backed-up workspace for plaintext database snapshots. */
    internal fun backupScratchDirectory(context: Context): File {
        val directory = File(context.noBackupFilesDir, "gestiopro-backup-work")
        check(directory.isDirectory || directory.mkdirs()) {
            "Android no pudo preparar el almacenamiento temporal privado del respaldo."
        }
        check(directory.canWrite()) {
            "Android no permite escribir en el almacenamiento temporal del respaldo."
        }
        val probe = File(directory, ".write-test-${UUID.randomUUID()}")
        try {
            check(probe.createNewFile()) {
                "No se pudo crear un archivo temporal en el almacenamiento privado del respaldo."
            }
        } finally {
            probe.delete()
        }
        return directory
    }

    fun export(context: Context, output: OutputStream, passphrase: CharArray) {
        val database = try {
            GestionProDatabase.getInstance(context)
        } catch (error: Exception) {
            passphrase.fill(0.toChar())
            throw error
        }
        try {
            database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
                check(cursor.moveToFirst()) { "No se pudo completar el checkpoint de SQLite." }
                val busy = cursor.getInt(0)
                val logFrames = cursor.getInt(1)
                val checkpointedFrames = cursor.getInt(2)
                check(busy == 0 && (logFrames < 0 || checkpointedFrames >= logFrames)) {
                    "No se pudo consolidar todo el registro de SQLite; inténtalo de nuevo."
                }
            }
        } catch (error: Exception) {
            passphrase.fill(0.toChar())
            throw error
        }
        GestionProDatabase.closeInstance()
        val backupId = UUID.randomUUID()
        var payload: File? = null
        var plaintextSnapshot: File? = null
        var exportFailure: Exception? = null
        try {
            val scratch = backupScratchDirectory(context)
            val payloadFile = File(scratch, "gestiopro-backup-$backupId.zip")
            val snapshotFile = File(scratch, "gestiopro-backup-$backupId.db")
            payload = payloadFile
            plaintextSnapshot = snapshotFile
            DatabaseEncryption.exportPlaintextBackup(context, snapshotFile)
            val source = snapshotFile
            check(source.isFile) { "No se pudo preparar la copia local para el respaldo." }
            validate(source)
            val photos = ProductPhotoSharing.photoFilesForBackup(context)
            check(photos.size <= MAX_PHOTO_FILES) { "Hay demasiadas fotografías para incluir en un solo respaldo." }
            check(photos.sumOf { it.length() } <= MAX_TOTAL_PHOTO_BYTES) {
                "Las fotografías superan el límite total de 250 MB para el respaldo."
            }

            ZipOutputStream(payloadFile.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(DATABASE_ENTRY))
                source.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
                photos.forEach { photo ->
                    zip.putNextEntry(ZipEntry("product_images/${photo.name}"))
                    photo.inputStream().buffered().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry(PROFILE_ENTRY))
                zip.write(BusinessProfile.exportForBackup(context).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            payloadFile.inputStream().buffered().use { BackupEncryption.encrypt(it, output, passphrase) }
        } catch (failure: Exception) {
            exportFailure = failure
            throw failure
        } finally {
            payload?.delete()
            plaintextSnapshot?.delete()
            passphrase.fill(0.toChar())
            try {
                GestionProDatabase.getInstance(context)
            } catch (reopenFailure: Exception) {
                val primaryFailure = exportFailure
                if (primaryFailure != null) {
                    primaryFailure.addSuppressed(reopenFailure)
                } else {
                    throw reopenFailure
                }
            }
        }
    }

    /** Reopens the saved document and verifies the encrypted payload, archive and SQLite database. */
    fun verifyBackup(context: Context, input: InputStream, passphrase: CharArray) {
        val id = UUID.randomUUID()
        var payload: File? = null
        var database: File? = null
        var photos: File? = null
        var profile: File? = null
        try {
            val scratch = backupScratchDirectory(context)
            val payloadFile = File(scratch, "gestiopro-backup-verify-$id.payload")
            val databaseFile = File(scratch, "gestiopro-backup-verify-$id.db")
            val photosDirectory = File(scratch, "gestiopro-backup-verify-$id-photos")
            val profileFile = File(scratch, "gestiopro-backup-verify-$id-profile.json")
            payload = payloadFile
            database = databaseFile
            photos = photosDirectory
            profile = profileFile
            payloadFile.outputStream().buffered().use { output ->
                BackupEncryption.decrypt(input.buffered(), output, passphrase)
            }
            check(payloadFile.isFile && payloadFile.length() > 0L) {
                "El archivo guardado está vacío o incompleto."
            }
            check(photosDirectory.mkdirs() || photosDirectory.isDirectory) {
                "No se pudo preparar la verificación del respaldo guardado."
            }
            extractPayload(payloadFile, databaseFile, photosDirectory, profileFile)
            validate(databaseFile)
            if (profileFile.isFile) {
                BusinessProfile.validateBackup(profileFile.readText(Charsets.UTF_8))
            }
            check(databaseFile.length() > 0L) {
                "El respaldo guardado no contiene una base de datos."
            }
        } finally {
            payload?.delete()
            database?.delete()
            photos?.deleteRecursively()
            profile?.delete()
            passphrase.fill(0.toChar())
        }
    }

    fun restore(context: Context, input: InputStream, passphrase: CharArray) {
        val databaseFile = context.getDatabasePath(DATABASE_NAME)
        val parent = databaseFile.parentFile ?: error("No se encontró el directorio de datos.")
        check(parent.exists() || parent.mkdirs()) { "No se pudo preparar el almacenamiento local." }
        val incoming = File(parent, "$DATABASE_NAME.incoming")
        val encryptedIncoming = File(parent, "$DATABASE_NAME.incoming.encrypted")
        val payload = File(parent, "$DATABASE_NAME.payload")
        val stagedProfile = File(parent, "$DATABASE_NAME.profile.incoming")
        val profileRollback = File(parent, "$DATABASE_NAME.profile.rollback")
        val profileRollbackTemp = File(parent, "$DATABASE_NAME.profile.rollback.tmp")
        val rollback = File(parent, "$DATABASE_NAME.rollback")
        val restoreInProgress = File(parent, "$DATABASE_NAME.restore.in_progress")
        val restoreCommitted = File(parent, "$DATABASE_NAME.restore.committed")
        val restoreCommitTemp = File(parent, "$DATABASE_NAME.restore.committed.tmp")
        val wal = File(parent, "$DATABASE_NAME-wal")
        val shm = File(parent, "$DATABASE_NAME-shm")
        val photoDirectory = File(context.filesDir, "product_images")
        val stagedPhotos = File(context.filesDir, "product_images.incoming")
        val photoRollback = File(context.filesDir, "product_images.rollback")
        var oldDatabaseMoved = false
        var oldPhotosMoved = false
        var newDatabaseInstalled = false
        var newPhotosInstalled = false
        var committed = false

        try {
            check(!restoreInProgress.exists() && !restoreCommitted.exists() && !restoreCommitTemp.exists()) {
                "Hay una restauración anterior pendiente de recuperación. Cierra y vuelve a abrir la aplicación."
            }
            check(!rollback.exists() && !photoRollback.exists() && !profileRollback.exists() && !profileRollbackTemp.exists()) {
                "Hay archivos de recuperación pendientes. No se iniciará otra restauración."
            }
            check(restoreInProgress.createNewFile()) {
                "No se pudo registrar el inicio de la restauración segura."
            }
            java.io.FileOutputStream(restoreInProgress, true).use { it.fd.sync() }
            profileRollbackTemp.writeText(BusinessProfile.exportForBackup(context), Charsets.UTF_8)
            java.io.RandomAccessFile(profileRollbackTemp, "rw").use { it.fd.sync() }
            check(profileRollbackTemp.renameTo(profileRollback)) {
                "No se pudo proteger el perfil actual antes de restaurar."
            }

            payload.outputStream().buffered().use { output ->
                BackupEncryption.decrypt(input.buffered(), output, passphrase)
            }
            stagedPhotos.deleteRecursively()
            check(stagedPhotos.mkdirs() || stagedPhotos.isDirectory) {
                "No se pudo preparar la restauración de fotografías."
            }
            stagedProfile.delete()
            incoming.delete()
            encryptedIncoming.delete()
            val includesPortableAssets = extractPayload(payload, incoming, stagedPhotos, stagedProfile)
            GestionProDatabase.migrateBackupFile(context, incoming.name)
            File(parent, incoming.name + "-wal").delete()
            File(parent, incoming.name + "-shm").delete()
            validate(incoming)
            if (stagedProfile.isFile) {
                // Validate portable profile metadata before touching the live database,
                // photos or current business preferences.
                BusinessProfile.validateBackup(stagedProfile.readText(Charsets.UTF_8))
            }
            val encryptedDatabase = DatabaseEncryption.encryptImportedDatabase(context, incoming)

            // The rollback copy must contain every committed transaction. Room uses WAL;
            // checkpoint it before closing and moving the live database, otherwise a crash
            // after the rename could strand committed rows in a sidecar that recovery deletes.
            checkpointCurrentDatabaseBeforeReplacement(context)
            GestionProDatabase.closeInstance()
            wal.delete()
            shm.delete()
            if (databaseFile.exists()) {
                check(databaseFile.renameTo(rollback)) { "No se pudo proteger la base de datos actual." }
                oldDatabaseMoved = true
            }
            if (includesPortableAssets) {
                if (photoDirectory.exists()) {
                    check(photoDirectory.renameTo(photoRollback)) { "No se pudieron proteger las fotografías actuales." }
                } else {
                    // An empty rollback directory records that no photos existed before this restore.
                    check(photoRollback.mkdirs() || photoRollback.isDirectory) {
                        "No se pudo registrar el estado anterior de las fotografías."
                    }
                }
                oldPhotosMoved = true
            }
            check(encryptedDatabase.renameTo(databaseFile)) {
                "No se pudo instalar la copia restaurada cifrada."
            }
            newDatabaseInstalled = true
            if (includesPortableAssets) {
                check(stagedPhotos.renameTo(photoDirectory)) {
                    "No se pudieron instalar las fotografías restauradas."
                }
                newPhotosInstalled = true
            } else {
                // Legacy database-only backups contain no photo/profile snapshot.
                // Preserve the current photo directory instead of replacing it with an empty one.
                check(stagedPhotos.deleteRecursively() || !stagedPhotos.exists()) {
                    "No se pudo limpiar el directorio temporal de fotografías."
                }
            }
            if (stagedProfile.isFile) {
                BusinessProfile.restoreFromBackup(context, stagedProfile.readText(Charsets.UTF_8))
            }

            check(restoreCommitTemp.createNewFile()) {
                "No se pudo preparar la confirmación segura de la restauración."
            }
            java.io.FileOutputStream(restoreCommitTemp, true).use { it.fd.sync() }
            check(restoreCommitTemp.renameTo(restoreCommitted)) {
                "No se pudo confirmar de forma segura la restauración."
            }
            committed = true

            // Once the durable commit marker exists, startup recovery will finish
            // cleanup without reverting the newly installed database.
            check(!rollback.exists() || rollback.delete()) {
                "La restauración quedó instalada; falta limpiar la base anterior."
            }
            check(!photoRollback.exists() || photoRollback.deleteRecursively()) {
                "La restauración quedó instalada; faltan limpiar las fotografías anteriores."
            }
            check(!profileRollback.exists() || profileRollback.delete()) {
                "La restauración quedó instalada; falta limpiar el perfil anterior."
            }
            check(!incoming.exists() || incoming.delete()) {
                "La restauración quedó instalada; falta eliminar la copia temporal sin cifrar."
            }
            check(!encryptedIncoming.exists() || encryptedIncoming.delete()) {
                "La restauración quedó instalada; falta limpiar la copia cifrada temporal."
            }
            stagedProfile.delete()
            check(restoreInProgress.delete()) {
                "La restauración quedó instalada; falta cerrar su registro de recuperación."
            }
            check(restoreCommitted.delete()) {
                "La restauración quedó instalada; falta cerrar su confirmación de recuperación."
            }
        } catch (error: Exception) {
            if (!committed) {
                try {
                    if (newPhotosInstalled) photoDirectory.deleteRecursively()
                    if (oldPhotosMoved && photoRollback.exists()) {
                        check(photoRollback.renameTo(photoDirectory)) {
                            "No se pudieron recuperar las fotografías anteriores."
                        }
                    }
                    if (newDatabaseInstalled) check(databaseFile.delete()) {
                        "No se pudo retirar la base nueva durante la recuperación."
                    }
                    if (oldDatabaseMoved && rollback.exists()) {
                        check(rollback.renameTo(databaseFile)) {
                            "No se pudo recuperar la base de datos anterior."
                        }
                    }
                    if (profileRollback.isFile) {
                        BusinessProfile.restoreFromBackup(context, profileRollback.readText(Charsets.UTF_8))
                        check(profileRollback.delete()) { "No se pudo recuperar el perfil anterior." }
                    }
                    check(restoreInProgress.delete() || !restoreInProgress.exists()) {
                        "La restauración fallida quedó marcada para recuperación al reiniciar."
                    }
                } catch (rollbackFailure: Exception) {
                    error.addSuppressed(rollbackFailure)
                }
            }
            throw error
        } finally {
            payload.delete()
            incoming.delete()
            File(parent, incoming.name + "-wal").delete()
            File(parent, incoming.name + "-shm").delete()
            encryptedIncoming.delete()
            stagedProfile.delete()
            stagedPhotos.deleteRecursively()
            restoreCommitTemp.delete()
            passphrase.fill(0.toChar())
        }
    }

    /**
     * Consolidates committed WAL frames before the live database is moved to rollback.
     * This makes the main database file a complete recovery point even if the process
     * dies between the rename and sidecar cleanup.
     */
    internal fun checkpointCurrentDatabaseBeforeReplacement(context: Context) {
        val database = GestionProDatabase.getInstance(context)
        database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
            check(cursor.moveToFirst()) {
                "No se pudo preparar la base de datos actual antes de restaurar."
            }
            val busy = cursor.getInt(0)
            val logFrames = cursor.getInt(1)
            val checkpointedFrames = cursor.getInt(2)
            check(busy == 0 && (logFrames < 0 || checkpointedFrames >= logFrames)) {
                "No se pudieron guardar todas las transacciones actuales antes de restaurar; no se reemplazaron los datos."
            }
        }
    }

    private fun extractPayload(payload: File, databaseOutput: File, photosOutput: File, profileOutput: File): Boolean {
        val buffered = BufferedInputStream(payload.inputStream())
        buffered.mark(4)
        val prefix = ByteArray(4)
        val count = buffered.read(prefix)
        buffered.reset()
        val isZip = count >= 2 && prefix[0] == 'P'.code.toByte() && prefix[1] == 'K'.code.toByte()
        if (!isZip) {
            // Compatibility with earlier encrypted backups containing only SQLite.
            buffered.use { input ->
                databaseOutput.outputStream().buffered().use { input.copyToBounded(it, MAX_DATABASE_BYTES) }
            }
            return false
        }

        var databaseFound = false
        var hasPortableAssets = false
        var photoCount = 0
        var totalPhotoBytes = 0L
        val seenEntries = mutableSetOf<String>()
        ZipInputStream(buffered).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(!entry.isDirectory) { "El respaldo contiene una entrada de carpeta no permitida." }
                require(seenEntries.add(entry.name)) { "El respaldo contiene archivos duplicados." }
                when {
                    entry.name == DATABASE_ENTRY -> {
                        check(!databaseFound) { "El respaldo contiene más de una base de datos." }
                        zip.copyToBounded(databaseOutput.outputStream().buffered(), MAX_DATABASE_BYTES)
                        databaseFound = true
                    }
                    entry.name == PROFILE_ENTRY -> {
                        hasPortableAssets = true
                        zip.copyToBounded(profileOutput.outputStream().buffered(), MAX_PROFILE_BYTES)
                    }
                    entry.name.startsWith("product_images/") -> {
                        hasPortableAssets = true
                        val filename = entry.name.removePrefix("product_images/")
                        require(filename.matches(Regex("[0-9a-fA-F-]{36}\\.(jpg|png|webp|gif)"))) {
                            "El respaldo contiene una fotografía con nombre no válido."
                        }
                        photoCount++
                        require(photoCount <= MAX_PHOTO_FILES) { "El respaldo contiene demasiadas fotografías." }
                        val destination = File(photosOutput, filename)
                        val written = zip.copyToBounded(destination.outputStream().buffered(), MAX_PHOTO_BYTES)
                        totalPhotoBytes += written
                        require(totalPhotoBytes <= MAX_TOTAL_PHOTO_BYTES) {
                            "Las fotografías del respaldo superan el límite permitido."
                        }
                    }
                    else -> throw IllegalArgumentException("El respaldo contiene un archivo no reconocido.")
                }
                zip.closeEntry()
            }
        }
        check(databaseFound && databaseOutput.isFile && databaseOutput.length() > 0L) {
            "El respaldo no contiene una base de datos válida."
        }
        return hasPortableAssets
    }

    private fun InputStream.copyToBounded(output: OutputStream, maxBytes: Long): Long {
        var total = 0L
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        try {
            output.use { destination ->
                while (true) {
                    val count = read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    total += count
                    require(total <= maxBytes) { "Un archivo del respaldo supera el tamaño permitido." }
                    destination.write(buffer, 0, count)
                }
            }
        } finally {
            buffer.fill(0)
        }
        return total
    }

    internal fun validate(file: File) {
        check(file.isFile && file.length() > 0L) { "El archivo de respaldo está vacío." }
        val database = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            database.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok") {
                    "La copia no superó la comprobación de integridad."
                }
            }
            val backupSchemaVersion = database.rawQuery("PRAGMA user_version", null).use { cursor ->
                check(cursor.moveToFirst()) { "No se pudo leer la versión interna del respaldo." }
                cursor.getInt(0)
            }
            check(backupSchemaVersion in MIN_SUPPORTED_SCHEMA_VERSION..SUPPORTED_SCHEMA_VERSION) {
                "La copia usa un esquema $backupSchemaVersion no compatible. Esta versión admite esquemas " +
                    "$MIN_SUPPORTED_SCHEMA_VERSION a $SUPPORTED_SCHEMA_VERSION."
            }
            val requiredTables = mutableSetOf(
                "customers", "products", "sales", "sale_lines", "payments",
                "suppliers", "purchases", "purchase_lines", "supplier_payments",
                "customer_opening_balance_payments", "supplier_opening_balance_payments",
                "stock_movements", "sales_returns", "sale_return_lines",
                "purchase_returns", "purchase_return_lines", "period_closings", "expenses",
                "cash_opening_balances", "bank_opening_balances",
                "production_batches", "production_consumptions"
            )
            if (backupSchemaVersion >= 28) requiredTables += "product_barcodes"
            if (backupSchemaVersion >= 29) {
                requiredTables += setOf(
                    "services", "appointments", "business_notes", "module_feature_settings"
                )
            }
            if (backupSchemaVersion >= 30) requiredTables += "service_categories"
            if (backupSchemaVersion >= 31) requiredTables += setOf("service_charges", "service_payments")
            if (backupSchemaVersion >= 32) requiredTables += "sale_service_lines"
            if (backupSchemaVersion >= 36) requiredTables += "opening_balance_adjustments"
            if (backupSchemaVersion >= 37) requiredTables += "cash_bank_transfers"
            if (backupSchemaVersion >= 38) requiredTables += setOf("bank_accounts", "bank_account_opening_balances")
            if (backupSchemaVersion >= 39) requiredTables += "bank_account_movements"
            if (backupSchemaVersion >= 39) {
                val reversalMovementIndexIsUnique = database.rawQuery(
                    "PRAGMA index_list(bank_account_movements)", null
                ).use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    val uniqueIndex = cursor.getColumnIndex("unique")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && uniqueIndex >= 0 &&
                            cursor.getString(nameIndex) == "index_bank_account_movements_reversalOfMovementId" &&
                            cursor.getInt(uniqueIndex) == 1
                        ) found = true
                    }
                    found
                }
                check(reversalMovementIndexIsUnique) {
                    "La copia v39 no conserva el índice único de reversión de movimientos bancarios."
                }
            }
            if (backupSchemaVersion >= 41) {
                val transferColumns = mutableSetOf<String>()
                database.rawQuery("PRAGMA table_info(cash_bank_transfers)", null).use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) if (nameIndex >= 0) transferColumns += cursor.getString(nameIndex)
                }
                check("reversalOfTransferId" in transferColumns) {
                    "La copia v41 no conserva el vínculo de reversión de transferencias bancarias."
                }
                val reversalIndexIsUnique = database.rawQuery(
                    "PRAGMA index_list(cash_bank_transfers)", null
                ).use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    val uniqueIndex = cursor.getColumnIndex("unique")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && uniqueIndex >= 0 &&
                            cursor.getString(nameIndex) == "index_cash_bank_transfers_reversalOfTransferId" &&
                            cursor.getInt(uniqueIndex) == 1
                        ) found = true
                    }
                    found
                }
                check(reversalIndexIsUnique) {
                    "La copia v41 no conserva el índice único de reversión bancaria."
                }
            }
            if (backupSchemaVersion >= 42) {
                val currencyTables = setOf(
                    "sales", "purchases", "expenses", "service_charges", "customers", "suppliers"
                )
                currencyTables.forEach { table ->
                    val columns = mutableSetOf<String>()
                    database.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        while (cursor.moveToNext()) if (nameIndex >= 0) columns += cursor.getString(nameIndex)
                    }
                    check("currencyCode" in columns) {
                        "La copia v42 no conserva la moneda de las operaciones en $table."
                    }
                }
            }
            if (backupSchemaVersion >= 43) {
                val requiredProductCurrencyColumns = setOf("costCurrencyCode", "priceCurrencyCode")
                val productColumns = mutableSetOf<String>()
                database.rawQuery("PRAGMA table_info(products)", null).use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) if (nameIndex >= 0) productColumns += cursor.getString(nameIndex)
                }
                check(productColumns.containsAll(requiredProductCurrencyColumns)) {
                    "La copia no conserva las monedas independientes de costo y precio de productos."
                }
            }
            if (backupSchemaVersion >= 44) {
                val closingColumns = mutableSetOf<String>()
                database.rawQuery("PRAGMA table_info(period_closings)", null).use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    while (cursor.moveToNext()) if (nameIndex >= 0) closingColumns += cursor.getString(nameIndex)
                }
                check("currencyCode" in closingColumns) {
                    "La copia v44 no conserva la moneda verificada de los cierres mensuales."
                }
            }
            if (backupSchemaVersion >= 46) {
                val closingCurrencyIndexIsUnique = database.rawQuery(
                    "PRAGMA index_list(period_closings)", null
                ).use { cursor ->
                    val nameIndex = cursor.getColumnIndex("name")
                    val uniqueIndex = cursor.getColumnIndex("unique")
                    var found = false
                    while (cursor.moveToNext()) {
                        if (nameIndex >= 0 && uniqueIndex >= 0 &&
                            cursor.getString(nameIndex) == "index_period_closings_month_currencyCode" &&
                            cursor.getInt(uniqueIndex) == 1
                        ) found = true
                    }
                    found
                }
                check(closingCurrencyIndexIsUnique) {
                    "La copia v46 no conserva el índice único de cierres por moneda."
                }
            }
            if (backupSchemaVersion >= 45) {
                val requiredCostCurrencyColumns = mapOf(
                    "stock_movements" to "costCurrencyCode",
                    "production_batches" to "costCurrencyCode",
                    "production_consumptions" to "costCurrencyCode"
                )
                requiredCostCurrencyColumns.forEach { (table, column) ->
                    val columns = mutableSetOf<String>()
                    database.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
                        val nameIndex = cursor.getColumnIndex("name")
                        while (cursor.moveToNext()) if (nameIndex >= 0) columns += cursor.getString(nameIndex)
                    }
                    check(column in columns) {
                        "La copia v45 no conserva la moneda histórica del costo en $table."
                    }
                }
            }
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
                "customers" to setOf("active", "openingBalanceCents", "openingBalanceAt"),
                "suppliers" to setOf("active", "openingBalanceCents", "openingBalanceAt"),
                "customer_opening_balance_payments" to setOf("customerId", "amountCents", "paidAt", "paymentMethod"),
                "supplier_opening_balance_payments" to setOf("supplierId", "amountCents", "paidAt", "paymentMethod"),
                "bank_opening_balances" to setOf("businessDate", "amountCents", "note", "createdAt"),
                "expenses" to setOf("voidedAt", "voidReason"),
                "sales_returns" to setOf("paymentMethod"),
                "purchase_returns" to setOf("paymentMethod"),
                "cash_opening_balances" to setOf("businessDate", "amountCents", "note", "createdAt"),
                "products" to setOf("active", "leadTimeDays", "safetyStockDays", "description", "supplierId"),
                "production_batches" to setOf("additionalCostCents")
            )
            val schemaSpecificColumns =
                (if (backupSchemaVersion >= 25) {
                    mapOf(
                        "customer_opening_balance_payments" to setOf("reversalOfPaymentId"),
                        "supplier_opening_balance_payments" to setOf("reversalOfPaymentId")
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 30) {
                    mapOf("services" to setOf("categoryId"))
                } else emptyMap()) +
                (if (backupSchemaVersion >= 31) {
                    mapOf(
                        "service_charges" to setOf("appointmentId", "serviceId", "customerId", "description", "performedAt", "amountCents", "costCents", "status", "createdAt", "updatedAt"),
                        "service_payments" to setOf("chargeId", "amountCents", "paymentMethod", "paidAt", "note", "externalReference", "reversedAt", "reversalReason")
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 32) {
                    mapOf(
                        "sale_service_lines" to setOf("saleId", "serviceId", "description", "quantityMilliUnits", "unitPriceCents", "lineTotalCents", "unitCostCents", "legacyChargeId")
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 34) {
                    mapOf(
                        "sales_returns" to setOf("refundStatus", "refundCompletedAt"),
                        "purchase_returns" to setOf("refundStatus", "refundCompletedAt")
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 35) {
                    mapOf("module_feature_settings" to setOf("agendaMode"))
                } else emptyMap()) +
                (if (backupSchemaVersion >= 36) {
                    mapOf(
                        "opening_balance_adjustments" to setOf(
                            "accountType", "accountId", "previousAmountCents", "newAmountCents",
                            "previousBusinessDate", "newBusinessDate", "reason", "changedAt"
                        )
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 37) {
                    mapOf(
                        "cash_bank_transfers" to setOf(
                            "id", "direction", "amountCents", "occurredAt", "note", "createdAt"
                        )
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 38) {
                    mapOf(
                        "bank_accounts" to setOf("id", "bankName", "accountName", "currency", "active", "createdAt", "updatedAt"),
                        "bank_account_opening_balances" to setOf("id", "bankAccountId", "businessDate", "amountCents", "note", "createdAt"),
                        "cash_bank_transfers" to setOf("id", "direction", "amountCents", "occurredAt", "note", "createdAt", "sourceBankAccountId", "destinationBankAccountId")
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 39) {
                    mapOf(
                        "bank_account_movements" to setOf(
                            "id", "bankAccountId", "movementType", "referenceType", "referenceId",
                            "amountCents", "occurredAt", "createdAt", "reversalOfMovementId"
                        )
                    )
                } else emptyMap()) +
                (if (backupSchemaVersion >= 40) {
                    mapOf("bank_accounts" to setOf("accountNumber", "accountType"))
                } else emptyMap()) +
                (if (backupSchemaVersion >= 46) {
                    mapOf("cash_opening_balances" to setOf("currencyCode"))
                } else emptyMap())
            val allRequiredColumns = requiredColumns + schemaSpecificColumns
            allRequiredColumns.forEach { (table, columns) ->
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
