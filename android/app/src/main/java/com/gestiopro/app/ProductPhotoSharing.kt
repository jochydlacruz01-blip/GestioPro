package com.gestiopro.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Keeps one private image per product and shares it through Android's secure
 * content-URI mechanism. No public storage permission is required.
 */
object ProductPhotoSharing {

    fun hasProductPhoto(context: Context, productId: String): Boolean =
        photoFile(context, productId)?.isFile == true

    fun saveProductPhoto(context: Context, productId: String, source: Uri) {
        require(productId.matches(Regex("[0-9a-fA-F-]{36}"))) { "Producto no válido." }
        val mime = context.contentResolver.getType(source).orEmpty()
        val extension = when (mime.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
        val directory = File(context.filesDir, "product_images")
        check(directory.exists() || directory.mkdirs()) { "No se pudo crear la carpeta de fotografías." }
        val destination = File(directory, "${productId}.$extension")
        val temporary = File(directory, "${productId}.$extension.tmp")
        try {
            val input = context.contentResolver.openInputStream(source)
                ?: throw IllegalStateException("No se pudo leer la fotografía seleccionada.")
            input.use { sourceStream ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    try {
                        while (true) {
                            val count = sourceStream.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            total += count
                            require(total <= 15_000_000L) {
                                "La fotografía supera el límite de 15 MB."
                            }
                            output.write(buffer, 0, count)
                        }
                    } finally {
                        buffer.fill(0)
                    }
                    require(total > 0L) { "La fotografía seleccionada está vacía." }
                }
            }
            check(temporary.renameTo(destination)) { "No se pudo guardar la fotografía del producto." }
            directory.listFiles()?.filter {
                it.name.startsWith("$productId.") && it != destination && !it.name.endsWith(".tmp")
            }?.forEach { it.delete() }
        } finally {
            temporary.delete()
        }
    }

    fun deleteTemporaryCapture(context: Context, uri: Uri) {
        val filename = uri.lastPathSegment ?: return
        if (!filename.matches(Regex("capture-[0-9a-fA-F-]{36}\\.jpg"))) return
        File(File(context.filesDir, "product_images"), filename).delete()
    }

    fun deleteProductPhoto(context: Context, productId: String) {
        photoFilesForBackup(context).filter { it.name.startsWith("$productId.") }.forEach { it.delete() }
    }

    /**
     * Completes or rolls back an interrupted photo-directory swap after process death.
     * The database incoming file tells us whether the database swap had committed.
     */
    fun recoverInterruptedRestore(context: Context) {
        val directory = File(context.filesDir, "product_images")
        val staged = File(context.filesDir, "product_images.incoming")
        val rollback = File(context.filesDir, "product_images.rollback")
        val databaseDirectory = context.getDatabasePath("gestiopro-local.db").parentFile
        val databaseIncoming = File(databaseDirectory, "gestiopro-local.db.incoming")
        val stagedProfile = File(databaseDirectory, "gestiopro-local.db.profile.incoming")

        if (databaseIncoming.exists()) {
            if (!directory.exists() && rollback.exists()) rollback.renameTo(directory)
            staged.deleteRecursively()
            stagedProfile.delete()
        } else {
            if (!directory.exists() && staged.exists()) staged.renameTo(directory)
            rollback.deleteRecursively()
            staged.deleteRecursively()
            if (stagedProfile.isFile) {
                try {
                    BusinessProfile.restoreFromBackup(context, stagedProfile.readText(Charsets.UTF_8))
                } finally {
                    stagedProfile.delete()
                }
            }
        }
        val staleCaptureCutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        directory.listFiles()?.filter {
            it.isFile && it.name.startsWith("capture-") && it.name.endsWith(".jpg") &&
                it.lastModified() < staleCaptureCutoff
        }?.forEach { it.delete() }
    }

    /** Private product images included in the encrypted portable backup. */
    fun photoFilesForBackup(context: Context): List<File> =
        File(context.filesDir, "product_images").listFiles()
            ?.filter { it.isFile && it.length() in 1..15_000_000L &&
                it.name.matches(Regex("[0-9a-fA-F-]{36}\\.(jpg|png|webp|gif)")) }
            .orEmpty()

    fun shareToWhatsAppStatus(context: Context, productId: String, productName: String) {
        val file = photoFile(context, productId)
            ?: throw IllegalStateException("Agrega primero una fotografía a este producto.")
        check(file.isFile && file.length() > 0L) { "La fotografía del producto ya no está disponible." }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        require(productName.isNotBlank()) { "El producto debe tener un nombre para compartirlo." }
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, productName.trim())
            clipData = ClipData.newUri(context.contentResolver, "Producto NEXORA", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        // Target WhatsApp directly so the user can choose "Mi estado" inside
        // WhatsApp instead of being sent through Android's generic share sheet.
        val targets = listOf("com.whatsapp", "com.whatsapp.w4b")
        var lastError: Exception? = null
        for (packageName in targets) {
            try {
                context.startActivity(Intent(share).setPackage(packageName))
                return
            } catch (error: android.content.ActivityNotFoundException) {
                lastError = error
            }
        }
        throw IllegalStateException(
            "Instala WhatsApp o WhatsApp Business para publicar el producto en tu estado.",
            lastError
        )
    }

    private fun photoFile(context: Context, productId: String): File? {
        if (!productId.matches(Regex("[0-9a-fA-F-]{36}"))) return null
        val directory = File(context.filesDir, "product_images")
        return listOf("jpg", "png", "webp", "gif")
            .asSequence()
            .map { File(directory, "$productId.$it") }
            .firstOrNull { it.isFile }
    }
}
