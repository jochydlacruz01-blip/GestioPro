package com.gestiopro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Isolated Compose host: exercises the same rememberSaveable(entityId) pattern
 * used by the three production edit dialogs without opening the encrypted DB.
 */
@RunWith(AndroidJUnit4::class)
class FormStateRecoveryInstrumentedTest {
    @Test
    fun customerEditDialogAndAllFieldsSurviveActivityRecreation() {
        assertFormSurvivesRecreation(
            RecoveryFormValues(
                customerId = "customer-42",
                customerName = "Cliente editado",
                customerDocument = "DOC-42",
                customerPhone = "8095550101",
                customerAddress = "Calle 1",
                customerBalance = "125.50",
                customerBalanceDate = "2026-12-01"
            )
        ) { it.copy(customerId = "customer-42") }
    }

    @Test
    fun supplierEditDialogAndAllFieldsSurviveActivityRecreation() {
        assertFormSurvivesRecreation(
            RecoveryFormValues(
                supplierId = "supplier-24",
                supplierName = "Proveedor editado",
                supplierDocument = "RNC-24",
                supplierPhone = "8095550124",
                supplierAddress = "Calle 2",
                supplierBalance = "240.00",
                supplierBalanceDate = "2026-11-30"
            )
        ) { it.copy(supplierId = "supplier-24") }
    }

    @Test
    fun productEditDialogAndAllFieldsSurviveActivityRecreation() {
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
            )
        ) { it.copy(productId = "product-18") }
    }

    private fun assertFormSurvivesRecreation(
        expected: RecoveryFormValues,
        identify: (RecoveryFormValues) -> RecoveryFormValues
    ) {
        val scenario = ActivityScenario.launch(FormRecoveryTestActivity::class.java)
        try {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                activity.updateForm?.invoke(identify(expected))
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

internal data class RecoveryFormValues(
    val customerId: String = "customer-initial",
    val customerName: String = "Cliente inicial",
    val customerDocument: String = "",
    val customerPhone: String = "",
    val customerAddress: String = "",
    val customerBalance: String = "0",
    val customerBalanceDate: String = "2026-12-09",
    val supplierId: String = "supplier-initial",
    val supplierName: String = "Proveedor inicial",
    val supplierDocument: String = "",
    val supplierPhone: String = "",
    val supplierAddress: String = "",
    val supplierBalance: String = "0",
    val supplierBalanceDate: String = "2026-12-09",
    val productId: String = "product-initial",
    val productSku: String = "",
    val productName: String = "Producto inicial",
    val productDescription: String = "",
    val productCost: String = "0",
    val productPrice: String = "0",
    val productLeadTime: String = "7",
    val productSafetyStock: String = "7"
)

class FormRecoveryTestActivity : ComponentActivity() {
    var currentForm: RecoveryFormValues = RecoveryFormValues()
        private set
    var updateForm: ((RecoveryFormValues) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RecoveryFormHost(
                onSnapshot = { currentForm = it },
                onUpdateAvailable = { updateForm = it }
            )
        }
    }
}

@Composable
private fun RecoveryFormHost(
    onSnapshot: (RecoveryFormValues) -> Unit,
    onUpdateAvailable: (((RecoveryFormValues) -> Unit)) -> Unit
) {
    var customerId by rememberSaveable { mutableStateOf("customer-initial") }
    var customerName by rememberSaveable(customerId) { mutableStateOf("Cliente inicial") }
    var customerDocument by rememberSaveable(customerId) { mutableStateOf("") }
    var customerPhone by rememberSaveable(customerId) { mutableStateOf("") }
    var customerAddress by rememberSaveable(customerId) { mutableStateOf("") }
    var customerBalance by rememberSaveable(customerId) { mutableStateOf("0") }
    var customerBalanceDate by rememberSaveable(customerId) { mutableStateOf("2026-12-09") }

    var supplierId by rememberSaveable { mutableStateOf("supplier-initial") }
    var supplierName by rememberSaveable(supplierId) { mutableStateOf("Proveedor inicial") }
    var supplierDocument by rememberSaveable(supplierId) { mutableStateOf("") }
    var supplierPhone by rememberSaveable(supplierId) { mutableStateOf("") }
    var supplierAddress by rememberSaveable(supplierId) { mutableStateOf("") }
    var supplierBalance by rememberSaveable(supplierId) { mutableStateOf("0") }
    var supplierBalanceDate by rememberSaveable(supplierId) { mutableStateOf("2026-12-09") }

    var productId by rememberSaveable { mutableStateOf("product-initial") }
    var productSku by rememberSaveable(productId) { mutableStateOf("") }
    var productName by rememberSaveable(productId) { mutableStateOf("Producto inicial") }
    var productDescription by rememberSaveable(productId) { mutableStateOf("") }
    var productCost by rememberSaveable(productId) { mutableStateOf("0") }
    var productPrice by rememberSaveable(productId) { mutableStateOf("0") }
    var productLeadTime by rememberSaveable(productId) { mutableStateOf("7") }
    var productSafetyStock by rememberSaveable(productId) { mutableStateOf("7") }

    val snapshot = RecoveryFormValues(
        customerId, customerName, customerDocument, customerPhone, customerAddress,
        customerBalance, customerBalanceDate,
        supplierId, supplierName, supplierDocument, supplierPhone, supplierAddress,
        supplierBalance, supplierBalanceDate,
        productId, productSku, productName, productDescription, productCost,
        productPrice, productLeadTime, productSafetyStock
    )

    SideEffect {
        onSnapshot(snapshot)
        onUpdateAvailable { value ->
            customerId = value.customerId
            customerName = value.customerName
            customerDocument = value.customerDocument
            customerPhone = value.customerPhone
            customerAddress = value.customerAddress
            customerBalance = value.customerBalance
            customerBalanceDate = value.customerBalanceDate
            supplierId = value.supplierId
            supplierName = value.supplierName
            supplierDocument = value.supplierDocument
            supplierPhone = value.supplierPhone
            supplierAddress = value.supplierAddress
            supplierBalance = value.supplierBalance
            supplierBalanceDate = value.supplierBalanceDate
            productId = value.productId
            productSku = value.productSku
            productName = value.productName
            productDescription = value.productDescription
            productCost = value.productCost
            productPrice = value.productPrice
            productLeadTime = value.productLeadTime
            productSafetyStock = value.productSafetyStock
        }
    }
}
