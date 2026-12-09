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
            // File.renameTo() does not replace an existing destination consistently
            // across Android/Linux filesystems. Move the previous image aside first,
            // then install the fully-written temporary file and roll back on failure.
            val previous = File(directory, "${productId}.$extension.rollback")
            check(!previous.exists() || previous.delete()) {
                "No se pudo preparar la sustitución de la fotografía anterior."
            }
            val hadPrevious = destination.exists()
            if (hadPrevious) {
                check(destination.renameTo(previous)) {
                    "No se pudo conservar la fotografía anterior durante la sustitución."
                }
            }
            val installed = temporary.renameTo(destination)
            if (!installed) {
                if (hadPrevious) {
                    check(previous.renameTo(destination)) {
                        "No se pudo recuperar la fotografía anterior."
                    }
                }
                throw IllegalStateException("No se pudo guardar la fotografía del producto.")
            }
            if (hadPrevious) {
                // The new image is already installed. Cleanup is best-effort: if the
                // rollback file cannot be removed now, startup recovery will remove it
                // because the destination exists. Do not report a failed save here.
                previous.delete()
            }
            directory.listFiles()?.filter {
                it.name.startsWith("$productId.") && it != destination &&
                    !it.name.endsWith(".tmp") && !it.name.endsWith(".rollback")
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
        val photoRollback = File(context.filesDir, "product_images.rollback")
        val databaseFile = context.getDatabasePath("gestiopro-local.db")
        val databaseDirectory = databaseFile.parentFile
            ?: throw IllegalStateException("No se encontró el directorio de la base de datos.")
        val databaseIncoming = File(databaseDirectory, "gestiopro-local.db.incoming")
        // A process death during authenticated decryption can leave this plaintext archive behind.
        // Recovery runs before the database is opened, so it is safe to remove the abandoned payload.
        val restorePayload = File(databaseDirectory, "gestiopro-local.db.payload")
        val encryptedIncoming = File(databaseDirectory, "gestiopro-local.db.incoming.encrypted")
        val databaseRollback = File(databaseDirectory, "gestiopro-local.db.rollback")
        val stagedProfile = File(databaseDirectory, "gestiopro-local.db.profile.incoming")
        val profileRollback = File(databaseDirectory, "gestiopro-local.db.profile.rollback")
        val profileRollbackTemp = File(databaseDirectory, "gestiopro-local.db.profile.rollback.tmp")
        val restoreInProgress = File(databaseDirectory, "gestiopro-local.db.restore.in_progress")
        val restoreCommitted = File(databaseDirectory, "gestiopro-local.db.restore.committed")
        val restoreCommitTemp = File(databaseDirectory, "gestiopro-local.db.restore.committed.tmp")
        val wal = File(databaseDirectory, "gestiopro-local.db-wal")
        val shm = File(databaseDirectory, "gestiopro-local.db-shm")

        // Recovery is invoked at process startup, before any new transfer can begin.
        // Remove plaintext remnants first, even if a later database rollback needs attention.
        check(!restorePayload.exists() || restorePayload.delete()) {
            "No se pudo eliminar el archivo temporal sin cifrar de la restauración."
        }
        context.cacheDir.listFiles()?.filter {
            it.isFile && it.name.matches(Regex("gestiopro-backup-[0-9a-fA-F-]{36}\\.(db|zip)"))
        }?.forEach { temporaryBackup ->
            check(temporaryBackup.delete() || !temporaryBackup.exists()) {
                "No se pudo eliminar un archivo temporal sin cifrar del respaldo."
            }
        }
        val backupWorkspace = File(context.noBackupFilesDir, "gestiopro-backup-work")
        backupWorkspace.listFiles()?.filter { temporary ->
            temporary.name.matches(Regex("gestiopro-backup-[0-9a-fA-F-]{36}\\.(db|zip)")) ||
                temporary.name.matches(Regex("gestiopro-backup-verify-[0-9a-fA-F-]{36}\\.(payload|db|json)")) ||
                temporary.name.matches(Regex("gestiopro-backup-verify-[0-9a-fA-F-]{36}-photos"))
        }?.forEach { temporary ->
            check(
                if (temporary.isDirectory) temporary.deleteRecursively()
                else temporary.delete() || !temporary.exists()
            ) {
                "No se pudo eliminar un archivo temporal privado sin cifrar del respaldo."
            }
        }

        if (restoreCommitted.exists() && databaseFile.exists()) {
            // Durable commit marker: finish cleanup and complete photos/profile.
            check(!databaseRollback.exists() || databaseRollback.delete()) {
                "No se pudo limpiar la base anterior después de confirmar la restauración."
            }
            if (!directory.exists() && staged.exists()) {
                check(staged.renameTo(directory)) {
                    "No se pudieron finalizar las fotografías restauradas."
                }
            } else {
                staged.deleteRecursively()
            }
            check(!photoRollback.exists() || photoRollback.deleteRecursively()) {
                "No se pudieron limpiar las fotografías anteriores."
            }
            if (stagedProfile.isFile) {
                BusinessProfile.restoreFromBackup(context, stagedProfile.readText(Charsets.UTF_8))
            }
            profileRollback.delete()
        } else if (restoreInProgress.exists() || restoreCommitted.exists() ||
            restoreCommitTemp.exists()
        ) {
            // No durable commit: roll back every component that had already moved.
            if (databaseRollback.exists()) {
                if (databaseFile.exists()) check(databaseFile.delete()) {
                    "No se pudo retirar la base nueva durante la recuperación."
                }
                wal.delete()
                shm.delete()
                check(databaseRollback.renameTo(databaseFile)) {
                    "No se pudo recuperar la base anterior después de interrumpir la restauración."
                }
            }
            if (photoRollback.exists()) {
                if (directory.exists()) check(directory.deleteRecursively()) {
                    "No se pudieron retirar las fotografías nuevas durante la recuperación."
                }
                check(photoRollback.renameTo(directory)) {
                    "No se pudieron recuperar las fotografías anteriores."
                }
            }
            staged.deleteRecursively()
            stagedProfile.delete()
            if (profileRollback.isFile) {
                BusinessProfile.restoreFromBackup(context, profileRollback.readText(Charsets.UTF_8))
                check(profileRollback.delete()) { "No se pudo recuperar el perfil anterior." }
            }
        } else if (databaseIncoming.exists()) {
            // Compatibility with restore transactions created before the journal.
            if (!databaseFile.exists() && databaseRollback.exists()) {
                wal.delete()
                shm.delete()
                check(databaseRollback.renameTo(databaseFile)) {
                    "No se pudo recuperar la base anterior después de interrumpir la restauración."
                }
            }
            if (!directory.exists() && photoRollback.exists()) {
                check(photoRollback.renameTo(directory)) {
                    "No se pudieron recuperar las fotografías anteriores."
                }
            }
            staged.deleteRecursively()
            stagedProfile.delete()
        } else {
            // Legacy transaction already installed its database; finish its photo/profile swap.
            if (!databaseFile.exists() && databaseRollback.exists()) {
                wal.delete()
                shm.delete()
                check(databaseRollback.renameTo(databaseFile)) {
                    "No se pudo recuperar la base anterior durante la recuperación de la restauración."
                }
            } else if (databaseFile.exists()) {
                check(!databaseRollback.exists() || databaseRollback.delete()) {
                    "No se pudo limpiar la base anterior después de la restauración."
                }
            }
            if (!directory.exists() && staged.exists()) {
                check(staged.renameTo(directory)) {
                    "No se pudieron finalizar las fotografías restauradas."
                }
            } else {
                staged.deleteRecursively()
            }
            check(!photoRollback.exists() || photoRollback.deleteRecursively()) {
                "No se pudieron limpiar las fotografías anteriores después de la restauración."
            }
            if (stagedProfile.isFile) {
                try {
                    BusinessProfile.restoreFromBackup(context, stagedProfile.readText(Charsets.UTF_8))
                } finally {
                    stagedProfile.delete()
                }
            }
        }

        databaseIncoming.delete()
        encryptedIncoming.delete()
        staged.deleteRecursively()
        stagedProfile.delete()
        profileRollback.delete()
        profileRollbackTemp.delete()
        restoreCommitTemp.delete()
        restoreInProgress.delete()
        restoreCommitted.delete()

        // Recover an interrupted single-photo replacement. If the new destination
        // exists, its write completed and the rollback copy is obsolete; otherwise
        // restore the previous image. Abandoned .tmp files are never user-visible.
        directory.listFiles()?.filter { it.isFile }?.forEach { file ->
            val rollbackMatch = Regex("([0-9a-fA-F-]{36})\\.(jpg|png|webp|gif)\\.rollback")
                .matchEntire(file.name)
            if (rollbackMatch != null) {
                val destination = File(
                    directory,
                    "${rollbackMatch.groupValues[1]}.${rollbackMatch.groupValues[2]}"
                )
                if (destination.exists()) {
                    check(file.delete() || !file.exists()) {
                        "No se pudo limpiar una fotografía anterior recuperada."
                    }
                } else {
                    check(file.renameTo(destination)) {
                        "No se pudo recuperar una fotografía interrumpida."
                    }
                }
            } else if (file.name.matches(
                    Regex("[0-9a-fA-F-]{36}\\.(jpg|png|webp|gif)\\.tmp")
                )
            ) {
                check(file.delete() || !file.exists()) {
                    "No se pudo limpiar una fotografía temporal interrumpida."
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
            clipData = ClipData.newUri(context.contentResolver, "Producto PrimordiaSyn", uri)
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

    /** Resolves one product image directly without enumerating every saved photo. */
    fun photoFileForThumbnail(context: Context, productId: String): File? = photoFile(context, productId)

    private fun photoFile(context: Context, productId: String): File? {
        if (!productId.matches(Regex("[0-9a-fA-F-]{36}"))) return null
        val directory = File(context.filesDir, "product_images")
        return listOf("jpg", "png", "webp", "gif")
            .asSequence()
            .map { File(directory, "$productId.$it") }
            .firstOrNull { it.isFile }
    }
}
