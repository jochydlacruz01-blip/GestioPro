package com.gestiopro.app

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProductPhotoSharingInstrumentedTest {
    private lateinit var context: IsolatedPhotoContext
    private lateinit var sourceDirectory: File
    private val productId = UUID.randomUUID().toString()

    @Before
    fun setUp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        context = IsolatedPhotoContext(target)
        sourceDirectory = File(context.cacheDir, "sources").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        context.cleanup()
    }

    @Test
    fun selectedImageIsCopiedIntoPrivateProductStorageAndCanBeDecoded() {
        val source = createPng("selected.png", Bitmap.Config.ARGB_8888)

        ProductPhotoSharing.saveProductPhoto(context, productId, Uri.fromFile(source))

        val saved = ProductPhotoSharing.photoFileForThumbnail(context, productId)
        assertNotNull("La fotografía seleccionada debe quedar guardada.", saved)
        assertTrue(saved!!.isFile)
        assertTrue(saved.length() > 0L)
        assertTrue(saved.canonicalPath.startsWith(context.filesDir.canonicalPath))
        assertTrue(ProductPhotoSharing.hasProductPhoto(context, productId))
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(saved.absolutePath, bounds)
        assertEquals(2, bounds.outWidth)
        assertEquals(2, bounds.outHeight)
        assertEquals(1, ProductPhotoSharing.photoFilesForBackup(context).size)
    }

    @Test
    fun replacingSelectedImageKeepsOnlyTheLatestValidPhoto() {
        val first = createPng("first.png", Bitmap.Config.ARGB_8888)
        val second = createPng("second.png", Bitmap.Config.RGB_565)

        ProductPhotoSharing.saveProductPhoto(context, productId, Uri.fromFile(first))
        val original = ProductPhotoSharing.photoFileForThumbnail(context, productId)
        assertNotNull(original)

        ProductPhotoSharing.saveProductPhoto(context, productId, Uri.fromFile(second))

        val replacement = ProductPhotoSharing.photoFileForThumbnail(context, productId)
        assertNotNull(replacement)
        assertTrue(replacement!!.isFile)
        assertTrue(replacement.length() > 0L)
        assertEquals(1, ProductPhotoSharing.photoFilesForBackup(context).size)
        val decoded = android.graphics.BitmapFactory.decodeFile(replacement.absolutePath)
        assertNotNull("La fotografía nueva debe poder decodificarse.", decoded)
        assertEquals(2, decoded.width)
        assertEquals(2, decoded.height)
        decoded.recycle()
    }

    @Test
    fun emptySelectionFailsWithoutDestroyingPreviouslySavedPhoto() {
        val valid = createPng("valid.png", Bitmap.Config.ARGB_8888)
        val empty = File(sourceDirectory, "empty.jpg").apply { writeBytes(byteArrayOf()) }
        ProductPhotoSharing.saveProductPhoto(context, productId, Uri.fromFile(valid))
        val previous = requireNotNull(ProductPhotoSharing.photoFileForThumbnail(context, productId))
        val previousBytes = previous.readBytes()

        val failure = runCatching {
            ProductPhotoSharing.saveProductPhoto(context, productId, Uri.fromFile(empty))
        }.exceptionOrNull()

        assertNotNull("Una selección vacía debe rechazarse.", failure)
        assertTrue(previous.isFile)
        assertTrue(previous.readBytes().contentEquals(previousBytes))
        assertTrue(ProductPhotoSharing.hasProductPhoto(context, productId))
        assertFalse(File(previous.parentFile, "$productId.jpg.tmp").exists())
    }


    @Test
    fun interruptedPhotoReplacementRestoresPreviousImageAndRemovesTemporaryFile() {
        val directory = File(context.filesDir, "product_images").apply { mkdirs() }
        val previous = createPng("rollback-source.png", Bitmap.Config.ARGB_8888).readBytes()
        val rollback = File(directory, "$productId.png.rollback").apply { writeBytes(previous) }
        val temporary = File(directory, "$productId.png.tmp").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        ProductPhotoSharing.recoverInterruptedRestore(context)

        val recovered = requireNotNull(ProductPhotoSharing.photoFileForThumbnail(context, productId))
        assertTrue(recovered.isFile)
        assertTrue(recovered.readBytes().contentEquals(previous))
        assertFalse(rollback.exists())
        assertFalse(temporary.exists())
        assertEquals(1, ProductPhotoSharing.photoFilesForBackup(context).size)
    }

    @Test
    fun interruptedPhotoReplacementKeepsInstalledImageAndDiscardsRollbackCopy() {
        val directory = File(context.filesDir, "product_images").apply { mkdirs() }
        val installed = createPng("installed.png", Bitmap.Config.ARGB_8888).readBytes()
        val obsolete = createPng("obsolete.png", Bitmap.Config.RGB_565).readBytes()
        val destination = File(directory, "$productId.png").apply { writeBytes(installed) }
        val rollback = File(directory, "$productId.png.rollback").apply { writeBytes(obsolete) }

        ProductPhotoSharing.recoverInterruptedRestore(context)

        assertTrue(destination.readBytes().contentEquals(installed))
        assertFalse(rollback.exists())
        assertEquals(1, ProductPhotoSharing.photoFilesForBackup(context).size)
    }

    @Test
    fun deletingCameraCaptureRemovesOnlyTheValidatedPrivateCaptureFile() {
        val directory = File(context.filesDir, "product_images").apply { mkdirs() }
        val captureName = "capture-${UUID.randomUUID()}.jpg"
        val capture = File(directory, captureName).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val unrelated = File(directory, "keep-this.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        ProductPhotoSharing.deleteTemporaryCapture(context, Uri.fromFile(capture))

        assertFalse("La captura temporal debe eliminarse al confirmar su descarte.", capture.exists())
        assertTrue("No se deben eliminar archivos que no sean capturas temporales.", unrelated.exists())
    }

    @Test
    fun deletingCameraCaptureIgnoresPathsOutsideTheCaptureNamingContract() {
        val directory = File(context.filesDir, "product_images").apply { mkdirs() }
        val unrelated = File(directory, "important-image.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }

        ProductPhotoSharing.deleteTemporaryCapture(context, Uri.fromFile(unrelated))

        assertTrue("Una URI ajena al patrón de captura no debe borrarse.", unrelated.exists())
    }

    private fun createPng(name: String, config: Bitmap.Config): File {
        val bitmap = Bitmap.createBitmap(2, 2, config)
        return File(sourceDirectory, name).also { file ->
            try {
                file.outputStream().use { output ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}

/** Keeps photo writes and cleanup inside a unique cache sandbox, never app data. */
private class IsolatedPhotoContext(base: Context) : ContextWrapper(base) {
    private val root = File(base.cacheDir, "primordiasyn-photo-test-" + UUID.randomUUID()).apply {
        check(mkdirs() || isDirectory)
    }

    override fun getApplicationContext(): Context = this
    override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
    override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
    override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
    override fun getDatabasePath(name: String): File = File(File(root, "databases").apply { mkdirs() }, name)

    fun cleanup() {
        root.deleteRecursively()
    }
}
