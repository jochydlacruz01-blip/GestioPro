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
        BackupEncryption.encrypt(ByteArrayInputStream(original), encrypted, "Ab3#Xy789012".toCharArray())

        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "Ab3#Xy789012".toCharArray())

        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun emptyBackupRoundTrips() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(byteArrayOf()), encrypted, "Ab3#Xy789012".toCharArray())

        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "Ab3#Xy789012".toCharArray())

        assertArrayEquals(byteArrayOf(), restored.toByteArray())
    }

    @Test
    fun wrongPassphraseIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(ByteArray(100_000) { it.toByte() }), encrypted, "Ab3#Xy789012".toCharArray())

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), ByteArrayOutputStream(), "Z9!qWe789012".toCharArray())
        }
    }

    @Test
    fun modifiedCiphertextIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("datos financieros".toByteArray()), encrypted, "Ab3#Xy789012".toCharArray())
        val corrupted = encrypted.toByteArray().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(corrupted), ByteArrayOutputStream(), "Ab3#Xy789012".toCharArray())
        }
    }

    @Test
    fun truncatedCiphertextIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(ByteArray(150_000) { (it % 239).toByte() }), encrypted, "Ab3#Xy789012".toCharArray())
        val truncated = encrypted.toByteArray().copyOf(encrypted.size() - 1)

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(truncated), ByteArrayOutputStream(), "Ab3#Xy789012".toCharArray())
        }
    }

    @Test
    fun newBackupsRejectPasswordsShorterThanTwelveCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.encrypt(ByteArrayInputStream(byteArrayOf(1)), ByteArrayOutputStream(), "Ab3#Xy78901".toCharArray())
        }
    }

    @Test
    fun newBackupsRejectPasswordsLongerThanSixtyFourCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.encrypt(ByteArrayInputStream(byteArrayOf(1)), ByteArrayOutputStream(), "A".repeat(65).toCharArray())
        }
    }

    @Test
    fun decryptionRejectsPasswordsShorterThanSixCharacters() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("respaldo".toByteArray()), encrypted, "Ab3#Xy789012".toCharArray())

        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), ByteArrayOutputStream(), "abc12".toCharArray())
        }
    }

    @Test
    fun decryptionRejectsPasswordsLongerThanSixtyFourCharacters() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("respaldo".toByteArray()), encrypted, "Ab3#Xy789012".toCharArray())

        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), ByteArrayOutputStream(), "A".repeat(65).toCharArray())
        }
    }

    @Test
    fun twelveCharacterPasswordIsAcceptedForNewBackupEncryptionAndDecryption() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("respaldo".toByteArray()), encrypted, "Ab3#Xy789012".toCharArray())
        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "Ab3#Xy789012".toCharArray())
        assertArrayEquals("respaldo".toByteArray(), restored.toByteArray())
    }

    @Test
    fun legacySixCharacterBackupCanStillBeRestored() {
        val original = "respaldo antiguo".toByteArray()
        val salt = ByteArray(16) { it.toByte() }
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val spec = javax.crypto.spec.PBEKeySpec("Ab3#Xy789012".toCharArray(), salt, 600_000, 256)
        val keyBytes = try {
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(keyBytes, "AES"), javax.crypto.spec.GCMParameterSpec(128, nonce))
        keyBytes.fill(0)
        val legacy = ByteArrayOutputStream()
        java.io.DataOutputStream(legacy).use { header ->
            header.write(byteArrayOf(0x47, 0x50, 0x42, 0x4B, 0x41, 0x50, 0x31, 0x00))
            header.writeInt(1)
            header.writeInt(600_000)
            header.write(salt)
            header.write(nonce)
            header.write(cipher.doFinal(original))
        }

        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(legacy.toByteArray()), restored, "Ab3#Xy789012".toCharArray())
        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun invalidBackupHeaderIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(ByteArray(64)), ByteArrayOutputStream(), "Ab3#Xy789012".toCharArray())
        }
    }
}
