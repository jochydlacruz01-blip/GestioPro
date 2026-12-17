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
        BackupEncryption.encrypt(ByteArrayInputStream(original), encrypted, "123456".toCharArray())

        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "123456".toCharArray())

        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun emptyBackupRoundTrips() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(byteArrayOf()), encrypted, "123456".toCharArray())

        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "123456".toCharArray())

        assertArrayEquals(byteArrayOf(), restored.toByteArray())
    }

    @Test
    fun wrongPassphraseIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(ByteArray(100_000) { it.toByte() }), encrypted, "123456".toCharArray())

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), ByteArrayOutputStream(), "654321".toCharArray())
        }
    }

    @Test
    fun modifiedCiphertextIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("datos financieros".toByteArray()), encrypted, "123456".toCharArray())
        val corrupted = encrypted.toByteArray().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(corrupted), ByteArrayOutputStream(), "123456".toCharArray())
        }
    }

    @Test
    fun modifiedKdfParametersInBackupHeaderAreRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(
            ByteArrayInputStream("datos financieros".toByteArray()),
            encrypted,
            "123456".toCharArray()
        )
        // Header layout: 8-byte magic, 4-byte version, then 4-byte iteration count.
        // Downgrading the KDF cost must invalidate the authenticated GCM header.
        val tamperedHeader = encrypted.toByteArray().also {
            java.nio.ByteBuffer.wrap(it).putInt(12, 100_000)
        }

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(
                ByteArrayInputStream(tamperedHeader),
                ByteArrayOutputStream(),
                "123456".toCharArray()
            )
        }
    }

    @Test
    fun truncatedCiphertextIsRejected() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream(ByteArray(150_000) { (it % 239).toByte() }), encrypted, "123456".toCharArray())
        val truncated = encrypted.toByteArray().copyOf(encrypted.size() - 1)

        assertThrows(Exception::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(truncated), ByteArrayOutputStream(), "123456".toCharArray())
        }
    }

    @Test
    fun newBackupsRequireExactlySixAlphanumericCharacters() {
        listOf("12345", "1234567", "Ab3xY9Cd4Ef8", "Ab3#Y9", "ábc123").forEach { password ->
            assertThrows(IllegalArgumentException::class.java) {
                BackupEncryption.encrypt(ByteArrayInputStream(byteArrayOf(1)), ByteArrayOutputStream(), password.toCharArray())
            }
        }
    }

    @Test
    fun newBackupsAcceptExactlySixAlphanumericCharacters() {
        listOf("Ab3xY9", "123456").forEach { password ->
            val encrypted = ByteArrayOutputStream()
            BackupEncryption.encrypt(ByteArrayInputStream("respaldo".toByteArray()), encrypted, password.toCharArray())
            val restored = ByteArrayOutputStream()
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, password.toCharArray())
            assertArrayEquals("respaldo".toByteArray(), restored.toByteArray())
        }
    }

    @Test
    fun decryptionRejectsPasswordsShorterThanSixCharacters() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("respaldo".toByteArray()), encrypted, "123456".toCharArray())

        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), ByteArrayOutputStream(), "12345".toCharArray())
        }
    }

    @Test
    fun encryptedBackupCannotBeRestoredWithAnEmptyPassword() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("respaldo protegido".toByteArray()), encrypted, "123456".toCharArray())

        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(
                ByteArrayInputStream(encrypted.toByteArray()),
                ByteArrayOutputStream(),
                charArrayOf()
            )
        }
    }

    @Test
    fun decryptionRejectsPasswordsLongerThanSixtyFourCharacters() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("respaldo".toByteArray()), encrypted, "123456".toCharArray())

        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), ByteArrayOutputStream(), "A".repeat(65).toCharArray())
        }
    }

    @Test
    fun sixDigitPinIsAcceptedForNewBackupEncryptionAndDecryption() {
        val encrypted = ByteArrayOutputStream()
        BackupEncryption.encrypt(ByteArrayInputStream("respaldo".toByteArray()), encrypted, "123456".toCharArray())
        val restored = ByteArrayOutputStream()
        BackupEncryption.decrypt(ByteArrayInputStream(encrypted.toByteArray()), restored, "123456".toCharArray())
        assertArrayEquals("respaldo".toByteArray(), restored.toByteArray())
    }

    @Test
    fun legacySixCharacterBackupCanStillBeRestored() {
        val original = "respaldo antiguo".toByteArray()
        val salt = ByteArray(16) { it.toByte() }
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val spec = javax.crypto.spec.PBEKeySpec("Ab3#Xy".toCharArray(), salt, 600_000, 256)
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
        BackupEncryption.decrypt(ByteArrayInputStream(legacy.toByteArray()), restored, "Ab3#Xy".toCharArray())
        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun legacyPlainSqliteBackupCanBeRestoredWithoutPassword() {
        val original = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) +
            ByteArray(256) { (it % 127).toByte() }
        val restored = ByteArrayOutputStream()

        BackupEncryption.decrypt(
            ByteArrayInputStream(original),
            restored,
            charArrayOf()
        )

        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun legacySqliteSignatureIsDetectedWhenInputReturnsShortReads() {
        val original = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) +
            ByteArray(128) { (it % 101).toByte() }
        val shortReadInput = object : java.io.ByteArrayInputStream(original) {
            override fun read(target: ByteArray, offset: Int, length: Int): Int {
                return super.read(target, offset, minOf(length, 3))
            }
        }
        val restored = ByteArrayOutputStream()

        BackupEncryption.decrypt(shortReadInput, restored, charArrayOf())

        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun arbitraryUnencryptedFileCannotUseLegacyCompatibilityPath() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(
                ByteArrayInputStream("not a database".toByteArray()),
                ByteArrayOutputStream(),
                charArrayOf()
            )
        }
    }

    @Test
    fun invalidBackupHeaderIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupEncryption.decrypt(ByteArrayInputStream(ByteArray(64)), ByteArrayOutputStream(), "123456".toCharArray())
        }
    }
}
