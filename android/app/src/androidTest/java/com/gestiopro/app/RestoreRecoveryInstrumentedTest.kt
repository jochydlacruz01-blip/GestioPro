package com.gestiopro.app

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class RestoreRecoveryInstrumentedTest {
    private val context by lazy {
        IsolatedRestoreContext(
            InstrumentationRegistry.getInstrumentation().targetContext.createDeviceProtectedStorageContext()
        )
    }
    private lateinit var databaseDirectory: File
    private lateinit var database: File
    private lateinit var incoming: File
    private lateinit var databaseRollback: File
    private lateinit var photos: File
    private lateinit var stagedPhotos: File
    private lateinit var photoRollback: File
    private lateinit var restorePayload: File

    @Before
    fun setUp() {
        database = context.getDatabasePath("gestiopro-local.db")
        databaseDirectory = requireNotNull(database.parentFile)
        databaseDirectory.mkdirs()
        incoming = File(databaseDirectory, "gestiopro-local.db.incoming")
        databaseRollback = File(databaseDirectory, "gestiopro-local.db.rollback")
        photos = File(context.filesDir, "product_images")
        stagedPhotos = File(context.filesDir, "product_images.incoming")
        photoRollback = File(context.filesDir, "product_images.rollback")
        restorePayload = File(databaseDirectory, "gestiopro-local.db.payload")
        clean()
    }

    @After
    fun tearDown() {
        clean()
        context.cleanup()
    }

    @Test
    fun interruptedBeforeDatabaseInstallRestoresPreviousDatabaseAndPhotos() {
        databaseRollback.writeText("previous-database")
        incoming.writeText("incoming-database")
        photoRollback.mkdirs()
        File(photoRollback, "previous.jpg").writeText("previous-photo")
        stagedPhotos.mkdirs()
        File(stagedPhotos, "incoming.jpg").writeText("incoming-photo")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertTrue(database.isFile)
        assertEquals("previous-database", database.readText())
        assertFalse(databaseRollback.exists())
        assertFalse(incoming.exists())
        assertTrue(File(photos, "previous.jpg").isFile)
        assertFalse(File(photos, "incoming.jpg").exists())
        assertFalse(stagedPhotos.exists())
    }

    @Test
    fun interruptedAfterDatabaseInstallCompletesCommittedRestore() {
        database.writeText("restored-database")
        databaseRollback.writeText("previous-database")
        stagedPhotos.mkdirs()
        File(stagedPhotos, "restored.jpg").writeText("restored-photo")
        photoRollback.mkdirs()
        File(photoRollback, "previous.jpg").writeText("previous-photo")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertEquals("restored-database", database.readText())
        assertFalse(databaseRollback.exists())
        assertTrue(File(photos, "restored.jpg").isFile)
        assertFalse(File(photos, "previous.jpg").exists())
        assertFalse(stagedPhotos.exists())
        assertFalse(photoRollback.exists())
    }

    @Test
    fun journalWithoutCommitRollsBackDatabaseAndPhotoSwap() {
        val restoreInProgress = File(databaseDirectory, "gestiopro-local.db.restore.in_progress")
        database.writeText("partially-restored-database")
        databaseRollback.writeText("previous-database")
        photos.mkdirs()
        File(photos, "restored.jpg").writeText("restored-photo")
        photoRollback.mkdirs()
        File(photoRollback, "previous.jpg").writeText("previous-photo")
        stagedPhotos.mkdirs()
        File(stagedPhotos, "staged.jpg").writeText("staged-photo")
        restoreInProgress.writeText("in-progress")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertEquals("previous-database", database.readText())
        assertTrue(File(photos, "previous.jpg").isFile)
        assertFalse(File(photos, "restored.jpg").exists())
        assertFalse(databaseRollback.exists())
        assertFalse(photoRollback.exists())
        assertFalse(restoreInProgress.exists())
        assertFalse(stagedPhotos.exists())
    }

    @Test
    fun interruptedLegacyDatabaseOnlyRestoreKeepsExistingProductPhotos() {
        val restoreInProgress = File(databaseDirectory, "gestiopro-local.db.restore.in_progress")
        database.writeText("partially-restored-database")
        databaseRollback.writeText("previous-database")
        photos.mkdirs()
        val existingPhoto = File(photos, "existing-photo.jpg").apply { writeText("keep-existing-photo") }
        restoreInProgress.writeText("in-progress")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertEquals("previous-database", database.readText())
        assertEquals("keep-existing-photo", existingPhoto.readText())
        assertFalse(photoRollback.exists())
        assertFalse(restoreInProgress.exists())
    }

    @Test
    fun durableCommitMarkerCompletesRestoreAndKeepsNewDatabase() {
        val restoreCommitted = File(databaseDirectory, "gestiopro-local.db.restore.committed")
        database.writeText("restored-database")
        databaseRollback.writeText("previous-database")
        stagedPhotos.mkdirs()
        File(stagedPhotos, "restored.jpg").writeText("restored-photo")
        photoRollback.mkdirs()
        File(photoRollback, "previous.jpg").writeText("previous-photo")
        restoreCommitted.writeText("committed")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertEquals("restored-database", database.readText())
        assertTrue(File(photos, "restored.jpg").isFile)
        assertFalse(File(photos, "previous.jpg").exists())
        assertFalse(databaseRollback.exists())
        assertFalse(photoRollback.exists())
        assertFalse(restoreCommitted.exists())
    }

    @Test
    fun recoveryDeletesAbandonedPlaintextRestorePayload() {
        restorePayload.writeText("unencrypted-backup-payload")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertFalse(restorePayload.exists())
    }

    @Test
    fun backupScratchWorkspaceIsCreatedInPrivateNoBackupStorageAndWritable() {
        val workspace = com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context)
        assertTrue(workspace.isDirectory)
        assertTrue(workspace.canonicalPath.startsWith(context.noBackupFilesDir.canonicalPath))
        val probe = File(workspace, "instrumented-write-probe-${java.util.UUID.randomUUID()}")
        try {
            assertTrue(probe.createNewFile())
            assertTrue(probe.isFile)
            assertEquals(0L, probe.length())
        } finally {
            probe.delete()
        }
    }

    @Test
    fun wrongBackupPinAndInvalidPayloadNeverReplaceExistingDatabaseOrPhotos() {
        val originalDatabase = context.getDatabasePath("gestiopro-local.db")
        originalDatabase.parentFile?.mkdirs()
        originalDatabase.writeText("original-database-sentinel")
        val originalPhotos = File(context.filesDir, "product_images").apply { mkdirs() }
        val originalPhoto = File(originalPhotos, "original.jpg").apply { writeText("original-photo-sentinel") }

        val encrypted = java.io.ByteArrayOutputStream()
        com.gestiopro.app.data.local.BackupEncryption.encrypt(
            java.io.ByteArrayInputStream("not-a-sqlite-database".toByteArray(Charsets.UTF_8)),
            encrypted,
            "123456".toCharArray()
        )
        val payload = encrypted.toByteArray()

        val verification = runCatching {
            com.gestiopro.app.data.local.DatabaseTransfer.verifyBackup(
                context,
                java.io.ByteArrayInputStream(payload),
                "654321".toCharArray()
            )
        }
        assertTrue("La verificación debe rechazar un PIN incorrecto.", verification.isFailure)

        val authenticatedInvalidVerification = runCatching {
            com.gestiopro.app.data.local.DatabaseTransfer.verifyBackup(
                context,
                java.io.ByteArrayInputStream(payload),
                "123456".toCharArray()
            )
        }
        assertTrue("La verificación debe rechazar una base SQLite inválida aunque el PIN sea correcto.", authenticatedInvalidVerification.isFailure)

        val wrongPinRestoration = runCatching {
            com.gestiopro.app.data.local.DatabaseTransfer.restore(
                context,
                java.io.ByteArrayInputStream(payload),
                "654321".toCharArray()
            )
        }
        assertTrue("La restauración debe rechazar un PIN incorrecto.", wrongPinRestoration.isFailure)

        val invalidDatabaseRestoration = runCatching {
            com.gestiopro.app.data.local.DatabaseTransfer.restore(
                context,
                java.io.ByteArrayInputStream(payload),
                "123456".toCharArray()
            )
        }
        assertTrue("La restauración debe rechazar una base SQLite inválida antes de sustituir la actual.", invalidDatabaseRestoration.isFailure)
        assertEquals("original-database-sentinel", originalDatabase.readText())
        assertEquals("original-photo-sentinel", originalPhoto.readText())
        assertFalse(File(originalDatabase.parentFile, "gestiopro-local.db.restore.in_progress").exists())
        assertFalse(File(originalDatabase.parentFile, "gestiopro-local.db.rollback").exists())
        assertFalse(File(context.filesDir, "product_images.rollback").exists())
    }

    @Test
    fun recoveryDeletesAbandonedPlaintextBackupSnapshotAndArchive() {
        val backupId = java.util.UUID.randomUUID().toString()
        val plaintextSnapshot = File(context.cacheDir, "gestiopro-backup-$backupId.db")
        val plaintextArchive = File(context.cacheDir, "gestiopro-backup-$backupId.zip")
        plaintextSnapshot.writeText("unencrypted-database-snapshot")
        plaintextArchive.writeText("unencrypted-database-and-photos")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertFalse(plaintextSnapshot.exists())
        assertFalse(plaintextArchive.exists())
    }

    @Test
    fun recoveryRemovesAbandonedPlaintextBackupWorkspaceButPreservesUnrelatedFiles() {
        val workspace = File(context.noBackupFilesDir, "gestiopro-backup-work").apply { mkdirs() }
        val abandonedDatabase = File(workspace, "gestiopro-backup-123e4567-e89b-12d3-a456-426614174000.db")
        val abandonedArchive = File(workspace, "gestiopro-backup-123e4567-e89b-12d3-a456-426614174000.zip")
        val abandonedVerification = File(workspace, "gestiopro-backup-verify-123e4567-e89b-12d3-a456-426614174000.payload")
        val abandonedPhotos = File(workspace, "gestiopro-backup-verify-123e4567-e89b-12d3-a456-426614174000-photos").apply { mkdirs() }
        val unrelated = File(workspace, "user-notes.txt")
        abandonedDatabase.writeText("plaintext-database")
        abandonedArchive.writeText("plaintext-archive")
        abandonedVerification.writeText("verification-payload")
        File(abandonedPhotos, "photo.jpg").writeText("photo")
        unrelated.writeText("preserve")

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertFalse(abandonedDatabase.exists())
        assertFalse(abandonedArchive.exists())
        assertFalse(abandonedVerification.exists())
        assertFalse(abandonedPhotos.exists())
        assertTrue(unrelated.isFile)
    }

    @Test
    fun recoveryPreservesUnrelatedCacheFiles() {
        val unrelatedArchive = File(context.cacheDir, "gestiopro-backup-notes.zip")
        val unrelatedDatabase = File(context.cacheDir, "gestiopro-backup-manual.db")
        val nestedDirectory = File(context.cacheDir, "gestiopro-backup-${java.util.UUID.randomUUID()}.zip")
        unrelatedArchive.writeText("user-file")
        unrelatedDatabase.writeText("user-file")
        nestedDirectory.mkdirs()
        File(nestedDirectory, "keep.txt").writeText("user-file")

        try {
            ProductPhotoSharing.recoverInterruptedRestore(context)

            assertTrue(unrelatedArchive.isFile)
            assertTrue(unrelatedDatabase.isFile)
            assertTrue(File(nestedDirectory, "keep.txt").isFile)
        } finally {
            unrelatedArchive.delete()
            unrelatedDatabase.delete()
            nestedDirectory.deleteRecursively()
        }
    }

    @Test
    fun encryptedDatabaseBackupExportCreatesReadableVerifiedSqliteSnapshot() {
        val databaseFile = context.getDatabasePath("gestiopro-local.db")
        databaseFile.parentFile?.mkdirs()
        val backupWorkspace =
            com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context)
        val snapshot = File(
            backupWorkspace,
            "gestiopro-backup-export-${java.util.UUID.randomUUID()}.db"
        )
        assertTrue(
            "El snapshot debe crearse en el mismo espacio privado usado por los respaldos.",
            snapshot.canonicalPath.startsWith(backupWorkspace.canonicalPath + File.separator)
        )
        val passphrase = com.gestiopro.app.data.local.DatabaseEncryption.prepare(
            context,
            "gestiopro-local.db"
        )
        try {
            val encrypted = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                databaseFile.absolutePath,
                passphrase,
                null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE or
                    net.zetetic.database.sqlcipher.SQLiteDatabase.CREATE_IF_NECESSARY,
                null,
                null
            )
            try {
                encrypted.execSQL("CREATE TABLE backup_probe (value TEXT NOT NULL)")
                encrypted.execSQL("INSERT INTO backup_probe(value) VALUES ('isolated-export-ok')")
                encrypted.execSQL("PRAGMA user_version = 19")
                encrypted.execSQL("PRAGMA application_id = 1196707655")
                encrypted.rawQuery("PRAGMA journal_mode=WAL", null).use { cursor ->
                    check(cursor.moveToFirst())
                }
            } finally {
                encrypted.close()
            }

            com.gestiopro.app.data.local.DatabaseEncryption.exportPlaintextBackup(
                context,
                snapshot
            )

            assertTrue("El snapshot portable debe existir.", snapshot.isFile)
            assertTrue("El snapshot portable no debe estar vacío.", snapshot.length() > 0L)
            val sourceAfterExport = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                databaseFile.absolutePath,
                passphrase,
                null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY,
                null,
                null
            )
            try {
                sourceAfterExport.rawQuery("PRAGMA journal_mode", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("wal", cursor.getString(0).lowercase())
                }
            } finally {
                sourceAfterExport.close()
            }
            val plain = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshot.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            )
            try {
                plain.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("ok", cursor.getString(0))
                }
                plain.rawQuery("PRAGMA user_version", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(19, cursor.getInt(0))
                }
                plain.rawQuery("PRAGMA application_id", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(1196707655, cursor.getInt(0))
                }
                plain.rawQuery("SELECT value FROM backup_probe", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("isolated-export-ok", cursor.getString(0))
                }
            } finally {
                plain.close()
            }
        } finally {
            passphrase.fill(0)
            snapshot.delete()
            databaseFile.delete()
            File(databaseFile.path + "-wal").delete()
            File(databaseFile.path + "-shm").delete()
            context.getSharedPreferences("database_encryption", Context.MODE_PRIVATE)
                .edit().clear().commit()
        }
    }

    @Test
    fun fullBackupVerificationAndRestoreRoundTripsDatabaseProfileAndPhotos() = runBlocking {
        try {
            val database = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            val dao = database.gestionProDao()
            val createdAt = java.time.LocalDateTime.now().toString()
            dao.insertCustomer(
                com.gestiopro.app.data.local.CustomerEntity(
                    id = "backup-original",
                    name = "Cliente guardado",
                    createdAt = createdAt,
                    currencyCode = "DOP"
                )
            )
            val bankAccount = com.gestiopro.app.data.local.BankAccountEntity(
                id = "backup-bank-account",
                bankName = "Banco de respaldo",
                accountName = "Cuenta de prueba",
                accountNumber = "BACKUP123456",
                accountType = "Corriente",
                currency = "DOP",
                active = true,
                createdAt = createdAt,
                updatedAt = createdAt
            )
            dao.createBankAccount(bankAccount)
            val usdBankAccount = com.gestiopro.app.data.local.BankAccountEntity(
                id = "backup-usd-bank-account",
                bankName = "Banco USD de respaldo",
                accountName = "Cuenta dólares",
                accountNumber = "USD12345678",
                accountType = "Ahorro",
                currency = "USD",
                active = true,
                createdAt = createdAt,
                updatedAt = createdAt
            )
            dao.createBankAccount(usdBankAccount)

            dao.insertSupplier(com.gestiopro.app.data.local.SupplierEntity(
                id = "backup-supplier",
                name = "Proveedor de respaldo",
                document = null,
                phone = "",
                address = "",
                createdAt = createdAt,
                currencyCode = "DOP"
            ))
            // Snapshot representative commercial, inventory and expense records,
            // including parent-child links and operation currency metadata.
            dao.createProductWithOpeningStock(com.gestiopro.app.data.local.ProductEntity(
                id = "backup-product",
                sku = "BACKUP-001",
                name = "Producto de respaldo",
                costCents = 1_000L,
                priceCents = 2_000L,
                stockMilliUnits = 5_000L,
                updatedAt = createdAt,
                costCurrencyCode = null,
                priceCurrencyCode = null
            ))
            dao.insertProductionBatch(com.gestiopro.app.data.local.ProductionBatchEntity(
                id = "backup-production-batch",
                operationId = "backup-production-operation",
                productId = "backup-product",
                quantityMilliUnits = 2_000L,
                totalCostCents = 2_500L,
                unitCostCents = 1_250L,
                additionalCostCents = 500L,
                mode = "quick",
                notes = "Producción incluida en respaldo",
                createdAt = createdAt
            ))
            dao.insertProductionConsumptions(listOf(com.gestiopro.app.data.local.ProductionConsumptionEntity(
                id = "backup-production-consumption",
                batchId = "backup-production-batch",
                productId = "backup-product",
                quantityMilliUnits = 1_000L,
                unitCostCents = 1_000L,
                totalCostCents = 1_000L,
                costCurrencyCode = null
            )))
            // Keep each known currency on its own product ledger; never model
            // different currencies as successive costs of the same inventory item.
            dao.createProductWithOpeningStock(com.gestiopro.app.data.local.ProductEntity(
                id = "backup-product-dop",
                sku = "BACKUP-DOP",
                name = "Producto de respaldo DOP",
                costCents = 1_500L,
                priceCents = 2_500L,
                stockMilliUnits = 0L,
                updatedAt = createdAt,
                costCurrencyCode = "DOP",
                priceCurrencyCode = "DOP"
            ))
            dao.createProductWithOpeningStock(com.gestiopro.app.data.local.ProductEntity(
                id = "backup-product-usd",
                sku = "BACKUP-USD",
                name = "Producto de respaldo USD",
                costCents = 2_500L,
                priceCents = 4_000L,
                stockMilliUnits = 0L,
                updatedAt = createdAt,
                costCurrencyCode = "USD",
                priceCurrencyCode = "USD"
            ))
            // Verify known production cost currencies survive backup/restore alongside
            // legacy rows whose currency must remain explicitly unknown.
            dao.insertProductionBatch(com.gestiopro.app.data.local.ProductionBatchEntity(
                id = "backup-production-batch-dop",
                operationId = "backup-production-operation-dop",
                productId = "backup-product-dop",
                quantityMilliUnits = 1_000L,
                totalCostCents = 1_500L,
                unitCostCents = 1_500L,
                mode = "quick",
                notes = "Producción DOP",
                createdAt = createdAt,
                costCurrencyCode = "DOP"
            ))
            dao.insertProductionBatch(com.gestiopro.app.data.local.ProductionBatchEntity(
                id = "backup-production-batch-usd",
                operationId = "backup-production-operation-usd",
                productId = "backup-product-usd",
                quantityMilliUnits = 1_000L,
                totalCostCents = 2_500L,
                unitCostCents = 2_500L,
                mode = "quick",
                notes = "Producción USD",
                createdAt = createdAt,
                costCurrencyCode = "USD"
            ))
            dao.insertProductionConsumptions(listOf(
                com.gestiopro.app.data.local.ProductionConsumptionEntity(
                    id = "backup-production-consumption-dop",
                    batchId = "backup-production-batch-dop",
                    productId = "backup-product-dop",
                    quantityMilliUnits = 1_000L,
                    unitCostCents = 1_500L,
                    totalCostCents = 1_500L,
                    costCurrencyCode = "DOP"
                ),
                com.gestiopro.app.data.local.ProductionConsumptionEntity(
                    id = "backup-production-consumption-usd",
                    batchId = "backup-production-batch-usd",
                    productId = "backup-product-usd",
                    quantityMilliUnits = 1_000L,
                    unitCostCents = 2_500L,
                    totalCostCents = 2_500L,
                    costCurrencyCode = "USD"
                )
            ))
            dao.insertStockMovements(listOf(
                com.gestiopro.app.data.local.StockMovementEntity(
                    id = "backup-production-stock-dop",
                    productId = "backup-product-dop",
                    movementType = "COST_ADJUSTMENT",
                    direction = "NONE",
                    quantityMilliUnits = 0L,
                    balanceBeforeMilliUnits = 0L,
                    balanceAfterMilliUnits = 0L,
                    reference = "Producción DOP",
                    sourceId = null,
                    createdAt = createdAt,
                    costBeforeCents = 1_000L,
                    costAfterCents = 1_500L,
                    costCurrencyCode = "DOP"
                ),
                com.gestiopro.app.data.local.StockMovementEntity(
                    id = "backup-production-stock-usd",
                    productId = "backup-product-usd",
                    movementType = "COST_ADJUSTMENT",
                    direction = "NONE",
                    quantityMilliUnits = 0L,
                    balanceBeforeMilliUnits = 0L,
                    balanceAfterMilliUnits = 0L,
                    reference = "Producción USD",
                    sourceId = null,
                    createdAt = createdAt,
                    costBeforeCents = 1_500L,
                    costAfterCents = 2_500L,
                    costCurrencyCode = "USD"
                )
            ))
            dao.insertSale(com.gestiopro.app.data.local.SaleEntity(
                id = "backup-sale",
                customerId = null,
                subtotalCents = 32_000L,
                discountCents = 0L,
                totalCents = 32_000L,
                paidCents = 12_000L,
                balanceCents = 20_000L,
                status = "partial",
                createdAt = createdAt,
                currencyCode = "DOP"
            ))
            dao.insertSaleLines(listOf(com.gestiopro.app.data.local.SaleLineEntity(
                id = "backup-sale-line",
                saleId = "backup-sale",
                productId = "backup-product",
                description = "Producto vendido",
                quantityMilliUnits = 1_000L,
                unitPriceCents = 32_000L,
                lineTotalCents = 32_000L,
                unitCostCents = 1_000L,
                costSnapshotKnown = true
            )))
            dao.insertPayment(com.gestiopro.app.data.local.PaymentEntity(
                id = "backup-sale-payment",
                saleId = "backup-sale",
                amountCents = 12_000L,
                paidAt = createdAt,
                note = "Cobro incluido en respaldo",
                externalReference = "backup-sale-payment-ref",
                paymentMethod = "Efectivo"
            ))
            dao.insertPurchase(com.gestiopro.app.data.local.PurchaseEntity(
                id = "backup-purchase",
                supplierId = "backup-supplier",
                subtotalCents = 18_000L,
                discountCents = 0L,
                totalCents = 18_000L,
                paidCents = 5_000L,
                balanceCents = 13_000L,
                status = "partial",
                createdAt = createdAt,
                currencyCode = "DOP"
            ))
            dao.insertPurchaseLines(listOf(com.gestiopro.app.data.local.PurchaseLineEntity(
                id = "backup-purchase-line",
                purchaseId = "backup-purchase",
                productId = "backup-product",
                description = "Producto comprado",
                quantityMilliUnits = 1_000L,
                unitCostCents = 18_000L,
                lineTotalCents = 18_000L
            )))
            dao.insertSupplierPayment(com.gestiopro.app.data.local.SupplierPaymentEntity(
                id = "backup-purchase-payment",
                purchaseId = "backup-purchase",
                amountCents = 5_000L,
                paidAt = createdAt,
                note = "Pago incluido en respaldo",
                externalReference = "backup-purchase-payment-ref",
                paymentMethod = "Efectivo"
            ))
            dao.insertServiceCharge(com.gestiopro.app.data.local.ServiceChargeEntity(
                id = "backup-service-charge",
                appointmentId = null,
                serviceId = null,
                customerId = null,
                description = "Servicio incluido en respaldo",
                performedAt = createdAt,
                amountCents = 4_500L,
                costCents = null,
                status = "open",
                createdAt = createdAt,
                updatedAt = createdAt,
                currencyCode = "DOP"
            ))
            dao.insertExpense(com.gestiopro.app.data.local.ExpenseEntity(
                id = "backup-expense",
                category = "Operativo",
                description = "Gasto incluido en respaldo",
                amountCents = 2_500L,
                occurredAt = createdAt,
                paymentMethod = "Efectivo",
                note = "Conservar historial",
                createdAt = createdAt,
                currencyCode = "DOP"
            ))
            val backupClosingMonth = java.time.LocalDate.now().minusMonths(1).toString().take(7)
            dao.insertPeriodClosing(com.gestiopro.app.data.local.PeriodClosingEntity(
                id = "backup-period-closing",
                month = backupClosingMonth,
                salesTotalCents = 32_000L,
                collectionsCents = 12_000L,
                receivablesCents = 20_000L,
                purchasesTotalCents = 18_000L,
                supplierPaymentsCents = 5_000L,
                payablesCents = 13_000L,
                grossProfitCents = 15_000L,
                expensesTotalCents = 2_500L,
                netCashFlowCents = 9_500L,
                refundsTotalCents = 1_500L,
                closedAt = createdAt,
                profitReliable = true,
                supplierRefundsCents = 1_000L,
                currencyCode = "DOP"
            ))
            dao.insertSaleReturn(com.gestiopro.app.data.local.SaleReturnEntity(
                id = "backup-sale-return",
                saleId = "backup-sale",
                amountCents = 1_500L,
                settlement = "credit",
                reason = "Devolución de prueba",
                createdAt = createdAt
            ))
            dao.insertSaleReturnLines(listOf(com.gestiopro.app.data.local.SaleReturnLineEntity(
                id = "backup-sale-return-line",
                returnId = "backup-sale-return",
                saleLineId = "backup-sale-line",
                productId = "backup-product",
                quantityMilliUnits = 100L,
                amountCents = 1_500L,
                costCents = 100L,
                condition = "restock"
            )))
            dao.insertPurchaseReturn(com.gestiopro.app.data.local.PurchaseReturnEntity(
                id = "backup-purchase-return",
                purchaseId = "backup-purchase",
                amountCents = 1_000L,
                settlement = "credit",
                reason = "Devolución de proveedor de prueba",
                createdAt = createdAt
            ))
            dao.insertPurchaseReturnLines(listOf(com.gestiopro.app.data.local.PurchaseReturnLineEntity(
                id = "backup-purchase-return-line",
                returnId = "backup-purchase-return",
                purchaseLineId = "backup-purchase-line",
                productId = "backup-product",
                quantityMilliUnits = 100L,
                amountCents = 1_000L
            )))

            val openingDate = java.time.LocalDate.now().minusDays(1).toString()
            dao.recordBankAccountOpeningBalance(
                com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity(
                    id = "backup-bank-opening",
                    bankAccountId = bankAccount.id,
                    businessDate = openingDate,
                    amountCents = 80_000L,
                    note = "Apertura de respaldo",
                    createdAt = createdAt
                )
            )
            dao.recordBankAccountOpeningBalance(
                com.gestiopro.app.data.local.BankAccountOpeningBalanceEntity(
                    id = "backup-usd-bank-opening",
                    bankAccountId = usdBankAccount.id,
                    businessDate = openingDate,
                    amountCents = 125_000L,
                    note = "Apertura USD de respaldo",
                    createdAt = createdAt
                )
            )
            dao.recordBankAccountMovement(
                com.gestiopro.app.data.local.BankAccountMovementEntity(
                    id = "backup-usd-bank-movement",
                    bankAccountId = usdBankAccount.id,
                    movementType = "USD_TEST_CREDIT",
                    referenceType = "USD_TEST",
                    referenceId = "backup-usd-bank-reference",
                    amountCents = 25_000L,
                    occurredAt = createdAt,
                    createdAt = createdAt
                )
            )
            dao.recordBankAccountTransfer(
                com.gestiopro.app.data.local.CashBankTransferEntity(
                    id = "backup-cash-bank-transfer",
                    direction = "CASH_TO_BANK",
                    amountCents = 2_500L,
                    occurredAt = createdAt,
                    note = "Depósito de respaldo",
                    createdAt = createdAt,
                    destinationBankAccountId = bankAccount.id
                ),
                cashCurrency = "DOP"
            )
            val reversal = dao.reverseCashBankTransfer(
                originalTransferId = "backup-cash-bank-transfer",
                reversalId = "backup-cash-bank-transfer-reversal",
                reversedAt = createdAt,
                reason = "Prueba de restauración"
            )
            assertEquals("backup-cash-bank-transfer", reversal.reversalOfTransferId)
            dao.recordBankAccountMovement(
                com.gestiopro.app.data.local.BankAccountMovementEntity(
                    id = "backup-bank-movement",
                    bankAccountId = bankAccount.id,
                    movementType = "SALE_PAYMENT",
                    referenceType = "SALE_PAYMENT",
                    referenceId = "backup-bank-reference",
                    amountCents = 12_500L,
                    occurredAt = createdAt,
                    createdAt = createdAt
                )
            )

            val reportStartInclusive = createdAt.take(10) + "T00:00:00"
            val reportEndExclusive = java.time.LocalDate.parse(createdAt.take(10)).plusDays(1).toString() + "T00:00:00"
            val reportBeforeBackup = dao.periodReport(reportStartInclusive, reportEndExclusive)
            val profitBeforeBackup = dao.periodProfit(reportStartInclusive, reportEndExclusive)
            val bankBalancesBeforeBackup = dao.bankAccountBalancesAt(reportEndExclusive)
                .associate { it.accountId to it.availableCents }

            val photoDirectory = File(context.filesDir, "product_images").apply { mkdirs() }
            val photoName = java.util.UUID.randomUUID().toString() + ".jpg"
            val photo = File(photoDirectory, photoName).apply { writeText("photo-original") }
            BusinessProfile(
                businessName = "Negocio original",
                ownerName = "Propietario original"
            ).save(context)

            val encryptedBackup = java.io.ByteArrayOutputStream()
            com.gestiopro.app.data.local.DatabaseTransfer.export(
                context,
                encryptedBackup,
                "Ab3xY9".toCharArray()
            )
            val backupBytes = encryptedBackup.toByteArray()
            assertTrue("La exportación completa debe producir un archivo cifrado no vacío.", backupBytes.isNotEmpty())

            com.gestiopro.app.data.local.DatabaseTransfer.verifyBackup(
                context,
                java.io.ByteArrayInputStream(backupBytes),
                "Ab3xY9".toCharArray()
            )

            // Mutate inventory and add data after the snapshot, then prove restore
            // returns the entire business graph to the exact saved state.
            dao.adjustStock("backup-product", 1_000L, "Mutación posterior al respaldo", createdAt, "backup-after-adjustment")
            com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
                .gestionProDao().insertCustomer(
                    com.gestiopro.app.data.local.CustomerEntity(
                        id = "backup-after",
                        name = "Cliente posterior",
                        createdAt = java.time.LocalDateTime.now().toString()
                    )
                )
            BusinessProfile(businessName = "Perfil cambiado").save(context)
            photo.writeText("photo-changed")

            com.gestiopro.app.data.local.DatabaseTransfer.restore(
                context,
                java.io.ByteArrayInputStream(backupBytes),
                "Ab3xY9".toCharArray()
            )

            val restored = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            val restoredDao = restored.gestionProDao()
            restored.openHelper.readableDatabase.query("PRAGMA integrity_check").use { cursor ->
                assertTrue("La comprobación de integridad debe devolver una fila.", cursor.moveToFirst())
                assertEquals("La base restaurada debe superar PRAGMA integrity_check.", "ok", cursor.getString(0))
                assertTrue("La comprobación de integridad debe devolver una sola fila.", !cursor.moveToNext())
            }
            restored.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
                assertTrue(
                    "La restauración no debe dejar referencias foráneas huérfanas.",
                    !cursor.moveToFirst()
                )
            }
            val restoredCustomers = restoredDao.allCustomers()
            assertEquals(listOf("backup-original"), restoredCustomers.map { it.id })
            assertEquals(
                "Los informes del período deben conservar exactamente sus consultas derivadas tras restaurar.",
                reportBeforeBackup,
                restoredDao.periodReport(reportStartInclusive, reportEndExclusive)
            )
            assertEquals(
                "La ganancia y su indicador de confiabilidad deben conservarse tras restaurar.",
                profitBeforeBackup,
                restoredDao.periodProfit(reportStartInclusive, reportEndExclusive)
            )
            assertEquals(
                "Los saldos DOP/USD por cuenta deben conservarse tras restaurar.",
                bankBalancesBeforeBackup,
                restoredDao.bankAccountBalancesAt(reportEndExclusive).associate { it.accountId to it.availableCents }
            )
            val restoredProduct = restoredDao.findProduct("backup-product")
            assertEquals(null, restoredProduct?.costCurrencyCode)
            assertEquals(null, restoredProduct?.priceCurrencyCode)
            assertEquals(
                null,
                restoredDao.productionBatchByOperationId("backup-production-operation")?.costCurrencyCode
            )
            assertEquals(
                "DOP",
                restoredDao.productionBatchByOperationId("backup-production-operation-dop")?.costCurrencyCode
            )
            assertEquals(
                "USD",
                restoredDao.productionBatchByOperationId("backup-production-operation-usd")?.costCurrencyCode
            )
            assertEquals(
                listOf(null),
                restoredDao.productionConsumptionsForBatch("backup-production-batch").map { it.costCurrencyCode }
            )
            assertEquals(
                listOf("DOP"),
                restoredDao.productionConsumptionsForBatch("backup-production-batch-dop").map { it.costCurrencyCode }
            )
            assertEquals(
                listOf("USD"),
                restoredDao.productionConsumptionsForBatch("backup-production-batch-usd").map { it.costCurrencyCode }
            )
            assertEquals(
                "DOP",
                restoredDao.findProduct("backup-product-dop")?.costCurrencyCode
            )
            assertEquals(
                "USD",
                restoredDao.findProduct("backup-product-usd")?.costCurrencyCode
            )
            assertEquals(
                null,
                restoredDao.stockMovementsForProduct("backup-product").single {
                    it.movementType == "OPENING_BALANCE"
                }.costCurrencyCode
            )
            assertEquals(
                "DOP",
                restoredDao.stockMovementsForProduct("backup-product-dop").single {
                    it.id == "backup-production-stock-dop"
                }.costCurrencyCode
            )
            assertEquals(
                "USD",
                restoredDao.stockMovementsForProduct("backup-product-usd").single {
                    it.id == "backup-production-stock-usd"
                }.costCurrencyCode
            )
            assertTrue(restoredDao.bankAccountById("backup-bank-account") != null)
            assertEquals("USD", restoredDao.bankAccountById("backup-usd-bank-account")?.currency)
            val restoredUsdOpening = restoredDao.bankAccountOpeningBalances("backup-usd-bank-account")
            assertEquals(1, restoredUsdOpening.size)
            assertEquals(125_000L, restoredUsdOpening.single().amountCents)
            val restoredUsdMovement = restoredDao.bankAccountMovementByReference(
                "USD_TEST", "backup-usd-bank-reference", "USD_TEST_CREDIT"
            )
            assertEquals("backup-usd-bank-account", restoredUsdMovement?.bankAccountId)
            assertEquals(25_000L, restoredUsdMovement?.amountCents)
            val restoredUsdBalance = restoredDao.bankAccountBalancesAt(
                java.time.LocalDate.now().plusDays(1).toString()
            ).single { it.accountId == "backup-usd-bank-account" }
            assertEquals(150_000L, restoredUsdBalance.availableCents)
            val restoredSale = restoredDao.findSale("backup-sale")
            assertEquals(32_000L, restoredSale?.totalCents)
            assertEquals("DOP", restoredSale?.currencyCode)
            assertEquals(1, restoredDao.saleLinesForSale("backup-sale").size)
            assertEquals("backup-product", restoredDao.saleLinesForSale("backup-sale").single().productId)
            assertEquals(1, restoredDao.paymentsForSale("backup-sale").size)
            assertEquals(12_000L, restoredDao.paymentsForSale("backup-sale").single().amountCents)
            assertEquals("backup-sale-payment-ref", restoredDao.paymentsForSale("backup-sale").single().externalReference)
            assertEquals("DOP", restoredDao.allSuppliers().single { it.id == "backup-supplier" }.currencyCode)
            val restoredPurchase = restoredDao.findPurchase("backup-purchase")
            assertEquals("backup-supplier", restoredPurchase?.supplierId)
            assertEquals(18_000L, restoredPurchase?.totalCents)
            assertEquals("DOP", restoredPurchase?.currencyCode)
            assertEquals(1, restoredDao.purchaseLinesForPurchase("backup-purchase").size)
            assertEquals("backup-product", restoredDao.purchaseLinesForPurchase("backup-purchase").single().productId)
            assertEquals(1, restoredDao.supplierPaymentsForPurchase("backup-purchase").size)
            assertEquals(5_000L, restoredDao.supplierPaymentsForPurchase("backup-purchase").single().amountCents)
            assertEquals("backup-purchase-payment-ref", restoredDao.supplierPaymentsForPurchase("backup-purchase").single().externalReference)
            val restoredProduction = restoredDao.productionBatchesPage(100, 0)
                .single { it.id == "backup-production-batch" }
            assertEquals(2_500L, restoredProduction.totalCostCents)
            assertEquals(1, restoredDao.productionConsumptionsForBatch("backup-production-batch").size)
            assertEquals(1_000L, restoredDao.productionConsumptionsForBatch("backup-production-batch").single().totalCostCents)
            val restoredClosing = restoredDao.periodClosingForMonth(backupClosingMonth)
            assertEquals("backup-period-closing", restoredClosing?.id)
            assertEquals(32_000L, restoredClosing?.salesTotalCents)
            assertEquals(2_500L, restoredClosing?.expensesTotalCents)
            val restoredServiceCharge = restoredDao.serviceChargeById("backup-service-charge")
            assertEquals(4_500L, restoredServiceCharge?.amountCents)
            assertEquals("DOP", restoredServiceCharge?.currencyCode)
            val restoredExpense = restoredDao.expenseById("backup-expense")
            assertEquals(2_500L, restoredExpense?.amountCents)
            assertEquals("DOP", restoredExpense?.currencyCode)
            assertEquals(1_500L, restoredDao.saleReturnById("backup-sale-return")?.amountCents)
            assertEquals(1, restoredDao.saleReturnLinesById("backup-sale-return").size)
            assertEquals(1_000L, restoredDao.purchaseReturnById("backup-purchase-return")?.amountCents)
            assertEquals(1, restoredDao.purchaseReturnLinesById("backup-purchase-return").size)
            assertEquals(5_000L, restoredDao.findProduct("backup-product")?.stockMilliUnits)
            assertEquals(1, restoredDao.stockMovementsForProduct("backup-product").size)
            val restoredOpening = restoredDao.bankAccountOpeningBalances("backup-bank-account")
            assertEquals(1, restoredOpening.size)
            assertEquals("backup-bank-opening", restoredOpening.single().id)
            assertEquals(80_000L, restoredOpening.single().amountCents)
            val restoredTransfer = restoredDao.cashBankTransferById("backup-cash-bank-transfer")
            assertEquals("CASH_TO_BANK", restoredTransfer?.direction)
            assertEquals("backup-bank-account", restoredTransfer?.destinationBankAccountId)
            assertEquals(2_500L, restoredTransfer?.amountCents)
            val restoredReversal = restoredDao.cashBankTransferById(
                "backup-cash-bank-transfer-reversal"
            )
            assertEquals("BANK_TO_CASH", restoredReversal?.direction)
            assertEquals("backup-bank-account", restoredReversal?.sourceBankAccountId)
            assertEquals("backup-cash-bank-transfer", restoredReversal?.reversalOfTransferId)
            assertEquals(2_500L, restoredReversal?.amountCents)
            val restoredBankMovement = restoredDao.bankAccountMovementByReference(
                "SALE_PAYMENT", "backup-bank-reference", "SALE_PAYMENT"
            )
            assertEquals("backup-bank-account", restoredBankMovement?.bankAccountId)
            assertEquals(12_500L, restoredBankMovement?.amountCents)
            assertEquals("Negocio original", BusinessProfile.load(context).businessName)
            assertEquals("Propietario original", BusinessProfile.load(context).ownerName)
            assertEquals("photo-original", File(photoDirectory, photoName).readText())
        } finally {
            // GestionProDatabase is a process-wide singleton; never leak an isolated
            // test context or an open handle into the next instrumented test.
            com.gestiopro.app.data.local.GestionProDatabase.closeInstance()
        }
    }

    @Test
    fun restoringLegacyDatabaseOnlyBackupPreservesCurrentPhotosAndBusinessProfile() = runBlocking {
        var snapshot: File? = null
        try {
            val database = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            val dao = database.gestionProDao()
            dao.insertCustomer(
                com.gestiopro.app.data.local.CustomerEntity(
                    id = "legacy-original",
                    name = "Cliente del respaldo antiguo",
                    createdAt = java.time.LocalDateTime.now().toString()
                )
            )

            val photoDirectory = File(context.filesDir, "product_images").apply { mkdirs() }
            val photoName = java.util.UUID.randomUUID().toString() + ".jpg"
            val photo = File(photoDirectory, photoName).apply { writeText("photo-at-snapshot") }
            BusinessProfile(businessName = "Perfil al crear respaldo").save(context)

            val workspace = com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context)
            val snapshotFile = File(workspace, "legacy-database-only-" + java.util.UUID.randomUUID() + ".db")
            snapshot = snapshotFile
            com.gestiopro.app.data.local.DatabaseEncryption.exportPlaintextBackup(context, snapshotFile)

            // Recreate the supported schema-24 shape so this exercises the real 24 -> 25
            // Room migration path, not only the backup validator's version range.
            val legacySchema = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshotFile.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
            )
            try {
                legacySchema.execSQL(
                    "DROP INDEX IF EXISTS index_customer_opening_balance_payments_reversalOfPaymentId"
                )
                legacySchema.execSQL(
                    "ALTER TABLE customer_opening_balance_payments DROP COLUMN reversalOfPaymentId"
                )
                legacySchema.execSQL(
                    "DROP INDEX IF EXISTS index_supplier_opening_balance_payments_reversalOfPaymentId"
                )
                legacySchema.execSQL(
                    "ALTER TABLE supplier_opening_balance_payments DROP COLUMN reversalOfPaymentId"
                )
                legacySchema.execSQL("DROP INDEX IF EXISTS index_sales_returns_refundCompletedAt")
                legacySchema.execSQL("DROP INDEX IF EXISTS index_purchase_returns_refundCompletedAt")
                legacySchema.execSQL("ALTER TABLE sales_returns DROP COLUMN refundCompletedAt")
                legacySchema.execSQL("ALTER TABLE sales_returns DROP COLUMN refundStatus")
                legacySchema.execSQL("ALTER TABLE purchase_returns DROP COLUMN refundCompletedAt")
                legacySchema.execSQL("ALTER TABLE purchase_returns DROP COLUMN refundStatus")
                legacySchema.execSQL("PRAGMA user_version = 24")
            } finally {
                legacySchema.close()
            }
            com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshotFile)

            val encryptedBackup = java.io.ByteArrayOutputStream()
            snapshotFile.inputStream().buffered().use { input ->
                com.gestiopro.app.data.local.BackupEncryption.encrypt(
                    input,
                    encryptedBackup,
                    "Ab3xY9".toCharArray()
                )
            }
            val backupBytes = encryptedBackup.toByteArray()
            com.gestiopro.app.data.local.DatabaseTransfer.verifyBackup(
                context,
                java.io.ByteArrayInputStream(backupBytes),
                "Ab3xY9".toCharArray()
            )

            dao.insertCustomer(
                com.gestiopro.app.data.local.CustomerEntity(
                    id = "legacy-after",
                    name = "Cliente posterior",
                    createdAt = java.time.LocalDateTime.now().toString()
                )
            )
            photo.writeText("current-photo-to-preserve")
            BusinessProfile(businessName = "Perfil actual que debe conservarse").save(context)

            com.gestiopro.app.data.local.DatabaseTransfer.restore(
                context,
                java.io.ByteArrayInputStream(backupBytes),
                "Ab3xY9".toCharArray()
            )

            val restored = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            assertEquals(
                listOf("legacy-original"),
                restored.gestionProDao().allCustomers().map { it.id }
            )
            assertEquals("current-photo-to-preserve", File(photoDirectory, photoName).readText())
            assertEquals("Perfil actual que debe conservarse", BusinessProfile.load(context).businessName)
        } finally {
            snapshot?.delete()
            snapshot?.let { File(it.parentFile, it.name + "-wal").delete(); File(it.parentFile, it.name + "-shm").delete() }
            com.gestiopro.app.data.local.GestionProDatabase.closeInstance()
        }
    }

    @Test
    fun restoringVersion25BackupWithLegacyRoomIdentityReconcilesProductSupplierIndex() {
        var snapshot: File? = null
        try {
            com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            // Room resolves databaseBuilder names under context.databasePath;
            // place the fixture there so migrateBackupFile opens this exact file.
            val snapshotFile = context.getDatabasePath("legacy-v25-" + java.util.UUID.randomUUID() + ".db")
            snapshotFile.parentFile?.mkdirs()
            snapshot = snapshotFile
            com.gestiopro.app.data.local.DatabaseEncryption.exportPlaintextBackup(context, snapshotFile)
            val legacy = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshotFile.absolutePath, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
            )
            try {
                legacy.execSQL("DROP INDEX IF EXISTS index_products_supplierId")
                legacy.execSQL("DROP INDEX IF EXISTS index_sales_returns_refundCompletedAt")
                legacy.execSQL("DROP INDEX IF EXISTS index_purchase_returns_refundCompletedAt")
                legacy.execSQL("ALTER TABLE sales_returns DROP COLUMN refundCompletedAt")
                legacy.execSQL("ALTER TABLE sales_returns DROP COLUMN refundStatus")
                legacy.execSQL("ALTER TABLE purchase_returns DROP COLUMN refundCompletedAt")
                legacy.execSQL("ALTER TABLE purchase_returns DROP COLUMN refundStatus")
                legacy.execSQL("PRAGMA user_version = 25")
                // Reproduce the exact legacy Room identity hash observed in the user's
                // failing backup, not the current v26 hash inherited from the snapshot.
                legacy.execSQL(
                    "UPDATE room_master_table SET identity_hash = 'b20dcc49199a44512261a53bfc9170af' WHERE id = 42"
                )
                legacy.rawQuery(
                    "SELECT identity_hash FROM room_master_table WHERE id = 42", null
                ).use { cursor ->
                    assertTrue("La fixture debe contener la identidad Room histórica.", cursor.moveToFirst())
                    assertEquals("b20dcc49199a44512261a53bfc9170af", cursor.getString(0))
                }
            } finally {
                legacy.close()
            }
            com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshotFile)
            com.gestiopro.app.data.local.GestionProDatabase.migrateBackupFile(context, snapshotFile.name)
            val migrated = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshotFile.absolutePath, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            )
            try {
                migrated.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_products_supplierId'", null
                ).use { cursor ->
                    assertTrue("La migración desde v25 debe restaurar el índice esperado.", cursor.moveToFirst())
                }
                migrated.rawQuery("PRAGMA user_version", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(46, cursor.getInt(0))
                }
            } finally {
                migrated.close()
            }
        } finally {
            snapshot?.delete()
            com.gestiopro.app.data.local.GestionProDatabase.closeInstance()
        }
    }

    @Test
    fun restoringLegacyPlainSqliteBackupWithoutPasswordPreservesItsRows() = runBlocking {
        var snapshot: File? = null
        try {
            val database = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            val dao = database.gestionProDao()
            dao.insertCustomer(
                com.gestiopro.app.data.local.CustomerEntity(
                    id = "legacy-raw-original",
                    name = "Cliente del respaldo SQLite antiguo",
                    createdAt = java.time.LocalDateTime.now().toString()
                )
            )
            val snapshotFile = File(
                com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context),
                "legacy-raw-" + java.util.UUID.randomUUID() + ".db"
            )
            snapshot = snapshotFile
            com.gestiopro.app.data.local.DatabaseEncryption.exportPlaintextBackup(context, snapshotFile)
            val backupBytes = snapshotFile.readBytes()

            dao.insertCustomer(
                com.gestiopro.app.data.local.CustomerEntity(
                    id = "legacy-raw-after",
                    name = "Registro que no debe permanecer",
                    createdAt = java.time.LocalDateTime.now().toString()
                )
            )

            com.gestiopro.app.data.local.DatabaseTransfer.restore(
                context,
                java.io.ByteArrayInputStream(backupBytes),
                charArrayOf()
            )

            val restored = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            assertEquals(
                listOf("legacy-raw-original"),
                restored.gestionProDao().allCustomers().map { it.id }
            )
        } finally {
            snapshot?.delete()
            com.gestiopro.app.data.local.GestionProDatabase.closeInstance()
        }
    }

    @Test
    fun malformedPortableProfileIsRejectedBeforeReplacingLiveDatabaseOrPhotos() = runBlocking {
        var snapshot: File? = null
        try {
            val database = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            val dao = database.gestionProDao()
            dao.insertCustomer(
                com.gestiopro.app.data.local.CustomerEntity(
                    id = "profile-validation-original",
                    name = "Datos que deben conservarse",
                    createdAt = java.time.LocalDateTime.now().toString()
                )
            )
            val originalPhotoDirectory = File(context.filesDir, "product_images").apply { mkdirs() }
            val originalPhoto = File(originalPhotoDirectory, "existing-photo.jpg").apply {
                writeText("photo-must-survive")
            }
            BusinessProfile(businessName = "Perfil que debe conservarse").save(context)

            val workspace = com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context)
            val snapshotFile = File(workspace, "invalid-profile-" + java.util.UUID.randomUUID() + ".db")
            snapshot = snapshotFile
            com.gestiopro.app.data.local.DatabaseEncryption.exportPlaintextBackup(context, snapshotFile)

            val payload = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(payload).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("database/gestiopro-local.db"))
                snapshotFile.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
                zip.putNextEntry(java.util.zip.ZipEntry("business_profile/profile.json"))
                zip.write("{malformed-json".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val encryptedBackup = java.io.ByteArrayOutputStream()
            com.gestiopro.app.data.local.BackupEncryption.encrypt(
                java.io.ByteArrayInputStream(payload.toByteArray()),
                encryptedBackup,
                "Ab3xY9".toCharArray()
            )

            val verificationFailure = runCatching {
                com.gestiopro.app.data.local.DatabaseTransfer.verifyBackup(
                    context,
                    java.io.ByteArrayInputStream(encryptedBackup.toByteArray()),
                    "Ab3xY9".toCharArray()
                )
            }.exceptionOrNull()
            assertTrue("La verificación debe rechazar metadatos de perfil inválidos.", verificationFailure != null)

            val failure = runCatching {
                com.gestiopro.app.data.local.DatabaseTransfer.restore(
                    context,
                    java.io.ByteArrayInputStream(encryptedBackup.toByteArray()),
                    "Ab3xY9".toCharArray()
                )
            }.exceptionOrNull()
            assertTrue("Un perfil JSON inválido debe impedir la restauración.", failure != null)
            assertEquals("Perfil que debe conservarse", BusinessProfile.load(context).businessName)
            assertEquals("photo-must-survive", originalPhoto.readText())

            val reopened = com.gestiopro.app.data.local.GestionProDatabase.getInstance(context)
            assertEquals(
                listOf("profile-validation-original"),
                reopened.gestionProDao().allCustomers().map { it.id }
            )
            assertFalse(File(databaseDirectory, "gestiopro-local.db.restore.in_progress").exists())
        } finally {
            snapshot?.delete()
            com.gestiopro.app.data.local.GestionProDatabase.closeInstance()
        }
    }

    @Test
    fun plaintextDatabaseEncryptionPreservesRoomMetadataAndRows() {
        val source = File(context.cacheDir, "legacy-${java.util.UUID.randomUUID()}.db")
        val encrypted = File(context.cacheDir, "encrypted-${java.util.UUID.randomUUID()}.db")
        val plain = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(source.absolutePath, null)
        try {
            plain.execSQL("CREATE TABLE migration_probe (value TEXT NOT NULL)")
            plain.execSQL("INSERT INTO migration_probe(value) VALUES ('preserved')")
            plain.execSQL("PRAGMA user_version = 15")
            plain.execSQL("PRAGMA application_id = 1196707655")
        } finally {
            plain.close()
        }

        val passphrase = "instrumentation-test-key-32-bytes".toByteArray(Charsets.US_ASCII)
        try {
            System.loadLibrary("sqlcipher")
            com.gestiopro.app.data.local.DatabaseEncryption.exportPlaintextDatabase(
                source,
                encrypted,
                passphrase
            )
            val secured = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                encrypted.absolutePath,
                passphrase,
                null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE,
                null,
                null
            )
            try {
                secured.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("ok", cursor.getString(0))
                }
                secured.rawQuery("PRAGMA user_version", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(15, cursor.getInt(0))
                }
                secured.rawQuery("PRAGMA application_id", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(1196707655, cursor.getInt(0))
                }
                secured.rawQuery("SELECT value FROM migration_probe", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("preserved", cursor.getString(0))
                }
            } finally {
                secured.close()
            }
            val header = ByteArray(16)
            source.inputStream().use { it.read(header) }
            assertEquals("SQLite format 3\u0000", String(header, Charsets.US_ASCII))
            encrypted.inputStream().use { it.read(header) }
            assertFalse(String(header, Charsets.US_ASCII).startsWith("SQLite format 3"))
        } finally {
            passphrase.fill(0)
            source.delete()
            encrypted.delete()
        }
    }


    @Test
    fun backupValidationAcceptsCurrentSchemaAndRequiresProductionTablesAndColumns() {
        val snapshot = File(
            com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context),
            "schema-validation-${java.util.UUID.randomUUID()}.db"
        )
        val sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(snapshot, null)
        try {
            val tables = listOf(
                "CREATE TABLE customers (id TEXT PRIMARY KEY, active INTEGER NOT NULL, openingBalanceCents INTEGER NOT NULL, openingBalanceAt TEXT)",
                "CREATE TABLE products (id TEXT PRIMARY KEY, active INTEGER NOT NULL, leadTimeDays INTEGER NOT NULL, safetyStockDays INTEGER NOT NULL, description TEXT NOT NULL, supplierId TEXT)",
                "CREATE TABLE sales (id TEXT PRIMARY KEY)",
                "CREATE TABLE sale_lines (id TEXT PRIMARY KEY, costSnapshotKnown INTEGER NOT NULL, unitCostCents INTEGER NOT NULL)",
                "CREATE TABLE payments (id TEXT PRIMARY KEY)",
                "CREATE TABLE suppliers (id TEXT PRIMARY KEY, active INTEGER NOT NULL, openingBalanceCents INTEGER NOT NULL, openingBalanceAt TEXT)",
                "CREATE TABLE purchases (id TEXT PRIMARY KEY)",
                "CREATE TABLE purchase_lines (id TEXT PRIMARY KEY)",
                "CREATE TABLE supplier_payments (id TEXT PRIMARY KEY)",
                "CREATE TABLE stock_movements (id TEXT PRIMARY KEY)",
                "CREATE TABLE sales_returns (id TEXT PRIMARY KEY, paymentMethod TEXT NOT NULL, refundStatus TEXT NOT NULL, refundCompletedAt TEXT)",
                "CREATE TABLE sale_return_lines (id TEXT PRIMARY KEY)",
                "CREATE TABLE purchase_returns (id TEXT PRIMARY KEY, paymentMethod TEXT NOT NULL, refundStatus TEXT NOT NULL, refundCompletedAt TEXT)",
                "CREATE TABLE purchase_return_lines (id TEXT PRIMARY KEY)",
                "CREATE TABLE period_closings (id TEXT PRIMARY KEY, profitReliable INTEGER NOT NULL, grossProfitCents INTEGER NOT NULL, expensesTotalCents INTEGER NOT NULL, netCashFlowCents INTEGER NOT NULL, refundsTotalCents INTEGER NOT NULL)",
                "CREATE TABLE expenses (id TEXT PRIMARY KEY, voidedAt TEXT, voidReason TEXT)",
                "CREATE TABLE cash_opening_balances (id TEXT PRIMARY KEY, businessDate TEXT NOT NULL, amountCents INTEGER NOT NULL, note TEXT NOT NULL, createdAt TEXT NOT NULL)",
                "CREATE TABLE bank_opening_balances (id TEXT PRIMARY KEY, businessDate TEXT NOT NULL, amountCents INTEGER NOT NULL, note TEXT NOT NULL, createdAt TEXT NOT NULL)",
                "CREATE TABLE customer_opening_balance_payments (id TEXT PRIMARY KEY, customerId TEXT NOT NULL, amountCents INTEGER NOT NULL, paidAt TEXT NOT NULL, note TEXT NOT NULL, externalReference TEXT, paymentMethod TEXT NOT NULL, reversalOfPaymentId TEXT)",
                "CREATE TABLE supplier_opening_balance_payments (id TEXT PRIMARY KEY, supplierId TEXT NOT NULL, amountCents INTEGER NOT NULL, paidAt TEXT NOT NULL, note TEXT NOT NULL, externalReference TEXT, paymentMethod TEXT NOT NULL, reversalOfPaymentId TEXT)",
                "CREATE TABLE production_batches (id TEXT PRIMARY KEY, additionalCostCents INTEGER NOT NULL)",
                "CREATE TABLE production_consumptions (id TEXT PRIMARY KEY)",
                "CREATE TABLE product_barcodes (id TEXT PRIMARY KEY)",
                "CREATE TABLE services (id TEXT PRIMARY KEY, categoryId TEXT)",
                "CREATE TABLE appointments (id TEXT PRIMARY KEY)",
                "CREATE TABLE service_categories (id TEXT PRIMARY KEY)",
                "CREATE TABLE service_charges (id TEXT PRIMARY KEY, appointmentId TEXT, serviceId TEXT, customerId TEXT, description TEXT, performedAt TEXT, amountCents INTEGER, costCents INTEGER, status TEXT, createdAt TEXT, updatedAt TEXT)",
                "CREATE TABLE service_payments (id TEXT PRIMARY KEY, chargeId TEXT, amountCents INTEGER, paymentMethod TEXT, paidAt TEXT, note TEXT, externalReference TEXT, reversedAt TEXT, reversalReason TEXT)",
                "CREATE TABLE sale_service_lines (id TEXT PRIMARY KEY, saleId TEXT, serviceId TEXT, description TEXT, quantityMilliUnits INTEGER, unitPriceCents INTEGER, lineTotalCents INTEGER, unitCostCents INTEGER, legacyChargeId TEXT)",
                "CREATE TABLE business_notes (id TEXT PRIMARY KEY)",
                "CREATE TABLE module_feature_settings (id TEXT PRIMARY KEY, agendaMode TEXT NOT NULL DEFAULT 'BOTH')"
            )
            tables.forEach(sqlite::execSQL)
            sqlite.execSQL("PRAGMA application_id = 1196707655")
            sqlite.execSQL("PRAGMA user_version = 35")
        } finally {
            sqlite.close()
        }

        try {
            // Current v35 backups must include Services, Agenda and the selected agenda mode.
            com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshot)
            val missingFeatureTable = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshot.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
            )
            try {
                missingFeatureTable.execSQL("DROP TABLE services")
            } finally {
                missingFeatureTable.close()
            }
            assertTrue(
                "Un respaldo v29 sin el catálogo de servicios debe rechazarse.",
                runCatching { com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshot) }.isFailure
            )
            val restoreFeatureTable = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshot.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
            )
            try {
                restoreFeatureTable.execSQL("CREATE TABLE services (id TEXT PRIMARY KEY, categoryId TEXT)")
            } finally {
                restoreFeatureTable.close()
            }
            com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshot)

            // Schema 24 backups remain valid and are upgraded by the restore migration path.
            val versioned = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshot.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
            )
            try {
                versioned.execSQL("PRAGMA user_version = 24")
            } finally {
                versioned.close()
            }
            com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshot)
            val tooOld = android.database.sqlite.SQLiteDatabase.openDatabase(
                snapshot.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READWRITE
            )
            try {
                tooOld.execSQL("PRAGMA user_version = 23")
            } finally {
                tooOld.close()
            }
            assertTrue(
                "La validación debe rechazar esquemas anteriores al mínimo compatible.",
                runCatching { com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshot) }.isFailure
            )
        } finally {
            snapshot.delete()
        }
    }

    @Test
    fun backupValidationRejectsMissingProductionCostColumn() {
        val snapshot = File(
            com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context),
            "schema-missing-production-column-${java.util.UUID.randomUUID()}.db"
        )
        val sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(snapshot, null)
        try {
            sqlite.execSQL("CREATE TABLE production_batches (id TEXT PRIMARY KEY)")
            sqlite.execSQL("PRAGMA user_version = 25")
        } finally {
            sqlite.close()
        }
        try {
            assertTrue(
                runCatching { com.gestiopro.app.data.local.DatabaseTransfer.validate(snapshot) }.isFailure
            )
        } finally {
            snapshot.delete()
        }
    }

    @Test
    fun interruptedRealSqlCipherSwapBeforeIncomingInstallRestoresPreviousDatabase() {
        val key = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
        val workspace = File(context.cacheDir, "real-sqlcipher-recovery-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val previous = File(workspace, "previous.db")
        val replacement = File(workspace, "replacement.db")
        val restoreInProgress = File(databaseDirectory, "gestiopro-local.db.restore.in_progress")
        try {
            createSqlCipherRecoveryFixture(previous, key, listOf("customer-before"))
            createSqlCipherRecoveryFixture(replacement, key, listOf("customer-after"))

            previous.copyTo(databaseRollback, overwrite = true)
            replacement.copyTo(incoming, overwrite = true)
            restoreInProgress.writeText("database-old-moved-before-incoming-install")

            ProductPhotoSharing.recoverInterruptedRestore(context)

            assertTrue("La base anterior debe volver a su ruta original.", database.isFile)
            assertFalse("La base entrante no debe quedar pendiente.", incoming.exists())
            assertFalse("El marcador debe limpiarse.", restoreInProgress.exists())
            assertSqlCipherRecoveryRows(database, key, listOf("customer-before"))
            assertFalse("El rollback debe consumirse tras recuperar.", databaseRollback.exists())
        } finally {
            key.fill(0)
            workspace.deleteRecursively()
        }
    }

    @Test
    fun interruptedRealSqlCipherSwapAfterInstallWithoutCommitRollsBackDatabaseAndPhotos() {
        val key = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
        val workspace = File(context.cacheDir, "real-sqlcipher-recovery-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val previous = File(workspace, "previous.db")
        val replacement = File(workspace, "replacement.db")
        val restoreInProgress = File(databaseDirectory, "gestiopro-local.db.restore.in_progress")
        try {
            createSqlCipherRecoveryFixture(previous, key, listOf("ledger-before"))
            createSqlCipherRecoveryFixture(replacement, key, listOf("ledger-after"))

            previous.copyTo(databaseRollback, overwrite = true)
            replacement.copyTo(database, overwrite = true)
            photos.mkdirs()
            File(photos, "new-photo.jpg").writeText("new-photo")
            photoRollback.mkdirs()
            File(photoRollback, "old-photo.jpg").writeText("old-photo")
            restoreInProgress.writeText("new-database-installed-before-durable-commit")

            ProductPhotoSharing.recoverInterruptedRestore(context)

            assertSqlCipherRecoveryRows(database, key, listOf("ledger-before"))
            assertEquals("old-photo", File(photos, "old-photo.jpg").readText())
            assertFalse(File(photos, "new-photo.jpg").exists())
            assertFalse(databaseRollback.exists())
            assertFalse(photoRollback.exists())
            assertFalse(restoreInProgress.exists())
        } finally {
            key.fill(0)
            workspace.deleteRecursively()
        }
    }

    @Test
    fun durableCommitAfterRealSqlCipherInstallKeepsReplacementDatabaseAndPhotos() {
        val key = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
        val workspace = File(context.cacheDir, "real-sqlcipher-recovery-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        val previous = File(workspace, "previous.db")
        val replacement = File(workspace, "replacement.db")
        val restoreCommitted = File(databaseDirectory, "gestiopro-local.db.restore.committed")
        try {
            createSqlCipherRecoveryFixture(previous, key, listOf("ledger-before"))
            createSqlCipherRecoveryFixture(replacement, key, listOf("ledger-after"))

            previous.copyTo(databaseRollback, overwrite = true)
            replacement.copyTo(database, overwrite = true)
            photoRollback.mkdirs()
            File(photoRollback, "old-photo.jpg").writeText("old-photo")
            stagedPhotos.mkdirs()
            File(stagedPhotos, "new-photo.jpg").writeText("new-photo")
            restoreCommitted.writeText("durable-commit")

            ProductPhotoSharing.recoverInterruptedRestore(context)

            assertSqlCipherRecoveryRows(database, key, listOf("ledger-after"))
            assertEquals("new-photo", File(photos, "new-photo.jpg").readText())
            assertFalse(File(photos, "old-photo.jpg").exists())
            assertFalse(databaseRollback.exists())
            assertFalse(photoRollback.exists())
            assertFalse(restoreCommitted.exists())
        } finally {
            key.fill(0)
            workspace.deleteRecursively()
        }
    }

    private fun createSqlCipherRecoveryFixture(file: File, key: ByteArray, values: List<String>) {
        val db = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            file.absolutePath,
            key,
            null,
            net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE or
                net.zetetic.database.sqlcipher.SQLiteDatabase.CREATE_IF_NECESSARY,
            null,
            null
        )
        try {
            db.execSQL("CREATE TABLE recovery_probe (value TEXT NOT NULL)")
            values.forEach { value ->
                db.execSQL("INSERT INTO recovery_probe(value) VALUES (?)", arrayOf(value))
            }
        } finally {
            db.close()
        }
    }

    private fun assertSqlCipherRecoveryRows(file: File, key: ByteArray, expected: List<String>) {
        val db = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            file.absolutePath,
            key,
            null,
            net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READONLY,
            null,
            null
        )
        try {
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                assertTrue("SQLCipher debe devolver integrity_check.", cursor.moveToFirst())
                assertEquals("ok", cursor.getString(0))
            }
            db.rawQuery("SELECT value FROM recovery_probe ORDER BY value", null).use { cursor ->
                val actual = mutableListOf<String>()
                while (cursor.moveToNext()) actual += cursor.getString(0)
                assertEquals(expected, actual)
            }
        } finally {
            db.close()
        }
    }

    private fun clean() {
        database.delete()
        incoming.delete()
        databaseRollback.delete()
        restorePayload.delete()
        context.cacheDir.listFiles()?.filter {
            it.name.startsWith("gestiopro-backup-") && (it.name.endsWith(".db") || it.name.endsWith(".zip"))
        }?.forEach { it.delete() }
        File(database.path + "-wal").delete()
        File(database.path + "-shm").delete()
        photos.deleteRecursively()
        stagedPhotos.deleteRecursively()
        photoRollback.deleteRecursively()
        File(databaseDirectory, "gestiopro-local.db.profile.incoming").delete()
        File(databaseDirectory, "gestiopro-local.db.profile.rollback").delete()
        File(databaseDirectory, "gestiopro-local.db.profile.rollback.tmp").delete()
        File(databaseDirectory, "gestiopro-local.db.restore.in_progress").delete()
        File(databaseDirectory, "gestiopro-local.db.restore.committed").delete()
        File(databaseDirectory, "gestiopro-local.db.restore.committed.tmp").delete()
        File(databaseDirectory, "gestiopro-local.db.incoming.encrypted").delete()
    }

    @Test
    fun sqlCipherAttachCreatesMissingBackupTargetAndExportsRows() {
        val workspace = com.gestiopro.app.data.local.DatabaseTransfer.backupScratchDirectory(context)
        val passphrase = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
        val source = File(workspace, "attach-source-${java.util.UUID.randomUUID()}.db")
        val target = File(workspace, "attach-target-${java.util.UUID.randomUUID()}.db")
        try {
            val sourceDatabase = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                source.absolutePath,
                passphrase,
                null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE or
                    net.zetetic.database.sqlcipher.SQLiteDatabase.CREATE_IF_NECESSARY,
                null,
                null
            )
            try {
                sourceDatabase.execSQL("CREATE TABLE attach_probe (value TEXT NOT NULL)")
                sourceDatabase.execSQL("INSERT INTO attach_probe(value) VALUES ('attach-ok')")
            } finally {
                sourceDatabase.close()
            }

            assertFalse("El destino debe empezar sin existir para reproducir el code 14.", target.exists())
            val database = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
                source.absolutePath,
                passphrase,
                null,
                net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE or
                    net.zetetic.database.sqlcipher.SQLiteDatabase.CREATE_IF_NECESSARY,
                null,
                null
            )
            var attached = false
            try {
                database.execSQL(
                    "ATTACH DATABASE ? AS backup_probe_db KEY ''",
                    arrayOf(target.absolutePath)
                )
                attached = true
                database.rawQuery("SELECT sqlcipher_export('backup_probe_db')", null).use { cursor ->
                    assertTrue("SQLCipher debe completar sqlcipher_export.", cursor.moveToFirst())
                }
            } finally {
                try {
                    if (attached) database.execSQL("DETACH DATABASE backup_probe_db")
                } finally {
                    database.close()
                }
            }

            assertTrue("ATTACH debe crear el archivo de destino.", target.isFile)
            assertTrue("El archivo exportado no debe estar vacío.", target.length() > 0L)
            val plain = android.database.sqlite.SQLiteDatabase.openDatabase(
                target.absolutePath,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            )
            try {
                plain.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("ok", cursor.getString(0))
                }
                plain.rawQuery("SELECT value FROM attach_probe", null).use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("attach-ok", cursor.getString(0))
                }
            } finally {
                plain.close()
            }
            android.util.Log.i(
                "GestioProBackupAttachTest",
                "SQLCipher ATTACH con destino inexistente: archivo creado, integridad ok y fila attach-ok recuperada."
            )
        } finally {
            passphrase.fill(0)
            source.delete()
            target.delete()
        }
    }


/**
 * Isolates every persistent path used by restore-recovery tests. These tests
 * simulate destructive database/file replacement and must never resolve to
 * the installed application's real storage on a physical device.
 */
private class IsolatedRestoreContext(base: Context) : ContextWrapper(base) {
    private val root = File(base.cacheDir, "gestiopro-restore-test-" + java.util.UUID.randomUUID()).apply {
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

}
