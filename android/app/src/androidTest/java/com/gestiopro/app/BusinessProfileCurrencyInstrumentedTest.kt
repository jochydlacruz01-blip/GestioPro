package com.gestiopro.app

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BusinessProfileCurrencyInstrumentedTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun clearBusinessProfile() {
        context.getSharedPreferences("nexora_business_profile", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun restoreDefaultBusinessProfile() {
        context.getSharedPreferences("nexora_business_profile", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun backupAndRestorePreserveSelectedUsdCurrency() {
        BusinessProfile(currencyCode = "USD").save(context)
        val backup = BusinessProfile.exportForBackup(context)

        BusinessProfile(currencyCode = "DOP").save(context)
        BusinessProfile.restoreFromBackup(context, backup)

        assertEquals("USD", BusinessProfile.load(context).currencyCode)
    }

    @Test
    fun backupAndRestorePreserveEveryBusinessProfileField() {
        val original = BusinessProfile(
            businessName = "Comercial Central",
            ownerName = "Ana Pérez",
            phone = "8095550101",
            whatsapp = "18095550101",
            address = "Santo Domingo Este",
            email = "contacto@example.com",
            taxId = "132456789",
            currencyCode = "USD",
            productionModuleEnabled = true
        )
        original.save(context)
        val backup = BusinessProfile.exportForBackup(context)

        BusinessProfile().save(context)
        BusinessProfile.restoreFromBackup(context, backup)

        assertEquals(original, BusinessProfile.load(context))
    }

    @Test
    fun savedBusinessProfileIsEncryptedAndLegacyPlaintextKeysAreAbsent() {
        val original = BusinessProfile(
            businessName = "Comercial Central",
            ownerName = "Ana Pérez",
            phone = "8095550101",
            whatsapp = "18095550101",
            address = "Santo Domingo Este",
            email = "contacto@example.com",
            taxId = "132456789",
            currencyCode = "USD",
            productionModuleEnabled = true
        )

        original.save(context)

        val preferences = context.getSharedPreferences(
            BusinessProfileSecureStorage.PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val encrypted = preferences.getString(BusinessProfileSecureStorage.ENCRYPTED_PROFILE_KEY, null)
        assertNotNull(encrypted)
        assertFalse(encrypted!!.contains("Comercial Central"))
        assertFalse(encrypted.contains("contacto@example.com"))
        assertFalse(preferences.contains("businessName"))
        assertFalse(preferences.contains("phone"))
        assertEquals(original, BusinessProfile.load(context))
    }

    @Test
    fun existingPlaintextBusinessProfileMigratesWithoutLosingFields() {
        val expected = BusinessProfile(
            businessName = "Negocio legado",
            ownerName = "Propietario",
            phone = "8095550101",
            whatsapp = "18095550101",
            address = "Santo Domingo",
            email = "legacy@example.com",
            taxId = "101010101",
            currencyCode = "USD",
            productionModuleEnabled = true
        )
        context.getSharedPreferences(
            BusinessProfileSecureStorage.PREFERENCES_NAME,
            Context.MODE_PRIVATE
        ).edit()
            .putString("businessName", expected.businessName)
            .putString("ownerName", expected.ownerName)
            .putString("phone", expected.phone)
            .putString("whatsapp", expected.whatsapp)
            .putString("address", expected.address)
            .putString("email", expected.email)
            .putString("taxId", expected.taxId)
            .putString("currencyCode", expected.currencyCode)
            .putBoolean("productionModuleEnabled", expected.productionModuleEnabled)
            .commit()

        assertEquals(expected, BusinessProfile.load(context))

        val preferences = context.getSharedPreferences(
            BusinessProfileSecureStorage.PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        assertNotNull(preferences.getString(BusinessProfileSecureStorage.ENCRYPTED_PROFILE_KEY, null))
        assertFalse(preferences.contains("businessName"))
        assertFalse(preferences.contains("email"))
        assertFalse(preferences.contains("taxId"))
    }

    @Test
    fun modifiedEncryptedProfileIsRejectedWithoutDeletingCiphertext() {
        BusinessProfile(businessName = "Perfil protegido", currencyCode = "USD").save(context)
        val preferences = context.getSharedPreferences(
            BusinessProfileSecureStorage.PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val envelope = preferences.getString(BusinessProfileSecureStorage.ENCRYPTED_PROFILE_KEY, null)!!
        val parts = envelope.split(':')
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        iv[0] = (iv[0].toInt() xor 0x01).toByte()
        val modified = listOf(
            parts[0],
            Base64.encodeToString(iv, Base64.NO_WRAP),
            parts[2]
        ).joinToString(":")
        preferences.edit()
            .putString(BusinessProfileSecureStorage.ENCRYPTED_PROFILE_KEY, modified)
            .commit()

        var rejected = false
        try {
            BusinessProfile.load(context)
        } catch (_: SecurityException) {
            rejected = true
        }

        assertTrue("A modified GCM profile must not be accepted.", rejected)
        assertTrue(preferences.contains(BusinessProfileSecureStorage.ENCRYPTED_PROFILE_KEY))
    }

    @Test
    fun legacyBackupWithoutCurrencyRestoresAsDominicanPeso() {
        val legacyBackup = """{"businessName":"Negocio anterior","ownerName":"Propietario"}"""

        BusinessProfile.restoreFromBackup(context, legacyBackup)

        assertEquals("DOP", BusinessProfile.load(context).currencyCode)
    }

    @Test
    fun unsupportedBackupCurrencyFallsBackToDominicanPeso() {
        val unsupportedBackup = """{"businessName":"Negocio","currencyCode":"EUR"}"""

        BusinessProfile.restoreFromBackup(context, unsupportedBackup)

        assertEquals("DOP", BusinessProfile.load(context).currencyCode)
    }
}
