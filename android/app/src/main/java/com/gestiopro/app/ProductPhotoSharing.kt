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
    private const val PREFS = "nexora_product_photos"

    fun hasProductPhoto(context: Context, productId: String): Boolean =
        photoFile(context, productId)?.isFile == true

    fun saveProductPhoto(context: Context, productId: String, source: Uri) {
        require(productId.isNotBlank()) { "Producto no válido." }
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
            context.contentResolver.openInputStream(source)?.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("No se pudo leer la fotografía seleccionada.")
            check(temporary.length() in 1..15_000_000L) {
                "La fotografía está vacía o supera el límite de 15 MB."
            }
            check(temporary.renameTo(destination)) { "No se pudo guardar la fotografía del producto." }
            directory.listFiles()?.filter {
                it.name.startsWith("$productId.") && it != destination && !it.name.endsWith(".tmp")
            }?.forEach { it.delete() }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(productId, destination.name)
                .apply()
        } finally {
            temporary.delete()
        }
    }

    fun deleteProductPhoto(context: Context, productId: String) {
        val file = photoFile(context, productId)
        file?.delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(productId)
            .apply()
    }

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
        val filename = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(productId, null) ?: return null
        if (filename != File(filename).name) return null
        return File(File(context.filesDir, "product_images"), filename)
    }
}
