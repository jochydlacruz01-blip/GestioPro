package com.gestiopro.app.data.local

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable authenticated backup encryption.
 *
 * A user-supplied passphrase derives the AES key, so a backup can be restored
 * on another device without exporting an Android Keystore key. The salt and
 * nonce are stored in the file header; the encrypted payload is authenticated
 * by AES-GCM. Never log or persist the passphrase.
 */
internal object BackupEncryption {
    private val MAGIC = byteArrayOf(0x47, 0x50, 0x42, 0x4B, 0x41, 0x50, 0x31, 0x00) // GPBKAP1\0
    private const val FORMAT_VERSION = 2
    private const val LEGACY_FORMAT_VERSION = 1
    private const val ITERATIONS = 600_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val NEW_PASSPHRASE_LENGTH = 6
    private const val MIN_LEGACY_PASSPHRASE_LENGTH = 6
    private const val MAX_PASSPHRASE_LENGTH = 64
    private const val BUFFER_BYTES = 64 * 1024

    fun encrypt(input: InputStream, output: OutputStream, passphrase: CharArray) {
        val buffer = ByteArray(BUFFER_BYTES)
        try {
            require(
                passphrase.size == NEW_PASSPHRASE_LENGTH &&
                    passphrase.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
            ) {
                "El PIN del respaldo debe tener exactamente 6 caracteres alfanuméricos."
            }
            val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
            val nonce = ByteArray(NONCE_BYTES).also(SecureRandom()::nextBytes)
            val headerBytes = buildHeader(salt, nonce)
            val cipher = cipher(
                Cipher.ENCRYPT_MODE, passphrase, salt, nonce,
                authenticatedHeader = headerBytes
            )
            output.write(headerBytes)

            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                cipher.update(buffer, 0, count)?.let(output::write)
            }
            output.write(cipher.doFinal())
            output.flush()
        } finally {
            buffer.fill(0)
            passphrase.fill(0.toChar())
        }
    }

    fun decrypt(input: InputStream, output: OutputStream, passphrase: CharArray) {
        val buffer = ByteArray(BUFFER_BYTES)
        try {
            // Before portable password encryption was introduced, GestioPro exported
            // the Room database as a plain SQLite file. Accept only its exact SQLite
            // signature as this legacy format; arbitrary files must never bypass auth.
            val buffered = if (input.markSupported()) input else input.buffered()
            val sqliteMagic = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
            val prefixSize = maxOf(MAGIC.size, sqliteMagic.size)
            buffered.mark(prefixSize)
            val prefix = ByteArray(prefixSize)
            var prefixCount = 0
            while (prefixCount < prefix.size) {
                val count = buffered.read(prefix, prefixCount, prefix.size - prefixCount)
                if (count < 0) break
                if (count == 0) continue
                prefixCount += count
            }
            buffered.reset()
            if (prefixCount == sqliteMagic.size && prefix.contentEquals(sqliteMagic)) {
                var total = 0L
                while (true) {
                    val count = buffered.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    total += count
                    require(total <= 1_000_000_000L) {
                        "El respaldo antiguo supera el tamaño máximo permitido."
                    }
                    output.write(buffer, 0, count)
                }
                output.flush()
                return
            }
            require(passphrase.size in MIN_LEGACY_PASSPHRASE_LENGTH..MAX_PASSPHRASE_LENGTH) {
                "Este respaldo requiere la contraseña con la que fue creado."
            }
            val header = DataInputStream(buffered)
            val magic = ByteArray(MAGIC.size)
            header.readFully(magic)
            require(magic.contentEquals(MAGIC)) { "El archivo no es un respaldo cifrado de GestiónPro ni una base SQLite antigua válida." }
            val version = header.readInt()
            require(version == FORMAT_VERSION || version == LEGACY_FORMAT_VERSION) {
                "La versión del respaldo no es compatible."
            }
            val iterations = header.readInt()
            require(iterations in 100_000..1_000_000) { "El respaldo contiene parámetros de cifrado no permitidos." }
            val salt = ByteArray(SALT_BYTES).also(header::readFully)
            val nonce = ByteArray(NONCE_BYTES).also(header::readFully)
            // Version 2 authenticates the complete header as GCM AAD. Version 1
            // remains readable for existing customer backups, but is never emitted.
            val authenticatedHeader = if (version == FORMAT_VERSION) {
                buildHeader(salt, nonce, version, iterations)
            } else {
                null
            }
            val cipher = cipher(
                Cipher.DECRYPT_MODE, passphrase, salt, nonce, iterations, authenticatedHeader
            )

            while (true) {
                val count = header.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                cipher.update(buffer, 0, count)?.let(output::write)
            }

            // GCM authenticates the complete ciphertext here. A wrong password,
            // truncated file, or modified tag must fail before restore can install it.
            try {
                output.write(cipher.doFinal())
            } catch (error: AEADBadTagException) {
                throw SecurityException("La contraseña es incorrecta o el respaldo fue alterado.", error)
            }
            output.flush()
        } finally {
            buffer.fill(0)
            passphrase.fill(0.toChar())
        }
    }

    private fun buildHeader(
        salt: ByteArray,
        nonce: ByteArray,
        version: Int = FORMAT_VERSION,
        iterations: Int = ITERATIONS
    ): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { header ->
            header.write(MAGIC)
            header.writeInt(version)
            header.writeInt(iterations)
            header.write(salt)
            header.write(nonce)
        }
    }.toByteArray()

    private fun cipher(
        mode: Int,
        passphrase: CharArray,
        salt: ByteArray,
        nonce: ByteArray,
        iterations: Int = ITERATIONS,
        authenticatedHeader: ByteArray? = null
    ): Cipher {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        val keyBytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonce))
                authenticatedHeader?.let(::updateAAD)
            }
        } finally {
            keyBytes.fill(0)
        }
    }
}
