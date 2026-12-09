package com.gestiopro.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.os.StatFs
import android.util.Base64
import android.util.Log
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Protects the Room database with SQLCipher. The random database passphrase is
 * wrapped by an AES-GCM key held by Android Keystore; only the wrapped value is
 * persisted in private app preferences.
 *
 * The plaintext-to-encrypted transition is journaled and uses same-directory
 * renames so an interrupted process can restore the original database or
 * finish a verified swap without discarding user data.
 */
internal object DatabaseEncryption {
    private const val KEY_ALIAS = "gestiopro.database.wrap.v1"
    private const val PREFS = "database_encryption"
    private const val PREF_IV = "wrapped_key_iv"
    private const val PREF_CIPHERTEXT = "wrapped_database_key"
    private const val PREF_ENCRYPTED = "database_encrypted"
    private const val PREF_INITIALIZATION_PENDING = "database_initialization_pending"
    private const val PREF_PHASE = "migration_phase"
    private const val PHASE_SWAP = "swap_started"
    private const val GCM_TAG_BITS = 128
    private val lock = Any()

    fun markDatabaseReady(context: Context) = synchronized(lock) {
        val preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        check(preferences.edit().remove(PREF_INITIALIZATION_PENDING).commit()) {
            "No se pudo confirmar la inicialización de la base de datos."
        }
    }

    fun prepare(context: Context, databaseName: String): ByteArray = synchronized(lock) {
        System.loadLibrary("sqlcipher")
        val app = context.applicationContext
        val preferences = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val passphrase = loadOrCreatePassphrase(preferences)

        app.cacheDir.listFiles()
            ?.filter { it.name.startsWith("gestiopro-backup-") && it.name.endsWith(".db") }
            ?.forEach { it.delete() }
        val database = app.getDatabasePath(databaseName)
        val temporary = File(database.parentFile, "$databaseName.encrypted.tmp")
        val rollback = File(database.parentFile, "$databaseName.plaintext.rollback")

        recoverInterruptedSwap(database, temporary, rollback, passphrase, preferences)

        if (preferences.getBoolean(PREF_ENCRYPTED, false)) {
            if (database.exists() && database.length() == 0L) {
                check(database.delete()) { "No se pudo retirar un archivo SQLCipher vacío de una inicialización interrumpida." }
            }
            if (!database.exists()) {
                check(
                    canInitializeMissingEncryptedDatabase(
                        encryptedMarker = true,
                        initializationPending = preferences.getBoolean(PREF_INITIALIZATION_PENDING, false)
                    )
                ) {
                    "La base de datos cifrada no aparece en el almacenamiento. Por seguridad, no se creará una base vacía ni se sobrescribirán los datos."
                }
            } else if (!canOpenEncryptedDatabase(database, passphrase)) {
                throw IllegalStateException(
                    "No se pudo abrir la base de datos cifrada. Los datos originales se conservaron; no se creará una base vacía."
                )
            } else {
                // A valid existing encrypted database proves initialization completed.
                preferences.edit().remove(PREF_INITIALIZATION_PENDING).commit()
            }
            return@synchronized passphrase
        }

        if (!database.exists()) {
            check(preferences.edit()
                .putBoolean(PREF_ENCRYPTED, true)
                .putBoolean(PREF_INITIALIZATION_PENDING, true)
                .commit()) {
                "No se pudo guardar el estado de inicialización segura de la base de datos."
            }
            return@synchronized passphrase
        }

        database.parentFile?.let { check(it.exists() || it.mkdirs()) }
        check(!temporary.exists() || temporary.delete()) {
            "No se pudo limpiar una migración cifrada temporal anterior."
        }

        exportPlaintextDatabase(database, temporary, passphrase)
        syncFile(temporary)
        check(isValidEncryptedDatabase(temporary, passphrase)) {
            "La verificación de integridad de la copia cifrada falló. La base original permanece intacta."
        }

        check(preferences.edit().putString(PREF_PHASE, PHASE_SWAP).commit()) {
            "No se pudo registrar la fase de migración segura."
        }

        try {
            check(!rollback.exists() || rollback.delete()) {
                "No se pudo preparar la recuperación de la base de datos."
            }
            check(database.renameTo(rollback)) {
                "No se pudo apartar la base original para proteger la migración."
            }
            check(temporary.renameTo(database)) {
                "No se pudo instalar la base cifrada; se restaurará la base original."
            }
            syncFile(database)
            check(isValidEncryptedDatabase(database, passphrase)) {
                "La base cifrada instalada no superó la verificación."
            }
            check(preferences.edit()
                .putBoolean(PREF_ENCRYPTED, true)
                .remove(PREF_PHASE)
                .commit()) {
                "No se pudo confirmar el estado final del cifrado."
            }
        } catch (failure: Exception) {
            if (rollback.exists()) {
                if (database.exists()) database.delete()
                check(rollback.renameTo(database)) {
                    "Falló la migración y tampoco se pudo restaurar la base original. No se debe borrar ningún archivo de datos."
                }
            }
            temporary.delete()
            preferences.edit().remove(PREF_PHASE).commit()
            throw failure
        }
        // A leftover rollback is harmless after the encrypted file is verified and
        // the encrypted marker is committed; startup recovery retries this cleanup.
        rollback.delete()
        deleteSidecars(database)
        passphrase
    }

    /**
     * Creates a portable plaintext SQLite snapshot for the existing password-encrypted
     * backup container. The temporary file remains in the app-private cache and is
     * removed by DatabaseTransfer after the encrypted archive is written.
     */
    fun exportPlaintextBackup(context: Context, destination: File) = synchronized(lock) {
        System.loadLibrary("sqlcipher")
        val preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val passphrase = loadOrCreatePassphrase(preferences)
        val source = context.getDatabasePath("gestiopro-local.db")
        try {
            check(source.isFile && source.canRead()) {
                "La base de datos original no existe o no se puede leer desde el almacenamiento privado."
            }
            check(isValidEncryptedDatabase(source, passphrase)) {
                "La base cifrada no superó la validación antes de crear el respaldo."
            }
            // Read the persistent journal mode before opening SQLCipher for export.
            // Restore WAL afterwards if the export connection changes it.
            val originalJournalMode = readEncryptedJournalMode(source, passphrase)
            val destinationDirectory = destination.absoluteFile.parentFile
                ?: error("No se encontró el directorio temporal del respaldo.")
            check(destinationDirectory.isDirectory || destinationDirectory.mkdirs()) {
                "No se pudo crear el directorio temporal privado del respaldo."
            }
            check(destinationDirectory.canWrite()) {
                "Android no permite escribir en el directorio temporal del respaldo."
            }
            val availableBytes = StatFs(destinationDirectory.absolutePath).availableBytes
            val minimumRequiredBytes = source.length() + 16L * 1024L * 1024L
            check(availableBytes >= minimumRequiredBytes) {
                "No hay espacio suficiente para preparar el respaldo: disponibles=${availableBytes} bytes, " +
                    "mínimo estimado=${minimumRequiredBytes} bytes."
            }
            val writeProbe = File(destinationDirectory, ".backup-write-test-${java.util.UUID.randomUUID()}")
            try {
                check(writeProbe.createNewFile()) {
                    "No se pudo crear un archivo temporal para preparar el respaldo."
                }
            } finally {
                writeProbe.delete()
            }
            if (destination.exists()) check(destination.delete()) {
                "No se pudo retirar una copia temporal anterior del respaldo."
            }
            // ATTACH DATABASE creates a new SQLite database when the path does not
            // exist. Do not pre-create a zero-byte file: let SQLCipher own creation
            // of the destination and report any genuine filesystem/open failure.
            val destinationFile = destination.canonicalFile
            check(!destinationFile.exists()) {
                "La ruta temporal del respaldo ya existe y no se puede reutilizar: ${destinationFile.path}"
            }
            check(destinationDirectory.isDirectory && destinationDirectory.canWrite()) {
                "El directorio temporal del respaldo no permite escritura: ${destinationDirectory.path}"
            }
            val database = SQLiteDatabase.openDatabase(
                source.absolutePath,
                passphrase,
                null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY,
                null,
                null
            )
            try {
                database.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { cursor ->
                    check(cursor.moveToFirst()) { "No se pudo verificar el registro de transacciones antes del respaldo." }
                    val busy = cursor.getInt(0)
                    val logFrames = cursor.getInt(1)
                    val checkpointedFrames = cursor.getInt(2)
                    check(busy == 0 && (logFrames < 0 || checkpointedFrames >= logFrames)) {
                        "No se pudieron consolidar todas las transacciones antes del respaldo."
                    }
                }
                val userVersion = readPragmaInt(database, "user_version")
                val applicationId = readPragmaInt(database, "application_id")
                try {
                    database.execSQL(
                        "ATTACH DATABASE ? AS plaintext KEY ''",
                        arrayOf(destinationFile.path)
                    )
                } catch (failure: Exception) {
                    val causeDetails = failure.javaClass.simpleName + ": " +
                        (failure.message ?: "la biblioteca no proporcionó un mensaje adicional")
                    val stackTrace = StringWriter().also { writer ->
                        failure.printStackTrace(PrintWriter(writer))
                    }.toString()
                    Log.e(
                        "GestioProBackup",
                        "Falló ATTACH DATABASE. origen=${source.absolutePath}, " +
                            "destino=${destinationFile.path}, espacioDisponible=${StatFs(destinationDirectory.absolutePath).availableBytes}",
                        failure
                    )
                    throw IllegalStateException(
                        "SQLCipher no pudo abrir el archivo temporal del respaldo " +
                            "(causa=$causeDetails; origen=${source.absolutePath}, " +
                            "origenExiste=${source.isFile}, origenLegible=${source.canRead()}, " +
                            "origenBytes=${source.length()}, ruta=${destinationFile.path}, " +
                            "existe=${destinationFile.exists()}, " +
                            "directorioExiste=${destinationDirectory.isDirectory}, " +
                            "directorioEscribible=${destinationDirectory.canWrite()}, " +
                            "archivoEscribible=${destinationFile.canWrite()}, " +
                            "tamaño=${destinationFile.length()}, espacioDisponible=${StatFs(destinationDirectory.absolutePath).availableBytes} bytes, " +
                            "traza=${stackTrace.take(6000)}).",
                        failure
                    )
                }
                try {
                    database.rawQuery("SELECT sqlcipher_export('plaintext')", null).use {
                        check(it.moveToFirst()) { "No se pudo preparar la copia portable del respaldo." }
                    }
                    database.execSQL("PRAGMA plaintext.user_version = $userVersion")
                    database.execSQL("PRAGMA plaintext.application_id = $applicationId")
                } finally {
                    database.execSQL("DETACH DATABASE plaintext")
                }
            } finally {
                try {
                    if (originalJournalMode == "wal") {
                        database.rawQuery("PRAGMA journal_mode=WAL", null).use { cursor ->
                            check(cursor.moveToFirst() && cursor.getString(0).equals("wal", ignoreCase = true)) {
                                "No se pudo restaurar el modo WAL original de la base después de exportar el respaldo."
                            }
                        }
                    }
                } finally {
                    database.close()
                }
            }

            check(destinationFile.isFile && destinationFile.length() > 0L) {
                "SQLCipher terminó la exportación sin generar un archivo SQLite portable válido."
            }
            val plain = android.database.sqlite.SQLiteDatabase.openDatabase(
                destinationFile.path,
                null,
                android.database.sqlite.SQLiteDatabase.OPEN_READONLY
            )
            try {
                plain.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    check(cursor.moveToFirst() && cursor.getString(0) == "ok") {
                        "La copia portable del respaldo no superó la integridad SQLite."
                    }
                }
            } finally {
                plain.close()
            }
        } catch (failure: Exception) {
            destination.delete()
            throw failure
        } finally {
            passphrase.fill(0)
        }
    }

    /**
     * Builds a verified encrypted sibling for an imported plaintext backup.
     * The source remains untouched until DatabaseTransfer commits the full
     * database/photos/profile restore transaction.
     */
    fun encryptImportedDatabase(context: Context, file: File): File = synchronized(lock) {
        System.loadLibrary("sqlcipher")
        val preferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val passphrase = loadOrCreatePassphrase(preferences)
        val encrypted = File(file.parentFile, file.name + ".encrypted")
        val temporary = File(file.parentFile, file.name + ".encrypted.tmp")
        try {
            if (isValidEncryptedDatabase(file, passphrase)) return@synchronized file
            check(file.exists()) { "No existe la base de datos de respaldo que se va a cifrar." }
            check(!temporary.exists() || temporary.delete())
            check(!encrypted.exists() || encrypted.delete())
            exportPlaintextDatabase(file, temporary, passphrase)
            syncFile(temporary)
            check(isValidEncryptedDatabase(temporary, passphrase)) {
                "La copia restaurada no superó la verificación de cifrado."
            }
            check(temporary.renameTo(encrypted)) {
                "No se pudo preparar la copia cifrada para la restauración."
            }
            check(isValidEncryptedDatabase(encrypted, passphrase)) {
                "La copia cifrada preparada no superó la verificación final."
            }
            encrypted
        } finally {
            temporary.delete()
            passphrase.fill(0)
        }
    }

    private fun loadOrCreatePassphrase(preferences: android.content.SharedPreferences): ByteArray {
        val ivText = preferences.getString(PREF_IV, null)
        val encryptedText = preferences.getString(PREF_CIPHERTEXT, null)
        if (ivText != null || encryptedText != null) {
            check(ivText != null && encryptedText != null) {
                "El material de cifrado está incompleto. La base de datos no se modificará."
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                wrappingKey(),
                GCMParameterSpec(GCM_TAG_BITS, Base64.decode(ivText, Base64.NO_WRAP))
            )
            return try {
                cipher.doFinal(Base64.decode(encryptedText, Base64.NO_WRAP))
            } catch (failure: AEADBadTagException) {
                throw IllegalStateException(
                    "La clave protegida de la base de datos no se pudo validar. No se generará otra clave ni se sobrescribirán los datos.",
                    failure
                )
            }
        }

        val entropy = ByteArray(32).also(SecureRandom()::nextBytes)
        val randomPassphrase = Base64.encodeToString(entropy, Base64.URL_SAFE or Base64.NO_WRAP).toByteArray(StandardCharsets.US_ASCII)
        entropy.fill(0)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
        val encrypted = cipher.doFinal(randomPassphrase)
        val saved = preferences.edit()
            .putString(PREF_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(PREF_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .commit()
        check(saved) { "No se pudo proteger la clave de la base de datos." }
        return randomPassphrase
    }

    private fun wrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    internal fun exportPlaintextDatabase(source: File, destination: File, passphrase: ByteArray) {
        check(source.isFile && source.canRead()) {
            "La base de datos de origen no existe o no se puede leer; no se creará una base vacía durante la exportación."
        }
        val destinationDirectory = destination.absoluteFile.parentFile
            ?: error("No se encontró el directorio de destino de la base cifrada.")
        check(destinationDirectory.isDirectory || destinationDirectory.mkdirs()) {
            "No se pudo crear el directorio de destino de la base cifrada."
        }
        val database = SQLiteDatabase.openDatabase(
            source.absolutePath,
            byteArrayOf(),
            null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY,
            null,
            null
        )
        try {
            database.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { cursor ->
                check(cursor.moveToFirst()) { "No se pudo verificar el registro de transacciones original." }
                val busy = cursor.getInt(0)
                val logFrames = cursor.getInt(1)
                val checkpointedFrames = cursor.getInt(2)
                check(busy == 0 && (logFrames < 0 || checkpointedFrames >= logFrames)) {
                    "No se pudieron consolidar todas las transacciones pendientes de la base original."
                }
            }
            database.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
            val userVersion = readPragmaInt(database, "user_version")
            val applicationId = readPragmaInt(database, "application_id")
            database.execSQL(
                "ATTACH DATABASE ? AS encrypted KEY ?",
                arrayOf(destination.absolutePath, String(passphrase, StandardCharsets.UTF_8))
            )
            try {
                database.rawQuery("SELECT sqlcipher_export('encrypted')", null).use {
                    check(it.moveToFirst()) { "SQLCipher no pudo exportar la base de datos." }
                }
                database.execSQL("PRAGMA encrypted.user_version = $userVersion")
                database.execSQL("PRAGMA encrypted.application_id = $applicationId")
            } finally {
                database.execSQL("DETACH DATABASE encrypted")
            }
        } finally {
            database.close()
        }
    }

    private fun readPragmaInt(database: SQLiteDatabase, pragma: String): Int {
        require(pragma == "user_version" || pragma == "application_id")
        return database.rawQuery("PRAGMA $pragma", null).use { cursor ->
            check(cursor.moveToFirst()) { "No se pudo leer el metadato $pragma de SQLite." }
            cursor.getInt(0)
        }
    }

    private fun canOpenEncryptedDatabase(file: File, passphrase: ByteArray): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        return try {
            val encrypted = SQLiteDatabase.openDatabase(
                file.absolutePath,
                passphrase,
                null,
                SQLiteDatabase.OPEN_READWRITE,
                null,
                null
            )
            try {
                encrypted.rawQuery("SELECT count(*) FROM sqlite_master", null).use {
                    it.moveToFirst()
                }
            } finally {
                encrypted.close()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun readEncryptedJournalMode(file: File, passphrase: ByteArray): String {
        val database = SQLiteDatabase.openDatabase(
            file.absolutePath,
            passphrase,
            null,
            SQLiteDatabase.OPEN_READONLY,
            null,
            null
        )
        return try {
            database.rawQuery("PRAGMA journal_mode", null).use { cursor ->
                check(cursor.moveToFirst()) { "No se pudo leer el modo de diario de la base cifrada." }
                cursor.getString(0).lowercase()
            }
        } finally {
            database.close()
        }
    }

    private fun isValidEncryptedDatabase(file: File, passphrase: ByteArray): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        return try {
            val encrypted = SQLiteDatabase.openDatabase(
                file.absolutePath,
                passphrase,
                null,
                SQLiteDatabase.OPEN_READONLY,
                null,
                null
            )
            try {
                encrypted.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    cursor.moveToFirst() && cursor.getString(0) == "ok"
                }
            } finally {
                encrypted.close()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun recoverInterruptedSwap(
        database: File,
        temporary: File,
        rollback: File,
        passphrase: ByteArray,
        preferences: android.content.SharedPreferences
    ) {
        if (preferences.getString(PREF_PHASE, null) == PHASE_SWAP) {
            if (database.exists() && isValidEncryptedDatabase(database, passphrase)) {
                check(preferences.edit().putBoolean(PREF_ENCRYPTED, true).remove(PREF_PHASE).commit()) {
                    "No se pudo finalizar la recuperación del cifrado."
                }
                check(!rollback.exists() || rollback.delete()) {
                    "No se pudo limpiar la copia temporal después de recuperar el cifrado."
                }
            } else if (rollback.exists()) {
                if (database.exists()) check(database.delete()) {
                    "No se pudo retirar una copia cifrada incompleta."
                }
                check(rollback.renameTo(database)) {
                    "No se pudo restaurar la base original después de una interrupción."
                }
                preferences.edit().remove(PREF_PHASE).commit()
            } else {
                preferences.edit().remove(PREF_PHASE).commit()
            }
        } else if (preferences.getBoolean(PREF_ENCRYPTED, false) && rollback.exists()) {
            check(rollback.delete()) { "No se pudo limpiar una copia de recuperación obsoleta." }
        }
        if (temporary.exists()) check(temporary.delete()) {
            "No se pudo limpiar una base temporal incompleta."
        }
    }

    private fun syncFile(file: File) {
        RandomAccessFile(file, "rw").use { it.fd.sync() }
    }

    private fun deleteSidecars(database: File) {
        listOf(File(database.path + "-wal"), File(database.path + "-shm")).forEach { sidecar ->
            if (sidecar.exists()) check(sidecar.delete()) {
                "No se pudo limpiar un archivo auxiliar de SQLite después de consolidar la base."
            }
        }
    }
}


/**
 * A missing database may be created only during the first encrypted initialization.
 * Once encryption has been committed, a missing file is treated as data loss and
 * startup must fail closed instead of silently creating an empty Room database.
 */
internal fun canInitializeMissingEncryptedDatabase(
    encryptedMarker: Boolean,
    initializationPending: Boolean
): Boolean = !encryptedMarker || initializationPending
