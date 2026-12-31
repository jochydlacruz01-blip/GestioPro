package com.gestiopro.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BusinessProfileCurrencyInstrumentedTest {
    private val context = IsolatedInstrumentedContext(ApplicationProvider.getApplicationContext<Context>())

    @Before
    fun clearBusinessProfile() {
        context.getSharedPreferences("nexora_business_profile", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun restoreDefaultBusinessProfile() {
        context.cleanup()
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
    fun legacyBackupWithoutCurrencyRestoresAsDominicanPeso() {
        val legacyBackup = """{"businessName":"Negocio anterior","ownerName":"Propietario"}"""

        BusinessProfile.restoreFromBackup(context, legacyBackup)

        assertEquals("DOP", BusinessProfile.load(context).currencyCode)
    }

    @Test
    fun unsupportedBackupCurrencyFallsBackToDominicanPeso() {
        val unsupportedBackup = """{"businessName":"Negocio","currencyCode":"XXX"}"""

        BusinessProfile.restoreFromBackup(context, unsupportedBackup)

        assertEquals("DOP", BusinessProfile.load(context).currencyCode)
    }

    @Test
    fun internationalTwoDecimalCurrenciesPersistAndRestore() {
        listOf("EUR", "NIO", "COP", "MXN", "CAD", "GBP").forEach { code ->
            BusinessProfile(currencyCode = code).save(context)
            assertEquals(code, BusinessProfile.load(context).currencyCode)
            val backup = BusinessProfile.exportForBackup(context)
            BusinessProfile(currencyCode = "DOP").save(context)
            BusinessProfile.restoreFromBackup(context, backup)
            assertEquals(code, BusinessProfile.load(context).currencyCode)
        }
    }

    @Test
    fun zeroAndThreeDecimalCurrenciesWaitForCurrencyAwareLedgerMigration() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BusinessProfile(currencyCode = "JPY").save(context)
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BusinessProfile(currencyCode = "KWD").save(context)
        }
    }
    @Test
    fun productionPreferencePersistsWhenBusinessProfileIsReloaded() {
        BusinessProfile(
            businessName = "Negocio de prueba",
            productionModuleEnabled = true
        ).save(context)

        assertEquals(true, BusinessProfile.load(context).productionModuleEnabled)
    }

    @Test
    fun backupAndRestorePreserveProductionPreference() {
        BusinessProfile(productionModuleEnabled = true).save(context)
        val backup = BusinessProfile.exportForBackup(context)

        BusinessProfile(productionModuleEnabled = false).save(context)
        BusinessProfile.restoreFromBackup(context, backup)

        assertEquals(true, BusinessProfile.load(context).productionModuleEnabled)
    }

    @Test
    fun legacyBackupWithoutProductionPreferenceDefaultsToDisabled() {
        val legacyBackup = """{"businessName":"Negocio anterior"}"""

        BusinessProfile.restoreFromBackup(context, legacyBackup)

        assertEquals(false, BusinessProfile.load(context).productionModuleEnabled)
    }


    @Test
    fun defaultEntryPreferencesPersistWhenBusinessProfileIsReloaded() {
        BusinessProfile(defaultSaleEntryMode = "BARCODE", defaultPurchaseEntryMode = "BARCODE").save(context)
        val reloaded = BusinessProfile.load(context)
        assertEquals("BARCODE", reloaded.defaultSaleEntryMode)
        assertEquals("BARCODE", reloaded.defaultPurchaseEntryMode)
    }

    @Test
    fun backupAndRestorePreserveDefaultEntryPreferences() {
        BusinessProfile(defaultSaleEntryMode = "BARCODE", defaultPurchaseEntryMode = "BARCODE").save(context)
        val backup = BusinessProfile.exportForBackup(context)
        BusinessProfile(defaultSaleEntryMode = "CATALOG", defaultPurchaseEntryMode = "MANUAL").save(context)
        BusinessProfile.restoreFromBackup(context, backup)
        val restored = BusinessProfile.load(context)
        assertEquals("BARCODE", restored.defaultSaleEntryMode)
        assertEquals("BARCODE", restored.defaultPurchaseEntryMode)
    }

    @Test
    fun legacyBackupDefaultsEntryPreferencesToCatalogAndManual() {
        BusinessProfile.restoreFromBackup(context, """{"businessName":"Negocio anterior"}""")
        val restored = BusinessProfile.load(context)
        assertEquals("CATALOG", restored.defaultSaleEntryMode)
        assertEquals("MANUAL", restored.defaultPurchaseEntryMode)
    }

}
