package com.gestiopro.app.data.local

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
    private const val FORMAT_VERSION = 1
    private const val ITERATIONS = 600_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val MIN_NEW_PASSPHRASE_LENGTH = 6
    private const val MAX_NEW_PASSPHRASE_LENGTH = 12
    private const val MIN_LEGACY_PASSPHRASE_LENGTH = 6
    private const val MAX_PASSPHRASE_LENGTH = 64
    private const val BUFFER_BYTES = 64 * 1024

    fun encrypt(input: InputStream, output: OutputStream, passphrase: CharArray) {
        val buffer = ByteArray(BUFFER_BYTES)
        try {
            require(
                passphrase.size in MIN_NEW_PASSPHRASE_LENGTH..MAX_NEW_PASSPHRASE_LENGTH &&
                    passphrase.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }
            ) {
                "La contraseña del respaldo debe tener entre 6 y 12 caracteres alfanuméricos."
            }
            val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
            val nonce = ByteArray(NONCE_BYTES).also(SecureRandom()::nextBytes)
            val cipher = cipher(Cipher.ENCRYPT_MODE, passphrase, salt, nonce)
            val header = DataOutputStream(output)
            header.write(MAGIC)
            header.writeInt(FORMAT_VERSION)
            header.writeInt(ITERATIONS)
            header.write(salt)
            header.write(nonce)
            header.flush()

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
            require(passphrase.size in MIN_LEGACY_PASSPHRASE_LENGTH..MAX_PASSPHRASE_LENGTH) {
                "La contraseña del respaldo debe tener entre 6 y 64 caracteres."
            }
            val header = DataInputStream(input)
            val magic = ByteArray(MAGIC.size)
            header.readFully(magic)
            require(magic.contentEquals(MAGIC)) { "El archivo no es un respaldo cifrado de GestiónPro." }
            val version = header.readInt()
            require(version == FORMAT_VERSION) { "La versión del respaldo no es compatible." }
            val iterations = header.readInt()
            require(iterations in 100_000..1_000_000) { "El respaldo contiene parámetros de cifrado no permitidos." }
            val salt = ByteArray(SALT_BYTES).also(header::readFully)
            val nonce = ByteArray(NONCE_BYTES).also(header::readFully)
            val cipher = cipher(Cipher.DECRYPT_MODE, passphrase, salt, nonce, iterations)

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

    private fun cipher(
        mode: Int,
        passphrase: CharArray,
        salt: ByteArray,
        nonce: ByteArray,
        iterations: Int = ITERATIONS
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
            }
        } finally {
            keyBytes.fill(0)
        }
    }
}
