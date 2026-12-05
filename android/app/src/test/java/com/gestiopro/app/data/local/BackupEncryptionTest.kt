package com.gestiopro.app.data.local

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BackupEncryptionTest {
    @Test
    fun encryptedBackupRoundTripsAcrossMultipleStreamingChunks() {
        val original = ByteArray(200_000) { index -> (index % 251).toByte() }
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(original), encrypted, "Clave-segura-2026".toCharArray())

        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "Clave-segura-2026".toCharArray())

        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun emptyBackupRoundTrips() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(byteArrayOf()), encrypted, "Clave-segura-2026".toCharArray())

        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "Clave-segura-2026".toCharArray())

        assertArrayEquals(byteArrayOf(), restored.toByteArray())
    }

    @Test
    fun wrongPassphraseIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(ByteArray(100_000) { it.toByte() }), encrypted, "Clave-segura-2026".toCharArray())

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), ByteArrayOutputStream(), "Otra-clave-incorrecta".toCharArray())
        }
    }

    @Test
    fun modifiedCiphertextIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("datos financieros".toByteArray()), encrypted, "Clave-segura-2026".toCharArray())
        val corrupted = encrypted.toByteArray().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(corrupted), ByteArrayOutputStream(), "Clave-segura-2026".toCharArray())
        }
    }

    @Test
    fun truncatedCiphertextIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(ByteArray(150_000) { (it % 239).toByte() }), encrypted, "Clave-segura-2026".toCharArray())
        val truncated = encrypted.toByteArray().copyOf(encrypted.size() - 1)

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(truncated), ByteArrayOutputStream(), "Clave-segura-2026".toCharArray())
        }
    }

    @Test
    fun shortPassphraseIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.encrypt(ByteArrayInputStream(byteArrayOf(1)), ByteArrayOutputStream(), "corta".toCharArray())
        }
    }

    @Test
    fun invalidBackupHeaderIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(ByteArray(64)), ByteArrayOutputStream(), "Clave-segura-2026".toCharArray())
        }
    }
}
