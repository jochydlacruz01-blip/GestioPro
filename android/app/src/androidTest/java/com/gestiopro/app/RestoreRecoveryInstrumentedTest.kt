package com.gestiopro.app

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

@RunWith(AndroidJUnit4::class)
class RestoreRecoveryInstrumentedTest {
    private val context by lazy {
        InstrumentationRegistry.getInstrumentation().targetContext.createDeviceProtectedStorageContext()
    }
    private lateinit var databaseDirectory: File
    private lateinit var database: File
    private lateinit var incoming: File
    private lateinit var databaseRollback: File
    private lateinit var photos: File
    private lateinit var stagedPhotos: File
    private lateinit var photoRollback: File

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
        clean()
    }

    @After
    fun tearDown() {
        clean()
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

    private fun clean() {
        database.delete()
        incoming.delete()
        databaseRollback.delete()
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
}
