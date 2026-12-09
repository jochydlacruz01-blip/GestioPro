package com.gestiopro.app

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises saveable form state through recreation without opening the encrypted DB. */
@RunWith(AndroidJUnit4::class)
class FormStateRecoveryInstrumentedTest {
    @Test
    fun customerSaveableStateSurvivesActivityRecreationInIsolatedHost() {
        assertFormSurvivesRecreation(
            RecoveryFormValues(
                customerId = "customer-42",
                customerName = "Cliente editado",
                customerDocument = "DOC-42",
                customerPhone = "8095550101",
                customerAddress = "Calle 1",
                customerBalance = "125.50",
                customerBalanceDate = "2026-12-01"
            ),
            initialIds = mapOf("customerId" to "customer-42")
        )
    }

    @Test
    fun supplierSaveableStateSurvivesActivityRecreationInIsolatedHost() {
        assertFormSurvivesRecreation(
            RecoveryFormValues(
                supplierId = "supplier-24",
                supplierName = "Proveedor editado",
                supplierDocument = "RNC-24",
                supplierPhone = "8095550124",
                supplierAddress = "Calle 2",
                supplierBalance = "240.00",
                supplierBalanceDate = "2026-11-30"
            ),
            initialIds = mapOf("supplierId" to "supplier-24")
        )
    }

    @Test
    fun productSaveableStateSurvivesActivityRecreationInIsolatedHost() {
        assertFormSurvivesRecreation(
            RecoveryFormValues(
                productId = "product-18",
                productSku = "SKU-18",
                productName = "Producto editado",
                productDescription = "Descripción conservada",
                productCost = "15.25",
                productPrice = "29.99",
                productLeadTime = "5",
                productSafetyStock = "8"
            ),
            initialIds = mapOf("productId" to "product-18")
        )
    }

    private fun assertFormSurvivesRecreation(
        expected: RecoveryFormValues,
        initialIds: Map<String, String>
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, FormRecoveryTestActivity::class.java).apply {
            initialIds.forEach { (key, value) -> putExtra(key, value) }
        }
        val scenario = ActivityScenario.launch<FormRecoveryTestActivity>(intent)
        try {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                activity.updateForm?.invoke(expected)
            }
            scenario.recreate()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertEquals(expected, activity.currentForm)
            }
        } finally {
            scenario.close()
        }
    }
}
